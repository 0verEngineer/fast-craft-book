# Releasing

Fast Craft Book is published on GitHub (releases) and CurseForge. Pushing a tag `v<mod_version>`
builds, tests and publishes; the CurseForge project description is maintained by hand.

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

1. Set `mod_version` in `gradle.properties`. Pre-releases use `-alpha.n`, `-beta.n` or `-rc.n`
   (they become GitHub pre-releases and CurseForge alpha/beta files).
2. Put the changes into a section `## [<mod_version>] - <yyyy-mm-dd>` at the top of `CHANGELOG.md`;
   it becomes the release notes.
3. Run the checks locally, including what CI cannot run:
   ```
   ./gradlew build releaseNotes            # unit tests, jar check, release notes
   ./gradlew :neoforge:runTestClient       # in-game scenario on NeoForge, must end with RESULT OK
   ./gradlew :fabric:runTestClient         # the same on Fabric (run-test-fabric/fcb-devtest.log)
   ./gradlew :neoforge:runTestClient -Pstorage   # with AE2, Refined Storage, QIO, Sophisticated (needs devmods/storage)
   ./gradlew :fabric:runTestClient -Pstorage     # with Refined Storage (the only one with a Fabric build)
   # and with the other viewers: -Pviewer=emi, rei, jei+emi, jei+rei, none
   ```
4. Commit, push, then tag and push the tag:
   ```
   git tag v<mod_version>
   git push origin v<mod_version>
   ```
5. Watch the **Release** workflow (Actions). It runs the build and tests, checks that the tag matches
   `mod_version`, builds both jars (`fast-craft-book-neoforge-...` and `fast-craft-book-fabric-...`),
   creates the GitHub release with both jars and their SHA-256 and uploads them as two files of the
   same CurseForge project: loader NeoForge, and loader Fabric with Fabric API and Forge Config API
   Port as required dependencies. JEI, EMI and REI are optional dependencies of both.

A dry run without publishing: Actions > Release > Run workflow on `master`. The jar, the release
notes and the CurseForge description come out as workflow artifacts.

## Description

`docs/description.md` is the project description (English, images relative to `docs/`). CurseForge
has no API for it, so after changing it:

```
./gradlew curseforgeDescription
```

and paste `build/description-curseforge.md` (same text with absolute image links) into the
CurseForge description editor. The release workflow also attaches it as an artifact.
