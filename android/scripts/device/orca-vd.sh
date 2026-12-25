#!/bin/sh
# orca-vd.sh <cmd>: drive the app on a hidden scrcpy virtual display of a rooted WSA. Used by smoke.sh.
#   start             start scrcpy --new-display, launch the app, retry until resumed; saves the display id in the state file
#   stop              stop that scrcpy, drop the state
#   tap X Y | ui [out.xml]   (ui prints the xml path on the host)
# Env: WSA_SER (required), PKG, WSA_GEO (default 720x1280/160), SCRCPY (default: scrcpy on PATH), SMOKE_OUT (state folder), SHOW=1 (show the scrcpy window).
export MSYS_NO_PATHCONV=1
SER=${WSA_SER:?set WSA_SER to the adb serial of the WSA device (see "adb devices")}
PKG=${PKG:-io.github.baianced.orcastudio_android}
GEOM=${WSA_GEO:-720x1280/160}
OUTDIR=${SMOKE_OUT:-$HOME/.cache/orca-smoke}
ST=$OUTDIR/.vd-wsa.state
CAP=${TEMP:-/tmp}/orca-smoke-cap   # scrcpy log and recording; also marks our own scrcpy processes
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) WIN=1;; *) WIN=;; esac
# Kill only our own scrcpy for this device: other mirror windows stay open.
killvd() {
  if [ -n "$WIN" ]; then
    powershell -NoProfile -Command "Get-CimInstance Win32_Process -Filter \"name='scrcpy.exe'\" | Where-Object { \$_.CommandLine -like '*orca-smoke-cap*' -and \$_.CommandLine -like '*-s $SER *' } | ForEach-Object { Stop-Process -Id \$_.ProcessId -Force }" >/dev/null 2>&1
  else
    pkill -f -- "-s $SER --new-display=.*orca-smoke-cap" >/dev/null 2>&1
  fi
  return 0
}
A() { adb -s $SER "$@"; }
SH() { A shell "su -c '$*'"; }
[ "$1" != start ] && [ -f "$ST" ] && . "$ST"        # LOGICAL
LOGICAL=${LOGICAL:-0}

resumed() {  # is the app the resumed activity on our display?
  SH "dumpsys activity activities" | tr -d '\r' | awk -v d="$LOGICAL" -v p="$PKG" '
    /^ *Display #/ { cur = $0; sub(/^ *Display #/, "", cur); sub(/[^0-9].*/, "", cur) }
    /ResumedActivity.*ActivityRecord/ && cur == d && index($0, p) { ok = 1 }
    END { exit !ok }'
}

cmd=$1; shift
case "$cmd" in
start)
  SCRCPY=${SCRCPY:-$(command -v scrcpy)}
  [ -n "$SCRCPY" ] || { echo "scrcpy not found: put it on PATH or set SCRCPY"; exit 1; }
  mkdir -p "$CAP" "$OUTDIR"; LOG=$CAP/vd-wsa.log
  killvd; rm -f "$ST"
  NOWIN=--no-window; [ -n "$SHOW" ] && NOWIN=
  rm -f "$LOG" "$LOG.err"
  if [ -n "$WIN" ]; then
    # Started hidden through PowerShell: run from bash, the console program opens a small console window that takes the focus.
    [ -f "$SCRCPY.exe" ] && SCRCPY=$SCRCPY.exe
    powershell -NoProfile -Command "Start-Process -WindowStyle Hidden -FilePath '$(cygpath -w "$SCRCPY")' \
      -ArgumentList '-s $SER --new-display=$GEOM $NOWIN --display-ime-policy=local --no-vd-system-decorations --no-audio --record=$(cygpath -w "$CAP/vd-wsa.mkv")' \
      -RedirectStandardOutput '$(cygpath -w "$LOG")' -RedirectStandardError '$(cygpath -w "$LOG.err")'" </dev/null >/dev/null 2>&1  # no inherited pipe: callers' | tail would wait for scrcpy
  else
    nohup "$SCRCPY" -s $SER --new-display=$GEOM $NOWIN --display-ime-policy=local --no-vd-system-decorations --no-audio \
      --record="$CAP/vd-wsa.mkv" </dev/null >"$LOG" 2>"$LOG.err" &
  fi
  for i in $(seq 1 40); do
    LOGICAL=$(cat "$LOG" "$LOG.err" 2>/dev/null | grep -oE 'New display:.*\(id=[0-9]+\)' | grep -oE '[0-9]+\)$' | tr -d ')')
    [ -n "$LOGICAL" ] && break; sleep 0.25
  done
  [ -z "$LOGICAL" ] && { echo "no virtual display; see $LOG"; tail -5 "$LOG"; exit 1; }
  printf 'LOGICAL=%s\n' "$LOGICAL" > "$ST"
  for try in 1 2 3 4 5; do
    SH "am start --display $LOGICAL -n $PKG/app.orcaandroid.ui.MainActivity" >/dev/null
    for i in 1 2 3 4 5 6 7 8; do sleep 0.5; resumed && {
      # WSA opens the app as a small freeform window on the virtual display: fill the display
      T=$(SH "am stack list" | tr -d '\r' | grep "taskId=.*$PKG/" | head -1 | sed -E 's/.*taskId=([0-9]+).*/\1/')
      WH=${GEOM%%/*}; [ -n "$T" ] && SH "am task resize $T 0 0 ${WH%x*} ${WH#*x}" >/dev/null
      echo "ready: display=$LOGICAL (try $try)"; exit 0; }; done
    SH "am force-stop $PKG" >/dev/null; sleep 0.5
  done
  echo "app not resumed on display $LOGICAL after 5 tries"; exit 1 ;;
stop)
  killvd
  rm -f "$ST"; echo stopped ;;
tap) SH "input touchscreen -d $LOGICAL tap $1 $2" ;;
ui)
  OUT=${1:-$OUTDIR/vd-ui.xml}; mkdir -p "$(dirname "$OUT")"
  SH "uiautomator dump --display $LOGICAL /sdcard/ui.xml" >/dev/null && A exec-out cat /sdcard/ui.xml > "$OUT" || exit 1
  if [ "$LOGICAL" != 0 ]; then  # uiautomator may ignore --display and dump the main screen: keep it only if it is the display's app
    TOP=$(SH "dumpsys activity activities" | tr -d '\r' | awk -v d="$LOGICAL" '
      /^ *Display #/ { cur = $0; sub(/^ *Display #/, "", cur); sub(/[^0-9].*/, "", cur) }
      /topResumedActivity=ActivityRecord/ && cur == d { match($0, / u0 [^\/ ]+\//); print substr($0, RSTART + 4, RLENGTH - 5); exit }')
    if [ -z "$TOP" ] || ! grep -q "package=\"$TOP\"" "$OUT"; then
      rm -f "$OUT"; echo "ui dump is not display $LOGICAL (top there: ${TOP:-none}); main screen left unread" >&2; exit 1
    fi
  fi
  echo "$OUT" ;;
*) echo "usage: orca-vd.sh start|stop|tap X Y|ui [out.xml]" >&2; exit 2 ;;
esac
