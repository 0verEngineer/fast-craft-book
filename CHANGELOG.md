# Changelog

## [0.2.28] - 2026-12-30

### Choose how many a click crafts with the mouse wheel

- To craft a certain number you had to click that often or change `instantCraft.shiftAmount`. Now Ctrl + mouse wheel over a
  recipe you can craft sets the amount one by one, Shift + mouse wheel in steps of 16; down is less again. The number is shown
  on the icon and in the tooltip, and a click crafts exactly that many, whatever the instant craft switch says and also with
  Shift still held, intermediates included. It goes up to what your ingredients are enough for and ends when the mouse leaves
  the recipe. Shift + click without a number works as before, and the mouse wheel without a key still turns the pages.
- Both steps are options, `scrolling.amountStepCtrl` (1) and `scrolling.amountStepShift` (16). They count items of the result;
  a recipe that makes 4 at once goes 4, 8, 12. 0 switches a step off. It works at crafting grids and in storage terminals.

### A progress bar for long crafts

- Crafting many items, above all with intermediates, can take some seconds, and the book did not show that it was still
  working. A bar with the percentage above the footer now shows how far it is. It appears after half a second, so short crafts
  do not make it flicker.

## [0.2.27] - 2026-12-29

### The book and its button can no longer get lost

- The panel's position was kept in pixels from the screen edge. At a larger GUI scale or in a smaller window the same distance
  left no room beside the container, although there was plenty: the panel vanished (with the default options already at 1280x720
  with the automatic scale), and the button then only opened fullscreen, with no way to move or reset the panel. The layout now
  adapts to the GUI scale and the window size, also while the screen is open: the distances keep their proportion, and if that
  does not fit the panel gets narrower, moves towards the screen edge or goes to the other side of the container. It stays
  between the bookmarks or favorites of JEI, EMI and REI at the edge and the container; only in a window too small for both it
  takes their place until the book is closed. Nothing of that is saved: back at the old scale the panel is exactly where it was.
- The button was missing while the recipes were still loading and the book was closed (minutes in a large pack), and could be
  off the screen. It is now always on the screen and works in every screen the book is for, with a tooltip.
- Fullscreen opens only on request or when there really is no room beside the container; the button's tooltip says so then, and
  the book moves back beside the container as soon as there is room. F8 in fullscreen closes it and no longer also switches the
  side panel on or off behind it.
- Shift + click on the book button opens fullscreen directly; a plain click opens and closes the side panel.
- Ways back: a right click on the book button resets position and size for this kind of screen, `/fastcraftbook resetlayout`
  puts everything back to the defaults, also when nothing is visible.
- The layout follows when the container moves (the vanilla recipe book does that) and a click on a corner button without
  dragging no longer remembers a layout.
- In a panel of two or three columns the search field was covered by the buttons beside it and the pager by the switches.
  They have rows of their own there.
- The diagnostics report names the GUI scale and says what the book showed on the last container screen and why.

### Mod names with spaces in the search

- `@storage delight` only looked for mods with "storage" and items with "delight" in their names; the mod Storage Delight
  needed quotes. Words after a mod term now also count as part of the mod's name, in addition to what was found before:
  `@storage delight` finds the mod, `@create wheel` still the wheels of Create. With quotes only the mod is searched.

### The recipe that makes a new item comes before conversions

- Some mods add recipes that only turn two items into each other: Create Connected turns an item vault into an item silo
  and back. With such a pair the book could show Create's item vault as craftable via intermediates from an item vault
  (vault to silo to vault), and it showed and crafted whichever alternative came first, often the conversion instead of
  the recipe from iron sheets and a barrel. An intermediate is now never made from the item that is to be crafted, and
  recipes that make nothing new (one for one conversions with a way back, recipes that use up their own result) come
  after all others: as the shown and crafted alternative, also via intermediates, and in the list of alternatives.
  A conversion is still offered when it is the only recipe that works.
- The order of the alternatives is part of the disk cache, so its format changed and the first start builds the index once.

### Shift + click crafts one stack, configurable

- With instant craft on, Shift + click crafted as many as possible: a full grid at the crafting table, and in terminals and
  storages that refill their grid until the ingredients ran out. It now crafts up to 64 items of the result (64 planks are
  16 crafts), set by the new option `instantCraft.shiftAmount` (1 to 2304 items; 0 brings the old behaviour back). At the
  crafting table the grid is filled again when one filling is not enough (ingredients that stack to 16), and what is left in
  it goes back into the inventory. Another Shift + click on the same recipe while it still crafts adds the same amount again.
- The limit also counts for recipes crafted via intermediates. A click that only fills the grid (instant craft off) still
  takes as many as possible.

### The tooltip names the missing ingredients

- Hovering a recipe that cannot be crafted only said "Missing ingredients" or "You have 2 of 3 ingredients", where an
  ingredient counted as there with a single item although the recipe needs more. The tooltip now lists what is missing and how
  many: "3x Iron Sheet (you have 1 of 4)". Ingredients that accept several items show one of them in turn, long lists are cut
  after five lines. The same in the list of alternatives. Ingredients of other mods that cannot be checked are not named; if
  nothing can be named, the old text stays.

## [0.2.25] - 2026-12-14

### First full release

- The same mod as 0.2.25-beta.1, released as a full version instead of a beta: GitHub shows it as a normal (latest)
  release and CurseForge as a release file. Versions from here on are full releases (0.2.26, 0.2.27, ...).
  An installed full release is offered only newer full releases by the update message; installed betas get it too.
- In this version, compared with 0.2.24-beta.1: with the crafting tab of a Sophisticated Backpack or Sophisticated
  Storage closed, a recipe sent from the book now opens the tab properly (details under 0.2.25-beta.1 in CHANGELOG.md).

## [0.2.25-beta.1] - 2026-12-13

### Sophisticated Backpacks and Storage: the crafting tab opens properly on a transfer

- With the crafting upgrade's tab closed, a recipe sent from the book (a click, instant craft, a chain step) was
  transferred through Sophisticated Core's own JEI handler, which then only marked the tab as open in the menu's state.
  The screen's tab stayed closed, so the grid and the result slot were left half drawn (no tab, no items shown), and the
  next click on the tab icon closed what it thought was open instead of opening it. The book now opens the tab the way a
  click on its icon does before it transfers (the screen's tab, the menu and the server agree; a different open tab is
  closed), so the grid and the result show up as they do when you open the tab yourself. A tab that is already open
  stays as it is.

## [0.2.24-beta.1] - 2026-12-12

### The update message links to CurseForge

- The mod is on CurseForge now (https://www.curseforge.com/minecraft/mc-mods/fast-craft-book), from 0.2.23-beta.1 on.
  The chat message about a newer version had no CurseForge link because the project did not exist yet; it now has the
  **CurseForge** link next to **Direct** and **GitHub**.

## [0.2.23-beta.1] - 2026-12-12

### Items with components in custom ingredients, and a check of the result before it is taken

- A recipe whose ingredient is a custom one that asks for components (NeoForge's `neoforge:components`, Fabric API's
  `fabric:components`; the tank style conversions of BettaCraft are an example) was read from the recipe object as the
  bare item and counted as always satisfied: with any stack of that item in the inventory the entry was shown as
  craftable, and a "clear tank to textured tank" recipe was offered with only a textured tank at hand. The recipe's
  stacks that carry components are now asked for as item variants, like the viewers' own layouts do, so the entry is
  craftable only with that variant. A custom ingredient whose stacks carry no components stays as before. The check is
  exact: an ingredient that wanted "at least these components" now wants exactly them, so a stack with more components
  counts as missing (a wrong "no" instead of a wrong "yes"). The disk cache has a new format (`fcb-cache-12`) and is
  rebuilt once.
- Instant craft (and the last step of a chain) took whatever stack the result slot held when its item was the clicked
  recipe's item. A viewer without a subtype for the item (JEI and the tank) puts a different variant into the grid, and
  the book then took the wrong variant (a clear tank became a textured one). The result is now taken only if it has every
  component the clicked recipe's result declares, with the same value; extra components are fine (recipes add some when
  they are crafted: dyeing, copied data, fireworks). Otherwise nothing is taken, the craft stops and the result stays in
  the grid; the reason is in the debug log. With instant craft off nothing changes.
- Tests: the scenario `components` (`-PdevtestScenario=components`, recipe `fcbtest:component_swap` with each loader's
  components ingredient) checks the "not craftable with another variant" part, and that the result is taken only when it
  matches.

### One GitHub release per version, with every jar

- Every tag (12 per version) made a GitHub release of its own, so a version was twelve releases with one jar each, and the
  release text was the notes of that one branch. A version is now one release `v<version>` with the jars (and SHA-256 files)
  of all 12 combinations attached; its text is the notes of the 1.21.1 branch plus, under "Only in some Minecraft versions",
  the entries only the other Minecraft versions have. The update check reads both forms: the old per-combination releases and
  the new shared one (it offers a combination once its own jar is attached). Release tooling only; the game is not affected.

## [0.2.22-beta.1] - 2026-12-08

### The cached stand at the world join is removed again

