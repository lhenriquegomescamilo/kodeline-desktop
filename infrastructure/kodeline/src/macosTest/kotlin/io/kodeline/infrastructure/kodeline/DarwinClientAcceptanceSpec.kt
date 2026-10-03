package io.kodeline.infrastructure.kodeline

import io.kodeline.domain.model.DesktopPlatform
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.ktor.client.engine.darwin.DarwinHttpRequestException
import io.ktor.client.request.get
import kotlinx.cinterop.toKString
import platform.Foundation.NSURLErrorCancelled
import platform.posix.getenv

// The Darwin client (URLSession, the system's TLS) against a real Kodeline server, read-only and
// anonymous. Off by default, like KodelineServerAcceptanceSpec on the JVM:
//   KODELINE_ACCEPTANCE_URL=https://api-stg.kodeline.io ./gradlew :infrastructure:kodeline:macosArm64Test
class DarwinClientAcceptanceSpec : BehaviorSpec({
    val server = getenv("KODELINE_ACCEPTANCE_URL")?.toKString()

    if (server != null) {
        Given("the Kodeline server at $server") {
            val client = KodelineGraphQlCloud.httpClient()
            afterSpec { client.close() }
            val releases = KodelineReleases(KodelineGraphQlCloud(client, { server }, SELECTIONS), client, { server }) { _, _ -> false }

            Then("the newest macOS release comes over the system's TLS, pointing at the same environment's site") {
                val update = releases.latest(DesktopPlatform.MacOs).shouldBeRight().shouldNotBeNull()
                update.fileName.endsWith(".dmg") shouldBe true
                update.sha256.length shouldBe 64
            }
            Then("another site's certificate is refused, even one the system trusts") {
                // Cancelled by the challenge handler, not a network failure.
                shouldThrow<DarwinHttpRequestException> { client.get("https://example.com") }.origin.code shouldBe NSURLErrorCancelled
            }
        }
    }
})
