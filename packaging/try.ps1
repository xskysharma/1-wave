# Starts the app in a folder and checks that it opens a window, draws, and stays open.
# Usage: try.ps1 <folder with 1-wave.exe> [picture.jpg]
param([string]$Folder, [string]$Picture)
$ErrorActionPreference = 'Stop'
$env:BBMPLAY_TRY = '1'
# A library with one resting song, so that there is something to show.
$home2 = Join-Path $env:APPDATA '1-wave'; New-Item -ItemType Directory -Force $home2 | Out-Null
$art = 'file:///' + ((Resolve-Path (Join-Path $PSScriptRoot '..\desktop\icons\256.png')).Path -replace '\\', '/')
[IO.File]::WriteAllText((Join-Path $home2 'library.json'), (@{ queue = @(@(@{ id = 'C:\none.wav'; title = 'Try'; artists = @(@{ name = '1-wave' }); art = $art; seconds = 60; source = 'File' }) + @(1..30 | ForEach-Object { @{ id = "C:\none$_.wav"; title = "Song number $_"; artists = @(@{ name = "Singer $_" }); art = $art; seconds = 200; source = 'File' } })); queueIndex = 0; settings = @{ welcomed = $true; findCovers = $false } } | ConvertTo-Json -Depth 6))
$exe = Join-Path (Resolve-Path $Folder) '1-wave.exe'
Add-Type -AssemblyName System.Drawing, System.Windows.Forms
Add-Type @'
using System; using System.Runtime.InteropServices;
public static class Win {
  [StructLayout(LayoutKind.Sequential)] public struct Rect { public int L, T, R, B; }
  [DllImport("user32.dll")] public static extern bool GetWindowRect(IntPtr h, out Rect r);
  [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr h);
  [DllImport("user32.dll")] public static extern bool SetProcessDPIAware();
  [DllImport("user32.dll")] public static extern bool PrintWindow(IntPtr h, IntPtr dc, uint how);
}
'@
[void][Win]::SetProcessDPIAware()
$out = Join-Path $env:RUNNER_TEMP 'try.log'
# A new Windows welcomes its user with a page over everything: it would be looked at in place of the app.
Get-Process WWAHost, CloudExperienceHost, UserOOBEBroker, WebExperienceHostApp -ErrorAction Ignore | Stop-Process -Force -ErrorAction Ignore
$app = Start-Process $exe -PassThru
$count = 0
foreach ($i in 1..60) {
    Start-Sleep 1
    $app.Refresh(); $own = Get-Process 1-wave -ErrorAction Ignore | Where-Object { $_.MainWindowHandle -ne 0 } | Select-Object -First 1; if ($own) { $app = $own }
    if ($app.HasExited) { Get-Content $out -ErrorAction Ignore; throw "the app stopped with code $($app.ExitCode)" }
    if ($app.MainWindowHandle -eq 0) { continue }
    [void][Win]::SetForegroundWindow($app.MainWindowHandle)
    $r = New-Object Win+Rect
    [void][Win]::GetWindowRect($app.MainWindowHandle, [ref]$r)
    $w = $r.R - $r.L; $h = $r.B - $r.T
    if ($w -lt 200 -or $h -lt 200) { continue }
    $shot = New-Object Drawing.Bitmap $w, $h
    $g = [Drawing.Graphics]::FromImage($shot)
    # The window's own picture, even when something of Windows lies over it.
    $dc = $g.GetHdc(); [void][Win]::PrintWindow($app.MainWindowHandle, $dc, 2); $g.ReleaseHdc($dc)
    $seen = New-Object 'Collections.Generic.HashSet[int]'
    for ($x = 0; $x -lt $w; $x += 3) { for ($y = 0; $y -lt $h; $y += 3) { [void]$seen.Add($shot.GetPixel($x, $y).ToArgb()) } }
    $count = $seen.Count
    if ($count -gt 200 -and $i -gt 12) { break }
}
"window: $w x $h, colours: $count"
if ($count -le 200) { Get-Content $out -ErrorAction Ignore; throw 'nothing was drawn' }
if ($Picture) { $shot.Save($Picture, [Drawing.Imaging.ImageFormat]::Jpeg) }
# Windows' own media panel must know the app: song, cover, buttons and time.
Add-Type -AssemblyName System.Runtime.WindowsRuntime
$wait = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object { $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' })[0]
function Await($op, $type) { $t = $wait.MakeGenericMethod($type).Invoke($null, @($op)); [void]$t.Wait(10000); $t.Result }
[void][Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager, Windows.Media.Control, ContentType = WindowsRuntime]
$all = (Await ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager]::RequestAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager])).GetSessions()
$mine = $all | Where-Object { $_.SourceAppUserModelId -match '1-?wave' } | Select-Object -First 1
if (-not $mine) { Get-Content (Join-Path $env:APPDATA '1-wave\panel.txt') -ErrorAction Ignore; throw "the media panel does not know the app; it knows: $($all | ForEach-Object { $_.SourceAppUserModelId })" }
$song = Await ($mine.TryGetMediaPropertiesAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties])
"media panel: $($song.Title) / $($song.Artist), cover: $($null -ne $song.Thumbnail), status $($mine.GetPlaybackInfo().PlaybackStatus), length $($mine.GetTimelineProperties().EndTime)"
if ($song.Title -ne 'Try' -or $null -eq $song.Thumbnail) { throw 'the media panel shows the wrong song' }
Get-Content $out -ErrorAction Ignore | Select-Object -First 60
$pace = Join-Path $home2 'pace.txt'; foreach ($i in 1..150) { if ((Test-Path $pace) -and (Get-Content $pace -Raw) -match 'done') { break }; Start-Sleep 1 }
if (-not (Test-Path $pace)) { throw 'the pace was not measured' }; $said = Get-Content $pace -Raw; $said; if ($said -notmatch 'done') { Get-Content (Join-Path $home2 'faults.txt') -TotalCount 300 -ErrorAction Ignore; throw 'the player could not be opened again and again' }
if ($Picture) { Copy-Item (Join-Path $home2 'worst.png') ($Picture -replace 'jpg$', 'worst.png') -ErrorAction Ignore }
if (-not $env:SKIKO_RENDER_API -and $said -notmatch 'torn: 0') { throw 'parts of the player were missing' }
Get-ChildItem (Split-Path $exe) -Filter 'crash-*' -ErrorAction Ignore | ForEach-Object { Get-Content $_.FullName -TotalCount 30; throw 'the app crashed' }
if (Test-Path (Join-Path $home2 'faults.txt')) { Get-Content (Join-Path $home2 'faults.txt') -TotalCount 60; throw 'a fault was written down' }
Remove-Item $pace
$app.Refresh()
Get-Process 1-wave -ErrorAction Ignore | Stop-Process -Force
"works on $([Runtime.InteropServices.RuntimeInformation]::OSDescription) $([Runtime.InteropServices.RuntimeInformation]::OSArchitecture)"
