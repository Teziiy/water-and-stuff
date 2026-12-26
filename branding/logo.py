"""The animated logo: half above the sea, half below it, both halves real footage. Used by build.py."""
from waterline import *

W, H = 1440, 720
LINE = 372


class Logo:
    def __init__(self):
        big, small = 234, 112
        self.wa, self.wb = 33, 17
        tw, sw = text_width('WATER', big, self.wa, .10), text_width('& STUFF', small, self.wb, .16)
        self.d1 = letters((H, W), 'WATER', (W - tw) / 2, 186, big, self.wa, .10, 20)
        self.d2 = letters((H, W), '& STUFF', (W - sw) / 2, 186 + big + 92, small, self.wb, .16, 12)
        self.box = rounded((H, W), 2, 46)
        rng = np.random.default_rng(5)
        self.bubbles = [(rng.uniform(60, W - 60), rng.uniform(0, 1), rng.uniform(4, 15), rng.uniform(5, 16), rng.uniform(0, 6.28)) for _ in range(34)]
        self.drops = [(rng.uniform(190, W - 190), rng.uniform(0, 1), rng.uniform(4, 9)) for _ in range(9)]

    def draw(self, above, below, t):
        y, x = np.mgrid[0:H, 0:W].astype(np.float32)
        a = 2 * math.pi * t
        sky = grade(fit(above, W, H, .5, .1, 1.0), 0, 1.25, .4, .12)
        sky = sky * mix(np.array([.62, .88, 1.12], np.float32) * np.ones_like(sky), np.array([1.0, .96, .98], np.float32) * np.ones_like(sky), step(60, LINE, y))  # bluer overhead
        sea = grade(fit(below, W, H, .5, .6, 1.05), 0, 1.22, .45, .12)
        line = LINE + surface(x, t, 1.25)
        under = np.clip(y - line + .5, 0, 1)
        depth = np.clip((y - line) / (H - LINE), 0, 1)
        sea = mix(sea * np.array([.80, 1.04, 1.05], np.float32), sea * .45 + DEEP * .75, depth ** 1.5 * .85)
        for bx, by, r, sway, ph in self.bubbles:  # rise once (or twice) per loop
            yy = H + 20 - ((by + t * (2 if r < 7 else 1)) % 1) * (H - LINE + 10)
            xx = bx + math.sin(a * 2 + ph) * sway
            ring = np.abs(np.hypot(x - xx, y - yy) - r)
            sea = sea + (np.clip(1.5 - ring, 0, 1) * .55 + (np.hypot(x - xx + r * .35, y - yy + r * .35) < r * .22) * .8)[..., None] * FOAM
        base = mix(sky, sea, under)
        # the water in front of the glass: bright thick edge, then foam
        edge = y - line
        base = base + (np.exp(-np.abs(edge - 5) / 7.0) * .55 * under)[..., None] * BRIGHT
        light = web((H, W), t, 92)
        # below the surface the letters are displaced and wobble, like anything seen through a waterline
        wob = 5.5 * np.sin(y / 23 + a) + 2.4 * np.sin(y / 11 - a * 2)
        shift = (15 + wob) * step(0, 26, edge)
        out_img = base
        for d, bulk, solid in ((self.d1, self.wa, .50), (self.d2, self.wb, .42)):
            dd = sample(d, x - shift, y - 5 * step(0, 20, edge) * np.sin(x / 47 + a))
            out_img = liquid(out_img, dd, bulk, under, t, TURQUOISE * 1.12, solid, light * step(4, 60, edge))
        out_img = mix(out_img, out_img * np.array([.62, .98, 1.02], np.float32), under * .30)
        # foam line that hugs the surface, broken into patches
        patch = .5 + .5 * np.sin(x / 61 + a) * np.sin(x / 23 - a + 2)
        foam = np.exp(-np.abs(edge) / (2.2 + 4.2 * patch))
        out_img = mix(out_img, np.broadcast_to(FOAM * 1.04, out_img.shape), np.clip(foam * 1.25, 0, 1))
        # drips that fall off the lettering back into the sea
        for dx, dp, r in self.drops:
            f = (dp + t) % 1
            if f < .34:
                g = f / .34
                yy = 300 + (LINE - 296) * g * g
                q = np.hypot(x - dx, (y - yy) * .8)
                out_img = mix(out_img, np.broadcast_to(FOAM, out_img.shape), np.clip(r * .62 - q + .5, 0, 1) * step(0, .12, g))
            elif f < .62:
                g = (f - .34) / .28
                q = np.abs(np.hypot(x - dx, (y - line) * 3.2) - 46 * g)
                out_img = out_img + (np.exp(-q / 3) * (1 - g) * .6)[..., None] * FOAM
        rim = np.clip(1 - np.abs(self.box + 3.5) / 3.5, 0, 1)
        out_img = out_img + (rim * .75)[..., None] * mix(np.broadcast_to(FOAM * .55, out_img.shape), BRIGHT * .8, under)
        return (np.dstack([np.clip(out_img, 0, 1), np.clip(.5 - self.box, 0, 1)]) * 255 + .5).astype(np.uint8)
