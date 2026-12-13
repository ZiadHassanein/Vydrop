using System.Globalization;
using System.Text;
using System.Text.RegularExpressions;

namespace YouTubeDownloader;
public static class Arguments
{
    private static readonly string[] PlaylistPacing = { "--sleep-requests", "0.75", "--sleep-interval", "2", "--max-sleep-interval", "4", "--match-filters", "!is_live" };
    private static readonly string[] AudioMetadata = { "--embed-metadata", "--no-embed-info-json" };
    private static readonly string[] AudioArtwork = { "--embed-thumbnail", "--convert-thumbnails", "jpg" };
    // Windows CommandLineToArgvW quoting, including quotes and trailing slashes.
    public static string Quote(string value)
    {
        var result = new StringBuilder("\"");
        int slashes = 0;
        foreach (char ch in value)
        {
            if (ch == '\\')
            {
                slashes++;
                continue;
            }

            if (ch == '"')
            {
                result.Append('\\', slashes * 2 + 1).Append(ch);
                slashes = 0;
            }
            else
            {
                result.Append('\\', slashes).Append(ch);
                slashes = 0;
            }
        }

        result.Append('\\', slashes * 2).Append('"');
        return result.ToString();
    }

    public static List<string> Common(ToolSet tools)
    {
        return new List<string>
        {
            "--ignore-config",
            "--no-update",
            "--no-plugin-dirs",
            "--no-remote-components",
            "--no-js-runtimes",
            "--no-playlist",
            "--encoding",
            "utf-8",
            "--socket-timeout",
            "20",
            "--retries",
            "3",
            "--fragment-retries",
            "3",
            "--retry-sleep",
            "http:exp=1:8",
            "--retry-sleep",
            "fragment:exp=1:8",
            "--js-runtimes",
            "deno:" + tools.Deno,
            "--ffmpeg-location",
            tools.FFmpeg
        };
    }