- 0.2.21 showed the cache file's entries a second after the join, before JEI was done, with an amber hint. That stand
  could only be looked at: clicking, the ghost recipe, instant craft and "show recipe/usages" were off (the file has
  no handles of the viewer and its recipes may be old), so it did not help anyone craft. It is removed, together with
  what only it needed: the early load of the cache file, the hint, the blocked clicks and their tooltip, the empty
  category icons, the screen stations remembered in `fastcraftbook-state.json` (an old `stations` entry in the file is
  ignored and dropped at the next write) and `early=` in the index line. The book is back to the logic of 0.2.20:
  it shows the waiting text and then the percentage of the index until the complete index is there, and only then
  entries, all of them usable. Moving and resizing the book, the waiting text and the background check stay.

### Percentage in the waiting text

- While JEI/EMI Optimizations adds its recipes (the long part of the wait, minutes in ATM10) the waiting text now ends in
  the percentage the mod shows on its own loading bar ("Waiting for JEI to finish loading recipes... 42 %"). It is read
  from the mod (`Load.progress()`), not estimated, and only shown while the mod reports it: without the mod, or with a
  version that has no such method, the text has no percentage.

## [0.2.21-beta.1] - 2026-12-08

### Move and resize the book with the mouse

- The panel's place and size could only be set in the settings (side, distances, columns), by trial and error. Two small
  buttons in the panel's corners now do it: the four-way arrow at the top right moves the book, the diagonal arrow at the
  bottom corner on the container's side resizes it (height to the pixel, width in whole columns; on the right side the
  book grows to the left). Only a press on a button starts the drag; the JEI/EMI/REI overlay follows live. Past the middle
  of the container the book switches sides. The layout is kept per kind of screen in `fastcraftbook-state.json` (at most
  64, oldest first out); screens without one use the panel settings as before. Holding Shift when you let go writes the
  layout into the panel settings instead (the default for all screens). A right click on a button resets that part
  (position or size) of this screen; the settings page has "Book positions: Reset all". Nothing is written while dragging,
  only once at the release.

### The book is usable at the world join, from the cache file

- JEI rebuilds its runtime every time a world is joined and JEI/EMI Optimizations adds recipes for minutes
  after that (ATM10: about 2.5 minutes from the join to the first entry in the book, at every login, also the
  second one without a restart). The cache file was only read after that. Now it is read at the join, as soon as
  the world is there: when the part of the cache key that does not need recipes (game, mods and versions, items
  and their names, tags, language, hidden recipes, viewer) matches a file, the book shows its entries after
  about a second, with the hint "Cached recipes, may be outdated - waiting for JEI..." and, while the normal build
  runs, "... - checking... N %". Then the index built from the viewer replaces it as before (the order, page and search
  of the open book stay), followed by the background check of 0.2.19, so a recipe that changed meanwhile is right in
  the end. The stand from the file is only for looking: clicking an entry, the ghost recipe, instant craft and "show
  recipe/usages" are off until the viewer's own index is there (the tooltip says so), because the file's recipes may be
  old and have no viewer behind them; nothing can craft a wrong recipe from it. The station of a screen (which
  categories belong to it) is remembered per screen type in `fastcraftbook-state.json` from the last time it was
  opened; a screen type never opened before shows the "waiting" text until the viewer is ready. Without a cache file
  nothing is shown early. The index line of the log gets `early=<ms>` when a provisional index was shown first.

### The book says what it waits for

