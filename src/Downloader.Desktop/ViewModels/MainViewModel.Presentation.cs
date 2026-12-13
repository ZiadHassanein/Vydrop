using System.Windows;
using System.Windows.Media;
using CommunityToolkit.Mvvm.Input;

namespace YouTubeDownloader;

public sealed partial class MainViewModel
{
    private readonly IMediaThumbnailLoader thumbnailLoader;
    private CancellationTokenSource thumbnailCancellation;
    private string thumbnailAddress;
    private ImageSource previewImage;
    private bool settingsVisible;
    private bool notifiedHasMediaPreview;
    private bool inlineMediaPreview;
    private bool quietCompletion;
    private bool checkingMedia;
    public bool InlineMediaPreview
    {
        get => inlineMediaPreview;
        internal set { if (SetProperty(ref inlineMediaPreview, value)) OnPropertyChanged(nameof(ShowInlineActivity)); }
    }
    private QueueEntry ActiveQueueEntry => Queue.Entries.FirstOrDefault(entry => entry.State is QueueState.Preparing or QueueState.Downloading);
    private bool QueueMatchesPreview
    {
        get { try { return checkedUrl != null && downloads.Normalize(checkedUrl, WholePlaylist) == ActiveQueueEntry?.Url; } catch (ArgumentException) { return false; } }
    }
    public ImageSource PreviewImage => QueueRunning && !QueueMatchesPreview ? null : previewImage;
    public bool SettingsVisible
    {
        get => settingsVisible;
        set
        {
            if (SetProperty(ref settingsVisible, value))
            {
                if (value) { HistoryVisible = false; ActiveWorkspace = WorkspacePage.None; }
                RefreshLibrary();
                OnPropertyChanged(nameof(ShowInlineActivity));
            }
        }
    }
    public IRelayCommand SettingsCommand { get; private set; }
    public IRelayCommand NewDownloadCommand { get; private set; }
    public IRelayCommand<string> SelectLanguageCommand { get; private set; }
    public IRelayCommand ToggleLanguageCommand { get; private set; }
    public string CurrentLanguageLabel => IsArabic ? "العربية" : "English";
    public string NextLanguageLabel => IsArabic ? "English" : "العربية";
    public FontFamily NextLanguageFont => (FontFamily)Application.Current.Resources[IsArabic ? "LatinFont" : "ArabicFont"];
    public string LanguageAction => T(IsArabic ? "Switch to English" : "Switch to Arabic");
    public string SettingsLabel => T("Settings");
    public string ContactLabel => T("Contact us");
    public string GitHubContactHint => DesktopActions.ContactUrl("github") + "\n" + DesktopActions.ContactUrl("github-heba");
    public string LinkedInContactHint => DesktopActions.ContactUrl("linkedin") + "\n" + DesktopActions.ContactUrl("linkedin-heba");
    public string EmailContactHint => DesktopActions.ContactUrl("email")["mailto:".Length..] + "\n" + DesktopActions.ContactUrl("email-heba")["mailto:".Length..];
    public string HistoryShortcutHint => T("Recent downloads") + " (Ctrl+J)";
    public string LinkShortcutHint => T("Video link") + " (Ctrl+L)";
    public string QueueShortcutHint => T("Open Add to queue") + " (Ctrl+Shift+Q)";
    public string SettingsShortcutHint => T("Settings") + " (Ctrl+,)";
    public string KeyboardShortcutsLabel => T("Keyboard shortcuts");
    public string FocusLinkShortcutLabel => T("Focus video link");
    public string QueueComposerShortcutLabel => T("Open Add to queue");
    public string AddCurrentToQueueHint => T("Add this download to the queue.");
    public string EmailLabel => T("Email");
    public string OptionsHint => T("Choose a subtitle language and file format.");
    public string ChangeFolderLabel => T("Change");
    public string UpdateSectionLabel => T("App updates");
    public string DownloaderSectionLabel => T("Download support");
    public string DownloadOptionsLabel => T("Download options");
    public string PreviewLabel => T("Video preview");
    public bool HasMediaPreview => videoInfo != null || playlistInfo != null;
    public bool IsCheckingMedia => checkingMedia && !QueueRunning && downloadActionState == DownloadActionState.Ready;
    public bool ShowInlineActivity => (HasStatus || QueueRunning) && !(string.IsNullOrWhiteSpace(Url) && !QueueRunning && downloadActionState == DownloadActionState.Ready) && (!quietCompletion || QueueRunning) && !IsCheckingMedia && (!HasMediaPreview || InlineMediaPreview) && !SettingsVisible;
    public string FolderDisplay => string.IsNullOrWhiteSpace(Folder) ? T("Choose a folder") :
        Path.GetFileName(Path.TrimEndingDirectorySeparator(Folder)) is { Length: > 0 } name ? name : Folder;
    public string FolderAccessibleName => T("Save to") + ": " + Folder;
    public string PreviewTitle => QueueRunning ? ActiveQueueEntry?.Title ?? T("Download queue") : videoInfo?.Title ?? playlistInfo?.Title ?? T("Your next download");
    public FlowDirection PreviewTitleDirection => PreviewTitle.Any(c => c is >= '\u0600' and <= '\u06ff')
        ? FlowDirection.RightToLeft : FlowDirection.LeftToRight;
    public string PreviewSubtitle => QueueRunning ? T("Download queue") : videoInfo?.Uploader ?? (playlistInfo == null ? T("Paste a link to see its details.") : playlistInfo.IsMix ? F("YouTube Mix · {0} videos from this changing mix", playlistInfo.Entries.Count) : T("Playlist"));
    public bool HasPreviewDuration => (!QueueRunning || QueueMatchesPreview) && videoInfo?.Duration is > 0 and < 8640000;
    public bool PreviewIsAudio => QueueRunning && ActiveQueueEntry is { } entry ? entry.Options.Audio : Audio;
    public string PreviewDuration => !HasPreviewDuration ? "" : videoInfo.Duration >= 3600
        ? TimeSpan.FromSeconds(videoInfo.Duration).ToString(@"h\:mm\:ss", System.Globalization.CultureInfo.InvariantCulture)
        : TimeSpan.FromSeconds(videoInfo.Duration).ToString(@"m\:ss", System.Globalization.CultureInfo.InvariantCulture);
    public string PreviewOutput => QueueRunning && ActiveQueueEntry is { } active ? QueueOutput(active.Options) : Audio ? SelectedEncoding.Label + " · " + SelectedQuality?.Label
        : SelectedVideoFormat.Label + " · " + (SelectedQuality?.Key != null || playlistInfo != null ? SelectedQuality?.Label : T("Quality"));
    private string QueueOutput(DownloadOptions request) => request.Audio
        ? OutputProfiles.AudioExtension(request.AudioEncoding).ToUpperInvariant() + " · " + (OutputProfiles.IsLossless(request.AudioEncoding) ? T("No bitrate setting") : request.AudioBitrate == 0 ? T("Automatic") : request.AudioBitrate + " kbps")
        : OutputProfiles.VideoExtension(request.VideoContainer).ToUpperInvariant() + " · " + (request.Height == 0 ? T("Best available") : request.Height + "p");
    public string PreviewStatus => QueueRunning && ActiveQueueEntry is { } active ? QueueItems.FirstOrDefault(row => row.Id == active.Id)?.Status ?? T("Download queue") : HasStatus ? StatusHeading : CanDownload ? T("Ready to download") : T("Paste a video or playlist link");
    public string ActivityDetail => QueueRunning && ActiveQueueEntry is { } active ? active.Title : StatusDetail;
    private bool ActivityReady => HasFile || !HasStatus && CanDownload;
    public Geometry ActivityIcon => (Geometry)Application.Current.Resources[statusError ? "AlertIcon" : IsBusy ? "DownloadIcon" : ActivityReady ? "CheckIcon" : "VideoIcon"];
    public Brush ActivityBrush => (Brush)Application.Current.Resources[statusError ? "Error" : IsBusy ? "Accent" : ActivityReady ? "Success" : "Muted"];
    public bool HasActivityActions => IsBusy || HasFile;

