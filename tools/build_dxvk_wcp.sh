#!/usr/bin/env bash
# Builds the pure-ARM64 DXVK component (3.1.1) from tools/wow-session-bridge/dxvk into a WCP archive.
#   ./build_dxvk_wcp.sh [output.wcp]
# The two DLLs are PE32+ Aarch64; the script refuses to package anything else, because a WCP whose
# DLLs are x86 silently breaks the native ARM64 client at launch.
set -euo pipefail
suite=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
src=${WOW_DXVK_DIR:-$suite/tools/wow-session-bridge/dxvk}
out=${1:-$suite/../dist/dxvk-3.1.1-wow-aarch64.wcp}
version=3.1.1-wow-aarch64
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT

machine() { python3 - "$1" <<'PY'
import struct, sys
data = open(sys.argv[1], 'rb').read(0x200)
assert data[:2] == b'MZ', sys.argv[1]
off = struct.unpack_from('<I', data, 0x3C)[0]
print(hex(struct.unpack_from('<H', data, off + 4)[0]))
PY
}

for dll in dxgi.dll d3d11.dll; do
    test -f "$src/$dll" || { echo "missing $src/$dll" >&2; exit 2; }
    m=$(machine "$src/$dll")
    test "$m" = "0xaa64" || { echo "$dll is $m, not Aarch64" >&2; exit 2; }
    mkdir -p "$tmp/system32"
    cp "$src/$dll" "$tmp/system32/$dll"
done

mkdir -p "$tmp/licenses"
cp "$src/LICENSE" "$tmp/licenses/DXVK-LICENSE.txt"

cat > "$tmp/profile.json" <<JSON
{"type":"DXVK","versionName":"$version","versionCode":1,
 "description":"Pure ARM64 DXGI/D3D11 for the native WoW ARM64 client.",
 "files":[{"source":"system32/dxgi.dll","target":"\${system32}/dxgi.dll"},
          {"source":"system32/d3d11.dll","target":"\${system32}/d3d11.dll"}]}
JSON

mkdir -p "$(dirname "$out")"
# Deterministic archive: same bytes on every host, so components.sha256 stays valid.
find "$tmp" -exec touch -t 202601010000.00 {} +
tar --zstd --sort=name --owner=0 --group=0 --numeric-owner --mtime='2026-01-01 00:00Z' -cf "$out" -C "$tmp" .
sha256sum "$out"
