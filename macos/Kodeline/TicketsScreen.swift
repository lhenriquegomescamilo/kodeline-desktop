import KodelineKit
import SwiftUI

// "Os meus tickets": the status tiles, the table, how I take part, tickets and points per type, and
// which tickets drew the most activity.
struct TicketsScreen: View {
    let store: ScreenStore<TicketsView>
    let shell: ShellStore

    var body: some View {
        VStack(alignment: .leading, spacing: 24) {
            ScreenHeader(T.ticketsTitle, T.ticketsSubtitle)
            ScreenBody(shell: shell, state: store.state, kpis: 4, retry: { store.vm.refresh() }) { TicketsContent(view: $0) }
        }
    }
}

// The tickets behind a number (a status tile, an involvement row, a type, a velocity cell).
struct TicketList: Identifiable {
    let id = UUID()
    let title: String
    let rows: [TicketRow]
}

extension TicketStatus {
    var tone: Tone {
        switch self {
        case .done: .success
        case .inReview, .inProgress: .info
        case .toDo: .neutral
        }
    }
}

extension TicketRole {
    var symbol: String {
        switch self {
        case .assignee: "person.crop.circle.badge.checkmark"
        case .reporter: "flag"
        case .commenter: "text.bubble"
        }
    }
}

extension TicketType {
    var color: AnyShapeStyle {
        switch self {
        case .story: AnyShapeStyle(.tint)
        case .task: AnyShapeStyle(.orange)
        case .bug: AnyShapeStyle(.gray.opacity(0.5))
        }
    }
}

private func label(_ status: TicketStatus) -> String { LabelsKt.statusLabel(status: status) }
private func label(_ type: TicketType) -> String { LabelsKt.typeLabel(type: type) }

private extension TicketRow {
    var keyText: String { idText(key) }
    var pointsText: String { points.map { F.points(value: $0.int32Value) } ?? "—" }
}

private extension LinkedMergeRequest {
    var stateText: String {
        switch state {
        case .merged: T.stateMerged
        case .open: T.stateInReview
        case .closed: T.stateClosed
        }
    }
}