- While JEI (or EMI, REI) was still loading its recipes, the book said "Building recipe index..." for minutes
  (ATM10 with JEI/EMI Optimizations: about 2.5 minutes after every login, JEI rebuilds its runtime each time). That
  looked like the whole index being generated again, although the cache file was used a moment later and our own work
  took under two seconds. The book now says "Waiting for JEI to finish loading recipes..." (with the viewer's name)
  until the viewer is ready; the percentage of the build or load starts after that.

## [0.2.20-beta.1] - 2026-12-08

### The background check keeps checking every category

- 0.2.19 stopped checking a category after two checks that found it different (mods generate example recipes with
  random parts, ATM10: about 33 of 646 categories, among them crafting and anvil, differ at every login). That hid
  exactly the case the check is for: a script or datapack that changed a recipe of such a category without exposing
  its ingredients stayed old in the book until "Regenerate". There is no such lock any more. Every category whose
  recipes differ from the file is read again at every login, even if it differs every time, so the book always shows
  what the recipe viewer gives now. All of them are replaced together: one new index, one publish and one write of
  the cache file per check, and the replacement does not start another check. Cost on an ATM10 pack with such
  categories: one rebuild of those categories on a background thread after each login. The result item's components
  are part of the hash again (they are in the index and decide which recipes form one entry). Cache files of
  0.2.19 are not used (`fcb-cache-11`), the first start builds once. `logLevel = DEBUG` adds `idx.replace` (categories
  read again, build and file time).

### The book stays as it is when the index is replaced

- When the check replaces the index while a book is open, the book used to forget which entries it had shown in
  place (the stable order) and its selected category. It now keeps the order of what was shown (matched by recipe
  key), the selected category (by id), the page and the search text.

## [0.2.19-beta.1] - 2026-12-07

### Changed recipes of mods are found after a cache load

- The disk cache hashed a recipe only through its ingredients and result as the recipe object exposes them. Many
  mod recipe classes (about 130,000 of ATM10's 286,000 recipes) expose nothing, so a script or datapack that changed
  such a recipe under the same id, or another server with the same mods and other scripts, left the old slots,
  amounts and result in the book until the whole index was rebuilt. The file now also stores, per category, a hash of
  what the extraction delivered (recipe keys, slots, items by registry name, amounts, result). After a cache load the
  index thread reads the categories that came from the file once more in the background and compares; a category that
  differs is read again, the index is replaced and the file written anew. The book loads as fast as before and is
  usable meanwhile; a changed recipe shows its old content for a few seconds after the login and then corrects itself.
  The cost is one extraction's worth of CPU on a background thread after every login that hits the cache. Cache files
  of older versions are not used (`fcb-cache-10`), the first start builds once. Categories with generated examples that
  change from session to session (ATM10: 41 of 646, e.g. crafting, anvil) differ at every check; after two checks that
  found them different they are not checked any more, so a pack that did not change ends up without a second index
  (a real change in such a category shows only after Regenerate). `logLevel = DEBUG` logs one line per
  check (`idx.verify`, categories checked and different) into the debug log; `latest.log` gets nothing new.

### Progress while the index builds

- The book said "Building recipe index..." without a hint how long it would take. It now shows a percentage, weighted
  by recipes (hashing and extraction), "Building recipe index... 42 %" for a build and "Loading recipe index... 80 %"
  for a load from the cache. During the background check after a load, a small gray hint in the footer says
  "Checking recipes in the background... 35 %"; the book is fully usable meanwhile. German texts included.

## [0.2.18-beta.1] - 2026-12-05

### Entries stay in place after crafting

- With the stable order on (the default) and "craftable only" off, an entry that stopped being craftable by a
  count change alone (an ingredient went from 2 to 1 while you crafted; no item type appeared or vanished) slid
  behind the craftable entries, so the list reordered under the mouse after crafting. The entries shown as
  craftable now stay where they are, drawn as not craftable, new craftable entries are appended behind them, and
  reopening the screen or Sort orders the list again, like the "craftable only" option already did. Cost is
  proportional to the entries shown, not to the recipes.

## [0.2.17-beta.1] - 2026-12-05

### Instant craft

- A stack you picked up yourself right after an instant craft in a storage terminal or backpack could be put down
  again by the book: the check that puts a stray stack left by the book's own clicks back (0.2.15) looked at whatever
  was on the cursor during the two seconds after the craft. It now ends at the first mouse press or key press of the
  player, so only what the craft's own clicks left is ever put down.

### Test client (development only, not in the release jar)

- On 26.2 and 26.3 every `runTestClient` run ended with a crash report (`Invalid atlas id: minecraft:gui`) and Gradle
  reported a failure after `RESULT OK`: the scenario ended with `exitWorldAndClose()` inside the client tick, which
  closed the atlases while the same tick still rendered a frame. It was added because `stop()` alone left the game
  hanging (the JVM stays alive on idle non-daemon executor pools after vanilla's shutdown), so the crash handler's exit
  was what ended the run. The test client now stops the game the vanilla way and ends the process from a daemon thread
  once the client thread is done: no crash report, Gradle exit 0.

## [0.2.16-beta.1] - 2026-12-05

### Instant craft switch with three states

- With instant craft off, a click on a recipe that is only craftable via intermediates (violet frame) still crafted
  the whole chain for you: planks, sticks, and so on, up to the recipe. Off was meant to craft nothing. The switch
  at the bottom right now has three states, a click cycles through them, each with its own mark and tooltip:
  **off** (red cross) puts only the clicked recipe into the crafting grid, and for a recipe that needs intermediates
  the recipe of the *first missing intermediate* (you craft it yourself and click again; nothing is crafted for
  you); **intermediates** (violet double chevron) crafts the intermediates and puts the recipe itself into the grid,
  which is what "off" used to do; **instant** (green check) is the old "on": everything is crafted and the result
  taken. Shift in terminals and storages works as before. The config key `instantCraft.enabled` became
  `instantCraft.mode` (OFF, INTERMEDIATES, INSTANT); an old `enabled = true` is read as INSTANT, `false` as OFF
  (the file is migrated before the config loads). New sprite `switch_chain` (`tools/sprites.py`).

### Craftable only keeps used up entries in place

- With "craftable only" on, an entry that was craftable and no longer is (the last ingredient used up while the
  screen is open) dropped out of the list and the entries behind it moved up, so the page changed under the mouse
  while you crafted; whether it did depended on whether the list had been rebuilt in between. New option
  `craftableOnly.keepPlace` (default on, like `stableOrder`, which it needs): such entries, and favorites, stay where
  they are, shown as not craftable, until the screen is reopened or the Sort button is pressed, which applies the
  filter fully again; new craftable entries are appended. The entries are moved into the kept part when the counts
  change, no rebuild of the list is needed (nothing O(recipes)). Off: the filter follows the inventory on every
  change (entries that stop being craftable drop out, the order of the others stays).

### Test client (development only, not in the release jar)

- Scenario checks for all three instant craft states with a recipe via intermediates (what was crafted, what lies in
  the grid, the second click), the click cycle and the marks of the switch, the migration of the old boolean (also
  through the real config spec), and craftable only with and without `keepPlace` (position, not craftable marking,
  reopening). New `-PdevtestScenario=order` runs only the order checks.

## [0.2.15-beta.1] - 2026-12-05

### Instant craft

- Instant craft in a storage terminal or backpack could leave a stack on the cursor. It chooses the slots for the
  result from the client's copy of the menu; when the server's packets of the transfer were only partly applied
  (a loaded machine), a slot that looked empty already held an item on the server, the click swapped, and the
  server's correction left that item on the cursor (glass in Traveler's Backpack's beacon craft, once in a
  while, found in the test client). A few ticks after the clicks the stray stack is now put down like a result
  would be (storage first or inventory first, as the storage's switch says), and nothing is lost.

### Test client (development only, not in the release jar)

- Checks for fixes that had none: a recipe that throws while it is read is skipped, counted and named in exactly one
  warning line with REI as well, not only with JEI (the REI test plugin registers one; new
  `-PdevtestScenario=index` runs only the index checks); Sophisticated's "shift click into storage" switched off
  sends an instant craft's result to the inventory first; Traveler's Backpack set down as a block and opened by a
  right click (`-PstorageOnly=travelers-placed`); and an instant craft while Traveler's result slot refuses pickups
  (crafting tab closed) moves nothing and leaves nothing on the cursor. There is no EMI build for this version.
- The stray stack on the cursor (above) has a check that makes the stale slot on purpose.

### Development runtime

- Checked again on 2026-12-05: Refined Storage and Mekanism have no build for 26.3, AE2 no Fabric build, EMI none.
  The reasons in `gradle/dev-mods.json` carry the new date.

## [0.2.14-beta.1] - 2026-12-05

### Loading times of the recipe index

- The first build of the index took 9.4 s in ATM10 (287k recipes) and loading it from the disk cache 3.3 s, almost
  all of it in the content hash that the cache compares per category: one mod's 107 crafting recipes (its
  `getIngredients()` builds new ingredients with thousands of stacks on every call, ~20 ms each) cost 2.3 s there
  and the same again while the index was read. Three changes:
  - The content hash now runs on up to four daemon worker threads (`min(4, cores - 1)`), joined before the build goes
    on and cancelled with it; the keys, the lookups into the viewers and the recipes of the categories in the option
    `mainThreadCategories` stay on the index thread. The hash is the same as before for the same input, whatever the
    number of threads (the cache files of 0.2.13 stay valid).
  - Per build, the slow ingredient lookups (a first call of at least 1 ms) are remembered by recipe and ingredient
    and shared between the hash and the reading of the recipes; the memory is dropped when the build is over. The
    second pass no longer pays for them.
  - Also without a cache file the hashes are now computed before the index is built (they are needed for the file
    anyway), which is what lets the reading find the remembered lookups.
  Measured in ATM10 (copy of the pack instance, `-Dfastcraftbook.diag=true`): first build `idx.build` 9.3 s to 4.5 s,
  cache load `idx.cacheload` 3.3 s to 1.8 s (the key from 2.7 s to 1.1 s). The log shows the thread count in the
  DEBUG line `index key parts`; a recipe whose content throws while it is hashed is counted there (the build still
  reports it once as a recipe that could not be read).

## [0.2.13-beta.1] - 2026-12-04

### Robustness of the book

- Clicking into the category row (or the "show all" button of an empty page) while the recipe index was gone (a viewer
  restart after `/reload`, a language change, regenerating) threw an exception in the mouse handler and could crash the
  game. The book now drops everything it kept from the old index and ignores such clicks until the new index is there.
- Ctrl+F is now an option and a key. The book used to take the key on every screen with a book, so JEI's, EMI's and
  REI's own Ctrl+F never ran. New key `Focus search field` (default Ctrl+F, rebindable; on Fabric Ctrl is fixed) and
  new option `searchFocus`: `BOTH` (default) focuses the book's field and lets the key reach the viewer, which focuses its
  own field, while what you type is passed on to the viewer's field; `BOOK` is the old behaviour; `VIEWER` leaves
  the key to the viewer. A typed character is never delivered twice.
- Fabric: after Ctrl+F (without a click into the book first) and after the screen was set up again (resize, back from
  JEI), typed characters did not reach the book's search field. The forwarder widget is now focused whenever the
  book's field has the focus.
- The book's keys (A, R, U and the swallowed drop and hotbar keys) fired while you typed into a text field of the
  screen, such as the search of a storage terminal or the name field of an anvil, if the mouse was over an entry. They now
  stay out of the way while such a field has the focus.
- Fabric (1.21.1 and the other versions with obfuscated class names in production): a furnace's fuel slot was
  recognised by its class name, which is obfuscated in the release jar, so logs in the fuel slot made charcoal look
  craftable. Vanilla's fuel slots are now recognised by type and position.
- A plain recipe click did not end a running multi-step craft; its next step overwrote the transfer. It now ends it, and
  a chain also stops when the recipe index it was planned on is replaced.
- The category row of a station with more categories than fit the panel can now be scrolled (mouse wheel over the row,
  arrows at its ends, the selected category is scrolled into view when the book opens), and only the drawn categories
  react to a click; before, clicks next to the drawn cells chose hidden categories and the rest was unreachable.
- A hand-edited or damaged `fastcraftbook-state.json` with `null` values no longer makes opening a screen throw, and
  the file is written only when the book's position changed.
- A broken storage adapter (a mod update changed what it relies on) is reported once with a warning instead of silently
  counting nothing; the report no longer shows `Index build failed{}` and a failing debug log closes its file.
- Brewing: the bottles are placed one at a time like the ingredient, so a mod that makes potions stackable does not
  leave the rest on the cursor.
- Multi-step crafting: a water bottle (or another component variant) counted twice in the planner of intermediates, once as
  "any potion" and once as "a water bottle", so a recipe that needed both was offered as craftable via intermediates
  with a single bottle and the chain then stopped halfway. The planner now takes a variant stack out of both counts.
- Instant craft stopped in AE2's crafting terminal. The check added in 0.2.11 (stop when the result slot does not give the
  result out, which is what Traveler's Backpack's result slot does while its crafting tab is closed) asked every result
  slot, but AE2's slot refuses vanilla pickups and crafts through its own click handling. The check now applies to
  vanilla result slots only and leaves result slots of a mod's own class to their screen.

### Disk cache and index thread

- A damaged cache file that still parsed (garbage behind a valid header, for example after a full disk or a crash)
  made the index build fail, and since the file and its key stayed, every following start failed the same way until
  "regenerate recipe data" was used; a garbage length could even end in an `OutOfMemoryError`. The cache file now ends
  in a CRC-32 and lengths are checked against what is left; a file that fails to read, or a build that fails while
  using it, deletes the file, writes one warning and builds once without it. Left-over `.tmp` files of a crashed write
  are cleaned up. The cache prefix is `fcb-cache-9`, so the first start builds the index once.
- "Regenerate recipe data" could be undone by a build that had already passed its checks: it wrote its cache file after
  the regeneration cleared the directory, and the new build loaded it. A build checks that it is still current before it
  writes, and two builds with the same key no longer write one temporary file.
- Two index builds that overlapped (a rebuild starting within about 100 ms of the previous one, in a small pack or on a
  cache hit) shared one pair of fields for the work handed to the client thread: the older build could delete the newer
  one's work, which then waited forever with no index until the next rebuild, or the newer build's recipes were read
  by the older build's step and stored without the categories that should have been read on the client thread. The
  work and its result are now one object per build and the older build only removes its own.
- The option `mainThreadCategories` was not part of the disk cache and a change did not rebuild the index: a category
  you listed because it gives wrong data off the client thread came back unchanged from the cache after a restart,
  until "regenerate recipe data". The category's cache hash now depends on the option, and a change of the option
  rebuilds the index at once; only the listed (or no longer listed) category is read again, the rest comes from the cache.
- After leaving a world, `/reload` or a server change, the search, the pinyin matcher and the storage network counts
  kept the whole old recipe index (and the recipe objects of the old viewer) in memory until something replaced them.
  They are released with the index now.
- Switching the language in a world: the search names of the recipes stayed in the old language until "regenerate recipe
  data". Vanilla sets the language option at once and swaps the language only when the resource reload ends; the book
  built the index in between with the old names and stored it under the new language, and the rebuild after the
  reload took exactly that file from the cache. The book now waits for the reload to end and rebuilds when the loaded
  language itself changed (a resource pack with language files counts too), and the cache key contains a hash of the
  items' translated names.
- The categories of a station were remembered per menu class. A mod that uses one menu class for several machines with
  different menu types (and recipe viewer handlers per type) showed the first machine's recipes at all of them until
  the index changed. They are remembered per menu class and menu type now.

### Performance

- Switching between the inventory and a crafting table (or any other pair of stations with intermediates) rebuilt the
  planner for crafting intermediates every time: a producer map over the station's recipes, a second craftability state
  and a few arrays the size of the index. The last three planners are kept now. Measured in ATM10 (287k recipes, Minecraft 1.21.1), ten
  alternating opens of inventory and crafting table: average `open` 6.2 ms to 3.3 ms, `open.list` 4.2 ms to 1.4 ms.
- A storage network with thousands of distinct component stacks (enchanted books, damaged tools) was queried
  with a memory of 4,096 remembered "not a variant" stacks that was cleared completely when full, so every query
  of such a network encoded most stacks again. 12,000 distinct stacks cost 29 ms per query in ATM10; the oldest quarter
  of 16,384 remembered stacks is forgotten now instead, and the same query takes about 5.5 ms.
- With `logLevel = DEBUG` the debug log has two lines per index build that say where the time went: the cache key (item
  names, mods and tags, categories) with the five categories that took longest to hash, and the eight that took
  longest to read. In ATM10 one category, `minecraft:crafting`, is 2.5 to 2.9 s of the 2.7 to 3.1 s cache key and
  3.2 s of the 5.9 s extraction (107 recipes of one mod need ~21 ms each to list their ingredients).

- The key of the alternatives lock (Left Alt by default) was read from the keyboard once per cell of the grid in every
  frame; it is read once per frame now.

### Update check, diagnostics and texts

- The update message only offers links into this repository (`https://github.com/0verEngineer/fast-craft-book/`): a release
  page or a download link anywhere else is ignored (no update, or an update without the direct link), and the next page
  of the release list must stay on `api.github.com`. The answer of a page is read up to 8 MB, and one HTTP client
  serves all pages of a check.
- Warnings and the `Debug log:` line showed absolute paths (`C:\Users\<name>\...`), and the diagnostics report, which is
  made for public bug reports, copies the last warnings. Paths in log lines are now relative to the game directory, and the
  report replaces the game directory and the home directory inside exception messages.
- The diagnostics report lists the version of Traveler's Backpack.
- The keys "Show recipe" and "Show usages" no longer say "in JEI" (they open whichever recipe viewer is active), and the tooltip
  of "Count storage network items" names Mekanism QIO next to AE2 and Refined Storage. English and German.

### Test client (development only, not in the release jar)

- A run of the in-game test client could report `RESULT OK` for a run that never finished (the old `fcb-devtest.log`
  stayed), the watchdog of a dead run could stop the game of the next run five minutes later, and Gradle reported
  success after failed checks. The log and the mod's config and state files are now deleted before a run, the
  watchdog belongs to its run and only touches its own game, the two loaders never run at once, a run has a time
  limit, and `runTestClient` fails unless the log ends with `RESULT OK`.
- A run now checks that it did what it was asked for: `-Pstorage` fails without storage mods, a misspelled
  `-PstorageOnly` or `-PdevtestScenario` fails, the storage tests compare the terminal's transfer handler with the
  expected one instead of skipping the craft checks, and a server step that throws or a server barrier that is missed
  is a FAIL line.
- The matrix also runs the test client with 280,000 synthetic JEI recipes (`-Psynthetic=280000`), so the in-game timing checks
  run at pack size, and the headless open benchmark checks its sizes (candidates, exact checks for one page) and a time
  limit of ten times the measured value instead of one second.
- The test client sends keys, the mouse wheel and clicks through the loader's own screen events (`InputTests`,
  `-PdevtestScenario=input`): F8, Shift+F8, Escape, the wheel and the pager arrows, the right click in the search field,
  the cycle lock key with the wheel, Shift+click, the drop and swap keys over the book, the book, fullscreen and settings
  buttons, R and U; a listener that is no longer registered fails them. Checks that passed without saying anything are
  sharper (the terminal's own search must hide items, the first entries instead of the first one, the tab filter, the
  brewing slots, search sync, the fullscreen and popup screenshots), a missing test recipe is a FAIL, and fixed waits became
  waits for the expected state. New headless tests cover the packages that must stay free of Minecraft imports, the
  preferred own recipe, the cascade, the extraction counters and the state file. The pack-test driver builds on every
  branch (an SDL window variant for 26.3).
