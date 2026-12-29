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

CHAPTER_DIVIDERS: dict[str, tuple[tuple[str, tuple[str, ...], str], ...]] = {
    "guide": (
        ("div_guide_starter", ("103", "105", "101", "102", "104"), "left"),
        ("div_guide_landing", ("1", "2", "3", "13", "10", "14"), "left"),
        ("div_guide_shuttle", ("7", "8", "9", "802", "w7", "804"), "left"),
    ),
    "sencly": (
        ("div_sencly_aux", ("811", "809", "1205"), "left"),
        ("div_sencly_metal", ("1121", "810", "805", "1202", "1301", "1302", "1204", "1206"), "left"),
        ("div_sencly_chem", ("1004", "1303", "812"), "left"),
    ),
    "workshop": (
        ("div_workshop_lab", ("806", "813", "1122"), "left"),
        ("div_workshop_wafer", ("w14", "w15", "1305", "1306", "1207", "1307"), "left"),
        ("div_workshop_litho", ("1304", "807", "1210", "1208", "1211", "1212", "1213"), "left"),
    ),
    "research": (
        ("div_research_survey", ("1123", "815"), "left"),
        ("div_research_hull", ("814", "1310", "1311", "1312", "1313", "1314", "816", "1315", "1316", "1317"), "left"),
        ("div_research_flight", ("1318", "1319", "1320", "817", "819"), "left"),
    ),
    "routes": (
        ("div_routes_outpost", ("1501", "1502", "1503", "1504", "1505"), "left"),
        ("div_routes_planet", ("818", "1214", "1215", "1216", "1217", "820", "1321", "1322", "1101", "1124", "1323", "1218"), "left"),
        ("div_routes_interstellar", ("1324", "821", "822", "1325"), "left"),
        ("div_routes_upgrade", ("1506", "1507", "1508", "1509", "1510"), "left"),
    ),
    "gravity": (
        ("div_gravity_chem", ("1511", "1512", "1513", "1514", "1515", "1516"), "left"),
        ("div_gravity_fusion", ("1103", "1102", "1330", "1331", "1332", "1219", "1333"), "left"),
        ("div_gravity_warp", ("606", "1334", "1335", "1220", "1221", "1336"), "left"),
        ("div_gravity_exotic", ("1517", "1518", "1519", "1520", "1521", "1522"), "left"),
    ),
    "dyson": (
        ("div_dyson_fleet", ("1346", "1523", "1524", "1525", "1526", "1527"), "left"),
        ("div_dyson_swarm", ("1125", "1104", "1340", "1105", "1107", "1106"), "left"),
        ("div_dyson_antimatter", ("1341", "1342", "1108", "1109", "1110", "1343"), "left"),
        ("div_dyson_landmark", ("1344", "1111", "1345", "1548", "1549"), "left"),
        ("div_dyson_network", ("1528", "1529", "1530", "1531", "1532"), "left"),
    ),
    "stellar": (
        ("div_stellar_dyson", ("1533", "1534", "1535", "1536", "1537"), "left"),
        ("div_stellar_reactor", ("1401", "1402", "1403", "1404", "1405"), "left"),
        ("div_stellar_mega", ("1538", "1539", "1540", "1541", "1542", "1550"), "left"),
        ("div_stellar_infinite", ("1543", "1544", "1545", "1546", "1547"), "left"),
    ),
    "stage_materials": (
        ("div_mat_crank", ("901", "4", "w1", "w2", "w3"), "left"),
        ("div_mat_grid", ("201", "902", "903", "904", "905"), "left"),
        ("div_mat_aux", ("204", "801", "803"), "left"),
        ("div_mat_hv", ("202", "203", "205", "1429"), "left"),
    ),
    "stage_logistics": (
        ("div_log_sort", ("11", "12", "16", "17", "18", "808"), "left"),
        ("div_log_maglev", ("301", "302", "1411", "303", "305", "1350", "1351"), "left"),
        ("div_log_shuttle", ("906", "15", "1390", "1391"), "left"),
        ("div_log_fluid", ("907", "1352", "1353"), "left"),
    ),
    "stage_starcore": (
        ("div_ore_dry", ("w8", "w9", "19", "304", "1354"), "left"),
        ("div_ore_acid", ("401", "1355", "1356", "1357", "1358"), "left"),
        ("div_ore_loop", ("1359", "1360", "1361", "1362"), "left"),
        ("div_ore_pit", ("1363", "1364", "1365"), "left"),
    ),
    "stage_expedition": (
        ("div_exp_gear", ("501", "502", "503", "507", "506", "508", "504", "505", "908", "1370", "1371", "1372", "1420"), "left"),
        ("div_exp_defense", ("5", "911", "912", "6", "913", "1421", "1422", "1423", "1424", "404"), "left"),
        ("div_exp_desk", ("601", "602", "603"), "left"),
        ("div_exp_deep", ("604", "605", "1425", "1426", "1427", "1428", "1430", "1431"), "left"),
    ),
    "stage_ladder": (
        ("div_lad_parts", ("w4", "w5", "w6", "1001", "w16", "1201", "402", "403", "1002", "w12", "w13"), "left"),
        ("div_lad_proj", ("w10", "w11", "1203", "1003", "1209", "405", "w17", "1005", "1006", "1007"), "left"),
        ("div_lad_petro", ("1380", "1381", "1382", "1383", "1384", "1385"), "left"),
        ("div_lad_recycle", ("1551", "1552", "1553", "1554"), "left"),
        ("div_lad_endgame", ("1008", "1009", "1010", "1386", "1387", "1412", "1413", "1414"), "left"),
    ),
}

