#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$(dirname "$0")" && pwd)
src=$(cd "${1:?Pass a clean FFmpeg source directory}" && pwd)
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
cd "$tmp"
opts=(--disable-shared --enable-static --disable-doc --disable-ffplay
      --disable-debug --disable-autodetect --enable-gpl --enable-libx264 --enable-libx265)
if [[ $(uname -o) == Android ]]; then
    opts+=(--target-os=android --cc=clang --enable-mediacodec --enable-jni)
fi
"$src/configure" "${opts[@]}" "${@:2}"
make -j"${JOBS:-2}" ffmpeg ffprobe
for name in ffmpeg ffprobe; do
    readelf -d "$name" > "$name.deps"
    if grep -E 'NEEDED.*lib(avcodec|avdevice|avformat|avfilter|avutil|swresample|swscale|postproc)\.' "$name.deps"; then
        echo "Unexpected shared FFmpeg dependency" >&2
        exit 1
    fi
    "./$name" -version
done
mkdir -p "$root/bin"
install -m 755 ffmpeg ffprobe "$root/bin/"
