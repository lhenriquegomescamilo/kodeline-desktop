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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// Thin marks per docs/DESIGN.md: 4 dp rounded bar tops, 2 dp lines with 8 dp markers, grid in
// outlineVariant, text in text tokens, every point and bar labelled with its value, one Y scale.

private fun niceMax(value: Float): Float {
    if (value <= 0f) return 1f
    val magnitude = generateSequence(1f) { it * 10 }.first { it * 10 > value }
    val step = if (value / magnitude <= 2) magnitude / 2 else magnitude
    return ceil(value / step) * step
}

private fun DrawScope.grid(maxValue: Float, top: Float, bottom: Float, left: Float, right: Float, color: Color, label: (Float) -> String, measurer: TextMeasurer, style: TextStyle) {
    val steps = 3
    for (i in 0..steps) {
        val y = bottom - (bottom - top) * i / steps
        drawLine(color, Offset(left, y), Offset(right, y), strokeWidth = 1f)
        val text = label(maxValue * i / steps)
        val layout = measurer.measure(text, style)
        drawText(layout, topLeft = Offset(left - layout.size.width - 8f, y - layout.size.height / 2))
    }
}

// The value of a point or bar, centred just above it.
private fun DrawScope.valueAbove(measurer: TextMeasurer, style: TextStyle, value: Float, x: Float, y: Float) {
    val layout = measurer.measure(value.toInt().toString(), style)
    drawText(layout, topLeft = Offset(x - layout.size.width / 2, y - layout.size.height - 4f))
}

