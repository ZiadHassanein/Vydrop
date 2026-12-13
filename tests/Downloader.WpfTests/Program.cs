using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Runtime.InteropServices;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using YouTubeDownloader;

internal static partial class Program
{
    private static int count;
    private static void Check(bool value, string name)
    {
        if (!value)
            throw new Exception(name);
        count++;
        Console.WriteLine("PASS: " + name);
    }

    [STAThread]
    public static int Main(string[] args)
    {
        if (args.Length == 2 && args[0] == "--release-screenshots")
        {
            try { CaptureReleaseScreenshots(args[1]); return 0; }
            catch (Exception error) { Console.Error.WriteLine(error); return 1; }
        }
        if (args.Length == 2 && args[0] == "--queue-output")
        {
            try { CheckQueueOutput(args[1]); Console.WriteLine(count + " queue output checks passed."); return 0; }
            catch (Exception error) { Console.Error.WriteLine(error); return 1; }
        }
        if (args.Length == 2 && args[0] == "--form-polish")
        {
            try { CheckFormPolish(args[1]); Console.WriteLine(count + " form polish checks passed."); return 0; }
            catch (Exception error) { Console.Error.WriteLine(error); return 1; }
        }
        if (args.Length == 2 && args[0] == "--top-navigation")
        {
            try { CheckTopNavigation(args[1]); Console.WriteLine(count + " top navigation checks passed."); return 0; }
            catch (Exception error) { Console.Error.WriteLine(error); return 1; }
        }
        if (args.Length == 2 && args[0] == "--library-order")
        {
            try { CheckLibraryOrder(args[1]); Console.WriteLine(count + " library order checks passed."); return 0; }
            catch (Exception error) { Console.Error.WriteLine(error); return 1; }
        }
        if (args.Length == 2 && args[0] == "--history-retention")
        {
            try { CheckHistoryRetention(args[1]); Console.WriteLine(count + " history retention checks passed."); return 0; }
            catch (Exception error) { Console.Error.WriteLine(error); return 1; }
        }
        if (args.Length == 2 && args[0] == "--simplified-options")
        {
            try { CheckSimplifiedOptions(args[1]); Console.WriteLine(count + " simplified option checks passed."); return 0; }
            catch (Exception error) { Console.Error.WriteLine(error); return 1; }
        }
        if (args.Length == 2 && args[0] == "--settings-preview")
        {
            try { CaptureSettingsPreview(args[1]); return 0; }
            catch (Exception error) { Console.Error.WriteLine(error); return 1; }
        }
        if (args.Length == 2 && args[0] == "--setup-feedback-preview")
        {
            try { CaptureSetupFeedback(args[1]); return 0; }
            catch (Exception error) { Console.Error.WriteLine(error); return 1; }
        }
        if (args.Contains("--file-location"))
        {
            try { CheckFileLocation(); Console.WriteLine(count + " file location checks passed."); return 0; }
            catch (Exception error) { Console.Error.WriteLine(error); return 1; }
        }
        if (args.Contains("--browser-language"))
        {
            try { CheckBrowserLanguage(); Console.WriteLine(count + " browser language checks passed."); return 0; }
            catch (Exception error) { Console.Error.WriteLine(error); return 1; }
        }
        if (args.Contains("--subtitle-search-input"))
        {
            try { CheckSubtitleSearchInput(); Console.WriteLine(count + " subtitle search input checks passed."); return 0; }
            catch (Exception error) { Console.Error.WriteLine(error); return 1; }
        }
        if (args.Length == 2 && args[0] == "--companion-recovery")
        {
            try { CheckEmbeddedCompanion(args[1]); Console.WriteLine(count + " embedded companion checks passed."); return 0; }
            catch (Exception error) { Console.Error.WriteLine(error); return 1; }
        }
        if (args.Length == 2 && args[0] == "--browser-cold-start") return CheckBrowserColdStart(args[1]).GetAwaiter().GetResult();
        if (args.Length == 3 && args[0] == "--browser-cold-child") return CheckBrowserColdChild(args[1], args[2]);
        if (args.Length == 2 && args[0] == "--queue-restart-live") return CheckQueueRestartProcesses(args[1]);
        if (args.Length == 4 && args[0] == "--queue-restart-child") return CheckQueueRestartChild(args[1], args[2], args[3]);
        // Apply DPI compatibility before process startup, so native popup threads use it too.
        // A thread-only override mixes coordinate systems in WPF's native context menus.
        if (args.Contains("--dpi-unaware") && !args.Contains("--dpi-child"))
        {
            var start = new System.Diagnostics.ProcessStartInfo(Environment.ProcessPath)
            { UseShellExecute = false, CreateNoWindow = true, RedirectStandardOutput = true, RedirectStandardError = true };
            start.Environment["__COMPAT_LAYER"] = "DPIUNAWARE";
            foreach (string argument in args) start.ArgumentList.Add(argument);
            // Windows may consume/remove __COMPAT_LAYER before managed startup.
            start.ArgumentList.Add("--dpi-child");
            using var child = System.Diagnostics.Process.Start(start);
            var output = child.StandardOutput.BaseStream.CopyToAsync(Console.OpenStandardOutput());
            var error = child.StandardError.BaseStream.CopyToAsync(Console.OpenStandardError());
            child.WaitForExit();
            Task.WhenAll(output, error).GetAwaiter().GetResult();
            return child.ExitCode;
        }
        var app = new Application();
        app.Resources.MergedDictionaries.Add(new ResourceDictionary { Source = new Uri("pack://application:,,,/Vydrop;component/Themes/Controls.xaml") });
        string root = System.IO.Path.Combine(AppContext.BaseDirectory, "wpf-test-" + Guid.NewGuid().ToString("N"));
        System.IO.Directory.CreateDirectory(root);
        if (args.Contains("--library-queue") || args.Contains("--media-layout") || args.Contains("--filter-tabs")) PrepareLibraryQueue(root);
        Exception failure = null;
        var provider = new FakeProvider();
        var service = new DownloadService(provider, new EmptyStorage());
        var thumbnailLoader = new FixtureThumbnailLoader();
        var window = new MainWindow(service, new SettingsRepository(root), thumbnailLoader) { ShowActivated = !args.Contains("--motion") && !args.Contains("--manager") && !args.Contains("--workspace-flow") && !args.Contains("--brand-layout") && !args.Contains("--media-layout") };
        if (args.Contains("--contact") && args.Contains("--offscreen"))
        {
            window.ShowActivated = false;
            window.ShowInTaskbar = false;
            window.WindowStartupLocation = WindowStartupLocation.Manual;
            window.Left = window.Top = -32000;
        }
        if (args.Contains("--ci-layout")) window.Height = 704;
        window.ContentRendered += async (_, _) =>
        {
            try
            {
                var model = (MainViewModel)window.DataContext;
                await Task.Delay(100);
                window.UpdateLayout();
                Console.WriteLine("WPF test DPI scale: " + VisualTreeHelper.GetDpi(window).DpiScaleX);
                if (args.Contains("--dpi-unaware"))
                    Check(Math.Abs(VisualTreeHelper.GetDpi(window).DpiScaleX - 1) < .01, "Process compatibility tests actually use 100% scale");
                Check(window.Title == "Vydrop" && model.Url == "" && model.IsDark, "WPF starts with an English title, dark theme and empty URL");
                Check(MainViewModel.DescribeError(new InvalidOperationException("ERROR: [LinkedIn] 7517135049939525632: Unable to extract video")).Contains("Vydrop button") &&
                    MainViewModel.DescribeError(new System.Net.Http.HttpRequestException("Connection reset")).Contains("internet connection"),
                    "LinkedIn extraction failures explain the browser action while network failures retain connection guidance");
                Check(window.Width <= 1000 && window.MinWidth == 760 && window.ManagerContent.IsCompact && window.ManagerContent.DetailsColumn.Width.Value == 0, "The manager starts in a compact frame without an empty inspector and permits resizing");
                Check(window.Height <= window.CurrentWorkArea().Height && window.ActualHeight < 900, $"Native window fits content within the work area (height={window.Height}, actual={window.ActualHeight}, area={window.CurrentWorkArea().Height})");
                var captures = args.FirstOrDefault(arg => !arg.StartsWith("--", StringComparison.Ordinal)) ?? root;
                System.IO.Directory.CreateDirectory(captures);
                if (args.Contains("--media-layout"))
                {
                    await CheckMediaLayout(window, model, captures);
                    Console.WriteLine(count + " WPF media-layout checks passed.");
                    return;
                }
                if (args.Contains("--filter-tabs"))
                {
                    await CheckFilterTabs(window, model, captures);
                    Console.WriteLine(count + " WPF filter-tab checks passed.");
                    return;
                }
                if (args.Contains("--brand-layout"))
                {
                    await CheckBrandLayout(window, model, captures);
                    Console.WriteLine(count + " WPF brand-layout checks passed.");
                    return;
                }
                if (args.Contains("--motion-polish"))
                {
                    await CheckMotionPolish(window, model, captures);
                    Console.WriteLine(count + " WPF motion-polish checks passed.");
                    return;
                }
                if (args.Contains("--browser-playlists"))
                {
                    await CheckBrowserPlaylists(model, provider, root);
                    Console.WriteLine(count + " WPF browser-playlist checks passed.");
                    return;
                }
                if (args.Contains("--resume-progress"))
                {
                    await CheckResumeProgress(window, model, provider, root, captures);
                    Console.WriteLine(count + " WPF resume-progress checks passed.");
                    return;
                }
                if (args.Contains("--resume-workflows"))
                {
                    await CheckResumeWorkflows(model, provider, root);
                    Console.WriteLine(count + " WPF resume-workflow checks passed.");
                    return;
                }
                if (args.Contains("--setup-ui"))
                {
                    await CheckSetupWorkspaceUi(window, model, provider, root, captures);
                    Console.WriteLine(count + " WPF setup/workspace UI checks passed.");
                    return;
                }
                if (args.Contains("--download-workspace"))
                {
                    await CheckDownloadWorkspace(window, model, captures);
                    Console.WriteLine(count + " WPF download-workspace checks passed.");
                    return;
                }
                if (args.Contains("--download-settings"))
                {
                    await CheckDownloadSettings(window, model, root, captures);
                    Console.WriteLine(count + " WPF download-settings checks passed.");
                    return;
                }
                if (args.Contains("--workspace-flow"))
                {
                    await CheckManager(window, model, provider, root, captures);
                    await CheckBrowserAutostart(window, model, provider, root, captures);
                    await CheckRecentDownloads(window, model, captures);
                    Console.WriteLine(count + " WPF workspace-flow checks passed.");
                    return;
                }
                if (args.Contains("--library-queue"))
                {
                    await CheckLibraryQueue(window, model, provider, root, captures);
                    Console.WriteLine(count + " WPF library/queue checks passed.");
                    return;
                }
                if (args.Contains("--manager") || !args.Any(arg => arg.StartsWith("--", StringComparison.Ordinal)))
                {
                    await CheckManager(window, model, provider, root, captures);
                    Console.WriteLine(count + " WPF manager checks passed.");
                    return;
                }
                model.NewDownloadCommand.Execute(null);
                await Task.Delay(80);
                if (args.Contains("--ui-refinement"))
                {
                    await CheckUiRefinement(window, model, captures);
                    Console.WriteLine(count + " WPF UI-refinement checks passed.");
                    return;
                }
                if (args.Contains("--docs"))
                {
                    Check(Math.Abs(VisualTreeHelper.GetDpi(window).DpiScaleX - 1) < .01, "Documentation captures render at 100% scale");
                    await CaptureReleaseDocumentation(window, model, provider, thumbnailLoader, captures);
                    Console.WriteLine(count + " WPF documentation capture checks passed.");
                    return;
                }
                if (args.Contains("--output-details"))
                {
                    await CheckOutputDetails(window, model, provider, captures);
                    Console.WriteLine(count + " WPF output-detail checks passed.");
                    return;
                }
                if (args.Contains("--media-panel"))
                {
                    await CheckMediaPanel(window, model, provider, captures);
                    Console.WriteLine(count + " WPF media-panel checks passed.");
                    return;
                }
                if (args.Contains("--logo-preview"))
                {
                    await CaptureLogoPreview(window, model, captures);
                    return;
                }
                if (args.Contains("--download-shine-preview"))
                {
                    await CaptureLogoPreview(window, model, captures, true);
                    return;
                }
                if (args.Contains("--checking-feedback"))
                {
                    await CheckCheckingFeedback(window, model, provider, captures);
                    Console.WriteLine(count + " WPF checking-feedback checks passed.");
                    return;
                }
                if (args.Contains("--close-race"))
                {
                    await CheckCloseRace(root);
                    Console.WriteLine(count + " WPF close-race checks passed.");
                    return;
                }
                if (args.Contains("--system-theme"))
                {
                    await CheckSystemTheme(window, model, provider, captures);
                    Console.WriteLine(count + " WPF system-theme checks passed.");
                    return;
                }
                if (args.Contains("--store-setup"))
                {
                    await CheckStoreSetup(window, model, captures);
                    Console.WriteLine(count + " WPF store-setup checks passed.");
                    return;
                }
                if (args.Contains("--browser-setup"))
                {
                    await CheckBrowserSetup(window, model, captures);
                    Console.WriteLine(count + " WPF browser-setup checks passed.");
                    return;
                }
                if (args.Contains("--download-improvements-ui"))
                {
                    await CheckDownloadImprovements(window, model, provider, root, captures);
                    Console.WriteLine(count + " WPF download-improvement checks passed.");
                    return;
                }
                if (args.Contains("--performance"))
                {
                    await MeasurePlaylistPerformance(window, captures);
                    return;
                }
                if (args.Contains("--error-presentation"))
                {
                    CheckErrorPresentation();
                    Console.WriteLine(count + " WPF error-presentation checks passed.");
                    return;
                }
                if (args.Contains("--motion"))
                {
                    await CheckMotion(window, model, provider, captures);
                    Console.WriteLine(count + " WPF motion checks passed.");
                    return;
                }
                if (args.Contains("--output-picker"))
                {
                    await CheckOutputPicker(window, model, captures);
                    Console.WriteLine(count + " WPF output-picker checks passed.");
                    return;
                }
                if (args.Contains("--overlay-scroll"))
                {
                    await CheckOverlayScrolling(window, model, captures);
                    Console.WriteLine(count + " WPF overlay-scroll checks passed.");
                    return;
                }
                if (args.Contains("--dropdown-scroll"))
                {
                    await CheckDropdownScrolling(window, model, captures);
                    Console.WriteLine(count + " WPF dropdown-scroll checks passed.");
                    return;
                }
                if (args.Contains("--queue-window"))
                {
                    await CheckQueueWindow(window, model, provider, captures);
                    Console.WriteLine(count + " WPF queue-window checks passed.");
                    return;
                }
                if (args.Contains("--history"))
                {
                    await CheckRecentDownloads(window, model, captures);
                    await CheckHorizontalScrolling(window, captures);
                    Console.WriteLine(count + " WPF history/scrolling checks passed.");
                    return;
                }
                if (args.Contains("--palette"))
                {
                    await CheckPalette(window, model, captures);
                    Console.WriteLine(count + " WPF palette checks passed.");
                    return;
                }
                if (args.Contains("--footer"))
                {
                    await CheckContactLinks(window, model, captures);
                    await CheckWindowLayout(window, model, provider, thumbnailLoader, captures);
                    Console.WriteLine(count + " WPF contact/layout checks passed.");
                    return;
                }
                if (args.Contains("--contact"))
                {
                    await CheckContactLinks(window, model, captures);
                    Console.WriteLine(count + " WPF contact checks passed.");
                    return;
                }
                if (args.Contains("--window-layout"))
                {
                    await CheckWindowLayout(window, model, provider, thumbnailLoader, captures);
                    await MaximizeChecks(window, model, captures);
                    Console.WriteLine(count + " WPF window-layout checks passed.");
                    return;
                }
                if (args.Contains("--header"))
                {
                    await CheckHeader(window, model, captures);
                    Console.WriteLine(count + " WPF header checks passed.");
                    return;
                }
                if (args.Contains("--options-modal"))
                {
                    await CheckOutputOptionsModal(window, model, provider, captures);
                    Console.WriteLine(count + " WPF options-modal checks passed.");
                    return;
                }
                if (args.Contains("--maintenance"))
                {
                    await CheckDownloaderMaintenance(window, model, provider, captures);
                    Console.WriteLine(count + " WPF maintenance checks passed.");
                    return;
                }
                if (args.Contains("--redesign"))
                {
                    await CheckRedesign(window, model, provider, thumbnailLoader, captures);
                    Console.WriteLine(count + " WPF redesign checks passed.");
                    return;
                }
                if (args.Contains("--audio-popup"))
                {
                    window.Width = 820;
                    model.Audio = true;
                    model.Url = "https://youtu.be/jNQXAC9IVRw";
                    await Task.Delay(850);
                    await QualityPopupChecks.Run(window, model, captures, Check);
                    Console.WriteLine(count + " WPF audio-popup checks passed.");
                    return;
                }
                foreach (string language in new[]
                {
                    "en",
                    "ar"
                })
                    foreach (bool dark in new[]
                    {
                        true,
                        false
                    })
                    {
                        if (model.IsArabic != (language == "ar"))
                            model.SelectLanguageCommand.Execute(model.IsArabic ? "en" : "ar");
                        if (model.IsDark != dark)
                            model.ThemeCommand.Execute(null);
                        await window.Dispatcher.InvokeAsync(() => { }, System.Windows.Threading.DispatcherPriority.Loaded);
                        await Task.Delay(30);
                        window.UpdateLayout();
                        var field = (TextBox)WpfTree.Find(window, "LinkInput");
                        Check(field.FlowDirection == FlowDirection.LeftToRight && window.FlowDirection == FlowDirection.LeftToRight, "URL editor and branding shell retain physical LTR in " + language);
                        Check(model.ContentDirection == (language == "ar" ? FlowDirection.RightToLeft : FlowDirection.LeftToRight), "Task content direction follows " + language);
                        var placeholder = (TextBlock)WpfTree.Find(window, "LinkPlaceholder");
                        field.Focus();
                        field.CaretIndex = 0;
                        window.UpdateLayout();
                        var caret = field.GetRectFromCharacterIndex(0);
                        var hintBounds = placeholder.TransformToVisual(field).TransformBounds(new Rect(placeholder.RenderSize));
                        Check(!caret.IsEmpty && Math.Abs(caret.Left - hintBounds.Left) <= 1 &&
                            placeholder.Visibility == Visibility.Visible && placeholder.FlowDirection == model.ContentDirection,
                            "Empty-link caret and placeholder use the same text inset in " + language + (dark ? " dark" : " light") +
                            $" (caret={caret}, hint={hintBounds}, visibility={placeholder.Visibility}, direction={placeholder.FlowDirection})");
                        Capture(window, System.IO.Path.Combine(captures, "placeholder-" + language + (dark ? "-dark" : "-light") + ".png"));
                        field.Text = "h";
                        field.CaretIndex = 1;
                        window.UpdateLayout();
                        await window.Dispatcher.InvokeAsync(() => { }, System.Windows.Threading.DispatcherPriority.Render);
                        var firstCharacter = field.GetRectFromCharacterIndex(0);
                        Check(placeholder.Visibility == Visibility.Collapsed && model.Url == "h" && field.CaretIndex == 1 &&
                            Math.Abs(firstCharacter.Left - caret.Left) <= 1,
                            "Typing replaces the hint without moving the text origin in " + language + (dark ? " dark" : " light"));
                        Capture(window, System.IO.Path.Combine(captures, "typed-" + language + (dark ? "-dark" : "-light") + ".png"));
                        field.Clear();
                        window.UpdateLayout();
                        Check(placeholder.Visibility == Visibility.Visible && model.Url == "",
                            "Clearing restores the localized hint in " + language + (dark ? " dark" : " light"));
                        Capture(window, System.IO.Path.Combine(captures, language + (dark ? "-dark" : "-light") + ".png"));
                    }

                await CheckPalette(window, model, captures);
                await CheckRecentDownloads(window, model, captures);
                await CheckHorizontalScrolling(window, captures);
                await CheckOverlayScrolling(window, model, captures);
                await CheckWindowLayout(window, model, provider, thumbnailLoader, captures);
                await CheckContactLinks(window, model, captures);
                await CheckHeader(window, model, captures);
                await CheckOutputPicker(window, model, captures);
                await CheckDropdownScrolling(window, model, captures);
                await CheckOutputOptionsModal(window, model, provider, captures);
                await CheckRedesign(window, model, provider, thumbnailLoader, captures);
                await CheckMediaPanel(window, model, provider, captures);
                await CheckOutputDetails(window, model, provider, captures);
                // Run --motion in its own process so earlier popup/focus fixtures cannot affect animation captures.
                await MaximizeChecks(window, model, captures);
                window.Width = 820;
                await Task.Delay(50);
                window.UpdateLayout();
                var quality = (ComboBox)WpfTree.Find(window, "QualityInput");
                Check(quality.ActualWidth > 140 && quality.ActualHeight >= 44, "Quality control remains usable at minimum width");
                model.Url = "https://youtu.be/jNQXAC9IVRw";
                await Task.Delay(800);
                for (int wait = 0; wait < 20 && !model.CanDownload; wait++) await Task.Delay(100);
                Check(model.CanDownload && model.Qualities.Count == 2 && model.SelectedQuality.Height == 720,
                    $"Automatic inspection offers actual qualities and recommends 720p (ready={model.CanDownload}, audio={model.Audio}, count={model.Qualities.Count}, height={model.SelectedQuality?.Height}, status={model.StatusHeading})");
                model.Audio = true;
                Check(model.Qualities.Any(q => q.Bitrate == 192) && model.Qualities.Any(q => q.Bitrate == 320), "MP3 encoding choices survive the WPF port");
                await QualityPopupChecks.Run(window, model, captures, Check);
                await CheckDownloaderMaintenance(window, model, provider, captures);
                await Task.Delay(180);
                window.UpdateLayout();
                Capture(window, System.IO.Path.Combine(captures, "minimum-audio.png"));
                model.WholePlaylist = false;
                model.Audio = false;
                var task = model.DownloadCommand.ExecuteAsync(null);
                await Task.Delay(80);
                model.CancelCommand.Execute(null);
                await task;
                Check(model.IsIdle && model.Url.Length > 0, "Confirmed cancellation restores command availability and preserves the link");
                model.Url = "https://www.youtube.com/playlist?list=PLFixture";
                await Task.Delay(800);
                Check(model.HasPlaylist && model.WholePlaylist && model.Qualities.Any(q => q.Height == 1080), "Playlist-only input expands scope and offers maximum-quality choices");
                await Task.Delay(50);
                window.UpdateLayout();
                Capture(window, System.IO.Path.Combine(captures, "expanded-work-area.png"));
                var monitor = new MonitorInformation { Size = Marshal.SizeOf<MonitorInformation>() };
                var nativeHandle = new WindowInteropHelper(window).Handle;
                bool hasMonitor = GetMonitorInfo(MonitorFromWindow(nativeHandle, 2), ref monitor);
                bool hasBounds = GetWindowRect(nativeHandle, out var nativeBounds);
                Check(hasMonitor && hasBounds && nativeBounds.Top >= monitor.Work.Top - 8 &&
                    nativeBounds.Bottom <= monitor.Work.Bottom + 8 &&
                    nativeBounds.Bottom - nativeBounds.Top <= monitor.Work.Bottom - monitor.Work.Top + 16,
                    "Expanded playlist/status content stays within its native monitor work area" +
                    $" (actual={window.ActualHeight}, requested={window.Height}, primaryArea={SystemParameters.WorkArea.Height}, " +
                    $"nativeTop={nativeBounds.Top}, nativeBottom={nativeBounds.Bottom}, workTop={monitor.Work.Top}, workBottom={monitor.Work.Bottom})");
                model.Folder = System.IO.Path.Combine(root, "missing-folder");
                model.OpenFolderCommand.Execute(null);
                Check(model.NoticeVisible, "Folder failure shows an in-client notice");
                await Task.Delay(60);
                window.UpdateLayout();
                Capture(window, System.IO.Path.Combine(captures, "playlist-notice.png"));
                var notice = (FrameworkElement)WpfTree.Find(window, "Notice");
                var page = (FrameworkElement)WpfTree.Find(window, "Root");
                var position = notice.TranslatePoint(new Point(), page);
                var bounds = notice.TransformToAncestor(page).TransformBounds(new Rect(0, 0, notice.ActualWidth, notice.ActualHeight));
                Check(bounds.Left >= 0 && bounds.Top >= 0 && bounds.Right <= page.ActualWidth + 1 && bounds.Bottom <= page.ActualHeight + 1, "Transient notice remains inside client borders");
                var viewport = (ScrollViewer)WpfTree.Find(window, "Viewport");
                foreach (string language in new[] { "en", "ar" })
                {
                    if (model.IsArabic != (language == "ar")) model.SelectLanguageCommand.Execute(model.IsArabic ? "en" : "ar");
                    foreach (bool dark in new[] { true, false })
                    {
                        if (model.IsDark != dark) model.ThemeCommand.Execute(null);
                        await window.Dispatcher.InvokeAsync(() => { }, System.Windows.Threading.DispatcherPriority.Loaded);
                        // Keep the expanded fixture scrolled, independently of language-specific line heights.
                        window.Height = 540;
                        viewport.MaxHeight = double.PositiveInfinity;
                        window.UpdateLayout();
                        var bar = (ScrollBar)viewport.Template.FindName("PART_VerticalScrollBar", viewport);
                        var track = (Track)bar.Template.FindName("PART_Track", bar);
                        var body = (FrameworkElement)WpfTree.Find(window, "FormContent");
                        var barBounds = bar.TransformToAncestor(page).TransformBounds(new Rect(0, 0, bar.ActualWidth, bar.ActualHeight));
                        var bodyBounds = body.TransformToAncestor(page).TransformBounds(new Rect(0, 0, body.ActualWidth, body.ActualHeight));
                        Capture(window, System.IO.Path.Combine(captures, "scroll-" + language + (dark ? "-dark" : "-light") + ".png"));
                        Check(bar.Visibility == Visibility.Visible && Math.Abs(bar.ActualWidth - 16) < 1 && track.Thumb.ActualHeight < track.ActualHeight &&
                            Math.Abs(body.ActualWidth - viewport.ActualWidth) < 1,
                            "Scrollbar overlays a full-width body with a proportional thumb in " + language + (dark ? " dark" : " light") +
                            $" (visibility={bar.Visibility}, width={bar.ActualWidth}, thumb={track.Thumb.ActualHeight}, track={track.ActualHeight}, bar={barBounds}, content={bodyBounds})");
                        viewport.ScrollToTop();
                        window.UpdateLayout();
                        var presenter = (FrameworkElement)viewport.Template.FindName("PART_ScrollContentPresenter", viewport);
                        var input = (FrameworkElement)WpfTree.Find(window, "LinkInput");
                        var inputBounds = input.TransformToAncestor(presenter).TransformBounds(new Rect(input.RenderSize));
                        Check(inputBounds.Left >= -0.5 && inputBounds.Right <= presenter.ActualWidth + .5,
                            "The full input border remains inside the scroll viewport in " + language + (dark ? " dark" : " light"));
                        Capture(window, System.IO.Path.Combine(captures, "scroll-" + language + (dark ? "-dark" : "-light") + ".png"));
                    }
                }
                viewport.PageDown();
                window.UpdateLayout();
                var activeBar = (ScrollBar)viewport.Template.FindName("PART_VerticalScrollBar", viewport);
                Check(viewport.VerticalOffset > 0 && Math.Abs(activeBar.Value - viewport.VerticalOffset) < 1, "Paging scrolls content and keeps the scrollbar value synchronized");
                viewport.ScrollToEnd();
                window.UpdateLayout();
                Check(Math.Abs(viewport.VerticalOffset - viewport.ScrollableHeight) < 1, "The end of the workspace is reachable through the refined scrollbar");
                Capture(window, System.IO.Path.Combine(captures, "scroll-end.png"));
                await Task.Delay(5200);
                Check(!model.NoticeVisible, "Transient notices disappear after five seconds");
                await CheckQueueWindow(window, model, provider, captures);
                Console.WriteLine(count + " WPF checks passed.");
            }
            catch (Exception ex)
            {
                failure = ex;
                Console.Error.WriteLine("UI test failure: " + ex);
            }
            finally
            {
                window.Close();
            }
        };
        app.Run(window);
        if (failure != null)
        {
            Console.Error.WriteLine(failure);
            return 1;
        }

        return 0;
    }

