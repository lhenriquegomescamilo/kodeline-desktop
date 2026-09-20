package com.perf.ui.desktop

import com.perf.ui.desktop.screens.contributions.ContributionsViewModel
import com.perf.ui.desktop.screens.network.NetworkViewModel
import com.perf.ui.desktop.screens.overview.OverviewViewModel
import com.perf.ui.desktop.screens.reviews.ReviewsViewModel
import com.perf.ui.desktop.screens.settings.SettingsViewModel
import com.perf.ui.desktop.screens.tickets.TicketsViewModel
import com.perf.ui.desktop.screens.velocity.VelocityViewModel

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
