package io.kodeline.infrastructure.system

import arrow.core.Either
import arrow.core.raise.either
import io.kodeline.core.process.CommandFailure
import io.kodeline.core.process.CommandResult
import io.kodeline.core.process.CommandRunner
import io.kodeline.domain.error.SecretStoreError
import io.kodeline.domain.model.SecretKey
import io.kodeline.domain.port.SecretStore

// macOS Keychain through the `security` command: one generic password per SecretKey under a
// single service name. Exit 44 is "item not found"; a locked or interaction-less keychain is Denied.
// Items saved under the Performance Tracker service are copied to the Kodeline one on first read.
class MacOsKeychainSecretStore(
    private val runner: CommandRunner,
    private val service: String = DEFAULT_SERVICE,
    private val legacyService: String? = LEGACY_SERVICE,
    private val security: String = "security",
) : SecretStore {
    override suspend fun get(key: SecretKey): Either<SecretStoreError, String?> = either {
        find(key, service).bind() ?: legacyService?.let { legacy ->
            find(key, legacy).bind()?.also { put(key, it).bind() }
        }
    }

    private suspend fun find(key: SecretKey, service: String): Either<SecretStoreError, String?> = either {
        val result = run("find-generic-password", "-a", key.value, "-s", service, "-w").bind()
        when {
            result.succeeded -> result.stdout.trimEnd('\n', '\r')
            result.exitCode == NOT_FOUND -> null
            else -> raise(result.toError())
        }
    }

    override suspend fun put(key: SecretKey, value: String): Either<SecretStoreError, Unit> = either {
        val result = run("add-generic-password", "-a", key.value, "-s", service, "-w", value, "-U").bind()
        if (!result.succeeded) raise(result.toError())
    }

    override suspend fun delete(key: SecretKey): Either<SecretStoreError, Unit> = either {
        // The legacy copy too, or the next read would bring the secret back.
        listOfNotNull(service, legacyService).forEach { service ->
            val result = run("delete-generic-password", "-a", key.value, "-s", service).bind()
            if (!result.succeeded && result.exitCode != NOT_FOUND) raise(result.toError())
        }
    }

    private suspend fun run(vararg args: String): Either<SecretStoreError, CommandResult> =
        runner.run(listOf(security) + args).mapLeft { failure ->
            when (failure) {
                is CommandFailure.NotFound -> SecretStoreError.Unavailable("security command not found")
                is CommandFailure.TimedOut -> SecretStoreError.Unavailable("security timed out")
                is CommandFailure.Io -> SecretStoreError.Unavailable(failure.cause)
            }
        }

    private fun CommandResult.toError(): SecretStoreError =
        if (exitCode == INTERACTION_NOT_ALLOWED || stderr.contains("interaction is not allowed", ignoreCase = true)) {
            SecretStoreError.Denied
        } else {
            SecretStoreError.Unavailable(stderr.trim().ifEmpty { "security exited with $exitCode" })
        }

    companion object {
        const val DEFAULT_SERVICE = "io.kodeline"
        const val LEGACY_SERVICE = "com.perf.performance-tracker"
        private const val NOT_FOUND = 44
        private const val INTERACTION_NOT_ALLOWED = 36
    }
}
