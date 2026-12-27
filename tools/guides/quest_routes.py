"""Build the Chinese route guide from the same task graph used by the quest book."""
import argparse
from collections import defaultdict
from graphlib import TopologicalSorter
from pathlib import Path
import sys

if not __package__:
    sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import story

GUIDE = story.ROOT / "docs/guides/任务路线.md"


def successors(steps):
    children = defaultdict(list)
    for key, step in steps.items():
        for parent in step.parents:
            children[parent].append(key)
    return children


def routes(steps):
    """Split the main DAG into chapter-local chains without losing a fork or a join."""
    edges = {key: s.parents for key, s in steps.items()}
    order = tuple(TopologicalSorter(edges).static_order())
    missing = set(order) - steps.keys()
    if missing:
        raise ValueError(f"Missing prerequisite(s): {sorted(missing)}")
    main = {key: s for key, s in steps.items() if not s.optional}
    children = successors(main)
    for parent in children:
        if parent not in main:
            raise ValueError(f"Main route requires optional quest {parent}")
    starts = [key for key, s in main.items() if not s.parents]
    ends = [key for key in main if not children[key]]
    if len(starts) != 1 or len(ends) != 1:
        raise ValueError(f"Expected one entry and one ending, got {starts}, {ends}")

    # Use the source order for presentation. Every continuation belongs to one chain.
    paths = defaultdict(list)
    for key, step in main.items():
        if len(step.parents) == 1:
            first = step.parents[0]
            if len(children[first]) == 1 and main[first].chapter == step.chapter:
                continue
        path = [key]
        while len(children[path[-1]]) == 1:
            child = children[path[-1]][0]
            if len(main[child].parents) > 1 or main[child].chapter != step.chapter:
                break
            path.append(child)
        paths[step.chapter].append(path)
    return starts[0], ends[0], paths


def render(chapters, steps):
    start, end, paths = routes(steps)
    main = {k: s for k, s in steps.items() if not s.optional}
    branches = successors(main)

    def title(key, local=None):
        step = steps[key]
        prefix = "" if local == step.chapter else chapters[step.chapter].title[0].split()[0] + " "
        return prefix + step.title[0]

    def prior(keys, local=None):
        return " ＋ ".join(title(k, local) for k in keys)

    lines = [
        "# 任务路线", "",
        f"从「{title(start)}」到「{title(end)}」共有 **{len(main)} 项主线任务**。"
        f"其余 {len(steps) - len(main)} 项可以选做，不影响结局。",
        "", "## 什么时候可以分头做", "",
        "一个人可以任选一边先做。多人组队时，各自完成的记录会计入同一支队伍。", "",
        "| 已完成 | 接下来可以分头做 |", "| --- | --- |",
    ]
    for parent, children in branches.items():
        if len(children) < 2:
            continue
        options = []
        for child in children:
            other = prior(k for k in main[child].parents if k != parent)
            options.append(title(child) + (f"（还需{other}）" if other else ""))
        lines.append(f"| {title(parent)} | {' ／ '.join(options)} |")

    lines += ["", "## 两份记录到齐后", "",
              "遇到加号时，两项前置都要完成。若另一项在不同章节，按标题前的章节编号回查。", "",
              "| 汇合任务 | 两项前置 | 下一步 |", "| --- | --- | --- |"]
    for key, step in main.items():
        if len(step.parents) > 1:
            action = step.body[0].split("~", 1)[0].replace("|", r"\|")
            lines.append(f"| **{title(key)}** | {prior(step.parents)} | {action} |")

    lines += ["", "## 按章查找任务", "",
              "箭头表示下一项任务。每行开头的粗体是这条路线的前置任务。"]
    for name, chapter in chapters.items():
        if name not in paths:
            continue
        lines += ["", f"### {chapter.title[0]}", ""]
        for chain in paths[name]:
            before = prior(main[chain[0]].parents, name)
            prefix = f"**{before}** → " if before else ""
            lines.append("- " + prefix + " → ".join(title(k, name) for k in chain))
        for step in main.values():
            if step.chapter == name and step.proof.count("+") >= 2:
                lines.extend(["", f"**{step.title[0]}**　" + "".join(step.body[0].split("~"))])

    lines += ["", "## 从主线转去做专项", "",
              "以下委托可以从主线直接接取。按中间一列找到对应的专项页。", "",
              "| 已完成 | 专项页 | 可接任务 |", "| --- | --- | --- |"]
    links = defaultdict(list)
    for step in steps.values():
        if chapters[step.chapter].topic and step.parents and all(p in main for p in step.parents):
            links[step.parents, step.chapter].append(step.title[0])
    positions = {key: i for i, key in enumerate(main)}
    for parents, name in sorted(links, key=lambda pair: max(positions[p] for p in pair[0])):
        names = "、".join(links[parents, name])
        lines.append(f"| {prior(parents)} | {chapters[name].title[0]} | {names} |")
    return "\n".join(lines) + "\n"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apply", action="store_true", help="Update the checked-in guide")
    args = parser.parse_args()
    text = render(*story.log())
    if args.apply:
        GUIDE.write_text(text, encoding="utf-8", newline="\n")
    elif not GUIDE.exists() or GUIDE.read_text(encoding="utf-8") != text:
        parser.error("Stale guide. Run python tools/guides/quest_routes.py --apply")


if __name__ == "__main__":
    main()
