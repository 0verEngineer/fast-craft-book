# Changelog

## 0.1.0 - unreleased

First version.

### Measured in the dev client

Vanilla 1.21.1 plus 100,000 synthetic JEI crafting recipes (102,457 in total), Windows,
`runTestClient -Psynthetic=100000`:

| | target | measured |
|---|---|---|
| `idx.build` (background) | < 5000 ms | 570-750 ms |
| `idx.cacheload` | < 200 ms | 140 ms |
| `idx.memory` | < 50 MB | 24 MB (estimate) |
| `casc.full` | < 50 ms | 0.4 ms |
| `casc.delta` | < 5 ms | 0.003 ms |
| `open` (list build + exact check of page 1) | < 5 ms | 1.4 ms |
| `page` | < 2 ms | 0.004 ms |
| `search` (first key / next key) | < 20 ms | 6.1 / 2.5 ms |

These numbers are not the acceptance measurement: synthetic recipes are almost all simple
shapeless crafting recipes (path 1). The real server with ~98,700 recipes, many of them mod
categories (path 3), still has to be measured with `-Dfastcraftbook.diag=true`.

### Decisions and deviations from the plan

- **Slot structure (V1):** `createRecipeLayoutDrawable` works without rendering (0.03-0.05 ms
  per recipe) but also builds widgets. The index uses the cheaper path JEI itself uses for
  lookups: a recording `IRecipeLayoutBuilder` passed to `setRecipe`. In the dev client its
  slots match JEI's layout for every non-vanilla recipe.
- **Transfer (V2):** an addon can call `transferRecipe(context, doTransfer)` with its own
  `IRecipeTransferContext`; JEI builds the same kind of value object internally.
- **Informational JEI categories** (tag pages, information, fuel, compostables) are not indexed.
- **Component variants:** potions and similar items differ only by components. Recipe slots
  that ask for a specific variant get their own id, otherwise every potion would match every
  brewing recipe.
- **Brewing stand:** JEI does register a transfer handler, but it requires all three bottles.
  The three bottle slots count as one requirement, and when JEI refuses, ingredient and
  bottles are moved by simulated clicks.
- **Pins** are stored by recipe id in `config/fastcraftbook-state.json`. JEI's
  `IBookmarkManager` can add and check recipe bookmarks but cannot list them, so it cannot back
  the pinned section.
- **Alternative groups:** `SELECTIVE` copies the craftable recipes of a mixed group into their
  own entry in front and keeps the full group in the back; `OFF` never splits a group.
- **Incompatible mark** marks recipes that are listed but cannot be made at the current
  station (3x3 recipes in the inventory with `showAllRecipesInSurvival`). They are never
  sorted in front as craftable.
- **`partialOnlyWhenCarrying`:** the partial marking is only shown while an item is carried on
  the cursor, and only for recipes that use that item.
- **Not carried over:** `keepCentered` (the host screen is never moved), `expandedRecipeBook`
  (dead in brbe, replaced by the fullscreen mode), the built-in recipe viewer settings
  (replaced by JEI, R/U keys) and the cosmetic `hideConfig*` options of brbe's own config
  screen (NeoForge's config screen is used). The pinyin option is listed in the config screen
  for every language but only has an effect for zh_* languages.
- **Index not built yet:** the panel shows "Building recipe index..." instead of an unsorted
  list. With the disk cache this window is a fraction of a second after the first session.
- **Keys:** F8 / Shift+F8 are unbound in the pack (F6 is taken by Ars Nouveau). A, R and U are shared with JEI but only
  taken while hovering a book entry.

### Not verified here

- Measurements on the real server (plan section 9).
- AE2 terminals and other mod GUIs in the full pack; the station detection relies only on
  JEI's transfer handlers, so they should work without special code.
- Comparison with brbe 2.3 in game (plan 7.8), including what brbe's pin overlay shows.
