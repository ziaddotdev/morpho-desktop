package app.morpho.core

import java.io.File
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.ZipInputStream

const val APP_VERSION = "0.1.0"
const val RELEASES_REPO = "ziaddotdev/morpho-desktop-releases"

data class ReleaseInfo(
    val tag: String,
    val name: String,
    val notes: String,
    val zipUrl: String?,
    val msiUrl: String? = null,
) {
    val version: String get() = tag.removePrefix("v").removePrefix("V")
}

/**
 * Reads the latest release from GitHub. A plain read: no account, no token, no
 * telemetry, and nothing about the user is sent.
 */
object Releases {

    fun latest(): ReleaseInfo? {
        val client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build()
        val request = HttpRequest.newBuilder(URI.create("https://api.github.com/repos/$RELEASES_REPO/releases/latest"))
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "morpho-desktop")
            .GET()
            .build()
        Log.i("update", "checking the latest release")
        val response = client.send(request, HttpResponse.BodyHandlers.ofString())
        if (response.statusCode() != 200) {
            Log.w("update", "GitHub answered ${response.statusCode()}")
            throw IOException("GitHub answered ${response.statusCode()}")
        }
        val body = response.body()
        val tag = jsonString(body, "tag_name") ?: throw IOException("no tag in the release")
        val name = jsonString(body, "name") ?: tag
        val notes = jsonString(body, "body") ?: ""
        val zipUrl = Regex("\"browser_download_url\"\\s*:\\s*\"([^\"]+\\.zip)\"").find(body)?.groupValues?.get(1)
        val msiUrl = Regex("\"browser_download_url\"\\s*:\\s*\"([^\"]+\\.msi)\"").find(body)?.groupValues?.get(1)
        Log.i("update", "latest is $tag zip=${zipUrl != null} msi=${msiUrl != null}")
        return ReleaseInfo(tag, name, notes, zipUrl, msiUrl)
    }

    private fun jsonString(json: String, key: String): String? {
        val marker = "\"$key\""
        val start = json.indexOf(marker)
        if (start < 0) return null
        var index = json.indexOf(':', start + marker.length)
        if (index < 0) return null
        index++
        while (index < json.length && json[index].isWhitespace()) index++
        if (index >= json.length || json[index] != '"') return null
        index++
        val out = StringBuilder()
        while (index < json.length) {
            val c = json[index]
            when {
                c == '\\' && index + 1 < json.length -> {
                    when (val next = json[index + 1]) {
                        'n' -> out.append('\n')
                        't' -> out.append('\t')
                        'r' -> out.append('\r')
                        'u' -> {
                            val hex = json.substring(index + 2, minOf(index + 6, json.length))
                            out.append(hex.toIntOrNull(16)?.toChar() ?: '?')
                            index += 4
                        }
                        else -> out.append(next)
                    }
                    index += 2
                }
                c == '"' -> return out.toString()
                else -> { out.append(c); index++ }
            }
        }
        return out.toString()
    }

    fun isNewer(latest: String, current: String = APP_VERSION): Boolean {
        fun parts(value: String) = value.removePrefix("v").split('.', '-', '+')
            .map { it.takeWhile { ch -> ch.isDigit() }.toIntOrNull() ?: 0 }
        val a = parts(latest)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val left = a.getOrElse(i) { 0 }
            val right = b.getOrElse(i) { 0 }
            if (left != right) return left > right
        }
        return false
    }
}

class InstallNotWritable(dir: File) : IOException("not writable: " + dir.absolutePath)

/**
 * In-app update, staged and swapped. Same shape as the LOADERS desktop updater,
 * which is the version that has been running on Windows since 0.7.2:
 *
 *  1. the release zip is downloaded into the data folder and unpacked into a
 *     sibling of the install folder (`<name>.new-<version>`). The sibling is on
 *     the same volume, so moving it into place is a rename, not a copy;
 *  2. the staged tree is checked before anything is touched: the exe, the jar,
 *     the bundled runtime, and the version marker;
 *  3. a .bat waits for this process, renames the live folder aside, renames the
 *     new one in, starts it, and only deletes the old folder once the new build
 *     has stayed up. Every failure path puts the old folder back.
 *
 * Whatever path the .bat takes, it writes it to update-result.txt so the next
 * launch can say plainly whether it replaced or rolled back.
 */
