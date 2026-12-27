---
title: "Download and update Vydrop for Windows or Android"
description: "Install the Windows 10/11 x64 ZIP or choose an Android 10+ prerelease APK. Check the download source, update your app and find saved videos."
lang: en
dir: ltr
alternate: true
english: /download.html
arabic: /ar/download.html
last_reviewed: 2026-12-13
---

# Download and install Vydrop

Choose the [Windows ZIP](#windows) for the stable desktop app or the [Android APK](#android) to try the mobile prerelease. Both support English and Arabic.

<a id="android"></a>

## Android 10 or later · 1.0.3 prerelease

**Language and appearance.** Tap **العربية** or **English** at the top to switch languages in Vydrop. Open **⋮ → Appearance** to choose Light, Dark or the device setting.

**Keep Play Protect enabled.** A user reported a block on the earlier 0.2.0 ARM64 build. Physical-device testing of 1.0.3 is pending. Stop if installation is blocked.

- [ARM64 APK, 62.5 MB](https://github.com/ZiadHassanein/Vydrop/releases/download/android-v1.0.3/Vydrop-Android-1.0.3-arm64.apk) for phones running 64-bit ARM Android.
- [Universal APK, 208.0 MB](https://github.com/ZiadHassanein/Vydrop/releases/download/android-v1.0.3/Vydrop-Android-1.0.3-universal.apk) for other supported devices or if you are unsure. Both APKs have the same features.

Check the [release notes](https://github.com/ZiadHassanein/Vydrop/releases/tag/android-v1.0.3) and [SHA-256 checksums](https://github.com/ZiadHassanein/Vydrop/releases/download/android-v1.0.3/SHA256SUMS.txt). Open the downloaded APK and review Android’s installation prompt.

**Updating.** In 1.0.2, tap the circular arrows. In 1.0.3, open **⋮ → Check for updates**. When an update is available, tap **Download** and open the APK when the browser finishes.

**Video and audio.** Share a public link with **Vydrop** or paste it in **Add**. Choose **Video** and a preferred quality, or **Audio** and MP3 or M4A. Tap **Download**. In **Queue**, tap **Pause** and **Resume** to continue later. Some sources may restart the transfer. Open finished files in **Library**. The default folder is `Downloads/Vydrop`. The title and artwork can appear in notifications.

**Instagram photos.** Share a public Instagram post with a `/p/` link, then tap **Save photo**. A link with `img_index` selects one slide. Otherwise Vydrop saves the first available photo. If a photo download failed because you chose video, tap **Save photo** on that queue entry. Look in **Library → Photos** for the saved image. It contains no soundtrack.

**Contact.** Open **⋮ → Contact us** for email, GitHub and LinkedIn. [Android source and build guide](https://github.com/ZiadHassanein/Vydrop/tree/android-v1.0.3/android)

<a id="windows"></a>

## Windows 10 or 11 · x64 stable release

[Download Vydrop 4.4.22 — Complete ZIP](https://github.com/ZiadHassanein/Vydrop/releases/download/v4.4.22/Vydrop-v4.4.22-win-x64.zip) · [Release notes](https://github.com/ZiadHassanein/Vydrop/releases/tag/v4.4.22)

In Windows 4.4.22, choose **LinkedIn** in the **Contact us** footer and select a profile.

The ZIP contains **Vydrop.exe**, **Browser/chromium** and **Browser/firefox**. Extract the entire archive before opening the app.

The ZIP includes browser companion **1.5.16**. Companion **1.5.7 or later reloads automatically** after app updates, usually within a minute while idle. It waits for active browser actions and verifies the complete local bundle first. If upgrading from companion **1.5.6 or earlier, reload once** to activate this feature. Refresh open video tabs afterward; their playback is never interrupted by an automatic page refresh. Keep the loaded companion in the app-managed folder. Firefox temporary add-ons still need loading again after a browser restart.

## Run the extracted app

1. Extract the complete ZIP to a permanent writable folder, such as **Documents\Vydrop**.
2. Open **Vydrop.exe** from the extracted folder. Keep **Browser** beside it if you want browser integration.
3. Paste a public video's own link. Wait for its title and available quality, choose Video or Audio, then choose **Download**.
4. For browser handoff, follow the [illustrated extension guide](browser-extension-setup.md).

The companion opens a format and quality menu. Confirm Download to start the chosen output in your saved folder; older app versions open a review screen. Vydrop does not import browser cookies or unlock private or DRM-protected media. See [supported sites and limitations](supported-sites.md).

## Windows package details

| Item | What you need |
| --- | --- |
| Operating system | Windows 10 or Windows 11, x64 |
| Portable app | `Vydrop-v4.4.22-win-x64.zip`; extract the complete folder |
| .NET | Included in the package; no separate runtime installation |
| Media tools | Missing tools are prepared when needed; first use needs an internet connection |
| Browser companion | Optional Chrome, Edge or Firefox companion, inside the app's **Browser** folder |
| Account or payment | No Vydrop account, API key or subscription |

GitHub's **Code → Download ZIP** downloads the source code. Choose the named Windows ZIP under **Releases → Assets** for the ready-to-run app. There is no native macOS or Linux package in this release.

## Check the publisher and package

The official repository is **[ZiadHassanein/Vydrop](https://github.com/ZiadHassanein/Vydrop)**, maintained by Ziad Hassanein. Review its release notes and asset details before running a package. The current Windows executable is **not Authenticode-signed**. A checksum or GitHub asset digest can detect a changed download relative to that publisher; it is not independent proof that a package is safe. Read the [security policy](https://github.com/ZiadHassanein/Vydrop/blob/main/SECURITY.md) for the full trust boundary.

## Update an existing copy

Downloading a new ZIP does not change a running older copy. Close Vydrop, extract the complete new ZIP into the existing app folder and replace the app files, including the **Browser** folder. Keep your downloaded media and local app-data files. Compatible settings, queue and history remain in their existing storage location. The companion reloads automatically from version 1.5.7 onward; refresh open video tabs. Older companions need one reload to activate this feature. If you use a new folder, open Vydrop there once; its browser connection repairs automatically. Previously installed copies can use the built-in updater.

In **Settings**, choose **Check for updates**, then **Install**. The verified update replaces the app and both bundled browser companions together, restarts Vydrop, and preserves compatible settings, queue, history and downloaded media. The companion reloads automatically from version 1.5.7 onward; refresh open video tabs. Older companions need one reload to activate this feature. If an earlier copy still points to another companion folder, use **Settings → Browser integration → Set up** to reconnect the matching files.

Versions through **4.2.1** need one manual download after the repository was renamed from ViFree to Vydrop. Open the new **Vydrop.exe** and update any shortcut that still points to an older copy. Application updates and media-tool updates are separate: **Settings → Update downloader** checks the media tools, not the desktop application package.

Settings and recent-file history use `%LocalAppData%\YouTubeDownloader` for compatibility. Your media files remain in your chosen save folder. See [troubleshooting](troubleshooting.md) if the app cannot check a video or the companion shows Try again.

## Continue

[Save YouTube audio as MP3](youtube-to-mp3-windows.md) · [Download playlist entries](download-youtube-playlist-windows.md) · [Save subtitles](youtube-subtitles-srt.md) · [About Vydrop](about.md)


<figure><img src="images/screenshots/vydrop-light-en-download.png" width="1280" height="761" loading="lazy" alt="Windows Add download screen with a sample link and format and quality controls"><figcaption>Choose the output format, quality and save folder in Vydrop for Windows. This example uses sample media.</figcaption></figure>


## Fixed extension folder and update cleanup

**If Reload still shows an old extension version:** Chrome is reading its previously selected folder. In Vydrop, open **Settings → Browser integration → Chrome/Edge → Set up**, choose **Load unpacked** in that browser, and select the **copied folder** once. New setup uses `%LocalAppData%\YouTubeDownloader\BrowserCompanion\Current\chromium`; Firefox uses `Current\firefox\manifest.json`. This folder stays fixed across app moves and updates. Loading the old ZIP’s folder again will keep that old copy. The bundled `Browser` folder remains included, but the app-managed folder is recommended for ongoing updates.

Companion **1.5.16** reports its loaded version separately for Chrome, Edge and Firefox when an explicit browser action checks the app connection. Setup shows a reported old version or an unconfirmed version honestly; it does not treat files on disk as proof of what the browser loaded. Older hosts retain their original health-message format.

Successful updates remove retired media-discovery scripts and clean completed updater staging after the updater helper exits. Settings, queue, history, partial downloads and saved videos retain their existing locations. Unfinished recovery and running updater helpers are kept.
