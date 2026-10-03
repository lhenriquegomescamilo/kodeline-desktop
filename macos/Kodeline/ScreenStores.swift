import Foundation
import KodelineKit

// The screens whose view models hold more than their data.

@MainActor @Observable
final class ContributionsStore {
    let vm: ContributionsViewModel
    let screen: ScreenStore<ContributionsView>
    private(set) var query: ListContributions.Query

    init(_ vm: ContributionsViewModel) {
        self.vm = vm
        screen = ScreenStore(vm)
        query = vm.query.value
        observe(vm.query) { [weak self] in self?.query = $0 }
    }
}

@MainActor @Observable
final class VelocityStore {
    let vm: VelocityViewModel
    let screen: ScreenStore<VelocityHistory>
    private(set) var message: String?

    init(_ vm: VelocityViewModel) {
        self.vm = vm
        screen = ScreenStore(vm)
        observe(vm.message) { [weak self] in self?.message = $0 }
    }
}

@MainActor @Observable
final class ReviewsStore {
    let vm: ReviewsViewModel
    let screen: ScreenStore<ReviewMetricsView>
    private(set) var direction = ReviewDirection.given

    init(_ vm: ReviewsViewModel) {
        self.vm = vm
        screen = ScreenStore(vm)
        observe(vm.direction) { [weak self] in self?.direction = $0 }
    }
}

@MainActor @Observable
final class SettingsStore {
    let vm: SettingsViewModel
    let screen: ScreenStore<IntegrationStatus>
    private(set) var form: SettingsForm?
    private(set) var message: String?
    private(set) var saving = false
    private(set) var pendingInstall: CliDetection?
    private(set) var busy: [SourceSystem: String] = [:]
    private(set) var wizard: WizardState?
    private(set) var cloudForm: CloudForm
    private(set) var cloudBusy = false

    init(_ vm: SettingsViewModel) {
        self.vm = vm
        screen = ScreenStore(vm)
        cloudForm = vm.cloudForm.value
        observe(vm.form) { [weak self] in self?.form = $0 }
        observe(vm.message) { [weak self] in self?.message = $0 }
        observe(vm.saving) { [weak self] in self?.saving = $0.boolValue }
        observe(vm.pendingInstall) { [weak self] in self?.pendingInstall = $0 }
        observe(vm.busy) { [weak self] in self?.busy = $0 }
        observe(vm.wizard) { [weak self] in self?.wizard = $0 }
        observe(vm.cloudForm) { [weak self] in self?.cloudForm = $0 }
        observe(vm.cloudBusy) { [weak self] in self?.cloudBusy = $0.boolValue }
    }
}
