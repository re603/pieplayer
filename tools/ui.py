"""Reads a uiautomator screen dump on stdin and prints each labelled item with its centre point.

Usage: ... | python ui.py [filter-word]
Output line:  x,y  [w x h]  label   (flags)
"""
import re
import sys
import xml.etree.ElementTree as ET

data = sys.stdin.buffer.read().decode("utf-8", "replace")
want = sys.argv[1].lower() if len(sys.argv) > 1 else None
try:
    root = ET.fromstring(data)
except ET.ParseError:
    print("no screen dump (the app may be animating or playing video)")
    sys.exit(1)

for node in root.iter("node"):
    label = node.get("text") or node.get("content-desc") or ""
    if not label:
        continue
    if want and want not in label.lower():
        continue
    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get("bounds", ""))
    if not m:
        continue
    x1, y1, x2, y2 = map(int, m.groups())
    flags = "".join(
        f for f, k in (("C", "clickable"), ("S", "selected"), ("L", "long-clickable")) if node.get(k) == "true"
    )
    label = label.replace("\n", " ")[:70]
    out = f"{(x1 + x2) // 2},{(y1 + y2) // 2}  [{x2 - x1}x{y2 - y1}]  {label}  {flags}\n"
    sys.stdout.buffer.write(out.encode("utf-8"))
