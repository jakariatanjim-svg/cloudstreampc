package com.lagradost.cloudstream4

import java.io.File

/**
 * Every writable location sits inside the folder the app was installed to, so a
 * portable install carries its settings, cache and downloads with it and never
 * writes to the user profile.
 */
object AppPaths {
    val installDir: File by lazy { resolveInstallDir() }

    val dataDir = File(installDir, "data")
    val tempDir = File(dataDir, "temp")
    val cacheDir = File(dataDir, "cache")
    val logsDir = File(dataDir, "logs")
    val downloadsDir = File(dataDir, "downloads")

    /**
     * Runs before the first library loads: Skiko and the players unpack native
     * code into java.io.tmpdir, which has to point at our own folder by then.
     */
    fun prepare() {
        listOf(dataDir, tempDir, cacheDir, logsDir, downloadsDir).forEach { it.mkdirs() }
        System.setProperty("java.io.tmpdir", tempDir.absolutePath)
    }

    private fun resolveInstallDir(): File {
        // jpackage tells the launcher where it lives; the process command is the
        // fallback for a plain jar run.
        val launcher = System.getProperty("jpackage.app-path")
            ?: ProcessHandle.current().info().command().orElse(null)

        val launcherFile = launcher?.let { runCatching { File(it).canonicalFile }.getOrNull() }

        return if (launcherFile != null && launcherFile.isFile && !isJvmBinary(launcherFile)) {
            launcherFile.parentFile ?: File(System.getProperty("user.dir"))
        } else {
            // Started through gradlew run, where the command is java.exe, so the
            // working directory is the only sane place for a dev data folder.
            File(System.getProperty("user.dir"))
        }
    }

    private fun isJvmBinary(file: File): Boolean {
        val name = file.nameWithoutExtension
        return name.equals("java", ignoreCase = true) || name.equals("javaw", ignoreCase = true)
    }
}
