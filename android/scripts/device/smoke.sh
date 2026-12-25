#!/bin/bash
# smoke.sh: device regression gate for the app on a rooted WSA, driven on a hidden scrcpy virtual display (never point it at a phone).
# Checks, one line each ("PASS <name> <number>" or "FAIL <name> <got> <want>", then "TOTAL <n> s"; exit 0 only if all pass):
#   1 new_project    Ctrl+N; plate empty, one plate
#   2 import_stl     smoke/cube20.stl (debug: start extra orca.model; release: file provider); one object, 20 mm cube
#   3 arrange        plate_arrange
#   4 slice          layers +-1 and filament grams within 2 % of the expected file (recorded on the first run; delete it to re-record)
#   5 builder_hole   shape builder: box + cylinder set to Hole, grouped; design_to_plate (Allow tapped); object count +1
#   6 plate_undo     undo until the object count is back
#   7 gcode_out      re-slice plate 1; the G-code file in the app's cache/out folder is > 10 kB
#   8 session        Back until the app closes, force-stop, start: same object count
# Leaves the app closed on a new empty project.
# Needs: bash, adb, curl, python 3, scrcpy, a WSA with root (su) and the app installed (debug: assembleDebug + adb install -r -g).
# Run:  WSA_SER=<adb serial> bash android/scripts/device/smoke.sh      (Linux or Git Bash, from any folder)
# Env: WSA_SER (required)   adb serial of the WSA device
#      PKG          package to test (default: the debug app; the id without ".debug" tests the release build)
#      SMOKE_OUT    folder for screenshots, state and the expected file (default ~/.cache/orca-smoke)
#      SMOKE_EXPECTED  expected layers/grams (default $SMOKE_OUT/expected.json); they depend on the filament in slot 1
#      SMOKE_KEEP=1 skip the final stop, for debugging     FOCUS_ROOM=1 run with the focus_room setting on (default: off)
#      MCP_PORT (default 8775), SCRCPY (default: scrcpy on PATH), WSA_GEO (default 720x1280/160), PY (python)
D=$(cd "$(dirname "$0")" && pwd)
SER=${WSA_SER:-}
[ -n "$SER" ] || { echo "smoke.sh: set WSA_SER to the adb serial of the WSA device (see \"adb devices\")" >&2; exit 2; }
if [ -z "$PY" ]; then for c in python python3; do "$c" -c "" >/dev/null 2>&1 && { PY=$c; break; }; done; fi
[ -n "$PY" ] || { echo "smoke.sh: python 3 not found (set PY)" >&2; exit 2; }
for c in adb curl "${SCRCPY:-scrcpy}"; do command -v "$c" >/dev/null 2>&1 || { echo "smoke.sh: $c not found on PATH" >&2; exit 2; }; done
REL=io.github.baianced.orcastudio_android
PKG=${PKG:-$REL.debug}
case "$PKG" in *.debug) DEBUG=1;; *) DEBUG=0;; esac   # debug: run-as prefs + --es start extra; release: root prefs + the app's file provider
OUTDIR=${SMOKE_OUT:-$HOME/.cache/orca-smoke}
EXP=${SMOKE_EXPECTED:-$OUTDIR/expected.json}
SH_DIR=$OUTDIR/shots
export PKG PY WSA_SER=$SER SMOKE_OUT=$OUTDIR
START=$SECONDS
TF=$(mktemp)
OUT=$(mktemp)
LOGICAL=0
PASSED=0

