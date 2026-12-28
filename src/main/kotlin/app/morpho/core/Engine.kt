package app.morpho.core

import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.ZipInputStream

/**
 * The conversion engine: two FFmpeg binaries.
 *
 * The Android app ships them inside the APK. A desktop build cannot: an FFmpeg
 * with libass, x264, libvpx, LAME, libopus and libvorbis is about 200 MB, and
 * putting that inside the installer would make every update re-download it. So
 * morpho fetches it once, on first run, and says so on screen while it does.
 *
 * What it fetches is the BtbN GPL build, the same external libraries the Android
 * build compiles in. After unpacking, the binary is asked what it can do: if the
 * `ass` filter is missing, the burn would silently produce no subtitles, so that
 * is treated as a failed download rather than discovered later.
 *
 * An FFmpeg already on the machine is used instead of downloading, and
 * MORPHO_FFMPEG_DIR points at one explicitly.
 */
data class Engine(
    val tools: Tools,
    val version: String,
    val capabilities: Tools.Capabilities,
) {
    val libassOk: Boolean get() = capabilities.libass
}

sealed interface EngineState {
    data object Checking : EngineState
    data class Downloading(val received: Long, val total: Long) : EngineState
    data object Unpacking : EngineState
    data class Ready(val engine: Engine) : EngineState
    data class Failed(val problem: EngineProblem, val detail: String) : EngineState
}

enum class EngineProblem { MISSING, NO_NETWORK, DOWNLOAD_FAILED, UNPACK_FAILED, NO_LIBASS, WILL_NOT_RUN }

object EngineManager {

    /** Pinned to BtbN's rolling "latest" GPL build: the same libraries as Android. */
    const val DOWNLOAD_URL = "https://github.com/BtbN/FFmpeg-Builds/releases/download/latest/ffmpeg-master-latest-win64-gpl.zip"

    private val BINARIES = listOf("ffmpeg", "ffprobe")

    private fun exe(name: String): String = if (AppPaths.isWindows) "$name.exe" else name

    /** Environment every run needs: a writable temp dir and our own fontconfig. */
    fun environment(): Map<String, String> {
        val fontconfig = Fonts.fontconfigFile()
        val env = mutableMapOf(
            "FONTCONFIG_FILE" to fontconfig.absolutePath,
            "FONTCONFIG_PATH" to fontconfig.parentFile!!.absolutePath,
            "LC_ALL" to "C.UTF-8",
            "HOME" to AppPaths.dataDir.absolutePath,
        )
        if (AppPaths.isWindows) {
            env["TEMP"] = AppPaths.workDir.absolutePath
            env["TMP"] = AppPaths.workDir.absolutePath
        } else {
            env["TMPDIR"] = AppPaths.workDir.absolutePath
        }
        return env
    }

    /** Builds an Engine around a folder that holds both binaries, or null if it does not. */
    fun fromDir(dir: File, requireLibass: Boolean = false): Engine? {
        val ffmpeg = File(dir, exe("ffmpeg"))
        val ffprobe = File(dir, exe("ffprobe"))
        if (!ffmpeg.isFile || !ffprobe.isFile) return null
        if (!AppPaths.isWindows) {
            // an unpacked Windows build on a dev machine is not runnable
            runCatching { ffmpeg.setExecutable(true) }
        }
        val tools = Tools(ffmpeg, ffprobe, environment())
        val version = runCatching { tools.version() }.getOrNull()?.takeIf { it.contains("ffmpeg version") } ?: return null
        val capabilities = runCatching { tools.capabilities() }.getOrNull() ?: return null
        if (requireLibass && !capabilities.libass) return null
        return Engine(tools, version.substringAfter("ffmpeg version").trim().substringBefore(" "), capabilities)
    }

    /** Every place an FFmpeg could already be, in the order worth trying. */
    fun candidates(): List<File> {
        val dirs = mutableListOf<File>()
        System.getenv("MORPHO_FFMPEG_DIR")?.takeIf { it.isNotBlank() }?.let { dirs += File(it) }
        dirs += AppPaths.engineDir
        dirs += File(AppPaths.installDir(), "bin")
        dirs += File(AppPaths.installDir(), "engine")
        dirs += File(".")
        // whatever is on PATH
        System.getenv("PATH").orEmpty().split(File.pathSeparatorChar).filter { it.isNotBlank() }.forEach {
            dirs += File(it)
        }
        return dirs.distinct()
    }

    fun locate(): Engine? {
        for (dir in candidates()) {
            val engine = runCatching { fromDir(dir) }.getOrNull() ?: continue
            Log.i("engine", "found ffmpeg ${engine.version} in ${dir.absolutePath}")
            return engine
        }
        return null
    }

