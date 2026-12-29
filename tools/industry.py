"""Shared production inventory for documentation and tests.

The catalog comes from game code, never a second set of blueprint counts. Early
external inputs are explicit. Station nodes include the actual frame, not just
the controller. Skills, resources and in-world evidence are separate vertices.
"""
from __future__ import annotations

import argparse
from collections import Counter, defaultdict
from dataclasses import dataclass
import json
from pathlib import Path
import re
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
CORE = ROOT / "src/main/java/plan/sencly"
DATA = ROOT / "docs/data"
MODULES = [ROOT / "src/main/resources"] + sorted((ROOT / "modules").glob("*/src/main/resources"))
CATALOG = DATA / "production.tsv"
S = "sencly:"
SS = "sencly_stellaris:"
OUTPOST = "sencly_outpost:"
ITEM, TECH, WORK, PROOF = "", "tech:", "work:", "proof:"


def export(java, javac, path):
    relative = [
        "GridPhysics", "ProcessSeries", "multiblock/WorkshopShapes", "multiblock/MultiblockBlueprint", "multiblock/FactoryShapes", "multiblock/TierBenefits",
        "multiblock/LandmarkShapes", "multiblock/PortShapes", "multiblock/HistoricLayouts", "research/ResearchTree",
        "research/StudyOrders", "research/ProductionPolicy",
    ]
    with tempfile.TemporaryDirectory(prefix="sencly-index-") as tmp:
        files = [CORE / (name + ".java") for name in relative] + [ROOT / "tools/IndustryCatalog.java"]
        subprocess.run([javac, "-proc:none", "--release", "21", "-encoding", "UTF-8", "-d", tmp, *files],
                       cwd=ROOT, check=True)
        subprocess.run([java, "-Dfile.encoding=UTF-8", "-cp", tmp, "IndustryCatalog", path.resolve()],
                       cwd=ROOT, check=True)


def read_json(path):
    return json.loads(path.read_text(encoding="utf-8-sig"))


def own(key):
    return key.startswith((S, SS, OUTPOST))


def items(text):
    return {k: int(n) for k, n in (t.rsplit("*", 1) for t in text.split())}


def machine(station, tier=1):
    name = station if ":" in station else S + station
    return WORK + name + "/" + str(tier)


@dataclass(frozen=True)
class Site:
    name: str
    controller: str
    tier: int
    gate: str
    dimensions: str
    count: int
    parts: dict[str, int]
    tier_saving: int

    def capacity(self, buses):
        return sum(n * buses.get(k, 0) for k, n in self.parts.items())

    def demand(self, job, batch=1):
        """Normal-mode FE/t for a fresh order at this site's tier, rounded once for the batch."""
        if batch < 1:
            raise ValueError("A batch must contain at least one order")
        if job["station"] == "fusion_station":
            return 0
        reduced = job["type"] == S + "fabrication" or job["station"] == "chemical_reactor"
        percent = 100 - self.tier_saving if reduced else 100
        return (job["rate"] * batch * percent + 99) // 100

    def inlet_upgrade(self, buses, job, batch=1):
        """Lowest craftable inlet grade required in addition to the blueprint's default parts."""
        load = self.demand(job, batch)
        if not load:
            return None
        fabrication = job["type"] == S + "fabrication"
        ports = [(buses[item], count) for item, count in self.parts.items() if item in buses and count]

        def admits(upgrade):
            # Fabricator.ready checks one undiscounted unit on a single port. Process plants
            # can pool all inlets. An unlocked upgrade can replace any number of weaker ports.
            total = sum(max(rate, upgrade) * count for rate, count in ports)
            if fabrication:
                if not any(max(rate, upgrade) >= job["rate"] for rate, _ in ports):
                    return False
                total = min(total, 64000)
            return total >= load

        if admits(0):
            return None
        for item, rate in sorted(buses.items(), key=lambda entry: entry[1]):
            if admits(rate):
                return item
        return "unattainable power"


@dataclass(frozen=True)
class Study:
    product: str
    gate: str
    ticks: int
    count: int
    parts: dict[str, int]


@dataclass(frozen=True)
class Topic:
    key: str
    parents: list[str]
    costs: list[int]
    proof: list[str]
    icon: str


