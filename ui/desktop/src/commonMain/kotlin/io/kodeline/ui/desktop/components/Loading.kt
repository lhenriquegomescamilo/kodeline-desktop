package io.kodeline.ui.desktop.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// Material 3 guidance: the loading indicator is for short waits with no measurable progress,
// in a contained space (a button, a screen loading its data); progress indicators are for
// longer, system-driven work such as a sync, determinate as soon as progress is known.

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ShortWait(size: Dp = 24.dp, color: Color = LocalContentColor.current) {
    LoadingIndicator(Modifier.size(size), color = color)
}

// A sync: indeterminate until the first source finishes, then the fraction of sources done.
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SyncProgressBar(progress: Float?, modifier: Modifier = Modifier.fillMaxWidth()) {
    if (progress == null) LinearWavyProgressIndicator(modifier) else LinearWavyProgressIndicator(progress = { progress }, modifier = modifier)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SyncProgressCircle(progress: Float?, size: Dp = 24.dp, color: Color = MaterialTheme.colorScheme.onPrimaryContainer) {
    if (progress == null) CircularWavyProgressIndicator(Modifier.size(size), color = color)
    else CircularWavyProgressIndicator(progress = { progress }, modifier = Modifier.size(size), color = color)
}
