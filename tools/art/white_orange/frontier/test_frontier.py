"""Offline topology, namespace, archive and PCL transaction regression cases."""
from __future__ import annotations

from io import BytesIO
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
from zipfile import ZipFile

import front_art as art
import pcl_art as pcl


class ModelTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.files, cls.details = art.render()
        cls.geometry = {key: json.loads(cls.files[art.PREFIX+"models/block/"+key+".json"])
                        for key in art.MODELS}

    def test_all_surfaces_are_local_and_visible(self):
        self.assertEqual(set(self.geometry),set(art.MODELS))
        for name, model in self.geometry.items():
            self.assertLessEqual(self.details[name]["faces"],250)
            self.assertGreater(self.details[name]["faces"],50)
            for box in model["elements"]:
                self.assertTrue(all(0 <= a < b <= 16 for a,b in zip(box["from"],box["to"])))
                self.assertTrue(box["faces"])
                for face in box["faces"].values():
                    sprite = model["textures"][face["texture"][1:]]
                    self.assertTrue(sprite.startswith(art.FRONT))
                    tile = self.files[art.PREFIX+"textures/"+sprite.split(":")[1]+".png"]
                    self.assertEqual(tile[16:24],b"\x00\x00\x00\x10"*2)
                    u,v,x,y = face["uv"]
                    self.assertTrue(0 <= u < x <= 16 and 0 <= v < y <= 16)
        self.assertEqual([k for k in self.files if "/blockstates/" in k],
                         [art.PREFIX+"blockstates/relay.json"])

    def test_unlit_silhouettes_are_unique_from_the_front_and_side(self):
        states = json.loads(self.files[art.PREFIX+"blockstates/relay.json"])["variants"]
        for axis in (0,2):
            masks = set()
            for i, name in enumerate(art.ROLES):
                self.assertEqual(states[f"role={i}"]["model"],art.STOCK+name)
                mask = set()
                for e in self.geometry[name]["elements"]:
                    a,b = e["from"],e["to"]
                    mask.update((x,y) for x in range(round(2*a[axis]),round(2*b[axis]))
                                for y in range(round(2*a[1]),round(2*b[1])))
                masks.add(frozenset(mask))
            self.assertEqual(len(masks),4)

    def test_inventory_has_whole_turret_and_world_retains_independent_rotor(self):
        mount = self.geometry["arc_sentry"]["elements"]
        head = self.geometry["sentry_head"]["elements"]
        self.assertEqual(max(s["to"][1] for s in mount),9)
        self.assertEqual(min(s["from"][1] for s in head),9)
        item = json.loads(self.files[art.PREFIX+"models/item/arc_sentry.json"])
        self.assertEqual(item["elements"],mount + head)
        for name in set(art.BLOCKS)-{"arc_sentry"}:
            self.assertEqual(json.loads(self.files[art.PREFIX+"models/item/"+name+".json"]),
                             {"parent":art.STOCK+name})

    def test_clear_bore_and_beam_at_the_actual_emitter_plane(self):
        for element in self.geometry["mortar_silo"]["elements"]:
            a,b = element["from"],element["to"]
            if b[1] > 3:
                self.assertFalse(a[0] < 8 < b[0] and a[2] < 8 < b[2])
        for element in self.geometry["laser_turret"]["elements"]:
            a,b = element["from"],element["to"]
            if a[1] < 13.12 < b[1]:
                self.assertTrue(a[0]>=6 and b[0]<=10 and a[2]>=6 and b[2]<=10)

    def test_stable_concurrent_build_and_no_cross_namespace_entries(self):
        data = art.zip_data(self.files)
        self.assertEqual(data,art.zip_data(art.render()[0]))
        with ZipFile(BytesIO(data)) as packs:
            self.assertIsNone(packs.testzip())
            self.assertEqual(packs.namelist(),sorted(self.files))
            self.assertTrue(all(n=="pack.mcmeta" or n.startswith(art.PREFIX) for n in packs.namelist()))
        with self.assertRaisesRegex(ValueError,"overlapping"):
            art.combine([data,data])
        for name in ("../options.txt","assets/other/art.json","mods/other.jar","assets/sencly/x.class"):
            with self.subTest(name=name),self.assertRaises(ValueError):
                art.combine([art.zip_data({"pack.mcmeta":b"{}",name:b"unexpected"})])


