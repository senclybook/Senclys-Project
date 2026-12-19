"""Read-only check of a Sencly instance. No installs, saves, network or backups.

python -B preflight.py INSTANCE [--lock mods.lock.json]
0 = recognized 70/78 or a supported profile from 96 through 150 with matching markers; 2 = stop. Passing does not
identify a disposable copy or prove game compatibility. Never overwrite a live
instance. With --lock, check four industrial mods and the four pinned team dependencies.
The current client also checks Athena, GeckoLib, Potentials and external Stellaris with --lock.
The normalized industry script must match the detected core generation.
The current assembly update also verifies all three changed recipe scripts.
Unknown legacy scripts warn only on 70-task profiles.
"""
import argparse
import hashlib
import json
import re
import sys
from pathlib import Path
from zipfile import ZipFile, BadZipFile

try:
    import tomllib
except ImportError:  # Python 3.10, no downloads required.
    tomllib = None

VERSIONS = {"create": "6.0.6", "kubejs": "2101.7.1-build.181",
            "rhino": "2101.2.7-build.81", "oritech": "1.2.14"}
# Required by the current client. Older profiles predate the external space integration.
CURRENT_CLIENT = {"athena": "4.0.6", "geckolib": "4.9.6",
                  "potentials": "0.7.1", "stellaris": "1.4.25"}
TEAM_LOCK = {
    "ftbteams": "f1a3efab1b1fa19f08fb9f9d614ca3665649e43a9eb8072b3cc5223e945c1ca1",
    "ftbquests": "fa3b2c45610c562f44b1f24449e9c06e24f09a43bcc2ac8ac8606481c281c534",
    "ftblibrary": "b3c2c77dca9401bc1d38ca47c63472d4da784f8ff2685c900fc4e883cd230b27",
    "architectury": "5ec578f814e8cca87aeffa6e424032e78d9ea5ea6b603dd834c2dc13c31141ee",
}
BASE = {f"52{100*i+n:014d}" for i, count in enumerate((19, 5, 5, 5, 5, 8, 6))
        for n in range(1, count+1)} | {f"62{n:014d}" for n in range(1, 18)}
NEW = BASE | {f"52{n:014d}" for n in range(801, 809)}
CURRENT = NEW | {f"52{n:014d}" for n in range(809, 819)} | {f"52{n:014d}" for n in range(901, 909)}
FREIGHT = CURRENT | {f"52{n:014d}" for n in range(819, 823)}
# v0.4 GTNH ladder: 100 freight tasks + optional chapter "专题五 · 零件阶梯与终局" (10).
LADDER = FREIGHT | {f"52{n:014d}" for n in range(1001, 1011)}
# v0.4 dyson era: + mainline chapter 5 (quests 1101..1111).
DYSON = LADDER | {f"52{n:014d}" for n in range(1101, 1112)}
# v0.4 six-matrix mainline: chapter openings 1121..1125 (blue/red/yellow/purple/green checkpoints).
MATRIX6 = DYSON | {f"52{n:014d}" for n in range(1121, 1126)}
DEFENSE = FREIGHT | {f"52{n:014d}" for n in range(911, 914)}
STATION = "plan/sencly/SenclyHooks$Station.class"
SENTRY = "plan/sencly/outpost/ArcSentry.class"
RELAY = "plan/sencly/outpost/Relay$Station.class"
CONSOLE = "plan/sencly/outpost/CommandScreen.class"
INDUSTRY = MATRIX6 | DEFENSE | {f"52{n:014d}" for n in range(1201, 1222)}
SUPPORTED = (96, 100, 103, 110, 121, 126, 150)
RECEIPT = "plan/sencly/FreightReceipt.class"
OUTCROP = "plan/sencly/stellaris/TitaniumOutcrop.class"
GUIDE = "plan/sencly/OpeningGuide.class"
RESEARCH = "plan/sencly/research/Research.class"
ASSEMBLY = "plan/sencly/AssemblyRecipe.class"
META = "META-INF/neoforge.mods.toml"


