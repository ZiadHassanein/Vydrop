$ErrorActionPreference = 'Stop'
# Rebuild the shell, browser, installer and documentation artwork from the vector sources.
. (Join-Path $PSScriptRoot 'draw-brand-lettering.ps1')
$utf8 = [Text.UTF8Encoding]::new($false)
function Get-RibbonBrush($gradient) {
    $brush = [Windows.Media.LinearGradientBrush]::new()
    $brush.MappingMode = [Windows.Media.BrushMappingMode]::Absolute
    $brush.StartPoint = [Windows.Point]::new($gradient.x1,$gradient.y1)
    $brush.EndPoint = [Windows.Point]::new($gradient.x2,$gradient.y2)
    foreach ($stop in $gradient.stop) {
        $color = [Windows.Media.ColorConverter]::ConvertFromString($stop.'stop-color')
        $brush.GradientStops.Add([Windows.Media.GradientStop]::new($color,[double]$stop.offset))
    }
    return $brush
}
function Draw-Ribbon($drawing) {
    foreach ($path in $paths) {
        $name = $path.fill -replace '^url\(#|\)$',''
        $gradient = $icon.svg.defs.linearGradient | Where-Object { $_.id -eq $name }
        $drawing.DrawGeometry((Get-RibbonBrush $gradient), $null, [Windows.Media.Geometry]::Parse($path.d))
    }
}
function ConvertTo-BrandPng($visual, [int]$width, [int]$height) {
    $bitmap = [Windows.Media.Imaging.RenderTargetBitmap]::new($width, $height, 96, 96, [Windows.Media.PixelFormats]::Pbgra32)
    $bitmap.Render($visual)
    $encoder = [Windows.Media.Imaging.PngBitmapEncoder]::new()
    $encoder.Frames.Add([Windows.Media.Imaging.BitmapFrame]::Create($bitmap))
    $memory = [IO.MemoryStream]::new()
    try { $encoder.Save($memory); return ,$memory.ToArray() } finally { $memory.Dispose() }
}
function Render-Mark([int]$size) {
    $visual = [Windows.Media.DrawingVisual]::new()
    $drawing = $visual.RenderOpen()
    $drawing.PushTransform([Windows.Media.ScaleTransform]::new($size/1000.0, $size/1000.0))
    $surface = $icon.svg.defs.linearGradient | Where-Object { $_.id -eq 'surface' }
    $surfaceBrush = [Windows.Media.LinearGradientBrush]::new()
    $surfaceBrush.StartPoint = [Windows.Point]::new(-.25,-.25)
    $surfaceBrush.EndPoint = [Windows.Point]::new(1.25,1.25)
    foreach ($stop in $surface.stop) {
        $surfaceBrush.GradientStops.Add([Windows.Media.GradientStop]::new([Windows.Media.ColorConverter]::ConvertFromString($stop.'stop-color'),[double]$stop.offset))
    }
    $radius = [double]$icon.svg.rect.rx
    $drawing.DrawRoundedRectangle($surfaceBrush, $null, [Windows.Rect]::new(0,0,1000,1000), $radius, $radius)
    if ($icon.svg.g.transform -notmatch '^translate\(([0-9.]+) ([0-9.]+)\) scale\(([0-9.]+)\)$') { throw 'Invalid icon transform' }
    $drawing.PushTransform([Windows.Media.MatrixTransform]::new($Matches[3],0,0,$Matches[3],$Matches[1],$Matches[2]))
    Draw-Ribbon $drawing
    $drawing.Pop(); $drawing.Pop(); $drawing.Close()
    return ,(ConvertTo-BrandPng $visual $size $size)
}
[IO.File]::WriteAllBytes((Join-Path $projectRoot 'assets/header-logo.png'), (Render-Mark 512))
$typeScale = 512 / $art.canvas.width
$typeY = (168 - $art.canvas.height * $typeScale) / 2
$svgDefs = ($icon.svg.defs.linearGradient | Where-Object { $_.id -ne 'surface' } | ForEach-Object { $_.OuterXml }) -join ''
$svgPaths = ($paths | ForEach-Object { $_.OuterXml }) -join ''
$initialTransform = 'translate(' + $art.initial.x + ' ' + $art.initial.y + ') scale(' + $art.initial.scale + ')'
$word = [Windows.Media.Geometry]::Parse('F0' + $letters)
foreach ($variant in @(@{Name='light';Ink='#1E2430';Page='#FFFFFF'}, @{Name='dark';Ink='#F1F4F9';Page='#1C2129'})) {
    $lockup = '<svg xmlns="http://www.w3.org/2000/svg" width="512" height="168" viewBox="0 0 966 284" role="img" aria-label="Vydrop"><title>Vydrop</title><defs>' + $svgDefs + '</defs><g transform="' + $initialTransform + '">' + $svgPaths + '</g><path fill="' + $variant.Ink + '" fill-rule="evenodd" d="' + $letters + '"/></svg>'
    [IO.File]::WriteAllText((Join-Path $projectRoot ('assets/brand-logo-' + $variant.Name + '.svg')), $lockup, $utf8)
    foreach ($background in @($false, $true)) {
        $visual = [Windows.Media.DrawingVisual]::new()
        $drawing = $visual.RenderOpen()
        if ($background) { $drawing.DrawRectangle([Windows.Media.SolidColorBrush]::new([Windows.Media.ColorConverter]::ConvertFromString($variant.Page)), $null, [Windows.Rect]::new(0,0,512,168)) }
        $drawing.PushTransform([Windows.Media.MatrixTransform]::new($typeScale,0,0,$typeScale,0,$typeY))
        $drawing.PushTransform([Windows.Media.MatrixTransform]::new($art.initial.scale,0,0,$art.initial.scale,$art.initial.x,$art.initial.y))
        Draw-Ribbon $drawing
        $drawing.Pop()
        $drawing.DrawGeometry([Windows.Media.SolidColorBrush]::new([Windows.Media.ColorConverter]::ConvertFromString($variant.Ink)), $null, $word)
        $drawing.Pop(); $drawing.Close()
        $prefix = if ($background) { 'brand-preview-' } else { 'brand-logo-' }
        [IO.File]::WriteAllBytes((Join-Path $projectRoot ('assets/' + $prefix + $variant.Name + '.png')), (ConvertTo-BrandPng $visual 512 168))
    }
}
$popupSvg = $lockup.Replace('width="512" height="168"', 'width="128" height="42" class="brand-wordmark"').Replace('fill="' + $variant.Ink + '"', 'fill="currentColor"')
$popupPath = Join-Path $projectRoot 'browser/common/popup.html'
$popup = [regex]::Replace([IO.File]::ReadAllText($popupPath), '(?s)<svg [^>]*class="brand-wordmark".*?</svg>', { param($m) $popupSvg })
if (!$popup.Contains($popupSvg)) { throw 'Missing popup logo' }
[IO.File]::WriteAllText($popupPath, $popup, $utf8)
foreach ($file in 'brand-logo-dark.svg','brand-logo-light.svg','brand-preview-dark.png','brand-mark.svg') {
    Copy-Item -LiteralPath (Join-Path $projectRoot "assets/$file") -Destination (Join-Path $projectRoot 'docs/assets') -Force
}
$sizes = @(16,24,32,48,64,128,256)
$frames = @($sizes | ForEach-Object { ,(Render-Mark $_) })
$stream = [IO.File]::Create((Join-Path $projectRoot 'assets/app.ico'))
$writer = [IO.BinaryWriter]::new($stream)
try {
    $writer.Write([uint16]0); $writer.Write([uint16]1); $writer.Write([uint16]$sizes.Count)
    $offset = 6 + 16 * $sizes.Count
    for ($i = 0; $i -lt $sizes.Count; $i++) {
        $dimension = if ($sizes[$i] -eq 256) { 0 } else { $sizes[$i] }
        $writer.Write([byte]$dimension); $writer.Write([byte]$dimension)
        $writer.Write([byte]0); $writer.Write([byte]0)
        $writer.Write([uint16]1); $writer.Write([uint16]32)
        $writer.Write([uint32]$frames[$i].Length); $writer.Write([uint32]$offset)
        $offset += $frames[$i].Length
    }
    foreach ($frame in $frames) { $writer.Write([byte[]]$frame) }
} finally { $writer.Dispose(); $stream.Dispose() }
foreach ($size in 16,48,128) {
    [IO.File]::WriteAllBytes((Join-Path $projectRoot "assets/browser-icon-$size.png"), $frames[[array]::IndexOf($sizes,$size)])
}
& (Join-Path $PSScriptRoot 'installer-art.ps1')
& (Join-Path $PSScriptRoot 'render-social-card.ps1')
Write-Output 'Rendered desktop, browser and documentation artwork.'
