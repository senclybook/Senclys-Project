"""Render the Chinese player index and named part uses from the same exported material graph."""
from __future__ import annotations

from collections import Counter, defaultdict
import argparse
import json
from pathlib import Path

import industry
import candidate_data
import story


def local_names():
    labels = {}
    for module in industry.MODULES:
        for file in sorted(module.glob("assets/*/lang/zh_cn.json")):
            labels.update(industry.read_json(file))
    return labels


def name(key, labels):
    ns, _, path = key.partition(":")
    if ns == "tech":
        return labels.get("research.sencly." + path, path)
    if not path:
        return name("sencly:" + ns, labels)
    for category in ("block", "item", "fluid"):
        mark = ".".join((category, ns, path))
        if mark in labels:
            return labels[mark]
    return key


def utf_table(lines):
    return "\n".join("\t".join(str(cell) for cell in row) for row in lines) + "\n"


def uses_table(graph, language):
    uses = candidate_data.classifications(graph)
    lines = [("部件", "物品 ID", "用途数", "直接下游", "下游 ID")]
    for key in sorted(candidate_data.component_ids()):
        values = sorted(uses.get(key, set()))
        lines.append((name(key, language), key, len(values), "、".join(name(k, language) for k in values), " ".join(values)))
    return utf_table(lines)


def aliases(language):
    before = candidate_data.mappings()
    times = Counter(before.values())
    lines = [("原注册名", "当前注册名", "当前名称", "处理")]
    for old, current in sorted(before.items()):
        item = "sencly:" + current
        lines.append(("sencly:" + old, item, name(item, language), "同用途合并" if times[current] > 1 else "对应改名"))
    return utf_table(lines)


