"""Writes both Polaroid looks: 65-point .CUB files for LUT Camera, and the 33-point table built into JPEG.CAM.
Usage: python build_luts.py LUT_DIR HEADER_FILE"""
import sys, os
import numpy as np
import polaroid as v1, polaroid2 as v2, film_final as ff

def classic(n):
    s = v2.STYLES['Classic 600']; g = np.linspace(0, 1, n)
    b, gr, r = np.meshgrid(g, g, g, indexing='ij'); x = v1.lin(np.stack([r, gr, b], 3))   # red runs fastest
    x = x + s['mix'] * ((x @ np.array([.30, .59, .11]))[..., None] - x)
    t = 1 / (1 + np.exp(-s['k'] * (np.log2(np.maximum(x, 1e-5) / .18) - s['mid'])))
    t = np.clip((t - .03) / .94, 0, 1); y = t @ np.array([.299, .587, .114])
    v = np.stack([np.interp(y, v2.KNOTS, [q[c] for q in s['ramp']]) for c in range(3)], 3)
    return np.clip(v + (t - y[..., None]) * np.array(s['ch']) * s['sat'] * 185, 0, 255) / 255

def spread(v, a=.9):
    """Keeps strong bright colours apart: the film turns every orange next to a lamp into one yellow. Greys do not change."""
    mx = v.max(-1, keepdims=True); mn = v.min(-1, keepdims=True); t = (v - mn) / np.maximum(mx - mn, 1e-9)
    c = 1 - mn / np.maximum(mx, 1e-9); w = np.clip((mx - .6) / .4, 0, 1); w = w * w * (3 - 2 * w)
    return mn + (mx - mn) * t ** (1 + a * c * c * w)

def modern(n):
    g = np.linspace(0, 1, n); b, gr, r = np.meshgrid(g, g, g, indexing='ij')
    return ff.mf.apply(ff.balanced_lut(65), spread(np.stack([r, gr, b], 3)))

LOOKS = [('PLRDCLAS', 'Polaroid Classic', classic, 'Matched to scans of old prints'),
         ('PLRDMODN', 'Polaroid Modern', modern, 'From film measurements by Ryan Kunkleman (MIT)')]
if __name__ == '__main__':
    out, header = sys.argv[1:3]; os.makedirs(out, exist_ok=True)
    h = '// Made by polaroid/build_luts.py. Modern uses film measurements by Ryan Kunkleman (MIT).\n#pragma once\n#include <stdint.h>\nstatic const uint8_t POLAROID_LUT[2][33 * 33 * 33 * 3] = {\n'
    for short, title, make, note in LOOKS:
        with open(f'{out}/{short}.CUB', 'w', newline='\n') as f:
            f.write(f'TITLE "{title}"\n# {note}\nLUT_3D_SIZE 65\n'); np.savetxt(f, make(65).reshape(-1, 3), fmt='%.6f')
        t = (make(33) * 255 + .5).astype(int).ravel()
        h += '{' + ',\n'.join(','.join(map(str, t[i:i+60])) for i in range(0, len(t), 60)) + '},\n'
        print(short, title, 'black', t[:3], 'white', t[-3:])
    open(header, 'w').write(h + '};\n')
