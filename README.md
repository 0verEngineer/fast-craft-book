<img src="docs/images/icon.png" alt="Fast Craft Book icon: a green recipe book with a lightning bolt" width="96" align="right">

# Fast Craft Book

A fast, client-only recipe book for Minecraft 1.20.1 (Forge and Fabric), built on top of a recipe viewer
(JEI, EMI or REI). It answers one question: **what can I craft right now, at this station?**
It works in every container screen the viewer knows how to move ingredients into: crafting
table, inventory, furnaces, brewing stand, smithing table, AE2 terminals, Refined Storage grids,
Mekanism QIO dashboards, Sophisticated Storage crafting upgrades and other mod GUIs.

It replaces Better Recipe Book / Better Recipe Book Extended. Instead of asking for each of
tens of thousands of recipe collections whether it is craftable, it asks which recipes are
touched by the few dozen item types you are carrying. Opening the book costs O(inventory),
not O(recipes).

![The book next to the player inventory](docs/images/book-inventory.png)

## Fast in big modpacks

The book stays fast no matter how many recipes a pack has. After the one-time index build it
is effectively instant, also in packs with hundreds of thousands of recipes:

- **One-time build, in the background.** In ATM10 (about 283,000 recipes in 650 JEI
  categories) the recipe index is built once in about six seconds on a background thread while you
  play; the game never waits for it. It is cached on disk per recipe category, so later starts
  load it in a fraction of a second and only read again the categories whose recipes changed
  (everything when mods, tags or the language change).
- **Opening the book costs milliseconds.** Opening a screen with the book, flipping pages and
  updating after an inventory change depend on the few dozen item types you carry, not on the
  number of recipes. With 283,000 recipes the book's own work to open is a few milliseconds
  (the predecessor needed about 8 seconds on every open in the same pack).
- **Search as you type** in well under 20 ms, with the syntax of JEI, EMI and REI (mod names,
  tags, tooltips, `-word`, `a|b`), reusing the previous result while you type more.
- **Quiet logs:** one line per index build, nothing per recipe.

## Items in machines

Items in the open station's input and output slots count too: a furnace still shows a recipe as
craftable while its ingredient is in the input slot, and results in the output slot can be used
right away (a click moves them into your inventory first). Fuel slots do not count.

## Crafting intermediates

If a recipe misses ingredients that can be crafted at the same station from what you have, it
is listed right after the craftable recipes with a violet frame, and its tooltip says what will
be crafted first (default up to 2 levels: logs -> planks -> sticks -> torch). A click crafts the
intermediates and then the recipe. Depth and frame color are in the config (`intermediates`).

## Storage networks

In AE2 terminals, Refined Storage grids and Mekanism QIO dashboards with a crafting grid the
book also counts what is stored in the network, and a click takes the ingredients from there. A
recipe that is only craftable thanks to the network says so in its tooltip. Switch it off with
`countNetworkStorage` in the config. In a QIO dashboard the selected crafting window receives
the recipe, so one has to be open.

Sophisticated Storage chests, barrels and backpacks with a crafting upgrade work like a station:
the storage's slots and the upgrade's grid count, a click fills the upgrade's grid.

## Requirements

- Minecraft 1.20.1, Forge 47.x or Fabric (Fabric Loader 0.16, Fabric API and Forge Config API
  Port 8). One jar per loader. This is the `1.20.1` branch; `master` is Minecraft 1.21.1.
- A recipe viewer: JEI 15.20 or newer (developed against 15.74.0.234), EMI 1.1.20 or newer
  (1.1.24) or REI 12 (12.1.785). Without one the book only shows a hint that one is missing.
  With EMI installed next to JEI, EMI replaces JEI's runtime and the book reads from EMI;
  `recipeViewer` in the config picks one explicitly.
- No generic settings screen on 1.20.1 (neither Forge nor Forge Config API Port 8 has one): the
  options are in `config/fastcraftbook-client.toml` and are picked up when the file is saved. The
  gear button opens a small screen of the book with a button for that file and "Recipe data:
  Regenerate".
- Client only. Nothing needs to be installed on the server. JEI on the server enables JEI's
  own transfer handlers; without it the vanilla recipe-book packet is used where possible.
- Storage terminals: on Forge AE2 15, Refined Storage 1.12, Mekanism QIO 10.4 and Sophisticated
  Storage; on Fabric AE2 15 (the others have no Fabric version for 1.20.1).

## Using the book

| | |
|---|---|
| Toggle the side panel | book button at the top left, or **F8** |
| Fullscreen mode | button in the panel header, or **Shift+F8**; a click transfers and closes |
| Transfer a recipe | left click, **Shift** + click for as many as possible |
| Favorite / unfavorite | **A** or middle click over an entry (see below) |
| Show recipe / usages in the viewer | **R** / **U** over an entry |
| Choose another alternative | hold **Left Alt**; the mouse wheel then steps through them |
| Search | see below; Ctrl+F focuses the field, right click clears it |
| Flip pages | mouse wheel over the panel or the arrows |

Entries are sorted craftable first, then by item (grouped by mod, in the order the game registers
the items). While a screen is open, entries keep their place: what becomes craftable later (e.g.
sticks and slabs after crafting planks) is added at the end of the craftable entries instead of
pushing the others away, and what you can no longer craft stays where it is, shown as not
craftable. Reopening the screen sorts again (config `stableOrder`; off: sorted again on every
inventory change). A craftable group of alternatives
always shows and crafts the same one: the item's own recipe (e.g. sticks from planks) before
extra recipes a modpack adds (e.g. sticks from logs), otherwise the first craftable one;
uncraftable groups rotate through their alternatives. A light slot means craftable, a red one not; an amber
corner means you have some of the ingredients, a red cross that the recipe cannot be made at
this station. The switch at the bottom right toggles **instant craft**: a click then crafts
the recipe and moves the result into your inventory. The checkbox next to it shows
**craftable only**: just the recipes you can make right now with your inventory.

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
| `@applied` | recipes of a mod, by its name or id (`@ae2`, `@"applied energistics"`) |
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