    private void InitializePresentation()
    {
        SettingsCommand = new RelayCommand(() => SettingsVisible = !SettingsVisible);
        NewDownloadCommand = new RelayCommand(ShowAddDownload);
        SelectLanguageCommand = new RelayCommand<string>(SetLanguage, language => language is "en" or "ar");
        ToggleLanguageCommand = new RelayCommand(() => SetLanguage(IsArabic ? "en" : "ar"));
    }

    private void SetLanguage(string language)
    {
        if (language == state.Language || language is not ("en" or "ar")) return;
        state.Language = language;
        RefreshQualities();
        NotifyPresentation();
        Save();
    }

    public string BackLabel => T("Back");

    internal void RefreshThemeBindings()
    {
        OnPropertyChanged(nameof(StatusBrush));
        OnPropertyChanged(nameof(NoticeBrush));
        OnPropertyChanged(nameof(ActivityBrush));
        RefreshLibrary();
    }

    private void RefreshMediaPresentation()
    {
        if (notifiedHasMediaPreview != HasMediaPreview)
        {
            notifiedHasMediaPreview = HasMediaPreview;
            OnPropertyChanged(nameof(HasMediaPreview));
        }
        foreach (string property in new[]
        {
            nameof(PlaylistLabel), nameof(PreviewImage), nameof(HasPreviewCaptions), nameof(PreviewCaptions), nameof(AudioSourceHint), nameof(PreviewIsAudio),
            nameof(PreviewTitle), nameof(PreviewSubtitle), nameof(PreviewTitleDirection),
            nameof(PreviewDuration), nameof(HasPreviewDuration), nameof(PreviewOutput),
            nameof(PreviewStatus), nameof(ActivityDetail), nameof(ActivityIcon), nameof(ActivityBrush), nameof(HasActivityActions), nameof(IsCheckingMedia), nameof(DownloadActionLabel), nameof(ShowInlineActivity)
        }) OnPropertyChanged(property);
        string address = videoInfo?.ThumbnailUrl ?? playlistInfo?.ThumbnailUrl;
        if (thumbnailAddress == address) return;
        thumbnailAddress = address;
        thumbnailCancellation?.Cancel();
        thumbnailCancellation?.Dispose();
        thumbnailCancellation = null;
        previewImage = null;
        OnPropertyChanged(nameof(PreviewImage));
        if (!string.IsNullOrWhiteSpace(address))
        {
            thumbnailCancellation = new CancellationTokenSource();
            _ = LoadThumbnailAsync(address, thumbnailCancellation.Token);
        }
    }

    private async Task LoadThumbnailAsync(string address, CancellationToken token)
    {
        try
        {
            var image = await thumbnailLoader.LoadAsync(address, token);
            if (token.IsCancellationRequested || address != thumbnailAddress) return;
            previewImage = image;
            OnPropertyChanged(nameof(PreviewImage));
        }
        catch (Exception ex) when (ex is not OutOfMemoryException)
        {
            // Artwork is optional; its failure must never turn a playable link into an error.
        }
    }
}
