#!/usr/bin/env bash
# Runs server (pytest), app and reveil (Robolectric) automatic tests, then lists manual acceptance scenarios.
# Usage: scripts/tests.sh [--build]   (--build also assembles the debug APK)
set -u
cd "$(dirname "$0")/.."
status=0

echo "== Serveur (pytest) =="
( cd serveur && .venv/bin/python -m pytest -q ) || status=1

echo; echo "== Radio sur l'enceinte (unittest) =="
( cd enceinte && python3 -m unittest discover -s tests -t . ) || status=1

echo; echo "== Application (Robolectric) =="
( cd android && ./gradlew -q :app:testDebugUnitTest ) || status=1

echo; echo "== Suzette Réveil (Robolectric) =="
( cd android && ./gradlew -q :reveil:testDebugUnitTest ) || status=1
if [ "$status" -eq 0 ] && [ "${1:-}" = "--build" ]; then
  ( cd android && ./gradlew -q :app:assembleDebug :reveil:assembleDebug ) || status=1
  # A-83: the phone (Galaxy A13) runs a 32-bit Android: the APK must carry armeabi-v7a native libs
  if [ "$status" -eq 0 ] && ! unzip -l android/app/build/outputs/apk/debug/app-debug.apk | grep -q "lib/armeabi-v7a/libsherpa-onnx-jni.so"; then
    echo "A-83 ÉCHEC : l'APK ne contient pas la voix pour armeabi-v7a (téléphone 32 bits)"; status=1
  fi
  # A-84: sherpa-onnx must stay on 1.x (2.x no longer phonemizes Piper voices: the agenda voice fell back to the phone TTS)
  if ! grep -q 'libs/sherpa-onnx-1\.[0-9.]*\.aar' android/app/build.gradle.kts || grep -q 'sherpa-onnx-2\.' android/app/build.gradle.kts; then
    echo "A-84 ÉCHEC : sherpa-onnx doit rester en version 1.x (la 2.x ne sait plus lire les voix Piper)"; status=1
  fi
  # Suzette Réveil (F46): same two guarantees for its own APK (same voice, same 32-bit phone)
  if [ "$status" -eq 0 ] && ! unzip -l android/reveil/build/outputs/apk/debug/reveil-debug.apk | grep -q "lib/armeabi-v7a/libsherpa-onnx-jni.so"; then
    echo "A-83 ÉCHEC (réveil) : l'APK ne contient pas la voix pour armeabi-v7a (téléphone 32 bits)"; status=1
  fi
  if ! grep -q 'libs/sherpa-onnx-1\.[0-9.]*\.aar' android/reveil/build.gradle.kts || grep -q 'sherpa-onnx-2\.' android/reveil/build.gradle.kts; then
    echo "A-84 ÉCHEC (réveil) : sherpa-onnx doit rester en version 1.x"; status=1
  fi
fi

echo; echo "== Scénarios à vérifier à la main (docs/tests/ACCEPTATION.md) =="
grep -E '^\| A-[0-9]+ .*\| Manuel \|' docs/tests/ACCEPTATION.md \
  | awk -F'|' '{for(i=2;i<=7;i++)gsub(/^ +| +$/,"",$i); printf "  [ ] %s (%s, %s) %s -> %s\n", $2, $3, $7, $4, $5}'
exit "$status"
