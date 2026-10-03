import KodelineKit
import SwiftUI

// The building blocks every screen shares, in the platform's look.

struct ScreenHeader<Trailing: View>: View {
    let title: String
    let subtitle: String
    @ViewBuilder var trailing: Trailing

    init(_ title: String, _ subtitle: String, @ViewBuilder trailing: () -> Trailing = { EmptyView() }) {
        self.title = title
        self.subtitle = subtitle
        self.trailing = trailing()
    }

    var body: some View {
        HStack(alignment: .firstTextBaseline) {
            VStack(alignment: .leading, spacing: 4) {
                Text(title).font(.largeTitle.weight(.semibold))
                Text(subtitle).foregroundStyle(.secondary)
            }
            Spacer()
            trailing
        }
    }
}

struct Card<Content: View, Actions: View>: View {
    var title: String?
    var subtitle: String?
    var help: String?
    @ViewBuilder var actions: Actions
    @ViewBuilder var content: Content

    init(_ title: String? = nil, subtitle: String? = nil, help: String? = nil, @ViewBuilder actions: () -> Actions = { EmptyView() }, @ViewBuilder content: () -> Content) {
        self.title = title
        self.subtitle = subtitle
        self.help = help
        self.actions = actions()
        self.content = content()
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            if title != nil || help != nil {
                HStack(alignment: .firstTextBaseline, spacing: 6) {
                    VStack(alignment: .leading, spacing: 2) {
                        if let title { Text(title).font(.headline) }
                        if let subtitle { Text(subtitle).font(.caption).foregroundStyle(.secondary) }
                    }
                    if let help { HelpTip(help) }
                    Spacer()
                    actions
                }
            }
            content
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(.background.secondary, in: RoundedRectangle(cornerRadius: 12))
        .overlay(RoundedRectangle(cornerRadius: 12).strokeBorder(.separator.opacity(0.5)))
    }
}

// A "?" that explains a number or a chart in a popover.
struct HelpTip: View {
    let text: String
    @State private var shown = false

    init(_ text: String) { self.text = text }

    var body: some View {
        Button { shown.toggle() } label: { Image(systemName: "questionmark.circle").foregroundStyle(.secondary) }
            .buttonStyle(.plain)
            .popover(isPresented: $shown, arrowEdge: .bottom) {
                Text(text).font(.callout).padding(12).frame(width: 320, alignment: .leading).fixedSize(horizontal: false, vertical: true)
            }
            .help(text)
    }
}

struct KpiTile: View {
    let symbol: String
    let label: String
    let value: String
    let hint: String
    var hintSymbol: String?
    var highlighted = false
    var help: String?

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 6) {
                Image(systemName: symbol).foregroundStyle(.tint)
                Text(label).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
                Spacer(minLength: 0)
                if let help { HelpTip(help) }
            }
            Text(value).font(.system(size: 30, weight: .semibold, design: .rounded)).monospacedDigit()
            HStack(spacing: 4) {
                if let hintSymbol { Image(systemName: hintSymbol).foregroundStyle(.tint) }
                Text(hint).font(.caption).foregroundStyle(.secondary).lineLimit(1)
            }
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(highlighted ? AnyShapeStyle(.tint.opacity(0.15)) : AnyShapeStyle(.background.secondary), in: RoundedRectangle(cornerRadius: 12))
        .overlay(RoundedRectangle(cornerRadius: 12).strokeBorder(.separator.opacity(0.5)))
    }
}

struct StatusChip: View {
    let text: String
    let tone: Tone
    var symbol: String?

    var body: some View {
        HStack(spacing: 4) {
            if let symbol { Image(systemName: symbol) }
            Text(text)
        }
        .font(.caption.weight(.medium))
        .padding(.horizontal, 8)
        .padding(.vertical, 3)
        .foregroundStyle(tone.color)
        .background(tone.color.opacity(0.15), in: Capsule())
    }
}

// A title that opens its page in the browser, with an optional second line.
struct LinkText: View {
    let text: String
    let url: String?
    var secondary: String?
    var emphasis = false

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            if let url, let link = URL(string: url) {
                Link(destination: link) { Text(text).fontWeight(emphasis ? .semibold : .regular).multilineTextAlignment(.leading) }
                    .help(url)
            } else {
                Text(text).fontWeight(emphasis ? .semibold : .regular)
            }
            if let secondary { Text(secondary).font(.caption).foregroundStyle(.secondary) }
        }
    }
}

struct NoDataView: View {
    var body: some View {
        Text(T.noDataInPeriod).foregroundStyle(.secondary).padding(.vertical, 8)
    }
}

struct LoadingView: View {
    var body: some View {
        ProgressView(T.loading).frame(maxWidth: .infinity).padding(40)
    }
}

