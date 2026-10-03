import AppKit
import KodelineKit
import SwiftUI

// "Ajustes": the integrations (each configured by its wizard), sprint and metrics, appearance, sync
// and the Kodeline account. "Guardar alterações" saves the form; the wizard saves its source.
struct SettingsScreen: View {
    let store: SettingsStore
    let shell: ShellStore

    var body: some View {
        VStack(alignment: .leading, spacing: 24) {
            ScreenHeader(T.settingsTitle, T.settingsSubtitle) {
                Button { store.vm.save() } label: { BusyLabel(store.saving) { Text(T.saveChanges) } }
                .buttonStyle(.borderedProminent)
                .disabled(store.form == nil || store.saving)
                .help(store.form == nil ? T.lockedLoading : "")
            }
            if let message = store.message {
                HStack {
                    Text(message).textSelection(.enabled)
                    Spacer()
                    Button("OK") { store.vm.dismissMessage() }
                }
                .padding(10)
                .background(.tint.opacity(0.12), in: RoundedRectangle(cornerRadius: 8))
            }
            switch store.screen.state {
            case .loading, .notConfigured: LoadingView()
            case .failed(let message): ErrorBanner(message: message) { store.vm.refresh() }
            case .ready(let status):
                if let form = store.form { SettingsContent(status: status, form: form, store: store, shell: shell) } else { LoadingView() }
            }
        }
        .sheet(isPresented: Binding(get: { store.wizard != nil }, set: { if !$0 { store.vm.closeWizard() } })) {
            if let wizard = store.wizard, case .ready(let status) = store.screen.state {
                WizardSheet(state: wizard, status: status, store: store)
            }
        }
        // The wizard asks for installs; this one is for when it is closed.
        .installConfirmation(store, when: store.wizard == nil)
    }
}

extension View {
    // "Instalar o gh?" with the exact command the system will run.
    func installConfirmation(_ store: SettingsStore, when shown: Bool = true) -> some View {
        alert(
            T.installDialogTitle.fill(store.pendingInstall?.tool.command ?? ""),
            isPresented: Binding(get: { shown && store.pendingInstall != nil }, set: { if !$0 { store.vm.dismissInstall() } }),
            presenting: store.pendingInstall
        ) { _ in
            Button(T.install) { store.vm.confirmInstall() }
            Button(T.cancel, role: .cancel) { store.vm.dismissInstall() }
        } message: { detection in
            Text(T.installDialogText.fill(detection.installer?.commandLine ?? ""))
        }
    }
}

private struct SettingsContent: View {
    let status: IntegrationStatus
    let form: SettingsForm
    let store: SettingsStore
    let shell: ShellStore

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            Columns(1, 1, 1) {
                ForEach(SourceSystem.allCases, id: \.self) { IntegrationCard(source: $0, status: status, vm: store.vm) }
            }
            Columns(1, 1) {
                MetricsCard(form: form, vm: store.vm)
                SyncCard(status: status, form: form, store: store, shell: shell)
            }
            CloudCard(store: store, shell: shell)
        }
    }
}

// Status only: how the source is connected and as whom. Configuring happens in the wizard.
private struct IntegrationCard: View {
    let source: SourceSystem
    let status: IntegrationStatus
    let vm: SettingsViewModel

    var body: some View {
        let settings = status.settings.integration(source: source)
        Card {
            HStack(spacing: 8) {
                Image(systemName: source.symbol).foregroundStyle(.tint)
                Text(F.source(source: source)).font(.headline)
                Spacer()
                if let warning = tokenExpiryWarning(settings: settings, now: KotlinInstant.now) {
                    StatusChip(text: warning, tone: .warning, symbol: "exclamationmark.triangle")
                } else if settings.enabled {
                    StatusChip(text: T.connected, tone: .success, symbol: "checkmark.circle")
                } else {
                    StatusChip(text: T.notConfigured, tone: .neutral)
                }
                HelpTip(T.helpIntegrationCard.fill(F.source(source: source)))
            }
            VStack(alignment: .leading, spacing: 2) {
                ForEach(integrationSummary(settings: settings, identity: status.identities[source]), id: \.self) {
                    Text($0).font(.caption).foregroundStyle(.secondary)
                }
            }
            Button(settings.enabled ? T.reconfigure : T.configure) { vm.openWizard(source: source) }
        }
    }
}

