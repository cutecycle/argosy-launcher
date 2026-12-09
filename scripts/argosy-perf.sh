#!/usr/bin/env bash
# argosy-perf.sh - repeatable jank measurement for Argosy, driven by key events only.
#
# Nothing here touches the screen: every interaction is `input keyevent`, and screenshots come
# from `screencap`. That keeps a run identical whether or not anyone is holding the device.
#
# Usage: scripts/argosy-perf.sh <label> [warm|cold]
#   label   directory name under $ARGOSY_PERF_OUT (default ~/tmpbuild/argosy-perf)
#   mode    warm (default) scrolls and opens overlays; scroll scrolls only; cold measures startup
#           frames
#
# Device selection: set ARGOSY_DEVICE=<serial>. Otherwise the single connected device is used.
set -euo pipefail

PKG="com.nendo.argosy.debug"
HOME_ACTIVITY="$PKG/com.nendo.argosy.MainActivity"
OUT_ROOT="${ARGOSY_PERF_OUT:-$HOME/tmpbuild/argosy-perf}"
LABEL="${1:?usage: argosy-perf.sh <label> [warm|cold]}"
MODE="${2:-warm}"

# Keycodes, named so the sequence below reads as navigation rather than numbers.
UP=19; DOWN=20; LEFT=21; RIGHT=22; A=96; B=97; MENU=82; L3=106; R3=107; WAKE=224

resolve_serial() {
  if [ -n "${ARGOSY_DEVICE:-}" ]; then echo "$ARGOSY_DEVICE"; return 0; fi
  local serials count
  serials=$(adb devices | awk 'NR>1 && $2=="device" {print $1}')
  count=$(printf '%s\n' "$serials" | grep -c . || true)
  if [ "$count" -eq 1 ]; then echo "$serials"; return 0; fi
  echo "argosy-perf: need exactly one device, or set ARGOSY_DEVICE" >&2
  printf '%s\n' "$serials" >&2
  return 1
}

serial=$(resolve_serial)
adb=(adb -s "$serial")

# The Duo reports two displays; screencap needs the primary one named or it warns into the file.
display=$("${adb[@]}" shell dumpsys SurfaceFlinger --display-id | awk 'NR==1 {print $2}')
[ -n "$display" ] || { echo "argosy-perf: no display id" >&2; exit 1; }

out="$OUT_ROOT/$LABEL"
mkdir -p "$out"

key() { for k in "$@"; do "${adb[@]}" shell input keyevent "$k" >/dev/null 2>&1; done; }
shot() { "${adb[@]}" exec-out screencap -p -d "$display" > "$out/$1.png"; }

# Frames rendered so far, from the gfxinfo summary. Used to know the app has actually drawn.
frames() {
  local n
  n=$("${adb[@]}" shell dumpsys gfxinfo "$PKG" 2>/dev/null |
    awk '/^Total frames rendered:/ {print $4; exit}') || true
  echo "${n:-0}"
}

wait_for_frames() {
  local want="$1" deadline=$((SECONDS + 30))
  while [ "$SECONDS" -lt "$deadline" ]; do
    [ "$(frames)" -ge "$want" ] && return 0
    sleep 0.5
  done
  echo "argosy-perf: app never drew $want frames" >&2
  return 1
}

"${adb[@]}" shell input keyevent "$WAKE" >/dev/null 2>&1 || true
"${adb[@]}" shell am force-stop "$PKG" >/dev/null 2>&1 || true
sleep 1

if [ "$MODE" = cold ]; then
  # Time to the first drawn frame, which is the only startup number a user waiting on the splash
  # feels. `am start -W` reports no TotalTime for a HOME activity, so it is timed here.
  "${adb[@]}" shell dumpsys gfxinfo "$PKG" reset >/dev/null 2>&1 || true
  started=$(date +%s%N)
  "${adb[@]}" shell am start -a android.intent.action.MAIN -c android.intent.category.HOME \
    -n "$HOME_ACTIVITY" >/dev/null 2>&1
  wait_for_frames 1
  first_frame_ms=$(( ($(date +%s%N) - started) / 1000000 ))
  sleep 4
  shot 01-cold
  "${adb[@]}" shell dumpsys gfxinfo "$PKG" > "$out/gfxinfo.txt"
  printf 'label=%s\nfirst_frame_ms=%s\n' "$LABEL" "$first_frame_ms" | tee "$out/summary.txt"
  exit 0
fi

"${adb[@]}" shell am start -a android.intent.action.MAIN -c android.intent.category.HOME \
  -n "$HOME_ACTIVITY" >/dev/null 2>&1
wait_for_frames 1
# The library and its covers load after the splash; measuring before that only measures the splash.
sleep 15
key "$B"
sleep 2
shot 00-home

"${adb[@]}" shell dumpsys gfxinfo "$PKG" reset >/dev/null 2>&1

# The home strip scrolls along its axis, so travel right through the covers and back left. The left
# edge opens the drawer, so back out of it before the overlays below.
for _ in $(seq 14); do key "$RIGHT"; sleep 0.12; done
for _ in $(seq 14); do key "$LEFT"; sleep 0.12; done
key "$B"; sleep 0.8
shot 01-scrolled

# Overlays: the quick menu (L3), quick settings (R3) and the drawer (MENU), each opened and closed.
if [ "$MODE" != scroll ]; then
  key "$L3"; sleep 1.2; shot 02-quickmenu; key "$B"; sleep 0.8
  key "$R3"; sleep 1.2; shot 03-quicksettings; key "$B"; sleep 0.8
  key "$MENU"; sleep 1.2; shot 04-drawer; key "$B"; sleep 0.8
fi
shot 05-settled

"${adb[@]}" shell dumpsys gfxinfo "$PKG" > "$out/gfxinfo.txt"

# Summary the comparison reads. Percentiles and the jank count come straight from gfxinfo.
awk '
  /^Total frames rendered:/ {total=$4}
  /^Janky frames:/ {jank=$3; pct=$4}
  /^50th percentile:/ {p50=$3}
  /^90th percentile:/ {p90=$3}
  /^95th percentile:/ {p95=$3}
  /^99th percentile:/ {p99=$3}
  /^Number Missed Vsync:/ {vsync=$4}
  /^Number Slow UI thread:/ {ui=$5}
  /^Number Slow issue draw commands:/ {draw=$6}
  END {
    printf "label=%s\n", "'"$LABEL"'"
    printf "total_frames=%s\n", total
    printf "janky_frames=%s\n", jank
    printf "janky_pct=%s\n", pct
    printf "p50=%s\np90=%s\np95=%s\np99=%s\n", p50, p90, p95, p99
    printf "missed_vsync=%s\nslow_ui_thread=%s\nslow_draw=%s\n", vsync, ui, draw
  }
' "$out/gfxinfo.txt" | tee "$out/summary.txt"
