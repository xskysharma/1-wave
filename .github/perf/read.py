import sys, re
name, what, f = sys.argv[1:]
s = open(f).read(); rows = []
for block in s.split("---PROFILEDATA---")[1::2]:
    l = [x for x in block.strip().splitlines() if x.strip()]
    if not l: continue
    h = l[0].strip(",").split(",")
    for r in l[1:]:
        v = dict(zip(h, r.strip(",").split(",")))
        try: v = {k: int(x) for k, x in v.items()}
        except ValueError: continue
        if v.get("Flags", 0) & 1: continue
        start = v["HandleInputStart"]; rows.append(((v["SyncQueued"] - start) / 1e6, (v["FrameCompleted"] - v["SyncQueued"]) / 1e6, (v["FrameCompleted"] - v["IntendedVsync"]) / 1e6))
def q(i, p): x = sorted(r[i] for r in rows); return x[min(len(x) - 1, int(len(x) * p))] if x else 0
n = re.search(r"Total frames rendered: (\d+)", s); j = re.search(r"Janky frames: (\d+) \(([\d.]+)%", s)
pc = {p: (re.search(rf"{p}th percentile: (\d+)ms", s) or [0, "-"])[1] for p in (50, 90, 95, 99)}
print(f"PERF {name:8} {what:12} frames {n and n[1]:>5} late {j and j[2]:>6}% | ms 50/90/99: {pc[50]}/{pc[90]}/{pc[99]} | last {len(rows)}: work {q(0,.5):.0f}/{q(0,.9):.0f}/{q(0,1):.0f} drawing {q(1,.5):.0f}/{q(1,.9):.0f} over33 {sum(r[2] > 33 for r in rows)} over100 {sum(r[2] > 100 for r in rows)}")
