package com.nuvio.app.core.vpn

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import com.nuvio.app.features.livetv.sports.OutsideVpn
import com.nuvio.vpn.android.ProviderProfiles
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URL
import java.net.URLEncoder
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.security.auth.x500.X500Principal

private const val TAG = "NuvioPia"

/**
 * Private Internet Access, signed in from inside the app: the PIA account gets a WireGuard
 * connection from PIA's own API (the method PIA documents for manual connections), saved as one of
 * the app's VPN profiles and chosen, so the existing VPN system runs it. Renewed by itself.
 *
 * The password is kept encrypted with a key in the Android Keystore and only ever sent to PIA.
 */
internal object PiaVpn {
    /** The PIA profile's fixed id among the VPN profiles. */
    const val PROFILE_ID = "50494100-0000-4000-8000-0000000000a1"
    const val AUTO = "auto"

    data class Region(
        val id: String,
        val name: String,
        val country: String,
        val wgIp: String,
        val wgCn: String,
        val metaIp: String,
        val metaCn: String = "",
        val virtual: Boolean,
        val latencyMs: Int? = null,
    ) {
        val flag: String
            get() = if (country.length == 2 && country.all { it.isLetter() }) {
                country.uppercase().map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")
            } else "🌐"
    }

    enum class Scope(val mode: String, val label: String, val blurb: String) {
        WholeApp("APP_WIDE", "Whole app", "Everything Nuvio does goes through PIA. The rest of the Thor isn't affected."),
        Streams("HTTP_HTTPS", "Streams only", "Only video and audio streams go through PIA."),
    }

    data class Ui(
        val signedIn: Boolean = false,
        val username: String = "",
        val busy: Boolean = false,
        val status: String? = null,
        val error: String? = null,
        val regions: List<Region> = emptyList(),
        val loadingRegions: Boolean = false,
        val regionId: String = AUTO,
        val scope: Scope = Scope.WholeApp,
        /** On: the PIA profile is chosen and VPN protection is on. */
        val active: Boolean = false,
        /** The region the connection was made for. */
        val connectedRegion: String? = null,
        val renewedAt: Long = 0L,
    )

    private const val PREFS = "nuvio_pia"
    private const val KEY_ALIAS = "nuvio.pia.v1"
    private const val RENEW_AFTER_MS = 12L * 60 * 60 * 1000

    private val worker = Executors.newSingleThreadExecutor { Thread(it, "NuvioPia").apply { isDaemon = true } }
    private lateinit var appContext: Context
    private lateinit var prefs: SharedPreferences
    private val mutableUi = MutableStateFlow(Ui())
    val ui: StateFlow<Ui> = mutableUi.asStateFlow()

    /** The PIA screen, over whatever is on the main screen (opened from Settings or the Thor dashboard). */
    private val mutableOpen = MutableStateFlow(false)
    val open: StateFlow<Boolean> = mutableOpen.asStateFlow()
    fun openScreen() { mutableOpen.value = true }
    fun closeScreen() { mutableOpen.value = false }

    fun initialize(context: Context) {
        if (::appContext.isInitialized) return
        appContext = context.applicationContext
        prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        mutableUi.value = Ui(
            signedIn = prefs.contains("secret"),
            username = prefs.getString("username", "").orEmpty(),
            regionId = prefs.getString("region", AUTO) ?: AUTO,
            scope = Scope.entries.firstOrNull { it.name == prefs.getString("scope", null) } ?: Scope.WholeApp,
            connectedRegion = prefs.getString("connected_region", null),
            renewedAt = prefs.getLong("renewed_at", 0L),
            active = runCatching { ProviderProfiles.isActive(appContext, PROFILE_ID) }.getOrDefault(false),
        )
        PiaAutoConnect.initialize(appContext)
        // Renew the connection once the app has settled, when it's due.
        worker.execute {
            SystemClock.sleep(20_000L)
            refreshActive()
            renewIfDue()
        }
    }

    private fun update(change: (Ui) -> Ui) {
        mutableUi.value = change(mutableUi.value)
    }

    // ------------------------------------------------------------------ actions (all off the main thread)

