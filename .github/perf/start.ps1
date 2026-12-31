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
foreach ($round in 1..6) { foreach ($a in $args) { $name, $dir = $a -split '=', 2; Remove-Item $home2\* -Recurse -Force -ErrorAction Ignore; [IO.File]::WriteAllText((Join-Path $home2 'library.json'), $lib)
  $c = [Diagnostics.Stopwatch]::StartNew(); [void](Start-Process (Join-Path $dir '1-wave.exe') -PassThru); $window = 0; $n = 0
  while ($c.ElapsedMilliseconds -lt 60000) { $own = Get-Process 1-wave -ErrorAction Ignore | Where-Object { $_.MainWindowHandle -ne 0 } | Select-Object -First 1; if ($own) { if (-not $window) { $window = $c.ElapsedMilliseconds }; $n = [Win]::Colours($own.MainWindowHandle); if ($n -gt 120) { break } }; Start-Sleep -Milliseconds 30 }
  "START $name round $round window $window page $($c.ElapsedMilliseconds) colours $n"; Start-Sleep 6; $own.Refresh(); [void]$own.CloseMainWindow(); $e = [Diagnostics.Stopwatch]::StartNew(); while ((Get-Process 1-wave -ErrorAction Ignore) -and $e.ElapsedMilliseconds -lt 20000) { Start-Sleep -Milliseconds 50 }; "END $name $($e.ElapsedMilliseconds)"; Get-Process 1-wave -ErrorAction Ignore | Stop-Process -Force; Start-Sleep 2 } }
