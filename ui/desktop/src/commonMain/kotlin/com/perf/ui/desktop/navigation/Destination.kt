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

enum class Destination(val outlined: ImageVector, val filled: ImageVector) {
    Overview(Icons.Outlined.Dashboard, Icons.Filled.Dashboard),
    Code(Icons.Outlined.Commit, Icons.Filled.Commit),
    Tickets(Icons.Outlined.TaskAlt, Icons.Filled.TaskAlt),
    Velocity(Icons.Outlined.Speed, Icons.Filled.Speed),
    Reviews(Icons.Outlined.RateReview, Icons.Filled.RateReview),
    Settings(Icons.Outlined.Settings, Icons.Filled.Settings),
    ;

    // Read on each use so the label follows the language.
    val label: String get() = when (this) {
        Overview -> Strings.navOverview
        Code -> Strings.navCode
        Tickets -> Strings.navTickets
        Velocity -> Strings.navVelocity
        Reviews -> Strings.navReviews
        Settings -> Strings.navSettings
    }
}
