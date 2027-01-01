"""Draws the 1-wave logo from its outline and writes every icon the apps use: python3 packaging/logo/icons.py"""
import os, re, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageFilter

P = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../')
# All measures belong to a sheet of 1254 x 1254 points.
TILE = (286, 123, 968, 818)
ONE = ('M680 211.3 L749 211.3 C770 211.3 787.4 229 787.4 250 L787.4 642 L811 642 C828 642 842 656 842 673 L842 690 C842 707 828 721 811 721 L543 721 '
       'C526 721 512 707 512 690 L512 673 C512 656 526 642 543 642 L590 642 L590 398 L472 459 C450 470 426.3 455 426.3 432 L426.3 377 C426.3 360 434 347.4 448 339 L641 221 C653 214 666 211.3 680 211.3 Z')
BARS = [(623.5, 478, 518), (655.5, 460, 536), (688.5, 436, 558.5), (721.5, 460, 536), (753.5, 478, 518)]; THICK = 19.5
# The colour runs along one line, from the deep side to the light one.
FROM, TO, STOPS = (430, 481), (832, 453), [(0, (176, 57, 251)), (.25, (180, 64, 251)), (.5, (187, 82, 251)), (.75, (197, 110, 251)), (1, (208, 146, 251))]

def outline(d, sx=1.0, sy=1.0, dx=0.0, dy=0.0):
    n = [float(x) if re.match(r'[-\d.]', x) else x for x in re.findall(r'[A-Z]|-?[\d.]+', d)]; out = []; i = 0
    while i < len(n):
        c = n[i]; i += 1
        if c in 'ML': out.append((n[i], n[i + 1])); i += 2
        elif c == 'C':
            a, (b, q, e) = out[-1], [(n[i + k], n[i + k + 1]) for k in (0, 2, 4)]; i += 6
            for t in np.linspace(0, 1, 40)[1:]: out.append(tuple((1 - t) ** 3 * a[k] + 3 * (1 - t) ** 2 * t * b[k] + 3 * (1 - t) * t * t * q[k] + t ** 3 * e[k] for k in (0, 1)))
    return [(x * sx + dx, y * sy + dy) for x, y in out]

def squircle(x0, y0, x1, y1, r):
    """Corners that begin softly, as on a phone's own icons."""
    k = 1.0 * r; a = 0.47 * k
    return (f'M{x0+k} {y0} L{x1-k} {y0} C{x1-a} {y0} {x1} {y0+a} {x1} {y0+k} L{x1} {y1-k} C{x1} {y1-a} {x1-a} {y1} {x1-k} {y1} L{x0+k} {y1} C{x0+a} {y1} {x0} {y1-a} {x0} {y1-k} L{x0} {y0+k} C{x0} {y0+a} {x0+a} {y0} {x0+k} {y0} Z')

def bar(x, a, b):
    r = THICK / 2; h = r * .5523
    return f'M{x-r} {a+r} C{x-r} {a+r-h} {x-h} {a} {x} {a} C{x+h} {a} {x+r} {a+r-h} {x+r} {a+r} L{x+r} {b-r} C{x+r} {b-r+h} {x+h} {b} {x} {b} C{x-h} {b} {x-r} {b-r+h} {x-r} {b-r} Z'

