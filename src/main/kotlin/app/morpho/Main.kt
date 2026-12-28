package app.morpho

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.morpho.core.Catalog
import app.morpho.core.Engine
import app.morpho.core.EngineState
import app.morpho.core.Fonts
import app.morpho.core.Job
import app.morpho.core.JobStatus
import app.morpho.core.MediaInfo
import app.morpho.core.Problem
import app.morpho.core.ProblemKind
import app.morpho.core.Stage
import app.morpho.core.StreamInfo
import app.morpho.core.Tools
import app.morpho.core.TrackMode
import app.morpho.ui.FileDialogs
import app.morpho.ui.MorphoApp
import app.morpho.ui.MorphoController
import app.morpho.ui.UiState
import java.awt.Dimension
import java.awt.dnd.DnDConstants
import java.awt.dnd.DropTarget
import java.awt.dnd.DropTargetAdapter
import java.awt.dnd.DropTargetDropEvent
import java.awt.datatransfer.DataFlavor
import java.io.File
import javax.swing.JFileChooser
import javax.swing.UIManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * The window, the drop target, and the file pickers.
 *
 * `--shots <dir>` renders the screens offscreen to PNGs and exits: the app draws
 * its own pictures, so the states can be looked at without a display.
 */
fun main(args: Array<String>) {
    val shotsIndex = args.indexOf("--shots")
    if (shotsIndex >= 0) {
        val dir = args.getOrNull(shotsIndex + 1) ?: "shots"
        renderShots(File(dir))
        return
    }

    runCatching { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()) }

    // Files passed on the command line (open with, drag onto the exe) are queued
    // before the window shows.
    val initialFiles = args.map { File(it) }.filter { it.isFile }

    application {
        val scope = rememberCoroutineScope()
        val controller = remember { MorphoController(scope) }
        val dialogs = remember { SwingDialogs { null } }

        LaunchedEffect(Unit) {
            controller.prepareEngine()
            if (initialFiles.isNotEmpty()) controller.addFiles(initialFiles)
        }

        Window(
            onCloseRequest = ::exitApplication,
            title = "morpho",
            state = rememberWindowState(width = 1040.dp, height = 840.dp),
            icon = runCatching { loadIcon()?.let { androidx.compose.ui.graphics.painter.BitmapPainter(it.toComposeImageBitmap()) } }.getOrNull(),
        ) {
            window.minimumSize = Dimension(760, 620)

            // The whole window takes a drop: a converter should never make the
            // user find a small target first.
            androidx.compose.runtime.DisposableEffect(window) {
                val target = DropTarget()
                target.addDropTargetListener(object : DropTargetAdapter() {
                    override fun drop(event: DropTargetDropEvent) {
                        event.acceptDrop(DnDConstants.ACTION_COPY)
                        runCatching {
                            val transferable = event.transferable
                            if (transferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
                                @Suppress("UNCHECKED_CAST")
                                val files = transferable.getTransferData(DataFlavor.javaFileListFlavor) as List<File>
                                controller.addFiles(files)
                            }
                        }
                        event.dropComplete(true)
                    }
                })
                window.dropTarget = target
                onDispose { }
            }

            MorphoApp(
                ui = controller.ui,
                controller = controller,
                dialogs = SwingDialogs { window },
            )
        }
    }
}

private fun loadIcon(): java.awt.image.BufferedImage? {
    val stream = Thread.currentThread().contextClassLoader.getResourceAsStream("icon.png") ?: return null
    return stream.use { javax.imageio.ImageIO.read(it) }
}

/** The file pickers, on Swing so they behave like the platform's own. */
class SwingDialogs(private val parent: () -> java.awt.Component?) : FileDialogs {

    override fun pickMedia(onResult: (List<File>) -> Unit) {
        val chooser = JFileChooser().apply {
            isMultiSelectionEnabled = true
            fileSelectionMode = JFileChooser.FILES_ONLY
            dialogTitle = "morpho"
        }
        if (chooser.showOpenDialog(parent()) == JFileChooser.APPROVE_OPTION) {
            onResult(chooser.selectedFiles.orEmpty().toList())
        }
    }

    override fun pickSubtitle(onResult: (File?) -> Unit) {
        val chooser = JFileChooser().apply {
            fileSelectionMode = JFileChooser.FILES_ONLY
            dialogTitle = "morpho"
        }
        if (chooser.showOpenDialog(parent()) == JFileChooser.APPROVE_OPTION) {
            onResult(chooser.selectedFile)
        }
    }

    override fun pickFolder(onResult: (File?) -> Unit) {
        val chooser = JFileChooser().apply {
            fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
            dialogTitle = "morpho"
        }
        if (chooser.showOpenDialog(parent()) == JFileChooser.APPROVE_OPTION) {
            onResult(chooser.selectedFile)
        }
    }

    override fun pickFont(onResult: (File?) -> Unit) {
        val chooser = JFileChooser().apply {
            fileSelectionMode = JFileChooser.FILES_ONLY
            dialogTitle = "morpho"
        }
        if (chooser.showOpenDialog(parent()) == JFileChooser.APPROVE_OPTION) {
            onResult(chooser.selectedFile)
        }
    }
}

// ------------------------------------------------------------------ screenshots

