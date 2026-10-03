package io.kodeline.infrastructure.kodeline

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.raise.either
import arrow.core.raise.ensure
import io.kodeline.core.logging.kodelineLogger
import io.kodeline.domain.error.CloudError
import io.kodeline.domain.error.UpdateError
import io.kodeline.domain.model.AppVersion
import io.kodeline.domain.model.AvailableUpdate
import io.kodeline.domain.model.DesktopPlatform
import io.kodeline.domain.model.KodelineServer
import io.kodeline.domain.port.ReleasePort
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.utils.io.readAvailable
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.HexFormat
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.outputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

// The desktop's releases on the Kodeline server: which is the newest for a platform (anonymous
// GraphQL) and its installer (GET <server>/downloads/...). A downloaded installer is kept only when
// its SHA-256 is the one published and the signature over that SHA-256 checks out with
// `publicKey` (Ed25519, base64 of the X.509 SubjectPublicKeyInfo), the half of the key pair that
// signs releases and never leaves the operator's machine: the server alone cannot get anything
// installed. Downloads come only from a Kodeline server, through the same client as every call.
class KodelineReleases(
    private val cloud: KodelineGraphQlCloud,
    client: HttpClient,
    private val apiUrl: suspend () -> String,
    private val publicKey: String,
) : ReleasePort {
    private val log = kodelineLogger("io.kodeline.infrastructure.kodeline.KodelineReleases")

    // No limit on the whole call (an installer is ~100 MB), only on silence.
    private val http = client.config {
        followRedirects = false
        install(HttpTimeout) {
            connectTimeoutMillis = 5_000
            socketTimeoutMillis = 30_000
        }
    }

    override suspend fun latest(platform: DesktopPlatform): Either<UpdateError, AvailableUpdate?> = either {
        val variables = buildJsonObject { put("platform", platform.toContract()) }
        val data = cloud.anonymous(LATEST, variables).mapLeft(UpdateError::Server).bind()
        val node = data["latestDesktopRelease"] as? JsonObject ?: return@either null
        fun text(name: String): String = (node[name] as? JsonPrimitive)?.contentOrNull ?: raise(malformed(name))
        val server = KodelineServer.of(apiUrl()).getOrElse { raise(UpdateError.Server(CloudError.ServerNotAllowed(apiUrl()))) }
        AvailableUpdate(
            version = AppVersion.of(text("version")).getOrElse { raise(malformed("version")) },
            downloadUrl = server.url + text("downloadPath").also { ensure(it.startsWith("/downloads/")) { malformed("downloadPath") } },
            sizeBytes = (node["sizeBytes"] as? JsonPrimitive)?.longOrNull ?: raise(malformed("sizeBytes")),
            sha256 = text("sha256").lowercase(),
            signature = text("signature"),
        )
    }

    override suspend fun download(update: AvailableUpdate, directory: String): Either<UpdateError, String> = either {
        ensure(onKodelineServer(update.downloadUrl)) { UpdateError.Server(CloudError.ServerNotAllowed(update.downloadUrl)) }
        val target = Path(directory).resolve(update.fileName)
        val part = target.resolveSibling(update.fileName + ".part")
        val version = update.version.value
        either {
            val sha256 = withContext(Dispatchers.IO) { fetch(update, part) }.bind()
            ensure(sha256 == update.sha256) { UpdateError.IntegrityFailed(version, "SHA-256 $sha256 is not the published ${update.sha256}") }
            ensure(signedByKodeline(update.sha256, update.signature)) { UpdateError.IntegrityFailed(version, "the signature does not match the Kodeline release key") }
        }.onLeft { part.deleteIfExists() }.bind()
        Either.catch { Files.move(part, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE) }
            .mapLeft { UpdateError.Io(it.message ?: "cannot move the installer into place") }.bind()
        log.debug { what = "installer downloaded and verified"; where = target.toString(); metadata("version" to version) }
        target.toString()
    }

    // Streams the installer into `part` and returns its SHA-256; stops past the published size, so a
    // wrong answer cannot fill the disk.
    private suspend fun fetch(update: AvailableUpdate, part: Path): Either<UpdateError, String> = either {
        Either.catch { part.parent.createDirectories() }.mapLeft { UpdateError.Io(it.message ?: "cannot create ${part.parent}") }.bind()
        val outcome = Either.catch {
            http.prepareGet(update.downloadUrl).execute { response ->
                val status = response.status.value
                if (status !in 200..299) return@execute Download.Status(status)
                val digest = MessageDigest.getInstance("SHA-256")
                val channel = response.bodyAsChannel()
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                part.outputStream().use { out ->
                    while (true) {
                        val read = channel.readAvailable(buffer, 0, buffer.size)
                        if (read == -1) break
                        total += read
                        if (total > update.sizeBytes) return@execute Download.TooLarge
                        digest.update(buffer, 0, read)
                        out.write(buffer, 0, read)
                    }
                }
                Download.Done(HexFormat.of().formatHex(digest.digest()), total)
            }
        }.mapLeft { UpdateError.Server(CloudError.Offline(it.message ?: it::class.simpleName.orEmpty())) }.bind()
        val version = update.version.value
        when (outcome) {
            is Download.Status -> raise(
                UpdateError.Server(
                    if (outcome.code >= 500) CloudError.Retryable("HTTP_${outcome.code}", "the Kodeline server answered HTTP ${outcome.code}")
                    else CloudError.Rejected("HTTP_${outcome.code}", "the installer of $version is not on the server"),
                ),
            )
            Download.TooLarge -> raise(UpdateError.IntegrityFailed(version, "larger than the published ${update.sizeBytes} bytes"))
            is Download.Done -> {
                ensure(outcome.size == update.sizeBytes) { UpdateError.IntegrityFailed(version, "${outcome.size} bytes instead of ${update.sizeBytes}") }
                outcome.sha256
            }
        }
    }

    private fun signedByKodeline(sha256: String, signature: String): Boolean = Either.catch {
        val decoder = Base64.getDecoder()
        val key = KeyFactory.getInstance("Ed25519").generatePublic(X509EncodedKeySpec(decoder.decode(publicKey)))
        Signature.getInstance("Ed25519").run {
            initVerify(key)
            update(sha256.toByteArray(Charsets.US_ASCII))
            verify(decoder.decode(signature))
        }
    }.getOrElse { false }

    private sealed interface Download {
        data class Status(val code: Int) : Download
        data object TooLarge : Download
        data class Done(val sha256: String, val size: Long) : Download
    }

    companion object {
        private const val LATEST =
            "query LatestRelease(\$platform: DesktopPlatform!) { latestDesktopRelease(platform: \$platform) { version downloadPath sizeBytes sha256 signature } }"

        private val ORIGIN = Regex("^(https://[^/?#]+)/")

        private fun onKodelineServer(url: String): Boolean =
            ORIGIN.find(url)?.groupValues?.get(1)?.let { KodelineServer.of(it).isRight() } ?: false

        private fun malformed(what: String) = UpdateError.Server(CloudError.Retryable("MALFORMED_ANSWER", "the answer has no valid $what"))

        private fun DesktopPlatform.toContract(): String = when (this) {
            DesktopPlatform.MacOs -> "MACOS"
            DesktopPlatform.Windows -> "WINDOWS"
            DesktopPlatform.Linux -> "LINUX"
        }
    }
}
