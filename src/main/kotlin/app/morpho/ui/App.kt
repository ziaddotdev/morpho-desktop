package app.morpho.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.morpho.core.Catalog
import app.morpho.core.EngineState
import app.morpho.core.Job
import app.morpho.core.JobStatus
import app.morpho.core.ProblemKind
import app.morpho.core.Stage
import java.io.File

/** The four places the window can be. */
enum class AppPage { MAIN, SETTINGS, ABOUT, FONTS }

/** What the window needs from the operating system. */
interface FileDialogs {
    fun pickMedia(onResult: (List<File>) -> Unit) = Unit
    fun pickSubtitle(onResult: (File?) -> Unit) = Unit
    fun pickFolder(onResult: (File?) -> Unit) = Unit
    fun pickFont(onResult: (File?) -> Unit) = Unit

    companion object {
        val None: FileDialogs = object : FileDialogs {}
    }
}

@Composable
fun MorphoApp(
    ui: UiState,
    controller: MorphoController,
    dialogs: FileDialogs = FileDialogs.None,
    dark: Boolean = androidx.compose.foundation.isSystemInDarkTheme(),
) {
    var page by remember { mutableStateOf(AppPage.MAIN) }
    MorphoTheme(dark = dark, arabic = ui.arabic) {
        Box(Modifier.fillMaxSize().background(Bg)) {
            when (page) {
                AppPage.MAIN -> MainScreen(
                    ui = ui,
                    controller = controller,
                    dialogs = dialogs,
                    onSettings = { page = AppPage.SETTINGS },
                    onAbout = { page = AppPage.ABOUT },
                )
                AppPage.SETTINGS -> SettingsScreen(
                    ui = ui,
                    controller = controller,
                    onBack = { page = AppPage.MAIN },
                    onFonts = { page = AppPage.FONTS },
                )
                AppPage.ABOUT -> AboutScreen(ui = ui, onBack = { page = AppPage.MAIN })
                AppPage.FONTS -> FontsScreen(
                    ui = ui,
                    controller = controller,
                    dialogs = dialogs,
                    onBack = { page = AppPage.MAIN },
                )
            }
        }
    }
}

/**
 * One column, top to bottom, the way the LOADERS desktop window is built:
 * a light header, the input card with the primary button in it, the engine
 * banner when the engine is not simply there, the settings card, the list that
 * takes the rest of the height, and the folder bar at the bottom.
 */
@Composable
private fun MainScreen(
    ui: UiState,
    controller: MorphoController,
    dialogs: FileDialogs,
    onSettings: () -> Unit,
    onAbout: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg)
            .padding(horizontal = 28.dp, vertical = 22.dp),
    ) {
        Header(ui, onSettings, onAbout)
        Spacer(Modifier.height(20.dp))

        InputCard(ui, controller, dialogs)

        if (ui.engine !is EngineState.Ready) {
            Spacer(Modifier.height(14.dp))
            EngineBanner(ui, controller)
        }

        Spacer(Modifier.height(18.dp))
        // One scrolling column between the header and the folder bar: the
        // settings card and the list scroll together, so the primary button and
        // the folder stay where they are.
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                // The files come first: they are what the window is about. The
                // recipe sits under them, and both scroll together.
                JobList(ui, controller, dialogs)
                if (ui.screen == Screen.SELECTED || ui.screen == Screen.QUEUE) {
                    Spacer(Modifier.height(14.dp))
                    SettingsCard(ui, controller, dialogs)
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        FolderBar(ui, controller, dialogs)
    }
}

@Composable
private fun Header(ui: UiState, onSettings: () -> Unit, onAbout: () -> Unit) {
    val lang = ui.lang
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        AppBarWordmark()
        Spacer(Modifier.width(14.dp))
        ui.update.latest?.let { release ->
            Surface(
                onClick = onSettings,
                shape = RoundedCornerShape(50),
                color = Accent.copy(alpha = 0.16f),
                modifier = Modifier.clip(RoundedCornerShape(50)),
            ) {
                Text(
                    Strings.t(lang, "update.available", release.version),
                    color = Accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                )
            }
        }
        Spacer(Modifier.weight(1f))
        TextButton(onClick = onSettings) {
            Text(Strings.t(lang, "bar.settings"), color = TextDim, fontSize = 13.sp)
        }
        TextButton(onClick = onAbout) {
            Text(Strings.t(lang, "bar.about"), color = TextDim, fontSize = 13.sp)
        }
    }
}

