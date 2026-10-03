package io.kodeline.infrastructure.kodeline

import io.kodeline.domain.model.KodelineServer
import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.free
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.nativeHeap
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import platform.CoreCrypto.CC_SHA256_CTX
import platform.CoreCrypto.CC_SHA256_DIGEST_LENGTH
import platform.CoreCrypto.CC_SHA256_Final
import platform.CoreCrypto.CC_SHA256_Init
import platform.CoreCrypto.CC_SHA256_Update
import platform.Foundation.NSURLAuthenticationChallenge
import platform.Foundation.NSURLAuthenticationMethodServerTrust
import platform.Foundation.NSURLCredential
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionAuthChallengeCancelAuthenticationChallenge
import platform.Foundation.NSURLSessionAuthChallengeDisposition
import platform.Foundation.NSURLSessionAuthChallengePerformDefaultHandling
import platform.Foundation.NSURLSessionAuthChallengeUseCredential
import platform.Foundation.NSURLSessionTask
import platform.Foundation.credentialForTrust
import platform.Foundation.serverTrust
import platform.Security.SecTrustEvaluateWithError

internal actual fun kodelineHttpClient(): HttpClient = HttpClient(Darwin) {
    engine { handleChallenge(::kodelineTrustOnly) }
}

// The macOS twin of KodelineTrustManager: the system checks the chain and the name for the host,
// and the host has to be kodeline.io or a subdomain, so no other certificate is ever accepted.
private fun kodelineTrustOnly(
    session: NSURLSession,
    task: NSURLSessionTask,
    challenge: NSURLAuthenticationChallenge,
    completionHandler: (NSURLSessionAuthChallengeDisposition, NSURLCredential?) -> Unit,
) {
    val space = challenge.protectionSpace
    if (space.authenticationMethod != NSURLAuthenticationMethodServerTrust) return completionHandler(NSURLSessionAuthChallengePerformDefaultHandling, null)
    val trust = space.serverTrust
    if (trust != null && KodelineServer.covers(space.host) && SecTrustEvaluateWithError(trust, null)) {
        completionHandler(NSURLSessionAuthChallengeUseCredential, NSURLCredential.credentialForTrust(trust))
    } else {
        completionHandler(NSURLSessionAuthChallengeCancelAuthenticationChallenge, null)
    }
}

internal actual fun sha256(): Sha256 = object : Sha256 {
    private val context = nativeHeap.alloc<CC_SHA256_CTX>().also { CC_SHA256_Init(it.ptr) }

    override fun update(bytes: ByteArray, count: Int) {
        if (count == 0) return
        bytes.usePinned { CC_SHA256_Update(context.ptr, it.addressOf(0), count.convert()) }
    }

    override fun hex(): String = memScoped {
        val digest = allocArray<UByteVar>(CC_SHA256_DIGEST_LENGTH)
        CC_SHA256_Final(digest, context.ptr)
        nativeHeap.free(context)
        ByteArray(CC_SHA256_DIGEST_LENGTH) { digest[it].toByte() }.toHexString()
    }
}
