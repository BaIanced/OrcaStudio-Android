#!/bin/bash
# A throwaway OctoPrint with its bundled Virtual Printer for OctoPrintLiveTest.
# usage: octoprint.sh [folder] [port]    (needs uv; bash. Ctrl+C stops the server.)
# Writes <folder>/env.sh with the URL and the two API keys; source it, then run
#   ./gradlew :app:testDebugUnitTest --tests app.orcaandroid.net.OctoPrintLiveTest --rerun
set -e
dir=$(mkdir -p "${1:-$HOME/octoprint-test}" && cd "${1:-$HOME/octoprint-test}" && (pwd -W 2>/dev/null || pwd))
port=${2:-5055}
[ -d "$dir/venv" ] || { uv venv --python 3.11 "$dir/venv"; uv pip install --python "$dir/venv" OctoPrint; }
bin="$dir/venv/Scripts"; [ -d "$bin" ] || bin="$dir/venv/bin"
octo() { "$bin/octoprint" --basedir "$dir/base" "$@"; }
rand() { od -An -N16 -tx1 /dev/urandom | tr -d ' \n'; }
if [ ! -f "$dir/env.sh" ]; then
  mkdir -p "$dir/base"
  cat > "$dir/base/config.yaml" <<YAML
server:
  host: 127.0.0.1
  port: $port
  firstRun: false
  onlineCheck: {enabled: false}
  pluginBlacklist: {enabled: false}
plugins:
  tracking: {enabled: false}
  virtual_printer: {enabled: true}
printerConnection:
  autoconnect: true
  preferred: {connector: serial, parameters: {port: VIRTUAL, baudrate: 115200}}
YAML
  key=$(rand); ro=$(rand)
  octo user add orcatest --password "$(rand)" --admin >/dev/null
  octo user add orcaro --password "$(rand)" -g readonly -p FILES_UPLOAD >/dev/null
  # There is no command for a user's API key: fill it into users.yaml.
  "$bin/python" - "$dir/base/users.yaml" "$key" "$ro" <<'PY'
import sys, yaml
path, key, ro = sys.argv[1:]
users = yaml.safe_load(open(path, encoding="utf-8"))
users["orcatest"]["apikey"], users["orcaro"]["apikey"] = key, ro
yaml.safe_dump(users, open(path, "w", encoding="utf-8"))
PY
  printf 'export OCTOPRINT_TEST_URL=http://127.0.0.1:%s\nexport OCTOPRINT_TEST_KEY=%s\nexport OCTOPRINT_TEST_RO_KEY=%s\n' "$port" "$key" "$ro" > "$dir/env.sh"
fi
echo "keys in $dir/env.sh"
exec "$bin/octoprint" --basedir "$dir/base" serve
