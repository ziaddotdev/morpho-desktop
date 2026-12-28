package app.morpho.core

import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URI

/**
 * Fonts for subtitle burning, on Windows.
 *
 * Two things have to be true for a chosen font to render:
 *  1. the file must sit in a directory libass can read, passed as `fontsdir`, and
 *  2. the ASS style must name the family exactly as fontconfig exposes it,
 *     because the file name is not the family name.
 *
 * Point 2 is why [FontFile.family] exists separately from the display name: the
 * Rubik variable font exposes "Rubik Light" as its default instance, and asking
 * libass for "Rubik" silently falls back to DejaVu. Measured on Android, same
 * libass here.
 *
 * Windows has no fontconfig configuration for a bundled FFmpeg either, so one is
 * written at runtime; without it the burn produces no subtitles at all.
 */
data class FontFile(
    val file: File,
    val display: String,
    val family: String,
    val origin: Origin,
) {
    enum class Origin { BUNDLED, DOWNLOADED, IMPORTED }
}

data class BundledFont(val asset: String, val display: String, val family: String)

/** A Google Fonts entry: name, download URL and licence, resolved at build time. */
data class CatalogueFont(
    val slug: String,
    val family: String,
    val file: String,
    val bytes: Long,
    val url: String,
    val licence: String,
)

object Fonts {

    private val EXTENSIONS = setOf("ttf", "otf", "ttc", "otc")

    /** Verified one by one on Android: Arabic coverage, GSUB arab, family name libass resolves. */
    val bundled = listOf(
        BundledFont("NotoNaskhArabic.ttf", "Noto Naskh Arabic", "Noto Naskh Arabic"),
        BundledFont("Amiri-Regular.ttf", "Amiri", "Amiri"),
        BundledFont("Cairo.ttf", "Cairo", "Cairo"),
        BundledFont("Tajawal-Regular.ttf", "Tajawal", "Tajawal"),
        BundledFont("Almarai-Regular.ttf", "Almarai", "Almarai"),
        BundledFont("Changa.ttf", "Changa", "Changa"),
        BundledFont("ReadexPro.ttf", "Readex Pro", "Readex Pro"),
        BundledFont("IBMPlexSansArabic-Regular.ttf", "IBM Plex Sans Arabic", "IBM Plex Sans Arabic"),
        BundledFont("Rubik.ttf", "Rubik", "Rubik Light"),
        BundledFont("NotoKufiArabic.ttf", "Noto Kufi Arabic", "Noto Kufi Arabic"),
    )

    fun fontDir(): File = AppPaths.fontsDir

    /** Copies the bundled OFL fonts out of the jar once. Works with no network. */
    fun ensureBundled() {
        val dir = fontDir()
        dir.mkdirs()
        bundled.forEach { font ->
            val target = File(dir, font.asset)
            if (!target.exists() || target.length() == 0L) {
                val stream = Fonts::class.java.classLoader.getResourceAsStream("assets/${font.asset}")
                    ?: run {
                        Log.e("fonts", "bundled font missing from the jar: ${font.asset}")
                        return@forEach
                    }
                stream.use { input -> target.outputStream().use { output -> input.copyTo(output) } }
            }
        }
    }

    fun import(file: File): FontFile {
        val dir = fontDir()
        dir.mkdirs()
        val target = File(dir, file.name)
        if (file.absolutePath != target.absolutePath) file.copyTo(target, overwrite = true)
        val family = familyNameOf(target) ?: error("this file has no font name table")
        return FontFile(target, family, family, FontFile.Origin.IMPORTED)
    }

    fun available(): List<FontFile> {
        ensureBundled()
        val bundledByFile = bundled.associateBy { it.asset }
        val downloadedNames = downloaded().map { it.file }.toSet()
        return fontDir().listFiles()
            ?.filter { it.isFile && it.extension.lowercase() in EXTENSIONS }
            ?.map { file ->
                val known = bundledByFile[file.name]
                when {
                    known != null -> FontFile(file, known.display, known.family, FontFile.Origin.BUNDLED)
                    else -> {
                        val family = familyNameOf(file) ?: file.nameWithoutExtension
                        val origin = if (file.name in downloadedNames) {
                            FontFile.Origin.DOWNLOADED
                        } else {
                            FontFile.Origin.IMPORTED
                        }
                        FontFile(file, family, family, origin)
                    }
                }
            }
            ?.sortedWith(compareBy({ it.origin.ordinal }, { it.display.lowercase() }))
            ?: emptyList()
    }

