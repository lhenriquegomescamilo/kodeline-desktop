package com.perf.ui.desktop.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.ceil
import kotlin.math.max

// Thin marks per docs/DESIGN.md: 4 dp rounded bar tops, 2 dp lines with 8 dp markers, grid in
// outlineVariant, text in text tokens, direct value only on the last point, one Y scale.

private fun niceMax(value: Float): Float {
    if (value <= 0f) return 1f
    val magnitude = generateSequence(1f) { it * 10 }.first { it * 10 > value }
    val step = if (value / magnitude <= 2) magnitude / 2 else magnitude
    return ceil(value / step) * step
}

private fun DrawScope.grid(maxValue: Float, top: Float, bottom: Float, left: Float, right: Float, color: Color, label: (Float) -> String, measurer: androidx.compose.ui.text.TextMeasurer, style: TextStyle) {
    val steps = 3
    for (i in 0..steps) {
        val y = bottom - (bottom - top) * i / steps
        drawLine(color, Offset(left, y), Offset(right, y), strokeWidth = 1f)
        val text = label(maxValue * i / steps)
        val layout = measurer.measure(text, style)
        drawText(layout, topLeft = Offset(left - layout.size.width - 8f, y - layout.size.height / 2))
    }
}

@Composable
fun LineChart(values: List<Float>, labels: List<String>, lastValueLabel: String, modifier: Modifier = Modifier, height: Dp = 200.dp) {
    val primary = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant
    val measurer = rememberTextMeasurer()
    val style = TextStyle(fontSize = 11.sp, color = textColor)
    Canvas(modifier.fillMaxWidth().height(height)) {
        if (values.isEmpty()) return@Canvas
        val maxValue = niceMax(values.max())
        val left = 36f
        val right = size.width - 40f
        val top = 16f
        val bottom = size.height - 28f
        grid(maxValue, top, bottom, left, right, gridColor, { it.toInt().toString() }, measurer, style)
        val stepX = if (values.size == 1) 0f else (right - left) / (values.size - 1)
        val points = values.mapIndexed { i, v -> Offset(left + stepX * i, bottom - (bottom - top) * (v / maxValue)) }
        val path = Path().apply { points.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
        drawPath(path, primary, style = Stroke(width = 2.dp.toPx()))
        points.forEach { drawCircle(primary, radius = 4.dp.toPx(), center = it) }
        labels.forEachIndexed { i, label ->
            val layout = measurer.measure(label, style)
            val x = left + stepX * i
            drawText(layout, topLeft = Offset(x - layout.size.width / 2, bottom + 8f))
        }
        val last = points.last()
        val lastLayout = measurer.measure(lastValueLabel, style.copy(color = primary))
        drawText(lastLayout, topLeft = Offset(last.x - lastLayout.size.width / 2, last.y - lastLayout.size.height - 8f))
    }
}

@Composable
fun GroupedBarChart(first: List<Float>, second: List<Float>, labels: List<String>, modifier: Modifier = Modifier, height: Dp = 220.dp) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.outlineVariant
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant
    val measurer = rememberTextMeasurer()
    val style = TextStyle(fontSize = 11.sp, color = textColor)
    Canvas(modifier.fillMaxWidth().height(height)) {
        if (first.isEmpty()) return@Canvas
        val maxValue = niceMax(max(first.max(), second.maxOrNull() ?: 0f))
        val left = 36f
        val right = size.width - 8f
        val top = 20f
        val bottom = size.height - 28f
        grid(maxValue, top, bottom, left, right, gridColor, { it.toInt().toString() }, measurer, style)
        val groupWidth = (right - left) / first.size
        val barWidth = (groupWidth * 0.6f) / 2
        val gap = 2.dp.toPx()
        first.indices.forEach { i ->
            val x0 = left + groupWidth * i + groupWidth * 0.2f
            fun bar(x: Float, value: Float, color: Color) {
                val h = (bottom - top) * (value / maxValue)
                drawRoundRect(color, Offset(x, bottom - h), Size(barWidth - gap, h), CornerRadius(4.dp.toPx(), 4.dp.toPx()))
            }
            bar(x0, first[i], secondary)
            bar(x0 + barWidth, second.getOrElse(i) { 0f }, primary)
            val layout = measurer.measure(labels.getOrElse(i) { "" }, style)
            drawText(layout, topLeft = Offset(x0 + barWidth - layout.size.width / 2, bottom + 8f))
            if (i == first.lastIndex) {
                listOf(first[i] to x0, second.getOrElse(i) { 0f } to x0 + barWidth).forEach { (value, x) ->
                    val valueLayout = measurer.measure(value.toInt().toString(), style)
                    val h = (bottom - top) * (value / maxValue)
                    drawText(valueLayout, topLeft = Offset(x + (barWidth - gap) / 2 - valueLayout.size.width / 2, bottom - h - valueLayout.size.height - 4f))
                }
            }
        }
    }
}

