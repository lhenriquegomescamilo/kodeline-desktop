package io.kodeline.infrastructure.kodeline

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

internal actual fun kodelineHttpClient(): HttpClient = HttpClient(CIO) {
    engine { https { trustManager = KodelineTrustManager() } }
}

internal actual fun sha256(): Sha256 = object : Sha256 {
    private val digest = MessageDigest.getInstance("SHA-256")

    override fun update(bytes: ByteArray, count: Int) = digest.update(bytes, 0, count)

    override fun hex(): String = digest.digest().toHexString()
}

// The release key's public half (base64 of its X.509 SubjectPublicKeyInfo), checked with the JDK.
class Ed25519ReleaseSignatures(private val publicKey: String) : ReleaseSignatures {
    override fun verify(sha256: String, signature: String): Boolean = runCatching {
        val decoder = Base64.getDecoder()
        val key = KeyFactory.getInstance("Ed25519").generatePublic(X509EncodedKeySpec(decoder.decode(publicKey)))
        Signature.getInstance("Ed25519").run {
            initVerify(key)
            update(sha256.encodeToByteArray())
            verify(decoder.decode(signature))
        }
    }.getOrDefault(false)
}
