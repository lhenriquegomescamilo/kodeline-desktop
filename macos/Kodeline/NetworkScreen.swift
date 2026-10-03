import AppKit
import KodelineKit
import SwiftUI

// The work network: me at the root, then sprints, tickets, merge requests and comments. The graph
// on the left, the selected node on the right. A new view (other sprints) starts afresh; the search
// text and the chosen layout stay.
struct NetworkScreen: View {
    let store: ScreenStore<NetworkView>
    let shell: ShellStore
    @State private var query = ""
    @State private var layout = NetworkLayout.horizontal

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            ScreenHeader(T.networkTitle, T.networkSubtitle)
            ScreenBody(shell: shell, state: store.state, kpis: 0, retry: { store.vm.refresh() }) { view in
                if view.isEmpty {
                    Card { NoDataView() }
                } else {
                    NetworkContent(view: view, query: $query, layout: $layout).id(ObjectIdentifier(view))
                }
            }
        }
    }
}

private struct NetworkContent: View {
    let view: NetworkView
    @Binding var query: String
    @Binding var layout: NetworkLayout

    @State private var collapsed: Set<String> = []
    @State private var selected: String?
    @State private var points: [String: CGPoint] = [:]
    @State private var dragged: [String: CGPoint] = [:]
    @State private var scale: CGFloat = 1
    @State private var offset: CGSize = .zero
    @State private var canvas: CGSize = .zero
    @State private var fitPending = true
    @State private var centerPending: String?
    @GestureState private var panning: CGSize = .zero
    @GestureState private var pinching: CGFloat = 1

    private var visible: Set<String> { view.visible(collapsed: collapsed) }
    private var matches: [String] { view.search(text: query).map(\.id) }

    // The matches, else the selected node, stay lit with the way from me and what follows; the rest dims.
    private var focus: Set<String>? {
        let lit = query.trimmingCharacters(in: .whitespaces).isEmpty ? (selected.map { [$0] } ?? []) : matches
        if query.trimmingCharacters(in: .whitespaces).isEmpty && lit.isEmpty { return nil }
        return Set(lit.flatMap { id in Array(view.reachableFrom(id: id)) + view.pathFromMe(id: id).map(\.id) })
    }

    var body: some View {
        HStack(alignment: .top, spacing: 16) {
            Card(T.networkCard, subtitle: T.networkCounts.fill(F.int(value: Int32(view.nodes.count)), F.int(value: Int32(view.edges.count))), help: T.helpNetwork) {
                actions
            } content: {
                HStack(spacing: 12) {
                    TextField(T.networkSearch, text: $query).textFieldStyle(.roundedBorder).frame(width: 320)
                    if !query.trimmingCharacters(in: .whitespaces).isEmpty {
                        Text(matches.isEmpty ? T.searchNoResults : T.searchResults.fill(F.int(value: Int32(matches.count)))).font(.caption).foregroundStyle(.secondary)
                    }
                    Spacer()
                    Picker("", selection: $layout) {
                        ForEach(NetworkLayout.allCases, id: \.self) { Text($0.label).tag($0) }
                    }
                    .pickerStyle(.segmented)
                    .labelsHidden()
                    .fixedSize()
                }
                HStack(spacing: 14) {
                    ForEach(NodeKind.allCases, id: \.self) { kind in
                        Label { Text(kind.label) } icon: { Circle().fill(kind.fill).frame(width: 8, height: 8) }.font(.caption)
                    }
                }
                graph
                Text(T.networkHint).font(.caption).foregroundStyle(.secondary)
            }
            Card(T.networkDetails, help: T.helpNetworkDetails) {
                if let id = selected, let node = view.node(id: id) {
                    DetailsPanel(details: NodeDetails.companion.of(view: view, node: node))
                } else {
                    Text(T.networkSelectHint).font(.callout).foregroundStyle(.secondary)
                }
            }
            .frame(width: 340)
        }
        .task(id: LayoutKey(visible: visible, layout: layout)) { relayout() }
        .onChange(of: query) { _, _ in search() }
    }

