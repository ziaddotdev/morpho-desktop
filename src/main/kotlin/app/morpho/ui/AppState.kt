package app.morpho.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.morpho.core.Catalog
import app.morpho.core.Container
import app.morpho.core.ConvertOptions
import app.morpho.core.Conversion
import app.morpho.core.Engine
import app.morpho.core.EngineManager
import app.morpho.core.EngineState
import app.morpho.core.FontFile
import app.morpho.core.Fonts
import app.morpho.core.Job
import app.morpho.core.JobStatus
import app.morpho.core.Kind
import app.morpho.core.Prefs
import app.morpho.core.ReleaseInfo
import app.morpho.core.Releases
import app.morpho.core.Stage
import app.morpho.core.SubtitleDirection
import app.morpho.core.SubtitlePosition
import app.morpho.core.TrackMode
import app.morpho.core.Updater
import app.morpho.core.VideoCodec
import app.morpho.core.AudioCodec
import java.awt.Desktop
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The six states the screen can be in. One is always true. */
enum class Screen { EMPTY, SELECTED, QUEUE, RUNNING, SUCCESS, ERROR }

enum class Tone { NEUTRAL, ERROR }

data class Banner(val text: String, val tone: Tone = Tone.NEUTRAL)

data class UpdateState(
    val checking: Boolean = false,
    val latest: ReleaseInfo? = null,
    val stage: String? = null,
    val message: String? = null,
    val failed: Boolean = false,
)

data class UiState(
    val engine: EngineState = EngineState.Checking,
    val jobs: List<Job> = emptyList(),
    val container: Container? = null,
    val videoMode: TrackMode = TrackMode.CONVERT,
    val videoCodec: VideoCodec? = null,
    val audioMode: TrackMode = TrackMode.CONVERT,
    val audioCodec: AudioCodec? = null,
    val trimStart: String = "",
    val trimEnd: String = "",
    val frameRate: String = "",
    val burn: Boolean = false,
    val subtitleFile: File? = null,
    val subtitleName: String = "",
    val font: FontFile? = null,
    val fontSize: Int = 0,
    val position: SubtitlePosition = SubtitlePosition.BOTTOM,
    val direction: SubtitleDirection = SubtitleDirection.AUTO,
    val outputDir: File? = null,
    val banner: Banner? = null,
    val running: Boolean = false,
    val analyzing: Boolean = false,
    val copied: Boolean = false,
    val arabic: Boolean = isArabicNow(),
    val update: UpdateState = UpdateState(),
) {
    val lang: Lang get() = if (arabic) Lang.AR else Lang.EN

    /** The kind of the batch: what the output list offers. */
    val kind: Kind
        get() {
            val kinds = jobs.mapNotNull { it.info?.kind }.distinct()
            return when {
                kinds.isEmpty() -> Kind.VIDEO
                kinds.size == 1 -> kinds.first()
                else -> Kind.VIDEO
            }
        }

    val containers: List<Container> get() = Catalog.outputs(kind)
    val videoCodecs: List<VideoCodec> get() = container?.let { Catalog.videoFor(it) }.orEmpty()
    val audioCodecs: List<AudioCodec> get() = container?.let { Catalog.audioFor(it) }.orEmpty()

    val screen: Screen
        get() {
            if (jobs.isEmpty()) return Screen.EMPTY
            if (running || jobs.any { it.isRunning }) return Screen.RUNNING
            val allTerminal = jobs.all { it.isTerminal }
            if (allTerminal && jobs.any { it.status == JobStatus.FAILED }) return Screen.ERROR
            if (allTerminal && jobs.any { it.status == JobStatus.DONE }) return Screen.SUCCESS
            return if (jobs.size == 1) Screen.SELECTED else Screen.QUEUE
        }

    val doneJobs: List<Job> get() = jobs.filter { it.status == JobStatus.DONE }
    val failedJobs: List<Job> get() = jobs.filter { it.status == JobStatus.FAILED }
    val single: Job? get() = jobs.singleOrNull()
    val canConvert: Boolean
        get() = jobs.any { it.status == JobStatus.WAITING || it.status == JobStatus.FAILED || it.status == JobStatus.CANCELLED } &&
            !running && engine is EngineState.Ready && container != null

    val engineReady: Boolean get() = engine is EngineState.Ready
}