A() { MSYS_NO_PATHCONV=1 adb -s $SER "$@"; }
SU() { A shell "su -c '$*'"; }
mcp() { env -u MSYS_NO_PATHCONV bash "$D/mcptest.sh" "@$TF" "$@" 2>&1 | tr -d '\r'; }   # token only via a private temp file
objs() { mcp 'app_state:{}' | sed -n 's/.*objects \([0-9]*\), copies.*/\1/p' | head -1; }
plates() { mcp 'app_state:{}' | sed -n 's/^Plates \([0-9]*\),.*/\1/p' | head -1; }
kcomb() { SU "input -d $LOGICAL keycombination $1 $2" >/dev/null 2>&1; }   # 113 = Ctrl left, 42 = N, 54 = Z
pass() { echo "PASS $1 $2"; PASSED=$((PASSED + 1)); }
fail() {  # fail <name> <got> <want>
  echo "FAIL $1 $2 $3"
  finish
  echo "TOTAL $((SECONDS - START)) s"
  echo "FAIL $1"
  exit 1
}
waitfor() {  # waitfor <seconds> <command...>: poll until the command succeeds
  local n=$(($1 * 2)); shift
  for _ in $(seq 1 $n); do "$@" && return 0; sleep 0.5; done
  return 1
}
objs_is() { [ "$(objs)" = "$1" ]; }
mcp_ready() { mcp 'app_state:{}' | grep -q "^Phase ready"; }
tap_label() {  # tap_label <label>: tap the node with this text / description on the virtual display
  local xy
  sh "$D/orca-vd.sh" ui "$SH_DIR/smoke-ui.xml" >/dev/null 2>&1 || return 1
  xy=$("$PY" -I "$D/smoke/tapnode.py" "$SH_DIR/smoke-ui.xml" "$1") || return 1
  sh "$D/orca-vd.sh" tap $xy >/dev/null 2>&1
}
close_editor() {
  if mcp 'app_state:{}' | grep -q "^Open: .*design editor"; then
    tap_label "Done"; sleep 1
    mcp 'app_state:{}' | grep -q "^Open: .*design editor" && tap_label "Discard" # (no prompt seen so far)
  fi
}
focus_pref() {  # focus_pref on|off|default: the focus room setting (focus_room; default is on since 2026-11) in the app's prefs; app stopped. default = key removed.
  local f v=
  case "$1" in on) v=true;; off) v=false;; esac
  if [ $DEBUG = 1 ]; then   # debug: run-as (lab-prefs recipe)
    f=shared_prefs/app_settings.xml
    A shell "run-as $PKG sed -i '/name=\"focus_room\"/d' $f" >/dev/null 2>&1
    [ -n "$v" ] && A shell "run-as $PKG sed -i '/<\\/map>/i\\    <boolean name=\"focus_room\" value=\"$v\" />' $f" >/dev/null 2>&1
  else                      # release: root sed through a pushed script (run-as fails on a release build)
    f=/data/data/$PKG/shared_prefs/app_settings.xml
    {
      printf '%s\n' "sed -i '/name=\"focus_room\"/d' $f"
      [ -n "$v" ] && printf '%s\n' "sed -i '/<\\/map>/i\\    <boolean name=\"focus_room\" value=\"$v\" />' $f"
    } > "$TF.fp"
    A push "$TF.fp" /data/local/tmp/fp.sh >/dev/null 2>&1
    A shell "su -c 'sh /data/local/tmp/fp.sh'" >/dev/null 2>&1
    rm -f "$TF.fp"
  fi
  return 0
}
start_vd() {  # force-stop both packages, hidden virtual display, app on it
  for p in $REL $PKG; do SU "am force-stop $p" >/dev/null 2>&1; done
  if [ -n "$FOCUS_ROOM" ]; then focus_pref on; else focus_pref off; fi   # the suite's steps assume the old entries unless FOCUS_ROOM=1
  while read -r s l r; do [ "$l" = tcp:${MCP_PORT:-8775} ] && [ "$s" != "$SER" ] && adb -s "$s" forward --remove tcp:${MCP_PORT:-8775} >/dev/null 2>&1; done < <(adb forward --list | tr -d '\r')
  local out; out=$(PKG=$PKG sh "$D/orca-vd.sh" start 2>&1 | tail -1)
  case "$out" in ready:*) ;; *) echo "FAIL start_vd $out"; return 1;; esac
  . "$OUTDIR/.vd-wsa.state"
  A forward tcp:${MCP_PORT:-8775} localabstract:orcastudio_mcp >/dev/null    # abstract socket only, never tcp:<port> on WSA
  read_token
  waitfor 60 mcp_ready
}
read_token() {
  A exec-out "su -c 'cat /data/data/$PKG/shared_prefs/secure_settings.xml /data/data/$PKG/shared_prefs/app_settings.xml'" \
    | "$PY" -I -c "import re,sys; m=re.search(r'name=\"ai_token\">([^<]*)<', sys.stdin.read()); open(sys.argv[1],'w').write(m.group(1) if m else '')" "$TF"
}
app_open() { SU "dumpsys activity activities" | grep -q "ActivityRecord.*$PKG/"; }
quit_asked() {  # is the "Quit?" dialog up?
  sh "$D/orca-vd.sh" ui "$SH_DIR/smoke-ui.xml" >/dev/null 2>&1 && grep -q 'text="Quit?"' "$SH_DIR/smoke-ui.xml"
}
back_close() {  # back_close [check]: Back until the app has left (editor closes first); its onStop writes the session file (an empty project removes it). With "check": fail if the file was not rewritten.
  # Both settings of "Press Back twice to quit": off = a "Quit?" dialog (answered Yes), on = two presses within 2 s (sent in one input call).
  local t0 t1; t0=$(SU "date +%s" | tr -d '\r')
  for _ in $(seq 1 6); do
    app_open || break
    if quit_asked; then
      tap_label "Yes"
    else
      SU "input -d $LOGICAL keyevent 4" >/dev/null 2>&1; sleep 1
      app_open || break
      quit_asked && continue
      SU "input -d $LOGICAL keyevent 4 4" >/dev/null 2>&1
    fi
    sleep 1.5
  done
  app_open && return 1
  t1=$(SU "stat -c %Y /data/data/$PKG/files/session/session.3mf" 2>/dev/null | tr -d '\r')
  [ -z "$1" ] || { [ -n "$t1" ] && [ "$t1" -ge "$t0" ]; }
}
new_empty() {  # Ctrl+N; answers the question about unsaved changes
  kcomb 113 42
  waitfor 4 objs_is 0 && return 0
  tap_label "Discard"
  waitfor 15 objs_is 0
}
finish() {  # leave the app with a new empty project, closed
  if [ -z "$SMOKE_KEEP" ] && [ -s "$TF" ]; then
    new_empty
    back_close || echo "note: app did not close"
    for p in $REL $PKG; do SU "am force-stop $p" >/dev/null 2>&1; done
    sh "$D/orca-vd.sh" stop >/dev/null 2>&1
  fi
  focus_pref default   # app stopped by now (also after a failed start): back to the app's default
  A forward --remove tcp:${MCP_PORT:-8775} >/dev/null 2>&1
  rm -f "$TF" "$OUT"
}

