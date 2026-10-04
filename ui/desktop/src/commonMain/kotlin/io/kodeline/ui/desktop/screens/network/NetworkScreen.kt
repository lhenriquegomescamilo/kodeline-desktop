package io.kodeline.ui.desktop.screens.network

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntSize
import io.kodeline.ui.presentation.screens.network.NetworkLayouts
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CallMerge
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.UnfoldLess
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.kodeline.application.readmodel.NetworkNode
import io.kodeline.application.readmodel.NetworkRelation
import io.kodeline.application.readmodel.NetworkView
import io.kodeline.ui.presentation.Format
import io.kodeline.ui.presentation.ShellViewModel
import io.kodeline.ui.presentation.Strings
import io.kodeline.ui.presentation.UiState
import io.kodeline.ui.desktop.components.EmptyView
import io.kodeline.ui.desktop.components.ErrorBanner
import io.kodeline.ui.desktop.components.LegendDot
import io.kodeline.ui.desktop.components.LinkText
import io.kodeline.ui.desktop.components.LoadingView
import io.kodeline.ui.desktop.components.NoDataView
import io.kodeline.ui.desktop.components.KodelineCard
import io.kodeline.ui.desktop.components.ScreenHeader
import io.kodeline.ui.desktop.components.SkeletonScreen
import io.kodeline.ui.desktop.components.SprintSelector
import io.kodeline.ui.desktop.components.VerticalGap
import io.kodeline.ui.desktop.components.actionCursor
import io.kodeline.ui.presentation.navigation.Destination
import io.kodeline.ui.desktop.theme.KodelineSpacing
import io.kodeline.ui.presentation.screens.network.NetworkLayout
import io.kodeline.ui.presentation.screens.network.NetworkViewModel
import io.kodeline.ui.presentation.screens.network.NodeDetails
import io.kodeline.ui.presentation.screens.network.NodeKind
import io.kodeline.ui.presentation.screens.network.kind
import io.kodeline.ui.presentation.screens.network.label
import io.kodeline.ui.presentation.screens.network.nodeLabel
import io.kodeline.ui.presentation.screens.network.relationLabel

@Composable
fun NetworkScreen(vm: NetworkViewModel, shell: ShellViewModel) {
    val state by vm.state.collectAsState()
    val syncing by shell.syncing.collectAsState()
    val configured by shell.configured.collectAsState()
    Column {
        ScreenHeader(Strings.networkTitle, Strings.networkSubtitle) { SprintSelector(shell) }
        VerticalGap()
        if (syncing) return@Column SkeletonScreen(shell, kpis = 0)
        when (val s = state) {
            UiState.Loading -> LoadingView()
            UiState.NotConfigured -> EmptyView { shell.navigate(Destination.Settings) }
            is UiState.Failed -> ErrorBanner(s.message) { vm.refresh() }
            is UiState.Ready -> if (!configured) EmptyView { shell.navigate(Destination.Settings) } else NetworkContent(s.data)
        }
    }
}

