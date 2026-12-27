#!/usr/bin/env python3
"""Measure real native software decode, scale, negative filter and encode.
Run after test-native-emulator.sh on the isolated CI emulator.
"""
import csv
import json
import pathlib
import statistics
import subprocess
import time

WORK = pathlib.Path("native/emulator")
REPORT = pathlib.Path("theme-results")
REPORT.mkdir(exist_ok=True)

def call(*args):
    return subprocess.check_output(args, text=True, stderr=subprocess.STDOUT).strip()

def run():
    call("ffmpeg", "-v", "error", "-f", "lavfi", "-i", "testsrc2=s=1280x720:r=30",
         "-t", "3", "-c:v", "libx264", "-preset", "ultrafast", "-y", str(WORK/"bench.mp4"))
    call("adb", "push", str(WORK/"bench.mp4"), "/data/local/tmp/bench.mp4")
    caps = [1, 2, 4, 8, 0]
    rows = []
    for repeat in range(3):
        for cap in caps[repeat:] + caps[:repeat]:
            remote = "/data/local/tmp/bench-out.mkv"
            call("adb", "shell", "rm", "-f", remote)
            started = time.perf_counter()
            route = call("adb", "shell", "/data/local/tmp/pocket-test",
                         "/data/local/tmp/bench.mp4", remote,
                         "3", "960", "0", "2", "3", "4", str(cap))
            elapsed = time.perf_counter() - started
            local = WORK/"bench-out.mkv"
            call("adb", "pull", remote, str(local))
            frame_info = call("ffprobe", "-v", "error", "-select_streams", "v",
                              "-count_frames", "-show_entries", "stream=width,height,nb_read_frames",
                              "-of", "csv=p=0", str(local))
            assert frame_info == "960,540,90", frame_info
            call("ffmpeg", "-v", "error", "-xerror", "-i", str(local), "-f", "null", "-")
            rows.append(dict(requested=cap, repeat=repeat, seconds=elapsed,
                             frames=90, fps=90/elapsed, route=route))
    base = statistics.median(r["seconds"] for r in rows if r["requested"] == 1)
    summary = []
    for cap in caps:
        median = statistics.median(r["seconds"] for r in rows if r["requested"] == cap)
        summary.append(dict(requested=cap, median_seconds=median, fps=90/median,
                            speedup=base/median))
    data = dict(environment="Android API 34 x86_64 CI emulator (wall clock with adb launch)",
                abi=call("adb", "shell", "getprop", "ro.product.cpu.abi"),
                logical_cpus=call("adb", "shell", "nproc"),
                workload="720p H.264 -> 960x540 MPEG-4, CPU, negative filter, mute",
                summary=summary, runs=rows)
    (REPORT/"benchmark.json").write_text(json.dumps(data, indent=2)+"\n")
    with (REPORT/"benchmark.csv").open("w", newline="") as fp:
        writer=csv.DictWriter(fp, fieldnames=list(rows[0]))
        writer.writeheader()
        writer.writerows(rows)
    with (REPORT/"benchmark.md").open("w") as fp:
        fp.write("| Limit | Median s | FPS | Speedup |\n|---|---:|---:|---:|\n")
        for r in summary:
            fp.write(f"| {r['requested'] or 'Auto'} | {r['median_seconds']:.3f} | {r['fps']:.2f} | {r['speedup']:.2f}x |\n")
    print(json.dumps(data["summary"], indent=2))

if __name__ == "__main__":
    run()
