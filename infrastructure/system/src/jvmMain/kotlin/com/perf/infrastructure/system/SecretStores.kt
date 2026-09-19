package com.perf.infrastructure.system

import com.perf.core.process.CommandRunner
import com.perf.domain.port.SecretStore
import java.nio.file.Path

object SecretStores {
    // Keychain on macOS; the encrypted file elsewhere until a Credential Manager / libsecret
    // adapter exists.
    fun forCurrentOs(runner: CommandRunner, dataDirectory: Path, os: OperatingSystem = OperatingSystem.current()): SecretStore = when (os) {
        OperatingSystem.MacOs -> MacOsKeychainSecretStore(runner)
        OperatingSystem.Windows, OperatingSystem.Linux, OperatingSystem.Other -> EncryptedFileSecretStore(dataDirectory)
    }
}
