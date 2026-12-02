#!/usr/bin/env bash
# Measure startup, bitrate switches and rebuffers on a running Android emulator.
#
# Usage: scripts/measure.sh [video_id] [runs] [seconds]
#   video_id  catalog id to play (default: bbb)
#   runs      runs per network profile (default: 10)
#   seconds   playback time per run (default: 60)
#
# Needs: adb on PATH, one emulator running, the debug app installed, the Go API
# running on the host (the app reaches it at 10.0.2.2:8080).
# Output: measurements/raw/<profile>.txt (one summary line per run) and
#         measurements/results.md (medians per profile).
set -euo pipefail

VIDEO="${1:-bbb}"
RUNS="${2:-10}"
SECS="${3:-60}"
PKG="dev.harshpanchal.hlsplayer"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
RAW="$ROOT/measurements/raw"
OUT="$ROOT/measurements/results.md"

# profile name : emulator speed : emulator delay
PROFILES=("full:full:none" "4g-like:lte:none" "3g-like:umts:umts")

command -v adb >/dev/null || { echo "adb not found on PATH" >&2; exit 1; }
adb get-state >/dev/null 2>&1 || { echo "no device or emulator connected" >&2; exit 1; }
adb shell pm path "$PKG" >/dev/null 2>&1 || { echo "$PKG is not installed" >&2; exit 1; }

mkdir -p "$RAW"

for p in "${PROFILES[@]}"; do
  IFS=: read -r name speed delay <<<"$p"
  echo "== $name (speed=$speed delay=$delay)"
  adb emu network speed "$speed" >/dev/null
  adb emu network delay "$delay" >/dev/null
  : >"$RAW/$name.txt"
  for i in $(seq 1 "$RUNS"); do
    adb shell am force-stop "$PKG"
    adb logcat -c
    adb shell am start -W -a android.intent.action.VIEW \
      -d "hlsplayer://play/$VIDEO?autoplay_s=$SECS" >/dev/null
    # Wait for the summary line, with a timeout of playback time + 60 s.
    line=""
    for _ in $(seq 1 $((SECS + 60))); do
      line="$(adb logcat -d -v raw -s HLSMETRIC:I | grep 'event=summary' | tail -1 || true)"
      [ -n "$line" ] && break
      sleep 1
    done
    if [ -z "$line" ]; then
      echo "  run $i: no summary line (timeout)" >&2
      continue
    fi
    echo "$line" >>"$RAW/$name.txt"
    echo "  run $i: $line"
  done
done

# Restore the emulator network.
adb emu network speed full >/dev/null
adb emu network delay none >/dev/null

python3 - "$RAW" "$OUT" "$VIDEO" "$SECS" <<'PY'
import statistics, sys, pathlib, datetime
raw, out, video, secs = pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2]), sys.argv[3], sys.argv[4]

def parse(line):
    return dict(kv.split("=", 1) for kv in line.split() if "=" in kv)

rows = []
for name in ["full", "4g-like", "3g-like"]:
    f = raw / f"{name}.txt"
    runs = [parse(l) for l in f.read_text().splitlines() if l.strip()] if f.exists() else []
    if not runs:
        rows.append(f"| {name} | 0 | n/a | n/a | n/a | n/a | n/a |")
        continue
    def med(key):
        vals = [int(r[key]) for r in runs if key in r and int(r[key]) >= 0]
        return statistics.median(vals) if vals else "n/a"
    rows.append(f"| {name} | {len(runs)} | {med('startup_ms')} | {med('switches')} | "
                f"{med('rebuffers')} | {med('rebuffer_ms')} | {med('bitrate_kbps')} |")

out.write_text(
    f"# Measurements\n\nVideo `{video}`, {secs} s per run, Android emulator, "
    f"{datetime.date.today().isoformat()}. Medians across runs.\n\n"
    "| Network profile | Runs | Startup (ms) | Bitrate switches | Rebuffers | Rebuffer time (ms) | Final bitrate (kbps) |\n"
    "|---|---|---|---|---|---|---|\n" + "\n".join(rows) + "\n")
print(out.read_text())
PY