private struct TicketsContent: View {
    let view: TicketsView
    @State private var showing: TicketList?

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            HStack(spacing: 16) {
                ForEach(view.tiles, id: \.status) { tile in
                    Button {
                        showing = TicketList(title: T.ticketsInStatus.fill(label(tile.status)), rows: view.rows.filter { $0.status == tile.status })
                    } label: {
                        StatusTileView(tile: tile)
                    }
                    .buttonStyle(.plain)
                }
            }
            Columns(1, 1, 1) {
                involvement
                byType
                pointsByType
            }
            Card(help: T.helpTicketsTable) {
                if view.rows.isEmpty { NoDataView() } else { TicketTable(rows: view.rows) }
            }
            TicketDensityCard(rows: view.rows)
        }
        .sheet(item: $showing) { TicketListSheet(list: $0) }
    }

    private func count(_ map: [TicketType: KotlinInt], _ type: TicketType) -> Int { Int(map[type]?.int32Value ?? 0) }

    private func rows(of type: TicketType) -> TicketList { TicketList(title: label(type), rows: view.rows.filter { $0.type == type }) }

    // How I take part: assigned, reported, commented. Each row opens its list.
    private var involvement: some View {
        Card(T.involvementTitle, subtitle: T.involvementSubtitle, help: T.helpInvolvement) {
            ForEach(TicketRole.allCases, id: \.self) { role in
                let rows = view.byRole[role] ?? []
                Button {
                    showing = TicketList(title: LabelsKt.roleLabel(role: role), rows: rows)
                } label: {
                    HStack(spacing: 12) {
                        Image(systemName: role.symbol).foregroundStyle(.tint).frame(width: 20)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(LabelsKt.roleLabel(role: role))
                            Text(F.points(value: rows.reduce(0) { $0 + ($1.points?.int32Value ?? 0) })).font(.caption).foregroundStyle(.secondary)
                        }
                        Spacer()
                        Text(F.int(value: Int32(rows.count))).font(.title2.weight(.semibold)).monospacedDigit().foregroundStyle(.tint)
                        Image(systemName: "chevron.right").foregroundStyle(.secondary)
                    }
                    .padding(.vertical, 4)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
        }
    }

    // Story points against ticket type: how many tickets of each type, their points and the average.
    private var byType: some View {
        Card(T.byTypeTitle, subtitle: T.byTypeSubtitle, help: T.helpByType) {
            LegendDot(color: .tint, label: T.legendTicketsByType)
        } content: {
            if view.rows.isEmpty {
                NoDataView()
            } else {
                let most = max(TicketType.allCases.map { count(view.ticketsByType, $0) }.max() ?? 1, 1)
                ForEach(TicketType.allCases, id: \.self) { type in
                    let tickets = count(view.ticketsByType, type)
                    let points = count(view.pointsByType, type)
                    let average = tickets == 0 ? "—" : F.decimal(value: Double(points) / Double(tickets), decimals: 1)
                    Button { showing = rows(of: type) } label: {
                        HStack(spacing: 8) {
                            Text(label(type)).frame(width: 70, alignment: .leading)
                            GeometryReader { geometry in
                                Capsule().fill(.tint).frame(width: max(geometry.size.width * CGFloat(tickets) / CGFloat(most), tickets > 0 ? 4 : 0))
                            }
                            .frame(height: 10)
                            Text(T.typeSummary.fill(F.int(value: Int32(tickets)), F.points(value: Int32(points)), average))
                                .font(.caption).foregroundStyle(.secondary).fixedSize()
                        }
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .help([
                        label(type),
                        T.detailTickets.fill(F.int(value: Int32(tickets))),
                        T.detailPoints.fill(F.points(value: Int32(points))),
                        T.detailAveragePerTicket.fill(average),
                    ].joined(separator: "\n"))
                }
            }
        }
    }

    private var pointsByType: some View {
        let done = view.tiles.first { $0.status == .done }?.points ?? 0
        let total = max(TicketType.allCases.map { count(view.pointsByType, $0) }.reduce(0, +), 1)
        return Card(T.pointsByType, subtitle: "\(F.int(value: done)) \(T.pointsDone)", help: T.helpPointsByType) {
            GeometryReader { geometry in
                HStack(spacing: 2) {
                    ForEach(TicketType.allCases, id: \.self) { type in
                        let points = count(view.pointsByType, type)
                        if points > 0 {
                            Button { showing = rows(of: type) } label: {
                                Rectangle().fill(type.color).frame(width: max(geometry.size.width * CGFloat(points) / CGFloat(total) - 2, 2))
                            }
                            .buttonStyle(.plain)
                            .help([
                                label(type),
                                T.detailPoints.fill(F.points(value: Int32(points))),
                                T.detailTickets.fill(F.int(value: Int32(count(view.ticketsByType, type)))),
                                T.detailShare.fill(F.percent(value: KotlinDouble(value: Double(points) / Double(total)))),
                            ].joined(separator: "\n"))
                        }
                    }
                }
                .clipShape(RoundedRectangle(cornerRadius: 6))
            }
            .frame(height: 24)
            ForEach(TicketType.allCases, id: \.self) { type in
                LegendDot(color: type.color, label: "\(label(type)) \(F.points(value: Int32(count(view.pointsByType, type)))) · \(count(view.ticketsByType, type))")
            }
        }
    }
}

private struct StatusTileView: View {
    let tile: StatusTile

    var body: some View {
        let highlighted = tile.status == .done
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                Text(label(tile.status)).font(.subheadline).foregroundStyle(.secondary)
                Spacer()
                HelpTip(T.helpStatusTile)
            }
            Text(F.int(value: tile.count)).font(.system(size: 30, weight: .semibold, design: .rounded)).monospacedDigit()
            Text(F.points(value: tile.points)).font(.caption).foregroundStyle(.secondary)
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(highlighted ? AnyShapeStyle(.tint.opacity(0.15)) : AnyShapeStyle(.background.secondary), in: RoundedRectangle(cornerRadius: 12))
        .overlay(RoundedRectangle(cornerRadius: 12).strokeBorder(.separator.opacity(0.5)))
        .contentShape(Rectangle())
    }
}

struct LegendDot<Fill: ShapeStyle>: View {
    let color: Fill
    let label: String

    var body: some View {
        HStack(spacing: 6) {
            RoundedRectangle(cornerRadius: 2).fill(color).frame(width: 10, height: 10)
            Text(label).font(.caption).foregroundStyle(.secondary)
        }
    }
}

private struct IdentifiedTicket: Identifiable {
    let row: TicketRow
    var id: String { row.keyText }
}