    fun signIn(username: String, password: String) {
        val user = username.trim()
        if (user.isEmpty() || password.isEmpty()) {
            update { it.copy(error = "Enter your PIA username and password.") }
            return
        }
        update { it.copy(busy = true, error = null, status = "Signing in…") }
        worker.execute {
            try {
                token(user, password)
                saveSecret(user, password)
                update { it.copy(signedIn = true, username = user, busy = false, status = "Signed in") }
                loadRegionsNow()
            } catch (error: Throwable) {
                update { it.copy(busy = false, status = null, error = describe(error, signingIn = true)) }
            }
        }
    }

    fun signOut() {
        update { it.copy(busy = true, error = null) }
        worker.execute {
            runCatching { ProviderProfiles.remove(appContext, PROFILE_ID) }
            prefs.edit().clear().apply()
            update { Ui() }
        }
    }

    fun loadRegions() {
        if (mutableUi.value.loadingRegions) return
        worker.execute { loadRegionsNow() }
    }

    fun chooseRegion(id: String) {
        prefs.edit().putString("region", id).apply()
        update { it.copy(regionId = id) }
    }

    fun chooseScope(scope: Scope) {
        prefs.edit().putString("scope", scope.name).apply()
        update { it.copy(scope = scope) }
        // Already on: switch the mode straight away.
        if (mutableUi.value.active) worker.execute {
            runCatching { ProviderProfiles.select(appContext, PROFILE_ID, scope.mode) }
            refreshActive()
        }
    }

    /** Gets a fresh WireGuard connection for the chosen region, saves it and turns it on. */
    fun connect() {
        update { it.copy(busy = true, error = null, status = "Connecting to PIA…") }
        worker.execute {
            try {
                val region = makeProfile(mutableUi.value.regionId)
                ProviderProfiles.select(appContext, PROFILE_ID, mutableUi.value.scope.mode)
                update { it.copy(busy = false, status = "Connected to ${region.name}", connectedRegion = region.name) }
            } catch (error: Throwable) {
                Log.w(TAG, "Connect failed", error)
                update { it.copy(busy = false, status = null, error = describe(error, signingIn = false)) }
            }
            refreshActive()
        }
    }

    /**
     * Auto-connect: turns on the saved PIA connection straight away when it's recent (no network
     * needed, so a network that blocks PIA's website can't stop it), else makes a fresh one.
     */
    fun autoConnect() {
        val ui = mutableUi.value
        if (!ui.signedIn || ui.busy) return
        val recent = System.currentTimeMillis() - prefs.getLong("renewed_at", 0L) < 20L * 60 * 60 * 1000
        if (!recent) return connect()
        update { it.copy(busy = true, error = null, status = "Turning PIA on…") }
        worker.execute {
            try {
                ProviderProfiles.select(appContext, PROFILE_ID, mutableUi.value.scope.mode)
                update { it.copy(busy = false, status = "Connected to ${it.connectedRegion ?: "PIA"}") }
                refreshActive()
            } catch (error: Throwable) {
                Log.w(TAG, "Saved connection unusable; making a new one", error)
                update { it.copy(busy = false, status = null) }
                connect()
            }
        }
    }

    fun disconnect() {
        update { it.copy(busy = true, error = null) }
        worker.execute {
            runCatching { ProviderProfiles.turnOff(appContext) }
            update { it.copy(busy = false, status = "VPN off") }
            refreshActive()
        }
    }

    fun refresh() = worker.execute { refreshActive() }

    private fun refreshActive() {
        update { it.copy(active = ProviderProfiles.isActive(appContext, PROFILE_ID)) }
    }

    /** PIA keeps a WireGuard key only for so long: make a new one twice a day while PIA is in use. */
    private fun renewIfDue() {
        val ui = mutableUi.value
        if (!ui.signedIn || !ui.active) return
        if (System.currentTimeMillis() - prefs.getLong("renewed_at", 0L) < RENEW_AFTER_MS) return
        runCatching { makeProfile(prefs.getString("connected_region_id", ui.regionId) ?: ui.regionId) }
            .onFailure { Log.w(TAG, "Renewal failed", it) }
    }

    // ------------------------------------------------------------------ PIA's API

