package io.kodeline.ui.desktop.screens.network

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
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dk.kuiver.KuiverViewerState
import com.dk.kuiver.SelectionMode
import com.dk.kuiver.model.KuiverEdge
import com.dk.kuiver.model.KuiverNode
import com.dk.kuiver.model.buildKuiver
import com.dk.kuiver.model.layout.LayoutConfig
import com.dk.kuiver.model.layout.LayoutDirection
import com.dk.kuiver.renderer.KuiverViewer
import com.dk.kuiver.renderer.KuiverViewerConfig
import com.dk.kuiver.rememberKuiverViewerState
import com.dk.kuiver.ui.EdgeContentWithLabel
import com.dk.kuiver.ui.KuiverColors
import com.dk.kuiver.ui.KuiverDefaults
import com.dk.kuiver.ui.LabelPlacement
import com.dk.kuiver.ui.LocalKuiverColors
import com.dk.kuiver.util.calculatePositionBounds
import io.kodeline.application.readmodel.NetworkNode
import io.kodeline.application.readmodel.NetworkRelation
import io.kodeline.application.readmodel.NetworkView
import io.kodeline.domain.model.MergeRequestState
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
import io.kodeline.ui.presentation.statusLabel
import io.kodeline.ui.desktop.theme.KodelineSpacing
import io.kodeline.ui.presentation.typeLabel
import io.kodeline.ui.presentation.screens.network.NetworkViewModel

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
// viewer, so the layout, the selection and the collapsed nodes restart with it; the search text
// and the chosen layout survive.
@Composable
private fun NetworkContent(view: NetworkView) {
    if (view.isEmpty) return KodelineCard { NoDataView() }
    var query by remember { mutableStateOf("") }
    var layout by remember { mutableStateOf(Layout.Horizontal) }
    key(view) {
        // Collapsed nodes hide what follows from them; the viewer gets the visible part and relayouts.
        var collapsed by remember { mutableStateOf(emptySet<String>()) }
        val visible = remember(collapsed) { view.visible(collapsed) }
        val kuiver = remember(visible) {
            buildKuiver {
                view.nodes.filter { it.id in visible }.forEach { addNode(KuiverNode(it.id)) }
                view.edges.filter { it.from in visible && it.to in visible }.forEach { addEdge(KuiverEdge(it.from, it.to)) }
            }
        }
        val viewer = rememberKuiverViewerState(kuiver, layout.config)
        var recenter by remember { mutableStateOf(false) }
        LaunchedEffect(kuiver) {
            viewer.updateKuiver(kuiver)
            if (viewer.interaction.selectedNodeIds.any { it !in visible }) viewer.interaction.clearSelection()
        }
        LaunchedEffect(viewer.layoutedKuiver) { if (recenter) { recenter = false; viewer.centerGraph() } }
        fun toggle(id: String) { collapsed = if (id in collapsed) collapsed - id else collapsed + id }
        fun expandAll() { collapsed = emptySet(); recenter = true }
        fun collapseAll() { collapsed = view.nodes.filter { it != NetworkNode.Me && view.expandable(it.id) }.map { it.id }.toSet(); recenter = true }
        fun rearrange() { viewer.clearManualPositions(); viewer.relayout(); recenter = true }
        fun choose(next: Layout) { if (next != layout) { layout = next; recenter = true } }
        val selectedId = viewer.interaction.selectedNodeIds.firstOrNull()
        // A search: the matches are expanded into view, the first one selected and brought to the centre.
        val matches = remember(query) { view.search(query).map { it.id } }
        var panTo by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(matches) {
            val first = matches.firstOrNull() ?: return@LaunchedEffect
            collapsed = collapsed - matches.flatMap { id -> view.pathFromMe(id).dropLast(1).map { it.id } }.toSet()
            viewer.interaction.select(first)
            panTo = first
        }
        LaunchedEffect(viewer.layoutedKuiver, panTo) { panTo?.let { if (viewer.centerOn(it)) panTo = null } }
        // The matches, else the selected node, stay lit with the way from me and what follows; the rest dims.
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
                    IconButton(onClick = { viewer.zoomOut() }, modifier = Modifier.actionCursor()) { Icon(Icons.Outlined.ZoomOut, contentDescription = Strings.zoomOut) }
                    IconButton(onClick = { viewer.zoomIn() }, modifier = Modifier.actionCursor()) { Icon(Icons.Outlined.ZoomIn, contentDescription = Strings.zoomIn) }
                    IconButton(onClick = { viewer.centerGraph() }, modifier = Modifier.actionCursor()) { Icon(Icons.Outlined.CenterFocusStrong, contentDescription = Strings.centerGraph) }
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
                        Layout.entries.forEachIndexed { i, option ->
                            SegmentedButton(
                                selected = layout == option, onClick = { choose(option) },
                                shape = SegmentedButtonDefaults.itemShape(i, Layout.entries.size), modifier = Modifier.actionCursor(),
                            ) { Text(option.label) }
                        }
                    }
                }
                VerticalGap(8.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Kind.entries.forEach { LegendDot(it.colors().first, it.label) } }
                VerticalGap(8.dp)
                NetworkGraph(view, viewer, focus, collapsed, ::toggle)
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

