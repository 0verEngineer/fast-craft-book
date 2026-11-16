# Fast Craft Book

**A fast, client-only recipe book for big modpacks: see what you can craft right now, at any station. For JEI, EMI and REI.**

Fast Craft Book adds a recipe book panel next to every container screen your recipe viewer (JEI,
EMI or REI) can move ingredients into: crafting table, inventory, furnaces, brewing stand, smithing table, AE2 terminals, Refined
Storage grids, Mekanism QIO dashboards, Sophisticated Storage crafting upgrades and other mod
GUIs. It answers one question: *what can I craft right now, here?*

![The book next to the player inventory, listing what can be crafted](images/book-inventory.png)

## Fast, even with hundreds of thousands of recipes

The previous recipe books asked every recipe collection "can I craft this?" on every open. In a
pack like ATM10 that took about 8 seconds each time. Fast Craft Book asks the other way round:
which recipes are touched by the few dozen item types you carry?

- **One-time index build in the background.** About six seconds for ~283,000 recipes, while you
  play. It is cached on disk, so later starts load it in a fraction of a second.
- **Opening the book costs milliseconds.** Opening, paging and updating after an inventory change
  depend on what you carry, not on how many recipes the pack has.
- **Search as you type** with the syntax of your recipe viewer: names, `@mod` (name or id),
  `#tag`, `$tooltip`, `-word` to exclude, `a|b` for either and `"quoted words"`.
- **Quiet logs:** one line per index build, nothing per recipe.

## Features

- **Craftable first.** Craftable recipes are listed first and keep their place while you craft,
  so the recipe you just used does not jump away.
- **Craftable only.** A checkbox shows only what you can make right now.
- **Instant craft.** A switch makes a click craft the recipe and put the result into your
  inventory; Shift crafts as many as possible.
- **Crafting intermediates.** Missing planks or sticks? If they can be crafted here from what you
  have, the recipe gets a violet frame and a click crafts the intermediates first
  (configurable depth, default 2 levels).
- **Storage networks.** In AE2 terminals, Refined Storage grids and Mekanism QIO dashboards the
  items in the network count too, and a click takes the ingredients from there. Sophisticated
  Storage chests and backpacks with a crafting upgrade count their contents as well.
- **Machines.** Items in a furnace's input and output slots count; results can be used right away.
- **Alternatives** of the same result are grouped; the item's own recipe is preferred over extra
  recipes a pack adds.
- **Favorites** (own tab, on top of every tab), **fullscreen mode, creative tab filters, ghost recipes, recipe and usage lookup in your viewer.**
- English and German, every option explained in the settings screen.

![Fullscreen mode with the craftable recipes of a crafting table](images/gallery/fullscreen.png)

![A torch craftable via intermediates, marked with a violet frame](images/gallery/intermediates.png)

![The book next to an AE2 crafting terminal, counting the items in the network](images/gallery/ae2-terminal.png)

![Grouped alternatives: sticks from planks or from logs](images/gallery/alternatives.png)

## Keys

| | |
|---|---|
| Toggle the panel | **F8** or the book button |
| Fullscreen | **Shift+F8** or the button in the panel header |
| Transfer a recipe | left click, **Shift** + click for as many as possible |
| Favorite / unfavorite | **A** or middle click over an entry |
| Recipe / usages in the viewer | **R** / **U** over an entry |
| Choose another alternative | hold **Left Alt** and use the mouse wheel |

All keys can be rebound, all options are in the mod's config screen.

## Requirements

- Minecraft 1.21.1, NeoForge 21.1 or Fabric (with Fabric API and Forge Config API Port; Mod Menu
  shows the settings)
- One recipe viewer: JEI 19.52 or newer, EMI 1.1.20 or newer, or REI 16
- **Client only.** Nothing is needed on the server.

## Links

- Source code and issues: https://github.com/0verEngineer/fast-craft-book
- License: MIT
