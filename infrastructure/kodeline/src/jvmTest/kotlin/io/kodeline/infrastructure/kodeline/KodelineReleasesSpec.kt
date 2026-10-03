package io.kodeline.infrastructure.kodeline

import io.kodeline.domain.dsl.appVersion
import io.kodeline.domain.dsl.availableUpdate
import io.kodeline.domain.error.CloudError
import io.kodeline.domain.error.UpdateError
import io.kodeline.domain.model.AvailableUpdate
import io.kodeline.domain.model.DesktopPlatform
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

    val requests = mutableListOf<Pair<String, String>>()
    fun releases(graphql: String = "", status: HttpStatusCode = HttpStatusCode.OK, file: ByteArray = installer): KodelineReleases {
        val client = HttpClient(
            MockEngine { request ->
                requests += request.url.toString() to String(request.body.toByteArray())
                if (request.url.encodedPath == "/graphql") respond(graphql) else respond(file, status)
            },
        )
        return KodelineReleases(KodelineGraphQlCloud(client, { "https://api-stg.kodeline.io" }, SELECTIONS), client, { "https://api-stg.kodeline.io" }, publicKey)
    }

    fun published(signature: String = sign(releaseKey.private, sha256), size: Long = installer.size.toLong(), url: String = "https://api-stg.kodeline.io/downloads/1.1.0/Kodeline-1.1.0.dmg"): AvailableUpdate =
        availableUpdate { version = "1.1.0"; sizeBytes = size; this.sha256 = sha256; this.signature = signature }.copy(downloadUrl = url)

    Given("the newest release on the server") {
        Then("it asks anonymously for this platform and answers the download on the same server") {
            requests.clear()
            val answer = """{"data":{"latestDesktopRelease":{"version":"1.1.0","downloadPath":"/downloads/1.1.0/Kodeline-1.1.0.msi","sizeBytes":120000000,"sha256":"ABCD","signature":"c2ln"}}}"""
            val update = releases(graphql = answer).latest(DesktopPlatform.Windows).shouldBeRight()!!
            update.version shouldBe appVersion("1.1.0")
            update.downloadUrl shouldBe "https://api-stg.kodeline.io/downloads/1.1.0/Kodeline-1.1.0.msi"
            update.sizeBytes shouldBe 120_000_000
            update.sha256 shouldBe "abcd"
            requests.single().second shouldContain "\"platform\":\"WINDOWS\""
        }
        Then("nothing published for the platform is no update") {
            releases(graphql = """{"data":{"latestDesktopRelease":null}}""").latest(DesktopPlatform.Linux).shouldBeRight() shouldBe null
        }
        Then("a download path outside /downloads is refused") {
            val answer = """{"data":{"latestDesktopRelease":{"version":"1.1.0","downloadPath":"//evil.example/x.dmg","sizeBytes":1,"sha256":"a","signature":"b"}}}"""
            releases(graphql = answer).latest(DesktopPlatform.MacOs).shouldBeLeft().shouldBeInstanceOf<UpdateError.Server>()
        }
    }

    Given("an installer to download") {
        val dir = createTempDirectory("kodeline-updates")
        afterSpec { dir.toFile().deleteRecursively() }

        Then("the signed installer with the published SHA-256 is kept under its own name") {
            val path = releases().download(published(), dir.resolve("ok").toString()).shouldBeRight()
            path shouldBe dir.resolve("ok/Kodeline-1.1.0.dmg").toString()
            kotlin.io.path.Path(path).readBytes() shouldBe installer
        }
        Then("a different file is thrown away") {
            val target = dir.resolve("tampered")
            releases(file = "something else entirely".toByteArray()).download(published(size = 23), target.toString())
                .shouldBeLeft().shouldBeInstanceOf<UpdateError.IntegrityFailed>()
            target.listDirectoryEntries() shouldBe emptyList()
        }
        Then("a signature from any other key is refused, even with the right SHA-256") {
            val target = dir.resolve("forged")
            releases().download(published(signature = sign(otherKey.private, sha256)), target.toString())
                .shouldBeLeft().shouldBeInstanceOf<UpdateError.IntegrityFailed>()
            target.resolve("Kodeline-1.1.0.dmg").exists() shouldBe false
        }
        Then("more bytes than published stop the download") {
            releases().download(published(size = 3), dir.resolve("large").toString())
                .shouldBeLeft().shouldBeInstanceOf<UpdateError.IntegrityFailed>().reason shouldContain "larger"
        }
        Then("an installer missing on the server is refused for good") {
            val error = releases(status = HttpStatusCode.NotFound).download(published(), dir.resolve("missing").toString()).shouldBeLeft()
            error.shouldBeInstanceOf<UpdateError.Server>().error.shouldBeInstanceOf<CloudError.Rejected>()
        }
        Then("nothing is downloaded from outside kodeline.io") {
            requests.clear()
            releases().download(published(url = "https://evil.example/downloads/1.1.0/Kodeline-1.1.0.dmg"), dir.resolve("evil").toString())
                .shouldBeLeft().shouldBeInstanceOf<UpdateError.Server>().error.shouldBeInstanceOf<CloudError.ServerNotAllowed>()
            requests shouldBe emptyList()
        }
    }
})
