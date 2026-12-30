#!/bin/bash
# Usage: deb.sh <app folder> <out folder>
set -euo pipefail
top="$(cd "$(dirname "$0")/.." && pwd)"; version="$(sed -n 's/\r$//;s/^app\.version=//p' "$top/gradle.properties")"; root="$(mktemp -d)"
mkdir -p "$root/opt" "$root/usr/bin" "$root/DEBIAN"; cp -a "$1" "$root/opt/1-wave"; ln -s /opt/1-wave/bin/1-wave "$root/usr/bin/1-wave"
install -Dm644 "$top/packaging/1-wave.desktop" "$root/usr/share/applications/1-wave.desktop"
for n in 16 24 32 48 64 128 256 512; do install -Dm644 "$top/desktop/icons/$n.png" "$root/usr/share/icons/hicolor/${n}x$n/apps/1-wave.png"; done
install -Dm644 "$top/licences/LICENCES.txt" "$root/usr/share/doc/1-wave/copyright"
cat > "$root/DEBIAN/control" <<C
Package: 1-wave
Version: $version
Architecture: amd64
Maintainer: 1-wave <noreply@github.com>
Installed-Size: $(du -sk "$root" | cut -f1)
Depends: libc6 (>= 2.31), libasound2 | libasound2t64, libfreetype6, libfontconfig1, libx11-6, libxext6, libxi6, libxrender1, libxtst6, libgl1, ca-certificates
Recommends: pkexec | policykit-1, xdg-utils, xdg-user-dirs, libasound2-plugins
Replaces: bbm-play
Conflicts: bbm-play
Section: sound
Priority: optional
Homepage: https://github.com/xskysharma/1-wave
Description: Music from YouTube, radio and your own files
 1-wave needs no account and shows no ads. It has synchronised lyrics, an
 equaliser with measured headphone corrections, lossless concerts and radio.
C
find "$root" -type d -exec chmod 755 {} +; mkdir -p "$2"
dpkg-deb --root-owner-group -Zxz --build "$root" "$2/1-wave-$version-Linux-x86_64.deb"; rm -rf "$root"