class InstallTest(unittest.TestCase):
    def setUp(self):
        stage = self.enterContext(tempfile.TemporaryDirectory())
        base = Path(stage).resolve()
        self.enterContext(patch.object(pcl,"BACKUPS",base/"backups"))
        self.target = base/"versions"/pcl.PROFILE
        for sub in ("mods", "resourcepacks", "saves/mine"):
            (self.target / sub).mkdir(parents=True)
        self.source = 'lang:zh_cn\r\nresourcePacks:["vanilla","file/自选.zip"]\r\nfoo:true\r\n'.encode()
        self.ops = self.target / "options.txt"
        self.ops.write_bytes(self.source)
        self.save = self.target / "saves/mine/level.dat"
        self.save.write_bytes(b"untouched")
        self.modules = {}
        for name in pcl.MODS:
            (self.target / "mods" / name).write_bytes(name.encode())
            self.modules[name] = pcl.digest(name.encode())
        self.art = {pcl.VIEW:b"presentation",pcl.RESOURCE:b"industry"}

    def apply(self, **kw):
        return pcl.change(self.target,self.art,self.modules,apply=True,**kw)

    def clean(self):
        self.assertEqual(self.save.read_bytes(),b"untouched")
        self.assertEqual(self.ops.read_bytes(),self.source)
        self.assertFalse(any((self.target / k).exists() for k in self.art))
        self.assertEqual(pcl.validate(self.target,self.modules),self.source)

    def test_preview_apply_idempotent_and_revert(self):
        pcl.change(self.target,self.art,self.modules)
        self.clean()
        previous = self.apply()
        self.assertTrue(pcl.installed(self.target,self.art,self.ops.read_bytes()))
        self.assertIsNone(self.apply())
        self.assertEqual(pcl.options(self.ops.read_bytes()),["vanilla","file/自选.zip",pcl.KEY])
        self.apply(restore=previous)
        self.clean()

    def test_no_settings_or_world_are_lost_if_user_changes_packs(self):
        backup = self.apply()
        current = self.ops.read_bytes().replace(b"foo:true",b"foo:false")
        self.ops.write_bytes(pcl.replace(current,[*pcl.options(current),"file/later.zip"]))
        self.apply(restore=backup)
        self.assertEqual(self.save.read_bytes(),b"untouched")
        current = self.ops.read_bytes()
        self.assertEqual(pcl.options(current),["vanilla","file/自选.zip","file/later.zip"])
        self.assertIn(b"foo:false\r\n",current)

    def test_incomplete_and_conflicting_installs_are_never_overwritten(self):
        local = self.target/pcl.VIEW
        local.write_bytes(b"other work")
        with self.assertRaisesRegex(ValueError,"Existing artwork"):
            self.apply()
        self.assertEqual(local.read_bytes(),b"other work")
        self.assertEqual(self.ops.read_bytes(),self.source)
        self.assertFalse((self.target / pcl.RESOURCE).exists())

    def test_rollback_without_distribution_does_not_remove_edited_artwork(self):
        saved = self.apply()
        outputs = {Path(key).name:pcl.digest(data) for key, data in self.art.items()}
        lock = dict(modules=self.modules,outputs=outputs)
        pack = self.target / pcl.RESOURCE
        pack.write_bytes(b'player-edited-pack')
        with self.assertRaisesRegex(ValueError, "Local artwork changed"):
            pcl.rollback_files(self.target, lock)
        self.assertTrue((self.target / pcl.VIEW).is_file())
        self.assertEqual(pack.read_bytes(),b'player-edited-pack')
        pack.write_bytes(self.art[pcl.RESOURCE])
        local = pcl.rollback_files(self.target,lock)
        pcl.change(self.target,local,self.modules,apply=True,restore=saved)
        self.clean()

    def test_wrong_core_refused_even_if_jar_name_matches(self):
        self.modules[pcl.MODS[0]] = "bad"
        with self.assertRaisesRegex(ValueError,"differs"):
            self.apply()
        self.assertFalse((self.target / pcl.VIEW).exists())

    def test_mid_install_failure_restores_first_file_and_settings(self):
        add = pcl.add_once
        def move(a,b):
            if b == self.target / pcl.RESOURCE:
                raise OSError("destination became locked")
            add(a,b)
        with patch.object(pcl,"add_once",side_effect=move),self.assertRaises(OSError):
            self.apply()
        self.clean()

    def test_failed_revert_leaves_the_full_pair(self):
        saved = self.apply()
        move = pcl.add_once
        def fail(source,dest):
            if source == self.target / pcl.RESOURCE:
                raise OSError("busy")
            move(source,dest)
        with patch.object(pcl,"add_once",side_effect=fail),self.assertRaises(OSError):
            self.apply(restore=saved)
        self.assertTrue(pcl.installed(self.target,self.art,self.ops.read_bytes()))

    def test_empty_pack_list_and_unrelated_lines_round_trip(self):
        raw = b"resourcePacks:[]\nother_pref:true\n"
        new = pcl.enabled(raw)
        self.assertEqual(pcl.options(new),["vanilla","mod_resources",pcl.KEY])
        self.assertEqual(pcl.deactivate(new,raw),raw)
        later = new.replace(b"true",b"false")
        self.assertEqual(pcl.deactivate(later,raw),raw.replace(b"true",b"false"))
        with self.assertRaises(ValueError):
            pcl.enabled(raw+raw)


if __name__ == "__main__":
    unittest.main()

