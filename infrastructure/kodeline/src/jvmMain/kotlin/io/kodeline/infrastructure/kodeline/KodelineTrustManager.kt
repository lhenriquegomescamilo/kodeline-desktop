package io.kodeline.infrastructure.kodeline

import io.kodeline.domain.model.KodelineServer
import java.security.KeyStore
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

// The JVM's own validation of the chain first; then the server's certificate must name kodeline.io
// (see KodelineServer.covers). A certificate for any other domain is refused even when its chain is
// one this machine trusts.
class KodelineTrustManager(private val system: X509TrustManager = systemTrustManager()) : X509TrustManager {

    override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) {
        system.checkServerTrusted(chain, authType)
        val names = dnsNames(chain.first())
        if (names.none(KodelineServer::covers)) throw CertificateException("not a ${KodelineServer.DOMAIN} certificate: $names")
    }

    override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) = system.checkClientTrusted(chain, authType)

    override fun getAcceptedIssuers(): Array<X509Certificate> = system.acceptedIssuers

    private companion object {
        const val DNS_NAME = 2

        fun dnsNames(certificate: X509Certificate): List<String> =
            certificate.subjectAlternativeNames.orEmpty().filter { it[0] == DNS_NAME }.map { it[1] as String }

        fun systemTrustManager(): X509TrustManager =
            TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
                .apply { init(null as KeyStore?) }
                .trustManagers.filterIsInstance<X509TrustManager>().single()
    }
}
