package io.kodeline.infrastructure.kodeline

import io.ktor.client.HttpClient

// The client the app talks to the Kodeline server with, per platform: on the JVM, CIO with a trust
// manager that accepts only kodeline.io certificates; on macOS, the system's URLSession (Darwin),
// whose own validation checks the chain and that the certificate names the host, which every call
// first checks is a Kodeline server (KodelineServer).
internal expect fun kodelineHttpClient(): HttpClient

// SHA-256 fed in chunks, so an installer of hundreds of MB is never held in memory.
internal interface Sha256 {
    fun update(bytes: ByteArray, count: Int)

    // Lowercase hex; ends the hash.
    fun hex(): String
}

internal expect fun sha256(): Sha256

// Whether `signature` (base64 of the 64-byte Ed25519 signature) is the release key's signature over
// the ASCII of `sha256`. The JVM checks it with java.security (Ed25519ReleaseSignatures); the macOS
// app with CryptoKit, in Swift, which Kotlin/Native cannot call.
fun interface ReleaseSignatures {
    fun verify(sha256: String, signature: String): Boolean
}
