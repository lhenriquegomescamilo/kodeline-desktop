package io.kodeline.testing

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import io.kodeline.domain.dsl.FixtureTime
import io.kodeline.domain.dsl.cloudAccount
import io.kodeline.domain.error.CloudError
import io.kodeline.domain.model.CloudAccount
import io.kodeline.domain.model.CloudSession
import io.kodeline.domain.model.MetricsCapture
import io.kodeline.domain.model.RemoteSnapshotId
import io.kodeline.domain.port.CloudAccountPort
import io.kodeline.domain.port.MetricsUploadPort
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

// The Kodeline server, scripted. Every call succeeds unless `offline` is set or an error is queued
// for it; sessions are numbered (access-1 / refresh-1, access-2 / refresh-2, …) in the order they
// are handed out, and every call is recorded.
class FakeCloud(var account: CloudAccount = cloudAccount(), private val now: () -> Instant = { FixtureTime.instant }) : CloudAccountPort, MetricsUploadPort {
    var offline = false
    val loginErrors = ArrayDeque<CloudError>()
    val refreshErrors = ArrayDeque<CloudError>()
    val pushErrors = ArrayDeque<CloudError>()

    val registered = mutableListOf<String>()
    val logins = mutableListOf<String>()
    val refreshes = mutableListOf<String>()
    val logouts = mutableListOf<String>()
    // Every capture received, with the access token it came with.
    val pushes = mutableListOf<Pair<MetricsCapture, String>>()
    private var sessions = 0

    override suspend fun register(email: String, displayName: String, password: String): Either<CloudError, CloudAccount> = answer {
        registered += email
        account = account.copy(email = email, displayName = displayName)
        account.right()
    }

    override suspend fun login(email: String, password: String): Either<CloudError, CloudSession> = answer {
        logins += email
        loginErrors.removeFirstOrNull()?.left() ?: session().right()
    }

    override suspend fun refresh(refreshToken: String): Either<CloudError, CloudSession> = answer {
        refreshes += refreshToken
        refreshErrors.removeFirstOrNull()?.left() ?: session().right()
    }

    override suspend fun logout(accessToken: String): Either<CloudError, Unit> = answer {
        logouts += accessToken
        Unit.right()
    }

    override suspend fun push(capture: MetricsCapture, accessToken: String): Either<CloudError, RemoteSnapshotId> = answer {
        pushErrors.removeFirstOrNull()?.left() ?: run {
            pushes += capture to accessToken
            RemoteSnapshotId("snapshot-${pushes.size}").right()
        }
    }

    private fun session(): CloudSession {
        sessions++
        return CloudSession(account, "access-$sessions", now() + 15.minutes, "refresh-$sessions", now() + 30.days)
    }

    private inline fun <A> answer(block: () -> Either<CloudError, A>): Either<CloudError, A> =
        if (offline) CloudError.Offline("connection refused").left() else block()
}
