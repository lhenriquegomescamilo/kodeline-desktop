import AppKit
import KodelineKit

// `Kodeline --check-updates` is the update agent that launchd runs at login and every 6 hours
// (OsUpdateAgent): no window, out as soon as it has checked.
if CommandLine.arguments.contains("--check-updates") {
    Task {
        let failure = try? await AppleGraph.companion.checkForUpdates(app: AppInfo.current, signatures: CryptoKitReleaseSignatures())
        if let failure { FileHandle.standardError.write(Data("Kodeline --check-updates: \(failure)\n".utf8)) }
        exit(failure == nil ? 0 : 1)
    }
    dispatchMain()
}

// Anything else opens the app: the window and everything in it are Kotlin (KodelineMac, Compose);
// here only what AppKit asks of an app, the menu and quitting with the window.
final class AppDelegate: NSObject, NSApplicationDelegate {
    func applicationDidFinishLaunching(_ notification: Notification) {
        NSApp.mainMenu = Self.menu()
        KodelineMac.shared.open(app: AppInfo.current, signatures: CryptoKitReleaseSignatures())
        NSApp.activate(ignoringOtherApps: true)
    }

    func applicationShouldTerminateAfterLastWindowClosed(_ sender: NSApplication) -> Bool { true }

    // The application menu: about, hide, quit (⌘Q). Editing shortcuts (⌘C, ⌘V…) are Compose's own.
    private static func menu() -> NSMenu {
        let app = NSMenu()
        app.addItem(withTitle: "Sobre o Kodeline", action: #selector(NSApplication.orderFrontStandardAboutPanel(_:)), keyEquivalent: "")
        app.addItem(.separator())
        app.addItem(withTitle: "Ocultar o Kodeline", action: #selector(NSApplication.hide(_:)), keyEquivalent: "h")
        let others = app.addItem(withTitle: "Ocultar os outros", action: #selector(NSApplication.hideOtherApplications(_:)), keyEquivalent: "h")
        others.keyEquivalentModifierMask = [.command, .option]
        app.addItem(.separator())
        app.addItem(withTitle: "Sair do Kodeline", action: #selector(NSApplication.terminate(_:)), keyEquivalent: "q")
        let window = NSMenu(title: "Janela")
        window.addItem(withTitle: "Minimizar", action: #selector(NSWindow.performMiniaturize(_:)), keyEquivalent: "m")
        window.addItem(withTitle: "Fechar", action: #selector(NSWindow.performClose(_:)), keyEquivalent: "w")
        let bar = NSMenu()
        for (title, submenu) in [("Kodeline", app), ("Janela", window)] {
            let item = NSMenuItem(title: title, action: nil, keyEquivalent: "")
            item.submenu = submenu
            bar.addItem(item)
        }
        return bar
    }
}

let delegate = AppDelegate()
NSApplication.shared.delegate = delegate
NSApplication.shared.setActivationPolicy(.regular)
NSApplication.shared.run()