@Composable
fun LineChart(values: List<Float>, labels: List<String>, modifier: Modifier = Modifier, height: Dp = 200.dp) {
    val primary = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant
    val measurer = rememberTextMeasurer()
    val style = TextStyle(fontSize = 11.sp, color = textColor)
    val valueStyle = style.copy(color = primary, fontWeight = FontWeight.Medium)
    Canvas(modifier.fillMaxWidth().height(height)) {
        if (values.isEmpty()) return@Canvas
        val maxValue = niceMax(values.max())
        val left = 36f
        val right = size.width - 40f
        val top = 24f
        val bottom = size.height - 28f
        grid(maxValue, top, bottom, left, right, gridColor, { it.toInt().toString() }, measurer, style)
        val stepX = if (values.size == 1) 0f else (right - left) / (values.size - 1)
        val points = values.mapIndexed { i, v -> Offset(left + stepX * i, bottom - (bottom - top) * (v / maxValue)) }
        val path = Path().apply { points.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
        drawPath(path, primary, style = Stroke(width = 2.dp.toPx()))
        points.forEachIndexed { i, point ->
            drawCircle(primary, radius = 4.dp.toPx(), center = point)
            valueAbove(measurer, valueStyle, values[i], point.x, point.y - 4.dp.toPx())
        }
        labels.forEachIndexed { i, label ->
            val layout = measurer.measure(label, style)
            val x = left + stepX * i
            drawText(layout, topLeft = Offset(x - layout.size.width / 2, bottom + 8f))
        }
    }
}

// Two bars per group with their values, and a line through each series so the trend reads at a glance.
@Composable
fun GroupedBarChart(first: List<Float>, second: List<Float>, labels: List<String>, modifier: Modifier = Modifier, height: Dp = 220.dp) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.outlineVariant
    val secondaryLine = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant
    val measurer = rememberTextMeasurer()
    val style = TextStyle(fontSize = 11.sp, color = textColor)
    val valueStyle = style.copy(fontSize = 10.sp, fontWeight = FontWeight.Medium)
    Canvas(modifier.fillMaxWidth().height(height)) {
        if (first.isEmpty()) return@Canvas
        val maxValue = niceMax(max(first.max(), second.maxOrNull() ?: 0f))
        val left = 36f
        val right = size.width - 8f
        val top = 24f
        val bottom = size.height - 28f
        grid(maxValue, top, bottom, left, right, gridColor, { it.toInt().toString() }, measurer, style)
        val groupWidth = (right - left) / first.size
        val barWidth = (groupWidth * 0.6f) / 2
        val gap = 2.dp.toPx()
        fun yOf(value: Float) = bottom - (bottom - top) * (value / maxValue)
        val firstTops = mutableListOf<Offset>()
        val secondTops = mutableListOf<Offset>()
        first.indices.forEach { i ->
            val x0 = left + groupWidth * i + groupWidth * 0.2f
            fun bar(x: Float, value: Float, color: Color): Offset {
                val y = yOf(value)
                drawRoundRect(color, Offset(x, y), Size(barWidth - gap, bottom - y), CornerRadius(4.dp.toPx(), 4.dp.toPx()))
                valueAbove(measurer, valueStyle.copy(color = if (color == primary) primary else textColor), value, x + (barWidth - gap) / 2, y)
                return Offset(x + (barWidth - gap) / 2, y)
            }
            firstTops += bar(x0, first[i], secondary)
            secondTops += bar(x0 + barWidth, second.getOrElse(i) { 0f }, primary)
            val layout = measurer.measure(labels.getOrElse(i) { "" }, style)
            drawText(layout, topLeft = Offset(x0 + barWidth - layout.size.width / 2, bottom + 8f))
        }
        fun line(points: List<Offset>, color: Color) {
            if (points.size < 2) return
            val path = Path().apply { points.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
            drawPath(path, color, style = Stroke(width = 1.5.dp.toPx()))
            points.forEach { drawCircle(color, radius = 3.dp.toPx(), center = it) }
        }
        line(firstTops, secondaryLine)
        line(secondTops, primary)
    }
}

@Composable
fun SimpleBarChart(values: List<Float>, labels: List<String>, modifier: Modifier = Modifier, height: Dp = 160.dp) {
    val primary = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant
    val measurer = rememberTextMeasurer()
    val style = TextStyle(fontSize = 11.sp, color = textColor)
    val valueStyle = style.copy(color = primary, fontWeight = FontWeight.Medium)
    Canvas(modifier.fillMaxWidth().height(height)) {
        if (values.isEmpty()) return@Canvas
        val maxValue = niceMax(values.max())
        val left = 28f
        val right = size.width - 8f
        val top = 24f
        val bottom = size.height - 28f
        grid(maxValue, top, bottom, left, right, gridColor, { it.toInt().toString() }, measurer, style)
        val slot = (right - left) / values.size
        values.forEachIndexed { i, value ->
            val h = (bottom - top) * (value / maxValue)
            val x = left + slot * i + slot * 0.25f
            drawRoundRect(primary, Offset(x, bottom - h), Size(slot * 0.5f, h), CornerRadius(4.dp.toPx(), 4.dp.toPx()))
            val layout = measurer.measure(labels.getOrElse(i) { "" }, style)
            drawText(layout, topLeft = Offset(x + slot * 0.25f - layout.size.width / 2, bottom + 8f))
            valueAbove(measurer, valueStyle, value, x + slot * 0.25f, bottom - h)
        }
    }
}

// A speedometer: the arc fills up to `value` on a scale of 0..max, with an optional marker.
@Composable
fun GaugeChart(value: Float, max: Float, centerText: String, modifier: Modifier = Modifier, height: Dp = 170.dp, marker: Float? = null) {
    val primary = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceContainerHigh
    val markerColor = MaterialTheme.colorScheme.tertiary
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant
    val measurer = rememberTextMeasurer()
    val style = TextStyle(fontSize = 11.sp, color = textColor)
    val centerStyle = TextStyle(fontSize = 28.sp, color = primary, fontWeight = FontWeight.SemiBold)
    Canvas(modifier.fillMaxWidth().height(height)) {
        val stroke = 18.dp.toPx()
        val scale = if (max <= 0f) 1f else max
        val diameter = min(size.width, size.height * 2) - stroke - 8f
        val topLeft = Offset((size.width - diameter) / 2, stroke / 2 + 4f)
        val arc = Size(diameter, diameter)
        drawArc(track, 180f, 180f, false, topLeft, arc, style = Stroke(stroke, cap = StrokeCap.Round))
        val fraction = (value / scale).coerceIn(0f, 1f)
        if (fraction > 0f) drawArc(primary, 180f, 180f * fraction, false, topLeft, arc, style = Stroke(stroke, cap = StrokeCap.Round))
        val centre = Offset(topLeft.x + diameter / 2, topLeft.y + diameter / 2)
        marker?.let { m ->
            val angle = PI + PI * (m / scale).coerceIn(0f, 1f)
            val radius = diameter / 2
            drawCircle(markerColor, radius = 5.dp.toPx(), center = Offset(centre.x + radius * cos(angle).toFloat(), centre.y + radius * sin(angle).toFloat()))
        }
        val zero = measurer.measure("0", style)
        drawText(zero, topLeft = Offset(topLeft.x - zero.size.width / 2, centre.y + 6f))
        val top = measurer.measure(scale.toInt().toString(), style)
        drawText(top, topLeft = Offset(topLeft.x + diameter - top.size.width / 2, centre.y + 6f))
        val label = measurer.measure(centerText, centerStyle)
        drawText(label, topLeft = Offset(centre.x - label.size.width / 2, centre.y - label.size.height - 2f))
    }
}

// Horizontal bars with a label on the left and a text value on the right, sized against the largest value.
@Composable
fun HorizontalBars(items: List<Triple<String, Float, String>>, modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceContainerHigh
    val maxValue = items.maxOfOrNull { it.second }?.takeIf { it > 0f } ?: 1f
    Column(modifier.fillMaxWidth()) {
        items.forEach { (label, value, text) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(0.22f), maxLines = 1)
                Canvas(Modifier.weight(0.33f).height(12.dp).padding(top = 2.dp)) {
                    drawRoundRect(track, size = size, cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()))
                    drawRoundRect(primary, size = Size(size.width * (value / maxValue), size.height), cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()))
                }
                Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(0.45f), textAlign = TextAlign.End, maxLines = 1)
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
