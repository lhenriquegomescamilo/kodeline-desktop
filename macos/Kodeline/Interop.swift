import Foundation
import KodelineKit
import SwiftUI

// Kotlin's StateFlows, mirrored into @Observable stores on the main actor. Each subscription lives
// as long as the store (one per screen, for the whole run).
@MainActor
func observe<T>(_ flow: SkieSwiftStateFlow<T>, _ update: @escaping @MainActor (T) -> Void) {
    update(flow.value)
    Task { @MainActor in for await value in flow { update(value) } }
}

@MainActor
func observe<T>(_ flow: SkieSwiftOptionalStateFlow<T>, _ update: @escaping @MainActor (T?) -> Void) {
    update(flow.value)
    Task { @MainActor in for await value in flow { update(value) } }
}

// A screen's UiState with its data typed again (Kotlin's interface generics do not reach Swift).
enum Loaded<T> {
    case loading, notConfigured, failed(String), ready(T)

    init(_ state: UiState) {
        switch onEnum(of: state) {
        case .loading: self = .loading
        case .notConfigured: self = .notConfigured
        case .failed(let failed): self = .failed(failed.message)
        case .ready(let ready): self = (ready.data as? T).map { .ready($0) } ?? .failed("unexpected \(type(of: ready.data))")
        }
    }
}

// One screen's state: what every ScreenViewModel has.
@MainActor @Observable
final class ScreenStore<T: AnyObject> {
    private(set) var state: Loaded<T> = .loading
    let vm: ScreenViewModel<T>

    init(_ vm: ScreenViewModel<T>) {
        self.vm = vm
        observe(vm.state) { [weak self] in self?.state = Loaded($0) }
    }
}

// Value classes (SprintId, TicketKey…) reach Swift as opaque Kotlin objects: equal and hashable as in
// Kotlin, shown by their toString, "SprintId(value=58)".
func idText(_ id: Any) -> String {
    let text = "\(id)"
    guard let open = text.firstIndex(of: "("), text.hasSuffix(")"), text[open...].hasPrefix("(value=") else { return text }
    return String(text[text.index(open, offsetBy: 7)..<text.index(before: text.endIndex)])
}

extension KotlinInstant {
    var date: Date { Date(timeIntervalSince1970: TimeInterval(toEpochMilliseconds()) / 1000) }

    static var now: KotlinInstant { KotlinInstant.companion.fromEpochMilliseconds(epochMilliseconds: Int64(Date().timeIntervalSince1970 * 1000)) }
}

// The user's time zone, for Format's dates.
var systemZone: Kotlinx_datetimeTimeZone { Kotlinx_datetimeTimeZone.companion.currentSystemDefault() }

// The shared texts and formats.
let T = Strings.shared
let F = Format.shared

extension String {
    // Strings.kt's placeholders, filled in order.
    func fill(_ values: Any...) -> String {
        values.reduce(self) { text, value in
            let s = "\(value)"
            let next = [text.range(of: "%s"), text.range(of: "%d")].compactMap { $0 }.min { $0.lowerBound < $1.lowerBound }
            return next.map { text.replacingCharacters(in: $0, with: s) } ?? text
        }
    }
}
