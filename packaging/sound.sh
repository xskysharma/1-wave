#!/bin/bash
# Builds a small FFmpeg from its own source: every kind of sound, the covers inside music files, and on computers the two kinds of video that music videos come in. LGPL 3.
# Usage: sound.sh <linux-x64|windows-x64|windows-arm64|macos-arm64|android-arm64|android-arm> <out file> [folder for the sources]
# Needs: a C compiler and nasm; for Windows MinGW (x64) or llvm-mingw (arm64) in the PATH; for macOS a Mac with Xcode's command line tools, and no nasm; for Android ANDROID_NDK_HOME.
set -euo pipefail
target="$1"; mkdir -p "$(dirname "$2")"; out="$(cd "$(dirname "$2")" && pwd)/$(basename "$2")"; src="${3:-$(mktemp -d)}"; mkdir -p "$src"; src="$(cd "$src" && pwd)"; cpus="$(nproc 2>/dev/null || sysctl -n hw.ncpu)"
ffmpeg=n9.0.3; tls=v3.6.8; zlib=v1.3.1
get() { [ -d "$src/$3" ] || git -c advice.detachedHead=false clone -q --depth 1 --branch "$2" ${4:-} "https://github.com/$1" "$src/$3"; }
get FFmpeg/FFmpeg $ffmpeg ffmpeg; f="$src/ffmpeg"; work="$src/$target"; pre="$work/pre"; mkdir -p "$work/ff" "$pre/include" "$pre/lib"
cc=cc; ar=ar; ranlib=ranlib; strip=strip; extra=(); cflags="-O2 -ffunction-sections -fdata-sections"; ld="-Wl,--gc-sections"
case "$target" in
  linux-x64) ;;
  windows-x64) p=x86_64-w64-mingw32; cc=$p-gcc; ar=$p-ar; ranlib=$p-ranlib; strip=$p-strip; extra=(--enable-cross-compile --cross-prefix=$p- --arch=x86_64 --target-os=mingw32 --enable-schannel); ld="$ld -static";;
  windows-arm64) p=aarch64-w64-mingw32; cc=$p-clang; ar=$p-ar; ranlib=$p-ranlib; strip=$p-strip; extra=(--enable-cross-compile --cross-prefix=$p- --cc=$cc --arch=aarch64 --target-os=mingw32 --enable-schannel); ld="$ld -static";;
  # Secure Transport is the Mac's own TLS: it knows the certificates that the Mac trusts.
  macos-arm64) export MACOSX_DEPLOYMENT_TARGET=13.0; cc=clang; cflags="-O2 -arch arm64 -mmacosx-version-min=13.0"; ld="-arch arm64 -mmacosx-version-min=13.0 -Wl,-dead_strip"; extra=(--cc=clang --arch=arm64 --target-os=darwin --enable-securetransport);;
  android-*) t="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"; ar=$t/llvm-ar; ranlib=$t/llvm-ranlib; strip=$t/llvm-strip
    if [ $target = android-arm64 ]; then cc=$t/aarch64-linux-android24-clang; a=(--arch=aarch64); else cc=$t/armv7a-linux-androideabi24-clang; a=(--arch=arm --cpu=armv7-a --enable-neon --enable-thumb); fi
    extra=(--enable-cross-compile --target-os=android --cc=$cc --ar=$ar --ranlib=$ranlib --strip=$strip --nm=$t/llvm-nm --sysroot="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/sysroot" "${a[@]}"); ld="$ld -Wl,-z,max-page-size=16384";;
esac
if [[ $target != android-* ]] && [ ! -f "$pre/lib/libz.a" ]; then get madler/zlib $zlib zlib; for c in adler32 crc32 deflate inffast inflate inftrees trees zutil compress uncompr infback; do $cc $cflags -c "$src/zlib/$c.c" -o "$work/$c.o"; done; $ar rcs "$pre/lib/libz.a" "$work"/*.o; $ranlib "$pre/lib/libz.a"; cp "$src/zlib/zlib.h" "$src/zlib/zconf.h" "$pre/include/"; fi
# Windows and macOS bring their own TLS; on Android the app itself fetches everything.
if [ $target = linux-x64 ]; then if [ ! -f "$pre/lib/libmbedtls.a" ]; then get Mbed-TLS/mbedtls $tls mbedtls "--recurse-submodules --shallow-submodules"; make -s -C "$src/mbedtls/library" -j$cpus CC=$cc CFLAGS="$cflags -fPIC" static; cp "$src/mbedtls/library/"*.a "$pre/lib/"; cp -r "$src/mbedtls/include/"* "$pre/include/"; fi; extra+=(--enable-mbedtls); fi
# Every sound decoder that FFmpeg has itself, and the pictures that covers are.
sound="$(awk '/\/\* audio codecs \*\//{on=1} /\/\* subtitles \*\//{on=0} /\/\* external libraries \*\//{on=0} on' "$f/libavcodec/allcodecs.c" | grep -oE 'ff_[a-z0-9_]+_decoder' | sed 's/^ff_//; s/_decoder$//' | paste -sd, -)"
# Computers show music videos through it; Android has decoders of its own.
film=(); if [[ $target != android-* ]]; then film=(--enable-decoder=vp9,h264 --enable-parser=vp9,h264 --enable-encoder=rawvideo --enable-muxer=rawvideo --enable-filter=fps); fi
cd "$work/ff"
[ -f config.h ] || "$f/configure" --prefix="$pre" --enable-version3 --disable-autodetect --disable-debug --disable-doc --disable-avdevice --disable-ffplay --disable-ffprobe --disable-shared --enable-static --enable-zlib \
  --disable-decoders --enable-decoder="$sound,mjpeg,png,bmp,gif,webp" --disable-encoders --enable-encoder=pcm_s16le,pcm_s24le,pcm_f32le,mjpeg --disable-hwaccels \
  --disable-parsers --enable-parser=aac,aac_latm,ac3,adx,amr,cook,dca,dolby_e,flac,ftr,g723_1,g729,gsm,mjpeg,mlp,mpegaudio,opus,png,sbc,sipr,tak,vorbis,xma,ahx \
  --disable-muxers --enable-muxer=pcm_s16le,pcm_s24le,pcm_f32le,wav,flac,mp3,opus,ogg,ipod,mov,mp4,matroska,matroska_audio,image2,ffmetadata,null \
  --disable-protocols --enable-protocol=file,pipe,fd,http,https,httpproxy,tcp,tls,crypto,data,hls --disable-filters --enable-filter=aresample,aformat,anull,atempo,asetrate,silenceremove,scale,format,null \
  --extra-cflags="$cflags -I$pre/include" --extra-ldflags="$ld -L$pre/lib" "${film[@]}" "${extra[@]}" > configure.txt || { tail -n 5 configure.txt; tail -n 20 ffbuild/config.log; exit 1; }
make -s -j$cpus $( [[ $target = windows* ]] && echo ffmpeg.exe || echo ffmpeg ) 2> make.txt || { grep -m20 -E "error|undefined" make.txt; exit 1; }
cp ffmpeg$( [[ $target = windows* ]] && echo .exe || true ) "$out"; $strip "$out"
# Stripping can break the signature without which a Mac runs nothing.
if [[ $target = macos* ]]; then codesign --force --sign - "$out"; fi; ls -l "$out"
