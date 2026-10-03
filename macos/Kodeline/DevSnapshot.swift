import AppKit
import KodelineKit

// Development only: KODELINE_SNAPSHOT=<dir> opens each destination in turn, writes the window as
// <dir>/<destination>.png and quits. Lets the screens be checked without screen recording rights.
@MainActor
enum DevSnapshot {
    static func runIfAsked(_ stores: Stores) {
        guard let dir = ProcessInfo.processInfo.environment["KODELINE_SNAPSHOT"] else { return }
        Task { @MainActor in
            try? await Task.sleep(for: .seconds(3))
            for destination in Destination.allCases {
                stores.shell.vm.navigate(destination: destination)
                try? await Task.sleep(for: .seconds(2))
                // The app's own window, as the window server draws it (no screen recording rights needed).
                guard let window = NSApp.windows.first(where: \.isVisible),
                      let image = CGWindowListCreateImage(.null, .optionIncludingWindow, CGWindowID(window.windowNumber), [.boundsIgnoreFraming]) else { continue }
                try? NSBitmapImageRep(cgImage: image).representation(using: .png, properties: [:])?.write(to: URL(fileURLWithPath: "\(dir)/\(destination.name.lowercased()).png"))
            }
            // KODELINE_SNAPSHOT_WIZARD=github|gitlab|jira: that source's wizard too (opening it writes nothing).
            let wizard = ProcessInfo.processInfo.environment["KODELINE_SNAPSHOT_WIZARD"]
            if let source = SourceSystem.allCases.first(where: { $0.name.lowercased() == wizard }) {
                stores.shell.vm.navigate(destination: .settings)
                stores.settings.vm.openWizard(source: source)
                try? await Task.sleep(for: .seconds(2))
                if let sheet = NSApp.windows.first(where: { $0.isVisible && $0.isSheet }),
                   let image = CGWindowListCreateImage(.null, .optionIncludingWindow, CGWindowID(sheet.windowNumber), [.boundsIgnoreFraming]) {
                    try? NSBitmapImageRep(cgImage: image).representation(using: .png, properties: [:])?.write(to: URL(fileURLWithPath: "\(dir)/wizard.png"))
                }
                stores.settings.vm.closeWizard()
                // The app does not quit while the sheet is still closing.
                try? await Task.sleep(for: .seconds(1))
            }
            NSApp.terminate(nil)
        }
    }
}
