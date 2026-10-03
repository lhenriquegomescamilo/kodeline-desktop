import AppKit
import KodelineKit
import SwiftUI

struct KodelineApp: App {
    @State private var model = AppModel()

    var body: some Scene {
        Window("Kodeline", id: "main") {
            RootView(model: model)
                .frame(minWidth: 1100, minHeight: 720)
                .task { await model.start() }
        }
        .defaultSize(width: 1280, height: 860)
        .commands {
            CommandGroup(after: .newItem) {
                Button(T.navSync) { model.stores?.shell.vm.syncNow() }
                    .keyboardShortcut("r")
                    .disabled(model.stores?.shell.syncing ?? true)
            }
        }
    }
}

// The graph, once AppleGraph has started it: one store per view model, alive for the whole run.
@MainActor @Observable
final class AppModel {
    enum Phase { case starting, failed(String), ready }
    private(set) var phase = Phase.starting
    private(set) var stores: Stores?
    private var graph: AppleGraph?

    func start() async {
        guard graph == nil else { return }
        do {
            let start = try await AppleGraph.companion.start(app: AppInfo.current, signatures: CryptoKitReleaseSignatures()) { [weak self] in
                // The auto-update's installer waits for the app to end.
                Task { @MainActor in self?.graph?.close(); NSApp.terminate(nil) }
            }
            switch onEnum(of: start) {
            case .started(let started):
                graph = started.graph
                let stores = Stores(started.graph.ui)
                self.stores = stores
                phase = .ready
                DevSnapshot.runIfAsked(stores)
            case .failed(let failed):
                phase = .failed(failed.message)
            }
        } catch {
            phase = .failed(error.localizedDescription)
        }
    }
}

@MainActor
final class Stores {
    let ui: UiViewModels
    let shell: ShellStore
    let overview: ScreenStore<PerformanceOverview>
    let contributions: ContributionsStore
    let tickets: ScreenStore<TicketsView>
    let velocity: VelocityStore
    let reviews: ReviewsStore
    let network: ScreenStore<NetworkView>
    let settings: SettingsStore

    init(_ ui: UiViewModels) {
        self.ui = ui
        shell = ShellStore(ui.shell)
        overview = ScreenStore(ui.overview)
        contributions = ContributionsStore(ui.contributions)
        tickets = ScreenStore(ui.tickets)
        velocity = VelocityStore(ui.velocity)
        reviews = ReviewsStore(ui.reviews)
        network = ScreenStore(ui.network)
        settings = SettingsStore(ui.settings)
    }
}

struct RootView: View {
    let model: AppModel
    @State private var language = Strings.shared.language

    var body: some View {
        Group {
            switch model.phase {
            case .starting:
                ProgressView(T.loading).frame(maxWidth: .infinity, maxHeight: .infinity)
            case .failed(let message):
                ContentUnavailableView("Kodeline", systemImage: "exclamationmark.triangle", description: Text(message))
            case .ready:
                if let stores = model.stores { ShellView(stores: stores) }
            }
        }
        // Every text comes from Strings, outside SwiftUI's state: a new language redraws the window.
        .id(language)
        .task { for await value in Strings.shared.languageFlow { language = value } }
    }
}
