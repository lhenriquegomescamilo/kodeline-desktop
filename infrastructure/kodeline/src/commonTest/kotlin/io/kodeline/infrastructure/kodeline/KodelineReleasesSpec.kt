package io.kodeline.infrastructure.kodeline

import io.kodeline.domain.dsl.appVersion
import io.kodeline.domain.dsl.availableUpdate
import io.kodeline.domain.dsl.downloadLink
import io.kodeline.domain.error.CloudError
import io.kodeline.domain.error.UpdateError
import io.kodeline.domain.model.AvailableUpdate
import io.kodeline.domain.model.DesktopPlatform
import io.kodeline.domain.port.ReleasePort
import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpStatusCode
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.readByteArray
import kotlin.random.Random

// The adapter on both platforms, with stand-in signatures: the real Ed25519 check is the platform's
// (Ed25519ReleaseSignaturesSpec on the JVM; CryptoKit in the macOS app).
class KodelineReleasesSpec : BehaviorSpec({
    val installer = "the 1.1.0 installer".encodeToByteArray()
    val sha256 = "1ef565dd8f73cdcef58a01d64c7ba173f95dbaa52b2784a41719958ce270f2ee"
    fun sign(key: String, text: String): String = "$key:$text"
    val releaseKey = "release-key"
    val otherKey = "other-key"

    // URL, body and Authorization of every request.
    val requests = mutableListOf<Triple<String, String, String>>()
    fun releases(graphql: String = "", status: HttpStatusCode = HttpStatusCode.OK, file: ByteArray = installer): KodelineReleases {
        val client = HttpClient(
            MockEngine { request ->
                requests += Triple(request.url.toString(), request.body.toByteArray().decodeToString(), request.headers["Authorization"].orEmpty())
                if (request.url.encodedPath == "/graphql") respond(graphql) else respond(file, status)
            },
        )
        val signatures = ReleaseSignatures { sha, signature -> signature == sign(releaseKey, sha) }
        return KodelineReleases(KodelineGraphQlCloud(client, { "https://api-stg.kodeline.io" }, SELECTIONS), client, { "https://api-stg.kodeline.io" }, signatures)
    }

    fun published(signature: String = sign(releaseKey, sha256), size: Long = installer.size.toLong()): AvailableUpdate =
        availableUpdate { version = "1.1.0"; sizeBytes = size; this.sha256 = sha256; this.signature = signature }
    fun linkTo(update: AvailableUpdate, server: String = "https://api-stg.kodeline.io") = downloadLink(update, server)

    Given("the newest release on the server") {
        Then("it asks anonymously for this platform and points at the landing page of the same environment") {
            requests.clear()
            val answer = """{"data":{"latestDesktopRelease":{"version":"1.1.0","fileName":"Kodeline-1.1.0.msi","sizeBytes":120000000,"sha256":"ABCD","signature":"c2ln"}}}"""
            val update = releases(graphql = answer).latest(DesktopPlatform.Windows).shouldBeRight()!!
            update.version shouldBe appVersion("1.1.0")
            update.fileName shouldBe "Kodeline-1.1.0.msi"
            update.site shouldBe "https://stg.kodeline.io"
            update.sizeBytes shouldBe 120_000_000
            update.sha256 shouldBe "abcd"
            requests.single().second shouldContain "\"platform\":\"WINDOWS\""
            requests.single().third shouldBe ""
        }
        Then("nothing published for the platform is no update") {
            releases(graphql = """{"data":{"latestDesktopRelease":null}}""").latest(DesktopPlatform.Linux).shouldBeRight() shouldBe null
        }
    }

    Given("a signed link for the session's account") {
        Then("it is asked for with the access token and made absolute on the same server") {
            requests.clear()
            val answer = """{"data":{"accountDesktopDownload":{"url":"/downloads/1.1.0/Kodeline-1.1.0.dmg?expires=1759500000&signature=abc","expiresAt":"2026-10-03T14:20:00Z","version":"1.1.0","fileName":"Kodeline-1.1.0.dmg","sizeBytes":3,"sha256":"ABCD"}}}"""
            val link = releases(graphql = answer).link(DesktopPlatform.MacOs, "a1").shouldBeRight()!!
            link.url shouldBe "https://api-stg.kodeline.io/downloads/1.1.0/Kodeline-1.1.0.dmg?expires=1759500000&signature=abc"
            link.version shouldBe appVersion("1.1.0")
            link.sha256 shouldBe "abcd"
            requests.single().third shouldBe "Bearer a1"
        }
        Then("an account without an approved beta request is refused with the server's code") {
            val answer = """{"data":{"accountDesktopDownload":null},"errors":[{"message":"not allowed","extensions":{"code":"DOWNLOAD_NOT_ALLOWED","retryable":false}}]}"""
            releases(graphql = answer).link(DesktopPlatform.MacOs, "a1").shouldBeLeft()
                .shouldBeInstanceOf<CloudError.Rejected>().code shouldBe ReleasePort.NOT_ALLOWED
        }
        Then("a link outside /downloads is refused") {
            val answer = """{"data":{"accountDesktopDownload":{"url":"//evil.example/x.dmg","expiresAt":"2026-10-03T14:20:00Z","version":"1.1.0","fileName":"x.dmg","sizeBytes":1,"sha256":"a"}}}"""
            releases(graphql = answer).link(DesktopPlatform.MacOs, "a1").shouldBeLeft()
        }
    }

    Given("an installer to download") {
        val dir = Path(SystemTemporaryDirectory, "kodeline-updates-${Random.nextLong().toULong()}")
        afterSpec { deleteRecursively(dir) }

        Then("the signed installer with the published SHA-256 is kept under its own name") {
            val path = releases().download(published(), linkTo(published()), Path(dir, "ok").toString()).shouldBeRight()
            path shouldBe Path(dir, "ok", "Kodeline-1.1.0.dmg").toString()
            SystemFileSystem.source(Path(path)).buffered().use { it.readByteArray() } shouldBe installer
        }
        Then("a different file is thrown away") {
            val target = Path(dir, "tampered")
            releases(file = "something else entirely".encodeToByteArray()).download(published(size = 23), linkTo(published(size = 23)), target.toString())
                .shouldBeLeft().shouldBeInstanceOf<UpdateError.IntegrityFailed>()
            SystemFileSystem.list(target) shouldBe emptyList()
        }
        Then("a signature from any other key is refused, even with the right SHA-256") {
            val target = Path(dir, "forged")
            releases().download(published(signature = sign(otherKey, sha256)), linkTo(published()), target.toString())
                .shouldBeLeft().shouldBeInstanceOf<UpdateError.IntegrityFailed>()
            SystemFileSystem.exists(Path(target, "Kodeline-1.1.0.dmg")) shouldBe false
        }
        Then("more bytes than published stop the download") {
            releases().download(published(size = 3), linkTo(published(size = 3)), Path(dir, "large").toString())
                .shouldBeLeft().shouldBeInstanceOf<UpdateError.IntegrityFailed>().reason shouldContain "larger"
        }
        Then("an installer missing on the server is refused for good") {
            val error = releases(status = HttpStatusCode.NotFound).download(published(), linkTo(published()), Path(dir, "missing").toString()).shouldBeLeft()
            error.shouldBeInstanceOf<UpdateError.Server>().error.shouldBeInstanceOf<CloudError.Rejected>()
        }
        Then("an expired or refused link is worth another try, with a new link") {
            val error = releases(status = HttpStatusCode.Forbidden).download(published(), linkTo(published()), Path(dir, "expired").toString()).shouldBeLeft()
            error.shouldBeInstanceOf<UpdateError.Server>().error.shouldBeInstanceOf<CloudError.Retryable>()
        }
        Then("nothing is downloaded from outside kodeline.io") {
            requests.clear()
            releases().download(published(), linkTo(published(), server = "https://evil.example"), Path(dir, "evil").toString())
                .shouldBeLeft().shouldBeInstanceOf<UpdateError.Server>().error.shouldBeInstanceOf<CloudError.ServerNotAllowed>()
            requests shouldBe emptyList()
        }
    }
})

private fun deleteRecursively(path: Path) {
    if (SystemFileSystem.metadataOrNull(path)?.isDirectory == true) SystemFileSystem.list(path).forEach(::deleteRecursively)
    SystemFileSystem.delete(path, mustExist = false)
}
