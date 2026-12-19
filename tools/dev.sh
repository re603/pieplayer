#!/usr/bin/env bash
# Helpers for building PiePlayer and driving it on an emulator or phone (Git Bash).
#   source tools/dev.sh            (DEV=emulator-5554 by default; PKG is the debug build)
#   build [task] / install [variant] / launch / openfile <device path> [mime]
#   shot <name> (kept, in ../work-screenshots/v2) / peek [name] (small copy to look at)
#   tap / swipe / hold / dtap / key / back / ui [filter] / tapl <label> / logs
TOOLS="$(cygpath -m "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)")"
PHONE="$(dirname "$TOOLS")"
ADB="$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe"
DEV="${DEV:-emulator-5554}"
PKG="${PKG:-app.pieplayer.phone.dev}"
SHOTS="${SHOTS:-$(dirname "$PHONE")/work-screenshots/v2}"
export JAVA_HOME="${JAVA_HOME:-C:/Program Files/Android/Android Studio/jbr}"
export MSYS_NO_PATHCONV=1

a()     { "$ADB" -s "$DEV" "$@"; }
sh_()   { a shell "$@"; }
build() { (cd "$PHONE" && ./gradlew.bat "${1:-:app:assembleDebug}" --console=plain -q 2>&1 | grep -E "^e: |error:|FAILED|went wrong" | sed 's#file:///.*/app/pieplayer/phone/##' | head -40; echo "build done"); }
install() { local v="${1:-debug}" abi="${2:-x86_64}"; a install -r "$(ls "$PHONE"/app/build/outputs/apk/$v/*$abi*.apk | head -1)" 2>&1 | tail -1; }
launch() { sh_ am start -n "$PKG/app.pieplayer.phone.ui.MainActivity" >/dev/null; }
stopapp() { sh_ am force-stop "$PKG"; }
openfile() { local u; u=$(printf '%s' "$1" | sed 's/%/%25/g; s/ /%20/g; s/#/%23/g'); a shell "am start -a android.intent.action.VIEW -d 'file://$u' -t '${2:-video/*}' -n $PKG/app.pieplayer.phone.ui.MainActivity" >/dev/null; }
grant() { for p in READ_MEDIA_VIDEO READ_MEDIA_AUDIO POST_NOTIFICATIONS READ_EXTERNAL_STORAGE; do sh_ pm grant "$PKG" android.permission.$p 2>/dev/null; done; }
shot()  { mkdir -p "$SHOTS"; a exec-out screencap -p > "$SHOTS/$1.png"; echo "$SHOTS/$1.png"; }
peek()  { mkdir -p "$SHOTS/small"; local n="${1:-peek}"; a exec-out screencap -p > "$SHOTS/small/$n-full.png"; ffmpeg -v error -y -i "$SHOTS/small/$n-full.png" -vf "scale='if(gt(iw,ih),900,-2)':'if(gt(iw,ih),-2,900)'" "$SHOTS/small/$n.png"; rm -f "$SHOTS/small/$n-full.png"; echo "$SHOTS/small/$n.png"; }
tap()   { sh_ input tap "$1" "$2"; }
swipe() { sh_ input swipe "$1" "$2" "$3" "$4" "${5:-300}"; }
hold()  { sh_ input swipe "$1" "$2" "$1" "$2" "${3:-900}"; }
dtap()  { sh_ "input tap $1 $2 & sleep 0.08; input tap $1 $2; wait"; }
key()   { sh_ input keyevent "$1"; }
back()  { key 4; }
ui()    { sh_ "rm -f /data/local/tmp/pp-ui.xml; uiautomator dump /data/local/tmp/pp-ui.xml" >/dev/null 2>&1; a exec-out cat /data/local/tmp/pp-ui.xml | python -I "$TOOLS/ui.py" "$@"; }
tapl()  { local p; p=$(ui "$1" | head -1 | cut -d' ' -f1); if [ -n "$p" ]; then tap "${p%,*}" "${p#*,}"; echo "tapped $1 at $p"; else echo "NOT FOUND: $1"; return 1; fi; }
logs()  { a logcat -d -t 4000 | grep -E "PieEngine|PieService|AndroidRuntime|FATAL EXCEPTION" | tail -"${1:-30}" | cut -c1-240; }
sheet() { # sheet <out-name> <shot>... : tile kept shots into one small image to look at
  local out="$SHOTS/small/$1.png"; shift; local n=$# ins=() f="" i=0; mkdir -p "$SHOTS/small"
  for s in "$@"; do ins+=(-i "$SHOTS/$s.png"); f+="[$i]scale=-2:${CELL:-760}[v$i];"; i=$((i+1)); done
  for j in $(seq 0 $((n-1))); do f+="[v$j]"; done
  ffmpeg -v error -y "${ins[@]}" -filter_complex "${f}hstack=inputs=$n" "$out" && echo "$out"; }
cur()   { sh_ "dumpsys window displays | grep -o 'cur=[0-9x]*' | head -1" | tr -d '\r' | sed 's/cur=//'; }
front() { sh_ "dumpsys window | grep mCurrentFocus" | tr -d '\r' | grep -q "$PKG" && echo yes || echo NO; }
# In the full-screen player: make sure the controls are showing (tap a quiet spot if they are not).
controls() { ui Settings | grep -q . && return 0; local s; s=$(cur); tap $(( ${s%x*} / 2 )) $(( ${s#*x} * 28 / 100 )); sleep 0.6; ui Settings | grep -q . || echo "controls did not show"; }
# tap an item whose label is exactly this (tapl matches part of a label, which can hit the wrong thing)
tapx()  { local p; p=$(ui | awk -v want="$1" '{ l=$0; sub(/^[0-9,]+  \[[0-9x]+\]  /, "", l); sub(/  [CSL]*$/, "", l); if (l==want) { print $1; exit } }'); if [ -n "$p" ]; then tap "${p%,*}" "${p#*,}"; echo "tapped $1 at $p"; else echo "NOT FOUND: $1"; return 1; fi; }
# In the full-screen player: open the options sheet. The controls hide themselves after a few seconds,
# so this never relies on them still being there a moment later.
gear()  { local s w h; s=$(cur); w=${s%x*}; h=${s#*x}; if ui Settings | grep -q .; then tap $(( w / 2 )) $(( h * 28 / 100 )); sleep 0.5; fi; tap $(( w / 2 )) $(( h * 28 / 100 )); sleep 0.5; tap $(( w - 74 )) 74; sleep 0.6; ui "Playback speed" | grep -q . || echo "sheet did not open"; }
# ---- Two-finger gestures (see touch/Touch.java) ----
touchjar() { a push "$TOOLS/touch/pp-touch.jar" /data/local/tmp/pp-touch.jar >/dev/null && echo "touch tool on device"; }
two()   { sh_ "CLASSPATH=/data/local/tmp/pp-touch.jar app_process / Touch two $*"; }   # ax ay bx by  ax2 ay2 bx2 by2  moveMs holdMs
# pinch <out|in> cx cy [near far moveMs holdMs]: two fingers on a diagonal through (cx,cy), spreading or closing.
pinch() { local d=$1 cx=$2 cy=$3 n=${4:-60} f=${5:-320} m=${6:-500} h=${7:-300} s e; if [ "$d" = out ]; then s=$n; e=$f; else s=$f; e=$n; fi; two $((cx-s)) $((cy-s)) $((cx+s)) $((cy+s)) $((cx-e)) $((cy-e)) $((cx+e)) $((cy+e)) $m $h; }
