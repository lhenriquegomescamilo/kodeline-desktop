import Charts
import KodelineKit
import SwiftUI

// "Velocidade": average, predictability and trend; the speedometer; committed against delivered;
// whether the time in reviews goes with what I delivered; and the table, exportable as CSV.
struct VelocityScreen: View {
    let store: VelocityStore
    let shell: ShellStore

    var body: some View {
        VStack(alignment: .leading, spacing: 24) {
            ScreenHeader(T.velocityTitle, T.velocitySubtitle) {
                Button { store.vm.export() } label: { Label(T.exportCsv, systemImage: "square.and.arrow.down") }
                    .buttonStyle(.borderedProminent)
            }
            if let message = store.message {
                HStack(spacing: 8) {
                    Image(systemName: "info.circle")
                    Text(message).textSelection(.enabled)
                    Spacer()
                    Button("OK") { store.vm.dismissMessage() }
                }
                .padding(10)
                .background(.quaternary, in: RoundedRectangle(cornerRadius: 8))
            }
            ScreenBody(shell: shell, state: store.screen.state, kpis: 3, retry: { store.vm.refresh() }) { VelocityContent(history: $0) }
        }
    }
}

// How strong and in which direction Pearson's r reads, in words.
private func correlationText(_ r: Double) -> String {
    let strength = abs(r) < 0.3 ? T.correlationWeak : abs(r) < 0.7 ? T.correlationModerate : T.correlationStrong
    return T.correlationWord.fill(strength, r >= 0 ? T.correlationPositive : T.correlationNegative)
}

private struct VelocityContent: View {
    let history: VelocityHistory
    @State private var detail: ChartDetail?
    @State private var showing: TicketList?

    var body: some View {
        let report = history.report
        let series = report.series
        VStack(alignment: .leading, spacing: 16) {
            HStack(spacing: 16) {
                KpiTile(
                    symbol: "gauge.with.dots.needle.67percent", label: T.kpiAverageVelocity,
                    value: "\(F.decimal(value: report.average, decimals: 0)) \(T.ptsPerSprint)",
                    hint: T.lastNSprints.fill(series.count).lowercased(), help: T.helpAverageVelocity
                )
                KpiTile(
                    symbol: "gauge.with.dots.needle.67percent", label: T.kpiPredictability,
                    value: F.percent(value: series.isEmpty ? nil : KotlinDouble(value: report.predictability)),
                    hint: T.predictabilityFormula, help: T.helpPredictability
                )
                let trend = report.trend?.doubleValue
                let group = VelocityCalculator.shared.trendGroup(sprints: Int32(series.count))
                KpiTile(
                    symbol: trend.map { $0 >= 0 ? "chart.line.uptrend.xyaxis" : "chart.line.downtrend.xyaxis" } ?? "chart.line.flattrend.xyaxis",
                    label: T.kpiTrend,
                    value: trend.map { "\(F.signed(value: $0, decimals: 1)) pts" } ?? "—",
                    hint: trend == nil ? T.trendNeedsSprints : T.trendHint.fill(group, group),
                    hintSymbol: trend.map { $0 >= 0 ? "arrow.up.right" : "arrow.down.right" },
                    help: T.helpTrend
                )
            }
            Columns(1, 2) {
                gauge(report)
                Card(T.committedVsDelivered, help: T.helpCommittedVsDelivered) {
                    LegendDot(color: .gray.opacity(0.5), label: T.committed)
                    LegendDot(color: .tint, label: T.delivered)
                } content: {
                    if series.isEmpty { NoDataView() } else { CommittedVsDelivered(history: history) { detail = $0 } }
                }
            }
            reviewCorrelation
            Card(help: T.helpVelocityTable) {
                if history.rows.isEmpty { NoDataView() } else { VelocityTable(rows: history.rows) { showing = $0 } }
            }
        }
        .sheet(item: $detail) { ChartDetailSheet(detail: $0) }
        .sheet(item: $showing) { TicketListSheet(list: $0) }
    }

