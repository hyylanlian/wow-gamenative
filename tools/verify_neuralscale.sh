#!/usr/bin/env bash
# Validates a NeuralScale payload without a device: required layer, QNN runtime, HTP skels and the
# FSR 4.1 Lite SPIR-V pack. Exits 2 when a required entry is missing.
#   ./verify_neuralscale.sh [neuralscale-*.tzst]
set -euo pipefail
archive=${1:-}
if [ -z "$archive" ]; then
    archive=$(ls -1t "$HOME/.cache/wow-gamenative"/neuralscale-*.tzst 2>/dev/null | head -1 || true)
fi
[ -n "$archive" ] && [ -f "$archive" ] || { echo "usage: $0 <neuralscale-*.tzst>" >&2; exit 2; }

list=$(tar --zstd -tf "$archive")
required=(
    ./layer/libVkLayer_gamescope_npu.so
    ./libQnnHtp.so
    ./libQnnHtpPrepare.so
    ./adsp/libQnnHtpV79Skel.so
    ./adsp/libQnnHtpV81Skel.so
    ./fsr4_v07_i8.wpack
    ./dll/nvngx.dll
    ./dll/amd_fidelityfx_vk.dll
)
missing=0
for entry in "${required[@]}"; do
    if grep -qx "$entry" <<<"$list"; then
        echo "ok   $entry"
    else
        echo "MISS $entry"
        missing=1
    fi
done
lite=$(grep -c '^\./fsr412_lite/.*\.spv$' <<<"$list" || true)
echo "fsr412_lite spv: $lite"
[ "$lite" -ge 10 ] || { echo "MISS fsr412_lite SPIR-V pack" >&2; missing=1; }
echo "archive: $archive ($(du -h "$archive" | cut -f1))"
exit $missing
