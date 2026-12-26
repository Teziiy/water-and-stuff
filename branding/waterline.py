"""The Waterline: lettering, water and frames for the Water & Stuff pages.

Letters are strokes drawn for this mod, turned into distance fields. That gives them a rounded, liquid surface with a
direction at every pixel, so they can bend and catch light like water does. Nothing here uses a font file.
"""
import glob
import io
import math

import cv2
import numpy as np
from PIL import Image

FOAM = np.array([0.94, 0.99, 0.985], np.float32)
TURQUOISE = np.array([0.063, 0.627, 0.659], np.float32)  # the mod's own standard colour, #10A0A8
BRIGHT = np.array([0.20, 0.90, 0.86], np.float32)
DEEP = np.array([0.010, 0.120, 0.185], np.float32)
CORAL = np.array([1.0, 0.42, 0.27], np.float32)


# ---- letters: strokes on a grid where capitals are 1 high -------------------------------------------------------------

def _arc(cx, cy, rx, ry, a, b):
    n = max(4, int(abs(b - a) / 9))
    return [(cx + rx * math.cos(math.radians(a + (b - a) * i / n)), cy + ry * math.sin(math.radians(a + (b - a) * i / n))) for i in range(n + 1)]


def _curve(p):
    out = []
    for i in range(len(p) - 1):
        a, b, c, d = p[max(i - 1, 0)], p[i], p[i + 1], p[min(i + 2, len(p) - 1)]
        for k in range(6):
            f = k / 6
            out.append(tuple(0.5 * (2 * b[j] + (c[j] - a[j]) * f + (2 * a[j] - 5 * b[j] + 4 * c[j] - d[j]) * f * f + (3 * b[j] - a[j] - 3 * c[j] + d[j]) * f ** 3) for j in (0, 1)))
    return out + [p[-1]]


