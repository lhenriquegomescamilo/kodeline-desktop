package io.kodeline.ui.desktop.screens.reviews

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.RateReview
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.kodeline.ui.desktop.components.ChartDetail
import io.kodeline.ui.desktop.components.ChartDetailDialog
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.kodeline.application.readmodel.ReviewMetricsView
import io.kodeline.application.readmodel.byRepository
import io.kodeline.domain.model.ReviewDirection
import io.kodeline.domain.model.ReviewOutcome
import io.kodeline.domain.model.SourceSystem
import io.kodeline.ui.presentation.Format
import io.kodeline.ui.presentation.ShellViewModel
import io.kodeline.ui.presentation.Strings
import io.kodeline.ui.presentation.UiState
import io.kodeline.ui.desktop.charts.SimpleBarChart
import io.kodeline.ui.desktop.components.Cell
import io.kodeline.ui.desktop.components.CellContent
import io.kodeline.ui.desktop.components.ChipTone
import io.kodeline.ui.desktop.components.EmptyView
import io.kodeline.ui.desktop.components.ErrorBanner
import io.kodeline.ui.desktop.components.KpiTile
import io.kodeline.ui.desktop.components.LegendDot
import io.kodeline.ui.desktop.components.LoadingView
import io.kodeline.ui.desktop.components.NoDataView
import io.kodeline.ui.desktop.components.KodelineCard
import io.kodeline.ui.desktop.components.LinkText
import io.kodeline.ui.desktop.components.PagedTable
import io.kodeline.ui.desktop.components.ScreenHeader
import io.kodeline.ui.desktop.components.SkeletonScreen
import io.kodeline.ui.desktop.components.SprintLinks
import io.kodeline.ui.desktop.components.SprintSelector
import io.kodeline.ui.desktop.components.StatusChip
import io.kodeline.ui.desktop.components.TableColumn
import io.kodeline.ui.desktop.components.VerticalGap
import io.kodeline.ui.desktop.components.actionCursor
import io.kodeline.ui.presentation.navigation.Destination
import io.kodeline.ui.desktop.theme.KodelineSpacing
import kotlin.time.Clock
import kotlinx.datetime.TimeZone
import io.kodeline.ui.presentation.screens.reviews.ReviewsViewModel

private val columns get() = listOf(
    TableColumn(Strings.colReviewedMr, 3f), TableColumn(Strings.colAuthor, 1.2f), TableColumn(Strings.colOutcome, 1.4f),
    TableColumn(Strings.colComments, 0.7f, numeric = true), TableColumn(Strings.colFirstResponse, 1f, numeric = true), TableColumn(Strings.colWhen, 0.9f),
)

@Composable
fun ReviewsScreen(vm: ReviewsViewModel, shell: ShellViewModel) {
    val state by vm.state.collectAsState()
    val syncing by shell.syncing.collectAsState()
    val direction by vm.direction.collectAsState()
    val configured by shell.configured.collectAsState()
    Column {
        ScreenHeader(Strings.reviewsTitle, Strings.reviewsSubtitle) { SprintSelector(shell) }
        VerticalGap()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = direction == ReviewDirection.Given, onClick = { vm.setDirection(ReviewDirection.Given) }, label = { Text(Strings.tabGiven) },
                leadingIcon = if (direction == ReviewDirection.Given) ({ Icon(Icons.Outlined.Check, contentDescription = null) }) else null, modifier = Modifier.actionCursor())
            FilterChip(selected = direction == ReviewDirection.Received, onClick = { vm.setDirection(ReviewDirection.Received) }, label = { Text(Strings.tabReceived) },
                leadingIcon = if (direction == ReviewDirection.Received) ({ Icon(Icons.Outlined.Check, contentDescription = null) }) else null, modifier = Modifier.actionCursor())
        }
        VerticalGap()
        if (syncing) return@Column SkeletonScreen(shell, kpis = 5)
        when (val s = state) {
            UiState.Loading -> LoadingView()
            UiState.NotConfigured -> EmptyView { shell.navigate(Destination.Settings) }
            is UiState.Failed -> ErrorBanner(s.message) { vm.refresh() }
            is UiState.Ready -> if (!configured) EmptyView { shell.navigate(Destination.Settings) } else ReviewsContent(s.data, direction)
        }
    }
}

