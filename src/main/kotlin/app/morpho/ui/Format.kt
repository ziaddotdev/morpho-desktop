package app.morpho.ui

import java.io.File
import java.text.DecimalFormat
import java.util.Locale

/** Numbers the way a person reads them, in either language. */
object Fmt {

    private val decimal = DecimalFormat("0.#")

    fun bytes(value: Long): String = when {
        value <= 0 -> "—"
        value < 1024 -> "$value B"
        value < 1024 * 1024 -> "${decimal.format(value / 1024.0)} KB"
        value < 1024L * 1024 * 1024 -> "${decimal.format(value / (1024.0 * 1024))} MB"
        else -> "${decimal.format(value / (1024.0 * 1024 * 1024))} GB"
    }

    /** 3:07, 1:02:11. Always Latin digits so it reads the same in both languages. */
    fun duration(ms: Long): String {
        if (ms <= 0) return "—"
        val total = ms / 1000
        val hours = total / 3600
        val minutes = (total % 3600) / 60
        val seconds = total % 60
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    fun eta(lang: Lang, ms: Long): String {
        if (ms <= 0) return ""
        val total = ms / 1000
        return when {
            total < 60 -> Strings.t(lang, "common.seconds", total)
            total < 3600 -> Strings.t(lang, "common.minutes", total / 60, total % 60)
            else -> Strings.t(lang, "common.hours", total / 3600, (total % 3600) / 60)
        }
    }

    /**
     * Wraps a run in a Unicode LTR isolate. A file name or a "141.5 MB · 12:34"
     * line is a Latin-and-digits unit sitting inside an Arabic paragraph; without
     * the isolate the bidi algorithm reorders its pieces and the line reads
     * backwards. The isolate makes the whole thing one unit in either direction.
     */
    fun ltrIsolate(text: String): String = "\u2066$text\u2069"

    fun fileName(file: File?): String = file?.name ?: ""

    fun shortPath(file: File?): String {
        val path = file?.absolutePath ?: return ""
        val home = System.getProperty("user.home").orEmpty()
        return if (home.isNotEmpty() && path.startsWith(home)) "~" + path.removePrefix(home) else path
    }
}