    private static void Capture(FrameworkElement view, string file) => Capture(Window.GetWindow(view), file);

    private static void Capture(Window window, string file, bool transitionFrame = false)
    {
        var main = window as MainWindow ?? window.Owner as MainWindow;
        if (!transitionFrame && main != null)
        {
            var deadline = System.Diagnostics.Stopwatch.StartNew();
            while (main.ThemeTransition.IsTransitioning && deadline.Elapsed < TimeSpan.FromSeconds(3))
            {
                var frame = new System.Windows.Threading.DispatcherFrame();
                var timer = new System.Windows.Threading.DispatcherTimer(System.Windows.Threading.DispatcherPriority.Background)
                { Interval = TimeSpan.FromMilliseconds(16) };
                timer.Tick += (_, _) => { timer.Stop(); frame.Continue = false; };
                timer.Start();
                System.Windows.Threading.Dispatcher.PushFrame(frame);
            }
            Check(!main.ThemeTransition.IsTransitioning, "Static capture waits for the settled palette: " + System.IO.Path.GetFileName(file));
            window.UpdateLayout();
        }
        var dpi = VisualTreeHelper.GetDpi(window);
        GetClientRect(new WindowInteropHelper(window).Handle, out var client);
        var bitmap = new RenderTargetBitmap(client.Right - client.Left, client.Bottom - client.Top, dpi.PixelsPerInchX, dpi.PixelsPerInchY, PixelFormats.Pbgra32);
        bitmap.Render(window);
        var png = new PngBitmapEncoder();
        png.Frames.Add(BitmapFrame.Create(bitmap));
        using var output = System.IO.File.Create(file);
        png.Save(output);
    }

