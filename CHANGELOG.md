# Changelog

All notable user-facing changes are recorded here. Use the versioned release links below for published Windows packages.

## [Unreleased]

## [4.4.22] - 2026-12-13

### Changed

- Choose **LinkedIn** under **Contact us** in the Windows footer to pick either profile. The same choice is available in Android 1.0.2 under the envelope icon.

## [4.4.21] - 2026-12-13

### Changed

- The Windows app and browser companion 1.5.16 share the red ribbon V from Android, a charcoal icon background and rounded Vydrop lettering. The ZIP includes the extensions for Chrome, Edge and Firefox. Their permissions and IDs stay the same.
- Choose **Email** or **GitHub** under **Contact us** in the Windows footer to pick a contact.

### Fixed

- Vydrop stops a download when a required media fragment is unavailable so a file with missing frames cannot appear complete.
- A damaged recovery record from an interrupted browser extension update no longer blocks normal startup. Vydrop keeps the record intact.
- If a link would make the saved queue too large, Vydrop shows an error beside the link and keeps it available for editing.

## [4.4.20] - 2026-12-06

### Fixed

- Completed Library items no longer count toward the 100 unfinished-download limit.
- Switching a queue link from audio to video selects a supported format and quality.
- Batch links start without subtitles selected for a different video.
- A stalled connection during a direct MP4 range check triggers a network retry.

## [4.4.19] - 2026-11-15

### Added
- Bundle companion 1.5.15 with download actions for compatible HTML5 audio and music players, including unplayed media. Audio actions show audio-only output choices and retain the exact selected track.
- Allow dragging the media action anywhere within the browser viewport. Shift+Arrow moves it with the keyboard; Shift+Home resets its position. Keep the action clear of native audio controls.
- Keep GitHub, LinkedIn and email contact links in a compact, localized footer across the app, with matching theme colors and keyboard access.
- Document the existing keyboard shortcuts in Settings.

### Fixed
- Hide media actions on meeting and screen-sharing pages, MediaStream sources and detected live video/audio. Restore eligible actions when an ordinary finite recording is selected.
- Refresh the companion language when its menu opens or the browser regains focus, preserving media type, format, quality and playlist choices.
- Restore and request foreground activation of Vydrop for explicit browser download actions; leave health checks and format inspection passive.
- Show newest completed downloads first in Library. Preserve queue execution order, selection and existing saved jobs.
- Retain up to 100 recent downloads and recover older completed outputs still recorded in the saved queue.
- Preserve visible format, media-type, connection and retry selections when switching English/Arabic or themes.
- Focus subtitle search before the next typed input, retaining name/code filtering and the selected subtitle.
- Select the whole URL on double-click in the main link field and each queue link field.
- Remove the duplicate Library header action, obsolete inspector notes, the dotted form focus frame and the empty Download tooltip. Correct the Add to queue shortcut description.
- Preserve settings, queue, history, downloaded media, browser identities and the existing automatic companion update mechanism.

## [4.4.18] - 2026-10-29

### Fixed
- Fill completed download progress bars to the end of their track without a trailing gap; retain the angled edge while downloading.

## [4.4.17] - 2026-10-29

