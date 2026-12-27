package com.nuvio.tv.core.tvlink

import android.content.Context
import android.provider.Settings
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.net.Socket
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.Principal
import java.security.PrivateKey
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.Date
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSession
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509TrustManager

/** This device's own key for the phone and TV link. It never leaves the device; the other side knows it by [fingerprint]. */
internal class TvLinkIdentity(private val certificate: X509Certificate, private val key: PrivateKey) {
    val fingerprint: String = fingerprint(certificate)

    /** Encrypted both ways, each side proving it has its key. Whose keys are let in is decided after it ([TvLinkServer], [TvLinkClient]). */
    fun ssl(): SSLContext {
        val keys = object : X509ExtendedKeyManager() {
            override fun getPrivateKey(alias: String?) = key
            override fun getCertificateChain(alias: String?) = arrayOf(certificate)
            override fun getClientAliases(type: String?, issuers: Array<out Principal>?) = arrayOf(ALIAS).takeIf { type == "EC" }
            override fun getServerAliases(type: String?, issuers: Array<out Principal>?) = getClientAliases(type, issuers)
            override fun chooseClientAlias(types: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?) = ALIAS.takeIf { types?.contains("EC") == true }
            override fun chooseServerAlias(type: String?, issuers: Array<out Principal>?, socket: Socket?) = ALIAS.takeIf { type == "EC" }
        }
        val trust = object : X509TrustManager {
            override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, type: String?) = check(chain)
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, type: String?) = check(chain)
            private fun check(chain: Array<out X509Certificate>?) {
                val peer = chain?.singleOrNull() ?: throw CertificateException("One certificate expected")
                if (peer.publicKey.algorithm != "EC" || fingerprint(peer) == fingerprint) throw CertificateException("Not a device's own key")
            }
        }
        return SSLContext.getInstance("TLS").apply { init(arrayOf(keys), arrayOf(trust), null) }
    }

    companion object {
        private const val ALIAS = "nuvio_tv_link"

        fun fingerprint(certificate: X509Certificate): String = sha256(certificate.publicKey.encoded).hex()
        fun peerOf(session: SSLSession): String = fingerprint(session.peerCertificates.single() as X509Certificate)

        /** This device's key, made the first time. Null where Android can't make one. */
        @Synchronized
        fun ofThisDevice(): TvLinkIdentity? = runCatching {
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (store.getCertificate(ALIAS) == null) makeKey()
            TvLinkIdentity(store.getCertificate(ALIAS) as X509Certificate, store.getKey(ALIAS, null) as PrivateKey)
        }.getOrNull()

        private fun makeKey() {
            val now = System.currentTimeMillis()
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").apply {
                initialize(
                    KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                        .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                        // Some 32-bit TVs read the usual end date (2048) as 1911.
                        .setCertificateNotBefore(Date(now - DAY_MS))
                        .setCertificateNotAfter(Date(now + 5L * 365 * DAY_MS))
                        // Android's TLS hands the key a hash it already made, so NONE is needed too.
                        .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_NONE)
                        .build()
                )
                generateKeyPair()
            }
        }
    }
}

/** The name people gave this device. */
internal fun deviceName(context: Context): String =
    runCatching { Settings.Global.getString(context.contentResolver, "device_name") }.getOrNull()?.trim()?.take(60)?.ifEmpty { null } ?: Build.MODEL ?: "Nuvio"

internal const val DAY_MS = 86_400_000L
