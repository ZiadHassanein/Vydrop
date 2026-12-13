# Security

Report a suspected vulnerability privately through [GitHub security reporting](https://github.com/ZiadHassanein/Vydrop/security/advisories/new) or the [maintainer's email](mailto:ziadmuhammed501@gmail.com). Keep credentials, private media URLs and exploitable details out of public issues.

Include your Vydrop version, Android or Windows version, affected feature and steps to reproduce. For Android, include the device model and APK variant if known. Remove personal paths, tokens and unrelated notifications from screenshots. Support focuses on the latest stable Windows release and the current Android prerelease.

Treat media URLs and metadata as untrusted. Browser integration on Windows is optional and requires a user action to send a link. The companion does not import browser cookies or collect telemetry.

Supported sites depend on upstream extractors. Public-link validation is not a full network sandbox, and this application does not bypass DRM or authentication. Download media only when you have permission.

## Android prerelease

Sharing a link opens a draft. After confirmation, Android's WorkManager stores the link and format choice locally for the download and retries. Links can contain signed query parameters. The app contacts media and artwork hosts, and download notifications can show the title and artwork. Review your lock screen settings if these details are sensitive. Completed files go to the shared `Downloads/Vydrop` folder.

The update button checks GitHub releases and can fall back to this repository's `android-release.json`. After confirmation the browser downloads an APK. Android handles installation. Check the [release checksums](https://github.com/ZiadHassanein/Vydrop/releases/download/android-v1.0.2/SHA256SUMS.txt) against the file you downloaded. The signing certificate SHA-256 fingerprint for both 1.0.2 builds is `075364c1a04f0f399f051e946fd896da027c040b2734ffcc179b7ea605f00093`.

A user reported a Google Play Protect block on the older 0.2.0 ARM64 APK. Keep Play Protect enabled and stop if installation is blocked. Local checks covered the 1.0.2 signatures, package metadata and simulated updates from 1.0.1. Physical-device validation is still pending.

Five libraries in the bundled 64-bit FFmpeg archives use 4 KiB alignment. Media merging and conversion on devices with 16 KiB memory pages still need verification. See the [Android component references](THIRD-PARTY-NOTICES.txt).

## Windows data and update trust boundary

Vydrop stores queue jobs and recovery backups locally. These include URLs with any signed query parameters, source pages, output preferences and completion paths. Other processes running as the same Windows user can read these unencrypted files. A previous-state backup can retain a removed job until a later save. Keep these files out of public bug reports.

Browser companion 1.5.15 removed optional media response observation. It still needs access to supported pages to detect players and show the download action. The native protocol retains version 1 and validates version-2 message types, sizes, source URLs and request IDs. Host registration and a recent end-to-end connection test are distinct states.

Direct-file acceleration requires a strong ETag and exact HTTP range responses. Changed validators or inconsistent ranges stop assembly; incomplete data is never promoted as a verified completed download. Current-user process/pipe limits and existing stable/preview identities remain in effect.

Release hashes, GitHub asset digests and official tool checksums detect corruption and substitutions relative to the expected publisher. They are fetched from the same publisher accounts as the binaries, so they do not protect against a compromised publisher account or release workflow. Current desktop packages are not Authenticode-signed and there is no independent embedded signing key. New app releases require the user's install action; tool checks can happen automatically.

Compatible tools may be reused from the app folder, PATH or WinGet Links after executable probes. A version probe executes that program with your Windows user's privileges. Keep those directories trusted; the probe is a compatibility check, not a malware scanner. Windows job objects contain subprocess lifetime and inherited handles, not filesystem or network access. Public-link filtering is not a complete network sandbox.

An independent signing scheme and opt-in PATH reuse are proposed changes, not shipped protections. Report suspicious publisher assets privately. No diagnostics should contain cookies, credentials, private media URLs or personal paths.

## الإبلاغ عن مشكلة أمنية

أرسل البلاغ عبر [قناة GitHub الخاصة](https://github.com/ZiadHassanein/Vydrop/security/advisories/new) أو [البريد الإلكتروني](mailto:ziadmuhammed501@gmail.com). اذكر إصدار التطبيق وإصدار نظام التشغيل وخطوات تكرار المشكلة. احذف البيانات الشخصية والروابط الخاصة من النص والصور.

على أندرويد، يحتفظ التطبيق بالرابط وخيارات التنزيل محليًا لإعادة المحاولة. قد يظهر العنوان والصورة في الإشعارات، وتُحفظ الملفات في المجلد المشترك `Downloads/Vydrop`. يفتح التحديث ملف APK في المتصفح، ويتولى أندرويد التثبيت. أبقِ Google Play Protect مفعّلًا وتوقّف إذا منع التثبيت.

## حدود الثقة في تحديثات ويندوز

تكشف البصمات والبيانات المنشورة تلف الملفات أو تبديلها مقارنة بالناشر المتوقع، لكنها تأتي من حساب الناشر نفسه ولا تحمي من اختراق حسابه أو عملية الإصدار. لا تتضمن الحزمة الحالية توقيع Authenticode أو مفتاح توقيع مستقلًا داخل التطبيق. تحديث التطبيق يتطلب اختيار التثبيت، بينما قد تُفحص تحديثات الأدوات تلقائيًا.

قد يُعاد استخدام أدوات متوافقة من مجلد التطبيق أو PATH أو روابط WinGet بعد تشغيل فحص الإصدار بصلاحيات مستخدم ويندوز. حافظ على موثوقية هذه المجلدات؛ فحص التوافق ليس فحصًا للبرمجيات الخبيثة. احتواء العمليات يضبط عمرها والمقابض الموروثة، ولا يعزل وصولها إلى الملفات أو الشبكة. التوقيع المستقل وجعل استخدام PATH اختياريًا مقترحان ولم يُنفّذا بعد.
