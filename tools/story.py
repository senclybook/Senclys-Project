"""Render FTB quests and Simplified Chinese text from the dispatch log. Stable saved IDs, no name-based lookup."""
from __future__ import annotations

import argparse
import csv
import json
import math
import re
from dataclasses import dataclass
from pathlib import Path

import reward_overlay

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "docs/data/dispatch.txt"
DEST = Path("config/ftbquests/quests")
GROUP = ["5900000000000002", "5900000000000001"]


def quoted(text):
    return json.dumps(text, ensure_ascii=False)


def code(token, category="2"):
    prefix = "6" if token.startswith("w") else "5"
    n = int(token.removeprefix("w"))
    if not 0 < n < 10000:
        raise ValueError(f"Out of range {n}")
    return prefix + category + str(n).zfill(14)


def full(token):
    if ":" in token:
        return token
    return ("sencly_stellaris:" if token.startswith("!") else "sencly:") + token.removeprefix("!")


@dataclass(frozen=True)
class Chapter:
    name: str
    id: str
    topic: bool
    icon: str
    title: tuple
    intro: tuple


@dataclass(frozen=True)
class Step:
    id: str
    chapter: str
    row: int
    col: int
    optional: bool
    focus: str
    proof: str
    parents: tuple
    title: tuple
    body: tuple


def log():
    """One row per branch. A new row starts at an explicit dependency, even in another chapter."""
    chapters, entries = {}, {}
    ch = previous = None
    for lineno, line in enumerate(SOURCE.read_text(encoding="utf8").splitlines(), 1):
        if not line or line.startswith("#"):
            continue
        try:
            if line.startswith(">"):
                row += 1
                col, previous = 0, line[1:].strip()
                continue
            fields = line.split("|")
            if len(fields) == 3:
                spec, zh, copy = fields
                en = translation = ""
            else:
                spec, zh, en, copy, translation = fields
            if not zh.strip() or not copy.strip():
                raise ValueError("Missing title or description")
            if spec.startswith("@"):
                name, chapter, kind, icon = spec[1:].split()
                if name in chapters or kind not in ("main", "side"):
                    raise ValueError(name)
                ch = Chapter(name, code(chapter, "1"), kind == "side", full(icon), (zh, en), (copy, translation))
                chapters[name] = ch
                row, col, previous = -1, 0, None
                continue
            key, token, goal = spec.split()
            if ch is None or previous is None:
                raise ValueError("Missing row anchor")
            focus = full(token)
            proof = (focus.split(":")[1] if goal == "*" else goal.replace("/", "|"))
            opt = ch.topic or key.startswith("?")
            key = key.removeprefix("?")
            uid = code(key)
            if uid in entries or (not opt and proof == "-"):
                raise ValueError(f"Duplicate ID or non-operational main quest {key}")
            if proof != "-" and not re.fullmatch(r"(?:tech\.)?[a-z][a-z0-9_]*(?:[+|](?:tech\.)?[a-z][a-z0-9_]*)*", proof):
                raise ValueError(proof)
            parents = () if previous == "-" else tuple(map(code, previous.split(",")))
            entries[uid] = Step(uid, ch.name, row, col, opt, focus, proof, parents, (zh, en), (copy, translation))
            previous, col = key, col + 1
        except Exception as error:
            raise ValueError(f"Dispatch log line {lineno}: {line}") from error
    return chapters, entries


MILESTONES = {
    code(k) for k in (
        "1", "804", "810", "812", "1213", "814", "1318", "819",
        "820", "1324", "1325", "1333", "1336", "1125", "1106",
        "1344", "1404", "1405",
    )
}

CHAPTER_ART = {
    "guide": ("iso_guide", "banner_guide"),
    "sencly": ("iso_sencly", "banner_sencly"),
    "workshop": ("iso_workshop", "banner_workshop"),
    "research": ("iso_research", "banner_research"),
    "routes": ("iso_routes", "banner_routes"),
    "gravity": ("iso_gravity", "banner_gravity"),
    "dyson": ("iso_dyson", "banner_dyson"),
    "stellar": ("iso_stellar", "banner_stellar"),
    "stage_materials": ("iso_materials", "banner_materials"),
    "stage_logistics": ("iso_logistics", "banner_logistics"),
    "stage_starcore": ("iso_starcore", "banner_starcore"),
    "stage_expedition": ("iso_expedition", "banner_expedition"),
    "stage_ladder": ("iso_ladder", "banner_ladder"),
}

