package app.morpho.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.morpho.core.Catalog
import app.morpho.core.Kind
import app.morpho.core.SubtitleDirection
import app.morpho.core.SubtitlePosition
import app.morpho.core.TrackMode

/**
 * One line of the form: the name on the leading side in a fixed column, the
 * control beside it. The fixed column is what makes a card look like a form
 * instead of a scatter: every control starts at the same place, in either
 * direction.
 */
@Composable
fun FormRow(
    label: String,
    hint: String? = null,
    content: @Composable () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(150.dp),
            maxLines = 2,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            content()
            if (hint != null) {
                Text(
                    hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Output: container, the two codec choices, and where the result goes. */
@Composable
fun OutputSection(ui: UiState, controller: MorphoController, onPickFolder: () -> Unit) {
    val lang = ui.lang
    val container = ui.container
    MorphoCard {
        SectionTitle(Strings.t(lang, "out.title"))

        if (container != null) {
            FormRow(Strings.t(lang, "out.container")) {
                PickerButton(
                    value = "${container.label} (.${container.extension})",
                    options = ui.containers.map { it.id to "${it.label} (.${it.extension})" },
                ) { id -> Catalog.container(id).let(controller::setContainer) }
            }
        }

        if (container != null && container.kind != Kind.AUDIO) {
            if (ui.videoMode == TrackMode.CONVERT && ui.videoCodecs.isNotEmpty()) {
                FormRow(
                    Strings.t(lang, "out.videoCodec"),
                    hint = ui.videoCodec?.note?.takeIf { it.isNotBlank() },
                ) {
                    PickerButton(
                        value = ui.videoCodec?.label ?: Strings.t(lang, "common.unknown"),
                        options = ui.videoCodecs.map { it.id to it.label },
                    ) { id -> Catalog.videoCodec(id)?.let(controller::setVideoCodec) }
                }
            }
            FormRow("") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoicePill(
                        label = Strings.t(lang, "out.reencode"),
                        selected = ui.videoMode == TrackMode.CONVERT,
                        onClick = { controller.setVideoMode(TrackMode.CONVERT) },
                        enabled = ui.videoCodecs.isNotEmpty(),
                    )
                    ChoicePill(
                        label = Strings.t(lang, "out.copyVideo"),
                        selected = ui.videoMode == TrackMode.COPY,
                        onClick = { controller.setVideoMode(TrackMode.COPY) },
                        enabled = !ui.burn,
                    )
                }
                if (ui.burn && ui.videoMode == TrackMode.COPY) {
                    QuietText(Strings.t(lang, "out.copyBlockedByBurn"))
                }
            }
        }

        if (container != null && container.kind != Kind.IMAGE) {
            if (ui.audioMode == TrackMode.CONVERT && ui.audioCodecs.isNotEmpty()) {
                FormRow(Strings.t(lang, "out.audioCodec")) {
                    PickerButton(
                        value = ui.audioCodec?.label ?: Strings.t(lang, "common.unknown"),
                        options = ui.audioCodecs.map { it.id to it.label },
                    ) { id -> Catalog.audioCodec(id)?.let(controller::setAudioCodec) }
                }
            }
            FormRow("") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoicePill(
                        label = Strings.t(lang, "out.reencodeAudio"),
                        selected = ui.audioMode == TrackMode.CONVERT,
                        onClick = { controller.setAudioMode(TrackMode.CONVERT) },
                        enabled = ui.audioCodecs.isNotEmpty(),
                    )
                    ChoicePill(
                        label = Strings.t(lang, "out.copyAudio"),
                        selected = ui.audioMode == TrackMode.COPY,
                        onClick = { controller.setAudioMode(TrackMode.COPY) },
                    )
                    ChoicePill(
                        label = Strings.t(lang, "out.noAudio"),
                        selected = ui.audioMode == TrackMode.DROP,
                        onClick = { controller.setAudioMode(TrackMode.DROP) },
                    )
                }
            }
        }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Filled.FolderOpen,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(Strings.t(lang, "out.folder"), style = MaterialTheme.typography.bodyMedium)
                Text(
                    ui.outputDir?.absolutePath ?: Strings.t(lang, "out.folderDefault"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            LinkAction(Strings.t(lang, "out.change"), onPickFolder)
        }
    }
}

