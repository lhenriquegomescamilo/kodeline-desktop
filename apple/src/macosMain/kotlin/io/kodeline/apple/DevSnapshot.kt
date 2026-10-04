package io.kodeline.apple

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import io.kodeline.domain.model.SprintState
import io.kodeline.ui.presentation.UiViewModels
import io.kodeline.ui.presentation.navigation.Destination
import kotlin.time.Duration.Companion.seconds
import kotlinx.cinterop.readValue
import kotlinx.coroutines.delay
import platform.AppKit.NSApp
import platform.AppKit.NSBitmapImageFileType
import platform.AppKit.NSBitmapImageRep
import platform.AppKit.NSWindow
import platform.AppKit.representationUsingType
import platform.CoreGraphics.CGRectNull
import platform.CoreGraphics.CGWindowListCreateImage
import platform.CoreGraphics.kCGWindowImageBoundsIgnoreFraming
import platform.CoreGraphics.kCGWindowListOptionIncludingWindow
import platform.Foundation.NSProcessInfo
import platform.Foundation.writeToFile

// Development only: KODELINE_SNAPSHOT=<dir> opens each destination in turn, writes the window as
// <dir>/<destination>.png and quits. The app's own window needs no screen recording rights. With
// KODELINE_SNAPSHOT_SPRINTS=<n>, the n latest sprints are selected first, as the sprint picker does.
object DevSnapshot {
    @Composable
    fun runIfAsked(ui: UiViewModels) {
        val dir = NSProcessInfo.processInfo.environment["KODELINE_SNAPSHOT"] as String? ?: return
        val sprints = (NSProcessInfo.processInfo.environment["KODELINE_SNAPSHOT_SPRINTS"] as String?)?.toIntOrNull()
        LaunchedEffect(Unit) {
            delay(3.seconds)
            if (sprints != null) {
                ui.shell.select(ui.shell.sprints.value.filter { it.state != SprintState.Planned }.take(sprints).map { it.id }.toSet())
                delay(2.seconds)
            }
            for (destination in Destination.entries) {
                ui.shell.navigate(destination)
                delay(2.seconds)
                val window = NSApp?.windows?.firstOrNull() as NSWindow? ?: continue
                val image = CGWindowListCreateImage(CGRectNull.readValue(), kCGWindowListOptionIncludingWindow, window.windowNumber.toUInt(), kCGWindowImageBoundsIgnoreFraming)
                NSBitmapImageRep(cGImage = image)
                    .representationUsingType(NSBitmapImageFileType.NSBitmapImageFileTypePNG, properties = emptyMap<Any?, Any?>())
                    ?.writeToFile("$dir/${destination.name.lowercase()}.png", atomically = true)
            }
            NSApp?.terminate(null)
        }
    }
}
