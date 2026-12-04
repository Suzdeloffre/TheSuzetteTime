#!/usr/bin/env bash
# Downloads what the offline voice needs and that is NOT in Git (about 120 Mo):
#  - sherpa-onnx Android library (AAR)     -> android/app/libs/
#  - Piper fr_FR-siwis-medium voice model   -> android/app/src/main/assets/voice/
# Checks SHA-256 sums; safe to run again.
set -euo pipefail
cd "$(dirname "$0")/.."

# Stay on 1.x: from 2.0 sherpa-onnx no longer phonemizes Piper voices itself (espeak dataDir ignored,
# "no frontend available"), so the voice fell back to the phone TTS. 1.13.8 still uses espeak-ng-data.
SHERPA_VERSION="1.13.8"
AAR_URL="https://github.com/k2-fsa/sherpa-onnx/releases/download/v${SHERPA_VERSION}/sherpa-onnx-${SHERPA_VERSION}.aar"
AAR_SHA256="633c24321e06b1fe79feafa03ea16cbc0f8a286641e2da3559bac91bdb13bd96"
MODEL="vits-piper-fr_FR-siwis-medium"
MODEL_URL="https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/${MODEL}.tar.bz2"
MODEL_SHA256="375909aa30842b3a4efa10b1beb1d761af792960ae6873b4d53889f96c66195b"

fetch() { # url sha256 destination
  if [ -f "$3" ] && echo "$2  $3" | sha256sum -c --quiet - 2>/dev/null; then return 0; fi
  mkdir -p "$(dirname "$3")"
  curl -fL --retry 3 -o "$3.part" "$1"
  echo "$2  $3.part" | sha256sum -c --quiet - || { echo "Somme de contrôle incorrecte pour $1" >&2; rm -f "$3.part"; exit 1; }
  mv "$3.part" "$3"
}

rm -f app/libs/sherpa-onnx-2.*.aar  # older 2.x library, unusable for Piper
fetch "$AAR_URL" "$AAR_SHA256" "app/libs/sherpa-onnx-${SHERPA_VERSION}.aar"

ASSETS="app/src/main/assets/voice"
if [ ! -f "$ASSETS/$MODEL/fr_FR-siwis-medium.onnx" ]; then
  tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
  fetch "$MODEL_URL" "$MODEL_SHA256" "$tmp/model.tar.bz2"
  mkdir -p "$ASSETS"
  tar xjf "$tmp/model.tar.bz2" -C "$ASSETS" --exclude='*.onnx.json' --exclude='MODEL_CARD'
fi
echo "Voix prête : $ASSETS/$MODEL"
