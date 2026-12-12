#!/usr/bin/env bash
# Pushes release tags in batches GitHub starts workflows for. GitHub creates no push event (so no Release run) for a push
# with more than three tags (BettaCraft 1.64.0-beta.1: all ten tags in one push started nothing). This script pushes at most two
# tags per `git push` (the first loader and the Fabric tag of one Minecraft version), the NeoForge tag of master first (it is the
# main run of the release), and checks every tag first like the release workflow does (tools/ci/release_tag.sh of the tagged
# commit: mod version, Minecraft version, and the commit is on origin/<release branch>).
#
#   bash tools/ci/push_tags.sh --version 0.2.23-beta.1              # the tags v0.2.23-beta.1+<loader>-<mc> that exist locally: check, print the pushes
#   bash tools/ci/push_tags.sh <tag> [<tag> ...]             # these tags: check, print the pushes
#   bash tools/ci/push_tags.sh --push --version 0.2.23-beta.1       # check and push (only with the user's OK)
#
# Without --push nothing is pushed (a dry run). The branches must be pushed before (the check needs origin/<branch>).
# M36: first the tag v<version> of the one GitHub release of the version (every run attaches its jar to it): made here on the
# commit of v<version>+neoforge-1.21.1 when it does not exist yet, it must be on origin/master, and it is pushed alone before
# the loader tags (it starts no workflow: release.yml reacts to tags with a "+" only).
set -euo pipefail

REPO="$(cd "$(dirname "$0")/../.." && pwd)"
PER_PUSH=2
MCS="1.21.1 1.20.1 1.21.11 26.1.2 26.2 26.3"
push=false
version=""
tags=()
while [ $# -gt 0 ]; do
  case "$1" in
    --push) push=true ;;
    --version) version="$2"; shift ;;
    -h|--help) sed -n '2,12p' "$0"; exit 0 ;;
    *) tags+=("$1") ;;
  esac
  shift
done
if [ -n "$version" ]; then
  for mc in $MCS; do
    # Minecraft 1.20.1 builds Forge and Fabric, every other version NeoForge and Fabric
    if [ "$mc" = 1.20.1 ]; then loaders="forge fabric"; else loaders="neoforge fabric"; fi
    for loader in $loaders; do
      t="v$version+$loader-$mc"
      if git -C "$REPO" rev-parse --verify --quiet "refs/tags/$t" > /dev/null; then tags+=("$t"); else echo "no local tag $t (skipped)"; fi
    done
  done
fi
[ ${#tags[@]} -gt 0 ] || { echo "no tags given (--version <v> or tag names)" >&2; exit 1; }

git_dir=$(git -C "$REPO" rev-parse --absolute-git-dir)
git -C "$REPO" fetch --quiet origin
# each tag against the files of its own commit (gradle.properties, tools/ci of that branch)
for t in "${tags[@]}"; do
  sha=$(git -C "$REPO" rev-parse "$t^{commit}")
  tmp=$(mktemp -d)
  # (the release check wants the loader's module folder to exist: its build.gradle makes it)
  loader=${t#*+}; loader=${loader%%-*}
  git -C "$REPO" archive "$sha" gradle.properties tools/ci "$loader/build.gradle" | tar -x -C "$tmp"
  # this checkout's check (with the branch check), on the facts of the tagged commit
  cp "$REPO/tools/ci/release_tag.sh" "$tmp/tools/ci/release_tag.sh"
  if ! (cd "$tmp" && GIT_DIR="$git_dir" IS_TAG=true GITHUB_REF_NAME="$t" GITHUB_SHA="$sha" GITHUB_OUTPUT=/dev/null \
      bash tools/ci/release_tag.sh); then
    rm -rf "$tmp"
    echo "tag $t failed the release check: nothing pushed" >&2
    exit 1
  fi
  rm -rf "$tmp"
done

# M36: the tag of the shared release, v<version>
versions=$(for t in "${tags[@]}"; do echo "${t%%+*}"; done | sort -u)
[ "$(echo "$versions" | wc -l)" -eq 1 ] || { echo "the tags are of more than one version: $(echo $versions)" >&2; exit 1; }
shared=$versions
if ! git -C "$REPO" rev-parse --verify --quiet "refs/tags/$shared" > /dev/null; then
  main="$shared+neoforge-1.21.1"
  git -C "$REPO" rev-parse --verify --quiet "refs/tags/$main" > /dev/null     || { echo "no local tag $shared (the shared GitHub release) and no $main to make it from: git tag $shared <master's release commit>" >&2; exit 1; }
  if $push; then
    git -C "$REPO" tag "$shared" "$main^{commit}"
    echo "made the tag $shared on the commit of $main"
  else
    echo "would make the tag $shared on the commit of $main"
  fi
fi
shared_sha=$(git -C "$REPO" rev-parse --verify --quiet "$shared^{commit}" || git -C "$REPO" rev-parse "$shared+neoforge-1.21.1^{commit}")
git -C "$REPO" merge-base --is-ancestor "$shared_sha" origin/master   || { echo "$shared ($shared_sha) is not on origin/master: nothing pushed" >&2; exit 1; }
if git -C "$REPO" ls-remote --exit-code --tags origin "refs/tags/$shared" > /dev/null; then
  echo "$shared is already on GitHub"
elif $push; then
  echo "git push origin $shared"
  git -C "$REPO" push origin "$shared"
else
  echo "would run: git push origin $shared"
fi

# batches: one Minecraft version per push (its NeoForge tag first), master's NeoForge tag in the first push
batches=()
for mc in $MCS; do
  batch=""
  for loader in neoforge forge fabric; do
    for t in "${tags[@]}"; do [[ "$t" == *"+$loader-$mc" ]] && batch="$batch $t"; done
  done
  [ -n "$batch" ] && batches+=("${batch# }")
done
# tags of a Minecraft version not in the list above: one push each
for t in "${tags[@]}"; do
  found=false
  for b in "${batches[@]}"; do [[ " $b " == *" $t "* ]] && found=true; done
  $found || batches+=("$t")
done

for b in "${batches[@]}"; do
  read -r -a group <<< "$b"
  # never more than PER_PUSH tags in one push (GitHub starts nothing above three)
  for ((i = 0; i < ${#group[@]}; i += PER_PUSH)); do
    part=("${group[@]:i:PER_PUSH}")
    if $push; then
      echo "git push origin ${part[*]}"
      git -C "$REPO" push origin "${part[@]}"
      sleep 5
    else
      echo "would run: git push origin ${part[*]}"
    fi
  done
done
$push || echo "dry run: nothing pushed (add --push after the user's OK)"
