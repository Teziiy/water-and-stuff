"""Builds every picture on the page from raw footage. usage: build.py FOOTAGE OUT [NAME ...] [--still]

FOOTAGE holds one folder of numbered pictures per clip, as saved by the "film" command of the test scenes (see README.md).
"""
import os
import sys
from functools import partial

import icon
from headers import Header
from logo import Logo
from waterline import *

# name: clip, size, water level in the frame, label, badge, options
FULL, HALF = (1280, 560), (800, 500)
CLIPS = {
    'open-sea': ('swell', FULL, .22, 'EVERY WAVE IS REAL GEOMETRY', None, dict(cy=.8, warm=.1, pop=1.28)),
    'storm': ('storm', HALF, .26, 'STORM SWELL', None, dict(cy=1, pop=1.2)),
    'moon': ('moon', HALF, .26, 'MOONLIGHT', None, dict(cy=.75, gain=1.35)),
    'coast': ('coast', HALF, .30, 'COMING HOME', None, dict(warm=.5)),
    'sunset': ('sunset', HALF, .30, 'LAST LIGHT', 'TIME LAPSE', dict(stop=46, blend=6, warm=.5)),
    'mirror': ('reflect', FULL, .42, 'MIRROR CALM', None, dict(cy=.62, warm=.3)),
    'boat': ('boat', HALF, .48, 'SEE THE BOTTOM', None, dict(cx=.62, cy=.8, zoom=1.15)),
    'wade': ('ripples', HALF, .48, 'LIGHT BENDS HERE', None, dict(cx=.35)),
    'falls': ('falls', FULL, .52, 'BEHIND THE FALLS', None, dict(cy=.72)),
    'dive': ('dive', (1280, 720), .62, 'CANNONBALL', 'SLOW MO X3', dict(start=6, blend=8)),
    'row': ('wake', HALF, .66, 'DRIPPING OARS', None, dict(cy=.6, blend=6)),
    'swim': ('swim', HALF, .66, 'SWIM THROUGH THE SUN', None, dict(cy=.6, blend=6)),
    'reef': ('reefswim', FULL, 1, 'WARM OCEAN', None, dict(cy=.6, pop=1.24)),
    'light': ('caustics', HALF, 1, 'DANCING LIGHT', None, dict(pop=1.1)),
    'above': ('lookup', HALF, 1, 'LOOK UP', None, dict(start=8)),
    'rays': ('beams', HALF, 1, 'SUNBEAMS', None, dict(pop=1.25)),
    'breach': ('surface', HALF, .9, 'COMING UP FOR AIR', None, dict(blend=8)),
    'menu': ('menu', (1280, 720), .40, None, None, dict(plain=True, blend=3, every=2)),
    'colour': ('colour', HALF, .32, 'ANY COLOUR', None, dict(cy=.8, every=1)),
    'height': ('height', HALF, .32, 'WAVE HEIGHT 0 TO 200%', None, dict(cy=.8, blend=8)),
}
WIPES = {
    'before-after': ('vcoast', 'mcoast', FULL, .18, dict(cy=.75)),
}
HEADERS = {
    'head-sea': ('swell', ('THE OPEN SEA', '0 M', .40), dict(cy=.70)),
    'head-clear': ('reflect', ('CRYSTAL CLEAR', '-2 M', .55), dict(cy=.60, tint=TURQUOISE)),
    'head-feel': ('dive', ('IT FEELS YOU', '-6 M', .70), dict(cy=.62, tint=TURQUOISE)),
    'head-under': ('reefswim', ('UNDER THE SURFACE', '-18 M', .88), dict(cy=.75, tint=TURQUOISE * .9)),
    'head-yours': ('colour', ('MAKE IT YOURS', '-1 M', .46), dict(cy=.85, tint=np.array([.45, .32, .85], np.float32))),
    'head-before': ('coast', ('BEFORE YOU DIVE', '+2 M', .24), dict(cy=.42, tint=TURQUOISE)),
}
FACTS = ['CLIENT-SIDE', 'NO SHADER PACK NEEDED', 'WORKS WITH SODIUM AND IRIS', 'NEVER TOUCHES YOUR WORLD']