mkdir -p "$SH_DIR" "$(dirname "$EXP")"
adb connect $SER >/dev/null 2>&1
A get-state >/dev/null 2>&1 || { echo "FAIL connect WSA not connected"; exit 1; }
start_vd || { echo "FAIL start_vd no MCP reply"; echo "FAIL start_vd"; { for p in $REL $PKG; do SU "am force-stop $p" >/dev/null 2>&1; done; focus_pref default; }; rm -f "$TF" "$OUT"; exit 1; }
# fixture into the app's own files dir (the debug start extra reads a plain path), and a clean G-code out folder
A push "$(cygpath -w "$D/smoke/cube20.stl" 2>/dev/null || echo "$D/smoke/cube20.stl")" /data/local/tmp/smoke-cube20.stl >/dev/null 2>&1
SU "mkdir -p /data/data/$PKG/files/smoke; cp /data/local/tmp/smoke-cube20.stl /data/data/$PKG/files/smoke/cube20.stl; chown -R \$(stat -c %u /data/data/$PKG) /data/data/$PKG/files/smoke; chmod -R 770 /data/data/$PKG/files/smoke; restorecon -R /data/data/$PKG/files/smoke; rm -f /data/data/$PKG/cache/out/plate_*.gcode" >/dev/null 2>&1
if [ $DEBUG = 0 ]; then   # release: the import goes through the app's file provider, so the cube must sit in cache/out
  SU "mkdir -p /data/data/$PKG/cache/out; cp /data/local/tmp/smoke-cube20.stl /data/data/$PKG/cache/out/smoke-cube20.stl; chown \$(stat -c %u:%g /data/data/$PKG/cache) /data/data/$PKG/cache/out /data/data/$PKG/cache/out/smoke-cube20.stl; restorecon -R /data/data/$PKG/cache/out" >/dev/null 2>&1
