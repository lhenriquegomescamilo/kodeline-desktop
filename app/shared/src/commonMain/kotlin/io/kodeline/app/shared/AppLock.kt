package io.kodeline.app.shared

// The open app holds <data>/app.lock while it runs, so the update agent (another process) can
// tell whether to notify through the system or leave it to the app.
expect object AppLock {
    fun hold(dataDirectory: String)

    fun heldByTheApp(dataDirectory: String): Boolean
}
