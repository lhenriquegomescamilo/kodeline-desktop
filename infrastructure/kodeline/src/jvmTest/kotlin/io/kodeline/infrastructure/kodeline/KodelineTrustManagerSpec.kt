package io.kodeline.infrastructure.kodeline

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.BehaviorSpec
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.X509TrustManager

// Self-signed fixtures (resources/certs): one for api.kodeline.io, one for example.com.
class KodelineTrustManagerSpec : BehaviorSpec({
    fun certificate(name: String): Array<X509Certificate> = arrayOf(
        CertificateFactory.getInstance("X.509")
            .generateCertificate(checkNotNull(KodelineTrustManagerSpec::class.java.getResourceAsStream("/certs/$name.pem"))) as X509Certificate,
    )
    // Stands in for a CA this machine trusts, so only the domain check is left to decide.
    val trustingEverything = object : X509TrustManager {
        override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) = Unit
        override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) = Unit
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    Given("a chain the machine trusts") {
        Then("a certificate for kodeline.io is accepted") {
            KodelineTrustManager(trustingEverything).checkServerTrusted(certificate("api.kodeline.io"), "RSA")
        }
        Then("a certificate for any other domain is refused") {
            shouldThrow<CertificateException> { KodelineTrustManager(trustingEverything).checkServerTrusted(certificate("example.com"), "RSA") }
        }
    }

    Given("a chain the machine does not trust") {
        Then("it is refused even when it names kodeline.io") {
            shouldThrow<CertificateException> { KodelineTrustManager().checkServerTrusted(certificate("api.kodeline.io"), "RSA") }
        }
    }
})
