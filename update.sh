#!/usr/bin/env bash
# Integrate the overlay into a newer GameNative tag.
#   ./update.sh v1.5.0
# Validates every anchor against the new tag before touching the build, builds the
# modern debug APK, and only then replaces UPSTREAM. Anchor drift prints the expected
# anchor and the current file around its closest match; fix anchors.json, never the
# upstream files.
set -euo pipefail
suite=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
tag=${1:?usage: update.sh <tag>}
dir=${2:-/tmp/GameNative-$tag}
mirror=${GITHUB_MIRROR:-https://gh-proxy.com/https://github.com}
repo=${WOW_UPSTREAM_REPO:-utkarshdalal/GameNative.git}
sdk=${ANDROID_SDK_DIR:-${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/android-sdk}}}

rm -rf "$dir"
git clone --depth 1 --branch "$tag" "$mirror/$repo" "$dir"
(cd "$dir" && git config url."$mirror/".insteadOf "https://github.com/" && git submodule update --init --depth 1)
commit=$(git -C "$dir" rev-parse HEAD)
tree=$(git -C "$dir" rev-parse 'HEAD^{tree}')
echo "== $tag -> $commit (tree $tree)"

if ! python3 "$suite/integrate.py" --upstream-dir "$dir" --check; then
    echo "anchors.json needs updating for $tag" >&2
    exit 2
fi
python3 "$suite/integrate.py" --upstream-dir "$dir" --report

if [ -d "$sdk" ]; then
    echo "sdk.dir=$sdk" > "$dir/local.properties"
    if [ -z "${WOW_NDK_VERSION:-}" ] && [ -d "$sdk/ndk" ] && [ ! -d "$sdk/ndk/27.3.13750724" ]; then
        export WOW_NDK_VERSION=$(ls -1 "$sdk/ndk" | sort -V | tail -1)
    fi
fi

(cd "$dir" && if [ -n "${GRADLE_BIN:-}" ]; then "$GRADLE_BIN" :app:assembleModernDebug; else ./gradlew :app:assembleModernDebug; fi)

cat > "$suite/UPSTREAM" <<EOF
tag=$tag
commit=$commit
tree=$tree
date=$(date -u +%Y-%m-%d)
mirror=$mirror
repo=$repo
EOF
echo "updated $(basename "$suite")/UPSTREAM for $tag"
