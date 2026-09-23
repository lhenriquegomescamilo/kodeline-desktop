package io.kodeline.ui.desktop

import io.kodeline.ui.desktop.screens.contributions.ContributionsViewModel
import io.kodeline.ui.desktop.screens.network.NetworkViewModel
import io.kodeline.ui.desktop.screens.overview.OverviewViewModel
import io.kodeline.ui.desktop.screens.reviews.ReviewsViewModel
import io.kodeline.ui.desktop.screens.settings.SettingsViewModel
import io.kodeline.ui.desktop.screens.tickets.TicketsViewModel
import io.kodeline.ui.desktop.screens.velocity.VelocityViewModel

// Built by the composition root; the UI never constructs a use case or an adapter.
class UiViewModels(
    val shell: ShellViewModel,
    val overview: OverviewViewModel,
    val contributions: ContributionsViewModel,
    val tickets: TicketsViewModel,
    val velocity: VelocityViewModel,
    val reviews: ReviewsViewModel,
    val network: NetworkViewModel,
    val settings: SettingsViewModel,
) {
    fun start() {
        listOf(overview, contributions, tickets, velocity, reviews, network, settings).forEach { it.start() }
    }
}
