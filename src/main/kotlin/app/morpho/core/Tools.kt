package app.morpho.core

import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/**
 * Runs the two FFmpeg binaries as child processes, exactly the way the Android
 * build does: the app never links FFmpeg, it starts it and reads its output.
 *
 * `-progress pipe:1` is the only progress source: it is what FFmpeg itself
 * reports, so the percentage in the UI is the work done, not an estimate.
 */
class Tools(
    val ffmpeg: File,
    val ffprobe: File,
    private val environment: Map<String, String>,
) {

    class Result(val exitCode: Int, val output: List<String>) {
        val ok: Boolean get() = exitCode == 0
        val text: String get() = output.joinToString("\n")
    }

    data class Progress(
        val frame: Long = 0,
        val timeMs: Long = 0,
        val speed: String = "",
        val done: Boolean = false,
        val exitCode: Int? = null,
    )

    private fun binary(name: String): File = when (name) {
        "ffmpeg" -> ffmpeg
        "ffprobe" -> ffprobe
        else -> error("unknown tool $name")
    }

    fun run(name: String, args: List<String>, keep: Int = 300): Result {
        val command = mutableListOf(binary(name).absolutePath).apply { addAll(args) }
        Log.i("run", command.joinToString(" "))
        val process = ProcessBuilder(command)
            .redirectErrorStream(true)
            .also { it.environment().putAll(environment) }
            .start()
        val lines = ArrayDeque<String>()
        process.inputStream.bufferedReader().forEachLine { line ->
            lines.addLast(line)
            if (lines.size > keep) lines.removeFirst()
        }
        val code = process.waitFor()
        return Result(code, lines.toList())
    }

    /** The version banner, used to prove the binary runs at all. */
    fun version(): String = run("ffmpeg", listOf("-version"), keep = 4).output.firstOrNull().orEmpty()

    /** Whether this build has the pieces morpho needs. */
    fun capabilities(): Capabilities {
        val filters = run("ffmpeg", listOf("-hide_banner", "-filters"), keep = 4000).text
        val encoders = run("ffmpeg", listOf("-hide_banner", "-encoders"), keep = 4000).text
        return Capabilities(
            libass = Regex("(?m)^\\s*\\S+\\s+ass\\s").containsMatchIn(filters),
            x264 = encoders.contains("libx264"),
            fontconfig = Regex("(?m)^\\s*\\S+\\s+subtitles\\s").containsMatchIn(filters) || filters.contains(" ass "),
        )
    }

    data class Capabilities(val libass: Boolean, val x264: Boolean, val fontconfig: Boolean)

    @Volatile
    private var running: Process? = null

    /** Stops the process the app started. FFmpeg finishes the file it is on. */
    fun cancelCurrent() {
        running?.let { process ->
            Log.i("run", "cancel requested, destroying pid ${process.pid()}")
            runCatching { process.destroy() }
            runCatching { process.descendants().forEach { it.destroy() } }
        }
    }

    /**
     * Runs FFmpeg and emits the progress FFmpeg reports. Cancelling the collector
     * kills the process, so a cancelled conversion leaves no orphan behind.
     */
    fun runWithProgress(name: String, args: List<String>): Flow<Progress> = flow {
        val command = mutableListOf(binary(name).absolutePath).apply { addAll(args) }
        Log.i("run", command.joinToString(" "))
        val process = ProcessBuilder(command)
            .redirectErrorStream(false)
            .also { it.environment().putAll(environment) }
            .start()
        running = process

        val errors = StringBuilder()
        val errThread = Thread {
            runCatching {
                process.errorStream.bufferedReader().forEachLine { line ->
                    if (errors.length < 200_000) errors.appendLine(line)
                }
            }
        }.apply { isDaemon = true; start() }

        var frame = 0L
        var timeMs = 0L
        var speed = ""
        try {
            val reader = process.inputStream.bufferedReader()
            while (true) {
                val line = reader.readLine() ?: break
                val i = line.indexOf('=')
                if (i <= 0) continue
                val key = line.substring(0, i)
                val value = line.substring(i + 1).trim()
                when (key) {
                    "frame" -> value.toLongOrNull()?.let { frame = it }
                    "out_time_us", "out_time_ms" -> value.toLongOrNull()?.let { timeMs = it / 1000 }
                    "speed" -> speed = value
                    "progress" -> emit(Progress(frame = frame, timeMs = timeMs, speed = speed))
                }
            }
        } finally {
            running = null
        }
        val code = process.waitFor()
        errThread.join(2_000)
        emit(Progress(frame = frame, timeMs = timeMs, speed = speed, done = true, exitCode = code))
        if (code != 0) throw EngineFailure("convert", errors.toString())
    }.flowOn(Dispatchers.IO)
}
