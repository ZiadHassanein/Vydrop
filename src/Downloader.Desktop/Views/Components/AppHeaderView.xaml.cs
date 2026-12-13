using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Animation;

namespace YouTubeDownloader;

public partial class AppHeaderView : UserControl
{
    private bool logoPlaying;
    private long logoGeneration;

    public AppHeaderView()
    {
        InitializeComponent();
        Loaded += (_, _) => { MotionPreferences.Changed += ResetLogo; };
        Unloaded += (_, _) => { MotionPreferences.Changed -= ResetLogo; ResetLogo(); };
        BrandButton.IsVisibleChanged += (_, _) => { if (!BrandButton.IsVisible) ResetLogo(); };
        BrandButton.IsEnabledChanged += (_, _) => { if (!BrandButton.IsEnabled) ResetLogo(); };
    }

    private void LogoClicked(object sender, RoutedEventArgs e) => PlayLogo();
    private void LogoHovered(object sender, MouseEventArgs e) => PlayLogo();

    private void PlayLogo()
    {
        if (logoPlaying || !IsLoaded || !BrandButton.IsVisible || !BrandButton.IsEnabled || !MotionPreferences.Enabled) return;
        ResetLogo(); logoPlaying = true;
        long revision = logoGeneration;
        var lift = new DoubleAnimationUsingKeyFrames { FillBehavior = FillBehavior.Stop };
        // Fourteen wordmark units translate to just under two DIPs in the toolbar.
        lift.KeyFrames.Add(new SplineDoubleKeyFrame(-14, TimeSpan.FromMilliseconds(160), new KeySpline(.2, 0, .3, 1)));
        lift.KeyFrames.Add(new SplineDoubleKeyFrame(0, TimeSpan.FromMilliseconds(400), new KeySpline(.4, 0, .2, 1)));
        lift.Completed += (_, _) => { if (revision == logoGeneration) ResetLogo(); };
        BrandMarkOffset.BeginAnimation(TranslateTransform.YProperty, lift);
    }

    private void ResetLogo()
    {
        logoGeneration++; logoPlaying = false;
        BrandMarkOffset.BeginAnimation(TranslateTransform.YProperty, null);
    }
}
