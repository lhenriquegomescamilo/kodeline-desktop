package io.kodeline.ui.presentation.screens.reviews

import io.kodeline.application.readmodel.ReviewMetricsView
import io.kodeline.application.readmodel.ReviewRow
import io.kodeline.ui.presentation.Format

// For the SwiftUI screen: a non-null Duration reaches Swift as its raw encoding, so it is put in
// words here.
val ReviewRow.firstResponseText: String get() = Format.duration(firstResponse)

val ReviewMetricsView.firstResponseTargetText: String get() = Format.duration(firstResponseTarget)
