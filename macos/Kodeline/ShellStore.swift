import Foundation
import KodelineKit

// ShellViewModel's state: destination, the sprints every screen filters by, sync, notifications,
// the Kodeline account and the appearance.
@MainActor @Observable
final class ShellStore {
    let vm: ShellViewModel
    private(set) var destination = Destination.overview
    private(set) var sprints: [SprintOption] = []
    private(set) var selectedSprints: Set<AnyHashable> = []
    private(set) var syncing = false
    private(set) var nextSyncAt: Date?
    private(set) var activity = SyncActivity.companion.Idle
    private(set) var enabledSources: Int32 = 0
    private(set) var syncError: String?
    private(set) var notifications = Notifications(items: [], nextId: 1)
    private(set) var cloud: CloudStatus?
    private(set) var cloudConfirmation: CloudSyncConfirmation?
    private(set) var appearance = Appearance.system
    private(set) var theme = Theme.`default`
    private(set) var dataVersion: Int32 = 0
    // At least one source enabled: otherwise the screens invite to Settings.
    private(set) var configured = false

    init(_ vm: ShellViewModel) {
        self.vm = vm
        observe(vm.destination) { [weak self] in self?.destination = $0 }
        observe(vm.sprints) { [weak self] in self?.sprints = $0 }
        observe(vm.selectedSprints) { [weak self] in self?.selectedSprints = $0 }
        observe(vm.syncing) { [weak self] in self?.syncing = $0.boolValue }
        observe(vm.nextSyncAt) { [weak self] in self?.nextSyncAt = $0?.date }
        observe(vm.syncActivity) { [weak self] in self?.activity = $0 }
        observe(vm.enabledSources) { [weak self] in self?.enabledSources = $0.int32Value }
        observe(vm.syncError) { [weak self] in self?.syncError = $0 }
        observe(vm.notifications) { [weak self] in self?.notifications = $0 }
        observe(vm.cloud) { [weak self] in self?.cloud = $0 }
        observe(vm.cloudConfirmation) { [weak self] in self?.cloudConfirmation = $0 }
        observe(vm.appearance) { [weak self] in self?.appearance = $0 }
        observe(vm.theme) { [weak self] in self?.theme = $0 }
        observe(vm.dataVersion) { [weak self] in self?.dataVersion = $0.int32Value }
        observe(vm.configured) { [weak self] in self?.configured = $0.boolValue }
    }

    // The sprints the header names: the ticked ones, or the active one (else the latest).
    var shownSprints: [SprintOption] {
        let ticked = sprints.filter { selectedSprints.contains($0.id as! AnyHashable) }
        if !ticked.isEmpty { return ticked }
        return (sprints.first { $0.state == .active } ?? sprints.first).map { [$0] } ?? []
    }

    var progress: Double? { activity.progress(enabledSources: enabledSources).map { Double(truncating: $0) } }
}
