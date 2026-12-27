#!/usr/bin/env bash
# Runs against the x86_64 emulator installed by Android CI.
set -euo pipefail
lib=$PWD/native/x86_64
ndk=$ANDROID_HOME/ndk/30.0.16248370
bin=$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin
mkdir -p native/emulator theme-results
"$ndk/shader-tools/linux-x86_64/glslc" -mfmt=num -O app/src/main/cpp/resize.comp -o native/emulator/shader.inc
"$bin/x86_64-linux-android29-clang++" -Inative/emulator -DPT_TEST -std=c++20 -O2 -static-libstdc++ app/src/main/cpp/engine.cpp -I"$lib/include" -L"$lib/lib" -lavfilter -lavformat -lavcodec -lswscale -lswresample -lavutil -lmp3lame -lmediandk -landroid -llog -lz -ldl -lvulkan -o native/emulator/pocket-test
ffmpeg -v error -f lavfi -i testsrc2=s=320x240:r=12 -f lavfi -i sine=sample_rate=44100 -t 1 -c:v mpeg4 -c:a aac -y native/emulator/source.mp4
adb push native/emulator/pocket-test native/emulator/source.mp4 /data/local/tmp/
adb shell chmod 755 /data/local/tmp/pocket-test
for a in {0..4}; do
  f=2
  adb shell "rm -f /data/local/tmp/pt-$a.mkv"
  adb shell "/data/local/tmp/pocket-test /data/local/tmp/source.mp4 /data/local/tmp/pt-$a.mkv 0 160 1 $f 0 $a" |tee "theme-results/native-$a.log"
  adb pull "/data/local/tmp/pt-$a.mkv" "native/emulator/pt-$a.mkv"
  ffmpeg -v error -i "native/emulator/pt-$a.mkv" -f null -
  test "$(ffprobe -v error -select_streams v -show_entries stream=codec_name -of csv=p=0 "native/emulator/pt-$a.mkv")" = mpeg4
  codecs=(aac mp3 flac pcm_s16le '')
  test "$(ffprobe -v error -select_streams a -show_entries stream=codec_name -of csv=p=0 "native/emulator/pt-$a.mkv")" = "${codecs[$a]}"
done