    @ViewBuilder private var actions: some View {
        HStack(spacing: 2) {
            Button { dragged = [:]; relayout(); fitPending = true } label: { Image(systemName: "arrow.counterclockwise") }.help(T.rearrange)
            Button { collapsed = []; fitPending = true } label: { Image(systemName: "arrow.up.left.and.arrow.down.right") }.help(T.expandAll)
            Button {
                collapsed = Set(view.nodes.filter { !($0 is NetworkNodeMe) && view.expandable(id: $0.id) }.map(\.id))
                fitPending = true
            } label: { Image(systemName: "arrow.down.right.and.arrow.up.left") }.help(T.collapseAll)
            Button { zoom(by: 1 / 1.25) } label: { Image(systemName: "minus.magnifyingglass") }.help(T.zoomOut)
            Button { zoom(by: 1.25) } label: { Image(systemName: "plus.magnifyingglass") }.help(T.zoomIn)
            Button { fit() } label: { Image(systemName: "scope") }.help(T.centerGraph)
        }
        .buttonStyle(.borderless)
    }

    // MARK: the canvas

    private var graph: some View {
        GeometryReader { geometry in
            let size = geometry.size
            let zoom = scale * pinching
            let shift = CGSize(width: offset.width + panning.width, height: offset.height + panning.height)
            let place = { (p: CGPoint) in CGPoint(x: size.width / 2 + shift.width + p.x * zoom, y: size.height / 2 + shift.height + p.y * zoom) }
            let shown = view.nodes.filter { visible.contains($0.id) && position($0.id) != nil }
            ZStack {
                Rectangle().fill(.background).contentShape(Rectangle())
                    .gesture(DragGesture().updating($panning) { value, state, _ in state = value.translation }.onEnded { value in
                        offset.width += value.translation.width
                        offset.height += value.translation.height
                    })
                    .simultaneousGesture(MagnifyGesture().updating($pinching) { value, state, _ in state = value.magnification }.onEnded { value in
                        scale = min(max(scale * value.magnification, 0.2), 3)
                    })
                    .onTapGesture { selected = nil }
                Canvas { context, _ in
                    for edge in view.edges where visible.contains(edge.from) && visible.contains(edge.to) {
                        guard let from = position(edge.from), let to = position(edge.to) else { continue }
                        let dimmed = focus.map { !$0.contains(edge.from) || !$0.contains(edge.to) } ?? false
                        drawEdge(context: context, from: place(from), to: place(to), fromWidth: width(edge.from) * zoom, toWidth: width(edge.to) * zoom, label: NetworkLabelsKt.relationLabel(relation: edge.relation), dimmed: dimmed)
                    }
                }
                .allowsHitTesting(false)
                ForEach(shown, id: \.id) { node in
                    let id = node.id
                    let collapsible = view.expandable(id: id)
                    let isCollapsed = collapsed.contains(id)
                    NodeChip(
                        node: node,
                        dimmed: focus.map { !$0.contains(id) } ?? false,
                        selected: selected == id,
                        collapsible: collapsible,
                        collapsed: isCollapsed,
                        hidden: isCollapsed ? view.reachableFrom(id: id).count - 1 : 0,
                        onToggle: { if isCollapsed { collapsed.remove(id) } else { collapsed.insert(id) } }
                    )
                    .scaleEffect(zoom)
                    .position(place(position(id)!))
                    .onTapGesture { selected = id }
                    .gesture(DragGesture(minimumDistance: 3).onChanged { value in
                        guard let start = points[id] else { return }
                        dragged[id] = CGPoint(x: start.x + value.translation.width / zoom, y: start.y + value.translation.height / zoom)
                    })
                }
            }
            .clipShape(RoundedRectangle(cornerRadius: 10))
            .onAppear { canvas = size; if fitPending { fitPending = !fit() } }
            .onChange(of: size) { _, new in canvas = new; if fitPending { fitPending = !fit() } }
        }
        .frame(height: 640)
    }

    private func position(_ id: String) -> CGPoint? { dragged[id] ?? points[id] }

    private func width(_ id: String) -> CGFloat {
        guard let node = view.node(id: id) else { return 120 }
        return NodeChip.width(node: node, collapsible: view.expandable(id: id), hidden: collapsed.contains(id) ? view.reachableFrom(id: id).count - 1 : 0)
    }

