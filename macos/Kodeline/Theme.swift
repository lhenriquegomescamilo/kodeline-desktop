import KodelineKit
import SwiftUI

// The accent of each colour theme (KodelineTheme's seeds); the rest is the system's, light or dark.
extension Theme {
    var accent: Color {
        switch self {
        case .`default`: Color(red: 0x43 / 255, green: 0x55 / 255, blue: 0xB9 / 255)
        case .teal: Color(red: 0x00 / 255, green: 0x96 / 255, blue: 0x88 / 255)
        case .red: Color(red: 0xF4 / 255, green: 0x43 / 255, blue: 0x36 / 255)
        case .deepOrange: Color(red: 0xFF / 255, green: 0x57 / 255, blue: 0x22 / 255)
        case .blueGray: Color(red: 0x60 / 255, green: 0x7D / 255, blue: 0x8B / 255)
        case .purple: Color(red: 0x9C / 255, green: 0x27 / 255, blue: 0xB0 / 255)
        }
    }
}

extension Appearance {
    var colorScheme: ColorScheme? {
        switch self {
        case .system: nil
        case .light: .light
        case .dark: .dark
        }
    }
}

extension Destination {
    var symbol: String {
        switch self {
        case .overview: "square.grid.2x2"
        case .code: "chevron.left.forwardslash.chevron.right"
        case .tickets: "checkmark.circle"
        case .velocity: "gauge.with.dots.needle.67percent"
        case .reviews: "text.bubble"
        case .network: "point.3.connected.trianglepath.dotted"
        case .settings: "gearshape"
        }
    }
}

enum Tone {
    case success, info, warning, neutral, error

    var color: Color {
        switch self {
        case .success: .green
        case .info: .accentColor
        case .warning: .orange
        case .neutral: .secondary
        case .error: .red
        }
    }
}