_CYAN_LIST = (
    "矩阵研究站", "研究塔", "全息结构投影仪", "施工箱", "电磁感应炉", "气氛还原炉",
    "化工反应塔", "化工塔", "隔膜电解槽", "定序装配机", "洁净光刻间", "多轴伺服压机",
    "轨道船坞主控", "轨道船坞", "船坞", "精装线", "并列加工阵列", "行星货站",
    "星际港", "物流塔", "连续分馏塔", "分馏塔", "双釜连续反应器", "连续反应器",
    "热风高炉塔", "热风高炉", "环形聚变电站", "电磁轨道弹射器", "垂直发射井",
    "射线接收站", "人造恒星反应堆", "人造恒星", "微型恒星电站", "机械动力压机",
    "自动冶炼炉", "燃煤发电机", "铸造器", "装配台", "工业仓库 Mk.I", "工业仓库",
    "短驳货台", "星港调度器", "主变电站", "远航干线", "远航电缆", "轨道采集器",
    "产线蓝图册", "优先分流合流器", "行星护盾发生器", "热能激光塔", "重型迫击炮井",
    "轨道太空电梯", "奇点校准环", "伴生方尖碑", "地热发电站", "恒星系星图仪",
    "同步输送带", "磁轨输送带", "物品筛选器", "堵料报警器", "产线巡检仪",
    "电动矿机", "集群采掘头", "风选分离机", "辊式破碎机", "露天采矿场",
    "能量枢纽", "燃气轮机", "联合机组", "电磁哨塔 Mk.I", "航路基站",
    "成对装载机", "拆包机", "精炼站", "装备台", "充电台", "伴生散热环",
)
_GOLD_LIST = (
    "电磁矩阵", "能量矩阵", "结构矩阵", "信息矩阵", "引力矩阵", "宇宙矩阵",
    "飞控计算机", "远辰级运输舰", "远辰星际飞船", "空间翘曲器", "反物质燃料棒",
    "人造恒星核心", "临界光子", "太阳帆", "运载火箭", "超导环", "耐热合金钢",
    "工业塑料片", "星钢", "钛合金", "矢量飞行背包", "舱外服", "工艺控制板",
    "引力透镜", "引力子透镜", "卡西米尔晶体", "碳纳米管", "石墨烯",
    "可燃冰", "光栅石", "刺笋结晶", "单极磁石",
    "JEI ＋", "仅看增量 Δ", "稳态直供", "一键拆解", "生产统计", "无限研究",
    "54 格", "192,000", "224,000", "120,000 FE", "1,200~2,400 FE/t",
    "空手潜行右键", "空手右键", "潜行右键", "长按 F", "按 T", "按 P",
)
_GREEN_LIST = (
    "零燃料", "免弹药", "双倍", "翻倍", "捷径", "原位扩", "原地扩建",
    "自动检修", "无损回收", "零坠落悬停", "不消耗物品", "和平模式", "全天候",
    "自动补射", "返程配载", "零熔断",
)