    private fun makeProfile(regionId: String): Region {
        val (user, password) = loadSecret() ?: throw IOException("Sign in to PIA first.")
        update { it.copy(status = "Signing in to PIA…") }
        val token = token(user, password)
        val regions = mutableUi.value.regions.ifEmpty { fetchRegions() }
        val region = if (regionId == AUTO) {
            update { it.copy(status = "Finding the fastest region…") }
            val measured = measure(regions.filterNot { it.virtual }.ifEmpty { regions })
            update { it.copy(regions = merge(regions, measured)) }
            measured.filter { it.latencyMs != null }.minByOrNull { it.latencyMs!! } ?: regions.first()
        } else {
            regions.firstOrNull { it.id == regionId } ?: throw IOException("That region isn't available right now.")
        }
        update { it.copy(status = "Setting up ${region.name}…") }
        val keys = ProviderProfiles.newKeyPair()
        val reply = addKey(region, token, keys[1])
        if (reply.optString("status") != "OK") throw IOException("PIA refused the connection (${reply.optString("status")}).")
        val peer = reply.getString("peer_ip").let { if (it.contains('/')) it else "$it/32" }
        val dns = reply.optJSONArray("dns_servers")?.optString(0)?.takeIf { it.isNotBlank() } ?: "10.0.0.243"
        val config = buildString {
            appendLine("[Interface]")
            appendLine("PrivateKey = ${keys[0]}")
            appendLine("Address = $peer")
            appendLine("DNS = $dns")
            appendLine()
            appendLine("[Peer]")
            appendLine("PublicKey = ${reply.getString("server_key")}")
            appendLine("AllowedIPs = 0.0.0.0/0")
            appendLine("Endpoint = ${reply.optString("server_ip", region.wgIp)}:${reply.getInt("server_port")}")
            appendLine("PersistentKeepalive = 25")
        }
        ProviderProfiles.saveWireGuard(appContext, PROFILE_ID, "PIA · ${region.name}", config)
        val now = System.currentTimeMillis()
        prefs.edit()
            .putLong("renewed_at", now)
            .putString("connected_region", region.name)
            .putString("connected_region_id", if (regionId == AUTO) AUTO else region.id)
            .apply()
        update { it.copy(renewedAt = now, connectedRegion = region.name) }
        return region
    }

    private fun loadRegionsNow() {
        update { it.copy(loadingRegions = true) }
        try {
            val regions = fetchRegions()
            update { it.copy(regions = regions) }
            val measured = measure(regions)
            update { it.copy(regions = merge(regions, measured).sortedWith(compareBy<Region>({ it.latencyMs ?: Int.MAX_VALUE }, { it.name }))) }
        } catch (error: Throwable) {
            update { it.copy(error = describe(error, signingIn = false)) }
        } finally {
            update { it.copy(loadingRegions = false) }
        }
    }

    private fun merge(all: List<Region>, measured: List<Region>): List<Region> {
        val byId = measured.associateBy { it.id }
        return all.map { byId[it.id] ?: it }
    }

    /**
     * A token for the account (valid a day). From PIA's website; when a network blocks that (work
     * and school networks often do), from one of PIA's own VPN servers instead, the way PIA's apps do.
     */
    private fun token(user: String, password: String): String =
        try {
            websiteToken(user, password)
        } catch (refused: SignInRefused) {
            throw refused
        } catch (blocked: IOException) {
            Log.i(TAG, "PIA's website unreachable (${blocked.javaClass.simpleName}); signing in through PIA's servers")
            serverToken(user, password, blocked)
        }

    private fun serverToken(user: String, password: String, original: IOException): String {
        val regions = runCatching { mutableUi.value.regions.ifEmpty { fetchRegions() } }.getOrNull()
            ?.filter { it.metaCn.isNotBlank() }
            ?.sortedWith(compareBy<Region>({ it.virtual }, { it.latencyMs ?: Int.MAX_VALUE }))
            ?.distinctBy { it.metaIp }
            .orEmpty()
        if (regions.isEmpty()) throw original
        val auth = "Basic " + android.util.Base64.encodeToString("$user:$password".toByteArray(), android.util.Base64.NO_WRAP)
        val factory = piaSslFactory()
        var last: Throwable = original
        for (region in regions.take(6)) {
            try {
                val (code, text) = raw(InetAddress.getByName(region.metaIp), 443, region.metaCn, "/authv3/generateToken", "GET", mapOf("Authorization" to auth), null, factory) { session ->
                    val cert = session.peerCertificates.firstOrNull() as? X509Certificate
                    commonName(cert?.subjectX500Principal) == region.metaCn
                }
                if (code == 401 || code == 403) throw SignInRefused()
                if (code !in 200..299) throw IOException("PIA sign-in failed (HTTP $code).")
                val token = JSONObject(text).optString("token")
                if (token.isNotBlank()) {
                    Log.i(TAG, "Signed in through ${region.name}")
                    return token
                }
            } catch (refused: SignInRefused) {
                throw refused
            } catch (error: Throwable) {
                Log.i(TAG, "Sign-in through ${region.name} failed (${error.javaClass.simpleName})")
                last = error
            }
        }
        throw (last as? IOException) ?: original
    }

