"""Polaroid look v2, fitted to measurements of scans of real prints (see SOURCES.md).
Usage: python polaroid2.py OUT_DIR REFERENCE_SCREENSHOT photo[:x_centre[:exposure_stops]] ..."""
import sys, os
import numpy as np
from PIL import Image, ImageFilter, ImageDraw, ImageFont
import polaroid as v1
from polaroid import blur, lin

W, H = 1000, 1025                       # measured picture shape: slightly taller than wide
v1.N = W
SIDE, TOP, BOTTOM = 74, 78, 285         # measured frame, in 1/1000 of the picture width
STYLES = {
    # ramp: what a neutral grey becomes, from deepest black to brightest white
    'Classic 600': dict(ramp=[(38,33,23),(53,48,37),(81,77,59),(131,127,107),(174,169,143),(206,201,179)],
                        k=.95, mid=-.75, mix=.42, sat=.78, ch=(.80,.95,1.30), blur=1.2, bloom=.14, vig=.22, grain=1.6, mottle=1.3, frame=(231,234,236)),
    'Modern 600':  dict(ramp=[(6,6,11),(36,33,43),(78,69,80),(132,119,124),(184,173,167),(217,210,199)],
                        k=1.12, mid=-.65, mix=.30, sat=.86, ch=(.88,.95,1.35), blur=.9, bloom=.10, vig=.20, grain=1.3, mottle=1.3, frame=(233,236,238)),
}
KNOTS = [0, .12, .30, .55, .80, 1]

def develop(im, s, rng, ev):
    x = lin(np.asarray(im.filter(ImageFilter.GaussianBlur(s['blur']))).astype('float32') / 255) * 2 ** ev
    glow = np.clip(x - .4, 0, None)
    x = x + s['bloom'] * (blur(glow, 10) + blur(glow, 45))
    yy, xx = np.mgrid[-1:1:H*1j, -1:1:W*1j]
    x = x * (1 - s['vig'] * ((xx**2 + yy**2) / 2) ** 1.3)[..., None]
    # Film dyes are impure, so strong colours come out muted.
    x = x + s['mix'] * ((x @ np.array([.30, .59, .11]))[..., None] - x)
    # The film only holds about 3.5 stops: anything beyond that goes flat black or flat white.
    t = 1 / (1 + np.exp(-s['k'] * (np.log2(np.maximum(x, 1e-5) / .18) - s['mid'])))
    t = np.clip((t - .03) / .94, 0, 1)
    y = t @ np.array([.299, .587, .114])
    v = np.stack([np.interp(y, KNOTS, [r[c] for r in s['ramp']]) for c in range(3)], 2)
    v = v + (t - y[..., None]) * np.array(s['ch']) * s['sat'] * 185
    m = np.stack([np.asarray(Image.fromarray(rng.normal(size=(5, 5)).astype('float32')).resize((W, H), Image.BICUBIC)) for _ in range(3)], 2)
    g = rng.normal(size=(H, W)).astype('float32'); g = g * .5 + blur(g, 1) * 1.5
    return np.clip(v + s['mottle'] * m + s['grain'] * g[..., None], 0, 255)

def frame(pic, s, rng):
    h, w = H + TOP + BOTTOM, W + 2 * SIDE
    f = np.ones((h, w, 3)) * s['frame'] + rng.normal(size=(h, w, 1)) * 1.2
    f[TOP-3:TOP+H+3, SIDE-3:SIDE+W+3] -= 26
    f[TOP:TOP+H, SIDE:SIDE+W] = pic
    return Image.fromarray(np.clip(f + .5, 0, 255).astype('uint8'))

def crop(path, xc):
    im = Image.open(path).convert('RGB'); w, h = im.size; k = h * W / H
    x0 = min(max(xc * w - k / 2, 0), w - k)
    return im.resize((W, H), Image.LANCZOS, box=(x0, 0, x0 + k, h))

def stats(p):
    q = p.reshape(-1, 3); L = q @ np.array([.299, .587, .114]); o = np.argsort(L); n = len(o)
    r = {'dark1': o[:n//100], 'top1': o[-n//100:]}
    for a, b in ((30,60),(60,100),(100,150),(150,200)): r[f'{a}-{b}'] = np.where((L >= a) & (L < b))[0]
    d = {k: q[i].mean(0).round().astype(int).tolist() if len(i) > 200 else None for k, i in r.items()}
    d['chroma'] = round(float((q.max(1) - q.min(1)).mean())); return d

if __name__ == '__main__':
    out, shot = sys.argv[1:3]; photos = []
    for a in sys.argv[3:]:
        q = a.split(':'); photos.append((crop(q[0], float(q[1])), float(q[2])))
    ref = Image.open(shot).convert('RGB'); z = ref.width / 1280
    rows = {'Classic 600': [(258,16,511,317), (2,346,251,644), (514,347,766,648)],
            'Modern 600': [(516,15,765,318), (769,27,1021,307), (1025,346,1276,649)]}
    cw, ch, gap = 420, 508, 30
    sheet = Image.new('RGB', (gap + (cw + gap) * 3, 4 * (ch + 74) + gap), (150, 148, 145))
    d = ImageDraw.Draw(sheet); font = ImageFont.truetype('/System/Library/Fonts/Helvetica.ttc', 28); y = gap
    for r, (name, s) in enumerate(STYLES.items()):
        d.text((gap, y), f'{name}: real prints', fill='white', font=font)
        for c, b in enumerate(rows[name]):
            i = ref.crop([round(v * z) for v in b]); i.thumbnail((cw, ch), Image.LANCZOS) if i.width > cw else None
            k = min(cw / i.width, ch / i.height); i = i.resize((round(i.width * k), round(i.height * k)), Image.LANCZOS)
            sheet.paste(i, (gap + c * (cw + gap) + (cw - i.width) // 2, y + 42))
        y += ch + 74
        d.text((gap, y), f'{name}: your photos', fill='white', font=font)
        for c, (im, ev) in enumerate(photos):
            rng = np.random.default_rng(10 * r + c); pic = develop(im, s, rng, ev); print(name, c + 1, stats(pic))
            p = frame(pic, s, rng); p.save(f'{out}/{name.split()[0].lower()}-{c+1}.jpg', quality=93)
            sheet.paste(p.resize((cw, round(cw * p.height / p.width)), Image.LANCZOS), (gap + c * (cw + gap), y + 42))
        y += ch + 74
    sheet.save(f'{out}/real-vs-mine.jpg', quality=91)
