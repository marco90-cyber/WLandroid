"""Start di 45 tile per misurare la fluidità."""
import json
A = ["act:torch", "act:wifi", "act:bt", "act:sys", "act:notif", "sys:apps"]
t = []
for r in range(10):
    for c in range(4):
        t.append(dict(k=f"{A[(r * 4 + c) % 6]}#{r}{c}", w=1, h=1, x=c, y=r + 1))
t += [dict(k="live:clock", w=4, h=1, x=0, y=0), dict(k="sys:add", w=1, h=1, x=0, y=11)]
print("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n<string name=\"tiles\">" + json.dumps(t).replace('"', "&quot;") + "</string>\n</map>")