- The storage mods the test client cannot load on a branch or loader (no build of the mod for that Minecraft version or
  loader) are recorded with their reason as `modGaps` in `gradle/dev-mods.json`, empty storage groups are `gaps` with a
  reason, and `DevModsManifestTest` fails when a storage mod is neither loaded nor listed (or listed although it loads).

### Fabric: old recipe viewers and Forge Config API Port

- Fabric did not check the version of the recipe viewers, so a too old JEI, EMI or REI loaded and then failed with a
  log line or an exception deep inside the book, while NeoForge and Forge refused to start. `fabric.mod.json` now has a
  `breaks` entry for each viewer, made from the same version ranges as the NeoForge / Forge descriptor, and Fabric
  Loader stops at startup with its message naming the mod and the version.
- The Fabric jar demanded exactly the Forge Config API Port version the book is built with. It now asks only for the
  oldest one that has the config API the book uses (26.3.0, the first build for Minecraft 26.3), so players with an older build are no longer turned away for nothing.

### Code and documentation cleanup (development only)

- README, CLAUDE.md and the mod page match the code again: the log lines at the normal level, where the storage adapters
  live, which packages are headless, the jar names, the CI triggers, the test client flags, the Java version Gradle needs
  (21), the index build and cache load times measured in ATM10, `/fastcraftbook get pagesound`, and the requirement
  tables per version. The mod page is the same text on every branch; what 1.20.1 lacks is listed under the table.
- About 30 unused methods, fields and overloads were removed, `PageSoundCommand` (which also holds `diag` and `get`) is now
  `FastCraftBookCommand`, and outdated comments were corrected.

### Release workflow and build (development only)

- The release workflow is split into a read-only build job and a publish job. Only the publish job has write access and
  sees the CurseForge token (in the `with:` of the two upload steps only; a small step tells whether it is set), it
  runs no Gradle, and the two release actions are pinned to a commit. The tag check also fails when the tagged commit is
  not on the branch of its Minecraft version, and no longer ends silently on a missing property.
- CI runs for changes to `docs/description.md` (only the gallery screenshots stay out of the path filter).
- `verifyReleaseJar` accepts only the descriptor of its own loader, checks `pack.mcmeta` and `build.json` for
  unexpanded placeholders, and on Fabric that the `breaks` entry is there. The root `build/libs` no longer keeps every
  old version of a loader's jar. The mods' own Maven groups come only from their author's repository.
- On Fabric, a plain `build` no longer downloads and remaps the dev runtime mods; they are added when `runClient`,
  `runTestClient` or `verifyDevMods` is asked for. `update_manifest.py` refreshes the file names of Modrinth mods.
- The pack-test scripts only touch the resolved instance copy under `packtest/`.

## [0.2.12-beta.1] - 2026-11-30

### Update check

- There was no way to learn about a new version from inside the game, and with one jar per Minecraft version and
  loader it is easy to grab the wrong one. Once per game start the mod now asks GitHub's release list (in the
  background, short timeout, no personal data) for a newer release of exactly this loader and Minecraft version
  (the release tag ends in `+<loader>-<mc>`) and, if there is one, says so once in the chat when you enter a world:
  the new and the installed version, with links to CurseForge (once the project exists), the release's jar for
  your loader and Minecraft version, and the GitHub release page. The highest version wins, whatever order GitHub
  lists the releases in.
- A beta install is offered newer betas and full releases, a full release install only newer full releases. Drafts
  and other loaders' or Minecraft versions' releases are ignored; a release without the matching jar gets no direct
  link.
