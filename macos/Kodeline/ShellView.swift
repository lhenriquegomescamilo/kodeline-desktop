import KodelineKit
import SwiftUI

// The window: the destinations in the sidebar, the screen in the detail, and in the toolbar the
// sprints every screen filters by, the next sync (click to sync now) and the notifications.
struct ShellView: View {
    let stores: Stores
    private var shell: ShellStore { stores.shell }

    var body: some View {
        NavigationSplitView {
            List(selection: Binding(get: { shell.destination }, set: { if let d = $0 { shell.vm.navigate(destination: d) } })) {
                ForEach(Destination.allCases, id: \.self) { destination in
                    Label(destination.label, systemImage: destination.symbol).tag(destination)
                }
            }
            .navigationSplitViewColumnWidth(min: 180, ideal: 210)
            .safeAreaInset(edge: .bottom) { CloudIndicator(shell: shell) }
        } detail: {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    if let error = shell.syncError {
                        ErrorBanner(message: error) { shell.vm.dismissSyncError(); shell.vm.syncNow() }
                    }
                    screen
                }
                .padding(24)
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .navigationTitle(shell.destination.label)
        }
        .toolbar {
            ToolbarItem(placement: .navigation) {
                if shell.destination != .settings { SprintSelector(shell: shell) }
            }
            ToolbarItemGroup(placement: .primaryAction) {
                SyncCountdownButton(shell: shell)
                NotificationBell(shell: shell)
            }
        }
        .alert(
            T.cloudDialogTitle,
            isPresented: Binding(get: { shell.cloudConfirmation != nil }, set: { if !$0 { shell.vm.dismissCloudSync() } }),
            presenting: shell.cloudConfirmation
        ) { _ in
            Button(T.cloudDialogConfirm) { shell.vm.confirmCloudSync() }
            Button(T.cancel, role: .cancel) { shell.vm.dismissCloudSync() }
        } message: { confirmation in
            Text(T.cloudDialogText.fill(confirmation.apiUrl, confirmation.email))
        }
        .tint(shell.theme.accent)
        .preferredColorScheme(shell.appearance.colorScheme)
    }

    @ViewBuilder private var screen: some View {
        switch shell.destination {
        case .overview: OverviewScreen(store: stores.overview, shell: shell)
        case .code: CodeScreen(store: stores.contributions, shell: shell)
        case .tickets: TicketsScreen(store: stores.tickets, shell: shell)
        case .velocity: VelocityScreen(store: stores.velocity, shell: shell)
        case .reviews: ReviewsScreen(store: stores.reviews, shell: shell)
        case .network: NetworkScreen(store: stores.network, shell: shell)
        case .settings: SettingsScreen(store: stores.settings, shell: shell)
        }
    }
}

// Under the sidebar: whether the metrics are being sent to the Kodeline account.
private struct CloudIndicator: View {
    let shell: ShellStore

    var body: some View {
        if let cloud = shell.cloud, cloud.signedIn {
            Label(cloud.sharing ? T.cloudSharingOn : T.cloudSharingOff, systemImage: cloud.sharing ? "icloud.and.arrow.up" : "icloud.slash")
                .font(.caption)
                .foregroundStyle(.secondary)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(12)
        }
    }
}

// The sprints every screen filters by: one in the header, or how many; opens the picker.
struct SprintSelector: View {
    let shell: ShellStore
    @State private var picking = false

    var body: some View {
        let shown = shell.shownSprints.sorted { $0.window.start.compareTo(other: $1.window.start) < 0 }
        let current = shown.count == 1 ? shown[0].state == .active : nil
        HStack(spacing: 4) {
            Button { picking = true } label: {
                Label {
                    Text(F.sprints(options: shown) + (current.map { " · " + ($0 ? T.currentSprint : T.notCurrentSprint) } ?? ""))
                } icon: {
                    Image(systemName: shell.sprints.isEmpty ? "lock" : "calendar")
                }
            }
            .labelStyle(.titleAndIcon)
            .disabled(shell.sprints.isEmpty)
            .help(shell.sprints.isEmpty ? T.lockedNoSprints : T.sprintDialogHint)
            .foregroundStyle(current == true ? .green : current == false ? .orange : .primary)
            if shown.count == 1, let url = shown[0].url, let link = URL(string: url) {
                Link(destination: link) { Image(systemName: "arrow.up.right.square") }.help(T.openSprint)
            }
        }
        .sheet(isPresented: $picking) {
            SprintPicker(sprints: shell.sprints, selected: shell.selectedSprints) { picked in
                shell.vm.select(sprintIds: picked)
                picking = false
            } onCancel: {
                picking = false
            }
        }
    }
}