SCRIPT = Path("kubejs/server_scripts/sencly_industry.js")
# 722de3b expands Rhino object properties and corrects belt/splitter batch outputs.
FIXED_JS = "475c0ab53fcbd29199c9b599f2be6b20b81641488284df56c62701ce3c7c95c5"
OLD_JS = "2142da647c3c3bf51d946d1c76990056f6479bb5a4bb2e00539a2556ee6b2498"


# New core and recipe scripts must be upgraded together. Text hash ignores BOM and CRLF.
LADDER_SCRIPTS = {
    Path("kubejs/server_scripts/sencly_industry.js"): "91a873b6ac286b5e92f66ddaf03851bafdb3af579a2341c81f11abba1bed22fb",
    Path("kubejs/server_scripts/sencly_early_parts.js"): "292cb044fbad9c3cd28969b1465a6ced63880712102f2466b255ae2f649ddcac",
    Path("kubejs/server_scripts/sencly_stellaris_compat.js"): "c02232512b7c5399478f808f94e8fb1f3ecb6a437d8723678bd448ed65191268",
}


EARLY_SCRIPTS = {
    Path("kubejs/server_scripts/sencly_industry.js"): "eb6dc356103499c8035566c57c371db7628a618feacbc0dc5ae16d9d1609e235",
    Path("kubejs/server_scripts/sencly_early_parts.js"): "292cb044fbad9c3cd28969b1465a6ced63880712102f2466b255ae2f649ddcac",
    Path("kubejs/server_scripts/sencly_stellaris_compat.js"): "c02232512b7c5399478f808f94e8fb1f3ecb6a437d8723678bd448ed65191268",
}


ASSEMBLY_SCRIPTS = {
    Path("kubejs/server_scripts/sencly_industry.js"): "395a22e54b2904a5a45fac45739823a44757090d372a7c8b062b352a7e6e2a8b",
    Path("kubejs/server_scripts/sencly_early_parts.js"): "d126d350e6e06dba95ad9fcb231a7d6d67ff52f199ea6ee92cc398aa06784e94",
    Path("kubejs/server_scripts/sencly_stellaris_compat.js"): "c02232512b7c5399478f808f94e8fb1f3ecb6a437d8723678bd448ed65191268",
}


def normalized_digest(path):
    return hashlib.sha256(path.read_text(encoding="utf-8-sig").strip().encode("utf-8")).hexdigest()


def check_script(root, count, assembly=False):
    try:
        digest = normalized_digest(root / SCRIPT)
    except FileNotFoundError:
        problem = "缺失"
    except UnicodeDecodeError:
        problem = "非 UTF-8，无法核验"
    else:
        if assembly or digest in {profile[SCRIPT] for profile in (EARLY_SCRIPTS, LADDER_SCRIPTS, ASSEMBLY_SCRIPTS)}:
            if count not in SUPPORTED or not assembly:
                raise ValueError("装配台新版脚本须搭配 匹配的 96 至 150 任务版与新版核心。不要混装")
            scripts = ASSEMBLY_SCRIPTS if count == 150 else LADDER_SCRIPTS if count >= 110 else EARLY_SCRIPTS
            for path, expected in scripts.items():
                try:
                    valid = normalized_digest(root / path) == expected
                except (OSError, UnicodeError):
                    valid = False
                if not valid:
                    raise ValueError(f"{path} 与新版装配台核心不匹配。不要混装")
            return
        if digest == FIXED_JS:
            return
        problem = ("旧版 f80c7cf，缺少 Rhino 和批量配方修复" if digest == OLD_JS
                   else "自定义或未知版本，无法核验，请保留原文件并比对差异")
    reason = f"{SCRIPT}：{problem}"
    if count in (78, *SUPPORTED) or assembly:
        raise ValueError(reason + "。请核对整套客户端版本")
    print(f"警告：{reason}。升级副本时请核对并同步对应脚本。", file=sys.stderr)


