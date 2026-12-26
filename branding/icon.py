"""The animated icon: one block of sea, ray traced. usage: icon.py OUT.gif [SIZE] (Modrinth keeps GIF icons moving up to 256 KB)"""
import os
import sys
from functools import partial
from waterline import *

A = 2 * math.pi
SS = 2


def height(x, z, t):
    return .74 + .085 * np.sin(A * (x * .62 + z * .38 - t)) + .040 * np.sin(A * (z * 1.15 - x * .35 - t) + 1) + .016 * np.sin(A * (x * 2.3 + z * 1.4 - 2 * t))


def floor_light(u, v, t, cells=3.2):
    d1, d2 = np.full(u.shape, 9.0), np.full(u.shape, 9.0)
    u, v = u * cells, v * cells
    iu, iv = np.floor(u), np.floor(v)
    for a in (-1, 0, 1):
        for b in (-1, 0, 1):
            cx, cy = iu + a, iv + b
            r, q = np.sin(cx * 127.1 + cy * 311.7) * 43758.5453, np.sin(cx * 269.5 + cy * 183.3) * 24634.6345
            r, q = r - np.floor(r), q - np.floor(q)
            d = np.hypot(u - cx - .5 - .34 * np.sin(A * (t + r)), v - cy - .5 - .34 * np.cos(A * (t + q)))
            d2 = np.where(d < d1, d1, np.minimum(d2, d))
            d1 = np.minimum(d1, d)
    return np.exp(-(d2 - d1) * 6.0)


def fish(p, t):
    """Distance to a small box fish that swims a round, and its colour."""
    a = A * t
    c = np.array([.5 + .20 * math.cos(a), .40 + .05 * math.sin(2 * a), .5 + .20 * math.sin(a)])
    f = np.array([-math.sin(a), 0, math.cos(a)])
    s = np.array([f[2], 0, -f[0]])
    q = (p - c) / 1.55
    l, h, w = q @ f, q[..., 1], q @ s
    w = w - .035 * np.sin(l * 26 - a * 4)

    def box(cl, ch, sl, sh, sw):
        return np.maximum(np.maximum(np.abs(l - cl) - sl, np.abs(h - ch) - sh), np.abs(w) - sw)
    body, tail, fin = box(0, 0, .125, .085, .040), box(-.175, 0, .045, .065, .014), box(-.01, .10, .055, .035, .012)
    eye = (np.abs(l - .085) < .018) & (np.abs(h - .025) < .018)
    band = np.abs(l + .01) < .026
    col = np.where(band[..., None], [1.0, .97, .90], [1.0, .36, .07])
    col = np.where((tail < body)[..., None] | (fin < body)[..., None], [1.0, .62, .10], col)
    col = np.where(eye[..., None], [.05, .05, .09], col)
    return np.minimum(np.minimum(body, tail), fin) * 1.55, col


