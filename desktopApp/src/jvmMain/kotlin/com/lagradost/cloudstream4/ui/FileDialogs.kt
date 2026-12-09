package com.lagradost.cloudstream4.ui

import java.io.File
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

/** The plain system file picker, which is all a desktop app needs for a file or a folder. */
object FileDialogs {
    fun openFile(title: String, extension: String? = null, description: String = "Files"): File? {
        val chooser = JFileChooser().apply {
            dialogTitle = title
            fileSelectionMode = JFileChooser.FILES_ONLY
            if (extension != null) fileFilter = FileNameExtensionFilter(description, extension)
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
