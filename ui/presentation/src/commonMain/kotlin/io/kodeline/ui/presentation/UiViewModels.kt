package io.kodeline.ui.presentation

import io.kodeline.ui.presentation.screens.contributions.ContributionsViewModel
import io.kodeline.ui.presentation.screens.network.NetworkViewModel
import io.kodeline.ui.presentation.screens.overview.OverviewViewModel
import io.kodeline.ui.presentation.screens.reviews.ReviewsViewModel
import io.kodeline.ui.presentation.screens.settings.SettingsViewModel
import io.kodeline.ui.presentation.screens.tickets.TicketsViewModel
import io.kodeline.ui.presentation.screens.velocity.VelocityViewModel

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
