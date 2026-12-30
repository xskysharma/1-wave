#!/usr/bin/env python3
"""Turns Lucide's line icons (ISC licence) into Icons.kt. Usage: icons.py folder-with-svgs Icons.kt"""
import re, sys, os
import xml.etree.ElementTree as E
MAP = dict(PanelLeft="panel-left", PanelRight="panel-right", DirectionsCar="car", Contrast="contrast", DarkMode="moon", LightMode="sun", Edit="pencil", Radio="radio", Close="x", QueueMusic="list-music", Tune="sliders-horizontal", Search="search", KeyboardArrowRight="chevron-right", Favorite="heart!", FavoriteBorder="heart", ThumbDown="thumbs-down!", ThumbDownBorder="thumbs-down", PlayArrow="play!", SkipNext="skip-forward!", SkipPrevious="skip-back!", Pause="pause!", Shuffle="shuffle", MusicOff="circle-slash", MusicNote="music-2", Download="arrow-down-to-line", FileDownload="arrow-down-to-line", Add="plus", Stadium="audio-lines", Settings="settings-2", Person="user-round", Insights="chart-no-axes-column-increasing", Album="disc-3", SystemUpdateAlt="monitor-down", Sensors="radio-tower", Refresh="refresh-cw", PictureInPictureAlt="picture-in-picture-2", MoreHoriz="ellipsis", Mic="mic", DownloadDone="circle-check", ArrowBack="arrow-left", VolumeUp="volume-2", VolumeOff="volume-x", UnfoldMore="chevrons-up-down", PlaylistPlay="list-video", PlaylistAdd="list-plus", Lyrics="text-quote", LibraryMusic="library-big", KeyboardArrowDown="chevron-down", Home="house", History="history", Headphones="headphones", GraphicEq="audio-waveform", Folder="folder", FileOpen="folder-open", Explore="compass", Dns="server", Bedtime="moon", AllInclusive="infinity", VisibilityOff="eye-off", Undo="undo-2", Redo="redo-2", TravelExplore="globe", Speed="gauge", GridView="layout-grid", ViewList="list", Sort="arrow-down-up", Checklist="list-checks", Speaker="speaker", SettingsBackupRestore="archive-restore", SearchOff="search-x", Save="save", RestartAlt="rotate-ccw", RepeatOne="repeat-1", Repeat="repeat", RemoveCircleOutline="circle-minus", RadioButtonUnchecked="circle", RadioButtonChecked="circle-check-big", Podcasts="podcast", OpenInNew="external-link", OpenInFull="maximize-2", CloseFullscreen="minimize-2", NorthWest="arrow-up-left", NightsStay="moon-star", NewReleases="sparkles", MenuOpen="panel-left-close", Link="link", LastPage="arrow-right-to-line", KeyboardReturn="corner-down-left", Key="key-round", IosShare="share", HighQuality="badge-check", Hearing="ear", HeadsetOff="headphone-off", DragHandle="grip-horizontal", DownloadForOffline="circle-arrow-down", Description="file-text", DeleteSweep="brush-cleaning", DeleteOutline="trash-2", CreateNewFolder="folder-plus", CloudOff="cloud-off", CleaningServices="brush-cleaning", Check="check", BookmarkRemove="bookmark-minus", BookmarkBorder="bookmark", BookmarkAdd="bookmark-plus", Bookmark="bookmark!", Bolt="zap", AspectRatio="scaling", ArrowDownward="arrow-down", ArrowUpward="arrow-up", PushPin="pin!", Unpin="pin-off", Trophy="trophy", Newspaper="newspaper", Guitar="guitar", Piano="piano", StarBorder="star", Star="star!", Clapperboard="clapperboard")
MIRROR = "QueueMusic KeyboardArrowRight ArrowBack VolumeUp VolumeOff PlaylistPlay PlaylistAdd Undo Redo KeyboardReturn MenuOpen OpenInNew LastPage".split()
f = lambda x: ("%.3f" % float(x)).rstrip("0").rstrip(".")
def path(e):
    g = lambda k, d=0: float(e.get(k, d)); t = e.tag.split("}")[1]
    if t == "path": return e.get("d")
    if t == "line": return f"M{f(g('x1'))} {f(g('y1'))}L{f(g('x2'))} {f(g('y2'))}"
    if t in ("circle", "ellipse"):
        rx = g("r") or g("rx"); ry = g("r") or g("ry"); x, y = g("cx"), g("cy"); return f"M{f(x-rx)} {f(y)}a{f(rx)} {f(ry)} 0 1 0 {f(2*rx)} 0a{f(rx)} {f(ry)} 0 1 0 {f(-2*rx)} 0z"
    if t in ("polyline", "polygon"):
        n = re.findall(r"[-\d.]+", e.get("points")); return "M" + "L".join(f"{n[i]} {n[i+1]}" for i in range(0, len(n), 2)) + ("z" if t == "polygon" else "")
    if t == "rect":
        x, y, w, h = g("x"), g("y"), g("width"), g("height"); r = g("rx") or g("ry")
        return f"M{f(x+r)} {f(y)}h{f(w-2*r)}a{f(r)} {f(r)} 0 0 1 {f(r)} {f(r)}v{f(h-2*r)}a{f(r)} {f(r)} 0 0 1 {f(-r)} {f(r)}h{f(-(w-2*r))}a{f(r)} {f(r)} 0 0 1 {f(-r)} {f(-r)}v{f(-(h-2*r))}a{f(r)} {f(r)} 0 0 1 {f(r)} {f(-r)}z"
    raise SystemExit("unknown shape " + t)
o = ['package app.bbmplay.ui', '', 'import androidx.compose.ui.graphics.*', 'import androidx.compose.ui.graphics.vector.*', 'import androidx.compose.ui.unit.dp', '',
 '// Made by tools/icons.py from Lucide (ISC licence, see LICENCES.txt): thin lines with round ends, all drawn on the same grid.',
 'private fun line(name: String, full: Boolean, mirror: Boolean, d: String) = lazy(LazyThreadSafetyMode.NONE) { ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = mirror).addPath(addPathNodes(d), fill = if (full) SolidColor(Color.Black) else null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round).build() }',
 'object Icons {']
def one(n):
    s = MAP[n]; full = s.endswith("!"); r = E.parse(os.path.join(sys.argv[1], s.rstrip("!") + ".svg")).getroot()
    # A small "m" at the start of a path means a place on the grid; behind another shape it would mean a step from there.
    d = "".join(re.sub(r"^m\s*(-?[\d.]+)[ ,]*(-?[\d.]+)[ ,]*(?=([-\d.])?)", lambda m: f"M{m[1]} {m[2]}" + ("l" if m[3] else ""), path(e).strip()) for e in r if isinstance(e.tag, str))
    return f'val {n} by line("{n}", {str(full).lower()}, {str(n in MIRROR).lower()}, "{d}")'
o += ['    object Rounded {'] + ['        ' + one(n) for n in MAP if n not in MIRROR] + ['    }', '    object AutoMirrored { object Rounded {'] + ['        ' + one(n) for n in MIRROR] + ['    } }', '}']
open(sys.argv[2], "w").write("\n".join(o) + "\n")