struct EmptyStateView: View {
    let onGoToSettings: () -> Void

    var body: some View {
        ContentUnavailableView {
            Label(T.emptyTitle, systemImage: "info.circle")
        } description: {
            Text(T.emptyHint)
        } actions: {
            Button(T.emptyCta, action: onGoToSettings).buttonStyle(.borderedProminent)
        }
        .frame(maxWidth: .infinity)
        .padding(40)
    }
}

struct ErrorBanner: View {
    let message: String
    var onRetry: (() -> Void)?

    var body: some View {
        HStack(spacing: 8) {
            Image(systemName: "exclamationmark.triangle.fill").foregroundStyle(.red)
            Text(message).textSelection(.enabled)
            Spacer()
            if let onRetry { Button(T.retry, action: onRetry) }
        }
        .padding(10)
        .background(.red.opacity(0.12), in: RoundedRectangle(cornerRadius: 8))
    }
}

// While a sync runs: its progress and the screen's shape, pulsing.
struct SkeletonView: View {
    let shell: ShellStore
    var kpis = 4
    @State private var pulse = false

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            HStack(spacing: 8) {
                ProgressView().controlSize(.small)
                Text(T.syncingSkeleton).font(.caption).foregroundStyle(.secondary)
            }
            if let progress = shell.progress { ProgressView(value: progress) } else { ProgressView().progressViewStyle(.linear) }
            if kpis > 0 {
                HStack(spacing: 16) { ForEach(0..<kpis, id: \.self) { _ in block(height: 112) } }
            }
            HStack(spacing: 16) { block(height: 280); block(height: 280) }
            block(height: 200)
        }
        .onAppear { withAnimation(.easeInOut(duration: 0.9).repeatForever()) { pulse = true } }
    }

    private func block(height: CGFloat) -> some View {
        RoundedRectangle(cornerRadius: 12).fill(.quaternary).frame(maxWidth: .infinity).frame(height: height).opacity(pulse ? 0.9 : 0.35)
    }
}

// What every data screen does around its content: the skeleton while syncing, then the state.
struct ScreenBody<T, Content: View>: View {
    let shell: ShellStore
    let state: Loaded<T>
    var kpis = 4
    let retry: () -> Void
    @ViewBuilder let content: (T) -> Content

    var body: some View {
        if shell.syncing {
            SkeletonView(shell: shell, kpis: kpis)
        } else {
            switch state {
            case .loading: LoadingView()
            case .notConfigured: EmptyStateView { shell.vm.navigate(destination: .settings) }
            case .failed(let message): ErrorBanner(message: message, onRetry: retry)
            case .ready(let data):
                if shell.configured { content(data) } else { EmptyStateView { shell.vm.navigate(destination: .settings) } }
            }
        }
    }
}

// Side by side with widths in proportion, like Compose's weight: Columns(1.4, 1) { a; b }.
struct Columns: Layout {
    let weights: [CGFloat]
    var spacing: CGFloat = 16

    init(_ weights: CGFloat..., spacing: CGFloat = 16) {
        self.weights = weights
        self.spacing = spacing
    }

    private func widths(_ total: CGFloat, count: Int) -> [CGFloat] {
        let used = (0..<count).map { $0 < weights.count ? weights[$0] : 1 }
        let free = max(total - spacing * CGFloat(max(count - 1, 0)), 0)
        let sum = used.reduce(0, +)
        return used.map { free * $0 / sum }
    }

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let total = proposal.width ?? 800
        let heights = zip(subviews, widths(total, count: subviews.count)).map { $0.sizeThatFits(ProposedViewSize(width: $1, height: proposal.height)).height }
        return CGSize(width: total, height: heights.max() ?? 0)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        var x = bounds.minX
        for (subview, width) in zip(subviews, widths(bounds.width, count: subviews.count)) {
            subview.place(at: CGPoint(x: x, y: bounds.minY), anchor: .topLeading, proposal: ProposedViewSize(width: width, height: bounds.height))
            x += width + spacing
        }
    }
}

// A chart point's details, opened on click.
struct ChartDetail: Identifiable {
    let id = UUID()
    let title: String
    let lines: [String]
    var links: [(String, String)] = []
}

struct ChartDetailSheet: View {
    let detail: ChartDetail
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(detail.title).font(.title3.weight(.semibold))
            ForEach(detail.lines, id: \.self) { Text($0) }
            ForEach(detail.links, id: \.1) { label, url in
                if let link = URL(string: url) { Link(label, destination: link) }
            }
            HStack { Spacer(); Button(T.close) { dismiss() }.keyboardShortcut(.defaultAction) }
        }
        .padding(20)
        .frame(minWidth: 360)
    }
}