/** Trim and frame rate. One card, because they are the same question. */
@Composable
fun TimingSection(ui: UiState, controller: MorphoController) {
    val lang = ui.lang
    MorphoCard {
        SectionTitle(Strings.t(lang, "timing.title"))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = ui.trimStart,
                onValueChange = controller::setTrimStart,
                label = { Text(Strings.t(lang, "timing.start"), style = MaterialTheme.typography.bodySmall) },
                singleLine = true,
                modifier = Modifier.width(150.dp),
            )
            OutlinedTextField(
                value = ui.trimEnd,
                onValueChange = controller::setTrimEnd,
                label = { Text(Strings.t(lang, "timing.end"), style = MaterialTheme.typography.bodySmall) },
                singleLine = true,
                modifier = Modifier.width(150.dp),
            )
            OutlinedTextField(
                value = ui.frameRate,
                onValueChange = controller::setFrameRate,
                label = { Text(Strings.t(lang, "timing.fps"), style = MaterialTheme.typography.bodySmall) },
                singleLine = true,
                modifier = Modifier.width(150.dp),
            )
        }
        QuietText(Strings.t(lang, "timing.fpsNote"))
    }
}

/** Subtitles: the switch, the file, the font, and the four style choices. */
@Composable
fun SubtitleSection(
    ui: UiState,
    controller: MorphoController,
    onPickSubtitle: () -> Unit,
    onPickFont: () -> Unit,
) {
    val lang = ui.lang
    MorphoCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(Strings.t(lang, "subs.burn"), style = MaterialTheme.typography.bodyLarge)
                Text(
                    ui.subtitleName.ifBlank { Strings.t(lang, "subs.pick") },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Switch(checked = ui.burn, onCheckedChange = controller::setBurn)
        }

        if (ui.burn) {
            FormRow(Strings.t(lang, "subs.title")) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryAction(Strings.t(lang, "subs.pick"), onPickSubtitle)
                    SecondaryAction(
                        text = "${Strings.t(lang, "subs.font")}: ${ui.font?.display ?: "Noto Naskh Arabic"}",
                        onClick = onPickFont,
                    )
                }
            }

            FormRow(Strings.t(lang, "subs.size")) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Slider(
                        value = ui.fontSize.toFloat(),
                        onValueChange = { controller.setFontSize(it.toInt()) },
                        valueRange = 0f..96f,
                        steps = 95,
                        modifier = Modifier.width(240.dp),
                    )
                    Text(
                        if (ui.fontSize == 0) Strings.t(lang, "subs.auto") else "${ui.fontSize}px",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            FormRow(Strings.t(lang, "subs.position")) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoicePill(Strings.t(lang, "subs.bottom"), ui.position == SubtitlePosition.BOTTOM, onClick = {
                        controller.setPosition(SubtitlePosition.BOTTOM)
                    })
                    ChoicePill(Strings.t(lang, "subs.middle"), ui.position == SubtitlePosition.MIDDLE, onClick = {
                        controller.setPosition(SubtitlePosition.MIDDLE)
                    })
                    ChoicePill(Strings.t(lang, "subs.top"), ui.position == SubtitlePosition.TOP, onClick = {
                        controller.setPosition(SubtitlePosition.TOP)
                    })
                }
            }

            FormRow(Strings.t(lang, "subs.direction")) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoicePill(Strings.t(lang, "subs.autoDir"), ui.direction == SubtitleDirection.AUTO, onClick = {
                        controller.setDirection(SubtitleDirection.AUTO)
                    })
                    ChoicePill(Strings.t(lang, "subs.rtl"), ui.direction == SubtitleDirection.RTL, onClick = {
                        controller.setDirection(SubtitleDirection.RTL)
                    })
                    ChoicePill(Strings.t(lang, "subs.ltr"), ui.direction == SubtitleDirection.LTR, onClick = {
                        controller.setDirection(SubtitleDirection.LTR)
                    })
                }
            }
        }
    }
}

/** The line under a file name: type, size, length, streams. */
@Composable
fun SourceMeta(ui: UiState, job: app.morpho.core.Job) {
    val lang = ui.lang
    val info = job.info
    if (info == null) {
        Skeleton(width = 240.dp, height = 11.dp)
        return
    }
    val parts = mutableListOf<String>()
    parts += info.formatName.substringBefore(',').ifBlank { Strings.t(lang, "common.unknown") }
    if (info.sizeBytes > 0) parts += Fmt.bytes(info.sizeBytes)
    if (info.durationMs > 0) parts += Fmt.duration(info.durationMs)
    Text(
        Fmt.ltrIsolate(parts.joinToString(" · ")),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val streams = listOfNotNull(info.video?.label?.let { "video: $it" }, info.audio?.label?.let { "audio: $it" })
    if (streams.isNotEmpty()) {
        Text(
            Fmt.ltrIsolate(streams.joinToString("   ")),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    if (info.subtitles.isNotEmpty()) {
        Text(
            Strings.t(lang, "source.subtitles", info.subtitles.size),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Room filler so a short screen does not look like a mistake. */
@Composable
fun BottomSpacer() {
    Spacer(Modifier.height(28.dp))
}