def swing(t):
    """Where the divider of a before-and-after stands: rests on both sides, sweeps in between."""
    return .5 - .44 * math.tanh(1.7 * math.sin(2 * math.pi * t)) / math.tanh(1.7)


class Clip:
    def __init__(self, src, name):
        c, (w, h), level, label, badge, o = CLIPS[name]
        self.w, self.h, self.o = w, h, o
        f = clip(src, c, o.get('start', 0), o.get('stop'), o.get('every', 1))
        self.frames = loop([fit(i, w, h, o.get('cx', .5), o.get('cy', .5), o.get('zoom', 1.0)) for i in f], o.get('blend', 10))
        self.frame = Frame(w, h, level, label, badge, 1.0 if w > 1000 else 1.12, 1.5 if w > 1000 else 1.12)

    def __call__(self, i):
        o, img = self.o, self.frames[i]
        g = img.astype(np.float32) / 255 if o.get('plain') else grade(img, o.get('warm', 0.0), o.get('pop', 1.14))
        return self.frame.draw(np.clip(g * o.get('gain', 1.0), 0, 1), i / len(self.frames))


class Wipe:
    """The same path filmed twice, cut by a moving waterline that stands upright."""

    def __init__(self, src, name):
        a, b, (w, h), level, o = WIPES[name]
        cut = lambda c: loop([fit(i, w, h, .5, o['cy']) for i in clip(src, c)], 10)
        self.a, self.b, self.w, self.h = cut(a), cut(b), w, h
        self.frames = self.a
        self.frame = Frame(w, h, level)
        s, wt = 30, 3.9
        self.left = letters((h, w), 'VANILLA', 60, h - 78, s, wt, .17)
        tw = text_width('WATER & STUFF', s, wt, .17)
        self.right = letters((h, w), 'WATER & STUFF', w - 60 - tw, h - 78, s, wt, .17)

    def __call__(self, i):
        t = i / len(self.frames)
        w, h = self.w, self.h
        y, x = np.mgrid[0:h, 0:w].astype(np.float32)
        a, b = self.a[i].astype(np.float32) / 255, grade(self.b[i], 0, 1.08, .22, .1)
        edge = x - (w * swing(t) + surface(y, t, .8))
        lens = np.exp(-(edge / 26) ** 2)
        img = mix(sample(a, x + lens * 14, y), sample(b, x - lens * 22, y), np.clip(edge + .5, 0, 1))
        img = img + (np.exp(-np.abs(edge - 7) / 9) * .45 * (edge > 0))[..., None] * BRIGHT
        img = mix(img, np.broadcast_to(FOAM, img.shape), np.clip(np.exp(-np.abs(edge) / 3.2) * 1.4, 0, 1))
        for ink, side in ((self.left, edge < 0), (self.right, edge > 0)):  # each name shows only over its own half
            img = mix(img, img * .25, np.clip(1 - ink / 12, 0, 1) * .6 * side)
            img = mix(img, np.broadcast_to(FOAM, img.shape), np.clip(.5 - ink, 0, 1) * side)
        return self.frame.draw(np.clip(img, 0, 1), t)


class Head:
    def __init__(self, src, name):
        c, a, o = HEADERS[name]
        self.frames = loop(clip(src, c)[:46], 10)
        self.h = Header(*a, **o)

    def __call__(self, i):
        return self.h.draw(self.frames[i], i / len(self.frames))