_CYAN_TERMS = re.compile(
    r"(矩阵研究站|研究塔|全息结构投影仪|施工箱|电磁感应炉|气氛还原炉|化工反应塔|化工塔|"
    r"隔膜电解槽|定序装配机|洁净光刻间|多轴伺服压机|轨道船坞主控|轨道船坞|船坞|"
    r"精装线|并列加工阵列|行星货站|星际港|物流塔|连续分馏塔|分馏塔|双釜连续反应器|连续反应器|"
    r"热风高炉塔|热风高炉|环形聚变电站|电磁轨道弹射器|垂直发射井|射线接收站|人造恒星反应堆|人造恒星|"
    r"微型恒星电站|机械动力压机|装配台|工业仓库 Mk\.I|工业仓库|短驳货台|星港调度器|"
    r"主变电站|远航干线|远航电缆|轨道采集器|产线蓝图册|优先分流合流器|行星护盾发生器|"
    r"热能激光塔|重型迫击炮井|轨道太空电梯|奇点校准环|伴生方尖碑|地热发电站|恒星系星图仪)"
)
_GOLD_TERMS = re.compile(
    r"(电磁矩阵|能量矩阵|结构矩阵|信息矩阵|引力矩阵|宇宙矩阵|飞控计算机|远辰级运输舰|远辰星际飞船|"
    r"空间翘曲器|反物质燃料棒|临界光子|太阳帆|运载火箭|超导环|星钢|钛合金|矢量飞行背包|舱外服|"
    r"JEI ＋|仅看增量 Δ|稳态直供|一键拆解|生产统计|无限研究|54 格|192,000|224,000|120,000 FE)"
)
_GREEN_TERMS = re.compile(r"(零燃料|免弹药|双倍|翻倍|捷径|原位扩|自动检修|无损回收|零坠落悬停|不消耗物品)")


def highlight_zh(line: str) -> str:
    """Color-code key machines (&b), milestones/tips (&6), and bonuses (&a) for fast FTB scanning."""
    if "&" in line:
        return line
    out = _CYAN_TERMS.sub(r"&b\1&r", line)
    out = _GOLD_TERMS.sub(r"&6\1&r", out)
    out = _GREEN_TERMS.sub(r"&a\1&r", out)
    return out


def step_text(entry, x, y):
    q = entry.id
    tid = q[0] + "3" + q[2:]
    lines = ["    {", f'      id: "{q}"', f"      x: {x:.2f}d", f"      y: {y:.2f}d"]
    is_milestone = (not entry.optional) and (q in MILESTONES or len(entry.parents) > 1)
    is_machine = ("operate_" in entry.proof) or ("order_process_" in entry.proof)
    if entry.optional:
        if is_machine:
            lines.extend(['      shape: "gear"', '      size: 1.15d', '      optional: true'])
        else:
            lines.extend(['      shape: "circle"', '      optional: true'])
    elif is_milestone:
        lines.extend(['      shape: "hexagon"', '      size: 1.5d'])
    elif is_machine:
        lines.extend(['      shape: "gear"', '      size: 1.25d'])
    else:
        lines.extend(['      shape: "rsquare"', '      size: 1.15d'])
    if entry.parents:
        lines.append("      dependencies: [" + ", ".join(map(quoted, entry.parents)) + "]")
        if len(entry.parents) > 1:
            lines.append('      dependency_requirement: "all_completed"')
    lines.extend([f'      icon: {{ id: "{entry.focus}" }}', '      tasks: [{', f'        id: "{tid}"'])
    if entry.proof != "-":
        lines.extend(['        type: "sencly:dispatch"', f'        proof: "{entry.proof}"',
                      f'        focus: "{entry.focus}"'])
    else:
        lines.extend(['        type: "item"', f'        item: {{ count: 1, id: "{entry.focus}" }}',
                      "        count: 1L", "        consume_items: false"])
    lines.extend(["      }]", "    }"])
    return "\n".join(lines)


def chapter_images(chapter_name: str, min_y: float) -> list[str]:
    art = CHAPTER_ART.get(chapter_name)
    if not art:
        return []
    iso_name, banner_name = art
    banner_y = min_y - 1.55
    iso_y = min_y - 4.45
    return [
        "  images: [",
        f'    {{ height: 0.72d, image: "sencly:textures/quests/{banner_name}.png", rotation: 0.0d, width: 5.76d, x: 0.0d, y: {banner_y:.2f}d }}',
        f'    {{ height: 4.5d, image: "sencly:textures/quests/{iso_name}.png", rotation: 0.0d, width: 4.5d, x: 0.0d, y: {iso_y:.2f}d }}',
        "  ]",
    ]


