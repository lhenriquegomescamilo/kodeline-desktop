package io.kodeline.infrastructure.system

import arrow.core.Either
import arrow.core.left
import arrow.core.raise.either
import arrow.core.raise.ensure
import io.kodeline.core.process.CommandRunner
import io.kodeline.domain.error.UpdateError
import io.kodeline.domain.port.DesktopNotifierPort
import java.awt.Color
import java.awt.Desktop
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.image.BufferedImage
import java.net.URI
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

// A notification from the operating system, for the update agent, which runs with the app closed.
//   macOS: osascript's `display notification` (no click action: the text says what to do);
//   Linux: notify-send;
//   Windows: a tray icon's balloon that opens `link` on click; the icon stays for a minute.
class NativeDesktopNotifier(private val runner: CommandRunner, private val os: OperatingSystem = OperatingSystem.current()) : DesktopNotifierPort {
    override suspend fun notify(title: String, text: String, link: String?): Either<UpdateError, Unit> = when (os) {
        OperatingSystem.MacOs -> exec(listOf("osascript", "-e", "display notification ${appleScript(text)} with title ${appleScript(title)}"))
        OperatingSystem.Linux -> exec(listOf("notify-send", "--app-name=Kodeline", title, text))
        OperatingSystem.Windows -> tray(title, text, link)
        OperatingSystem.Other -> UpdateError.NotSupported("no notifications on this system").left()
    }

    private suspend fun exec(command: List<String>): Either<UpdateError, Unit> = either {
        val result = runner.run(command).mapLeft { UpdateError.Io("${it.command}: $it") }.bind()
        ensure(result.succeeded) { UpdateError.Io("${command.first()} exited with ${result.exitCode}: ${result.stderr.trim()}") }
    }

    private suspend fun tray(title: String, text: String, link: String?): Either<UpdateError, Unit> = either {
        ensure(SystemTray.isSupported()) { UpdateError.NotSupported("no system tray") }
        val tray = SystemTray.getSystemTray()
        val image = BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB).apply {
            createGraphics().run { color = Color(0x0F766E); fillOval(0, 0, 16, 16); dispose() }
        }
        val icon = TrayIcon(image, "Kodeline").apply {
            isImageAutoSize = true
            link?.let { url -> addActionListener { Desktop.getDesktop().browse(URI(url)) } }
        }
        Either.catch { tray.add(icon); icon.displayMessage(title, text, TrayIcon.MessageType.INFO) }
            .mapLeft { UpdateError.Io(it.message ?: "cannot show the notification") }.bind()
        delay(60.seconds)
        tray.remove(icon)
    }

    companion object {
        fun appleScript(text: String): String = "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
    }
}
