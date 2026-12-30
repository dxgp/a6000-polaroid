"""Polaroid look previews. Usage: python polaroid.py OUT_DIR photo[:x_centre[:exposure_stops]] ..."""
import sys, os
import numpy as np
from PIL import Image, ImageFilter, ImageDraw, ImageFont

N = 1000  # picture side in pixels; a print is 88 x 107 mm with a 79 mm square picture
MM = N / 79.0
STYLES = {
    # lift: black level per channel, top: white level, wb: channel gains, split: shadow tint
    'Clean':  dict(lift=(.050,.060,.066), top=(.965,.962,.925), wb=(1.03,1.0,.95), sat=.88, con=1.10, blur=.7, bloom=.16, vig=.16, grain=.010, mottle=.008, wear=0),
    'Faded':  dict(lift=(.115,.125,.118), top=(.955,.925,.835), wb=(1.07,1.0,.86), sat=.70, con=.92, blur=1.1, bloom=.26, vig=.24, grain=.015, mottle=.022, wear=.35),
    'Worn':   dict(lift=(.120,.150,.150), top=(.950,.905,.775), wb=(1.08,1.02,.80), sat=.62, con=1.0, blur=1.5, bloom=.34, vig=.38, grain=.022, mottle=.050, wear=1),
}
lin = lambda v: np.where(v <= .04045, v / 12.92, ((v + .055) / 1.055) ** 2.4)
enc = lambda v: np.where(v <= .0031308, v * 12.92, 1.055 * np.maximum(v, 1e-9) ** (1 / 2.4) - .055)

def blur(a, r):
    f = max(1, int(r / 4)); h, w = a.shape[:2]
    out = []
    for c in np.atleast_3d(a).transpose(2, 0, 1):
        i = Image.fromarray(c.astype('float32')).resize((w // f, h // f), Image.BOX)
        # PIL has no float blur: three box passes approximate a Gaussian
        b = np.asarray(i); k = max(1, int(r / f)); 
        for _ in range(3):
            for ax in (0, 1):
                q = np.pad(b, [(k + 1, k) if x == ax else (0, 0) for x in (0, 1)], 'edge').cumsum(ax, dtype='float64')
                n = b.shape[ax]
                b = ((q.take(range(2 * k + 1, 2 * k + 1 + n), ax) - q.take(range(0, n), ax)) / (2 * k + 1)).astype('float32')
        out.append(np.asarray(Image.fromarray(b).resize((w, h), Image.BICUBIC)))
    return np.stack(out, 2) if a.ndim == 3 else out[0]

def noise(rng, cells, ch=1):
    n = rng.normal(size=(cells, cells, ch)).astype('float32')
    a = np.stack([np.asarray(Image.fromarray(n[..., c]).resize((N, N), Image.BICUBIC)) for c in range(ch)], 2)
    return a / a.std()

def develop(im, s, rng, ev):
    x = lin(np.asarray(im.filter(ImageFilter.GaussianBlur(s['blur']))).astype('float32') / 255) * 2 ** ev
    glow = np.clip(x - .35, 0, None)                      # highlights spread through the film
    x = x + s['bloom'] * (1.6 * blur(glow, 14) + 1.2 * blur(glow, 55)) * np.array([1.15, 1, .8])
    x = x * np.array(s['wb'])
    yy, xx = np.mgrid[0:N, 0:N] / (N - 1) * 2 - 1
    x = x * (1 - s['vig'] * np.clip((xx**2 + yy**2) / 2, 0, 1) ** 1.3)[..., None]
    v = np.clip(enc(1 - np.exp(-1.35 * x)) * 1.03, 0, 1)  # gentle shoulder
    v = np.clip(.5 + (v - .5) * s['con'], 0, 1); v = v * v * (3 - 2 * v) * .35 + v * .65
    y = (v @ np.array([.299, .587, .114]))[..., None]
    v = y + (v - y) * s['sat']
    v = v + (1 - y) ** 3 * np.array([-.022, .012, .020])  # cool green-blue shadows
    m = noise(rng, 5, 3) * .6 + noise(rng, 14, 3) * .4    # uneven chemistry
    v = v + s['mottle'] * m
    if s['wear']:                                         # developer thins out toward one edge
        edge = np.clip((yy - .80 + .05 * noise(rng, 9)[..., 0]) / .25, 0, 1)[..., None]
        v = v + s['wear'] * edge * (np.array([.78, .68, .46]) - v) * .55
        st = np.repeat(rng.normal(size=(1, 60)).astype('float32'), 2, 0)
        st = np.asarray(Image.fromarray(st).resize((N, N), Image.BICUBIC))[..., None]
        v = v + s['wear'] * .010 * st
    lo, hi = np.array(s['lift']), np.array(s['top'])
    v = lo + np.clip(v, 0, 1) * (hi - lo)
    g = np.asarray(Image.fromarray(rng.normal(size=(N, N)).astype('float32')))
    g = g * .6 + blur(g, 1) * 1.2
    return np.clip(v + s['grain'] * g[..., None], 0, 1)

def frame(pic, s, rng):
    W, H, L, T = round(88 * MM), round(107 * MM), round(4.5 * MM), round(6 * MM)
    paper = np.array([.962, .957, .940]) - s['wear'] * np.array([.012, .030, .075])
    f = np.ones((H, W, 3)) * paper + rng.normal(size=(H, W, 1)) * .006
    f = f - s['wear'] * .012 * np.asarray(Image.fromarray(noise(rng, 7)[..., 0]).resize((W, H)))[..., None]
    f[T-3:T+N+3, L-3:L+N+3] *= .90                        # the picture sits slightly below the frame
    f[T:T+N, L:L+N] = pic
    return Image.fromarray((np.clip(f, 0, 1) * 255 + .5).astype('uint8'))

def square(path, xc=.5):
    im = Image.open(path).convert('RGB'); w, h = im.size; k = min(w, h)
    x0 = int(min(max(xc * w - k / 2, 0), w - k)); y0 = (h - k) // 2
    return im.crop((x0, y0, x0 + k, y0 + k)).resize((N, N), Image.LANCZOS)

if __name__ == '__main__':
    out = sys.argv[1]; os.makedirs(out, exist_ok=True); photos = []
    for a in sys.argv[2:]:
        q = a.split(':') + ['.5', '0'][len(a.split(':')) - 1:]
        photos.append((square(q[0], float(q[1])), float(q[2])))
    cw, chh, gap = 560, 681, 40
    sheet = Image.new('RGB', (gap + (cw + gap) * len(photos), (chh + gap + 60) * 3 + gap), (196, 190, 182))
    d = ImageDraw.Draw(sheet); font = ImageFont.truetype('/System/Library/Fonts/Helvetica.ttc', 34)
    for r, (name, s) in enumerate(STYLES.items()):
        y = gap + r * (chh + gap + 60); d.text((gap, y), f'{r+1}. {name}', fill=(40, 38, 36), font=font)
        for c, (im, ev) in enumerate(photos):
            rng = np.random.default_rng(100 * r + c)
            p = frame(develop(im, s, rng, ev), s, rng); p.save(f'{out}/{r+1}-{name.lower()}-{c+1}.jpg', quality=92)
            sheet.paste(p.resize((cw, chh), Image.LANCZOS), (gap + c * (cw + gap), y + 50))
    sheet.save(f'{out}/polaroid-styles.jpg', quality=90)