fi

# 1. new project
close_editor
new_empty || new_empty || fail new_project "$(objs) objects" "0 objects"
[ "$(plates)" = 1 ] || fail new_project "$(plates) plates" "1 plate"
pass new_project 0

# 2. import the cube
if [ $DEBUG = 1 ]; then
  SU "am start --display $LOGICAL -n $PKG/app.orcaandroid.ui.MainActivity --es orca.model /data/data/$PKG/files/smoke/cube20.stl" >/dev/null 2>&1
else
  SU "am start --display $LOGICAL -n $PKG/app.orcaandroid.ui.MainActivity -a android.intent.action.VIEW -t model/stl -d content://$PKG.files/out/smoke-cube20.stl" >/dev/null 2>&1
fi
waitfor 30 objs_is 1 || fail import_stl "$(objs) objects" "1 object"
mcp 'plate_describe:{}' > "$OUT"
grep -q 'cube20.stl' "$OUT" && grep -q 'size 20 x 20 x 20 mm' "$OUT" || fail import_stl "$(grep -m1 'copy 1' "$OUT")" "cube20.stl 20 x 20 x 20 mm"
pass import_stl 1

# 3. arrange
mcp 'plate_arrange:{"plate":1}' > "$OUT"
grep -q '^Done: arranged plate 1' "$OUT" || fail arrange "$(sed -n 2p "$OUT")" "Done: arranged plate 1"
[ "$(objs)" = 1 ] || fail arrange "$(objs) objects" "1 object"
pass arrange 1

# 4. slice, compare with the first run (unsaved preset edits would change layers and grams, so they fail the step: not the same slice as the recorded one)
mcp 'app_state:{}' | grep '^Presets:' | grep -q 'unsaved' && fail slice "unsaved preset edits in the app" "none (restart the app on an empty project)"
TO=300 mcp 'slice:{"plate":1}' > "$OUT"
LAYERS=$(sed -n 's/.*, \([0-9]*\) layers,.*/\1/p' "$OUT" | head -1)
GRAMS=$(sed -n 's/^Plate 1: [^,]*, \([0-9.]*\) g (.*/\1/p' "$OUT" | head -1)
[ -n "$LAYERS" ] && [ -n "$GRAMS" ] || fail slice "$(sed -n 2p "$OUT" | cut -c1-80)" "layers and grams in the reply"
if [ -z "$("$PY" -I "$D/smoke/expect.py" "$EXP" get layers)" ]; then
  "$PY" -I "$D/smoke/expect.py" "$EXP" set layers "$LAYERS"; "$PY" -I "$D/smoke/expect.py" "$EXP" set grams "$GRAMS"
  echo "note: first run, recorded layers=$LAYERS grams=$GRAMS in $EXP"
fi
WL=$("$PY" -I "$D/smoke/expect.py" "$EXP" get layers); WG=$("$PY" -I "$D/smoke/expect.py" "$EXP" get grams)
[ $((LAYERS - WL)) -ge -1 ] && [ $((LAYERS - WL)) -le 1 ] || fail slice "$LAYERS layers" "$WL +-1 layers"
"$PY" -I -c "import sys; g, w = float(sys.argv[1]), float(sys.argv[2]); sys.exit(0 if abs(g - w) <= 0.02 * w else 1)" "$GRAMS" "$WG" || fail slice "$GRAMS g" "$WG g +-2 %"
pass slice "$LAYERS layers, $GRAMS g"

