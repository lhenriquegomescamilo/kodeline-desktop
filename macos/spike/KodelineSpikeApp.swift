import Charts
import KodelineKit
import SwiftUI

// Fase 0 (prova): a app nativa a ler os casos de uso reais do Kotlin pelo KodelineKit.
@main
struct KodelineSpikeApp: App {
    @State private var model = SpikeModel()

    var body: some Scene {
        WindowGroup("Kodeline") {
            ContentView(model: model)
                .frame(minWidth: 640, minHeight: 420)
        }
    }
}

// O StateFlow do Kotlin chega como AsyncSequence (SKIE); cada estado novo redesenha a janela.
@MainActor
@Observable
final class SpikeModel {
    var state: SpikeState = SpikeStateLoading.shared
    private let graph = SpikeGraph()

    init() {
        graph.start()
        Task { [weak self] in
            guard let self else { return }
            for await state in graph.state { self.state = state }
        }
    }
}

struct ContentView: View {
    let model: SpikeModel

    var body: some View {
        // sealed interface → enum Swift exaustivo (SKIE).
        switch onEnum(of: model.state) {
        case .loading:
            ProgressView()
        case .failed(let failed):
            Text(failed.message).foregroundStyle(.red)
        case .ready(let ready):
            ReadyView(ready: ready)
        }
    }
}

struct ReadyView: View {
    let ready: SpikeStateReady

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            Text("Sprints: \(ready.sprints.joined(separator: ", "))").font(.headline)
            HStack(spacing: 24) {
                Tile(label: "Commits", value: Int(ready.commits))
                Tile(label: "MRs merged", value: Int(ready.merged))
                Tile(label: "Reviews", value: Int(ready.reviews))
                Tile(label: "Tickets", value: Int(ready.tickets))
                Tile(label: "Pontos", value: Int(ready.points))
            }
            Chart(Array(ready.velocity.enumerated()), id: \.offset) { item in
                BarMark(x: .value("Sprint", "S\(item.offset + 1)"), y: .value("Entregue", item.element.intValue))
            }
            .frame(height: 180)
        }
        .padding(24)
    }
}

struct Tile: View {
    let label: String
    let value: Int

    var body: some View {
        VStack(alignment: .leading) {
            Text("\(value)").font(.largeTitle.bold())
            Text(label).foregroundStyle(.secondary)
        }
    }
}
