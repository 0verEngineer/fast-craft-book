"""Minimal PolyMC-compatible launcher for packtest instances: no launcher UI at all.

Usage: python -I launch.py <instance dir> [--dry] [--timeout-min N] [--log <file>]
Reads mmc-pack.json and instance.cfg of a PolyMC instance, resolves the components from PolyMC's
meta (local packtest/polymc/meta, else meta.polymc.org), downloads missing libraries / client jar /
assets into packtest/polymc (same layout as PolyMC), and starts the game with javaw directly
(working dir <instance>/minecraft, offline account FcbTest, no console window). Waits for the game
to exit (kills it after the timeout) and prints its exit code.
"""
import hashlib
import json
import os
import pathlib
import subprocess
import sys
import time
import urllib.request

# the pack-test work folder (git-excluded): FCB_PACKTEST, else <repository>/packtest
PT = pathlib.Path(os.environ.get('FCB_PACKTEST') or pathlib.Path(__file__).resolve().parents[2] / 'packtest')
DATA = PT / 'polymc'
LIBS = DATA / 'libraries'
ASSETS = DATA / 'assets'
META = DATA / 'meta'
META_URL = 'https://meta.polymc.org/v1'
NAME = 'FcbTest'


def offline_uuid(name):
    h = bytearray(hashlib.md5(('OfflinePlayer:' + name).encode()).digest())
    h[6] = (h[6] & 0x0f) | 0x30
    h[8] = (h[8] & 0x3f) | 0x80
    return bytes(h).hex()


def fetch(url, dest, sha1=None):
    dest = pathlib.Path(dest)
    if dest.exists() and dest.stat().st_size > 0:
        return dest
    dest.parent.mkdir(parents=True, exist_ok=True)
    tmp = dest.with_suffix(dest.suffix + '.part')
    with urllib.request.urlopen(url, timeout=60) as r, open(tmp, 'wb') as f:
        while True:
            b = r.read(1 << 20)
            if not b:
                break
            f.write(b)
    if sha1:
        got = hashlib.sha1(tmp.read_bytes()).hexdigest()
        if got != sha1:
            tmp.unlink()
            raise RuntimeError(f'sha1 mismatch {url}')
    tmp.replace(dest)
    return dest


def meta(uid, version):
    p = META / uid / f'{version}.json'
    if not p.exists():
        fetch(f'{META_URL}/{uid}/{version}.json', p)
    return json.loads(p.read_text(encoding='utf-8'))


def lib_path(name):
    ext = 'jar'
    if '@' in name:
        name, ext = name.rsplit('@', 1)
    parts = name.split(':')
    group, art, ver = parts[0], parts[1], parts[2]
    cls = '-' + parts[3] if len(parts) > 3 else ''
    return LIBS / group.replace('.', '/') / art / ver / f'{art}-{ver}{cls}.{ext}'


def allowed(lib):
    rules = lib.get('rules')
    if not rules:
        return True
    ok = False
    for r in rules:
        osn = (r.get('os') or {}).get('name')
        if osn is None or osn.startswith('windows'):
            ok = r['action'] == 'allow'
    return ok


def cfg_read(p):
    kv = {}
    if p.exists():
        for line in p.read_text(encoding='utf-8', errors='replace').splitlines():
            if '=' in line:
                k, v = line.split('=', 1)
                kv[k] = v
    return kv


