#!/usr/bin/env bash
# Execute only on an isolated Android emulator.
set -euo pipefail
mkdir -p theme-results
trap 'adb logcat -d -b crash > theme-results/crash.log || true' EXIT
adb shell wm size 720x1600
adb shell wm density 320
adb shell input keyevent 82
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell cmd uimode night no
adb shell am start -W -n dev.jorn.pocket/.MainActivity
capture() {
  local name=$1 color=$2
  for attempt in {1..10}; do
    sleep 1
    adb shell uiautomator dump /sdcard/studio.xml >/dev/null || continue
    adb exec-out cat /sdcard/studio.xml > "theme-results/$name.xml"
    grep -q 'Wybierz film' "theme-results/$name.xml" || continue
    adb exec-out screencap -p > "theme-results/$name.png"
    # Check the screen gutter at the midpoint, outside the film and all controls.
    if /usr/bin/python3 - "theme-results/$name.png" "$color" <<'PY'
from PIL import Image
import sys
im=Image.open(sys.argv[1]).convert("RGB")
pixel=im.getpixel((6,im.height//2))
print(sys.argv[1], pixel)
assert max(abs(c-d) for c,d in zip(pixel, bytes.fromhex(sys.argv[2])))<=4
PY
    then return 0; fi
  done
  return 1
}
capture light F5F8FC
adb shell cmd uimode night yes
capture dark 0C111B
adb shell cmd uimode night no
capture light-restored F5F8FC
