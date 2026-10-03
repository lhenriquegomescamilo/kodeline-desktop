import KodelineKit
import SwiftUI

// "Conta Kodeline": signed in, who and what is queued; signed out, the sign-in or create-account
// form (the password lives only there until it is sent). Below, the sending switch.
struct CloudCard: View {
    let store: SettingsStore
    let shell: ShellStore

    var body: some View {
        let status = shell.cloud
        let form = store.cloudForm
        let busy = store.cloudBusy
        let sharing = sharingSwitch(status: status)
        Card(T.cloudSection, help: T.helpCloudCard) {
            if status?.signedIn == true {
                StatusChip(text: T.connected, tone: .success, symbol: "checkmark.circle")
            } else {
                StatusChip(text: T.notConfigured, tone: .neutral)
            }
        } content: {
            if let status, let account = status.account {
                Text(T.cloudSignedInAs.fill(account.displayName, account.email, status.serverUrl))
                Text(T.cloudQueue.fill(F.int(value: status.pending), status.lastPushedAt.map { F.dateTime(instant: $0, zone: systemZone) } ?? T.never))
                    .font(.caption).foregroundStyle(.secondary)
                Button { store.vm.signOutOfCloud() } label: { BusyLabel(busy) { Text(T.cloudSignOut) } }
                    .disabled(busy)
            } else {
                VStack(alignment: .leading, spacing: 8) {
                    // Only in a build that is not a production one; masked like a password.
                    if status?.serverEditable == true {
                        SecureField(T.cloudServer, text: Binding(get: { form.apiUrl }, set: { store.vm.cloudApiUrl(value: $0) }))
                        Text(T.cloudServerHint).font(.caption).foregroundStyle(.secondary)
                    }
                    TextField(T.cloudEmail, text: Binding(get: { form.email }, set: { store.vm.cloudEmail(value: $0) }))
                    if form.creating {
                        TextField(T.cloudName, text: Binding(get: { form.displayName }, set: { store.vm.cloudDisplayName(value: $0) }))
                    }
                    SecureField(T.cloudPassword, text: Binding(get: { form.password }, set: { store.vm.cloudPassword(value: $0) }))
                        .onSubmit { store.vm.submitCloud() }
                    if let error = form.error { Text(error).font(.caption).foregroundStyle(.red) }
                    HStack(spacing: 8) {
                        Button { store.vm.submitCloud() } label: { BusyLabel(busy) { Text(form.creating ? T.cloudCreateAccount : T.cloudSignIn) } }
                            .buttonStyle(.borderedProminent)
                            .disabled(!form.canSubmit || busy)
                        Button(form.creating ? T.cloudHaveAccount : T.cloudNoAccount) { store.vm.toggleCloudCreating() }
                            .buttonStyle(.link)
                            .disabled(busy)
                    }
                }
                .textFieldStyle(.roundedBorder)
                .frame(maxWidth: 420, alignment: .leading)
            }
            Divider()
            Toggle(isOn: Binding(get: { sharing.checked }, set: { store.vm.setSharing(on: $0) })) {
                Label(T.cloudSendMetrics, systemImage: sharing.checked ? "icloud.and.arrow.up" : "icloud.slash")
            }
            .toggleStyle(TrailingSwitch())
            .disabled(!sharing.enabled)
            Text(sharing.enabled ? T.cloudSendMetricsHint.fill(status?.serverUrl ?? form.apiUrl) : T.cloudSendNeedsSession)
                .font(.caption).foregroundStyle(.secondary)
        }
    }
}

// A button's label with a spinner in front while its work runs.
struct BusyLabel<Label: View>: View {
    let busy: Bool
    @ViewBuilder let label: Label

    init(_ busy: Bool, @ViewBuilder label: () -> Label) {
        self.busy = busy
        self.label = label()
    }

    var body: some View {
        HStack(spacing: 6) {
            if busy { ProgressView().controlSize(.small) }
            label
        }
    }
}
