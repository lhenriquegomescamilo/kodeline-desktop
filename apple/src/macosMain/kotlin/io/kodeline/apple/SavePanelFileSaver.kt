package io.kodeline.apple

import io.kodeline.ui.presentation.FileSaver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.AppKit.NSModalResponseOK
import platform.AppKit.NSSavePanel
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.writeToURL

// The system's save dialog; false when the user cancels or the file cannot be written.
class SavePanelFileSaver : FileSaver {
    override suspend fun save(suggestedName: String, content: String): Boolean = withContext(Dispatchers.Main) {
        val panel = NSSavePanel.savePanel().apply { nameFieldStringValue = suggestedName }
        val url = panel.URL.takeIf { panel.runModal() == NSModalResponseOK } ?: return@withContext false
        @Suppress("CAST_NEVER_SUCCEEDS")
        (content as NSString).writeToURL(url, atomically = true, encoding = NSUTF8StringEncoding, error = null)
    }
}