    fun byFamily(family: String): FontFile? = available().firstOrNull { it.family == family }

    // ------------------------------------------------------------------ catalogue

    private fun catalogueJson(): Json.Arr? = runCatching {
        val text = Fonts::class.java.classLoader.getResourceAsStream("assets/catalogue.json")
            ?.bufferedReader()?.use { it.readText() } ?: return null
        (Json.parse(text) as? Json.Obj)?.arr("fonts")
    }.getOrNull()

    fun catalogue(): List<CatalogueFont> {
        val array = catalogueJson() ?: return emptyList()
        return (0 until array.size).mapNotNull { i ->
            val o = array.obj(i) ?: return@mapNotNull null
            CatalogueFont(
                slug = o.str("slug") ?: return@mapNotNull null,
                family = o.str("family") ?: return@mapNotNull null,
                file = o.str("file") ?: return@mapNotNull null,
                bytes = o.long("bytes") ?: 0L,
                url = o.str("url") ?: return@mapNotNull null,
                licence = o.str("licence").orEmpty(),
            )
        }
    }

    fun search(query: String): List<CatalogueFont> {
        val all = catalogue()
        if (query.isBlank()) return all
        val q = query.trim().lowercase()
        return all.filter { it.family.lowercase().contains(q) || it.slug.contains(q) }
    }

    private fun downloadedFile(): File = File(AppPaths.dataDir, "downloaded-fonts.json")