    // Speedometer: my average against my best sprint, the last sprint marked.
    private func gauge(_ report: VelocityReport) -> some View {
        Card(T.gaugeTitle, subtitle: T.gaugeSubtitle, help: T.helpGauge) {
            HStack(spacing: 12) {
                LegendDot(color: .tint, label: T.legendAverageVelocity)
                LegendDot(color: .orange, label: T.legendLastSprint)
            }
            if let best = report.series.max(by: { $0.delivered < $1.delivered }), let last = report.series.last {
                SpeedGauge(
                    value: report.average, max: Double(best.delivered), marker: Double(last.delivered),
                    center: "\(F.decimal(value: report.average, decimals: 0)) \(T.ptsPerSprint)"
                )
                .help([
                    T.gaugeTitle,
                    T.detailAverage.fill("\(F.decimal(value: report.average, decimals: 1)) \(T.ptsPerSprint)"),
                    T.detailBestSprint.fill(best.sprint.name, F.points(value: best.delivered)),
                    T.detailLastSprint.fill(last.sprint.name, F.points(value: last.delivered)),
                ].joined(separator: "\n"))
                // The scale's end and the marker, each on its own labelled line.
                ForEach([(AnyShapeStyle(.tint), T.bestSprintLabel, best), (AnyShapeStyle(.orange), T.legendLastSprint, last)], id: \.1) { color, label, point in
                    HStack {
                        LegendDot(color: color, label: label)
                        Spacer()
                        Text("\(F.sprintShort(name: point.sprint.name)) · \(F.points(value: point.delivered))").font(.subheadline.weight(.semibold))
                    }
                }
            } else {
                NoDataView()
            }
        }
    }

    // Does the time a sprint took in code reviews go with what I delivered? One dot per sprint.
    private var reviewCorrelation: some View {
        Card(T.reviewCorrelationTitle, subtitle: T.reviewCorrelationSubtitle, help: T.helpReviewCorrelation) {
            LegendDot(color: .tint, label: T.legendSprintDot)
        } content: {
            if history.rows.isEmpty {
                NoDataView()
            } else {
                Columns(1.6, 1) {
                    ReviewScatter(rows: history.rows) { detail = $0 }
                    VStack(alignment: .leading, spacing: 8) {
                        if let r = history.reviewCorrelation?.doubleValue {
                            Text(T.correlationValue.fill(F.signed(value: r, decimals: 2))).font(.system(size: 30, weight: .semibold, design: .rounded)).foregroundStyle(.tint)
                            Text(correlationText(r)).font(.headline)
                        } else {
                            Text(T.correlationNone)
                        }
                        Text(T.correlationHint).font(.caption).foregroundStyle(.secondary)
                    }
                }
            }
        }
    }
}

// A half circle filled up to `value` on 0...max, with a tick at `marker`.
private struct SpeedGauge: View {
    let value: Double
    let max: Double
    let marker: Double?
    let center: String

    var body: some View {
        let fraction = { (v: Double) in max > 0 ? Swift.min(Swift.max(v / max, 0), 1) : 0 }
        ZStack(alignment: .bottom) {
            HalfArc(from: 0, to: 1).stroke(.quaternary, style: StrokeStyle(lineWidth: 18, lineCap: .round))
            HalfArc(from: 0, to: fraction(value)).stroke(.tint, style: StrokeStyle(lineWidth: 18, lineCap: .round))
            if let marker {
                HalfArc(from: Swift.max(fraction(marker) - 0.006, 0), to: Swift.min(fraction(marker) + 0.006, 1))
                    .stroke(.orange, style: StrokeStyle(lineWidth: 28))
            }
            Text(center).font(.title2.weight(.semibold)).monospacedDigit().padding(.bottom, 4)
        }
        .frame(height: 150)
        .padding(.horizontal, 16)
        .padding(.top, 12)
    }
}

private struct HalfArc: Shape {
    let from: Double
    let to: Double