object Updater {

    private const val EXE = "Morpho.exe"

    fun installDir(): File = AppPaths.installDir()

    fun resultFile(): File = AppPaths.updateResultFile

    fun readResult(): String? {
        val file = resultFile()
        if (!file.isFile) return null
        val text = runCatching { file.readText().trim() }.getOrDefault("")
        runCatching { file.delete() }
        return text.ifBlank { null }
    }

    fun canWrite(dir: File): Boolean = runCatching {
        dir.mkdirs()
        val probe = File(dir, ".morpho-write-test")
        probe.writeText("ok")
        probe.delete()
        true
    }.getOrDefault(false)

    /** Removes folders a previous update left behind. */
    fun cleanLeftovers() {
        runCatching {
            val install = installDir()
            if (install.name.contains(".new-")) return
            val parent = install.parentFile ?: return
            val prefixes = listOf("${install.name}.new-", "${install.name}.old-")
            parent.listFiles()?.forEach { sibling ->
                if (sibling.isDirectory && prefixes.any { sibling.name.startsWith(it) }) {
                    runCatching { sibling.deleteRecursively() }
                }
            }
        }
    }

    fun stageAndSwap(release: ReleaseInfo, onStage: (String) -> Unit): File {
        try {
            return stageAndSwapUnlogged(release, onStage)
        } catch (error: Throwable) {
            Log.e("update", "the swap path failed", error)
            throw error
        }
    }

    private fun stageAndSwapUnlogged(release: ReleaseInfo, onStage: (String) -> Unit): File {
        val zipUrl = release.zipUrl ?: throw IOException("this release has no zip attached")
        val install = installDir()
        if (!canWrite(install)) throw InstallNotWritable(install)
        val parent = install.parentFile ?: throw InstallNotWritable(install)
        if (!canWrite(parent)) throw InstallNotWritable(parent)

        val version = release.version
        val staging = File(parent, "${install.name}.new-$version")
        val old = File(parent, "${install.name}.old-$version")
        staging.deleteRecursively()
        old.deleteRecursively()

        val work = AppPaths.updateDir.apply { mkdirs() }
        val zip = File(work, "update-$version.zip")
        onStage("download")
        Log.i("update", "stage download version=$version")
        download(zipUrl, zip)
        onStage("unpack")
        Log.i("update", "stage unpack version=$version")
        staging.mkdirs()
        unzip(zip, staging)
        runCatching { zip.delete() }

        onStage("check")
        Log.i("update", "stage check version=$version")
        checkStaged(staging, version)
        File(staging, "VERSION").writeText(version)

        onStage("swap")
        Log.i("update", "stage swap version=$version")
        if (!AppPaths.isWindows) {
            if (old.exists()) old.deleteRecursively()
            if (!install.renameTo(old)) throw IOException("could not move the old folder aside")
            if (!staging.renameTo(install)) {
                old.renameTo(install)
                throw IOException("could not move the new folder into place")
            }
            return File(install, "VERSION")
        }
        val script = writeSwapScript(staging, install, old, version)
        launchSwap(script)
        return script
    }

    /** The second path, for when the folder swap cannot run at all. */
    fun installWithInstaller(release: ReleaseInfo, onStage: (String) -> Unit): File {
        val url = release.msiUrl ?: throw IOException("this release has no installer attached")
        val work = AppPaths.updateDir.apply { mkdirs() }
        val msi = File(work, "Morpho-${release.version}.msi")
        onStage("download-installer")
        download(url, msi)
        onStage("install")
        Log.i("update", "stage install with the msi version=${release.version}")
        val script = File(work, "run-installer.bat")
        script.writeText(
            INSTALL_SCRIPT
                .replace("@MSI@", msi.absolutePath)
                .replace("@PID@", ProcessHandle.current().pid().toString())
                .replace("\n", "\r\n")
        )
        launchSwap(script)
        return msi
    }

