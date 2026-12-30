"""Real Polaroid i-Type/600 response: 216 colours printed on film and scanned by Ryan Kunkleman (MIT, see measured/).
Usage: python measured_film.py OUT_DIR photo[:x_centre[:exposure_stops]] ..."""
import sys, os, json, io, urllib.request
import numpy as np
from PIL import Image, ImageDraw, ImageFont
import polaroid as v1, polaroid2 as v2
HERE = os.path.dirname(os.path.abspath(__file__))

def pchip(y, xq):
    """Smooth, overshoot-free interpolation along axis 0 of evenly spaced samples."""
    n = len(y); d = np.diff(y, axis=0); m = np.zeros_like(y); a, b = d[:-1], d[1:]
    m[1:-1] = np.where(a * b > 0, 2 * a * b / np.where(a + b == 0, 1, a + b), 0); m[0], m[-1] = d[0], d[-1]
    t = xq * (n - 1); i = np.clip(t.astype(int), 0, n - 2); t = (t - i).reshape([-1] + [1] * (y.ndim - 1))
    return (2*t**3-3*t**2+1)*y[i] + (t**3-2*t**2+t)*m[i] + (3*t**2-2*t**3)*y[i+1] + (t**3-t**2)*m[i+1]

def film_lut(size=33):
    j = json.load(open(HERE + '/measured/calibration-color-cube.json')); n = j['forwardSize']; a = j['rawAnchors']
    c = np.array(j['forwardGrid']).reshape(n, n, n, 3)               # [b][g][r]: red runs fastest
    q = np.linspace(0, 1, size)
    for ax in range(3): c = np.moveaxis(pchip(np.moveaxis(c, ax, 0), q), 0, ax)
    # Undo the author's black/grey/white normalisation to get the print's own tints back.
    return np.stack([np.interp(c[..., k], a['ref'], [a['black'][k], a['gray'][k], a['white'][k]]) for k in range(3)], 3)

def apply(lut, v):
    n = len(lut); t = np.clip(v, 0, 1) * (n - 1); i = np.minimum(t.astype(int), n - 2); f = t - i; o = 0
    for b in (0, 1):
        for g in (0, 1):
            for r in (0, 1):
                w = np.abs(1-r-f[..., 0]) * np.abs(1-g-f[..., 1]) * np.abs(1-b-f[..., 2])
                o = o + w[..., None] * lut[i[..., 2]+b, i[..., 1]+g, i[..., 0]+r]
    return o

def hald(url):
    a = np.asarray(Image.open(io.BytesIO(urllib.request.urlopen(url, timeout=30).read())).convert('RGB')) / 255.
    n = round((a.shape[0] * a.shape[1]) ** (1 / 3)); return a.reshape(n, n, n, 3)

if __name__ == '__main__':
    out = sys.argv[1]; photos = []
    for a in sys.argv[2:]:
        q = a.split(':'); photos.append((v2.crop(q[0], float(q[1])), float(q[2])))
    film = film_lut()
    print('neutral ramp on real film:'); 
    for g in np.linspace(0, 1, 11): print(f'  in {round(g*255):3d} ->', (apply(film, np.full((1, 1, 3), g))[0, 0] * 255).round().astype(int).tolist())
    B = 'https://raw.githubusercontent.com/cedeber/hald-clut/HEAD/HaldCLUT/Film%20Simulation/Color/Polaroid/'
    rows = [('1. Measured from real Polaroid film', film), ('2. PX-680, tuned by hand (RawTherapee)', hald(B + 'Polaroid%20PX-680%203.png')),
            ('3. 669, tuned by hand (RawTherapee)', hald(B + 'Polaroid%20669%203.png')), ('4. My Classic from earlier', None)]
    cw, ch, gap = 420, 508, 30
    sheet = Image.new('RGB', (gap + (cw + gap) * 3, len(rows) * (ch + 74) + gap), (150, 148, 145)); d = ImageDraw.Draw(sheet)
    font = ImageFont.truetype('/System/Library/Fonts/Helvetica.ttc', 28); y = gap; s = v2.STYLES['Classic 600']
    for r, (name, lut) in enumerate(rows):
        d.text((gap, y), name, fill='white', font=font)
        for c, (im, ev) in enumerate(photos):
            rng = np.random.default_rng(c)
            if lut is None: pic = v2.develop(im, s, rng, ev)
            else:
                x = v1.enc(np.clip(v1.lin(np.asarray(im).astype('float32') / 255) * 2 ** ev, 0, 1)); pic = apply(lut, x) * 255
            p = v2.frame(pic, s, rng); p.save(f'{out}/{r+1}-{c+1}.jpg', quality=93)
            sheet.paste(p.resize((cw, ch), Image.LANCZOS), (gap + c * (cw + gap), y + 42))
        y += ch + 74
    sheet.save(out + '/comparison.jpg', quality=91)
