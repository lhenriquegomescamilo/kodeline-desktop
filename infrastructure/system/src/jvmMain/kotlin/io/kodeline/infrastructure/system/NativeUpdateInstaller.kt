package io.kodeline.infrastructure.system

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.core.raise.ensureNotNull
import io.kodeline.domain.error.UpdateError
import io.kodeline.domain.port.UpdateInstallerPort
import java.nio.file.Path
import kotlin.io.path.createDirectories

// Replaces the installed app with a verified installer. The app cannot overwrite itself while it
// runs, so a helper outlives it: it waits for this process to end, installs, and opens the app
// again. Its output goes to `log`.
//   macOS: mounts the .dmg and copies its .app next to the installed bundle, then swaps the two
//          (the old one comes back if the swap fails).
//   Windows: msiexec /qn on the per-user .msi, so no elevation prompt.
//   Linux: pkexec dpkg -i on the .deb; the system asks for the password.
// appPath is the installed launcher (jpackage.app-path); null when run from the sources.
class NativeUpdateInstaller(
    private val appPath: String?,
    private val log: Path,
    private val os: OperatingSystem = OperatingSystem.current(),
    private val pid: Long = ProcessHandle.current().pid(),
    private val launch: (List<String>, Path) -> Unit = ::detached,
) : UpdateInstallerPort {
    override suspend fun install(installer: String): Either<UpdateError, Unit> = either {
        val app = ensureNotNull(appPath) { UpdateError.NotSupported("not an installed app: run from the sources") }
        val command = command(os, installer, app, pid).bind()
        Either.catch { launch(command, log) }.mapLeft { UpdateError.InstallFailed(it.message ?: "cannot start the installer") }.bind()
    }

    companion object {
        fun command(os: OperatingSystem, installer: String, app: String, pid: Long): Either<UpdateError, List<String>> = either {
            val extension = when (os) {
                OperatingSystem.MacOs -> ".dmg"
                OperatingSystem.Windows -> ".msi"
                OperatingSystem.Linux -> ".deb"
                OperatingSystem.Other -> raise(UpdateError.NotSupported("no installer for this system"))
            }
            ensure(installer.endsWith(extension)) { UpdateError.NotSupported("$installer is not a $extension installer") }
            when (os) {
                OperatingSystem.MacOs -> {
                    ensure(".app/" in app) { UpdateError.NotSupported("$app is not inside an .app bundle") }
                    listOf("/bin/sh", "-c", MAC_SCRIPT, "kodeline-update", pid.toString(), installer, app.substringBefore(".app/") + ".app")
                }
                OperatingSystem.Windows -> listOf("powershell.exe", "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-ExecutionPolicy", "Bypass", "-Command", windowsScript(pid, installer, app))
                OperatingSystem.Linux -> listOf("/bin/sh", "-c", LINUX_SCRIPT, "kodeline-update", pid.toString(), installer, app)
                OperatingSystem.Other -> raise(UpdateError.NotSupported("no installer for this system"))
            }
        }

        private val MAC_SCRIPT = """
            pid=${'$'}1 dmg=${'$'}2 app=${'$'}3
            while kill -0 "${'$'}pid" 2>/dev/null; do sleep 1; done
            echo "${'$'}(date) installing ${'$'}dmg over ${'$'}app"
            mnt=${'$'}(mktemp -d)
            if hdiutil attach -nobrowse -readonly -mountpoint "${'$'}mnt" "${'$'}dmg"; then
              src=${'$'}(find "${'$'}mnt" -maxdepth 1 -name '*.app' -print -quit)
              if [ -n "${'$'}src" ] && rm -rf "${'$'}app.new" && ditto "${'$'}src" "${'$'}app.new"; then
                mv "${'$'}app" "${'$'}app.old" && { mv "${'$'}app.new" "${'$'}app" || mv "${'$'}app.old" "${'$'}app"; }
              fi
              rm -rf "${'$'}app.old" "${'$'}app.new"
              hdiutil detach "${'$'}mnt" -quiet
            fi
            open "${'$'}app"
        """.trimIndent()

        private val LINUX_SCRIPT = """
            pid=${'$'}1 deb=${'$'}2 app=${'$'}3
            while kill -0 "${'$'}pid" 2>/dev/null; do sleep 1; done
            echo "${'$'}(date) installing ${'$'}deb"
            pkexec dpkg -i "${'$'}deb"
            nohup "${'$'}app" >/dev/null 2>&1 &
        """.trimIndent()

        private fun windowsScript(pid: Long, msi: String, exe: String): String =
            "Wait-Process -Id $pid -ErrorAction SilentlyContinue; " +
                "Start-Process -FilePath 'msiexec.exe' -ArgumentList ${powerShell("/i \"$msi\" /qn /norestart")} -Wait; " +
                "Start-Process -FilePath ${powerShell(exe)}"

        private fun powerShell(text: String): String = "'" + text.replace("'", "''") + "'"
    }
}

// Started, not waited for: the helper has to outlive the app.
private fun detached(command: List<String>, log: Path) {
    log.parent?.createDirectories()
    ProcessBuilder(command).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.appendTo(log.toFile())).start()
}
