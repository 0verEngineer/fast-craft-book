# Pack tests (real modpacks, not part of the test suite)

The real numbers (`idx.build`, `idx.cacheload`, `open` in a 280k-recipe pack) only come from a real
pack. This folder holds the tooling for that: a driver mod that runs a short scenario in the pack
(wait for the index, open crafting table, inventory and furnace, flip pages, search, screenshots,
quit), a launcher that starts a copied PolyMC instance without any launcher UI, and the scripts that
keep the game window off the primary monitor. It is Windows-only (PowerShell, user32) and needs
Python 3 and the Java the pack wants.

Nothing here is a mod jar or an instance. The work happens in a git-excluded folder, by default
`<repository>/packtest/` (or the folder in the environment variable `FCB_PACKTEST`; its path must
contain `packtest`, the scripts refuse other folders and only touch processes started from there):

| path | what |
|---|---|
| `polymc/instances/<id>` | your copy of a PolyMC instance (never the original: copy the instance folder) |
| `polymc/libraries`, `assets`, `meta` | what `launch.py` downloads (PolyMC's layout) |
| `jars/` | the Fast Craft Book jar under test and the driver jar |
| `src-<mc>/` | a copy of the branch's worktree that the driver is built from |
| `results/<id>-run<N>/` | logs, dumps, screenshots and the window guard's log of each login |

## Files

- `PackScenario.java`, `PackDump.java`, `PackWindow.java`: the driver (`-Dfastcraftbook.devtest=pack`),
  built with the test harness of the copy. `PackDump` writes `fcb-pack-dump-*.txt` (cache key parts,
  per category hashes, timings) for cache investigations.
- `PackLayout.java`: part of the driver, uses the instance's own options and layouts: the button while the recipes load, the
  panel at the screen sizes of a 2560x1440 monitor at GUI scale 2 to 6 (it resizes the window), `@storage delight`,
  Create's item vault. The last two need those mods in the pack. Run in ATM10 (1.21.1) only so far.
- `WindowMixin.java` (NeoForge), `WindowMixin-forge.java` (Forge 1.20.1), `fcbpack.mixins.json`: the
  game window is created hidden and unfocused and placed on the secondary monitor. A mixin only in
  the driver, never in the mod. 26.3 (SDL3 windows, no GLFW) gets `PackWindow-sdl.java` and `WindowMixin-sdl.java`:
  the window can only be moved after the game created it, so it may show on the primary monitor for a moment (the
  abort watch would stop the run); not yet run in a real pack.
- `patch_copy.py <copy> neoforge|forge`: turns `src-<mc>` into a driver build (adds the files above, a
  `packDriverJar` task, for Forge `remapPackDriverJar`; it picks the variants that fit the version: SDL window, `mc.gui.screen()`
  from 26.2, the cache timing helpers only on 1.21.1). Never run it on a real worktree. All five port branches build the driver
  (compile check of M28, no pack run).
- `prepare_instance.py <instance> <fcb jar> <driver jar> [java] [--fresh]`: puts the jars into the
  copy, sets JVM arguments (`-Dfastcraftbook.diag=true -Dfastcraftbook.devtest=pack`), sound off,
  no pause on lost focus, disables Crash Assistant; it also sets a 1600x900 window, render and simulation distance 6,
  fullscreen off, no onboarding screen and `earlyWindowControl = false` in `config/fml.toml` (the window comes from
  Minecraft, where the driver's mixin keeps it hidden); `--fresh` deletes the index cache and the world.
- `launch.py <instance> [--dry] [--timeout-min N] [--log file]`: starts the instance like PolyMC would
  (offline account, `javaw`, no console), kills it after the timeout (default 60 minutes); `--dry` only writes the
  command line to `launch-cmd.txt` in the instance and starts nothing.
- `run-pack.ps1 -Instance <id> -Run <n> [-TimeoutMinutes 60]`: one unattended login (default 60 minutes): starts
  `window-guard.ps1`, then `launch.py`, waits, collects everything into `results/<id>-run<n>/`.
- `window-guard.ps1`: keeps the windows of processes from the work folder off the primary monitor
  (or off the desktop without a secondary one) and logs any foreground theft.
- `abort-watch.ps1 -Instance <id> -Run <n>`: kills the game when the guard reports that a window got
  onto the primary monitor or took the foreground (start it hidden right before `run-pack.ps1`).

## A run

```
# once per Minecraft version: a copy of the worktree, patched, the driver built
robocopy <worktree> packtest\src-<mc> /MIR /XD build .gradle run run-fabric run-test run-test-fabric
python -I tools\packtest\patch_copy.py packtest\src-<mc> neoforge
cd packtest\src-<mc>; .\gradlew :neoforge:packDriverJar     # Forge 1.20.1: :forge:remapPackDriverJar
# copy the driver jar (src-<mc>/build/packdriver) and the release jar into packtest\jars

python -I tools\packtest\prepare_instance.py packtest\polymc\instances\<id> packtest\jars\<fcb jar> packtest\jars\fcb-pack-driver-<mc>.jar [javaw] --fresh
powershell -ExecutionPolicy Bypass -File tools\packtest\run-pack.ps1 -Instance <id> -Run 1 -TimeoutMinutes 40   # the default is 60
powershell -ExecutionPolicy Bypass -File tools\packtest\run-pack.ps1 -Instance <id> -Run 2 -TimeoutMinutes 40   # cache load
```

Refresh `src-<mc>` before building a driver: it compiles against the mod's current classes. Check
first that no other Minecraft runs. A login takes 6 to 15 minutes in a big pack. Then read
`results/<id>-run<n>/latest.log` (`Index built` / `Index loaded from cache`), `fcb-devtest.log`
(the driver's measurements) and the screenshots. If the log has no `[fcbpack] window hints: hidden`
line, the window hook did not apply in that pack (another mod redirects the same call): do not
trust the window placement there.
