# Changelog

## 0.7.3 — Adaptive parallel processing

- Runtime CPU budget using FFmpeg CPU count, with manual limit (1/2/4/8/16) and lower budget for large frames on 32-bit devices.
- Separate decoder, filter and encoder allocations; persistent worker pool processes independent effect rows.
- Native plan and worker tests, emulator conversion benchmarks with JSON/CSV reports.
- Google clang-format style and clang-tidy analysis in CI; retain lint output.
- Dedicated scalar CPU benchmark compares normal FFmpeg to a no-assembly/no-vectorization build, with runtime CPU flags forced to zero.

## 0.7.1 — Audio selection

- Added AAC, MP3 (static LAME), FLAC, PCM and mute with container validation on Android and desktop.
- Normalize audio to stereo 48 kHz.

## 0.7 — Adaptive acceleration

- Query MediaCodec hardware capability for dimensions, FPS and bitrate, try AVC then HEVC, fallback to MPEG-4 CPU.
- Enable automatic Vulkan scaling with a real compute-capable GPU, retaining CPU fallback.
- Provide separate ARMv7 NEON and ARM64 APKs.

## 0.6.1 — System themes

- Studio now follows the Android light or dark setting, including the launch window, account controls, filters and export summary.
- Updated the palette, selected controls, accessibility roles and contrast. The header now displays the actual app version. Video colors and conversion settings are unchanged.
- Added contrast assertions and an Android 14 emulator test that switches light → dark → light.

## 0.6 — Google Drive export

- Added explicit handoff to the Android Google Drive app and a system document picker with background copying, progress and cancellation.
- Added optional Credential Manager sign-in, account switching, logout, consent revocation and direct Drive uploads under drive.file. Direct access requires a configured OAuth project.
- Added tests for byte preservation, cancellation, short reads and upload destination checks.

## 0.5 — Studio preview · 2026-12-27

- Added draggable before/after preview for a still frame, a comparison slider and a custom Android launcher mark.
- Added three export profiles, a persistent target and output summary, and an adaptive scrolling layout.
- Enabled native C++ optimization for preview APKs. Static FFmpeg uses the benchmarked ARMv7 NEON baseline.

## 0.4 — Optional desktop processing · 2026-12-27

- Added explicit local or computer destination, pinned ECDSA SSH host key import, SFTP transfers and remote execution via /usr/bin/ffmpeg.
- Added JVM regression tests covering invalid settings and five real FFmpeg conversions on Linux. No additional server service required.

## 0.3 — Export controls · 2026-12-27

- Added film preview, expected output dimensions, bitrate size estimate, MOV and MKV alongside MP4.
- Added mono, sepia, negative and contrast in C++ for planar YUV420 and NV12. The negative filter includes an ARM NEON path.
- Added an opt-in MOTO_E15=1 FFmpeg build for profiling. The default remains the faster measured baseline.
- MOV/HEVC produced one teardown warning in the tuned harness. See the device report.

## 0.2 — Android preview · 2026-12-27

- Replaced the Termux script with Kotlin/Compose, a foreground service and a JNI C++20 conversion engine. API 29–37.
- Linked FFmpeg 8.1.4 libraries statically. Added Android MediaCodec AVC/HEVC, CPU MPEG-4 Part 2, AAC and optional Vulkan resizing.
- Added CPU fallback, progress, cancellation and pending MediaStore publication. The app requires no broad storage permissions.
- Added ARMv7 NEON device harness and Android CI for three ABIs. The CPU fallback codec differs from the original Python CLI.

## 0.1 — CLI · 2026-12-27

- Initial Python/Termux video converter with FFmpeg subprocesses and optional static library build script.
