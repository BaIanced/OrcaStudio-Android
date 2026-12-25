"""tapnode.py <ui.xml> <label>: prints "x y", the centre of the first node whose text or content-desc equals label; exit 1 if none."""
import re
import sys
import xml.etree.ElementTree as ET

xml, label = sys.argv[1], sys.argv[2]
with open(xml, encoding="utf-8", errors="replace") as f:
    data = f.read()
root = ET.fromstring(data[data.index("<"):])
for n in root.iter("node"):
    if label in (n.get("text"), n.get("content-desc")):
        l, t, r, b = (int(v) for v in re.findall(r"\d+", n.get("bounds")))
        print((l + r) // 2, (t + b) // 2)
        sys.exit(0)
sys.exit(1)
