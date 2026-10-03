package io.kodeline.infrastructure.kodeline

import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Signature
import java.util.Base64

class Ed25519ReleaseSignaturesSpec : BehaviorSpec({
    val releaseKey = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
    val otherKey = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
    val signatures = Ed25519ReleaseSignatures(Base64.getEncoder().encodeToString(releaseKey.public.encoded))
    val sha256 = "1ef565dd8f73cdcef58a01d64c7ba173f95dbaa52b2784a41719958ce270f2ee"
    fun sign(key: PrivateKey, text: String): String =
        Base64.getEncoder().encodeToString(Signature.getInstance("Ed25519").run { initSign(key); update(text.encodeToByteArray()); sign() })

    Given("the release key's public half") {
        Then("its signature over the SHA-256 checks out") { signatures.verify(sha256, sign(releaseKey.private, sha256)) shouldBe true }
        Then("another key's signature, another SHA-256 or garbage do not") {
            signatures.verify(sha256, sign(otherKey.private, sha256)) shouldBe false
            signatures.verify(sha256.reversed(), sign(releaseKey.private, sha256)) shouldBe false
            signatures.verify(sha256, "not base64 at all") shouldBe false
        }
    }
})