// Every known sprint (newest first) with a checkbox; quick picks for the last N.
private struct SprintPicker: View {
    let sprints: [SprintOption]
    @State var picked: Set<AnyHashable>
    let onApply: (Set<AnyHashable>) -> Void
    let onCancel: () -> Void

    init(sprints: [SprintOption], selected: Set<AnyHashable>, onApply: @escaping (Set<AnyHashable>) -> Void, onCancel: @escaping () -> Void) {
        self.sprints = sprints
        _picked = State(initialValue: selected)
        self.onApply = onApply
        self.onCancel = onCancel
    }

    private func key(_ option: SprintOption) -> AnyHashable { option.id as! AnyHashable }

    var body: some View {
        let notPlanned = sprints.filter { $0.state != .planned }
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text(T.sprintDialogTitle).font(.title3.weight(.semibold))
                Spacer()
                Text(T.nSelected.fill(picked.count)).foregroundStyle(.secondary)
            }
            Text(T.sprintDialogHint).font(.callout).foregroundStyle(.secondary)
            HStack {
                ForEach([2, 4, 8, 12].filter { $0 <= notPlanned.count }, id: \.self) { n in
                    Button(T.lastNShort.fill(n)) { picked = Set(notPlanned.prefix(n).map(key)) }
                }
                Button(T.selectAll) { picked = Set(sprints.map(key)) }
                Button(T.selectNone) { picked = [] }
            }
            .controlSize(.small)
            Table(sprints) {
                TableColumn("") { option in
                    Toggle("", isOn: Binding(
                        get: { picked.contains(key(option)) },
                        set: { if $0 { picked.insert(key(option)) } else { picked.remove(key(option)) } }
                    ))
                    .labelsHidden()
                }
                .width(24)
                TableColumn(T.colSprint) { option in LinkText(text: option.name, url: option.url, emphasis: picked.contains(key(option))) }
                TableColumn(T.colWindow) { option in Text(F.window(window: option.window)) }
                TableColumn(T.colState) { option in
                    StatusChip(text: F.sprintState(state: option.state), tone: option.state == .active ? .success : option.state == .planned ? .info : .neutral)
                }
                .width(110)
            }
            .frame(height: 380)
            HStack {
                Button(T.resetToActive) { onApply([]) }
                Spacer()
                Button(T.cancel, action: onCancel).keyboardShortcut(.cancelAction)
                Button(T.apply) { onApply(picked) }.keyboardShortcut(.defaultAction)
            }
        }
        .padding(20)
        .frame(width: 620)
    }
}

extension SprintOption: @retroactive Identifiable {
    public var id_: AnyHashable { id as! AnyHashable }
}

// "Next sync in mm:ss", ticking; click to sync now.
struct SyncCountdownButton: View {
    let shell: ShellStore

    var body: some View {
        TimelineView(.periodic(from: .now, by: 1)) { context in
            Button { shell.vm.syncNow() } label: {
                if shell.syncing {
                    HStack(spacing: 6) { ProgressView().controlSize(.small); Text(T.syncing) }
                } else {
                    Label(label(now: context.date), systemImage: "arrow.triangle.2.circlepath").labelStyle(.titleAndIcon)
                }
            }
            .disabled(shell.syncing)
            .help(T.navSync)
        }
    }

    private func label(now: Date) -> String {
        guard let due = shell.nextSyncAt else { return T.nextSyncManual }
        let left = due.timeIntervalSince(now)
        if left <= 0 { return T.syncStarting }
        let total = Int(left)
        let clock = total >= 3600
            ? String(format: "%d:%02d:%02d", total / 3600, (total % 3600) / 60, total % 60)
            : String(format: "%02d:%02d", total / 60, total % 60)
        return T.nextSyncIn.fill(clock)
    }
}

// The notification centre: unread as a badge; each card opens to the log behind it.
struct NotificationBell: View {
    let shell: ShellStore
    @State private var open = false