    // A curve from the side of one chip to the side of the next, an arrow at its end and the
    // relation written near it.
    private func drawEdge(context: GraphicsContext, from: CGPoint, to: CGPoint, fromWidth: CGFloat, toWidth: CGFloat, label: String, dimmed: Bool) {
        let horizontal = layout == .horizontal
        let vertical = layout == .vertical
        let h = CGFloat(NetworkLayouts.shared.NODE_HEIGHT) * scale * pinching / 2
        var start = from
        var end = to
        var c1 = from
        var c2 = to
        if horizontal {
            start.x += fromWidth / 2
            end.x -= toWidth / 2
            c1 = CGPoint(x: (start.x + end.x) / 2, y: start.y)
            c2 = CGPoint(x: (start.x + end.x) / 2, y: end.y)
        } else if vertical {
            start.y += h
            end.y -= h
            c1 = CGPoint(x: start.x, y: (start.y + end.y) / 2)
            c2 = CGPoint(x: end.x, y: (start.y + end.y) / 2)
        } else {
            let dx = to.x - from.x, dy = to.y - from.y
            let length = max(hypot(dx, dy), 1)
            start = CGPoint(x: from.x + dx / length * min(fromWidth / 2, length / 3), y: from.y + dy / length * h)
            end = CGPoint(x: to.x - dx / length * min(toWidth / 2, length / 3), y: to.y - dy / length * h)
            c1 = start
            c2 = end
        }
        let colour = Color.secondary.opacity(dimmed ? 0.15 : 0.8)
        var path = Path()
        path.move(to: start)
        path.addCurve(to: end, control1: c1, control2: c2)
        context.stroke(path, with: .color(colour), lineWidth: 1.5)
        // The arrow follows the curve's last direction.
        let angle = atan2(end.y - c2.y, end.x - c2.x) == 0 && c2 == end ? atan2(end.y - start.y, end.x - start.x) : atan2(end.y - c2.y, end.x - c2.x)
        var arrow = Path()
        arrow.move(to: end)
        arrow.addLine(to: CGPoint(x: end.x - 10 * cos(angle - .pi / 7), y: end.y - 10 * sin(angle - .pi / 7)))
        arrow.addLine(to: CGPoint(x: end.x - 10 * cos(angle + .pi / 7), y: end.y - 10 * sin(angle + .pi / 7)))
        arrow.closeSubpath()
        context.fill(arrow, with: .color(colour))
        // At three quarters of the curve, where it reaches its target.
        let t: CGFloat = 0.75, u = 1 - t
        let at = CGPoint(
            x: u * u * u * start.x + 3 * u * u * t * c1.x + 3 * u * t * t * c2.x + t * t * t * end.x,
            y: u * u * u * start.y + 3 * u * u * t * c1.y + 3 * u * t * t * c2.y + t * t * t * end.y
        )
        let text = context.resolve(Text(label).font(.system(size: 10)).foregroundStyle(.secondary.opacity(dimmed ? 0.3 : 1)))
        let size = text.measure(in: CGSize(width: 200, height: 20))
        let box = CGRect(x: at.x - size.width / 2 - 3, y: at.y - size.height / 2 - 2, width: size.width + 6, height: size.height + 4)
        context.fill(Path(roundedRect: box, cornerRadius: 4), with: .style(.background))
        context.draw(text, at: at)
    }

    // MARK: layout, zoom and search

    private func relayout() {
        let widths = Dictionary(uniqueKeysWithValues: visible.map { ($0, KotlinDouble(value: Double(width($0)))) })
        let arranged = NetworkLayouts.shared.arrange(view: view, visible: visible, layout: layout, widths: widths)
        points = arranged.mapValues { CGPoint(x: $0.x, y: $0.y) }
        if let id = centerPending, points[id] != nil {
            centerPending = nil
            center(on: id)
        } else if fitPending {
            fitPending = !fit()
        }
    }

    private func zoom(by factor: CGFloat) {
        scale = min(max(scale * factor, 0.2), 3)
    }

    // The whole graph in view, never zoomed in past 1:1; false while the canvas has no size yet.
    @discardableResult
    private func fit() -> Bool {
        let all = visible.compactMap(position)
        guard !all.isEmpty, canvas.width > 0 else { return false }
        let minX = all.map(\.x).min()! - 100, maxX = all.map(\.x).max()! + 100
        let minY = all.map(\.y).min()! - 40, maxY = all.map(\.y).max()! + 40
        let fitted = min(canvas.width / (maxX - minX), canvas.height / (maxY - minY), 1)
        withAnimation(.easeInOut(duration: 0.3)) {
            scale = max(fitted, 0.2)
            offset = CGSize(width: -(minX + maxX) / 2 * scale, height: -(minY + maxY) / 2 * scale)
        }
        return true
    }

