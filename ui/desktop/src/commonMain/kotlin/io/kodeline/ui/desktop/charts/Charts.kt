package io.kodeline.ui.desktop.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.kodeline.ui.desktop.components.actionCursor
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

// Thin marks per docs/DESIGN.md: 4 dp rounded bar tops, 2 dp lines with 8 dp markers, grid in
// outlineVariant, text in text tokens, every point and bar labelled with its value, one Y scale.
// Hover: each chart tracks the pointer; over a point, bar or segment it highlights it and draws
// a tooltip with the lines `details(index)` returns (the screens describe what is behind it).

private fun niceMax(value: Float): Float {
    if (value <= 0f) return 1f
    val magnitude = generateSequence(1f) { it * 10 }.first { it * 10 > value }
    val step = if (value / magnitude <= 2) magnitude / 2 else magnitude
    return ceil(value / step) * step
}

// The pointer over a chart and the element under it: `active` is set while drawing and read on click.
private class Hover {
    var position by mutableStateOf<Offset?>(null)
    var active: Int? = null
}

@Composable
private fun rememberHover(): Hover = remember { Hover() }

// Follows the pointer; a press released within a few pixels is a click on the element under it.
private fun Modifier.trackHover(hover: Hover, onClick: ((Int) -> Unit)? = null): Modifier = pointerInput(onClick) {
    var pressed: Offset? = null
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            val position = event.changes.firstOrNull()?.position
            when (event.type) {
                PointerEventType.Enter, PointerEventType.Move -> hover.position = position
                PointerEventType.Exit -> hover.position = null
                PointerEventType.Press -> pressed = position
                PointerEventType.Release -> {
                    val from = pressed
                    pressed = null
                    if (onClick != null && from != null && position != null && (position - from).getDistance() <= 8.dp.toPx()) hover.active?.let(onClick)
                }
                else -> Unit
            }
        }
    }
}.then(if (onClick != null) Modifier.actionCursor() else Modifier)

private class TooltipStyle(val text: TextStyle, val background: Color)

@Composable
private fun rememberTooltipStyle(): TooltipStyle {
    val scheme = MaterialTheme.colorScheme
    return TooltipStyle(TextStyle(fontSize = 11.sp, color = scheme.inverseOnSurface), scheme.inverseSurface)
}

// The lines in a rounded box next to `anchor`, kept inside the canvas; the first line is the title.
private fun DrawScope.tooltip(measurer: TextMeasurer, style: TooltipStyle, lines: List<String>, anchor: Offset) {
    if (lines.isEmpty()) return
    val layouts = lines.mapIndexed { i, line -> measurer.measure(line, if (i == 0) style.text.copy(fontWeight = FontWeight.Medium) else style.text) }
    val padding = 8.dp.toPx()
    val gap = 2.dp.toPx()
    val width = layouts.maxOf { it.size.width } + padding * 2
    val height = layouts.sumOf { it.size.height } + gap * (layouts.size - 1) + padding * 2
    var x = anchor.x + 12.dp.toPx()
    var y = anchor.y - height - 8.dp.toPx()
    if (x + width > size.width) x = anchor.x - width - 12.dp.toPx()
    if (x < 0f) x = 0f
    if (y < 0f) y = anchor.y + 12.dp.toPx()
    if (y + height > size.height) y = (size.height - height).coerceAtLeast(0f)
    drawRoundRect(style.background, Offset(x, y), Size(width, height), CornerRadius(6.dp.toPx(), 6.dp.toPx()))
    var lineY = y + padding
    layouts.forEach { layout ->
        drawText(layout, topLeft = Offset(x + padding, lineY))
        lineY += layout.size.height + gap
    }
}

private val highlight = Color.White.copy(alpha = 0.25f)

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
private fun DrawScope.valueAbove(measurer: TextMeasurer, style: TextStyle, text: String, x: Float, y: Float) {
    val layout = measurer.measure(text, style)
    drawText(layout, topLeft = Offset(x - layout.size.width / 2, y - layout.size.height - 4f))
}

private fun Int.plain(): String = toString()

