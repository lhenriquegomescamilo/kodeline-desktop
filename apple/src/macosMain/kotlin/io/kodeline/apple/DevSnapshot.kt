package io.kodeline.apple

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import io.kodeline.domain.model.SprintState
import io.kodeline.ui.presentation.UiViewModels
import io.kodeline.ui.presentation.navigation.Destination
import kotlin.time.Duration.Companion.seconds
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGImageRef
import platform.CoreGraphics.CGWindowListCreateImage
import platform.CoreGraphics.kCGWindowListOptionIncludingWindow
import platform.CoreGraphics.kCGWindowListOptionOnScreenBelowWindow
import kotlinx.coroutines.delay
import platform.AppKit.NSApp
import platform.AppKit.NSBitmapImageFileType
import platform.AppKit.NSBitmapImageRep
import platform.AppKit.NSWindow
import platform.AppKit.representationUsingType
import platform.AppKit.NSBackingStoreBuffered
import platform.AppKit.NSImage
import platform.AppKit.NSImageScaleAxesIndependently
import platform.AppKit.NSImageView
import platform.AppKit.NSScreen
import platform.AppKit.NSWindowBelow
import platform.AppKit.NSWindowStyleMaskBorderless
import platform.Foundation.NSMakeRect
import platform.Foundation.NSMakeSize
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.kCGWindowImageDefault
import platform.Foundation.NSProcessInfo
import platform.Foundation.writeToFile

// Development only: KODELINE_SNAPSHOT=<dir> opens each destination in turn, writes the window, over
// a system desktop picture, as <dir>/<destination>.png and quits. With KODELINE_SNAPSHOT_SPRINTS=<n>,
// the n latest sprints are selected first, as the sprint picker does; with
// KODELINE_SNAPSHOT_HEIGHT=<points>, the window is that tall.
object DevSnapshot {
    @Composable
    fun runIfAsked(ui: UiViewModels) {
        val dir = NSProcessInfo.processInfo.environment["KODELINE_SNAPSHOT"] as String? ?: return
        val sprints = (NSProcessInfo.processInfo.environment["KODELINE_SNAPSHOT_SPRINTS"] as String?)?.toIntOrNull()
        val height = (NSProcessInfo.processInfo.environment["KODELINE_SNAPSHOT_HEIGHT"] as String?)?.toDoubleOrNull()
        LaunchedEffect(Unit) {
            delay(3.seconds)
            if (sprints != null) {
                ui.shell.select(ui.shell.sprints.value.filter { it.state != SprintState.Planned }.take(sprints).map { it.id }.toSet())
                delay(2.seconds)
            }
            val window = NSApp?.windows?.firstOrNull() as NSWindow? ?: return@LaunchedEffect
            if (height != null) {
                window.setContentSize(NSMakeSize(window.frame.useContents { size.width }, height))
                delay(1.seconds)
            }
            backdrop(window)
            for (destination in Destination.entries) {
                ui.shell.navigate(destination)
                delay(2.seconds)
                val image = overBackdrop(window)
                NSBitmapImageRep(cGImage = image)
                    .representationUsingType(NSBitmapImageFileType.NSBitmapImageFileTypePNG, properties = emptyMap<Any?, Any?>())
                    ?.writeToFile("$dir/${destination.name.lowercase()}.png", atomically = true)
            }
            NSApp?.terminate(null)
        }
    }

    // The window over a fixed picture, as its glass would show the desktop: a borderless window right
    // behind it, opaque and as large, so the capture of what is on screen there has nothing else (no
    // other app's windows, the same in every run). The frame goes to the screen's top-left coordinates.
    private fun overBackdrop(window: NSWindow): CGImageRef? {
        val rect = window.frame.useContents {
            val screenHeight = NSScreen.screens.firstOrNull()?.let { (it as NSScreen).frame.useContents { size.height } } ?: 0.0
            CGRectMake(origin.x, screenHeight - origin.y - size.height, size.width, size.height)
        }
        return CGWindowListCreateImage(rect, kCGWindowListOptionOnScreenBelowWindow or kCGWindowListOptionIncludingWindow, window.windowNumber.toUInt(), kCGWindowImageDefault)
    }

    private fun backdrop(window: NSWindow) {
        val image = NSImage(contentsOfFile = "/System/Library/Desktop Pictures/Sonoma.heic")
        val size = window.frame.useContents { size.width to size.height }
        NSWindow(window.frame, NSWindowStyleMaskBorderless, NSBackingStoreBuffered, false).apply {
            releasedWhenClosed = false
            contentView = NSImageView(NSMakeRect(0.0, 0.0, size.first, size.second)).apply {
                this.image = image
                imageScaling = NSImageScaleAxesIndependently
            }
            orderWindow(NSWindowBelow, relativeTo = window.windowNumber)
        }
    }
}
