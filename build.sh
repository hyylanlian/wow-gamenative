#!/usr/bin/env bash
# Fetch (or reuse) the pinned GameNative tag, integrate the WoW overlay, build the modern debug APK.
#   ./build.sh                       # uses UPSTREAM's tag and the pinned tree
#   ./build.sh v1.4.2-prerelease /root/wowarm/src/wow-arm/upstream
#   GRADLE_TASK=:app:testModernDebugUnitTest ./build.sh
set -euo pipefail
suite=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
tag=${1:-$(sed -n 's/^tag=//p' "$suite/UPSTREAM")}
tree=$(sed -n 's/^tree=//p' "$suite/UPSTREAM")
dir=${2:-${WOW_UPSTREAM_DIR:-$suite/.upstream}}
mirror=${GITHUB_MIRROR:-https://gh-proxy.com/https://github.com}
repo=${WOW_UPSTREAM_REPO:-utkarshdalal/GameNative.git}
gradle_task=${GRADLE_TASK:-:app:assembleModernDebug}
# Extra Gradle flags; arm64 hosts without the SDK's x86 tools pass the aapt2 shim here too:
#   WOW_GRADLE_ARGS="-Pandroid.aapt2FromMavenOverride=/opt/aapt2shim/aapt2 --offline"
gradle_args="-Pandroid.builder.sdkDownload=${WOW_SDK_DOWNLOAD:-true} ${WOW_GRADLE_ARGS:-}"
sdk=${ANDROID_SDK_DIR:-${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/android-sdk}}}

if [ ! -d "$dir/.git" ]; then
    echo "== clone $repo@$tag into $dir via $mirror"
    rm -rf "$dir"
    git clone --depth 1 --branch "$tag" "$mirror/$repo" "$dir"
    # Submodules carry the prebuilt runtime sources and the JVM modules the app links.
    (cd "$dir" && git config url."$mirror/".insteadOf "https://github.com/" && git submodule update --init --depth 1)
fi

python3 "$suite/integrate.py" --upstream-dir "$dir" --check --expect-tree "$tree"
python3 "$suite/integrate.py" --upstream-dir "$dir" --report --expect-tree "$tree"

# Proton/DXVK/Turnip archives are hundreds of MB; fetching them is explicit.
if [ "${WOW_FETCH_COMPONENTS:-0}" = "1" ]; then
    WOW_UPSTREAM="$dir" "$suite/tools/fetch_components.sh"
fi

# An APK without bundled_components installs but fails at launch with
# "Failed to extract Proton or graphics components." Refuse to assemble one by accident.
case "$gradle_task" in
    *assemble*)
        comps="$dir/app/src/main/assets/bundled_components"
        missing=""
        [ -s "$comps/proton-11.0-90624-arm64ec.wcp" ] || missing="$missing proton"
        { [ -s "$comps/dxvk-3.1.1-wow-aarch64.wcp" ] || [ -s "$comps/dxvk-2.4.1-wow-aarch64-test.wcp" ]; } || missing="$missing dxvk"
        if [ -n "$missing" ] && [ "${WOW_ALLOW_MISSING_COMPONENTS:-0}" != "1" ]; then
            echo "ERROR: missing bundled components:$missing (expected in $comps)." >&2
            echo "       run WOW_FETCH_COMPONENTS=1 ./build.sh, or set WOW_ALLOW_MISSING_COMPONENTS=1 to test without them." >&2
            exit 2
        fi
        ;;
esac

if [ -d "$sdk" ]; then
    echo "sdk.dir=$sdk" > "$dir/local.properties"
    # arm64 hosts run the SDK's x86 cmake/ninja through the qemu shim (see /opt/cmakeshim).
    if [ -x /opt/cmakeshim/bin/cmake ]; then
        echo "cmake.dir=/opt/cmakeshim" >> "$dir/local.properties"
    fi
    # Use the NDK that is installed when the pinned one is not (offline builders).
    # A failed SDK download leaves a stub dir (source.properties only) that would win a naive sort.
    if [ -z "${WOW_NDK_VERSION:-}" ] && [ -d "$sdk/ndk" ]; then
        complete=""
        for candidate in $(ls -1 "$sdk/ndk" | sort -V | tac); do
            if [ -f "$sdk/ndk/$candidate/build/cmake/android.toolchain.cmake" ]; then complete=$candidate; break; fi
        done
        if [ -n "$complete" ] && [ "$complete" != "27.3.13750724" ]; then
            export WOW_NDK_VERSION=$complete
            echo "== NDK 27.3.13750724 absent; building with $WOW_NDK_VERSION"
        fi
    fi
else
    echo "warning: Android SDK not found at $sdk; leaving local.properties untouched" >&2
fi

echo "== gradle $gradle_task"
(cd "$dir" && if [ -n "${GRADLE_BIN:-}" ]; then
    # shellcheck disable=SC2086
    "$GRADLE_BIN" "$gradle_task" $gradle_args
else
    # shellcheck disable=SC2086
    ./gradlew "$gradle_task" $gradle_args
fi)
case "$gradle_task" in
    *assemble*) echo "APK: $dir/app/build/outputs/apk/modern/debug/app-modern-debug.apk" ;;
esac