def main():
    inst = pathlib.Path(sys.argv[1]).resolve()
    if not inst.is_relative_to(PT.resolve()):
        raise SystemExit(f'{inst} is not under {PT.resolve()}: the launcher only starts instance copies in packtest/')
    dry = '--dry' in sys.argv
    timeout = int(sys.argv[sys.argv.index('--timeout-min') + 1]) if '--timeout-min' in sys.argv else 60
    log = sys.argv[sys.argv.index('--log') + 1] if '--log' in sys.argv else str(inst / 'launch-output.log')
    pack = json.loads((inst / 'mmc-pack.json').read_text(encoding='utf-8'))
    comps = [(c['uid'], c['version']) for c in pack['components']]
    metas = [meta(u, v) for u, v in comps]
    # LWJGL comes in as a dependency of Minecraft
    if not any(u == 'org.lwjgl3' for u, _ in comps):
        for m in metas:
            for req in m.get('requires', []):
                if req['uid'] == 'org.lwjgl3':
                    metas.append(meta('org.lwjgl3', req.get('suggests') or req.get('equals')))
    metas.sort(key=lambda m: m.get('order', 0))
    libs = {}  # group:artifact[:classifier] -> lib, later components replace earlier ones
    order = []
    main_jar = None
    main_class = None
    mc_args = None
    asset_index = None
    jvm_extra = []
    version_type = 'release'
    mc_version = None
    for m in metas:
        for key in ('libraries', '+libraries'):
            for lib in m.get(key, []):
                if not allowed(lib):
                    continue
                p = lib['name'].split(':')
                k = ':'.join([p[0], p[1]] + p[3:])
                if k not in libs:
                    order.append(k)
                libs[k] = lib
        for lib in m.get('mavenFiles', []):
            fetch(lib['downloads']['artifact']['url'], lib_path(lib['name']), lib['downloads']['artifact'].get('sha1'))
        if 'mainJar' in m:
            main_jar = m['mainJar']
        if 'mainClass' in m:
            main_class = m['mainClass']
        if 'minecraftArguments' in m:
            mc_args = m['minecraftArguments']
        if 'assetIndex' in m:
            asset_index = m['assetIndex']
        jvm_extra += m.get('+jvmArgs', [])
        if m['uid'] == 'net.minecraft':
            version_type = m.get('type', 'release')
            mc_version = m['version']
    cp = []
    for k in order:
        lib = libs[k]
        path = lib_path(lib['name'])
        art = (lib.get('downloads') or {}).get('artifact')
        if not path.exists():
            if art:
                fetch(art['url'], path, art.get('sha1'))
            elif 'url' in lib:
                fetch(lib['url'].rstrip('/') + '/' + str(path.relative_to(LIBS)).replace('\\', '/'), path)
        cp.append(str(path).replace('\\', '/'))
    mj = lib_path(main_jar['name'])
    fetch(main_jar['downloads']['artifact']['url'], mj, main_jar['downloads']['artifact'].get('sha1'))
    cp.append(str(mj).replace('\\', '/'))
    # assets
    idx = fetch(asset_index['url'], ASSETS / 'indexes' / f"{asset_index['id']}.json", asset_index.get('sha1'))
    objs = json.loads(idx.read_text(encoding='utf-8'))['objects']
    missing = 0
    for o in objs.values():
        h = o['hash']
        dest = ASSETS / 'objects' / h[:2] / h
        if not dest.exists():
            fetch(f'https://resources.download.minecraft.net/{h[:2]}/{h}', dest, h)
            missing += 1
    print(f'assets: {len(objs)} objects, {missing} downloaded')

    gcfg = cfg_read(DATA / 'polymc.cfg')
    icfg = cfg_read(inst / 'instance.cfg')
    get = lambda k, d=None: icfg.get(k) if icfg.get(k) not in (None, '') else gcfg.get(k, d)
    java = icfg.get('JavaPath') if icfg.get('OverrideJavaLocation') == 'true' else gcfg.get('JavaPath', 'javaw')
    jvm = (icfg.get('JvmArgs', '') if icfg.get('OverrideJavaArgs') == 'true' else gcfg.get('JvmArgs', '')).split()
    mem = icfg if icfg.get('OverrideMemory') == 'true' else gcfg
    gamedir = inst / 'minecraft'
    natives = inst / 'natives'
    natives.mkdir(exist_ok=True)
    subst = {
        '${auth_player_name}': NAME, '${version_name}': mc_version, '${game_directory}': str(gamedir),
        '${assets_root}': str(ASSETS), '${assets_index_name}': asset_index['id'], '${auth_uuid}': offline_uuid(NAME),
        '${auth_access_token}': '0', '${user_type}': 'legacy', '${version_type}': version_type,
        '${auth_session}': '0', '${user_properties}': '{}',
    }
    params = [subst.get(a, a) for a in mc_args.split()]
    w = icfg.get('MinecraftWinWidth') if icfg.get('OverrideWindow') == 'true' else gcfg.get('MinecraftWinWidth', '854')
    h = icfg.get('MinecraftWinHeight') if icfg.get('OverrideWindow') == 'true' else gcfg.get('MinecraftWinHeight', '480')
    params += ['--width', w, '--height', h]
    cmd = [java] + jvm + jvm_extra + [f"-Xms{mem.get('MinMemAlloc', '512')}m", f"-Xmx{mem.get('MaxMemAlloc', '4096')}m",
                                      '-Duser.language=en', '-Djava.awt.headless=true', f'-Djava.library.path={natives}', '-cp', ';'.join(cp), main_class] + params
    (inst / 'launch-cmd.txt').write_text('\n'.join(cmd), encoding='utf-8')
    print(f'main={main_class} libs={len(cp)} java={java}')
    if dry:
        return
    out = open(log, 'w', encoding='utf-8', errors='replace')
    CREATE_NO_WINDOW = 0x08000000
    p = subprocess.Popen(cmd, cwd=str(gamedir), stdout=out, stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL,
                         creationflags=CREATE_NO_WINDOW)
    print(f'pid {p.pid}', flush=True)
    try:
        rc = p.wait(timeout=timeout * 60)
        print(f'exit {rc}')
    except subprocess.TimeoutExpired:
        p.kill()
        print('TIMEOUT, killed')


if __name__ == '__main__':
    main()
