import AppKit
import KodelineKit

// Older releases had launchd run `Kodeline --check-updates` at login and every 6 hours. The
// auto-update is gone: when launchd asks, its job is taken away (RetiredUpdateAgent) and nothing
// opens.
if CommandLine.arguments.contains("--check-updates") {
    Task {
        _ = try? await AppleGraph.companion.retireUpdateAgent()
        exit(0)
    }
    dispatchMain()
}

// Anything else opens the app: the window and everything in it are Kotlin (KodelineMac, Compose);
// here only what AppKit asks of an app, the menu and quitting with the window.
final class AppDelegate: NSObject, NSApplicationDelegate {
    func applicationDidFinishLaunching(_ notification: Notification) {
        NSApp.mainMenu = Self.menu()
        // The version macos/build.sh wrote in the Info.plist.
        KodelineMac.shared.open(version: Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "0.0.0")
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
