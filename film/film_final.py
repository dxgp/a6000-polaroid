"""Balanced version of the measured film. Usage: python film_final.py OUT_DIR photo[:x_centre[:exposure_stops]] ..."""
import sys, json
import numpy as np
from PIL import Image, ImageDraw, ImageFont
import polaroid as v1, polaroid2 as v2, measured_film as mf

def balanced_lut(size=33, lift=1.0, soft=.80):
    """Colour mixing from the 216-patch print; overall tint averaged over the author's two scans.
    lift: extra stops, as the film needs. soft: undoes some contrast the camera's JPEG already added."""
    raw = mf.film_lut(65)
    A, B = (json.load(open(f'{mf.HERE}/measured/{f}.json'))['rawAnchors'] for f in ('calibration-color-cube', 'calibration-color'))
    out = np.empty_like(raw)
    for k in range(3):
        a = [A[t][k] for t in ('black', 'gray', 'white')]; b = [B[t][k] for t in ('black', 'gray', 'white')]
        out[..., k] = np.interp(raw[..., k], a, np.add(a, b) / 2)
    g = np.linspace(0, 1, size); b, gr, r = np.meshgrid(g, g, g, indexing='ij'); v = np.stack([r, gr, b], 3)
    e = v1.lin(v) * 2 ** lift; e = e / (1 + e * (1 - 2 ** -lift))          # add light, keep white at white
    return mf.apply(out, v1.enc(np.clip(e, 0, 1)) ** soft)

def develop(lut, im, rng, ev):
    s = v2.STYLES['Classic 600']; f = v2.ImageFilter.GaussianBlur(1.0)
    x = v1.lin(np.asarray(im.filter(f)).astype('float32') / 255) * 2 ** ev
    glow = np.clip(x - .4, 0, None); x = x + .12 * (v1.blur(glow, 10) + v1.blur(glow, 45))
    yy, xx = np.mgrid[-1:1:v2.H*1j, -1:1:v2.W*1j]; x = x * (1 - .2 * ((xx**2 + yy**2) / 2) ** 1.3)[..., None]
    g = rng.normal(size=(v2.H, v2.W)).astype('float32'); g = g * .5 + v1.blur(g, 1) * 1.5
    return np.clip(mf.apply(lut, v1.enc(np.clip(x, 0, 1))) * 255 + 1.5 * g[..., None], 0, 255)

if __name__ == '__main__':
    out = sys.argv[1]; photos = []
    for a in sys.argv[2:]:
        q = a.split(':'); photos.append((v2.crop(q[0], float(q[1])), float(q[2])))
    lut = balanced_lut(); s = v2.STYLES['Classic 600']
    print([(round(g * 255), (mf.apply(lut, np.full((1, 1, 3), g))[0, 0] * 255).round().astype(int).tolist()) for g in np.linspace(0, 1, 9)])
    lit = mf.film_lut(); cw, ch, gap = 420, 508, 30
    sheet = Image.new('RGB', (gap + (cw + gap) * 3, 3 * (ch + 74) + gap), (150, 148, 145)); d = ImageDraw.Draw(sheet)
    font = ImageFont.truetype('/System/Library/Fonts/Helvetica.ttc', 28); y = gap
    for r, name in enumerate(('A. Measured film, used literally', 'B. Measured film, balanced', 'C. My Classic from earlier')):
        d.text((gap, y), name, fill='white', font=font)
        for c, (im, ev) in enumerate(photos):
            rng = np.random.default_rng(c)
            pic = develop(lit, im, rng, ev) if r == 0 else develop(lut, im, rng, ev) if r == 1 else v2.develop(im, s, rng, ev)
            p = v2.frame(pic, s, rng); p.save(f'{out}/{"abc"[r]}{c+1}.jpg', quality=93)
            sheet.paste(p.resize((cw, ch), Image.LANCZOS), (gap + c * (cw + gap), y + 42))
        y += ch + 74
    sheet.save(out + '/abc.jpg', quality=91)