def frame(n, t):
    s = n * SS
    v, u = np.mgrid[0:s, 0:s] / s * 2 - 1
    d = np.array([-1, -.80, -1.0])
    d /= np.linalg.norm(d)
    right = np.array([1, 0, -1]) / math.sqrt(2)
    up = np.cross(d, right) * -1
    up = up if up[1] > 0 else -up
    k = .885
    o = np.array([.5, .47, .5]) + (u * k)[..., None] * right - (v * k)[..., None] * up - d * 3
    with np.errstate(divide='ignore', invalid='ignore'):
        lo, hi = (np.array([0, 0, 0]) - o) / d, (np.array([1, .92, 1]) - o) / d
    near, far = np.max(np.minimum(lo, hi), -1), np.min(np.maximum(lo, hi), -1)
    inside = near < far
    # march down to the waves
    pos, hit, side = near.copy(), np.zeros((s, s), bool), np.zeros((s, s), bool)
    ds = (far - near) / 90
    for i in range(91):
        p = o + pos[..., None] * d
        below = inside & ~hit & (p[..., 1] <= height(p[..., 0], p[..., 2], t))
        side |= below & (i == 0)
        hit |= below
        pos = np.where(hit, pos, pos + ds)
    p = o + pos[..., None] * d
    x, z = p[..., 0], p[..., 2]
    e = 1e-3
    nt = np.dstack([-(height(x + e, z, t) - height(x - e, z, t)) / (2 * e), np.ones_like(x), -(height(x, z + e, t) - height(x, z - e, t)) / (2 * e)])
    nt /= np.linalg.norm(nt, axis=-1, keepdims=True)
    ns = np.where((np.abs(x - 1) < np.abs(z - 1))[..., None], [1.0, 0, 0], [0, 0, 1.0])
    nrm = np.where(side[..., None], ns, nt)
    # bend into the water
    c = -(nrm @ d)
    r = 1 / 1.33
    q = r * d + (r * c - np.sqrt(np.maximum(0, 1 - r * r * (1 - c * c))))[..., None] * nrm
    with np.errstate(divide='ignore', invalid='ignore'):
        out = np.where(q > 0, (1 - p) / q, -p / q)
    out[..., 1] = np.where(q[..., 1] > 0, 9, out[..., 1])
    length = np.clip(np.min(np.where(np.isfinite(out), out, 9), -1), 0, 2)
    end = p + length[..., None] * q
    on_floor = end[..., 1] < .01
    light = np.where(on_floor, floor_light(end[..., 0], end[..., 2], t), floor_light(end[..., 0] + end[..., 2], end[..., 1] * .9, t) * .22)
    sand = np.array([.98, .86, .62]) * np.where(on_floor, .80, .50)[..., None]
    bed = sand + light[..., None] * np.array([1.0, 1.0, .82]) * 1.05
    fcol, fl, seen = np.zeros((s, s, 3)), np.zeros((s, s)), np.zeros((s, s), bool)
    # the fish is seen straight through, so the corner of the block does not cut it in two
    with np.errstate(divide='ignore', invalid='ignore'):
        room = np.clip(np.min(np.where(d < 0, -p / d, 9), -1), 0, 2)
    for i in range(56):
        l = room * i / 55
        dist, col = fish(p + l[..., None] * d, t)
        new = hit & ~seen & (dist < .006)
        fcol[new], fl[new] = col[new], l[new]
        seen |= new
    bed = np.where(seen[..., None], fcol * 1.12, bed)
    travel = np.where(seen, fl * .16, length)
    soak = np.exp(-travel[..., None] * np.array([2.9, .42, .34]))
    glow = np.array([.015, .60, .66])
    col = bed * soak + glow * (1 - np.exp(-travel * 1.5))[..., None] * .95
    # sky on the surface, the sun in it, foam on the crests and round the rim
    fres = .03 + .97 * (1 - np.clip(c, 0, 1)) ** 4.2
    col = col * (1 - fres[..., None]) + np.array([1.0, .90, .80]) * fres[..., None] * np.where(side, .5, 1)[..., None]
    ref = d + 2 * c[..., None] * nrm
    sun = np.array([-.46, .80, -.62])
    sun /= np.linalg.norm(sun)
    col += (np.where(side, 0, np.clip(ref @ sun, 0, 1)) ** 70 * 1.5)[..., None]
    h = height(x, z, t)
    crest = step(.775, .85, h + .022 * np.sin(x * 37 + 3 * np.sin(z * 21)) + .014 * np.sin(z * 53 + x * 19)) * ~side
    col = mix(col, np.ones(3) * 1.02, np.clip(crest * .92, 0, 1))
    lip = np.where(side, np.exp(-np.abs(h - p[..., 1]) / .014), np.exp(-np.minimum(np.minimum(1 - x, 1 - z), np.minimum(x, z)) / .010))
    edge = np.exp(-(np.abs(x - 1) + np.abs(z - 1)) / .010) * side
    col = mix(col, np.ones(3), np.clip(lip * .95 + edge * .45, 0, 1))
    col = np.where((side & (np.abs(x - 1) < np.abs(z - 1)))[..., None], col * .84, col)
    # warm evening behind it: the opposite colour, so the block jumps out at any size
    g = np.hypot(u * .9, (v + .15))
    back = mix(np.array([1.0, .74, .42]), np.array([.93, .26, .30]), np.clip(g * .95, 0, 1).astype(np.float32))
    shadow = np.exp(-((u * 1.0) ** 2 * 1.6 + ((v - .86) * 4.2) ** 2))
    back = back * (1 - .42 * shadow[..., None])
    img = np.where(hit[..., None], col, back)
    box = rounded((s, s), 0, s * .20)
    img = np.clip(img, 0, 1).astype(np.float32)
    img = cv2.resize(img, (n, n), interpolation=cv2.INTER_AREA)
    a = cv2.resize(np.clip(.5 - box, 0, 1), (n, n), interpolation=cv2.INTER_AREA)
    return (img * 255 + .5).astype(np.uint8), a


def shot(n, count, i):
    return frame(n, i / count)


def main(out, n=192, count=24, colours=95):
    if out.endswith('.png'):
        fr = [frame(n, 0.0)]
        Image.fromarray(np.dstack([fr[0][0], (fr[0][1] * 255).astype(np.uint8)])).save(out)
        return
    fr = each(partial(shot, n, count), count, 8)
    strip = Image.fromarray(np.vstack([f for f, _ in fr[::4]]))
    pal = strip.quantize(colours, method=Image.Quantize.MEDIANCUT)
    ims, last = [], None
    for f, a in fr:
        q = Image.fromarray(f).quantize(palette=pal, dither=Image.Dither.NONE)
        px = np.asarray(q).copy()
        px[a < .5] = colours
        now = px.copy()
        if last is not None:
            px[now == last] = colours  # what stays the same is not stored again
        last = now
        q2 = Image.fromarray(px, 'P')
        q2.putpalette((pal.getpalette()[:colours * 3] + [0] * 768)[:768])
        ims.append(q2)
    ims[0].save(out, save_all=True, append_images=ims[1:], duration=60, loop=0, transparency=colours, disposal=1, optimize=False)
    print(out, os.path.getsize(out) // 1024, 'KB')


if __name__ == '__main__':
    main(sys.argv[1], *(int(v) for v in sys.argv[2:]))