// The graph on the left, the selected node on the right. A new view (other sprints) starts a new
// viewport, so the layout, the selection and the collapsed nodes restart with it; the search text
// and the chosen layout survive.
@Composable
private fun NetworkContent(view: NetworkView) {
    if (view.isEmpty) return KodelineCard { NoDataView() }
    var query by remember { mutableStateOf("") }
    var layout by remember { mutableStateOf(NetworkLayout.Horizontal) }
    key(view) {
        // Collapsed nodes hide what follows from them; the layout places what stays visible.
        var collapsed by remember { mutableStateOf(emptySet<String>()) }
        val visible = remember(collapsed) { view.visible(collapsed) }
        val viewport = remember { GraphViewport() }
        val widths = chipWidths(view, visible, collapsed)
        val positions = remember(visible, layout, widths) {
            NetworkLayouts.arrange(view, visible, layout, widths).mapValues { (_, p) -> DpOffset(p.x.dp, p.y.dp) }
        }
        LaunchedEffect(visible) { if (viewport.selected?.let { it !in visible } == true) viewport.selected = null }
        fun toggle(id: String) { collapsed = if (id in collapsed) collapsed - id else collapsed + id }
        fun expandAll() { collapsed = emptySet(); viewport.fitPending = true }
        fun collapseAll() { collapsed = view.nodes.filter { it != NetworkNode.Me && view.expandable(it.id) }.map { it.id }.toSet(); viewport.fitPending = true }
        fun rearrange() { viewport.dragged.clear(); viewport.fitPending = true }
        fun choose(next: NetworkLayout) { if (next != layout) { layout = next; viewport.dragged.clear(); viewport.fitPending = true } }
        // A search: the matches are expanded into view, the first one selected and brought to the centre.
        val matches = remember(query) { view.search(query).map { it.id } }
        LaunchedEffect(matches) {
            val first = matches.firstOrNull() ?: return@LaunchedEffect
            collapsed = collapsed - matches.flatMap { id -> view.pathFromMe(id).dropLast(1).map { it.id } }.toSet()
            viewport.selected = first
            viewport.centerPending = first
        }
        // The matches, else the selected node, stay lit with the way from me and what follows; the rest dims.
        val selectedId = viewport.selected
        val focus = remember(selectedId, matches, query) {
            val lit = if (query.isNotBlank()) matches else listOfNotNull(selectedId)
            if (query.isBlank() && lit.isEmpty()) null else lit.flatMap { id -> view.reachableFrom(id) + view.pathFromMe(id).map { it.id } }.toSet()
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(KodelineSpacing.gap)) {
            KodelineCard(
                Modifier.weight(1f),
                title = Strings.networkCard,
                subtitle = Strings.networkCounts.replaceFirst("%d", Format.int(view.nodes.size)).replaceFirst("%d", Format.int(view.edges.size)),
                help = Strings.helpNetwork,
                actions = {
                    IconButton(onClick = ::rearrange, modifier = Modifier.actionCursor()) { Icon(Icons.Outlined.RestartAlt, contentDescription = Strings.rearrange) }
                    IconButton(onClick = ::expandAll, modifier = Modifier.actionCursor()) { Icon(Icons.Outlined.UnfoldMore, contentDescription = Strings.expandAll) }
                    IconButton(onClick = ::collapseAll, modifier = Modifier.actionCursor()) { Icon(Icons.Outlined.UnfoldLess, contentDescription = Strings.collapseAll) }
                    IconButton(onClick = { viewport.zoom(1 / ZOOM_STEP) }, modifier = Modifier.actionCursor()) { Icon(Icons.Outlined.ZoomOut, contentDescription = Strings.zoomOut) }
                    IconButton(onClick = { viewport.zoom(ZOOM_STEP) }, modifier = Modifier.actionCursor()) { Icon(Icons.Outlined.ZoomIn, contentDescription = Strings.zoomIn) }
                    IconButton(onClick = { viewport.fitPending = true }, modifier = Modifier.actionCursor()) { Icon(Icons.Outlined.CenterFocusStrong, contentDescription = Strings.centerGraph) }
                },
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KodelineSpacing.gap), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = query, onValueChange = { query = it }, singleLine = true, modifier = Modifier.width(320.dp),
                        placeholder = { Text(Strings.networkSearch) }, leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                        trailingIcon = if (query.isEmpty()) null else ({
                            IconButton(onClick = { query = "" }, modifier = Modifier.actionCursor()) { Icon(Icons.Outlined.Close, contentDescription = Strings.clearSearch) }
                        }),
                    )
                    if (query.isNotBlank()) {
                        Text(
                            if (matches.isEmpty()) Strings.searchNoResults else Strings.searchResults.replace("%d", Format.int(matches.size)),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    SingleChoiceSegmentedButtonRow {
                        NetworkLayout.entries.forEachIndexed { i, option ->
                            SegmentedButton(
                                selected = layout == option, onClick = { choose(option) },
                                shape = SegmentedButtonDefaults.itemShape(i, NetworkLayout.entries.size), modifier = Modifier.actionCursor(),
                            ) { Text(option.label) }
                        }
                    }
                }
                VerticalGap(8.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { NodeKind.entries.forEach { LegendDot(it.colors().first, it.label) } }
                VerticalGap(8.dp)
                NetworkGraph(view, layout, visible, positions, widths, viewport, focus, collapsed, ::toggle)
                VerticalGap(8.dp)
                Text(Strings.networkHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            KodelineCard(Modifier.width(340.dp).fillMaxHeight(), title = Strings.networkDetails, help = Strings.helpNetworkDetails) {
                val node = selectedId?.let(view::node)
                if (node == null) Text(Strings.networkSelectHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else NodeDetails(view, node)
            }
        }
    }
}

private const val ZOOM_STEP = 1.25f

// Below this zoom the relations are too small to read and only cover the edges: zoom in to see them.
private const val LABEL_MIN_SCALE = 0.6f
private val GRAPH_HEIGHT = 640.dp

// Where the graph is looked at: zoom, pan (px, from the canvas centre), the canvas size, the nodes
// dragged by hand (graph dp) and the selection. fitPending / centerPending wait for a layout.
@Stable
private class GraphViewport {
    var scale by mutableFloatStateOf(1f)
    var pan by mutableStateOf(Offset.Zero)
    var size by mutableStateOf(IntSize.Zero)
    var selected by mutableStateOf<String?>(null)
    var fitPending by mutableStateOf(true)
    var centerPending by mutableStateOf<String?>(null)
    val dragged = mutableStateMapOf<String, DpOffset>()

    fun zoom(factor: Float) { scale = (scale * factor).coerceIn(0.2f, 3f) }
}

// Each visible chip's width as drawn, for the layout: padding, icon, label and the collapse arrow.
@Composable
private fun chipWidths(view: NetworkView, visible: Set<String>, collapsed: Set<String>): Map<String, Double> {
    val measurer = rememberTextMeasurer()
    val label = MaterialTheme.typography.labelMedium
    val small = MaterialTheme.typography.labelSmall
    val density = LocalDensity.current
    return remember(visible, collapsed, label, density) {
        with(density) {
            visible.mapNotNull { id -> view.node(id)?.let { node -> id to node } }.associate { (id, node) ->
                var width = 12.dp + 16.dp + 6.dp + measurer.measure(nodeLabel(node), label).size.width.toDp() + 12.dp
                if (view.expandable(id)) width += 6.dp + 16.dp
                if (id in collapsed) width += 6.dp + measurer.measure("+${Format.int(view.reachableFrom(id).size - 1)}", small).size.width.toDp()
                id to width.value.toDouble()
            }
        }
    }
}

@Composable
private fun NetworkGraph(
    view: NetworkView,
    layout: NetworkLayout,
    visible: Set<String>,
    positions: Map<String, DpOffset>,
    widths: Map<String, Double>,
    viewport: GraphViewport,
    focus: Set<String>?,
    collapsed: Set<String>,
    onToggle: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, color = scheme.onSurfaceVariant)
    fun position(id: String): DpOffset? = viewport.dragged[id] ?: positions[id]
    fun DpOffset.toPx(): Offset = with(density) { Offset(x.toPx(), y.toPx()) }
    fun screen(p: DpOffset): Offset =
        Offset(viewport.size.width / 2f, viewport.size.height / 2f) + viewport.pan + p.toPx() * viewport.scale

    // The whole graph in view, never past 1:1; or one node in the centre, at least 1:1 so it reads.
    LaunchedEffect(positions, viewport.size, viewport.fitPending, viewport.centerPending) {
        if (viewport.size == IntSize.Zero || positions.isEmpty()) return@LaunchedEffect
        val target = viewport.centerPending?.let(::position)
        if (target != null) {
            viewport.centerPending = null
            viewport.scale = maxOf(viewport.scale, 1f)
            viewport.pan = -target.toPx() * viewport.scale
        } else if (viewport.fitPending) {
            viewport.fitPending = false
            val all = visible.mapNotNull(::position).map { it.toPx() }
            val pad = with(density) { Offset(100.dp.toPx(), 40.dp.toPx()) }
            val min = Offset(all.minOf { it.x }, all.minOf { it.y }) - pad
            val max = Offset(all.maxOf { it.x }, all.maxOf { it.y }) + pad
            viewport.scale = minOf(viewport.size.width / (max.x - min.x), viewport.size.height / (max.y - min.y), 1f).coerceAtLeast(0.2f)
            viewport.pan = -(min + max) / 2f * viewport.scale
        }
    }

    Box(
        Modifier.fillMaxWidth().height(GRAPH_HEIGHT).clip(MaterialTheme.shapes.medium).background(scheme.surface)
            .onSizeChanged { viewport.size = it }
            .pointerInput(Unit) { detectTapGestures { viewport.selected = null } }
            .pointerInput(Unit) { detectDragGestures { change, drag -> change.consume(); viewport.pan += drag } }
            // ⌘ or Ctrl + wheel zooms; the wheel alone keeps scrolling the page.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val zooming = event.keyboardModifiers.isMetaPressed || event.keyboardModifiers.isCtrlPressed
                        if (event.type == PointerEventType.Scroll && zooming) {
                            val dy = event.changes.first().scrollDelta.y
                            viewport.zoom(if (dy > 0) 1 / 1.1f else 1.1f)
                            event.changes.forEach { it.consume() }
                        }
                    }
                }
            },
    ) {
        Canvas(Modifier.matchParentSize()) {
            val half = with(density) { NetworkLayouts.NODE_HEIGHT.dp.toPx() } * viewport.scale / 2
            view.edges.filter { it.from in visible && it.to in visible }.forEach { edge ->
                val from = position(edge.from)?.let(::screen) ?: return@forEach
                val to = position(edge.to)?.let(::screen) ?: return@forEach
                val fromWidth = with(density) { (widths[edge.from] ?: 120.0).dp.toPx() } * viewport.scale
                val toWidth = with(density) { (widths[edge.to] ?: 120.0).dp.toPx() } * viewport.scale
                val dimmed = focus != null && (edge.from !in focus || edge.to !in focus)
                drawEdge(layout, from, to, fromWidth, toWidth, half, scheme.outline.copy(alpha = if (dimmed) 0.15f else 0.8f))
                if (viewport.scale < LABEL_MIN_SCALE) return@forEach
                val at = edgeLabelPoint(layout, from, to, fromWidth, toWidth, half)
                val text = measurer.measure(relationLabel(edge.relation), labelStyle.copy(color = labelStyle.color.copy(alpha = if (dimmed) 0.3f else 1f)))
                val topLeft = at - Offset(text.size.width / 2f, text.size.height / 2f)
                drawRect(scheme.surface, topLeft - Offset(3f, 2f), androidx.compose.ui.geometry.Size(text.size.width + 6f, text.size.height + 4f))
                drawText(text, topLeft = topLeft)
            }
        }
        view.nodes.filter { it.id in visible }.forEach { node ->
            val id = node.id
            val at = position(id)?.let(::screen) ?: return@forEach
            val isCollapsed = id in collapsed
            val interaction = remember(id) { MutableInteractionSource() }
            val hovered by interaction.collectIsHoveredAsState()
            Box(
                Modifier
                    .layout { measurable, _ ->
                        val chip = measurable.measure(Constraints())
                        layout(0, 0) { chip.place((at.x - chip.width / 2f).roundToInt(), (at.y - chip.height / 2f).roundToInt()) }
                    }
                    .graphicsLayer { scaleX = viewport.scale; scaleY = viewport.scale }
                    .hoverable(interaction)
                    .pointerInput(id) {
                        detectDragGestures { change, drag ->
                            change.consume()
                            val start = position(id) ?: return@detectDragGestures
                            viewport.dragged[id] = with(density) { DpOffset(start.x + drag.x.toDp(), start.y + drag.y.toDp()) }
                        }
                    }
                    .clickable(interaction, indication = null) { viewport.selected = id },
            ) {
                NodeChip(
                    node, dimmed = focus != null && id !in focus, selected = viewport.selected == id, hovered = hovered,
                    collapsible = view.expandable(id), collapsed = isCollapsed,
                    hidden = if (isCollapsed) view.reachableFrom(id).size - 1 else 0,
                    onToggle = { onToggle(id) },
                )
            }
        }
    }
}

