import Charts
import KodelineKit
import SwiftUI

// "Meu desempenho": the sprint's scorecard, velocity per sprint, contributions per repository and
// the latest activity.
struct OverviewScreen: View {
    let store: ScreenStore<PerformanceOverview>
    let shell: ShellStore

    var body: some View {
        VStack(alignment: .leading, spacing: 24) {
            ScreenHeader(T.overviewTitle, T.overviewSubtitle)
            ScreenBody(shell: shell, state: store.state, kpis: 4, retry: { store.vm.refresh() }) { OverviewContent(overview: $0) }
        }
    }
}

private struct OverviewContent: View {
    let overview: PerformanceOverview
    @State private var detail: ChartDetail?

    var body: some View {
        let card = overview.scorecard
        let zone = systemZone
        VStack(alignment: .leading, spacing: 16) {
            HStack(spacing: 16) {
                let delta = card?.deltaCommitsVsPreviousSprint?.doubleValue
                KpiTile(
                    symbol: "point.topleft.down.to.point.bottomright.curvepath", label: T.kpiCommits, value: F.int(value: card?.commits ?? 0),
                    hint: delta.map { "\(F.signed(value: $0, decimals: 0))% \(T.kpiVsPreviousSprint)" } ?? "—",
                    hintSymbol: delta.map { $0 >= 0 ? "arrow.up.right" : "arrow.down.right" }, help: T.helpKpiCommits
                )
                KpiTile(symbol: "arrow.triangle.merge", label: T.kpiMergedPrs, value: F.int(value: card?.mergeRequestsMerged ?? 0), hint: "\(card?.reviewsGiven ?? 0) \(T.kpiReviewsGiven)", help: T.helpKpiMergedPrs)
                KpiTile(symbol: "checkmark.circle", label: T.kpiTicketsDone, value: F.int(value: card?.ticketsDone ?? 0), hint: "\(T.kpiAverageCycle) \(F.cycleTime(value: card?.averageCycleTime))", help: T.helpKpiTicketsDone)
                KpiTile(
                    symbol: "gauge.with.dots.needle.67percent", label: T.kpiVelocity, value: F.points(value: card?.pointsDelivered ?? 0),
                    hint: "\(T.kpiAverage8): \(F.points(value: Int32(overview.velocity.average)))", highlighted: true, help: T.helpKpiVelocity
                )
            }
            Columns(1.4, 1) {
                VStack(spacing: 16) {
                    Card(T.velocityBySprint, subtitle: T.velocityBySprintSubtitle, help: T.helpVelocityBySprint) {
                        Label(T.legendDeliveredPoints, systemImage: "circle.fill").font(.caption).foregroundStyle(.tint)
                    } content: {
                        VelocityLine(overview: overview) { detail = $0 }
                    }
                    Card(T.contributionsByRepository, help: T.helpContributionsByRepository) {
                        SprintLinks(sprints: overview.sprints)
                        let items = card?.contributionsByRepository ?? []
                        if items.isEmpty { NoDataView() } else { RepositoryGrid(items: items, columns: 2) { overview.commitsByRepository[$0] ?? [] } }
                    }
                }
                Card(T.recentActivity, help: T.helpRecentActivity) {
                    if overview.recentActivity.isEmpty { NoDataView() }
                    ForEach(Array(overview.recentActivity.enumerated()), id: \.offset) { _, activity in
                        HStack(alignment: .top, spacing: 12) {
                            Image(systemName: activity.kind.symbol).foregroundStyle(.tint).frame(width: 20)
                            LinkText(text: activity.title, url: activity.url, secondary: "\(F.source(source: activity.source)) · \(activity.context) · \(F.relative(instant: activity.occurredAt, now: KotlinInstant.now, zone: zone))")
                        }
                        .padding(.vertical, 4)
                    }
                    Divider()
                    Label(lastSync(zone: zone), systemImage: "checkmark.icloud").font(.caption).foregroundStyle(.secondary)
                }
            }
        }
        .sheet(item: $detail) { ChartDetailSheet(detail: $0) }
    }

    private func lastSync(zone: Kotlinx_datetimeTimeZone) -> String {
        let completed = overview.lastSync.filter { $0.value.outcome is SyncOutcomeCompleted }
        let last = completed.values.max { $0.finishedAt.compareTo(other: $1.finishedAt) < 0 }
        let sources = completed.keys.map { F.source(source: $0) }.sorted().joined(separator: ", ")
        return "\(T.lastSync): \(last.map { F.time(instant: $0.finishedAt, zone: zone) } ?? T.never)\(sources.isEmpty ? "" : " · \(sources)")"
    }
}

// Delivered points per sprint, oldest first; a click opens the sprint's numbers.
private struct VelocityLine: View {
    let overview: PerformanceOverview
    let onSelect: (ChartDetail) -> Void