@Composable
private fun NetworkGraph(view: NetworkView, viewer: KuiverViewerState, focus: Set<String>?, collapsed: Set<String>, onToggle: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val colors = KuiverColors(edge = scheme.outline, backEdge = scheme.tertiary, labelText = scheme.onSurfaceVariant, labelBackground = scheme.surface, labelBorder = null)
    CompositionLocalProvider(LocalKuiverColors provides colors) {
        val labelStyle = KuiverDefaults.edgeLabelStyle().copy(fontSize = 10.sp, padding = 3.dp)
        val dimmedLabelStyle = labelStyle.copy(textColor = labelStyle.textColor.copy(alpha = 0.3f))
        KuiverViewer(
            state = viewer,
            modifier = Modifier.fillMaxWidth().height(640.dp).clip(MaterialTheme.shapes.medium).background(scheme.surface),
            config = KuiverViewerConfig(selectionMode = SelectionMode.SINGLE, hoverEnabled = true, nodeDragEnabled = true),
            nodeContent = { node ->
                view.node(node.id)?.let {
                    val isCollapsed = node.id in collapsed
                    NodeChip(
                        it, dimmed = focus != null && node.id !in focus, selected = isSelected, hovered = isHovered,
                        collapsible = view.expandable(node.id), collapsed = isCollapsed,
                        hidden = if (isCollapsed) view.reachableFrom(node.id).size - 1 else 0,
                        onToggle = { onToggle(node.id) },
                    )
                }
            },
            edgeContent = { edge, from, to ->
                val dimmed = focus != null && (edge.fromId !in focus || edge.toId !in focus)
                EdgeContentWithLabel(
                    from, to,
                    label = view.relation(edge.fromId, edge.toId)?.let(::relationLabel),
                    labelPlacement = LabelPlacement.END,
                    labelStyle = if (dimmed) dimmedLabelStyle else labelStyle,
                    color = colors.edge.copy(alpha = if (dimmed) 0.15f else 0.8f),
                    strokeWidth = 1.5.dp, arrowSize = 10.dp, enableCurve = true,
                )
            },
        )
    }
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
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(node.kind.icon, contentDescription = null, modifier = Modifier.size(16.dp), tint = muted)
            Text(node.kind.label, style = MaterialTheme.typography.labelMedium, color = muted)
        }
        Text(nodeLabel(node), style = MaterialTheme.typography.titleMedium)
        val path = view.pathFromMe(node.id)
        if (path.size > 1) Text(Strings.networkPath.replace("%s", path.joinToString(" → ") { nodeLabel(it) }), style = MaterialTheme.typography.bodySmall, color = muted)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        val lines: List<String>
        val links: List<Pair<String, String>>
        when (node) {
            NetworkNode.Me -> {
                lines = listOf(
                    Strings.networkMeSummary
                        .replaceFirst("%d", Format.int(view.nodes.count { it is NetworkNode.Sprint }))
                        .replaceFirst("%d", Format.int(view.nodes.count { it is NetworkNode.Ticket }))
                        .replaceFirst("%d", Format.int(view.nodes.count { it is NetworkNode.MergeRequest && it.title != null }))
                        .replaceFirst("%d", Format.int(view.edges.count { it.relation == NetworkRelation.Reviewed }))
                        .replaceFirst("%d", Format.int(view.nodes.count { it is NetworkNode.Comment })),
                )
                links = emptyList()
            }
            is NetworkNode.Sprint -> {
                lines = listOf(Strings.detailWindow.replace("%s", Format.window(node.sprint.window)), Strings.detailSprintState.replace("%s", Format.sprintState(node.sprint.state)))
                links = listOfNotNull(node.sprint.url?.let { Strings.openSprint to it })
            }
            is NetworkNode.Ticket -> {
                val ticket = node.ticket
                lines = listOf(
                    ticket.summary,
                    "${typeLabel(ticket.type)} · ${statusLabel(ticket.status)} · ${ticket.points?.let { Format.points(it) } ?: "—"}",
                    Strings.detailLinkedMergeRequests.replace("%s", Format.int(ticket.mergeRequests.size)),
                )
                links = listOfNotNull(ticket.url?.let { Strings.openTicket.replace("%s", ticket.key.value) to it })
            }
            is NetworkNode.MergeRequest -> {
                lines = listOfNotNull(
                    node.title ?: Strings.reviewOf.replace("%s", node.author.value),
                    "${Strings.detailRepository.replace("%s", node.repository)} · ${Format.source(node.ref.repository.source)}",
                    node.state?.let { Strings.detailState.replace("%s", mergeRequestStateLabel(it)) },
                    node.title?.let { Strings.detailAuthor.replace("%s", node.author.value) },
                )
                links = listOfNotNull(node.url?.let { Strings.openMergeRequest to it })
            }
            is NetworkNode.Comment -> {
                val on = view.node(node.on)
                lines = listOfNotNull(
                    on?.let { Strings.commentedOn.replace("%s", nodeLabel(it)) },
                    node.count?.let { Strings.nComments.replace("%d", Format.int(it)) },
                )
                links = when (on) {
                    is NetworkNode.Ticket -> listOfNotNull(on.ticket.url?.let { Strings.openTicket.replace("%s", on.ticket.key.value) to it })
                    is NetworkNode.MergeRequest -> listOfNotNull(on.url?.let { Strings.openMergeRequest to it })
                    NetworkNode.Me, is NetworkNode.Sprint, is NetworkNode.Comment, null -> emptyList()
                }
            }
        }
        lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
        if (links.isNotEmpty()) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        links.forEach { (label, url) -> LinkText(label, url, emphasis = true) }
    }
}

