plugins {
    kotlin("jvm") version "2.2.20"
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.20"
    id("org.jetbrains.compose") version "1.13.0"
}

group = "app.morpho"
version = "0.1.1"

val skikoVersion = providers.gradleProperty("skiko.version").getOrElse("0.8.18")

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(compose.desktop.common)
    implementation(compose.foundation)
    implementation("org.jetbrains.compose.material3:material3:1.13.0")
    implementation("org.jetbrains.compose.material:material-icons-extended:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")
    implementation("org.jetbrains.skiko:skiko-awt-runtime-linux-x64:$skikoVersion")
    implementation("org.jetbrains.skiko:skiko-awt-runtime-windows-x64:$skikoVersion")

    testImplementation("org.junit.jupiter:junit-jupiter:5.11.3")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
    testLogging { events("passed", "failed", "skipped") }
}

compose.desktop {
    application {
        mainClass = "app.morpho.MainKt"

        nativeDistributions {
            packageName = "Morpho"
            packageVersion = "0.1.0"
            description = "Morpho - media converter with subtitle burning"
            vendor = "Morpho"
            windows {
                iconFile.set(project.file("packaging/icon.ico"))
                menu = false
                shortcut = true
                perUserInstall = true
                // Fixed so an MSI upgrade replaces the old install instead of
                // sitting next to it.
                upgradeUuid = "6b1f2c4e-7a3d-4f0b-9c85-2d4e6a8b1c30"
            }
            linux {
                iconFile.set(project.file("packaging/icon.png"))
            }
            modules(
                "java.net.http",
                "java.desktop",
                "java.logging",
                "java.prefs",
                "java.naming",
                "java.management",
                "jdk.crypto.ec",
            )
        }
    }
}

// Renders the UI offscreen to PNG files. Used to check the screens without a
// display, and to keep a picture of each state in the repo.
tasks.register<JavaExec>("shots") {
    group = "verification"
    description = "Render the UI states to PNGs (no window, no display)"
    mainClass.set("app.morpho.MainKt")
    classpath = sourceSets.main.get().runtimeClasspath
    systemProperty("skiko.renderApi", "SOFTWARE")
    systemProperty("java.awt.headless", "true")
    args = listOf("--shots", providers.gradleProperty("out").getOrElse("shots"))
}

// The in-app updater replaces the app folder from the release zip, and it needs
// to know the jar it is looking at by a fixed name, not jpackage's
// morpho-desktop-<version>-<hash>.jar. Both the zip and the MSI are produced
// from this one image, so the rename happens here.
val appImageVersion = version.toString()
val mainJarName = "morpho.jar"

fun renameMainJar(image: File) {
    val appDir = listOf(image.resolve("app"), image.resolve("lib/app"))
        .firstOrNull { it.isDirectory } ?: return
    val cfg = appDir.listFiles()?.filter { it.isFile && it.name == "Morpho.cfg" }?.firstOrNull() ?: return
    val jar = appDir.listFiles()?.filter {
        it.isFile && it.name.endsWith(".jar") && it.name != mainJarName && it.name.startsWith("morpho")
    }?.singleOrNull() ?: return
    val target = appDir.resolve(mainJarName)
    if (target.exists()) target.delete()
    if (!jar.renameTo(target)) return
    cfg.writeText(cfg.readText().replace(jar.name, mainJarName))
}

gradle.projectsEvaluated {
    tasks.findByName("createDistributable")?.doLast {
        val image = layout.buildDirectory.dir("compose/binaries/main/app/Morpho").get().asFile
        if (image.isDirectory) {
            image.resolve("VERSION").writeText(appImageVersion)
            renameMainJar(image)
            // A jpackage image has no java.exe/javaw.exe launcher: Morpho.exe
            // loads jvm.dll itself. The updater's staged-tree check looks for the
            // runtime, not for a launcher, so nothing is faked here.
        }
    }
}
