# WebP for 16 KB Android pages

These five shared libraries per 64-bit ABI replace the WebP libraries inside the Android FFmpeg payload. See [upstream issue 365](https://github.com/yausername/youtubedl-android/issues/365) and [Android's page-size checks](https://developer.android.com/guide/practices/page-sizes). Recheck the need for these replacements when upgrading FFmpeg.

The sources are the unmodified [libwebp 1.6.0 release](https://storage.googleapis.com/downloads.webmproject.org/releases/webp/libwebp-1.6.0.tar.gz). The build script pins its SHA-256 from [Buildroot's release record](https://lists.buildroot.org/pipermail/buildroot/2026-January/794888.html). The APK includes the upstream [license](../app/src/main/assets/libwebp/COPYING) and [patent grant](../app/src/main/assets/libwebp/PATENTS).

From this directory on Windows with Python 3.12+, Android NDK 30.0.14904198 and SDK CMake 3.22.1 installed, supply a universal APK with the matching FFmpeg version.

```powershell
python -B verify.py "$env:LOCALAPPDATA\Android\Sdk" .\universal.apk
```

Append `--rebuild` to fetch the pinned source, build both ABIs with Android API 29 and a 16 KB maximum page size, and replace the vendored copies after verification. The script uses a fresh temporary directory and checks architecture, SONAME, load alignment, dependencies and WebP symbol references from FFmpeg using LLVM readelf.

These checks inspect the local replacement binaries against the FFmpeg consumers inside the supplied APK. Separately verify the repacked APK and run a real conversion on Android systems with both 4 KB and 16 KB pages before distribution.
