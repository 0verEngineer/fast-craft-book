"""Prepares a copied PolyMC instance (packtest/polymc/instances/<id>) for an unattended pack test.

Usage: python -I prepare_instance.py <instance dir> <fcb jar> <driver jar> [java path] [--fresh]
- replaces any fast-craft-book*.jar / fcb-pack-driver*.jar in mods/ with the given jars
- instance.cfg: console off, quit PolyMC after the game, window 1600x900, JVM args with
  -Dfastcraftbook.diag=true -Dfastcraftbook.devtest=pack, optional Java path
- options.txt: no pause on lost focus, master volume 0, small render distance
- --fresh deletes the fcb index cache and the test world (next start builds the index again)
"""
import pathlib
import re
import shutil
import sys

inst = pathlib.Path(sys.argv[1])
_packtest = pathlib.Path(__file__).resolve().parents[2] / 'packtest'
if not inst.resolve().is_relative_to(_packtest.resolve()):
    raise SystemExit(f'{inst.resolve()} is not under {_packtest.resolve()}: only for copies in packtest/')
fcb, driver = pathlib.Path(sys.argv[2]), pathlib.Path(sys.argv[3])
args = [a for a in sys.argv[4:] if not a.startswith('--')]
java = args[0] if args else None
mc = inst / 'minecraft'
mods = mc / 'mods'
for f in mods.glob('*.jar'):
    if f.name.startswith('fast-craft-book') or f.name.startswith('fcb-pack-driver'):
        f.unlink()
# Crash Assistant opens a focused Swing window on the primary monitor after any crash: off in the copies
for f in mods.glob('CrashAssistant*.jar'):
    f.rename(f.with_name(f.name + '.disabled'))
shutil.copy(fcb, mods / fcb.name)
shutil.copy(driver, mods / driver.name)

cfg = inst / 'instance.cfg'
lines = cfg.read_text(encoding='utf-8').splitlines() if cfg.exists() else []
kv = {}
order = []
for l in lines:
    if '=' in l:
        k, v = l.split('=', 1)
        kv[k] = v
        order.append(k)
jvm = kv.get('JvmArgs', '') if kv.get('OverrideJavaArgs') == 'true' else ''
jvm = re.sub(r'\s*-Dfastcraftbook\.\S+', '', jvm).strip()
jvm = (jvm + ' -Dfastcraftbook.diag=true -Dfastcraftbook.devtest=pack').strip()
set_ = {
    'OverrideJavaArgs': 'true', 'JvmArgs': jvm,
    'OverrideConsole': 'true', 'ShowConsole': 'false', 'ShowConsoleOnError': 'false', 'AutoCloseConsole': 'true',
    'OverrideMiscellaneous': 'true', 'QuitAfterGameStop': 'true', 'CloseAfterLaunch': 'false',
    'OverrideWindow': 'true', 'LaunchMaximized': 'false', 'MinecraftWinWidth': '1600', 'MinecraftWinHeight': '900',
    'IgnoreJavaCompatibility': 'true', 'InstanceType': 'OneSix',
}
if java:
    set_.update({'OverrideJavaLocation': 'true', 'JavaPath': java})
for k, v in set_.items():
    if k not in kv:
        order.append(k)
    kv[k] = v
cfg.write_text('\n'.join(f'{k}={kv[k]}' for k in order) + '\n', encoding='utf-8')

opt = mc / 'options.txt'
if opt.exists():
    o = opt.read_text(encoding='utf-8')
    for k, v in {'pauseOnLostFocus': 'false', 'soundCategory_master': '0.0', 'renderDistance': '6',
                 'simulationDistance': '6', 'fullscreen': 'false', 'onboardAccessibility': 'false'}.items():
        if re.search(rf'^{k}:', o, re.M):
            o = re.sub(rf'^{k}:.*$', f'{k}:{v}', o, flags=re.M)
        else:
            o += f'\n{k}:{v}'
    opt.write_text(o, encoding='utf-8')

# no FML early window: the window is created by Minecraft, where the driver's mixin keeps it hidden until it is on the 2nd monitor
fml = mc / 'config' / 'fml.toml'
fml.parent.mkdir(parents=True, exist_ok=True)
f = fml.read_text(encoding='utf-8') if fml.exists() else ''
if re.search(r'^\s*earlyWindowControl\s*=', f, re.M):
    f = re.sub(r'^(\s*)earlyWindowControl\s*=.*$', lambda m: m.group(1) + 'earlyWindowControl = false', f, flags=re.M)
else:
    f += '\nearlyWindowControl = false\n'
fml.write_text(f, encoding='utf-8')

if '--fresh' in sys.argv:
    shutil.rmtree(mc / 'fastcraftbook' / 'cache', ignore_errors=True)
    shutil.rmtree(mc / 'saves' / 'fcb-test', ignore_errors=True)
print('prepared', inst, 'java', java)
