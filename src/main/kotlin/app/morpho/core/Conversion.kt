package app.morpho.core

import java.io.File

/** One file on its way through the app. */
enum class JobStatus { WAITING, ANALYZING, CONVERTING, DONE, FAILED, CANCELLED }

enum class Stage { READ, SUBTITLES, CONVERT, WRITE }

enum class ProblemKind { MISSING, UNREADABLE, PERMISSION, DISK_FULL, UNSUPPORTED, ENCODER, CANCELLED, UNKNOWN }

data class Problem(val kind: ProblemKind, val raw: String)

data class Job(
    val id: Long,
    val input: File,
    val info: MediaInfo? = null,
    val status: JobStatus = JobStatus.WAITING,
    val stage: Stage = Stage.READ,
    val progress: Float? = null,
    val speed: String = "",
    val etaMs: Long? = null,
    val output: File? = null,
    val outputBytes: Long = 0,
    val problem: Problem? = null,
    val rawLog: String = "",
) {
    val name: String get() = input.name
    val isTerminal: Boolean get() = status == JobStatus.DONE || status == JobStatus.FAILED || status == JobStatus.CANCELLED
    val isRunning: Boolean get() = status == JobStatus.ANALYZING || status == JobStatus.CONVERTING
}

/** The recipe. One per batch: every file in the queue gets the same treatment. */
data class ConvertOptions(
    val container: Container,
    val videoMode: TrackMode,
    val videoCodec: VideoCodec?,
    val audioMode: TrackMode,
    val audioCodec: AudioCodec?,
    val trimStartMs: Long? = null,
    val trimEndMs: Long? = null,
    val frameRate: Double? = null,
    val burn: Boolean = false,
    val subtitleFile: File? = null,
    val font: FontFile? = null,
    val fontSize: Int = 0,
    val position: SubtitlePosition = SubtitlePosition.BOTTOM,
    val direction: SubtitleDirection = SubtitleDirection.AUTO,
    val outputDir: File? = null,
) {
    /** Burning needs a re-encode: a copied video cannot carry new pixels. */
    val effectiveVideoMode: TrackMode
        get() = if (burn && videoMode == TrackMode.COPY) TrackMode.CONVERT else videoMode
}

object Problems {

    /** Turns FFmpeg's last words into a reason a person can act on. */
    fun classify(exitCode: Int?, log: String): Problem {
        val text = log.lowercase()
        val kind = when {
            "no such file or directory" in text || "the system cannot find the file" in text -> ProblemKind.MISSING
            "permission denied" in text || "access is denied" in text -> ProblemKind.PERMISSION
            "no space left" in text || "not enough space" in text || "disk full" in text -> ProblemKind.DISK_FULL
            "invalid data found" in text || "moov atom not found" in text ||
                "could not find codec parameters" in text || "error opening input" in text -> ProblemKind.UNREADABLE
            "unknown encoder" in text || "encoder not found" in text || "unknown decoder" in text -> ProblemKind.ENCODER
            "could not write header" in text || "not supported in container" in text ||
                "invalid argument" in text || "codec not currently supported" in text -> ProblemKind.UNSUPPORTED
            else -> ProblemKind.UNKNOWN
        }
        return Problem(kind, log.takeLast(4_000))
    }
}

/**
 * Runs one file through: probe, prepare subtitles, convert, report.
 *
 * Progress is FFmpeg's own `out_time_us` against the length of the piece being
 * produced (the trim window when there is one). When FFmpeg has not reported a
 * speed yet there is no honest remaining time, so [Job.etaMs] stays null and the
 * UI shows an indeterminate indicator instead of a number it invented.
 */
class Conversion(private val engine: Engine) {

    private val tools: Tools get() = engine.tools

    fun analyze(job: Job): Job {
        return try {
            val info = Probe.probe(tools, job.input.absolutePath)
            job.copy(info = info, status = JobStatus.WAITING, progress = null, problem = null)
        } catch (e: Exception) {
            job.copy(status = JobStatus.FAILED, problem = Problems.classify(null, e.message.orEmpty()))
        }
    }

