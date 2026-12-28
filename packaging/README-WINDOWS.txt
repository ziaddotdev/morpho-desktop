morpho for Windows
==================

Two ways to run it:

  Installer (recommended)
    Run Morpho-windows-x64.msi. It installs for your user only, no admin
    rights, under %LOCALAPPDATA%. Install once; the app updates itself from
    inside afterwards.

  Zip
    Unzip this folder anywhere and run Morpho.exe. The Java runtime is inside
    the folder, so nothing has to be installed. This is the file the in-app
    updater downloads.

First run
---------

The conversion engine (FFmpeg with libass, x264, libvpx, LAME, libopus and
libvorbis) downloads once, about 200 MB, and the app says so on screen while it
does. After that everything works offline, including subtitle burning and the
ten bundled Arabic fonts.

If FFmpeg is already on this machine, morpho uses it instead of downloading.
Set MORPHO_FFMPEG_DIR to the folder holding ffmpeg.exe and ffprobe.exe to point
at one explicitly.

Where things live
-----------------

  %LOCALAPPDATA%\Morpho\             settings, fonts, the engine, the log
  %LOCALAPPDATA%\Morpho\morpho.log   what the app did, for a bug report

Conversions are written next to the source file unless you pick another output
folder in the app.

Uninstalling
------------

Use "Apps & features" as usual. Your settings, fonts and the engine stay in
%LOCALAPPDATA%\Morpho; delete that folder to remove them too.

morpho is free software under the GNU General Public License v3.0. There is no
tracking, no analytics and no telemetry.
