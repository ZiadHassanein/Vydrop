# Vydrop for Android

Android 10 or newer. Share a public video link from another app and choose **Vydrop** to queue it immediately. You can also paste a link in Vydrop. Finished files appear in **Downloads/Vydrop**. Tap **Open video** to play a saved file. The app follows the device language for English and Arabic.

The Android Sharesheet delivers text to the activity. WorkManager keeps each active link as a unique job. yt-dlp resolves the shared page on the phone and FFmpeg merges video and audio when necessary. The app writes a completed file to MediaStore after downloading it to private temporary storage. Network access is needed for downloads. Source availability and formats depend on the site.

## Build and test locally

Open this folder as a project in Android Studio. Install Android SDK Platform 36.1 and Build Tools 36.1.0. Use the Gradle wrapper and JDK 17 or 21.

```text
gradlew.bat :app:assembleDebug :app:testDebugUnitTest
python verify-download.py app/build/outputs/apk/debug/app-debug.apk
```

The first command builds a debug-signed APK and runs the share-flow tests on a local JVM. The second checks all four native ABIs and uses Python, FFmpeg and FFprobe on the host to verify downloads from a local media URL and an HTML video page. On a device, share a link, select Vydrop and check that the resulting file plays from Downloads/Vydrop.

## Engine and platform references

- [Android share targets](https://developer.android.com/training/sharing/receive)
- [Android long-running workers](https://developer.android.com/develop/background-work/background-tasks/persistent/how-to/long-running)
- [MediaStore and shared storage](https://developer.android.com/training/data-storage/shared/media)
- [youtubedl-android 0.18.1, native Python, QuickJS and FFmpeg](https://github.com/yausername/youtubedl-android/releases/tag/0.18.1)
- [yt-dlp 2026.12.06 release and third-party notices](https://github.com/yt-dlp/yt-dlp/releases/tag/2026.12.06)

The app supplies the official yt-dlp zipapp as `app/src/main/res/raw/ytdlp`. Its SHA-256 is `72dc239eb5d7706361f166198753981d5353ef2d44672d0a5034a57ce595b26d`. The APK is a local testing build.