- No network, GitHub's rate limit or an unexpected answer: no message, one line in the debug log (`logLevel =
  DEBUG`), nothing in `latest.log`.
- New option `checkForUpdates` (default on); off, the mod makes no request at all.

## [0.2.11-beta.1] - 2026-11-30

### Traveler's Backpack

- The book now works in Traveler's Backpack backpacks with a crafting upgrade, worn or placed, on NeoForge
  and Fabric: it shows next to the backpack, counts the items in it, and a click fills the upgrade's
  crafting grid. A click also opens the crafting tab: Traveler's only gives the result out while the tab
  is open, and its own JEI support no longer opens it with current JEI versions.
- Instant craft crafts once unless Shift is held, and puts the result where the upgrade's "shift click
  into backpack" switch says: on, into the backpack (onto stacks of the same item, then into empty
  slots) and only what does not fit into the inventory; off (Traveler's default), into the inventory
  first and the backpack after it. A full backpack no longer keeps the result in the grid; it goes to
  the inventory.
- Instant craft no longer clicks on when a result slot refuses to give its result out (it would have
  picked up the stacks it meant to fill); the result stays in the grid.

## [0.2.10-beta.1] - 2026-11-30

### Instant craft in a backpack puts the result into the backpack

- In a Sophisticated Backpacks backpack, a Sophisticated Storage chest or barrel with a crafting
  upgrade, instant craft put the result into the player inventory. It now goes into the storage
  itself, like the upgrade's own shift click: onto stacks of the same item that are not full, then
  into empty slots, and only what does not fit into the player inventory (stacks of the same item
  first, then an empty slot). If the upgrade's "shift click into storage" setting is off, the player
  inventory comes first and the storage after it, as with its own shift click.
- In AE2 terminals and Refined Storage grids the result still goes only into the player inventory,
  never into the network; the in-game test now checks that with the result's item in the network.

## [0.2.9-beta.1] - 2026-11-30

### Instant craft in storages fills partial stacks

- 0.2.8 put an instant-crafted result in a storage (the crafting upgrade of Sophisticated Backpacks and
  Sophisticated Storage, and the crafting terminals of AE2 and Refined Storage) only onto a stack that
  had room for all of it. A stack with less room was skipped, so, for example, 63 blaze powder plus a
  craft of 2 gave stacks of 63 and 2 instead of 64 and 1. Now the result fills every stack of the same
  item that is not full, in the order of a shift click, and only the rest goes into an empty slot. If
  the result does not fit into the inventory, it stays in the grid as before. The same applies to the
  steps of crafting through intermediates there.

### Instant craft after another craft in a terminal

- Terminals that refill their grid after a craft (Refined Storage, for example) still showed the
  previous recipe's result for a moment after a click on another recipe. Instant craft saw that old
  result, took it for a wrong one and gave up, so the new recipe stayed in the grid. It now waits until
  the grid shows the new result.

## [0.2.8-beta.1] - 2026-11-29

### Instant craft in storages stacks its results

- Instant craft in a storage with a crafting grid (the crafting upgrade of Sophisticated Backpacks and
  Sophisticated Storage, and the crafting terminals of AE2 and Refined Storage) put every crafted result
  into its own free inventory slot, even when the inventory already held a stack of that item. Without
  Shift these screens craft once, so the result is taken onto the cursor and put down in the inventory,
  and that always went to the first empty slot. It now goes onto a stack of the same item that has room
  for it first, like a shift click, and only otherwise into an empty slot. The same applies to the steps
  of crafting through intermediates there. Crafting tables and other stations were not affected (they
  always used a shift click).

## [0.2.7-beta.1] - 2026-11-25

### Mod list entry

- The description in the mod list still called Fast Craft Book a JEI addon and differed between the
  loaders. It now says the same on every loader: a recipe book on top of JEI, EMI or REI. The mod's
  homepage link (NeoForge / Forge mod list, Mod Menu on Fabric) points to the GitHub repository.

### One release per loader

- Every loader now has its own GitHub release and tag per Minecraft version, e.g.
  `v0.2.7-beta.1+neoforge-1.21.1`, `v0.2.7-beta.1+fabric-1.21.1` or `v0.2.7-beta.1+forge-1.20.1`, with just
  that loader's jar, instead of one release with both jars. A release can no longer be published with a
  tag that does not match its version, Minecraft version or loader: that is checked before anything is
  built.
- The images of the CurseForge description are pinned to the released commit, so the description of an
  older release keeps its pictures.

## [0.2.6-beta.1] - 2026-11-25

### No flicker at screens without recipes

- At screens the book has nothing for (Mekanism machines, the grindstone, the loom, the cartography
  table, and the stonecutter with JEI, which has no recipe transfer for it), the book appeared for
  one frame and vanished again: it drew its first frame before it had looked up which recipes belong
  to the screen. It now looks that up when the screen opens (cached per screen type, as before) and
  does not show at all at such screens. While the book was invisible there, it still reserved its
  area: JEI kept its overlay out of an empty spot and clicks into that spot were swallowed; that is
  gone too. Screens with recipes show the book from the first frame as before.

## [0.2.5-beta.1] - 2026-11-23

### Development: in-game test races

Nothing changes in the game. Two intermittent failures of the in-game test were races in the test
itself, not in the mod: the test ran its server-side steps (commands, opening a block) directly on
the integrated server, so they could overtake a close the client had just sent. The close then
closed the furnace the test had opened on the server ("furnace input slot filled by transfer" failed
with REI, whose transfer runs on the server), or a command changed the inventory while the server
still had the closed crafting table open; those updates went out for the closed menu, the client
dropped them and the server never sent them again (the client kept 16 cobblestone that were gone).
Server-side steps now wait until the server has handled everything the client sent before them, and
the test logs when the client and the server have different menus open.

## [0.2.4-beta.1] - 2026-11-23

### Development: the tests run from a fresh clone

Nothing changes in the game. For people building the mod: the test world was kept between runs, so
a result could depend on what earlier runs left in it, and the mods of the test runtime were pinned by
version only. Now everything the tests need comes from the repository and official sources, pinned by
hash:

- The mods of the in-game test runtime are listed in `gradle/dev-mods.json` with their coordinate on
  Modrinth Maven, CurseMaven or the author's maven and their SHA-1 and SHA-256; Gradle downloads them
  on the first run, a file that does not match its hash stops the run. A headless test checks that
  every test flag's mods are in the list.
- Every in-game run starts with a new test world (`-PkeepWorld` keeps the previous one).
- `tools/test-matrix.sh` runs the branch's whole in-game matrix one run after the other and writes a
  summary; the tooling for tests in a real modpack is in `tools/packtest/`.

## [0.2.3-beta.1] - 2026-11-23

### Sort button

- With `stableOrder` (default on) entries keep their place while the screen is open, so after
  crafting (64 stone into 8 furnaces) entries you can no longer make stay between the craftable
  ones until the screen is reopened. A **Sort** button at the bottom of the book, left of the
  craftable only switch, sorts the list right away like reopening the screen does: craftable first,
  then via intermediates, then the rest, favorites on top; it goes back to the first page. The label
  is "Sort" in every language (a translation could be too wide), the tooltip is translated. It is
  shown only with `stableOrder` on (without it the book sorts on every inventory change anyway). In
  a narrow book the two switches get their compact form to make room; when even that is too narrow
  the button is left out.

### The result crafting gives

- Recipes whose result is set from the ingredients when crafting (BettaCraft's aquarium cabinet in
  the wood or stone it is made of, furniture mods' material variants) only carry a fixed example
  result, and the book showed that one: the stone brick cabinet with cobblestone in the inventory,
  the oak one with cherry planks, while crafting made the right one. For a craftable entry on the
  visible page the book now assembles the recipe from the items the exact check picked, like the
  crafting grid does, and shows that result as icon and tooltip. Only for real Minecraft recipes
  (vanilla's own fixed-result recipe classes are skipped); entries that cannot be crafted, viewer-only
  recipes and recipes whose code throws keep the example. Cached until the inventory changes,
  visible page only.

### The two switches look alike

- The two switches at the bottom (craftable only, instant craft) looked different: the instant
  craft switch was vanilla's recipe book filter sprite, whose red cross has no shadow and which has
  no check mark at all when on. Both are now drawn the same way (the book's frame, the item icon,
  the check or cross with a light shadow); the instant craft switch shows a crafting table as
  before.

## [0.2.2-beta.1] - 2026-11-22

### Log level and debug log

- Finding out why the book misbehaves in someone's pack needed the JVM argument
  `-Dfastcraftbook.diag=true` (a restart, and hard to find for players), its lines went into
  `latest.log`, and the places where problems are hardest to see logged nothing at all: which
  recipe viewer the book reads from, which recipe categories a screen gets, why a clicked recipe
  was not transferred, why instant craft or intermediate crafting stopped, which storage adapter a
  terminal uses. New option `logLevel` (settings and config file, takes effect immediately):
  `NORMAL` (as before), `DEBUG` (the former diagnostic lines plus aggregated lines for all of the
  above and for changed config values) and `TRACE` (also a line per category read, screen opened
  and transfer, the same line at most once per 10 seconds). These lines go only into
  `logs/fastcraftbook-debug.log`, so `latest.log` stays as quiet as before; nothing is logged per
  recipe on any level. `-Dfastcraftbook.diag=true` still works and forces at least `DEBUG`. At
  `NORMAL` the cost is one field read per event (the in-game frame time and open measurements are
  unchanged).

### Diagnostics report

- A bug report needed several rounds of questions (which versions, which viewer, how many recipes,
  whether JEI/EMI Optimizations is installed). "Diagnostics: Copy to clipboard" at the end of the
  settings (next to "Recipe data: Regenerate"; on 1.20.1 in the book's settings screen) copies a
  short report: versions of the game, the loader, the recipe viewers and the storage mods, the
  viewer the index comes from, the index numbers, the state of JEI/EMI Optimizations, the log level
  and the last 20 warnings. The client command `/fastcraftbook diag` shows the same report in the
  chat and writes it into `latest.log`. The GitHub issue form asks for it (no field is required).

### Settings changed twice quickly

- A setting changed twice within a moment (a switch in the book, or the log level in the settings)
  could jump back to the first change: the config watcher's reload of the first save compared the
  values while the second change was being set and put the older one back. The reload check and the
  book's own changes no longer interleave.

## [0.2.1-beta.1] - 2026-11-22

### Minecraft 26.3

- The book runs on Minecraft 26.3 (NeoForge 26.3 and Fabric, Java 25), with JEI 31 and REI 26.3.
  EMI has no official 26.3 build yet. Everything below about 26.2, 26.1.2 and 1.21.11 applies here
  too.
- Storage on 26.3: AE2 terminals (AE2 26.3 alpha) and Sophisticated Storage on NeoForge. Refined
  Storage has no 26.3 build yet; its adapter is included and works once there is one with the same API.

### Minecraft 26.2

- The book runs on Minecraft 26.2 (NeoForge 26.2 and Fabric, Java 25), with JEI 30 and REI 26.2.
  EMI has no official 26.2 build yet. Everything below about 26.1.2 and 1.21.11 applies here too.
- Storage on 26.2: AE2 terminals (AE2 26.2 alpha) and Sophisticated Storage on NeoForge. Refined
  Storage has no 26.2 build yet; its adapter is included and works once there is one with the same API.

### Minecraft 26.1.2

- The book runs on Minecraft 26.1.2 (NeoForge 26.1.2 and Fabric, Java 25), with JEI 29 and REI
  26.1. EMI has no official 26.1.2 build yet. Everything below about 1.21.11 applies here too.
- JEI 29 refuses its own furnace transfer on the server, so a click on a smelting, blasting or
  smoking recipe moved nothing. For the vanilla furnaces the book now moves the input itself (one
  item, the whole stack with Shift), clearing another item out of the input slot first.
- AE2 terminals (AE2 26.1) and Refined Storage grids (Refined Storage 3.2, NeoForge and Fabric)
  count their network contents again, as on 1.21.1; Sophisticated Storage as on 1.21.11.

### Minecraft 1.21.11

- The book runs on Minecraft 1.21.11 (NeoForge 21.11 and Fabric), with JEI 27 and REI 21.11.
  EMI has no official 1.21.11 build yet; its backend returns once it has one.
- Since 1.21.2 the client no longer receives the recipes, so the book reads them only through the
  recipe viewer (as before). On a server that means the viewer's server part must be installed,
  as in any modpack. The vanilla recipe book now knows recipes only by numeric display ids: the
  "new recipe" marker, the vanilla placement fallback and the exact "unlocked only" filter work in
  singleplayer; on a server "unlocked" is judged by whether the result item is in the recipe book.
- 1.21.6 replaced the GUI rendering (no depth, layers instead). The side panel is drawn right after
  the screen's background, so the item on the cursor and all tooltips stay above it as before;
  the fullscreen book is drawn last and covers everything. The book's own draw-call batching is
  gone because vanilla batches itself now.
- The fullscreen book cost several milliseconds per frame on 1.21.6 and later: vanilla's new GUI
  renderer places every element by scanning the elements already on screen for an overlap, so a
  full page of entries (about 1500 elements: slot, icon, count and markers per entry, the
  "via intermediates" frame alone four rectangles) took time growing with the square of its size.
  The grid now draws its slots, icons and markers in separate layers and each marker as one
  sprite: in the test client the fullscreen book went from 214 to 445 fps (book grid 3.4 -> 1.3 ms
  per frame). A measured "fullscreen at 30 fps" was vanilla's inactivity limit (since 1.21.2
  the game drops to 30 fps a minute after the last real input), not the book.
- Storage on 1.21.11: Sophisticated Storage on NeoForge; AE2, Refined Storage and Mekanism have no
  1.21.11 build. The key category is now "key.category.fastcraftbook.main".

### Recipes that throw

- One broken recipe cost the whole index: in ATM11, Aquaculture's JEI plugin adds fish fillet
  recipes whose knife ingredient is a data generation placeholder tag that throws when it is read
  ("can't be dereferenced during construction"). Reading one of them on the client thread aborted
  the build, the index was discarded and the book had no recipes at all. A recipe whose data throws
  is now left out and counted, on the index thread and on the client thread, with every recipe
  viewer; a category whose recipe list the viewer cannot hand over is left out the same way. One
  warning line per build names the count and the first three.

### Index cache per category

- The disk cache never hit in ATM10 Aeronautics: some mods register their items in a different
  order on every start (594 of 62,932 numeric item ids changed between two logins), a few JEI
  plugins renumber or reorder their recipes on every start (JEI Stuff, brewing), and the cache key
  covered all of it, numeric ids and order included. The cache now stores items by registry name
  and maps them to the current ids when it loads, and it is kept per recipe category, each with an
  order-independent hash: unchanged categories come from the cache, only changed and new ones are
  read from the recipe viewer again. A change of mods, tags, items or the language still rebuilds
  everything. "Index loaded from cache" now says how many categories came from the cache and which
  were read again. The index is the same as after a fresh build (same order, same groups). The
  cache is rebuilt once.
- The armor trim smithing recipes changed their result on every read (vanilla's trim demo picks a
  random armor piece and material, seeded by an object identity), so the smithing category never
  came from the cache and its entries showed a different item after every rebuild. Their result is
  now the demo's base item.

### Cache load time

- Loading the index from the cache took 568 ms with REI on 1.21.11 for an index of 2,442 recipes,
  545 ms of it reading a 0.2 MB file (target: 200 ms). Most of it was decoding the item variants
  stored with the index (potions, enchanted books, a few thousand in big packs) through the item
  codecs. Cached variants now stay in their saved form; a stack in the inventory or a storage
  network is matched by encoding it instead, once per distinct stack and only for items that have
  such variants. Grouping recipes by result no longer boxes every key. In the dev client (2,469
  recipes, 1,757 variants) a cache load takes 10 ms instead of 38 ms, the part that takes the
  categories over 4 ms instead of 28 ms; taking all recipes of a synthetic 283,000-recipe index
  from the cache, with every item id remapped, takes about 170 ms instead of 225 ms.

## [0.2.0-beta.1] - 2026-11-16

### Favorites

- Pins only put single recipes at the top: in every creative tab and with any search, and the
  pinned recipe was listed a second time further down. They are now favorites per result item:
  A or a middle click over an entry makes its item a favorite, and all its recipes at this station
  form one entry at the top, marked with a star (instead of the blue square) and not repeated
  below. Craftable favorites come first, then the others, each in the order they were added;
  while the screen is open they keep their place like the rest of the list.
- Favorites at the top follow the creative tab and the search: a tab that does not contain the
  item does not show it.
- A star tab at the far left of the tab strip lists only the favorites usable at this station
  (in the inventory only 2x2 ones). Without the tab strip there is no such tab; favorites are
  still on top.
- New option `favoriteStar` (off): a clickable star in the corner of the entry under the mouse.
- Existing pins are kept: each becomes a favorite of its recipe's result item.

### Search like the recipe viewer

- The search only knew names, `@` with the mod id and `#tag`: `@applied` found nothing for AE2
  (its id is `ae2`), and there was no way to exclude a word. It now understands the syntax of JEI,
  EMI and REI: `@` matches the mod's name and id (`@"applied energistics"` with quotes),
  `$tooltip` searches item tooltips, `&id` the item id and `%tab` the creative tab name; `-word`
  excludes, `a|b` finds either and `"two words"` is one term.
