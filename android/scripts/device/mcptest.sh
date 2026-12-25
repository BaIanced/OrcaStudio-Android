#!/bin/bash
# Usage: mcptest.sh <token|@file> <tool:{json}>...   calls MCP tools of the running app and prints the replies.
# Needs first: adb forward tcp:$MCP_PORT localabstract:orcastudio_mcp. The token is the app's ai_token; pass it as @file and never print it.
# Env: MCP_PORT (default 8775), TO (seconds per call, default 20), MAX (printed characters, default 700), SNAP (image reply file), PY (python).
T="$1"; shift
case $T in @*) T=$(tr -d ' \r\n' < "${T#@}") ;; esac
here=$(cd "$(dirname "$0")" && pwd)
U=http://127.0.0.1:${MCP_PORT:-8775}/mcp
N=100
call() {  # call <tool> <json args>
  N=$((N+1))
  echo "== $1 $2" | cut -c1-160
  curl -s -m ${TO:-20} -H "Content-Type: application/json" -H "Accept: application/json, text/event-stream" \
    -H "Authorization: Bearer $T" \
    -d "{\"jsonrpc\":\"2.0\",\"id\":$N,\"method\":\"tools/call\",\"params\":{\"name\":\"$1\",\"arguments\":$2}}" $U \
    | ${PY:-python} "$here/mcptest_print.py" ${MAX:-700} "${SNAP:-snapshot.png}"
}
for step in "$@"; do case $step in
  *:*) call "${step%%:*}" "${step#*:}" ;;
  *) echo "unknown step: $step" >&2; exit 2 ;;
esac; done
