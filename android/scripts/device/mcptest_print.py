"""Prints an MCP tools/call reply from stdin: text items as text, image items saved to a file.
Usage: mcptest_print.py <max text chars> <image path>"""
import base64
import json
import sys

limit, image_path = int(sys.argv[1]), sys.argv[2]
r = json.load(sys.stdin)
if "error" in r:
    print("RPC ERROR:", r["error"].get("message"))
    sys.exit()
r = r["result"]
prefix = "ERROR: " if r.get("isError") else ""
for item in r.get("content", []):
    if item.get("type") == "image":
        data = base64.b64decode(item["data"])
        with open(image_path, "wb") as f:
            f.write(data)
        print(f"{prefix}[{item.get('mimeType')} {len(data)} bytes, PNG header ok: {data[:8] == bytes.fromhex('89504e470d0a1a0a')}] -> {image_path}")
    else:
        print(prefix + item.get("text", "")[:limit])
