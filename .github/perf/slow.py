"""When the last picture that took over half a second was done, in ms after the start."""
import sys
began = float(sys.argv[1]) * 1000; last = 0
for block in open(sys.argv[2]).read().split("---PROFILEDATA---")[1::2]:
    l = [x for x in block.strip().splitlines() if x.strip()]
    for r in l[1:] if l else []:
        v = dict(zip(l[0].strip(",").split(","), r.strip(",").split(",")))
        try: a, b = int(v["IntendedVsync"]) / 1e6, int(v["FrameCompleted"]) / 1e6
        except (KeyError, ValueError): continue
        if b - a > 500 and b < began + 60000: last = max(last, b - began)
print(round(last))