- The prefix characters follow the viewer the book reads from: REI uses `$` for tags and `#` for
  tooltips, JEI and EMI the other way round (option `searchSyntax`).
- Like in JEI, every prefix has a mode (`ENABLED`, `REQUIRE_PREFIX`, `DISABLED`). Defaults as in
  JEI (mod and tag with prefix, id and creative tab off), except tooltips, which are searched only
  with their prefix, so a plain word finds what it found before.
- Tooltips are read once, a few milliseconds per tick, the first time they are searched (about
  10 ms for the 1,300 items of the test world); until then the book says that it is reading them.
- New option `syncViewerSearch` (off): the book's search text and the search field of JEI, EMI
  or REI follow each other.
- The search stays far below its 20 ms target: about 4 ms at 283,000 recipes with exclusions and
  alternatives (which cannot reuse the previous result), well under 1 ms in the test world.

### Settings file

- Toggling a switch in the book (instant craft, craftable only) could throw when Windows refused to
  replace the settings file at that moment (seen once in the in-game test on Fabric). The book now
  tries again once and otherwise keeps the value until the game closes, with a warning in the log.
- Options changed from the book (instant craft, craftable only, search modes) took effect on
  Fabric only once Forge Config API Port's file watcher reported the save, sometimes not before the
  screen was reopened. The book now applies its own changes right away.
- Two options changed from the book in quick succession (the "show all recipes" button, then
  closing the inventory; two search modes) could leave the first one reverted in memory while
  the file kept the new value: the file watcher's reload of the first save read the file before
  the second save had replaced it. The book now keeps the values it set itself in the last seconds
  over what such a reload brings.
- Wrong or missing recipes in the book (an index built from an incomplete viewer, a stale cache)
  could only be fixed by deleting `fastcraftbook/cache` by hand and rejoining. The client settings
  now end with "Recipe data: Regenerate", which drops the index and the disk cache and builds them
  again from the recipe viewer right away (without a world: at the next join).

### Instant craft in the Fabric jar

