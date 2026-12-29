<p align="center"><picture><source media="(prefers-color-scheme: dark)" srcset="packaging/logo/1-wave-premium-dark.svg"><img src="packaging/logo/1-wave-premium.svg" width="260" alt="1-wave Premium"></picture></p>

<p align="center"><strong>All your music in one app, without ads and without an account.</strong><br>
Android phones and tablets · Android TV · Windows 10 and 11 · Linux<br>
Version 2.0.11 · Developed by Aakash Sharma</p>

## Download 1-wave 2.0.11

| Device | File |
| --- | --- |
| Android phone or tablet (Android 8 or newer) | [1-wave-2.0.11-Android.apk](https://github.com/xskysharma/1-wave/releases/download/v2.0.11/1-wave-2.0.11-Android.apk) |
| Android TV, Google TV, Fire TV | [1-wave-2.0.11-Android-TV.apk](https://github.com/xskysharma/1-wave/releases/download/v2.0.11/1-wave-2.0.11-Android-TV.apk) |
| Windows 10 and 11 (Intel, AMD) | [1-wave-2.0.11-Windows-x64-Setup.exe](https://github.com/xskysharma/1-wave/releases/download/v2.0.11/1-wave-2.0.11-Windows-x64-Setup.exe) |
| Windows 11 on Snapdragon | [1-wave-2.0.11-Windows-ARM64-Setup.exe](https://github.com/xskysharma/1-wave/releases/download/v2.0.11/1-wave-2.0.11-Windows-ARM64-Setup.exe) |
| Ubuntu, Debian, Mint, Zorin | [1-wave-2.0.11-Linux-x86_64.deb](https://github.com/xskysharma/1-wave/releases/download/v2.0.11/1-wave-2.0.11-Linux-x86_64.deb) |
| Any other Linux | [1-wave-2.0.11-Linux-x86_64.AppImage](https://github.com/xskysharma/1-wave/releases/download/v2.0.11/1-wave-2.0.11-Linux-x86_64.AppImage) |

All releases: https://github.com/xskysharma/1-wave/releases

## The interface

Frosted glass, soft colour that follows your music, and one calm design on every screen.

### 1-wave 2.0.11 on Android

<table>
<tr>
<td width="50%" valign="top" align="center"><strong>Home Good afternoon timeline</strong><br><br><img src="docs/images/android-home-2011.jpg" width="100%" alt="1-wave 2.0.11 Android Home Good afternoon timeline"></td>
<td width="50%" valign="top" align="center"><strong>Player</strong><br><br><img src="docs/images/android-player-2011.jpg" width="100%" alt="1-wave 2.0.11 Android player"></td>
</tr>
<tr>
<td width="50%" valign="top" align="center"><strong>Controls Night 5%</strong><br><br><img src="docs/images/android-controls-2011.jpg" width="100%" alt="1-wave 2.0.11 Android Controls Night 5%"></td>
<td width="50%" valign="top" align="center"><strong>Search</strong><br><br><img src="docs/images/android-search-2011.jpg" width="100%" alt="1-wave 2.0.11 Android Search"></td>
</tr>
<tr>
<td width="50%" valign="top" align="center"><strong>About Version 2.0.11</strong><br><br><img src="docs/images/android-about-2011.jpg" width="100%" alt="1-wave 2.0.11 Android About Version 2.0.11"></td>
<td width="50%" valign="top" align="center"></td>
</tr>
</table>

### On Windows and Linux

<table>
<tr>
<td width="50%" valign="top" align="center"><strong>1-wave 2.0.5 desktop Home, Good night</strong><br><br><img src="docs/images/desktop-home-203.png" width="100%" alt="1-wave 2.0.5 desktop Home, Good night"></td>
<td width="50%" valign="top" align="center"><strong>Discover</strong><br><br><img src="docs/images/desktop-discover.png" width="100%" alt="1-wave desktop recommendations, Because you played Akhil"></td>
</tr>
<tr>
<td width="50%" valign="top" align="center"><strong>Lyrics</strong><br><br><img src="docs/images/desktop-lyrics.png" width="100%" alt="1-wave desktop vinyl player with Controls Night 5%"></td>
<td width="50%" valign="top" align="center"><strong>Up next</strong><br><br><img src="docs/images/desktop-up-next.png" width="100%" alt="1-wave desktop player with Up next queue"></td>
</tr>
</table>

## What's new in 2.0.11

Continuous crossfades and a Home timeline you can seek from. Install the matching APK over your existing app to keep your library. On Windows, close 1-wave before running the installer.

- **Continuous crossfades.** Crossfades now continue through the whole transition instead of cutting off early.
- **Home timeline seek.** The Home screen now shows elapsed and total time, with tap or drag to seek and a preview while dragging.




## Music from everywhere

- Songs, albums, artists, playlists, charts, new releases and moods from YouTube Music
- Lossless concerts in FLAC, many in 24-bit, from the Internet Archive
- 50,000 radio stations, some of them lossless
- Music files on your device, and your own Navidrome or Subsonic server
- Playlists brought over by link from Spotify, Apple Music, Deezer, Tidal, JioSaavn and YouTube

## Sound

- Studio with a ten-band equaliser, a parametric one, bass, clarity, width and room
- Measured corrections for 8,800 headphones
- No gap between songs, or a crossfade of up to 12 seconds
- Even loudness, and an untouched path for lossless files
- Exact USB DAC output on Android 14 or later
- Slowed, sped up, higher or lower, 8D, and a sing-along mode

## Yours

- One floating search for songs, pages and your own library, on every device
- Lyrics that follow the voice, with a search for every line
- Endless stations, sleep timer, downloads with cover and lyrics inside the file
- Android Auto, widget, small floating player, voice search
- Updates from inside the app, each checked before it is installed

## What to know

- YouTube Music itself is not lossless, up to about 160 kbps. True lossless comes from your own files, your own server, the FLAC concerts and FLAC radio stations.
- The app talks directly to the services it plays from. It has no server of its own, no advertising and no tracking.
- This is the app that was called BBM-play. It installs over the old version, and your library stays.

## Build it yourself

JDK 21 and, for Android, the Android SDK.

```
./gradlew :android:assemblePhoneRelease :android:assembleTvRelease
./gradlew -Pdesktop :desktop:run
```

For the repository-managed Android build option and its verification steps, see [F-Droid candidate build](docs/fdroid.md). This is not yet an official F-Droid listing.

Licence: [GPL-3.0](LICENSE). The licences of the building blocks are in [licences/LICENCES.txt](licences/LICENCES.txt).

Made by **Aakash Sharma** · [@xskysharma on X](https://x.com/xskysharma)
