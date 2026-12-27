# PocketTranscode · Android 0.7.3

Android converter with offline local processing and optional SSH export. Kotlin and Compose for the app, C++20 with static FFmpeg libraries for video and audio. No Termux, Python or external executables needed on the phone. For the historical CLI see [v0.1](https://github.com/JORN-ST/PocketTranscode/releases/tag/v0.1).

Choose a local SDR video and select a maximum long edge and bitrate. Files are written under Movies/PocketTranscode. The original is never opened for writing. Allow enough space for two copies of the output during publication. Files from non-seekable providers and HDR transfers PQ/HLG are unsupported. One video and up to one audio stream are processed. Subtitles and additional tracks are omitted.

## Export controls

Studio 0.5 includes a draggable before/after split on a still frame, accessible comparison slider, three presets and a persistent destination summary. Play opens the original. Preview colors approximate the native YUV effects. See [Polish quick start](docs/ANDROID.md).

Preview the selected video, choose a container, codec, long-edge cap (854, 1280, 1920 or original up to 16384 pixels), and one effect. The preview is approximate. Dimensions assume square pixels. Smaller inputs keep their size. The output size estimate uses the selected bitrate and duration. File size and actual bitrate can differ. The thumbnail play action opens the original video.

## Processing

- Auto probes Android hardware MediaCodec AVC and HEVC capabilities for the requested size, frame rate and bitrate, tries compatible encoders, retries with software decoding, then MPEG-4 Part 2 on CPU. Explicit H.264 and HEVC never silently change output codec. MediaCodec availability depends on the device.
- CPU uses FFmpeg runtime SIMD including ARMv7 NEON. AAC stereo at 128 kb/s, 48 kHz. MP4, MOV or MKV output.
- Automatic Vulkan compute (can be disabled) performs bilinear scaling of even-sized planar YUV420 or NV12 frames without rotation. Uses host-visible staging buffers with copies, one dispatch per plane. Other layouts, rotation and GPU setup failures use the CPU scaler. No zero-copy or guaranteed speedup.
- Notification with cancellation and foreground execution. Output is finalized before publication through MediaStore.
- ARMv7 requires NEON. Android 10+ (API 29), target/compile 37. ARM64 and x86_64 are also build targets.

## Build on Linux x86-64

Install JDK 17, NASM, make, curl, Android SDK command-line tools and set ANDROID_HOME.

```sh
sdkmanager 'platforms;android-37.0' 'build-tools;37.0.0' 'ndk;30.0.16248370' 'cmake;3.31.6'
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/30.0.16248370"
ABIS=armeabi-v7a scripts/ffmpeg.sh
./gradlew :app:assembleDebug -PpocketAbi=armeabi-v7a
```

For a universal APK omit both ABI restrictions. APKs are in app/build/outputs/apk. Use the same keystore for updates. Release enables C++ interprocedural optimization. To reproduce the native device harness, run scripts/test-arm.sh and execute test-arm INPUT NEW_OUTPUT MODE LONG_EDGE VULKAN CONTAINER EFFECT on an ARMv7 device. Mode 0 auto, 1 AVC, 2 HEVC, 3 CPU. Vulkan 0 or 1. Container 0 MP4, 1 MOV, 2 MKV. Effect 0 original, 1 mono, 2 sepia, 3 negative, 4 contrast.

## Dependencies

[FFmpeg 8.1.4 source](https://ffmpeg.org/releases/ffmpeg-8.1.4.tar.xz), unmodified, LGPL 2.1 or later. See scripts/ffmpeg.sh for the exact build and checksum. The build does not enable GPL or nonfree components. Rebuild the static libraries with your changes and relink using the commands above. Relinking and reverse engineering for debugging modifications to LGPL components are permitted. See [LGPL](LGPL-2.1.txt). LAME 3.100 (LGPL) is linked statically for MP3. See scripts/ffmpeg.sh for verified source and rebuild instructions.

[Changelog](CHANGELOG.md) · [Device measurements](docs/MOTOROLA.md)

## Optional Linux export (0.4+)

Select **Komputer** to send the full original over SSH/SFTP. The default **Telefon** keeps the video on the device. Linux needs an existing SSH server with SFTP, a connected Tailscale network and the distribution package at /usr/bin/ffmpeg with libx264, libx265 and AAC. No PocketTranscode daemon, build tools or custom FFmpeg on the destination. See [pairing and limitations](docs/DESKTOP.md).

Run the JVM command integration tests on Linux with the distribution FFmpeg package installed using ./gradlew :app:testDebugUnitTest -PpocketAbi=armeabi-v7a.

## Google Drive · 0.6

After conversion, use the Drive app or Android's document picker. The local result remains on your device. Verify cloud synchronization in Drive. The default preview has no embedded OAuth client. Optional in-app Google sign-in and direct uploads require developer setup. See [Drive integration](docs/GOOGLE_DRIVE.md).

## Studio appearance

The editor follows Android light/dark mode automatically. The Android 14 emulator workflow verifies light, dark and restored light mode and saves screenshots as Studio-themes.

## Audio

AAC (128 kb/s) and MP3 (192 kb/s) work with MP4, MOV and MKV. PCM 16-bit is available for MOV/MKV and FLAC 16-bit for MKV. All tracks are converted to 48 kHz stereo; FLAC preserves the converted PCM without additional compression loss. The mute option omits the audio stream. Desktop uses the same choices via distribution FFmpeg.

## Parallel processing (0.7.3)

Auto detects the logical CPU count reported by FFmpeg and caps the requested video-stage budget at 16 logical CPUs. Large frames on 32-bit devices are capped at four. The Advanced menu can request a smaller limit; a hardware codec uses one host codec thread. Decoder, filter and encoder counts are allocated separately. CPU effects use persistent workers for independent rows on larger frames. Stage calling threads, audio, driver and operating-system threads are outside this budget. The UI displays the effective video plan (D/F/E). The GPU path remains available, and remote FFmpeg uses the computer's own thread policy. Benchmark results are workload-specific.

### Native quality and performance

Use the NDK clang-format with the checked-in Google style and clang-tidy configuration (Google, bugprone, performance and Clang static analyzer). CI treats analyzer findings as errors and publishes other warnings. CI executes deterministic thread-allocation and worker-pool tests. On the x86_64 Android emulator it runs identical 90-frame conversions three times per limit (1, 2, 4, 8, Auto), decodes each result, verifies dimensions and frame count, and publishes raw JSON/CSV plus median FPS and speedup relative to a single thread. Shared emulator timing is observational; it has no fixed speedup threshold. Physical-device measurements are separate.

### Scalar CPU baseline (CI)

The dedicated **Scalar CPU benchmark** workflow builds FFmpeg twice for x86_64. The reference build uses its normal optimizations. The scalar build disables assembly, inline assembly, x86 assembly and NEON, disables Clang loop and SLP vectorization in FFmpeg/LAME and the native test harness, and calls av_force_cpu_flags(0) before decoding. Both paths use CPU MPEG-4, CPU resizing and the negative filter, no audio, no MediaCodec, no Vulkan. They convert the same synthetic 90-frame H.264 clip in alternating order with one requested CPU thread and Auto, three samples each. Every output is checked for codec, dimensions, frame count and successful decoding. JSON and CSV include raw runs and median FPS; the GitHub job summary compares the normal and scalar builds. Keep results from different machines separate. This does not disable internal optimizations in Android's platform libraries or prohibit scalar use of SIMD/FP registers. The production APK remains hardware-accelerated.