- Instant craft looked up the screen's click method by its development name. The Fabric release jar
  runs with intermediary names, so it fell back to the plain click packet there (storage terminals
  that handle result clicks themselves did not take it). The method is now found by its
  signature. A click a mod's menu cannot take stops instant craft with one warning instead of
  crashing the game.

### JEI/EMI Optimizations

- With "JEI/EMI Optimizations" installed, the book showed nothing craftable after rejoining a world
  (ATM10: an index of 21,636 of 287,035 recipes). That mod hands out JEI's runtime at the join and
  adds slow plugins' recipes afterwards in the background; the book indexed at that moment. It now
  waits until that mod reports its recipes complete, then builds the index once. With EMI as the
  source it waits too: that mod reloads EMI once JEI's deferred recipes are in.

### Recipe viewer as an exchangeable part

- Preparation for EMI and REI support: the book reads recipes, moves ingredients and opens
  lookups through an interface, with JEI as its first implementation. Nothing changes with JEI;
  the in-game test gives the same recipe and category counts as before.
- JEI is no longer a hard dependency. Without a recipe viewer the game now starts, the book
  shows "No recipe viewer installed. Install JEI, EMI or REI." and the log one warning line,
  instead of the game refusing to start.
- New option `recipeViewer` (AUTO, JEI, EMI, REI): which viewer the recipes come from. AUTO
  reads them from JEI if it is running, else from EMI, else from REI, and opens "show recipe" and
  "show usages" in the visible viewer (EMI, then REI, then JEI).
- The index cache is rebuilt once (the viewer is now part of the key).

### EMI

- Packs that use EMI instead of JEI had no recipe book: the mod needed JEI. The book now reads
  recipes from EMI, finds stations through EMI's recipe handlers, fills grids the way EMI's own
  fill button does (Shift: as many as possible) and opens "show recipe" and "show usages" in
  EMI. With EMI and JEI both installed, EMI takes JEI's place and loads the JEI plugins itself
  (JEI's own runtime never starts), so the book reads from EMI then, the JEI plugins' recipes
  included. Under AUTO the book waits for EMI in that case instead of reading JEI first:
  whether JEI's runtime reaches plugins at all depends on the load order, and its lists are
  empty or incomplete under EMI.
- EMI lists a few more recipes than JEI (in the dev client 1,054 instead of 973 crafting
  recipes: EMI adds the tool repair recipes and other special recipes to crafting, and 277
  instead of 248 brewing recipes) and no anvil or grindstone category; neither is a station the
  book fills. In the in-game test with AE2, Refined Storage (with its EMI integration), Mekanism
  QIO and Sophisticated Storage every terminal fills through EMI.

### REI

- The same for REI: recipes, stations and transfers through REI's displays and transfer
  handlers, lookups through REI's views (REI opens views by item, so "show recipe" shows the
  result's recipes with the recipe's category first). REI's category ids are mapped to the ones
  JEI and EMI use ("minecraft:plugins/crafting" is "minecraft:crafting").
- A storage terminal the viewer has no handler for (Mekanism's QIO dashboard under REI) used to
  get no book at all. It now lists the crafting recipes and counts the storage as usual; a click
  does nothing there and the tooltip says that the viewer cannot move recipes into this screen.
- REI fills its displays in more than one step after a join. The book could start its index
  between two steps and miss recipes until the next rebuild; it now waits until REI's display
  count has stayed the same for a second.

### Fabric

- The mod now also runs on Fabric 1.21.1, as a second jar of the same version. It needs Fabric
  API and Forge Config API Port (the same settings file and settings screen as on NeoForge,
  reachable through Mod Menu) and one of JEI, EMI or REI. Everything works as on NeoForge; of the
  storage mods only Refined Storage has a Fabric version for 1.21.1, and its grids are counted
  and filled like on NeoForge.
- Fabric API has no event for typed characters: the book's search field gets them through an
  invisible, zero-size widget that a click into the book focuses (no mixin; the in-game test
  types into the search field to check it).

### Brewing stand and smithing table without a viewer handler

- EMI and REI cannot fill the brewing stand, EMI not the smithing table either, so the book did
  not show up there. Both are now filled by simulated clicks from the index (the same path the
  brewing stand already used when JEI refused a recipe for a missing third bottle): the
  ingredient and as many bottles as there are, or template, base and addition.

### Creative tab filters without JEI or EMI

- The creative tab filters only worked because JEI and EMI build the creative tabs' contents at
  startup. The book's own prebuild only looked at tabs that were built already, so with REI (or
  no viewer) the tab row stayed empty. It now builds all category tabs, one per tick.

### Buttons and icons

- The "craftable only" switch looked unlike the instant craft switch next to it (a grey button
  with a hopper and a text check mark). It now has the same frame (green when on, grey when off,
  blue under the mouse) with the mark beside the hopper; in a panel too narrow for that it stays
  compact, with the mark over the hopper's corner.
- Some players saw no symbols on the settings, fullscreen and close buttons, the search field's
  clear button, the "craftable only" switch and the "does not fit the 2x2 grid" mark. They were
  font characters (✔ ✕ ⤢ ⚙) that vanilla takes from its fallback font, which font mods and
  resource packs that replace the default font often leave out. They are now the mod's own
  sprites.
- Tooltips of other mods lay under the book's icons: hovering an item in JEI's list showed a
  tooltip over the book with the book's icons and counts drawn through it, and the item on the
  cursor went under the icons too. The side panel was drawn far above the screen (its icons
  ended up higher than the tooltips of vanilla and JEI); it now sits low enough that everything
  the screen draws on top stays on top. The book's own tooltip and popup are still above it.

## [0.1.0-beta.1] - 2026-11-14

First version.

### Order of the book

- The book listed recipes in the order JEI hands them over, which for crafting is the recipe
  manager's hash order: a crafting table showed a smithing table, a sign, copper and a hoe next
  to each other. Recipes are now sorted by their result item, grouped by mod in the order the
  game registers the items (for Minecraft: building blocks first, then decoration, redstone,
  tools, ...); craftable entries still come first. Recipes for the same item keep JEI's order.
  The index cache is rebuilt once.
- While a screen is open, entries now also keep their place when you can no longer craft them
  (ingredients used up): they stay where they were, drawn as not craftable, instead of dropping
  to the back and pulling everything behind them forward. The same holds for entries craftable
  via intermediates and the "almost craftable" ones right behind the craftable part. Reopening
  the screen sorts again. In the dev client, using up all gold moved 28 of the first 30 entries
  before, none now.
- `stableOrder` (default `true`) switches this off: the list is then sorted again on every
  inventory change, so it is always craftable first and by item, but entries move while you
  craft.

### Frame rate with the book open

- The open book lowered the frame rate noticeably (at a crafting table in the dev client from
  about 130 to 90 fps, fullscreen to about 70). Not the recipe logic, but the drawing: vanilla
  flushes all buffers and switches the lighting after every single item icon, and the book's
  background sprite is nine-sliced, which vanilla draws as one draw call per 24 px tile, several
  hundred in fullscreen. Icons are now drawn in batches (two flushes per page, items with their
  own renderer still the vanilla way), slot backgrounds and the panel background as one draw
  call each, counts and markers batched. The open side panel now costs about 0.8 ms per frame
  instead of about 3 ms, fullscreen runs at about 130 instead of 85 fps. The in-game test logs
  the frame times (`fps:` lines).

### Intermediates with many recipes for the same item

- A recipe that needed an intermediate with many recipes in the pack was not found craftable
  (e.g. a Sophisticated Backpacks backpack from leather, a chest and Critters and Companions
  silk: ATM10 has many string recipes). The planner tried only the first three recipes for an
  intermediate, the item's own ones first, without looking at whether they could work at all.
  It now only tries recipes whose ingredients are present (or reachable through further
  levels), directly craftable ones first. A unit test and an in-game test (five string recipes
  that cannot work before one that can, for a lead and, with `-Pstorage`, the backpack) cover it.

### Search field

- A small x at the right end of the search field clears the search (right click on the field
  still does too). It only shows while there is text.

### Craftable only switch

- The craftable only switch was a plain checkbox next to the instant craft switch, which has an
  icon. It now shows a hopper (filter) with a green check or a red cross.

### Mekanism QIO and Sophisticated Storage

- Mekanism QIO dashboards (block and portable) count like the other storage networks: the book
  reads the frequency's items from the dashboard (all of them, not only what the dashboard's
  own search shows), and Mekanism's JEI transfer takes the ingredients from QIO. Only the
  selected crafting window counts and receives the recipe; with no crafting window open there
  is nowhere to transfer to, as in Mekanism itself.
- Sophisticated Storage chests, barrels and backpacks with a crafting upgrade: the storage slots
  already counted (they are slots of the open menu), but the upgrade's grid and result slot are
  not in the menu's slot list, so the result was not found (no instant craft) and the grid's
  contents did not count. Both work now. Instant craft without Shift crafts exactly once there
  too (the upgrade can refill its grid from the storage).
- Instant craft no longer assumes that every result slot is in the menu's slot list.
- Crafting intermediates no longer treat a terminal's crafting result slot as a machine output
  slot to empty before the transfer.

### Icon

- Mod icon and in-game logo (`fastcraftbook.png`, a green recipe book with a lightning bolt, pixel
  art drawn by `tools/icon.py`); gallery screenshots from the in-game test in `docs/images/gallery`.

### Index thread and creative tabs

