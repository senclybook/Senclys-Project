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
    for category in ("block", "item", "fluid", "entity"):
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
