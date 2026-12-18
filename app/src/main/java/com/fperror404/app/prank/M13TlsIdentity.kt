package com.fperror404.app.prank

import org.bouncycastle.asn1.x509.Extension
import org.bouncycastle.asn1.x509.GeneralName
import org.bouncycastle.asn1.x509.GeneralNames
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.math.BigInteger
import java.net.Inet4Address
import java.net.InetAddress
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.util.Date
import java.util.UUID
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext

/**
 * Throw-away TLS identity for one M13 server run. The certificate carries an IP-address SAN for
 * the exact IPv4 interface the server binds to. The client uses normal hostname verification
 * plus the out-of-band SHA-256 certificate pin from the pairing code.
 */
internal class M13TlsIdentity private constructor(
    val sslContext: SSLContext,
    val certificateDer: ByteArray,
) {
    companion object {
        private const val VALIDITY_MILLIS = 24L * 60L * 60L * 1000L
        private const val BACKDATE_MILLIS = 60L * 60L * 1000L
        private val IPV4_PATTERN = Regex("^(?:[0-9]{1,3}\\.){3}[0-9]{1,3}$")

        fun generate(serverIpv4Address: String): M13TlsIdentity {
            require(IPV4_PATTERN.matches(serverIpv4Address)) {
                "M13 TLS identity requires a numeric IPv4 address."
            }
            val serverAddress = InetAddress.getByName(serverIpv4Address) as? Inet4Address
                ?: throw IllegalArgumentException("M13 TLS identity requires an IPv4 address.")
            require(serverAddress.hostAddress == serverIpv4Address) {
                "M13 TLS identity requires a canonical IPv4 address."
            }

            val random = SecureRandom()
            val keyPair = KeyPairGenerator.getInstance("EC").apply {
                initialize(ECGenParameterSpec("secp256r1"), random)
            }.generateKeyPair()

            val now = System.currentTimeMillis()
            val subject = X500Name("CN=FP-ERROR404 M13 local session")
            val certificateBuilder = JcaX509v3CertificateBuilder(
                subject,
                BigInteger(63, random).add(BigInteger.ONE),
                Date(now - BACKDATE_MILLIS),
                Date(now + VALIDITY_MILLIS),
                subject,
                keyPair.public,
            ).addExtension(
                Extension.subjectAlternativeName,
                false,
                GeneralNames(GeneralName(GeneralName.iPAddress, serverIpv4Address)),
            )
            val signer = JcaContentSignerBuilder("SHA256withECDSA").build(keyPair.private)
            val certificate = JcaX509CertificateConverter().getCertificate(certificateBuilder.build(signer))

            val password = UUID.randomUUID().toString().toCharArray()
            val keyStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
                load(null, null)
                setKeyEntry("m13", keyPair.private, password, arrayOf(certificate))
            }
            val keyManagers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
                .apply { init(keyStore, password) }
                .keyManagers
            val sslContext = SSLContext.getInstance("TLS").apply { init(keyManagers, null, random) }
            return M13TlsIdentity(sslContext, certificate.encoded)
        }
    }
}
