#!/bin/bash
set -eu
cd "$(dirname "$0")/.."
ndk=$ANDROID_HOME/ndk/30.0.16248370
bin=$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin
lib=$PWD/native/armeabi-v7a
"$ndk/shader-tools/linux-x86_64/glslc" -mfmt=num -O app/src/main/cpp/resize.comp -o native/shader.inc
"$bin/armv7a-linux-androideabi29-clang++" -Inative -DPT_TEST -std=c++20 -O2 -mfpu=neon -static-libstdc++ app/src/main/cpp/engine.cpp -I"$lib/include" -L"$lib/lib" -lavfilter -lavformat -lavcodec -lswscale -lswresample -lavutil -lmp3lame -lmediandk -landroid -llog -lz -ldl -lvulkan -o native/test-arm
