using System.Windows;
using System.Windows.Automation;
using System.Windows.Automation.Peers;
using System.Windows.Automation.Provider;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using YouTubeDownloader;

internal static partial class Program
{
    private static async Task CheckBrandLayout(MainWindow window, MainViewModel model, string captures)
    {
        MotionPreferences.SetTestOverride(false);
        try
        {
            foreach (string language in new[] { "en", "ar" }) foreach (bool dark in new[] { false, true }) foreach (double width in new[] { window.MinWidth, 1280d })
            {
                model.SelectLanguageCommand.Execute(language); if (model.IsDark != dark) model.ThemeCommand.Execute(null);
                window.Width = width; await Task.Delay(250); window.UpdateLayout();
                var navigation = window.ManagerContent.NavigationSurface;
                var brand = (FrameworkElement)WpfTree.Find(window, "BrandWordmark");
                var header = window.HeaderContent;
                Rect HeaderBounds(FrameworkElement element) => element.TransformToAncestor(header).TransformBounds(new Rect(element.RenderSize));
                var bounds = HeaderBounds(brand);
                var actions = HeaderBounds(header.HeaderActions);
                Check(bounds.Left >= 0 && bounds.Right <= header.ActualWidth && !bounds.IntersectsWith(actions) && brand.FlowDirection == FlowDirection.LeftToRight,
                    $"The complete logo fits the header without mirroring or overlapping its actions: {language}/{dark}/{width}");
                Check(header.BrandFold.Fill is LinearGradientBrush && header.BrandRibbon.Fill is LinearGradientBrush &&
                    ReferenceEquals(header.BrandLetters.Fill, header.FindResource("NavigationInk")),
                    "The folded V retains both gradients and the lettering uses the current navigation color");
                var languageButton = HeaderBounds(header.LanguageButton);
                var themeButton = HeaderBounds(header.ThemeButton);
                bool arabic = language == "ar";
                double edge = arabic ? actions.Left - header.HeaderFrame.Padding.Left : header.ActualWidth - header.HeaderFrame.Padding.Right - actions.Right;
                Check(Math.Abs(edge) <= 1 && (arabic ? themeButton.Right <= languageButton.Left : languageButton.Right <= themeButton.Left),
                    $"Header controls occupy the outer edge in the correct physical order: {language}/{dark}/{width} (actions={actions}, language={languageButton}, theme={themeButton})");
                var manager = window.ManagerContent;
                var navigationButtons = Descendants<System.Windows.Controls.Primitives.ToggleButton>(navigation).ToArray();
                Check(navigationButtons.Length == 5 && navigationButtons.All(button => button.Template.FindName("NavigationGlyph", button) is System.Windows.Shapes.Path { Width: 18, Height: 18 } && button.ActualHeight >= 44),
                    "All five navigation actions retain small icons and full click areas");
                Check(manager.NavigationViewport.ScrollableHeight == 0 && manager.NavigationViewport.ScrollableWidth == 0 &&
                    navigation.TranslatePoint(new Point(0, navigation.ActualHeight), manager).Y <= manager.WorkspaceViewport.TranslatePoint(new Point(), manager).Y + 1,
                    "Navigation shares the logo toolbar and keeps every action visible without scrolling");
                Capture(window, System.IO.Path.Combine(captures, $"logo-{language}-{dark}-{width}.png"));
            }
            window.Width = window.MinWidth; window.Height = window.MinHeight;
            await Task.Delay(120); window.UpdateLayout();
            var compact = window.ManagerContent;
            Check(Descendants<System.Windows.Controls.Primitives.ToggleButton>(compact.NavigationSurface).All(button => button.ActualHeight >= 44),
                "Short windows retain full-size horizontal navigation actions");
            compact.SettingsButton.BringIntoView(); await Task.Delay(80); window.UpdateLayout();
            var settings = compact.SettingsButton.TransformToAncestor(compact.NavigationViewport).TransformBounds(new Rect(compact.SettingsButton.RenderSize));
            Check(settings.Top >= -1 && settings.Bottom <= compact.NavigationViewport.ActualHeight + 1 && compact.SettingsButton.IsEnabled,
                "Settings remains fully reachable at the minimum window height");
            Capture(window, System.IO.Path.Combine(captures, "top-navigation-short-window.png"));
        }
        finally { MotionPreferences.SetTestOverride(null); }
    }