// The end points and handles of an edge: from the side of one chip to the side of the next, level
// to level in the hierarchies, straight between the borders in the organic layout.
private fun edgeCurve(layout: NetworkLayout, from: Offset, to: Offset, fromWidth: Float, toWidth: Float, half: Float): List<Offset> = when (layout) {
    NetworkLayout.Horizontal -> {
        val start = from + Offset(fromWidth / 2, 0f)
        val end = to - Offset(toWidth / 2, 0f)
        val mid = (start.x + end.x) / 2
        listOf(start, Offset(mid, start.y), Offset(mid, end.y), end)
    }
    NetworkLayout.Vertical -> {
        val start = from + Offset(0f, half)
        val end = to - Offset(0f, half)
        val mid = (start.y + end.y) / 2
        listOf(start, Offset(start.x, mid), Offset(end.x, mid), end)
    }
    NetworkLayout.Organic -> {
        val d = to - from
        val length = d.getDistance().coerceAtLeast(1f)
        val unit = d / length
        val start = from + Offset(unit.x * minOf(fromWidth / 2, length / 3), unit.y * half)
        val end = to - Offset(unit.x * minOf(toWidth / 2, length / 3), unit.y * half)
        listOf(start, start, end, end)
    }
}

private fun DrawScope.drawEdge(layout: NetworkLayout, from: Offset, to: Offset, fromWidth: Float, toWidth: Float, half: Float, color: Color) {
    val (start, c1, c2, end) = edgeCurve(layout, from, to, fromWidth, toWidth, half)
    drawPath(Path().apply { moveTo(start.x, start.y); cubicTo(c1.x, c1.y, c2.x, c2.y, end.x, end.y) }, color, style = Stroke(width = 1.5.dp.toPx()))
    // The arrow follows the curve's last direction.
    val tail = if (c2 == end) start else c2
    val angle = atan2(end.y - tail.y, end.x - tail.x)
    val size = 10.dp.toPx()
    val arrow = Path().apply {
        moveTo(end.x, end.y)
        lineTo(end.x - size * cos(angle - PI.toFloat() / 7), end.y - size * sin(angle - PI.toFloat() / 7))
        lineTo(end.x - size * cos(angle + PI.toFloat() / 7), end.y - size * sin(angle + PI.toFloat() / 7))
        close()
    }
    drawPath(arrow, color)
}

