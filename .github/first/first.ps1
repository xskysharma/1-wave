# From the click to the first full page, for two versions in turns. Usage: start.ps1 name=folder ...
$ErrorActionPreference = 'Stop'; Add-Type -AssemblyName System.Drawing
Add-Type @'
using System; using System.Runtime.InteropServices; using System.Drawing; using System.Collections.Generic;
public static class Win { public struct Rect { public int L, T, R, B; }
  [DllImport("user32.dll")] static extern bool GetWindowRect(IntPtr h, out Rect r); [DllImport("user32.dll")] static extern bool PrintWindow(IntPtr h, IntPtr dc, uint how); [DllImport("user32.dll")] public static extern bool SetProcessDPIAware();
  public static int Colours(IntPtr h) { Rect r; GetWindowRect(h, out r); int w = r.R - r.L, t = r.B - r.T; if (w < 200 || t < 200) return 0; using (var b = new Bitmap(w, t)) { using (var g = Graphics.FromImage(b)) { var dc = g.GetHdc(); PrintWindow(h, dc, 2); g.ReleaseHdc(dc); } var s = new HashSet<int>(); for (int x = 0; x < w; x += 9) for (int y = 0; y < t; y += 9) s.Add(b.GetPixel(x, y).ToArgb()); return s.Count; } } }
'@ -ReferencedAssemblies System.Drawing
[void][Win]::SetProcessDPIAware(); $home2 = Join-Path $env:APPDATA '1-wave'; New-Item -ItemType Directory -Force $home2 | Out-Null
$lib = @{ liked = @(1..60 | ForEach-Object { @{ id = "C:\none$_.wav"; title = "Song number $_"; artists = @(@{ name = "Singer $_" }); seconds = 200; source = 'File' } }); settings = @{ welcomed = $true; findCovers = $false; updates = $false } } | ConvertTo-Json -Depth 6
Add-Content (Join-Path $home2 'x') 'x'
function Go($name, $dir, $log) { Remove-Item $home2\* -Recurse -Force -ErrorAction Ignore; [IO.File]::WriteAllText((Join-Path $home2 'library.json'), $lib); if ($log) { $env:JAVA_TOOL_OPTIONS = '-Xlog:startuptime,class+load,cds*:file=' + $name + '.txt' } else { Remove-Item Env:JAVA_TOOL_OPTIONS -ErrorAction Ignore }
  $c = [Diagnostics.Stopwatch]::StartNew(); [void](Start-Process (Join-Path $dir '1-wave.exe') -PassThru); $n = 0
  while ($c.ElapsedMilliseconds -lt 60000) { $own = Get-Process 1-wave -ErrorAction Ignore | Where-Object { $_.MainWindowHandle -ne 0 } | Select-Object -First 1; if ($own) { $n = [Win]::Colours($own.MainWindowHandle); if ($n -gt 120) { break } }; Start-Sleep -Milliseconds 30 }
  "START $name page $($c.ElapsedMilliseconds)"; Start-Sleep 5; $own.Refresh(); [void]$own.CloseMainWindow(); $e = [Diagnostics.Stopwatch]::StartNew(); while ((Get-Process 1-wave -ErrorAction Ignore) -and $e.ElapsedMilliseconds -lt 20000) { Start-Sleep -Milliseconds 50 }; Get-Process 1-wave -ErrorAction Ignore | Stop-Process -Force; Start-Sleep 1 }
$new = (Get-Item new/*Portable.zip).FullName; $old = (Get-Item live.zip).FullName
foreach ($round in 1..3) {
  foreach ($k in 'flags','plain','live') { Remove-Item $k -Recurse -Force -ErrorAction Ignore; $zip = if ($k -eq 'live') { $old } else { $new }; 7z x $zip "-o$k" | Out-Null; $cfg = "$k/1-wave/app/1-wave.cfg"
    if ($k -eq 'plain') { $t = Get-Content $cfg | Where-Object { $_ -notmatch 'start.jsa|AutoCreate' }; [IO.File]::WriteAllLines((Resolve-Path $cfg), $t) } }
  foreach ($k in 'flags','plain','live') { Go "$k-fresh" "$PWD/$k/1-wave" }
  Remove-Item flags/1-wave/app/start.jsa -ErrorAction Ignore
  foreach ($k in 'flags','plain','live') { Go "$k-again" "$PWD/$k/1-wave" } }
Remove-Item flags/1-wave/app/start.jsa; Go 'flagslog' "$PWD/flags/1-wave" 1; Go 'plainlog' "$PWD/plain/1-wave" 1
foreach ($k in 'flagslog','plainlog') { "== $k"; $l = Get-Content "$k.txt"; "$($l.Count) lines, shared $(@($l | Select-String -SimpleMatch 'shared objects').Count)"; $l | Where-Object { $_ -match 'cds' } | Select-Object -First 25; $n = 0; $l | Where-Object { $_ -match 'class,load' } | ForEach-Object { if ($n++ % 500 -eq 0) { $_ } } }
