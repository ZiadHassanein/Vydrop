$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName PresentationCore
Add-Type -AssemblyName WindowsBase
$cardRoot = Split-Path -Parent $PSScriptRoot
function CardBrush([string]$Color) { [Windows.Media.SolidColorBrush]::new([Windows.Media.ColorConverter]::ConvertFromString($Color)) }
$cardVisual = [Windows.Media.DrawingVisual]::new()
$cardDrawing = $cardVisual.RenderOpen()
$surface = [Windows.Media.LinearGradientBrush]::new([Windows.Media.ColorConverter]::ConvertFromString('#272E3B'), [Windows.Media.ColorConverter]::ConvertFromString('#101419'), 40)
$cardDrawing.DrawRectangle($surface, $null, [Windows.Rect]::new(0, 0, 1200, 630))
# Use the native vector resources so the large preview stays crisp.
Add-Type -AssemblyName PresentationFramework
[xml]$source = [IO.File]::ReadAllText((Join-Path $cardRoot 'src/Downloader.Desktop/Themes/Symbols.xaml'))
$dictionary = $source.DocumentElement
foreach ($item in @($dictionary.ChildNodes)) {
    if ($item.NodeType -ne 'Element' -or !$item.GetAttribute('x:Key').StartsWith('Brand')) { $null = $dictionary.RemoveChild($item) }
}
$symbols = [Windows.Markup.XamlReader]::Parse($dictionary.OuterXml)
$cardDrawing.PushTransform([Windows.Media.MatrixTransform]::new(0.66,0,0,0.66,281,133))
foreach ($layer in 'BrandFold','BrandRibbon') {
    $cardDrawing.DrawGeometry($symbols[$layer + 'Brush'], $null, $symbols[$layer + 'Geometry'])
}
$cardDrawing.DrawGeometry((CardBrush '#F1F4F9'), $null, $symbols['BrandLettersGeometry'])
$cardDrawing.Pop()
foreach ($cardLine in @(
    @{ Text = 'Video and audio downloads'; Size = 40; Y = 366; Ink = '#F1F4F9' },
    @{ Text = ('Windows  {0}  Android  {0}  English & Arabic' -f [char]183); Size = 27; Y = 436; Ink = '#BCC7D6' }
)) {
    $cardText = [Windows.Media.FormattedText]::new($cardLine.Text, [Globalization.CultureInfo]::InvariantCulture, [Windows.FlowDirection]::LeftToRight, [Windows.Media.Typeface]::new('Segoe UI'), $cardLine.Size, (CardBrush $cardLine.Ink), 1.0)
    $cardDrawing.DrawText($cardText, [Windows.Point]::new((1200 - $cardText.Width) / 2, $cardLine.Y))
}
$cardDrawing.Close()
$cardBitmap = [Windows.Media.Imaging.RenderTargetBitmap]::new(1200, 630, 96, 96, [Windows.Media.PixelFormats]::Pbgra32)
$cardBitmap.Render($cardVisual)
$cardMetadata = [Windows.Media.Imaging.BitmapMetadata]::new('png')
$cardMetadata.SetQuery('/tEXt/{str=origin}', 'Original 1200x630 social card rendered from the approved Vydrop vector geometry by scripts/render-social-card.ps1; no cursor; not an application screenshot.')
$cardEncoder = [Windows.Media.Imaging.PngBitmapEncoder]::new()
$cardEncoder.Frames.Add([Windows.Media.Imaging.BitmapFrame]::Create($cardBitmap, $null, $cardMetadata, $null))
$cardStream = [IO.MemoryStream]::new()
try {
    $cardEncoder.Save($cardStream)
    foreach ($cardFile in @('assets/social-card.png', 'docs/assets/social-card.png')) {
        [IO.File]::WriteAllBytes((Join-Path $cardRoot $cardFile), $cardStream.ToArray())
    }
} finally { $cardStream.Dispose() }
Write-Output 'Rendered the 1200x630 social card from the Vydrop ribbon wordmark.'
