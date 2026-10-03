import Charts
import KodelineKit
import SwiftUI

// "Contribuições em código": my merge requests, commits and reviews, filtered by source, state and
// text; the time each merge request took, how dense they are, and a card per repository whose
// table opens on demand.
struct CodeScreen: View {
    let store: ContributionsStore
    let shell: ShellStore

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            ScreenHeader(T.contributionsTitle, T.contributionsSubtitle)
            CodeFilters(store: store)
            ScreenBody(shell: shell, state: store.screen.state, kpis: 3, retry: { store.vm.refresh() }) {
                CodeContent(view: $0, state: store.query.state)
            }
        }
    }
}

private struct CodeFilters: View {
    let store: ContributionsStore
    @State private var text = ""

    var body: some View {
        HStack(spacing: 8) {
            ForEach([SourceSystem.gitLab, .gitHub], id: \.self) { source in
                Toggle(F.source(source: source), isOn: Binding(get: { store.query.sources.contains(source) }, set: { _ in store.vm.toggleSource(source: source) }))
                    .toggleStyle(.button)
            }
            Picker("", selection: Binding(get: { store.query.state }, set: { store.vm.setState(state: $0) })) {
                Text(T.filterMerged).tag(ContributionStateFilter.merged)
                Text(T.filterOpen).tag(ContributionStateFilter.open)
                Text(T.filterReviews).tag(ContributionStateFilter.reviews)
            }
            .pickerStyle(.segmented)
            .labelsHidden()
            .fixedSize()
            TextField(T.searchPlaceholder, text: $text)
                .textFieldStyle(.roundedBorder)
                .onChange(of: text) { store.vm.setText(text: text) }
        }
        .onAppear { text = store.query.text ?? "" }
    }
}

// Bars past this many would be unreadable: the chart keeps the most recently merged ones.
private let maxMergeBars = 30

private struct CodeContent: View {
    let view: ContributionsView
    let state: ContributionStateFilter
    @State private var selected: String?
    @State private var detail: ChartDetail?

    var body: some View {
        let kpis = view.kpis
        VStack(alignment: .leading, spacing: 16) {
            HStack(spacing: 16) {
                KpiTile(symbol: "arrow.triangle.merge", label: T.kpiMergedPrs, value: F.int(value: kpis.merged), hint: "\(T.kpiMedianToMerge): \(F.duration(value: kpis.medianTimeToMerge))", help: T.helpCodeKpiMerged)
                KpiTile(symbol: "checkmark", label: T.kpiLinesChanged, value: "+\(F.int(value: kpis.linesAdded)) / −\(F.int(value: kpis.linesRemoved))", hint: "", help: T.helpCodeKpiLines)
                KpiTile(symbol: "text.bubble", label: T.kpiReviewsToColleagues, value: F.int(value: kpis.reviewsGiven), hint: "\(T.kpiAverageResponse): \(F.duration(value: kpis.averageFirstResponse))", help: T.helpCodeKpiReviews)
            }
            TimeToMergeCard(items: Array(view.timeToMerge.suffix(maxMergeBars))) { detail = $0 }
            if state != .reviews {
                DensityCard(rows: view.groups.flatMap(\.rows).filter { $0.kind == .mergeRequest }) { detail = $0 }
            }
            if view.groups.isEmpty { Card { NoDataView() } }
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 12, alignment: .top), count: 3), spacing: 12) {
                ForEach(Array(view.groups.enumerated()), id: \.offset) { _, group in
                    RepositoryGroupCard(group: group, open: selected == group.repository) {
                        selected = selected == group.repository ? nil : group.repository
                    }
                }
            }
            if let group = view.groups.first(where: { $0.repository == selected }) {
                Card(group.name, subtitle: "\(group.repository) · \(F.source(source: group.source)) · \(T.nContributions.fill(F.int(value: Int32(group.rows.count))))", help: T.helpContributionTable) {
                    Button(T.hide) { selected = nil }
                } content: {
                    ContributionTable(rows: group.rows)
                }
            }
        }
        .sheet(item: $detail) { ChartDetailSheet(detail: $0) }
    }
}

// How long my merged MRs / PRs stayed open, one bar each (hours), newest merge last.
private struct TimeToMergeCard: View {
    let items: [MergeDuration]
    let onSelect: (ChartDetail) -> Void