    var body: some View {
        let series = overview.velocity.series
        if series.isEmpty {
            NoDataView()
        } else {
            Chart(Array(series.enumerated()), id: \.offset) { index, point in
                LineMark(x: .value("Sprint", F.sprintShort(name: point.sprint.name)), y: .value(T.legendDeliveredPoints, point.delivered))
                    .interpolationMethod(.monotone)
                    .foregroundStyle(.tint)
                PointMark(x: .value("Sprint", F.sprintShort(name: point.sprint.name)), y: .value(T.legendDeliveredPoints, point.delivered))
                    .foregroundStyle(.tint)
                    .annotation(position: .top) { Text("\(point.delivered)").font(.caption2).foregroundStyle(.secondary) }
            }
            .frame(height: 220)
            .chartOverlay { proxy in
                GeometryReader { geometry in
                    Rectangle().fill(.clear).contentShape(Rectangle()).onTapGesture { location in
                        guard let frame = proxy.plotFrame else { return }
                        let x = location.x - geometry[frame].origin.x
                        guard let label: String = proxy.value(atX: x),
                              let point = series.first(where: { F.sprintShort(name: $0.sprint.name) == label }) else { return }
                        onSelect(ChartDetail(
                            title: point.sprint.name,
                            lines: [
                                T.detailWindow.fill(F.window(window: point.sprint.window)),
                                T.detailSprintState.fill(F.sprintState(state: point.sprint.state)),
                                T.detailCommitted.fill(F.points(value: point.committed)),
                                T.detailDelivered.fill(F.points(value: point.delivered)),
                                T.detailPredictability.fill(F.percent(value: point.predictability)),
                            ],
                            links: overview.sprintLinks[point.sprint.id as! AnyHashable].map { [(T.openSprint, $0)] } ?? []
                        ))
                    }
                }
            }
        }
    }
}

// Every sprint of a selection, on one scrollable line, each opening in Jira.
struct SprintLinks: View {
    let sprints: [SprintOption]

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 16) {
                ForEach(Array(sprints.enumerated()), id: \.offset) { _, sprint in
                    LinkText(text: "\(sprint.name) · \(F.window(window: sprint.window))", url: sprint.url)
                }
            }
        }
    }
}

// Contributions per repository: the count, its share and a bar against the busiest; the commits
// open in a sheet when they are listed.
struct RepositoryGrid: View {
    let items: [RepositoryContributions]
    var columns = 3
    var commitsOf: (RepositoryRef) -> [CommitRow] = { _ in [] }
    @State private var showing: RepositoryRef?

    var body: some View {
        let max = Swift.max(items.map(\.count).max() ?? 1, 1)
        let total = Swift.max(items.map(\.count).reduce(0, +), 1)
        LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 12, alignment: .top), count: columns), spacing: 12) {
            ForEach(Array(items.enumerated()), id: \.offset) { _, item in
                let commits = commitsOf(item.repository)
                VStack(alignment: .leading, spacing: 6) {
                    Text(item.repository.name).font(.subheadline.weight(.semibold)).lineLimit(1)
                    Text(item.repository.namespace).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                    HStack(alignment: .lastTextBaseline, spacing: 6) {
                        Text(F.int(value: item.count)).font(.title2.weight(.semibold)).monospacedDigit()
                        Text(F.percent(value: KotlinDouble(value: Double(item.count) / Double(total)))).font(.caption).foregroundStyle(.secondary)
                    }
                    ProgressView(value: Double(item.count), total: Double(max))
                    HStack(spacing: 4) {
                        if commits.isEmpty {
                            Text("\(F.int(value: item.commits)) \(T.commitsShort)").foregroundStyle(.secondary)
                        } else {
                            Button("\(F.int(value: item.commits)) \(T.commitsShort)") { showing = item.repository }.buttonStyle(.link)
                        }
                        Text("· \(F.int(value: item.mergeRequests)) \(T.mrsShort)").foregroundStyle(.secondary)
                    }
                    .font(.caption)
                }
                .padding(12)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(.background, in: RoundedRectangle(cornerRadius: 10))
            }
        }
        .sheet(item: Binding(get: { showing.map(IdentifiedRepository.init) }, set: { showing = $0?.repository })) { shown in
            CommitsSheet(repository: shown.repository, commits: commitsOf(shown.repository))
        }
    }
}

private struct IdentifiedRepository: Identifiable {
    let repository: RepositoryRef
    var id: String { repository.fullName }
}

struct CommitsSheet: View {
    let repository: RepositoryRef
    let commits: [CommitRow]
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(T.commitsIn.fill(repository.name)).font(.title3.weight(.semibold))
            Text("\(repository.fullName) · \(F.source(source: repository.source)) · \(T.nCommits.fill(F.int(value: Int32(commits.count))))").font(.caption).foregroundStyle(.secondary)
            List(commits, id: \.sha) { commit in
                LinkText(text: commit.message, url: commit.url, secondary: "\(commit.sha.prefix(7)) · \(commit.branch) · \(F.time(instant: commit.occurredAt, zone: systemZone))", emphasis: true)
            }
            .frame(height: 380)
            HStack { Spacer(); Button(T.close) { dismiss() }.keyboardShortcut(.defaultAction) }
        }
        .padding(20)
        .frame(width: 600)
    }
}

extension ActivityKind {
    var symbol: String {
        switch self {
        case .commit: "point.topleft.down.to.point.bottomright.curvepath"
        case .mergeRequest: "arrow.triangle.merge"
        case .review: "text.bubble"
        case .ticket: "checkmark.circle"
        }
    }
}