_O = _arc(.36, .36, .36, .36, -180, 0) + _arc(.36, .64, .36, .36, 0, 180) + [(0, .36)]
_S = _arc(.32, .25, .29, .25, -28, -270) + _arc(.32, .75, .31, .25, -90, 155)
GLYPHS = {
    'A': [[(0, 1), (.36, 0), (.72, 1)], [(.13, .68), (.59, .68)]],
    'B': [[(0, .48), (0, 0)] + _arc(.32, .24, .25, .24, -90, 90) + [(0, .48), (0, 1)] + _arc(.36, .74, .27, .26, 90, -90)],
    'C': [_arc(.36, .36, .36, .36, -35, -180) + _arc(.36, .64, .36, .36, 180, 35)],
    'D': [[(0, 1), (0, 0)] + _arc(.29, .38, .38, .38, -90, 0) + _arc(.29, .62, .38, .38, 0, 90) + [(0, 1)]],
    'E': [[(.54, 0), (0, 0), (0, 1), (.54, 1)], [(0, .5), (.44, .5)]],
    'F': [[(.54, 0), (0, 0), (0, 1)], [(0, .5), (.42, .5)]],
    'G': [_arc(.36, .36, .36, .36, -35, -180) + _arc(.36, .64, .36, .36, 180, 0) + [(.72, .54), (.44, .54)]],
    'H': [[(0, 0), (0, 1)], [(.62, 0), (.62, 1)], [(0, .5), (.62, .5)]],
    'I': [[(0, 0), (0, 1)]],
    'J': [[(.48, 0), (.48, .72)] + _arc(.24, .72, .24, .28, 0, 170)],
    'K': [[(0, 0), (0, 1)], [(.58, 0), (0, .58)], [(.21, .38), (.62, 1)]],
    'L': [[(0, 0), (0, 1), (.5, 1)]],
    'M': [[(0, 1), (0, 0), (.41, .58), (.82, 0), (.82, 1)]],
    'N': [[(0, 1), (0, 0), (.64, 1), (.64, 0)]],
    'O': [_O],
    'P': [[(0, 1), (0, 0)] + _arc(.34, .29, .28, .29, -90, 90) + [(0, .58)]],
    'Q': [_O, [(.44, .72), (.74, 1.04)]],
    'R': [[(0, 1), (0, 0)] + _arc(.34, .28, .28, .28, -90, 90) + [(0, .56)], [(.32, .56), (.64, 1)]],
    'S': [_S],
    'T': [[(0, 0), (.68, 0)], [(.34, 0), (.34, 1)]],
    'U': [[(0, 0)] + _arc(.33, .67, .33, .33, 180, 0) + [(.66, 0)]],
    'V': [[(0, 0), (.35, 1), (.70, 0)]],
    'W': [[(0, 0), (.25, 1), (.52, .30), (.79, 1), (1.04, 0)]],
    'X': [[(0, 0), (.64, 1)], [(.64, 0), (0, 1)]],
    'Y': [[(0, 0), (.34, .50), (.68, 0)], [(.34, .50), (.34, 1)]],
    'Z': [[(0, 0), (.62, 0), (0, 1), (.62, 1)]],
    '&': [_curve([(.76, 1), (.50, .70), (.20, .34), (.17, .13), (.33, 0), (.49, .12), (.43, .30), (.15, .52), (.02, .76), (.18, .98), (.46, .95), (.66, .74), (.76, .54)])],
    '0': [_arc(.31, .32, .31, .32, -180, 0) + _arc(.31, .68, .31, .32, 0, 180) + [(0, .32)]],
    '1': [[(0, .2), (.24, 0), (.24, 1)]],
    '2': [_arc(.30, .29, .29, .29, -170, 25) + [(0, 1), (.60, 1)]],
    '3': [_arc(.28, .25, .28, .25, -150, 90) + _arc(.28, .74, .31, .26, -90, 150)],
    '4': [[(.46, 1), (.46, 0), (0, .70), (.64, .70)]],
    '5': [[(.54, 0), (.08, 0), (.05, .45)] + _arc(.28, .69, .31, .31, -115, 150)],
    '6': [[(.46, 0), (.06, .52)] + _arc(.30, .69, .30, .31, -180, 180)],
    '7': [[(0, 0), (.58, 0), (.20, 1)]],
    '8': [_arc(.30, .25, .26, .25, -90, 270), _arc(.30, .75, .30, .25, -90, 270)],
    '9': [_arc(.30, .31, .30, .31, 0, 360) + [(.54, .50), (.14, 1)]],
    '.': [[(0, 1), (0, 1.001)]], ',': [[(.05, 1), (0, 1.16)]], '!': [[(0, 0), (0, .66)], [(0, 1), (0, 1.001)]],
    '-': [[(0, .55), (.32, .55)]], '+': [[(0, .55), (.44, .55)], [(.22, .33), (.22, .77)]], "'": [[(0, 0), (0, .16)]],
    ':': [[(0, .34), (0, .341)], [(0, .92), (0, .921)]], '/': [[(0, 1), (.42, 0)]], '>': [[(0, .2), (.4, .55), (0, .9)]],
    '?': [_arc(.28, .27, .27, .27, -170, 60) + [(.28, .64)], [(.28, 1), (.28, 1.001)]],
    '%': [_arc(.13, .17, .13, .17, 0, 360), _arc(.57, .83, .13, .17, 0, 360), [(.62, 0), (.08, 1)]],
}
SPACE = .40


def text_width(text, size, weight, gap=.12):
    w = 0
    for ch in text:
        w += SPACE * size if ch == ' ' else (max(x for s in GLYPHS[ch] for x, _ in s) + gap) * size + 2 * weight
    return w - gap * size


def letters(shape, text, x, y, size, weight, gap=.12, melt=.0, into=None):
    """Signed distance (pixels, negative inside) of a line of text whose capitals start at (x, y) and are `size` high."""
    h, w = shape
    d = np.full(shape, 1e4, np.float32) if into is None else into
    cx = x + weight
    for ch in text:
        if ch == ' ':
            cx += SPACE * size
            continue
        g = GLYPHS[ch]
        gw = max(px for s in g for px, _ in s) * size
        pad = int(weight * 2 + size * .25) + 8
        x0, x1 = max(0, int(cx - pad)), min(w, int(cx + gw + pad))
        y0, y1 = max(0, int(y - pad)), min(h, int(y + size * 1.2 + pad))
        if x1 > x0 and y1 > y0:
            gy, gx = np.mgrid[y0:y1, x0:x1].astype(np.float32)
            best = np.full(gx.shape, 1e4, np.float32)
            for s in g:
                line = np.full(gx.shape, 1e4, np.float32)
                for (ax, ay), (bx, by) in zip(s, s[1:]):
                    ax, ay, bx, by = cx + ax * size, y + ay * size, cx + bx * size, y + by * size
                    vx, vy = bx - ax, by - ay
                    t = np.clip(((gx - ax) * vx + (gy - ay) * vy) / max(vx * vx + vy * vy, 1e-6), 0, 1)
                    line = np.minimum(line, np.hypot(gx - ax - vx * t, gy - ay - vy * t))
                if melt > 0:  # strokes run together where they meet, like drops do
                    k = np.clip(.5 + .5 * (best - line) / melt, 0, 1)
                    best = best * (1 - k) + line * k - melt * k * (1 - k)
                else:
                    best = np.minimum(best, line)
            d[y0:y1, x0:x1] = np.minimum(d[y0:y1, x0:x1], best - weight)
        cx += gw + 2 * weight + gap * size
    return d