### Fixed
- Give each queue link independent media type, file format and quality controls. Load only available formats, real resolutions and source-bounded audio bitrates automatically; preserve choices across navigation and reopening saved jobs.
- Simplify Add download with an open link field, left-aligned format choices, smaller labels and a compact centered action row. Reduce page headings and remove the redundant Library, Queue and browser-setup intro lines.
- Place five page actions beside the Vydrop logo in one compact toolbar. Show names whenever the available space fits them; use named icons only when needed, independently of the inspector layout. Keep navigation transparent and unbordered; color the icon red on hover and retain the red icon and label when selected.
- Remove the Media heading and Videos/Audio sidebar shortcuts. Keep the media filters in Library, with Library selected for every completed-media filter.
- Match navigation to each theme with pale light surfaces and dark lettering, or graphite dark surfaces and light lettering. Preserve Windows high-contrast colors.
- Remove the Needs attention queue tab. Failed, cancelled and source-refresh jobs remain available under All with their existing recovery actions.
- Simplify Download speed: show the speed cap first and put connections, retries and direct-file options under Advanced download options. Keep these defaults in Settings rather than repeating them in Add to queue.
- Remove Download later and queue reorder arrows. Retire saved start/stop times without changing queued jobs, completed files, per-job options or saved order.
- Keep Browser integration in Settings as its single entry point, with Settings selected while managing the extension.
- Show each browser setup screenshot once inline, without the duplicate zoom panel or image-opening links, in both guide languages.
- Give browser setup feedback a distinct cool-gray surface and subtle border in the light theme. Retain the existing dark feedback surface and system high-contrast colors.
- Select the completed video/audio file in Explorer from both Library folder actions. Use the actual output directory, with a folder fallback when the file is missing.
- Keep the Ready to download checkmark in its normal orientation in the Arabic interface.
- Start editable fields at the right in Arabic and the left in English, including the video link, queue links and searches. Keep URL and numeric character order intact.
- Synchronize the browser companion with Vydrop's selected language. Update open quality menus without resetting format, quality or playlist choices; use the page/browser language only when the app preference is unavailable.
- Add a compact Clear link action inside the video URL field, including while its metadata check is running. Reuse link clearing to cancel the stale check and retain queued jobs.
- Allow typing in the subtitle language search field while keeping cursor navigation inside the field. Preserve language-name/code filtering and the selected subtitle.
- Embed source cover art and metadata in MP3, M4A, Opus and FLAC audio. Apply matching-codec bitrate conversion before artwork embedding so the cover survives the selected audio quality. Keep WAV compatible without unsupported cover embedding.
- Renew the native connection for explicit browser actions and delegate foreground permission to the connected desktop process. Keep health checks and format inspection passive.

## [4.4.16] - 2026-10-27

### Fixed
- Bundle Chromium and Firefox companion 1.5.12. Keep the Kirmizi episode download action available when its selected server iframe is empty or unavailable.
- Resolve the AnaFast mirror advertised by that same episode player using an inactive browser tab. Restrict mirror navigation to the original player path, discard transient media/ad URLs, and close only the lookup tab if it has not been navigated elsewhere.
- Preserve existing TikTok, Reddit, LinkedIn, Dailymotion and short-form video handling, app settings, history, queue and saved media.

## [4.4.15] - 2026-10-27

### Fixed
- Bundle companion 1.5.11. Identify LinkedIn home-feed videos whose poster uses a playlist thumbnail URL, as well as the existing videocover URL. Preserve exact media-asset matching and reject ambiguous or untrusted posters.
- Retain asynchronous post-menu handling and close only the extension-owned menu. Keep the AnaFast/Kirmizi fix and existing app data locations.
- Measure missing audio metadata in declared progressive X/Twitter media so available audio output choices are retained. Limit probing to public post URLs and verified media hosts.

## [4.4.14] - 2026-10-27

### Fixed
- Bundle companion 1.5.10. LinkedIn feed video lookup now waits for the selected post menu to open asynchronously and recognizes a menu nested inside its portal wrapper.
- Close only the menu opened by the extension, wait for its asynchronous dismissal, and preserve menus already opened by the user. Retain exact video-poster matching and temporary lookup-tab cleanup.
- Keep the AnaFast/Kirmizi fix from 4.4.13, existing browser identities and permissions, and all saved app data.

## [4.4.13] - 2026-10-27

### Fixed
- Bundle browser companion 1.5.9. AnaFast embeds, including Kirmizi episode players, now send their original public player page to Vydrop instead of a temporary CDN link that can return HTTP 403 outside the browser playback session.
- Re-extract fresh main-video links for both format selection and downloading. Other embedded players retain their existing source routing; browser permissions and app data locations are unchanged.

## [4.4.12] - 2026-10-27

### Fixed
- Use one per-user BrowserCompanion/Current folder for extension setup, independently of the app path or archive version. Normal app startup and app updates synchronize this folder and already-owned legacy recovery copies.
- Bundle companion 1.5.8 and report its loaded version per browser during explicit health checks. Old or unconfirmed extensions receive honest setup guidance; older native hosts retain their original health format.
- Explain that Reload cannot switch an unpacked extension to a different folder. The repair is to load the path copied by Browser integration once; future updates retain that path.

