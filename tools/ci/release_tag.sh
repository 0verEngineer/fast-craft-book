#!/usr/bin/env bash
# Release tag check (.github/workflows/release.yml, first job, before any test): a release tag names the mod version, the
# loader and the Minecraft version, v<mod_version>+<loader>-<minecraft_version>, e.g. v0.2.7-beta.1+neoforge-1.21.1,
# v0.2.7-beta.1+fabric-26.1.2 or v0.2.7-beta.1+forge-1.20.1. Every branch builds one Minecraft version; one tag releases
# one loader of it. Runs locally too (Git Bash), from any directory:
#
#   IS_TAG=true  GITHUB_REF_NAME=<tag>                 tools/ci/release_tag.sh   # a pushed tag, checked against this checkout
#   IS_TAG=false INPUT_LOADER=primary|neoforge|forge|fabric  tools/ci/release_tag.sh   # a dry run of that loader
#
# Fails when the tag does not have that form, its mod version is not mod_version or its Minecraft version is not
# minecraft_version of gradle.properties (a tag on the wrong branch), or the loader is not one this branch builds
# (enabled_platforms: neoforge,fabric; forge,fabric on 1.20.1). "primary" is the first of enabled_platforms.
# Writes version, loader, loader_name, mc, java, type (alpha / beta / release), tag, jar_name, jar, latest and release_main to
# $GITHUB_OUTPUT (stdout without it).
#
# latest: whether the GitHub release v<version> becomes the repository's "latest release". Only a full release (no -alpha /
# -beta / -rc) is, and only the run of the main target sets it: NeoForge on Minecraft 1.21.1 (master, the ATM10 version).
# Pre-releases are never "latest".
#
# release_main: M36, true for the one tag that sets the title, the text (master's notes plus the entries only the ports have),
# the pre-release flag and "latest" of the one GitHub release v<version> (tools/ci/github_release.sh): the NeoForge tag of
# master. The other eleven tags only attach their jar to that release.
set -euo pipefail
cd "$(dirname "$0")/../.."

LATEST_TARGET="neoforge-1.21.1"

# "|| true": a missing property is an empty value for the check below (its error message), not a silent exit (pipefail)
prop() { { grep "^$1=" gradle.properties || true; } | head -1 | cut -d= -f2- | tr -d '\r'; }
fail() { echo "::error::$1"; exit 1; }

version=$(prop mod_version)
mc=$(prop minecraft_version)
java=$(prop java_version)
platforms=$(prop enabled_platforms)
[ -n "$version" ] && [ -n "$mc" ] && [ -n "$platforms" ] || fail "gradle.properties has no mod_version, minecraft_version or enabled_platforms"
IFS=',' read -r -a loaders <<< "$platforms"
examples=$(printf "v$version+%s-$mc " "${loaders[@]}")

if [ "${IS_TAG:-false}" = true ]; then
  tag=${GITHUB_REF_NAME:?GITHUB_REF_NAME is not set}
  if [[ ! "$tag" =~ ^v([^+]+)\+([a-z]+)-([0-9][0-9A-Za-z.-]*)$ ]]; then
    fail "tag $tag is not v<mod_version>+<loader>-<minecraft_version>; for this commit: ${examples% }"
  fi
  tag_version=${BASH_REMATCH[1]}
  loader=${BASH_REMATCH[2]}
  tag_mc=${BASH_REMATCH[3]}
  [ "$tag_version" = "$version" ] || fail "tag $tag: mod version $tag_version is not mod_version $version of gradle.properties"
  [ "$tag_mc" = "$mc" ] || fail "tag $tag: Minecraft $tag_mc, but this commit builds Minecraft $mc (tag the branch of Minecraft $tag_mc)"
  # the tagged commit must be on the branch of its Minecraft version (master for 1.21.1, else a branch of that name): a
  # tag on a feature branch or a stale commit would release something the branch never had
  if [ "$mc" = 1.21.1 ]; then branch=master; else branch=$mc; fi
  git fetch --quiet --no-tags origin "+refs/heads/$branch:refs/remotes/origin/$branch" \
    || git rev-parse --verify --quiet "refs/remotes/origin/$branch" > /dev/null \
    || fail "tag $tag: could not fetch branch $branch to check that the tagged commit is on it"
  sha=${GITHUB_SHA:-$(git rev-parse HEAD)}
  git merge-base --is-ancestor "$sha" "refs/remotes/origin/$branch" \
    || fail "tag $tag: the tagged commit $(git rev-parse --short "$sha") is not on branch $branch (a release comes from the branch of its Minecraft version)"
else
  loader=${INPUT_LOADER:-primary}
  if [ "$loader" = primary ]; then loader=${loaders[0]}; fi
  tag="v$version+$loader-$mc"
fi

case " ${loaders[*]} " in
  *" $loader "*) ;;
  *) fail "tag $tag: this branch (Minecraft $mc) builds ${platforms//,/ and }, not $loader" ;;
esac
[ -d "$loader" ] || fail "loader module $loader/ is missing in this checkout"

case "$loader" in
  neoforge) loader_name=NeoForge ;;
  forge) loader_name=Forge ;;
  fabric) loader_name=Fabric ;;
  *) fail "unknown loader $loader in $tag (neoforge, forge or fabric)" ;;
esac

case "$version" in
  *-alpha*) type=alpha ;;
  *-beta*|*-rc*) type=beta ;;
  *-*) fail "unknown pre-release suffix in $version (use -alpha.n, -beta.n or -rc.n)" ;;
  *) type=release ;;
esac

latest=false
release_main=false
if [ "$loader-$mc" = "$LATEST_TARGET" ]; then
  release_main=true
  if [ "$type" = release ]; then latest=true; fi
fi

jar_name="fast-craft-book-$loader-$mc-$version.jar"
out=${GITHUB_OUTPUT:-/dev/stdout}
{
  echo "version=$version"
  echo "loader=$loader"
  echo "loader_name=$loader_name"
  echo "mc=$mc"
  echo "java=${java:-21}"
  echo "type=$type"
  echo "tag=$tag"
  echo "jar_name=$jar_name"
  echo "jar=build/libs/$jar_name"
  echo "latest=$latest"
  echo "release_main=$release_main"
} >> "$out"
echo "Fast Craft Book $version for $loader_name $mc (Java ${java:-21}), channel $type, tag $tag, latest $latest, main run $release_main (pushed tag: ${IS_TAG:-false})"