- JEI categories are written for the render thread, but their recipe layouts are read on the
  index thread. A category that throws there is now continued on the client thread in 3 ms
  slices per tick (the index thread waits), instead of being approximated as "always a
  candidate". Known problem categories can be listed in `mainThreadCategories`. One log line
  names the categories that were moved. A category that silently corrupts its own state off the
  render thread still cannot be detected.
- The creative tab contents for the tab filter are built one tab per tick after the index is
  ready, so opening the book with a remembered tab no longer builds all tabs at once.
- The inventory watcher no longer allocates per tick. Cache key prefix bumped (results of
  categories read on the client thread differ from older caches).

### German translation

- Every option in the settings screen now has an explanation in English and German (before,
  the explanations came from the English config comments in every language). The instant craft
  and craftable only switches got their own names instead of sharing "Enabled"/"Show switch".
  A unit test keeps en_us and de_de in sync and checks that every option has both texts.
- `mainThreadCategories` showed its raw key in the settings screen: the test missed list
  options. It has a name and an explanation now, and the test covers list options.

### Items in machine slots

- The open station's own slots count as yours: a machine's input slots (a transferred ingredient
  keeps its recipe craftable while it is being processed) and its output slots (finished results
  can be used right away). When a recipe needs items from an output slot, a click first moves
  them into the inventory (the transfer handlers only take from there) and then transfers; if
  they do not fit, it stops with a message. Not counted: crafting result previews, fuel slots
  and ghost/filter slots that cannot be picked up.

### Crafting intermediates

- Recipes whose missing ingredients can themselves be crafted at the same station from what you
  have are listed after the craftable ones, with a colored frame (violet by default), up to
  `intermediates.depth` levels deep (default 2: logs -> planks -> sticks -> torch). The tooltip
  lists what will be crafted first. A click crafts the intermediates one set at a time and then
  fills the grid with the recipe; with instant craft on it also crafts the result. Shift crafts
  as many as everything together allows. It stops with a message as soon as something does not
  match (another screen, a refused transfer, an unexpected result).
- "Craftable only" includes these recipes. Only recipes of the open station are used as
  intermediates; the plan is greedy (the item's own recipe first), uses every ingredient only
  once, and treats component variants as their plain item.
- Config: `intermediates.depth` (0-4, 0 = off) and `intermediates.color` (`#RRGGBB`).

### Storage networks (AE2, Refined Storage)

- In AE2 terminals (crafting terminal, wireless and ExtendedAE variants) and Refined Storage
  grids (crafting, wireless, portable) the book also counts the items stored in the network. A
  click transfers the recipe; the mods' own JEI transfer handlers take the ingredients from the
  network. Recipes that are craftable only thanks to the network say so in the tooltip
  ("Ingredients from the network"). Items the network could only autocraft do not count.
  Config: `countNetworkStorage` (default on).
- The network is read from what the terminal shows on the client, every 5 ticks. Measured in
  the dev client with about 2,100 item types in the network: building the craftability state
  0.24 ms, opening the book 0.1 ms, a page 0.001 ms, a search 0.1 ms; "craftable only" checks
  every candidate and takes 10-50 ms to build its list with that many types.
- The exact check now walks the ingredient's own item list when that is shorter than the list
  of item types present, so thousands of network types do not slow down every check.
- Instant craft in storage terminals: AE2's crafting terminal ignores a plain click packet on its
  output, so instant craft clicks through the screen like a player. Terminals refill their grid
  from the network, so without Shift instant craft now crafts exactly once (Refined Storage's
  shift click would craft until the network runs out); Shift still crafts as many as possible.
- Integration is optional: AE2 and Refined Storage are compile-time dependencies only and their
  adapters load only when the mod is installed.

### Review before the first release

- **Index cache:** the key now also covers the contents of every item tag and the ingredients
  and result of recipe-manager recipes. Before, KubeJS `replaceInput` or a datapack that changes
  a recipe or tag under the same id loaded a stale index. A damaged cache file fails cleanly
  and is rebuilt instead of running out of memory on a garbage length.
- **Index builds:** a build superseded by a JEI restart or `/reload` stops within ~1000 recipes
  instead of running to the end next to the new one; a result published just after a reset is
  dropped. A language change or toggling `includeHiddenRecipes` rebuilds the index.
- **Exact check:** the flow graph is sized by the items a recipe can use, not by every item
  type in the inventory and the open container. A component variant (water bottle) can no
  longer satisfy a "water bottle" and an "any potion" slot with the same stack.
- **Groups:** recipes are grouped by result item plus hash, so a hash collision can no longer
  merge two different items into one entry.
- **UI:** the alternatives popup is drawn above the grid's items (they showed through). Drop,
  hotbar, offhand and pick keys over the book no longer act on a host slot hidden under it.
  Ending an item drag over the panel no longer leaves the host screen stuck in drag mode.
  Closing fullscreen without a side panel no longer leaves the search field focused. A click
  in the popup's right padding no longer picks the next row. Recipes that cannot be made at
  the station show no garbled ghost recipe. Category icons are looked up once instead of
  every frame, the position file is written when the screen closes instead of on every click.
  The panel, its screen and cached index data are released when you leave the screen or the
  world; JEI's exclusion area no longer applies to other screens.
- Brewing stand: with a different ingredient already in the stand, a click no longer moves
  bottles for a recipe that cannot brew there.

### Alternatives

- **Hover popup flickered:** while it was open the entry under the mouse no longer counted as
  hovered, so the popup closed and reopened every frame. The entry of an open popup now stays
  hovered (without its tooltip, which would cover the popup).
- **A click could craft the wrong alternative:** craftable groups rotated through their
  craftable recipes every 1.5 s and a click took whichever was shown, e.g. a pack's
  "2 logs -> 16 sticks" instead of sticks from planks. A craftable group now always shows and
  crafts one alternative: the item's own recipe (recipe namespace = item namespace) first,
  otherwise the first craftable one. Left Alt + mouse wheel still picks another one.

### Stable order while crafting

- Crafting one item often makes dozens of recipes craftable at once (planks: sticks, buttons,
  slabs, ...). They were sorted in base order in front of what you were looking at, so the
  recipe you just used could jump pages away. While a screen is open, entries now keep the
  position where they were first shown as craftable; new ones are appended to the craftable
  part. Reopening the screen sorts by base order again. In the dev client two new item types
  moved 9 of the first 20 entries before, none now.

### Craftable only

- A checkbox next to the instant craft switch lists only recipes that are craftable right now
  (pinned ones included) and follows inventory changes. It verifies all type candidates of the
  station when the list is built, the same work as paging to the end of "craftable first".
  An empty page says that nothing is craftable and offers to show all recipes again. Config:
  `craftableOnly.enabled`, `craftableOnly.showButton`.

### After the first measurement in the real pack (283,342 recipes, 646 categories)

- **Index cache was never written:** a mod builds an enchanted book with a direct
  (unregistered) enchantment holder, which cannot be serialized by name, and one such stack
  aborted the whole cache write. Variants that cannot be written are now stored as placeholders:
  their id stays reserved, no inventory stack maps to them (a stack from the server always
  carries registry references, so it could not match such a variant before either). The case is
  reproduced in the dev client. With `-Dfastcraftbook.diag=true` one summary warning names the
  count and the first stack; the vanilla `Error saving` line is gone.
- **`open` measured the wrong thing:** it was wall clock from screen init to the first frame,
  including the wait for the index (46.5 s on the first join) and everything JEI and other
  mods do in that frame. It is now split into `open` (own work), `open.list`, `open.wall` and
  `open.wait`; `exact.page` measures only exact checks, the full grid draw is `grid`. Lifecycle
  lines show JEI restarts: an index build that finishes after JEI restarted is discarded, which
  fits the ~40 s gap before the build in the first measurement.
- **Closed book:** with the panel closed, no list is built at all.
- **Search reuse across screens:** reopening a screen with a search text reuses the last result.
- **Config reloads** are applied on the client thread (NeoForge fires them on its file watcher).
- **Empty pages:** if only the 2x2 grid filter of the inventory empties a page, the page says
  so and offers a "show all recipes" button (turns on `showAllRecipesInSurvival`). Creative tabs
  without any recipe here are greyed out once the tab contents are known (they are never built
  just for this). `showAllRecipesInSurvival` stays `false` by default as in the plan.
- **Memory:** search names are shared between recipes with the same result
  (66.5 -> 51.8 MB at 282k synthetic recipes). The cache key hashes string hash codes instead of
  every character.

Dev client, 282,458 synthetic recipes (all in one crafting category): `idx.build` 1310 ms,
`idx.cacheload` 238-250 ms (key 86-95 ms, read 152-155 ms), `idx.memory` 51.8 MB, list build at
open 2-5 ms warm and 27 ms for the first open of a session (cold JIT). In a vanilla-sized dev
client the book's own `open` is 4-5 ms on average, almost all of it drawing the first frame;
`open.wall` is 13-16 ms.

The plan's absolute targets assume ~98,700 recipes. The real pack has 283,342 in the index;
`idx.build` (5.9 s) and `idx.memory` (61 MB) scale with that count and are within factor 1.25 of
the targets. The warm `open` of 30-38 ms in the real pack was wall clock and has to be measured
again with the new fields before it can be judged.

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