@Composable
fun SimpleBarChart(values: List<Float>, labels: List<String>, modifier: Modifier = Modifier, height: Dp = 160.dp) {
    val primary = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant
    val measurer = rememberTextMeasurer()
    val style = TextStyle(fontSize = 11.sp, color = textColor)
    Canvas(modifier.fillMaxWidth().height(height)) {
        if (values.isEmpty()) return@Canvas
        val maxValue = niceMax(values.max())
        val left = 28f
        val right = size.width - 8f
        val top = 20f
        val bottom = size.height - 28f
        grid(maxValue, top, bottom, left, right, gridColor, { it.toInt().toString() }, measurer, style)
        val slot = (right - left) / values.size
        values.forEachIndexed { i, value ->
            val h = (bottom - top) * (value / maxValue)
            val x = left + slot * i + slot * 0.25f
            drawRoundRect(primary, Offset(x, bottom - h), Size(slot * 0.5f, h), CornerRadius(4.dp.toPx(), 4.dp.toPx()))
            val layout = measurer.measure(labels.getOrElse(i) { "" }, style)
            drawText(layout, topLeft = Offset(x + slot * 0.25f - layout.size.width / 2, bottom + 8f))
            if (i == values.lastIndex) {
                val valueLayout = measurer.measure(value.toInt().toString(), style)
                drawText(valueLayout, topLeft = Offset(x + slot * 0.25f - valueLayout.size.width / 2, bottom - h - valueLayout.size.height - 4f))
            }
        }
    }
}

@Composable
fun HorizontalBars(items: List<Pair<String, Float>>, valueLabel: (Float) -> String, modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceContainerHigh
    val maxValue = items.maxOfOrNull { it.second }?.takeIf { it > 0f } ?: 1f
    Column(modifier.fillMaxWidth()) {
        items.forEach { (label, value) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(0.35f), maxLines = 1)
                Canvas(Modifier.weight(0.5f).height(12.dp)) {
                    drawRoundRect(track, size = size, cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()))
                    drawRoundRect(primary, size = Size(size.width * (value / maxValue), size.height), cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()))
                }
                Text(valueLabel(value), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(0.15f), textAlign = TextAlign.End)
            }
        }
    }
}

@Composable
fun SegmentedBar(segments: List<Triple<String, Float, Color>>, modifier: Modifier = Modifier) {
    val total = segments.sumOf { it.second.toDouble() }.toFloat().takeIf { it > 0f } ?: 1f
    Canvas(modifier.fillMaxWidth().height(14.dp)) {
        var x = 0f
        segments.forEach { (_, value, color) ->
            val w = size.width * (value / total)
            drawRoundRect(color, Offset(x, 0f), Size(max(w - 2.dp.toPx(), 0f), size.height), CornerRadius(4.dp.toPx(), 4.dp.toPx()))
            x += w
        }
    }
}