// The relation is written at three quarters of the curve, where it reaches its target.
private fun edgeLabelPoint(layout: NetworkLayout, from: Offset, to: Offset, fromWidth: Float, toWidth: Float, half: Float): Offset {
    val (start, c1, c2, end) = edgeCurve(layout, from, to, fromWidth, toWidth, half)
    val t = 0.75f
    val u = 1 - t
    return start * (u * u * u) + c1 * (3 * u * u * t) + c2 * (3 * u * t * t) + end * (t * t * t)
}

// The arrow collapses or expands what follows from the node; collapsed, it says how many nodes hide.
@Composable
private fun NodeChip(node: NetworkNode, dimmed: Boolean, selected: Boolean, hovered: Boolean, collapsible: Boolean, collapsed: Boolean, hidden: Int, onToggle: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val (container, content) = node.kind.colors()
    val border = when {
        selected -> BorderStroke(2.dp, scheme.primary)
        hovered -> BorderStroke(1.dp, scheme.outline)
        else -> null
    }
    Surface(
        shape = CircleShape, color = container, contentColor = content, border = border,
        shadowElevation = if (selected || hovered) 4.dp else 1.dp,
        modifier = Modifier.alpha(if (dimmed) 0.25f else 1f).actionCursor(),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(node.kind.icon, contentDescription = node.kind.label, modifier = Modifier.size(16.dp))
            Text(nodeLabel(node), style = MaterialTheme.typography.labelMedium, maxLines = 1)
            if (collapsible) {
                if (collapsed) Text("+${Format.int(hidden)}", style = MaterialTheme.typography.labelSmall)
                Icon(
                    if (collapsed) Icons.Outlined.ChevronRight else Icons.Outlined.ExpandMore,
                    contentDescription = if (collapsed) Strings.expandNode else Strings.collapseNode,
                    modifier = Modifier.size(16.dp).clip(CircleShape).clickable(onClick = onToggle).actionCursor(),
                )
            }
        }
    }
}

