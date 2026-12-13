# Generate WPF resources from the same two source files as the browser and website.
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName PresentationCore
Add-Type -AssemblyName WindowsBase
$projectRoot = Split-Path -Parent $PSScriptRoot
$art = Get-Content -LiteralPath (Join-Path $projectRoot 'assets/brand/wordmark.geometry.json') -Raw | ConvertFrom-Json
[xml]$icon = Get-Content -LiteralPath (Join-Path $projectRoot 'assets/brand-mark.svg') -Raw
$culture = [Globalization.CultureInfo]::InvariantCulture
function ConvertTo-WordPoint([double]$x, [double]$y) {
    $u = $x * $art.initial.scale + $art.initial.x
    $v = $y * $art.initial.scale + $art.initial.y
    $u.ToString('0.###', $culture) + ',' + $v.ToString('0.###', $culture)
}
$paths = $icon.svg.g.path
$letters = $art.letters.PSObject.Properties.Value -join ' '
$resources = @('  <!-- Vydrop artwork -->')
foreach ($index in 0,1) {
    $name = @('Fold','Ribbon')[$index]
    $data = [regex]::Replace($paths[$index].d, '([0-9]+),([0-9]+)', {
        param($point)
        ConvertTo-WordPoint $point.Groups[1].Value $point.Groups[2].Value
    })
    $bounds = [Windows.Media.Geometry]::Parse($data).Bounds
    if ($bounds.Left -lt 0 -or $bounds.Top -lt 0 -or $bounds.Right -gt 254 -or $bounds.Bottom -gt 245) { throw "Invalid V bounds for $name" }
    $gradient = $icon.svg.defs.linearGradient | Where-Object { $_.id -eq $name }
    $start = ConvertTo-WordPoint $gradient.x1 $gradient.y1
    $end = ConvertTo-WordPoint $gradient.x2 $gradient.y2
    $resources += "  <Geometry x:Key=`"Brand${name}Geometry`">$data</Geometry>"
    $resources += "  <LinearGradientBrush x:Key=`"Brand${name}Brush`" MappingMode=`"Absolute`" StartPoint=`"$start`" EndPoint=`"$end`">"
    foreach ($stop in $gradient.stop) {
        $resources += '    <GradientStop Offset="' + [double]$stop.offset + '" Color="' + $stop.'stop-color' + '"/>'
    }
    $resources += '  </LinearGradientBrush>'
}
$bounds = [Windows.Media.Geometry]::Parse($letters).Bounds
if ($bounds.Left -lt 0 -or $bounds.Top -lt 0 -or $bounds.Right -gt $art.canvas.width -or $bounds.Bottom -gt $art.canvas.height) { throw 'Invalid lettering bounds' }
$resources += '  <Geometry x:Key="BrandLettersGeometry">F0' + $letters + '</Geometry>'
$resources += '  <Geometry x:Key="BrandMarkGeometry">F1' + ($paths.d -join ' ') + '</Geometry>'
$resources += '  <!-- End Vydrop artwork -->'
$symbolsPath = Join-Path $projectRoot 'src/Downloader.Desktop/Themes/Symbols.xaml'
$symbols = [IO.File]::ReadAllText($symbolsPath)
$pattern = '(?s)  <!-- Vydrop artwork -->.*?  <!-- End Vydrop artwork -->'
if (![regex]::IsMatch($symbols,$pattern)) { throw 'Missing WPF artwork block' }
$symbols = [regex]::Replace($symbols, $pattern, ($resources -join [Environment]::NewLine))
[IO.File]::WriteAllText($symbolsPath, $symbols, [Text.UTF8Encoding]::new($false))