# ---- water ------------------------------------------------------------------------------------------------------------

def surface(x, t, size=1.0, seed=0.0):
    """Height of a waterline at x (pixels) for t = 0..1. Ends exactly where it began, so it loops."""
    a = 2 * math.pi
    return size * (6.0 * np.sin(x / 95 + a * t + seed) + 3.4 * np.sin(x / 41 - a * 2 * t + 1.3 + seed) + 1.7 * np.sin(x / 19 + a * 3 * t + 4.1 + seed))


def web(shape, t, cell=70.0, seed=3):
    """Looping light pattern as on the bed of shallow water: the borders of slowly moving cells."""
    h, w = shape
    sh, sw = h // 2 + 1, w // 2 + 1
    y, x = np.mgrid[0:sh, 0:sw].astype(np.float32) * 2 / cell
    a = 2 * math.pi * t
    x, y = x + .18 * np.sin(y * 1.7 + a), y + .18 * np.sin(x * 1.3 - a)
    ix, iy = np.floor(x), np.floor(y)
    d1, d2 = np.full(x.shape, 9, np.float32), np.full(x.shape, 9, np.float32)
    for oy in (-1, 0, 1):
        for ox in (-1, 0, 1):
            cx, cy = ix + ox, iy + oy
            r = np.sin(cx * 127.1 + cy * 311.7 + seed) * 43758.5453
            r = r - np.floor(r)
            q = np.sin(cx * 269.5 + cy * 183.3 + seed) * 24634.6345
            q = q - np.floor(q)
            px, py = cx + .5 + .36 * np.sin(a + 6.283 * r), cy + .5 + .36 * np.cos(a + 6.283 * q)
            d = np.hypot(x - px, y - py)
            d2 = np.where(d < d1, d1, np.minimum(d2, d))
            d1 = np.minimum(d1, d)
    c = np.exp(-(d2 - d1) * 9.0)
    return cv2.resize(c.astype(np.float32), (w, h), interpolation=cv2.INTER_CUBIC)[:h, :w]


def sample(img, x, y):
    return cv2.remap(img, x.astype(np.float32), y.astype(np.float32), cv2.INTER_LINEAR, borderMode=cv2.BORDER_REFLECT_101)


def mix(a, b, k):
    k = np.asarray(k, np.float32)
    if k.ndim == 2:
        k = k[..., None]
    return a * (1 - k) + b * k


