package app.morpho.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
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

@Composable
private fun MainScreen(
    ui: UiState,
    controller: MorphoController,
    dialogs: FileDialogs,
    onSettings: () -> Unit,
    onAbout: () -> Unit,
) {
    val lang = ui.lang
    Column(Modifier.fillMaxSize()) {
        TopBar(
            ui = ui,
            onSettings = onSettings,
            onAbout = onAbout,
        )
        Box(Modifier.fillMaxSize().weight(1f)) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 820.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    AnimatedContent(
                        targetState = ui.screen,
                        transitionSpec = {
                            (fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 40 })
                                .togetherWith(fadeOut(tween(120)) + slideOutVertically(tween(120)) { -it / 40 })
                        },
                        label = "screen",
                    ) { screen ->
                        // Each state is its own column: the cards inside one
                        // state sit 16dp apart, and the states never share a
                        // parent that could stack them on top of each other.
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            when (screen) {
                                Screen.EMPTY -> EmptyState(ui, controller, dialogs)
                                Screen.SELECTED -> SelectedState(ui, controller, dialogs)
                                Screen.QUEUE -> QueueState(ui, controller, dialogs)
                                Screen.RUNNING -> RunningState(ui, controller)
                                Screen.SUCCESS -> SuccessState(ui, controller)
                                Screen.ERROR -> ErrorState(ui, controller)
                            }
                        }
                    }

                    ui.banner?.let { banner ->
                        BannerLine(banner, onDismiss = controller::clearBanner)
                    }
                    BottomSpacer()
                }
            }
        }
    }
}