    private static async Task CheckHeader(Window owner, MainViewModel model, string captures)
    {
        var window = (MainWindow)owner;
        var header = window.HeaderContent;
        var language = header.LanguageButton;
        MotionPreferences.SetTestOverride(false);
        try
        {
            model.NewDownloadCommand.Execute(null); model.Url = "https://youtu.be/jNQXAC9IVRw";
            await WaitFor(() => model.CanDownload, "The header fixture uses an inspected video");
            model.Audio = true;
            var quality = model.SelectedQuality;
            var folder = model.Folder;
            foreach (bool arabic in new[] { false, true }) foreach (bool dark in new[] { false, true }) foreach (double width in new[] { window.MinWidth, 1280d })
            {
                model.SelectLanguageCommand.Execute(arabic ? "ar" : "en"); if (model.IsDark != dark) model.ThemeCommand.Execute(null);
                window.Width = width; await Task.Delay(80); window.UpdateLayout();
                Rect Bounds(FrameworkElement element) => element.TransformToAncestor(window).TransformBounds(new Rect(element.RenderSize));
                var before = Bounds(language);
                var brand = (FrameworkElement)WpfTree.Find(window, "BrandWordmark");
                Check(language.ContextMenu == null && ReferenceEquals(language.Command, model.ToggleLanguageCommand) && language.IsEnabled,
                    "Language is a direct button with no dropdown or detached popup");
                Check(Descendants<TextBlock>(language).Single().Text == (arabic ? "English" : "العربية") && AutomationProperties.GetName(language) == model.LanguageAction,
                    "The button names the destination language and exposes a localized accessible action");
                Check(before.Left >= 0 && before.Right <= window.ActualWidth && Math.Abs(before.Width - 106) <= 1 && Bounds(brand).Left >= 0 && Bounds(brand).Right <= window.ActualWidth && !Bounds(brand).IntersectsWith(Bounds(header.HeaderActions)),
                    "Header controls and branding fit the compact and wide layouts in both directions");
                language.Focus();
                ((IInvokeProvider)new ButtonAutomationPeer(language).GetPattern(PatternInterface.Invoke)).Invoke();
                await WaitFor(() => model.IsArabic != arabic, "One invocation switches the app language");
                await Task.Delay(50); window.UpdateLayout();
                Check(model.SelectedQuality.Key == quality.Key && model.SelectedQuality.Bitrate == quality.Bitrate && model.Folder == folder && model.HasMediaPreview && language.IsKeyboardFocusWithin,
                    "Switching language preserves the chosen output, folder, preview and keyboard focus");
                Check(language.ActualWidth == before.Width && language.ContextMenu == null, "Switching label and script does not resize the button or open a popup");
                Capture(window, System.IO.Path.Combine(captures, $"language-button-{arabic}-{dark}-{width}.png"));
                foreach (var routed in new[] { Keyboard.KeyDownEvent, Keyboard.KeyUpEvent })
                    language.RaiseEvent(new KeyEventArgs(Keyboard.PrimaryDevice, PresentationSource.FromVisual(language), Environment.TickCount, Key.Space) { RoutedEvent = routed });
                await WaitFor(() => model.IsArabic == arabic, "Space operates the same language button from the keyboard");
            }
            var release = new TaskCompletionSource(TaskCreationOptions.RunContinuationsAsynchronously);
            var job = model.Queue.Add(new DownloadOptions { Url = "https://example.com/busy" });
            var active = model.Queue.RunJobAsync(job.Id, async (_, _, _) => { await release.Task; return new DownloadResult { Cancelled = true }; });
            try
            {
                bool previous = model.IsArabic;
                var output = job.Options;
                Check(model.ToggleLanguageCommand.CanExecute(null) && language.IsEnabled, "Language switching remains available during downloads");
                model.ToggleLanguageCommand.Execute(null);
                var current = job.Options;
                Check(model.IsArabic != previous && model.Queue.IsRunning && !active.IsCompleted &&
                    current.JobId == output.JobId && current.Url == output.Url && current.Folder == output.Folder &&
                    current.Audio == output.Audio && current.Height == output.Height && current.VideoContainer == output.VideoContainer &&
                    current.AudioBitrate == output.AudioBitrate && current.AudioEncoding == output.AudioEncoding,
                    "Changing the header language preserves the active download and its output options");
            }
            finally { release.SetResult(); await active; model.Queue.Remove(job.Id); }
            Check(model.ToggleLanguageCommand.CanExecute(null) && language.IsEnabled, "The language action remains available after the operation ends");
            using var iconStream = Application.GetResourceStream(new Uri("pack://application:,,,/Vydrop;component/Assets/app.ico")).Stream;
            var frames = new IconBitmapDecoder(iconStream, BitmapCreateOptions.PreservePixelFormat, BitmapCacheOption.OnLoad).Frames;
            Check(frames.Select(frame => frame.PixelWidth).SequenceEqual(new[] { 16, 24, 32, 48, 64, 128, 256 }),
                "The app icon contains seven native sizes instead of a stretched small bitmap");
            using var logoStream = typeof(Program).Assembly.GetManifestResourceStream("Vydrop.Tests.HeaderLogo");
            var logo = new FormatConvertedBitmap(BitmapFrame.Create(logoStream), PixelFormats.Bgra32, null, 0);
            Check(logo.PixelWidth == 512 && logo.PixelHeight == 512, "The icon reference is 512 pixels square");
            byte[] pixels = new byte[logo.PixelWidth * logo.PixelHeight * 4];
            logo.CopyPixels(pixels, logo.PixelWidth * 4, 0);
            Color Pixel(int x, int y)
            {
                int i = (y * logo.PixelWidth + x) * 4;
                return Color.FromArgb(pixels[i + 3], pixels[i + 2], pixels[i + 1], pixels[i]);
            }
            Check(Pixel(0, 0).A == 0 && Pixel(511, 0).A == 0 && Pixel(0, 511).A == 0 && Pixel(511, 511).A == 0 &&
                Pixel(256, 130) is { A: 255, R: < 50, G: < 55, B: < 70 },
                "The icon has transparent corners and a charcoal surface between the arms of the V");
            var fold = Pixel(158, 200);
            var shadow = Pixel(188, 268);
            var ribbon = Pixel(345, 180);
            Check(fold is { A: 255, R: > 190, G: < 80, B: < 110 } && shadow.R > 140 && shadow.R < fold.R &&
                ribbon is { A: 255, R: > 240, G: < 130, B: < 140 } && Pixel(248, 349) is { A: 255, R: > 210, G: < 85, B: < 100 },
                "The red fold darkens toward the center and the brighter ribbon curves around the base");
            foreach (string key in new[] { "LanguagesIcon", "LibraryIcon", "VideoIcon" })
            {
                var bounds = ((Geometry)Application.Current.Resources[key]).Bounds;
                Check(bounds.Left >= 0 && bounds.Top >= 0 && bounds.Right <= 24 && bounds.Bottom <= 24, "Icon geometry retains the pinned 24-unit coordinate system: " + key);
            }
        }
        finally { model.Url = ""; model.SelectLanguageCommand.Execute("en"); MotionPreferences.SetTestOverride(null); }
    }
}