/**
 * Everything the window can do, and the state it does it on.
 *
 * One rule shapes the whole file: the screen is never a mode the user picks, it
 * is read off the jobs. A file that is converting is the converting screen; a
 * batch that finished is the success screen; a batch where something failed is
 * the error screen. Nothing can be "on" the wrong screen.
 */
class MorphoController(
    private val scope: CoroutineScope,
    initial: UiState = UiState(),
) {
    var ui by mutableStateOf(initial)
        private set

    private var engine: Engine? = null
    private var conversion: Conversion? = null
    private var nextId = 0L

    @Volatile
    private var cancelRequested = false

    init {
        val font = Prefs.defaultFont()?.let { family -> runCatching { Fonts.byFamily(family) }.getOrNull() }
            ?: runCatching { Fonts.byFamily("Noto Naskh Arabic") }.getOrNull()
            ?: runCatching { Fonts.available().firstOrNull() }.getOrNull()
        val container = Prefs.defaultContainer()?.let { id -> Catalog.containers.firstOrNull { it.id == id } }
        ui = ui.copy(
            font = ui.font ?: font,
            container = ui.container ?: container,
            outputDir = ui.outputDir ?: Prefs.outputDir(),
        )
    }

    // ---------------------------------------------------------------- engine

    fun prepareEngine() {
        scope.launch {
            ui = ui.copy(engine = EngineState.Checking)
            val state = withContext(Dispatchers.IO) {
                var last: EngineState = EngineState.Checking
                runCatching {
                    EngineManager.ensure { st -> last = st }
                }
                last
            }
            ui = ui.copy(engine = state)
            if (state is EngineState.Ready) {
                engine = state.engine
                conversion = Conversion(state.engine)
                analyzePending()
            }
        }
    }

    private fun analyzePending() {
        val conv = conversion ?: return
        val pending = ui.jobs.filter { it.info == null && it.status == JobStatus.WAITING }
        if (pending.isEmpty()) return
        ui = ui.copy(analyzing = true)
        scope.launch(Dispatchers.IO) {
            pending.forEach { job ->
                val analyzed = conv.analyze(job)
                withContext(Dispatchers.Main) {
                    updateJob(analyzed)
                    if (ui.container == null) applyDefaultContainer()
                }
            }
            withContext(Dispatchers.Main) { ui = ui.copy(analyzing = false) }
        }
    }

    // ---------------------------------------------------------------- files

    fun addFiles(files: List<File>) {
        val accepted = files.filter { it.isFile && it.canRead() }
        if (accepted.isEmpty()) return
        val existing = ui.jobs.map { it.input.absolutePath }.toSet()
        val fresh = accepted.filterNot { it.absolutePath in existing }
            .map { Job(id = ++nextId, input = it) }
        if (fresh.isEmpty()) return
        ui = ui.copy(jobs = ui.jobs + fresh, banner = null, copied = false)
        if (conversion == null && ui.engine !is EngineState.Checking) prepareEngine() else analyzePending()
        if (ui.container == null) applyDefaultContainer()
    }

    fun remove(id: Long) {
        if (ui.running) return
        ui = ui.copy(jobs = ui.jobs.filterNot { it.id == id })
        if (ui.jobs.isEmpty()) resetRecipe()
    }

    fun clearAll() {
        if (ui.running) return
        ui = ui.copy(jobs = emptyList())
        resetRecipe()
    }

    private fun resetRecipe() {
        ui = ui.copy(
            burn = false,
            subtitleFile = null,
            subtitleName = "",
            trimStart = "",
            trimEnd = "",
            frameRate = "",
            banner = null,
            copied = false,
        )
    }

    private fun applyDefaultContainer() {
        val options = ui.containers
        val preferred = Prefs.defaultContainer()?.let { id -> options.firstOrNull { it.id == id } }
        val chosen = ui.container?.takeIf { c -> options.any { it.id == c.id } } ?: preferred ?: options.firstOrNull()
        if (chosen != null) setContainer(chosen)
    }

    // ---------------------------------------------------------------- recipe

    fun setContainer(container: Container) {
        val videos = Catalog.videoFor(container)
        val audios = Catalog.audioFor(container)
        ui = ui.copy(
            container = container,
            videoCodec = videos.firstOrNull(),
            videoMode = if (container.kind == Kind.AUDIO) TrackMode.DROP else ui.videoMode,
            audioCodec = audios.firstOrNull(),
            audioMode = if (container.kind == Kind.IMAGE) TrackMode.DROP else ui.audioMode,
        )
    }

    fun setVideoCodec(codec: VideoCodec) = run { ui = ui.copy(videoCodec = codec, videoMode = TrackMode.CONVERT) }
    fun setAudioCodec(codec: AudioCodec) = run { ui = ui.copy(audioCodec = codec, audioMode = TrackMode.CONVERT) }
    fun setVideoMode(mode: TrackMode) = run { ui = ui.copy(videoMode = mode) }
    fun setAudioMode(mode: TrackMode) = run { ui = ui.copy(audioMode = mode) }
    fun setTrimStart(value: String) = run { ui = ui.copy(trimStart = value) }
    fun setTrimEnd(value: String) = run { ui = ui.copy(trimEnd = value) }
    fun setFrameRate(value: String) = run { ui = ui.copy(frameRate = value) }
    fun setBurn(on: Boolean) = run { ui = ui.copy(burn = on, banner = null) }
    fun setPosition(position: SubtitlePosition) = run { ui = ui.copy(position = position) }
    fun setDirection(direction: SubtitleDirection) = run { ui = ui.copy(direction = direction) }
    fun setFontSize(size: Int) = run { ui = ui.copy(fontSize = size) }

    fun setFont(font: FontFile) {
        ui = ui.copy(font = font)
        Prefs.setDefaultFont(font.family)
    }

    fun setSubtitleFile(file: File?) {
        ui = if (file == null) {
            ui.copy(subtitleFile = null, subtitleName = "", burn = false)
        } else {
            ui.copy(subtitleFile = file, subtitleName = file.name, burn = true, banner = null)
        }
    }

    fun setOutputDir(dir: File?) {
        ui = ui.copy(outputDir = dir)
        Prefs.setOutputDir(dir)
    }

    fun importFont(file: File) {
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { Fonts.import(file) } }
            result.onSuccess { font -> ui = ui.copy(font = font, banner = Banner(font.display)) }
                .onFailure { ui = ui.copy(banner = Banner(it.message.orEmpty(), Tone.ERROR)) }
        }
    }

    fun downloadFont(entry: app.morpho.core.CatalogueFont) {
        scope.launch {
            ui = ui.copy(banner = Banner(entry.family))
            val result = withContext(Dispatchers.IO) { runCatching { Fonts.download(entry) } }
            result.onSuccess { font -> ui = ui.copy(font = font, banner = Banner(font.display)) }
                .onFailure {
                    val lang = ui.lang
                    ui = ui.copy(banner = Banner(Strings.t(lang, "fonts.failed"), Tone.ERROR))
                }
        }
    }

    // ---------------------------------------------------------------- convert

    fun start() {
        val conv = conversion
        val lang = ui.lang
        if (conv == null) {
            ui = ui.copy(banner = Banner(Strings.t(lang, "engine.problem.missing"), Tone.ERROR))
            return
        }
        if (ui.burn && ui.subtitleFile == null) {
            ui = ui.copy(banner = Banner(Strings.t(lang, "subs.needFile"), Tone.ERROR))
            return
        }
        val container = ui.container ?: return
        val options = ConvertOptions(
            container = container,
            videoMode = ui.videoMode,
            videoCodec = ui.videoCodec,
            audioMode = ui.audioMode,
            audioCodec = ui.audioCodec,
            trimStartMs = ui.trimStart.toMillisOrNull(),
            trimEndMs = ui.trimEnd.toMillisOrNull(),
            frameRate = ui.frameRate.trim().toDoubleOrNull(),
            burn = ui.burn,
            subtitleFile = ui.subtitleFile,
            font = ui.font,
            fontSize = ui.fontSize,
            position = ui.position,
            direction = ui.direction,
            outputDir = ui.outputDir,
        )
        cancelRequested = false
        ui = ui.copy(running = true, banner = null, copied = false)
        scope.launch(Dispatchers.IO) {
            val queue = ui.jobs.filter {
                it.status == JobStatus.WAITING || it.status == JobStatus.FAILED || it.status == JobStatus.CANCELLED
            }
            for (job in queue) {
                if (cancelRequested) break
                val fresh = withContext(Dispatchers.Main) { ui.jobs.firstOrNull { it.id == job.id } } ?: continue
                withContext(Dispatchers.Main) {
                    updateJob(fresh.copy(status = JobStatus.ANALYZING, stage = Stage.READ, progress = null, problem = null, output = null))
                }
                conv.convert(fresh, options, isCancelled = { cancelRequested }) { updated ->
                    withContext(Dispatchers.Main) { updateJob(updated) }
                }
            }
            withContext(Dispatchers.Main) { ui = ui.copy(running = false) }
        }
    }

    fun cancel() {
        cancelRequested = true
        engine?.tools?.cancelCurrent()
        ui = ui.copy(running = false)
        ui = ui.copy(jobs = ui.jobs.map { job ->
            if (job.isRunning) job.copy(status = JobStatus.CANCELLED, progress = null, etaMs = null) else job
        })
    }

    fun retry() {
        ui = ui.copy(jobs = ui.jobs.map { job ->
            if (job.status == JobStatus.FAILED || job.status == JobStatus.CANCELLED) {
                job.copy(status = JobStatus.WAITING, problem = null, progress = null, rawLog = "")
            } else job
        })
        start()
    }

    fun convertAgain() {
        ui = ui.copy(jobs = ui.jobs.filterNot { it.isTerminal })
        if (ui.jobs.isEmpty()) {
            ui = ui.copy(jobs = emptyList())
            resetRecipe()
        }
    }

    private fun updateJob(job: Job) {
        ui = ui.copy(jobs = ui.jobs.map { if (it.id == job.id) job else it })
        if (ui.container == null) applyDefaultContainer()
    }

    // ---------------------------------------------------------------- results

    fun openOutput(file: File?) {
        val target = file ?: return
        runCatching {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                Desktop.getDesktop().open(target)
            }
        }.onFailure { ui = ui.copy(banner = Banner(it.message.orEmpty(), Tone.ERROR)) }
    }

    fun revealOutput(file: File?) {
        val target = file ?: return
        runCatching {
            if (app.morpho.core.AppPaths.isWindows) {
                ProcessBuilder("explorer.exe", "/select,", target.absolutePath).start()
            } else {
                val dir = target.parentFile ?: target
                if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(dir)
            }
        }
    }

    fun copyPath(file: File?) {
        val target = file ?: return
        runCatching {
            val selection = java.awt.datatransfer.StringSelection(target.absolutePath)
            java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(selection, selection)
            ui = ui.copy(copied = true)
        }
    }

    // ---------------------------------------------------------------- settings

    fun setLanguage(value: String) {
        Prefs.setLanguage(value)
        ui = ui.copy(arabic = isArabicNow())
    }

    fun setDefaultContainer(id: String?) {
        Prefs.setDefaultContainer(id)
    }

    fun setDefaultFont(family: String?) {
        Prefs.setDefaultFont(family)
    }

    // ---------------------------------------------------------------- updates

    fun checkForUpdate() {
        if (ui.update.checking) return
        ui = ui.copy(update = ui.update.copy(checking = true, message = null, failed = false))
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { Releases.latest() } }
            val lang = ui.lang
            result.onSuccess { release ->
                val newer = release != null && Releases.isNewer(release.version)
                ui = ui.copy(
                    update = ui.update.copy(
                        checking = false,
                        latest = if (newer) release else null,
                        message = if (newer) null else Strings.t(lang, "update.upToDate"),
                    )
                )
            }.onFailure {
                ui = ui.copy(update = ui.update.copy(checking = false, failed = true, message = Strings.t(lang, "update.failed")))
            }
        }
    }

    fun installUpdate() {
        val release = ui.update.latest ?: return
        ui = ui.copy(update = ui.update.copy(stage = "download", message = null))
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    Updater.stageAndSwap(release) { stage ->
                        ui = ui.copy(update = ui.update.copy(stage = stage))
                    }
                }
            }
            val lang = ui.lang
            result.onSuccess {
                ui = ui.copy(update = ui.update.copy(stage = null, message = Strings.t(lang, "update.restart")))
                kotlin.system.exitProcess(0)
            }.onFailure {
                ui = ui.copy(
                    update = ui.update.copy(
                        stage = null,
                        failed = true,
                        message = Strings.t(lang, "update.failed"),
                    )
                )
            }
        }
    }

    fun clearBanner() {
        ui = ui.copy(banner = null, copied = false)
    }

    private fun String.toMillisOrNull(): Long? {
        val value = trim().toDoubleOrNull() ?: return null
        if (value <= 0) return null
        return (value * 1000).toLong()
    }
}
