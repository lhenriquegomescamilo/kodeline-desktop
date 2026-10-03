package io.kodeline.infrastructure.system

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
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

// Windows: a tray icon's balloon that opens `link` on click; the icon stays for a minute.
class AwtTrayNotifier : DesktopNotifierPort {
    override suspend fun notify(title: String, text: String, link: String?): Either<UpdateError, Unit> = either {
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
}
