<p align="center"><picture><source media="(prefers-color-scheme: dark)" srcset="assets/brand-logo-dark.svg"><img src="assets/brand-logo-light.svg" width="238" alt="Vydrop video downloader logo"></picture></p>

<p align="center"><strong>Free video and audio downloads for Windows and Android</strong><br>English · <a href="#arabic">العربية</a></p>

<p align="center">
  <a href="https://github.com/ZiadHassanein/Vydrop/releases/download/v4.4.22/Vydrop-v4.4.22-win-x64.zip"><img src="assets/download-windows.svg" width="210" alt="Download Vydrop v4.4.22 ZIP for Windows — App and extensions"></a>
  <a href="https://github.com/ZiadHassanein/Vydrop/releases/download/android-v1.0.3/Vydrop-Android-1.0.3-arm64.apk"><img src="assets/download-android.svg" width="210" alt="Download Vydrop 1.0.3 for Android 10 and later — ARM64 APK, 62.5 MB"></a>
  <a href="https://github.com/ZiadHassanein/Vydrop/releases/download/android-v1.0.3/Vydrop-Android-1.0.3-universal.apk"><img src="assets/download-android-universal.svg" width="210" alt="Download Vydrop 1.0.3 for Android 10 and later — Universal APK, 208.0 MB"></a>
</p>

