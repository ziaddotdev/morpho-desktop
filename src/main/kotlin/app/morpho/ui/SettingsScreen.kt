package app.morpho.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.morpho.core.APP_VERSION
import app.morpho.core.Catalog
import app.morpho.core.EngineManager
import app.morpho.core.EngineState
import app.morpho.core.FontFile
import app.morpho.core.Fonts
import app.morpho.core.Kind
import app.morpho.core.Prefs

private enum class SettingsPage { MAIN, LANGUAGE, FORMAT, FONT }

/**
 * Settings is a page of its own, opened from the app bar, with one setting per
 * row: the name on the leading side and the current value trailing. Choosing
 * opens a sub-page, so a long list never crowds the main page.
 */
@Composable
fun SettingsScreen(
    ui: UiState,
    controller: MorphoController,
    onBack: () -> Unit,
    onFonts: () -> Unit,
) {
    val lang = ui.lang
    var page by remember { mutableStateOf(SettingsPage.MAIN) }

    val titles = mapOf(
        SettingsPage.MAIN to Strings.t(lang, "settings.title"),
        SettingsPage.LANGUAGE to Strings.t(lang, "settings.language"),
        SettingsPage.FORMAT to Strings.t(lang, "settings.format"),
        SettingsPage.FONT to Strings.t(lang, "settings.font"),
    )

    PageScaffold(
        title = titles[page].orEmpty(),
        onBack = { if (page == SettingsPage.MAIN) onBack() else page = SettingsPage.MAIN },
    ) {
        when (page) {
            SettingsPage.MAIN -> {
                val languageValue = when (Prefs.language()) {
                    "en" -> Strings.t(lang, "settings.english")
                    "ar" -> Strings.t(lang, "settings.arabic")
                    else -> Strings.t(lang, "settings.system")
                }
                NavRow(Strings.t(lang, "settings.language"), languageValue, { page = SettingsPage.LANGUAGE })
                NavRow(
                    Strings.t(lang, "settings.format"),
                    ui.container?.label ?: Strings.t(lang, "settings.auto"),
                    { page = SettingsPage.FORMAT },
                )
                NavRow(
                    Strings.t(lang, "settings.font"),
                    ui.font?.display ?: "Noto Naskh Arabic",
                    { page = SettingsPage.FONT },
                )
                NavRow(
                    Strings.t(lang, "settings.engine"),
                    when (val state = ui.engine) {
                        is EngineState.Ready -> state.engine.version
                        is EngineState.Failed -> Strings.t(lang, "engine.problem.missing")
                        else -> Strings.t(lang, "engine.checking")
                    },
                    { onFonts() },
                )
                NavRow(Strings.t(lang, "settings.version"), APP_VERSION, null)
                UpdateBlock(ui, controller)
            }

            SettingsPage.LANGUAGE -> {
                ChoiceRow(Strings.t(lang, "settings.system"), Prefs.language() == "system") {
                    controller.setLanguage("system")
                }
                ChoiceRow(Strings.t(lang, "settings.english"), Prefs.language() == "en") {
                    controller.setLanguage("en")
                }
                ChoiceRow(Strings.t(lang, "settings.arabic"), Prefs.language() == "ar") {
                    controller.setLanguage("ar")
                }
            }

            SettingsPage.FORMAT -> {
                ChoiceRow(Strings.t(lang, "settings.auto"), ui.container == null) {
                    controller.setDefaultContainer(null)
                    page = SettingsPage.MAIN
                }
                Catalog.outputs(Kind.VIDEO).forEach { container ->
                    ChoiceRow(container.label, ui.container?.id == container.id) {
                        controller.setDefaultContainer(container.id)
                        controller.setContainer(container)
                        page = SettingsPage.MAIN
                    }
                }
            }

            SettingsPage.FONT -> {
                val families = remember { Fonts.available().map { it.family }.distinct() }
                families.forEach { family ->
                    ChoiceRow(family, ui.font?.family == family) {
                        Fonts.byFamily(family)?.let(controller::setFont)
                        page = SettingsPage.MAIN
                    }
                }
            }
        }
    }
}

/** The update row: a check, and, when there is one, the release to install. */
@Composable
private fun UpdateBlock(ui: UiState, controller: MorphoController) {
    val lang = ui.lang
    val update = ui.update
    Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(Strings.t(lang, "settings.updates"), style = MaterialTheme.typography.bodyLarge)
                Text(
                    update.message
                        ?: update.latest?.let { Strings.t(lang, "update.available", it.version) }
                        ?: Strings.t(lang, "settings.latest"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SecondaryAction(
                text = Strings.t(lang, "settings.check"),
                onClick = controller::checkForUpdate,
                enabled = !update.checking,
            )
        }
        if (update.latest != null) {
            PrimaryAction(
                text = if (update.stage != null) {
                    Strings.t(lang, "update.downloading", update.stage.orEmpty())
                } else {
                    Strings.t(lang, "update.download")
                },
                onClick = controller::installUpdate,
                enabled = update.stage == null,
                modifier = Modifier.fillMaxWidth(),
            )
            DimText(Strings.t(lang, "update.restart"))
        }
    }
}

