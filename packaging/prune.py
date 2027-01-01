#!/usr/bin/env python3
"""Collects the app's jars in one folder and leaves out what no computer here needs. They are stored as they are: the package around them is pressed once, and far smaller.
For a Mac the native libraries leave their jars and go to out-folder/native: Apple wants every one of them signed, and none unpacked while the app runs.
Usage: prune.py classpath.txt out-folder linux-x64|windows-x64|windows-arm64|macos-arm64"""
import os, re, sys, zipfile
paths, out, system = open(sys.argv[1]).read().split(os.pathsep), sys.argv[2], sys.argv[3]
os.makedirs(out); mac = system.startswith("macos"); native = os.path.join(out, "native")
if mac: os.makedirs(native)
def apart(name, data):
    """Puts a Mac's library into the folder of its own; false when it is something else."""
    if not mac or not name.endswith((".dylib", ".jnilib")): return False
    to = os.path.join(native, os.path.basename(name))
    if os.path.exists(to): sys.exit(f"two libraries are called {os.path.basename(name)}")
    with open(to, "wb") as f: f.write(data)
    return True
def app(z):
    seen = set()
    for p in paths:
        if os.path.isdir(p):
            for d, _, fs in os.walk(p):
                for f in fs:
                    full = os.path.join(d, f); name = os.path.relpath(full, p).replace(os.sep, "/")
                    if name not in seen:
                        seen.add(name)
                        if not mac or not apart(name, open(full, "rb").read()): z.write(full, name)
with zipfile.ZipFile(os.path.join(out, "1-wave.jar"), "w", zipfile.ZIP_STORED) as z: app(z)
for at, p in enumerate(paths):
    if not p.endswith(".jar") or not os.path.exists(p): continue
    name = os.path.basename(p)
    # The older set of controls, which only a wrapper nobody calls refers to.
    if re.match(r"material-(icons-core-)?desktop-", name): continue
    def keep(n):
        if name.startswith("skiko-awt-runtime"): return not re.search(r"(linux|windows|macos)-(x64|arm64)", n) or system in n or (system.startswith("windows") and "icudtl" in n)
        if name.startswith("jna-") and "platform" not in name:
            m = re.match(r"com/sun/jna/([a-z0-9]+-[a-z0-9_-]+)/", n); return not m or m.group(1) == {"linux-x64": "linux-x86-64", "windows-x64": "win32-x86-64", "windows-arm64": "win32-aarch64", "macos-arm64": "darwin-aarch64"}[system]
        return True
    with zipfile.ZipFile(p) as a, zipfile.ZipFile(os.path.join(out, f"{at:02d}-{name}"), "w", zipfile.ZIP_STORED) as b:
        for i in a.infolist():
            if i.is_dir() or not keep(i.filename): continue
            data = a.read(i.filename)
            if apart(i.filename, data): continue
            # Program code of a Mac that hides under another name would make Apple turn the whole app away.
            if mac and data[:4] == b"\xcf\xfa\xed\xfe": sys.exit(f"{i.filename} in {name} is a program that nobody signs")
            b.writestr(i.filename, data)
if mac:
    missing = {"libjnidispatch.jnilib", "libskiko-macos-arm64.dylib"} - set(os.listdir(native))
    if missing: sys.exit("missing: " + ", ".join(sorted(missing)))
print(sum(os.path.getsize(os.path.join(out, f)) for f in os.listdir(out) if f.endswith('.jar')) >> 20, "MB of jars")
