package io.kodeline.infrastructure.system

import arrow.core.Either
import arrow.core.right
import io.kodeline.core.process.CommandFailure
import io.kodeline.core.process.CommandResult
import io.kodeline.domain.error.SecretStoreError
import io.kodeline.domain.model.SecretKey
import io.kodeline.domain.model.SourceSystem
import io.kodeline.testing.ScriptedCommandRunner
import io.kodeline.testing.SecretStoreContract
import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission
import kotlin.io.path.createTempDirectory
import kotlin.io.path.readText

// Simulates the macOS `security` command semantics in memory, so the contract runs without
// touching a real keychain.
class SimulatedSecurityCli : (List<String>) -> Either<CommandFailure, CommandResult> {
    val items = mutableMapOf<Pair<String, String>, String>()

    override fun invoke(command: List<String>): Either<CommandFailure, CommandResult> {
        val account = command[command.indexOf("-a") + 1]
        val service = command[command.indexOf("-s") + 1]
        return when (command[1]) {
            "find-generic-password" -> items[account to service]?.let { CommandResult(0, "$it\n", "") } ?: CommandResult(44, "", "security: SecKeychainSearchCopyNext: The specified item could not be found in the keychain.")
            "add-generic-password" -> { items[account to service] = command[command.indexOf("-w") + 1]; CommandResult(0, "", "") }
            "delete-generic-password" -> if (items.remove(account to service) != null) CommandResult(0, "password has been deleted.", "") else CommandResult(44, "", "not found")
            else -> CommandResult(1, "", "unknown")
        }.right()
    }
}

class MacOsKeychainSecretStoreSpec : SecretStoreContract({ MacOsKeychainSecretStore(ScriptedCommandRunner(SimulatedSecurityCli())) })

class EncryptedFileSecretStoreSpec : SecretStoreContract({ EncryptedFileSecretStore(createTempDirectory("kodeline-secrets")) })

class SecretStoreEdgeCasesSpec : BehaviorSpec({
    Given("an encrypted file store with a token") {
        val dir = createTempDirectory("kodeline-secrets")
        afterSpec { dir.toFile().deleteRecursively() }
        val store = EncryptedFileSecretStore(dir)
        store.put(SecretKey.token(SourceSystem.GitHub), "ghp_plain_token").shouldBeRight()

        Then("the token never appears in clear text on disk and files are owner-only") {
            dir.resolve("secrets.enc").readText() shouldNotContain "ghp_plain_token"
            if (Files.getPosixFilePermissions(dir.resolve("secrets.key")).isNotEmpty()) {
                Files.getPosixFilePermissions(dir.resolve("secrets.key")) shouldBe setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE)
            }
        }
        Then("a second instance over the same directory reads it back") {
            EncryptedFileSecretStore(dir).get(SecretKey.token(SourceSystem.GitHub)).shouldBeRight() shouldBe "ghp_plain_token"
        }
    }

    Given("a token saved under the Performance Tracker keychain service") {
        val cli = SimulatedSecurityCli()
        cli.items["jira.token" to MacOsKeychainSecretStore.LEGACY_SERVICE] = "old"
        val store = MacOsKeychainSecretStore(ScriptedCommandRunner(cli))

        Then("it is read and copied to the Kodeline service") {
            store.get(SecretKey.token(SourceSystem.Jira)).shouldBeRight() shouldBe "old"
            cli.items["jira.token" to MacOsKeychainSecretStore.DEFAULT_SERVICE] shouldBe "old"
        }
        Then("deleting it removes both copies") {
            store.delete(SecretKey.token(SourceSystem.Jira)).shouldBeRight()
            store.get(SecretKey.token(SourceSystem.Jira)).shouldBeRight() shouldBe null
        }
    }

    Given("a keychain that refuses interaction") {
        val store = MacOsKeychainSecretStore(ScriptedCommandRunner { CommandResult(36, "", "User interaction is not allowed.").right() })
        Then("the error is Denied, never an exception") {
            store.get(SecretKey.token(SourceSystem.Jira)).shouldBeLeft() shouldBe SecretStoreError.Denied
        }
    }

    Given("the OS selection") {
        Then("macOS uses the keychain and others the encrypted file") {
            val dir = createTempDirectory("kodeline-secrets")
            val runner = ScriptedCommandRunner { CommandResult(1, "", "").right() }
            (SecretStores.forCurrentOs(runner, dir, OperatingSystem.MacOs) is MacOsKeychainSecretStore) shouldBe true
            (SecretStores.forCurrentOs(runner, dir, OperatingSystem.Linux) is EncryptedFileSecretStore) shouldBe true
            (SecretStores.forCurrentOs(runner, dir, OperatingSystem.Windows) is EncryptedFileSecretStore) shouldBe true
            OperatingSystem.current("Mac OS X") shouldBe OperatingSystem.MacOs
            OperatingSystem.current("Windows 11") shouldBe OperatingSystem.Windows
            OperatingSystem.current("Linux") shouldBe OperatingSystem.Linux
        }
    }
})