    private static async Task MaximizeChecks(Window window, MainViewModel model, string captures)
    {
        double normalWidth = window.Width;
        double normalHeight = window.Height;
        window.WindowState = WindowState.Maximized;
        await Task.Delay(120);
        var handle = new WindowInteropHelper(window).Handle;
        var info = new MonitorInformation { Size = Marshal.SizeOf<MonitorInformation>() };
        Check(GetMonitorInfo(MonitorFromWindow(handle, 2), ref info), "The native monitor work area is available for maximization checks");
        foreach (string language in new[] { "en", "ar" })
            foreach (bool dark in new[] { true, false })
            {
                if (model.IsArabic != (language == "ar")) model.SelectLanguageCommand.Execute(model.IsArabic ? "en" : "ar");
                if (model.IsDark != dark) model.ThemeCommand.Execute(null);
                await window.Dispatcher.InvokeAsync(() => { }, System.Windows.Threading.DispatcherPriority.Loaded);
                window.UpdateLayout();
                GetWindowRect(handle, out var bounds);
                Check(window.WindowState == WindowState.Maximized && double.IsPositiveInfinity(window.MaxHeight) &&
                    bounds.Left <= info.Work.Left + 1 && bounds.Top <= info.Work.Top + 1 && bounds.Right >= info.Work.Right - 1 && bounds.Bottom >= info.Work.Bottom - 1,
                    "Maximization fills the native work area in " + language + (dark ? " dark" : " light"));
                var root = (FrameworkElement)WpfTree.Find(window, "Root");
                var viewport = (ScrollViewer)WpfTree.Find(window, "Viewport");
                var navigation = (FrameworkElement)WpfTree.Find(window, "NavigationSurface");
                // Small desktops can require scrolling even when the window is maximized.
                viewport.ScrollToEnd();
                window.UpdateLayout();
                var navigationBounds = navigation.TransformToAncestor(root).TransformBounds(new Rect(navigation.RenderSize));
                double center = root.PointToScreen(new Point(root.ActualWidth / 2, 0)).X;
                Check(root.ActualWidth >= window.MinWidth - 1 && Math.Abs(center - (info.Work.Left + info.Work.Right) / 2.0) <= 2 &&
                    navigationBounds.Top >= -1 && navigationBounds.Bottom <= ((FrameworkElement)WpfTree.Find(window, "WorkspaceViewport")).TranslatePoint(new Point(), root).Y + 2,
                    "The workspace fills the window and keeps top navigation outside the scrolling task" +
                    $" (navigationBottom={navigationBounds.Bottom}, viewportHeight={viewport.ActualHeight}, scrollableHeight={viewport.ScrollableHeight})");
                viewport.ScrollToTop();
                window.UpdateLayout();
                Capture(window, System.IO.Path.Combine(captures, "maximized-" + language + (dark ? "-dark" : "-light") + ".png"));
            }
        window.WindowState = WindowState.Normal;
        await Task.Delay(100);
        window.UpdateLayout();
        var page = (FrameworkElement)WpfTree.Find(window, "FormContent");
        GetWindowRect(handle, out var restoredBounds);
        Check(Math.Abs(window.Width - normalWidth) <= 1 && Math.Abs(window.Height - normalHeight) <= 1 &&
            Math.Abs(page.MinHeight - ((ScrollViewer)WpfTree.Find(window, "Viewport")).ViewportHeight) <= 1 &&
            restoredBounds.Top >= info.Work.Top - 8 && restoredBounds.Bottom <= info.Work.Bottom + 8,
            $"Restoring preserves the chosen window size without inheriting the maximized height (state={window.WindowState}, width={window.Width}, height={window.ActualHeight}, pageMin={page.MinHeight})");
        Capture(window, System.IO.Path.Combine(captures, "restored.png"));
        window.WindowState = WindowState.Minimized;
        await Task.Delay(60);
        Check(Math.Abs(window.RestoreBounds.Width - normalWidth) <= 1, "Minimizing preserves the normal restore width");
        window.WindowState = WindowState.Normal;
        await Task.Delay(100);
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct NativeBounds { public int Left, Top, Right, Bottom; }
    [StructLayout(LayoutKind.Sequential)]
    private struct MonitorInformation { public int Size; public NativeBounds Monitor, Work; public uint Flags; }
    [DllImport("user32.dll")]
    private static extern bool GetClientRect(IntPtr window, out NativeBounds bounds);
    [DllImport("user32.dll")]
    private static extern bool GetWindowRect(IntPtr window, out NativeBounds bounds);
    [DllImport("user32.dll")]
    private static extern IntPtr MonitorFromWindow(IntPtr window, uint flags);
    [DllImport("user32.dll", CharSet = CharSet.Auto)]
    private static extern bool GetMonitorInfo(IntPtr monitor, ref MonitorInformation info);

    private sealed class EmptyStorage : IPlaylistStorage
    {
        public PlaylistSession Open(DownloadOptions options) => new()
        {
            Folder = options.Folder,
            Completed = new(),
            Save = () =>
            {
            }
        };
        public bool IsCompleted(string folder, string file, DownloadOptions options, bool requireCaptions = false) => true;
    }

    private sealed class FakeProvider : IMediaProvider, IMediaMaintenance
    {
        public string Id => "youtube";
        public bool IsReady => true;
        public string ThumbnailAddress = "https://example.test/thumbnail.png";
        public string VideoTitle = "Local UI fixture";
        public string VideoUploader = "Local test fixture";
        public double VideoDuration = 504;
        public AudioSourceInfo SourceAudio = new("pcm_s16le", 1536, true);
        public bool WebMSupported = true;
        public DownloadOptions LastRequest;
        public int DownloadDelayMilliseconds = 10000;
        public Func<DownloadOptions, CancellationToken, IProgress<DownloadProgress>, DownloadResult> DownloadHandler;
        public int DownloadCalls;
        public int PlaylistInspections;
        public bool FailDispose;
        public List<CaptionChoice> CaptionTracks = new();
        public Action<CancellationToken> InspectionHook;
        public Func<IProgress<DownloadProgress>, CancellationToken, Task<MediaToolUpdateResult>> MaintenanceHandler;
        public Task<MediaToolUpdateResult> RefreshToolsAsync(IProgress<DownloadProgress> progress, CancellationToken token) => MaintenanceHandler(progress, token);

        public Task EnsureReadyAsync(IProgress<DownloadProgress> progress, CancellationToken token) => Task.CompletedTask;
        public string Normalize(string url, bool playlist) => VideoLink.Normalize(url, playlist);
        public MediaTargets ResolveTargets(string input)
        {
            var link = VideoLink.Parse(input);
            return new(link.VideoUrl, link.PlaylistUrl);
        }

        public VideoInfo Inspect(string url, CancellationToken token, IProgress<DownloadProgress> progress = null)
        {
            InspectionHook?.Invoke(token);
            return new()
            {
                Title = VideoTitle,
                Uploader = VideoUploader,
                Duration = VideoDuration,
                ThumbnailUrl = ThumbnailAddress,
                Captions = CaptionTracks,
                HasAudio = true,
                AudioSource = SourceAudio,
                AlternativeQualities = new()
                {
                    [VideoContainer.Mkv] = new() { new() { Resolution = 720, SelectionKey = "mkv-hd" } },
                    [VideoContainer.WebM] = WebMSupported ? new() { new() { Resolution = 720, SelectionKey = "webm-hd" } } : new()
                },
                Qualities = new()
                {
                    new()
                    {
                        Resolution = 720,
                        SelectionKey = "hd"
                    },
                    new()
                    {
                        Resolution = 480,
                        SelectionKey = "sd"
                    }
                }
            };
        }
        public PlaylistInfo InspectPlaylist(string url, CancellationToken token, IProgress<DownloadProgress> progress = null)
        {
            PlaylistInspections++;
            return new()
        {
            Id = VideoLink.Parse(url).PlaylistId,
            Url = url,
            IsMix = VideoLink.Parse(url).IsMix,
            ThumbnailUrl = ThumbnailAddress,
            Title = "Local playlist fixture",
            Entries = new()
            {
                new()
                {
                    Id = "jNQXAC9IVRw",
                    MediaUrl = "https://www.youtube.com/watch?v=jNQXAC9IVRw",
                    Title = "Local fixture"
                }
            }
        };
        }
        public DownloadResult DownloadItem(DownloadOptions options, CancellationToken token, IProgress<DownloadProgress> progress = null)
        {
            DownloadCalls++;
            LastRequest = options.Snapshot();
            if (DownloadHandler != null) return DownloadHandler(options, token, progress);
            progress?.Report(new DownloadProgress { Stage = "Downloading", Detail = "Local fixture only", Percent = 20 });
            token.WaitHandle.WaitOne(DownloadDelayMilliseconds);
            token.ThrowIfCancellationRequested();
            return new()
            {
                FilePath = System.IO.Path.Combine(options.Folder, "fixture.mp4")
            };
        }

        public void Cancel()
        {
        }

        public void Dispose()
        {
            if (FailDispose)
            {
                FailDispose = false;
                throw new System.IO.IOException("Fixture shutdown failed.");
            }
        }
    }
}
