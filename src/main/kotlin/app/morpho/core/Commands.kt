package app.morpho.core

import java.io.File

/**
 * Turns a user's choices into an FFmpeg argument list.
 *
 * Two rules carried over from the Android build, both from measurement rather
 * than taste:
 *  - frame timing is passed through (`-fps_mode passthrough`) unless the user
 *    picks a rate; forcing a rate duplicates or drops frames
 *  - trims re-encode with output-side seek, so the cut lands on the frame the
 *    user sees rather than on the nearest keyframe
 */
enum class TrackMode { CONVERT, COPY, DROP }

data class SubtitleBurn(
    val source: File,
    val style: SubtitleStyle,
)

data class ConversionRequest(
    val input: File,
    val info: MediaInfo,
    val container: Container,
    val videoMode: TrackMode,
    val videoCodec: VideoCodec?,
    val audioMode: TrackMode,
    val audioCodec: AudioCodec?,
    val trimStartMs: Long? = null,
    val trimEndMs: Long? = null,
    val frameRate: Double? = null,
    val burn: SubtitleBurn? = null,
    val output: File,
    val workDir: File,
)

object Commands {

    fun build(request: ConversionRequest, preparedAss: File?, fontsDir: File): List<String> {
        val args = mutableListOf("-y", "-hide_banner", "-nostdin", "-progress", "pipe:1", "-nostats")
        val copyVideo = request.videoMode == TrackMode.COPY
        val copyAudio = request.audioMode == TrackMode.COPY

        // Stream copy cannot cut anywhere but a keyframe, so it seeks on the input.
        val inputSeek = copyVideo && request.trimStartMs != null
        if (inputSeek) args += listOf("-ss", seconds(request.trimStartMs!!))

        args += listOf("-i", request.input.absolutePath)

        if (!inputSeek && request.trimStartMs != null) args += listOf("-ss", seconds(request.trimStartMs))
        if (request.trimEndMs != null) args += listOf("-to", seconds(request.trimEndMs))

        args += listOf("-map", "0:v:0?", "-map", "0:a:0?", "-map_metadata", "0")

        when (request.videoMode) {
            TrackMode.DROP -> args += "-vn"
            TrackMode.COPY -> args += listOf("-c:v", "copy")
            TrackMode.CONVERT -> {
                val codec = request.videoCodec ?: error("no video codec selected")
                args += listOf("-c:v", codec.encoder)
                args += codec.qualityArgs
                if (preparedAss != null) {
                    args += listOf("-vf", Subtitles.filter(preparedAss, fontsDir))
                }
                // passthrough keeps the source timestamps; a chosen rate is CFR by definition
                if (request.frameRate != null) {
                    args += listOf("-r", trimNumber(request.frameRate), "-fps_mode", "cfr")
                } else {
                    args += listOf("-fps_mode", "passthrough")
                }
            }
        }

        when (request.audioMode) {
            TrackMode.DROP -> args += "-an"
            TrackMode.COPY -> args += listOf("-c:a", "copy")
            TrackMode.CONVERT -> {
                val codec = request.audioCodec ?: error("no audio codec selected")
                args += listOf("-c:a", codec.encoder)
                args += codec.qualityArgs
            }
        }

        if (request.container.kind == Kind.IMAGE) args += listOf("-frames:v", "1")
        if (request.container.id in setOf("mp4", "mov", "m4a")) args += listOf("-movflags", "+faststart")
        if (request.container.id == "gif") args += listOf("-loop", "0")

        request.container.muxer?.let { args += listOf("-f", it) }
        args += request.output.absolutePath
        return args
    }

    /** The same command as one readable line, for the UI and for bug reports. */
    fun preview(request: ConversionRequest, preparedAss: File?, fontsDir: File): String =
        build(request, preparedAss, fontsDir).joinToString(" ") { if (it.contains(' ')) "\"$it\"" else it }

    private fun seconds(ms: Long): String = trimNumber(ms / 1000.0)

    private fun trimNumber(value: Double): String =
        if (value == value.toLong().toDouble()) value.toLong().toString() else "%.3f".format(value)
}
