#!/usr/bin/env python3
"""Compare separate native builds on the same Android x86_64 emulator."""
import csv
import json
import pathlib
import statistics
import subprocess
import time

WORK = pathlib.Path("native/scalar-bench")
RESULTS = pathlib.Path("scalar-results")
WORK.mkdir(parents=True, exist_ok=True)
RESULTS.mkdir(exist_ok=True)

def call(*args):
    return subprocess.check_output(args, text=True, stderr=subprocess.STDOUT).strip()

def main():
    ndk = pathlib.Path(__import__("os").environ["ANDROID_HOME"])/"ndk/30.0.16248370"
    compiler = ndk/"toolchains/llvm/prebuilt/linux-x86_64/bin/x86_64-linux-android29-clang++"
    call(str(ndk/"shader-tools/linux-x86_64/glslc"), "-mfmt=num", "-O",
         "app/src/main/cpp/resize.comp", "-o", str(WORK/"shader.inc"))
    for name, lib in (("normal", pathlib.Path("native/x86_64")),
                      ("scalar", pathlib.Path("native/scalar/x86_64"))):
        flags = [] if name == "normal" else ["-DPT_SCALAR_TEST", "-fno-vectorize", "-fno-slp-vectorize"]
        call(str(compiler), "-I"+str(WORK), "-DPT_TEST", "-std=c++20", "-O3",
             "-static-libstdc++", *flags, "app/src/main/cpp/engine.cpp", "-I"+str(lib/"include"),
             "-L"+str(lib/"lib"), "-lavfilter", "-lavformat", "-lavcodec",
             "-lswscale", "-lswresample", "-lavutil", "-lmp3lame",
             "-lmediandk", "-landroid", "-llog", "-lz", "-ldl", "-lvulkan",
             "-o", str(WORK/name))
    call("ffmpeg", "-v", "error", "-f", "lavfi", "-i", "testsrc2=s=1280x720:r=30",
         "-t", "3", "-c:v", "libx264", "-preset", "ultrafast", "-y", str(WORK/"input.mp4"))
    for f in ("normal", "scalar", "input.mp4"):
        call("adb", "push", str(WORK/f), "/data/local/tmp/")
    call("adb", "shell", "chmod", "755", "/data/local/tmp/normal", "/data/local/tmp/scalar")
    rows = []
    for repeat in range(3):
        for cap in (1, 0):
            order = ("normal", "scalar") if repeat % 2 == 0 else ("scalar", "normal")
            for name in order:
                path = "/data/local/tmp/scalar-output.mkv"
                call("adb", "shell", "rm", "-f", path)
                start = time.perf_counter()
                route = call("adb", "shell", "/data/local/tmp/"+name,
                             "/data/local/tmp/input.mp4", path,
                             "3", "960", "0", "2", "3", "4", str(cap))
                seconds = time.perf_counter()-start
                if name == "scalar":
                    assert "CPU scalar" in route and "flags=0" in route, route
                assert "Vulkan" not in route and "mediacodec" not in route, route
                local = WORK/"output.mkv"
                call("adb", "pull", path, str(local))
                info = call("ffprobe", "-v", "error", "-select_streams", "v",
                            "-count_frames", "-show_entries", "stream=codec_name,width,height,nb_read_frames",
                            "-of", "csv=p=0", str(local))
                assert info == "mpeg4,960,540,90", info
                call("ffmpeg", "-v", "error", "-xerror", "-i", str(local), "-f", "null", "-")
                rows.append(dict(build=name, requested=cap, repeat=repeat,
                                 seconds=seconds, fps=90/seconds, route=route))
    summary = []
    for cap in (1, 0):
        med = {name:statistics.median(r["seconds"] for r in rows
                                     if r["build"]==name and r["requested"]==cap)
               for name in ("normal", "scalar")}
        summary.append(dict(requested=cap, normal_seconds=med["normal"],
                            scalar_seconds=med["scalar"], normal_fps=90/med["normal"],
                            scalar_fps=90/med["scalar"], simd_speedup=med["scalar"]/med["normal"]))
    result = dict(environment="Android API 34 x86_64 CI emulator",
                  workload="90 frames H.264 720p -> MPEG4 960x540 negative CPU effect, mute",
                  scalar_flags="FFmpeg assembly and runtime CPU flags disabled; compiler vectorization disabled",
                  caveat="OS/libc and scalar operations may still use architecture-specific registers/instructions.",
                  summary=summary, runs=rows)
    (RESULTS/"benchmark.json").write_text(json.dumps(result, indent=2)+"\n")
    with (RESULTS/"benchmark.csv").open("w", newline="") as fp:
        writer=csv.DictWriter(fp, fieldnames=list(rows[0]))
        writer.writeheader(); writer.writerows(rows)
    with (RESULTS/"benchmark.md").open("w") as fp:
        fp.write("| CPU limit | Normal FPS | Scalar FPS | Normal / scalar |\n|---|---:|---:|---:|\n")
        for r in summary:
            fp.write(f"| {r['requested'] or 'Auto'} | {r['normal_fps']:.2f} | {r['scalar_fps']:.2f} | {r['simd_speedup']:.2f}x |\n")
    print(json.dumps(summary, indent=2))

if __name__ == "__main__":
    main()