def definitions(text):
    if tomllib:
        return tomllib.loads(text).get("mods", [])
    # 3.10 fallback for this pack's literal [[mods]] headers only. Never
    # include [[dependencies.*]] or section-like lines in descriptions.
    text = re.sub(r"(?s)(\"\"\"|''').*?\1", '""', text)
    result = []
    current = None
    for line in text.splitlines():
        if line.lstrip().startswith("["):
            current = None
            if re.fullmatch(r"\s*\[\[\s*mods\s*\]\]\s*(?:#.*)?", line):
                current = {}
                result.append(current)
        elif current is not None:
            pair = re.fullmatch(r"""\s*(modId|version)\s*=\s*(["'])(.*?)\2\s*(?:#.*)?""", line)
            if pair:
                current[pair[1]] = pair[3]
    return result


def classify(root):
    chapters = root / "config/ftbquests/quests/chapters"
    ids = []
    for path in chapters.rglob("*.snbt"):
        text = path.read_text(encoding="utf-8-sig")
        if "first_flight" in path.name.lower() or "first_flight" in text.lower():
            raise ValueError("first_flight 首航分支（75 任务或混合版本）：请保留原实例，不可覆盖")
        ids.extend(re.findall(r'^\s*id:\s*"([56]2[0-9A-F]{14})"', text, re.M))
    if len(ids) == 75:
        raise ValueError("75 任务，可能是首航分支：不可覆盖")
    if len(ids) != len(set(ids)) or set(ids) not in (BASE, NEW, CURRENT, FREIGHT, LADDER, DYSON, MATRIX6, DEFENSE, INDUSTRY):
        raise ValueError(f"任务结构不明或重复（识别到 {len(ids)} 个编号）：不可覆盖")
    return len(ids)


def warn_tech_key(root):
    # Manual installs can inherit vanilla chat=T, unlike the staged pack.
    bindings = {"key_key.chat": "key.keyboard.t", "key_key.sencly.tech_tree": "key.keyboard.t"}
    try:
        with (root / "options.txt").open(encoding="utf-8-sig") as options:
            for line in options:
                key, sep, value = line.strip().partition(":")
                if sep and key in bindings:
                    # Last entry wins. Preserve NeoForge's optional :MODIFIER.
                    bindings[key] = value.strip().lower().removesuffix(":none")
    except FileNotFoundError:
        pass
    except (OSError, UnicodeError):
        print("提示：无法读取 options.txt，请在按键绑定中核对聊天与科技树。", file=sys.stderr)
        return
    chat, tech = bindings.values()
    if chat == tech and tech and tech.partition(":")[0] != "key.keyboard.unknown":
        print("提示：聊天与科技树按键相同，可能只打开聊天。客户端可在「选项 → 控制 → 按键绑定」"
              "将打开聊天设为 Enter、科技树设为 T，或选两个不同的空闲键。"
              "也可右键研究模式的矩阵研究站打开科技树。", file=sys.stderr)