def player_index(graph, language):
    data = graph.data
    chapters, steps = story.log()
    by_chapter = defaultdict(list)
    for step in steps.values():
        by_chapter[step.chapter].append(step)
    jobs = industry.read_jobs()
    counts = Counter(r["type"] for r in jobs.values())
    pages = [
        "# 任务与工业索引",
        "",
        "本页从任务源稿、中文名称、配方和 Java 工业目录生成。机器界面的可选仓口与实时库存以游戏内核算为准。",
        "",
        "## 从哪一章接着玩",
        "",
        f"共 {len(chapters)} 章、{len(steps)} 项任务，{sum(not x.optional for x in steps.values())} 项标记为必修。表中的终点取本章最后一项必修任务。",
        "",
        "| 章节 | 必修 | 选修 | 本章终点 |",
        "| --- | ---: | ---: | --- |",
    ]
    for ch in chapters.values():
        group = by_chapter[ch.name]
        main = [s for s in group if not s.optional]
        pages.append(f'| {ch.title[0]} | {len(main)} | {len(group)-len(main)} | {main[-1].title[0] if main else "自由选做"} |')
    small = [v for v in data.cells.values() if v.inlet]
    halls = [v for v in data.cells.values() if not v.inlet]
    pages += [
        "",
        "## 单机试产与车间扩建",
        "",
        f"新增 {len(small)} 台单机和 {len(halls)} 种车间。以下是同一工艺的两种生产方式，原有设备和配方都可以继续用。",
        "",
        "普通单机一次做一批，耗时为基础工单的两倍，额定功率为 65% 并向上取整。新车间先建一段开两路，沿主控背面再接一段开四路。每路额定功率为原配方的 90% 并向上取整。开工前按材料、能源仓额定功率和出口余量决定并行数。加工途中供电不足会降速，已开工的批次保留进度。",
        "",
        "先在 JEI 中找到目标机器的分类。标有手动选单的工单可以点加号锁定，也可以直接在机器里切换。冷却液要接回流，气体和液体分口走。全息图中标出的活动空间要留给压头、泵杆和托盘。",
        "",
        "新设备正面始终显示工艺图标。图标上下两对琥珀短灯表示在等物料、催化剂或出口腾空，红色长灯提示检查供电、科技和工况，扫光亮起表示设备已启动。",
        "",
        "| 单方块 | 多方块 | 新设备的解锁研究 | 工序与限制 |",
        "| --- | --- | --- | --- |",
    ]
    for cell in halls + small:
        if cell.key == "casting_pot":
            continue  # both new machines share one table entry
        single, hall = (cell.key, cell.source) if cell.inlet else (cell.source, cell.key)
        left = name(single, language)
        if cell.key == "tunnel_kiln":
            left = name("smelter", language) + "、" + left
        detail = language["tip.sencly." + cell.key]
        proof = language.get("plant.sencly.proof_" + cell.key)
        if proof:
            detail += "。" + proof
        elif cell.programs:
            detail += f"。先在 {cell.stages} 段{name(hall, language)}校准"
        gate = name("tech:" + data.products["sencly:" + cell.key], language)
        if cell.key == "casting_line":
            gate = name("tech:" + data.products["sencly:" + single], language) + " → " + gate
        pages.append(f"| {left} | {name(hall, language)} | {gate} | {detail} |")
    pages += [
        "",
        "外勤整备机库的工时减半，每路额定功率为 180%。维修和带独立数据的工具升级逐件进行，保留名称、电量等信息。",
        "",
        "折叠重装工位的耗时为基础工单的四倍，额定功率为 40%。每种重件须先由本队在足段数的轨道精装线上制成一件。远征复装坞仍收齐原船的 24 项物料和两种燃料。",
        "",
        "驻站脉冲聚变机每炉供应 1,200 万 FE，环形聚变电站同等投料可供应 1,800 万 FE。驻站机适合间歇用电，大规模生产优先建设电站。",
    ]
    pages += [
        "",
        "## 留出多大场地",
        "",
        f"共 {len({s.name for s in data.sites.values()})} 类多方块，{len(data.sites)} 种段数配置。尺寸按正面宽、向后深、整机高排列。材料总量含主控，未计外部接线和运输通道。预留的净空格不需要材料。",
        "",
        "| 主控 | 段数 | 宽 × 深 × 高 | 含主控的方块数 | 成型所需研究 |",
        "| --- | ---: | --- | ---: | --- |",
    ]
    for site in data.sites.values():
        gate = name("tech:" + site.gate, language) if site.gate else "可直接搭建"
        pages.append(f"| {name(site.controller, language)} | {site.tier} | {site.dimensions} | {site.count} | {gate} |")
    pages += [
        "",
        "## 安排研究预算",
        "",
        f"共 {len(data.topics)} 项研究。表中只列直接前置和各类成果消耗。还需要哪些设备试车或探索记录，请打开科技树查看。",
        "",
        "| 课题 | 直接前置 | 动力 | 材料 | 制造 | 调度 | 轨道 | 深空 |",
        "| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |",
    ]
    for topic in data.topics.values():
        parents = "、".join(name("tech:" + i, language) for i in topic.parents) or "起点"
        costs = " | ".join(str(n) if n else "—" for n in topic.costs)
        pages.append(f"| {name('tech:' + topic.key, language)} | {parents} | {costs} |")
    pages += [
        "",
        "## 配方口径",
        "",
        f"源目录有 {len(jobs)} 条具名配方。其中 {counts['sencly:process']} 条为工艺，{counts['sencly:assembly']} 条为装配，"
        f"{counts['sencly:fabrication']} 条为多工位制造。上述数字含改造、回收与替代路线。额外接管的第三方配方和运行期转换请查看独立服的实测报告。",
        "",
        "工艺的不同工作模式共用同一条配方。不同段数、可替换仓口和反复执行的货单均不增加上述配方数。",
        "",
        "查阅[部件下游](data/uses.tsv)、[旧件去向](data/rename.tsv)和[原始工业目录](data/production.tsv)。",
        "",
    ]
    return "\n".join(pages)


def render():
    graph = industry.ProductionGraph(industry.Catalog(), industry.read_jobs())
    labels = local_names()
    return {
        "index.md": player_index(graph, labels),
        "data/rename.tsv": aliases(labels),
        "data/uses.tsv": uses_table(graph, labels),
    }


def capture(live, dest):
    jobs = {k: v for k, v in industry.read_jobs().items() if k in live["orders"]}
    graph = industry.ProductionGraph(industry.Catalog(), jobs)
    (dest / "loaded-uses.tsv").write_text(uses_table(graph, local_names()), encoding="utf-8")
    counts = Counter(live["orders"].values())
    (dest / "loaded-types.json").write_text(json.dumps(counts, ensure_ascii=False, indent=2, sort_keys=True), encoding="utf-8")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--write", action="store_true")
    opts = parser.parse_args()
    for rel, value in render().items():
        target = industry.ROOT / "docs" / rel
        if opts.write:
            target.write_text(value, encoding="utf-8", newline="\n")
        elif not target.exists() or target.read_text("utf-8") != value:
            raise ValueError("Stale " + rel + " (run tools/catalog.py --write)")


if __name__ == "__main__":
    main()
