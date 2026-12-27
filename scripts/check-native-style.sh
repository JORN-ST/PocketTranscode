#!/usr/bin/env bash
set -euo pipefail
bin="$ANDROID_HOME/ndk/30.0.16248370/toolchains/llvm/prebuilt/linux-x86_64/bin"
"$bin/clang-format" --dry-run --Werror app/src/main/cpp/*.cpp app/src/main/cpp/*.hpp tests/*.cpp
db=$(find app/.cxx -path '*/x86_64/compile_commands.json' -print -quit)
test -n "$db"
mkdir -p native/quality
"$bin/clang-tidy" -p "$(dirname "$db")" app/src/main/cpp/engine.cpp 2>&1 | tee native/quality/clang-tidy.log
