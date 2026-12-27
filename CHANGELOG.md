# Changelog

## 0.2 — Android preview · 2026-12-27

- Replaced the Termux script with Kotlin/Compose, a foreground service and a JNI C++20 conversion engine. API 29–37.
- Linked FFmpeg 8.1.4 libraries statically. Added Android MediaCodec AVC/HEVC, CPU MPEG-4 Part 2, AAC and optional Vulkan resizing.
- Added CPU fallback, progress, cancellation and pending MediaStore publication. The app requires no broad storage permissions.
- Added ARMv7 NEON device harness and Android CI for three ABIs. The CPU fallback codec differs from the original Python CLI.

## 0.1 — CLI · 2026-12-27

- Initial Python/Termux video converter with FFmpeg subprocesses and optional static library build script.
