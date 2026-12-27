# Vydrop for Android

Vydrop supports Android 10 or newer. The ARM64 and universal builds have the same features. A user reported a Google Play Protect block on the published 0.2.0 ARM64 test APK. Keep Play Protect enabled and avoid installing either 0.2.0 test APK pending review.

Paste a link on **Add** or share it from another app to **Vydrop**. Shared links open with the source site and your last choice. Tap **Edit link** to see or replace the full URL. If you have already edited a draft, Vydrop asks before replacing it with another share.

For a public Instagram post with a `/p/` link, tap **Save photo**. Vydrop saves the selected slide when the link includes `img_index`, otherwise it saves the first available photo. A still image contains no soundtrack. For a post with both photos and videos, **Download** uses the first playable video. If you already tried downloading a photo as a video, choose **Save photo** on that queue entry. Open **Library → Photos** to find or share saved images.

Choose **Video** and tap the quality selector for **Quick download**, **Best for this phone**, or a preference of 1080p, 720p or 480p. Quick download favors a single file containing video and audio. The source may offer a different resolution. Choose **Audio** for M4A or MP3. Tap **Download** to confirm.

**Best for this phone** targets playback in the phone’s Gallery. It prefers H.264 and AAC up to Full HD or up to 4K on devices that report hardware support. When needed, Vydrop converts the video to H.264 MP4 at up to 1080p and 30 fps. Conversion takes extra time and temporary storage.

Vydrop prepares the media engine in the background when you open **Add** or share a page. It does this locally, before sending the engine your link. The engine contacts the source only after you confirm. Queue shows when Vydrop is finding formats, waiting for the source or preparing a file for Gallery. A direct MP4 or WebM link has a single resolution. Choose **Original file** or **MP4 for Gallery**. Vydrop remembers the direct file choice separately.

Follow progress in **Queue**. Vydrop loads the video’s poster in the background and shows it beside the title and in the download notification. If a poster is unavailable, Vydrop tries to read a frame from the partially downloaded video. The media icon stays visible when neither source is ready. Previews stay in memory and are never saved as separate pictures in Gallery.

Each percentage applies to the current transfer. When video and audio download separately, the audio stage shows that the video has finished. The progress bar fills completely after Vydrop checks and saves the file. If the saved resolution differs from your request, the completed row shows both.

Tap a download notification to find that file in the queue. Sharing the same link with the same choice while it is active takes you to the existing download. **Retry** reuses recoverable data when possible. **Change format** or **Edit options** returns to the draft for review. Confirming **Cancel and discard** removes the unfinished transfer.

Use **Pause** to keep an unfinished download and **Resume** to continue it after closing Vydrop. Direct links resume from the saved bytes when the server supports ranges and the file is unchanged. Other sources may restart a transfer or conversion. Re-sharing a paused or failed link with the same output choice and tapping **Download** uses its existing temporary files. Vydrop keeps the link and recovery details privately on the device until completion or discard. Verification, Gallery conversion and saving can finish offline.

Direct MP3 and M4A links suggest the original audio format. Choosing a different audio format leaves your normal video preference intact.

Use the bottom navigation on phones or the side rail on wider screens. Search or filter **Library**, tap a file to open it, or tap its share icon. When Android can provide a local preview, the library displays it beside the file name.

Vydrop follows the device language and appearance by default. Tap **العربية** or **English** in the header to choose a language. Open **⋮ → Appearance** to select Light, Dark or the device setting.

Files are saved in **Downloads/Vydrop**. Library shows the local date and time the file was saved, newest first. For new MP4 videos, Vydrop also sets the movie header date to the download time so gallery apps that use this field can sort them correctly.

Open **⋮ → Contact us** (تواصل معنا). Pick an email address to start a draft, or open a GitHub or LinkedIn profile. If no app can open the contact, tap **Copy** to use it elsewhere.

## Build and test locally

Open this folder as a project in Android Studio. Install Android SDK Platform 36.1 and Build Tools 36.1.0. Use the Gradle wrapper and JDK 17 or 21.

```text
gradlew.bat :app:assembleDebug :app:testDebugUnitTest
python verify-download.py app/build/outputs/apk/debug/app-debug.apk
gradlew.bat --project-cache-dir .gradle/arm64 -Parm64Only :app:assembleDebug
python verify-download.py build/arm64/app/outputs/apk/debug/app-debug.apk --arm64
```

The first two commands build and check the universal test APK, including the Android simulations. The last two build and check the ARM64 APK. The media checks use Python, FFmpeg and FFprobe on the host to verify video, audio, merging, file dates, format selection, visible frames and interrupted transfers. FFmpeg needs the libx264, libvpx-vp9 and libaom-av1 encoders for the test fixtures.

Run `python -B verify-instagram.py app/src/main/res/raw/ytdlp` to test Instagram photo selection, videos and mixed carousels with offline examples. The [WebP build notes](webp16k/README.md) cover the native libraries in the two 64-bit FFmpeg packages.

The media checks compare the time to the first video request for the stock engine, immediate confirmation and confirmation after preloading. They use one local HTML page and require exactly one page request and one video request per transfer. The generic page optimization skips imports of handlers with no embedded-media search and keeps the full list for URL matching. When upgrading yt-dlp, check the handler list in `prepare_extractor.py` with `verify-download.py` against the new package before updating the version guard. An unrecognized engine uses its normal embed search.

## App updates

Open **⋮ → Check for updates**. Vydrop checks GitHub releases and falls back to the repository’s `android-release.json` if the API is unavailable. The dialog gives you a retry option after 12 seconds. Choose **Download** to open the matching ARM64 or universal APK in your browser, or **GitHub** to read the release notes. Open the downloaded APK to confirm the update in Android. Vydrop never requests package installation privileges.

Version 0.3.0 opens the GitHub release page instead. If that check fails, use the [official download buttons](https://github.com/ZiadHassanein/Vydrop#readme). Keep Play Protect enabled and stop if it blocks installation.

Release builds now use a dedicated release key with the previous test certificate recorded in the signing history. The 0.2.0 test updater only recognizes the old filenames and certificate. An upgrade from that build has not been verified on a physical device.

## Engine and platform references

- [Android share targets](https://developer.android.com/training/sharing/receive)
- [Android long-running workers](https://developer.android.com/develop/background-work/background-tasks/persistent/how-to/long-running)
- [MediaStore and shared storage](https://developer.android.com/training/data-storage/shared/media)
- [youtubedl-android 0.18.1, native Python, QuickJS and FFmpeg](https://github.com/yausername/youtubedl-android/releases/tag/0.18.1)
- [yt-dlp 2026.12.06 release and third-party notices](https://github.com/yt-dlp/yt-dlp/releases/tag/2026.12.06)

The app supplies the official yt-dlp zipapp as `app/src/main/res/raw/ytdlp`. Its SHA-256 is `72dc239eb5d7706361f166198753981d5353ef2d44672d0a5034a57ce595b26d`.
