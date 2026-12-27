---
title: "Vydrop — Video and audio downloader for Windows and Android"
description: "Get the stable Windows ZIP or Android prerelease APK. Save public videos or audio, choose quality and track downloads in English or Arabic."
lang: en
dir: ltr
alternate: true
english: /
arabic: /ar/
home: true
last_reviewed: 2026-12-13
---

# Vydrop for Windows and Android

**Vydrop** is a free video and audio downloader with English and Arabic controls. Choose the stable Windows app for playlists, subtitles and browser integration, or try the Android prerelease to share a link from another app.

The [open-source project](https://github.com/ZiadHassanein/Vydrop) uses yt-dlp for sites including YouTube, TikTok, Facebook and Vimeo. Available formats depend on the source. Only save media you have permission to download.

<div class="download-block">
  <a class="download" href="https://github.com/ZiadHassanein/Vydrop/releases/download/v4.4.22/Vydrop-v4.4.22-win-x64.zip">
    <svg width="26" height="26" viewBox="0 0 32 32" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M16 4v17m-7-7 7 7 7-7M5 23v5h22v-5"/></svg>
    <span class="download-copy"><span class="download-title">Download for Windows</span><span class="download-meta">Windows 10/11 x64 · v4.4.22 · ZIP</span></span>
  </a>
  <a class="download-count" href="https://github.com/ZiadHassanein/Vydrop/releases"><img src="https://img.shields.io/github/downloads/ZiadHassanein/Vydrop/total?label=release%20downloads&amp;color=CB2D42" alt="Total GitHub release downloads" height="20"></a>
</div>

Extract the complete ZIP before opening **Vydrop.exe**. Keep the **Browser** folder for the optional Chromium and Firefox companion 1.5.16. [Windows installation and updates](download.md#windows)

## Android 10 and later

**[Android 1.0.3 prerelease](download.md#android)** · [ARM64 APK, 62.5 MB](https://github.com/ZiadHassanein/Vydrop/releases/download/android-v1.0.3/Vydrop-Android-1.0.3-arm64.apk) · [Universal APK, 208.0 MB](https://github.com/ZiadHassanein/Vydrop/releases/download/android-v1.0.3/Vydrop-Android-1.0.3-universal.apk)

Share a link with **Vydrop**, choose a video quality or an audio format (MP3 or M4A), then tap **Download**. Use **Pause** and **Resume** in **Queue**. Open completed files in **Library**.

For a public Instagram photo post, tap **Save photo**. Find the image in **Library → Photos**. Photos are saved without audio.

This prerelease still needs physical-device testing. Keep Play Protect enabled and stop if installation is blocked.

## Windows at a glance

{% include facts.md %}

<figure><picture><source media="(prefers-color-scheme: dark)" srcset="images/screenshots/vydrop-dark-en-manager.png"><img src="images/screenshots/vydrop-light-en-manager.png" width="1280" height="761" alt="Windows Library with search, completed media and details of the selected file"></picture><figcaption>Vydrop for Windows, rendered with sample downloads.</figcaption></figure>

**Library** contains completed video and audio files. **Queue** contains waiting, downloading, paused and failed jobs, with its own search, status filters and start/pause controls. Starting a download opens Queue and selects the transfer; completed files appear in Library. **Add download**, Settings and History use the same workspace.

<figure><picture><source media="(prefers-color-scheme: dark)" srcset="images/screenshots/vydrop-dark-en-queue.png"><img src="images/screenshots/vydrop-light-en-queue.png" width="1280" height="761" loading="lazy" alt="Windows Queue with status filters and transfer details"></picture><figcaption>Sample downloads in the Windows Queue. Use the status filters to find unfinished work.</figcaption></figure>

Each link in **Add to queue** automatically loads its available output formats and qualities. Choose Video or Audio independently for each link; there is no separate format-check button.

## Guides by language and region

Read the [US English](en-us/index.md), [Arabic](ar/index.md), [French](fr/index.md), [German](de/index.md) or [Spanish](es/index.md) guide. The desktop app itself supports English and Arabic. The [Arabic regional terminology guide](arabic-regional-guide.md) maps illustrative wording from 22 countries to the app's video, audio and subtitle controls.

## Start with a public video link on Windows

New to the app? Read the [official download, installation and update guide](download.md). If you downloaded GitHub's source ZIP, this guide shows which release asset contains the ready-to-run Windows app.

1. Extract the complete ZIP, keep its **Browser** folder and open **Vydrop.exe**. The .NET runtime is bundled. The complete ZIP includes the app and both browser companions.
2. Paste a video's own link or a public playlist link. Review the detected title and available quality.
3. Choose **Video** or **Audio**, the output format, and your save folder. Select **Subtitles** if captions are available.
4. Choose **Download** to follow the transfer in **Queue**. Open completed files from **Library**, or use **History** for up to 100 recent completed downloads.

The first use may download missing media tools. No account, API key or subscription is needed. Save only media you have permission to download.

## Supported sites and formats

See [supported sites and limitations](supported-sites.md). Public pages are routed to yt-dlp; direct media files are probed for real stream information. Site access, formats and source quality determine the result. Higher output bitrates do not restore lost audio detail.

## Choose the right guide

- [Download public video from supported websites](download-video-from-any-website-windows.md)
- [Send a TikTok or Facebook video](tiktok-facebook-video-downloader-windows.md)
- [Save YouTube audio as MP3](youtube-to-mp3-windows.md)
- [Download selected playlist entries](download-youtube-playlist-windows.md)
- [Save available subtitles as SRT](youtube-subtitles-srt.md)
- [Set up Chrome, Edge or Firefox with pictures](browser-extension-setup.md)
- [Fix video checks, browser errors and missing files](troubleshooting.md)
- [Understand Vydrop's features, source and privacy](about.md)

## Why use the desktop app?

<div class="table-scroll" markdown="1">

| Task | Vydrop | yt-dlp command line | Web converters |
| --- | --- | --- | --- |
| Multiple public sites | yt-dlp support in one window | yt-dlp support | Depends on the service |
| Controls | English/Arabic desktop UI | Command arguments | Browser form; varies |
| Media tools | Missing tools prepared automatically | User manages tools | Service manages tools |
| Playlists, captions, queue | App controls | Command options and scripts | Depends on the service |
| Cost and advertising | Free, no ads | Free, no ads | Pricing and ads vary |
| Browser handoff | Optional companion | Requires another integration | Varies |

</div>

Vydrop makes formats, detected quality, progress and completed files available in one local interface. The table describes workflows, not a safety ranking of other products.

## Windows questions

### Can Vydrop download videos from sites other than YouTube?

Yes. Vydrop uses yt-dlp for public pages from 1,000+ supported sites, including TikTok, Facebook, Vimeo, X/Twitter, Reddit, Dailymotion and Twitch clips. Direct MP4/MP3 links also work. Site changes and access restrictions can prevent a particular download.

### Is there a free open-source Windows downloader with Arabic?

Yes. Vydrop is free under the MIT license, runs on Windows 10/11 x64, and includes English and Arabic interfaces with light and dark themes. The .NET runtime is bundled; missing media tools are prepared automatically.

### Does Vydrop download TikTok, Facebook, Vimeo or X videos?

Yes, when the public video is supported by yt-dlp and available without signing in. Paste the video’s own link, not the homepage. The extension can resolve a playing video, but custom players and site restrictions can limit detection.

### Can I download a video playing in my browser?

Use the optional Chrome, Edge or Firefox companion. Click Download by Vydrop inside the playing video, choose Video or Audio, format and quality, then confirm Download. Vydrop starts that output in your saved folder, even if the app was closed. Older app versions open a review screen. Detection varies by website.

### How do I save a YouTube playlist as MP3 on Windows?

Paste a public playlist link, choose Whole playlist, select the entries, choose Audio → MP3 and an available audio quality, then choose Download. The app processes the selected entries in order. Available quality depends on the original audio.

### Does Vydrop need an account, API key or subscription?

No. Vydrop needs no account, API key or paid subscription. It contacts media sites and official update servers when needed. It does not import browser cookies, bypass sign-in or decrypt DRM. Only download media you have permission to save.

### What happens when a website changes?

Vydrop checks for verified yt-dlp and Deno updates once daily when starting a download and can try one compatible update-and-retry. A site may still require an upstream fix. Use Settings → Update downloader for a manual check; application updates are separate.
