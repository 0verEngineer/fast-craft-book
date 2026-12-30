# Fast Craft Book: notes for working on this repository

Read `README.md` first: what the mod does, keys, diagnostics fields, build commands, package
layout. This file covers how to work on it. `CHANGELOG.md` explains why things are the way they
are (each section names the problem a change fixed); read the relevant part before changing
behaviour there. Machine-specific notes (local modpack, original brief) live in
`CLAUDE.local.md` if it exists; it is not committed.

## What it is, in one paragraph

Client-only mod for NeoForge and Fabric (this branch: Minecraft 26.3, JEI 31 / REI 26.3; master is 1.21.1), a recipe viewer addon. A recipe book side panel next to every
container screen that answers "what can I craft right now at this station". It replaces Better
Recipe Book (Extended), which blocked the render thread for ~8 s per open in a 280k-recipe pack.
The core idea is to invert the query: an inverted index (item -> ingredients -> recipes) plus a
craftability state updated from the few dozen item types in the inventory, so opening the book
is O(inventory), not O(recipes). The target pack is ATM10 (~283k recipes, ~650 JEI categories).

## Invariants that must not break

- **Client only.** `@Mod(dist = Dist.CLIENT)`, `displayTest="IGNORE_ALL_VERSION"`. Nothing may
  require the mod on the server. (NeoForge's loader never reads `displayTest`, checked in FML 4.0.45,
  10.0.36, 11.0.16 and 12.0.16; the line is harmless and stays as documentation. Forge 1.20.1 reads it.)
- **No mixins.** Everything goes through loader events (NeoForge `ScreenEvent.*`, Fabric API
  screen events, ticks, network events). The host screen is never moved or modified. One accepted
  exception (decided 2026-11-16): on Fabric, `CharForwarder` adds an invisible zero-size widget to
  container screens, because Fabric API has no event for typed characters; the alternative would
  be a mixin. Do not add more such widgets.
- **`index/`, `state/`, `update/` and `query/` (except `StationResolver`) import no Minecraft classes.** They
  are tested headless with JUnit; keep it that way.
- **Nothing O(recipes) on the render thread per frame or per open.** The index is built on a
  background thread (`BookRuntime`), the client thread only adopts a finished one. Book list
  builds are O(station recipes) with one bitmap test each and run only on item-type changes;
  exact checks are lazy (visible page only).
- **Quiet logs.** `latest.log` gets one info line per index build or cache load, plus warnings
  (`Diagnostics.warn`, which also keeps the last 20 for the diagnostics report). These INFO lines
  exist besides the index line, all rare and each worth being there: "Recipe data regenerated on request"
  (the user pressed the button), "Debug log: <path>" (once per session, only when the debug log is on, path
  relative to the game directory), the note about categories moved to the client thread (after a build that
  had some), and the whole report of `/fastcraftbook diag` (asked for). Do not add more. Paths in warnings
  and info lines go through `Diagnostics.path` (relative to the game directory), and the remembered warnings
  of the report are scrubbed of the game and home directory: the report is pasted into public issues.
  Everything else
  goes through the `logLevel` option (NORMAL/DEBUG/TRACE, effective immediately;
  `-Dfastcraftbook.diag=true` forces at least DEBUG) and only into
  `logs/fastcraftbook-debug.log` (`DebugLog`), never into `latest.log`. DEBUG: aggregated lines
  (timings, viewer choice, station resolution, aborts, storage adapters, config changes); TRACE:
  per category, screen or transfer, `traceThrottled` for anything that can repeat. Never per
  recipe, on no level. At NORMAL the cost is one volatile read per event: guard with
  `if (Diagnostics.debug())` before building any text. The previous mod logged ~180k lines per
  session; that is the thing to avoid.
