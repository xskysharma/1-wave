#!/usr/bin/env bash
# Verify the exact Maven Central AAR used by the pinned embedded reader.
set -euo pipefail
home="${GRADLE_USER_HOME:-$HOME/.gradle}"
cache="$home/caches/modules-2/files-2.1/io.github.junkfood02.youtubedl-android/library/0.18.1"
expected=579b5fb480892b1abc2b218c2089699d52759cc8d7ba256bf876453f0365faef
shopt -s nullglob
files=("$cache"/*/library-0.18.1.aar)
if [ "${#files[@]}" -eq 0 ]; then echo "Pinned reader AAR not found in Gradle cache" >&2; exit 1; fi
for file in "${files[@]}"; do
    printf '%s  %s\n' "$expected" "$file" | sha256sum --check --strict
 done