private extension SourceSystem {
    var symbol: String {
        switch self {
        case .gitHub: "point.3.connected.trianglepath.dotted"
        case .gitLab: "arrow.triangle.branch"
        case .jira: "ticket"
        }
    }
}

private struct MetricsCard: View {
    let form: SettingsForm
    let vm: SettingsViewModel

    var body: some View {
        Card(T.sprintAndMetrics, help: T.helpMetricsCard) {
            Field(T.sprintLength) {
                Picker(T.sprintLength, selection: Binding(get: { form.metrics.sprintLengthDays }, set: { vm.sprintLength(days: $0) })) {
                    Text(T.oneWeek).tag(Int32(7))
                    Text(T.twoWeeks).tag(Int32(14))
                    Text(T.threeWeeks).tag(Int32(21))
                }
            }
            Field(T.storyPointsField) {
                TextField(T.storyPointsField, text: Binding(get: { form.storyPointsField }, set: { vm.updateStoryPointsField(field: $0) }))
                    .textFieldStyle(.roundedBorder)
            }
            Toggle(T.countReviews, isOn: Binding(get: { form.metrics.countReviewsAsContribution }, set: { vm.countReviews(on: $0) }))
            Toggle(T.linkByKey, isOn: Binding(get: { form.metrics.linkMergeRequestsByKey }, set: { vm.linkByKey(on: $0) }))
            Toggle(T.countUnpointed, isOn: Binding(get: { form.metrics.countUnpointedAsOne }, set: { vm.countUnpointed(on: $0) }))
            Divider()
            Field(T.appearance) {
                Picker(T.appearance, selection: Binding(get: { form.appearance }, set: { vm.updateAppearance(appearance: $0) })) {
                    Text(T.appearanceSystem).tag(Appearance.system)
                    Text(T.appearanceLight).tag(Appearance.light)
                    Text(T.appearanceDark).tag(Appearance.dark)
                }
            }
            Field(T.themeLabel) {
                HStack(spacing: 6) {
                    ForEach(Theme.allCases, id: \.self) { theme in
                        let selected = form.theme == theme
                        Button { vm.updateTheme(theme: theme) } label: {
                            HStack(spacing: 5) {
                                Circle().fill(theme.accent).frame(width: 10, height: 10)
                                Text(themeName(theme: theme)).font(.caption)
                            }
                            .padding(.horizontal, 8)
                            .padding(.vertical, 4)
                            .background(selected ? AnyShapeStyle(theme.accent.opacity(0.2)) : AnyShapeStyle(.quaternary.opacity(0.5)), in: Capsule())
                            .overlay(Capsule().strokeBorder(selected ? theme.accent : .clear))
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            Field(T.languageLabel) {
                Picker(T.languageLabel, selection: Binding(get: { form.language }, set: { vm.updateLanguage(language: $0) })) {
                    Text(T.languageSystem).tag(Language.system)
                    Text(T.languagePortuguese).tag(Language.portuguese)
                    Text(T.languageEnglish).tag(Language.english)
                }
            }
        }
        .toggleStyle(TrailingSwitch())
    }
}

// The label on the left and the switch at the far right, as System Settings lays them out.
struct TrailingSwitch: ToggleStyle {
    func makeBody(configuration: Configuration) -> some View {
        HStack {
            configuration.label
            Spacer()
            Toggle("", isOn: configuration.$isOn).labelsHidden().toggleStyle(.switch).controlSize(.small)
        }
    }
}

// A caption over its control, as the cards lay their fields out.
private struct Field<Content: View>: View {
    let label: String
    @ViewBuilder let content: Content

    init(_ label: String, @ViewBuilder content: () -> Content) {
        self.label = label
        self.content = content()
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(label).font(.caption).foregroundStyle(.secondary)
            content.labelsHidden().pickerStyle(.segmented)
        }
    }
}

private struct SyncCard: View {
    let status: IntegrationStatus
    let form: SettingsForm
    let store: SettingsStore
    let shell: ShellStore

    var body: some View {
        Card(T.syncSection, help: T.helpSyncCard) {
            Field(T.frequency) {
                Picker(T.frequency, selection: Binding(get: { form.sync.frequencyMinutes }, set: { store.vm.syncFrequency(minutes: $0) })) {
                    Text(T.every30).tag(Int32(30))
                    Text(T.everyHour).tag(Int32(60))
                    Text(T.manualOnly).tag(Int32(0))
                }
            }
            TimelineView(.periodic(from: .now, by: 1)) { context in
                Text(countdown(now: context.date)).font(.caption.weight(.medium)).foregroundStyle(.tint)
            }
            Toggle(T.autoUpdate, isOn: Binding(get: { form.updates.autoInstall }, set: { store.vm.updateAutoInstall(on: $0) }))
                .toggleStyle(TrailingSwitch())
            Text(T.autoUpdateHint).font(.caption).foregroundStyle(.secondary)
            VStack(alignment: .leading, spacing: 6) {
                ForEach(SourceSystem.allCases, id: \.self) { source in
                    let entry = status.lastSync[source]
                    let ok = entry?.outcome is SyncOutcomeCompleted
                    Label {
                        Text(lastSyncLine(source: source, entry: entry, zone: systemZone)).font(.caption)
                    } icon: {
                        Image(systemName: ok ? "checkmark.circle" : "exclamationmark.triangle").foregroundStyle(ok ? Color.accentColor : .orange)
                    }
                }
            }
            HStack(spacing: 8) {
                Button { store.vm.syncNow() } label: { BusyLabel(shell.syncing) { Label(T.navSync, systemImage: "arrow.triangle.2.circlepath") } }
                .disabled(shell.syncing)
                Button(T.clearCache, role: .destructive) { store.vm.clearCache() }
                    .disabled(shell.syncing)
                    .help(shell.syncing ? T.lockedSyncing : "")
            }
            SyncProgressPanel(status: status, shell: shell)
        }
    }

    // The shell's countdown, as the toolbar shows it.
    private func countdown(now: Date) -> String {
        if shell.syncing { return T.syncing }
        guard let due = shell.nextSyncAt else { return T.nextSyncManual }
        let total = Int(due.timeIntervalSince(now))
        if total <= 0 { return T.syncStarting }
        let clock = total >= 3600
            ? String(format: "%d:%02d:%02d", total / 3600, (total % 3600) / 60, total % 60)
            : String(format: "%02d:%02d", total / 60, total % 60)
        return T.nextSyncIn.fill(clock)
    }
}

// The running cycle's progress, what is happening under the hood (open while it runs) and the
// elapsed time; when idle, the last cycle's steps and how long it took.
private struct SyncProgressPanel: View {
    let status: IntegrationStatus
    let shell: ShellStore
    @State private var expanded: Bool?

    var body: some View {
        let activity = shell.activity
        VStack(alignment: .leading, spacing: 8) {
            if shell.syncing {
                if let progress = shell.progress { ProgressView(value: progress) } else { ProgressView().progressViewStyle(.linear) }
            }
            TimelineView(.periodic(from: .now, by: 1)) { _ in
                if let line = syncElapsedLine(activity: activity, status: status, syncing: shell.syncing, now: KotlinInstant.now) {
                    Text(line).font(.caption).foregroundStyle(.secondary)
                }
            }
            if !activity.steps.isEmpty {
                let open = expanded ?? shell.syncing
                DisclosureGroup(isExpanded: Binding(get: { open }, set: { expanded = $0 })) {
                    ScrollViewReader { proxy in
                        ScrollView {
                            VStack(alignment: .leading, spacing: 3) {
                                ForEach(Array(activity.steps.enumerated()), id: \.offset) { index, step in
                                    Text("\(F.clock(instant: step.at, zone: systemZone))  \(step.text)")
                                        .font(.caption.monospaced())
                                        .foregroundStyle(step.tone.color)
                                        .lineLimit(2)
                                        .id(index)
                                }
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(10)
                        }
                        .frame(maxHeight: 260)
                        .background(.background, in: RoundedRectangle(cornerRadius: 8))
                        // Follow the newest step while the cycle runs.
                        .onChange(of: activity.steps.count) { _, count in
                            if shell.syncing { withAnimation { proxy.scrollTo(count - 1, anchor: .bottom) } }
                        }
                    }
                } label: {
                    Text("\(T.syncUnderTheHood) · \(T.nSteps.fill(activity.steps.count))").font(.caption).foregroundStyle(.secondary)
                }
                .onChange(of: shell.syncing) { _, syncing in if syncing { expanded = true } }
            }
        }
    }
}

private extension StepTone {
    var color: Color {
        switch self {
        case .info: .secondary
        case .success: .accentColor
        case .error: .red
        }
    }
}
