package app.morpho.core

/** What ffprobe found in one file. */
data class MediaInfo(
    val formatName: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val streams: List<StreamInfo>,
) {
    val video: StreamInfo? get() = streams.firstOrNull { it.type == "video" && !it.isCoverArt }
    val audio: StreamInfo? get() = streams.firstOrNull { it.type == "audio" }
    val subtitles: List<StreamInfo> get() = streams.filter { it.type == "subtitle" }
    val hasVideo: Boolean get() = video != null
    val hasAudio: Boolean get() = audio != null
    val hasImage: Boolean get() = streams.any { it.type == "video" && it.isStillImage }

    val kind: Kind get() = when {
        hasVideo && (video?.frameRate ?: 0.0) > 0.0 -> Kind.VIDEO
        hasVideo -> Kind.VIDEO
        hasAudio -> Kind.AUDIO
        else -> Kind.VIDEO
    }

    val label: String get() = when {
        hasVideo && hasAudio -> "video"
        hasVideo -> "image"
        hasAudio -> "audio"
        else -> formatName
    }
}

data class StreamInfo(
    val index: Int,
    val type: String,
    val codec: String,
    val width: Int = 0,
    val height: Int = 0,
    val frameRate: Double = 0.0,
    val bitRate: Long = 0,
    val sampleRate: Int = 0,
    val channels: Int = 0,
    val language: String = "",
    val isCoverArt: Boolean = false,
    val isStillImage: Boolean = false,
) {
    val label: String
        get() = when (type) {
            "video" -> buildString {
                append(codec)
                if (width > 0) append(" ${width}x$height")
                if (frameRate > 0) append(" @ ${"%.2f".format(frameRate)} fps")
            }
            "audio" -> buildString {
                append(codec)
                if (channels > 0) append(" ${channels}ch")
                if (sampleRate > 0) append(" ${sampleRate / 1000} kHz")
            }
            else -> codec
        }
}

object Probe {

    fun probe(tools: Tools, path: String): MediaInfo {
        val result = tools.run(
            "ffprobe",
            listOf(
                "-v", "error",
                "-print_format", "json",
                "-show_format",
                "-show_streams",
                path,
            ),
        )
        if (!result.ok) throw EngineFailure("probe", result.text.takeLast(400))
        val json = Json.parse(result.text) as? Json.Obj
            ?: return MediaInfo("", 0, 0, emptyList())
        val format = json.obj("format") ?: Json.Obj(emptyMap())
        val streamsJson = json.arr("streams") ?: return MediaInfo("", 0, 0, emptyList())

        val streams = (0 until streamsJson.size).mapNotNull { i ->
            val s = streamsJson.obj(i) ?: return@mapNotNull null
            val disposition = s.obj("disposition")
            val type = s.str("codec_type").orEmpty()
            StreamInfo(
                index = s.int("index") ?: 0,
                type = type,
                codec = s.str("codec_name").orEmpty(),
                width = s.int("width") ?: 0,
                height = s.int("height") ?: 0,
                frameRate = parseRate(s.str("avg_frame_rate").orEmpty().ifEmpty { s.str("r_frame_rate").orEmpty() }),
                bitRate = s.str("bit_rate")?.toLongOrNull() ?: 0L,
                sampleRate = s.str("sample_rate")?.toIntOrNull() ?: 0,
                channels = s.int("channels") ?: 0,
                language = s.obj("tags")?.str("language").orEmpty(),
                isCoverArt = disposition?.int("attached_pic") == 1,
                isStillImage = type == "video" && s.str("codec_name") in setOf("png", "mjpeg", "bmp", "tiff", "webp", "gif"),
            )
        }
        return MediaInfo(
            formatName = format.str("format_name").orEmpty(),
            durationMs = ((format.str("duration")?.toDoubleOrNull() ?: 0.0) * 1000).toLong(),
            sizeBytes = format.str("size")?.toLongOrNull() ?: 0L,
            streams = streams,
        )
    }

    private fun parseRate(rate: String): Double {
        if (rate.isBlank() || rate == "0/0") return 0.0
        val parts = rate.split('/')
        return if (parts.size == 2) {
            val num = parts[0].toDoubleOrNull() ?: return 0.0
            val den = parts[1].toDoubleOrNull() ?: return 0.0
            if (den == 0.0) 0.0 else num / den
        } else {
            rate.toDoubleOrNull() ?: 0.0
        }
    }
}

/** A tool run that failed, carrying the tail of what it said. */
class EngineFailure(val stage: String, val log: String) : Exception("$stage failed")
