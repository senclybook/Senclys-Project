"""Bridge the offline production model and actual NeoForge registries and FTB Quests."""
from __future__ import annotations

import csv
import json
from pathlib import Path
import re
from collections import Counter, defaultdict

import evidence
import industry as idx
import story

ROOT = idx.ROOT
OWN = ("sencly:", "sencly_outpost:", "sencly_stellaris:")
HISTORIC = idx.DATA / "quests-9640e10.csv"
AWARDS = idx.DATA / "quest-rewards.csv"


def mappings():
    source = (idx.CORE / "LegacyNames.java").read_text(encoding="utf-8")
    return dict(re.findall(r'Map.entry\("([^"]+)", "([^"]+)"\)', source))


def records(path):
    with path.open(encoding="utf-8-sig", newline="") as stream:
        return list(csv.DictReader(stream))


def task_id(step):
    return step.id[0] + "3" + step.id[2:]


def external_jobs(jar):
    """Read only installed transfer candidates. Ignore optional integrations with absent packs."""
    from zipfile import ZipFile
    jobs = {}
    with ZipFile(jar) as z:
        for path in sorted(z.namelist()):
            if not path.startswith("data/oritech/recipe/") or not path.endswith(".json"):
                continue
            j = json.loads(z.read(path))
            if j.get("type") != "oritech:assembler":
                continue
            if j.get("neoforge:conditions"):
                if j["neoforge:conditions"] != [{"type":"neoforge:mod_loaded","modid":"geore"}]:
                    raise ValueError("Check new optional integration: " + path)
                continue
            key = "sencly:station/" + path.removeprefix("data/oritech/recipe/").removesuffix(".json")
            if len(j["ingredients"]) != 4 or len(j["results"]) != 1:
                raise ValueError("External assembler changed: " + key)
            jobs[key] = dict(type="sencly:assembly", ticks=j["time"], ingredients=j["ingredients"],
                             result=j["results"][0])
    if not jobs:
        raise ValueError("No powered jobs found in " + str(jar))
    for ore, quantity in (("raw_desh_ingot", 1), ("raw_tharsite", 2)):
        jobs["sencly:process/legacy_" + ore] = dict(
            type="sencly:process", station="mineral_separator", requires="titanium_metallurgy",
            ticks=120, rate=120, inputs=[dict(id="stellaris:" + ore, count=1)],
            products=[dict(id="sencly_stellaris:titanium_dust", count=quantity)])
    jobs["sencly:stellaris_to_oritech_steel"] = dict(type="minecraft:stonecutting",
        ingredient=dict(item="stellaris:steel_ingot"), result=dict(id="oritech:steel_ingot", count=1))
    return jobs


def declarations(graph, external=None):
    out = {}
    for key, job in (graph.jobs | (external or {})).items():
        rate = job.get("rate", 0)
        ticks = job.get("ticks", job.get("time", job.get("cookingtime", 0)))
        defined = dict(kind=job["type"], inputs=idx.costs(job), outputs=idx.results(job),
                       station=job.get("station", ""), gate=job.get("requires", ""),
                       ticks=ticks, rate=rate, stages=job.get("stages", 1),
                       tool=job.get("catalyst", {}).get("id", ""), life=job.get("life", 0),
                       deposit=job.get("deposit", ""), hot=bool(job.get("hot", False)))
        if "launch" in job:
            defined["launch"] = job["launch"]
        if "window" in job:
            defined["window"] = job["window"]
        out[key] = defined
    return out


def manifest(graph=None, external=None):
    graph = graph or idx.ProductionGraph(idx.Catalog())
    chapters, steps = story.log()
    rewards = defaultdict(dict)
    for r in records(AWARDS):
        rewards[r["quest"]][r["reward"]] = [r["item"], int(r["count"])]
    quests = {s.id: dict(task=task_id(s), chapter=chapters[s.chapter].id, parents=s.parents,
                         optional=s.optional, proof=s.proof, link=s.focus, rewards=rewards.get(s.id, {}))
              for s in steps.values()}
    return dict(orders=declarations(graph, external), quests=quests,
                chapters={c.id: c.name for c in chapters.values()},
                blueprints={key: dict(id=s.name, controller=s.controller, tiers=s.tier, count=s.count,
                                       parts=s.parts, gate=s.gate) for key, s in graph.data.sites.items()},
                technologies={key: dict(parents=t.parents, costs=t.costs, proof=t.proof, icon=t.icon)
                               for key, t in graph.data.topics.items()},
                matrix={k: dict(gate=v.gate, ticks=v.ticks, count=v.count, parts=v.parts)
                        for k, v in graph.data.study.items()}, aliases=mappings())