/** The input card: what is being converted, and the one button that starts it. */
@Composable
private fun InputCard(ui: UiState, controller: MorphoController, dialogs: FileDialogs) {
    val lang = ui.lang
    Panel {
        when (ui.screen) {
            Screen.EMPTY -> {
                Text(Strings.t(lang, "empty.title"), color = TextMain, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text(Strings.t(lang, "empty.body"), color = TextDim, fontSize = 13.sp)
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(Strings.t(lang, "empty.drop"), color = TextDim, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    PrimaryButton(
                        text = Strings.t(lang, "empty.pick"),
                        onClick = { dialogs.pickMedia { files -> controller.addFiles(files) } },
                    )
                }
            }

            Screen.SELECTED -> {
                val job = ui.single
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            job?.name.orEmpty(),
                            color = TextMain,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                textDirection = TextDirection.Ltr,
                            ),
                        )
                        Spacer(Modifier.height(3.dp))
                        job?.let { MetaLine(ui, it) }
                    }
                    Spacer(Modifier.width(14.dp))
                    PrimaryButton(
                        text = Strings.t(lang, "run.convert"),
                        onClick = controller::start,
                        enabled = ui.canConvert,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ActionText(Strings.t(lang, "source.addMore"), { dialogs.pickMedia { files -> controller.addFiles(files) } }, accent = false)
                    ActionText(Strings.t(lang, "source.remove"), { job?.let { controller.remove(it.id) } }, accent = false)
                }
            }

            else -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (ui.jobs.size == 1) Strings.t(lang, "queue.one") else Strings.t(lang, "queue.title", ui.jobs.size),
                            color = TextMain,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            "${ui.container?.label.orEmpty()}  ·  ${ui.container?.extension?.let { ".$it" }.orEmpty()}",
                            color = TextDim,
                            fontSize = 11.sp,
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    when (ui.screen) {
                        Screen.RUNNING -> PrimaryButton(
                            text = Strings.t(lang, "run.cancelAll"),
                            onClick = controller::cancel,
                        )
                        Screen.SUCCESS -> PrimaryButton(
                            text = Strings.t(lang, "success.again"),
                            onClick = controller::convertAgain,
                        )
                        Screen.ERROR -> PrimaryButton(
                            text = Strings.t(lang, "error.retry"),
                            onClick = controller::retry,
                        )
                        else -> PrimaryButton(
                            text = Strings.t(lang, "run.convertAll"),
                            onClick = controller::start,
                            enabled = ui.canConvert,
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ActionText(Strings.t(lang, "source.addMore"), { dialogs.pickMedia { files -> controller.addFiles(files) } }, accent = false, enabled = !ui.running)
                    ActionText(Strings.t(lang, "queue.clear"), controller::clearAll, accent = false, enabled = !ui.running)
                }
            }
        }
    }
}