- **The disk cache must cover everything baked into the index.** Global key
  (`IndexCacheStore.key`, a change rebuilds everything): loader, game version, language, the item
  names as translated now (resource packs), includeHidden, the recipe viewer, the set of item names,
  mod versions, tag contents. Per category (a change reads that category again, the others come from
  the cache): the viewer's `RecipeSnapshot.hashCategories`, recipe names and recipe-manager contents,
  order-independent, salted for the categories of the option `mainThreadCategories`. The file ends in
  a CRC-32; a file that fails to read, or a build that fails while using it, is deleted with one warning
  and the index is built without it (`IndexCacheStore.discard`). A build only writes the file while its
  generation is still current. The prefilter hash above only sees what the recipe objects expose (a recipe
  class without `getIngredients()` counts by name), so the file also stores per category an **output hash**
  (`index/OutputHash`, `OutputHashes`, `viewer/OutputHasher`): what the extraction delivered (key, slots and
  alternatives as sets, items by registry name, variants by saved form, amounts, result, flags), computed in
  `ExtractionLoop` for every category that is read. A load does not compare it; after the publish and the save,
  `BookRuntime.verifyCached` (index thread, minimum priority, cancelled with the generation) reads the categories
  that came from the file once more (`RecipeSnapshot.verify`, own `ItemVariants`, no second index, client-thread
  categories in 3 ms slices) and compares. Every category that differs is read again, all of them in ONE rebuild
  (`forceRead`: one new index, one publish, one file write while the generation is current; that rebuild does not
  start another check, so there is no loop). There is no lock: a category that differs at every login (generated
  examples with random parts: ATM10 has about 33 of 646, e.g. framedblocks camo recipes in crafting, apothic
  enchanting in anvil) is replaced at every login, so the book always has what the viewer gives now and a real change
  in such a category (a script that changed a recipe without exposed ingredients) is found like in any other. The
  first version of the check (0.2.19) skipped a category after two deviating checks; that hid exactly the changes the
  check is for and was removed. The result key (hash of the result's components, the index groups recipes by it) is
  part of the output hash again: it is baked into the index and the file. DEBUG logs `idx.verify` once per check and
  `idx.replace` (categories read again, build and file time) once per replacement, never INFO. With the book open the
  swap keeps what the screen shows: `BookList.StickyOrder.carryOver` maps the shown order to the new index by recipe
  key, the selected category by uid, page and search text are kept (`BookPanel.syncIndex`).
  Items are stored and hashed by registry name, never by numeric id (ids change between starts in
  some packs). If you bake something new into the index, hash it too (globally if it affects every
  category), and bump the `fcb-cache-N` prefix when the format changes.
- **Threads:** NeoForge fires `ModConfigEvent.Reloading` on its watcher thread: hop to the client
  thread (`Minecraft.execute`) before touching UI or state. JEI categories' `setRecipe` runs on the
  index thread (path 3 of `viewer/jei/JeiRecipeExtractor`); a category that throws there is continued on the
  client thread in 3 ms slices (`BookRuntime.runSliced`), `mainThreadCategories` lists known
  problem cases. Silent corruption off-thread remains an accepted, documented risk. A recipe whose
  data throws while it is read (on either thread) is skipped and counted, one warning line per
  build (`viewer/ExtractionLoop`, shared by all viewers); it must never cost the whole index.
  The content hash of the per-category disk cache key (`index/CategoryHashing`) runs on up to four daemon worker
  threads (`min(4, cores - 1)`, named `FastCraftBook-Hash-n`, joined before it returns, cancelled with the build's
  generation); the keys, the backing-recipe lookups and the recipes of `mainThreadCategories` stay on the index
  thread. The hash does not depend on the thread count (JUnit `CategoryHashingTest`); a recipe whose content throws
  there gets the same fallback element as before and is counted in one DEBUG line (the extraction warns about it).
  Per build, `IngredientMemo` (a `SlowCallMemo`, identity based, first call >= 1 ms only) shares the slow
  ingredient lookups between that hash and the extraction and is dropped by `RecipeSnapshot.finish()`.
  The hashes are computed before the build also when there is no file: hashing first is faster (the hash pass
  pays the slow ingredient lookups once, the extraction finds them in the memo; ATM10 `idx.build` 7.0 s when
  hashing after the publish, 4.5 s before). The file is written after the publish.
  Progress (`index/BuildProgress`, headless): the index thread and the hash workers write a monotone permille
  counter, the render thread reads it once per frame (`BookRuntime.progress()`): "Building/Loading recipe index... N %"
  while no index is shown, a hint in the strip above the footer during the background check. Phases are weighted
  by recipes; nothing per recipe but a counter bump. After the publish the check (above) runs on the same thread
  and may use `runSliced` again; `idx.verify` is the DEBUG line.

## Performance targets (from the original brief)

Measured in the real pack with `-Dfastcraftbook.diag=true` (or `logLevel = DEBUG`); the timing
lines are in `logs/fastcraftbook-debug.log`. `idx.build`, `idx.cacheload` and `idx.memory` are in the
index line of `latest.log`; `casc.full` is logged only by the unit benchmark (`CraftabilityStateTest`) and
the test client (`V3` and the storage `perf:` lines), not in a real pack:

| field | target | | field | target |
|---|---|---|---|---|
| `open` (own work) | < 5 ms | | `idx.build` | < 5000 ms, background |
| `casc.delta` | < 5 ms | | `idx.cacheload` | < 200 ms |
| `casc.full` | < 50 ms | | `idx.memory` | < 50 MB |
| `page` | < 2 ms | | `search` | < 20 ms |

**A target missed by more than a factor 2 is a design problem: report it back instead of
polishing.** `open.wall` includes JEI and other mods and is not our target; `open` is.

## Build, test, verify

**26.x build (this branch):** Minecraft is not obfuscated and needs Java 25. The build uses
Architectury Loom's `dev.architectury.loom-no-remap` plugin (same version as on 1.21.x): no
`mappings`, plain `implementation`/`compileOnly`/`localRuntime` instead of the `mod*`
configurations, common's plain jar (no `namedElements`/`transformProduction*`), and the shadow
jar is the release jar (no `remapJar`). The Fabric access widener is in the `official`
namespace. 26.2 moved the current screen to `Minecraft.gui` (`mc.gui.screen()`, `mc.gui.setScreen()`)
and the action bar to `Gui.hud`: code merged from older branches needs that rename. 26.3 replaced
GLFW with SDL3: key and mouse constants come from `InputConstants` (no `org.lwjgl.glfw`), and the
test client moves its window through `SDLVideo`. NeoForge dev runs: FML 10+ refuses split packages, so the common jar is neither on the
class path nor in the dev mod a second time (see `neoforge/build.gradle`).


```
./gradlew build                      # jar + unit tests + verifyReleaseJar
./gradlew verifyReleaseJar -PexpectedVersion=<version>   # as the release workflow runs it: the descriptor must say <version>
./gradlew test                       # headless tests, incl. benchmarks (open, search, cache reuse at 283k
                                     # recipes; cascade, disk cache load at 100k)
./gradlew runTestClient              # automated in-game scenario (see below)
./gradlew runTestClient -Psynthetic=280000   # same with synthetic JEI recipes (pack-sized load)
./gradlew releaseNotes               # top CHANGELOG section -> build/release-notes.md
./gradlew curseforgeDescription      # docs/description.md -> build/curseforge/ (links pinned to a commit)
tools/test-matrix.sh [--no-build] [filter]   # build + the branch's in-game matrix (tools/test-matrix.txt)
```

Everything the tests need comes from the repository and official sources (README, "Running the
tests"): a fresh clone runs the whole matrix without anything copied by hand. Keep it that way.

- **Every mod of the dev runtime goes into `gradle/dev-mods.json`** (per loader and group: `base`,
  each viewer, `storage`, `storage-<viewer>`), with its coordinate on Modrinth Maven, CurseMaven or
  the author's maven and its hashes (`python -I tools/devmods/update_manifest.py` fills them in after
  a version change). The loader builds add runtime mods only through `rootProject.ext.devMods`
  (`gradle/dev-mods.gradle`, the same file on every branch); `verifyDevMods` checks the hashes before
  every run. No local jar folders, no jars in the repository, no mirrors. A group that cannot be
  tested on a branch (no build of the mod for that version) is a `gaps` entry with the reason; a
  single mod the branch does not support while its group stays (Traveler's Backpack on 1.20.1) is a
  `modGaps` entry of the loader with the reason. On Fabric (Loom remaps `modLocalRuntime` while the
  project is configured) the entries are only added when `runClient`, `runTestClient` or `verifyDevMods`
  is among the requested tasks, so a plain `build` downloads none of them; start Fabric runs through
  Gradle, not an IDE-only run configuration.
  `DevModsManifestTest` checks all of this headless.
- New flags that switch on mods get a group in `devModsGroups` (dev-mods.gradle) and the test.
- The matrix of a branch is `tools/test-matrix.txt`; add a combination there when a new runtime
  setup (viewer, storage, flag) is supported.

Release jars: `build/libs/fast-craft-book-<loader>-26.3-<mod_version>.jar`.

**Do not call a UI or behaviour change done before `runTestClient` ends with `RESULT OK`.**

### Project layout (multiloader)

- Architectury Loom builds `common/` (loader-independent, Mojang names) and `neoforge/`; only the
  Gradle plugin, no Architectury API at runtime, and `injectInjectables = false` keeps the plugin's
  helper class out of the jar (`verifyReleaseJar` would flag it).
- `common` must not import loader classes (only `ModConfigSpec`, from Forge Config API Port's
  NeoForge API). Everything the loader provides goes through `platform/Platform`: mod list and
  names, game and config dir, key mappings (NeoForge's `KeyModifier`/`isActiveAndMatches`), the
  bound key, the container's `leftPos`/`topPos`/`imageWidth` (NeoForge's `getGuiLeft()` etc. are
  extensions), custom ingredients, the config screen, the storage adapters. Events go the other
  way: `neoforge/FastCraftBookNeoForge` subscribes and calls `FastCraftBookClient` and the
  `BookController.on*` hooks (a hook returning true = cancel the event).
- Viewer backends stay in common, compiled against the loader-neutral APIs (JEI common API,
  `emi-xplat`, REI api); only REI's `@REIPluginClient` class is NeoForge-specific
  (`neoforge/ReiIntegration`). The storage adapters that import loader-specific mods live in
  `neoforge/compat` (AE2, Sophisticated, Traveler's Backpack) and `fabric/compat` (Traveler's Backpack); Refined
  Storage 3's adapter is in `common/compat` (`compileOnly` in `common/build.gradle`, compiled against 26.1.2's build:
  Refined Storage has no 26.3 build, so it never loads here). There is no Mekanism build for
  this version.
- Dev runtime mods (from `gradle/dev-mods.json`) go into `localRuntime` on both loaders: 26.x
  is not obfuscated, nothing is remapped. FML unpacks nested jars itself; Fabric's dev runtime does
  not, so the nested libraries (JEI's config library, Cloth Config's math library) are listed too.
- The release jars are each loader's `remapJar` (shadow of common + the loader module), named
  `fast-craft-book-<loader>-<mc>-<version>.jar` and written to the root `build/libs`. The shared
  `verifyReleaseJar` and the `runTestClient` watchdog are functions in the root `build.gradle`.
- Fabric (`fabric/`): Fabric API events, Forge Config API Port (`NeoForgeConfigRegistry`, the
  ported `ConfigurationScreen`, shown by Mod Menu through Forge Config API Port's registry), an
  access widener for `AbstractContainerScreen.leftPos/topPos/imageWidth`, viewer plugins as
  entrypoints in `fabric.mod.json` (`jei_mod_plugin`, `emi`, `rei_client` -> common classes). No
  event for typed characters: `CharForwarder`, an invisible zero-size child widget of container
  screens, receives them while focused (a click into the book focuses it); it is the one place the
  host screen gets something added. Drags arrive through `ScreenMouseEvents.allowMouseDrag`
  (`BookController.onMouseDragged`). `loom.ignoreDependencyLoomVersionValidation` in `fabric/gradle.properties`:
  JEI's Fabric jars are built with a newer Fabric Loom than Architectury Loom's base.
  `fabric.mod.json` gets `breaks` for too old viewers from `jei_range` / `emi_range` / `rei_range` (the same
  properties as the NeoForge descriptor, `fabric/build.gradle`) and asks for `forgeconfigapiport_min`, the
  real minimum, not the build version `forgeconfigapiport_version`.
- Run directories: `run-test/` (NeoForge) and `run-test-fabric/`; always name the project
  (`./gradlew :neoforge:runTestClient`, `:fabric:runTestClient`), a bare `runTestClient` runs both.

### The in-game test client (`common/src/devtest` + loader glue)

- Separate source set, never in the release jar (`verifyReleaseJar` checks that). It contains
  the scenario (`Scenarios.java`), helpers (`DevTest.java`: `cmd`, `click`, `hover`,
  screenshots), a synthetic recipe JEI plugin and test data (`common/src/devtest/resources/data/fcbtest`,
  e.g. a pack-style "2 logs -> 16 sticks" recipe).
- It creates a flat world, gives a fixed inventory, opens crafting table, inventory, furnace,
  brewing stand and smithing table, clicks through NeoForge's event path (not the real mouse),
  checks results and quits. Output: `run-test/fcb-devtest.log` (`PASS`/`FAIL` lines, timings,
  `diag:` line, `RESULT OK` or `RESULT n FAILURE(S)`), screenshots in `run-test/screenshots/`.
  Look at the screenshots for visual changes; the log alone does not show rendering bugs.
- **It must not disturb the person at the computer** (`BackgroundWindow.java`): the window moves
  to a secondary monitor, or off the desktop without one (`-PdevtestWindow=minimize|keep`; a
  minimized window has size 0, so the scenario's hover cannot work, and runs at 10 fps), never
  grabs the mouse, and keeps running unfocused. `DevTest.hover` pins the mouse position until the
  next hover (a real mouse over the window would move it); move it off the book after use. Click
  with `DevTest.LEFT`, never a literal 0: from 26.3 on (SDL3) mouse buttons count from 1. Keep it that way when touching it. It also sets
  the master volume to 0 and GUI scale 2 (`DevTest.testOptions`), so more of the book is in the
  screenshots.
- The test client runs with `-Dfastcraftbook.diag=true` (DEBUG from the start, timings for the
  `diag:` line); `LoggingTests` switches that floor off (`Diagnostics.debugIgnoreProperty`) to
  check NORMAL, and switches it on again. The copy diagnostics check swaps
  `DiagnosticsReport.clipboard` for a capture: never touch the real clipboard of the person at
  the computer.
- `-PdevtestScenario=<name>` runs one part of the scenario (names below; a misspelled one fails). `-Pjfr=<file>`
  records the run with Java Flight Recorder (for profiling, e.g. with `fps`). `./gradlew :neoforge:runClient` and
  `:fabric:runClient` start a normal client with the dev mods in `run/` and `run-fabric/` (git-ignored). The
  matrix script's per-run time limit is `FCB_MATRIX_TIMEOUT` (seconds, default 1800).
- `-PdevtestScenario=robust` runs only the checks of `RobustnessTests` (host text field, search key modes, category
  row, click without an index) at the crafting table; `fps` only the frame time measurement; `language` only the
  language switch (`LanguageTests`: the index has the new language's names after the resource reload); `input` only
  `InputTests`.
- `InputTests` sends keys, the mouse wheel and clicks through the loader's own screen events (`DevHooks.key`, `scroll`,
  `click`, `type`: NeoForge `ClientHooks.onScreen*Pre`, Fabric's per-screen events), so a listener that is no longer
  registered fails a check (shown once by detaching the key and scroll listeners). Keys the real keyboard decides
  (Shift for "as many sets as possible", the cycle lock key) have test overrides (`BookPanel.debugShift`,
  `CycleLock.debugLocked`); the buttons of the header and footer have `debug*` points. Waiting for an outcome uses
  `s.step(name, timeout, condition)` (or `s.waitUpTo` where the synthetic run never reaches it), not a fixed `sleep`.
- The search key (`Keys.FOCUS_SEARCH`, option `searchFocus`): mode BOTH lets the key go on to the viewer (which focuses
  its own field; REI also gets `focusSearch()`), consumes every typed character in the book and passes the text on
  to the viewer's field; keys are matched on the event's own modifier bits (`Platform.keyMatches(.., modifiers)`),
  so the test client's synthetic keys work. Fabric: `CharForwarder` is focused whenever the book's field is.
- `BookPanel` exposes `debug*` methods for the scenario. Add a hook there rather than reaching
  into private state with reflection.
- Add a scenario check for every fixed bug that can be reproduced in the dev world. For a fix,
  ideally show that the check fails without it.
- The test inventory has only ~2 free slots; `give` more item types and later steps (instant
  craft) fail because results cannot be moved. Clear what you give.
- Server-side steps (`cmd`, `openBlock`, the storage and machine slot tests' server calls) go
  through `DevTest.onServer`, which runs them once the server has handled every packet the client
  sent before (a tag command is the barrier). A plain `server.execute` can overtake a close the
  client just sent: the close then closes the menu the step opened, or the step's inventory changes
  go out for the closed menu and the client never gets them.
- Config changes inside the scenario: set them after the checks that depend on the old value
  (`FastCraftBookConfig.set` saves and triggers an invalidate). Do not click in the same step as a
  config change: the list is gone until the next frame.
- `-Pstorage` adds the storage scenario (`StorageTests`; `Ae2TestNetwork`,
  `RefinedStorageTestNetwork`, `QioTestNetwork`, `SophisticatedTestStorage`,
  `SophisticatedBackpackTest`, `TravelersBackpackTest` with a small subclass per loader): builds each
  network with server-side calls, fills it with one stack of every item (the barrel: until full; the
  Sophisticated backpack in the off hand and the worn Traveler's Backpack: a few types, room left),
  opens the terminal by a server-side right click (the Sophisticated backpack: use from the off hand;
  Traveler's: as its open key does), checks counting, transfer, instant craft (where the result goes:
  networks and full storages into the inventory, a backpack with room into itself, Traveler's with its
  switch off into the inventory first) and that
  the book follows a change in the network, and logs the performance with about 2,400 network item
  types. `-PstorageOnly=<name>` runs one of them (`ae2`, `sophisticated`, `backpack`, `travelers`, `travelers-placed`;
  Fabric: `travelers`, `travelers-placed`). On 26.3 Refined Storage and Mekanism have no build (the RS adapter is compiled
  against 26.1.2's) and Fabric has only Traveler's Backpack of the storage mods; AE2 brings its
  JEI transfer itself.
  Classes that import a storage mod must only be loaded when the mod is present.
- Every run starts with a new test world and without the mod's own files: `runTestClient` deletes `saves/fcb-test`,
  `config/fastcraftbook-*` (options, state, favorites) and the old `fcb-devtest.log` first (root `build.gradle`, next
  to the watchdog); `-PkeepWorld` keeps the world and the config files. `TestNetwork.clear`
  still removes what earlier steps' blocks drop (and leftovers with `-PkeepWorld`), otherwise the
  player picks it up and later steps fail on a full inventory.
- `-Pviewer=jei|rei|jei+rei|none` (master also `emi`, `jei+emi`) picks the recipe viewers in the dev runtime (default
  jei; with -Pstorage the storage mods' matching integrations come along). The scenario adapts:
  JEI-only checks are skipped without a JEI index, `ViewerTests` checks AUTO's choice and, with
  two running viewers, switches the source by config and back. `none` runs `NoViewerTests` (the
  game starts, the book shows the "no viewer" hint).
- A watchdog in `build.gradle` stops `runTestClient` when the game cannot load its mods (missing
  dependency, loading crash) and writes `RESULT STARTUP FAILURE` with the reason into
  `fcb-devtest.log`, instead of waiting at NeoForge's error screen; after the scenario started it enforces a time
  limit for the whole run (`-PdevtestTimeout=<minutes>`, default 60, then `RESULT TIMEOUT`). It belongs to its run
  (the task's finalizer stops it) and only stops processes that started after the task did; the loaders' tasks never
  run at the same time (`mustRunAfter`). The task fails unless the log ends with `RESULT OK` (the game exits with 0
  also after failed checks); `tools/test-matrix.sh` reads the log, not the exit code. A run asked for `-Pstorage`
  fails when the runtime has no storage mod, a misspelled `-PstorageOnly` or `-PdevtestScenario` fails instead of
  running something else, and a storage test compares the terminal's transfer handler with
  `TestNetwork.expectsTransfer(viewer)` instead of skipping the craft checks. A server step that throws, or a server
  barrier (`DevTest.onServer`, 30 s) that does not arrive, is a FAIL in the report. Keep JEI types out of method signatures of `DevTest` and other event subscriber
  classes: NeoForge reads all their methods, and a missing class stops the start. JEI-only
  checks live in `JeiChecks`.

### Real-pack testing

The real numbers only come from the real pack: the jar is copied into the pack instance and the
game started with `-Dfastcraftbook.diag=true`, ideally logging in twice (build, then cache
load). The log lines to look for are listed in the README: the index line in `latest.log`, the
timings and other debug lines in `logs/fastcraftbook-debug.log`. If you cannot run the pack, ask for
the log lines instead of guessing. `tools/packtest/` (README there) has the driver mod and the
scripts for an unattended login in a copy of a PolyMC instance, window kept off the primary monitor;
the copies, jars and results live in the git-ignored `packtest/`. Never run it on the original
instance.

## Storage networks (`compat/`)

AE2, Refined Storage, Sophisticated Core and Traveler's Backpack are `compileOnly` (Modrinth maven, version ids in
`gradle.properties`; Refined Storage only 26.1.2's, Mekanism none). Their adapters (`Ae2Stock`, `SophisticatedStock` and
`TravelersBackpackStock` in `neoforge/compat`, `TravelersBackpackStock` in `fabric/compat`, `RefinedStorageStock` in
`common/compat`) are created only when the mod is loaded (`StorageNetworks`, through
`Platform.storageAdapters`). Never reference their classes from code that runs without the mod. The
adapters only give access (slots, result slot, the mod's switch); what the book does with it is common
code.

- Network adapters read the terminal's client-side item list. QIO's public list is filtered by
  the dashboard's search, so its unfiltered field is read by reflection (fallback: the filtered
  list). QIO menus hold three crafting windows; only the selected one counts (`countsSlot`).
- `SophisticatedStock` is not a network (`isNetwork() == false`): storage slots are menu slots
  and count anyway, but the crafting upgrade's slots live outside `menu.slots` (reachable only
  through `menu.getSlot(index)`), so it reports them (`extraSlots`, `resultSlot`). Use
  `menu.getSlot(i)`, not `menu.slots.get(i)`, for a result slot index. Its `prepareTransfer` opens the crafting upgrade's
  tab on the screen like a click on its icon (`StorageScreenBase.getUpgradeSettingsControl()`, the icon button's
  `mouseClicked`; no mixin, no reflection): Sophisticated Core's own JEI transfer only sets the menu's open-tab state when
  the tab is closed, which left the screen's tab closed and its grid and result half drawn (M37). The tab already open
  stays as it is, a different open tab is closed by the click. The test client checks the screen's tab after a transfer
  (`TestNetwork.hasScreenTab`, `SophisticatedTabs`).
- Instant craft clicks through the screen's own `slotClicked` (AE2 handles output clicks itself)
  and crafts once in terminals and storages unless Shift is held (their grids refill). The result
  is picked up and put down slot by slot (`InstantCraftManager.targetSlots`, nothing is picked up
  unless all of it fits): in a storage that is not a network into its own slots first
  (`resultStorageSlots`, Sophisticated: its "shift click into storage" setting decides the order,
  `resultsToStorageFirst`; Traveler's: its "shift click into backpack" switch, off by default), then
  the player inventory; a network terminal's result never goes into the network. It stops if a vanilla
  `ResultSlot` does not give the result out (`mayPickup`: Traveler's Backpack with its crafting tab closed):
  the place clicks would pick up stacks. Result slots of their own class (AE2's terminal) refuse vanilla
  pickups and handle the click themselves, so they are not asked.
- `TravelersBackpackStock` (Traveler's Backpack 10.x and newer; 9.x on 1.20.1 is not supported): the
  storage is the menu's `BACKPACK_INV_START..END`, the result its `CRAFTING_RESULT` (adapter first in
  `findResultSlot`: the stonecutter upgrade has a result slot too). Its result can only be taken while
  the crafting tab is open; Traveler's JEI handler opens it in the old six-argument `transferRecipe`,
  which JEI 19's context method (used by JEI and the book) skips, so the adapter's `prepareTransfer`
  sends Traveler's own "open tab" action before every transfer.

## Recipe viewers (`viewer/`)

**Port branch 26.3:** EMI has no official build for 26.3, so `viewer/emi/` (and its
Gradle dependencies) is removed here; restore it from master once EMI ships one. The EMI remarks
below describe master. Since 1.21.2 the client has no recipes of its own: `RecipeHolder`s come
from the viewer (its server part, or the integrated server), the client recipe book only knows
display ids. `feature/VanillaRecipeBook` bridges the two (exact in singleplayer through the
integrated server, by result item on a server). Recipe results come from `Recipe.display()`
(`RecipeInputs.result`), ingredients from `placementInfo()` (`RecipeInputs.ingredients`).
Storage on 26.3: AE2 (26.3.2-alpha) and Sophisticated on NeoForge (`-Pstorage` runs both). Refined
Storage has no 26.3 build: its adapter stays, compiled against 3.2.1 for 26.1.2, and is only created
when the mod is loaded; the dev runtime does not load it. Mekanism adapter removed (no build).

The index, transfer and lookups talk to a `RecipeViewer`: JEI (`viewer/jei/`), EMI
(`viewer/emi/`) and REI (`viewer/rei/`), all optional dependencies. Without any viewer the book
shows a hint and the log one warning line.

- A backend registers itself from its mod's plugin entry point (`JeiIntegration` calls
  `Viewers.register`), so its classes are only loaded when the mod is there. Never reference a
  viewer mod's classes outside its package.
- `Viewers.source()` is where the index reads its recipes (config `recipeViewer`, AUTO: JEI,
  then EMI, then REI); `Viewers.lookup()` is what "show recipe" and "show usages" open (AUTO: the
  visible viewer, EMI, then REI, then JEI).
- The index' `categoryHandle` and `recipeHandle` are objects of the viewer it was built from
  (`BookRuntime.viewer()`); only pass them back to that viewer. Across viewers, recipes are found
  by `recipeKey` ("category|id").
- `RecipeSnapshot` is taken on the client thread and built on the index thread, like before.
  The vanilla path (plain `Recipe` objects) and the `RecipeInput` assembly are shared
  (`RecipeInputs`).
- EMI and REI have no readiness event: `Viewers.tick` polls `isReady()` for backends that return
  false from `announcesReadiness()`. EMI's fill and reload state come from its internal
  `EmiRecipeFiller` / `EmiReloadManager` (no public API for them).
- `viewer/DeferredJeiRecipes` reads JEI/EMI Optimizations' `Load.loading()` and `Load.progress()` (public static, one
  `MethodHandle` each, no mixin; without the mod or when a method is gone the recipes count as complete and the waiting text
  has no percentage; the mod reports from the join on, also before the viewer's runtime is published). The percentage in the waiting text is that mod's own value (shown never falling back), never ours;
  checked with jeioptimizations 1.0.4. The book shows no entries before the complete index is there (no provisional index:
  M34.5 removed it, its clicks could not be made safe without handles of the viewer).
- With EMI installed, JEI's runtime never reaches JEI plugins (EMI loads them itself, "JEMI"),
  so EMI is the source then even under AUTO.
- 1.21.11 and the 26.x branches have no EMI backend (no EMI build for them yet). Bringing EMI to a
  port branch must start from `master`'s `viewer/emi/` code, not from an older copy: it contains
  fixes made since, such as the brewing amounts (each brewing input counts once).
- Stations: a category belongs to a station if the viewer has a handler for (screen, category);
  EMI and REI decide per recipe, so a spread sample of each category is asked
  (`RecipeViewer.samplePositions`). Brewing stand and smithing table also work without a handler
  (`ClickTransfer`). A storage terminal without any handler still lists crafting, with
  `Station.transfer() == false` (no clicks, tooltip hint).
- Path 1 (`RecipeInputs.fromVanilla`) and custom ingredients: stacks of a custom ingredient (`Platform.isCustomIngredient`; here read from its `display()`, an `Ingredient` is only a set of items) that carry
  components get variant ids (`ItemVariants.idForRecipe`, the build's table passed in) and the slot is not `alwaysSat`; a custom
  ingredient without components in its stacks stays `alwaysSat`. Variants compare exactly (a non-strict ingredient becomes strict:
  accepted, a wrong "no"). DEBUG says how many path 1 recipes got variants (`path1 recipes with component ingredients`).
- REI's category ids are mapped to JEI's ("minecraft:plugins/crafting" -> "minecraft:crafting",
  `ReiRecipeExtractor.uid`); keep category uids the same across viewers, recipe keys and checks use them.

## Crafting intermediates (`query/IntermediatePlanner`, `feature/ChainCrafter`)

Planners are kept per (station universe, grid fit) in `query/PlannerCache` (the last three): switching between inventory and
crafting table must not rebuild them (measured in ATM10: `open` 6.2 to 3.3 ms). `BookList` plans the whole "via intermediates" queue
for the positions asked for; a per-frame budget for it was tried (M27) and measured worse in the real pack (the unchecked
entries are drawn with exact checks every frame), so it is not in.

Cheap part: a second `CraftabilityState` fed with "reachable" types (inventory plus results of
the station's candidate recipes, level by level) gives the middle section of `BookList`. Exact
part: a greedy plan on a simulated inventory (journal + undo), cached per recipe per counts
version, only for what is shown. `BookList` order: favorites (per result item, one entry each, taken out of the rest), verified craftable, then the "second
queue" (front entries that failed + middle) split into via-intermediates and failed, then back.
`ChainCrafter` runs a plan step by step (transfer one set, wait for the result, take it, check
the count went up) and stops on anything unexpected.
Taking a result (`InstantCraftManager`, `ChainCrafter`'s wait step): `feature/ResultCheck` compares the result slot with the stack the book
knows for the entry (`ResultStacks.resolve`): same item and every component the expected stack declares present with an equal value
(expected is a subset of actual; recipes add components in `assemble`). A mismatch takes nothing and stops (one DEBUG line); a result
equal to the stale grid from before the transfer is waited out. `ResultCheck.debugExpected` is the test hook.
`feature/StackCrafter`: Shift + click with INSTANT and `instantCraft.shiftAmount` > 0 (items of the result, `query/CraftAmount`):
one left click on the result per craft (never more crafts than clicks, whatever the client's copy of the grid says), up to a
stack on the cursor, put down once the server's answer is there; refills a plain grid, 0 = the old single shift click.
Ctrl or Shift + wheel over a recipe (M40, `BookPanel.scrollAmount`, steps in items `scrolling.amountStepCtrl`/`amountStepShift`):
`amount` crafts for `amountRecipe`, only while that recipe is hovered (reset at the end of a frame), at most `possibleCrafts`
(`ExactMatcher.maxCrafts`, exact, or the planner's `maxSets`). A click with an amount is made by `StackCrafter` in every mode, also
with Shift held; for more than can be made directly `startChain` crafts the rest of the ingredients first. A wheel without a key
always turns the page. `feature/CraftProgress` (headless): crafts done and to do of the running `ChainCrafter` or `StackCrafter`, one
bar for both; shown after 500 ms in the four free pixels between the grid and the footer.
What a click starts depends on `instantCraft.mode` (M32): OFF only transfers the clicked recipe, for a
via-intermediates recipe a one-step chain with the first missing intermediate (`BookPanel.startChain`);
INTERMEDIATES crafts the intermediates and only transfers the last recipe (`takeLast` false); INSTANT also takes the
result. `ConfigMigration` (no Minecraft classes) turns the old boolean `instantCraft.enabled` into `mode` in the file
before the spec reads it. "Craftable only" with `craftableOnly.keepPlace`: `BookList.pinShown` moves the verified
entries into the sticky lists on a counts-only change, so entries that stop being craftable stay in place (O(shown)).

## Update check (`update/`, `feature/UpdateNotifier`)

- `update/UpdateCheck` (no Minecraft classes, `UpdateCheckTest`): GET of GitHub's release list
  (`GITHUB_RELEASES`, `per_page=100`, `Link: rel="next"` followed up to `MAX_PAGES`), 5 s connect / 10 s request
  timeout, User-Agent `FastCraftBook-UpdateCheck/<version>`. Reads both release forms (M36): the old tags
  `v<version>+<loader>-<mc>` of the own combination (exact suffix; up to 0.2.22-beta.1) and the shared release `v<version>`
  (`sharedVersionOf`), which counts for the own combination only when it has the asset
  `fast-craft-book-<loader>-<mc>-<version>.jar` (the runs attach their jars one by one). Drops drafts and malformed tags, takes the **highest** version by `SemVer` (never the
  first entry: GitHub's order is by creation date). Beta rule: a pre-release install gets pre-releases and full
  releases, a full release only full releases (a release counts as beta by its suffix or GitHub's `prerelease`
  flag). The direct link is the asset named exactly `fast-craft-book-<loader>-<mc>-<version>.jar`, else none.
  Failures (network, HTTP 403/429/other, bad JSON) are an `Outcome`, never an exception.
- `update/BuildInfo` reads `assets/fastcraftbook/build.json`, filled by `common/build.gradle` (processResources) from
  `mod_version`, `minecraft_version` and `curseforge_url` (`gradle.properties`). The combination is
  `Platform.loader()` + `-` + that Minecraft version, so nothing is hardcoded per branch (`forge` on 1.20.1).
  **CurseForge link:** `curseforge_url` in `gradle.properties` (the same on every branch, the project page); empty = no
  CurseForge link.
- `feature/UpdateNotifier`: started from `FastCraftBookClient.tick` once the config is loaded and
  `checkForUpdates` is on (off: no request), runs on the daemon thread `FastCraftBook-UpdateCheck`, writes one DEBUG
  line with the outcome, and once per game start one chat message when the player is in a world:
  `fastcraftbook.update.available` plus `[CurseForge]` `[Direct]` `[GitHub]` links (`ClickEvent` OPEN_URL, hover
  shows the URL); a link without a URL is left out. The chat API (`ClickEvent`/`HoverEvent`) differs between
  Minecraft versions: that method is the per-branch part.
- In-game test (`UpdateCheckTests`): the loader glue calls `UpdateCheckTests.early()` at mod construction, which
  replaces the start-up check's source with a canned answer (`UpdateNotifier.debugReset`), so the test client never
  contacts GitHub. `-PrealUpdateCheck=<lower version>` instead lets the start-up check ask the real GitHub API as if
  that version were installed (manual check; the property exists only in the test client run). GitHub
  percent-encodes the `+` of the tag in `html_url` and `browser_download_url` (`%2B`).

## Search (`query/SearchQuery`, `query/SearchEngine`, `search/ItemSearch`)

`SearchQuery` parses the viewers' syntax (terms AND, `|` alternatives, `-` exclusion, quotes,
prefixes per `Syntax`; REI swaps `#` and `$`). `SearchEngine` resolves every term that depends
only on the result item (tag, tooltip, id, creative tab) once per query to an item bitmap through
`ItemLookup`, a mod term to a set of mod ordinals; per recipe that leaves a bit test and, for
words, the name comparison. Prefix reuse (filtering the previous result) only for monotone queries
(no `-`, no `|`). Plain words after an unquoted mod term are also read as part of the mod's name (`SearchQuery.readings`,
at most 16 readings per alternative; the readings are additional alternatives and keep a query monotone). `recipeModId` is the result item's namespace. Tooltips exist only on the client
thread: `ItemSearch` reads them for all items in 3 ms slices per client tick on first use; until
then a tooltip term matches nothing and `lastPending()` is true (the empty page says so).

## GUI details that bit before

- Layering (1.21.6+ GUI, this branch): there is no depth any more. `GuiGraphics` records
  elements into strata; inside the current stratum an element that overlaps an earlier one is
  drawn above it, and each `nextStratum()` lies above everything before. So draw in painter's
  order: slot background, icon, then counts and markers (the grid does this in three passes, each
  in its own stratum, see drawing cost), the popup after the grid. The side panel draws in the host's background stratum
  (`ScreenEvent.Render.Background` / Fabric `ScreenEvents.afterBackground`), so the host's
  contents, the item on the cursor and every tooltip (vanilla puts each in a later stratum) stay
  above it, like the old +100. The fullscreen book draws after the screen (`Render.Post` /
  `afterRender`) in a new stratum and covers everything. The book's tooltip goes through
  `setTooltipForNextFrame(..., true)` in the background phase (drawn at the end of the same frame,
  replacing a slot tooltip under the book) and is drawn directly one stratum up in the fullscreen
  phase. The scenario's "item on the cursor is drawn over the book's icons" pixel check guards this.
- Text colors are ARGB: a color without alpha (`0xFFFFFF`) is invisible. Sprite tints are a
  `blitSprite` parameter, not `setColor`.
- Drawing cost: vanilla batches GUI draw calls itself since 1.21.6, so the old `ItemBatch` and
  `SpriteBatch` are gone; draw with `g.renderItem` and `blitSprite(RenderPipelines.GUI_TEXTURED, ...)`
  (nine-slicing included). The book's render hook only records elements, but recording is not
  free: `GuiRenderState.findAppropriateNode` places each element by a linear scan over the
  elements of the current stratum, so n elements in one stratum cost O(n^2) (about 3 ms per frame
  for the ~1500 of a fullscreen grid). Keep many-element passes in strata of their own and draw a
  marker as one element (a sprite, not four `fill`s). `FpsTests` logs frame times closed, open and
  fullscreen with the throttle reason: since 1.21.2 vanilla drops to 30 fps a minute after the
  last real input (the test lifts that), and a minimized window runs at 10 fps.
  `-PdevtestScenario=fps` runs only that measurement, `-Pjfr=<file>` records a flight recording.
- Layout at other screen sizes (M39): the wanted values (screen type's layout, else the panel options) go through
  `PanelLayout.adapt` (proportional to `refHeight`/`refRoom`, the screen they were made on; 0 = unknown, pixels) and `fit` (fewer
  columns down to three, less distance down to `EDGE_LIST_W`, two columns, the place of the viewer's bookmarks, the other side) into `BookPanel.shown`. The results are never written: only a
  drag, a reset or the command writes. The panel options have no place for the reference, it is `PersistentState.defaultRef`, valid
  while the config has the same values. `BookPanel.ensureLayout` runs before every frame and input and compares the screen size and
  the container's place, so nothing depends on an init event. The button (`PanelLayout.button`) is drawn and clickable whenever the
  panel is not shown, also without an index. `fullscreenForced`: fullscreen for lack of room, ends when there is room. Panels of up
  to three columns (`PanelLayout.narrow`) have rows of their own for the search field and the pager. In-game checks: `GuiScaleTests`
  (scenario `layout`; `BookPanel.debugHostWidth` stands in for a very wide container).
- Panel layout (M34): `ui/PanelLayout` (headless, `PanelLayoutTest`) computes the rectangle from the values (side, offsets,
  columns) and the result of a drag (`move`, `resize`, resets); `BookPanel.layout()` only calls it. The values come from
  the drag, else `PersistentState.layouts[StationResolver.screenKey(menu)]`, else the panel options. The drag is driven
  by the mouse position of each render frame (press and release come from the loader events; Fabric has no drag event),
  computes only `layout()`, and writes once at the release. The corner buttons sit at the top right and at the bottom corner on the
  container's side because the top left holds the book toggle.
- The host screen still computes its hovered slot under the book; keys that act on it are
  swallowed while the mouse is over the book (`BookPanel.actsOnHoveredSlot`).
- A craftable group shows and crafts one fixed alternative (`index/RecipeRank`: the item's own recipe first,
  conversions like item vault <-> item silo last; the base order within an item is the same); the
  list keeps entries shown as craftable, via intermediates or checked and failed in place while
  a screen is open (`BookList.StickyOrder`), also once they are no longer craftable. Both came
  from real complaints: do not reintroduce rotation for craftable entries or a pure base-order
  sort. The base order is by result item id (`RecipeIndexBuilder.byResult`), not JEI's order,
  which is a hash order for crafting.

## Commits, CHANGELOG, release

- **Every change goes into every version.** `master` is 1.21.1; each other Minecraft version has
  its own branch (`1.20.1`, `1.21.11`, `26.1.2`, `26.2`, `26.3`). A fix, feature or doc change is
  done only when every branch has it, builds and passes its test client. How it gets there does
  not matter (cherry-pick from `master`, forward merge between port branches, manual port);
  `master` is never merged into a port branch as a whole. Work milestones in order: no new one
  while a port is still catching up.
- Commit messages in English, one logical change per commit, subject in imperative mood.
- **No `Co-Authored-By` trailer and no AI attribution in commits or PRs.**
- Do not push unless asked. Standing permission (user): after every finished milestone, push all
  release branches (`master`, `1.20.1`, `1.21.11`, `26.1.2`, `26.2`, `26.3`); release tags only when asked.
- **A release after every finished milestone**, for every Minecraft version and loader: `mod_version` goes
  up by one in the last digit (0.2.25, 0.2.26, ...; full releases since 0.2.25, betas `-beta.1` before), the same on all branches, with the
  CHANGELOG heading on all branches and the release jars of every combination built and tested.
- Every user-visible change gets a CHANGELOG entry in the top version section, describing the
  problem and the fix. The top section must be `## [<mod_version>] - <date>`: `releaseNotes`
  and the release workflow use it.
- CI (`.github/workflows/build.yml`): build, unit tests, jar check (`verifyReleaseJar`), `releaseNotes`, CurseForge
  description test on every push to a release branch and on pull requests, except pushes that only change
  `docs/images/gallery/**` (`paths-ignore`; by hand: optionally one loader). The in-game test is not in CI (needs a
  GPU): run it locally.
- Release: the step-by-step notes are in a local `RELEASING.md` (not committed, listed in
  `.git/info/exclude`; the public facts are here and in the header of `release.yml`). Published on
  GitHub and CurseForge only (no Modrinth). One tag per loader and Minecraft version,
  `v<mod_version>+<loader>-<minecraft_version>`, set on that version's branch: e.g.
  `v0.2.7-beta.1+neoforge-1.21.1` and `v0.2.7-beta.1+fabric-1.21.1` on `master`,
  `v0.2.7-beta.1+forge-1.20.1` and `v0.2.7-beta.1+fabric-1.20.1` on `1.20.1`, 12 tags per release.
  **One GitHub release per version (M36, from 0.2.23-beta.1; earlier versions had one per tag):** tag `v<mod_version>`
  (no `+`, so it starts no workflow) on the commit of master's release, made and pushed first by `tools/ci/push_tags.sh`
  (`bash tools/ci/push_tags.sh [--push] --version <v>`: checks every local loader tag like the workflow, pushes at most two
  tags per `git push`, because GitHub starts no workflow for more than three tags in one push; without `--push` it only prints).
  Every one of the 12 runs attaches its jar and SHA-256 to that release (`tools/ci/github_release.sh`, `gh` CLI; the first
  run creates it); the main run (`release_main` of `release_tag.sh`: the NeoForge tag of master) sets title "Fast Craft Book
  <version>", the text, the pre-release flag and "latest". The text is master's notes plus, under "Only in some Minecraft
  versions", the entries only the port branches' CHANGELOG sections have (`tools/ci/release_body.py`, tests
  `tools/ci/test_release_body.py`, run by `build.yml`; the publish job checks out the whole history for it). Dry run of the
  release step: `DRY_RUN=true GITHUB_REPOSITORY=<repo> VERSION=<v> TYPE=beta JAR=<jar> RELEASE_MAIN=true bash tools/ci/github_release.sh`.
  A tag runs `release.yml` (the same file on every branch): its first job, `tools/ci/release_tag.sh`
  (runnable locally: `IS_TAG=true GITHUB_REF_NAME=<tag> tools/ci/release_tag.sh`), fails before the
  tests when the version, the Minecraft version or the loader (`enabled_platforms`) does not match
  the tagged commit or the commit is not on the branch of its Minecraft version (master for 1.21.1);
  then build and tests of that loader, job `build` (read-only, no secrets: its jar built again and
  checked, notes, description, handed on as an artifact) and job `publish` (the only one with
  `contents: write` and the CurseForge token, which is only in the `with:` of the two upload steps; no
  Gradle there, only `github_release.sh` and `release_body.py` from the tagged checkout; `Kir-Antipov/mc-publish`
  pinned to a commit SHA, update it by hand and keep the version in the comment): the jar attached to the release above,
  and the CurseForge upload of that one file (project https://www.curseforge.com/minecraft/mc-mods/fast-craft-book,
  first upload 0.2.23-beta.1) once `CURSEFORGE_TOKEN` / `CURSEFORGE_PROJECT_ID` are set (both are; a re-run of the
  publish job uploads the file to CurseForge again, it does not replace it). Only a full release (no
  pre-release suffix) of NeoForge 1.21.1, the main target, becomes GitHub's "latest release"
  (`LATEST_TARGET` in `release_tag.sh`); pre-releases never do. A re-run replaces the files by name and, on the main run, the text. Started by hand (Actions > Release > Run workflow, branch and loader)
  it is a dry run: same checks, artifacts only, nothing published. The project description is
  `docs/description.md` (relative links); `gradlew curseforgeDescription [-PdescriptionRef=<tag>]` makes
  `build/curseforge/description.md` and `description.html` for CurseForge's editor (no API for
  descriptions): image links point to raw.githubusercontent.com, other relative links to blob/, both
  pinned to the commit SHA of the ref (default HEAD; a tag's `+` breaks links on CurseForge). It fails
  on a missing file or a WebP image. `release.yml` builds it for the tag and uploads it as an artifact;
  `tools/ci/test_curseforge_description.sh` (in CI) checks it follows a tag moved to another commit.

## Images

- `tools/icon.py` draws the icon (pixel art, 32x32 scaled to 512x512) into
  `common/src/main/resources/fastcraftbook.png` (mod list logo, `logoFile`) and `docs/images/icon.png`.
- `tools/sprites.py` draws the GUI sprites (switches, tabs, buttons) into
  `common/src/main/resources/assets/fastcraftbook/textures/gui/sprites/`; run it with `python -I` after changing one.
- `docs/images/book-inventory.png` and `docs/images/gallery/` hold screenshots from a real modpack for the
  project page (taken by hand); `run-test/screenshots/` of a `runTestClient -Pstorage` run can stand in when
  the UI changes.

## Translations

`en_us` and `de_de` are complete and must keep the same keys. The other language files
(`ja_jp`, `pl_pl`, `ru_ru`, `tr_tr`, `zh_cn`, `zh_tw`) are deliberately empty placeholders so
translations can be contributed; do not delete them.

## Tooling notes for Claude Code sessions

- The user writes German; code, comments, docs and commit messages are English.
- On this Windows setup, Bash heredocs that contain quotes or backslashes get mangled (strings
  cut off, `'\\'` turned into `'\'`). For multi-line edits use the Edit/Write tools, or write a
  small Python script with Write and run it; check `git diff` after bulk edits.
