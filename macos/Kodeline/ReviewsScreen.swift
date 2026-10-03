import KodelineKit
import SwiftUI

// "Revisões": the reviews I gave or received, per repository, with the sprint's numbers on both
// sides and the reviews per sprint.
struct ReviewsScreen: View {
    let store: ReviewsStore
    let shell: ShellStore

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            ScreenHeader(T.reviewsTitle, T.reviewsSubtitle)
            Picker("", selection: Binding(get: { store.direction }, set: { store.vm.setDirection(direction: $0) })) {
                Text(T.tabGiven).tag(ReviewDirection.given)
                Text(T.tabReceived).tag(ReviewDirection.received)
            }
            .pickerStyle(.segmented)
            .labelsHidden()
            .fixedSize()
            ScreenBody(shell: shell, state: store.screen.state, kpis: 5, retry: { store.vm.refresh() }) {
                ReviewsContent(view: $0, direction: store.direction)
            }
        }
    }
}

private struct ReviewsContent: View {
    let view: ReviewMetricsView
    let direction: ReviewDirection
    @State private var detail: ChartDetail?

    var body: some View {
        let given = view.metrics.given
        let received = view.metrics.received
        VStack(alignment: .leading, spacing: 16) {
            HStack(spacing: 16) {
                KpiTile(symbol: "text.bubble", label: T.kpiReviewsDone, value: F.int(value: given.reviewsGiven), hint: "", highlighted: true, help: T.helpReviewsDone)
                KpiTile(symbol: "arrow.triangle.2.circlepath", label: T.kpiFirstResponse, value: F.duration(value: given.medianFirstResponse), hint: T.medianTeamTarget.fill(view.firstResponseTargetText), help: T.helpFirstResponse)
                KpiTile(symbol: "square.and.pencil", label: T.kpiCommentsPerReview, value: F.decimal(value: given.commentsPerReview, decimals: 1), hint: T.commentsTotal.fill(F.int(value: Int32(given.commentsPerReview * Double(given.reviewsGiven)))), help: T.helpCommentsPerReview)
                KpiTile(symbol: "checkmark.circle", label: T.kpiApprovalRate, value: F.percent(value: given.approvalRate), hint: T.approvedAndChanges.fill(given.approved, given.changesRequested), help: T.helpApprovalRate)
                KpiTile(symbol: "checkmark.seal", label: T.kpiIterations, value: received.averageIterations.map { F.decimal(value: $0.doubleValue, decimals: 1) } ?? "—", hint: T.iterationsHint, help: T.helpIterations)
            }
            Columns(1.6, 1) {
                VStack(spacing: 16) {
                    let groups = ReadModelsKt.byRepository(direction == .given ? view.given : view.received)
                    if groups.isEmpty { Card { NoDataView() } }
                    ForEach(Array(groups.enumerated()), id: \.offset) { _, group in
                        Card(group.repository.name, subtitle: "\(group.repository.fullName) · \(F.source(source: group.repository.source)) · \(T.nReviews.fill(F.int(value: Int32(group.rows.count))))", help: T.helpReviewGroup) {
                            ReviewTable(rows: group.rows, counterpart: direction == .given ? T.colAuthor : T.colReviewer)
                        }
                    }
                }
                VStack(spacing: 16) {
                    Card(T.reviewsPerSprint, help: T.helpReviewsPerSprint) {
                        Label(T.legendReviewsGiven, systemImage: "circle.fill").font(.caption).foregroundStyle(.tint)
                    } content: {
                        let perSprint = view.reviewsPerSprint
                        if perSprint.isEmpty {
                            NoDataView()
                        } else {
                            CategoryBars(
                                labels: perSprint.map { F.sprintShort(name: $0.sprint.name) },
                                values: perSprint.map { Double($0.count) },
                                valueText: { "\(perSprint[$0].count)" },
                                details: { ["\(perSprint[$0].sprint.name) · \(F.window(window: perSprint[$0].sprint.window))", T.nReviews.fill(F.int(value: perSprint[$0].count))] },
                                onSelect: { i in
                                    let item = perSprint[i]
                                    detail = ChartDetail(
                                        title: item.sprint.name,
                                        lines: [
                                            T.detailWindow.fill(F.window(window: item.sprint.window)),
                                            T.detailSprintState.fill(F.sprintState(state: item.sprint.state)),
                                            T.nReviews.fill(F.int(value: item.count)),
                                        ],
                                        links: item.sprint.url.map { [(T.openSprint, $0)] } ?? []
                                    )
                                }
                            )
                            SprintLinks(sprints: perSprint.map(\.sprint))
                        }
                    }
                    Card(T.receivedCard, subtitle: T.receivedSubtitle.fill(received.mergeRequests), help: T.helpReceived) {
                        Grid(alignment: .leading, verticalSpacing: 10) {
                            row(T.commentsReceived, F.int(value: received.commentsReceived))
                            row(T.timeToFirstReview, F.duration(value: received.medianTimeToFirstReview))
                            row(T.approvedFirstTime, T.ofTotal.fill(received.approvedFirstTime, received.mergeRequests))
                            row(T.distinctReviewers, F.int(value: received.distinctReviewers))
                        }
                    }
                }
            }
        }
        .sheet(item: $detail) { ChartDetailSheet(detail: $0) }
    }

    private func row(_ label: String, _ value: String) -> some View {
        GridRow {
            Text(label).font(.callout).foregroundStyle(.secondary)
            Text(value).font(.callout.weight(.semibold)).gridColumnAlignment(.trailing).frame(maxWidth: .infinity, alignment: .trailing)
        }
    }
}

// One repository's reviews; the second column is the author (given) or the reviewer (received).
private struct ReviewTable: View {
    let rows: [ReviewRow]
    let counterpart: String

    var body: some View {
        let now = KotlinInstant.now
        Table(rows.indexed) {
            TableColumn(T.colReviewedMr) { row in
                let request = row.value.mergeRequest
                let reference = request.repository.source == .gitLab ? "!\(request.number)" : "#\(request.number)"
                LinkText(text: "\(reference) \(row.value.title ?? "")", url: row.value.url, emphasis: true).lineLimit(1)
            }
            .width(min: 80)
            TableColumn(counterpart) { row in Text("@\(idText(row.value.counterpart))").lineLimit(1) }
                .width(105)
            TableColumn(T.colOutcome) { row in outcome(row.value.outcome) }
                .width(100)
            TableColumn(T.colComments) { row in Text(F.int(value: row.value.comments)).monospacedDigit().frame(maxWidth: .infinity, alignment: .trailing) }
                .width(45)
            TableColumn(T.colFirstResponse) { row in Text(row.value.firstResponseText).monospacedDigit().frame(maxWidth: .infinity, alignment: .trailing) }
                .width(60)
            TableColumn(T.colWhen) { row in Text(F.relative(instant: row.value.submittedAt, now: now, zone: systemZone)) }
                .width(65)
        }
        .frame(height: tableHeight(rows.count))
    }

    @ViewBuilder private func outcome(_ outcome: ReviewOutcome) -> some View {
        switch outcome {
        case .approved: StatusChip(text: T.outcomeApproved, tone: .success, symbol: "checkmark.circle")
        case .changesRequested: StatusChip(text: T.outcomeChanges, tone: .warning, symbol: "square.and.pencil")
        case .commented: StatusChip(text: T.outcomeCommented, tone: .neutral)
        }
    }
}