### Cleanup
- Remove retired media-discovery scripts transactionally, restoring them if a companion update fails.
- Prune completed app-update staging after the helper exits, retaining running helpers and unresolved recovery. Preserve settings, history, queue, partial downloads, saved media and unrelated companion files.

## [4.4.11] - 2026-10-27

### Added
- Bundle companion 1.5.7 for Chromium and Firefox, with automatic self-reload after an app update changes the loaded companion folder.
- Use a local one-minute browser alarm and a complete SHA-256 file inventory. Incomplete copies, changing descriptors and mixed versions defer reload; a coherent rollback can reload its previous version.
- Defer reload while format choices, source lookup or native delivery are active, including long-lived UI choices across MV3 worker idle periods.
- Preserve app/extension identity, website access and all local settings. Update checks do not launch the app, access video links, contact a server or refresh browser pages.

### Upgrade note
- Companions through 1.5.6 must be reloaded once to activate the new controller. Future app updates then reload the companion automatically, usually within a minute when idle. Refresh open video tabs for their content scripts; Firefox temporary loading remains temporary.

## [4.4.10] - 2026-10-27

### Improved
- Reuse successful non-live video previews for up to 45 seconds across at most eight sources, with isolated metadata copies and retained exact quality choices.
- Keep routine daily updater requests off the video/playlist preview path; actual downloads retain daily maintenance and compatible extractor-error recovery.
- Reuse the native host's already-verified tools without repeating discovery or validation between checks.
- Retain cancellation, cache expiry and eviction, immediate refresh after a download attempt, fresh download validation, automatic browser connection and complete-ZIP-only distribution.

## [4.4.9] - 2026-10-27

### Changed
- Distribute only the complete Windows ZIP, containing the app and Chromium/Firefox companion 1.5.6. Remove separate installer links and installer generation from the release workflow.
- Require exactly one verified ZIP in release publishing and website deployment. Retain automatic browser connection, visible first-use preparation and built-in updates for existing users.

## [4.4.8] - 2026-10-27

### Fixed
- Register and repair the current user's browser connection automatically on ordinary app startup, including portable first use and changed app paths. Preserve an explicit Disable connection choice.
- Move fresh-PC media-tool preparation into the visible desktop workflow instead of the browser host's short inspection deadline; retain the selected source context and require an explicit download choice.
- Show concise English/Arabic guidance for missing native connections, first-use preparation and older hosts, without restoring the failed-format fallback panel.
- Remove setup guidance pointing to the retired extension Test connection button.

### Updated
- Bundle Chromium and Firefox companion 1.5.6 in the complete ZIP and installer. Existing users can update the app and both companion folders together, then reload their extension.

## [4.4.7] - 2026-10-25

### Changed
- Simplify the extension popup to Open in Vydrop and Add to download queue; remove Test connection, Media-stream discovery and its optional observation permissions.
- Close a failed in-video format chooser and restore the original action without displaying the Retry/Open fallback panel or sending a download.
- Bundle Chromium and Firefox companion 1.5.5 with the app update.
- Keep the on-video download action visible before playback, while buffering or paused, and after the video ends; retain hidden-player, blocking-dialog and active-ad filtering.

## [4.4.5] - 2026-10-24

### Fixed
- Download the selected Reddit main video through its public master playlist when post metadata is blocked, preserving its canonical post and asset identity.
- Measure missing Reddit audio facts and select the verified audio rendition by ID so video downloads retain sound.
- Resolve LinkedIn feed cards without visible post links through their own post menu and public embed, matching the selected video's exact poster asset instead of a neighboring feed item.
- Keep toolbar and context-menu source identity, existing companion permissions, native-host identities and legacy single-video compatibility.

### Updated
- Bundle companion 1.5.3 for Chromium and Firefox. Install through the built-in updater to update the app and both companion folders while preserving settings, queue, history and media; reload the browser extension afterward.


## [4.4.4] - 2026-10-24