def write(path, external=None):
    path.write_text(json.dumps(manifest(external=external), indent=2, ensure_ascii=False, sort_keys=True), encoding="utf-8")


def playable(graph, steps, blocked=()):
    evidence.quest_edges(graph, steps)
    return graph.solve(blocked)


def unproven(graph, steps, wave):
    return [dict(id=s.id, title=s.title, proof=s.proof,
                 unmet=[e for e in s.proof.split("+") if not any(
                     ("tech:" + t[5:] if t.startswith("tech.") else "proof:" + t) in wave for t in e.split("|")
                 )], parents=[p for p in s.parents if "quest:" + p not in wave])
            for s in steps.values() if "quest:" + s.id not in wave]


def classifications(graph):
    """Explicit terminal uses for parts consumed by entities and server actions instead of recipes."""
    uses = {k: set(v) for k, v in graph.parts.items()}
    for key in ("cargo_carousel", "cargo_brace"):
        uses.setdefault("sencly:" + key, set()).add("sencly_stellaris:starship")
    for key, stations in {
        "fuel_pellet": ["gas_turbine", "combined_cycle"],
        "service_kit": ["service_panel", "vertical_silo"],
        "space_warper": ["interstellar_tower"],
        "solar_sail": ["rail_ejector"],
        "carrier_rocket": ["vertical_silo"],
        "logistics_drone": ["planetary_tower", "interstellar_tower"],
        "logistics_vessel": ["interstellar_tower"],
        "antimatter_fuel_rod": ["stellar_generator"],
        "graviton_lens": ["ray_receiver"],
        "phase_coil": ["induction_furnace"],
        "silencer": ["reaction_plant"],
        "item_hatch": ["matrix_lab"],
    }.items():
        uses.setdefault(idx.S + key, set()).update(idx.S + s for s in stations)
    for key in component_ids():
        if key.startswith(idx.S+"pallet_"):
            material = key.replace("pallet_", "", 1)
            uses[key] = {s.controller for s in graph.data.sites.values() if material in s.parts}
    return uses


def component_ids():
    # Existing pieces may enter a structure or a use on a vehicle without a crafting-grid recipe.
    source = (idx.CORE / "ProductionParts.java").read_text(encoding="utf-8")
    array = source.split("String[] ALL", 1)[1].split("};", 1)[0]
    parts = set(re.findall('"([a-z0-9_]+)"', array))
    return {idx.S + key for key in parts | set(mappings().values())}


def reciprocal_only(graph, component, targets):
    """Find components whose only use returns an item that can only be spent to recreate them."""
    if not targets:
        return True
    for target in targets:
        if target.startswith(("tech:", "work:")) or target in (s.controller for s in graph.data.sites.values()):
            return False
        back = graph.parts.get(target, set())
        if target != component and back != {component}:
            return False
    return True


def validate_runtime_index(path):
    """Re-run the production graph with the actual named recipes present in a candidate save."""
    live = json.loads(path.read_text(encoding="utf-8"))
    source = idx.read_jobs()
    missing = set(source) - set(live["orders"])
    if missing:
        raise ValueError("Missing loaded recipes: " + ", ".join(sorted(missing)))
    accepted = {k: j for k, j in source.items() if k in live["orders"]}
    graph = idx.ProductionGraph(idx.Catalog(), accepted)
    steps = story.log()[1]
    wave = playable(graph, steps)
    bad = unproven(graph, steps, wave)
    if bad:
        raise ValueError(f"Unreachable conditions in loaded content: {bad[:5]}")
    if set(steps) != set(live["quests"]):
        raise ValueError("Different quest IDs in the loaded FTB book")
    return live


if __name__ == "__main__":
    import argparse
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("file", type=Path)
    parser.add_argument("--from-server", action="store_true")
    args = parser.parse_args()
    if args.from_server:
        validate_runtime_index(args.file)
    else:
        write(args.file)
