# Vydrop for Android

For Android 10 or newer, choose the **ARM64 APK (64 MB)** on a 64-bit ARM phone. Use the **universal APK (210 MB)** for other processors or if you are unsure which version to install. Both packages have the same features.

On **Add**, choose video quality or M4A/MP3 audio. Paste a link or share it from another app to **Vydrop**. Shared links start automatically with your last choice. Quick download prefers a combined audio and video stream. Resolution preferences depend on the source.

Follow progress in **Queue**. Open, search, filter or share completed files from **Library**. Files are saved in **Downloads/Vydrop**. The app follows the device language and theme, with English and Arabic layouts.

## Build and test locally

Open this folder as a project in Android Studio. Install Android SDK Platform 36.1 and Build Tools 36.1.0. Use the Gradle wrapper and JDK 17 or 21.

```text
gradlew.bat :app:assembleDebug :app:testDebugUnitTest
python verify-download.py app/build/outputs/apk/debug/app-debug.apk
gradlew.bat --project-cache-dir .gradle/arm64 -Parm64Only :app:assembleDebug
```

The first command builds the universal test APK and runs the Android simulation tests. The second checks all four native ABIs and uses Python, FFmpeg and FFprobe on the host to verify video, audio, merging and interrupted transfers. The final command builds the ARM64 APK in `build/arm64/app/outputs/apk/debug/`.

## App updates

Tap **Check for updates** at the top of the app. Vydrop checks GitHub for Android releases and offers the ARM64 APK on compatible phones or the universal APK on other devices. After the download, tap **Install update**. Android may ask you to allow installs from Vydrop before confirming the installation.

## Engine and platform references

- [Android share targets](https://developer.android.com/training/sharing/receive)
- [Android long-running workers](https://developer.android.com/develop/background-work/background-tasks/persistent/how-to/long-running)
- [MediaStore and shared storage](https://developer.android.com/training/data-storage/shared/media)
- [youtubedl-android 0.18.1, native Python, QuickJS and FFmpeg](https://github.com/yausername/youtubedl-android/releases/tag/0.18.1)
- [yt-dlp 2026.12.06 release and third-party notices](https://github.com/yt-dlp/yt-dlp/releases/tag/2026.12.06)

The app supplies the official yt-dlp zipapp as `app/src/main/res/raw/ytdlp`. Its SHA-256 is `72dc239eb5d7706361f166198753981d5353ef2d44672d0a5034a57ce595b26d`. The APK is a local testing build.
