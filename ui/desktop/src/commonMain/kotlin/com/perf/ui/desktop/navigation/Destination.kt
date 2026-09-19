package com.perf.ui.desktop.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Commit
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.RateReview
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.outlined.Commit
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.RateReview
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.ui.graphics.vector.ImageVector
import com.perf.ui.desktop.Strings

enum class Destination(val label: String, val outlined: ImageVector, val filled: ImageVector) {
    Overview(Strings.navOverview, Icons.Outlined.Dashboard, Icons.Filled.Dashboard),
    Code(Strings.navCode, Icons.Outlined.Commit, Icons.Filled.Commit),
    Tickets(Strings.navTickets, Icons.Outlined.TaskAlt, Icons.Filled.TaskAlt),
    Velocity(Strings.navVelocity, Icons.Outlined.Speed, Icons.Filled.Speed),
    Reviews(Strings.navReviews, Icons.Outlined.RateReview, Icons.Filled.RateReview),
    Settings(Strings.navSettings, Icons.Outlined.Settings, Icons.Filled.Settings),
}