private struct TicketTable: View {
    let rows: [TicketRow]

    var body: some View {
        Table(rows.map(IdentifiedTicket.init)) {
            TableColumn(T.colKey) { item in LinkText(text: item.row.keyText, url: item.row.url, emphasis: true) }
                .width(min: 80, ideal: 95)
            TableColumn(T.colSummary) { item in Text(item.row.summary).lineLimit(2).help(item.row.summary) }
                .width(min: 160, ideal: 260)
            TableColumn(T.colType) { item in Text(label(item.row.type)) }
                .width(min: 50, ideal: 60)
            TableColumn(T.colStatus) { item in StatusChip(text: label(item.row.status), tone: item.row.status.tone) }
                .width(min: 80, ideal: 95)
            TableColumn(T.colPoints) { item in
                Text(item.row.points.map { F.int(value: $0.int32Value) } ?? "—")
                    .fontWeight(item.row.points == nil ? .regular : .semibold).monospacedDigit()
                    .frame(maxWidth: .infinity, alignment: .trailing)
            }
            .width(min: 40, ideal: 45)
            TableColumn(T.colCycle) { item in
                Text(item.row.cycleTime == nil ? "—" : F.cycleTime(value: item.row.cycleTime) + (item.row.estimated ? "*" : ""))
                    .monospacedDigit().frame(maxWidth: .infinity, alignment: .trailing)
            }
            .width(min: 50, ideal: 60)
            TableColumn(T.colMrs) { item in MergeRequestsCell(mergeRequests: item.row.mergeRequests) }
                .width(min: 120, ideal: 200)
        }
        // Up to ten rows in view (a summary can take two lines), the rest scrolls.
        .frame(height: CGFloat(min(rows.count, 10)) * 36 + 30)
    }
}

private struct MergeRequestsCell: View {
    let mergeRequests: [LinkedMergeRequest]

    var body: some View {
        if mergeRequests.isEmpty {
            Text(T.noMergeRequest).font(.caption).foregroundStyle(.secondary)
        } else {
            VStack(alignment: .leading, spacing: 2) {
                ForEach(Array(mergeRequests.prefix(3).enumerated()), id: \.offset) { _, mr in
                    LinkText(text: "\(mr.reference) \(mr.title)", url: mr.url, secondary: mr.state == .merged ? T.stateMerged : T.stateInReview)
                        .lineLimit(1)
                }
                if mergeRequests.count > 3 { Text("+\(mergeRequests.count - 3)").font(.caption).foregroundStyle(.secondary) }
            }
        }
    }
}

struct TicketListSheet: View {
    let list: TicketList
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(list.title).font(.title3.weight(.semibold))
            Text("\(T.nTickets.fill(F.int(value: Int32(list.rows.count)))) · \(F.points(value: list.rows.reduce(0) { $0 + ($1.points?.int32Value ?? 0) }))")
                .font(.caption).foregroundStyle(.secondary)
            if list.rows.isEmpty {
                NoDataView()
            } else {
                List(list.rows.map(IdentifiedTicket.init)) { item in
                    HStack(spacing: 8) {
                        LinkText(text: "\(item.row.keyText) \(item.row.summary)", url: item.row.url, secondary: "\(label(item.row.type)) · \(item.row.pointsText)", emphasis: true)
                        Spacer()
                        StatusChip(text: label(item.row.status), tone: item.row.status.tone)
                    }
                }
                .frame(height: 400)
            }
            HStack { Spacer(); Button(T.close) { dismiss() }.keyboardShortcut(.defaultAction) }
        }
        .padding(20)
        .frame(width: 600)
    }
}

// Which tickets drew the most activity, as a heat map: one row per ticket, busiest first. A cell
// opens its own list, the key and the activity open them all; an empty one says why underneath.
private struct TicketDensityCard: View {
    let rows: [TicketRow]
    @State private var page = 0
    @State private var open: DensityOpen?
    @State private var why: String?
    private let pageSize = 10