    func path(in rect: CGRect) -> Path {
        let radius = Swift.min(rect.width / 2, rect.height) - 14
        let center = CGPoint(x: rect.midX, y: rect.maxY - 4)
        var path = Path()
        path.addArc(center: center, radius: radius, startAngle: .degrees(180 + 180 * from), endAngle: .degrees(180 + 180 * to), clockwise: false)
        return path
    }
}

// Two bars per sprint with their values, and a line through each series so the trend reads at a glance.
private struct CommittedVsDelivered: View {
    let history: VelocityHistory
    let onSelect: (ChartDetail) -> Void

    var body: some View {
        let series = history.report.series
        Chart {
            ForEach(Array(series.enumerated()), id: \.offset) { _, point in
                let sprint = F.sprintShort(name: point.sprint.name)
                BarMark(x: .value("Sprint", sprint), y: .value(T.committed, point.committed))
                    .position(by: .value("", T.committed))
                    .foregroundStyle(.gray.opacity(0.5))
                    .annotation(position: .top) { Text("\(point.committed)").font(.caption2).foregroundStyle(.secondary) }
                BarMark(x: .value("Sprint", sprint), y: .value(T.delivered, point.delivered))
                    .position(by: .value("", T.delivered))
                    .foregroundStyle(.tint)
                    .annotation(position: .top) { Text("\(point.delivered)").font(.caption2).foregroundStyle(.secondary) }
                LineMark(x: .value("Sprint", sprint), y: .value(T.committed, point.committed), series: .value("", T.committed))
                    .foregroundStyle(.gray.opacity(0.7))
                    .lineStyle(StrokeStyle(lineWidth: 1.5, dash: [4, 3]))
                LineMark(x: .value("Sprint", sprint), y: .value(T.delivered, point.delivered), series: .value("", T.delivered))
                    .foregroundStyle(.tint)
                    .lineStyle(StrokeStyle(lineWidth: 1.5))
            }
        }
        .frame(height: 260)
        .chartOverlay { proxy in
            GeometryReader { geometry in
                Rectangle().fill(.clear).contentShape(Rectangle()).onTapGesture { location in
                    guard let frame = proxy.plotFrame,
                          let label: String = proxy.value(atX: location.x - geometry[frame].origin.x),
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
                        links: history.sprintLinks[point.sprint.id as! AnyHashable].map { [(T.openSprint, $0)] } ?? []
                    ))
                }
            }
        }
    }
}

private extension VelocityRow {
    var detailLines: [String] {
        [
            T.detailWindow.fill(F.window(window: sprint.window)),
            T.detailSprintState.fill(F.sprintState(state: sprint.state)),
            T.detailCommitted.fill(F.points(value: committed)),
            T.detailDelivered.fill(F.points(value: delivered)),
            T.detailPredictability.fill(F.percent(value: predictability)),
            T.detailReviews.fill(F.int(value: reviewsGiven)),
            T.detailReviewDays.fill(F.int(value: reviewDays), F.int(value: sprint.window.lengthInDays)),
        ]
    }
}

// The share of the sprint's days with reviews against the points delivered; a click opens the sprint.
private struct ReviewScatter: View {
    let rows: [VelocityRow]
    let onSelect: (ChartDetail) -> Void

