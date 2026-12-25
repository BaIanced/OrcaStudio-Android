"""expect.py <expected.json> get <key> | set <key> <value>: tiny reader / writer for the expected file (get prints nothing when unset)."""
import json
import os
import sys

path, cmd, key = sys.argv[1], sys.argv[2], sys.argv[3]
data = {}
if os.path.isfile(path):
    with open(path, encoding="utf-8") as f:
        data = json.load(f)
if cmd == "get":
    if key in data:
        print(data[key])
else:
    data[key] = float(sys.argv[4]) if "." in sys.argv[4] else int(sys.argv[4])
    with open(path, "w", encoding="utf-8") as f:
        json.dump(data, f, indent=2)
        f.write("\n")