# 5. shape builder: box + cylinder set to Hole, grouped, then onto the plate (Allow tapped on the virtual display)
N0=$(objs)
mcp 'design_set:{"name":"smoke","design":{"shapes":[]}}' 'shape_add:{"kind":"box","name":"SmokeBox","size":[30,30,10],"pos":[0,0,0]}' \
    'shape_add:{"kind":"cylinder","name":"SmokeHole","size":[8,8,10],"pos":[0,0,0]}' 'shape_update:{"id":2,"hole":true}' \
    'shape_group:{"ids":[1,2]}' 'design_describe:{}' > "$OUT"
grep -q -E '^ERROR|RPC ERROR' "$OUT" && fail builder_hole "$(grep -m1 -E '^ERROR|RPC ERROR' "$OUT" | cut -c1-80)" "no error"
grep -q 'cylinder "SmokeHole" HOLE' "$OUT" || fail builder_hole "no HOLE cylinder in design" "SmokeHole HOLE"
( TO=100 mcp 'design_to_plate:{}' > "$OUT.plate" 2>&1 ) &
BG=$!
for _ in $(seq 1 40); do
  kill -0 $BG 2>/dev/null || break
  tap_label "Allow" && break
  sleep 1
done
wait $BG
grep -q '^Placed on plate' "$OUT.plate" || fail builder_hole "$(tail -1 "$OUT.plate" | cut -c1-80)" "Placed on plate"
rm -f "$OUT.plate"
waitfor 20 objs_is $((N0 + 1)) || fail builder_hole "$(objs) objects" "$((N0 + 1)) objects"
pass builder_hole $((N0 + 1))

# 6. plate undo, with the MCP tool: a Ctrl+Z sent while the design editor closes goes to the editor instead
editor_closed() { mcp 'app_state:{}' | grep '^Open: ' | grep -qv 'design editor'; }
editor_closed || { SU "input -d $LOGICAL keyevent 4" >/dev/null 2>&1; waitfor 20 editor_closed || fail plate_undo "design editor still open" "closed"; }
for i in 1 2 3 4 5 6 7 8; do
  [ "$(objs)" = "$N0" ] && break
  mcp 'undo:{}' > "$OUT"
  grep -q '^Undo: changed' "$OUT" || fail plate_undo "$(sed -n 2p "$OUT" | cut -c1-80)" "Undo: changed"
done
[ "$(objs)" = "$N0" ] || fail plate_undo "$(objs) objects" "$N0 objects"
pass plate_undo "$N0"

# 7. G-code in the app's out folder
mcp 'slice:{"plate":1}' > "$OUT"
grep -q -E '^ERROR|RPC ERROR' "$OUT" && fail gcode_out "$(grep -m1 -E '^ERROR|RPC ERROR' "$OUT" | cut -c1-80)" "slice ok"
SZ=$(SU "stat -c %s /data/data/$PKG/cache/out/plate_1.gcode" 2>/dev/null | tr -d '\r')
[ -n "$SZ" ] && [ "$SZ" -gt 10240 ] || fail gcode_out "${SZ:-missing} bytes" "> 10240 bytes"
pass gcode_out "$SZ"

# 8. session restore after a force-stop
N1=$(objs)
back_close check || fail session "app did not close / save" "session file rewritten"
start_vd || fail session "app did not come back" "MCP reply"
waitfor 30 objs_is "$N1" || fail session "$(objs) objects" "$N1 objects"
pass session "$N1"

finish
T=$((SECONDS - START))
echo "TOTAL $T s"
[ $T -lt 240 ] || { echo "FAIL time over 240 s"; exit 1; }
exit 0