/** The engine, when it is being found or fetched. */
@Composable
private fun EngineBanner(ui: UiState, controller: MorphoController) {
    val lang = ui.lang
    val state = ui.engine
    val failed = state is EngineState.Failed
    Surface(
        color = if (failed) Danger.copy(alpha = 0.12f) else Accent.copy(alpha = 0.10f),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp)) {
            when (state) {
                is EngineState.Downloading -> {
                    Text(Strings.t(lang, "engine.preparing"), color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(8.dp))
                    AccentBar(if (state.total > 0) state.received.toFloat() / state.total else 0f)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "${(if (state.total > 0) (state.received * 100 / state.total) else 0)}% · " +
                            "${Fmt.bytes(state.received)} / ${Fmt.bytes(state.total)} · ${Strings.t(lang, "engine.note")}",
                        color = TextDim,
                        fontSize = 11.sp,
                    )
                }
                is EngineState.Failed -> {
                    Text(Strings.t(lang, engineProblemKey(state.problem)), color = Danger, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(6.dp))
                    Text(state.detail, color = TextDim, fontSize = 11.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    TextButton(onClick = { controller.prepareEngine() }) {
                        Text(Strings.t(lang, "engine.retry"), color = Accent, fontSize = 13.sp)
                    }
                }
                is EngineState.Unpacking -> {
                    Text(Strings.t(lang, "engine.unpacking"), color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(8.dp))
                    BusyBar()
                }
                else -> {
                    Text(Strings.t(lang, "engine.checking"), color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(8.dp))
                    BusyBar()
                }
            }
        }
    }
}

private fun engineProblemKey(problem: app.morpho.core.EngineProblem): String = when (problem) {
    app.morpho.core.EngineProblem.MISSING -> "engine.problem.missing"
    app.morpho.core.EngineProblem.NO_NETWORK -> "engine.problem.download"
    app.morpho.core.EngineProblem.DOWNLOAD_FAILED -> "engine.problem.download"
    app.morpho.core.EngineProblem.UNPACK_FAILED -> "engine.problem.unpack"
    app.morpho.core.EngineProblem.NO_LIBASS -> "engine.problem.nolibass"
    app.morpho.core.EngineProblem.WILL_NOT_RUN -> "engine.problem.wontrun"
}

/**
 * The list: the same rows for a queue, a running batch and a finished one. What
 * a row says and which actions it offers come from the job's status.
 */
@Composable
private fun JobList(ui: UiState, controller: MorphoController, dialogs: FileDialogs) {
    val lang = ui.lang
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when (ui.screen) {
            Screen.EMPTY -> {
                val (both, inputOnly, outputOnly) = Catalog.summary()
                EmptyRow(Strings.t(lang, "empty.formats", both, inputOnly, outputOnly))
            }
            Screen.RUNNING -> {
                val running = ui.jobs.firstOrNull { it.isRunning }
                if (running != null) {
                    ActiveRow(ui, running, controller)
                }
                val waiting = ui.jobs.filter { it.status == JobStatus.WAITING }
                if (waiting.isNotEmpty()) {
                    SectionLabel(Strings.t(lang, "queue.waiting"), waiting.size)
                    waiting.forEach { WaitingRow(ui, it, controller, editable = false) }
                }
            }
            Screen.SUCCESS -> {
                SectionLabel(Strings.t(lang, "success.title"), ui.doneJobs.size)
                ui.doneJobs.forEach { FinishedRow(ui, it, controller) }
            }
            Screen.ERROR -> {
                SectionLabel(Strings.t(lang, "error.title"), ui.failedJobs.size)
                ui.failedJobs.forEach { FailedRow(ui, it, controller) }
                if (ui.doneJobs.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    SectionLabel(Strings.t(lang, "queue.done"), ui.doneJobs.size)
                    ui.doneJobs.forEach { FinishedRow(ui, it, controller) }
                }

            }
            Screen.SELECTED, Screen.QUEUE -> {
                // One file is already named in the card above; the list is for a
                // batch, where the rows are the only place the files appear.
                if (ui.jobs.size > 1) {
                    SectionLabel(Strings.t(lang, "source.file"), ui.jobs.size)
                    ui.jobs.forEach { WaitingRow(ui, it, controller, editable = true) }
                }
            }
        }
    }
}

@Composable
private fun ActiveRow(ui: UiState, job: Job, controller: MorphoController) {
    val lang = ui.lang
    PanelRow(selected = true) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                job.name,
                color = TextMain,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(10.dp))
            Text(stageText(lang, job), color = Accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(10.dp))
        if (job.progress == null) BusyBar() else AccentBar(job.progress)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                job.progress?.let { Fmt.ltrIsolate("${(it * 100).toInt()}%") } ?: Strings.t(lang, "run.working"),
                color = TextMain,
                fontSize = 11.sp,
            )
            etaLine(lang, job).takeIf { it.isNotBlank() }?.let {
                Text("  ·  ${Fmt.ltrIsolate(it)}", color = TextDim, fontSize = 11.sp)
            }
            Spacer(Modifier.weight(1f))
            ActionText(Strings.t(lang, "run.cancel"), controller::cancel, accent = false)
        }
    }
}