def render():
    chapters, steps = log()
    rewards = reward_overlay.load(ROOT / 'docs/data/quest-rewards.csv')
    seen, artifacts = set(), {}
    groups = "{\n  chapter_groups: [\n" + "".join(f'    {{ id: "{g}" }}\n' for g in GROUP) + "  ]\n}\n"
    artifacts["chapter_groups.snbt"] = groups
    lines = ["{"]
    for g, label in zip(GROUP, ["运输处 · 航线日志", "工程部 · 专项委托"]):
        lines.append(f'  chapter_group.{g}.title: {quoted(label)}')
    for ch in chapters.values():
        lines.extend([f"  chapter.{ch.id}.title: {quoted(ch.title[0])}",
                      f"  chapter.{ch.id}.chapter_subtitle: {quoted(ch.intro[0])}"])
    for step in steps.values():
        key = f"  quest.{step.id}"
        title = "随身物品 · 保留实物" if step.proof == "-" else "队伍记录 · 点图标查工艺"
        if len(step.parents) > 1:
            # A prerequisite on another page has no visible line into this quest.
            title = "前置任务 · " + " ＋ ".join(steps[q].title[0] for q in step.parents)
        lines.extend([f"{key}.title: {quoted(step.title[0])}", f"{key}.quest_subtitle: {quoted(title)}",
                      f"{key}.quest_desc: ["])
        lines += ["    " + quoted(highlight_zh(line)) for line in step.body[0].split("~")]
        lines.append("  ]")
    artifacts["lang/zh_cn.snbt"] = "\n".join([*lines, "}", ""])
    for sequence, ch in enumerate(chapters.values()):
        records = [step for step in steps.values() if step.chapter == ch.name]
        lines = ["{", f'  filename: "{ch.name}"', f'  id: "{ch.id}"', f'  group: "{GROUP[ch.topic]}"',
                 f"  order_index: {sequence}", f'  icon: {{ id: "{ch.icon}" }}',
                 '  default_quest_shape: "circle"', "  quests: ["]
        at = {}
        # A connected next row folds back at the last node, independent branches read left to right.
        direction = 1
        joined_rows = 0
        for e in records:
            if e.col == 0:
                source = at.get(e.parents[0]) if e.parents else None
                start, direction = (0, 1) if source is None else (source[0], -source[2])
                y = e.row - joined_rows
                # Two local branches meet at the free corner of their rows and columns.
                if source and len(e.parents) == 2 and not e.optional:
                    other = at.get(e.parents[1])
                    if (other and source[1] < other[1] == y - 1
                            and not any(pos[:2] == (start, y - 1) for pos in at.values())):
                        y = other[1]
                        joined_rows += 1
                # Keep local side jobs on the outer side of their anchor row.
                # A branch can start in the middle of the main route.
                if source and e.optional and not ch.topic:
                    step_y = -1 if source[1] == 0 else 1
                    y = source[1] + step_y
                    if any(pos[:2] == (start, y) for pos in at.values()):
                        y = source[1] - step_y
                        while any(pos[:2] == (start, y) for pos in at.values()):
                            y += 1 if step_y < 0 else -1
                    lo, hi = min(v[0] for v in at.values()), max(v[0] for v in at.values())
                    direction = 1 if start <= (lo + hi) / 2 else -1
            at[e.id] = start + direction * e.col, y, direction
        mid_x = (min(p[0] for p in at.values()) + max(p[0] for p in at.values())) / 2
        mid_y = (min(p[1] for p in at.values()) + max(p[1] for p in at.values())) / 2
        min_canvas_y = min((b - mid_y) * 2.1 for _, b, _ in at.values())
        for e in records:
            a, b, _ = at[e.id]
            lines.append(step_text(e, (a-mid_x)*2.05, (b-mid_y)*2.1))
        img_block = chapter_images(ch.name, min_canvas_y)
        text = "\n".join([*lines, "  ]", *img_block, "}", ""])
        artifacts[f"chapters/{ch.name}.snbt"] = reward_overlay.QUEST.sub(lambda m: reward_overlay.render(m, rewards, seen), text)
    if set(rewards) - seen:
        raise ValueError(f"Orphan rewards {set(rewards)-seen}")
    return artifacts


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--apply", "--write", action="store_true", help="Update both tracked copies")
    options = p.parse_args()
    for name, text in render().items():
        for base in [ROOT, ROOT / "pack"]:
            file = base / DEST / name
            if not options.apply:
                if not file.exists() or text != file.read_text(encoding="utf8"):
                    raise ValueError(f"Regenerate {file} with tools/story.py --apply")
            else:
                file.parent.mkdir(parents=True, exist_ok=True)
                file.write_text(text, encoding="utf8", newline="\n")


if __name__ == "__main__":
    main()