@Composable
private fun TopBar(ui: UiState, onSettings: () -> Unit, onAbout: () -> Unit) {
    val lang = ui.lang
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column {
            Row(
                Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppBarWordmark()
                Spacer(Modifier.width(16.dp))
                if (ui.update.latest != null) {
                    Surface(
                        onClick = onSettings,
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.18f),
                    ) {
                        Text(
                            Strings.t(lang, "update.available", ui.update.latest.version),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onSettings) { Text(Strings.t(lang, "bar.settings")) }
                TextButton(onClick = onAbout) { Text(Strings.t(lang, "bar.about")) }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

/** The empty state: an invitation to pick files, and the engine's own progress. */
@Composable
private fun EmptyState(ui: UiState, controller: MorphoController, dialogs: FileDialogs) {
    val lang = ui.lang
    Surface(
        modifier = Modifier.fillMaxWidth().height(320.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(20.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            Modifier.fillMaxSize().padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                Strings.t(lang, "empty.title"),
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                Strings.t(lang, "empty.body"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 520.dp),
            )
            Spacer(Modifier.height(22.dp))
            PrimaryAction(
                text = Strings.t(lang, "empty.pick"),
                onClick = { dialogs.pickMedia { files -> controller.addFiles(files) } },
                icon = Icons.Filled.Movie,
                modifier = Modifier.width(260.dp),
            )
            Spacer(Modifier.height(10.dp))
            Text(
                Strings.t(lang, "empty.drop"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    EnginePanel(ui, controller)

    MorphoCard(color = MaterialTheme.colorScheme.surface) {
        val (both, inputOnly, outputOnly) = Catalog.summary()
        Text(
            Strings.t(lang, "empty.formats", both, inputOnly, outputOnly),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Where the engine is, when it is not simply there. */
@Composable
private fun EnginePanel(ui: UiState, controller: MorphoController) {
    val lang = ui.lang
    val state = ui.engine
    if (state is EngineState.Ready) return
    MorphoCard {
        when (state) {
            is EngineState.Checking -> {
                SectionTitle(Strings.t(lang, "engine.preparing"))
                QuietText(Strings.t(lang, "engine.checking"))
                ThinBar(null)
            }
            is EngineState.Downloading -> {
                val fraction = if (state.total > 0) state.received.toFloat() / state.total else null
                SectionTitle(Strings.t(lang, "engine.preparing"))
                QuietText(Strings.t(lang, "engine.downloading", Fmt.bytes(state.received), Fmt.bytes(state.total)))
                ThinBar(fraction)
                DimText(Strings.t(lang, "engine.note"))
            }
            is EngineState.Unpacking -> {
                SectionTitle(Strings.t(lang, "engine.preparing"))
                QuietText(Strings.t(lang, "engine.unpacking"))
                ThinBar(null)
            }
            is EngineState.Failed -> {
                val key = when (state.problem) {
                    app.morpho.core.EngineProblem.MISSING -> "engine.problem.missing"
                    app.morpho.core.EngineProblem.NO_NETWORK -> "engine.problem.download"
                    app.morpho.core.EngineProblem.DOWNLOAD_FAILED -> "engine.problem.download"
                    app.morpho.core.EngineProblem.UNPACK_FAILED -> "engine.problem.unpack"
                    app.morpho.core.EngineProblem.NO_LIBASS -> "engine.problem.nolibass"
                    app.morpho.core.EngineProblem.WILL_NOT_RUN -> "engine.problem.wontrun"
                }
                SectionTitle(Strings.t(lang, "engine.preparing"))
                Text(
                    Strings.t(lang, key),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                SecondaryAction(Strings.t(lang, "engine.retry"), { controller.prepareEngine() })
            }
            else -> Unit
        }
    }
}

/** One file, chosen, with everything about it on one screen. */
@Composable
private fun SelectedState(ui: UiState, controller: MorphoController, dialogs: FileDialogs) {
    val lang = ui.lang
    val job = ui.single ?: return
    SourceCard(ui, job, onRemove = { controller.remove(job.id) })
    OutputSection(ui, controller) { dialogs.pickFolder { dir -> if (dir != null) controller.setOutputDir(dir) } }
    TimingSection(ui, controller)
    SubtitleSection(
        ui = ui,
        controller = controller,
        onPickSubtitle = { dialogs.pickSubtitle { file -> if (file != null) controller.setSubtitleFile(file) } },
        onPickFont = { dialogs.pickFont { file -> if (file != null) controller.importFont(file) } },
    )
    PrimaryAction(
        text = Strings.t(lang, "run.convert"),
        onClick = controller::start,
        enabled = ui.canConvert,
        modifier = Modifier.fillMaxWidth(),
    )
    if (!ui.engineReady) {
        DimText(Strings.t(lang, "engine.preparing"))
    }
}

/** More than one file: the same recipe, a status per row. */
@Composable
private fun QueueState(ui: UiState, controller: MorphoController, dialogs: FileDialogs) {
    val lang = ui.lang
    QueueCard(ui, controller, editable = true, onAdd = { dialogs.pickMedia { files -> controller.addFiles(files) } })
    OutputSection(ui, controller) { dialogs.pickFolder { dir -> if (dir != null) controller.setOutputDir(dir) } }
    TimingSection(ui, controller)
    SubtitleSection(
        ui = ui,
        controller = controller,
        onPickSubtitle = { dialogs.pickSubtitle { file -> if (file != null) controller.setSubtitleFile(file) } },
        onPickFont = { dialogs.pickFont { file -> if (file != null) controller.importFont(file) } },
    )
    PrimaryAction(
        text = Strings.t(lang, "run.convertAll"),
        onClick = controller::start,
        enabled = ui.canConvert,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun RunningState(ui: UiState, controller: MorphoController) {
    val lang = ui.lang
    val current = ui.jobs.firstOrNull { it.isRunning }
    MorphoCard {
        if (current != null) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        Fmt.ltrIsolate(current.name),
                        style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Ltr),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        stageText(lang, current),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    current.progress?.let { "${(it * 100).toInt()}%" } ?: Strings.t(lang, "run.working"),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            ThinBar(current.progress)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                QuietText(etaLine(lang, current))
                Spacer(Modifier.weight(1f))
                SecondaryAction(
                    text = Strings.t(lang, "run.cancel"),
                    onClick = controller::cancel,
                    icon = Icons.Filled.Close,
                )
            }
        } else {
            SectionTitle(Strings.t(lang, "run.working"))
            ThinBar(null)
        }
    }
    QueueCard(ui, controller, editable = false, onAdd = {})
}

@Composable
private fun SuccessState(ui: UiState, controller: MorphoController) {
    val lang = ui.lang
    val done = ui.doneJobs
    MorphoCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(color = MaterialTheme.colorScheme.primary, shape = RoundedCornerShape(14.dp)) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(8.dp).size(20.dp),
                )
            }
            Column {
                Text(Strings.t(lang, "success.title"), style = MaterialTheme.typography.titleMedium)
                QuietText(if (done.size == 1) done.first().output?.name.orEmpty() else "${done.size}")
            }
        }
        done.forEach { job ->
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ResultRow(ui, job, controller)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PrimaryAction(
            text = Strings.t(lang, "success.again"),
            onClick = controller::convertAgain,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ResultRow(ui: UiState, job: Job, controller: MorphoController) {
    val lang = ui.lang
    val output = job.output
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            Fmt.ltrIsolate(output?.name ?: job.name),
            style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            Fmt.ltrIsolate(output?.parentFile?.absolutePath.orEmpty()),
            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuietText("${Strings.t(lang, "success.size")}: ${Fmt.bytes(job.outputBytes)}")
            Spacer(Modifier.weight(1f))
            SecondaryAction(Strings.t(lang, "success.open"), { controller.openOutput(output) }, icon = Icons.Filled.OpenInNew)
            SecondaryAction(Strings.t(lang, "success.folder"), { controller.revealOutput(output) }, icon = Icons.Filled.Folder)
            IconButton(onClick = { controller.copyPath(output) }) {
                Icon(
                    Icons.Filled.ContentCopy,
                    contentDescription = Strings.t(lang, "success.copy"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
            if (ui.copied) {
                Text(Strings.t(lang, "success.copied"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun ErrorState(ui: UiState, controller: MorphoController) {
    val lang = ui.lang
    val failed = ui.failedJobs
    MorphoCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(color = MaterialTheme.colorScheme.error, shape = RoundedCornerShape(14.dp)) {
                Icon(
                    Icons.Filled.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(8.dp).size(20.dp),
                )
            }
            Text(Strings.t(lang, "error.title"), style = MaterialTheme.typography.titleMedium)
        }
        failed.forEach { job ->
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            FailedRow(ui, job)
        }
        if (ui.doneJobs.isNotEmpty()) {
            QuietText("${Strings.t(lang, "queue.done")}: ${ui.doneJobs.size}")
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PrimaryAction(
            text = Strings.t(lang, "error.retry"),
            onClick = controller::retry,
            modifier = Modifier.weight(1f),
        )
        SecondaryAction(
            text = Strings.t(lang, "queue.clear"),
            onClick = controller::clearAll,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun FailedRow(ui: UiState, job: Job) {
    val lang = ui.lang
    var open by remember(job.id) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            Fmt.ltrIsolate(job.name),
            style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            reasonText(lang, job.problem?.kind),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
        LinkAction(
            text = Strings.t(lang, if (open) "error.hideDetails" else "error.details"),
            onClick = { open = !open },
        )
        if (open) {
            MonoText(job.problem?.raw?.takeLast(1_500).orEmpty(), maxLines = 12)
        }
    }
}

@Composable
private fun QueueCard(ui: UiState, controller: MorphoController, editable: Boolean, onAdd: () -> Unit) {
    val lang = ui.lang
    MorphoCard {
        SectionTitle(
            text = Strings.t(lang, "queue.title", ui.jobs.size),
            trailing = {
                if (editable) {
                    LinkAction(Strings.t(lang, "source.addMore"), onAdd)
                    Spacer(Modifier.width(8.dp))
                    LinkAction(Strings.t(lang, "queue.clear"), controller::clearAll)
                }
            },
        )
        ui.jobs.forEach { job ->
            QueueRow(ui, job, onRemove = { if (editable) controller.remove(job.id) })
        }
        if (ui.analyzing) SkeletonRow()
    }
}

@Composable
private fun QueueRow(ui: UiState, job: Job, onRemove: () -> Unit) {
    val lang = ui.lang
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(9.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Icon(
                Icons.Filled.Description,
                contentDescription = null,
                modifier = Modifier.padding(7.dp).size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                Fmt.ltrIsolate(job.name),
                style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusDot(statusColor(job.status))
                Text(
                    statusText(lang, job),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                job.info?.let {
                    Text(
                        Fmt.ltrIsolate(Fmt.bytes(it.sizeBytes) + if (it.durationMs > 0) " · " + Fmt.duration(it.durationMs) else ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
            if (job.isRunning) {
                ThinBar(job.progress, Modifier.widthIn(max = 320.dp))
            }
        }
        if (job.isRunning) {
            Text(
                job.progress?.let { "${(it * 100).toInt()}%" } ?: "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!job.isRunning && job.status == JobStatus.WAITING) {
            IconButton(onClick = onRemove) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = Strings.t(lang, "source.remove"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun SourceCard(ui: UiState, job: Job, onRemove: () -> Unit) {
    val lang = ui.lang
    MorphoCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    Fmt.ltrIsolate(job.name),
                    style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Ltr),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                SourceMeta(ui, job)
            }
            IconButton(onClick = onRemove) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = Strings.t(lang, "source.remove"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun BannerLine(banner: Banner, onDismiss: () -> Unit) {
    val color = if (banner.tone == Tone.ERROR) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Surface(
        color = color.copy(alpha = 0.10f),
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, color.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(banner.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            IconButton(onClick = onDismiss) {
                Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(16.dp), tint = color)
            }
        }
    }
}

// ------------------------------------------------------------------ shared words

internal fun statusColor(status: JobStatus): Color = when (status) {
    JobStatus.WAITING -> Color(0xFF9AA0A6)
    JobStatus.ANALYZING -> Color(0xFFE0A458)
    JobStatus.CONVERTING -> Color(0xFF7FD1C0)
    JobStatus.DONE -> Color(0xFF2E7D5B)
    JobStatus.FAILED -> Color(0xFFB3261E)
    JobStatus.CANCELLED -> Color(0xFF9AA0A6)
}

internal fun statusText(lang: Lang, job: Job): String = when (job.status) {
    JobStatus.WAITING -> Strings.t(lang, "queue.waiting")
    JobStatus.ANALYZING -> Strings.t(lang, "queue.analyzing")
    JobStatus.CONVERTING -> Strings.t(lang, "run.stage.convert") + " " + (job.progress?.let { "${(it * 100).toInt()}%" } ?: "")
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
    if (job.speed.isNotBlank()) parts += Strings.t(lang, "run.speed", job.speed)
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