@dataclass(frozen=True)
class Workcell:
    key: str
    source: str
    stages: int
    inlet: int
    host: str
    gate: str
    programs: tuple[str, ...]

    def accepts(self, key, job):
        path = key.split(":", 1)[1]
        if self.programs and path not in self.programs:
            return False
        if job["type"] == "oritech:foundry":
            return key.startswith(S) and self.key in {"casting_pot", "casting"}
        if job["type"] == "create:pressing":
            return key == S + "star_alloy" and self.key == "press_train"
        if job["type"] == S + "assembly":
            return self.source == "assembler"
        if job.get("station") != self.source:
            return False
        if job["type"] == S + "fabrication":
            if item_key(job["result"]) == S + self.host:
                return False
            heavy = station(job) != machine(self.source)
            return (self.key == "heavy_assembly") == heavy
        if job.get("launch"):
            return False
        return job["type"] == S + "process" and job.get("stages", 1) <= self.stages


class Catalog:
    def __init__(self, source=CATALOG):
        self.products, self.topics, self.sites, self.study, self.buses = {}, {}, {}, {}, {}
        self.cells, self.tools = {}, {}
        savings = {}
        for line in source.read_text(encoding="utf8").splitlines():
            kind, key, *args = line.split("\t")
            if kind == "gate":
                self.products[key] = args[0]
            elif kind in {"cell", "operation"}:
                source_id, stages, inlet, host, gate, programs = args
                tool = Workcell(key, source_id, int(stages), int(inlet), host, gate,
                                () if programs == "*" else tuple(programs.split()))
                self.tools[key] = tool
                if (kind == "cell") != (host == key):
                    raise ValueError("Invalid machine or operation " + key)
                if kind == "cell":
                    self.cells[key] = tool
            elif kind == "tech":
                parents, costs, proof, icon = args
                self.topics[key] = Topic(key, parents.split(), list(map(int, costs.split())), proof.split(), icon)
            elif kind == "study":
                gate, ticks, count, parts = args
                self.study[key] = Study(key, gate, int(ticks), int(count), items(parts))
            elif kind == "saving":
                savings[int(key)] = int(args[0])
            elif kind == "site":
                controller, tier, gate, dimensions, count, parts = args
                self.sites[machine(controller, tier)] = Site(key, controller, int(tier), gate, dimensions,
                                                            int(count), items(parts), savings[int(tier)])
            elif kind == "bus":
                self.buses[key] = int(args[0])
            else:
                raise ValueError(line)

    def family(self, host):
        """The original tool takes precedence over later specialisations of the same order."""
        yield self.cells[host]
        yield from (tool for tool in self.tools.values() if tool.host == host and tool.key != host)

    def routes(self, key, job):
        for host in self.cells:
            tool = next((t for t in self.family(host) if t.accepts(key, job)), None)
            if tool is not None:
                yield tool


def read_jobs():
    recipes = {}
    for module in MODULES:
        for path in sorted(module.glob("data/*/recipe/**/*.json")):
            base = path.relative_to(module / "data")
            key = base.parts[0] + ":" + "/".join(base.with_suffix("").parts[2:])
            if key in recipes:
                raise ValueError(f"Duplicate recipe {key}")
            recipes[key] = read_json(path)
    text = (ROOT / "kubejs/server_scripts/sencly_early_parts.js").read_text(encoding="utf-8")
    jobs = json.loads(text.split("const jobs = ", 1)[1].split("jobs.forEach", 1)[0].strip())
    for key, product, amount, ticks, a, b in jobs:
        if key in recipes:
            raise ValueError(f"Duplicate KubeJS recipe {key}")
        recipes[key] = dict(type="oritech:foundry", results=[dict(id=product, count=amount)],
                            ingredients=[dict(item=a), dict(item=b)], time=ticks)
    return recipes


def item_key(entry):
    if isinstance(entry, str):
        return entry
    if "tag" in entry:
        return "#" + entry["tag"]
    return entry["id"] if "id" in entry else entry["item"]


