package io.kodeline.ui.desktop.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.kodeline.application.readmodel.CommitRow
import io.kodeline.application.readmodel.SprintOption
import io.kodeline.domain.model.RepositoryContributions
import io.kodeline.domain.model.RepositoryRef
import io.kodeline.ui.presentation.Format
import io.kodeline.ui.presentation.ShellViewModel
import io.kodeline.ui.presentation.Strings
import io.kodeline.ui.desktop.theme.KodelineSpacing
import io.kodeline.ui.desktop.theme.extended
import kotlinx.datetime.TimeZone

@Composable
fun ScreenHeader(title: String, subtitle: String, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(KodelineSpacing.tableGap), verticalAlignment = Alignment.CenterVertically, content = trailing)
    }
}

// help: what the card shows, behind a "?" that opens on click.
@Composable
fun KodelineCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    subtitle: String? = null,
    container: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    help: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(modifier, shape = MaterialTheme.shapes.medium, colors = CardDefaults.cardColors(containerColor = container)) {
        Column(Modifier.padding(KodelineSpacing.card)) {
            if (title != null || help != null) {
                CardHeader(
                    title = {
                        Column {
                            if (title != null) Text(title, style = MaterialTheme.typography.titleMedium)
                            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    actions = {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            actions()
                            if (help != null) HelpTip(help)
                        }
                    },
                )
                Spacer(Modifier.height(if (title != null) KodelineSpacing.gap else 4.dp))
            }
            content()
        }
    }
}

// A question mark that explains a card; the text shows on click and closes on click outside.
// A card's title and its actions (legends, buttons) on one line while the title keeps at least a
// third of the width; otherwise the actions go under it, instead of squeezing the title into a
// column of syllables. A Layout, not a FlowRow, which lost the header under IntrinsicSize.Min.
@Composable
private fun CardHeader(title: @Composable () -> Unit, actions: @Composable () -> Unit) {
    Layout(contents = listOf(title, actions), modifier = Modifier.fillMaxWidth()) { (titles, rest), constraints ->
        val width = constraints.maxWidth
        val gap = 8.dp.roundToPx()
        val action = rest.firstOrNull()?.measure(Constraints(maxWidth = width))
        val actionWidth = action?.width ?: 0
        val sameLine = action == null || width - actionWidth - gap >= width / 3
        val titleWidth = if (sameLine && action != null) width - actionWidth - gap else width
        val text = titles.first().measure(Constraints(minWidth = titleWidth, maxWidth = titleWidth))
        val actionHeight = action?.height ?: 0
        val height = if (sameLine) maxOf(text.height, actionHeight) else text.height + gap + actionHeight
        layout(width, height) {
            if (sameLine) {
                text.place(0, (height - text.height) / 2)
                action?.place(width - actionWidth, (height - actionHeight) / 2)
            } else {
                text.place(0, 0)
                action?.place(0, text.height + gap)
            }
        }
    }
}

@Composable
fun HelpTip(text: String) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.size(24.dp).actionCursor()) {
            Icon(Icons.AutoMirrored.Outlined.HelpOutline, contentDescription = Strings.help, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.widthIn(max = 320.dp).padding(horizontal = 16.dp, vertical = 8.dp))
        }
    }
}

// A blocked control says why on hover; `reason` null means it is not blocked and nothing wraps it.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LockedTip(reason: String?, content: @Composable () -> Unit) {
    if (reason == null) return content()
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(reason) } },
        state = rememberTooltipState(),
        content = content,
    )
}

// The padlock every blocked control shows.
@Composable
fun LockIcon(modifier: Modifier = Modifier) {
    Icon(Icons.Outlined.Lock, contentDescription = Strings.locked, modifier = modifier.size(18.dp))
}