    var body: some View {
        Card(T.timeToMergeTitle, subtitle: T.timeToMergeSubtitle, help: T.helpTimeToMerge) {
            Label(T.legendTimeToMerge, systemImage: "circle.fill").font(.caption).foregroundStyle(.tint)
        } content: {
            if items.isEmpty {
                NoDataView()
            } else {
                Text(MergeDurationsKt.mergeDurationsSummary(items: items)).font(.caption).foregroundStyle(.secondary)
                CategoryBars(
                    labels: items.map(\.reference),
                    values: items.map(\.hours),
                    valueText: { items[$0].durationText },
                    details: { ["\(items[$0].reference) \(items[$0].title)"] + lines(items[$0]) },
                    onSelect: { i in
                        let item = items[i]
                        onSelect(ChartDetail(title: "\(item.reference) \(item.title)", lines: lines(item), links: item.url.map { [(T.openMergeRequest, $0)] } ?? []))
                    }
                )
            }
        }
    }

    private func lines(_ item: MergeDuration) -> [String] {
        [
            item.repository,
            T.detailOpened.fill(F.time(instant: item.openedAt, zone: systemZone)),
            T.detailMerged.fill(F.time(instant: item.mergedAt, zone: systemZone)),
            T.detailDuration.fill(item.durationText),
        ]
    }
}

// How dense each MR / PR of the current filters is: files touched against lines changed, the
// bubble growing with the comments it drew.
private struct DensityCard: View {
    let rows: [ContributionRow]
    let onSelect: (ChartDetail) -> Void
    @State private var hovered: Int?

    var body: some View {
        Card(T.densityTitle, subtitle: T.densitySubtitle, help: T.helpDensity) {
            Label(T.legendDensity, systemImage: "circle.fill").font(.caption).foregroundStyle(.tint)
        } content: {
            if rows.isEmpty {
                NoDataView()
            } else {
                Text(T.densitySummary.fill(F.int(value: Int32(rows.count)), median(rows.map(lines)), median(rows.map { files($0) }), median(rows.map { comments($0) })))
                    .font(.caption).foregroundStyle(.secondary)
                chart
            }
        }
    }

    private var chart: some View {
        let maxComments = Double(max(rows.map(comments).max() ?? 1, 1))
        // Area, not radius, follows the comments: twice the comments reads as twice the bubble.
        let radius = { (i: Int) in 4 + 18 * (Double(comments(rows[i])) / maxComments).squareRoot() }
        // Large bubbles first so the small ones stay visible on top of them.
        let order = rows.indices.sorted { radius($0) > radius($1) }
        return Chart(order, id: \.self) { i in
            PointMark(x: .value(T.axisFilesChanged, files(rows[i])), y: .value(T.axisLinesChanged, lines(rows[i])))
                .symbol {
                    Circle().fill(.tint.opacity(hovered == i ? 0.85 : 0.35)).overlay(Circle().stroke(.tint))
                        .frame(width: radius(i) * 2, height: radius(i) * 2)
                }
                .annotation(position: .top, overflowResolution: .init(x: .fit, y: .fit)) {
                    if hovered == i { Tooltip(lines: details(rows[i])) }
                }
        }
        .chartXAxisLabel(T.axisFilesChanged, alignment: .center)
        .chartYAxisLabel(T.axisLinesChanged)
        .frame(height: 280)
        .chartOverlay { proxy in
            GeometryReader { geometry in
                Rectangle().fill(.clear).contentShape(Rectangle())
                    .onContinuousHover { phase in
                        if case .active(let location) = phase { hovered = bubble(at: location, proxy: proxy, geometry: geometry, radius: radius) } else { hovered = nil }
                    }
                    .onTapGesture { location in
                        if let i = bubble(at: location, proxy: proxy, geometry: geometry, radius: radius) { onSelect(detail(rows[i])) }
                    }
            }
        }
    }

    // The smallest bubble under the pointer wins, so small ones inside big ones stay reachable.
    private func bubble(at location: CGPoint, proxy: ChartProxy, geometry: GeometryProxy, radius: (Int) -> Double) -> Int? {
        guard let frame = proxy.plotFrame else { return nil }
        let origin = geometry[frame].origin
        let point = CGPoint(x: location.x - origin.x, y: location.y - origin.y)
        return rows.indices.sorted { radius($0) < radius($1) }.first { i in
            guard let x = proxy.position(forX: files(rows[i])), let y = proxy.position(forY: lines(rows[i])) else { return false }
            return hypot(x - point.x, y - point.y) <= radius(i) + 4
        }
    }