    private fun websiteToken(user: String, password: String): String {
        val boundary = "----NuvioThor" + System.nanoTime()
        val body = buildString {
            listOf("username" to user, "password" to password).forEach { (name, value) ->
                append("--$boundary\r\n")
                append("Content-Disposition: form-data; name=\"$name\"\r\n\r\n")
                append(value).append("\r\n")
            }
            append("--$boundary--\r\n")
        }.toByteArray()
        val (code, text) = request(
            URL("https://www.privateinternetaccess.com/api/client/v2/token"),
            "POST",
            mapOf("Content-Type" to "multipart/form-data; boundary=$boundary"),
            body,
        )
        if (code == 401 || code == 403) throw SignInRefused()
        if (code !in 200..299) throw IOException("PIA sign-in failed (HTTP $code).")
        return JSONObject(text).optString("token").takeIf { it.isNotBlank() } ?: throw SignInRefused()
    }

    private fun fetchRegions(): List<Region> {
        // PIA's server list, kept from the last time it loaded so a network that blocks it doesn't
        // stop PIA from working.
        val cache = appContext.getSharedPreferences("$PREFS-cache", Context.MODE_PRIVATE)
        val line = try {
            val (code, text) = request(URL("https://serverlist.piaservers.net/vpninfo/servers/v6"), "GET", emptyMap(), null)
            if (code !in 200..299) throw IOException("Couldn't get PIA's server list (HTTP $code).")
            // The list is one line of JSON, then PIA's signature.
            text.substringBefore('\n').also { JSONObject(it); cache.edit().putString("serverlist", it).apply() }
        } catch (error: IOException) {
            cache.getString("serverlist", null)?.also { Log.i(TAG, "Using the saved server list (${error.javaClass.simpleName})") }
                ?: throw error
        }
        val json = JSONObject(line)
        val array = json.getJSONArray("regions")
        val regions = ArrayList<Region>()
        for (i in 0 until array.length()) {
            val r = array.getJSONObject(i)
            if (r.optBoolean("offline")) continue
            val servers = r.optJSONObject("servers") ?: continue
            val wg = servers.optJSONArray("wg")?.optJSONObject(0) ?: continue
            val meta = servers.optJSONArray("meta")?.optJSONObject(0)
            regions += Region(
                id = r.getString("id"),
                name = r.optString("name", r.getString("id")),
                country = r.optString("country"),
                wgIp = wg.getString("ip"),
                wgCn = wg.getString("cn"),
                metaIp = meta?.optString("ip").orEmpty().ifBlank { wg.getString("ip") },
                metaCn = meta?.optString("cn").orEmpty(),
                virtual = r.optBoolean("geo"),
            )
        }
        if (regions.isEmpty()) throw IOException("PIA's server list was empty.")
        return regions.sortedBy { it.name }
    }

    /** How quickly each region answers (a TCP connection, outside any VPN), in parallel. */
    private fun measure(regions: List<Region>): List<Region> {
        val pool = Executors.newFixedThreadPool(16)
        return try {
            val jobs = regions.map { region ->
                pool.submit(Callable {
                    val started = SystemClock.elapsedRealtime()
                    val ok = runCatching {
                        OutsideVpn.socketFactory.createSocket().use { socket ->
                            socket.connect(InetSocketAddress(InetAddress.getByName(region.metaIp), 443), 1_500)
                        }
                    }.isSuccess
                    region.copy(latencyMs = if (ok) (SystemClock.elapsedRealtime() - started).toInt() else null)
                })
            }
            jobs.map { runCatching { it.get(4, TimeUnit.SECONDS) }.getOrNull() ?: regions[jobs.indexOf(it)] }
        } finally {
            pool.shutdownNow()
        }
    }