def check(root, lock=None):
    count = classify(root)
    versions = VERSIONS.copy()
    if lock:
        versions.update({'ftbteams': '2101.1.4', 'ftbquests': '2101.1.16', 'ftblibrary': '2101.1.21', 'architectury': '13.0.8'})
        if count in SUPPORTED:
            versions.update(CURRENT_CLIENT)
    found = {}
    for jar in sorted((root / "mods").iterdir()):
        if not jar.is_file() or jar.suffix.lower() != ".jar":
            continue
        with ZipFile(jar) as z:
            if META not in z.namelist():
                continue
            for mod in definitions(z.read(META).decode("utf-8-sig")):
                key = mod["modId"]
                if key not in (*versions, "sencly", "sencly_arrival", "sencly_outpost", "sencly_stellaris"):
                    continue
                if key in found:
                    raise ValueError(f"{key} 重复：{found[key][0].name}、{jar.name}")
                found[key] = (jar, mod.get("version"), GUIDE in z.namelist(), RESEARCH in z.namelist(), ASSEMBLY in z.namelist())
    required = {"sencly", *versions}
    # The 96/100-task profile contains first-flight tasks targeting this module's item IDs.
    if count in SUPPORTED:
        required.add("sencly_stellaris")
    if count in (103, 150):
        required.add("sencly_outpost")
    missing = required - found.keys()
    if missing:
        raise ValueError("缺少模组：" + ", ".join(sorted(missing)))
    core, _, guide, research, assembly = found["sencly"]
    if not research or guide != (count in (78, *SUPPORTED)):
        raise ValueError(f"{count} 任务与 {core.name} 不匹配：Research={research}, OpeningGuide={guide}")
    hashes = json.loads(lock.read_text(encoding="utf-8-sig")) if lock else None
    for key, expected in versions.items():
        jar, actual, *_ = found[key]
        if actual != expected:
            raise ValueError(f"{jar.name}：{key} 应为 {expected}，实际 {actual}")
        if lock:
            if key in TEAM_LOCK and hashes[key]["sha256"] != TEAM_LOCK[key]:
                raise ValueError(f"{key} 锁文件不是本候选版本，请保留原实例")
            digest = hashlib.sha256()
            with jar.open("rb") as stream:
                for chunk in iter(lambda: stream.read(1024*1024), b""):
                    digest.update(chunk)
            if digest.hexdigest() != hashes[key]["sha256"]:
                raise ValueError(f"{jar.name}：{key} SHA-256 不符")
    if count in (100, 103, 110, 121, 126, 150):
        if not assembly:
            raise ValueError(f"{count} 任务需要装配台核心。不要混装")
        for mod, marker in (("sencly", RECEIPT), ("sencly_stellaris", OUTCROP)):
            with ZipFile(found[mod][0]) as jar:
                if marker not in jar.namelist():
                    raise ValueError(f"{count} 任务需要配套的异星采运版 {mod}。不要混装")
    if count in (103, 150):
        with ZipFile(core) as jar:
            if STATION not in jar.namelist():
                raise ValueError(f"{count} 任务需要支持航路基站的核心。不要混装")
        with ZipFile(found["sencly_outpost"][0]) as jar:
            if not {SENTRY, RELAY, CONSOLE}.issubset(jar.namelist()):
                raise ValueError(f"{count} 任务需要配套的星潮防线版 sencly_outpost。不要混装")
    check_script(root, count, assembly)
    if count in SUPPORTED:
        warn_tech_key(root)
    if count == 150:
        with ZipFile(core) as jar:
            if not {"plan/sencly/Fabricator.class", "plan/sencly/ProductionParts.class"}.issubset(jar.namelist()):
                raise ValueError("150 任务需要配套的六阶工业核心")
        return "150 任务 · 六阶工业与星潮防线"
    if count == 103:
        return "103 任务 · 星潮防线版"
    if count == 126:
        return "126 任务 · 六色矩阵版"
    if count == 121:
        return "121 任务 · 戴森球纪元版"
    if count == 110:
        return "110 任务 · GTNH 阶梯版"
    if count == 100:
        return "100 任务 · 异星采运版"
    return "70 任务 · 旧科研版" if count == 70 else "78 任务 · 重制版" if count == 78 else "96 任务 · 装配整理版" if assembly else "96 任务 · 主线专题版"


def main():
    parser = argparse.ArgumentParser(description="只读预检，不修改实例。无法区分正式实例和副本。")
    parser.add_argument("instance", type=Path, help="包含 mods 和 config 的目录")
    parser.add_argument("--lock", type=Path, help="用指定的 mods.lock.json 校验客户端依赖 SHA-256（150 任务版 12 项，70/78 任务版 8 项）")
    args = parser.parse_args()
    try:
        label = check(args.instance, args.lock)
    except (OSError, ValueError, BadZipFile, KeyError, TypeError, RuntimeError) as error:
        print(f"停止，其他版本请保留原实例，不要覆盖：{error}", file=sys.stderr)
        return 2
    print(f"{label}。只读检查通过（{'版本及哈希' if args.lock else '版本标记，未核对依赖哈希'}），不代表这是副本。")
    return 0


if __name__ == "__main__":
    sys.exit(main())
