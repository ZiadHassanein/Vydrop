using System.IO;
using System.Windows;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using System.Windows.Threading;
using YouTubeDownloader;

internal static partial class Program
{
    private static void CaptureReleaseScreenshots(string folder)
    {
        var app = new Application { ShutdownMode = ShutdownMode.OnExplicitShutdown };
        SynchronizationContext.SetSynchronizationContext(new DispatcherSynchronizationContext());
        app.Resources.MergedDictionaries.Add(new ResourceDictionary
        { Source = new Uri("pack://application:,,,/Vydrop;component/Themes/Controls.xaml") });
        MotionPreferences.SetTestOverride(false);
        Directory.CreateDirectory(folder);
        string state = Path.Combine(AppContext.BaseDirectory, "release-captures-" + Guid.NewGuid().ToString("N"));
        Directory.CreateDirectory(state); PrepareLibraryQueue(state);
        var storage = new LocalQueueStorage(state); var samples = storage.Load();
        int videoNumber = 0;
        foreach (var sample in samples.Jobs)
        {
            string artwork = sample.Options.Audio ? "audio" : sample.State == QueueState.Completed ? "coast" : "summit";
            if (sample.State == QueueState.Completed)
            {
                if (!sample.Options.Audio && ++videoNumber == 2) artwork = "summit";
                sample.Title = artwork switch
                {
                    "audio" => "Evening notes · Piano session",
                    "coast" => "A walk along the coast",
                    _ => "First light in the mountains"
                };
                sample.Options.Duration = artwork == "audio" ? 218 : artwork == "coast" ? 392 : 504;
                foreach (string file in sample.Files)
                {
                    if (!Path.GetFullPath(file).StartsWith(Path.GetFullPath(state) + Path.DirectorySeparatorChar, StringComparison.OrdinalIgnoreCase))
                        throw new InvalidOperationException("Screenshot sample files must stay inside their fixture folder.");
                    Directory.CreateDirectory(Path.GetDirectoryName(file));
                    using var sampleFile = File.Create(file);
                    sampleFile.SetLength(artwork == "audio" ? 4590000 : artwork == "coast" ? 36200000 : 52400000);
                }
            }
            else sample.Title = sample.State switch
            {
                QueueState.Pending => "A new perspective", QueueState.Paused => "Evening notes",
                QueueState.Interrupted => "Project recording", QueueState.Failed => "A short lesson",
                QueueState.Cancelled => "A media example", _ => "A shared clip"
            };
            sample.Options.ThumbnailUrl = "https://example.test/" + artwork + ".png";
        }
        storage.Save(samples);
        using var service = new DownloadService(new FakeProvider(), new EmptyStorage());
        var loader = new FixtureThumbnailLoader { Handler = (url, _) => Task.FromResult<ImageSource>(ReleaseArtwork(url)) };
        var window = new MainWindow(service, new SettingsRepository(state), loader);
        // The test files live under the build account. Never publish that account's profile path.
        window.ManagerContent.SelectedFolderPath.Text = @"C:\Media\Vydrop";
        var model = (MainViewModel)window.DataContext;
        model.Folder = Path.Combine(state, "Videos"); Directory.CreateDirectory(model.Folder);
        var root = (FrameworkElement)window.Content;
        foreach (string language in new[] { "en", "ar" }) foreach (bool dark in new[] { true, false })
        {
            model.SelectLanguageCommand.Execute(language); if (model.IsDark != dark) model.ThemeCommand.Execute(null);
            foreach (string view in new[] { "manager", "queue", "download", "setup" })
            {
                if (view == "setup")
                {
                    model.OpenWorkspace(WorkspacePage.BrowserIntegration);
                    window.ManagerContent.WorkspaceHost.Content = new BrowserIntegrationView
                    {
                        DataContext = new BrowserSetupViewModel(key => Texts.For(language, key), new SetupFixture(), language == "ar"),
                        FlowDirection = model.ContentDirection, FontFamily = model.ContentFont
                    };
                }
                else if (view == "download") model.NewDownloadCommand.Execute(null);
                else model.LibraryFilterCommand.Execute(view == "queue" ? "queue" : "all");
                root.Measure(new Size(1280, 761)); root.Arrange(new Rect(0, 0, 1280, 761)); root.UpdateLayout();
                var frame = new DispatcherFrame();
                Dispatcher.CurrentDispatcher.BeginInvoke(DispatcherPriority.ApplicationIdle, () => frame.Continue = false);
                Dispatcher.PushFrame(frame); root.UpdateLayout();
                var bitmap = new RenderTargetBitmap(1280, 761, 96, 96, PixelFormats.Pbgra32);
                bitmap.Render(root);
                var encoder = new PngBitmapEncoder(); encoder.Frames.Add(BitmapFrame.Create(bitmap));
                if (view == "setup" && dark != (language == "en")) continue;
                string path = Path.Combine(folder, view == "setup" ? $"guided-setup-{language}.png" : $"vydrop-{(dark ? "dark" : "light")}-{language}-{view}.png");
                using var output = File.Create(path); encoder.Save(output);
                Console.WriteLine(Path.GetFileName(path));
            }
        }
        MotionPreferences.SetTestOverride(null); app.Shutdown();
    }