    // Brings a node to the centre, zoomed in to at least 1:1 so it reads.
    private func center(on id: String) {
        guard let p = position(id) else { return }
        withAnimation(.easeInOut(duration: 0.4)) {
            scale = max(scale, 1)
            offset = CGSize(width: -p.x * scale, height: -p.y * scale)
        }
    }

    // The matches are expanded into view, the first selected and brought to the centre.
    private func search() {
        guard let first = matches.first else { return }
        let ways = Set(matches.flatMap { id in view.pathFromMe(id: id).dropLast().map(\.id) })
        selected = first
        if collapsed.isDisjoint(with: ways) {
            center(on: first)
        } else {
            centerPending = first
            collapsed.subtract(ways)
        }
    }
}

private struct LayoutKey: Equatable {
    let visible: Set<String>
    let layout: NetworkLayout
}

// A node as a capsule: icon, label and, when it has anything after it, the arrow that collapses
// it; collapsed, it says how many nodes hide behind it.
private struct NodeChip: View {
    let node: NetworkNode
    let dimmed: Bool
    let selected: Bool
    let collapsible: Bool
    let collapsed: Bool
    let hidden: Int
    let onToggle: () -> Void
    @State private var hovered = false

    var body: some View {
        let kind = node.kind
        HStack(spacing: 6) {
            Image(systemName: kind.symbol).font(.system(size: 12))
            Text(NetworkLabelsKt.nodeLabel(node: node)).font(.system(size: 12, weight: .medium)).lineLimit(1).fixedSize()
            if collapsible {
                if collapsed { Text("+\(F.int(value: Int32(hidden)))").font(.system(size: 10)) }
                Button(action: onToggle) { Image(systemName: collapsed ? "chevron.right" : "chevron.down").font(.system(size: 10, weight: .semibold)) }
                    .buttonStyle(.plain)
                    .help(collapsed ? T.expandNode : T.collapseNode)
            }
        }
        .padding(.horizontal, 12)
        .frame(height: CGFloat(NetworkLayouts.shared.NODE_HEIGHT))
        .foregroundStyle(kind == .me ? Color.white : Color.primary)
        .background(kind.fill, in: Capsule())
        .overlay(Capsule().strokeBorder(selected ? Color.accentColor : hovered ? Color.secondary : .clear, lineWidth: selected ? 2 : 1))
        .shadow(color: .black.opacity(selected || hovered ? 0.25 : 0.1), radius: selected || hovered ? 4 : 1, y: 1)
        .opacity(dimmed ? 0.25 : 1)
        .onHover { hovered = $0 }
    }

    // The chip's width as drawn, for the layout: padding, icon, text and the collapse arrow.
    static func width(node: NetworkNode, collapsible: Bool, hidden: Int) -> CGFloat {
        let font = NSFont.systemFont(ofSize: 12, weight: .medium)
        var width = 24 + 14 + 6 + (NetworkLabelsKt.nodeLabel(node: node) as NSString).size(withAttributes: [.font: font]).width
        if collapsible { width += 6 + 12 }
        if hidden > 0 { width += 6 + ("+\(hidden)" as NSString).size(withAttributes: [.font: NSFont.systemFont(ofSize: 10)]).width }
        return ceil(width)
    }
}

private struct DetailsPanel: View {
    let details: NodeDetails

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Label(details.kind.label, systemImage: details.kind.symbol).font(.caption).foregroundStyle(.secondary)
            Text(details.title).font(.title3.weight(.semibold)).textSelection(.enabled)
            if let path = details.path { Text(path).font(.caption).foregroundStyle(.secondary) }
            Divider()
            ForEach(details.lines, id: \.self) { Text($0).textSelection(.enabled) }
            if !details.links.isEmpty { Divider() }
            ForEach(details.links, id: \.url) { link in LinkText(text: link.label, url: link.url, emphasis: true) }
        }
    }
}

extension NodeKind {
    var symbol: String {
        switch self {
        case .me: "person.fill"
        case .sprint: "calendar"
        case .ticket: "checkmark.circle"
        case .mergeRequest: "arrow.triangle.merge"
        case .comment: "text.bubble"
        }
    }

    var fill: Color {
        switch self {
        case .me: .accentColor
        case .sprint: .purple.opacity(0.22)
        case .ticket: .orange.opacity(0.22)
        case .mergeRequest: .accentColor.opacity(0.22)
        case .comment: .gray.opacity(0.22)
        }
    }
}