@Composable
fun LineChart(
    values: List<Float>,
    labels: List<String>,
    modifier: Modifier = Modifier,
    height: Dp = 200.dp,
    onClick: ((Int) -> Unit)? = null,
    details: (Int) -> List<String> = { i -> listOf(labels.getOrElse(i) { "" }, values[i].toInt().plain()) },
) {
    val primary = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant
    val measurer = rememberTextMeasurer()
    val style = TextStyle(fontSize = 11.sp, color = textColor)
    val valueStyle = style.copy(color = primary, fontWeight = FontWeight.Medium)
    val hover = rememberHover()
    val tip = rememberTooltipStyle()
    Canvas(modifier.fillMaxWidth().height(height).trackHover(hover, onClick)) {
        if (values.isEmpty()) return@Canvas
        val maxValue = niceMax(values.max())
        val left = 36f
        val right = size.width - 40f
        val top = 24f
        val bottom = size.height - 28f
        grid(maxValue, top, bottom, left, right, gridColor, { it.toInt().plain() }, measurer, style)
        val stepX = if (values.size == 1) 0f else (right - left) / (values.size - 1)
        val points = values.mapIndexed { i, v -> Offset(left + stepX * i, bottom - (bottom - top) * (v / maxValue)) }
        val path = Path().apply { points.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
        drawPath(path, primary, style = Stroke(width = 2.dp.toPx()))
        val reach = max(stepX / 2, 24.dp.toPx())
        val active = hover.position?.x?.let { x -> points.indices.minByOrNull { abs(points[it].x - x) }?.takeIf { abs(points[it].x - x) <= reach } }
        hover.active = active
        points.forEachIndexed { i, point ->
            drawCircle(primary, radius = if (i == active) 6.dp.toPx() else 4.dp.toPx(), center = point)
            valueAbove(measurer, valueStyle, values[i].toInt().plain(), point.x, point.y - 4.dp.toPx())
        }
        labels.forEachIndexed { i, label ->
            val layout = measurer.measure(label, style)
            val x = left + stepX * i
            drawText(layout, topLeft = Offset(x - layout.size.width / 2, bottom + 8f))
        }
        if (active != null) tooltip(measurer, tip, details(active), points[active])
    }
}

// Two bars per group with their values, and a line through each series so the trend reads at a glance.
@Composable
fun GroupedBarChart(
    first: List<Float>,
    second: List<Float>,
    labels: List<String>,
    modifier: Modifier = Modifier,
    height: Dp = 220.dp,
    onClick: ((Int) -> Unit)? = null,
    details: (Int) -> List<String> = { i -> listOf(labels.getOrElse(i) { "" }, first[i].toInt().plain(), second.getOrElse(i) { 0f }.toInt().plain()) },
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.outlineVariant
    val secondaryLine = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant
    val measurer = rememberTextMeasurer()
    val style = TextStyle(fontSize = 11.sp, color = textColor)
    val valueStyle = style.copy(fontSize = 10.sp, fontWeight = FontWeight.Medium)
    val hover = rememberHover()
    val tip = rememberTooltipStyle()
    Canvas(modifier.fillMaxWidth().height(height).trackHover(hover, onClick)) {
        if (first.isEmpty()) return@Canvas
        val maxValue = niceMax(max(first.max(), second.maxOrNull() ?: 0f))
        val left = 36f
        val right = size.width - 8f
        val top = 24f
        val bottom = size.height - 28f
        grid(maxValue, top, bottom, left, right, gridColor, { it.toInt().plain() }, measurer, style)
        val groupWidth = (right - left) / first.size
        val barWidth = (groupWidth * 0.6f) / 2
        val gap = 2.dp.toPx()
        fun yOf(value: Float) = bottom - (bottom - top) * (value / maxValue)
        val active = hover.position?.x?.let { x -> ((x - left) / groupWidth).toInt().takeIf { x >= left && it in first.indices } }
        hover.active = active
        val firstTops = mutableListOf<Offset>()
        val secondTops = mutableListOf<Offset>()
        first.indices.forEach { i ->
            val x0 = left + groupWidth * i + groupWidth * 0.2f
            fun bar(x: Float, value: Float, color: Color): Offset {
                val y = yOf(value)
                drawRoundRect(color, Offset(x, y), Size(barWidth - gap, bottom - y), CornerRadius(4.dp.toPx(), 4.dp.toPx()))
                if (i == active) drawRoundRect(highlight, Offset(x, y), Size(barWidth - gap, bottom - y), CornerRadius(4.dp.toPx(), 4.dp.toPx()))
                valueAbove(measurer, valueStyle.copy(color = if (color == primary) primary else textColor), value.toInt().plain(), x + (barWidth - gap) / 2, y)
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
        if (active != null) {
            val anchor = Offset(left + groupWidth * active + groupWidth / 2, min(firstTops[active].y, secondTops[active].y))
            tooltip(measurer, tip, details(active), anchor)
        }
    }
}

@Composable
fun SimpleBarChart(
    values: List<Float>,
    labels: List<String>,
    modifier: Modifier = Modifier,
    height: Dp = 160.dp,
    format: (Float) -> String = { it.toInt().plain() },
    onClick: ((Int) -> Unit)? = null,
    details: (Int) -> List<String> = { i -> listOf(labels.getOrElse(i) { "" }, format(values[i])) },
) {
    val primary = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant
    val measurer = rememberTextMeasurer()
    val style = TextStyle(fontSize = 11.sp, color = textColor)
    val valueStyle = style.copy(color = primary, fontWeight = FontWeight.Medium)
    val hover = rememberHover()
    val tip = rememberTooltipStyle()
    Canvas(modifier.fillMaxWidth().height(height).trackHover(hover, onClick)) {
        if (values.isEmpty()) return@Canvas
        val maxValue = niceMax(values.max())
        val left = 28f
        val right = size.width - 8f
        val top = 24f
        val bottom = size.height - 28f
        grid(maxValue, top, bottom, left, right, gridColor, { format(it) }, measurer, style)
        val slot = (right - left) / values.size
        val active = hover.position?.x?.let { x -> ((x - left) / slot).toInt().takeIf { x >= left && it in values.indices } }
        hover.active = active
        var anchor = Offset.Zero
        values.forEachIndexed { i, value ->
            val h = (bottom - top) * (value / maxValue)
            val x = left + slot * i + slot * 0.25f
            drawRoundRect(primary, Offset(x, bottom - h), Size(slot * 0.5f, h), CornerRadius(4.dp.toPx(), 4.dp.toPx()))
            if (i == active) {
                drawRoundRect(highlight, Offset(x, bottom - h), Size(slot * 0.5f, h), CornerRadius(4.dp.toPx(), 4.dp.toPx()))
                anchor = Offset(x + slot * 0.25f, bottom - h)
            }
            val layout = measurer.measure(labels.getOrElse(i) { "" }, style)
            drawText(layout, topLeft = Offset(x + slot * 0.25f - layout.size.width / 2, bottom + 8f))
            valueAbove(measurer, valueStyle, format(value), x + slot * 0.25f, bottom - h)
        }
        if (active != null) tooltip(measurer, tip, details(active), anchor)
    }
}

// A speedometer: the arc fills up to `value` on a scale of 0..max, with an optional marker.
// Hovering anywhere shows `details`.
@Composable
fun GaugeChart(value: Float, max: Float, centerText: String, modifier: Modifier = Modifier, height: Dp = 170.dp, marker: Float? = null, details: List<String> = emptyList()) {
    val primary = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceContainerHigh
    val markerColor = MaterialTheme.colorScheme.tertiary
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant
    val measurer = rememberTextMeasurer()
    val style = TextStyle(fontSize = 11.sp, color = textColor)
    val centerStyle = TextStyle(fontSize = 28.sp, color = primary, fontWeight = FontWeight.SemiBold)
    val hover = rememberHover()
    val tip = rememberTooltipStyle()
    Canvas(modifier.fillMaxWidth().height(height).trackHover(hover)) {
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
        val top = measurer.measure(scale.toInt().plain(), style)
        drawText(top, topLeft = Offset(topLeft.x + diameter - top.size.width / 2, centre.y + 6f))
        val label = measurer.measure(centerText, centerStyle)
        drawText(label, topLeft = Offset(centre.x - label.size.width / 2, centre.y - label.size.height - 2f))
        hover.position?.let { if (details.isNotEmpty()) tooltip(measurer, tip, details, it) }
    }
}

// Horizontal bars with a label on the left and a text value on the right, sized against the
// largest value; hovering a row shows `details`.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HorizontalBars(
    items: List<Triple<String, Float, String>>,
    modifier: Modifier = Modifier,
    onClick: ((Int) -> Unit)? = null,
    details: (Int) -> List<String> = { i -> listOf(items[i].first, items[i].third) },
) {
    val primary = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceContainerHigh
    val maxValue = items.maxOfOrNull { it.second }?.takeIf { it > 0f } ?: 1f
    // The label and the text as wide as their widest row, so the columns line up and the text is
    // never cut; the bar takes what is left.
    val style = MaterialTheme.typography.bodySmall
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val labelWidth = with(density) { items.maxOfOrNull { measurer.measure(it.first, style).size.width }?.toDp() ?: 0.dp }
    val textWidth = with(density) { items.maxOfOrNull { measurer.measure(it.third, style).size.width }?.toDp() ?: 0.dp }
    Column(modifier.fillMaxWidth()) {
        items.forEachIndexed { i, (label, value, text) ->
            TooltipBox(
                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                tooltip = { PlainTooltip { Text(details(i).joinToString("\n")) } },
                state = rememberTooltipState(),
            ) {
                Row(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable { onClick(i) }.actionCursor() else Modifier).padding(vertical = 6.dp)) {
                    Text(label, style = style, modifier = Modifier.width(labelWidth), maxLines = 1, softWrap = false)
                    Spacer(Modifier.width(12.dp))
                    Canvas(Modifier.weight(1f).height(12.dp).padding(top = 2.dp)) {
                        drawRoundRect(track, size = size, cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()))
                        drawRoundRect(primary, size = Size(size.width * (value / maxValue), size.height), cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()))
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(text, style = style, modifier = Modifier.width(textWidth), textAlign = TextAlign.End, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
fun SegmentedBar(
    segments: List<Triple<String, Float, Color>>,
    modifier: Modifier = Modifier,
    onClick: ((Int) -> Unit)? = null,
    details: (Int) -> List<String> = { i -> listOf(segments[i].first, segments[i].second.toInt().plain()) },
) {
    val total = segments.sumOf { it.second.toDouble() }.toFloat().takeIf { it > 0f } ?: 1f
    val measurer = rememberTextMeasurer()
    val hover = rememberHover()
    val tip = rememberTooltipStyle()
    Canvas(modifier.fillMaxWidth().height(14.dp).trackHover(hover, onClick)) {
        var x = 0f
        var active: Int? = null
        segments.forEachIndexed { i, (_, value, color) ->
            val w = size.width * (value / total)
            val hx = hover.position?.x
            drawRoundRect(color, Offset(x, 0f), Size(max(w - 2.dp.toPx(), 0f), size.height), CornerRadius(4.dp.toPx(), 4.dp.toPx()))
            if (hx != null && w > 0f && hx >= x && hx < x + w) {
                drawRoundRect(highlight, Offset(x, 0f), Size(max(w - 2.dp.toPx(), 0f), size.height), CornerRadius(4.dp.toPx(), 4.dp.toPx()))
                active = i
            }
            x += w
        }
        hover.active = active
        active?.let { i -> hover.position?.let { tooltip(measurer, tip, details(i), it) } }
    }
}

// One dot per item at (x, y), labelled; both axes named. For correlations.
@Composable
fun ScatterChart(
    points: List<Pair<Float, Float>>,
    labels: List<String>,
    xAxis: String,
    yAxis: String,
    modifier: Modifier = Modifier,
    height: Dp = 240.dp,
    xFormat: (Float) -> String = { it.toInt().plain() },
    onClick: ((Int) -> Unit)? = null,
    details: (Int) -> List<String> = { i -> listOf(labels.getOrElse(i) { "" }, xFormat(points[i].first), points[i].second.toInt().plain()) },
) {
    val primary = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant
    val measurer = rememberTextMeasurer()
    val style = TextStyle(fontSize = 11.sp, color = textColor)
    val labelStyle = style.copy(color = primary, fontWeight = FontWeight.Medium)
    val hover = rememberHover()
    val tip = rememberTooltipStyle()
    Canvas(modifier.fillMaxWidth().height(height).trackHover(hover, onClick)) {
        if (points.isEmpty()) return@Canvas
        val place = xyFrame(niceMax(points.maxOf { it.first }), niceMax(points.maxOf { it.second }), xAxis, yAxis, xFormat, gridColor, measurer, style)
        val centres = points.map { (x, y) -> place(x, y) }
        val reach = 16.dp.toPx()
        val active = hover.position?.let { h -> centres.indices.minByOrNull { (centres[it] - h).getDistance() }?.takeIf { (centres[it] - h).getDistance() <= reach } }
        hover.active = active
        centres.forEachIndexed { i, centre ->
            drawCircle(primary, radius = if (i == active) 7.dp.toPx() else 5.dp.toPx(), center = centre)
            val layout = measurer.measure(labels.getOrElse(i) { "" }, labelStyle)
            drawText(layout, topLeft = Offset(centre.x + 8.dp.toPx(), centre.y - layout.size.height / 2))
        }
        if (active != null) tooltip(measurer, tip, details(active), centres[active])
    }
}

// Grid, ticks and axis titles of an x/y plot; returns where a value pair lands on the canvas.
private fun DrawScope.xyFrame(
    maxX: Float, maxY: Float, xAxis: String, yAxis: String, xFormat: (Float) -> String,
    gridColor: Color, measurer: TextMeasurer, style: TextStyle,
): (Float, Float) -> Offset {
    val left = 36f
    val right = size.width - 16f
    val top = 28f
    val bottom = size.height - 44f
    grid(maxY, top, bottom, left, right, gridColor, { it.toInt().plain() }, measurer, style)
    val steps = 4
    for (i in 0..steps) {
        val x = left + (right - left) * i / steps
        drawLine(gridColor, Offset(x, top), Offset(x, bottom), strokeWidth = 1f)
        val layout = measurer.measure(xFormat(maxX * i / steps), style)
        drawText(layout, topLeft = Offset(x - layout.size.width / 2, bottom + 6f))
    }
    val yTitle = measurer.measure(yAxis, style)
    drawText(yTitle, topLeft = Offset(left, top - yTitle.size.height - 6f))
    val xTitle = measurer.measure(xAxis, style)
    drawText(xTitle, topLeft = Offset((left + right) / 2 - xTitle.size.width / 2, size.height - xTitle.size.height))
    return { x, y -> Offset(left + (right - left) * (x / maxX), bottom - (bottom - top) * (y / maxY)) }
}

// One bubble per item at (x, y), its area growing with `sizes[i]`; both axes named. For densities.
@Composable
fun BubbleChart(
    points: List<Pair<Float, Float>>,
    sizes: List<Float>,
    xAxis: String,
    yAxis: String,
    modifier: Modifier = Modifier,
    height: Dp = 280.dp,
    onClick: ((Int) -> Unit)? = null,
    details: (Int) -> List<String> = { i -> listOf(points[i].first.toInt().plain(), points[i].second.toInt().plain(), sizes.getOrElse(i) { 0f }.toInt().plain()) },
) {
    val primary = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant
    val measurer = rememberTextMeasurer()
    val style = TextStyle(fontSize = 11.sp, color = textColor)
    val hover = rememberHover()
    val tip = rememberTooltipStyle()
    Canvas(modifier.fillMaxWidth().height(height).trackHover(hover, onClick)) {
        if (points.isEmpty()) return@Canvas
        val place = xyFrame(niceMax(points.maxOf { it.first }), niceMax(points.maxOf { it.second }), xAxis, yAxis, { it.toInt().plain() }, gridColor, measurer, style)
        val centres = points.map { (x, y) -> place(x, y) }
        val maxSize = sizes.maxOrNull()?.takeIf { it > 0f } ?: 1f
        val minRadius = 4.dp.toPx()
        val maxRadius = 22.dp.toPx()
        // Area, not radius, follows the size: twice the comments reads as twice the bubble.
        val radii = points.indices.map { i -> minRadius + (maxRadius - minRadius) * sqrt(sizes.getOrElse(i) { 0f } / maxSize) }
        // The smallest bubble under the pointer wins, so small ones inside big ones stay reachable.
        val active = hover.position?.let { h -> radii.indices.sortedBy { radii[it] }.firstOrNull { (centres[it] - h).getDistance() <= radii[it] + 4.dp.toPx() } }
        hover.active = active
        // Large bubbles first so the small ones stay visible on top of them.
        radii.indices.sortedByDescending { radii[it] }.forEach { i ->
            drawCircle(primary.copy(alpha = if (i == active) 0.85f else 0.35f), radius = radii[i], center = centres[i])
            drawCircle(primary, radius = radii[i], center = centres[i], style = Stroke(width = 1.dp.toPx()))
        }
        if (active != null) tooltip(measurer, tip, details(active), centres[active])
    }
}
