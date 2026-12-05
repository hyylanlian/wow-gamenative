#!/usr/bin/env bash
set -euo pipefail

SUITE="$(cd "$(dirname "$0")" && pwd)"
SUITE_ROOT="$(cd "$(dirname "$0")/.." && pwd)"
REPO_DIR="${WOW_UPSTREAM:-$(cd "$(dirname "$0")/.." && pwd)}"
DEST="$REPO_DIR/app/src/main/assets/bundled_components"
RELEASE_URL="${COMPONENTS_URL:-https://github.com/jaredgei/wow-forever-android/releases/download/components-v1}"
FILES=(
    proton-11.0-90624-arm64ec.wcp
    dxvk-3.1.1-wow-aarch64.wcp
    dxvk-2.4.1-wow-aarch64-test.wcp
    turnip-wow-scheduler-test.zip
    turnip-V32-RP6sched.zip
)

mkdir -p "$DEST"
for f in "${FILES[@]}"; do
    if [ -s "$DEST/$f" ]; then
        echo "have $f"
    elif [ -n "${1:-}" ] && [ -s "$1/$f" ]; then
        cp "$1/$f" "$DEST/$f"
        echo "copied $f"
    elif [ "$f" = "dxvk-3.1.1-wow-aarch64.wcp" ]; then
        # Prefer the vendored archive (components/): building on a CI runner packs differently and
        # the resulting bytes never match the pinned sha256.
        if [ -s "$SUITE_ROOT/components/$f" ]; then
            cp "$SUITE_ROOT/components/$f" "$DEST/$f"
            echo "vendored $f"
        else
            "$SUITE/build_dxvk_wcp.sh" "$DEST/$f"
            echo "built $f"
        fi
    else
        if [ "$f" = "turnip-V32-RP6sched.zip" ]; then
            curl -fL --retry 3 -o "$DEST/$f.part" "https://raw.githubusercontent.com/arusiasotto/wow-forever-a840/main/driver/turnip-V32-RP6sched.zip"
        else
            curl -fL --retry 3 -o "$DEST/$f.part" "$RELEASE_URL/$f"
        fi
        mv "$DEST/$f.part" "$DEST/$f"
        echo "downloaded $f"
    fi
done

(cd "$DEST" && shasum -a 256 -c "$SUITE/components.sha256")
