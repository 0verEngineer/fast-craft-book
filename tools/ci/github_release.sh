#!/usr/bin/env bash
# M36: the one GitHub release of a version (release.yml, job "publish"). Every version has one release, tag v<version> (e.g.
# v0.2.23-beta.1), with the jars of all twelve combinations; each of the twelve tag runs v<version>+<loader>-<mc> attaches its own jar (and
# its .sha256) to it. The tag v<version> is pushed before the loader tags (tools/ci/push_tags.sh, on the commit of master);
# the release is never created on another commit (--verify-tag).
#   - the first run to get here creates the release (title "Fast Craft Book <version>", its release notes, pre-release for
#     -alpha / -beta / -rc); two runs at the same time: the one that loses the race finds the release and goes on
#   - the main run (RELEASE_MAIN=true: the NeoForge tag of master) sets the title, the text, the pre-release flag and
#     "latest" (LATEST), and its text; the text is master's notes plus, under "Only in some Minecraft
#     versions", the entries only the port branches have (RELEASE_PORTS, their CHANGELOG at their release tag;
#     tools/ci/release_body.py; needs the tags and branches: checkout with fetch-depth 0)
#   - every run uploads its files with --clobber, so a re-run replaces them by name
#
# Environment: GH_TOKEN, GITHUB_REPOSITORY, VERSION, TYPE (alpha / beta / release), JAR, RELEASE_MAIN, LATEST;
# NOTES (default build/release-notes.md), RELEASE_PORTS (default: the port branches below).
# DRY_RUN=true prints the gh commands instead of running them.
set -euo pipefail

fail() { echo "::error::$1"; exit 1; }
: "${VERSION:?}" "${TYPE:?}" "${JAR:?}" "${GITHUB_REPOSITORY:?}"
RELEASE_MAIN=${RELEASE_MAIN:-false}
LATEST=${LATEST:-false}
NOTES=${NOTES:-build/release-notes.md}
RELEASE_PORTS=${RELEASE_PORTS:-1.20.1 1.21.11 26.1.2 26.2 26.3}
tag="v$VERSION"
title="Fast Craft Book $VERSION"
pre=false
[ "$TYPE" = release ] || pre=true

run() {
  if [ "${DRY_RUN:-false}" = true ]; then echo "gh $*"; else gh "$@"; fi
}

files=("$JAR" "$JAR.sha256")
for f in "${files[@]}" "$NOTES"; do [ -f "$f" ] || fail "$f is missing"; done

if [ "${DRY_RUN:-false}" != true ]; then
  gh api "repos/$GITHUB_REPOSITORY/git/ref/tags/$tag" > /dev/null 2>&1 \
    || fail "the tag $tag of the release is not on GitHub: tools/ci/push_tags.sh pushes it before the loader tags"
fi

if [ "${DRY_RUN:-false}" = true ] || ! gh release view "$tag" --repo "$GITHUB_REPOSITORY" > /dev/null 2>&1; then
  if ! run release create "$tag" --repo "$GITHUB_REPOSITORY" --verify-tag --title "$title" --notes-file "$NOTES" \
      --prerelease="$pre" --latest=false; then
    # another run of this version created it in the meantime
    gh release view "$tag" --repo "$GITHUB_REPOSITORY" > /dev/null || fail "could not create the release $tag"
    echo "the release $tag was created by another run"
  fi
fi

if [ "$RELEASE_MAIN" = true ]; then
  # master's notes plus the entries only the ports have (tools/ci/release_body.py), each port's CHANGELOG of its release tag
  # (else its branch)
  mkdir -p build
  body=build/release-body.md
  args=()
  for mc in $RELEASE_PORTS; do
    out="build/changelog-$mc.md"
    rm -f "$out"
    for ref in "refs/tags/v$VERSION+neoforge-$mc" "refs/tags/v$VERSION+forge-$mc" "refs/tags/v$VERSION+fabric-$mc" "refs/remotes/origin/$mc"; do
      if git show "$ref:CHANGELOG.md" > "$out" 2> /dev/null; then echo "CHANGELOG of $mc: $ref"; break; fi
      rm -f "$out"
    done
    [ -f "$out" ] || echo "::warning::no CHANGELOG of $mc (no tag v$VERSION+<loader>-$mc, no branch origin/$mc)"
    args+=(--port "$mc=$out")
  done
  python3 tools/ci/release_body.py --version "$VERSION" --notes "$NOTES" "${args[@]}" --out "$body"
  run release edit "$tag" --repo "$GITHUB_REPOSITORY" --title "$title" --notes-file "$body" --prerelease="$pre" --latest="$LATEST"
fi

run release upload "$tag" --repo "$GITHUB_REPOSITORY" --clobber "${files[@]}"
echo "release $tag: $(printf '%s ' "${files[@]##*/}")"