def step(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def liquid(base, d, bulk, under, t, tint=TURQUOISE, solid=.55, light=None):
    """Draws a distance field as rounded water glass over a picture. `under` (0..1) says which pixels lie below the surface."""
    h, w = d.shape
    y, x = np.mgrid[0:h, 0:w].astype(np.float32)
    k = np.clip(-d / bulk, 0, 1)
    dome = np.sqrt(np.clip(1 - (1 - k) ** 2, 0, 1)) * bulk
    dome = cv2.GaussianBlur(dome, (0, 0), max(bulk * .07, .6))
    nx, ny = cv2.Sobel(dome, cv2.CV_32F, 1, 0, scale=.125), cv2.Sobel(dome, cv2.CV_32F, 0, 1, scale=.125)
    inv = 1 / np.sqrt(nx * nx + ny * ny + 1)
    nx, ny, nz = -nx * inv, -ny * inv, inv
    cover = np.clip(.5 - d, 0, 1)
    # A soft shadow lifts the letters off the picture.
    shade = cv2.GaussianBlur(np.clip(1 - (d - bulk * .1) / (bulk * .9), 0, 1), (0, 0), bulk * .35)
    out = mix(base, base * np.array([.10, .34, .46], np.float32), np.roll(shade, int(bulk * .28), 0) * .62)
    bent = sample(base, x - nx * bulk * 1.9, y - ny * bulk * 1.9)
    lamp = np.clip(nx * -.42 + ny * -.74 + nz * .52, 0, 1)
    rim = (1 - nz) ** 1.6
    # out of the water: wet white, with the sky in its shoulders and turquoise gathering along the lower edges
    fall = np.clip(ny, 0, 1)[..., None]
    dry = mix(bent * .30 + FOAM * .76, FOAM * 1.06, lamp[..., None] * .85) * (.74 + .34 * lamp[..., None])
    dry = mix(dry, BRIGHT * .55 + bent * .45, fall ** 1.3 * .80) + rim[..., None] * np.array([.0, .12, .15], np.float32)
    wet = mix(bent * 1.05, tint * 1.25 + bent * .25, solid) * (.55 + .75 * lamp[..., None]) + rim[..., None] * BRIGHT * .42
    if light is not None:
        wet = wet + (light * (.35 + .65 * nz))[..., None] * np.array([.55, 1.0, .92], np.float32) * .75
    face = mix(dry, wet, under)
    spark = np.clip(nx * -.50 + ny * -.62 + nz * .604, 0, 1)
    face = face + (spark ** 60 * 1.1 + spark ** 14 * .22)[..., None]
    back = np.clip(nx * .45 + ny * .72 + nz * .3, 0, 1) ** 8  # light that comes out at the lower edge
    face = face + back[..., None] * mix(FOAM * .22, BRIGHT * .55, under)
    return mix(out, face, cover)


def grade(img, warm=0.0, pop=1.14, bloom=.28, vignette=.34):
    """Colour, glow and a darker edge for real footage. Nothing is drawn in."""
    f = img.astype(np.float32) / 255
    lum = (f @ np.array([.299, .587, .114], np.float32))[..., None]
    f = lum + (f - lum) * pop
    f = f + (f - .5) * .10 * (1 - np.abs(2 * f - 1))
    f[..., 0] += .030 * warm
    f[..., 2] -= .026 * warm
    glow = cv2.GaussianBlur(np.clip(f - .62, 0, 1), (0, 0), img.shape[1] / 70)
    f = 1 - (1 - np.clip(f, 0, 1)) * (1 - np.clip(glow * bloom * 2.2, 0, 1))
    h, w = f.shape[:2]
    y, x = np.mgrid[-1:1:h * 1j, -1:1:w * 1j].astype(np.float32)
    return np.clip(f * (1 - vignette * step(.55, 1.65, np.hypot(x * 1.02, y)))[..., None], 0, 1)


# ---- frames -----------------------------------------------------------------------------------------------------------

def rounded(shape, inset, radius):
    h, w = shape
    y, x = np.mgrid[0:h, 0:w].astype(np.float32)
    qx, qy = np.abs(x - (w - 1) / 2) - (w / 2 - inset - radius), np.abs(y - (h - 1) / 2) - (h / 2 - inset - radius)
    return np.hypot(np.maximum(qx, 0), np.maximum(qy, 0)) + np.minimum(np.maximum(qx, qy), 0) - radius


class Frame:
    """A glass frame that is filled with water up to `level` (0..1 from the bottom). Deeper sections are fuller."""

    def __init__(self, w, h, level, label=None, badge=None, scale=1.0, words=None):
        self.w, self.h, self.level, self.s, self.words = w, h, level, scale, words or scale
        s = scale
        self.outer = rounded((h, w), 1, 30 * s)
        self.inner = rounded((h, w), 11 * s, 21 * s)
        ring = np.minimum(np.clip(-self.outer, 0, None), np.clip(self.inner, 0, None))
        self.ring = np.clip(.5 - self.outer, 0, 1) * np.clip(.5 + self.inner, 0, 1)
        self.round = np.clip(ring / (5 * s), 0, 1)
        self.y, self.x = np.mgrid[0:h, 0:w].astype(np.float32)
        # The diver's scale: marks along the left edge.
        self.marks = np.zeros((h, w), np.float32)
        n = max(4, int(h / (26 * s)))
        for i in range(1, n):
            yy = int(h * i / n)
            if 34 * s < yy < h - 34 * s:
                self.marks[yy:yy + max(1, round(2 * s)), int(11 * s):int((11 + (18 if i % 5 == 0 else 9)) * s)] = 1
        self.tags = []
        if label:
            self._tag(label, 'left')
        if badge:
            self._tag(badge, 'right')

    def _tag(self, text, side):
        s = self.words
        size = 17 * s
        weight = 2.1 * s
        tw = text_width(text, size, weight, .17)
        bw, bh = tw + 40 * s, size + 26 * s
        gap = 32 * self.s
        x = gap if side == 'left' else self.w - gap - bw
        y = self.h - gap - bh if side == 'left' else gap
        qx, qy = np.abs(self.x - (x + bw / 2)) - (bw / 2 - bh / 2), np.abs(self.y - (y + bh / 2))
        pill = np.hypot(np.maximum(qx, 0), qy) - bh / 2
        ink = letters((self.h, self.w), text, x + 20 * s, y + 13 * s, size, weight, .17)
        self.tags.append((pill, ink, side))

    def draw(self, img, t):
        """img: h x w x 3 floats. Returns h x w x 4 bytes."""
        s = self.s
        line = self.h * (1 - self.level) + surface(self.x, t, .8 * s) if self.level < 1 else np.full_like(self.x, -99)
        wet = np.clip(self.y - line, 0, 1)
        out = img + (self.marks * .55)[..., None] * (FOAM - img)
        for pill, ink, side in self.tags:
            cover = np.clip(.5 - pill, 0, 1)
            blur = cv2.GaussianBlur(img, (0, 0), 9 * s)
            body = blur * .38 + (DEEP if side == 'left' else CORAL * .85) * .62
            edge = np.clip(1.6 * s - np.abs(pill + 1.6 * s), 0, 1)
            body = body + edge[..., None] * (BRIGHT if side == 'left' else FOAM) * .75
            out = mix(out, body, cover * .94)
            out = mix(out, np.broadcast_to(FOAM, out.shape), np.clip(.5 - ink, 0, 1))
        depth = np.clip((self.y - line) / self.h, 0, 1)
        water = mix(BRIGHT * 1.02, TURQUOISE * .75, depth) * (.62 + .55 * self.round[..., None])
        dry = FOAM * (.50 + .42 * self.round[..., None])
        rim = mix(np.broadcast_to(dry, out.shape), water, wet)
        crest = np.clip(1 - np.abs(self.y - line) / (2.4 * s), 0, 1) * (self.level < 1)
        rim = rim + crest[..., None] * FOAM * .6
        out = mix(out, rim, self.ring)
        alpha = np.clip(.5 - self.outer, 0, 1) * mix(np.full((self.h, self.w, 1), 1, np.float32), np.full((self.h, self.w, 1), .82, np.float32), self.ring * (1 - wet))[..., 0]
        return (np.dstack([np.clip(out, 0, 1), alpha]) * 255 + .5).astype(np.uint8)


# ---- footage and files ------------------------------------------------------------------------------------------------

def clip(folder, name, start=0, stop=None, every=1):
    f = sorted(glob.glob(f'{folder}/{name}/film_{name}_*.png'))[start:stop:every]
    if not f:
        raise SystemExit(f'no footage: {name}')
    return [np.asarray(Image.open(p).convert('RGB')) for p in f]


def fit(img, w, h, cx=.5, cy=.5, zoom=1.0):
    """Cuts a w:h window out of a picture and scales it to size."""
    ih, iw = img.shape[:2]
    cw = min(iw, ih * w / h) / zoom
    ch = cw * h / w
    x, y = (iw - cw) * cx, (ih - ch) * cy
    m = np.array([[cw / w, 0, x], [0, ch / h, y]], np.float32)
    mode = cv2.INTER_AREA if cw / w > 1.2 else cv2.INTER_CUBIC
    if mode == cv2.INTER_AREA:
        return cv2.resize(img[int(y):int(y + ch), int(x):int(x + cw)], (w, h), interpolation=mode)
    return cv2.warpAffine(img, m, (w, h), flags=mode | cv2.WARP_INVERSE_MAP)


def loop(frames, blend=10):
    """Fades the end of a clip into its beginning, so it repeats without a jump."""
    n = len(frames) - blend
    out = list(frames[:n])
    for i in range(blend):
        k = (i + .5) / blend
        out[i] = (frames[n + i].astype(np.float32) * (1 - k) + frames[i].astype(np.float32) * k).astype(np.uint8)
    return out


def save(path, frames, ms=50, quality=68):
    ims = [Image.fromarray(f) for f in frames]
    ims[0].save(path, 'WEBP', save_all=True, append_images=ims[1:], duration=ms, loop=0, quality=quality, method=4, minimize_size=False)
    import os
    print(path, len(ims), ims[0].size, os.path.getsize(path) // 1024, 'KB', flush=True)


def each(fn, count, workers=10):
    """Runs fn(i) for every picture, side by side. fn must be a module-level function or a functools.partial of one."""
    from concurrent.futures import ProcessPoolExecutor
    with ProcessPoolExecutor(workers, initializer=cv2.setNumThreads, initargs=(1,)) as pool:
        return list(pool.map(fn, range(count)))
