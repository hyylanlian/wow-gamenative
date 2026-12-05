#!/usr/bin/env bash
# Keep the ported DroidDeck input layer (overlay/app/.../wow/input) in lockstep with upstream.
#
# Three layers, tracked files are never edited by hand:
#   src/wow-arm/droiddeck/            upstream git checkout (tracking point in droiddeck.ref)
#   patches/droiddeck/*.patch         every port change, applied over fresh upstream copies
#   overlay/app/.../wow/input/        the integrated layer: patched tracked files + the adaptation
#                                     files upstream does not have (WoWInputSink, WoWInputHost, ...)
#
# Usage:
#   tools/sync_droiddeck.sh [ref]     fetch + checkout ref (default origin/main), copy the tracked
#                                     files, apply the patches, replace the overlay when it changed,
#                                     record the tracking point, then integrate-check + input tests.
#   tools/sync_droiddeck.sh --regen   rebuild patches/*.patch from the current checkout (the baseline
#                                     the overlay was ported from) and the current overlay, then
#                                     self-verify that the series reproduces the overlay.
#   tools/sync_droiddeck.sh --dry-run stop after the patch stage; report the overlay differences.
#   tools/sync_droiddeck.sh --offline never touch the network.
#
# A patch that no longer applies leaves its name in patches/droiddeck/conflicts.list and keeps the
# staging tree for manual resolution; the overlay is never half-updated.
set -euo pipefail

suite=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
root=$(CDPATH= cd -- "$suite/.." && pwd)
dd_repo=${WOW_DD_REPO_DIR:-$root/src/wow-arm/droiddeck}
patch_dir="$suite/patches/droiddeck"
file_list="$patch_dir/file-list.txt"
ref_file="$patch_dir/droiddeck.ref"
conflicts="$patch_dir/conflicts.list"
overlay="$suite/overlay"
upstream_dir=${WOW_UPSTREAM_DIR:-$root/src/wow-arm/upstream}
gradle_task=${WOW_DD_TEST_TASK:-:app:testModernDebugUnitTest}
# arm64 hosts cannot run the x86 aapt2 daemon; use the qemu shim when present (see build.sh).
default_gradle_args="-PwowNoNative"
[ -x /opt/aapt2shim/aapt2 ] && default_gradle_args="$default_gradle_args -Pandroid.aapt2FromMavenOverride=/opt/aapt2shim/aapt2"
gradle_args="${WOW_GRADLE_ARGS:-$default_gradle_args}"
sdk=${ANDROID_SDK_DIR:-${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/android-sdk}}}

regen=0; dry_run=0; offline=0
ref=""
while [ $# -gt 0 ]; do
    case "$1" in
        --regen) regen=1 ;;
        --dry-run) dry_run=1 ;;
        --offline) offline=1 ;;
        --) shift; break ;;
        -*) echo "unknown option: $1" >&2; exit 2 ;;
        *) ref=$1 ;;
    esac
    shift
done

say() { printf 'dd-sync: %s\n' "$*"; }
die() { printf 'dd-sync: ERROR: %s\n' "$*" >&2; exit "${2:-1}"; }

require_checkout() {
    [ -d "$dd_repo/.git" ] || die "no DroidDeck checkout at $dd_repo"
    [ -f "$file_list" ] || die "missing $file_list"
}

tracked_files() {
    awk -F '\t' '!/^#/ && NF == 2 {print}' "$file_list"
}