@Composable
fun AboutScreen(ui: UiState, onBack: () -> Unit) {
    val lang = ui.lang
    val (both, inputOnly, outputOnly) = Catalog.summary()
    PageScaffold(title = Strings.t(lang, "about.title"), onBack = onBack) {
        Column(
            Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            AppBarWordmark(size = 22.sp, arabicHeight = 33.6.dp)
            Text(Strings.t(lang, "about.version", APP_VERSION), style = MaterialTheme.typography.bodyMedium)
            Text(Strings.t(lang, "about.formats", both, inputOnly, outputOnly), style = MaterialTheme.typography.bodyMedium)
            Text(Strings.t(lang, "about.fonts"), style = MaterialTheme.typography.bodyMedium)
            Text(Strings.t(lang, "about.offline"), style = MaterialTheme.typography.bodyMedium)
            Text(
                Strings.t(lang, "about.made"),
                style = ArabicBody.copy(color = MaterialTheme.colorScheme.primary),
            )
        }
    }
}

/**
 * Fonts: what is on the machine, each row set in its own face, and the optional
 * Google Fonts list where nothing downloads until it is tapped.
 */
@Composable
fun FontsScreen(
    ui: UiState,
    controller: MorphoController,
    dialogs: FileDialogs,
    onBack: () -> Unit,
) {
    val lang = ui.lang
    var query by remember { mutableStateOf("") }
    val installed = remember(ui.font?.file) { Fonts.available() }
    val catalogue = remember(query, installed.size) { runCatching { Fonts.search(query) }.getOrDefault(emptyList()) }
    val installedFamilies = installed.map { it.family }.toSet()

    PageScaffold(title = Strings.t(lang, "fonts.title"), onBack = onBack) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                Strings.t(lang, "fonts.body"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(Strings.t(lang, "fonts.search"), style = MaterialTheme.typography.bodySmall) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                SecondaryAction(Strings.t(lang, "fonts.import"), {
                    dialogs.pickFont { file -> if (file != null) controller.importFont(file) }
                })
            }
        }

        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
            items(installed, key = { it.file.absolutePath }) { font ->
                FontRow(ui, font, selected = ui.font?.family == font.family) { controller.setFont(font) }
            }
            if (catalogue.isNotEmpty()) {
                item {
                    Text(
                        Strings.t(lang, "fonts.google"),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(top = 14.dp, bottom = 6.dp),
                    )
                }
                items(catalogue, key = { "cat-" + it.slug }) { entry ->
                    val isInstalled = entry.family in installedFamilies
                    CatalogueRow(
                        title = entry.family,
                        detail = if (isInstalled) {
                            Strings.t(lang, "fonts.installed")
                        } else {
                            Strings.t(lang, "fonts.kb", (entry.bytes / 1024).toString())
                        },
                        installed = isInstalled,
                        onDownload = { controller.downloadFont(entry) },
                        onPick = { Fonts.byFamily(entry.family)?.let(controller::setFont) },
                    )
                }
            }
        }
    }
}

@Composable
private fun FontRow(ui: UiState, font: FontFile, selected: Boolean, onClick: () -> Unit) {
    val lang = ui.lang
    val family = remember(font.file.absolutePath) {
        runCatching { FontFamily(Font(file = font.file)) }.getOrDefault(FontFamily.Default)
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                Strings.t(lang, "fonts.sample"),
                style = TextStyle(fontFamily = family, fontSize = 22.sp),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    font.display + when (font.origin) {
                        FontFile.Origin.BUNDLED -> Strings.t(lang, "fonts.bundled")
                        FontFile.Origin.DOWNLOADED -> Strings.t(lang, "fonts.downloaded")
                        FontFile.Origin.IMPORTED -> Strings.t(lang, "fonts.imported")
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                if (selected) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun CatalogueRow(
    title: String,
    detail: String,
    installed: Boolean,
    onDownload: () -> Unit,
    onPick: () -> Unit,
) {
    Surface(
        onClick = { if (installed) onPick() else onDownload() },
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!installed) {
                IconButton(onClick = onDownload) {
                    Icon(Icons.Filled.Download, contentDescription = title, modifier = Modifier.size(18.dp))
                }
            } else {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/** The page shell: a bar with a back arrow and a title, then the content. */
@Composable
private fun PageScaffold(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column {
                Row(
                    Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                    Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 4.dp))
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                content()
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
