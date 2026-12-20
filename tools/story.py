"""Render both FTB quest trees from the dispatch log. Stable saved IDs, no name-based lookup."""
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
            spec, zh, en, copy, translation = line.split("|")
            if not all(v.strip() for v in [zh, en, copy, translation]):
                raise ValueError("Blank translation")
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


def step_text(entry, x, y):
    q = entry.id
    tid = q[0] + "3" + q[2:]
    lines = ["    {", f'      id: "{q}"', f"      x: {x:.2f}d", f"      y: {y:.2f}d"]
    if entry.optional:
        lines.extend(['      shape: "circle"', '      optional: true'])
    else:
        lines.extend(['      shape: "hexagon"', '      size: 1.15d'])
    if entry.parents:
        lines.append("      dependencies: [" + ", ".join(map(quoted, entry.parents)) + "]")
    lines.extend([f'      icon: {{ id: "{entry.focus}" }}', '      tasks: [{', f'        id: "{tid}"'])
    if entry.proof != "-":
        lines.extend(['        type: "sencly:dispatch"', f'        proof: "{entry.proof}"',
                      f'        focus: "{entry.focus}"'])
    else:
        lines.extend(['        type: "item"', f'        item: {{ count: 1, id: "{entry.focus}" }}',
                      "        count: 1L", "        consume_items: false"])
    lines.extend(["      }]", "    }"])
    return "\n".join(lines)


def render():
    chapters, steps = log()
    rewards = reward_overlay.load(ROOT / 'docs/data/quest-rewards.csv')
    seen, artifacts = set(), {}
    groups = "{\n  chapter_groups: [\n" + "".join(f'    {{ id: "{g}" }}\n' for g in GROUP) + "  ]\n}\n"
    artifacts["chapter_groups.snbt"] = groups
    for lang, loc in enumerate(("zh_cn", "en_us")):
        lines = ["{"]
        for g, label in zip(GROUP, [("运输处 · 航线日志", "Dispatch · Flight log"), ("工程部 · 专项委托", "Engineering · Contracts")]):
            lines.append(f'  chapter_group.{g}.title: {quoted(label[lang])}')
        for ch in chapters.values():
            lines.extend([f"  chapter.{ch.id}.title: {quoted(ch.title[lang])}",
                          f"  chapter.{ch.id}.chapter_subtitle: {quoted(ch.intro[lang])}"])
        for step in steps.values():
            key = f"  quest.{step.id}"
            title = "随身物品 · 保留实物" if step.proof == "-" else "队伍记录 · 点图标查工艺"
            if lang:
                title = "Carry the item · Keep it" if step.proof == "-" else "Team record · Click for recipes"
            lines.extend([f"{key}.title: {quoted(step.title[lang])}", f"{key}.quest_subtitle: {quoted(title)}",
                          f"{key}.quest_desc: ["])
            lines += ["    " + quoted(line) for line in step.body[lang].split("~")]
            lines.append("  ]")
        artifacts[f'lang/{loc}.snbt'] = "\n".join([*lines, "}", ""])
    for sequence, ch in enumerate(chapters.values()):
        records = [step for step in steps.values() if step.chapter == ch.name]
        lines = ["{", f'  filename: "{ch.name}"', f'  id: "{ch.id}"', f'  group: "{GROUP[ch.topic]}"',
                 f"  order_index: {sequence}", f'  icon: {{ id: "{ch.icon}" }}',
                 '  default_quest_shape: "circle"', "  quests: ["]
        at = {}
        # A connected next row folds back at the last node, independent branches read left to right.
        direction = 1
        for e in records:
            if e.col == 0:
                source = at.get(e.parents[0]) if e.parents else None
                start, direction = (0, 1) if source is None else (source[0], -source[2])
            at[e.id] = start + direction * e.col, e.row, direction
        mid_x = (min(p[0] for p in at.values()) + max(p[0] for p in at.values())) / 2
        mid_y = max(p[1] for p in at.values()) / 2
        for e in records:
            a, b, _ = at[e.id]
            lines.append(step_text(e, (a-mid_x)*2.05, (b-mid_y)*2.1))
        text = "\n".join([*lines, "  ]", "}", ""])
        artifacts[f"chapters/{ch.name}.snbt"] = reward_overlay.QUEST.sub(lambda m: reward_overlay.render(m, rewards, seen), text)
    if set(rewards) - seen:
        raise ValueError(f"Orphan rewards {set(rewards)-seen}")
    return artifacts


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--apply", action="store_true", help="Update both tracked copies")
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