@Composable
fun KpiTile(
    icon: ImageVector,
    label: String,
    value: String,
    hint: String,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    hintIcon: ImageVector? = null,
    help: String? = null,
) {
    val container = if (highlighted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer
    val content = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    Surface(modifier, shape = MaterialTheme.shapes.medium, color = container, contentColor = content) {
        Column(Modifier.padding(KodelineSpacing.card)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (help != null) HelpTip(help)
            }
            Spacer(Modifier.height(8.dp))
            Text(value, style = MaterialTheme.typography.displaySmall)
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (hintIcon != null) Icon(hintIcon, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

enum class ChipTone { Success, Info, Warning, Neutral, Error }

@Composable
fun StatusChip(text: String, tone: ChipTone, icon: ImageVector? = null) {
    val (container, content) = when (tone) {
        ChipTone.Success -> MaterialTheme.extended.successContainer to MaterialTheme.extended.onSuccessContainer
        ChipTone.Info -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        ChipTone.Warning -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        ChipTone.Neutral -> MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
        ChipTone.Error -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    }
    Surface(shape = RoundedCornerShape(8.dp), color = container, contentColor = content) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp))
            // A chip is one line: in a narrow cell it is cut, never broken into a column of syllables.
            Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
    }
}

// Column definition for the simple tables: weight and optional right alignment for numbers.
data class TableColumn(val title: String, val weight: Float = 1f, val numeric: Boolean = false)

@Composable
fun KodelineTable(columns: List<TableColumn>, rowCount: Int, cell: @Composable RowScope.(row: Int, column: Int) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(KodelineSpacing.tableGap)) {
            columns.forEach { column ->
                Text(
                    column.title,
                    modifier = Modifier.weight(column.weight),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = if (column.numeric) androidx.compose.ui.text.style.TextAlign.End else androidx.compose.ui.text.style.TextAlign.Start,
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        for (row in 0 until rowCount) {
            val background = if (row % 2 == 1) MaterialTheme.colorScheme.surfaceContainer else Color.Transparent
            Row(
                Modifier.fillMaxWidth().background(background, RoundedCornerShape(8.dp)).padding(vertical = 10.dp, horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(KodelineSpacing.tableGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                columns.indices.forEach { column -> cell(row, column) }
            }
        }
    }
}

@Composable
fun RowScope.Cell(text: String, column: TableColumn, emphasis: Boolean = false, secondary: String? = null) {
    Column(Modifier.weight(column.weight)) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (emphasis) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = if (column.numeric) androidx.compose.ui.text.style.TextAlign.End else androidx.compose.ui.text.style.TextAlign.Start,
            modifier = Modifier.fillMaxWidth(),
        )
        if (secondary != null) Text(secondary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun RowScope.CellContent(column: TableColumn, content: @Composable () -> Unit) {
    Box(Modifier.weight(column.weight), contentAlignment = if (column.numeric) Alignment.CenterEnd else Alignment.CenterStart) { content() }
}

// Text with an "open in browser" affordance when a link exists.
@Composable
fun LinkText(text: String, url: String?, emphasis: Boolean = false, secondary: String? = null) {
    val uriHandler = LocalUriHandler.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Column(Modifier.weight(1f, fill = false)) {
            Text(
                text, style = MaterialTheme.typography.bodyMedium, fontWeight = if (emphasis) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (url != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier = if (url != null) Modifier.clickable { uriHandler.openUri(url) }.actionCursor() else Modifier,
            )
            if (secondary != null) Text(secondary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (url != null) {
            IconButton(onClick = { uriHandler.openUri(url) }, modifier = Modifier.size(24.dp).actionCursor()) {
                Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = Strings.openLink, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

// A table paginated on the client: page state lives with the card that shows it.
@Composable
fun <T> PagedTable(rows: List<T>, columns: List<TableColumn>, pageSize: Int = 5, cell: @Composable RowScope.(item: T, column: Int) -> Unit) {
    var page by remember(rows.size) { mutableStateOf(1) }
    val pageCount = if (rows.isEmpty()) 1 else (rows.size + pageSize - 1) / pageSize
    val shown = rows.drop((page - 1) * pageSize).take(pageSize)
    KodelineTable(columns, shown.size) { row, column -> cell(shown[row], column) }
    if (pageCount > 1) {
        Spacer(Modifier.height(8.dp))
        val from = (page - 1) * pageSize + 1
        Pager(page, pageCount, from, from + shown.size - 1, rows.size, onPrevious = { page-- }, onNext = { page++ })
    }
}

// One card per repository: how much of the period's work went there, with a progress bar
// against the busiest repository and the commits / merge requests split. The commits open a
// dialog listing them when `commitsOf` knows them.
@Composable
fun RepositoryCards(items: List<RepositoryContributions>, perRow: Int = 3, commitsOf: (RepositoryRef) -> List<CommitRow> = { emptyList() }) {
    val max = items.maxOfOrNull { it.count }?.takeIf { it > 0 } ?: 1
    val total = items.sumOf { it.count }.takeIf { it > 0 } ?: 1
    var showing by remember { mutableStateOf<RepositoryRef?>(null) }
    showing?.let { repository -> CommitsDialog(repository, commitsOf(repository)) { showing = null } }
    Column(verticalArrangement = Arrangement.spacedBy(KodelineSpacing.tableGap)) {
        items.chunked(perRow).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KodelineSpacing.tableGap)) {
                row.forEach { item ->
                    Surface(Modifier.weight(1f), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
                        Column(Modifier.padding(KodelineSpacing.tableGap)) {
                            Text(item.repository.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(item.repository.namespace, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(Format.int(item.count), style = MaterialTheme.typography.headlineSmall)
                                Text(Format.percent(item.count.toDouble() / total), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp))
                            }
                            Spacer(Modifier.height(6.dp))
                            LinearProgressIndicator(progress = { item.count.toFloat() / max }, modifier = Modifier.fillMaxWidth(), trackColor = MaterialTheme.colorScheme.surfaceContainerHighest)
                            Spacer(Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                val listable = commitsOf(item.repository).isNotEmpty()
                                Text(
                                    "${Format.int(item.commits)} ${Strings.commitsShort}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (listable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = if (listable) FontWeight.Medium else FontWeight.Normal,
                                    modifier = if (listable) Modifier.clickable { showing = item.repository }.actionCursor() else Modifier,
                                )
                                Text("· ${Format.int(item.mergeRequests)} ${Strings.mrsShort}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
fun Pager(page: Int, pageCount: Int, from: Int, to: Int, total: Int, onPrevious: () -> Unit, onNext: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
        Text("$from–$to ${Strings.pageOf} $total", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        IconButton(onClick = onPrevious, enabled = page > 1, modifier = Modifier.actionCursor()) { Icon(Icons.Outlined.ChevronLeft, contentDescription = null) }
        IconButton(onClick = onNext, enabled = page < pageCount, modifier = Modifier.actionCursor()) { Icon(Icons.Outlined.ChevronRight, contentDescription = null) }
    }
}

// A button that blocks itself and shows a loading indicator while its action runs; with a
// `lockedReason` it stays blocked behind a padlock and says why on hover.
@Composable
fun LoadingButton(
    text: String,
    onClick: () -> Unit,
    loading: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    outlined: Boolean = false,
    icon: ImageVector? = null,
    lockedReason: String? = null,
) {
    val content: @Composable RowScope.() -> Unit = {
        if (loading) ShortWait(18.dp, LocalContentColor.current)
        else if (lockedReason != null) LockIcon()
        else if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        if (loading || icon != null || lockedReason != null) Spacer(Modifier.width(8.dp))
        Text(text)
    }
    val active = enabled && !loading && lockedReason == null
    LockedTip(lockedReason) {
        if (outlined) OutlinedButton(onClick = onClick, enabled = active, modifier = modifier.actionCursor(), content = content)
        else Button(onClick = onClick, enabled = active, modifier = modifier.actionCursor(), content = content)
    }
}

// Placeholder blocks that pulse while a sync is running, under the cycle's progress (the fraction
// of sources finished); the real content replaces them when it ends.
@Composable
fun SkeletonBlock(modifier: Modifier, alpha: Float) {
    Box(modifier.alpha(alpha).background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.medium))
}

@Composable
fun SkeletonScreen(shell: ShellViewModel, kpis: Int = 4, caption: String = Strings.syncingSkeleton) {
    val activity by shell.syncActivity.collectAsState()
    val enabled by shell.enabledSources.collectAsState()
    val transition = rememberInfiniteTransition()
    val alpha by transition.animateFloat(0.35f, 0.9f, infiniteRepeatable(tween(900), RepeatMode.Reverse))
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KodelineSpacing.gap)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ShortWait(20.dp, MaterialTheme.colorScheme.primary)
            Text(caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        SyncProgressBar(activity.progress(enabled))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KodelineSpacing.gap)) {
            repeat(kpis) { SkeletonBlock(Modifier.weight(1f).height(112.dp), alpha) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KodelineSpacing.gap)) {
            SkeletonBlock(Modifier.weight(1.4f).height(280.dp), alpha)
            SkeletonBlock(Modifier.weight(1f).height(280.dp), alpha)
        }
        SkeletonBlock(Modifier.fillMaxWidth().height(200.dp), alpha)
    }
}

@Composable
fun LoadingView() {
    Column(Modifier.fillMaxWidth().padding(KodelineSpacing.content), horizontalAlignment = Alignment.CenterHorizontally) {
        ShortWait(48.dp, MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(KodelineSpacing.gap))
        Text(Strings.loading, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun EmptyView(onGoToSettings: () -> Unit) {
    KodelineCard(Modifier.fillMaxWidth()) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(KodelineSpacing.content)) {
            Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(KodelineSpacing.gap))
            Text(Strings.emptyTitle, style = MaterialTheme.typography.titleMedium)
            Text(Strings.emptyHint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(KodelineSpacing.gap))
            Button(onClick = onGoToSettings, modifier = Modifier.actionCursor()) { Text(Strings.emptyCta) }
        }
    }
}

@Composable
fun NoDataView() {
    Text(Strings.noDataInPeriod, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(KodelineSpacing.gap))
}

@Composable
fun ErrorBanner(message: String, onRetry: (() -> Unit)?) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer) {
        Row(Modifier.padding(horizontal = KodelineSpacing.gap, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.Warning, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            if (onRetry != null) TextButton(onClick = onRetry, modifier = Modifier.actionCursor()) { Text(Strings.retry) }
        }
    }
}

@Composable
fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(10.dp).background(color, RoundedCornerShape(2.dp)))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun VerticalGap(height: androidx.compose.ui.unit.Dp = KodelineSpacing.gap) = Spacer(Modifier.height(height))

@Composable
fun HorizontalGap(width: androidx.compose.ui.unit.Dp = KodelineSpacing.gap) = Spacer(Modifier.width(width))

// The commits behind a repository card, each linking to the commit page.
@Composable
fun CommitsDialog(repository: RepositoryRef, commits: List<CommitRow>, onDismiss: () -> Unit) {
    val zone = TimeZone.currentSystemDefault()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Strings.commitsIn.replace("%s", repository.name)) },
        text = {
            Column(Modifier.fillMaxWidth().width(560.dp)) {
                Text(
                    "${repository.fullName} · ${Format.source(repository.source)} · ${Strings.nCommits.replace("%d", Format.int(commits.size))}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
                    items(commits, key = { it.sha }) { commit ->
                        Box(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                            LinkText(commit.message, commit.url, emphasis = true, secondary = "${commit.sha.take(7)} · ${commit.branch} · ${Format.time(commit.occurredAt, zone)}")
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.actionCursor()) { Text(Strings.close) } },
    )
}

// A sprint named in full ("CUS Sprint 57 · 3–16 set") linking to it in Jira when it came from there.
@Composable
fun SprintLink(option: SprintOption, emphasis: Boolean = false) {
    LinkText("${option.name} · ${Format.window(option.window)}", option.url, emphasis = emphasis)
}

// Every sprint of a selection, on one scrollable line.
@Composable
fun SprintLinks(options: List<SprintOption>) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        options.forEach { SprintLink(it) }
    }
}

// What a chart element stands for: the lines of its tooltip and the links to open it where it lives.
data class ChartDetail(val title: String, val lines: List<String>, val links: List<Pair<String, String>> = emptyList())

@Composable
fun ChartDetailDialog(detail: ChartDetail, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(detail.title) },
        text = {
            Column(Modifier.width(480.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                detail.lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                if (detail.links.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    detail.links.forEach { (label, url) -> LinkText(label, url, emphasis = true) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.actionCursor()) { Text(Strings.close) } },
    )
}