@Composable
private fun ReviewsContent(view: ReviewMetricsView, direction: ReviewDirection) {
    val given = view.metrics.given
    val received = view.metrics.received
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KodelineSpacing.gap)) {
        KpiTile(Icons.Outlined.RateReview, Strings.kpiReviewsDone, Format.int(given.reviewsGiven), "", Modifier.weight(1f), highlighted = true, help = Strings.helpReviewsDone)
        KpiTile(Icons.Outlined.Sync, Strings.kpiFirstResponse, Format.duration(given.medianFirstResponse), Strings.medianTeamTarget.replace("%s", Format.duration(view.firstResponseTarget)), Modifier.weight(1f), help = Strings.helpFirstResponse)
        KpiTile(Icons.Outlined.EditNote, Strings.kpiCommentsPerReview, Format.decimal(given.commentsPerReview), Strings.commentsTotal.replace("%d", Format.int((given.commentsPerReview * given.reviewsGiven).toInt())), Modifier.weight(1f), help = Strings.helpCommentsPerReview)
        KpiTile(Icons.Outlined.CheckCircle, Strings.kpiApprovalRate, Format.percent(given.approvalRate), Strings.approvedAndChanges.replaceFirst("%d", given.approved.toString()).replaceFirst("%d", given.changesRequested.toString()), Modifier.weight(1f), help = Strings.helpApprovalRate)
        KpiTile(Icons.Outlined.TaskAlt, Strings.kpiIterations, received.averageIterations?.let { Format.decimal(it) } ?: "—", Strings.iterationsHint, Modifier.weight(1f), help = Strings.helpIterations)
    }
    VerticalGap()
    val now = Clock.System.now()
    val zone = TimeZone.currentSystemDefault()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KodelineSpacing.gap)) {
        Column(Modifier.weight(1.6f), verticalArrangement = Arrangement.spacedBy(KodelineSpacing.gap)) {
            val rows = if (direction == ReviewDirection.Given) view.given else view.received
            val counterpartTitle = if (direction == ReviewDirection.Given) Strings.colAuthor else Strings.colReviewer
            val cols = columns.toMutableList().also { it[1] = TableColumn(counterpartTitle, 1.2f) }
            val groups = rows.byRepository()
            if (groups.isEmpty()) KodelineCard { NoDataView() }
            groups.forEach { group ->
                KodelineCard(title = group.repository.name, subtitle = "${group.repository.fullName} · ${Format.source(group.repository.source)} · ${Strings.nReviews.replace("%d", Format.int(group.rows.size))}", help = Strings.helpReviewGroup) {
                    PagedTable(group.rows, cols) { item, column ->
                        val source = item.mergeRequest.repository.source
                        val reference = if (source == SourceSystem.GitLab) "!${item.mergeRequest.number}" else "#${item.mergeRequest.number}"
                        when (column) {
                            0 -> CellContent(cols[0]) { LinkText("$reference ${item.title ?: ""}", item.url, emphasis = true) }
                            1 -> Cell("@${item.counterpart.value}", cols[1])
                            2 -> CellContent(cols[2]) {
                                when (item.outcome) {
                                    ReviewOutcome.Approved -> StatusChip(Strings.outcomeApproved, ChipTone.Success, Icons.Outlined.CheckCircle)
                                    ReviewOutcome.ChangesRequested -> StatusChip(Strings.outcomeChanges, ChipTone.Warning, Icons.Outlined.EditNote)
                                    ReviewOutcome.Commented -> StatusChip(Strings.outcomeCommented, ChipTone.Neutral)
                                }
                            }
                            3 -> Cell(Format.int(item.comments), cols[3])
                            4 -> Cell(Format.duration(item.firstResponse), cols[4])
                            else -> Cell(Format.relative(item.submittedAt, now, zone), cols[5])
                        }
                    }
                }
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(KodelineSpacing.gap)) {
            KodelineCard(title = Strings.reviewsPerSprint, help = Strings.helpReviewsPerSprint, actions = { LegendDot(MaterialTheme.colorScheme.primary, Strings.legendReviewsGiven) }) {
                val perSprint = view.reviewsPerSprint
                var detail by remember { mutableStateOf<ChartDetail?>(null) }
                detail?.let { ChartDetailDialog(it) { detail = null } }
                if (perSprint.isEmpty()) NoDataView() else {
                    SimpleBarChart(
                        perSprint.map { it.count.toFloat() }, perSprint.map { Format.sprintShort(it.sprint.name) },
                        onClick = { i ->
                            val item = perSprint[i]
                            detail = ChartDetail(
                                title = item.sprint.name,
                                lines = listOf(
                                    Strings.detailWindow.replace("%s", Format.window(item.sprint.window)),
                                    Strings.detailSprintState.replace("%s", Format.sprintState(item.sprint.state)),
                                    Strings.nReviews.replace("%d", Format.int(item.count)),
                                ),
                                links = listOfNotNull(item.sprint.url?.let { Strings.openSprint to it }),
                            )
                        },
                    ) { i ->
                        val item = perSprint[i]
                        listOf("${item.sprint.name} · ${Format.window(item.sprint.window)}", Strings.nReviews.replace("%d", Format.int(item.count)))
                    }
                    VerticalGap(8.dp)
                    SprintLinks(perSprint.map { it.sprint })
                }
            }
            KodelineCard(title = Strings.receivedCard, subtitle = Strings.receivedSubtitle.replace("%d", received.mergeRequests.toString()), help = Strings.helpReceived) {
                listOf(
                    Strings.commentsReceived to Format.int(received.commentsReceived),
                    Strings.timeToFirstReview to Format.duration(received.medianTimeToFirstReview),
                    Strings.approvedFirstTime to Strings.ofTotal.replaceFirst("%d", received.approvedFirstTime.toString()).replaceFirst("%d", received.mergeRequests.toString()),
                    Strings.distinctReviewers to Format.int(received.distinctReviewers),
                ).forEach { (label, value) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(value, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
    }
}
