package com.lagradost.cloudstream4.ui

import java.io.File
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

/** The plain system file picker, which is all a desktop app needs for a file or a folder. */
object FileDialogs {
    private val video = listOf("mp4", "mkv", "webm", "avi", "mov", "m4v", "ts", "mpg", "mpeg", "flv", "wmv", "m2ts")
    private val subtitle = listOf("srt", "ass", "ssa", "vtt", "sub", "sup")

    /** Anything the player can open as a video, from anywhere on the disk. */
    fun openVideo(title: String = "Open a video"): File? = pick(title, video, "Video files")

    /** A subtitle file that did not come from the stream. */
    fun openSubtitle(title: String = "Open a subtitle"): File? = pick(title, subtitle, "Subtitle files")

    fun openFile(title: String, extension: String? = null, description: String = "Files"): File? =
        pick(title, listOfNotNull(extension), description)

    private fun pick(title: String, extensions: List<String>, description: String): File? {
        val chooser = JFileChooser().apply {
            dialogTitle = title
            fileSelectionMode = JFileChooser.FILES_ONLY
            if (extensions.isNotEmpty()) {
                fileFilter = FileNameExtensionFilter(description, *extensions.toTypedArray())
            }
        }

        return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
    }

    fun saveFile(
        title: String,
        suggestedName: String,
        extension: String? = null,
        description: String = "Files",
    ): File? {
        val chooser = JFileChooser().apply {
            dialogTitle = title
            selectedFile = File(suggestedName)
            if (extension != null) fileFilter = FileNameExtensionFilter(description, extension)
        }

        if (chooser.showSaveDialog(null) != JFileChooser.APPROVE_OPTION) return null

        val picked = chooser.selectedFile
        return if (extension != null && !picked.name.endsWith(".$extension", ignoreCase = true)) {
            File(picked.parentFile, "${picked.name}.$extension")
        } else {
            picked
        }
    }
}
