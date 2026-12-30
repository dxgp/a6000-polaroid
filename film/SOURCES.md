# Real prints used as references

Colours were measured from 500-pixel previews on Wikimedia Commons. The grouping into Classic and Modern is mine, by appearance.

| Print | By | Licence |
|---|---|---|
| Central Park (3).jpg | Sasha Kargaltsev | CC BY 2.0 |
| Polaroid Photograph.jpg | Sgroey | CC BY-SA 4.0 |
| Alabama lakehouse front circa 1999.jpg | Griffies | CC0 |
| Polaroid of Kevin T. Kelly by Benjamin Deaton.jpg | Benjamin Deaton | CC BY-SA 4.0 |
| Une voiture jaune.jpg | Nicolas Vigier | CC0 |
| Washington square polaroid.jpg | TFSyndicate | CC BY-SA 3.0 |

Also viewed: https://analog.cafe/r/polaroid-600-colour-film-review-kxll (its film curve gives about 3.5 stops of range).

`polaroid.py` is the first version, made before looking at real prints. `polaroid2.py` is the matched version. The prints themselves are not included here.

## Measured film data

`measured/` holds two calibrations of real Polaroid i-Type/600 film printed with a Polaroid Lab, by Ryan Kunkleman (MIT licence, included): https://github.com/Kunkles/polaroid-lab-print-corrector . `measured_film.py` uses the 216-colour print as is. `film_final.py` averages the overall tint of the author's two scans, because they disagree, and adds exposure.

## Looks for the camera

`python build_luts.py FOLDER ../native/polaroid_luts.h` makes the colour tables built into the app, plus `PLRDCLAS.CUB` (Classic) and `PLRDMODN.CUB` (Modern), the same colours as LUT files. Modern uses the measured film data above, then keeps strong bright colours apart so a lamp does not melt into the wall behind it.
