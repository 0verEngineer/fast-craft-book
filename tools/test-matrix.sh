#!/usr/bin/env bash
# The in-game test matrix of this branch: ./gradlew build, then every combination of tools/test-matrix.txt, one test
# client after the other (never two at a time). Each run's fcb-devtest.log goes to build/test-matrix/<name>.log, the
# Gradle output to <name>.txt; build/test-matrix/summary.txt has one line per combination (PASS count, RESULT line).
#
# usage: tools/test-matrix.sh [--no-build] [filter...]
#   filter: only the combinations whose name contains one of the words (e.g. fabric, storage, neoforge-jei)
#   FCB_MATRIX_TIMEOUT: seconds per run before it counts as hung (default 1800)
# Exit code 0 only if the build and every run ended with RESULT OK.
set -u
cd "$(dirname "$0")/.." || exit 2
out=build/test-matrix
mkdir -p "$out"
: > "$out/summary.txt"
build=1
filters=()
for a in "$@"; do
  if [ "$a" = --no-build ]; then build=0; else filters+=("$a"); fi
done

say() { echo "$*" | tee -a "$out/summary.txt"; }

if [ $build = 1 ]; then
  ./gradlew build -q < /dev/null > "$out/build.txt" 2>&1
  rc=$?
  say "build: $([ $rc = 0 ] && echo OK || echo "FAILED ($rc), see $out/build.txt")"
  [ $rc = 0 ] || exit 1
fi

mapfile -t combos < <(grep -v '^\s*\(#\|$\)' tools/test-matrix.txt)
fail=0
for c in "${combos[@]}"; do
  c="${c%$'\r'}"
  read -r loader viewer extra <<< "$c"
  name="$loader-$viewer"
  for x in $extra; do name="$name-${x#-P}"; done
  name="${name//[^A-Za-z0-9+=._-]/_}"
  if [ ${#filters[@]} -gt 0 ]; then
    hit=0
    for f in "${filters[@]}"; do [[ "$name" == *"$f"* ]] && hit=1; done
    [ $hit = 1 ] || continue
  fi
  dir=run-test
  [ "$loader" = fabric ] && dir=run-test-fabric
  rm -f "$dir/fcb-devtest.log"
  # shellcheck disable=SC2086 # extra holds separate Gradle arguments
  timeout "${FCB_MATRIX_TIMEOUT:-1800}" ./gradlew ":$loader:runTestClient" "-Pviewer=$viewer" $extra -q < /dev/null > "$out/$name.txt" 2>&1
  if [ -f "$dir/fcb-devtest.log" ]; then
    cp "$dir/fcb-devtest.log" "$out/$name.log"
    result=$(tail -1 "$out/$name.log")
    say "$name: $(grep -c '^PASS' "$out/$name.log") PASS, $result"
    [ "$result" = "RESULT OK" ] || fail=1
    grep '^FAIL\|STARTUP' "$out/$name.log" | head -8 | tee -a "$out/summary.txt"
  else
    say "$name: NO LOG (timeout or crash), see $out/$name.txt"
    tail -5 "$out/$name.txt"
    fail=1
  fi
done
say "matrix: $([ $fail = 0 ] && echo OK || echo FAILED)"
exit $fail
