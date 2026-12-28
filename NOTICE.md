# Third-party notices

Morpho is licensed under the GNU General Public License, version 3. The licence text is
in `LICENSE`. That choice is forced by the FFmpeg build, which enables x264 and x265.

## Native

| Component | Version | Licence | Obligation |
| --- | --- | --- | --- |
| FFmpeg | 9.1 | GPL-3.0 (built `--enable-gpl --enable-version3`) | Publish the exact source and build scripts used. `scripts/build-ffmpeg.sh` is that record; CI archives the repository with every build. |
| x264 | stable branch, commit recorded in the build log | GPL-2.0 | Copyleft; already satisfied by the app's GPL-3.0 |
| x265 | 4.1 | GPL-2.0 | Copyleft; already satisfied |
| libass | 0.17.5 | ISC | Keep the copyright notice |
| HarfBuzz | 10.1.0 | MIT ("Old MIT") | Keep the copyright notice |
| FriBidi | 1.0.16 | LGPL-2.1-or-later | Keep the notice; static linking is fine because the whole app is GPL |
| FreeType | 2.13.3 | FTL or GPL-2.0 | Using it under the FTL; keep the notice |
| fontconfig | 2.15.0 | MIT-style | Keep the notice |
| expat | 2.6.4 | MIT | Keep the notice |

## App

| Component | Licence |
| --- | --- |
| AndroidX, Jetpack Compose, Media3 | Apache-2.0 |
| Kotlin standard library, kotlinx.coroutines | Apache-2.0 |

## Fonts

All bundled families are under the SIL Open Font License 1.1. The licence file for each
one ships next to it in `app/src/main/assets/fonts/ofl/`:

- Noto Naskh Arabic, Noto Kufi Arabic — The Noto Project Authors
- Amiri — The Amiri Project Authors
- Cairo, Tajawal, Almarai, Changa, Readex Pro, Rubik, IBM Plex Sans Arabic — their
  respective authors, per the licence files

Fonts downloaded at runtime from Google Fonts are the same licence; the download is the
user's action and the file stays on the device.

## What GPL-3.0 means for distribution

Shipping an APK built from this tree means publishing the corresponding source for the
app **and** for the FFmpeg build, including the configure flags and component versions.
CI already produces that archive. It also means anyone may rebuild and redistribute the
app; the app cannot be made closed-source later without replacing the FFmpeg build with
an LGPL one and dropping x264/x265.

Nothing here is legal advice.
