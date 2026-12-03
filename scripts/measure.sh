#!/usr/bin/env bash
# Measure startup, bitrate switches and rebuffers on a running Android emulator.
#
# Usage: scripts/measure.sh [video_id] [runs] [seconds]
#   video_id  catalog id to play (default: bipbop-throttled)
#   runs      runs per network profile (default: 10)
#   seconds   playback time per run (default: 60)
#
# Needs: adb on PATH, one emulator running, the debug app installed, the Go API
# running on the host (the app reaches it at 10.0.2.2:8080), and tools/throttle on :9090.
# Runs are interleaved across profiles (run 1 of every profile, then run 2, ...) so
# CDN drift over time is spread evenly instead of landing on one profile.
# Output: measurements/raw/<profile>.txt (one line per run: the app's summary line, or
#         "missing=1" if none arrived) and measurements/results.md (medians per profile,
#         over completed runs only).
set -euo pipefail

VIDEO="${1:-bipbop-throttled}"
RUNS="${2:-10}"
SECS="${3:-60}"
PKG="dev.harshpanchal.hlsplayer"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
RAW="$ROOT/measurements/raw"
OUT="$ROOT/measurements/results.md"

# profile name : link rate kbit/s (0 = unlimited) : per-request latency ms
# Applied by tools/throttle on the host (emulator network shaping proved unreliable).
THROTTLE="${THROTTLE:-http://localhost:9090}"
PROFILES=("unlimited:0:0" "6mbps:6000:50" "3mbps:3000:100")

command -v adb >/dev/null || { echo "adb not found on PATH" >&2; exit 1; }
adb get-state >/dev/null 2>&1 || { echo "no device or emulator connected" >&2; exit 1; }
adb shell pm path "$PKG" >/dev/null 2>&1 || { echo "$PKG is not installed" >&2; exit 1; }

restore_network() {
  curl -sf "$THROTTLE/_net?kbps=0&latency_ms=0" >/dev/null 2>&1 || true
}
trap restore_network EXIT
trap 'restore_network; exit 130' INT

mkdir -p "$RAW"
for p in "${PROFILES[@]}"; do
  IFS=: read -r name _ _ <<<"$p"
  : >"$RAW/$name.txt"
done

# The app gives up after 3*SECS+30 s; this timeout must exceed that.
TIMEOUT=$((3 * SECS + 60))

for i in $(seq 1 "$RUNS"); do
  for p in "${PROFILES[@]}"; do
    IFS=: read -r name kbps lat <<<"$p"
    curl -sf "$THROTTLE/_net?kbps=$kbps&latency_ms=$lat" >/dev/null
    adb shell am force-stop "$PKG"
    adb logcat -c
    adb shell am start -W -a android.intent.action.VIEW \
      -d "hlsplayer://play/$VIDEO?autoplay_s=$SECS" >/dev/null
    line=""
    for _ in $(seq 1 "$TIMEOUT"); do
      line="$(adb logcat -d -v raw -s HLSMETRIC:I | grep 'event=summary' | tail -1 || true)"
      [ -n "$line" ] && break
      sleep 1
    done
    if [ -z "$line" ]; then
      line="missing=1"
      echo "  run $i [$name]: no summary line (timeout)" >&2
    else
      echo "  run $i [$name]: $line"
    fi
    echo "$line" >>"$RAW/$name.txt"
  done
done

restore_network

python3 - "$RAW" "$OUT" "$VIDEO" "$SECS" <<'PY'
import statistics, sys, pathlib, datetime
raw, out, video, secs = pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2]), sys.argv[3], sys.argv[4]

def parse(line):
    return dict(kv.split("=", 1) for kv in line.split() if "=" in kv)

rows = []
for name in ["unlimited", "6mbps", "3mbps"]:
    f = raw / f"{name}.txt"
    runs = [parse(l) for l in f.read_text().splitlines() if l.strip()] if f.exists() else []
    missing = [r for r in runs if "missing" in r]
    summaries = [r for r in runs if r.get("event") == "summary"]
    completed = [r for r in summaries if r.get("completed") == "true"]
    gave_up = [r for r in summaries if r.get("completed") != "true"]

    def med(key):
        vals = []
        for r in completed:
            try:
                v = int(r[key])
            except (KeyError, ValueError):
                continue
            if v >= 0:
                vals.append(v)
        return statistics.median(vals) if vals else "n/a"

    rows.append(
        f"| {name} | {len(runs)} | {len(completed)} | {len(gave_up)} | {len(missing)} | "
        f"{med('startup_ms')} | {med('switches')} | {med('rebuffers')} | {med('rebuffer_ms')} | "
        f"{med('bitrate_kbps')} | {med('est_kbps')} |")

out.write_text(
    f"# Measurements\n\nVideo `{video}`, {secs} s per run, Android emulator, "
    f"{datetime.date.today().isoformat()}. Medians over completed runs only; runs that gave up "
    "or produced no summary line are counted in their own columns, not in the medians.\n\n"
    "| Network profile | Runs | Completed | Gave up | Missing | Startup (ms) | Bitrate switches | "
    "Rebuffers | Rebuffer time (ms) | Final variant bitrate (declared, kbps) | "
    "Est. bandwidth (kbps) |\n"
    "|---|---|---|---|---|---|---|---|---|---|---|\n" + "\n".join(rows) + "\n")
print(out.read_text())
PY