def draw(w, h, scale, cx, cy, tile=None, bars=True, corner=0.238, rim=False, bg=None):
    """The figure with its middle at (cx, cy); [tile] is the side of the black square around it."""
    z = 4 if max(w, h) > 256 else 8; W, H = w * z, h * z; s = scale * z; mx, my = 634.5, 466.5; dx, dy = cx * z - mx * s, cy * z - my * s
    im = Image.new('RGBA', (W, H), bg or (0, 0, 0, 0))
    def fill(poly, paint):
        m = Image.new('L', (W, H)); ImageDraw.Draw(m).polygon(poly, fill=255); im.paste(paint, (0, 0), m) if isinstance(paint, Image.Image) else im.paste(paint, (0, 0, W, H), m)
    if tile:
        t = tile * z; x0, y0 = (W - t) / 2, (H - t) / 2; r = t * corner
        if rim:  # a hair of light, so that the black square has an edge on black ground too
            g = np.linspace(92, 34, H)[:, None] * np.ones((1, W)); fill(outline(squircle(x0, y0, x0 + t, y0 + t, r)), Image.fromarray(np.dstack([g * .93, g * .88, g, np.full((H, W), 255)]).astype('uint8'), 'RGBA')); e = max(t * .006, z * .8); x0 += e; y0 += e; t -= 2 * e; r -= e
        fill(outline(squircle(x0, y0, x0 + t, y0 + t, r)), (0, 0, 0, 255))
    yy, xx = np.mgrid[0:H, 0:W]; v = np.array(TO, float) - FROM; p = np.clip((((xx - dx) / s - FROM[0]) * v[0] + ((yy - dy) / s - FROM[1]) * v[1]) / (v @ v), 0, 1)
    col = np.dstack([np.interp(p, [q for q, _ in STOPS], [c[k] for _, c in STOPS]) for k in range(3)] + [np.full((H, W), 255.)]).astype('uint8')
    fill(outline(ONE, s, s, dx, dy), Image.fromarray(col, 'RGBA'))
    if bars:
        for b in BARS: fill(outline(bar(*b), s, s, dx, dy), (255, 255, 255, 255))
    return im.resize((w, h), Image.LANCZOS)

def icon(n):
    """The square; the figure grows a little where the picture is small."""
    side = n if n <= 32 else n * .96
    k = side / (TILE[2] - TILE[0]); g = k * (1.16 if n <= 24 else 1.08 if n <= 48 else 1.0)  # it stands a little to the right of the middle, as drawn
    return draw(n, n, g, n / 2 + (7.5 * k if n > 48 else 0), n / 2 - (4 * k if n > 48 else 0), side, n > 20, 0.238, n > 48)

def mac(n):
    """The square as the Dock wants it: a tenth of the picture stays free on every side."""
    side = n * 824 / 1024; k = side / (TILE[2] - TILE[0])
    return draw(n, n, k * (1.08 if n <= 32 else 1.0), n / 2 + 7.5 * k, n / 2 - 4 * k, side, n > 32, 0.238, n > 64)

def icns(to):
    """An .icns is a row of named PNGs. Every size is drawn for itself; the names say which screen it is for."""
    import io, struct
    def png(n): b = io.BytesIO(); mac(n).save(b, 'PNG', optimize=True); return b.getvalue()
    pics = {n: png(n) for n in (16, 32, 64, 128, 256, 512, 1024)}
    parts = [(b'icp4', 16), (b'icp5', 32), (b'ic11', 32), (b'ic12', 64), (b'ic07', 128), (b'ic13', 256), (b'ic08', 256), (b'ic14', 512), (b'ic09', 512), (b'ic10', 1024)]
    body = b''.join(k + struct.pack('>I', len(pics[n]) + 8) + pics[n] for k, n in parts)
    open(to, 'wb').write(b'icns' + struct.pack('>I', len(body) + 8) + body)

def place(d, s, dx, dy): return re.sub(r'(-?[\d.]+) (-?[\d.]+)', lambda m: f'{float(m[1])*s+dx:.2f},{float(m[2])*s+dy:.2f}', d)