@Composable
private fun WaitingRow(ui: UiState, job: Job, controller: MorphoController, editable: Boolean) {
    val lang = ui.lang
    PanelRow {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    job.name,
                    color = TextMain,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        statusText(lang, job),
                        color = if (job.status == JobStatus.ANALYZING) Accent else TextDim,
                        fontSize = 11.sp,
                    )
                    job.info?.let {
                        Text(
                            "  ·  ${Fmt.ltrIsolate(Fmt.bytes(it.sizeBytes))}" +
                                if (it.durationMs > 0) "  ·  ${Fmt.ltrIsolate(Fmt.duration(it.durationMs))}" else "",
                            color = TextDim,
                            fontSize = 11.sp,
                        )
                    }
                }
            }
            if (editable && !ui.running) {
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = { controller.remove(job.id) }) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = Strings.t(lang, "source.remove"),
                        tint = TextDim,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun FinishedRow(ui: UiState, job: Job, controller: MorphoController) {
    val lang = ui.lang
    Surface(
        color = CardBg.copy(alpha = 0.85f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    job.output?.name ?: job.name,
                    color = TextMain,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    Strings.t(lang, "queue.done"),
                    color = GoodColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            job.output?.let { output ->
                Spacer(Modifier.height(4.dp))
                Text(
                    Fmt.ltrIsolate(output.parentFile?.absolutePath.orEmpty()),
                    color = TextDim,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(Fmt.ltrIsolate(Fmt.bytes(job.outputBytes)), color = TextDim, fontSize = 10.sp)
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                ActionText(Strings.t(lang, "success.open"), { controller.openOutput(job.output) })
                ActionText(Strings.t(lang, "success.folder"), { controller.revealOutput(job.output) }, accent = false)
                ActionText(
                    if (ui.copied) Strings.t(lang, "success.copied") else Strings.t(lang, "success.copy"),
                    { controller.copyPath(job.output) },
                    accent = false,
                )
            }
        }
    }
}

@Composable
private fun FailedRow(ui: UiState, job: Job, controller: MorphoController) {
    val lang = ui.lang
    var open by remember(job.id) { mutableStateOf(false) }
    Surface(
        color = CardBg.copy(alpha = 0.85f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    job.name,
                    color = TextMain,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(10.dp))
                Text(Strings.t(lang, "queue.failed"), color = Danger, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                reasonText(lang, job.problem?.kind),
                color = Danger,
                fontSize = 11.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                ActionText(
                    Strings.t(lang, if (open) "error.hideDetails" else "error.details"),
                    { open = !open },
                    accent = false,
                )
                Spacer(Modifier.weight(1f))
                ActionText(Strings.t(lang, "error.retry"), controller::retry)
            }
            AnimatedVisibility(open, enter = fadeIn(tween(120)), exit = fadeOut(tween(120))) {
                Column {
                    Spacer(Modifier.height(6.dp))
                    MonoText(job.problem?.raw?.takeLast(1_500).orEmpty(), maxLines = 12)
                }
            }
        }
    }
}

@Composable
private fun EmptyRow(text: String) {
    Surface(color = CardBg.copy(alpha = 0.6f), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Text(
            text,
            color = TextDim,
            fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
        )
    }
}