### Changed
- Update the app and both browser companions together with verified staging, rollback, preserved settings and downloads, and compatibility with the previous desktop-only updater.
- Remove browser selection from the installer, add branded artwork, and close a running app through its normal queue-saving shutdown path. Older versions receive a short retry message.
- Simplify Browser integration with shared animated browser tabs and collapsed connection help.
- Add companion 1.5.2's explicit single-video/whole-playlist choice, retaining existing native protocols and extension identities.
- Keep Dailymotion's containing watch-page handoff available when ads or navigation replace the clicked video element.
- Hide the download action on Dailymotion ad players and resolve content from its watch/embedded video ID instead of transient advertising streams.
- Resolve a selected JW Player's bounded public source configuration, including packed configuration strings, so supported video manifests can be inspected when the embed page itself is unsupported.
- Start the on-video action reliably in Chrome frames that expose a null custom-element registry.
- Name playlist folders after their real titles; migrate legacy ID folders and completion records without replacing media or merging different playlists.
- Center Download, place Cancel beside it, move Add to queue toward the sidebar, and add a localized Back button to Subtitles.
- Allow language switching during downloads without resetting progress or changing the active output request.
- Offer eight download connections for supported fragment and direct-range downloads while keeping existing defaults and queued jobs unchanged.
- Make the complete Windows ZIP the primary GitHub and website download, keeping the installer as an optional alternative and clarifying app/extension upgrades for existing users.

## [4.4.3] - 2026-10-23

### Updated
- Bundle browser companion 1.5.1 in both the Windows installer and portable ZIP, preserving extension IDs, existing permissions and the version-1 native-host fallback.
- Include the latest UI and queue recovery, resume and scheduling fixes while retaining compatible settings, history and saved jobs.

### Fixed
- Detect Reddit's open shadow-root players, keep the selected post's permalink, and avoid promoting comment GIFs or advertisements to the main video.
- Keep Twitch clip permalinks and measure missing stream metadata so video and audio formats remain available.
- Resolve Dailymotion player-only frames to the containing video page, including after navigation reuses the same frame URL.

### Limitations
- Site access restrictions still apply. Some Reddit pages require authentication, and the tested Krmizy video hosts are not certified as working.

## [4.4.2] - 2026-10-23

### Fixed
- Protect the last valid queue backup when recovering a damaged or missing primary file, and retain damaged originals for recovery.
- Validate saved queue contents before restoring or replacing them, including malformed playlists, duplicate jobs and invalid states.
- Resume a matching paused or interrupted download from Add download and the browser companion, preserving its job identity, partial files, progress and original per-job settings.
- Keep scheduled times and paused job states intact when saving a scheduled start fails.
- Make compact Details and filter-animation checks wait for the actual UI state instead of relying on fixed timer delays.

### Compatibility
- Retain queue format 1, existing settings and history, legacy browser identities, and exact version-1 native messaging fallback.
- Browser-store listings remain unpublished; the installer prepares the native connection, and browser installation still requires approval.

## [4.4.1] - 2026-10-23

### Changed
- Separate completed video and audio in Library from waiting, active, paused and failed work in Queue, with independent searches and relevant filters and actions.
- Refine the app with neutral graphite surfaces, consistent native outline icons, clearer transfer colors and contact links in Settings.
- Let Add download fill the center panel, align its action buttons and remove the modal Close control from workspace tabs.
- Offer the detected browser during installation and prepare the selected browser connection; browser approval and local extension loading remain required while store listings are pending.
- Refresh the English and Arabic screenshots, setup guides and Windows download links.

### Fixed
- Make the full Resume, Download, navigation and filter button surfaces clickable, including their padding.
- Open the active job in Queue after starting from Add download, clearing stale queue filters and searches while keeping completed files in Library.
- Preserve existing settings, queue snapshots, media history, partial downloads and older browser companion protocols.

## [4.4.0] - 2026-10-22

### Added
- Make the download manager the main workspace, with search, media and status filters, transfer controls and a selected-media inspector in Vydrop's updated visual identity.
- Choose video or audio format and quality from the browser menu, then start the confirmed download in Vydrop, including when the app is closed.

