# Motorola e15 · native validation

Android 14 / SDK 34, MT6769V/CB, 32-bit armeabi-v7a userspace, NEON and VFPv4. These are native CLI harness measurements on the physical phone. They do not test the Android activity or foreground service.

## 0.2 · Scaling

Synthetic H.264 + AAC, 960 × 540, 24 fps, 3 seconds, 72 frames. MediaCodec decoding and AVC encoding at 1.8 Mb/s, scaled to 640 × 360. Elapsed seconds for a fresh process, including setup and file I/O. Three alternating runs per path.

| Scaling | Run 1 | Run 2 | Run 3 | Median |
|---|---:|---:|---:|---:|
| FFmpeg CPU | 2.592 | 2.292 | 2.120 | 2.292 |
| Vulkan | 3.595 | 2.624 | 2.900 | 2.900 |

The GPU path includes staging copies and queue waits. CPU scaling stays the default. GPU uses bilinear interpolation, CPU uses bicubic, so the two are not quality-identical. AVC, HEVC and MPEG-4 Part 2 MP4 files were decoded again on Linux with FFmpeg -xerror. All three had 72 frames and AAC. No universal acceleration claim follows from this short clip.

## 0.3 · Native comparison

Same input and output size. Three alternating cold launches per variant. Both use FFmpeg 8.1.4 with ARM NEON assembly, O3 and ABI armeabi-v7a. The experimental variant adds Cortex-A75 tuning and NEON VFPv4. Build in separate trees using MOTO_E15=1 or unset that flag for baseline.

| Path | Baseline seconds | Tuned seconds | Median baseline / tuned |
|---|---|---|---|
| MediaCodec AVC | 3.638, 1.973, 2.085 | 2.301, 2.080, 2.136 | 2.085 / 2.136 |
| CPU MPEG-4 Part 2 | 1.761, 1.377, 1.236 | 1.412, 1.468, 1.891 | 1.377 / 1.468 |

Results are noisy. There is no demonstrated gain from the extra tuning. Retain the standard NEON build. Five MKV variants (original and four effects) each decoded with 72 frames at 640 × 360. HEVC MOV at 854 × 480 also decoded, but one tuned process emitted a FORTIFY message about a destroyed mutex during teardown. Six repeat launches (three per build) exited 0. Root cause unresolved.