    private func files(_ row: ContributionRow) -> Int { row.filesChanged?.intValue ?? 0 }
    private func lines(_ row: ContributionRow) -> Int { (row.linesAdded?.intValue ?? 0) + (row.linesRemoved?.intValue ?? 0) }
    private func comments(_ row: ContributionRow) -> Int { row.comments?.intValue ?? 0 }

    // Domain's List<Int>.median: the middle value, or the mean of the two middle ones.
    private func median(_ values: [Int]) -> String {
        let sorted = values.sorted()
        guard !sorted.isEmpty else { return F.decimal(value: 0, decimals: 0) }
        let middle = sorted.count / 2
        let value = sorted.count % 2 == 1 ? Double(sorted[middle]) : Double(sorted[middle - 1] + sorted[middle]) / 2
        return F.decimal(value: value, decimals: 0)
    }

    private func details(_ item: ContributionRow) -> [String] {
        [
            "\(item.reference) \(item.title)",
            item.repository,
            T.detailFiles.fill(F.int(value: Int32(files(item)))),
            T.detailLines.fill(F.int(value: item.linesAdded?.int32Value ?? 0), F.int(value: item.linesRemoved?.int32Value ?? 0)),
            T.detailComments.fill(F.int(value: Int32(comments(item)))),
        ]
    }

    // The sheet adds what the tooltip leaves out: state, commits, ticket, dates and the links.
    private func detail(_ item: ContributionRow) -> ChartDetail {
        let state = item.state == .merged ? T.stateMerged : item.state == .open ? T.stateInReview : T.stateClosed
        let ticket = item.linkedTicket.map(idText)
        let when = "\(F.time(instant: item.occurredAt, zone: systemZone)) · \(F.relative(instant: item.occurredAt, now: KotlinInstant.now, zone: systemZone))"
        var links: [(String, String)] = []
        if let url = item.url { links.append((T.openMergeRequest, url)) }
        if let url = item.ticketUrl { links.append((T.openTicket.fill(ticket ?? ""), url)) }
        return ChartDetail(
            title: "\(item.reference) \(item.title)",
            lines: [
                "\(item.repository) · \(F.source(source: item.source))",
                T.detailState.fill(state),
                T.detailCommits.fill(item.commits.map { F.int(value: $0.int32Value) } ?? "—"),
                T.detailFiles.fill(F.int(value: Int32(files(item)))),
                T.detailLines.fill(F.int(value: item.linesAdded?.int32Value ?? 0), F.int(value: item.linesRemoved?.int32Value ?? 0)),
                T.detailComments.fill(F.int(value: Int32(comments(item)))),
                T.detailTicket.fill(ticket ?? T.noTicket),
                (item.state == .merged ? T.detailMerged : T.detailOpened).fill(when),
            ],
            links: links
        )
    }
}

private struct RepositoryGroupCard: View {
    let group: RepositoryGroup
    let open: Bool
    let toggle: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .firstTextBaseline) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(group.name).font(.subheadline.weight(.semibold)).lineLimit(1)
                    Text("\(group.repository) · \(F.source(source: group.source))").font(.caption).foregroundStyle(.secondary).lineLimit(1)
                }
                Spacer()
                HelpTip(T.helpRepositoryCard)
            }
            Button(action: toggle) {
                HStack(alignment: .lastTextBaseline, spacing: 6) {
                    Text(F.int(value: Int32(group.rows.count))).font(.title.weight(.semibold)).monospacedDigit()
                    Text(T.contributionsWord)
                    Image(systemName: open ? "chevron.up" : "chevron.down").font(.caption)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .foregroundStyle(.tint)
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(open ? AnyShapeStyle(.tint.opacity(0.15)) : AnyShapeStyle(.background.secondary), in: RoundedRectangle(cornerRadius: 12))
        .overlay(RoundedRectangle(cornerRadius: 12).strokeBorder(.separator.opacity(0.5)))
    }
}

// One repository's contributions; inside its card the repository and source are the card's title.
private struct ContributionTable: View {
    let rows: [ContributionRow]