def costs(job):
    def ingredients():
        for symbol in "".join(job.get("pattern", [])):
            if symbol != " ":
                yield job["key"][symbol]
        if "ingredient" in job:
            yield job["ingredient"]
        for k in ("ingredients", "inputs", "feeds"):
            yield from job.get(k, ())
    total = Counter()
    for part in ingredients():
        total[item_key(part)] += part.get("amount", part.get("count", 1))
    return total


def results(job):
    out = Counter()
    for group in ("products", "results", "discharges"):
        for part in job.get(group, ()):
            out[item_key(part)] += part.get("count", part.get("amount", 1))
    if "result" in job:
        out[item_key(job["result"])] += job["result"].get("count", 1)
    return out


def station(job):
    if "station" in job:
        stages = job.get("stages", 1)
        if job["station"] == "orbital_line":
            rate = job["rate"]
            stages = 4 if rate >= 32000 else 3 if rate >= 16000 else 2 if rate > 8000 else 1
        return machine(job["station"], stages)
    return {"sencly:assembly": S+"assembler", "oritech:foundry": "oritech:foundry_block"}.get(job["type"], "")


@dataclass(frozen=True)
class Edge:
    name: str
    needs: frozenset[str]
    gives: frozenset[str]


def research(*names):
    return {TECH + name for name in names if name}


def event(*names):
    return {PROOF + name for name in names if name}