    suspend fun convert(
        job: Job,
        options: ConvertOptions,
        isCancelled: () -> Boolean = { false },
        onUpdate: suspend (Job) -> Unit,
    ): Job {
        var current = job.copy(status = JobStatus.ANALYZING, stage = Stage.READ, progress = null, problem = null, rawLog = "")
        onUpdate(current)

        val info = current.info ?: run {
            val probed = analyze(current)
            if (probed.info == null) {
                val failed = probed.copy(status = JobStatus.FAILED, stage = Stage.READ)
                onUpdate(failed)
                return failed
            }
            probed.info
        }
        current = current.copy(info = info)

        val work = File(AppPaths.workDir, "job-${current.id}").apply { mkdirs() }
        work.listFiles()?.forEach { it.delete() }
        val outputDir = options.outputDir ?: current.input.parentFile ?: AppPaths.dataDir
        val output = suggestedOutput(current.input, options.container.extension, outputDir)

        try {
            var prepared: File? = null
            if (options.burn && options.subtitleFile != null) {
                current = current.copy(stage = Stage.SUBTITLES, progress = null)
                onUpdate(current)
                val style = SubtitleStyle(
                    fontFamily = options.font?.family ?: "Noto Naskh Arabic",
                    fontSizePx = options.fontSize,
                    position = options.position,
                    direction = options.direction,
                )
                prepared = Subtitles.prepare(
                    tools,
                    options.subtitleFile,
                    work,
                    style,
                    info.video?.width ?: 0,
                    info.video?.height ?: 0,
                )
            }

            val request = ConversionRequest(
                input = current.input,
                info = info,
                container = options.container,
                videoMode = options.effectiveVideoMode,
                videoCodec = options.videoCodec,
                audioMode = options.audioMode,
                audioCodec = options.audioCodec,
                trimStartMs = options.trimStartMs,
                trimEndMs = options.trimEndMs,
                frameRate = options.frameRate,
                burn = if (prepared != null) SubtitleBurn(options.subtitleFile!!, SubtitleStyle("", 0)) else null,
                output = output,
                workDir = work,
            )
            val args = Commands.build(request, prepared, Fonts.fontDir())
            Log.i("convert", "job ${current.id}: ${args.joinToString(" ")}")

            val totalMs = maxOf(
                1L,
                when {
                    options.trimStartMs != null && options.trimEndMs != null -> options.trimEndMs - options.trimStartMs
                    options.trimEndMs != null -> options.trimEndMs
                    else -> info.durationMs
                },
            )

            current = current.copy(status = JobStatus.CONVERTING, stage = Stage.CONVERT, progress = 0f)
            onUpdate(current)

            var lastEmit = 0L
            tools.runWithProgress("ffmpeg", args).collect { p ->
                if (p.done) return@collect
                val fraction = (p.timeMs.toFloat() / totalMs).coerceIn(0f, 1f)
                val speedValue = p.speed.removeSuffix("x").toDoubleOrNull()
                val eta = if (speedValue != null && speedValue > 0.01) {
                    ((totalMs - p.timeMs) / speedValue).toLong().coerceAtLeast(0)
                } else null
                val now = System.currentTimeMillis()
                if (now - lastEmit > 120 || fraction >= 1f) {
                    lastEmit = now
                    current = current.copy(progress = fraction, speed = p.speed, etaMs = eta)
                    onUpdate(current)
                }
            }

            if (!output.isFile) throw EngineFailure("convert", "ffmpeg finished but wrote no file")
            val done = current.copy(
                status = JobStatus.DONE,
                stage = Stage.WRITE,
                progress = 1f,
                output = output,
                outputBytes = output.length(),
                etaMs = null,
            )
            onUpdate(done)
            return done
        } catch (e: Exception) {
            val cancelled = isCancelled() || e is kotlinx.coroutines.CancellationException
            val failed = if (cancelled) {
                current.copy(status = JobStatus.CANCELLED, problem = Problem(ProblemKind.CANCELLED, ""), etaMs = null)
            } else {
                val raw = (e as? EngineFailure)?.log ?: e.message.orEmpty()
                current.copy(status = JobStatus.FAILED, problem = Problems.classify(null, raw), etaMs = null)
            }
            runCatching { if (output.isFile && failed.status == JobStatus.CANCELLED) output.delete() }
            onUpdate(failed)
            return failed
        } finally {
            runCatching { work.deleteRecursively() }
        }
    }

    /** `<name>-morpho.<ext>` next to the source, or in the chosen output folder. */
    fun suggestedOutput(input: File, extension: String, dir: File): File {
        dir.mkdirs()
        val base = input.nameWithoutExtension.ifBlank { "morpho" }
        var candidate = File(dir, "$base-morpho.$extension")
        var n = 2
        while (candidate.exists()) {
            candidate = File(dir, "$base-morpho ($n).$extension")
            n++
        }
        return candidate
    }
}