if __name__ == '__main__':
    icon(512).save(P + 'shared/res/raw/badge.webp', lossless=True, method=6)
    for n in (16, 24, 32, 48, 64, 128, 256, 512): icon(n).save(P + f'desktop/icons/{n}.png', optimize=True)
    # Every size is drawn for itself, not shrunk.
    sizes = (256, 128, 64, 48, 40, 32, 24, 20, 16); pics = [icon(n) for n in sizes]
    pics[0].save(P + 'desktop/icons/1-wave.ico', sizes=[(n, n) for n in sizes], append_images=pics[1:])
    icns(P + 'desktop/icons/1-wave.icns')
    R = P + 'android/src/main/res/'; icon(288).save(R + 'drawable-nodpi/ic_badge.webp', lossless=True)
    # Android cuts the shape itself: 108 dp, of which the middle 66 always show.
    X = '<vector xmlns:android="http://schemas.android.com/apk/res/android"'; s = 51 / 509; dx, dy = 54 - 634.5 * s, 54 - 466.5 * s
    grad = (f'<aapt:attr name="android:fillColor"><gradient android:type="linear" android:startX="{FROM[0]*s+dx:.2f}" android:startY="{FROM[1]*s+dy:.2f}" android:endX="{TO[0]*s+dx:.2f}" android:endY="{TO[1]*s+dy:.2f}">'
            + ''.join('<item android:offset="%s" android:color="#FF%02X%02X%02X"/>' % (q, *c) for q, c in STOPS) + '</gradient></aapt:attr>')
    big = 'android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108"'; bars = ' '.join(place(bar(*b), s, dx, dy) for b in BARS)
    open(R + 'drawable/ic_front.xml', 'w').write(f'{X} xmlns:aapt="http://schemas.android.com/aapt" {big}><path android:pathData="{place(ONE, s, dx, dy)}">{grad}</path><path android:fillColor="#FFFFFFFF" android:pathData="{bars}"/></vector>\n')
    # In one colour the wave is cut out of the figure.
    def one(size, k):
        m = size / 2; d = [m - 634.5 * k, m - 466.5 * k]
        return f'{X} android:width="{size}dp" android:height="{size}dp" android:viewportWidth="{size}" android:viewportHeight="{size}"><path android:fillColor="#FFFFFFFF" android:fillType="evenOdd" android:pathData="{place(ONE, k, *d)} {" ".join(place(bar(*b), k, *d) for b in BARS)}"/></vector>\n'
    open(R + 'drawable/ic_mono.xml', 'w').write(one(108, s)); open(R + 'drawable/ic_note.xml', 'w').write(one(24, 21.5 / 509))
    # The whole sign, with its name and "Premium": every letter an outline, so that no font is needed and nothing turns to pixels.
    font = lambda w: next(os.path.join(a, x) for a, _, l in os.walk(P + 'shared') for x in l if x.startswith(f'figtree_{w}'))
    def letters(text, w, size, x, y, middle=True, tight=0.0):
        from fontTools.ttLib import TTFont; from fontTools.pens.svgPathPen import SVGPathPen; from fontTools.pens.transformPen import TransformPen; from fontTools.pens.boundsPen import BoundsPen
        f = TTFont(font(w)); g = f.getGlyphSet(); names = [f.getBestCmap()[ord(c)] for c in text]; k = size / f['head'].unitsPerEm; at = 0; places = []
        for n in names: places.append(at); at += g[n].width + tight / k
        a, b = BoundsPen(g), BoundsPen(g); g[names[0]].draw(a); g[names[-1]].draw(b); left, right = a.bounds[0], places[-1] + b.bounds[2]; x -= k * (left + right) / 2 if middle else k * left; pen = SVGPathPen(g, lambda v: f'{v:.2f}')
        for n, q in zip(names, places): g[n].draw(TransformPen(pen, (k, 0, 0, -k, x + q * k, y)))
        return pen.getCommands(), k * (right - left)
    def word(*a, **o): d, wide = letters(*a, **o); return f'<path d="{d}" fill="%s"/>', wide
    # The same outlines for the app itself, which draws the logo anew at every size. The words begin at 0, 0 and keep the measures of the sign.
    def bounds(d):
        from fontTools.pens.boundsPen import BoundsPen; from fontTools.svgLib.path import parse_path
        q = BoundsPen(None); parse_path(d, q); return q.bounds
    def set_down(*a, **o): _, top, _, low = bounds(letters(*a, 0, 0, False, **o)[0]); d, wide = letters(*a, 0, -top, False, **o); return d, wide, low - top
    NAME, NW, NH = set_down('1-wave', 800, 177.5, tight=-1.5); PREM, PW, PH = set_down('Premium', 600, 108 * .636, tight=108 * .006)
    L = lambda c: '0xFF%02X%02X%02X' % c
    open(P + 'shared/src/app/bbmplay/ui/LogoArt.kt', 'w').write('package app.bbmplay.ui\n\n/** Written by packaging/logo/icons.py: the logo on a square of 682 points. */\ninternal object LogoArt {\n'
        f'    const val TILE = "{place(squircle(0, 0, 682, 682, 162), 1, 0, 0)}"\n    const val ONE = "{place(ONE, 1, -286, -129.5)}"\n    const val WAVE = "{" ".join(place(bar(*b), 1, -286, -129.5) for b in BARS)}"\n'
        f'    const val X0 = {FROM[0]-286}f; const val Y0 = {FROM[1]-129.5}f; const val X1 = {TO[0]-286}f; const val Y1 = {TO[1]-129.5}f\n    val stops = arrayOf({", ".join(f"{q}f to {L(c)}" for q, c in STOPS)})\n'
        f'    /** "1-wave" and "Premium" as outlines, at the size they have below the square. */\n    const val NAME = "{NAME}"\n    const val NAME_W = {NW:.2f}f; const val NAME_H = {NH:.2f}f\n    const val PREMIUM = "{PREM}"\n    const val PREMIUM_W = {PW:.2f}f; const val PREMIUM_H = {PH:.2f}f\n}}\n')
    # The start picture of Android, always on dark ground. From Android 12 the system shows the mark itself and only the words are ours; before that, all of it is.
    def group(x, y, k, *parts): return f'<group android:translateX="{x:.2f}" android:translateY="{y:.2f}" android:scaleX="{k:.5f}" android:scaleY="{k:.5f}">{"".join(parts)}</group>'
    def shape(d, fill, more=''): return f'<path android:pathData="{d}" android:fillColor="{fill}"{more}/>'
    def lit(d, x0, y0, x1, y1, stops): return f'<path android:pathData="{d}"><aapt:attr name="android:fillColor"><gradient android:type="linear" android:startX="{x0}" android:startY="{y0}" android:endX="{x1}" android:endY="{y1}">' + ''.join(f'<item android:offset="{q}" android:color="{c}"/>' for q, c in stops) + '</gradient></aapt:attr></path>'
    capsule = 'M54 2 L384 2 C413 2 436 25 436 54 C436 83 413 106 384 106 L54 106 C25 106 2 83 2 54 C2 25 25 2 54 2 Z'
    words = lambda x, y, k: (group(x - NW * k / 2, y, k, shape(NAME, '#FFFFFFFF')) + group(x - 219 * k, y + (NH + 46) * k, k, lit(capsule, 0, 0, 0, 108, [(0, '#FF4B3B66'), (1, '#FF2C2240')]), shape(capsule, '#00000000', ' android:strokeColor="#FF8D7BB0" android:strokeWidth="3.5"'))
        + group(x - PW * k / 2, y + (NH + 46 + 54) * k - PH * k / 2, k, shape(PREM, '#FFF3ECFF')))
    head = lambda w, h: f'{X} xmlns:aapt="http://schemas.android.com/aapt" android:width="{w}dp" android:height="{h}dp" android:viewportWidth="{w}" android:viewportHeight="{h}">'
    open(R + 'drawable/opening_words.xml', 'w').write(head(200, 80) + words(100, 6, .24) + '</vector>\n')
    q = .235; T = [(o, '#FF%02X%02X%02X' % c) for o, c in STOPS]
    open(R + 'drawable/opening_sign.xml', 'w').write(head(180, 250) + group(90 - 341 * q, 4, q, shape(place(squircle(0, 0, 682, 682, 162), 1, 0, 0), '#FF000000', ' android:strokeColor="#FF3A3742" android:strokeWidth="5"'),
        lit(place(ONE, 1, -286, -129.5), FROM[0] - 286, FROM[1] - 129.5, TO[0] - 286, TO[1] - 129.5, T), shape(' '.join(place(bar(*b), 1, -286, -129.5) for b in BARS), '#FFFFFFFF')) + words(90, 4 + (682 + 56) * q, q) + '</vector>\n')
    st = ''.join('<stop offset="%s" stop-color="#%02x%02x%02x"/>' % (q, *c) for q, c in STOPS); x0, y0, x1, y1 = 286, 129.5, 968, 811.5
    defs = (f'<linearGradient id="g" gradientUnits="userSpaceOnUse" x1="{FROM[0]}" y1="{FROM[1]}" x2="{TO[0]}" y2="{TO[1]}">{st}</linearGradient>'
            '<linearGradient id="rim" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#5a5662"/><stop offset="1" stop-color="#211f26"/></linearGradient>')
    RIM = ' stroke="url(#rim)" stroke-width="5"'
    mark = lambda rim: f'<path d="{squircle(x0, y0, x1, y1, 162)}"{RIM if rim else ''}/><path fill="url(#g)" d="{ONE}"/><path fill="#fff" d="{" ".join(bar(*b) for b in BARS)}"/>'
    def pill(cx, cy, w, h, dark):
        a, b, edge, ink, sh = ('#4b3b66', '#2c2240', '#8d7bb0', '#f3ecff', '.45') if dark else ('#f1ecfb', '#dcd1f4', '#ffffff', '#1f2230', '.16')
        d = f'<linearGradient id="p" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="{a}"/><stop offset="1" stop-color="{b}"/></linearGradient><linearGradient id="l" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#fff" stop-opacity="{.22 if dark else .45}"/><stop offset="1" stop-color="#fff" stop-opacity="0"/></linearGradient><filter id="s" x="-30%" y="-60%" width="160%" height="260%"><feGaussianBlur stdDeviation="{h*.13:.1f}"/></filter>'
        R = lambda x, y, w, h, more: f'<rect x="{x:.1f}" y="{y:.1f}" width="{w:.1f}" height="{h:.1f}" rx="{h/2:.1f}" {more}/>'
        t, _ = word('Premium', 600, h * .636, cx, cy + h * .224, tight=h * .006)
        return d, R(cx-w/2+w*.03, cy-h/2+h*.16, w*.94, h, f'fill="#3a1d66" opacity="{sh}" filter="url(#s)"') + R(cx-w/2, cy-h/2, w, h, f'fill="url(#p)" stroke="{edge}" stroke-width="{h*.032:.1f}"') + R(cx-w/2+h*.09, cy-h/2+h*.06, w-h*.18, h*.44, 'fill="url(#l)"') + t % ink
    def sign(dark, ground=None):
        d, q = pill(627, 1094, 438, 108, dark); n, wide = word('1-wave', 800, 177.5, 631, 992, tight=-1.5)
        back = f'<rect x="0" y="0" width="1254" height="1254" fill="{ground}"/>' if ground else ''
        return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{"0 0 1254 1254" if ground else "227 100 800 1090"}"><defs>{defs}{d}</defs>{back}{mark(dark)}{n % ("#fff" if dark else "#000")}{q}</svg>\n'
    O = P + 'packaging/logo/'
    open(O + '1-wave.svg', 'w').write(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="283 126.5 688 688"><defs>{defs}</defs>{mark(False)}</svg>\n')
    open(O + '1-wave-premium.svg', 'w').write(sign(False)); open(O + '1-wave-premium-dark.svg', 'w').write(sign(True)); open(O + '1-wave-premium-light-ground.svg', 'w').write(sign(False, '#edf2fa')); open(O + '1-wave-premium-dark-ground.svg', 'w').write(sign(True, '#08060d'))
    # The television's banner, 640 x 360
    d, q = pill(948, 456, 330, 84, True); n, _ = word('1-wave', 800, 172, 590, 366, False, -1.5)
    open(O + 'banner.svg', 'w').write(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1280 720"><defs>{defs}{d}<radialGradient id="a" cx=".25" cy=".5" r=".55"><stop offset="0" stop-color="#5a2391"/><stop offset="1" stop-color="#08060d"/></radialGradient></defs><rect width="1280" height="720" fill="url(#a)"/><g transform="translate(90 140) scale({440/682:.5f}) translate(-286 -129.5)">{mark(True)}</g>{n % "#fff"}<g transform="translate(-193 0)">{q}</g></svg>\n')
