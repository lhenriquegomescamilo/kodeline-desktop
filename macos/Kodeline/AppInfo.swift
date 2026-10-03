import Foundation
import KodelineKit

// What the bundle says about this build (Info.plist, written by macos/build.sh).
enum AppInfo {
    static var current: AppleApp {
        let info = Bundle.main.infoDictionary ?? [:]
        let version = info["CFBundleShortVersionString"] as? String ?? "0.0.0"
        let production = info["KodelineProfile"] as? String == "prod"
        // Only the release build replaces itself; a development build never does.
        let updates = info["KodelineUpdates"] as? Bool ?? false
        return AppleApp(version: version, production: production, executable: updates ? Bundle.main.executablePath : nil)
    }
}
