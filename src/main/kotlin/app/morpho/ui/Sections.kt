package app.morpho.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.morpho.core.Catalog
import app.morpho.core.Kind
import app.morpho.core.SubtitleDirection
import app.morpho.core.SubtitlePosition
import app.morpho.core.TrackMode

/**
 * One card with every choice in it, grouped and divided, the way the LOADERS
 * desktop settings card is: a dim label on the leading side, the control on the
 * trailing side, no dividers inside a group.
 */
@Composable
fun SettingsCard(ui: UiState, controller: MorphoController, dialogs: FileDialogs) {
    val lang = ui.lang
    Panel {
        GroupLabel(Strings.t(lang, "out.title"))
        val container = ui.container
        if (container != null) {
            SettingRow(Strings.t(lang, "out.container")) {
                PickerButton(
                    value = "${container.label} (.${container.extension})",
                    options = ui.containers.map { it.id to "${it.label} (.${it.extension})" },
                ) { id -> Catalog.container(id).let(controller::setContainer) }
            }
        }

        if (container != null && container.kind != Kind.AUDIO) {
            if (ui.videoMode == TrackMode.CONVERT && ui.videoCodecs.isNotEmpty()) {
                SettingRow(Strings.t(lang, "out.videoCodec")) {
                    PickerButton(
                        value = ui.videoCodec?.label ?: Strings.t(lang, "common.unknown"),
                        options = ui.videoCodecs.map { it.id to it.label },
                    ) { id -> Catalog.videoCodec(id)?.let(controller::setVideoCodec) }
                }
            }
            SettingRow("") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ModeChip(
                        label = Strings.t(lang, "out.reencode"),
                        selected = ui.videoMode == TrackMode.CONVERT,
                        onClick = { controller.setVideoMode(TrackMode.CONVERT) },
                        enabled = ui.videoCodecs.isNotEmpty(),
                    )
                    ModeChip(
                        label = Strings.t(lang, "out.copyVideo"),
                        selected = ui.videoMode == TrackMode.COPY,
                        onClick = { controller.setVideoMode(TrackMode.COPY) },
                        enabled = !ui.burn,
                    )
                }
            }
            if (ui.burn && ui.videoMode == TrackMode.COPY) {
                Text(Strings.t(lang, "out.copyBlockedByBurn"), color = TextDim, fontSize = 11.sp)
            }
        }

        if (container != null && container.kind != Kind.IMAGE) {
            if (ui.audioMode == TrackMode.CONVERT && ui.audioCodecs.isNotEmpty()) {
                SettingRow(Strings.t(lang, "out.audioCodec")) {
                    PickerButton(
                        value = ui.audioCodec?.label ?: Strings.t(lang, "common.unknown"),
                        options = ui.audioCodecs.map { it.id to it.label },
                    ) { id -> Catalog.audioCodec(id)?.let(controller::setAudioCodec) }
                }
            }
            SettingRow("") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ModeChip(
                        label = Strings.t(lang, "out.reencodeAudio"),
                        selected = ui.audioMode == TrackMode.CONVERT,
                        onClick = { controller.setAudioMode(TrackMode.CONVERT) },
                        enabled = ui.audioCodecs.isNotEmpty(),
                    )
                    ModeChip(
                        label = Strings.t(lang, "out.copyAudio"),
                        selected = ui.audioMode == TrackMode.COPY,
                        onClick = { controller.setAudioMode(TrackMode.COPY) },
                    )
                    ModeChip(
                        label = Strings.t(lang, "out.noAudio"),
                        selected = ui.audioMode == TrackMode.DROP,
                        onClick = { controller.setAudioMode(TrackMode.DROP) },
                    )
                }
            }
        }

        GroupDivider()

        GroupLabel(Strings.t(lang, "timing.title"))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = ui.trimStart,
                onValueChange = controller::setTrimStart,
                label = { Text(Strings.t(lang, "timing.start"), fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.width(140.dp),
            )
            OutlinedTextField(
                value = ui.trimEnd,
                onValueChange = controller::setTrimEnd,
                label = { Text(Strings.t(lang, "timing.end"), fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.width(140.dp),
            )
            OutlinedTextField(
                value = ui.frameRate,
                onValueChange = controller::setFrameRate,
                label = { Text(Strings.t(lang, "timing.fps"), fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.width(150.dp),
            )
        }
        Text(Strings.t(lang, "timing.fpsNote"), color = TextDim, fontSize = 11.sp)

        GroupDivider()

        GroupLabel(Strings.t(lang, "subs.title"))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text(Strings.t(lang, "subs.burn"), color = TextMain, fontSize = 13.sp)
                Text(
                    ui.subtitleName.ifBlank { Strings.t(lang, "subs.pick") },
                    color = TextDim,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Switch(checked = ui.burn, onCheckedChange = controller::setBurn)
        }

        if (ui.burn) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                PresetChip(
                    label = Strings.t(lang, "subs.pick"),
                    selected = ui.subtitleFile != null,
                    onClick = { dialogs.pickSubtitle { file -> if (file != null) controller.setSubtitleFile(file) } },
                )
                PresetChip(
                    label = "${Strings.t(lang, "subs.font")}: ${ui.font?.display ?: "Noto Naskh Arabic"}",
                    selected = false,
                    onClick = { dialogs.pickFont { file -> if (file != null) controller.importFont(file) } },
                )
            }

            SettingRow(Strings.t(lang, "subs.size")) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Slider(
                        value = ui.fontSize.toFloat(),
                        onValueChange = { controller.setFontSize(it.toInt()) },
                        valueRange = 0f..96f,
                        steps = 95,
                        modifier = Modifier.width(180.dp),
                    )
                    Text(
                        if (ui.fontSize == 0) Strings.t(lang, "subs.auto") else "${ui.fontSize}px",
                        color = TextMain,
                        fontSize = 12.sp,
                    )
                }
            }

            SettingRow(Strings.t(lang, "subs.position")) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PresetChip(Strings.t(lang, "subs.bottom"), ui.position == SubtitlePosition.BOTTOM, onClick = {
                        controller.setPosition(SubtitlePosition.BOTTOM)
                    })
                    PresetChip(Strings.t(lang, "subs.middle"), ui.position == SubtitlePosition.MIDDLE, onClick = {
                        controller.setPosition(SubtitlePosition.MIDDLE)
                    })
                    PresetChip(Strings.t(lang, "subs.top"), ui.position == SubtitlePosition.TOP, onClick = {
                        controller.setPosition(SubtitlePosition.TOP)
                    })
                }
            }

            SettingRow(Strings.t(lang, "subs.direction")) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PresetChip(Strings.t(lang, "subs.autoDir"), ui.direction == SubtitleDirection.AUTO, onClick = {
                        controller.setDirection(SubtitleDirection.AUTO)
                    })
                    PresetChip(Strings.t(lang, "subs.rtl"), ui.direction == SubtitleDirection.RTL, onClick = {
                        controller.setDirection(SubtitleDirection.RTL)
                    })
                    PresetChip(Strings.t(lang, "subs.ltr"), ui.direction == SubtitleDirection.LTR, onClick = {
                        controller.setDirection(SubtitleDirection.LTR)
                    })
                }
            }
        }
    }
}

