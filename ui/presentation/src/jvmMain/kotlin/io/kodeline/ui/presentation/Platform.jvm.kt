package io.kodeline.ui.presentation

import java.util.Locale

actual fun systemLanguage(): String = Locale.getDefault().language