    private static DrawingImage ReleaseArtwork(string url)
    {
        var art = new DrawingGroup();
        using (var canvas = art.Open())
        {
            bool audio = url.EndsWith("/audio.png", StringComparison.Ordinal);
            bool coast = url.EndsWith("/coast.png", StringComparison.Ordinal);
            var sky = audio ? new LinearGradientBrush(Color.FromRgb(42, 21, 69), Color.FromRgb(196, 52, 118), 25)
                : coast ? new LinearGradientBrush(Color.FromRgb(61, 145, 175), Color.FromRgb(220, 244, 221), 90)
                : new LinearGradientBrush(Color.FromRgb(244, 111, 95), Color.FromRgb(255, 226, 161), 90);
            canvas.DrawRectangle(sky, null, new Rect(0, 0, 640, 360));
            if (audio)
            {
                var pen = new Pen(Brushes.LavenderBlush, 6) { StartLineCap = PenLineCap.Round, EndLineCap = PenLineCap.Round };
                for (int x = 60; x < 590; x += 12)
                {
                    double height = 8 + 100 * Math.Abs(Math.Sin(x * .019) * Math.Cos(x * .046));
                    canvas.DrawLine(pen, new Point(x, 180 - height), new Point(x, 180 + height));
                }
            }
            else
            {
                canvas.DrawEllipse(Brushes.LemonChiffon, null, new Point(coast ? 455 : 185, 118), 52, 52);
                void Layer(byte r, byte g, byte b, string path) =>
                    canvas.DrawGeometry(new SolidColorBrush(Color.FromRgb(r, g, b)), null, Geometry.Parse(path));
                if (coast)
                {
                    Layer(27, 142, 163, "M0 166 H640 V360 H0Z");
                    Layer(163, 228, 211, "M0 201 Q420 230 640 183 V360 H0Z");
                    Layer(255, 228, 177, "M0 271 Q400 340 640 196 V360 H0Z");
                    Layer(20, 71, 73, "M0 90 L98 119 139 174 256 214 0 249Z");
                }
                else
                {
                    Layer(176, 79, 90, "M0 198 L150 119 280 208 428 64 640 220 V360 H0Z");
                    Layer(255, 223, 190, "M361 129 L428 64 513 126 430 99 411 124 409 109Z");
                    Layer(117, 64, 90, "M0 229 L69 175 212 245 320 190 640 281 V360 H0Z");
                    Layer(48, 44, 76, "M0 254 L162 290 335 244 402 258 640 167 V360 H0Z");
                    Layer(30, 27, 54, "M0 285 L147 312 270 300 417 328 640 232 V360 H0Z");
                }
            }
        }
        art.Freeze();
        return new DrawingImage(art);
    }
}
