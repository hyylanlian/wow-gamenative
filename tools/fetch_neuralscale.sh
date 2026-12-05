#!/usr/bin/env bash
# Stages GameNative's NeuralScale payload (AMD FSR 4.1 Lite: Vulkan layer, QNN runtime, bridges)
# into app/src/main/assets so the APK ships it. Without this asset the app downloads the same file
# on first launch, so this script is an offline-build convenience, not a hard requirement.
set -euo pipefail
suite=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
version=${NEURALSCALE_VERSION:-20261203.2}
name="neuralscale-$version.tzst"
dest=${1:-$suite/../src/wow-arm/upstream/app/src/main/assets}
url=${NEURALSCALE_URL:-https://downloads.gamenative.app/$name}
cache=${WOW_CACHE:-$HOME/.cache/wow-gamenative}

mkdir -p "$cache" "$dest"
if [ ! -s "$cache/$name" ]; then
    echo "== downloading $name"
    curl -fL --retry 3 -o "$cache/$name.part" "$url"
    mv "$cache/$name.part" "$cache/$name"
fi
if [ -n "${NEURALSCALE_SHA256:-}" ]; then
    echo "${NEURALSCALE_SHA256}  $cache/$name" | sha256sum -c -
fi
cp "$cache/$name" "$dest/$name"
echo "staged $dest/$name ($(du -h "$dest/$name" | cut -f1))"