| Platform | Download | What to choose |
| --- | --- | --- |
| Windows 10 or 11, x64 | [4.4.22 · Stable](https://github.com/ZiadHassanein/Vydrop/releases/tag/v4.4.22) | Extract the complete ZIP. It includes the app and the optional browser extension. |
| Android 10 or later | [1.0.3 · Preview](https://github.com/ZiadHassanein/Vydrop/releases/tag/android-v1.0.3) | Choose **ARM64** (62.5 MB) for 64-bit ARM phones. Choose **Universal** (208.0 MB) if unsure. Both offer the same features. |

> [!IMPORTANT]
> The Windows executable is unsigned. Android 1.0.3 still needs physical phone testing, including conversion on 16 KB devices. A user reported a Play Protect block with the earlier 0.2.0 ARM64 build. Keep Play Protect enabled and stop if it blocks installation. [Security and verification](SECURITY.md)

[Get started](#getting-started) · [Browser setup](#browser-extension) · [Documentation](https://ziadhassanein.github.io/Vydrop/) · [Report a problem](https://github.com/ZiadHassanein/Vydrop/issues/new/choose) · [Contact us](#contact-us)

<a id="theme-previews"></a>

## Windows

Paste a link or send one from your browser. Choose the format and quality for each download, select playlist entries and save subtitles. The **Library** shows finished files newest first. **Queue** keeps track of unfinished work.

<p align="center">
  <a href="docs/images/screenshots/vydrop-dark-en-manager.png"><img src="docs/images/screenshots/vydrop-dark-en-manager.png" width="48%" alt="Windows Library with video and audio downloads in dark mode"></a>
  <a href="docs/images/screenshots/vydrop-light-ar-queue.png"><img src="docs/images/screenshots/vydrop-light-ar-queue.png" width="48%" alt="قائمة التنزيلات في ويندوز بالعربية في الوضع الفاتح"></a>
</p>

## Android

Share a link with **Vydrop** or paste it in **Add**. Choose a video quality or save the audio as MP3 or M4A. In **Queue**, tap **Pause** to stop a download and **Resume** to continue it later. Some sources may restart the transfer.

**Instagram photos.** Share a public Instagram post and tap **Save photo**. If a photo post failed as a video, you can also tap **Save photo** on its queue entry. Find the image in **Library → Photos**. The saved image has no soundtrack.

<p align="center">
  <a href="docs/images/screenshots/android-add-en.png"><img src="docs/images/screenshots/android-add-en.png" width="29%" alt="Choose video or audio and preferred quality"></a>
  <a href="docs/images/screenshots/android-queue-en.png"><img src="docs/images/screenshots/android-queue-en.png" width="29%" alt="Queue with a thumbnail and download progress"></a>
  <a href="docs/images/screenshots/android-share-ar.png"><img src="docs/images/screenshots/android-share-ar.png" width="29%" alt="خيارات الجودة عند مشاركة رابط مع التطبيق"></a>
</p>

<sub>Windows 4.4.21 desktop renders and Android 1.0.1 simulated views use example downloads. Select an image to see it at full size.</sub>

## Getting started

### Windows 10 and 11

1. Extract the full ZIP into a writable folder. Keep `Browser` next to `Vydrop.exe` and open the app. Vydrop prepares any missing media tools on first use.
2. Open **Add download**, paste a public link, choose **Video** or **Audio**, and select a quality and folder. Choose **Subtitles** to save available captions as SRT or VTT.
3. Select **Download** to start, or **Add to queue** to keep the link for later. Use **Settings → Check for updates** for new versions.

[Windows installation and upgrades](docs/download.md) · [Supported sites](docs/supported-sites.md) · [Troubleshooting](docs/troubleshooting.md)

### Android 10 and later

Tap **العربية** or **English** at the top to change the app language. Use **⋮ → Appearance** to choose a theme.

1. Download the matching APK and open it to review Android’s installation prompt.
2. In your browser or another app, tap **Share → Vydrop**. Choose **Video** for Quick download, Best for this phone, 1080p, 720p or 480p. Choose **Audio** for M4A or MP3.
3. Tap **Download**. Open the saved file in **Library** or the default folder, `Downloads/Vydrop`.

Resolutions depend on the source. **Quick download** favors a single file containing video and audio. **Best for this phone** prioritizes playback in Gallery and may take extra time to convert the video.

To update from 1.0.2, tap the circular arrows. In 1.0.3, open **⋮ → Check for updates**. When an update is available, tap **Download**, then open the APK to confirm installation in Android. [Android guide and source](https://github.com/ZiadHassanein/Vydrop/tree/android-v1.0.3/android)

## Browser extension

On Windows, open **Settings → Browser integration**, choose your browser and select **Set up**. Vydrop copies the path to its managed companion. Paste that path when the browser asks for the extension. Browser store listings are pending.

| Browser | Setup page | Last step |
| --- | --- | --- |
| Chrome | `chrome://extensions` | Enable Developer mode, then select **Load unpacked**. |
| Edge | `edge://extensions` | Enable Developer mode, then select **Load unpacked**. |
| Firefox | `about:debugging#/runtime/this-firefox` | Choose **Load Temporary Add-on** and select `manifest.json`. Repeat after restarting Firefox. |

Chrome and Edge use `%LocalAppData%\YouTubeDownloader\BrowserCompanion\Current\chromium`. Firefox uses `firefox\manifest.json` under the same `Current` folder. Refresh the media page, then use **Download by Vydrop** to choose a format and confirm. The draggable button works on compatible video and audio players. It skips meetings and detected live streams.

[Illustrated setup](https://ziadhassanein.github.io/Vydrop/browser-extension-setup.html) · [Setup video with English and Arabic captions](docs/media/vydrop-extension-setup.mp4) · [Companion 1.5.16 permissions](browser/README.md)

<details>
<summary>Preview the browser extension in English and Arabic</summary>

<p align="center">
  <img src="docs/images/screenshots/browser-quality-en.png" width="42%" alt="Vydrop video quality choices in English">
  <img src="docs/images/screenshots/browser-quality-ar.png" width="42%" alt="خيارات جودة الفيديو في إضافة Vydrop بالعربية">
</p>

</details>

## Windows features and limits

<!-- facts:start -->
**Vydrop (formerly ViFree and YouTube Downloader)** is a free, MIT-licensed video and audio downloader for Windows 10/11 x64. Version **4.4.22** uses yt-dlp for public pages from 1,000+ supported sites, including YouTube, TikTok, Facebook, Vimeo, X/Twitter, Reddit, Dailymotion and Twitch clips, plus direct MP4/MP3 links. Video outputs: MP4, MKV, WebM. Audio outputs: MP3, M4A, Opus, WAV, FLAC. It supports playlists, queues, SRT/VTT subtitles, an optional browser companion, English and Arabic. Private, sign-in-only and DRM-protected media are unsupported. Settings, history and media tools stay locally in `%LocalAppData%\YouTubeDownloader`; downloads use your chosen folder. Vydrop has no telemetry.
<!-- facts:end -->

Only download media you have permission to save. Support can change when a site changes its player or access rules.

<details>
<summary>More Windows screenshots</summary>

<p align="center">
  <a href="docs/images/screenshots/vydrop-dark-en-queue.png"><img src="docs/images/screenshots/vydrop-dark-en-queue.png" width="48%" alt="Queue and download controls"></a>
  <a href="docs/images/screenshots/vydrop-light-ar-download.png"><img src="docs/images/screenshots/vydrop-light-ar-download.png" width="48%" alt="إضافة تنزيل في ويندوز"></a>
</p>

<p align="center">
  <a href="docs/images/screenshots/queue-links-en.png"><img src="docs/images/screenshots/queue-links-en.png" width="48%" alt="Per-link Video or Audio, file format and automatically detected quality choices"></a>
  <a href="docs/images/screenshots/queue-links-ar.png"><img src="docs/images/screenshots/queue-links-ar.png" width="48%" alt="اختيار النوع والصيغة والجودة المتاحة تلقائياً لكل رابط في القائمة"></a>
</p>

</details>

## Frequently asked questions

<!-- faq:start -->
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
<!-- faq:end -->

## Build from source

**Windows.** Use the .NET 10 SDK and Node.js 20 or later on Windows. The [Windows 4.4.22 tag](https://github.com/ZiadHassanein/Vydrop/tree/v4.4.22) corresponds to the stable download. The main branch can include changes awaiting release.

```powershell
./scripts/check.ps1
./scripts/package.ps1 -Version 4.4.22
```

**Android.** Open the [Android source folder](https://github.com/ZiadHassanein/Vydrop/tree/android-v1.0.3/android) in Android Studio. Its README covers the Gradle wrapper, APK variants and local media checks.

See [LICENSE](LICENSE) for Vydrop’s source license and [third-party notices](THIRD-PARTY-NOTICES.txt) for bundled components. [Plain-text documentation](docs/llms-full.txt) is also available.

<a id="arabic"></a>

## Vydrop بالعربية

<div dir="rtl" lang="ar">

نزّل الفيديو أو الصوت مجانًا على ويندوز وأندرويد. احفظ فقط المحتوى المسموح لك بتنزيله. تعتمد الجودة المتاحة على المصدر.

**ويندوز 10 و11 ‏(64 بت)** — [نزّل الإصدار 4.4.22](https://github.com/ZiadHassanein/Vydrop/releases/tag/v4.4.22)، وفك ضغط الملف كاملًا، ثم افتح **Vydrop.exe**. الصق الرابط واختر الصيغة والجودة ومجلد الحفظ. لإعداد إضافة المتصفح، افتح **الإعدادات ← الربط بالمتصفح** واختر متصفحك، ثم استخدم المسار الذي ينسخه التطبيق. [دليل الإضافة بالصور](https://ziadhassanein.github.io/Vydrop/ar/browser-extension-setup.html)

**أندرويد 10 أو أحدث** — [نزّل الإصدار التجريبي 1.0.3](https://github.com/ZiadHassanein/Vydrop/releases/tag/android-v1.0.3). اختر ARM64 لهواتف ARM بنظام 64 بت، أو Universal إذا لم تكن متأكدًا. اترك حماية Google Play مفعّلة وتوقّف إذا منعت التثبيت. شارك الرابط مع Vydrop، واختر فيديو أو صوتًا، وحدّد الجودة ثم اضغط **تنزيل**. ستجد الملف في مجلد `Downloads/Vydrop`.

**صور إنستغرام** — شارك رابط منشور عام مع Vydrop ثم اضغط **حفظ الصورة**. إذا تعذّر تنزيل المنشور كفيديو، يمكنك حفظ الصورة من **القائمة** أيضًا. ستجدها في **المكتبة ← الصور** بدون صوت.

**إدارة التنزيلات** — افتح **القائمة** واضغط **إيقاف مؤقت** ثم **استئناف** عندما تريد المتابعة. قد يبدأ التنزيل من جديد حسب الموقع.

**تغيير اللغة على أندرويد** — اضغط **العربية** أو **English** أعلى الشاشة لتغيير لغة التطبيق فقط. للتحديث من الإصدار 1.0.2 اضغط السهمين الدائريين. في الإصدار 1.0.3 اختر **⋮ ← البحث عن تحديثات**.

### أسئلة شائعة

### هل ينزّل Vydrop الفيديو من مواقع غير يوتيوب؟

نعم. يستخدم Vydrop أداة yt-dlp للصفحات العامة في أكثر من ١٠٠٠ موقع مدعوم، منها تيك توك وفيسبوك وVimeo وX وReddit وDailymotion ومقاطع Twitch، إضافة إلى روابط MP4 وMP3 المباشرة. قد تمنع تغييرات الموقع أو قيود الوصول تنزيل رابط معيّن.

### هل يوجد برنامج تنزيل مجاني ومفتوح المصدر لويندوز بواجهة عربية؟

نعم. Vydrop مجاني بترخيص MIT ويعمل على Windows 10/11 x64، مع واجهتين عربية وإنجليزية ومظهرين فاتح وداكن. بيئة .NET مضمّنة، وتُجهّز أدوات الوسائط الناقصة تلقائيًا.

### هل يدعم Vydrop فيديوهات تيك توك وفيسبوك وVimeo وX؟

نعم، عندما يكون الفيديو عامًا ومدعومًا عبر yt-dlp ومتاحًا دون تسجيل دخول. الصق رابط الفيديو نفسه بدل الصفحة الرئيسية. تستطيع الإضافة تحديد الفيديو الجاري تشغيله، لكن بعض المشغّلات وقيود المواقع قد تمنع اكتشافه.

### هل يمكن تنزيل الفيديو الذي أشاهده في المتصفح؟

استخدم إضافة Chrome أو Edge أو Firefox الاختيارية. اضغط «تنزيل بواسطة Vydrop» داخل الفيديو الجاري تشغيله، واختر فيديو أو صوتًا والصيغة والجودة، ثم أكّد التنزيل. يبدأ الاختيار في مجلد الحفظ حتى إذا كان التطبيق مغلقًا. تفتح الإصدارات الأقدم شاشة المراجعة، وقد يختلف الاكتشاف بحسب الموقع.

### كيف أحفظ قائمة تشغيل يوتيوب بصيغة MP3 على ويندوز؟

الصق رابط قائمة عامة، واختر القائمة كاملة ثم الفيديوهات المطلوبة. اختر الصوت ثم MP3 وجودة الصوت المتاحة، واضغط تنزيل. يعالج التطبيق العناصر المحددة بالترتيب، وتعتمد الجودة على الصوت الأصلي.

### هل يحتاج Vydrop إلى حساب أو مفتاح API أو اشتراك؟

لا. لا يحتاج Vydrop إلى حساب أو مفتاح API أو اشتراك مدفوع. يتصل بمواقع الوسائط وخوادم التحديث الرسمية عند الحاجة، ولا يستورد ملفات تعريف الارتباط أو يتجاوز تسجيل الدخول أو يفك DRM. نزّل فقط ما تملك إذنًا بحفظه.

### ماذا يحدث عندما يغيّر موقع طريقة عمله؟

يفحص Vydrop تحديثات yt-dlp وDeno المتحقق منها مرة يوميًا عند بدء التنزيل، وقد يحدّث الأدوات ويعيد المحاولة مرة واحدة عند خطأ متوافق. قد يظل الحل بحاجة إلى إصلاح من المطوّرين الأصليين. للفحص اليدوي اختر الإعدادات ثم تحديث أداة التنزيل؛ تحديث التطبيق منفصل.

[الأدلة العربية](docs/ar/index.md) · [المواقع والقيود](docs/ar/supported-sites.md)

</div>

## Contact us

On Android, open **⋮ → Contact us**. On Windows, use **Contact us** in the footer. Choose **LinkedIn**, **GitHub** or **Email**, then select the profile or address you want.

| Email | GitHub | LinkedIn |
| --- | --- | --- |
| [ziadmuhammed501@gmail.com](mailto:ziadmuhammed501@gmail.com) | [@ZiadHassanein](https://github.com/ZiadHassanein) | [in/ziad-hassanein](https://www.linkedin.com/in/ziad-hassanein/) |
| [heba00537@gmail.com](mailto:heba00537@gmail.com) | [@heba00537-web](https://github.com/heba00537-web) | [in/heba-hassan-69b15b350](https://www.linkedin.com/in/heba-hassan-69b15b350/) |

[Report a problem](https://github.com/ZiadHassanein/Vydrop/issues/new/choose) · [Security reports](SECURITY.md)

For download problems, include the app version, operating system and steps to reproduce. Remove private links, account details, cookies and personal file paths from screenshots and logs.
