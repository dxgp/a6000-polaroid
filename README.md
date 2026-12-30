<p align="center"><img src="docs/icon.png" width="130" alt="Polaroid app icon"></p>
<h1 align="center">Polaroid for the Sony a6000</h1>
<p align="center">Take a photo, see a Polaroid. It all happens inside the camera, and the original photo is never touched.</p>

| Photo | Classic | Modern |
|:---:|:---:|:---:|
| <img src="docs/samples/lamp-original.jpg" width="250" alt="A lit floor lamp in a red-orange room"> | <img src="docs/samples/lamp-classic.jpg" width="250" alt="The lamp as a warm, faded print"> | <img src="docs/samples/lamp-modern.jpg" width="250" alt="The lamp as a print with yellow light and teal shadows"> |
| <img src="docs/samples/bookshelf-original.jpg" width="250" alt="A red lamp on a bookshelf beside a guitar"> | <img src="docs/samples/bookshelf-classic.jpg" width="250" alt="The bookshelf as a brown, faded print"> | <img src="docs/samples/bookshelf-modern.jpg" width="250" alt="The bookshelf as a print with teal shadows"> |
| <img src="docs/samples/leaves-original.jpg" width="250" alt="Leaves blended with an orange curtain"> | <img src="docs/samples/leaves-classic.jpg" width="250" alt="The leaves as a soft, yellowed print"> | <img src="docs/samples/leaves-modern.jpg" width="250" alt="The leaves as a bright print with green shadows"> |

*a6000 photos, cropped square. These prints were made on a computer with the app's own print code. The leaves are part of a double exposure.*

- **Classic**: warm, soft and faded, matched to old prints
- **Modern**: deep teal shadows and yellow light, based on [measured Polaroid film](film/SOURCES.md)

Both add the white frame, a soft glow around lights, darker corners and grain.

## Install
You need a Sony a6000 (ILCE-6000), a USB cable and [Sony-PMCA-RE](https://github.com/ma1co/Sony-PMCA-RE) on a computer.

1. On the camera, set MENU > Setup > USB Connection to **MTP**, then connect it.
2. Download [`Polaroid-1.2.apk`](Polaroid-1.2.apk) and run `pmca-console install -f Polaroid-1.2.apk`.
3. Unplug the camera and open Polaroid from MENU > Application List.

If the computer sees the camera but gets no answer, unplug it, take the battery out for 10 seconds and try again.

> **Use at your own risk.** This is an unofficial app, tried on one a6000 with firmware 3.20.

## Use
| Button | What it does |
|---|---|
| Left / right | Classic or Modern |
| Up / down, or a dial | Brighter or darker |
| Half-press | Focus in the middle (green when locked) |
| Shutter | Takes the photo and shows the print |
| PLAY | Look through the prints |
| MENU or trash | Leave |

- Set Quality to Fine or RAW & JPEG. RAW alone gives no print.
- Prints are saved in the `POLAROID` folder on the card. The camera's own playback does not list them: use PLAY in the app.
- An orange dot means a print is being saved. Leave the camera on until it goes. You can keep shooting.

## Good to know
- **Before the shot you see the camera's normal picture.** The look appears on the print.
- **Saving is slow.** The first three full-size prints took 19 to 34 seconds each. `POLAROID/LOG.TXT` on the card notes the times.
- **Smooth prints on screen, new in 1.2:** the camera's app screen seems to show only about 16 levels of each colour, which put
  rings around lights. Prints on screen now use fine dots instead. Saved prints never had the rings.

![The camera screen imitated on a computer: rings before, smooth after](docs/rings-before-after.png)

## Build it yourself
The scripts are for a Mac and expect the Android tools (JDK, SDK build-tools 28.0.3, platform android-25, NDK r16b, CMake 3.6.4111459)
in `~/Library/Caches/SonyFuji-build-tools`. Two projects are needed but not copied here:

```bash
git clone https://github.com/Nicell/jpegcam deps/jpegcam
git clone -b 2.1.5.1 https://github.com/libjpeg-turbo/libjpeg-turbo deps/libjpeg-turbo
./build.sh
```

The first supplies only the Sony camera class definitions, which are not packed into the app. The first build makes your own signing key
in `deps/`. An app signed with it will not install over the one here, so remove that first.

| Path | What it is |
|---|---|
| `src/` | The app: camera, buttons, screen, card |
| `native/` | The print engine (C++) and its colour tables |
| `film/` | Where the colours come from |
| `tests/app.sh PHOTO.jpg FOLDER` | Runs the real app code on a Mac against a pretend camera |
| `tests/engine.py PHOTO.jpg OLD_ENGINE FOLDER` | Tests the print engine and compares it with an earlier build of it |

The a6000's processor lacks some common instructions, and using one halts the camera, so `build.sh` refuses to build an app that contains them.

## Credits
[ma1co](https://github.com/ma1co) for making apps on these cameras possible, Ryan Kunkleman for the measured film, and libjpeg-turbo:
see [THIRD-PARTY.md](THIRD-PARTY.md).

## Licence
[MIT](LICENSE). The work listed in [THIRD-PARTY.md](THIRD-PARTY.md) keeps its own terms.

Not affiliated with Sony or Polaroid. Those names belong to their owners.