@Composable
private fun NodeDetails(view: NetworkView, node: NetworkNode) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val details = NodeDetails.of(view, node)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(details.kind.icon, contentDescription = null, modifier = Modifier.size(16.dp), tint = muted)
            Text(details.kind.label, style = MaterialTheme.typography.labelMedium, color = muted)
        }
        Text(details.title, style = MaterialTheme.typography.titleMedium)
        details.path?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = muted) }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        details.lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
        if (details.links.isNotEmpty()) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        details.links.forEach { LinkText(it.label, it.url, emphasis = true) }
    }
}

// What each kind of node looks like here: its icon and colours (the label is shared).
private val NodeKind.icon: ImageVector get() = when (this) {
    NodeKind.Me -> Icons.Outlined.Person
    NodeKind.Sprint -> Icons.Outlined.CalendarMonth
    NodeKind.Ticket -> Icons.Outlined.TaskAlt
    NodeKind.MergeRequest -> Icons.Outlined.CallMerge
    NodeKind.Comment -> Icons.Outlined.ChatBubbleOutline
}

@Composable
private fun NodeKind.colors(): Pair<Color, Color> = MaterialTheme.colorScheme.let { scheme ->
    when (this) {
        NodeKind.Me -> scheme.primary to scheme.onPrimary
        NodeKind.Sprint -> scheme.secondaryContainer to scheme.onSecondaryContainer
        NodeKind.Ticket -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        NodeKind.MergeRequest -> scheme.primaryContainer to scheme.onPrimaryContainer
        NodeKind.Comment -> scheme.surfaceContainerHighest to scheme.onSurface
    }
}