// Brings a node to the centre of the canvas, zooming in to at least 1:1 so it is readable; false
// while the node has no layout yet.
private fun KuiverViewerState.centerOn(id: String): Boolean {
    val nodes = layoutedKuiver.nodes
    val node = nodes[id] ?: return false
    if (canvasWidth == 0.dp || node.dimensions == null) return false
    val bounds = nodes.values.calculatePositionBounds()
    val target = maxOf(scale, 1f)
    updateTransform(target, DpOffset((bounds.centerX - node.position.x) * target, (bounds.centerY - node.position.y) * target), animated = true)
    return true
}

// How the nodes are arranged: levels left to right, top to bottom, or a force-directed cloud.
private enum class Layout { Horizontal, Vertical, Organic }

private val Layout.config: LayoutConfig get() = when (this) {
    Layout.Horizontal -> LayoutConfig.Hierarchical(LayoutDirection.HORIZONTAL, levelSpacing = 220.dp, nodeSpacing = 52.dp)
    Layout.Vertical -> LayoutConfig.Hierarchical(LayoutDirection.VERTICAL, levelSpacing = 120.dp, nodeSpacing = 150.dp)
    Layout.Organic -> LayoutConfig.ForceDirected(iterations = 300)
}

private val Layout.label: String get() = when (this) {
    Layout.Horizontal -> Strings.layoutHorizontal
    Layout.Vertical -> Strings.layoutVertical
    Layout.Organic -> Strings.layoutOrganic
}

// What each kind of node looks like: colour, icon and legend text.
private enum class Kind { Me, Sprint, Ticket, MergeRequest, Comment }

private val NetworkNode.kind: Kind get() = when (this) {
    NetworkNode.Me -> Kind.Me
    is NetworkNode.Sprint -> Kind.Sprint
    is NetworkNode.Ticket -> Kind.Ticket
    is NetworkNode.MergeRequest -> Kind.MergeRequest
    is NetworkNode.Comment -> Kind.Comment
}

private val Kind.icon: ImageVector get() = when (this) {
    Kind.Me -> Icons.Outlined.Person
    Kind.Sprint -> Icons.Outlined.CalendarMonth
    Kind.Ticket -> Icons.Outlined.TaskAlt
    Kind.MergeRequest -> Icons.Outlined.CallMerge
    Kind.Comment -> Icons.Outlined.ChatBubbleOutline
}

private val Kind.label: String get() = when (this) {
    Kind.Me -> Strings.networkMe
    Kind.Sprint -> Strings.kindSprint
    Kind.Ticket -> Strings.kindTicket
    Kind.MergeRequest -> Strings.kindMergeRequest
    Kind.Comment -> Strings.kindComment
}

@Composable
private fun Kind.colors(): Pair<Color, Color> = MaterialTheme.colorScheme.let { scheme ->
    when (this) {
        Kind.Me -> scheme.primary to scheme.onPrimary
        Kind.Sprint -> scheme.secondaryContainer to scheme.onSecondaryContainer
        Kind.Ticket -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        Kind.MergeRequest -> scheme.primaryContainer to scheme.onPrimaryContainer
        Kind.Comment -> scheme.surfaceContainerHighest to scheme.onSurface
    }
}

private fun nodeLabel(node: NetworkNode): String = when (node) {
    NetworkNode.Me -> Strings.networkMe
    is NetworkNode.Sprint -> node.sprint.name
    is NetworkNode.Ticket -> node.ticket.key.value
    is NetworkNode.MergeRequest -> node.reference
    is NetworkNode.Comment -> node.count?.let { Strings.nComments.replace("%d", Format.int(it)) } ?: Strings.kindComment
}

private fun relationLabel(relation: NetworkRelation): String = when (relation) {
    NetworkRelation.WorkedOn -> Strings.relationWorkedOn
    NetworkRelation.HasTickets -> Strings.relationHasTickets
    NetworkRelation.HasMergeRequests -> Strings.relationHasMergeRequests
    NetworkRelation.Commented -> Strings.relationCommented
    NetworkRelation.Reviewed -> Strings.relationReviewed
    NetworkRelation.Left -> Strings.relationLeft
}

private fun mergeRequestStateLabel(state: MergeRequestState): String = when (state) {
    MergeRequestState.Merged -> Strings.stateMerged
    MergeRequestState.Open -> Strings.stateInReview
    MergeRequestState.Closed -> Strings.stateClosed
}
