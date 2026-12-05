#!/usr/bin/env bash
# Device-side NeuralScale / FSR 4.1 Lite readiness check (the build machine cannot cover this).
#   ./verify_neuralscale_device.sh [serial]
# Exits 2 when a required precondition fails.
set -uo pipefail
serial=${1:-}
adb_args=()
[ -n "$serial" ] && adb_args=(-s "$serial")
run() { adb "${adb_args[@]}" shell "$@"; }

echo "== device"
adb "${adb_args[@]}" get-state || exit 2

echo "== root (Magisk su)"
run 'su -c id' | grep -q 'uid=0' && echo "ok   su uid=0" || { echo "MISS root"; exit 2; }

echo "== Hexagon fastrpc nodes"
for node in /dev/fastrpc-cdsp /dev/fastrpc-adsp; do
    run "su -c 'test -e $node && echo yes'" | grep -q yes && echo "ok   $node" || echo "warn $node absent"
done

echo "== payload"
pkg=app.wowforever
dir=/data/data/$pkg/files/neuralscale
run "su -c 'test -f $dir/layer/libVkLayer_gamescope_npu.so && echo yes'" | grep -q yes \
    && echo "ok   Vulkan layer" || { echo "MISS layer (start the game once so the payload downloads)"; exit 2; }
run "su -c 'test -f $dir/libQnnHtp.so && echo yes'" | grep -q yes && echo "ok   QNN runtime" || echo "MISS QNN runtime"
for skel in V79 V81; do
    run "su -c 'test -f $dir/adsp/libQnnHtp${skel}Skel.so && echo yes'" | grep -q yes \
        && echo "ok   HTP $skel skel" || echo "warn HTP $skel skel absent"
done
count=$(run "su -c 'ls $dir/fsr412_lite/*.spv 2>/dev/null | wc -l'" | tr -d '\r' | tail -1)
echo "fsr412_lite spv: ${count:-0}"

echo "== runtime log (last FSR lines)"
run "su -c 'logcat -d -t 400 | grep -E \"FSR 4\\.1|NeuralScale|GN_FSR4\" | tail -n 10'" || true
echo
echo "Pass when the log shows 'FSR 4.1.2 Lite INT8 Hexagon HTP v81 NPU graph READY!' after a launch."
