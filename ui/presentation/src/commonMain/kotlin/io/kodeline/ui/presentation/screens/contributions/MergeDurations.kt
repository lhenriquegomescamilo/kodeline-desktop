package io.kodeline.ui.presentation.screens.contributions

import io.kodeline.application.readmodel.MergeDuration
import io.kodeline.domain.service.average
import io.kodeline.domain.service.median
import io.kodeline.ui.presentation.Format
import io.kodeline.ui.presentation.Strings

// For the SwiftUI screen: a non-null Duration reaches Swift as its raw encoding, so the time to
// merge is read here, in hours (the bars) and in words.
val MergeDuration.hours: Double get() = duration.inWholeMinutes / 60.0

val MergeDuration.durationText: String get() = Format.duration(duration)

// "median … · average …" of the merge requests shown.
fun mergeDurationsSummary(items: List<MergeDuration>): String {
    val durations = items.map { it.duration }
    return Strings.medianAndAverage.replaceFirst("%s", Format.duration(durations.median())).replaceFirst("%s", Format.duration(durations.average()))
}