    var body: some View {
        Chart(Array(rows.enumerated()), id: \.offset) { _, row in
            PointMark(x: .value(T.axisReviewShare, row.reviewShare * 100), y: .value(T.axisDelivered, row.delivered))
                .foregroundStyle(.tint)
                .symbolSize(80)
                .annotation(position: .top) { Text(F.sprintShort(name: row.sprint.name)).font(.caption2).foregroundStyle(.secondary) }
        }
        .chartXScale(domain: 0...max((rows.map(\.reviewShare).max() ?? 0) * 110, 10))
        .chartXAxisLabel(T.axisReviewShare)
        .chartYAxisLabel(T.axisDelivered)
        .chartXAxis {
            AxisMarks { value in
                AxisGridLine()
                AxisValueLabel { if let x = value.as(Double.self) { Text("\(Int(x))%") } }
            }
        }
        .frame(height: 240)
        .chartOverlay { proxy in
            GeometryReader { geometry in
                Rectangle().fill(.clear).contentShape(Rectangle()).onTapGesture { location in
                    guard let frame = proxy.plotFrame else { return }
                    let origin = geometry[frame].origin
                    let nearest = rows.min { a, b in distance(a, location, proxy, origin) < distance(b, location, proxy, origin) }
                    guard let row = nearest, distance(row, location, proxy, origin) < 24 else { return }
                    onSelect(ChartDetail(title: row.sprint.name, lines: row.detailLines, links: row.sprint.url.map { [(T.openSprint, $0)] } ?? []))
                }
            }
        }
    }

    private func distance(_ row: VelocityRow, _ location: CGPoint, _ proxy: ChartProxy, _ origin: CGPoint) -> CGFloat {
        guard let point = proxy.position(for: (row.reviewShare * 100, Double(row.delivered))) else { return .infinity }
        return hypot(point.x + origin.x - location.x, point.y + origin.y - location.y)
    }
}

private struct IdentifiedVelocityRow: Identifiable {
    let id: Int
    let row: VelocityRow
}

// Newest sprint first; the delivered and tickets counts open the tickets behind them.
private struct VelocityTable: View {
    let rows: [VelocityRow]
    let onOpen: (TicketList) -> Void

    var body: some View {
        let shown = rows.reversed().enumerated().map { IdentifiedVelocityRow(id: $0.offset, row: $0.element) }
        Table(shown) {
            TableColumn(T.colSprint) { item in
                LinkText(text: "\(item.row.sprint.name) · \(F.window(window: item.row.sprint.window))", url: item.row.sprint.url, emphasis: true)
            }
            .width(min: 160, ideal: 230)
            TableColumn(T.committed) { item in number(F.int(value: item.row.committed)) }
                .width(min: 60, ideal: 80)
            TableColumn(T.delivered) { item in
                countLink(F.int(value: item.row.delivered), item.row.deliveredRows) { TicketList(title: T.deliveredIn.fill(item.row.sprint.name), rows: $0) }
            }
            .width(min: 60, ideal: 80)
            TableColumn(T.colTickets) { item in
                countLink(F.int(value: item.row.tickets), item.row.ticketRows) { TicketList(title: T.ticketsIn.fill(item.row.sprint.name), rows: $0) }
            }
            .width(min: 50, ideal: 70)
            TableColumn(T.colMrsMerged) { item in number(F.int(value: item.row.mergeRequestsMerged)) }
                .width(min: 60, ideal: 90)
            TableColumn(T.colPredictability) { item in number(F.percent(value: item.row.predictability)) }
                .width(min: 70, ideal: 100)
            TableColumn(T.colReviews) { item in number(F.int(value: item.row.reviewsGiven)) }
                .width(min: 50, ideal: 70)
            TableColumn(T.colReviewDays) { item in
                number(T.ofTotal.fill(F.int(value: item.row.reviewDays), F.int(value: item.row.sprint.window.lengthInDays)))
            }
            .width(min: 80, ideal: 110)
        }
        .frame(height: CGFloat(min(rows.count, 12)) * 26 + 34)
    }

    private func number(_ text: String) -> some View {
        Text(text).monospacedDigit().frame(maxWidth: .infinity, alignment: .trailing)
    }

    // A count that opens the list behind it; plain text when there is nothing to list.
    @ViewBuilder
    private func countLink(_ text: String, _ tickets: [TicketRow], _ list: @escaping ([TicketRow]) -> TicketList) -> some View {
        if tickets.isEmpty {
            number(text)
        } else {
            Button(text) { onOpen(list(tickets)) }
                .buttonStyle(.link)
                .fontWeight(.medium)
                .monospacedDigit()
                .frame(maxWidth: .infinity, alignment: .trailing)
        }
    }
}