    var body: some View {
        let heat = TicketHeat.shared.of(rows: rows)
        let pages = max((heat.count + pageSize - 1) / pageSize, 1)
        let current = min(page, pages - 1)
        let shown = Array(heat.dropFirst(current * pageSize).prefix(pageSize))
        Card(T.ticketDensityTitle, subtitle: T.ticketDensitySubtitle, help: T.helpTicketDensity) {
            HeatLegend()
        } content: {
            if heat.isEmpty {
                NoDataView()
            } else {
                // The key column fixed, the counts sharing the rest: never wider than the card.
                VStack(spacing: 6) {
                    HStack(spacing: 6) {
                        Text(headers[0]).frame(width: 260, alignment: .leading)
                        ForEach(headers.dropFirst(), id: \.self) { Text($0).lineLimit(2).multilineTextAlignment(.center).frame(maxWidth: .infinity) }
                    }
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    ForEach(shown, id: \.row.keyText) { item in
                        HStack(spacing: 6) {
                            Button { tryOpen(item.row, nil) } label: {
                                VStack(alignment: .leading, spacing: 1) {
                                    Text(item.row.keyText).fontWeight(.medium).foregroundStyle(.tint)
                                    Text(item.row.summary).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                                }
                                .frame(width: 260, alignment: .leading)
                                .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                            .help(item.row.summary)
                            ForEach(Array(HeatMetric.allCases.enumerated()), id: \.offset) { index, metric in
                                HeatCell(text: F.int(value: item.values[index].int32Value), heat: Double(item.heat[index].floatValue)) { tryOpen(item.row, metric) }
                            }
                            HeatCell(text: F.percent(value: KotlinDouble(value: Double(item.activity))), heat: Double(item.activity)) { tryOpen(item.row, nil) }
                        }
                    }
                }
                if pages > 1 {
                    let from = current * pageSize + 1
                    HStack {
                        Spacer()
                        Text("\(from)–\(from + shown.count - 1) \(T.pageOf) \(heat.count)").font(.caption).foregroundStyle(.secondary)
                        Button { page = current - 1 } label: { Image(systemName: "chevron.left") }.disabled(current == 0)
                        Button { page = current + 1 } label: { Image(systemName: "chevron.right") }.disabled(current >= pages - 1)
                    }
                    .buttonStyle(.borderless)
                }
                if let why {
                    HStack(spacing: 8) {
                        Image(systemName: "info.circle")
                        Text(why)
                        Spacer()
                        Button { self.why = nil } label: { Image(systemName: "xmark") }.buttonStyle(.borderless)
                    }
                    .font(.callout)
                    .padding(10)
                    .background(.quaternary, in: RoundedRectangle(cornerRadius: 8))
                    .task(id: why) {
                        try? await Task.sleep(for: .seconds(5))
                        self.why = nil
                    }
                }
            }
        }
        .sheet(item: $open) { TicketDensitySheet(open: $0) }
    }

    private var headers: [String] {
        [T.colKey, T.heatJiraComments, T.heatMergeRequests, T.heatMergeRequestComments, T.heatFiles, T.heatLinked, T.heatActivity]
    }

    private func tryOpen(_ row: TicketRow, _ metric: HeatMetric?) {
        if let reason = TicketHeat.shared.whyEmpty(row: row, metric: metric) {
            why = reason
        } else {
            why = nil
            open = DensityOpen(row: row, metric: metric)
        }
    }
}

private struct DensityOpen: Identifiable {
    let id = UUID()
    let row: TicketRow
    let metric: HeatMetric?
}

private func heatColor(_ heat: Double) -> some ShapeStyle {
    heat <= 0 ? AnyShapeStyle(Color.clear) : AnyShapeStyle(.tint.opacity(0.1 + 0.8 * heat))
}

private struct HeatCell: View {
    let text: String
    let heat: Double
    let action: () -> Void