    var body: some View {
        let now = KotlinInstant.now
        Table(rows.indexed) {
            TableColumn(T.colTitle) { row in LinkText(text: "\(row.value.reference) \(row.value.title)", url: row.value.url, emphasis: true).lineLimit(1) }
                .width(min: 160)
            TableColumn(T.colState) { row in stateChip(row.value) }
                .width(120)
            TableColumn(T.colCommits) { row in Text(row.value.commits.map { F.int(value: $0.int32Value) } ?? "—").monospacedDigit().frame(maxWidth: .infinity, alignment: .trailing) }
                .width(70)
            TableColumn(T.colLines) { row in
                let added = row.value.linesAdded
                Text(added.map { "+\(F.int(value: $0.int32Value)) / −\(F.int(value: row.value.linesRemoved?.int32Value ?? 0))" } ?? "—")
                    .monospacedDigit().frame(maxWidth: .infinity, alignment: .trailing)
            }
            .width(110)
            TableColumn(T.colTicket) { row in Text(row.value.linkedTicket.map(idText) ?? T.noTicket) }
                .width(100)
            TableColumn(T.colMerged) { row in
                let item = row.value
                Text(item.state == .merged || item.kind == .review ? F.relative(instant: item.occurredAt, now: now, zone: systemZone) : "—")
            }
            .width(100)
        }
        .frame(height: tableHeight(rows.count))
    }

    @ViewBuilder private func stateChip(_ item: ContributionRow) -> some View {
        if item.kind == .review {
            StatusChip(text: T.filterReviews, tone: .info, symbol: "text.bubble")
        } else if item.state == .merged {
            StatusChip(text: T.stateMerged, tone: .success, symbol: "arrow.triangle.merge")
        } else if item.state == .open {
            StatusChip(text: T.stateInReview, tone: .info, symbol: "text.bubble")
        } else {
            StatusChip(text: T.stateClosed, tone: .neutral)
        }
    }
}

// Shared by the Code and Reviews screens.

// A row and its position, for Tables over Kotlin lists (their items are not Identifiable).
struct Indexed<Value>: Identifiable {
    let id: Int
    let value: Value
}

extension Array {
    var indexed: [Indexed<Element>] { enumerated().map { Indexed(id: $0.offset, value: $0.element) } }
}

// A Table shows up to ten rows before it scrolls.
func tableHeight(_ rows: Int) -> CGFloat { CGFloat(min(max(rows, 1), 10)) * 28 + 32 }

// The lines of a hovered chart element, the first one as its title.
struct Tooltip: View {
    let lines: [String]

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            ForEach(Array(lines.enumerated()), id: \.offset) { index, line in
                Text(line).font(index == 0 ? .caption.weight(.semibold) : .caption).lineLimit(1)
            }
        }
        .padding(8)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 8))
        .overlay(RoundedRectangle(cornerRadius: 8).strokeBorder(.separator))
        .fixedSize()
    }
}

// One bar per category with its value on top; hovering a bar shows `details`, a click `onSelect`.
// Bars are keyed by position, so two categories with the same label stay apart.
struct CategoryBars: View {
    let labels: [String]
    let values: [Double]
    let valueText: (Int) -> String
    let details: (Int) -> [String]
    let onSelect: (Int) -> Void
    var height: CGFloat = 220
    @State private var hovered: Int?

    var body: some View {
        Chart(values.indices, id: \.self) { i in
            // A few bars keep a bar's width instead of filling the chart.
            BarMark(x: .value("", String(i)), y: .value("", values[i]), width: values.count > 10 ? .automatic : .fixed(40))
                .cornerRadius(4)
                .foregroundStyle(.tint.opacity(hovered == nil || hovered == i ? 1 : 0.55))
                .annotation(position: .top, overflowResolution: .init(x: .fit, y: .fit)) {
                    if hovered == i { Tooltip(lines: details(i)) } else { Text(valueText(i)).font(.caption2).foregroundStyle(.secondary) }
                }
        }
        .chartXAxis {
            AxisMarks { value in
                AxisValueLabel(collisionResolution: .greedy) {
                    if let key = value.as(String.self), let i = Int(key) { Text(labels[i]) }
                }
            }
        }
        .frame(height: height)
        .chartOverlay { proxy in
            GeometryReader { geometry in
                Rectangle().fill(.clear).contentShape(Rectangle())
                    .onContinuousHover { phase in
                        if case .active(let location) = phase { hovered = bar(at: location, proxy: proxy, geometry: geometry) } else { hovered = nil }
                    }
                    .onTapGesture { location in
                        if let i = bar(at: location, proxy: proxy, geometry: geometry) { onSelect(i) }
                    }
            }
        }
    }

    private func bar(at location: CGPoint, proxy: ChartProxy, geometry: GeometryProxy) -> Int? {
        guard let frame = proxy.plotFrame else { return nil }
        guard let key: String = proxy.value(atX: location.x - geometry[frame].origin.x) else { return nil }
        return Int(key).flatMap { values.indices.contains($0) ? $0 : nil }
    }
}
