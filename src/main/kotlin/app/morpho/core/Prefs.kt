package app.morpho.core

import java.io.File
import java.util.Properties

/**
 * The three settings that belong to the app rather than to one conversion, plus
 * the output folder and the language. Kept in a plain properties file under
 * %LOCALAPPDATA%\Morpho so an update or a reinstall cannot take them with it.
 */
object Prefs {

    private const val KEY_LANGUAGE = "language"          // "system" | "en" | "ar"
    private const val KEY_CONTAINER = "default_container"
    private const val KEY_FONT = "default_font"
    private const val KEY_OUTPUT_DIR = "output_dir"
    private const val KEY_ENGINE_VERSION = "engine_version"

    private var loaded: Properties? = null

    private fun props(): Properties {
        loaded?.let { return it }
        val properties = Properties()
        runCatching {
            if (AppPaths.prefsFile.isFile) {
                AppPaths.prefsFile.inputStream().use { properties.load(it) }
            }
        }
        loaded = properties
        return properties
    }

    private fun save() {
        runCatching {
            AppPaths.prefsFile.parentFile?.mkdirs()
            props().store(AppPaths.prefsFile.outputStream(), "morpho")
        }
    }

    private fun get(key: String): String? = props().getProperty(key)?.takeIf { it.isNotBlank() }

    private fun put(key: String, value: String?) {
        val properties = props()
        if (value == null) properties.remove(key) else properties.setProperty(key, value)
        save()
    }

    fun language(): String = get(KEY_LANGUAGE) ?: "system"

    fun setLanguage(value: String) = put(KEY_LANGUAGE, value)

    fun defaultContainer(): String? = get(KEY_CONTAINER)

    fun setDefaultContainer(id: String?) = put(KEY_CONTAINER, id)

    fun defaultFont(): String? = get(KEY_FONT)

    fun setDefaultFont(family: String?) = put(KEY_FONT, family)

    fun outputDir(): File? = get(KEY_OUTPUT_DIR)?.let { File(it) }?.takeIf { it.isDirectory }

    fun setOutputDir(dir: File?) = put(KEY_OUTPUT_DIR, dir?.absolutePath)

    fun engineVersion(): String? = get(KEY_ENGINE_VERSION)

    fun setEngineVersion(value: String?) = put(KEY_ENGINE_VERSION, value)

    /** Re-reads from disk; used after an external change or a language switch. */
    fun reload() {
        loaded = null
    }
}
