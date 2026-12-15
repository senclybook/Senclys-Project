"""Read-only: run on a disposable, stopped copy before replacing 5139ef8."""
import hashlib
from pathlib import Path
import sys
import re
try:
    import tomllib
except ImportError:
    tomllib = None
from zipfile import ZipFile, BadZipFile

QUEST = 'config/ftbquests/quests/'
CORE = 'mods/sencly-core-0.3.0.jar'
EXPECTED = {
    'config/ftbquests/quests/chapter_groups.snbt': '192f1687f2c245825bc3a97ca4e144a830af4cd1d21cf2de7605715401bc0745',
    'config/ftbquests/quests/chapters/guide.snbt': '352b09a3769419033ad08d3c5ab43607d624e10574c313908b2b5df047940e5e',
    'config/ftbquests/quests/chapters/research.snbt': 'e4531fc4a77a3c5d1625769e561aa2af5a281b2cda61bb20b2b6a49b26d29678',
    'config/ftbquests/quests/chapters/sencly.snbt': '56b0e906d2c20211eed826fcf6183e499a64d19ca52bb8609b68258d12a3a086',
    'config/ftbquests/quests/chapters/stage_expedition.snbt': 'fe3dead67df0c18e9f92d4dca1ccea5a72e4849dd27b287a79757e4351fa965e',
    'config/ftbquests/quests/chapters/stage_logistics.snbt': '9e9e630631a783523af8fc5b51e28025597f01c3ca4a8a4f4fbb284f3e8bbbd7',
    'config/ftbquests/quests/chapters/stage_materials.snbt': 'b8141b27775fa9294caf6c33cc0d70b5e9b2a2538c26f1d921b9a30ec5c0904b',
    'config/ftbquests/quests/chapters/stage_starcore.snbt': '530fc9fbe4ba8571640ae6ff59677b8c1e5f4d8310579a1b8fae712b9bb75004',
    'config/ftbquests/quests/chapters/workshop.snbt': 'a1bd5acc2fcffb0b59f12fdcec40c9d25190407fc7994587187d5d25d92f6602',
    'config/ftbquests/quests/data.snbt': 'd3b24a17e163b52e32d2cca22a3f6365d8cd5a99dedc2edeffc92f52674681b4',
    'config/ftbquests/quests/lang/zh_cn.snbt': '21098ded77424b4ca4ffb77c0b11d4a0e7c6680ab0224545b6d834d2fea7c907',
    'kubejs/server_scripts/sencly_industry.js': '9a5b5a755eeb5e76c7cfafc3821e6edf258822a4d3748419551ed6ab681309ef',
    'mods/sencly-core-0.3.0.jar': '2647e021b414f17c1613b056647dc0b2d3aa5a72d0faaf2866cedeb30ba1e41e',
}

TEAM_LOCK = {
    "ftbteams": "f1a3efab1b1fa19f08fb9f9d614ca3665649e43a9eb8072b3cc5223e945c1ca1",
    "ftbquests": "fa3b2c45610c562f44b1f24449e9c06e24f09a43bcc2ac8ac8606481c281c534",
    "ftblibrary": "b3c2c77dca9401bc1d38ca47c63472d4da784f8ff2685c900fc4e883cd230b27",
    "architectury": "5ec578f814e8cca87aeffa6e424032e78d9ea5ea6b603dd834c2dc13c31141ee",
}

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


def check(root):
    for name, digest in EXPECTED.items():
        path = root / name
        if not path.is_file() or hashlib.sha256(path.read_bytes()).hexdigest() != digest:
            raise ValueError('不匹配，保留原文件：' + name)
    for path in (root / QUEST).rglob('*'):
        if path.suffix.lower() == '.snbt' and path.relative_to(root).as_posix() not in EXPECTED:
            raise ValueError('发现额外任务文件：' + str(path))
    found = set()
    for path in (root / 'mods').iterdir():
        if path.suffix.lower() != '.jar' or path == root / CORE:
            continue
        with ZipFile(path) as z:
            if 'plan/sencly/Sencly.class' in z.namelist() or 'plan/sencly/research/Research.class' in z.namelist():
                raise ValueError('存在额外核心：' + path.name)

            meta = 'META-INF/neoforge.mods.toml'
            if meta not in z.namelist():
                continue
            for mod in definitions(z.read(meta).decode('utf-8-sig')):
                key = mod.get('modId')
                if key == 'sencly':
                    raise ValueError('存在额外核心：' + path.name)
                if key not in TEAM_LOCK:
                    continue
                if key in found:
                    raise ValueError('重复依赖：' + key)
                if hashlib.sha256(path.read_bytes()).hexdigest() != TEAM_LOCK[key]:
                    raise ValueError('依赖与本候选不一致，请保留原实例：' + key)
                found.add(key)
    missing = TEAM_LOCK.keys() - found
    if missing:
        raise ValueError('缺少队伍科研依赖：' + ', '.join(sorted(missing)))


if __name__ == '__main__':
    if len(sys.argv) != 2:
        sys.exit('用法：python -B team_matrix_update_check.py 测试实例目录')
    try:
        check(Path(sys.argv[1]))
    except (ValueError, OSError, BadZipFile, KeyError, TypeError, RuntimeError, AttributeError) as exc:
        sys.exit('停止升级，不要覆盖：' + str(exc))
    print('5139ef8 核心、任务、工业脚本及四项队伍依赖匹配。仅限已备份的测试副本；未验证存档及其他依赖。')
