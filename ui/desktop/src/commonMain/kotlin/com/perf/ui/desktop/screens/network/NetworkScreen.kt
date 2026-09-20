package com.perf.ui.desktop.screens.network

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.perf.application.readmodel.NetworkNode
import com.perf.application.readmodel.NetworkRelation
import com.perf.application.readmodel.NetworkView
import com.perf.domain.model.MergeRequestState
import com.perf.ui.desktop.Format
import com.perf.ui.desktop.ShellViewModel
import com.perf.ui.desktop.Strings
import com.perf.ui.desktop.UiState
import com.perf.ui.desktop.components.EmptyView
import com.perf.ui.desktop.components.ErrorBanner
import com.perf.ui.desktop.components.LegendDot
import com.perf.ui.desktop.components.LinkText
import com.perf.ui.desktop.components.LoadingView
import com.perf.ui.desktop.components.NoDataView
import com.perf.ui.desktop.components.PerfCard
import com.perf.ui.desktop.components.ScreenHeader
import com.perf.ui.desktop.components.SkeletonScreen
import com.perf.ui.desktop.components.SprintSelector
import com.perf.ui.desktop.components.VerticalGap
import com.perf.ui.desktop.components.actionCursor
import com.perf.ui.desktop.navigation.Destination
import com.perf.ui.desktop.statusLabel
import com.perf.ui.desktop.theme.PerfSpacing
import com.perf.ui.desktop.typeLabel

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
// viewer, so the layout and the selection restart with it.
@Composable
private fun NetworkContent(view: NetworkView) {
    if (view.isEmpty) return PerfCard { NoDataView() }
    key(view) {
        val kuiver = remember {
            buildKuiver {
                view.nodes.forEach { addNode(KuiverNode(it.id)) }
                view.edges.forEach { addEdge(KuiverEdge(it.from, it.to)) }
            }
        }
        val viewer = rememberKuiverViewerState(kuiver, LayoutConfig.Hierarchical(LayoutDirection.HORIZONTAL, levelSpacing = 220.dp, nodeSpacing = 52.dp))
        val selectedId = viewer.interaction.selectedNodeIds.firstOrNull()
        // The selected node, what follows from it and the way from me to it stay lit; the rest dims.
        val focus = remember(selectedId) { selectedId?.let { id -> view.reachableFrom(id) + view.pathFromMe(id).map { it.id } } }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(PerfSpacing.gap)) {
            PerfCard(
                Modifier.weight(1f),
                title = Strings.networkCard,
                subtitle = Strings.networkCounts.replaceFirst("%d", Format.int(view.nodes.size)).replaceFirst("%d", Format.int(view.edges.size)),
                help = Strings.helpNetwork,
                actions = {
                    IconButton(onClick = { viewer.zoomOut() }, modifier = Modifier.actionCursor()) { Icon(Icons.Outlined.ZoomOut, contentDescription = Strings.zoomOut) }
                    IconButton(onClick = { viewer.zoomIn() }, modifier = Modifier.actionCursor()) { Icon(Icons.Outlined.ZoomIn, contentDescription = Strings.zoomIn) }
                    IconButton(onClick = { viewer.centerGraph() }, modifier = Modifier.actionCursor()) { Icon(Icons.Outlined.CenterFocusStrong, contentDescription = Strings.centerGraph) }
                },
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Kind.entries.forEach { LegendDot(it.colors().first, it.label) } }
                VerticalGap(8.dp)
                NetworkGraph(view, viewer, focus)
                VerticalGap(8.dp)
                Text(Strings.networkHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            PerfCard(Modifier.width(340.dp).fillMaxHeight(), title = Strings.networkDetails, help = Strings.helpNetworkDetails) {
                val node = selectedId?.let(view::node)
                if (node == null) Text(Strings.networkSelectHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else NodeDetails(view, node)
            }
        }
    }
}

@Composable
private fun NetworkGraph(view: NetworkView, viewer: KuiverViewerState, focus: Set<String>?) {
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
                view.node(node.id)?.let { NodeChip(it, dimmed = focus != null && node.id !in focus, selected = isSelected, hovered = isHovered) }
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

@Composable
private fun NodeChip(node: NetworkNode, dimmed: Boolean, selected: Boolean, hovered: Boolean) {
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
