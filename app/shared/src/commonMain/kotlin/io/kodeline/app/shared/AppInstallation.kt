package io.kodeline.app.shared

import arrow.core.getOrElse
import io.kodeline.domain.model.AppVersion
import io.kodeline.domain.model.DesktopPlatform
import io.kodeline.infrastructure.system.OperatingSystem

// This copy of the app as the auto-update sees it: its version, the platform it was built for, the
// installed executable (null when run from the sources or a development build, which never update
// themselves), where installers are downloaded and where the installer's helper writes what it did.
data class AppInstallation(
    val version: AppVersion,
    val platform: DesktopPlatform?,
    val executable: String?,
    val downloads: String,
    val log: String,
) {
    companion object {
        // The public half of the key that signs releases (`make release:keygen` in kodeline-api), as
        // base64 of its X.509 SubjectPublicKeyInfo. The apps out there only install releases signed
        // with the key they carry: a new key reaches them through a release signed with the old one.
        const val RELEASE_PUBLIC_KEY = "MCowBQYDK2VwAyEA34DOKP0YBer+5YUAxfdfRfZEfwTBpAPrdzKjzqQKCHI="

        fun of(version: String, executable: String?, dataDirectory: String, os: OperatingSystem = OperatingSystem.current()): AppInstallation = AppInstallation(
            version = AppVersion.of(version).getOrElse { error("the app's version is not X.Y.Z: $version") },
            platform = when (os) {
                OperatingSystem.MacOs -> DesktopPlatform.MacOs
                OperatingSystem.Windows -> DesktopPlatform.Windows
                OperatingSystem.Linux -> DesktopPlatform.Linux
                OperatingSystem.Other -> null
            },
            executable = executable,
            downloads = "$dataDirectory/updates",
            log = "$dataDirectory/update.log",
        )
    }
}
