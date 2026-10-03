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
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.util.Base64
import java.util.HexFormat
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.readBytes

class KodelineReleasesSpec : BehaviorSpec({
    val releaseKey = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
    val otherKey = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
    val publicKey = Base64.getEncoder().encodeToString(releaseKey.public.encoded)
    val installer = "the 1.1.0 installer".toByteArray()
    val sha256 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(installer))
    fun sign(key: java.security.PrivateKey, text: String): String =
        Base64.getEncoder().encodeToString(Signature.getInstance("Ed25519").run { initSign(key); update(text.toByteArray()); sign() })

    // URL, body and Authorization of every request.
    val requests = mutableListOf<Triple<String, String, String>>()
    fun releases(graphql: String = "", status: HttpStatusCode = HttpStatusCode.OK, file: ByteArray = installer): KodelineReleases {
        val client = HttpClient(
            MockEngine { request ->
                requests += Triple(request.url.toString(), String(request.body.toByteArray()), request.headers["Authorization"].orEmpty())
                if (request.url.encodedPath == "/graphql") respond(graphql) else respond(file, status)
            },
        )
        return KodelineReleases(KodelineGraphQlCloud(client, { "https://api-stg.kodeline.io" }, SELECTIONS), client, { "https://api-stg.kodeline.io" }, publicKey)
    }

    fun published(signature: String = sign(releaseKey.private, sha256), size: Long = installer.size.toLong()): AvailableUpdate =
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
        val dir = createTempDirectory("kodeline-updates")
        afterSpec { dir.toFile().deleteRecursively() }

        Then("the signed installer with the published SHA-256 is kept under its own name") {
            val path = releases().download(published(), linkTo(published()), dir.resolve("ok").toString()).shouldBeRight()
            path shouldBe dir.resolve("ok/Kodeline-1.1.0.dmg").toString()
            kotlin.io.path.Path(path).readBytes() shouldBe installer
        }
        Then("a different file is thrown away") {
            val target = dir.resolve("tampered")
            releases(file = "something else entirely".toByteArray()).download(published(size = 23), linkTo(published(size = 23)), target.toString())
                .shouldBeLeft().shouldBeInstanceOf<UpdateError.IntegrityFailed>()
            target.listDirectoryEntries() shouldBe emptyList()
        }
        Then("a signature from any other key is refused, even with the right SHA-256") {
            val target = dir.resolve("forged")
            releases().download(published(signature = sign(otherKey.private, sha256)), linkTo(published()), target.toString())
                .shouldBeLeft().shouldBeInstanceOf<UpdateError.IntegrityFailed>()
            target.resolve("Kodeline-1.1.0.dmg").exists() shouldBe false
        }
        Then("more bytes than published stop the download") {
            releases().download(published(size = 3), linkTo(published(size = 3)), dir.resolve("large").toString())
                .shouldBeLeft().shouldBeInstanceOf<UpdateError.IntegrityFailed>().reason shouldContain "larger"
        }
        Then("an installer missing on the server is refused for good") {
            val error = releases(status = HttpStatusCode.NotFound).download(published(), linkTo(published()), dir.resolve("missing").toString()).shouldBeLeft()
            error.shouldBeInstanceOf<UpdateError.Server>().error.shouldBeInstanceOf<CloudError.Rejected>()
        }
        Then("an expired or refused link is worth another try, with a new link") {
            val error = releases(status = HttpStatusCode.Forbidden).download(published(), linkTo(published()), dir.resolve("expired").toString()).shouldBeLeft()
            error.shouldBeInstanceOf<UpdateError.Server>().error.shouldBeInstanceOf<CloudError.Retryable>()
        }
        Then("nothing is downloaded from outside kodeline.io") {
            requests.clear()
            releases().download(published(), linkTo(published(), server = "https://evil.example"), dir.resolve("evil").toString())
                .shouldBeLeft().shouldBeInstanceOf<UpdateError.Server>().error.shouldBeInstanceOf<CloudError.ServerNotAllowed>()
            requests shouldBe emptyList()
        }
    }
})
