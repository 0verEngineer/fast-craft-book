# Fast Craft Book

**A fast, client-only recipe book for big modpacks: see what you can craft right now, at any station. For JEI, EMI and REI.**

Fast Craft Book adds a recipe book panel next to every container screen your recipe viewer (JEI,
EMI or REI) can move ingredients into, on Minecraft 1.20.1, 1.21.1, 1.21.11, 26.1.2, 26.2 and 26.3 with NeoForge
(Forge on 1.20.1) or Fabric: crafting table, inventory, furnaces, brewing stand, smithing table, AE2 terminals, Refined
Storage grids, Mekanism QIO dashboards, Sophisticated Storage and Traveler's Backpack crafting upgrades and other mod
GUIs. It answers one question: *what can I craft right now, here?*

![The book next to the player inventory in a modpack: craftable recipes first, then the ones craftable via intermediates (violet frame)](images/book-inventory.png)

## Fast, even with hundreds of thousands of recipes

The previous recipe books asked every recipe collection "can I craft this?" on every open. In a
pack like ATM10 that took about 8 seconds each time. Fast Craft Book asks the other way round:
which recipes are touched by the few dozen item types you carry?

- **One-time index build in the background.** About five seconds for ~283,000 recipes, while you
  play. It is cached on disk, so later starts load it in about two seconds, also in the background.
- **Opening the book costs milliseconds.** Opening, paging and updating after an inventory change
  depend on what you carry, not on how many recipes the pack has.
- **Always where you want it.** Move and resize the book per kind of screen; it adapts to the GUI scale and the window size.
- **Search as you type** with the syntax of your recipe viewer: names, `@mod` (name or id),
  `#tag`, `$tooltip`, `-word` to exclude, `a|b` for either and `"quoted words"`.
- **Quiet logs:** one line per index build, nothing per recipe. A separate debug log and a copyable diagnostics
  report for bug reports are one setting away.

## Features

- **Craftable first.** Craftable recipes are listed first and keep their place while you craft,
  so the recipe you just used does not jump away; the Sort button sorts again right away.
- **Craftable only.** A switch shows only what you can make right now; what stops being craftable while
  the screen is open stays in place, marked, until you reopen it or press Sort (configurable).
- **The result you get.** Recipes whose result depends on the ingredients (furniture in the wood
  it is made of) show the variant your items make.
- **What is missing.** The tooltip of a recipe you cannot craft names the missing ingredients and how many.
- **Instant craft.** A switch with three states, cycled by a click: off (a click only puts the recipe into
  the crafting grid), intermediates only (the intermediates are crafted, the recipe is put into the grid) and
  instant (a click crafts the recipe and puts the result into your inventory; in a backpack or storage with a
  crafting upgrade into the storage itself first, until it is full, where the upgrade is set that way); Shift
  crafts a stack (64 items, configurable).
- **Crafting intermediates.** Missing planks or sticks? If they can be crafted here from what you
  have, the recipe gets a violet frame and a click crafts the intermediates first or, with instant craft
  off, puts the first missing intermediate into the grid (configurable depth, default 2 levels).
- **Storage networks.** In AE2 terminals, Refined Storage grids and Mekanism QIO dashboards the
  items in the network count too, and a click takes the ingredients from there. Sophisticated
  Storage chests and backpacks and Traveler's Backpack backpacks with a crafting upgrade count their contents
  as well (which of these mods exist
  depends on the Minecraft version and loader, see below).
- **Machines.** Items in a furnace's input and output slots count; results can be used right away.
- **Alternatives** of the same result are grouped; the item's own recipe is preferred over extra
  recipes a pack adds, and conversions between two items come last.
- **Favorites** (own tab, on top of every tab), **fullscreen mode, creative tab filters, ghost recipes, recipe and usage lookup in your viewer.**
- **Update check.** Once per game start, a chat message tells you when there is a newer version for your
  Minecraft version and loader, with links to the release (betas only if you run a beta).
- English and German, every option explained in the settings screen.

