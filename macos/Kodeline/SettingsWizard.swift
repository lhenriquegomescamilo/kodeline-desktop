import AppKit
import KodelineKit
import SwiftUI

// One source's wizard: method, where, credentials, board (Jira) and test. Nothing is saved until
// "Testar e guardar" passes; Cancel and Esc close it, a click outside does not.
struct WizardSheet: View {
    let state: WizardState
    let status: IntegrationStatus
    let store: SettingsStore

    private var vm: SettingsViewModel { store.vm }
    private var running: String? { store.busy[state.source] }

    var body: some View {
        let steps = state.steps
        let index = steps.firstIndex(of: state.step) ?? 0
        VStack(alignment: .leading, spacing: 12) {
            Text(T.wizardTitle.fill(F.source(source: state.source))).font(.title2.weight(.semibold))
            HStack(spacing: 14) {
                ForEach(Array(steps.enumerated()), id: \.offset) { i, step in
                    Text("\(i + 1) \(stepName(step: step))")
                        .font(.callout.weight(step == state.step ? .bold : .regular))
                        .foregroundStyle(step == state.step ? AnyShapeStyle(.tint) : AnyShapeStyle(.secondary))
                }
            }
            Divider()
            ScrollView {
                VStack(alignment: .leading, spacing: 10) {
                    switch state.step {
                    case .method: MethodStep(state: state, status: status, vm: vm)
                    case .where: WhereStep(state: state, vm: vm)
                    case .credentials: CredentialsStep(state: state, status: status, vm: vm, running: running)
                    case .board: BoardStep(state: state, vm: vm, running: running)
                    case .test: TestStep(state: state)
                    }
                    if let running {
                        HStack(spacing: 8) {
                            ProgressView().controlSize(.small)
                            Text(running).font(.caption).foregroundStyle(.tint)
                        }
                    }
                    if let error = state.error {
                        VStack(alignment: .leading, spacing: 6) {
                            Text(error.text).font(.callout).textSelection(.enabled)
                            if let review = error.review, review != state.step {
                                Button(T.review.fill(stepName(step: review))) { vm.goToStep(step: review) }.buttonStyle(.link)
                            }
                        }
                        .padding(10)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(.red.opacity(0.12), in: RoundedRectangle(cornerRadius: 8))
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .textFieldStyle(.roundedBorder)
            }
            Divider()
            HStack(spacing: 8) {
                Button(T.cancel) { vm.closeWizard() }.keyboardShortcut(.cancelAction)
                if index > 0 { Button(T.back) { vm.previousStep() }.disabled(running != nil) }
                Spacer()
                if state.step == .test {
                    Button { vm.testAndSave() } label: { BusyLabel(running == T.testing) { Text(T.testAndSave) } }
                        .buttonStyle(.borderedProminent)
                        .keyboardShortcut(.defaultAction)
                        .disabled(running != nil)
                        .help(running != nil ? T.lockedBusy : "")
                } else {
                    let blocked = running.map { _ in T.lockedBusy } ?? nextBlockedBy(state: state, status: status)
                    if let blocked { Label(blocked, systemImage: "lock").font(.caption).foregroundStyle(.secondary).lineLimit(2) }
                    Button(T.next) { vm.nextStep() }
                        .buttonStyle(.borderedProminent)
                        .keyboardShortcut(.defaultAction)
                        .disabled(blocked != nil)
                }
            }
        }
        .padding(20)
        .frame(width: 640, height: 600)
        // The CLI's answer and the board list are fetched as soon as their step opens.
        .task(id: state.step) {
            if state.step == .credentials, state.method == .cli, state.source != .jira, state.verified == nil { vm.verifyCli() }
            if state.step == .board, state.tree == nil { vm.findJiraBoards() }
        }
        .installConfirmation(store)
    }
}

private struct MethodStep: View {
    let state: WizardState
    let status: IntegrationStatus
    let vm: SettingsViewModel

    var body: some View {
        let tool = cliTool(source: state.source)
        Picker(T.accessMethod, selection: Binding(get: { state.method }, set: { vm.wizardMethod(method: $0) })) {
            Text(T.accessApi).tag(AccessMethod.api)
            Text(T.accessCli.fill(tool.command)).tag(AccessMethod.cli)
        }
        .pickerStyle(.segmented)
        .labelsHidden()
        Hint(state.method == .api ? T.methodApiText : state.source == .jira ? T.methodJiraCliText : T.methodCliText.fill(tool.command))
        if state.method == .cli, let auth = status.cli.first(where: { $0.tool == tool })?.auth, case .authenticated(let signedIn) = onEnum(of: auth) {
            Hint(T.methodCliReady.fill(tool.command, signedIn.login))
        }
    }
}

private struct WhereStep: View {
    let state: WizardState
    let vm: SettingsViewModel

    var body: some View {
        switch state.source {
        case .gitHub:
            Hint(T.whereGitHub)
            Labelled(T.organisation) { TextField(T.organisation, text: Binding(get: { state.organisation }, set: { vm.wizardOrganisation(value: $0) })) }
        case .gitLab:
            Hint(T.whereGitLab)
            Labelled(T.instanceUrl) { TextField(IntegrationSettings.companion.GITLAB_URL, text: Binding(get: { state.instanceUrl }, set: { vm.wizardInstanceUrl(value: $0) })) }
            Labelled(T.group) { TextField(T.group, text: Binding(get: { state.organisation }, set: { vm.wizardOrganisation(value: $0) })) }
        case .jira:
            Hint(T.whereJira)
            Labelled(T.site) { TextField("https://empresa.atlassian.net", text: Binding(get: { state.instanceUrl }, set: { vm.wizardInstanceUrl(value: $0) })) }
        }
    }
}

private struct CredentialsStep: View {
    let state: WizardState
    let status: IntegrationStatus
    let vm: SettingsViewModel
    let running: String?

    var body: some View {
        if state.source == .jira || state.method == .api {
            ForEach(tokenLinks(source: state.source, instanceUrl: state.instanceUrl), id: \.url) { link in
                VStack(alignment: .leading, spacing: 4) {
                    Text(link.title).font(.headline)
                    Hint(link.how)
                    if let url = URL(string: link.url) { Link(T.createToken, destination: url) }
                }
            }
            if state.source == .gitHub { Hint(T.ghSso) }
            Hint(T.tokenExpiry)
            if state.source == .jira {
                Labelled(T.jiraLogin) { TextField(T.jiraLogin, text: Binding(get: { state.login }, set: { vm.wizardLogin(value: $0) })) }
            }
            Labelled(state.source == .jira ? T.apiToken : T.personalAccessToken) {
                SecureField(state.source == .jira ? T.apiToken : T.personalAccessToken, text: Binding(get: { state.token }, set: { vm.wizardToken(value: $0) }))
                if state.tokenStored { Hint(T.tokenStoredHint) }
            }
        }
        if state.method == .cli {
            CliSteps(state: state, detection: status.cli.first { $0.tool == cliTool(source: state.source) }, vm: vm, running: running)
        }
    }
}

private struct CliSteps: View {
    let state: WizardState
    let detection: CliDetection?
    let vm: SettingsViewModel
    let running: String?

    var body: some View {
        let tool = cliTool(source: state.source)
        let login = cliLoginCommand(source: state.source, instanceUrl: state.instanceUrl)
        let installed = detection?.installed
        // Numbered only when signing in and verifying follow; jira-cli is configured by the app.
        Text(login == nil ? T.installCli.fill(tool.command) : T.cliInstallStep).font(.headline)
        StatusLine(
            symbol: installed != nil ? "terminal" : "info.circle",
            text: installed.map { T.cliDetected.fill(tool.command, $0.version, $0.path) } ?? T.cliNotFound.fill(tool.command)
        )
        if installed == nil {
            if let detection, let installer = detection.installer {
                CommandLine(command: installer.commandLine)
                let installing = T.installing.fill(tool.command)
                Button { vm.askInstall(detection: detection) } label: { BusyLabel(running == installing) { Text(T.installCli.fill(tool.command)) } }
                    .disabled(running != nil)
                    .help(running != nil && running != installing ? T.lockedBusy : "")
            }
            if let url = URL(string: cliInstallDocs(source: state.source)) { Link(T.cliInstallElsewhere, destination: url) }
        }
        if let login {
            Text(T.cliLoginStep).font(.headline)
            CommandLine(command: login)
            Hint(state.source == .gitHub ? T.ghLoginHow : T.glLoginHow)
            Text(T.cliVerifyStep).font(.headline)
            Button { vm.verifyCli() } label: { BusyLabel(running == T.verifying) { Text(T.verify) } }
                .disabled(installed == nil || running != nil)
                .help(installed == nil ? T.lockedCliNotFound.fill(tool.command) : running != nil && running != T.verifying ? T.lockedBusy : "")
            if let verified = state.verified {
                StatusLine(symbol: "checkmark.circle", text: T.cliSignedInAs.fill(tool.command, verified.login))
            }
        } else {
            Hint(T.jiraCliHow)
        }
    }
}

private struct BoardStep: View {
    let state: WizardState
    let vm: SettingsViewModel
    let running: String?

    var body: some View {
        Hint(T.boardDialogHint)
        Button { vm.findJiraBoards() } label: { BusyLabel(running == T.searchingBoards) { Text(T.findBoards) } }
            .disabled(running != nil)
            .help(running != nil && running != T.searchingBoards ? T.lockedBusy : "")
        if let tree = state.tree {
            JiraBoardPicker(tree: tree, selected: state.board) { vm.wizardBoard(board: $0) }
        }
    }
}

private struct TestStep: View {
    let state: WizardState

    var body: some View {
        Hint(T.testHow)
        let method = state.method == .api ? T.accessApi : T.accessCli.fill(cliTool(source: state.source).command)
        let place: String = switch state.source {
        case .gitHub: T.summaryOrganisation.fill(state.organisation)
        case .gitLab: T.summaryGroup.fill(IntegrationSettings.companion.gitLabHost(instanceUrl: state.instanceUrl), state.organisation)
        case .jira: [state.instanceUrl, state.board?.name].compactMap { $0 }.joined(separator: " · ")
        }
        Text("\(method) · \(place)")
    }
}

// Projects ("spaces") that open into their boards; one board is picked. The filter matches either.
private struct JiraBoardPicker: View {
    let tree: JiraBoardTree
    let selected: JiraBoard?
    let onSelect: (JiraBoard) -> Void
    @State private var filter = ""
    @State private var open: Set<String> = []

    var body: some View {
        let query = filter.trimmingCharacters(in: .whitespaces)
        let nodes = tree.projects.map { (key: $0.project.key, label: $0.project.label, boards: $0.boards) }
            + (tree.unassigned.isEmpty ? [] : [(key: "", label: T.unassignedBoards, boards: tree.unassigned)])
        let visible = nodes.compactMap { node -> (key: String, label: String, boards: [JiraBoard])? in
            let projectMatches = query.isEmpty || node.key.localizedCaseInsensitiveContains(query) || node.label.localizedCaseInsensitiveContains(query)
            let boards = projectMatches ? node.boards : node.boards.filter { $0.name.localizedCaseInsensitiveContains(query) }
            return boards.isEmpty ? nil : (node.key, node.label, boards)
        }
        VStack(alignment: .leading, spacing: 8) {
            TextField(T.filterProjectsBoards, text: $filter)
            if visible.isEmpty { Hint(T.noMatches) }
            List {
                ForEach(visible, id: \.key) { node in
                    DisclosureGroup(isExpanded: Binding(
                        get: { !query.isEmpty || open.contains(node.key) },
                        set: { if $0 { open.insert(node.key) } else { open.remove(node.key) } }
                    )) {
                        ForEach(Array(node.boards.enumerated()), id: \.offset) { _, board in
                            Button { onSelect(board) } label: {
                                HStack(spacing: 8) {
                                    Image(systemName: board == selected ? "largecircle.fill.circle" : "circle").foregroundStyle(.tint)
                                    Image(systemName: "rectangle.3.group").foregroundStyle(.secondary)
                                    Text(board.name)
                                    Spacer()
                                    Text(board.type).font(.caption).foregroundStyle(.secondary)
                                }
                                .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                        }
                    } label: {
                        HStack {
                            Label(node.label, systemImage: open.contains(node.key) ? "folder.fill" : "folder").font(.headline)
                            Spacer()
                            Text(T.boardsInProject.fill(node.boards.count)).font(.caption).foregroundStyle(.secondary)
                        }
                    }
                }
            }
            .frame(height: 320)
        }
        .onAppear { if let key = selected?.projectKey { open.insert(key) } }
    }
}

// A command to run in a terminal, with a button that copies it.
private struct CommandLine: View {
    let command: String

    var body: some View {
        HStack {
            Text(command).font(.callout.monospaced()).textSelection(.enabled)
            Spacer()
            Button {
                NSPasteboard.general.clearContents()
                NSPasteboard.general.setString(command, forType: .string)
            } label: { Image(systemName: "doc.on.doc") }
                .buttonStyle(.borderless)
                .help(copyText)
        }
        .padding(8)
        .background(.quaternary.opacity(0.5), in: RoundedRectangle(cornerRadius: 6))
    }
}

private struct StatusLine: View {
    let symbol: String
    let text: String

    var body: some View {
        Label(text, systemImage: symbol).font(.caption).foregroundStyle(.secondary)
    }
}

private struct Hint: View {
    let text: String

    init(_ text: String) { self.text = text }

    var body: some View {
        Text(text).font(.caption).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
    }
}

private struct Labelled<Content: View>: View {
    let label: String
    @ViewBuilder let content: Content

    init(_ label: String, @ViewBuilder content: () -> Content) {
        self.label = label
        self.content = content()
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(label).font(.caption).foregroundStyle(.secondary)
            content
        }
    }
}