    /**
     * Returns a usable engine, fetching one when the machine has none. Blocking:
     * called from a background dispatcher, with state pushed to the UI.
     */
    fun ensure(onState: (EngineState) -> Unit): Engine {
        locate()?.let { engine ->
            Prefs.setEngineVersion(engine.version)
            onState(EngineState.Ready(engine))
            return engine
        }
        if (!AppPaths.isWindows) {
            onState(
                EngineState.Failed(
                    EngineProblem.MISSING,
                    "no ffmpeg found on PATH and this build only downloads the Windows engine",
                )
            )
            throw EngineFailure("engine", "no ffmpeg")
        }
        onState(EngineState.Checking)
        val zip = File(AppPaths.engineDir, "engine.zip")
        try {
            download(zip, onState)
        } catch (e: Exception) {
            Log.e("engine", "download failed", e)
            onState(EngineState.Failed(EngineProblem.DOWNLOAD_FAILED, e.message.orEmpty()))
            throw EngineFailure("engine-download", e.message.orEmpty())
        }
        onState(EngineState.Unpacking)
        try {
            unpack(zip)
        } catch (e: Exception) {
            Log.e("engine", "unpack failed", e)
            onState(EngineState.Failed(EngineProblem.UNPACK_FAILED, e.message.orEmpty()))
            throw EngineFailure("engine-unpack", e.message.orEmpty())
        } finally {
            zip.delete()
        }
        val engine = fromDir(AppPaths.engineDir)
            ?: run {
                onState(EngineState.Failed(EngineProblem.WILL_NOT_RUN, "the unpacked ffmpeg did not start"))
                throw EngineFailure("engine-verify", "the unpacked ffmpeg did not start")
            }
        if (!engine.capabilities.libass) {
            onState(
                EngineState.Failed(
                    EngineProblem.NO_LIBASS,
                    "this ffmpeg has no ass filter, so subtitle burning would produce no subtitles",
                )
            )
            throw EngineFailure("engine-verify", "no libass")
        }
        Prefs.setEngineVersion(engine.version)
        Log.i("engine", "engine ready: ${engine.version} libass=${engine.capabilities.libass} x264=${engine.capabilities.x264}")
        onState(EngineState.Ready(engine))
        return engine
    }

    private fun download(target: File, onState: (EngineState) -> Unit) {
        target.parentFile?.mkdirs()
        val partial = File(target.absolutePath + ".part")
        val connection = (URI.create(DOWNLOAD_URL).toURL().openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "morpho-desktop")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw java.io.IOException("HTTP $code")
            val total = connection.contentLengthLong.takeIf { it > 0 } ?: 0L
            var received = 0L
            connection.inputStream.use { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var lastReport = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        received += read
                        if (received - lastReport > 512 * 1024) {
                            lastReport = received
                            onState(EngineState.Downloading(received, total))
                        }
                    }
                }
            }
            if (received == 0L) throw java.io.IOException("empty download")
            Files.move(partial.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            Log.i("engine", "downloaded $received bytes of $total")
        } finally {
            partial.delete()
            connection.disconnect()
        }
    }

    /** Pulls only the two binaries out of the archive: the zip also carries ffplay. */
    private fun unpack(zip: File) {
        val wanted = BINARIES.associateWith { "bin/${exe(it)}" }
        val found = mutableSetOf<String>()
        ZipInputStream(zip.inputStream().buffered()).use { input ->
            var entry = input.nextEntry
            while (entry != null) {
                val name = entry.name.replace('\\', '/')
                val match = wanted.entries.firstOrNull { name.endsWith("/" + it.value) }
                if (match != null && !entry.isDirectory) {
                    val target = File(AppPaths.engineDir, exe(match.key))
                    target.outputStream().use { output -> input.copyTo(output) }
                    found += match.key
                    Log.i("engine", "unpacked ${entry.name} -> ${target.name} (${target.length()} bytes)")
                }
                input.closeEntry()
                entry = input.nextEntry
            }
        }
        val missing = BINARIES.filterNot { it in found }
        if (missing.isNotEmpty()) {
            throw java.io.IOException("the archive did not contain ${missing.joinToString()}")
        }
    }

    /** For the settings row: what is installed, without starting it. */
    fun describeInstalled(): String? {
        val version = Prefs.engineVersion() ?: return null
        val dir = AppPaths.engineDir
        if (!File(dir, exe("ffmpeg")).isFile) return null
        return version
    }

    @Suppress("unused")
    private fun sizeOf(file: File): Long = runCatching {
        RandomAccessFile(file, "r").use { it.length() }
    }.getOrDefault(0L)
}