/** A dim label on the leading side, the control on the trailing side. */
@Composable
private fun SettingRow(label: String, content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (label.isNotBlank()) {
            Text(
                label,
                color = TextDim,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
                maxLines = 2,
            )
        } else {
            Spacer(Modifier.weight(1f))
        }
        Spacer(Modifier.width(12.dp))
        content()
    }
}

@Composable
private fun GroupLabel(text: String) {
    Text(
        text,
        color = TextMain,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 2.dp),
    )
}

@Composable
private fun GroupDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .height(1.dp)
            .then(Modifier),
    ) {
        Surface(color = LineColor, modifier = Modifier.fillMaxWidth().height(1.dp)) {}
    }
}

/** A line that is a value, not a control: used where a row needs to explain itself. */
@Composable
fun HintLine(text: String) {
    Text(text, color = TextDim, fontSize = 11.sp, modifier = Modifier.padding(start = 130.dp))
}

@Composable
fun SpacerRow(height: Int = 8) {
    Spacer(Modifier.height(height.dp))
}

@Composable
fun CardTitle(text: String) {
    Text(text, color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
fun Quiet(text: String) {
    Text(text, color = TextDim, fontSize = 11.sp)
}

@Composable
fun RoundShape() = RoundedCornerShape(10.dp)

@Composable
fun ThemeAwareSurface(content: @Composable () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface) { content() }
}