    private val INSTALL_SCRIPT = """
        @echo off
        setlocal EnableExtensions
        cd /d "%~dp0"
        set "MSI=@MSI@"
        set "PID=@PID@"
        :waitpid
        tasklist /FI "PID eq %PID%" /NH /FO CSV 2>nul | findstr /C:",%PID%," >nul
        if not errorlevel 1 (
          ping -n 2 127.0.0.1 >nul
          goto waitpid
        )
        msiexec /i "%MSI%" /qb /norestart
        exit /b 0
    """.trimIndent()

    /** Is the unpacked tree a complete app image of the version we asked for? */
    fun checkStaged(staging: File, version: String) {
        if (!File(staging, EXE).isFile) throw IOException("the update has no $EXE")
        if (!File(staging, "app/morpho.jar").isFile) throw IOException("the update has no app/morpho.jar")
        // a jpackage image has no java.exe/javaw.exe: the launcher loads jvm.dll
        if (!File(staging, "runtime/bin/server/jvm.dll").isFile) throw IOException("the update has no bundled runtime")
        if (!File(staging, "runtime/release").isFile) throw IOException("the update has no runtime release file")
        val marker = File(staging, "VERSION")
        if (marker.isFile) {
            val staged = marker.readText().trim().removePrefix("v")
            if (staged != version.removePrefix("v")) {
                throw IOException("the update says $staged, the release says $version")
            }
        }
    }

