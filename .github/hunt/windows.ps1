# Presses, turns and types at random in the real app on Windows. Usage: windows.ps1 <folder with 1-wave.exe> <minutes> <seed>
param([string]$Folder, [int]$Minutes, [int]$Seed)
$ErrorActionPreference = 'Stop'; $home2 = Join-Path $env:APPDATA '1-wave'; New-Item -ItemType Directory -Force $home2 | Out-Null
$music = Join-Path $env:RUNNER_TEMP 'music'; New-Item -ItemType Directory -Force $music | Out-Null
$ff = (Get-ChildItem $Folder -Recurse -Filter 'ffmpeg.exe' | Select-Object -First 1).FullName
foreach ($i in 1..12) { $f = Join-Path $music "$i.wav"; $rate = 22050; $secs = 20 + $i * 9; $n = $rate * $secs * 2; $b = New-Object byte[] (44 + $n); $w = New-Object IO.BinaryWriter (New-Object IO.MemoryStream (, $b)); $w.Write([Text.Encoding]::ASCII.GetBytes('RIFF')); $w.Write([int](36 + $n)); $w.Write([Text.Encoding]::ASCII.GetBytes('WAVEfmt ')); $w.Write([int]16); $w.Write([int16]1); $w.Write([int16]1); $w.Write([int]$rate); $w.Write([int]($rate * 2)); $w.Write([int16]2); $w.Write([int16]16); $w.Write([Text.Encoding]::ASCII.GetBytes('data')); $w.Write([int]$n); $w.Flush(); (New-Object Random $i).NextBytes(($r = New-Object byte[] 4000)); for ($k = 44; $k + 4000 -lt $b.Length; $k += 4000) { [Array]::Copy($r, 0, $b, $k, 4000) }; for ($k = 45; $k -lt [Math]::Min($b.Length, 200000); $k += 2) { $b[$k] = 0 }; [IO.File]::WriteAllBytes($f, $b) }
$art = 'file:///' + ((Resolve-Path (Join-Path $PSScriptRoot '..\..\desktop\icons\256.png')).Path -replace '\\', '/')
$songs = @(1..12 | ForEach-Object { @{ id = (Join-Path $music "$_.wav"); title = "Song number $_"; artists = @(@{ name = "Singer $($_ % 4)" }); album = @{ name = "Album $($_ % 3)" }; art = $art; seconds = 20 + $_ * 9; source = 'File' } })
function Seed-Library { [IO.File]::WriteAllText((Join-Path $home2 'library.json'), (@{ liked = $songs; recent = $songs; playlists = @(1..14 | ForEach-Object { @{ id = "l$_"; name = "List $_"; tracks = $songs; made = 1 } }); queue = $songs; queueIndex = 0; settings = @{ welcomed = $true; updates = $false; region = 'US'; language = 'en' } } | ConvertTo-Json -Depth 8)) }
Seed-Library
Add-Type @'
using System; using System.Runtime.InteropServices;
public static class Hand {
  [StructLayout(LayoutKind.Sequential)] public struct Rect { public int L, T, R, B; }
  [DllImport("user32.dll")] public static extern bool GetWindowRect(IntPtr h, out Rect r);
  [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr h);
  [DllImport("user32.dll")] public static extern bool SetProcessDPIAware();
  [DllImport("user32.dll")] public static extern bool SetCursorPos(int x, int y);
  [DllImport("user32.dll")] public static extern void mouse_event(uint f, int x, int y, int d, UIntPtr e);
  [DllImport("user32.dll")] public static extern void keybd_event(byte k, byte s, uint f, UIntPtr e);
  [DllImport("user32.dll")] public static extern bool ShowWindow(IntPtr h, int c);
  [DllImport("user32.dll")] public static extern bool MoveWindow(IntPtr h, int x, int y, int w, int t, bool p);
  [DllImport("user32.dll")] public static extern IntPtr SendMessageTimeout(IntPtr h, uint m, UIntPtr w, IntPtr l, uint f, uint ms, out UIntPtr r);
}
'@
[void][Hand]::SetProcessDPIAware(); Get-Process WWAHost, CloudExperienceHost, UserOOBEBroker, WebExperienceHostApp -ErrorAction Ignore | Stop-Process -Force -ErrorAction Ignore
$exe = Join-Path (Resolve-Path $Folder) '1-wave.exe'; $r = New-Object Random $Seed; $end = (Get-Date).AddMinutes($Minutes); $starts = 0; $acts = 0; $bad = 0; $did = New-Object Collections.Generic.Queue[string]; $h = [IntPtr]::Zero; $mem = @()
function Window { Get-Process 1-wave -ErrorAction Ignore | Where-Object { $_.MainWindowHandle -ne 0 } | Select-Object -First 1 }
function Key($k) { [Hand]::keybd_event($k, 0, 0, [UIntPtr]::Zero); Start-Sleep -Milliseconds 20; [Hand]::keybd_event($k, 0, 2, [UIntPtr]::Zero) }
while ((Get-Date) -lt $end) {
  $p = Window
  if (-not $p) { $left = Get-Process 1-wave -ErrorAction Ignore; if ($left -and $starts -gt 0) { Start-Sleep 6; if (Get-Process 1-wave -ErrorAction Ignore) { if (-not (Window)) { "!! a process stays without a window after: $($did -join ' | ')"; $bad++ } }; Get-Process 1-wave -ErrorAction Ignore | Stop-Process -Force }
    $starts++; if ($starts % 4 -eq 0) { Seed-Library }; $t = Get-Date; Start-Process $exe; foreach ($i in 1..90) { Start-Sleep -Milliseconds 500; $p = Window; if ($p) { break } }; if (-not $p) { "!! no window after 45 s, start $starts"; $bad++; Get-Process 1-wave -ErrorAction Ignore | Stop-Process -Force; continue }; "start ${starts}: window after $([int]((Get-Date) - $t).TotalMilliseconds) ms, before it: $($did -join ' | ')"; $did.Clear(); Start-Sleep 4; continue }
  $h = $p.MainWindowHandle; $x = [UIntPtr]::Zero
  if ([Hand]::SendMessageTimeout($h, 0, [UIntPtr]::Zero, [IntPtr]::Zero, 2, 8000, [ref]$x) -eq [IntPtr]::Zero) { Start-Sleep 12; if ((Window) -and [Hand]::SendMessageTimeout($h, 0, [UIntPtr]::Zero, [IntPtr]::Zero, 2, 8000, [ref]$x) -eq [IntPtr]::Zero -and -not $p.HasExited) { "!! FROZEN after $acts acts: $($did -join ' | ')"; $bad++; & "$env:JAVA_HOME\bin\jstack.exe" $p.Id 2>&1 | Select-Object -First 250; Get-Process 1-wave | Stop-Process -Force; continue } }
  $q = New-Object Hand+Rect; [void][Hand]::GetWindowRect($h, [ref]$q); $w = $q.R - $q.L; $t2 = $q.B - $q.T; if ($w -lt 60 -or $t2 -lt 60) { [void][Hand]::ShowWindow($h, 9); Start-Sleep -Milliseconds 400; continue }
  if ($acts % 15 -eq 0) { [void][Hand]::SetForegroundWindow($h) }
  $px = $q.L + $r.Next(4, $w - 4); $py = $q.T + $r.Next(4, $t2 - 4); if ($py -lt $q.T + 44 -and $px -gt $q.R - 60 -and $r.Next(8) -gt 0) { $py += 60 }
  $n = $r.Next(100); $what = "?"
  if ($n -lt 58) { $what = "press $($px - $q.L),$($py - $q.T)"; [void][Hand]::SetCursorPos($px, $py); [Hand]::mouse_event(2, 0, 0, 0, [UIntPtr]::Zero); Start-Sleep -Milliseconds 30; [Hand]::mouse_event(4, 0, 0, 0, [UIntPtr]::Zero) }
  elseif ($n -lt 64) { $what = "right press"; [void][Hand]::SetCursorPos($px, $py); [Hand]::mouse_event(8, 0, 0, 0, [UIntPtr]::Zero); [Hand]::mouse_event(16, 0, 0, 0, [UIntPtr]::Zero) }
  elseif ($n -lt 72) { $what = "drag"; [void][Hand]::SetCursorPos($px, $py); [Hand]::mouse_event(2, 0, 0, 0, [UIntPtr]::Zero); foreach ($i in 1..8) { [void][Hand]::SetCursorPos($px + $i * $r.Next(-30, 30), $py + $i * $r.Next(-30, 30)); Start-Sleep -Milliseconds 15 }; [Hand]::mouse_event(4, 0, 0, 0, [UIntPtr]::Zero) }
  elseif ($n -lt 82) { $what = "wheel"; [void][Hand]::SetCursorPos($px, $py); foreach ($i in 1..$r.Next(1, 9)) { [Hand]::mouse_event(0x800, 0, 0, $(if ($r.Next(3)) { -120 } else { 120 }), [UIntPtr]::Zero); Start-Sleep -Milliseconds 25 } }
  elseif ($n -lt 94) { $k = @(0x1B, 0x09, 0x0D, 0x28, 0x26, 0x25, 0x27, 0x20, 0x4C, 0x4D, 0xBF, 0x41, 0x21, 0x22, 0xB3, 0xB0, 0xB1)[$r.Next(17)]; $what = "key $k"; Key $k }
  elseif ($n -lt 97) { $what = "size"; [void][Hand]::ShowWindow($h, 9); [void][Hand]::MoveWindow($h, $r.Next(-200, 300), $r.Next(0, 200), $r.Next(300, 1500), $r.Next(300, 1000), $true) }
  else { $c = @(3, 6, 9, 9)[$r.Next(4)]; $what = "show $c"; [void][Hand]::ShowWindow($h, $c) }
  $did.Enqueue($what); while ($did.Count -gt 12) { [void]$did.Dequeue() }; $acts++; Start-Sleep -Milliseconds ($r.Next(60, 400))
  if ($acts % 300 -eq 0) { $p.Refresh(); $mem += [int]($p.WorkingSet64 / 1MB); "$acts acts, memory $($mem[-1]) MB, threads $($p.Threads.Count), handles $($p.HandleCount)" }
}
"$acts acts, $starts starts, memory $($mem -join ' ')"; Get-Process 1-wave -ErrorAction Ignore | Stop-Process -Force
Get-ChildItem (Split-Path $exe) -Filter 'crash-*' -ErrorAction Ignore | ForEach-Object { Get-Content $_.FullName -TotalCount 90; $bad++ }
if (Test-Path (Join-Path $home2 'faults.txt')) { Get-Content (Join-Path $home2 'faults.txt') -TotalCount 400; $bad++ }
if ($bad) { throw "$bad things went wrong" }
