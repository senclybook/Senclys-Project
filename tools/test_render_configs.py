"""Offline checks for the 1.21.1 client renderers and their shipped configuration."""
import json
from pathlib import Path
import re
import tomllib
import unittest


ROOT = Path(__file__).resolve().parents[1]
CONFIG = ROOT / "pack/config"
MODERN = CONFIG / "ModernUI"
BLOCK, ENTITY = "BLOCK_ENTITY_TYPE", "ENTITY_TYPE"

# A bare constant (e.g. ArcSentry.ID) is resolved in the class declaring the register.
NAME = r'("[a-z0-9_./-]+"|\w+)'
REGISTRY = re.compile(
    r'\b(\w+)\s*=\s*DeferredRegister\.create\(\s*Registries\.(BLOCK_ENTITY_TYPE|ENTITY_TYPE)\s*,\s*'
    + NAME + r'\s*\)')
ENTRY = re.compile(
    r'\b(\w+)\s*=\s*(?:(\w+)\.)?(\w+)\.register\(\s*' + NAME
    + r'\s*,\s*\(\s*\)\s*->\s*(BlockEntityType|EntityType)\.Builder\b')
BINDING = re.compile(r'\bregister(BlockEntity|Entity)Renderer\(\s*(\w+)\.(\w+)\.get\(\)\s*,')


def resolve(source, value):
    if value.startswith('"'):
        return value.strip('"')
    constant = re.search(r'\bString\s+' + re.escape(value) + r'\s*=\s*"([a-z0-9_./-]+)"', source)
    if not constant:
        raise AssertionError(f"Unresolved registry constant {value}")
    return constant[1]


def renderer_ids():
    """Follow renderer -> holder -> DeferredRegister, including cross-class registrations."""
    registers, entries, bindings = {}, {}, {BLOCK: set(), ENTITY: set()}
    pending = []
    for base in (ROOT / "src/main/java", *(ROOT / "modules").glob("*/src/main/java")):
        for path in base.rglob("*.java"):
            source = path.read_text(encoding="utf-8")
            if "EntityType" not in source and "Renderer(" not in source:
                continue
            # Ignore commented registrations and preserve strings that contain URL slashes.
            source = re.sub(r'"(?:\\.|[^"\\])*"|//[^\n]*|/\*.*?\*/',
                            lambda m: m[0] if m[0].startswith('"') else ' ', source, flags=re.S)
            for field, kind, namespace in REGISTRY.findall(source):
                registers[path.stem, field] = kind, resolve(source, namespace)
            for field, owner, register, key, builder in ENTRY.findall(source):
                pending.append(((path.stem, field), (owner or path.stem, register), resolve(source, key), builder))
            for target, owner, field in BINDING.findall(source):
                bindings[BLOCK if target == "BlockEntity" else ENTITY].add((owner, field))
    for holder, register, key, builder in pending:
        kind, namespace = registers[register]
        if (kind == BLOCK) != (builder == "BlockEntityType"):
            raise AssertionError(f"Registry mismatch for {holder}")
        entries[holder] = kind, f"{namespace}:{key}"
    return entries, bindings


def strict_object(pairs):
    obj = dict(pairs)
    if len(obj) != len(pairs):
        raise ValueError("Duplicate JSON configuration key")
    return obj


def config_json(name):
    def invalid(token):
        raise ValueError(f"{name}: invalid JSON number {token}")
    return json.loads((CONFIG / name).read_bytes(), object_pairs_hook=strict_object, parse_constant=invalid)


