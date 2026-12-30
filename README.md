<p align="center"><img src="docs/images/icon.png" alt="Fast Craft Book icon: a green recipe book with a lightning bolt" width="128"></p>

# Fast Craft Book

[![Build](https://github.com/0verEngineer/fast-craft-book/actions/workflows/build.yml/badge.svg?branch=master)](https://github.com/0verEngineer/fast-craft-book/actions/workflows/build.yml)

A fast, client-only recipe book for Minecraft 1.20.1, 1.21.1, 1.21.11, 26.1.2, 26.2 and 26.3, on NeoForge (Forge on
1.20.1) and Fabric, built on top of a recipe viewer (JEI, EMI or REI). It answers one question: **what can I craft
right now, at this station?**
It works in every container screen the viewer knows how to move ingredients into: crafting
table, inventory, furnaces, brewing stand, smithing table, AE2 terminals, Refined Storage grids,
Mekanism QIO dashboards, Sophisticated Storage and Traveler's Backpack crafting upgrades and other mod GUIs.

It replaces Better Recipe Book / Better Recipe Book Extended. Instead of asking for each of
tens of thousands of recipe collections whether it is craftable, it asks which recipes are
touched by the few dozen item types you are carrying. Opening the book costs O(inventory),
not O(recipes).

![The book next to the player inventory](docs/images/book-inventory.png)

![With "craftable only" off: craftable recipes, craftable via intermediates (violet) and not craftable (red)](docs/images/gallery/all-recipes.png)

## Fast in big modpacks

The book stays fast no matter how many recipes a pack has. After the one-time index build it
is effectively instant, also in packs with hundreds of thousands of recipes:

- **One-time build, in the background.** In ATM10 (about 283,000 recipes in 650 JEI
  categories) the recipe index is built once in about five seconds on a background thread while you
  play; the game never waits for it. It is cached on disk per recipe category, so later starts
  load it in about two seconds (also in the background) and only read again the categories whose
  recipes changed (everything when mods, tags or the language change).
- **Opening the book costs milliseconds.** Opening a screen with the book, flipping pages and
  updating after an inventory change depend on the few dozen item types you carry, not on the
  number of recipes. With 283,000 recipes the book's own work to open is a few milliseconds
  (the predecessor needed about 8 seconds on every open in the same pack).
- **Search as you type** in well under 20 ms, with the syntax of JEI, EMI and REI (mod names,
  tags, tooltips, `-word`, `a|b`), reusing the previous result while you type more.
- **Quiet logs:** one line per index build, nothing per recipe. A debug log for bug reports is
  one setting away (see [Diagnostics and bug reports](#diagnostics-and-bug-reports)).

## Items in machines

Items in the open station's input and output slots count too: a furnace still shows a recipe as
craftable while its ingredient is in the input slot, and results in the output slot can be used
right away (a click moves them into your inventory first). Fuel slots do not count.

## Crafting intermediates

If a recipe misses ingredients that can be crafted at the same station from what you have, it
is listed right after the craftable recipes with a violet frame, and its tooltip says what will
be crafted first (default up to 2 levels: logs -> planks -> sticks -> torch). What a click does
depends on the state of the instant craft switch (below): with it off the first missing intermediate
(planks, here) is put into the crafting grid and nothing is crafted for you; in the middle state the
intermediates are crafted and the recipe itself is put into the grid; with instant craft on everything
is crafted and the result taken. Depth and frame color are in the config (`intermediates`).

## Storage networks

In AE2 terminals, Refined Storage grids and Mekanism QIO dashboards with a crafting grid the
book also counts what is stored in the network, and a click takes the ingredients from there. A
recipe that is only craftable thanks to the network says so in its tooltip. Switch it off with
`countNetworkStorage` in the config. In a QIO dashboard the selected crafting window receives
the recipe, so one has to be open.

Sophisticated Storage chests, barrels and backpacks and Traveler's Backpack backpacks (from 1.21.1 on, worn
or placed) with a crafting upgrade work like a station: the storage's slots and the upgrade's grid count, a
click fills the upgrade's grid (and opens a Traveler's Backpack's crafting tab, whose result can only be
taken while it is open).

Instant craft without Shift crafts once there and puts the result down: in a backpack, chest or
barrel into the storage itself first (onto stacks of the same item, then into empty slots, as the
upgrade's own shift click does) and only what does not fit into your inventory. The upgrade's own
switch is respected: Sophisticated's "shift click into storage" (on by default) and Traveler's
"shift click into backpack" (off by default: then your inventory comes first and the backpack after
it). In a network terminal the result always goes into your inventory, never into the network.

Which of these mods exist depends on the Minecraft version and the loader, see the table under
[Requirements](#requirements).

## Requirements

One jar per Minecraft version and loader: `fast-craft-book-<loader>-<minecraft>-<version>.jar`. Every version has
the same features and gets every fix; each one is built from its own branch.

| Minecraft | Java | Loaders | Recipe viewers | Storage mods (NeoForge / Forge) | Storage mods (Fabric) | Branch |
|---|---|---|---|---|---|---|
| 1.20.1 | 17 | Forge 47, Fabric | JEI 15.20+, EMI 1.1.20+, REI 12 | AE2 15, Refined Storage 1.12, Mekanism QIO 10.4, Sophisticated Storage | AE2 15 | `1.20.1` |
| 1.21.1 (main version, ATM10) | 21 | NeoForge 21.1.200+, Fabric | JEI 19.52+, EMI 1.1.20+, REI 16 | AE2, Refined Storage 2, Mekanism QIO, Sophisticated Storage, Traveler's Backpack | Refined Storage 2, Traveler's Backpack | `master` |
| 1.21.11 | 21 | NeoForge 21.11, Fabric | JEI 27.36+, REI 21.11 | Sophisticated Storage, Traveler's Backpack | Traveler's Backpack | `1.21.11` |
| 26.1.2 | 25 | NeoForge 26.1.2, Fabric | JEI 29.35+, REI 26.1 | AE2 26.1 (beta), Refined Storage 3.2, Sophisticated Storage, Traveler's Backpack | Refined Storage, Traveler's Backpack | `26.1.2` |
| 26.2 | 25 | NeoForge 26.2, Fabric | JEI 30.30+, REI 26.2 | AE2 26.2 (alpha), Sophisticated Storage, Traveler's Backpack | Traveler's Backpack | `26.2` |
| 26.3 | 25 | NeoForge 26.3, Fabric | JEI 31+, REI 26.3 | AE2 26.3 (alpha), Sophisticated Storage, Traveler's Backpack | Traveler's Backpack | `26.3` |

- **Fabric** needs Fabric Loader 0.16 or newer, Fabric API and Forge Config API Port (21.1.2 or newer for 1.21.1; the
  newest version of the Minecraft version is the one the book is tested with). From 1.21.1 on, Mod Menu shows the
  settings.
- **Too old recipe viewers** (older than the versions in the table) stop the start with the loader's own message that
  names the mod and the version: on NeoForge / Forge as an unmet optional dependency, on Fabric as a conflict
  (`breaks` in `fabric.mod.json`, made from the same version ranges). Without this the book would fail later with a
  log line. No viewer at all is fine (the book then shows a hint).
- **1.20.1** has no generic settings screen (neither Forge nor Forge Config API Port 8 has one): the options are in
  `config/fastcraftbook-client.toml` and are picked up when the file is saved. The gear button opens a small screen
  of the book with a button for that file, the log level, "Recipe data: Regenerate" and "Diagnostics: Copy to
  clipboard".
- **A recipe viewer** is needed; without one the book only shows a hint that one is missing. EMI has builds only up
  to 1.21.1; its backend comes back on the newer versions once there is one. With EMI installed next to JEI, EMI
  replaces JEI's runtime and the book reads from EMI. `recipeViewer` in the config picks one explicitly.
- **Client only.** Nothing needs to be installed on the server. Up to 1.21.1, JEI on the server enables JEI's own
  transfer handlers; without it the vanilla recipe-book packet is used where possible. Since Minecraft 1.21.2
  (1.21.11 and 26.x) the client no longer receives the recipes: the book sees what the recipe viewer sees, which on
  a server needs the viewer installed there too (as in any modpack). In singleplayer everything works. The vanilla
  recipe-book packet (placement without a viewer handler), the "new recipe" markers and the exact "unlocked only"
  filter then work in singleplayer; on a server "unlocked" is judged by the result item.
- Storage mods on the newer versions: AE2, Refined Storage and Mekanism have no 1.21.11 build, Mekanism none for
  26.x, Refined Storage none for 26.2 and 26.3 (its adapter is in, for when it gets one).

## Using the book

| | |
|---|---|
| Toggle the side panel | book button at the top left, or **F8**; right click on the button: position and size back to the defaults for this kind of screen |
| Fullscreen mode | **Shift** + click on the book button, button in the panel header, or **Shift+F8**; a click transfers and closes |
| Transfer a recipe | left click, **Shift** + click for as many as possible (with instant craft: one stack, see below) |
| Craft a certain number | **Ctrl** + mouse wheel over a recipe you can craft (**Shift** + mouse wheel: in steps of 16), then click (see below) |
| Favorite / unfavorite | **A** or middle click over an entry (see below) |
| Show recipe / usages in the viewer | **R** / **U** over an entry |
| Choose another alternative | hold **Left Alt**; the mouse wheel then steps through them |
| Search | see below; **Ctrl+F** focuses the field (key `key.fastcraftbook.focus_search` in the controls menu, behaviour `searchFocus`), right click clears it |
| Scroll the category row | mouse wheel over it, or the arrows at its ends (only when a station has more categories than fit) |
| Flip pages | mouse wheel over the panel or the arrows |

Entries are sorted craftable first, then by item (grouped by mod, in the order the game registers
the items). While a screen is open, entries keep their place: what becomes craftable later (e.g.
sticks and slabs after crafting planks) is added at the end of the craftable entries instead of
pushing the others away, and what you can no longer craft stays where it is, shown as not
craftable. Reopening the screen or the **Sort** button at the bottom sorts again (config
`stableOrder`; off: sorted again on every inventory change, and no Sort button). With the filter
**craftable only** on, entries that stop being craftable while the screen is open stay in place too,
marked as not craftable, instead of dropping out and letting the following ones move up (config
`craftableOnly.keepPlace`, default on, needs `stableOrder`; reopening or Sort applies the filter fully
again; off: such entries drop out as soon as they are not craftable). The book shows
the result crafting gives: for recipes whose result depends on the ingredients (e.g. furniture in
the wood it is made of) a craftable entry shows the variant made from your items, not the
recipe's fixed example. A craftable group of alternatives
always shows and crafts the same one: the item's own recipe (e.g. sticks from planks) before
extra recipes a modpack adds (e.g. sticks from logs), and those before conversions that make nothing new
(e.g. item silo to item vault and back);
uncraftable groups rotate through their alternatives. A light slot means craftable, a red one not; an amber
corner means you have some of the ingredients (the tooltip names what is missing and how many), a red cross that the recipe cannot be made at
this station. The switch at the bottom right (crafting table) is **instant craft** with three states, a
click on it cycles through them (config `instantCraft.mode`): **off** (red cross): a click only puts the
recipe into the crafting grid, and for a recipe that needs intermediates the recipe of the first missing
intermediate, which you craft yourself before you click again; **intermediates** (violet double chevron):
the intermediates are crafted for you and the recipe itself is put into the grid, you take the result;
**instant** (green check): a click crafts everything and moves the result into your inventory. **Shift** + click
crafts up to 64 items of the result (config `instantCraft.shiftAmount`, 0 to 2304; 64 planks are 16 crafts, at least one
craft is always made; 0: as many as fit into the grid at once, in terminals and storages as many as the mod's own shift
click makes). The limit also counts for the intermediates that are crafted; a click that only fills the grid still
takes as many as possible. An older `instantCraft.enabled = true` becomes instant, false off.

**Ctrl** + **mouse wheel** over a recipe you can craft sets how many items a click on it crafts, one by one, **Shift** + mouse
wheel in steps of 16 (config `scrolling.amountStepCtrl` and `scrolling.amountStepShift`, 0 to 2304 items of the result, always
at least one craft: a recipe that makes 4 goes 4, 8, 12; 0: the wheel turns the pages then too). The yellow number on the icon
is what the click makes and moves into your inventory, in every state of the instant craft switch, with the intermediates it
needs, and also when Shift is still held. It stops at what your ingredients are enough for (a tool that stays in the grid
counts as used up) and ends when the mouse leaves the recipe. Only at crafting grids and in storage terminals. A craft that
takes longer than half a second shows a **progress bar** above the footer.

The switch next to it (hopper) shows **craftable only**: just the recipes you can make right now with
your inventory.

### Favorites

**A** or a middle click over an entry makes its result item a favorite: all recipes for that item
are listed as one entry at the top, marked with a small star, craftable favorites first, then the
others in the order they were added (they keep their place while the screen is open). Favorites
at the top follow the selected creative tab and the search. The star tab at the far left of the
tab strip lists only the favorites that can be made at this station. `favoriteStar` (off by
default) adds a clickable star to the corner of the entry under the mouse. Pins of earlier
versions become favorites of their recipe's item.

### Search

The search understands the syntax of JEI, EMI and REI. Words must all match; a word without
prefix searches the name.

| | finds |
|---|---|
| `iron sword` | names containing "iron" and "sword" |
| `@applied` | recipes of a mod, by its name or id (`@ae2`) |
| `@storage delight` | the mod "Storage Delight", and items named "delight" of mods named "storage"; `@"storage delight"` only the mod |
| `#planks` | items with a tag whose id contains "planks" (REI: `$planks`) |
| `$charge` | items whose tooltip contains "charge" (REI: `#charge`) |
| `&minecraft:stick` | items by id (off by default, like in JEI) |
| `%combat` | items of a creative tab (off by default, like in JEI) |
| `-word` | excludes; works with prefixes too (`-@minecraft`) |
| `a\|b` | either; `iron sword\|gold` is (iron and sword) or gold |
| `"two words"` | one term with a space |

The prefix characters follow the viewer the book reads from (REI swaps `#` and `$`), or are set
with `searchSyntax`. As in JEI, each prefix has a mode in the config (`search`): `ENABLED` (a word
without prefix searches there too), `REQUIRE_PREFIX` or `DISABLED`. Tooltips are read once, in
small steps over a few ticks, the first time they are searched. `syncViewerSearch` (off by
default) keeps the book's search text and the viewer's search field the same, both ways.

The search key (Ctrl+F, rebindable like every key; on Fabric the Ctrl is fixed, only the letter changes) does
what `searchFocus` says. `BOTH` (default): the book's field gets the focus and the key goes on, so JEI, EMI or
REI (whose own key is Ctrl+F by default) focus their field as well; what you type goes into the book's field
and is passed on to the viewer's field while you type, so the viewer filters too. Every character arrives once in
each field. `BOOK`: only the book's field. `VIEWER`: the book ignores the key. Enter ends the book's field (and the
viewer's); Escape ends the book's field only. If the viewer's own key is not the same combination, `BOTH` behaves
like `BOOK` plus the pass-on of the typed text.

All keys can be rebound in the controls menu. All options are in the mod's config screen
(Mods list or the gear in the panel header; on 1.20.1 in the config file), see
`config/fastcraftbook-client.toml`.

`/fastcraftbook set pagesound <sound id>` changes the page flip sound (`default` restores it),
`/fastcraftbook get pagesound` shows the current one.
`/fastcraftbook diag` shows the diagnostics report (see below).
`/fastcraftbook resetlayout` puts the book back to its default position and size on all screens.

## Update check

Once per game start the mod asks GitHub's public release list (`api.github.com`, in the background, one request for
up to 100 releases and at most three pages, a few seconds timeout, no personal data: only a `FastCraftBook-UpdateCheck/<version>` User-Agent) whether there is a
newer version **for the same Minecraft version and loader**. If there is, one chat message on entering a world
names the new and the installed version, with links: **CurseForge** (the project page), **Direct** (the
release's jar for your loader and Minecraft version) and **GitHub** (the release page). A beta is offered newer
betas and full releases, a full release only newer full releases. Failures (no network, GitHub's rate limit, an
unexpected answer) stay silent; with `logLevel = DEBUG` the debug log has one line about the check. Switch it off
with `checkForUpdates = false` (settings, or `config/fastcraftbook-client.toml`): then no request is made at all.

## Diagnostics and bug reports

Normal operation writes one line into `latest.log` when the recipe index is built or loaded, plus warnings
about real problems:

```
Index built: recipes=... ingredients=... idx.build=...ms ... idx.memory=...MB path1=... path3=... path4=...
Index loaded from cache: recipes=... cached=... read=... idx.cacheload=...ms ...
```

A few more INFO lines exist, each rare and caused by something you did: `Recipe data regenerated on request`
(the Regenerate button), `Debug log: logs/fastcraftbook-debug.log` (once per session, only when the debug log is on),
a note about recipe categories that are read on the client thread (after an index build that needed it), and the
report of `/fastcraftbook diag`. Paths in log lines are relative to the game directory.

**Log level.** The option `logLevel` (settings, or `config/fastcraftbook-client.toml`) takes effect immediately:

- `NORMAL` (default): only the lines above, nothing more.
- `DEBUG`: also aggregated timings every 30 seconds (average/maximum and count per field, see the table), which
  recipe viewer the book reads from and why, the station found for each type of screen (categories, transfer or
  not), why a clicked recipe was not transferred, why instant craft or intermediate crafting stopped, the storage
  adapter of a terminal and its number of item types, changed config values, a few lifecycle lines (viewer
  runtime available or restarting, index build discarded, waiting for JEI/EMI Optimizations), and per index build
  where the time went: the cache key (item names, mods and tags, the categories) with the five categories that took
  longest to hash, and the eight that took longest to read, and one `idx.verify` line per background check of a cache load.
- `TRACE`: also a line per category read during an index build, per screen opened and per transfer, the same line
  at most once per 10 seconds.

`DEBUG` and `TRACE` lines go only into their own file, `logs/fastcraftbook-debug.log` (the previous session's is
`fastcraftbook-debug.1.log`), so `latest.log` stays clean. Nothing is ever logged per recipe. The JVM argument
`-Dfastcraftbook.diag=true` forces at least `DEBUG` from the start, for problems that happen before the config is
read.

**Reporting a bug.** At the end of the client settings (1.20.1: the book's settings screen, gear button),
"Diagnostics: Copy to clipboard" copies a short report: the versions of the game, the loader, the recipe viewers and
the storage mods, which viewer the index comes from, the index numbers (recipes, categories, build time, from the
cache or not), the state of JEI/EMI Optimizations, the log level and the last 20 warnings. `/fastcraftbook diag`
shows the same report in the chat and writes it into `latest.log`. Please open an
[issue](https://github.com/0verEngineer/fast-craft-book/issues/new/choose) with that report, `latest.log` and, with
`logLevel = DEBUG` set before reproducing the problem, `logs/fastcraftbook-debug.log`. No field of the issue form is
required.

| field | meaning |
|---|---|
| `open` | the book's own work from opening a screen (or the book) to its first complete frame |
| `open.list` | part of `open` spent on station lookup and list building |
| `open.wall` | wall clock to that frame: includes the host screen, the viewer's overlay and other mods |
| `open.wait` | screen opened before the index was ready: time until it arrived |
| `page`, `search` | page flip, search query |
| `exact.page` | exact craftability checks of one page (only frames that checked anything) |
| `grid` | drawing the recipe grid of one frame, item rendering included |
| `casc.delta` | inventory change applied to the craftability state |

The index is cached in `fastcraftbook/cache/`, per recipe category: at the next start the
categories whose recipes are unchanged come from the cache (`cached=`), changed and new ones are
read from the recipe viewer again (`read=`). A change of mods, items, tags or the language
rebuilds it completely (the language counts once the resource reload has finished). A cache file
that cannot be read is deleted with one warning line and the index is built without it. "Recipe data: Regenerate" next to the diagnostics button deletes the
cache and builds the index again by hand. A recipe whose data throws while it is read is left
out, with one warning line naming a few of them.

The book has two small buttons in the panel's corners (not in fullscreen): drag the four-way arrow (top right) to move it, the
diagonal arrow (bottom corner on the container's side) to resize it. The layout is kept per kind of screen (menu class and
type, `layouts` in `fastcraftbook-state.json`, at most 64); Shift when letting go writes it into the panel settings as the
default instead; a right click on a button resets that part for the screen; settings: "Book positions: Reset all".
The layout remembers the screen size it was made on and is converted to the current GUI scale and window size, also while the
screen is open; the converted layout is never saved. If it does not fit, the panel gets narrower, moves to the screen edge or to the
other side of the container; the place of the viewer's bookmarks or favorites at the screen edge (60 px) stays free unless even two
columns do not fit beside it. Only without room for two columns on either side the button alone is shown and opens fullscreen.
While the recipe viewer is not ready (JEI, EMI or REI start after the world is joined, and JEI/EMI Optimizations adds
recipes for a while longer) the book says "Waiting for JEI to finish loading recipes...", not "Building recipe index"; while JEI/EMI Optimizations is
adding recipes the text carries the percentage of its own loading bar ("... 42 %", read from the mod's `Load.progress()`,
not estimated; without the mod the text has none). The book shows no entries until the
complete index is there.
While the index builds, the book shows a percentage ("Building recipe index... 42 %", "Loading recipe index... 80 %"
for a load from the cache). The cache file also stores, per category, a hash of what the last extraction delivered.
After a load the index thread reads the cached categories again in the background and compares (`idx.verify` in the
debug log, one line: duration, categories checked and different; `idx.replace` when it replaces some); a small hint in the footer says "Checking recipes in
the background" meanwhile and the book stays usable. A category whose recipes changed under the same id (a script, a
datapack, another server with the same mods), which no hash over the recipe objects can see for recipe classes that do
not expose their ingredients, is read again and the index replaced a few seconds after the login. All categories that differ are replaced together,
at every login if they differ every time (generated examples with random parts); the book keeps its order and page.

## Building and testing

This is the `master` branch: Minecraft 1.21.1, NeoForge and Fabric (Java 21). The other versions are built from the branches named in the table under [Requirements](#requirements).

```
./gradlew build            # both jars in build/libs: fast-craft-book-neoforge-... and fast-craft-book-fabric-...
./gradlew test             # headless engine tests incl. benchmarks: open, search, cache reuse at 283k recipes,
                           # cascade and disk cache load at 100k
./gradlew :neoforge:runTestClient   # automated in-game scenario on NeoForge, writes run-test/fcb-devtest.log
./gradlew :fabric:runTestClient     # the same on Fabric, writes run-test-fabric/fcb-devtest.log
./gradlew :neoforge:runTestClient -Psynthetic=280000   # same with 280k extra JEI recipes (pack-sized load)
./gradlew :neoforge:runTestClient -Pstorage            # adds AE2, Refined Storage, Mekanism QIO, Sophisticated Storage and Traveler's Backpack
./gradlew :neoforge:runTestClient -Pstorage -PstorageOnly=qio   # only one of them (ae2, refinedstorage, qio, sophisticated, backpack, travelers, travelers-placed)
./gradlew :fabric:runTestClient -Pstorage              # adds Refined Storage and Traveler's Backpack (the ones with a Fabric build)
./gradlew :neoforge:runTestClient -Pviewer=emi         # with EMI instead of JEI (also rei, jei+emi, jei+rei, none)
./gradlew curseforgeDescription  # build/curseforge/description.md + .html from docs/description.md, links pinned to
                                 # the commit of -PdescriptionRef=<tag> (default: the current commit)
```

The mod page text lives in [docs/description.md](docs/description.md) (relative image links, so it reads on GitHub too).
CurseForge has no API for the project description, so it is pasted by hand after a release; its images come from
`raw.githubusercontent.com` and load only while the repository is public.

`-Pstorage` loads AE2, GuideME, Refined Storage and its viewer integration, Mekanism, Sophisticated
Core, Sophisticated Storage, Sophisticated Backpacks and Traveler's Backpack (Modrinth Maven), and AE2 JEI
Integration (CurseMaven) with JEI; on Fabric Refined Storage and Traveler's Backpack with the Cardinal
Components API modules it needs (Ladysnake's maven).

`runTestClient` creates a flat test world, opens a crafting table, the inventory, a furnace,
a brewing stand and a smithing table, clicks recipes through the loader's event path, checks
the results, takes screenshots (`run-test/screenshots/`) and quits. The test harness is a dev-only
mod: the loader-neutral part in `common/src/devtest`, the loader glue in `neoforge/src/devtest` and
`fabric/src/devtest`. It is never part of the release jars.

### Running the tests

Everything the tests need comes from the repository and official sources; after a `git clone`
nothing has to be copied by hand. You need a JDK 21 or newer to start Gradle (the build fetches the
Java toolchain it compiles with) and, for the in-game test, a desktop with a GPU (it does not run in CI).

```
git clone https://github.com/0verEngineer/fast-craft-book.git && cd fast-craft-book
./gradlew build                              # jars, headless tests, release jar check
./gradlew :neoforge:runTestClient            # one in-game run (see the flags above)
tools/test-matrix.sh                         # build + every combination of tools/test-matrix.txt (Git Bash on Windows)
tools/test-matrix.sh --no-build fabric       # only the Fabric combinations
```

- The mods of the in-game runtime (recipe viewers, storage mods, their libraries) are listed in
  `gradle/dev-mods.json` with their Maven coordinate on Modrinth Maven, CurseMaven or the author's
  maven, and their size, SHA-1 and SHA-256. They are downloaded by Gradle on the first run that
  needs them (`verifyDevMods`, before `runClient` and `runTestClient`) and are never part of this
  repository, of CI artifacts or of the release. A file that does not match its hash stops the run.
  After that first run `--offline` works. A plain `./gradlew build` does not load the runtime set of the
  dev runtime (the mods of `gradle/dev-mods.json`), but it does download the storage mods' APIs the adapters are
  compiled against (compile-only, Modrinth Maven) and the ones the test client's source set needs.
- Every run starts with a new test world (`run-test/saves/fcb-test`), without the mod's config and state files
  (`config/fastcraftbook-*`) and without the old `fcb-devtest.log`; `-PkeepWorld` keeps the world and the files of the
  previous run, e.g. to look into a failure. The task fails unless the log ends with `RESULT OK`; a run that hangs
  after the scenario started is stopped after 60 minutes (`-PdevtestTimeout=<minutes>`, `RESULT TIMEOUT`). The two
  loaders' `runTestClient` tasks never run at the same time.
- `tools/test-matrix.sh` writes `build/test-matrix/summary.txt` (PASS count and `RESULT` per
  combination) and the logs of every run; exit code 0 only when every run ended with `RESULT OK`.
- More flags: `-PdevtestScenario=<name>` runs one part of the scenario (`robust`, `input`, `language`, `fps`), `-Pjfr=<file>`
  records the run with Java Flight Recorder, `./gradlew :neoforge:runClient` and `:fabric:runClient` start a normal
  client with the dev mods (`run/`, `run-fabric/`), `FCB_MATRIX_TIMEOUT=<seconds>` is the matrix script's limit per run.
- Changing a version in `gradle.properties` of a mod in the dev runtime: run
  `python -I tools/devmods/update_manifest.py` to update the hashes (`--check` compares only).
- Tests in a real modpack are not part of the suite; the tooling for them is in `tools/packtest/`.

## Layout

The build uses Architectury Loom (Gradle only; no Architectury API at runtime):

- `common/`: everything that does not depend on the loader, compiled against vanilla
  Minecraft in Mojang names. The headless engine tests live here.
- `neoforge/`: the NeoForge mod (entry point, `NeoForgePlatform`, storage adapters for AE2,
  Mekanism QIO, Sophisticated and Traveler's Backpack, REI's NeoForge plugin class) and the NeoForge glue of the
  in-game test.
- `fabric/`: the Fabric mod (entry point, `FabricPlatform`, the Traveler's Backpack adapter, the access widener for
  the container position, the character forwarder for the search field) and the Fabric glue of the in-game test.
- Each loader's jar contains common too.

Packages in `common/src/main/java/org/overengineer/fastcraftbook`:

```
platform/  Platform: what common needs from the loader (mod list, paths, keys, config screen, ...)
index/     immutable inverted index (CSR int arrays), builder, disk cache format   - headless
state/     craftability state, inventory cascade, exact matcher                     - headless
query/     book list (partition, groups, favorites), search, station resolution     - headless, except StationResolver
viewer/    recipe viewer interface and selection, component variants, cache store
viewer/jei/  JEI backend: recipe extraction, transfer handlers with our own context, lookups
viewer/emi/  EMI backend; viewer/rei/  REI backend
transfer/  transfer through the viewer, click fallback (brewing stand, smithing table), vanilla
           place-recipe fallback
feature/   instant craft, ghost recipe, favorites, rotation lock, mod names, update message
update/    update check: GitHub release list, both release forms, version order, beta rule      - headless
search/    tooltip, tag and pinyin lookups for the search (client thread)
compat/    storage network access (terminal item lists, slots) and the Refined Storage adapter
command/   the /fastcraftbook command
ui/        overlay panel and the screen event glue
```

`index/`, `state/`, `update/` and `query/` (except `StationResolver`) do not import Minecraft classes and are tested
without a game.
`common` imports no NeoForge classes except `ModConfigSpec`, which comes from Forge Config API
Port's NeoForge API at compile time (NeoForge provides it at runtime).

## License

MIT, see [LICENSE](LICENSE). This covers the code, the icon and the GUI sprites, so modpacks may include the mod
freely.

### AI disclosure

Fast Craft Book is developed with the help of AI coding tools. No image comes from an AI generator: the icon and
the GUI sprites are pixel art drawn by the mod's own scripts (`tools/icon.py`, `tools/sprites.py`), and the
screenshots in this README and on the mod page are real in-game captures, most of them taken automatically by
the test client.

Bug reports and ideas: [GitHub issues](https://github.com/0verEngineer/fast-craft-book/issues) (forms for
[bugs](https://github.com/0verEngineer/fast-craft-book/issues/new?template=bug_report.yml) and
[ideas](https://github.com/0verEngineer/fast-craft-book/issues/new?template=feature_request.yml), see
[Diagnostics and bug reports](#diagnostics-and-bug-reports)).
