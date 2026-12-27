"""Render docs/data/quest-rewards.csv onto both copies of the Sencly quest book.

Run after editing routes: python tools/reward_overlay.py --apply
Without --apply this only validates. Input is the repository's canonical chapter
format, not arbitrary SNBT. Never replace unknown rewards or alter quest links.

FTB Quests NeoForge 2101.1.16: TeamData.getRewardClaimTime() uses
QuestKey.forReward(player UUID or team NIL_UUID, reward ID), not reward type.
The original rewards have no team override. Reusing their IDs keeps claims;
additional slots can be claimed once even in an old save. ItemReward.readData()
expects item plus a separate count. Keep one item per slot, no random rolls.
"""
import argparse
from collections import Counter, defaultdict
import csv
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
CHAPTERS = Path('config/ftbquests/quests/chapters')
QUEST = re.compile(r'^      id: "([56]2[0-9A-F]{14})"\n.*?(?=^    }\s*$)', re.M | re.S)
REWARDS = re.compile(r'^      rewards: \[[^\[\]]*\]\n', re.M)
ID = re.compile(r'\bid: "([0-9A-F]{16})"')


def require(ok, reason):
    if not ok:
        raise ValueError(reason)


def load(path):
    rows = defaultdict(list)
    ids = set()
    with path.open(encoding='utf-8-sig', newline='') as stream:
        for q, r, item, n, purpose in list(csv.reader(stream))[1:]:
            require(re.fullmatch('[56]2[0-9A-F]{14}', q), q)
            require(re.fullmatch(q[0] + '4[0-9A-F]{14}', r) and r not in ids, r)
            require(re.fullmatch(r'(minecraft|sencly|create):[a-z0-9_]+', item), item)
            require(1 <= int(n) <= 64 and purpose.strip(), q)
            rows[q].append((r, item, int(n)))
            ids.add(r)
    return rows


def render(match, rows, seen):
    block, q = match.group(), match[1]
    require(q not in seen, f'duplicate quest {q}')
    seen.add(q)
    slots = rows.get(q, [])
    old = REWARDS.findall(block)
    require(len(old) == block.count('rewards:') <= 1, f'unexpected reward structure {q}')
    if old:
        prior = ID.findall(old[0])
        require(prior and set(prior) <= {r for r, _, _ in slots},
                f'would lose or move reward {prior} in {q}')
        require(not re.search(r'(team_reward|random_bonus|only_one|autoclaim|command):', old[0]),
                f'nonstandard reward in {q}')
    if not slots:
        return block
    targets = re.findall(r'\bitem: \{[^}]*\bid: "([^"]+)"', REWARDS.sub('', block))
    out = ['      rewards: [']
    for rid, item, n in slots:
        require(item not in targets, f'{q} rewards its own target {item}')
        out.append(f'        {{ id: "{rid}", type: "item", item: {{ count: 1, id: "{item}" }}, count: {n} }}')
    out.append('      ]')
    replacement = '\n'.join(out) + '\n'
    return block.replace(old[0], replacement) if old else block + replacement


def strictly_after(owner, gate, parents):
    """Prove the reward requires this gate through ordinary single-parent links."""
    path = set()
    while owner in parents:
        owner = parents[owner]
        if owner in path:
            return False
        path.add(owner)
    return gate in path


def plan(root):
    rows = load(root / 'docs/data/quest-rewards.csv')
    base, mirror = root / 'pack' / CHAPTERS, root / CHAPTERS
    files = sorted(p.name for p in base.glob('*.snbt'))
    require(files and files == sorted(p.name for p in mirror.glob('*.snbt')), 'chapter lists differ')
    changes, seen, ids = {}, set(), Counter()
    payouts, parents, gates = defaultdict(Counter), {}, []
    for owner, slots in rows.items():
        for _, item, n in slots:
            payouts[item][owner] += n
    for name in files:
        path, other = base / name, mirror / name
        raw = path.read_bytes()
        require(raw == other.read_bytes(), f'mirror differs: {name}')
        text = raw.decode('utf-8')
        newline = '\r\n' if '\r\n' in text else '\n'
        text = text.replace(newline, '\n')
        require('\r' not in text and text.count('\n    {\n') == len(QUEST.findall(text)),
                f'unrecognized quest layout: {name}')
        for match in QUEST.finditer(text):
            block, quest = match[0], match[1]
            # Multiple prerequisites and custom dependency modes are deliberately
            # left unproven. Their payouts still count against the stockpile limit.
            deps = [line for line in block.splitlines() if 'depend' in line]
            if len(deps) == 1 and (parent := re.fullmatch(r'      dependencies: \["([56]2[0-9A-F]{14})"\]', deps[0])):
                parents[quest] = parent[1]
            for tasks in re.findall(r'tasks: \[([^\]]+)\]', block):
                for item in re.findall(r'\bitem: \{[^}]*\bid: "([^"]+)"', tasks):
                    threshold = re.search(r'\bcount: (\d+)L', tasks)
                    gates.append((quest, item, int(threshold[1]) if threshold else 1))
        updated = QUEST.sub(lambda match: render(match, rows, seen), text)
        ids.update(ID.findall(updated))
        if updated != text:
            changes[path] = changes[other] = updated.replace('\n', newline).encode('utf-8')
    require(not rows.keys() - seen, f'missing quests: {sorted(rows.keys() - seen)}')
    require(all(n == 1 for n in ids.values()), 'duplicate chapter, quest, task or reward ID')
    for gate, item, need in gates:
        available = sum(n for owner, n in payouts[item].items() if not strictly_after(owner, gate, parents))
        require(available < need, f'{gate}: {item} payouts {available} meet gate {need}')
    return changes, len(rows), sum(map(len, rows.values()))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--apply', action='store_true')
    parser.add_argument('--root', type=Path, default=ROOT)
    args = parser.parse_args()
    changes, quests, rewards = plan(args.root)
    if changes and not args.apply:
        parser.error(f'{len(changes)} files differ; inspect before using --apply')
    for path, data in changes.items():
        path.write_bytes(data)
    print(f'{rewards} item rewards in {quests} quests; changed {len(changes)} files')


if __name__ == '__main__':
    main()