@OptIn(ExperimentalComposeUiApi::class)
private fun renderShots(dir: File) {
    dir.mkdirs()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    val width = 1040
    val height = 840

    val shots: List<Triple<String, UiState, Boolean>> = listOf(
        Triple("01-empty-ar-light", emptyState(arabic = true), false),
        Triple("02-selected-ar-light", selectedState(arabic = true), false),
        Triple("03-running-ar-light", runningState(arabic = true), false),
        Triple("04-success-ar-light", successState(arabic = true), false),
        Triple("05-error-ar-dark", errorState(arabic = true), true),
        Triple("06-queue-en-light", queueState(arabic = false), false),
        Triple("07-selected-en-dark", selectedState(arabic = false), true),
        Triple("08-engine-ar-light", emptyState(arabic = true, downloading = true), false),
    )

    shots.forEach { (name, state, dark) ->
        val controller = MorphoController(scope, state)
        val scene = ImageComposeScene(width = width, height = height, density = Density(1f)) {
            MorphoApp(ui = controller.ui, controller = controller, dialogs = FileDialogs.None, dark = dark)
        }
        val image = scene.render()
        val file = File(dir, "$name.png")
        file.writeBytes(image.encodeToData()!!.bytes)
        scene.close()
        println("wrote ${file.absolutePath}")
    }
}

private fun engineFixture(): Engine = Engine(
    tools = Tools(File("ffmpeg.exe"), File("ffprobe.exe"), emptyMap()),
    version = "7.1",
    capabilities = Tools.Capabilities(libass = true, x264 = true, fontconfig = true),
)

private fun mediaFixture(): MediaInfo = MediaInfo(
    formatName = "mov,mp4,m4a,3gp,3g2,mj2",
    durationMs = 754_000,
    sizeBytes = 148_373_504,
    streams = listOf(
        StreamInfo(index = 0, type = "video", codec = "h264", width = 1920, height = 1080, frameRate = 29.97),
        StreamInfo(index = 1, type = "audio", codec = "aac", sampleRate = 48_000, channels = 2, language = "ara"),
        StreamInfo(index = 2, type = "subtitle", codec = "subrip", language = "ara"),
    ),
)

private fun videoFile(name: String = "الرحلة-إلى-أسوان.mp4") = File("C:/Users/Ziad/Videos/$name")

private fun baseState(arabic: Boolean, downloading: Boolean = false): UiState {
    val fonts = runCatching { Fonts.available() }.getOrDefault(emptyList())
    return UiState(
        engine = if (downloading) EngineState.Downloading(78_000_000, 182_000_000) else EngineState.Ready(engineFixture()),
        container = Catalog.container("mp4"),
        videoCodec = Catalog.videoCodec("h264"),
        audioCodec = Catalog.audioCodec("aac"),
        font = fonts.firstOrNull(),
        arabic = arabic,
        jobs = emptyList(),
    )
}

private fun emptyState(arabic: Boolean, downloading: Boolean = false) = baseState(arabic, downloading)

private fun selectedState(arabic: Boolean): UiState {
    val job = Job(id = 1, input = videoFile(), info = mediaFixture(), status = JobStatus.WAITING)
    return baseState(arabic).copy(
        jobs = listOf(job),
        burn = true,
        subtitleName = "الرحلة.srt",
        subtitleFile = File("C:/Users/Ziad/Videos/الرحلة.srt"),
        fontSize = 42,
        videoMode = TrackMode.CONVERT,
    )
}

private fun queueState(arabic: Boolean): UiState {
    val jobs = listOf(
        Job(id = 1, input = videoFile("interview-final.mp4"), info = mediaFixture(), status = JobStatus.WAITING),
        Job(id = 2, input = videoFile("podcast-ep12.m4a"), info = mediaFixture().copy(durationMs = 3_412_000, sizeBytes = 52_000_000), status = JobStatus.WAITING),
        Job(id = 3, input = videoFile("graduation.mov"), info = mediaFixture().copy(sizeBytes = 984_000_000), status = JobStatus.WAITING),
    )
    return baseState(arabic).copy(jobs = jobs, container = Catalog.container("mkv"))
        .let { it.copy(videoCodec = Catalog.videoCodec("h264"), audioCodec = Catalog.audioCodec("aac")) }
}

private fun runningState(arabic: Boolean): UiState {
    val jobs = listOf(
        Job(
            id = 1,
            input = videoFile(),
            info = mediaFixture(),
            status = JobStatus.CONVERTING,
            stage = Stage.CONVERT,
            progress = 0.42f,
            speed = "1.7x",
            etaMs = 268_000,
        ),
        Job(id = 2, input = videoFile("podcast-ep12.m4a"), info = mediaFixture().copy(durationMs = 3_412_000), status = JobStatus.WAITING),
        Job(id = 3, input = videoFile("graduation.mov"), info = mediaFixture(), status = JobStatus.WAITING),
    )
    return baseState(arabic).copy(jobs = jobs, running = true)
}

private fun successState(arabic: Boolean): UiState {
    val done = Job(
        id = 1,
        input = videoFile(),
        info = mediaFixture(),
        status = JobStatus.DONE,
        stage = Stage.WRITE,
        progress = 1f,
        output = File("C:/Users/Ziad/Videos/الرحلة-إلى-أسوان-morpho.mp4"),
        outputBytes = 96_468_992,
    )
    return baseState(arabic).copy(jobs = listOf(done))
}

private fun errorState(arabic: Boolean): UiState {
    val failed = Job(
        id = 1,
        input = videoFile("corrupt.mkv"),
        info = mediaFixture(),
        status = JobStatus.FAILED,
        problem = Problem(
            ProblemKind.UNSUPPORTED,
            "[libx264 @ 0000021f] height not divisible by 2 (1081x1921)\nError initializing output stream 0:0",
        ),
    )
    return baseState(arabic).copy(jobs = listOf(failed))
}