    var body: some View {
        let hot = heat > 0.55
        Button(action: action) {
            Text(text)
                .fontWeight(hot ? .medium : .regular)
                .monospacedDigit()
                .foregroundStyle(hot ? AnyShapeStyle(.white) : AnyShapeStyle(.primary))
                .frame(maxWidth: .infinity, minHeight: 30)
                .background(heatColor(heat), in: RoundedRectangle(cornerRadius: 4))
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

// Less → more, the same ramp as the cells.
private struct HeatLegend: View {
    var body: some View {
        HStack(spacing: 4) {
            Text(T.heatLegendLow).font(.caption2).foregroundStyle(.secondary)
            ForEach([0.1, 0.3, 0.55, 0.8, 1.0], id: \.self) { heat in
                RoundedRectangle(cornerRadius: 2).fill(heatColor(heat)).frame(width: 14, height: 14)
            }
            Text(T.heatLegendHigh).font(.caption2).foregroundStyle(.secondary)
        }
    }
}

// One section per kind of link: the Jira comments, the MRs / PRs, their comments, the files they
// changed and the related tickets. `metric` narrows it to one section.
private struct TicketDensitySheet: View {
    let open: DensityOpen
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        let row = open.row
        let now = KotlinInstant.now
        let zone = systemZone
        let mrComments = row.mergeRequests.flatMap { mr in mr.comments.map { (mr, $0) } }
            .sorted { $0.1.createdAt.compareTo(other: $1.1.createdAt) < 0 }
        let files = row.mergeRequests.flatMap { mr in mr.files.map { (mr, $0) } }
        VStack(alignment: .leading, spacing: 12) {
            LinkText(text: "\(row.keyText) \(row.summary)", url: row.url, emphasis: true).font(.title3)
            ScrollView {
                VStack(alignment: .leading, spacing: 8) {
                    if shows(.jiraComments) {
                        section(T.sectionComments.fill(F.int(value: Int32(row.comments.count))), row.comments, empty: T.noComments) { comment in
                            LinkText(text: "\(comment.author.isEmpty ? "—" : comment.author) · \(F.relative(instant: comment.createdAt, now: now, zone: zone))", url: comment.url, emphasis: true)
                            if !comment.excerpt.isEmpty { Text(comment.excerpt).font(.caption).foregroundStyle(.secondary).lineLimit(4) }
                        }
                    }
                    if shows(.mergeRequests) {
                        section(T.sectionMergeRequests.fill(F.int(value: Int32(row.mergeRequests.count))), row.mergeRequests, empty: T.noLinkedMergeRequests) { mr in
                            LinkText(
                                text: "\(mr.reference) \(mr.title)", url: mr.url,
                                secondary: "\(F.source(source: mr.source)) · \(mr.stateText) · \(T.filesCount.fill(F.int(value: mr.filesChanged))) · \(T.commentsCount.fill(F.int(value: mr.commentsCount)))",
                                emphasis: true
                            )
                        }
                    }
                    if shows(.mergeRequestComments) {
                        section(T.sectionMergeRequestComments.fill(F.int(value: Int32(mrComments.count))), mrComments, empty: T.noComments) { mr, comment in
                            LinkText(
                                text: "\(comment.author.isEmpty ? "—" : comment.author) · \(F.relative(instant: comment.createdAt, now: now, zone: zone))", url: comment.url,
                                secondary: [mr.reference, comment.path].compactMap { $0 }.joined(separator: " · "), emphasis: true
                            )
                            if !comment.excerpt.isEmpty { Text(comment.excerpt).font(.caption).foregroundStyle(.secondary).lineLimit(4) }
                        }
                    }
                    if shows(.filesChanged) {
                        section(T.sectionFiles.fill(F.int(value: Int32(files.count))), files, empty: T.noLinkedMergeRequests) { mr, path in
                            // The MR's own diff view: GitHub calls it /files, GitLab /diffs.
                            LinkText(text: path, url: mr.url.map { mr.source == .gitHub ? "\($0)/files" : "\($0)/diffs" }, secondary: "\(mr.reference) \(mr.title)")
                        }
                    }
                    if shows(.linkedTickets) {
                        section(T.sectionRelated.fill(F.int(value: Int32(row.related.count))), row.related, empty: T.noRelatedTickets) { related in
                            LinkText(text: "\(idText(related.key)) \(related.summary)", url: related.url, secondary: related.relation, emphasis: true)
                        }
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .frame(maxHeight: 560)
            HStack { Spacer(); Button(T.close) { dismiss() }.keyboardShortcut(.defaultAction) }
        }
        .padding(20)
        .frame(width: 600)
    }

    private func shows(_ section: HeatMetric) -> Bool { open.metric == nil || open.metric == section }

    @ViewBuilder
    private func section<Item, Content: View>(_ title: String, _ items: [Item], empty: String, @ViewBuilder card: @escaping (Item) -> Content) -> some View {
        Text(title).font(.headline).padding(.top, 8)
        if items.isEmpty { Text(empty).font(.caption).foregroundStyle(.secondary) }
        ForEach(Array(items.enumerated()), id: \.offset) { _, item in
            VStack(alignment: .leading, spacing: 4) { card(item) }
                .padding(12)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(.background.secondary, in: RoundedRectangle(cornerRadius: 8))
        }
    }
}
