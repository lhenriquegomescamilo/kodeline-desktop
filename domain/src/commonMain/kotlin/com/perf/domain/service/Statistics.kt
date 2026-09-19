package com.perf.domain.service

import kotlin.time.Duration

fun List<Duration>.median(): Duration? {
    if (isEmpty()) return null
    val sorted = sorted()
    val middle = size / 2
    return if (size % 2 == 1) sorted[middle] else (sorted[middle - 1] + sorted[middle]) / 2
}

fun List<Duration>.average(): Duration? = if (isEmpty()) null else fold(Duration.ZERO) { acc, d -> acc + d } / size

fun List<Double>.averageOrNull(): Double? = if (isEmpty()) null else average()
