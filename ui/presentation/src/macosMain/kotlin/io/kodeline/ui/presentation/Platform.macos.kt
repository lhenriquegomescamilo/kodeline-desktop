package io.kodeline.ui.presentation

import platform.Foundation.NSLocale
import platform.Foundation.preferredLanguages

// The first of the user's preferred languages (System Settings → Language & Region).
actual fun systemLanguage(): String = NSLocale.preferredLanguages.firstOrNull()?.toString().orEmpty()