    /**
     * Registers our WireGuard key with the region's server. Its API is reached by IP and proves
     * itself with PIA's own certificate authority, issued to the server's name.
     */
    private fun addKey(region: Region, token: String, publicKey: String): JSONObject {
        val path = "/addKey?pt=" + URLEncoder.encode(token, "UTF-8") + "&pubkey=" + URLEncoder.encode(publicKey, "UTF-8")
        val factory = piaSslFactory()
        val (code, text) = raw(InetAddress.getByName(region.wgIp), 1337, region.wgCn, path, "GET", emptyMap(), null, factory) { session ->
            val cert = session.peerCertificates.firstOrNull() as? X509Certificate
            commonName(cert?.subjectX500Principal) == region.wgCn
        }
        if (code !in 200..299) throw IOException("PIA's server didn't accept the key (HTTP $code).")
        return JSONObject(text)
    }

    private fun piaSslFactory(): SSLSocketFactory {
        val ca = appContext.assets.open("pia/ca.rsa.4096.crt").use { CertificateFactory.getInstance("X.509").generateCertificate(it) }
        val store = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, null)
            setCertificateEntry("pia", ca)
        }
        val trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(store) }
        return SSLContext.getInstance("TLS").apply { init(null, trust.trustManagers, null) }.socketFactory
    }

    private fun commonName(principal: X500Principal?): String? =
        principal?.getName(X500Principal.RFC2253)?.split(',')?.map { it.trim() }?.firstOrNull { it.startsWith("CN=") }?.substring(3)

    /**
     * An HTTPS request the normal way; if that fails (say the VPN is on but its connection is
     * stale), again outside the VPN, so the VPN can always be renewed.
     */
    private fun request(url: URL, method: String, headers: Map<String, String>, body: ByteArray?): Pair<Int, String> {
        try {
            val connection = url.openConnection() as HttpsURLConnection
            try {
                connection.requestMethod = method
                connection.connectTimeout = 10_000
                connection.readTimeout = 15_000
                connection.setRequestProperty("User-Agent", "NuvioThor/1.0")
                headers.forEach { (k, v) -> connection.setRequestProperty(k, v) }
                if (body != null) {
                    connection.doOutput = true
                    connection.outputStream.use { it.write(body) }
                }
                val code = connection.responseCode
                val stream = if (code in 200..399) connection.inputStream else connection.errorStream
                return code to (stream?.use { String(it.readBytes()) } ?: "")
            } finally {
                connection.disconnect()
            }
        } catch (direct: IOException) {
            Log.i(TAG, "Direct request failed; trying outside the VPN (${direct.javaClass.simpleName})")
            val address = resolveOutside(url.host)
            val path = url.file.ifEmpty { "/" }
            val verifier = HttpsURLConnection.getDefaultHostnameVerifier()
            return raw(address, if (url.port > 0) url.port else 443, url.host, path, method, headers, body, SSLContext.getDefault().socketFactory) { session ->
                verifier.verify(url.host, session)
            }
        }
    }

    /** Looks a name up on the real network (not the VPN's), falling back to the normal lookup. */
    private fun resolveOutside(host: String): InetAddress {
        val connectivity = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        @Suppress("DEPRECATION")
        val network = connectivity.allNetworks.firstOrNull { network ->
            val caps = connectivity.getNetworkCapabilities(network)
            caps != null && !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }
        return network?.let { runCatching { it.getAllByName(host).first() }.getOrNull() } ?: InetAddress.getByName(host)
    }

    /** A plain HTTP/1.1 exchange over TLS, on a connection marked outside the app's VPN. */
    private fun raw(
        address: InetAddress,
        port: Int,
        host: String,
        path: String,
        method: String,
        headers: Map<String, String>,
        body: ByteArray?,
        factory: SSLSocketFactory,
        verify: (javax.net.ssl.SSLSession) -> Boolean,
    ): Pair<Int, String> {
        val plain = OutsideVpn.socketFactory.createSocket()
        plain.connect(InetSocketAddress(address, port), 10_000)
        plain.soTimeout = 15_000
        (factory.createSocket(plain, host, port, true) as SSLSocket).use { ssl ->
            ssl.startHandshake()
            if (!verify(ssl.session)) throw javax.net.ssl.SSLPeerUnverifiedException("Unexpected certificate for $host")
            val head = buildString {
                append("$method $path HTTP/1.1\r\n")
                append("Host: $host\r\n")
                append("User-Agent: NuvioThor/1.0\r\n")
                append("Accept-Encoding: identity\r\n")
                append("Connection: close\r\n")
                headers.forEach { (k, v) -> append("$k: $v\r\n") }
                if (body != null) append("Content-Length: ${body.size}\r\n")
                append("\r\n")
            }
            ssl.outputStream.apply {
                write(head.toByteArray())
                if (body != null) write(body)
                flush()
            }
            val all = ByteArrayOutputStream()
            val buffer = ByteArray(16_384)
            val input = ssl.inputStream
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                all.write(buffer, 0, n)
                if (all.size() > 8_000_000) throw IOException("Response too large")
            }
            val bytes = all.toByteArray()
            val split = indexOf(bytes, "\r\n\r\n".toByteArray())
            if (split < 0) throw IOException("Bad response")
            val headerText = String(bytes, 0, split)
            val code = headerText.lineSequence().first().split(' ').getOrNull(1)?.toIntOrNull() ?: throw IOException("Bad response")
            var content = bytes.copyOfRange(split + 4, bytes.size)
            if (headerText.lines().any { it.lowercase().startsWith("transfer-encoding:") && it.lowercase().contains("chunked") }) content = dechunk(content)
            return code to String(content)
        }
    }

    private fun indexOf(data: ByteArray, pattern: ByteArray): Int {
        outer@ for (i in 0..data.size - pattern.size) {
            for (j in pattern.indices) if (data[i + j] != pattern[j]) continue@outer
            return i
        }
        return -1
    }

    private fun dechunk(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < data.size) {
            val lineEnd = indexOf(data.copyOfRange(i, data.size), "\r\n".toByteArray()).takeIf { it >= 0 } ?: break
            val size = String(data, i, lineEnd).substringBefore(';').trim().toIntOrNull(16) ?: break
            i += lineEnd + 2
            if (size == 0) break
            out.write(data, i, minOf(size, data.size - i))
            i += size + 2
        }
        return out.toByteArray()
    }

    // ------------------------------------------------------------------ the saved sign-in

    private fun key(): SecretKey {
        val keystore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keystore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
        }.generateKey()
    }

    private fun saveSecret(user: String, password: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val sealed = cipher.doFinal(password.toByteArray())
        prefs.edit()
            .putString("username", user)
            .putString("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString("secret", Base64.encodeToString(sealed, Base64.NO_WRAP))
            .apply()
    }

    private fun loadSecret(): Pair<String, String>? = runCatching {
        val user = prefs.getString("username", null) ?: return null
        val iv = Base64.decode(prefs.getString("iv", null) ?: return null, Base64.NO_WRAP)
        val sealed = Base64.decode(prefs.getString("secret", null) ?: return null, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv)) }
        user to String(cipher.doFinal(sealed))
    }.getOrNull()

    private class SignInRefused : IOException("PIA didn't accept that username and password.")

    private fun describe(error: Throwable, signingIn: Boolean): String = when (error) {
        is SignInRefused -> "PIA didn't accept that username and password. Use your PIA username (it starts with p), not your email."
        is java.net.UnknownHostException, is java.net.SocketTimeoutException, is java.net.ConnectException ->
            if (signingIn) {
                "Couldn't reach PIA. This network may block VPN sign-in (work and school networks often do). " +
                    "Sign in once on another network, or with the PIA app connected, and it will work here after that."
            } else {
                "Couldn't reach PIA's servers. This network may block them: try another region, or another network."
            }
        is javax.net.ssl.SSLException -> "The connection to PIA couldn't be verified, so it was stopped."
        else -> error.message ?: "Something went wrong with PIA."
    }

    @Suppress("unused")
    private fun HttpURLConnection.ignore() = Unit
}
