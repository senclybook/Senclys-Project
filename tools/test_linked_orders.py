"""Compare each selectable continuous order with the small orders it replaces."""
from collections import Counter
import unittest

import industry


CHAINS = {
    "nanotube_deposition": ("chemical_reactor", 3, "orbital_fabrication", ("graphene", "nanotube")),
    "casimir_reflux": ("chemical_reactor", 4, "information_matrix",
                       ("exotic_fire_ice", "exotic_casimir", "exotic_casimir")),
    "warper_continuous": ("processing_array", 4, "stellar_materials", ("array_singularity",) + ("warper",) * 3),
}


def net_materials(orders):
    # Keep units separate. Negative entries are required supplies, positive entries are deliveries.
    net = Counter()
    for job in orders:
        for section, unit, sign in (("inputs", "count", -1), ("products", "count", 1),
                                    ("feeds", "amount", -1), ("discharges", "amount", 1)):
            for part in job.get(section, ()):
                net[unit, part["id"]] += sign * part.get(unit, 1)
        if catalyst := job.get("catalyst"):
            net["catalyst", catalyst["id"], job.get("life", 0)] -= catalyst.get("count", 1)
    return net


class LinkedOrders(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        prefix = industry.S + "process/"
        cls.orders = {key[len(prefix):]: recipe for key, recipe in industry.read_jobs().items()
                      if key.startswith(prefix)}

    def test_materials_catalysts_and_nominal_energy(self):
        for name, (station, tier, research, steps) in CHAINS.items():
            with self.subTest(order=name):
                linked = self.orders[name]
                base = [self.orders[step] for step in steps]
                self.assertEqual((linked["station"], linked["stages"], linked["requires"]),
                                 (station, tier, research))
                self.assertTrue(all(s["station"] == station and s.get("stages", 1) < tier for s in base))
                self.assertFalse(any(s.get("requires_selection") for s in base))
                self.assertTrue(linked["requires_selection"])
                self.assertEqual(net_materials([linked]), net_materials(base))
                # Compare nominal recipe work before machine tier and operating mode are applied.
                previous = sum(s["ticks"] * s["rate"] for s in base)
                work = linked["ticks"] * linked["rate"]
                self.assertLess(linked["ticks"], sum(s["ticks"] for s in base))
                self.assertGreater(linked["rate"], max(s["rate"] for s in base))
                self.assertLess(work, previous)
                self.assertGreaterEqual(work * 10, previous * 9)

    def test_locked_orders_are_named_in_the_operator_interface(self):
        labels = industry.read_json(industry.MODULES[0] / "assets/sencly/lang/zh_cn.json")
        for name, recipe in self.orders.items():
            if recipe.get("requires_selection"):
                self.assertTrue(labels["process.sencly.process_" + name].strip())
        for key in ("requires_selection", "order_busy", "order_rejected", "locked_only"):
            self.assertTrue(labels["plant.sencly." + key].strip())
