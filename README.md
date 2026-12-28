# morpho — Windows

The Windows side of morpho: a media converter for video, audio and images, with
subtitles burned into the picture in a font you choose, and Arabic handled
properly rather than approximately.

Same screens, same design system, same conversion engine as the Android app. A
Kotlin + Compose Desktop app, native throughout: no WebView, no hybrid shell, no
Electron. The app never links FFmpeg — it starts `ffmpeg.exe` as a child process
and reads the progress FFmpeg reports.

**Status: first build.** The tree compiles and the screens render (see `shots/`),
but the Windows package itself is produced by CI on a Windows runner and has not
been installed on a Windows machine yet. Treat nothing as proven until the
workflow is green and the app runs on Windows.

## What it does

- Converts between the containers and codecs listed in
  `src/main/kotlin/app/morpho/core/Catalog.kt`. The counts on the About screen are
  computed from that file, so the UI cannot claim more than the build can do.
- Burns SRT, VTT, SSA and ASS subtitles into the video with libass, in a font the
  user picks from ten bundled Arabic faces or downloads from Google Fonts.
- Passes frame timing through by default (`-fps_mode passthrough`), so a variable
  frame rate source keeps its frame count and timestamps. A chosen frame rate is
  CFR and will duplicate or drop frames; the UI says so.
- Trims with output-side seek on re-encode, so the cut lands on the frame shown
  rather than the nearest keyframe.
- Converts a batch: several files, one recipe, a status per row.

## The six states

One screen, and the state is read off the queue rather than picked by the user:

| state | what it shows |
|---|---|
| empty | an invitation to pick or drop files, and the engine's own progress |
| selected | one file: name, type, size, length, streams, output, timing, subtitles |
| queue | more than one file: the same recipe, a status per row |
| running | real percentage from FFmpeg, the current stage, time left when known, cancel |
| success | where the file is, how big it is, open, show in folder, copy the path, convert another |
| error | what went wrong in plain words, retry, and the technical log folded away |

An indeterminate indicator is used when FFmpeg has not reported a speed yet:
there is no honest number to show, so none is invented.

## The engine

The Android app ships FFmpeg inside the APK. A desktop build cannot: an FFmpeg
with libass, x264, libvpx, LAME, libopus and libvorbis is about 200 MB, and every
update would re-download it. So morpho fetches it once, on first run, from the
BtbN GPL build, and says so on screen while it does. After unpacking it asks the
binary what it can do; if the `ass` filter is missing, that is a failed download
rather than subtitles that silently never appear.

An FFmpeg already on the machine is used instead of downloading. `MORPHO_FFMPEG_DIR`
points at one explicitly.

## Build it

Needs JDK 21. The Windows package is built on Windows, in CI:

```
gradlew.bat createDistributable
```

The result is `build\compose\binaries\main\app\Morpho\` — a self-contained folder
with a bundled runtime and `Morpho.exe`.

Render the screens without a display (used to check the UI, and for `shots/`):

```
gradlew.bat shots -Pout=shots
```

### GitHub Actions

`.github/workflows/windows.yml` builds the zip and the per-user MSI on
`windows-latest` and uploads both as artifacts on every push to `main`. Push a tag
(`git tag v0.1.0 && git push origin v0.1.0`) and the same two files are attached
to the release in `ziaddotdev/morpho-desktop-releases`, which is where the in-app
updater reads from.

## Layout

```
src/main/kotlin/app/morpho/
  Main.kt            window, drop target, file pickers, --shots renderer
  core/AppPaths.kt   where data, the engine and the install folder live
  core/Catalog.kt    every container and codec, as data
  core/Commands.kt   choices -> an FFmpeg argument list
  core/Conversion.kt one file through probe, subtitles, convert
  core/Engine.kt     finds or fetches ffmpeg.exe / ffprobe.exe
  core/Fonts.kt      bundled and downloaded fonts, fontconfig for libass
  core/Probe.kt      ffprobe -> MediaInfo
  core/Subtitles.kt  any subtitle -> ASS, restyled, burned with shaping=complex
  core/Tools.kt      runs the binaries, parses -progress
  core/Updates.kt    reads releases, stages and swaps the app folder
  ui/App.kt          the six states
  ui/AppState.kt     the state machine and every action
  ui/Strings.kt      every word, in Arabic and English
  ui/Theme.kt        the colour set and the type scale, unchanged from Android
```

## Notes

- Nothing is uploaded. No account, no telemetry, no server.
- The engine downloads once; bundled fonts work offline.
- The updater replaces the app folder from the release zip, keeping settings,
  fonts and the engine in `%LOCALAPPDATA%\Morpho`.
- GPL-3.0, because the FFmpeg build enables x264 and x265. See `NOTICE.md`.
