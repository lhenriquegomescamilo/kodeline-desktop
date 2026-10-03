package io.kodeline.app

import io.kodeline.ui.presentation.FileSaver
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.withContext

// Native save dialog; returns false when the user cancels.
class AwtFileSaver : FileSaver {
    override suspend fun save(suggestedName: String, content: String): Boolean {
        val target = withContext(Dispatchers.Swing) {
            val dialog = FileDialog(null as Frame?, suggestedName, FileDialog.SAVE).apply { file = suggestedName; isVisible = true }
            dialog.directory?.let { dir -> dialog.file?.let { File(dir, it) } }
        } ?: return false
        withContext(Dispatchers.IO) { target.writeText(content) }
        return true
    }
}
