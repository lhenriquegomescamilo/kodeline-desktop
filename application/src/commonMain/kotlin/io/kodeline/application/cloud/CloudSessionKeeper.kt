package io.kodeline.application.cloud

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.left
import arrow.core.raise.either
import arrow.core.raise.ensureNotNull
import arrow.core.right
import io.kodeline.application.AppClock
import io.kodeline.domain.error.CloudError
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.model.CloudAccount
import io.kodeline.domain.model.CloudSession
import io.kodeline.domain.model.SecretKey
import io.kodeline.domain.port.CloudAccountPort
import io.kodeline.domain.port.CloudAccountRepository
import io.kodeline.domain.port.SecretStore
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// The one owner of the Kodeline session: the account (persisted), the refresh token (SecretStore)
// and the access token (memory only, never written anywhere). One refresh at a time: the server
// rotates the refresh token on every use, so two refreshes racing would each spend the other's.
class CloudSessionKeeper(
    private val cloud: CloudAccountPort,
    private val accounts: CloudAccountRepository,
    private val secrets: SecretStore,
    private val clock: AppClock,
) {
    private val mutex = Mutex()
    private var accessToken: String? = null
    private var accessTokenExpiresAt: Instant? = null

    suspend fun account(): Either<DomainError, CloudAccount?> = accounts.load()

    suspend fun begin(session: CloudSession): Either<DomainError, CloudAccount> = mutex.withLock {
        either {
            secrets.put(REFRESH_TOKEN, session.refreshToken).bind()
            accounts.save(session.account).bind()
            remember(session)
            session.account
        }
    }

    // An access token good for at least another minute, refreshed when it is not.
    suspend fun accessToken(): Either<DomainError, String> = mutex.withLock {
        val token = accessToken
        val expiresAt = accessTokenExpiresAt
        if (token != null && expiresAt != null && clock.now() < expiresAt - MARGIN) Either.Right(token) else refresh()
    }

    // After the server refused the access token it had: a new one, or why there is none.
    suspend fun renew(): Either<DomainError, String> = mutex.withLock { refresh() }

    // A call with the access token. A refused token gets one refresh and one more try.
    suspend fun <A> authorized(call: suspend (accessToken: String) -> Either<CloudError, A>): Either<DomainError, A> {
        val token = accessToken().getOrElse { return it.left() }
        return call(token).fold(
            { error -> if (error == CloudError.Unauthenticated) renew().fold({ it.left() }, { call(it) }) else error.left() },
            { it.right() },
        )
    }

    // Forgets everything, here and in the SecretStore. The server side is the caller's business.
    suspend fun end(): Either<DomainError, Unit> = mutex.withLock { endLocked() }

    private suspend fun refresh(): Either<DomainError, String> = either {
        val stored = ensureNotNull(secrets.get(REFRESH_TOKEN).bind()) { CloudError.NotSignedIn }
        val session = cloud.refresh(stored).onLeft { if (it is CloudError.SessionExpired) endLocked() }.bind()
        secrets.put(REFRESH_TOKEN, session.refreshToken).bind()
        remember(session)
        session.accessToken
    }

    private suspend fun endLocked(): Either<DomainError, Unit> = either {
        accessToken = null
        accessTokenExpiresAt = null
        secrets.delete(REFRESH_TOKEN).bind()
        accounts.clear().bind()
    }

    private fun remember(session: CloudSession) {
        accessToken = session.accessToken
        accessTokenExpiresAt = session.accessTokenExpiresAt
    }

    private companion object {
        val REFRESH_TOKEN = SecretKey.kodelineRefreshToken()
        val MARGIN = 1.minutes
    }
}
