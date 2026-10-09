package io.kodeline.apple

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import io.kodeline.domain.model.Appearance
import kotlinx.cinterop.CFunction
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.invoke
import kotlinx.cinterop.reinterpret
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
import platform.posix.RTLD_LAZY
import platform.posix.dlopen
import platform.posix.dlsym

// The window's glass: a transparent window, the title bar drawn over the content, and the window
// server blurring what is behind it. Compose has no transparent window on macOS, but its Metal layer
// is not opaque: whatever the UI leaves translucent (`glass` in :ui:desktop) shows the blur behind.
// The blur radius is CGSSetWindowBackgroundBlurRadius, private (as in iTerm2 and kitty): looked up at
// run time, and without it the window falls back to an NSVisualEffectView, whose blur is fixed.
// Idempotent.
object Translucency {
    // The radius at blur 100: the system's materials blur about 30.
    private const val MAX_BLUR_RADIUS = 64

    private val coreGraphics = dlopen("/System/Library/Frameworks/CoreGraphics.framework/CoreGraphics", RTLD_LAZY)
    private val connection = coreGraphics?.let { dlsym(it, "CGSMainConnectionID") }?.reinterpret<CFunction<() -> Int>>()
    private val setBlurRadius = coreGraphics?.let { dlsym(it, "CGSSetWindowBackgroundBlurRadius") }?.reinterpret<CFunction<(Int, Int, Int) -> Int>>()

    // Whether the blur level does anything: false on a macOS without the private call.
    val blurAdjustable: Boolean get() = connection != null && setBlurRadius != null

    fun apply(window: NSWindow, enabled: Boolean) {
        val container = window.contentView?.takeIf { it.identifier == CONTAINER } ?: wrap(window)
        window.opaque = !enabled
        window.backgroundColor = if (enabled) NSColor.clearColor else NSColor.windowBackgroundColor
        window.titlebarAppearsTransparent = enabled
        window.titleVisibility = if (enabled) NSWindowTitleHidden else NSWindowTitleVisible
        window.styleMask = if (enabled) window.styleMask or NSWindowStyleMaskFullSizeContentView else window.styleMask and NSWindowStyleMaskFullSizeContentView.inv()
        (container as? NSVisualEffectView)?.state = if (enabled) NSVisualEffectState.NSVisualEffectStateFollowsWindowActiveState else NSVisualEffectState.NSVisualEffectStateInactive
    }

    // level: 0–100, the share of MAX_BLUR_RADIUS; 0 with the glass off. Does nothing in the fallback.
    fun blur(window: NSWindow, level: Int) {
        val connection = connection ?: return
        setBlurRadius?.invoke(connection(), window.windowNumber.toInt(), level.coerceIn(0, 100) * MAX_BLUR_RADIUS / 100)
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

    // The Compose view goes inside a container that fills the window: resized as a subview, it tells
    // Skiko its new size when the title bar moves over it (as the window's content view, it does not).
    // Without the private call, the container is the fallback's NSVisualEffectView.
    private fun wrap(window: NSWindow): NSView {
        val compose = window.contentView as NSView
        val container = if (blurAdjustable) NSView(compose.frame) else NSVisualEffectView(compose.frame).apply {
            material = NSVisualEffectMaterialSidebar
            blendingMode = NSVisualEffectBlendingMode.NSVisualEffectBlendingModeBehindWindow
        }
        container.identifier = CONTAINER
        container.autoresizingMask = NSViewWidthSizable or NSViewHeightSizable
        window.contentView = container
        container.addSubview(compose)
        compose.autoresizingMask = NSViewWidthSizable or NSViewHeightSizable
        compose.frame = container.bounds
        window.makeFirstResponder(compose)
        return container
    }

    private const val CONTAINER = "io.kodeline.glass"
}