### Changed
- Keep Add download, Settings and History in the main workspace, with compact layouts, English/Arabic support, theme-aware artwork and accessible navigation.
- Clarify download preferences while retaining existing settings, queued-job snapshots, saved history and older browser protocols.
- Remove superseded hidden header and form controls, unused presentation members and the old runtime logo bitmap.

### Fixed
- Keep virtualized download rows stable through native window resizes, language and theme changes.
- Recover missing browser companion files from the app's bundled copy and keep setup status actionable.
- Keep scheduled stops from restarting a due queue, and preserve paused or interrupted jobs for recovery after reopening.
- Announce new completions through the visible History navigation and send transfer announcements to the visible activity panel.

## [4.3.0] - 2026-10-21

### Added
- A per-user Windows installer with automatic native-host registration, upgrade/uninstall support and a separate portable ZIP. Browser-store listings remain pending; local companion loading is available.
- Durable queue recovery, pause/resume, scheduling, per-job retries, optional speed/connection limits and compatible direct-MP4 acceleration.
- Companion 1.4.1 with connection testing, explicit queue handoff, optional media discovery and retained version-1/legacy-host fallback.
- A narrated 1080p browser-setup video with English/Arabic captions, chapter markers and responsive players in both illustrated guides.
- Keyboard shortcuts for the video link (Ctrl+L), recent downloads (Ctrl+J), queue (Ctrl+Shift+Q) and settings (Ctrl+,), with accessible shortcut hints.

### Changed
- Refine the shared outline icons, dialog headings, settings hierarchy and ready/error feedback while preserving the approved branding, crimson Download button and English/Arabic layouts.
- Give queue titles two lines and the full row width, group recovery actions beneath them and remove the duplicate separator above the footer.
- Theme advanced-option headers, checkboxes and the schedule date input; align download limits and show localized numeric validation without replacing valid saved settings.
- Compact the media output summary and improve recent-file path readability.

### Fixed
- Acknowledge browser requests reliably during app startup and retain compatibility with older app/extension transports.
- Center recent-download badge numerals by their visible outline rather than font line height.
- Restore the English “Contact me” label and apply the current title-bar theme to recent downloads.
- Keep schedule dates readable in dark mode and avoid success-colored feedback for cancelled downloads.

## [4.2.5] - 2026-10-19

### Changed
- Color the recent-download, language and theme header icons with the theme-aware app accent.
- Simplify browser setup to one action that connects the app, copies the correct path and opens the browser page, with manual recovery controls kept available.
- Make subtitle languages searchable by name or language code without changing the selected subtitle until a result is chosen.
- Allow two-line recent-file titles, tighten metadata spacing, expand the list for multiple files and mark missing files with strikethrough and a clear status badge.
- Add English/Arabic install, troubleshooting and project-information guides, visible provenance and breadcrumbs, consistent page entities and stricter crawl-output validation.
- Guide browser setup through app connection, browser-specific loading and a first video, with exact path-copy actions and persistent recovery feedback.
- Report whether the native connection points to this app, while keeping browser extension installation a separate manual step.
- Add a compact setup checklist to the English/Arabic illustrated guides, with current paths and troubleshooting for missing files or an unavailable browser.
- Remove the download-count explanation from the website and repository overview while retaining the release-download badge.

## [4.2.4] - 2026-10-18

### Added
- Publish US English, French, German and Spanish website guides, plus an Arabic terminology guide covering 22 countries. The app interface remains English and Arabic.
- Connect localized pages with reciprocal language links and include them in the sitemap and readable documentation reference.

### Fixed
- Skip the browser video overlay on XML, feeds and plain-text viewers.
- Make thumbnail teardown safe during shutdown without losing successful completion or saved-file history.
- Serialize queue progress, retries and terminal transitions; invoke cancellation callbacks outside the queue lock.
- Refresh system contrast colours in the main window and open dialogs, and keep selected Video/Audio controls distinguishable without changing their text styling.
- Include companion 1.3.6 with shared English/Arabic recovery messages for video detection, native connection and busy errors. Retain compatibility with earlier companions and native hosts.
- Use the current Change button name in save-folder recovery guidance.