    private fun download(url: String, target: File) {
        val client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.ALWAYS).build()
        val request = HttpRequest.newBuilder(URI.create(url)).header("User-Agent", "morpho-desktop").build()
        val response = client.send(request, HttpResponse.BodyHandlers.ofInputStream())
        if (response.statusCode() !in 200..299) throw IOException("HTTP ${response.statusCode()}")
        val partial = File(target.absolutePath + ".part")
        response.body().use { input -> partial.outputStream().use { output -> input.copyTo(output) } }
        Files.move(partial.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    private fun unzip(zip: File, target: File) {
        ZipInputStream(zip.inputStream().buffered()).use { input ->
            var entry = input.nextEntry
            while (entry != null) {
                val out = File(target, entry.name)
                if (!out.canonicalPath.startsWith(target.canonicalPath + File.separator) && out.canonicalPath != target.canonicalPath) {
                    throw IOException("unexpected path in the update: ${entry.name}")
                }
                if (entry.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile?.mkdirs()
                    out.outputStream().use { input.copyTo(it) }
                }
                input.closeEntry()
                entry = input.nextEntry
            }
        }
    }

    /**
     * The swap script. Kept outside the folders it moves: cmd holds the .bat
     * open, and the staging folder becomes the install folder.
     *
     * Result codes: replaced, rolled-back, busy, failed:incomplete,
     * failed:old-locked, failed:lost.
     */
    private fun writeSwapScript(staging: File, install: File, old: File, version: String): File {
        val script = File(AppPaths.updateDir.apply { mkdirs() }, "apply-update.bat")
        val text = SWAP_SCRIPT
            .replace("@NEW@", staging.absolutePath)
            .replace("@DST@", install.absolutePath)
            .replace("@OLD@", old.absolutePath)
            .replace("@RESULT@", resultFile().absolutePath)
            .replace("@PID@", ProcessHandle.current().pid().toString())
            .replace("@VER@", version)
            .replace("\n", "\r\n")
        script.writeText(text)
        return script
    }

    private fun launchSwap(script: File) {
        ProcessBuilder("cmd", "/c", "start", "", "/min", "\"${script.absolutePath}\"")
            .directory(script.parentFile)
            .start()
    }

    private val SWAP_SCRIPT = """
        @echo off
        setlocal EnableExtensions
        cd /d "%~dp0"
        set "NEW=@NEW@"
        set "DST=@DST@"
        set "OLD=@OLD@"
        set "RESULT=@RESULT@"
        set "PID=@PID@"
        set "VER=@VER@"

        rem 1. the app that started this update has to be gone first
        :waitpid
        tasklist /FI "PID eq %PID%" /NH /FO CSV 2>nul | findstr /C:",%PID%," >nul
        if not errorlevel 1 (
          ping -n 2 127.0.0.1 >nul
          goto waitpid
        )

        rem 2. no other copy of the app may be running, or the folder will not move
        set /a tries=0
        :others
        tasklist /FI "IMAGENAME eq Morpho.exe" /NH /FO CSV 2>nul | findstr /I /C:"Morpho.exe" >nul
        if errorlevel 1 goto check
        set /a tries+=1
        if %tries% GEQ 20 goto busy
        ping -n 2 127.0.0.1 >nul
        goto others
        :busy
        >"%RESULT%" echo busy
        exit /b 0

        rem 3. the unpacked copy has to be a complete app image of the right version
        :check
        if not exist "%NEW%\Morpho.exe" goto incomplete
        if not exist "%NEW%\app\morpho.jar" goto incomplete
        if not exist "%NEW%\runtime\bin\server\jvm.dll" goto incomplete
        if not exist "%NEW%\runtime\release" goto incomplete
        set "MARK="
        if exist "%NEW%\VERSION" set /p MARK=<"%NEW%\VERSION"
        if not "%MARK%"=="%VER%" goto incomplete
        goto swap
        :incomplete
        >"%RESULT%" echo failed:incomplete
        exit /b 0

        rem 4. rename the live folder aside, then the new one into its place.
        rem    Between these two renames both copies exist complete: nothing is lost.
        :swap
        if exist "%OLD%" rd /s /q "%OLD%" >nul 2>&1
        set /a tries=0
        :swapold
        move "%DST%" "%OLD%" >nul 2>&1
        if not exist "%DST%" goto swaplive
        set /a tries+=1
        if %tries% GEQ 10 goto oldlocked
        ping -n 2 127.0.0.1 >nul
        goto swapold
        :oldlocked
        >"%RESULT%" echo failed:old-locked
        exit /b 0

        :swaplive
        set /a tries=0
        :swaplive2
        move "%NEW%" "%DST%" >nul 2>&1
        if exist "%DST%\Morpho.exe" goto launch
        set /a tries+=1
        if %tries% GEQ 10 goto restore
        ping -n 2 127.0.0.1 >nul
        goto swaplive2

        :restore
        move "%OLD%" "%DST%" >nul 2>&1
        >"%RESULT%" echo rolled-back
        if exist "%DST%\Morpho.exe" start "" /D "%DST%" "%DST%\Morpho.exe"
        exit /b 0

        rem 5. start the new build and keep it only if it stays up
        :launch
        >"%RESULT%" echo replaced
        start "" /D "%DST%" "%DST%\Morpho.exe"
        set /a tries=0
        :watch
        ping -n 2 127.0.0.1 >nul
        tasklist /FI "IMAGENAME eq Morpho.exe" /NH /FO CSV 2>nul | findstr /I /C:"Morpho.exe" >nul
        if not errorlevel 1 goto settle
        set /a tries+=1
        if %tries% GEQ 15 goto rollback
        goto watch

        :settle
        set /a tries=0
        :settle2
        ping -n 3 127.0.0.1 >nul
        tasklist /FI "IMAGENAME eq Morpho.exe" /NH /FO CSV 2>nul | findstr /I /C:"Morpho.exe" >nul
        if errorlevel 1 goto rollback
        set /a tries+=1
        if %tries% LSS 3 goto settle2
        rd /s /q "%OLD%" >nul 2>&1
        exit /b 0

        :rollback
        rd /s /q "%DST%" >nul 2>&1
        if exist "%DST%" move "%DST%" "%NEW%.bad" >nul 2>&1
        move "%OLD%" "%DST%" >nul 2>&1
        if not exist "%DST%\Morpho.exe" goto lost
        >"%RESULT%" echo rolled-back
        start "" /D "%DST%" "%DST%\Morpho.exe"
        exit /b 0
        :lost
        >"%RESULT%" echo failed:lost
        exit /b 0
    """.trimIndent()
}
