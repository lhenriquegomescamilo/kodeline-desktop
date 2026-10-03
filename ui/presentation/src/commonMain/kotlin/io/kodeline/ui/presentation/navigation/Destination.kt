package io.kodeline.ui.presentation.navigation

import io.kodeline.ui.presentation.Strings

enum class Destination {
    Overview,
    Code,
    Tickets,
    Velocity,
    Reviews,
    Network,
    Settings,
    ;

    // Read on each use so the label follows the language.
    val label: String get() = when (this) {
        Overview -> Strings.navOverview
        Code -> Strings.navCode
        Tickets -> Strings.navTickets
        Velocity -> Strings.navVelocity
        Reviews -> Strings.navReviews
        Network -> Strings.navNetwork
        Settings -> Strings.navSettings
    }
}
