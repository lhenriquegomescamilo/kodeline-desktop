package io.kodeline.infrastructure.system

import io.kodeline.core.process.CommandRunner
import kotlin.time.Duration.Companion.seconds

// The PATH a terminal would have. A packaged app is started by the desktop with a bare PATH
// (/usr/bin:/bin:/usr/sbin:/sbin on macOS), so gh, glab and jira from Homebrew are invisible to
// it: the login shell's PATH and the usual install directories are appended once at start-up.
object ShellPath {
    private const val SEPARATOR = ":"

    // Current entries first, then the login shell's, then the well-known directories; no duplicates.
    fun merge(current: String?, loginShell: String?, home: String, os: OperatingSystem): String {
        if (os == OperatingSystem.Windows) return current.orEmpty()
        val entries = current.orEmpty().split(SEPARATOR) + loginShell.orEmpty().split(SEPARATOR) + wellKnown(home)
        return entries.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(SEPARATOR)
    }

    suspend fun resolve(
        runner: CommandRunner,
        environment: Map<String, String> = System.getenv(),
        home: String = System.getProperty("user.home").orEmpty(),
        os: OperatingSystem = OperatingSystem.current(),
    ): String {
        val current = environment["PATH"]
        if (os == OperatingSystem.Windows) return current.orEmpty()
        val shell = environment["SHELL"]?.takeIf { it.isNotBlank() } ?: "/bin/sh"
        // Profiles may print before the PATH; the PATH is the last line with a slash in it.
        val fromShell = runner.run(listOf(shell, "-l", "-c", "printf %s \"\$PATH\""), timeout = 5.seconds)
            .fold({ null }, { result -> if (result.succeeded) result.stdout.lines().lastOrNull { '/' in it } else null })
        return merge(current, fromShell, home, os)
    }

    private fun wellKnown(home: String) = listOf(
        "/opt/homebrew/bin", "/opt/homebrew/sbin", "/usr/local/bin", "/usr/local/sbin",
        "/home/linuxbrew/.linuxbrew/bin", "$home/.local/bin", "$home/bin", "$home/go/bin",
    )
}
