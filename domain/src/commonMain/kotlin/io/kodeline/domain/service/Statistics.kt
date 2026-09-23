package io.kodeline.domain.service

import kotlin.time.Duration

fun List<Duration>.median(): Duration? {
    if (isEmpty()) return null
    val sorted = sorted()
    val middle = size / 2
    return if (size % 2 == 1) sorted[middle] else (sorted[middle - 1] + sorted[middle]) / 2
}

// The middle value, or the mean of the two middle values; null when empty.
fun List<Int>.median(): Double? {
    if (isEmpty()) return null
    val sorted = sorted()
    val middle = size / 2
    return if (size % 2 == 1) sorted[middle].toDouble() else (sorted[middle - 1] + sorted[middle]) / 2.0
}

fun List<Duration>.average(): Duration? = if (isEmpty()) null else fold(Duration.ZERO) { acc, d -> acc + d } / size

fun List<Double>.averageOrNull(): Double? = if (isEmpty()) null else average()

// Pearson's r between two series; null with fewer than three pairs or when a side does not vary.
fun correlation(xs: List<Double>, ys: List<Double>): Double? {
    val n = minOf(xs.size, ys.size)
    if (n < 3) return null
    val meanX = xs.take(n).average()
    val meanY = ys.take(n).average()
    var sxy = 0.0
    var sxx = 0.0
    var syy = 0.0
    for (i in 0 until n) {
        val dx = xs[i] - meanX
        val dy = ys[i] - meanY
        sxy += dx * dy
        sxx += dx * dx
        syy += dy * dy
    }
    if (sxx == 0.0 || syy == 0.0) return null
    return sxy / kotlin.math.sqrt(sxx * syy)
}
