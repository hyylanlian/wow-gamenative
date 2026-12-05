#!/usr/bin/env bash
# Samples the PERF-RESULTS.md metrics for one 10-minute A/B round. Run once per variant; the caller
# changes displayServer/root mode between runs.
#   ./perf_ab.sh A1 600 [serial]
# Writes a CSV row every 10 s and prints the mean/min/max summary. FPS/1% low come from
# DXVK_HUD=fps,frametimes on screen (or the QuickMenu HUD), entered by the tester.
set -uo pipefail
label=${1:?usage: perf_ab.sh <label> [seconds] [serial]}
seconds=${2:-600}
serial=${3:-}
adb_args=()
[ -n "$serial" ] && adb_args=(-s "$serial")
out="perf-$label-$(date +%Y%m%d-%H%M%S).csv"
echo "label,elapsed_s,battery_temp_c,current_now_ua,thermal_zone_max_c" > "$out"

start=$(date +%s)
while :; do
    now=$(date +%s); elapsed=$((now - start))
    [ "$elapsed" -ge "$seconds" ] && break
    vals=$(adb "${adb_args[@]}" shell '
        t=$(cat /sys/class/power_supply/battery/temp 2>/dev/null | tr -d "\r");
        c=$(cat /sys/class/power_supply/battery/current_now 2>/dev/null | tr -d "\r");
        z=$(for f in /sys/class/thermal/thermal_zone*/temp; do cat "$f" 2>/dev/null; done | sort -n | tail -1 | tr -d "\r");
        echo "${t:-},${c:-},${z:-}"' | tr -d '\r')
    echo "$label,$elapsed,$vals" >> "$out"
    sleep 10
done

echo "wrote $out"
python3 - "$out" <<'PY'
import csv, sys, statistics
rows=list(csv.DictReader(open(sys.argv[1])))
def col(name):
    return [float(r[name]) for r in rows if r[name] not in ("", None)]
for name in ("battery_temp_c","current_now_ua","thermal_zone_max_c"):
    v=col(name)
    if v: print(f"{name}: mean {statistics.mean(v):.1f} min {min(v):.1f} max {max(v):.1f} n={len(v)}")
PY
