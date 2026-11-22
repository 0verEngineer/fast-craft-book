# Releasing

Fast Craft Book is published on GitHub (releases) and CurseForge. Every Minecraft version has its own
branch (`master` is 1.21.1; `1.20.1`, `1.21.11`, `26.1.2`, `26.2`, `26.3`) and is released with its own tag
`v<mod_version>+<minecraft_version>`, e.g. `v0.2.1-beta.1+26.1.2`. Pushing it builds, tests and publishes
that branch (both loaders); the CurseForge project description is maintained by hand.

After every finished milestone there is a release for every Minecraft version and loader: `mod_version`
goes up by one in the last digit (0.2.1-beta.1, 0.2.2-beta.1, ...) and is the same on all branches.

## One-time setup

1. **Make the repository public** (Settings > General > Danger Zone). The CurseForge description
   loads its images from `raw.githubusercontent.com`, and the mod's issue link points to GitHub.
2. **Create the CurseForge project** (https://authors.curseforge.com, "Create Project", Minecraft >
   Mods):
   - Name `Fast Craft Book`, slug `fast-craft-book` (the in-game mod info links to
     `https://www.curseforge.com/minecraft/mc-mods/fast-craft-book`).
   - Summary: `A fast, client-only recipe book for big modpacks: see what you can craft right now,
     at any station. JEI addon.`
   - Categories: Utility & QoL; Addons > JEI. License: MIT.
   - Project avatar: `docs/images/icon.png`.
   - Description: choose the **Markdown** editor and paste `build/description-curseforge.md`
     (see "Description" below).
   - Gallery: the screenshots in `docs/images/gallery/`.
   - CurseForge reviews new projects; files become public after the approval.
3. **API token:** https://legacy.curseforge.com/account/api-tokens, create a token.
4. **GitHub settings** (Settings > Secrets and variables > Actions):
   - Secret `CURSEFORGE_TOKEN`: the API token.
   - Variable `CURSEFORGE_PROJECT_ID`: the numeric project id (project page, "About Project").

Without the secret and the variable the release still creates the GitHub release; the CurseForge
upload is skipped.

## Every release

1. Set `mod_version` in `gradle.properties` on every branch (the same version everywhere). Pre-releases
   use `-alpha.n`, `-beta.n` or `-rc.n` (they become GitHub pre-releases and CurseForge alpha/beta files).
2. Put the changes into a section `## [<mod_version>] - <yyyy-mm-dd>` at the top of `CHANGELOG.md`
   on every branch; it becomes the release notes.
3. Run the checks locally on every branch, including what CI cannot run (the commands below are
   `master`'s; `1.20.1` has `forge` instead of `neoforge`, the other branches have their own viewer list):
   ```
   ./gradlew build releaseNotes            # unit tests, jar check, release notes
   ./gradlew :neoforge:runTestClient       # in-game scenario on NeoForge, must end with RESULT OK
   ./gradlew :fabric:runTestClient         # the same on Fabric (run-test-fabric/fcb-devtest.log)
   ./gradlew :neoforge:runTestClient -Pstorage   # with AE2, Refined Storage, QIO, Sophisticated (needs devmods/storage)
   ./gradlew :fabric:runTestClient -Pstorage     # with Refined Storage (the only one with a Fabric build)
   # and with the other viewers: -Pviewer=emi, rei, jei+emi, jei+rei, none
   ```
4. Commit and push all branches, then tag each branch with its Minecraft version and push the tags:
   ```
   git tag v<mod_version>+1.21.1 master
   git tag v<mod_version>+1.20.1 1.20.1
   git tag v<mod_version>+1.21.11 1.21.11
   git tag v<mod_version>+26.1.2 26.1.2
   git tag v<mod_version>+26.2 26.2
   git tag v<mod_version>+26.3 26.3
   git push origin v<mod_version>+1.21.1 v<mod_version>+1.20.1 v<mod_version>+1.21.11 \
     v<mod_version>+26.1.2 v<mod_version>+26.2 v<mod_version>+26.3
   ```
   A tag that does not match its branch (`v<mod_version>+<minecraft_version>` from `gradle.properties`)
   stops the release before anything is published.
5. Watch the **Release** workflow (Actions), one run per tag. It runs the build and tests, checks that
   the tag matches `mod_version` and `minecraft_version`, builds both jars
   (`fast-craft-book-neoforge-<mc>-...` or `fast-craft-book-forge-<mc>-...`, and
   `fast-craft-book-fabric-<mc>-...`), creates a GitHub release "Fast Craft Book <version> for Minecraft
   <mc>" with both jars and their SHA-256 and uploads them as two files of the same CurseForge project
   for that game version: loader NeoForge (Forge on 1.20.1), and loader Fabric with Fabric API and Forge
   Config API Port as required dependencies. JEI, EMI and REI are optional dependencies of both.

A dry run without publishing: Actions > Release > Run workflow, on the branch to check. The jars, the
release notes and the CurseForge description come out as workflow artifacts.

## Description

`docs/description.md` is the project description (English, images relative to `docs/`). CurseForge
has no API for it, so after changing it:

```
./gradlew curseforgeDescription
```

and paste `build/description-curseforge.md` (same text with absolute image links) into the
CurseForge description editor. The release workflow also attaches it as an artifact.
