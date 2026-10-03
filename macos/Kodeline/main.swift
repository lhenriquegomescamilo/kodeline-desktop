import AppKit
import KodelineKit

// `Kodeline --check-updates` is the update agent that launchd runs at login and every 6 hours
// (OsUpdateAgent): no window, out as soon as it has checked. Anything else opens the app.
if CommandLine.arguments.contains("--check-updates") {
    Task {
        let failure = try? await AppleGraph.companion.checkForUpdates(app: AppInfo.current, signatures: CryptoKitReleaseSignatures())
        if let failure { FileHandle.standardError.write(Data("Kodeline --check-updates: \(failure)\n".utf8)) }
        exit(failure == nil ? 0 : 1)
    }
    dispatchMain()
}

KodelineApp.main()
