#!/usr/bin/env bash
# Runs server (pytest) and app (Robolectric) automatic tests, then lists manual acceptance scenarios.
# Usage: scripts/tests.sh [--build]   (--build also assembles the debug APK)
set -u
cd "$(dirname "$0")/.."
status=0

echo "== Serveur (pytest) =="
( cd serveur && .venv/bin/python -m pytest -q ) || status=1

echo; echo "== Application (Robolectric) =="
( cd android && ./gradlew -q testDebugUnitTest ) || status=1
if [ "$status" -eq 0 ] && [ "${1:-}" = "--build" ]; then
  ( cd android && ./gradlew -q assembleDebug ) || status=1
fi

echo; echo "== Scénarios à vérifier à la main (docs/tests/ACCEPTATION.md) =="
grep -E '^\| A-[0-9]+ .*\| Manuel \|' docs/tests/ACCEPTATION.md \
  | awk -F'|' '{for(i=2;i<=7;i++)gsub(/^ +| +$/,"",$i); printf "  [ ] %s (%s, %s) %s -> %s\n", $2, $3, $7, $4, $5}'
exit "$status"