![With "craftable only" off: craftable recipes, craftable via intermediates (violet) and not craftable (red)](images/gallery/all-recipes.png)

![Search by mod (@bettacraft): every recipe of the mod, the ones not craftable in red](images/gallery/search-mod.png)

![Search for "glass"](images/gallery/search-glass.png)

![The book made narrower with the resize button in its corner](images/gallery/resized.png)

## Keys

| | |
|---|---|
| Toggle the panel | **F8** or the book button |
| Fullscreen | **Shift+F8**, **Shift** + click on the book button, or the button in the panel header |
| Transfer a recipe | left click, **Shift** + click for as many as possible (instant craft: one stack, configurable) |
| Craft a certain number | **Ctrl** + mouse wheel over a craftable recipe (**Shift**: steps of 16, both configurable), then click |
| Favorite / unfavorite | **A** or middle click over an entry |
| Recipe / usages in the viewer | **R** / **U** over an entry |
| Choose another alternative | hold **Left Alt** and use the mouse wheel |

All keys can be rebound, all options are in the mod's config screen.

## Requirements

One file per Minecraft version and loader. Every version has the same features and gets every fix.

| Minecraft | Loaders | Recipe viewers | Storage mods |
|---|---|---|---|
| 1.20.1 | Forge 47, Fabric | JEI 15.20+, EMI 1.1.20+, REI 12 | Forge: AE2, Refined Storage, Mekanism QIO, Sophisticated Storage; Fabric: AE2 |
| 1.21.1 | NeoForge 21.1.200+, Fabric | JEI 19.52+, EMI 1.1.20+, REI 16 | NeoForge: AE2, Refined Storage, Mekanism QIO, Sophisticated Storage, Traveler's Backpack; Fabric: Refined Storage, Traveler's Backpack |
| 1.21.11 | NeoForge 21.11, Fabric | JEI 27.36+, REI 21.11 | NeoForge: Sophisticated Storage, Traveler's Backpack; Fabric: Traveler's Backpack |
| 26.1.2 | NeoForge 26.1.2, Fabric | JEI 29.35+, REI 26.1 | NeoForge: AE2 (beta), Refined Storage, Sophisticated Storage, Traveler's Backpack; Fabric: Refined Storage, Traveler's Backpack |
| 26.2 | NeoForge 26.2, Fabric | JEI 30.30+, REI 26.2 | NeoForge: AE2 (alpha), Sophisticated Storage, Traveler's Backpack; Fabric: Traveler's Backpack |
| 26.3 | NeoForge 26.3, Fabric | JEI 31+, REI 26.3 | NeoForge: AE2 (alpha), Sophisticated Storage, Traveler's Backpack; Fabric: Traveler's Backpack |

- Fabric needs Fabric API and Forge Config API Port; Mod Menu shows the settings (from 1.21.1 on; on 1.20.1 the
  options are in the config file).
- One recipe viewer is needed. EMI has builds only up to 1.21.1.
- **1.20.1** has no Traveler's Backpack support (its 1.20.1 versions have their own crafting), and instant craft
  does not put a result into the storage of a Sophisticated crafting upgrade there.
- **Client only.** Nothing is needed on the server. From 1.21.2 on the client no longer receives the recipes, so on
  a server the book sees what your recipe viewer sees there (as in any modpack).
- **Network:** once per game start the mod asks GitHub's public release list (`api.github.com`) for a newer version;
  no personal data is sent. Switch it off with the option "Check for updates" (`checkForUpdates`).

## Bug reports

Set "Log level" to DEBUG in the settings, reproduce the problem, then press "Diagnostics: Copy to clipboard" (or
type `/fastcraftbook diag`) and paste the report into a
[GitHub issue](https://github.com/0verEngineer/fast-craft-book/issues/new/choose), together with `logs/latest.log`
and `logs/fastcraftbook-debug.log`.

## Links

- Source code and issues: https://github.com/0verEngineer/fast-craft-book
- License: MIT
- AI disclosure: developed with the help of AI coding tools. No image comes from an AI generator; the screenshots
  on this page are real in-game captures of the mod.