class RenderConfigs(unittest.TestCase):
    def test_registered_renderers(self):
        cfg = config_json("entityculling.json")
        entries, bindings = renderer_ids()
        # Fail even if a crucial renderer and its whitelist entry both disappear.
        self.assertLessEqual({("Substation", "TYPE"), ("LogisticsTower", "TYPE"),
                              ("DefenseTurrets", "SHIELD_TYPE")}, bindings[BLOCK])
        self.assertIn(("StarshipEntity", "TYPE"), bindings[ENTITY])
        # The laser and mortar have separate block entity types and world effects.
        bindings[BLOCK].update({("DefenseTurrets", "LASER_TYPE"), ("DefenseTurrets", "MORTAR_TYPE")})
        for field, kind in (("blockEntityWhitelist", BLOCK), ("entityWhitelist", ENTITY),
                            ("tickCullingWhitelist", ENTITY)):
            with self.subTest(field=field):
                values = cfg[field]
                self.assertIsInstance(values, list)
                self.assertEqual(len(values), len(set(values)), "Duplicate whitelist entry")
                known = {key for domain, key in entries.values() if domain == kind}
                actual = {key for key in values if key.startswith("sencly")}
                self.assertLessEqual(actual, known)
                self.assertEqual({(kind, key) for key in actual}, {entries[b] for b in bindings[kind]})

    def test_culling_stays_selective(self):
        cfg = config_json("entityculling.json")
        self.assertEqual(cfg["configVersion"], 9)
        self.assertIs(cfg["tickCulling"], True)
        self.assertIs(cfg["safeMode"], True)
        self.assertIs(cfg["skipBlockEntityCulling"], False)
        self.assertIs(cfg["skipEntityCulling"], False)
        self.assertIs(cfg["blockEntityFrustumCulling"], True)
        self.assertIs(cfg["forceDisplayCulling"], False)
        self.assertEqual(cfg["tracingDistance"], 128)
        # 1.12.3 replaces each default set when reading JSON. Do not drop its original entries.
        def defaults(field):
            return {v for v in cfg[field] if not v.startswith("sencly")}

        self.assertEqual(defaults("blockEntityWhitelist"), {
            "betterend:eternal_pedestal", "botania:falling_star", "botania:flame_ring", "botania:magic_missile",
            "create:hose_pulley", "create:rope_pulley", "minecraft:beacon"})
        self.assertEqual(defaults("entityWhitelist"), {"botania:mana_burst", "drg_flares:drg_flares", "quark:soul_bead"})
        vanilla = {"block_display", "boat", "firework_rocket", "item_display", "text_display", "bamboo_raft",
                   "bamboo_chest_raft"}
        for wood in ("acacia", "birch", "cherry", "dark_oak", "jungle", "mangrove", "oak", "pale_oak", "spruce"):
            vanilla.update({wood + "_boat", wood + "_chest_boat"})
        self.assertEqual(defaults("tickCullingWhitelist"), {"minecraft:" + key for key in vanilla} | {
            "alexscaves:gum_worm", "alexscaves:gum_worm_segment", "avm_staff:campfire_flame",
            "cinematiccataclysm:ancient_remnant_cutscene", "cinematiccataclysm:ignis_cutscene",
            "cinematiccataclysm:leviathan_cutscene", "cinematiccataclysm:maledictus_cutscene",
            "cinematiccataclysm:scylla_cutscene", "create:carriage_contraption", "create:contraption",
            "create:gantry_contraption", "create:stationary_contraption", "createbigcannons:cannon_carriage",
            "createbigcannons:pitch_contraption", "drg_flares:drg_flare", "drg_flares:drg_flares",
            "mts:builder_existing", "mts:builder_rendering", "mts:builder_seat", "voidscape:corrupted_pawn"})

    def test_immediately_fast(self):
        cfg = config_json("immediatelyfast.json")
        for key in ("font_atlas_resizing", "fast_text_lookup", "experimental_screen_batching",
                    "experimental_sign_text_buffering", "experimental_disable_error_checking",
                    "experimental_disable_resource_pack_conflict_handling",
                    "debug_only_and_not_recommended_disable_mod_conflict_handling",
                    "debug_only_and_not_recommended_disable_hardware_conflict_handling"):
            self.assertIs(cfg[key], False, key)
        for key in ("hud_batching", "map_atlas_generation", "fast_buffer_upload"):
            self.assertIs(cfg[key], True, key)

    def test_modern_ui(self):
        with (MODERN / "client.toml").open("rb") as file:
            client = tomllib.load(file)
        with (MODERN / "text.toml").open("rb") as file:
            text = tomllib.load(file)["text"]
        screen = client["screen"]
        for key in ("blurEffect", "additionalBlurEffect", "overrideVanillaBlur"):
            self.assertIs(screen[key], False, key)
        self.assertEqual(screen["blurRadius"], 0)
        self.assertNotIn("blurWithBackground", screen)
        self.assertNotIn("windowMode", screen)
        self.assertEqual(client["general"]["windowMode"], "NORMAL")
        self.assertIs(client["general"]["ding"], False)
        self.assertIs(client["tooltip"]["enable"], False)
        self.assertEqual(client["view"]["fontScale"], 1.0)
        font = client["font"]
        self.assertEqual(font["firstFontFamily"], "Microsoft YaHei UI")
        self.assertEqual(font["fallbackFontFamilyList"][:3], ["Microsoft YaHei", "Noto Sans CJK SC", "SansSerif"])
        self.assertEqual((text["baseFontSize"], text["baselineShift"]), (8.0, 7.0))
        self.assertIs(text["useTextShadersInWorld"], False)
        self.assertIs(text["fixedResolution"], False)
        for key in ("linearMetrics", "antiAliasing", "computeDeviceFontSize", "allowSDFTextIn2D"):
            self.assertIs(text[key], True, key)

    def test_iris_and_sencly_aero_shaderpack(self):
        iris_cfg = (CONFIG / "iris.properties").read_text(encoding="utf-8")
        self.assertIn("shaderPack=Sencly-Aero-Shaders", iris_cfg)
        self.assertIn("enableShaders=true", iris_cfg)
        self.assertIn("allowUnknownShaders=true", iris_cfg)

        shaders = ROOT / "pack/shaderpacks/Sencly-Aero-Shaders/shaders"
        self.assertTrue((shaders / "shaders.properties").is_file())
        self.assertTrue((shaders / "lang/zh_CN.lang").is_file())
        self.assertFalse((shaders / "lang/en_US.lang").exists())

        # Iris JCPP PropertiesPreprocessor rejects non-ASCII bytes in .properties files.
        for prop_name in ("shaders.properties", "dimension.properties", "block.properties"):
            raw = (shaders / prop_name).read_bytes()
            self.assertTrue(all(b < 128 for b in raw), f"{prop_name} must stay pure ASCII for Iris JCPP")

        dim_props = (shaders / "dimension.properties").read_text(encoding="utf-8")
        self.assertIn("sencly_stellaris:star_space", dim_props)
        for slot in range(1, 15):
            self.assertIn(f"sencly_stellaris:world_{slot}", dim_props)

        block_props = (shaders / "block.properties").read_text(encoding="utf-8")
        for token in ("minecraft:water", "sencly:machine_casing", "sencly:berth_deck",
                      "sencly:singularity_ring", "sencly:space_elevator", "sencly:matrix_lab"):
            self.assertIn(token, block_props)

        include_re = re.compile(r'^\s*#include\s+"(/[^"]+)"', re.M)
        checked = 0
        for world in ("world0", "world-1", "world1", "world10", "world11"):
            folder = shaders / world
            self.assertTrue((folder / "deferred.fsh").is_file(), world)
            self.assertTrue((folder / "final.fsh").is_file(), world)
            for src in list(folder.glob("*.vsh")) + list(folder.glob("*.fsh")):
                text = src.read_text(encoding="utf-8")
                self.assertTrue(text.startswith("#version 330 compatibility"), str(src))
                for inc in include_re.findall(text):
                    self.assertTrue((shaders / inc.lstrip("/")).is_file(), f"{src} -> {inc}")
                    checked += 1
        for folder in (shaders / "program", shaders / "lib"):
            for src in folder.glob("*.glsl"):
                text = src.read_text(encoding="utf-8")
                for inc in include_re.findall(text):
                    self.assertTrue((shaders / inc.lstrip("/")).is_file(), f"{src} -> {inc}")
                    checked += 1
        self.assertGreaterEqual(checked, 200)

    def test_sencly_aero_shaders_2_0_options_lang_and_integrity(self):
        shaders = ROOT / "pack/shaderpacks/Sencly-Aero-Shaders/shaders"
        settings_src = (shaders / "lib/settings.glsl").read_text(encoding="utf-8")
        props_src = (shaders / "shaders.properties").read_text(encoding="utf-8")
        lang_bytes = (shaders / "lang/zh_CN.lang").read_bytes()
        self.assertFalse(lang_bytes.startswith(b"\xef\xbb\xbf"), "zh_CN.lang must be UTF-8 without BOM")
        lang_src = lang_bytes.decode("utf-8")

        # Parse all options and allowed values from lib/settings.glsl.
        defined_opts = {}
        for line in settings_src.splitlines():
            m = re.match(r'^\s*#define\s+([A-Z0-9_]+)(?:\s+([^\s/]+))?(?:\s*//\s*\[([^\]]+)\])?', line)
            if m:
                name, default, values = m.groups()
                defined_opts[name] = (default, values.split() if values else None)
                continue
            m = re.match(r'^\s*const\s+\w+\s+(\w+)\s*=\s*([^;]+);\s*(?://\s*\[([^\]]+)\])?', line)
            if m:
                name, default, values = m.groups()
                defined_opts[name] = (default.strip(), values.split() if values else None)

        required_2_0_defines = (
            "WATER_SSR", "WATER_CAUSTICS", "CLOUD_SHADOWS",
            "GODRAYS_ENABLED", "GODRAYS_STRENGTH", "WETNESS_PUDDLES", "HANDHELD_LIGHT",
        )
        for key in required_2_0_defines:
            self.assertIn(key, defined_opts, f"Missing Shader 2.0 define in lib/settings.glsl: {key}")

        # Parse shaders.properties profiles and screens.
        props = {}
        for line in props_src.splitlines():
            line = line.strip()
            if not line or line.startswith("#") or "=" not in line:
                continue
            k, v = line.split("=", 1)
            props[k.strip()] = v.strip()

        def parse_profile(name):
            entries = {}
            for tok in props[f"profile.{name}"].split():
                k, v = tok.split("=", 1)
                entries[k] = v
                self.assertIn(k, defined_opts, f"profile.{name} references undefined option {k}")
                _, allowed = defined_opts[k]
                if allowed is not None:
                    self.assertIn(v, allowed, f"profile.{name} sets {k}={v} outside {allowed}")
            return entries

        low = parse_profile("LOW")
        med = parse_profile("MEDIUM")
        high = parse_profile("HIGH")

        self.assertEqual(low["WATER_SSR"], "false")
        self.assertEqual(low["WATER_CAUSTICS"], "true")
        self.assertEqual(low["CLOUD_SHADOWS"], "false")
        self.assertEqual(low["GODRAYS_ENABLED"], "false")
        self.assertEqual(low["WETNESS_PUDDLES"], "false")
        self.assertEqual(low["HANDHELD_LIGHT"], "true")
        for prof in (med, high):
            for key in ("WATER_SSR", "WATER_CAUSTICS", "CLOUD_SHADOWS",
                        "GODRAYS_ENABLED", "WETNESS_PUDDLES", "HANDHELD_LIGHT"):
                self.assertEqual(prof[key], "true", f"{key} must be true on MEDIUM/HIGH")

        # Parse zh_CN.lang keys and ensure every profile, screen, and screen option has Simplified Chinese UI text.
        lang = {}
        for line in lang_src.splitlines():
            line = line.strip()
            if not line or line.startswith("#") or "=" not in line:
                continue
            k, v = line.split("=", 1)
            lang[k.strip()] = v.strip()

        for p in ("LOW", "MEDIUM", "HIGH"):
            self.assertIn(f"profile.{p}", lang)
        screens = re.findall(r'\[([A-Z0-9_]+)\]', props["screen"])
        self.assertGreaterEqual(len(screens), 4)
        for scr in screens:
            self.assertIn(f"screen.{scr}", props, f"Missing screen.{scr} in shaders.properties")
            self.assertIn(f"screen.{scr}", lang, f"Missing Chinese label screen.{scr} in zh_CN.lang")
            for opt in props[f"screen.{scr}"].split():
                self.assertIn(opt, defined_opts, f"screen.{scr} option {opt} missing in settings.glsl")
                self.assertIn(f"option.{opt}", lang, f"Missing zh_CN.lang label for {opt}")
                self.assertIn(f"option.{opt}.comment", lang, f"Missing zh_CN.lang tooltip for {opt}")
                self.assertTrue(any("\u4e00" <= ch <= "\u9fff" for ch in lang[f"option.{opt}"]),
                                f"option.{opt} should have Chinese text")

        # Verify core Shader 2.0 implementations are wired in their target shaders.
        water_lib = (shaders / "lib/water.glsl").read_text(encoding="utf-8")
        self.assertIn("computeRainRippleGrad(", water_lib)
        self.assertIn("evalWaterCaustics(", water_lib)

        clouds_lib = (shaders / "lib/clouds.glsl").read_text(encoding="utf-8")
        self.assertIn("cloudWeatherAt(", clouds_lib)
        self.assertIn("evalCloudShadow(", clouds_lib)
        self.assertIn("evalExoAtmosphereWisps(", clouds_lib)

        water_fsh = (shaders / "program/gbuffers_water.fsh.glsl").read_text(encoding="utf-8")
        for sym in ("traceWaterSSR", "colortex6", "depthtex1", "WATER_SSR", "WATER_CAUSTICS", "WORLD_EXOPLANET"):
            self.assertIn(sym, water_fsh)

        deferred_fsh = (shaders / "program/deferred.fsh.glsl").read_text(encoding="utf-8")
        for sym in ("evalCloudShadow", "WETNESS_PUDDLES", "HANDHELD_LIGHT",
                    "heldBlockLightValue", "heldBlockLightValue2",
                    "analyzeExoAtmosphere", "evalExoAtmosphereWisps",
                    "uniform int biome_precipitation;", "biome_precipitation == 1", "rainWet"):
            self.assertIn(sym, deferred_fsh)
        # Dry-weather puddle guard: never gate puddles or ceramic wet gloss directly on raw Iris wetness.
        self.assertNotIn("wetness > 0.01", deferred_fsh)
        self.assertNotIn("wetBoost = wetness", deferred_fsh)
        self.assertIn("rainWet > 0.01", deferred_fsh)
        self.assertIn("wetBoost = rainWet", deferred_fsh)
        self.assertIn("const float wetnessHalflife = 35.0;", settings_src)

        composite_fsh = (shaders / "program/composite.fsh.glsl").read_text(encoding="utf-8")
        for sym in ("GODRAYS_ENABLED", "GODRAYS_STRENGTH", "depthtex0"):
            self.assertIn(sym, composite_fsh)

        # Static syntax hygiene across all GLSL sources: balanced #if/#endif, braces, and parentheses.
        for src in list((shaders / "lib").glob("*.glsl")) + list((shaders / "program").glob("*.glsl")):
            text = src.read_text(encoding="utf-8")
            stripped = re.sub(r'//[^\n]*|/\*.*?\*/', '', text, flags=re.S)
            if_depth = 0
            for line in stripped.splitlines():
                s = line.strip()
                if re.match(r'^#\s*if(?:def|ndef)?\b', s):
                    if_depth += 1
                elif re.match(r'^#\s*endif\b', s):
                    if_depth -= 1
                    self.assertGreaterEqual(if_depth, 0, f"Unmatched #endif in {src}")
            self.assertEqual(if_depth, 0, f"Unclosed #if/#ifdef block in {src}")
            self.assertEqual(stripped.count("{"), stripped.count("}"), f"Unbalanced braces in {src}")
            self.assertEqual(stripped.count("("), stripped.count(")"), f"Unbalanced parens in {src}")


if __name__ == "__main__":
    unittest.main()
