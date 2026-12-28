# The app image, and why the jar has a fixed name

Two things about the packaged app are load-bearing for the in-app updater, and
both are done by `build.gradle.kts` at the end of `createDistributable`.

## 1. The jar is renamed to `app/morpho.jar`

jpackage names the app's own jar after the project plus a content hash
(`morpho-desktop-0.1.0-1b6d9efd.jar`). The updater checks a staged download for a
fixed path before it touches the installed folder, and an app that is already
installed cannot be taught a new name. So the image is fixed at build time: the
jar is renamed to `morpho.jar` and `Morpho.cfg` is pointed at it.

Both the zip and the MSI are produced from that same image, so both carry the
fixed name.

## 2. The image carries a `VERSION` marker

The updater writes the version into the folder it just unpacked, and the swap
script compares that marker with the release tag before renaming anything. A
release whose zip does not carry the marker is refused rather than half-installed.

## What the staged check looks for

`Updater.checkStaged` and the swap script both want:

```
Morpho.exe
app/morpho.jar
runtime/bin/server/jvm.dll
runtime/release
VERSION            (equal to the release version)
```

A jpackage image has no `java.exe` or `javaw.exe`: `Morpho.exe` loads `jvm.dll`
directly. The check asks for the runtime, not for a launcher, so nothing has to be
faked into the image.

## The swap

The running exe cannot replace itself on Windows, and copying files over a live
folder can be interrupted halfway into a mixed folder. So nothing is ever copied
over the install:

1. the release zip is unpacked into a sibling of the install folder
   (`<name>.new-<version>`), which is on the same volume, so moving it in is a
   rename;
2. the staged tree is checked;
3. a `.bat` waits for this process, renames the live folder to
   `<name>.old-<version>`, renames the new one in, starts it, and deletes the old
   folder only once the new build has stayed up. Every failure path puts the old
   folder back.

The result is written to `%LOCALAPPDATA%\Morpho\update-result.txt` so the next
launch can say plainly whether it replaced or rolled back.
