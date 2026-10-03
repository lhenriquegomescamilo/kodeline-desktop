package io.kodeline.ui.desktop.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Commit
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.RateReview
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.outlined.Commit
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.RateReview
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.ui.graphics.vector.ImageVector
import io.kodeline.ui.presentation.navigation.Destination

// Each destination's icon in the rail: outlined, filled when selected.
val Destination.outlined: ImageVector get() = when (this) {
    Destination.Overview -> Icons.Outlined.Dashboard
    Destination.Code -> Icons.Outlined.Commit
    Destination.Tickets -> Icons.Outlined.TaskAlt
    Destination.Velocity -> Icons.Outlined.Speed
    Destination.Reviews -> Icons.Outlined.RateReview
    Destination.Network -> Icons.Outlined.Hub
    Destination.Settings -> Icons.Outlined.Settings
}

val Destination.filled: ImageVector get() = when (this) {
    Destination.Overview -> Icons.Filled.Dashboard
    Destination.Code -> Icons.Filled.Commit
    Destination.Tickets -> Icons.Filled.TaskAlt
    Destination.Velocity -> Icons.Filled.Speed
    Destination.Reviews -> Icons.Filled.RateReview
    Destination.Network -> Icons.Filled.Hub
    Destination.Settings -> Icons.Filled.Settings
}