apply_patches() { # apply_patches <stage-dir>; returns 0 only when every patch applied
    local stage=$1 failed=0 patch
    rm -f "$conflicts"
    local count=0
    for patch in "$patch_dir"/*.patch; do
        [ -e "$patch" ] || die "no patches in $patch_dir (run --regen first)"
        count=$((count + 1))
        if ! git -C "$stage" apply --3way -p1 "$patch"; then
            say "patch failed: $(basename "$patch")"
            printf '%s\n' "$(basename "$patch")" >> "$conflicts"
            failed=1
            # Keep later patches independent: drop this patch's partial application.
            git -C "$stage" reset --hard -q
        fi
    done
    [ "$count" -gt 0 ] || die "no patches found in $patch_dir"
    return "$failed"
}

regen_patches() {
    require_checkout
    local baseline n=0 scratch up ovl name
    baseline=$(git -C "$dd_repo" rev-parse HEAD)
    say "regenerating patches from checkout $baseline"
    rm -f "$patch_dir"/*.patch
    while IFS=$'\t' read -r up ovl; do
        [ -f "$dd_repo/$up" ] || die "baseline checkout lacks $up"
        [ -f "$overlay/$ovl" ] || die "overlay lacks $ovl (tracked in file-list.txt)"
        n=$((n + 1))
        scratch=$(mktemp -d)
        mkdir -p "$scratch/overlay/$(dirname "$ovl")"
        git -C "$scratch" init -q
        cp "$dd_repo/$up" "$scratch/overlay/$ovl"
        git -C "$scratch" add -A
        git -C "$scratch" -c user.name=ddsync -c user.email=ddsync@local commit -qm upstream >/dev/null
        cp "$overlay/$ovl" "$scratch/overlay/$ovl"
        name=$(basename "$ovl")
        git -C "$scratch" diff --binary HEAD -- "overlay/$ovl" > "$patch_dir/$(printf '%04d' "$n")-$name.patch"
        rm -rf "$scratch"
    done < <(tracked_files)
    say "wrote $n patches into $patch_dir"
}

self_verify_patches() {
    local stage=$(mktemp -d) rc=0 up ovl
    git -C "$stage" init -q
    while IFS=$'\t' read -r up ovl; do
        mkdir -p "$stage/overlay/$(dirname "$ovl")"
        cp "$dd_repo/$up" "$stage/overlay/$ovl"
    done < <(tracked_files)
    git -C "$stage" add -A
    git -C "$stage" -c user.name=ddsync -c user.email=ddsync@local commit -qm base >/dev/null
    if ! apply_patches "$stage"; then
        say "regenerated patches do not apply cleanly at the baseline checkout; series NOT faithful"
        rc=1
    else
        while IFS=$'\t' read -r up ovl; do
            if ! cmp -s "$stage/overlay/$ovl" "$overlay/$ovl"; then
                say "patch series does not reproduce overlay file: $ovl"
                rc=1
            fi
        done < <(tracked_files)
        [ "$rc" = 0 ] && say "patches verified: the series reproduces the overlay from the baseline checkout"
    fi
    rm -rf "$stage"
    return "$rc"
}

fetch_upstream() {
    local attempt=1 delay=5 err
    err=$(mktemp)
    trap 'rm -f "$err"' RETURN
    while :; do
        # --tags plus the default branch by name: a --branch-tag shallow clone pins
        # remote.origin.fetch to a single tag and would never pull the tracking branch.
        if git -C "$dd_repo" fetch origin --tags -q 2>"$err" &&
            git -C "$dd_repo" fetch origin -q "+refs/heads/main:refs/remotes/origin/main" 2>>"$err"; then return 0; fi
        if [ "$attempt" -ge 5 ]; then
            cat "$err" >&2
            die "fetch failed after $attempt attempts (retry later or use --offline)"
        fi
        say "fetch attempt $attempt failed; retrying in ${delay}s"
        sleep "$delay"
        attempt=$((attempt + 1)); delay=$((delay * 2))
    done
}

resolve_ref() { # resolve_ref <target>; empty = origin/main
    local target=${1:-origin/main} resolved
    resolved=$(git -C "$dd_repo" rev-parse --verify -q "${target}^{commit}" 2>/dev/null || true)
    if [ -z "$resolved" ]; then
        resolved=$(git -C "$dd_repo" rev-parse --verify -q "refs/tags/${target}^{commit}" 2>/dev/null || true)
    fi
    printf '%s' "$resolved"
}

# --------------------------------------------------------------------- main
if [ "$regen" = 1 ]; then
    require_checkout
    regen_patches
    self_verify_patches || die "self-verification failed; the patch series is not faithful"
    exit 0
fi

require_checkout
if [ "$offline" != 1 ]; then fetch_upstream; fi
commit=$(resolve_ref "$ref")
[ -n "$commit" ] || die "cannot resolve ref '${ref:-origin/main}' in $dd_repo"
say "target ref '${ref:-origin/main}' -> $commit"
git -C "$dd_repo" checkout --detach -q "$commit"

stage=$(mktemp -d)
trap 'rm -rf "$stage"' EXIT
git -C "$stage" init -q
missing=0
while IFS=$'\t' read -r up ovl; do
    if [ ! -f "$dd_repo/$up" ]; then
        say "upstream no longer ships $up (overlay $ovl)"
        missing=1
    else
        mkdir -p "$stage/overlay/$(dirname "$ovl")"
        cp "$dd_repo/$up" "$stage/overlay/$ovl"
    fi
done < <(tracked_files)
[ "$missing" = 0 ] || die "tracked files moved or removed upstream; update file-list.txt/patches first"
git -C "$stage" add -A
git -C "$stage" -c user.name=ddsync -c user.email=ddsync@local commit -qm "upstream $commit" >/dev/null

if ! apply_patches "$stage"; then
    trap - EXIT
    die "patch application failed; staging kept at $stage, conflicts in $conflicts" 2
fi

changed=0
changed_files=$(mktemp)
trap 'rm -rf "$stage" "$changed_files"' EXIT
while IFS=$'\t' read -r up ovl; do
    if ! cmp -s "$stage/overlay/$ovl" "$overlay/$ovl"; then changed=1; printf '%s\n' "$ovl" >> "$changed_files"; fi
done < <(tracked_files)

if [ "$changed" = 0 ]; then
    say "overlay already matches $commit; nothing to copy"
elif [ "$dry_run" = 1 ]; then
    say "overlay would change in:"
    sed 's/^/  /' "$changed_files"
    say "--dry-run: overlay left untouched"
    exit 0
else
    say "overlay changes:"
    sed 's/^/  /' "$changed_files"
    while IFS= read -r ovl; do cp "$stage/overlay/$ovl" "$overlay/$ovl"; done < "$changed_files"
    say "overlay updated"
fi

if [ "$dry_run" != 1 ]; then
    {
        echo "ref=${ref:-origin/main}"
        echo "commit=$commit"
        echo "date=$(date -u +%Y-%m-%d)"
        echo "repo=${WOW_DD_REPO:-Droid-Deck/DroidDeck.git}"
    } > "$ref_file"
    say "tracking point recorded in $ref_file"
fi

if [ -d "$upstream_dir" ]; then
    say "integrate check against $upstream_dir"
    python3 "$suite/integrate.py" --upstream-dir "$upstream_dir" --check
else
    say "GameNative checkout not found at $upstream_dir; skipping integrate check"
fi

if [ "$dry_run" = 1 ]; then exit 0; fi
if [ -d "$sdk" ] && [ -x "$upstream_dir/gradlew" ]; then
    say "input-layer unit tests: $gradle_task --tests app.gamenative.wow.input.InputDefaults*"
    # The wrapper phones home to validate the distribution URL and hangs offline; run the cached
    # distribution's binary directly when present.
    gradle_home=${GRADLE_USER_HOME:-$HOME/.gradle}
    dist_bin=${GRADLE_BIN:-$(find "$gradle_home"/wrapper/dists -path '*/gradle-*/bin/gradle' -type f 2>/dev/null | sort -V | tail -1)}
    if [ -n "$dist_bin" ] && [ -x "$dist_bin" ]; then
        (cd "$upstream_dir" && "$dist_bin" --offline --no-daemon $gradle_args "$gradle_task" --tests "app.gamenative.wow.input.InputDefaults*")
    else
        (cd "$upstream_dir" && ./gradlew --offline --no-daemon $gradle_args "$gradle_task" --tests "app.gamenative.wow.input.InputDefaults*")
    fi
else
    say "SDK or gradlew missing; input-layer unit tests not run"
fi
