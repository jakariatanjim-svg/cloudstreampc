plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
}

// The release tag is the only source of truth; CI passes it in as -PappVersion=X.Y,
// so a local build keeps a placeholder instead of pretending to be a release.
val appVersion: String = (findProperty("appVersion") as String?) ?: "1.0"

kotlin {
    jvm {}
    sourceSets {
        jvmMain.dependencies {
            implementation(libs.bundles.compose)
            implementation(libs.bundles.coil)
            // The player talks to libmpv through JNA, no C toolchain on the build machine.
            implementation(libs.jna)
            // Reads the Dalvik bytecode inside a .cs3 and turns it into JVM classes.
            implementation(libs.dex2jar)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.coroutines.swing)
            implementation(libs.kotlinx.collections.immutable)
            implementation(libs.kotlinx.serialization.json)
            implementation(compose.desktop.currentOs) {
                // compose.desktop.currentOs imports the wrong material 2, so we exclude it
                exclude(group = "org.jetbrains.compose.material", module = "material")
            }
            implementation(project(":shared"))
            implementation(project(":library"))
        }
    }
}

// java.lang.System::load has been called by org.jetbrains.skiko.LibraryLoader in an unnamed module
tasks.withType<JavaExec> {
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    jvmArgs("--add-opens=java.desktop/sun.awt.windows=ALL-UNNAMED")
}

/**
 * Converts a phone extension and loads it, printing the providers it registered.
 * Used by the check workflow to prove the Dalvik translation works on a real file.
 */
tasks.register<JavaExec>("dexSmoke") {
    group = "verification"
    description = "Runs the extension conversion check."
    dependsOn("jvmTestClasses")
    mainClass.set("com.lagradost.cloudstream4.dextest.DexSmokeKt")
    classpath = files(
        layout.buildDirectory.dir("classes/kotlin/jvm/test"),
        layout.buildDirectory.dir("resources/jvmTest"),
        configurations.getByName("jvmTestRuntimeClasspath")
    )
    val urls = (findProperty("dexSmokeUrls") as String?).orEmpty()
    if (urls.isNotBlank()) args(urls)
}

compose.desktop {
    application {
        mainClass = "com.lagradost.cloudstream4.MainKt"

        // Baked into the packaged launcher, so the app can show the version it was built as.
        jvmArgs += listOf(
            "--enable-native-access=ALL-UNNAMED",
            // The video surface is the window handle behind a canvas, read through its peer.
            "--add-opens=java.desktop/sun.awt.windows=ALL-UNNAMED",
            "-Dcloudstream.version=$appVersion"
        )

        // The installer comes from Inno Setup, which wraps the app image produced by
        // createDistributable. That is what gives the user a drive to choose and keeps
        // every file of the app in one folder.
        nativeDistributions {
            // packageName decides the folder and the exe name inside the app image.
            packageName = "CloudStream"
            packageVersion = appVersion

            windows {
                iconFile.set(project.file("src/desktop-icons/icon-windows.ico"))
            }
        }
    }
}