/** The folder bar: where the results go, and the way to change it. */
@Composable
private fun FolderBar(ui: UiState, controller: MorphoController, dialogs: FileDialogs) {
    val lang = ui.lang
    Surface(color = CardBg, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Text("${Strings.t(lang, "out.folder")}: ", color = TextDim, fontSize = 12.sp)
            Text(
                Fmt.ltrIsolate(ui.outputDir?.absolutePath ?: Strings.t(lang, "out.folderDefault")),
                color = TextMain,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            ui.doneJobs.firstOrNull()?.output?.parentFile?.let { folder ->
                ActionText(Strings.t(lang, "success.folder"), { controller.revealOutput(File(folder.absolutePath)) }, accent = false)
            }
            ActionText(
                Strings.t(lang, "out.change"),
                { dialogs.pickFolder { dir -> if (dir != null) controller.setOutputDir(dir) } },
                accent = false,
            )
        }
    }
}

/** The one-line summary under a file name. */
@Composable
fun MetaLine(ui: UiState, job: Job) {
    val lang = ui.lang
    val info = job.info
    if (info == null) {
        Text("—", color = TextDim, fontSize = 11.sp)
        return
    }
    val parts = mutableListOf<String>()
    parts += info.formatName.substringBefore(',').ifBlank { Strings.t(lang, "common.unknown") }
    if (info.sizeBytes > 0) parts += Fmt.bytes(info.sizeBytes)
    if (info.durationMs > 0) parts += Fmt.duration(info.durationMs)
    info.video?.let { parts += "${it.width}x${it.height}" }
    Text(
        Fmt.ltrIsolate(parts.joinToString(" · ")),
        color = TextDim,
        fontSize = 11.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

// ------------------------------------------------------------------ shared words

internal fun statusColor(status: JobStatus): Color = when (status) {
    JobStatus.WAITING -> TextDimUnused
    JobStatus.ANALYZING -> Color(0xFFE0A458)
    JobStatus.CONVERTING -> Color(0xFF7FD1C0)
    JobStatus.DONE -> Color(0xFF2E7D5B)
    JobStatus.FAILED -> Color(0xFFB3261E)
    JobStatus.CANCELLED -> TextDimUnused
}

private val TextDimUnused = Color(0xFF9AA0A6)

internal fun statusText(lang: Lang, job: Job): String = when (job.status) {
    JobStatus.WAITING -> Strings.t(lang, "queue.waiting")
    JobStatus.ANALYZING -> Strings.t(lang, "queue.analyzing")
    JobStatus.CONVERTING -> Strings.t(lang, "run.stage.convert")
    JobStatus.DONE -> Strings.t(lang, "queue.done")
    JobStatus.FAILED -> Strings.t(lang, "queue.failed")
    JobStatus.CANCELLED -> Strings.t(lang, "queue.cancelled")
}

internal fun stageText(lang: Lang, job: Job): String = when (job.stage) {
    Stage.READ -> Strings.t(lang, "run.stage.read")
    Stage.SUBTITLES -> Strings.t(lang, "run.stage.subs")
    Stage.CONVERT -> Strings.t(lang, "run.stage.convert")
    Stage.WRITE -> Strings.t(lang, "run.stage.write")
}

internal fun etaLine(lang: Lang, job: Job): String {
    val parts = mutableListOf<String>()
    job.etaMs?.let { if (it > 0) parts += Strings.t(lang, "run.eta", Fmt.eta(lang, it)) }
    if (job.speed.isNotBlank()) parts += job.speed
    return parts.joinToString("   ")
}

internal fun reasonText(lang: Lang, kind: ProblemKind?): String = when (kind) {
    ProblemKind.MISSING -> Strings.t(lang, "error.reason.missing")
    ProblemKind.UNREADABLE -> Strings.t(lang, "error.reason.unreadable")
    ProblemKind.PERMISSION -> Strings.t(lang, "error.reason.permission")
    ProblemKind.DISK_FULL -> Strings.t(lang, "error.reason.diskfull")
    ProblemKind.UNSUPPORTED -> Strings.t(lang, "error.reason.unsupported")
    ProblemKind.ENCODER -> Strings.t(lang, "error.reason.encoder")
    ProblemKind.CANCELLED -> Strings.t(lang, "error.reason.cancelled")
    else -> Strings.t(lang, "error.reason.unknown")
}