    var body: some View {
        let unread = shell.notifications.unread
        Button {
            open.toggle()
            shell.vm.markNotificationsRead()
        } label: {
            Image(systemName: unread > 0 ? "bell.badge.fill" : "bell")
                .symbolRenderingMode(unread > 0 ? .palette : .monochrome)
                .foregroundStyle(unread > 0 ? AnyShapeStyle(.red) : AnyShapeStyle(.primary), .primary)
        }
        .help(T.notifications)
        .popover(isPresented: $open, arrowEdge: .bottom) {
            NotificationList(shell: shell)
        }
    }
}

private struct NotificationList: View {
    let shell: ShellStore

    var body: some View {
        let items = shell.notifications.items
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text(T.notifications).font(.headline)
                Spacer()
                if !items.isEmpty { Button(T.clearNotifications) { shell.vm.clearNotifications() } }
            }
            if items.isEmpty {
                Text(T.noNotifications).font(.callout).foregroundStyle(.secondary)
            } else {
                ScrollView {
                    VStack(spacing: 8) {
                        ForEach(items, id: \.id) { NotificationCard(notification: $0) }
                    }
                }
            }
        }
        .padding(14)
        .frame(width: 460)
        .frame(maxHeight: 560)
    }
}

private struct NotificationCard: View {
    let notification: KodelineKit.Notification
    @State private var expanded = false

    var body: some View {
        let zone = systemZone
        let error = notification.kind.level == .error
        let detail = lines(zone: zone)
        VStack(alignment: .leading, spacing: 6) {
            Button { expanded.toggle() } label: {
                HStack(alignment: .top, spacing: 8) {
                    Image(systemName: error ? "exclamationmark.circle" : "info.circle").foregroundStyle(error ? .red : .accentColor)
                    VStack(alignment: .leading, spacing: 2) {
                        Text("\(error ? T.notificationError : T.notificationInfo): \(NotificationsKt.notificationTitle(notification: notification, zone: zone))")
                            .font(.subheadline.weight(.semibold))
                            .multilineTextAlignment(.leading)
                        Text(F.dateTime(instant: notification.at, zone: zone)).font(.caption).foregroundStyle(.secondary)
                    }
                    Spacer()
                    if !detail.isEmpty { Image(systemName: expanded ? "chevron.up" : "chevron.down").foregroundStyle(.secondary) }
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .disabled(detail.isEmpty)
            if let link = notification.link, let url = URL(string: link) {
                Link(T.updateDownload, destination: url)
            }
            if expanded {
                ScrollView {
                    VStack(alignment: .leading, spacing: 3) {
                        ForEach(Array(detail.enumerated()), id: \.offset) { _, line in
                            Text(line.0).font(.caption.monospaced()).foregroundStyle(line.1).textSelection(.enabled)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .frame(maxHeight: 220)
                .padding(8)
                .background(.background, in: RoundedRectangle(cornerRadius: 6))
            }
        }
        .padding(10)
        .background((error ? Color.red : Color.accentColor).opacity(0.1), in: RoundedRectangle(cornerRadius: 10))
    }

    private func lines(zone: Kotlinx_datetimeTimeZone) -> [(String, Color)] {
        func color(_ tone: StepTone) -> Color {
            switch tone {
            case .info: .secondary
            case .success: .accentColor
            case .error: .red
            }
        }
        let log = notification.log.map { ("\(F.clock(instant: $0.at, zone: zone))  \($0.text)", color($0.tone)) }
        switch onEnum(of: notification.kind) {
        case .syncCompleted: return log
        case .syncFailed(let kind): return [(kind.message, .red)] + log
        case .actionFailed(let kind): return [(kind.action, .secondary), (kind.message, .red)]
        case .settingsSaved(let kind): return (kind.changes.isEmpty ? [T.noChanges] : kind.changes).map { ($0, .secondary) }
        case .cloudPublished(let kind): return [(T.notificationCloudPublishedDetail.fill(F.int(value: kind.count)), .accentColor)]
        case .cloudRejected(let kind): return [(F.module(module: kind.module), .secondary), (kind.reason, .red)]
        case .cloudDeferred, .cloudSessionExpired: return []
        case .updateAvailable(let kind): return [(kind.autoInstall ? T.notificationUpdateAutoDetail : T.notificationUpdateManualDetail, .secondary)]
        case .updateInstalling: return [(T.notificationUpdateInstallingDetail, .secondary)]
        case .updateFailed(let kind): return [(kind.message, .red)]
        }
    }
}