    public static List<string> ForDownload(ToolSet tools, DownloadOptions options)
    {
        string url = MediaLink.Normalize(options.Url, options.Playlist != null);
        if (String.IsNullOrWhiteSpace(options.Folder) || !Path.IsPathFullyQualified(options.Folder))
            throw new ArgumentException("Choose a folder for your download.");
        string folder = Path.GetFullPath(options.Folder);
        if (folder.StartsWith(@"\\", StringComparison.Ordinal))
            throw new ArgumentException("Choose a folder on this computer.");
        if (options.Height < 0 || options.Height > 10000)
            throw new ArgumentException("Choose a supported video quality.");
        if (!Enum.IsDefined(options.AudioEncoding) || !Enum.IsDefined(options.VideoContainer) || !Enum.IsDefined(options.Captions?.Format ?? CaptionFormat.Srt))
            throw new ArgumentException("Choose a supported output format.");
        if (options.Audio && !OutputProfiles.SupportsAudioBitrate(options.AudioEncoding, options.AudioBitrate))
            throw new ArgumentException("Choose a supported audio quality.");
        var args = Common(tools);
        if (options.Connections is not (1 or 2 or 4 or 8) || options.BytesPerSecond < 0 || options.BytesPerSecond > 1024L * 1024 * 1024 || options.MaximumAttempts is < 1 or > 5)
            throw new ArgumentException("Choose supported download limits.");
        // A skipped fragment can leave a playable file with the expected duration but missing frames.
        args.AddRange(new[] { "--abort-on-unavailable-fragments", "--concurrent-fragments", options.Connections.ToString(CultureInfo.InvariantCulture) });
        if (options.BytesPerSecond > 0) args.AddRange(new[] { "--limit-rate", options.BytesPerSecond.ToString(CultureInfo.InvariantCulture) });
        bool playlist = options.Playlist != null || options.PlaylistItem;
        if (options.Playlist != null)
        {
            args.Remove("--no-playlist");
            args.Add("--yes-playlist");
        }

        if (playlist)
            args.AddRange(PlaylistPacing);
        string sourceId = "%(id)s";
        var mediaUri = new Uri(url);
        var asset = Regex.Match(mediaUri.AbsolutePath, @"^/playlist/vid/v2/([A-Za-z0-9_-]+)/mp4-");
        if (mediaUri.Host.EndsWith(".licdn.com", StringComparison.OrdinalIgnoreCase) && asset.Success)
            sourceId = asset.Groups[1].Value; // Generic extraction can otherwise put the signed URL query in the filename.
        string profile = options.Audio
            ? OutputProfiles.IsLossless(options.AudioEncoding) ? OutputProfiles.AudioExtension(options.AudioEncoding) :
                (options.AudioBitrate == 0 ? "best" : options.AudioBitrate + "kbps") + "-" + OutputProfiles.AudioExtension(options.AudioEncoding)
            : (options.Height > 0 ? (playlist ? "max" : "") + options.Height + "p" : "best") +
                (options.VideoContainer == VideoContainer.Mp4 ? "" : "-" + options.VideoContainer.ToString().ToLowerInvariant());
        // Postprocessing may delete its input. A distinct target-profile stem
        // prevents it from reusing a user's already completed MP4 as that input.
        string filename = "%(title).100B [" + sourceId + "] - " + profile + ".%(ext)s";
        if (options.JobId != Guid.Empty && !options.PlaylistItem)
        {
            string title = StableTitle(options.StableOutputName);
            filename = title.Replace("%", "%%") + " [" + options.JobId.ToString("N")[..12] + "] - " + profile + ".%(ext)s";
            string temporary = Path.Combine(folder, ".vydrop-partials", options.JobId.ToString("N"), options.PartialGeneration.ToString(CultureInfo.InvariantCulture));
            args.AddRange(new[] { "--paths", "temp:" + temporary });
        }
        args.AddRange(new[] { "--no-simulate", "--continue", "--part", "--newline", "--progress", "--progress-delta", "0.3", "--windows-filenames", "--no-overwrites", "--trim-filenames", "180", "--paths", folder, "--output", filename, "--progress-template", "download:YTDL_PROGRESS:%(progress)j", "--progress-template", "postprocess:YTDL_POST:%(progress)j", "--print", "after_move:YTDL_FILE:%(filepath)j" });
        if (options.Audio)
        {
            args.AddRange(new[] { "--format", "bestaudio/best", "--extract-audio", "--audio-format", OutputProfiles.AudioExtension(options.AudioEncoding) });
            args.AddRange(AudioMetadata);
            args.AddRange(AudioBitrateConversion.MetadataArguments(options));
            if (options.AudioEncoding != AudioEncoding.Wav)
                args.AddRange(AudioArtwork);
            if (!OutputProfiles.IsLossless(options.AudioEncoding))
            {
                int target = OutputProfiles.EffectiveAudioBitrate(options);
                args.AddRange(new[] { "--audio-quality", target == 0 ? "0" : target + "K" });
            }
        }
        else
        {
            string limit = options.Height == 0 ? "" : "[height<=" + options.Height.ToString(CultureInfo.InvariantCulture) + "]";
            string selector = playlist && options.Height > 0 ? "(bv*[height<=" + options.Height + "]/bv*[width<=" + options.Height + "])+ba/(b[height<=" + options.Height + "]/b[width<=" + options.Height + "])" : String.IsNullOrEmpty(options.FormatSelector) ? "bv*" + limit + "+ba/b" + limit : options.FormatSelector;
            if (selector.Length > 18000 || selector.Any(Char.IsControl))
                throw new ArgumentException("The video's format information is invalid. Check the video again.");
            string container = OutputProfiles.VideoExtension(options.VideoContainer);
            args.AddRange(new[] { "--format", selector, "--format-sort", "res,vcodec:h264,acodec:aac", "--merge-output-format", container, "--remux-video", container });
        }

        if (options.Captions != null)
        {
            if (!System.Text.RegularExpressions.Regex.IsMatch(options.Captions.Language ?? "", "^[A-Za-z0-9_.-]{1,48}$") || options.Captions.Language == "live_chat")
                throw new ArgumentException("Choose a supported subtitle language.");
            args.AddRange(new[] { options.Captions.Automatic ? "--write-auto-subs" : "--write-subs", "--sub-langs", "^" + System.Text.RegularExpressions.Regex.Escape(options.Captions.Language) + "$", "--sub-format", "vtt/best", "--sleep-subtitles", "2" });
            args.AddRange(new[] { "--convert-subs", options.Captions.Format.ToString().ToLowerInvariant() });
        }
        args.Add("--");
        args.Add(url);
        return args;
    }
    internal static string StableTitle(string value)
    {
        var result = new StringBuilder();
        foreach (var rune in (value ?? "Video").EnumerateRunes())
        {
            string text = rune.ToString();
            if (rune.Value < 32 || text.IndexOfAny(Path.GetInvalidFileNameChars()) >= 0) text = "_";
            if (Encoding.UTF8.GetByteCount(result.ToString()) + Encoding.UTF8.GetByteCount(text) > 100) break;
            result.Append(text);
        }
        string title = result.ToString().Trim().TrimEnd('.', ' ');
        return string.IsNullOrEmpty(title) ? "Video" : title;
    }
}