class ProductionGraph:
    def __init__(self, catalog: Catalog, jobs=None):
        self.data = catalog
        self.jobs = read_jobs() if jobs is None else jobs
        self.edges = []
        self.producers = defaultdict(list)
        self.users = defaultdict(list)
        self.parts = defaultdict(set)
        self._sites()
        self._research()
        self._orders()
        self._environment()
        self._actions()

    def add(self, name, needs, gives):
        edge = Edge(name, frozenset(needs), frozenset(gives))
        self.edges.append(edge)
        for key in edge.gives:
            self.producers[key].append(edge)
        for key in edge.needs:
            self.users[key].append(edge)

    def _sites(self):
        for key, site in self.data.sites.items():
            needs = {site.controller, *site.parts} | research(site.gate, self.data.products.get(site.controller))
            needs.update(research(*(self.data.products.get(k) for k in site.parts)))
            self.add("build/" + key, needs, {key})
            for k in site.parts:
                self.parts[k].add(site.controller)
        for cell in self.data.cells.values():
            if cell.inlet:
                key = machine(cell.key)
                self.add("place/" + key, {S + cell.key} | research(self.data.products[S + cell.key]), {key})
        for job in self.jobs.values():
            if "station" not in job:
                continue
            name = job["station"]
            key = machine(name)
            if key not in self.producers:
                self.add("place/" + key, {S+name} | research(self.data.products.get(S+name)), {key})

    def _research(self):
        for key, batch in self.data.study.items():
            work = machine("matrix_lab") if batch.gate else S+"matrix_lab"
            self.add("study/" + key, {work, *batch.parts} | research(batch.gate), {key} | event(key.split(":")[1]))
            for item in batch.parts:
                self.parts[item].add(key)
        for name, topic in self.data.topics.items():
            needs = research(*topic.parents)
            for k, amount in zip(self.data.study, topic.costs, strict=True):
                if amount:
                    needs.add(k)
                    self.parts[k].add(TECH + name)
            if name == "parallel_fabrication":
                needs.add("specialty")
                for option in ("recovery", "throughput"):
                    self.add("specialty/" + option, research(option), {"specialty"})
            for group in topic.proof:
                for proof in group.split("/"):
                    if "/" in group:
                        self.add("proof/" + proof, event(proof), event(group))
                needs.update(event(group))
            self.add("research/" + name, needs, research(name))

    def _orders(self):
        for key, job in self.jobs.items():
            if job.get("neoforge:conditions"):
                continue
            inputs, targets = set(costs(job)), set(results(job))
            # A commissioned hull is a world entity. Its dependency and team fact
            # belong in the graph, never in the manifest of inventory outputs.
            if vessel := job.get("launch"):
                targets.add(vessel)
            if job.get("catalyst"):
                inputs.add(job["catalyst"]["id"])
                if job.get("life"):
                    targets.add(S+"spent_catalyst")
            if not key.split(":")[1].startswith(("unpack_", "pallet_", "process/repair_")):
                for item in inputs:
                    self.parts[item].update((targets - {item}) or {job.get("station", key)})
            needs = inputs | research(job.get("requires"))
            needs.update(research(*(self.data.products.get(k) for k in targets)))
            if job.get("deposit"):
                needs.add(job["deposit"])
            base_needs = needs.copy()
            center = station(job)
            if center:
                needs.add(center)
            if job.get("hot"):
                needs.add(S+"phase_coil")
            if center in self.data.sites:
                site = self.data.sites[center]
                needed = site.inlet_upgrade(self.data.buses, job)
                if needed:
                    needs.add(needed)
            if job["type"] in (S+"process", S+"fabrication", S+"assembly"):
                if job["type"] == S+"process":
                    targets.update(event("order_" + key.split(":")[1].replace("/", "_")))
                    products = (item_key(p) for p in job.get("products", []))
                else:
                    products = results(job)
                targets.update(event(*(k.split(":")[1] for k in products if own(k))))
                if job.get("launch"):
                    targets.update(event(job["launch"].split(":")[1]))
                if "station" in job:
                    targets.update(event("operate_" + job["station"]))
                    if job["station"] == "orbital_line" and center != machine("orbital_line"):
                        targets.update(event("prototype_" + item_key(job["result"]).replace(":", "_")))
            # A run on a taller original plant teaches every lower stage. The evidence
            # never propagates to alternatives on the portable equipment below.
            if job.get("station") in {"chemical_reactor", "fractionator", "processing_array"}:
                source = job["station"]
                for grade in range(max(2, job.get("stages", 1)), 5):
                    parent = machine(source, grade)
                    if parent in self.data.sites:
                        cost = base_needs | {parent}
                        upgrade = self.data.sites[parent].inlet_upgrade(self.data.buses, job)
                        if upgrade:
                            cost.add(upgrade)
                        self.add("commission/" + parent + "/" + key, cost,
                                 event(*(f"commission_{source}_{n}" for n in range(2, grade + 1))))
            self.add(key, needs, targets)
            # Direct mill and kiln jobs already target a hall. Include the extended
            # hall as well, without requiring construction of the shorter version first.
            native = self.data.cells.get(job.get("station"))
            if native and not native.inlet and job["type"] == S + "process" and center == machine(native.key):
                extended = machine(native.key, 2)
                self.add("alternative/cell/" + extended + "/" + key, (needs - {center}) | {extended}, targets)
            for cell in self.data.routes(key, job):
                source_id = cell.source if ":" in cell.source else S + cell.source
                requires = base_needs | research(self.data.products.get(source_id), cell.gate)
                if cell.programs:
                    requires.update(event(f"commission_{cell.source}_{cell.stages}"))
                if job["type"] == "create:pressing":
                    self.add("alternative/cell/" + machine(cell.source) + "/" + key,
                             requires | {machine(cell.source)}, targets | event("operate_" + cell.source))
                if job.get("hot"):
                    requires.add(S + "phase_coil")
                gives = targets - event("operate_" + cell.source)
                gives.update(event("operate_" + cell.host))
                # A field unit may consume a team's commissioning proof but never issue one.
                if cell.source in {"shipyard", "fusion_station"} or cell.key == "heavy_assembly":
                    proof = ({"shipyard": "ground_test", "fusion_station": "operate_fusion_station"}.get(cell.source)
                             or "prototype_" + item_key(job["result"]).replace(":", "_"))
                    requires.update(event(proof))
                    gives.difference_update(event(proof))
                tiers = (1,) if cell.inlet else (1, 2)
                for tier in tiers:
                    site_key = machine(cell.host, tier)
                    self.add("alternative/cell/" + site_key + "/" + key, requires | {site_key}, gives)

    def _environment(self):
        # Inputs available on the home world. Treat third-party powered products like any other order.
        for name in ("iron", "copper", "coal", "redstone", "banded", "sulfide", "auriferous", "oil"):
            self.add("deposit/" + name, (), {S+name+"_deposit"})
        for name, ore in (("banded", S+"banded_ore"), ("sulfide", S+"nickel_sulfide"),
                          ("auriferous", S+"gold_gravel"), ("oil", S+"oil_shale"),
                          ("ironsand", S+"titaniferous_sand"), ("titanium", SS+"raw_titanium"),
                          ("prism", S+"prism_schist"), ("fire_ice", S+"fire_ice"),
                          ("optical_grating", S+"optical_grating"), ("spiniform", S+"spiniform_crystal"),
                          ("unipolar", S+"unipolar_magnet")):
            self.add("mine/" + name, {S+name+"_deposit", S+"miner"}, {ore})
        self.add("survey", {SS+"star_chart"}, event("survey"))
        self.add("flight", {SS+"starship", SS+"star_chart", S+"propellant"},
                 {S+"ironsand_deposit", S+"titanium_deposit"} | event("alien_landing"))
        self.add("return", event("alien_landing") | {SS+"raw_titanium"}, event("sample_return"))
        self.add("interstellar", event("sample_return") | {S+"space_warper", S+"warp_drive"},
                 {S+"prism_deposit", S+"fire_ice_deposit", S+"optical_grating_deposit", S+"spiniform_deposit", S+"unipolar_deposit"} | event("second_system"))
        self.add("delivery", {machine("planetary_tower"), S+"logistics_drone"}, event("delivery", "field_supply"))
        self.add("freight", {machine("interstellar_tower"), S+"logistics_vessel", SS+"raw_titanium"},
                 event("freight_return"))
        self.add("orbital", {machine("rail_ejector"), machine("ray_receiver"), S+"solar_sail"}, event("orbital_power"))
        self.add("optics", event("orbital_power") | research("antimatter_engineering") | {S+"graviton_lens"},
                 {S+"critical_photon"})
        # Optional landmark operations use the same gates and physical parts as the controllers.
        self.add("orbital extraction", {machine("space_elevator"), S+"landmark_anchor", S+"pipe_rack"},
                 {S+"deuterium", S+"hydrogen"})
        self.add("singularity catalysis", {machine("singularity_ring"), S+"critical_photon", S+"strange_matter"},
                 {S+"antimatter"})
        self.add("frontier", {OUTPOST+"relay"}, {S+"star_core"} | event("defense"))

    def _actions(self):
        from evidence import routes
        for name, parts in routes():
            needs = set()
            for p in parts:
                if p.startswith("@"):
                    station_id, _, tier = p[1:].partition("/")
                    needs.add(machine(station_id, int(tier or "1")))
                elif p.startswith("+"):
                    needs.update(event(p[1:]))
                elif p.startswith("^"):
                    needs.update(research(p[1:]))
                else:
                    needs.add(p if ":" in p else S+p)
            self.add("world/" + name, needs, event(name))

    def solve(self, blocked=()):
        """Return earliest production waves. No creative/admin inputs, quests, recycling seeds or legacy recipes."""
        blocked = set(blocked)
        def starter(key):
            return key.startswith(("minecraft:", "#minecraft:")) or key in {
                "create:iron_sheet", "create:copper_sheet", "create:shaft", "create:andesite_alloy", "create:hand_crank",
                "create:crushed_raw_copper", "create:crushed_raw_iron", "create:crushed_raw_gold"}
        available = {k: 0 for k in self.users if starter(k) and k not in blocked}
        pending = self.edges
        wave = 0
        while pending:
            wave += 1
            ready = set()
            later = []
            for edge in pending:
                if edge.needs <= available.keys():
                    ready.update(edge.gives)
                else:
                    later.append(edge)
            ready.difference_update(available, blocked)
            if not ready:
                break
            available.update(dict.fromkeys(ready, wave))
            pending = later
        return available

    def missing(self, available):
        for edge in self.edges:
            unmet = sorted(edge.needs - available.keys())
            if unmet:
                yield edge.name, unmet


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--write", action="store_true", help="Refresh the exported content table")
    args = cli.parse_args()
    if args.write:
        from build import JDK
        export(JDK/"bin/java.exe", JDK/"bin/javac.exe", CATALOG)
    graph = ProductionGraph(Catalog())
    print(f"{len(graph.jobs)} declarations, {len(graph.data.topics)} topics, "
          f"{len(graph.data.sites)} structure configurations")


if __name__ == "__main__":
    main()
