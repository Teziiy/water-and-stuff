"""Section headers: a strip of real footage, a title in liquid letters, and a depth mark. Used by build.py."""
from waterline import *

W, H = 1440, 230


class Header:
    def __init__(self, title, mark, level, tint=TURQUOISE, cx=.5, cy=.5, zoom=1.0, warm=0.0, dark=0.0):
        self.level, self.tint, self.cx, self.cy, self.zoom, self.warm, self.dark = level, tint, cx, cy, zoom, warm, dark
        size, weight = 104, 15.5
        tw = text_width(title, size, weight, .15)
        if tw > W - 330:
            size, weight = size * (W - 330) / tw, weight * (W - 330) / tw
            tw = text_width(title, size, weight, .15)
        self.weight = weight
        self.d = letters((H, W), title, (W - tw) / 2, (H - size) / 2, size, weight, .15, 9)
        ms, mw = 25, 3.2
        self.ink = letters((H, W), mark, W - 44 - text_width(mark, ms, mw, .18), H - 30 - ms, ms, mw, .18)
        # the diver's scale on the left
        self.rule = np.zeros((H, W), np.float32)
        for i, yy in enumerate(range(26, H - 22, 12)):
            self.rule[yy:yy + 2, 34:34 + (30 if i % 5 == 0 else 16)] = 1
        self.box = rounded((H, W), 2, 44)

    def draw(self, footage, t):
        y, x = np.mgrid[0:H, 0:W].astype(np.float32)
        a = 2 * math.pi * t
        tint = self.tint
        img = grade(fit(footage, W, H, self.cx, self.cy, self.zoom), self.warm, 1.2, .4, .10)
        line = H * (1 - self.level) + surface(x, t, .95)
        edge = y - line
        under = np.clip(edge + .5, 0, 1)
        depth = np.clip(edge / H, 0, 1)
        k = 9 * np.sin(y / 21 + a) + 4 * np.sin(x / 37 - a)
        wet = sample(img, x + k * .9, y + 5 * np.sin(x / 45 + a))
        wet = mix(wet * np.array([.72, 1.0, 1.03], np.float32), wet * .5 + mix(np.broadcast_to(tint * .55, wet.shape), DEEP * 1.1, depth), .45)
        base = mix(img, wet, under) * (1 - self.dark)
        base = base + (np.exp(-np.abs(edge - 4) / 5.0) * .5 * under)[..., None] * BRIGHT
        light = web((H, W), t, 66) * step(3, 40, edge)
        shift = (9 + 4.2 * np.sin(y / 13 + a) + 2 * np.sin(y / 7 - a * 2)) * step(0, 14, edge)
        img2 = liquid(base, sample(self.d, x - shift, y), self.weight, under, t, tint * 1.15, .52, light)
        patch = .5 + .5 * np.sin(x / 53 + a) * np.sin(x / 19 - a + 2)
        img2 = mix(img2, np.broadcast_to(FOAM * 1.04, img2.shape), np.clip(np.exp(-np.abs(edge) / (1.4 + 2.6 * patch)) * 1.15, 0, 1))
        img2 = mix(img2, np.broadcast_to(FOAM, img2.shape), self.rule * .7)
        img2 = mix(img2, img2 * .3, np.clip(1 - self.ink / 9, 0, 1) * .55)
        img2 = mix(img2, np.broadcast_to(FOAM, img2.shape), np.clip(.5 - self.ink, 0, 1))
        rim = np.clip(1 - np.abs(self.box + 3) / 3, 0, 1)
        img2 = img2 + (rim * .7)[..., None] * mix(np.broadcast_to(FOAM * .5, img2.shape), BRIGHT * .8, under)
        return (np.dstack([np.clip(img2, 0, 1), np.clip(.5 - self.box, 0, 1)]) * 255 + .5).astype(np.uint8)
