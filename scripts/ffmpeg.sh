#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
root=$PWD/native
mkdir -p "$root"
cd "$root"
ndk=${ANDROID_NDK_HOME:-$ANDROID_HOME/ndk/30.0.16248370}
tools=$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin
export PATH="$tools:$PATH"
archive=ffmpeg-8.1.4.tar.xz
if [ ! -f "$archive" ]; then
  curl -fLSs --retry 3 "https://ffmpeg.org/releases/$archive" -o "$archive"
fi
echo "8155bdaf6640bfcec206d543a152832d1737a225eb64edf7d9e4f912f0f04bac  $archive" | sha256sum -c
test -f ffmpeg-8.1.4/configure || tar xf "$archive"
for abi in ${ABIS:-armeabi-v7a arm64-v8a x86_64}; do
  tune=()
  if [[ "$abi" == armeabi-v7a && "${MOTO_E15:-0}" == 1 ]]; then
    tune=(--enable-neon --extra-cflags="-O3 -march=armv7-a -mtune=cortex-a75 -mfpu=neon-vfpv4 -mfloat-abi=softfp")
  fi
  case $abi in
    armeabi-v7a) triple=armv7a-linux-androideabi; arch=arm ;;
    arm64-v8a) triple=aarch64-linux-android; arch=aarch64 ;;
    x86_64) triple=x86_64-linux-android; arch=x86_64 ;;
    *) exit 1 ;;
  esac
  mkdir -p "$root/build-$abi"
  cd "$root/build-$abi"
  "$root/ffmpeg-8.1.4/configure" --prefix="$root/$abi" --target-os=android --arch="$arch" \
    "${tune[@]}" --enable-cross-compile --cc="$triple"29-clang --cxx="$triple"29-clang++ \
    --ar=llvm-ar --nm=llvm-nm --ranlib=llvm-ranlib --strip=llvm-strip \
    --disable-programs --disable-debug --disable-doc --disable-network --disable-autodetect \
    --disable-everything --disable-avdevice --disable-shared --enable-static --enable-pic \
    --enable-bsf=h264_metadata,hevc_metadata --enable-jni --enable-mediacodec --enable-protocol=file,pipe,fd \
    --enable-demuxer=mov,matroska,avi,mpegts,flv,aac,mp3 --enable-muxer=mp4,mov,matroska \
    --enable-parser=h264,hevc,mpeg4video,aac,mpegaudio,vp9,av1,opus \
    --enable-decoder=h264,hevc,mpeg4,vp8,vp9,aac,mp3,opus,vorbis,pcm_s16le,flac,h264_mediacodec,hevc_mediacodec \
    --enable-encoder=h264_mediacodec,hevc_mediacodec,mpeg4,aac \
    --enable-filter=scale,format,aresample,aformat,transpose,hflip,vflip,setsar
  grep -q '^#define CONFIG_H264_MEDIACODEC_ENCODER 1' config_components.h
  if [[ "$abi" == armeabi-v7a ]]; then grep -q "^#define HAVE_NEON 1" config.h; fi
  make -j"${JOBS:-3}" install
done
