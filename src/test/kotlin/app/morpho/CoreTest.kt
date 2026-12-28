package app.morpho

import app.morpho.core.Catalog
import app.morpho.core.Commands
import app.morpho.core.Container
import app.morpho.core.ConversionRequest
import app.morpho.core.Kind
import app.morpho.core.MediaInfo
import app.morpho.core.ProblemKind
import app.morpho.core.Problems
import app.morpho.core.Releases
import app.morpho.core.StreamInfo
import app.morpho.core.SubtitleDirection
import app.morpho.core.SubtitlePosition
import app.morpho.core.SubtitleStyle
import app.morpho.core.Subtitles
import app.morpho.core.TrackMode
import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The parts that can be checked without FFmpeg and without a window: the command
 * the app would run, the ASS it would write, and the words it would put on a
 * failure. These are the pieces a UI test cannot see and a screenshot cannot lie
 * about.
 */
class CoreTest {

    private fun info(durationMs: Long = 60_000) = MediaInfo(
        formatName = "mov,mp4",
        durationMs = durationMs,
        sizeBytes = 1_000_000,
        streams = listOf(
            StreamInfo(0, "video", "h264", width = 1920, height = 1080, frameRate = 30.0),
            StreamInfo(1, "audio", "aac", sampleRate = 48_000, channels = 2),
        ),
    )

    private fun request(
        container: Container = Catalog.container("mp4"),
        videoMode: TrackMode = TrackMode.CONVERT,
        audioMode: TrackMode = TrackMode.CONVERT,
        trimStartMs: Long? = null,
        trimEndMs: Long? = null,
        frameRate: Double? = null,
    ) = ConversionRequest(
        input = File("/videos/in.mp4"),
        info = info(),
        container = container,
        videoMode = videoMode,
        videoCodec = Catalog.videoCodec("h264"),
        audioMode = audioMode,
        audioCodec = Catalog.audioCodec("aac"),
        trimStartMs = trimStartMs,
        trimEndMs = trimEndMs,
        frameRate = frameRate,
        output = File("/videos/out.mp4"),
        workDir = File("/tmp"),
    )

    @Test
    fun `frame timing is passed through unless a rate is chosen`() {
        val args = Commands.build(request(), null, File("/fonts"))
        assertTrue(args.contains("-fps_mode"))
        assertEquals("passthrough", args[args.indexOf("-fps_mode") + 1])
        assertTrue(!args.contains("-r"))

        val forced = Commands.build(request(frameRate = 24.0), null, File("/fonts"))
        assertEquals("24", forced[forced.indexOf("-r") + 1])
        assertEquals("cfr", forced[forced.indexOf("-fps_mode") + 1])
    }

    @Test
    fun `stream copy trims on the input, a re-encode trims on the output`() {
        val copy = Commands.build(request(videoMode = TrackMode.COPY, trimStartMs = 5_000), null, File("/fonts"))
        val copyInput = copy.indexOf("-i")
        val copySeek = copy.indexOf("-ss")
        assertTrue(copySeek in 0 until copyInput, "copy seeks before -i: $copy")

        val reencode = Commands.build(request(videoMode = TrackMode.CONVERT, trimStartMs = 5_000), null, File("/fonts"))
        assertTrue(reencode.indexOf("-ss") > reencode.indexOf("-i"), "a re-encode seeks after -i: $reencode")
    }

    @Test
    fun `mp4 gets faststart and an image container writes one frame`() {
        val mp4 = Commands.build(request(), null, File("/fonts"))
        assertTrue(mp4.contains("+faststart"))
        val png = Commands.build(request(container = Catalog.container("png")), null, File("/fonts"))
        assertEquals("1", png[png.indexOf("-frames:v") + 1])
    }

    @Test
    fun `burning a subtitle adds the ass filter with the font directory`() {
        val args = Commands.build(request(), File("/work/subtitle.ass"), File("/fonts dir"))
        val filter = args[args.indexOf("-vf") + 1]
        assertTrue(filter.startsWith("ass="), filter)
        assertTrue(filter.contains("shaping=complex"), filter)
        assertTrue(filter.contains("fontsdir="), filter)
    }

    @Test
    fun `the default ASS style follows position and direction`() {
        val rtl = Subtitles.restyle(
            "[Script Info]\nPlayResX: 1\nPlayResY: 1\n\n[V4+ Styles]\nStyle: Default,Arial,20\n\n[Events]",
            SubtitleStyle("Amiri", 40, SubtitlePosition.BOTTOM, SubtitleDirection.RTL),
            1920,
            1080,
        )
        assertTrue(rtl.contains("Style: Default,Amiri,40,"), rtl)
        // alignment 3 is bottom-right; 2 would be bottom-left
        assertTrue(rtl.lines().first { it.startsWith("Style: Default") }.contains(",3,60,60,48,1"), rtl)
        assertTrue(rtl.contains("PlayResX: 1920"))
        assertTrue(rtl.contains("WrapStyle: 2"))
    }

    @Test
    fun `ffmpeg failures become a reason a person can act on`() {
        assertEquals(ProblemKind.DISK_FULL, Problems.classify(1, "av_interleaved_write_frame(): No space left on device").kind)
        assertEquals(ProblemKind.UNREADABLE, Problems.classify(1, "moov atom not found").kind)
        assertEquals(ProblemKind.MISSING, Problems.classify(1, "/videos/in.mp4: No such file or directory").kind)
        assertEquals(ProblemKind.PERMISSION, Problems.classify(1, "Error opening output: Permission denied").kind)
        assertEquals(ProblemKind.UNKNOWN, Problems.classify(1, "something else entirely").kind)
    }

    @Test
    fun `versions compare numerically, not as text`() {
        assertTrue(Releases.isNewer("0.1.1", "0.1.0"))
        assertTrue(Releases.isNewer("0.10.0", "0.9.0"))
        assertTrue(!Releases.isNewer("0.1.0", "0.1.0"))
        assertTrue(!Releases.isNewer("0.0.9", "0.1.0"))
        assertTrue(Releases.isNewer("v0.2.0", "0.1.9"))
    }

    @Test
    fun `the catalog only offers codecs the container can carry`() {
        val mp4 = Catalog.container("mp4")
        assertTrue(Catalog.videoFor(mp4).any { it.id == "h264" })
        assertTrue(Catalog.videoFor(mp4).none { it.id == "prores" }, "mp4 cannot carry ProRes")
        assertTrue(Catalog.outputs(Kind.AUDIO).none { it.kind == Kind.VIDEO })
        val (both, inputOnly, outputOnly) = Catalog.summary()
        assertTrue(both > 0 && inputOnly > 0 && outputOnly > 0)
    }
}
