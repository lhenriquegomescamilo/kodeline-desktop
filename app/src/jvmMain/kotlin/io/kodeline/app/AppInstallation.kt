package io.kodeline.app

import arrow.core.getOrElse
import io.kodeline.domain.model.AppVersion
import io.kodeline.domain.model.DesktopPlatform
import io.kodeline.infrastructure.system.OperatingSystem
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import kotlin.io.path.createDirectories

// This copy of the app as the auto-update sees it: its version, the platform it was built for, the
// installed launcher (jpackage.app-path; null when run from the sources, which never updates
// itself), where installers are downloaded and where the installer's helper writes what it did.
data class AppInstallation(
    val version: AppVersion,
    val platform: DesktopPlatform?,
    val executable: String?,
    val downloads: Path,
    val log: Path,
) {
    companion object {
        // The public half of the key that signs releases (`make release:keygen` in kodeline-api), as
        // base64 of its X.509 SubjectPublicKeyInfo. The apps out there only install releases signed
        // with the key they carry: a new key reaches them through a release signed with the old one.
        const val RELEASE_PUBLIC_KEY = "MCowBQYDK2VwAyEA34DOKP0YBer+5YUAxfdfRfZEfwTBpAPrdzKjzqQKCHI="

        fun current(dataDirectory: Path, os: OperatingSystem = OperatingSystem.current()): AppInstallation = AppInstallation(
            version = AppVersion.of(BuildProfile.VERSION).getOrElse { error("-Pkodeline.version is not X.Y.Z: ${BuildProfile.VERSION}") },
            platform = when (os) {
                OperatingSystem.MacOs -> DesktopPlatform.MacOs
                OperatingSystem.Windows -> DesktopPlatform.Windows
                OperatingSystem.Linux -> DesktopPlatform.Linux
                OperatingSystem.Other -> null
            },
            executable = System.getProperty("jpackage.app-path"),
            downloads = dataDirectory.resolve("updates"),
            log = dataDirectory.resolve("update.log"),
        )
    }
}

// The open app holds ~/.kodeline/app.lock while it runs, so the update agent (another process) can
// tell whether to notify through the system or leave it to the app.
object AppLock {
    private var held: FileLock? = null

    fun hold(dataDirectory: Path) {
        held = channel(dataDirectory).tryLock()
    }

    fun heldByTheApp(dataDirectory: Path): Boolean = channel(dataDirectory).use { channel -> channel.tryLock()?.release() == null }

    private fun channel(dataDirectory: Path): FileChannel =
        FileChannel.open(dataDirectory.createDirectories().resolve("app.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
}