class Top:
    def __init__(self, src, name):
        self.up = loop(clip(src, 'swell')[:58], 10)
        d = clip(src, 'reefswim')[30:55]
        self.down = d + d[-2:0:-1]  # there and back again, so the reef never jumps
        self.frames = self.up
        self.logo = Logo()

    def __call__(self, i):
        return self.logo.draw(self.up[i], self.down[i * len(self.down) // len(self.up)], i / len(self.up))


class Facts:
    """Four capsules of water in a row (two by two), each half full and sloshing."""

    def __init__(self, src, name):
        self.w, self.h, self.frames = 1440, 236, [0] * 36
        w, h, s, wt = self.w, self.h, 27, 3.7
        self.parts = []
        for k, text in enumerate(FACTS):
            x0, y0, bw, bh = 12 + (k % 2) * 714, 10 + (k // 2) * 112, 702, 100
            y, x = np.mgrid[0:h, 0:w].astype(np.float32)
            q = np.hypot(np.maximum(np.abs(x - x0 - bw / 2) - bw / 2 + bh / 2, 0), y - y0 - bh / 2) - bh / 2
            tw = text_width(text, s, wt, .16)
            self.parts.append((q, letters((h, w), text, x0 + (bw - tw) / 2, y0 + (bh - s) / 2, s, wt, .16), y0, bh, k))

    def __call__(self, i):
        t, w, h = i / len(self.frames), self.w, self.h
        y, x = np.mgrid[0:h, 0:w].astype(np.float32)
        img, alpha = np.zeros((h, w, 3), np.float32), np.zeros((h, w), np.float32)
        light = web((h, w), t, 58)
        for q, ink, y0, bh, k in self.parts:
            line = y0 + bh * .22 + surface(x, t, .62, k * 1.7)
            under = np.clip(y - line + .5, 0, 1)
            d = np.clip((y - line) / bh, 0, 1)
            wet = mix(BRIGHT * .62, DEEP * 1.6, d) + (light * .30 * (1 - d))[..., None] * BRIGHT
            c = mix(np.broadcast_to(np.array([.03, .10, .15], np.float32), img.shape), wet, under)
            c = mix(c, np.broadcast_to(FOAM, c.shape), np.exp(-np.abs(y - line) / 2.0))
            bulge = np.clip(-q / 20, 0, 1)
            c = c + ((1 - bulge) ** 2.5 * .38)[..., None] * BRIGHT + (np.exp(-((y - y0 - 13) / 5) ** 2) * bulge * .30)[..., None]
            c = mix(c, c * .2, np.clip(1 - ink / 7, 0, 1) * .7)
            c = mix(c, np.broadcast_to(FOAM, c.shape), np.clip(.5 - ink, 0, 1))
            k2 = np.clip(.5 - q, 0, 1)
            img, alpha = mix(img, c, k2), np.maximum(alpha, k2)
        return (np.dstack([np.clip(img, 0, 1), alpha]) * 255 + .5).astype(np.uint8)


def kind(name):
    return Clip if name in CLIPS else Wipe if name in WIPES else Head if name in HEADERS else Top if name == 'logo' else Facts


_piece = None


def _open(src, name):
    global _piece
    cv2.setNumThreads(1)
    _piece = kind(name)(src, name)


def _draw(i):
    return _piece(i)


def main():
    a = [v for v in sys.argv[1:] if v != '--still']
    still = '--still' in sys.argv
    src, out, names = a[0], a[1], a[2:] or ['icon', 'logo', 'facts', *HEADERS, *WIPES, *CLIPS]
    os.makedirs(out, exist_ok=True)
    if still:
        for n in names:
            p = kind(n)(src, n)
            Image.fromarray(p(int(len(p.frames) * .3))).save(f'{out}/{n}.png')
        return
    from concurrent.futures import ProcessPoolExecutor
    for n in names:
        if n == 'icon':
            icon.main(f'{out}/icon.gif')
            continue
        count = len(kind(n)(src, n).frames)
        with ProcessPoolExecutor(8, initializer=_open, initargs=(src, n)) as pool:
            fr = list(pool.map(_draw, range(count), chunksize=2))
        art = n in ('logo', 'facts') or n in HEADERS
        save(f'{out}/{n}.webp', fr, 60 if art else 50 * (CLIPS[n][5].get('every', 1) if n in CLIPS else 1), 60 if art else 46)


if __name__ == '__main__':
    main()
