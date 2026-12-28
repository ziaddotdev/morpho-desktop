package app.morpho.core

import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Where morpho keeps everything on Windows.
 *
 * Two separate places, deliberately:
 *  - [dataDir] holds the user's own things (settings, downloaded fonts, the
 *    fetched engine, the log, the update staging area). It lives under
 *    %LOCALAPPDATA% and the installer never touches it, so an update or a
 *    reinstall cannot take the user's choices with it.
 *  - the install folder holds the program itself and is replaced wholesale by
 *    the updater.
 */
object AppPaths {

    val isWindows: Boolean = System.getProperty("os.name").orEmpty().lowercase().contains("win")

    private fun env(name: String): String? = System.getenv(name)?.takeIf { it.isNotBlank() }

    private val home: File = File(System.getProperty("user.home") ?: ".")

    /** %LOCALAPPDATA%\Morpho on Windows, ~/.local/share/morpho elsewhere. */
    val dataDir: File = run {
        val base = when {
            isWindows -> env("LOCALAPPDATA")?.let { File(it) }
            else -> env("XDG_DATA_HOME")?.let { File(it) }
        } ?: File(home, if (isWindows) "AppData/Local" else ".local/share")
        File(base, "Morpho").apply { mkdirs() }
    }

    /** The engine: ffmpeg.exe and ffprobe.exe. */
    val engineDir: File = File(dataDir, "bin").apply { mkdirs() }

    /** Fonts that get passed to libass as fontsdir. */
    val fontsDir: File = File(dataDir, "fonts").apply { mkdirs() }

    /** Scratch space for one conversion at a time. */
    val workDir: File = File(dataDir, "work").apply { mkdirs() }

    val prefsFile: File = File(dataDir, "morpho.properties")
    val logFile: File = File(dataDir, "morpho.log")
    val updateDir: File = File(dataDir, "update").apply { mkdirs() }
    val updateResultFile: File = File(dataDir, "update-result.txt")

    /** Where the running program lives, as far as the updater can tell. */
    fun installDir(): File = Install.locate()
}

object Log {
    private val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    private const val MAX_BYTES = 1_000_000L

    @Synchronized
    fun line(tag: String, message: String) {
        val text = "${LocalDateTime.now().format(stamp)} [$tag] $message"
        System.err.println(text)
        runCatching {
            if (AppPaths.logFile.length() > MAX_BYTES) {
                val old = File(AppPaths.logFile.parentFile, "morpho.log.old")
                old.delete()
                AppPaths.logFile.renameTo(old)
            }
            AppPaths.logFile.appendText(text + "\n")
        }
    }

    fun i(tag: String, message: String) = line(tag, message)

    fun w(tag: String, message: String) = line(tag, "warning: $message")

    fun e(tag: String, message: String, error: Throwable? = null) {
        line(tag, message + (error?.let { ": ${it.javaClass.simpleName}: ${it.message}" } ?: ""))
        error?.stackTrace?.take(8)?.forEach { line(tag, "    at $it") }
    }
}

/**
 * Finds the app image root: the folder holding Morpho.exe, app\ and runtime\.
 * The updater needs this to know which folder it is about to replace.
 */
object Install {

    fun locate(): File {
        val codeSource = Install::class.java.protectionDomain?.codeSource?.location
        val jar = codeSource?.let { runCatching { File(it.toURI()) }.getOrNull() }
        var dir: File? = jar?.let { if (it.isDirectory) it else it.parentFile }
        while (dir != null) {
            if (File(dir, "VERSION").isFile) return dir
            if (File(dir, "runtime").isDirectory && File(dir, "app").isDirectory) return dir
            dir = dir.parentFile
        }
        return jar?.parentFile ?: File(".").absoluteFile
    }
}