### Changed
- Render only visible playlist rows while preserving checked choices, unavailable entries and keyboard navigation for large playlists.
- Remove unused UI members, provider events, translations and retired overview images; derive the download user-agent from the app version.
- Keep the current interface design, native connection identifiers and stored preferences/history format.
- Run checking feedback, shutdown, system contrast, playlist and error-presentation checks through the standard test command; wait for settled themes before static screenshots.

## [4.2.3] - 2026-10-18

### Changed
- Coordinate the Download button with the app's crimson palette and white lettering in both themes.
- Play a smooth two-second shine across the logo and Download button on hover or click.
- Show video/playlist checking inside the Download button with a subtle scanning video icon and an available Cancel action.
- Animate the completion check only after a successful download; respect reduced motion and hidden views.
- Keep Video/Audio label color and weight fixed when selected.
- Include companion 1.3.5 with improved YouTube placement, a compact V for crowded headers, and LinkedIn group/feed video selection and handoff.
- Probe compatible direct media for measured video and audio details before offering output choices.
- Use the current Vydrop app-update endpoint. Versions through 4.2.1 need one manual ZIP download after the repository rename.
- Refresh English/Arabic screenshots, release links and the readable documentation reference.

## [4.2.1] - 2026-10-17

### Fixed
- Clean completed app-update stages on a later startup while preserving recovery and active-helper stages.
- Retain active and previous media-tool selections and prune older owned versions and old quarantine folders.
- Reuse metadata inspected during a queued download; keep revalidation for older main-window choices.
- Report a busy browser connection without launching another app; retry listener construction failures.
- Offer manual release download for an incompatible or unverifiable update instead of blaming the connection.
- Make theme-button test dimensions tolerate physical-pixel rounding at fractional display scales.
- Use explicit file inputs for media validation and contain expected process-stop errors during cancellation.
- Translate the link, queue and update error messages that still appeared in English in the Arabic interface, and drop stale translations left over from earlier versions.
- Remove abandoned update preparations older than a week once no helper or parent process remains.
- Show the browser companion's popup and context-menu entries in Arabic when the browser interface language is Arabic.

### Added
- Bilingual multi-site guides, product facts, crawler hints, structured data, issue templates and a published documentation site.
- A localization test that keeps every interface string and user-facing error message translated.
- A 1200 × 630 social-sharing card using the approved logo.
- GitHub release download badges and a free per-version ZIP counter, without app telemetry. Counts include repeat and automated downloads.

### Changed
- Builds run the recommended .NET analyzers and code-style rules with warnings treated as errors; sources use file-scoped namespaces and an explicit line-ending policy.

[Unreleased]: https://github.com/ZiadHassanein/Vydrop/tree/main
[4.4.22]: https://github.com/ZiadHassanein/Vydrop/releases/tag/v4.4.22
[4.4.21]: https://github.com/ZiadHassanein/Vydrop/releases/tag/v4.4.21
[4.4.20]: https://github.com/ZiadHassanein/Vydrop/releases/tag/v4.4.20
[4.3.0]: https://github.com/ZiadHassanein/Vydrop/releases/tag/v4.3.0
[4.2.5]: https://github.com/ZiadHassanein/Vydrop/releases/tag/v4.2.5
[4.2.4]: https://github.com/ZiadHassanein/Vydrop/releases/tag/v4.2.4
[4.2.3]: https://github.com/ZiadHassanein/Vydrop/releases/tag/v4.2.3
[4.2.1]: https://github.com/ZiadHassanein/Vydrop/releases/tag/v4.2.1

## ملخص بالعربية

يتضمن الإصدار **4.3.0** مُثبّت ويندوز يجهّز ربط التطبيق تلقائيًا، ونسخة ZIP محمولة، وتحسينات لإرسال الفيديو من المتصفح وقائمة تنزيلات محفوظة قابلة للاستئناف والجدولة. أصبحت الأيقونات والعدادات وخيارات القائمة ورسائل التحقق أوضح في المظهرين وبالعربية والإنجليزية. تتضمن الحزمة إضافة **1.4.1** مع الحفاظ على الإعدادات والسجل وتوافق الربط السابق. تظل متاجر المتصفحات قيد التجهيز، وتتوفر خطوات تحميل الإضافة المحلية من داخل التطبيق.
