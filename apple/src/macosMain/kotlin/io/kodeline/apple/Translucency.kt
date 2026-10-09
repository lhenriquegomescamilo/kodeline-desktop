package io.kodeline.apple

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import io.kodeline.domain.model.Appearance
import platform.AppKit.NSAppearance
import platform.AppKit.NSAppearanceNameAqua
import platform.AppKit.NSAppearanceNameDarkAqua
import platform.AppKit.NSColor
import platform.AppKit.NSView
import platform.AppKit.NSViewHeightSizable
import platform.AppKit.NSViewWidthSizable
import platform.AppKit.NSVisualEffectBlendingMode
import platform.AppKit.NSVisualEffectMaterialSidebar
import platform.AppKit.NSVisualEffectState
import platform.AppKit.NSVisualEffectView
import platform.AppKit.NSWindow
import platform.AppKit.NSWindowStyleMaskFullSizeContentView
import platform.AppKit.NSWindowTitleHidden
import platform.AppKit.NSWindowTitleVisible
import platform.AppKit.NSWorkspace
import platform.AppKit.NSWorkspaceAccessibilityDisplayOptionsDidChangeNotification
import platform.AppKit.accessibilityDisplayShouldReduceTransparency
import platform.Foundation.NSOperationQueue

// The window's glass, as in Finder and Mail: an NSVisualEffectView behind the Compose view, the title
// bar drawn over the content. Compose has no transparent window on macOS, but its Metal layer is not
// opaque: whatever the UI clears (BlendMode.Clear, `glass` in :ui:desktop) shows the blur behind.
// Idempotent: the first call puts the effect view under the Compose view, the next only switch it.
object Translucency {
    fun apply(window: NSWindow, enabled: Boolean) {
        val effect = window.contentView as? NSVisualEffectView ?: wrap(window)
        effect.state = if (enabled) NSVisualEffectState.NSVisualEffectStateFollowsWindowActiveState else NSVisualEffectState.NSVisualEffectStateInactive
        window.opaque = !enabled
        window.backgroundColor = if (enabled) NSColor.clearColor else NSColor.windowBackgroundColor
        window.titlebarAppearsTransparent = enabled
        window.titleVisibility = if (enabled) NSWindowTitleHidden else NSWindowTitleVisible
        window.styleMask = if (enabled) window.styleMask or NSWindowStyleMaskFullSizeContentView else window.styleMask and NSWindowStyleMaskFullSizeContentView.inv()
    }

    // The glass and the title bar follow the app's appearance, not only the system's.
    fun appearance(window: NSWindow, appearance: Appearance) {
        window.appearance = when (appearance) {
            Appearance.System -> null
            Appearance.Light -> NSAppearance.appearanceNamed(NSAppearanceNameAqua)
            Appearance.Dark -> NSAppearance.appearanceNamed(NSAppearanceNameDarkAqua)
        }
    }

    // System Settings → Accessibility → Display → Reduce transparency, followed while the app runs.
    @Composable
    fun reduced(): State<Boolean> {
        val workspace = NSWorkspace.sharedWorkspace
        return produceState(workspace.accessibilityDisplayShouldReduceTransparency) {
            val center = workspace.notificationCenter
            val observer = center.addObserverForName(NSWorkspaceAccessibilityDisplayOptionsDidChangeNotification, null, NSOperationQueue.mainQueue) {
                value = workspace.accessibilityDisplayShouldReduceTransparency
            }
            awaitDispose { center.removeObserver(observer) }
        }
    }

    private fun wrap(window: NSWindow): NSVisualEffectView {
        val compose = window.contentView as NSView
        val effect = NSVisualEffectView(compose.frame).apply {
            material = NSVisualEffectMaterialSidebar
            blendingMode = NSVisualEffectBlendingMode.NSVisualEffectBlendingModeBehindWindow
            autoresizingMask = NSViewWidthSizable or NSViewHeightSizable
        }
        window.contentView = effect
        effect.addSubview(compose)
        compose.autoresizingMask = NSViewWidthSizable or NSViewHeightSizable
        compose.frame = effect.bounds
        window.makeFirstResponder(compose)
        return effect
    }
}
