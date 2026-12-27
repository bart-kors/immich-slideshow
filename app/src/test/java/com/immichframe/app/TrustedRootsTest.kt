package com.immichframe.app

import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import okhttp3.tls.decodeCertificatePem
import okio.ByteString.Companion.toByteString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import javax.net.ssl.SSLHandshakeException

// Build.VERSION.SDK_INT is 0 in unit tests, so these take the old Android path.
class TrustedRootsTest {

    private val client = OkHttpClient.Builder().trustLetsEncrypt().build()

    @Test
    fun `the bundled root is the real ISRG Root X1`() {
        val root = ISRG_ROOT_X1.decodeCertificatePem()
        assertEquals(
            "96bcec06264976f37460779acf28c5a7cfe8a3c0aae11a8ffcee05c0bddf08c6",
            root.encoded.toByteString().sha256().hex(),
        )
        root.verify(root.publicKey)
    }

    @Test
    fun `the roots of the device stay trusted`() {
        val device = HandshakeCertificates.Builder().addPlatformTrustedCertificates().build()
            .trustManager.acceptedIssuers.toSet()
        val ours = client.x509TrustManager!!.acceptedIssuers.toSet()
        assertTrue(device.isNotEmpty())
        assertEquals(device + ISRG_ROOT_X1.decodeCertificatePem(), ours)
    }

    @Test
    fun `an unknown certificate is still refused`() {
        val unknown = HeldCertificate.Builder().addSubjectAlternativeName("127.0.0.1").build()
        MockWebServer().use { server ->
            server.useHttps(HandshakeCertificates.Builder().heldCertificate(unknown).build().sslSocketFactory())
            server.enqueue(MockResponse(body = "ok"))
            server.start(InetAddress.getByName("127.0.0.1"), 0)
            val url = server.url("/").newBuilder().host("127.0.0.1").build()
            assertThrows(SSLHandshakeException::class.java) {
                client.newCall(Request.Builder().url(url).build()).execute().close()
            }
        }
    }
}
