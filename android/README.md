# Vydrop for Android

Vydrop supports Android 10 or newer. The ARM64 and universal builds have the same features. A user reported a Google Play Protect block on the published 0.2.0 ARM64 test APK. Keep Play Protect enabled and avoid installing either 0.2.0 test APK pending review.

Paste a link on **Add** or share a link from another app to **Vydrop**. The link opens with your last choice selected. Choose **Video** for Quick download, Best available, 1080p, 720p or 480p. Choose **Audio** for M4A or MP3. Tap **Download** to start. Quick download prefers a combined audio and video stream. Available resolutions depend on the source.

Use the bottom navigation on phones or the side rail on wider screens. Follow progress in **Queue**. Search or filter **Library**, tap a file to open it, or tap its share icon. When Android can provide a local preview, the library displays it beside the file name. Vydrop follows the device language and theme, with English and Arabic layouts.

Files are saved in **Downloads/Vydrop**. Library shows the local date and time the file was saved, newest first. For new MP4 videos, Vydrop also sets the movie header date to the download time so gallery apps that use this field can sort them correctly.

## Build and test locally

Open this folder as a project in Android Studio. Install Android SDK Platform 36.1 and Build Tools 36.1.0. Use the Gradle wrapper and JDK 17 or 21.

```text
gradlew.bat :app:assembleDebug :app:testDebugUnitTest
python verify-download.py app/build/outputs/apk/debug/app-debug.apk
gradlew.bat --project-cache-dir .gradle/arm64 -Parm64Only :app:assembleDebug
python verify-download.py build/arm64/app/outputs/apk/debug/app-debug.apk --arm64
```

The first two commands build and check the universal test APK, including the Android simulations. The last two build and check the ARM64 APK. The media checks use Python, FFmpeg and FFprobe on the host to verify video, audio, merging, file dates and interrupted transfers.

## App updates

In version 0.3.0, tap the circular arrows at the top of the app to check GitHub for Android updates. Vydrop recommends the smaller ARM64 APK on compatible phones and the universal APK on other devices. Confirm to open the official GitHub release page in your browser. Vydrop no longer downloads or installs APKs itself. Keep Play Protect enabled. If Android blocks an installation, stop and report the exact warning and version.

Release builds now use a dedicated release key with the previous test certificate recorded in the signing history. The 0.2.0 test updater only recognizes the old filenames and certificate. An upgrade from that build has not been verified on a physical device.

## Engine and platform references

- [Android share targets](https://developer.android.com/training/sharing/receive)
- [Android long-running workers](https://developer.android.com/develop/background-work/background-tasks/persistent/how-to/long-running)
- [MediaStore and shared storage](https://developer.android.com/training/data-storage/shared/media)
- [youtubedl-android 0.18.1, native Python, QuickJS and FFmpeg](https://github.com/yausername/youtubedl-android/releases/tag/0.18.1)
- [yt-dlp 2026.12.06 release and third-party notices](https://github.com/yt-dlp/yt-dlp/releases/tag/2026.12.06)

The app supplies the official yt-dlp zipapp as `app/src/main/res/raw/ytdlp`. Its SHA-256 is `72dc239eb5d7706361f166198753981d5353ef2d44672d0a5034a57ce595b26d`.