All keys can be rebound in the controls menu. All options are in the mod's config screen
(Mods list or the gear in the panel header), see `config/fastcraftbook-client.toml`.

`/fastcraftbook set pagesound <sound id>` changes the page flip sound (`default` restores it).

## Performance and diagnostics

Normal operation writes exactly one log line when the recipe index is built or loaded:

```
Index built: recipes=... ingredients=... idx.build=...ms ... idx.memory=...MB path1=... path3=... path4=...
Index loaded from cache: recipes=... cached=... read=... idx.cacheload=...ms ...
```

Start the game with `-Dfastcraftbook.diag=true` for aggregated timings every 30 seconds
(average/maximum and count per field) and a few lifecycle lines (JEI runtime available or
restarting, index build discarded). Nothing is ever logged per recipe.

| field | meaning |
|---|---|
| `open` | the book's own work from opening a screen (or the book) to its first complete frame |
| `open.list` | part of `open` spent on station lookup and list building |
| `open.wall` | wall clock to that frame: includes the host screen, JEI's overlay and other mods |
| `open.wait` | screen opened before the index was ready: time until it arrived |
| `page`, `search` | page flip, search query |
| `exact.page` | exact craftability checks of one page (only frames that checked anything) |
| `grid` | drawing the recipe grid of one frame, item rendering included |
| `casc.delta` | inventory change applied to the craftability state |

The index is cached in `fastcraftbook/cache/`, per recipe category: at the next start the
categories whose recipes are unchanged come from the cache (`cached=`), changed and new ones are
read from the recipe viewer again (`read=`). A change of mods, items, tags or the language
rebuilds it completely. "Recipe data: Regenerate" in the settings screen (gear button) deletes the
cache and builds the index again by hand. A recipe whose data throws while it is read is left
out, with one warning line naming a few of them.

## Building and testing

```
./gradlew build            # both jars in build/libs: fast-craft-book-forge-1.20.1-... and fast-craft-book-fabric-1.20.1-...
./gradlew test             # headless engine tests incl. 100k-recipe benchmarks
./gradlew :forge:runTestClient   # automated in-game scenario on Forge, writes run-test/fcb-devtest.log
./gradlew :fabric:runTestClient     # the same on Fabric, writes run-test-fabric/fcb-devtest.log
./gradlew :forge:runTestClient -Psynthetic=100000   # same with 100k extra JEI recipes
./gradlew :forge:runTestClient -Pstorage            # adds AE2, Refined Storage 1.12, Mekanism QIO and Sophisticated Storage
./gradlew :forge:runTestClient -Pstorage -PstorageOnly=qio   # only one of them (ae2, refinedstorage, qio, sophisticated)
./gradlew :fabric:runTestClient -Pstorage              # adds AE2 (the only one with a Fabric build)
./gradlew :forge:runTestClient -Pviewer=emi         # with EMI instead of JEI (also rei, jei+emi, jei+rei, none)
```

`-Pstorage` loads AE2, GuideME, Refined Storage and its JEI integration, Mekanism, Sophisticated
Core and Sophisticated Storage from the Modrinth maven.
AE2's JEI integration (`ae2jeiintegration`, which provides AE2's transfer handlers) has no public
maven: put its jar into `devmods/storage/` (not in git), e.g. from an ATM10 instance.

`runTestClient` creates a flat test world, opens a crafting table, the inventory, a furnace,
a brewing stand and a smithing table, clicks recipes through the loader's event path, checks
the results, takes screenshots (`run-test/screenshots/`) and quits. The test harness is a dev-only
mod: the loader-neutral part in `common/src/devtest`, the loader glue in `forge/src/devtest` and
`fabric/src/devtest`. It is never part of the release jars.

## Layout

The build uses Architectury Loom (Gradle only; no Architectury API at runtime):

- `common/`: everything that does not depend on the loader, compiled against vanilla
  Minecraft in Mojang names. The headless engine tests live here.
- `forge/`: the Forge mod (entry point, `ForgePlatform`, storage adapters for AE2, Refined Storage
  1.12, Mekanism and Sophisticated, REI's Forge plugin class, `pack.mcmeta`) and the Forge glue of the
  in-game test.
- `fabric/`: the Fabric mod (entry point, `FabricPlatform`, the access widener for the container
  position, the character forwarder for the search field) and the Fabric glue of the in-game test.
- Each loader's jar contains common too.

Packages in `common/src/main/java/org/overengineer/fastcraftbook`:

```
platform/  Platform: what common needs from the loader (mod list, paths, keys, config screen, ...)
index/     immutable inverted index (CSR int arrays), builder, disk cache format   - headless
state/     craftability state, inventory cascade, exact matcher                     - headless
query/     book list (partition, groups, favorites), search, station resolution
viewer/    recipe viewer interface and selection, component variants, cache store
viewer/jei/  JEI backend: recipe extraction, transfer handlers with our own context, lookups
viewer/emi/  EMI backend; viewer/rei/  REI backend
transfer/  transfer through the viewer, click fallback (brewing stand, smithing table), vanilla
           place-recipe fallback
feature/   instant craft, ghost recipe, favorites, rotation lock, mod names
ui/        overlay panel and the screen event glue
```

`index/` and `state/` do not import Minecraft classes and are tested without a game.
`common` imports no Forge classes except `ForgeConfigSpec`, which comes from Forge Config API
Port at compile time (Forge provides it at runtime).

## License

MIT
