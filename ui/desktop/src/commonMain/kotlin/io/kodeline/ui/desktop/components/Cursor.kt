package io.kodeline.ui.desktop.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon

// Every element that acts on click shows the hand cursor, so the affordance is visible before clicking.
fun Modifier.actionCursor(): Modifier = pointerHoverIcon(PointerIcon.Hand)
