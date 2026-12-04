"""Fills in the hashes of gradle/dev-mods.json (the dev runtime mods of the in-game test, see gradle/dev-mods.gradle).

Usage (from the repository root, or with the root as argument):
    python -I tools/devmods/update_manifest.py [root] [--check]

For every entry it expands ${name} from gradle.properties, downloads the file from its official source (Modrinth Maven,
CurseMaven, or the maven repositories of build.gradle), and writes size, sha1 and sha256 back. "file" (the file name at
the source) is refreshed for Modrinth entries from its API (it follows a changed version id); for the others it is
filled in when missing as <artifact>-<version>.jar.
--check only compares and exits with 1 on a difference (nothing is written).

To add a mod: add {"file": ..., "maven": "<coordinate>"} to the group of each loader that needs it, run this script, run
the test client with that group.
"""
import hashlib
import json
import pathlib
import re
import sys
import urllib.error
import urllib.request

UA = {'User-Agent': 'fast-craft-book-dev-manifest (github.com/0verEngineer/fast-craft-book)'}
# the maven repositories of build.gradle and Loom (tried in this order for coordinates outside Modrinth and CurseMaven)
REPOS = [
    'https://maven.blamejared.com',
    'https://maven.shedaniel.me',
    'https://maven.terraformersmc.com/releases',
    'https://maven.neoforged.net/releases',
    'https://maven.fabricmc.net',
    'https://raw.githubusercontent.com/Fuzss/modresources/main/maven',
    'https://maven.ladysnake.org/releases',
    'https://repo.maven.apache.org/maven2',
]


def properties(root):
    props = {}
    for line in (root / 'gradle.properties').read_text(encoding='utf-8').splitlines():
        line = line.strip()
        if line and not line.startswith('#') and '=' in line:
            k, v = line.split('=', 1)
            props[k.strip()] = v.strip()
    return props


def expand(s, props):
    def sub(m):
        if m.group(1) not in props:
            raise SystemExit(f'{s}: gradle.properties has no {m.group(1)}')
        return props[m.group(1)]
    return re.sub(r'\$\{(\w+)\}', sub, s)


def urls(coord):
    group, artifact, version = coord.split(':')
    path = f'{group.replace(".", "/")}/{artifact}/{version}/{artifact}-{version}.jar'
    if group == 'maven.modrinth':
        return [f'https://api.modrinth.com/maven/{path}']
    if group == 'curse.maven':
        return [f'https://cursemaven.com/{path}']
    return [f'{r}/{path}' for r in REPOS]


_cache = {}


def fetch(coord):
    if coord in _cache:
        return _cache[coord]
    errors = []
    for u in urls(coord):
        try:
            with urllib.request.urlopen(urllib.request.Request(u, headers=UA), timeout=120) as r:
                data = r.read()
            _cache[coord] = (u, data)
            return _cache[coord]
        except urllib.error.HTTPError as e:
            errors.append(f'{u}: {e.code}')
        except Exception as e:  # noqa: BLE001 - report every source that failed
            errors.append(f'{u}: {e}')
    raise SystemExit(f'{coord}: not found\n  ' + '\n  '.join(errors))


def modrinth_filename(version_id):
    try:
        with urllib.request.urlopen(urllib.request.Request(f'https://api.modrinth.com/v2/version/{version_id}', headers=UA),
                                    timeout=60) as r:
            files = json.load(r)['files']
        primary = next((f for f in files if f.get('primary')), files[0])
        return primary['filename']
    except Exception:  # noqa: BLE001 - the coordinate name is good enough then
        return None


def main():
    args = [a for a in sys.argv[1:] if not a.startswith('--')]
    check = '--check' in sys.argv
    root = pathlib.Path(args[0] if args else '.').resolve()
    path = root / 'gradle' / 'dev-mods.json'
    manifest = json.loads(path.read_text(encoding='utf-8'))
    props = properties(root)
    diffs = 0
    for loader, spec in manifest.items():
        if not isinstance(spec, dict) or 'groups' not in spec:
            continue
        for group, entries in spec['groups'].items():
            for e in entries:
                coord = expand(e['maven'], props)
                url, data = fetch(coord)
                new = {'size': len(data), 'sha1': hashlib.sha1(data).hexdigest(), 'sha256': hashlib.sha256(data).hexdigest()}
                _, artifact, version = coord.split(':')
                if coord.startswith('maven.modrinth:'):
                    # the file name behind a version id changes with the id: always ask, keep the old one only offline
                    e['file'] = modrinth_filename(version) or e.get('file') or f'{artifact}-{version}.jar'
                elif not e.get('file'):
                    e['file'] = f'{artifact}-{version}.jar'
                changed = [k for k in new if e.get(k) != new[k]]
                if changed:
                    diffs += 1
                    print(f'{loader}/{group}: {e["file"]} ({coord}, {url}): {", ".join(changed)} '
                          + ('differ' if check else 'updated'))
                    if not check:
                        e.update(new)
    if check:
        print(f'{diffs} entr{"y" if diffs == 1 else "ies"} differ' if diffs else 'all entries match their sources')
        sys.exit(1 if diffs else 0)
    path.write_text(json.dumps(manifest, indent=2, ensure_ascii=False) + '\n', encoding='utf-8')
    print(f'{path}: {diffs} entr{"y" if diffs == 1 else "ies"} updated')


if __name__ == '__main__':
    main()