_HIGHLIGHT_MAP: dict[str, str] = {}
for _term in _CYAN_LIST:
    _HIGHLIGHT_MAP[_term] = "b"
for _term in _GOLD_LIST:
    _HIGHLIGHT_MAP.setdefault(_term, "6")
for _term in _GREEN_LIST:
    _HIGHLIGHT_MAP.setdefault(_term, "a")

# Single-pass longest-match-first regex guarantees zero nested or malformed & color sequences.
_HIGHLIGHT_RE = re.compile(
    "|".join(re.escape(k) for k in sorted(_HIGHLIGHT_MAP, key=len, reverse=True))
    + r"|「[^「」]{2,14}」"
)


def highlight_zh(line: str) -> str:
    """Color-code key machines (&b), milestones/tips (&6), and bonuses (&a) in a single safe pass."""
    if "&" in line:
        return line

    def _repl(m: re.Match[str]) -> str:
        tok = m.group(0)
        if tok.startswith("「"):
            return f"&6{tok}&r"
        return f"&{_HIGHLIGHT_MAP[tok]}{tok}&r"

    return _HIGHLIGHT_RE.sub(_repl, line)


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


def _seg_hits_box(
    a: tuple[float, float],
    b: tuple[float, float],
    cx: float,
    cy: float,
    hw: float,
    hh: float,
) -> bool:
    """Liang-Barsky segment vs expanded AABB intersection test."""
    x0, y0 = a
    x1, y1 = b
    dx, dy = x1 - x0, y1 - y0
    t0, t1 = 0.0, 1.0
    for p, q in (
        (-dx, x0 - (cx - hw)),
        (dx, (cx + hw) - x0),
        (-dy, y0 - (cy - hh)),
        (dy, (cy + hh) - y0),
    ):
        if abs(p) < 1e-9:
            if q < 0.0:
                return False
        else:
            r = q / p
            if p < 0.0:
                if r > t1:
                    return False
                if r > t0:
                    t0 = r
            else:
                if r < t0:
                    return False
                if r < t1:
                    t1 = r
    return t0 <= t1


def _box_clear(
    ix: float,
    iy: float,
    w: float,
    h: float,
    quests: list[tuple[float, float]],
    placed: list[tuple[float, float, float, float]],
    edges: list[tuple[tuple[float, float], tuple[float, float]]],
    quest_pad: float = 0.80,
) -> bool:
    """Verify strict zero collision with every quest node, already-placed image, and dependency edge."""
    hw, hh = w * 0.5, h * 0.5
    for qx, qy in quests:
        if abs(ix - qx) < hw + quest_pad and abs(iy - qy) < hh + quest_pad:
            return False
    for ox, oy, ow, oh in placed:
        if abs(ix - ox) < hw + ow * 0.5 + 0.14 and abs(iy - oy) < hh + oh * 0.5 + 0.14:
            return False
    for a, b in edges:
        if _seg_hits_box(a, b, ix, iy, hw + 0.12, hh + 0.12):
            return False
    return True