    private fun downloaded(): List<CatalogueFont> {
        val json = downloadedFile()
        if (!json.exists()) return emptyList()
        return runCatching {
            val array = (Json.parse(json.readText()) as? Json.Obj)?.arr("fonts") ?: return emptyList()
            (0 until array.size).mapNotNull { i ->
                val o = array.obj(i) ?: return@mapNotNull null
                CatalogueFont(
                    slug = o.str("slug").orEmpty(),
                    family = o.str("family").orEmpty(),
                    file = o.str("file").orEmpty(),
                    bytes = o.long("bytes") ?: 0L,
                    url = o.str("url").orEmpty(),
                    licence = o.str("licence").orEmpty(),
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun rememberDownload(font: CatalogueFont) {
        val list = downloaded().filterNot { it.slug == font.slug } + font
        val text = buildString {
            append("{\"fonts\":[")
            list.forEachIndexed { index, f ->
                if (index > 0) append(',')
                append("{\"slug\":").append(quote(f.slug))
                append(",\"family\":").append(quote(f.family))
                append(",\"file\":").append(quote(f.file))
                append(",\"bytes\":").append(f.bytes)
                append(",\"url\":").append(quote(f.url))
                append(",\"licence\":").append(quote(f.licence))
                append('}')
            }
            append("]}")
        }
        downloadedFile().writeText(text)
    }

    private fun quote(value: String): String =
        "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    fun isDownloaded(font: CatalogueFont): Boolean =
        downloaded().any { it.slug == font.slug } && File(fontDir(), font.file).exists()

    /**
     * Downloads one font because the user asked for it. Nothing is prefetched.
     * The file is checked for a usable name table before it is kept, so a broken
     * download cannot quietly turn into a fallback face.
     */
    fun download(font: CatalogueFont): FontFile {
        val dir = fontDir().apply { mkdirs() }
        val target = File(dir, font.file)
        val temp = File(dir, "${font.file}.part")
        val connection = (URI.create(font.url).toURL().openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "morpho-desktop")
        }
        try {
            if (connection.responseCode !in 200..299) error("server answered ${connection.responseCode}")
            connection.inputStream.use { input ->
                temp.outputStream().use { output -> input.copyTo(output) }
            }
            if (temp.length() == 0L) error("empty download")
            val family = familyNameOf(temp) ?: error("downloaded file is not a font")
            if (!temp.renameTo(target)) error("could not store the font")
            rememberDownload(font)
            return FontFile(target, font.family, family, FontFile.Origin.DOWNLOADED)
        } finally {
            temp.delete()
            connection.disconnect()
        }
    }

    // ------------------------------------------------------------------ fontconfig

    /**
     * A fontconfig file for the bundled FFmpeg. Without one, libass finds no
     * fonts at all on a machine that has no fontconfig setup, and the burn
     * succeeds with no subtitles on the picture.
     */
    fun fontconfigFile(): File {
        val dir = File(AppPaths.dataDir, "fontconfig").apply { mkdirs() }
        val cache = File(AppPaths.dataDir, "fontconfig-cache").apply { mkdirs() }
        val file = File(dir, "fonts.conf")
        val systemDirs = listOf(
            System.getenv("WINDIR")?.let { "$it/Fonts" },
            "C:/Windows/Fonts",
            "/usr/share/fonts",
            "/usr/local/share/fonts",
            System.getProperty("user.home")?.let { "$it/.fonts" },
        ).filterNotNull().filter { File(it).isDirectory }
        val dirs = (listOf(fontDir().absolutePath) + systemDirs)
            .joinToString("\n") { "  <dir>${it.replace("\\", "/")}</dir>" }
        val xml = """
            <?xml version="1.0"?>
            <!DOCTYPE fontconfig SYSTEM "fonts.dtd">
            <fontconfig>
            $dirs
              <cachedir>${cache.absolutePath.replace("\\", "/")}</cachedir>
              <config></config>
            </fontconfig>
        """.trimIndent()
        if (!file.exists() || file.readText() != xml) file.writeText(xml)
        return file
    }

    // ------------------------------------------------------------------ name table

    fun familyNameOf(file: File): String? = runCatching {
        RandomAccessFile(file, "r").use { raf ->
            val base = if (readTag(raf, 0L) == "ttcf") {
                raf.seek(12)
                val count = readU32(raf)
                if (count <= 0) return@use null
                readU32(raf).toLong()
            } else 0L

            val tag = readTag(raf, base)
            if (tag != "\u0001\u0000\u0000\u0000" && tag != "OTTO" && tag != "true") return@use null

            raf.seek(base + 4)
            val numTables = readU16(raf)
            var nameOffset = -1L
            for (i in 0 until numTables) {
                raf.seek(base + 12 + i * 16L)
                val tableTag = readTag(raf, raf.filePointer)
                readU32(raf)
                val offset = readU32(raf).toLong()
                readU32(raf)
                if (tableTag == "name") { nameOffset = offset; break }
            }
            if (nameOffset < 0) return@use null

            raf.seek(nameOffset + 2)
            val count = readU16(raf)
            val stringOffset = readU16(raf)
            var best: String? = null
            var bestScore = -1
            for (i in 0 until count) {
                raf.seek(nameOffset + 6 + i * 12L)
                val platform = readU16(raf)
                val encoding = readU16(raf)
                val language = readU16(raf)
                val nameId = readU16(raf)
                val length = readU16(raf)
                val offset = readU16(raf)
                if (nameId != 1 && nameId != 16) continue
                val score = (if (nameId == 16) 10 else 0) + (if (platform == 3) 4 else 0) +
                    (if (language == 0x409) 2 else 0) + (if (encoding == 1) 1 else 0)
                if (score <= bestScore) continue
                raf.seek(nameOffset + stringOffset + offset)
                val bytes = ByteArray(length)
                raf.readFully(bytes)
                val value = if (platform == 3 || platform == 0) {
                    String(bytes, Charsets.UTF_16BE)
                } else {
                    String(bytes, Charsets.ISO_8859_1)
                }.replace("\u0000", "").trim()
                if (value.isNotEmpty()) { best = value; bestScore = score }
            }
            best
        }
    }.getOrNull()

    private fun readTag(raf: RandomAccessFile, at: Long): String {
        raf.seek(at)
        val b = ByteArray(4)
        raf.readFully(b)
        return String(b, Charsets.ISO_8859_1)
    }

    private fun readU16(raf: RandomAccessFile): Int {
        val b = ByteArray(2); raf.readFully(b)
        return ((b[0].toInt() and 0xFF) shl 8) or (b[1].toInt() and 0xFF)
    }

    private fun readU32(raf: RandomAccessFile): Int {
        val b = ByteArray(4); raf.readFully(b)
        return ((b[0].toInt() and 0xFF) shl 24) or ((b[1].toInt() and 0xFF) shl 16) or
            ((b[2].toInt() and 0xFF) shl 8) or (b[3].toInt() and 0xFF)
    }
}