def chapter_images(
    chapter_name: str,
    coords: dict[str, tuple[float, float]],
    edges: list[tuple[tuple[float, float], tuple[float, float]]],
) -> list[str]:
    """Place hero isometric render, chapter header banner, and collision-free inline branch dividers."""
    art = CHAPTER_ART.get(chapter_name)
    if not art:
        return []
    iso_name, banner_name = art
    quests = list(coords.values())
    placed: list[tuple[float, float, float, float]] = []
    entries: list[tuple[str, float, float, float, float]] = []

    # 1) Place inline branch section dividers right beside each chapter's actual branch rows
    div_w, div_h = 3.20, 0.40
    dx_gap = div_w * 0.5 + 1.05
    dy_gap = div_h * 0.5 + 0.90
    for div_name, anchor_keys, hint in CHAPTER_DIVIDERS.get(chapter_name, ()):
        pts = [coords[code(k)] for k in anchor_keys if code(k) in coords]
        if not pts:
            continue
        bx_min = min(p[0] for p in pts)
        bx_max = max(p[0] for p in pts)
        by_min = min(p[1] for p in pts)
        by_max = max(p[1] for p in pts)
        bx_mid = (bx_min + bx_max) * 0.5
        by_mid = (by_min + by_max) * 0.5

        if hint == "left":
            cands = [
                (bx_min - dx_gap, by_mid),
                (bx_min - dx_gap, by_min),
                (bx_min - dx_gap, by_max),
                (bx_max + dx_gap, by_mid),
                (bx_mid, by_min - dy_gap),
                (bx_mid, by_max + dy_gap),
            ]
        elif hint == "right":
            cands = [
                (bx_max + dx_gap, by_mid),
                (bx_max + dx_gap, by_min),
                (bx_max + dx_gap, by_max),
                (bx_min - dx_gap, by_mid),
                (bx_mid, by_min - dy_gap),
                (bx_mid, by_max + dy_gap),
            ]
        else:
            cands = [
                (bx_mid, by_min - dy_gap),
                (bx_mid, by_max + dy_gap),
                (bx_min - dx_gap, by_mid),
                (bx_max + dx_gap, by_mid),
            ]
        # Progressive fallback stepping cleanly outward along left/right margin if needed
        for extra in (0.65, 1.35, 2.05, 2.85):
            cands.append((bx_min - dx_gap - extra, by_mid))
            cands.append((bx_max + dx_gap + extra, by_mid))

        chosen = None
        for cx, cy in cands:
            if _box_clear(cx, cy, div_w, div_h, quests, placed, edges):
                chosen = (cx, cy)
                break
        if chosen is None:
            raise ValueError(f"Could not place divider {div_name} in {chapter_name} without collision")
        placed.append((chosen[0], chosen[1], div_w, div_h))
        entries.append((div_name, chosen[0], chosen[1], div_w, div_h))

    # 2) Place chapter header banner & hero isometric render cleanly above the top edge
    min_top = min(qy - 0.80 for _, qy in quests)
    for _, oy, _, oh in placed:
        min_top = min(min_top, oy - oh * 0.5 - 0.14)
    banner_w, banner_h = 5.76, 0.72
    iso_w, iso_h = 4.50, 4.50
    banner_y = min_top - banner_h * 0.5 - 0.45
    iso_y = banner_y - banner_h * 0.5 - iso_h * 0.5 - 0.28

    for name, ix, iy, iw, ih in (
        (banner_name, 0.0, banner_y, banner_w, banner_h),
        (iso_name, 0.0, iso_y, iso_w, iso_h),
    ):
        if not _box_clear(ix, iy, iw, ih, quests, placed, edges):
            raise ValueError(f"Header art {name} collided in {chapter_name}")
        placed.append((ix, iy, iw, ih))
        entries.append((name, ix, iy, iw, ih))

    # CRITICAL: Keep EVERY images entry on a SINGLE line so reward_overlay.py's `\n    {\n` count stays exact!
    out = ["  images: ["]
    for img_name, ix, iy, iw, ih in entries:
        out.append(
            f'    {{ height: {ih:.2f}d, image: "sencly:textures/quests/{img_name}.png", rotation: 0.0d, width: {iw:.2f}d, x: {ix:.2f}d, y: {iy:.2f}d }}'
        )
    out.append("  ]")
    return out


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
        coords = {e.id: ((at[e.id][0] - mid_x) * 2.05, (at[e.id][1] - mid_y) * 2.1) for e in records}
        edges = [(coords[p], coords[e.id]) for e in records for p in e.parents if p in coords]
        for e in records:
            cx, cy = coords[e.id]
            lines.append(step_text(e, cx, cy))
        img_block = chapter_images(ch.name, coords, edges)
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
