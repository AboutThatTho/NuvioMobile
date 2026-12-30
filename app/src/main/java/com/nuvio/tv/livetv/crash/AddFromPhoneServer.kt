package com.nuvio.tv.livetv.crash

import android.content.res.Resources
import android.view.View
import com.nuvio.tv.R
import com.nuvio.tv.livetv.model.XtreamBackupHosts
import java.io.InputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder

/**
 * "Add from your phone": a small page on the home network for adding an M3U playlist, an Xtream
 * login, a Stalker portal or a TV guide (EPG) from a phone instead of typing with the remote, and for
 * changing the ones already on the TV ([SavedOnTv]), with the same options as the TV's own forms. Like
 * [PhoneInputServer]: only runs while the screen that asked for it is open, nothing leaves the
 * home network, and the address has a random code in it so only someone who sees the TV can use it.
 */
object AddFromPhoneServer {
    private const val BACKUP_EXAMPLE = "https://backup.example,\nhttp://backup2.example:8080"

    /**
     * An immutable snapshot from the Activity's app-localized resources. No Resources or
     * Context survives collection, and each server instance keeps its own language.
     */
    data class Texts(
        val languageTag: String,
        val isRtl: Boolean,
        val title: String,
        val brandName: String,
        val connectedTo: String,
        val heading: String,
        val instructions: String,
        val whatToAdd: String,
        val m3uTab: String,
        val xtreamTab: String,
        val stalkerTab: String,
        val epgTab: String,
        val nameLabel: String,
        val providerPlaceholder: String,
        val playlistLabel: String,
        val playlistPlaceholder: String,
        val epgOptionalLabel: String,
        val epgPlaceholder: String,
        val userAgentLabel: String,
        val userAgentPlaceholder: String,
        val serverLabel: String,
        val serverPlaceholder: String,
        val usernameLabel: String,
        val passwordLabel: String,
        val includeLive: String,
        val includeVod: String,
        val epgLabel: String,
        val send: String,
        val networkNote: String,
        val guidePlaceholder: String,
        val sending: String,
        val unreachable: String,
        val notFound: String,
        val nothingToSend: String,
        val missing: String,
        val couldNotAdd: String,
        val playlistMissing: String,
        val playlistScheme: String,
        val epgScheme: String,
        val serverMissing: String,
        val serverInvalid: String,
        val credentialsMissing: String,
        val inclusionMissing: String,
        val epgMissing: String,
        val epgFileLabel: String,
        val epgFileTooBig: String,
        val epgFileFailed: String,
        val epgFileSending: String,
        val kindMissing: String,
        val portalLabel: String,
        val macLabel: String,
        val usernameOptional: String,
        val passwordOptional: String,
        val advanced: String,
        val advancedNote: String,
        val serialLabel: String,
        val deviceIdLabel: String,
        val deviceId2Label: String,
        val signatureLabel: String,
        val timezoneLabel: String,
        val languageLabel: String,
        val portalInvalid: String,
        val macInvalid: String,
        val includeLiveNote: String,
        val includeVodNote: String,
        val sportsOnly: String,
        val sportsOnlyNote: String,
        val loadGuide: String,
        val loadLinkedGuide: String,
        val backupLabel: String,
        val backupInvalid: String,
        val modeAdd: String,
        val modeEdit: String,
        val editPick: String,
        val editLocked: String,
        val editGone: String,
        val keepSaved: String,
        val back: String,
        val save: String
    ) {
        companion object {
            fun from(resources: Resources, tvName: String): Texts {
                val configuration = resources.configuration
                val languageTag = configuration.locales.takeIf { !it.isEmpty }
                    ?.get(0)?.toLanguageTag()?.takeIf { it.isNotBlank() } ?: "en"
                return Texts(
                    languageTag = languageTag,
                    isRtl = configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL,
                    title = resources.getString(R.string.iptv_phone_title),
                    brandName = resources.getString(R.string.iptv_phone_brand_name),
                    connectedTo = resources.getString(R.string.iptv_phone_connected_to, tvName),
                    heading = resources.getString(R.string.iptv_phone_heading),
                    instructions = resources.getString(R.string.iptv_phone_instructions),
                    whatToAdd = resources.getString(R.string.iptv_phone_what_to_add),
                    m3uTab = resources.getString(R.string.iptv_phone_m3u_tab),
                    xtreamTab = resources.getString(R.string.iptv_phone_xtream_tab),
                    stalkerTab = resources.getString(R.string.iptv_phone_stalker_tab),
                    epgTab = resources.getString(R.string.iptv_phone_epg_tab),
                    nameLabel = resources.getString(R.string.iptv_phone_name_label),
                    providerPlaceholder = resources.getString(R.string.iptv_phone_provider_placeholder),
                    playlistLabel = resources.getString(R.string.iptv_phone_playlist_label),
                    playlistPlaceholder = resources.getString(R.string.iptv_phone_playlist_placeholder),
                    epgOptionalLabel = resources.getString(R.string.iptv_phone_epg_optional_label),
                    epgPlaceholder = resources.getString(R.string.iptv_phone_epg_placeholder),
                    userAgentLabel = resources.getString(R.string.iptv_phone_user_agent_label),
                    userAgentPlaceholder = resources.getString(R.string.iptv_phone_user_agent_placeholder),
                    serverLabel = resources.getString(R.string.iptv_phone_server_label),
                    serverPlaceholder = resources.getString(R.string.iptv_phone_server_placeholder),
                    usernameLabel = resources.getString(R.string.iptv_phone_username_label),
                    passwordLabel = resources.getString(R.string.iptv_phone_password_label),
                    includeLive = resources.getString(R.string.iptv_settings_include_tv_channels),
                    includeVod = resources.getString(R.string.iptv_settings_include_movies_series_on_demand),
                    epgLabel = resources.getString(R.string.iptv_phone_epg_label),
                    send = resources.getString(R.string.iptv_phone_send),
                    networkNote = resources.getString(R.string.iptv_phone_network_note),
                    guidePlaceholder = resources.getString(R.string.iptv_phone_guide_placeholder),
                    sending = resources.getString(R.string.iptv_phone_sending),
                    unreachable = resources.getString(R.string.iptv_phone_unreachable),
                    notFound = resources.getString(R.string.iptv_phone_not_found),
                    nothingToSend = resources.getString(R.string.iptv_phone_nothing_to_send),
                    missing = resources.getString(R.string.iptv_phone_missing),
                    couldNotAdd = resources.getString(R.string.iptv_phone_could_not_add),
                    playlistMissing = resources.getString(R.string.iptv_phone_playlist_missing),
                    playlistScheme = resources.getString(R.string.iptv_phone_playlist_scheme),
                    epgScheme = resources.getString(R.string.iptv_phone_epg_scheme),
                    serverMissing = resources.getString(R.string.iptv_phone_server_missing),
                    serverInvalid = resources.getString(R.string.iptv_phone_server_invalid),
                    credentialsMissing = resources.getString(R.string.iptv_phone_credentials_missing),
                    inclusionMissing = resources.getString(R.string.iptv_phone_inclusion_missing),
                    epgMissing = resources.getString(R.string.iptv_phone_epg_missing),
                    epgFileLabel = resources.getString(R.string.iptv_phone_epg_file_label),
                    epgFileTooBig = resources.getString(R.string.iptv_phone_epg_file_too_big),
                    epgFileFailed = resources.getString(R.string.iptv_phone_epg_file_failed),
                    epgFileSending = resources.getString(R.string.iptv_phone_epg_file_sending),
                    kindMissing = resources.getString(R.string.iptv_phone_kind_missing),
                    portalLabel = resources.getString(R.string.iptv_settings_portal_url),
                    macLabel = resources.getString(R.string.iptv_settings_provider_issued_mac_address),
                    usernameOptional = resources.getString(R.string.iptv_settings_username_optional),
                    passwordOptional = resources.getString(R.string.iptv_settings_password_optional),
                    advanced = resources.getString(R.string.iptv_settings_advanced_provider_settings),
                    advancedNote = resources.getString(R.string.iptv_settings_only_enter_values_supplied_by_your_provider),
                    serialLabel = resources.getString(R.string.iptv_settings_serial_number_optional),
                    deviceIdLabel = resources.getString(R.string.iptv_settings_device_id_optional),
                    deviceId2Label = resources.getString(R.string.iptv_settings_device_id_2_optional),
                    signatureLabel = resources.getString(R.string.iptv_settings_signature_optional),
                    timezoneLabel = resources.getString(R.string.iptv_settings_provider_time_zone),
                    languageLabel = resources.getString(R.string.iptv_settings_language),
                    portalInvalid = resources.getString(R.string.iptv_settings_enter_the_full_http_or_https_portal_url),
                    macInvalid = resources.getString(R.string.iptv_settings_enter_the_mac_address_supplied_by_your_provider),
                    includeLiveNote = resources.getString(R.string.iptv_settings_adds_the_provider_s_live_channels_to_the),
                    includeVodNote = resources.getString(R.string.iptv_settings_adds_the_provider_s_movies_and_series_to),
                    sportsOnly = resources.getString(R.string.iptv_settings_sports_only),
                    sportsOnlyNote = resources.getString(R.string.iptv_settings_sports_only_help),
                    loadGuide = resources.getString(R.string.iptv_settings_load_built_in_guide),
                    loadLinkedGuide = resources.getString(R.string.iptv_settings_load_guide_linked_in_playlist),
                    backupLabel = resources.getString(R.string.iptv_xtream_backup_hosts),
                    backupInvalid = resources.getString(R.string.iptv_xtream_backup_hosts_error),
                    modeAdd = resources.getString(R.string.iptv_phone_mode_add),
                    modeEdit = resources.getString(R.string.iptv_phone_mode_edit),
                    editPick = resources.getString(R.string.iptv_phone_edit_pick),
                    editLocked = resources.getString(R.string.iptv_phone_edit_locked),
                    editGone = resources.getString(R.string.iptv_phone_edit_gone),
                    keepSaved = resources.getString(R.string.iptv_phone_keep_saved),
                    back = resources.getString(R.string.action_back),
                    save = resources.getString(R.string.action_save)
                )
            }
        }
    }

    /**
     * What the phone sent. [kind] is "m3u", "xtream", "stalker" or "epg". [epgUrl]: the guide link
     * typed in with a playlist, login or portal ("" = none). [stalker]: the portal ("stalker" only).
     * [id]: the one on the TV being changed ("" = a new one); login fields left empty then keep theirs.
     */
    data class Entry(
        val kind: String,
        val name: String,
        val url: String,
        val epgUrl: String,
        val userAgent: String,
        val server: String,
        val username: String,
        val password: String,
        val includeLive: Boolean,
        val includeVod: Boolean,
        val stalker: com.nuvio.stalker.StalkerConfig? = null,
        val id: String = "",
        val backupHosts: List<String> = emptyList(),
        val sportsOnly: Boolean = false,
        val useGuide: Boolean = true
    )

    class Handle(val url: String, private val socket: ServerSocket) {
        fun stop() { runCatching { socket.close() } }
    }

    /**
     * Null when there's no home network. [onEntry] runs on a background thread with a checked
     * entry and returns the line shown on the phone ("Added …"). [saved]: what the phone can change;
     * null while playlist logins are locked behind the PIN.
     */
    internal fun start(
        texts: Texts,
        accent: String,
        logo: () -> ByteArray?,
        saved: () -> List<SavedOnTv>?,
        ip: String? = localAddress(),
        onEntry: (Entry) -> String
    ): Handle? {
        if (ip == null) return null
        val server = bind() ?: return null
        val token = randomToken()
        Thread {
            while (!server.isClosed) {
                val client = try { server.accept() } catch (e: Exception) { break }
                Thread { serve(client, token, texts, accent, logo, saved, onEntry) }.apply { isDaemon = true; start() }
            }
        }.apply { isDaemon = true; name = "add-from-phone"; start() }
        return Handle("http://$ip:${server.localPort}/$token", server)
    }

    private fun bind(): ServerSocket? {
        for (port in 8686..8695) {
            val s = runCatching { ServerSocket(port) }.getOrNull()
            if (s != null) return s
        }
        return runCatching { ServerSocket(0) }.getOrNull()
    }

    private fun randomToken(): String {
        val chars = "abcdefghjkmnpqrstuvwxyz23456789"
        val r = java.security.SecureRandom()
        return (1..8).map { chars[r.nextInt(chars.length)] }.joinToString("")
    }

    private fun localAddress(): String? = runCatching {
        val found = NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { nif -> nif.inetAddresses.toList().filter { it is Inet4Address && it.isSiteLocalAddress }.map { nif.name to it.hostAddress } }
        (found.firstOrNull { it.first.startsWith("wlan") || it.first.startsWith("eth") } ?: found.firstOrNull())?.second
    }.getOrNull()

    /** One line of the request head, read byte by byte (the body that follows is read as bytes). */
    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b < 0) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(b.toChar())
            if (sb.length > 8192) return sb.toString()
        }
    }

    private fun serve(
        client: Socket,
        token: String,
        texts: Texts,
        accent: String,
        logo: () -> ByteArray?,
        saved: () -> List<SavedOnTv>?,
        onEntry: (Entry) -> String
    ) {
        runCatching {
            client.use { c ->
                c.soTimeout = 10_000
                val input = c.getInputStream().buffered()
                val request = readLine(input).orEmpty()
                var length = 0
                var longLength = 0L
                while (true) {
                    val l = readLine(input) ?: break
                    if (l.isEmpty()) break
                    if (l.startsWith("content-length:", ignoreCase = true)) {
                        longLength = l.substringAfter(':').trim().toLongOrNull() ?: 0L
                        length = longLength.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                    }
                }
                val method = request.substringBefore(' ')
                val path = request.split(' ').getOrNull(1).orEmpty().substringBefore('?').trim('/')
                val out = c.getOutputStream()
                fun send(status: String, type: String, body: ByteArray) {
                    out.write(
                        ("HTTP/1.1 $status\r\nContent-Type: $type\r\nContent-Length: ${body.size}\r\n" +
                            "Cache-Control: no-store\r\nConnection: close\r\n\r\n").toByteArray()
                    )
                    out.write(body)
                    out.flush()
                }
                when {
                    method == "GET" && path == token ->
                        send("200 OK", "text/html; charset=utf-8", page(token, texts, accent).toByteArray(Charsets.UTF_8))
                    method == "GET" && path == "$token/logo.png" -> {
                        val bytes = logo()
                        if (bytes != null) send("200 OK", "image/png", bytes)
                        else send("404 Not Found", "text/plain; charset=utf-8", texts.notFound.toByteArray(Charsets.UTF_8))
                    }
                    method == "GET" && path == "$token/saved" ->
                        send("200 OK", "application/json", savedJson(saved()).toByteArray(Charsets.UTF_8))
                    // A guide file chosen on the phone, sent as it is (plain XML or .gz).
                    method == "POST" && path == "$token/epgfile" -> {
                        val query = request.split(' ').getOrNull(1).orEmpty().substringAfter('?', "")
                        val name = parseForm(query)["name"].orEmpty().trim().take(80)
                        val size = longLength
                        if (size <= 0L) { send("400 Bad Request", "application/json", json(false, texts.nothingToSend)); return@use }
                        if (size > com.nuvio.tv.livetv.data.GuideUploads.MAX_BYTES) { send("200 OK", "application/json", json(false, texts.epgFileTooBig)); return@use }
                        c.soTimeout = 30_000
                        val id = com.nuvio.tv.livetv.data.GuideUploads.receive(input, size)
                        if (id == null) {
                            send("200 OK", "application/json", json(false, texts.epgFileFailed))
                        } else {
                            val entry = Entry("epgfile", name, com.nuvio.tv.livetv.data.GuideUploads.SCHEME + id, "", "", "", "", "", false, false)
                            val message = runCatching { onEntry(entry) }.getOrElse { texts.couldNotAdd }
                            send("200 OK", "application/json", json(true, message))
                        }
                    }
                    method == "POST" && path == "$token/add" -> {
                        if (length !in 1..65_536) {
                            send("400 Bad Request", "application/json", json(false, texts.nothingToSend))
                            return@use
                        }
                        val bytes = ByteArray(length)
                        var read = 0
                        while (read < length) {
                            val n = input.read(bytes, read, length - read)
                            if (n < 0) break
                            read += n
                        }
                        val form = parseForm(String(bytes, 0, read, Charsets.UTF_8))
                        val id = form["id"].orEmpty()
                        val editing = if (id.isEmpty()) null else {
                            val list = saved()
                            list?.firstOrNull { it.id == id && it.kind == form["kind"] } ?: run {
                                send("200 OK", "application/json", json(false, if (list == null) texts.editLocked else texts.editGone))
                                return@use
                            }
                        }
                        val (entry, problem) = validate(form, texts, editing)
                        if (entry == null) {
                            send("200 OK", "application/json", json(false, problem ?: texts.missing))
                        } else {
                            val message = runCatching { onEntry(entry) }.getOrElse { texts.couldNotAdd }
                            send("200 OK", "application/json", json(true, message))
                        }
                    }
                    else -> send("404 Not Found", "text/plain; charset=utf-8", texts.notFound.toByteArray(Charsets.UTF_8))
                }
            }
        }
    }

    private fun parseForm(body: String): Map<String, String> =
        body.split('&').filter { it.isNotEmpty() }.associate { pair ->
            val k = pair.substringBefore('=')
            val v = pair.substringAfter('=', "")
            fun dec(s: String) = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)
            dec(k) to dec(v).trim()
        }

    private fun isWeb(s: String) = s.startsWith("http://", true) || s.startsWith("https://", true)

    /** The entry, or why it can't be added (shown on the phone). [editing]: the one being changed. */
    internal fun validate(f: Map<String, String>, texts: Texts, editing: SavedOnTv? = null): Pair<Entry?, String?> {
        /** Left empty while changing one that has it: it stays as it is. */
        fun kept(field: String) = f[field].isNullOrEmpty() && editing != null && field in editing.hidden
        val kind = f["kind"].orEmpty()
        val name = f["name"].orEmpty().take(80)
        val url = f["url"].orEmpty()
        val epg = f["epg"].orEmpty()
        val server = f["server"].orEmpty()
        val user = f["user"].orEmpty()
        val pass = f["pass"].orEmpty()
        val entry = Entry(
            kind = kind, name = name, url = url, epgUrl = epg, userAgent = f["ua"].orEmpty().take(300),
            server = server, username = user, password = pass,
            includeLive = f["live"] != "0", includeVod = f["vod"] != "0",
            id = editing?.id.orEmpty(), sportsOnly = f["sports"] == "1", useGuide = f["guide"] != "0"
        )
        val nothingIncluded = editing == null && !entry.includeLive && !entry.includeVod
        val guideBad = epg.isNotEmpty() && !isWeb(epg)
        return when (kind) {
            "m3u" -> when {
                kept("url") -> entry to null
                url.isEmpty() -> null to texts.playlistMissing
                !isWeb(url) -> null to texts.playlistScheme
                guideBad -> null to texts.epgScheme
                else -> entry to null
            }
            "xtream" -> when {
                server.isEmpty() -> null to texts.serverMissing
                !isWeb(server) && !server.contains('.') && !server.contains(':') -> null to texts.serverInvalid
                (user.isEmpty() || (pass.isEmpty() && !kept("pass"))) && !server.contains("username=", true) -> null to texts.credentialsMissing
                nothingIncluded -> null to texts.inclusionMissing
                guideBad -> null to texts.epgScheme
                else -> XtreamBackupHosts.parse(f["backup"].orEmpty(), server)
                    ?.let { entry.copy(backupHosts = it) to null } ?: (null to texts.backupInvalid)
            }
            // The same checks as the TV's own Stalker form.
            "stalker" -> {
                val portal = f["portal"].orEmpty()
                val mac = f["mac"].orEmpty()
                val address = runCatching { java.net.URI(portal) }.getOrNull()
                when {
                    address?.scheme?.lowercase() !in listOf("http", "https") || address?.host.isNullOrBlank() || address?.rawUserInfo != null -> null to texts.portalInvalid
                    !kept("mac") && !Regex("^[0-9a-fA-F]{2}([:-][0-9a-fA-F]{2}){5}$").matches(mac) -> null to texts.macInvalid
                    nothingIncluded -> null to texts.inclusionMissing
                    guideBad -> null to texts.epgScheme
                    else -> entry.copy(stalker = com.nuvio.stalker.StalkerConfig(
                        portal, mac, f["suser"].orEmpty(), f["spass"].orEmpty(), f["serial"].orEmpty(),
                        f["devid"].orEmpty(), f["devid2"].orEmpty(), f["sig"].orEmpty(),
                        f["tz"].orEmpty().ifBlank { "UTC" }, f["lang"].orEmpty().ifBlank { "en" }
                    )) to null
                }
            }
            "epg" -> when {
                kept("url") -> entry to null
                url.isEmpty() -> null to texts.epgMissing
                !isWeb(url) -> null to texts.epgScheme
                else -> entry to null
            }
            else -> null to texts.kindMissing
        }
    }

    /** JSON string literals also safe inside an HTML script block. */
    private fun quote(s: String): String = buildString(s.length + 2) {
        append('"')
        for (c in s) {
            when (c) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '<' -> append("\\u003c")
                '>' -> append("\\u003e")
                '&' -> append("\\u0026")
                '\u2028' -> append("\\u2028")
                '\u2029' -> append("\\u2029")
                else -> if (c.code < 0x20) {
                    append("\\u")
                    append(c.code.toString(16).padStart(4, '0'))
                } else append(c)
            }
        }
        append('"')
    }

    private fun json(ok: Boolean, message: String) = "{\"ok\":$ok,\"message\":${quote(message)}}".toByteArray(Charsets.UTF_8)

    /** What the page's Edit Existing list is made from; "locked" while the logins need the PIN. */
    internal fun savedJson(saved: List<SavedOnTv>?): String {
        if (saved == null) return "{\"locked\":true,\"items\":[]}"
        val items = saved.joinToString(",") { s ->
            val values = s.values.entries.joinToString(",") { "${quote(it.key)}:${quote(it.value)}" }
            "{\"id\":${quote(s.id)},\"kind\":${quote(s.kind)},\"name\":${quote(s.name)},\"values\":{$values}," +
                "\"hidden\":[${s.hidden.joinToString(",") { quote(it) }}]," +
                "\"live\":${s.live},\"sports\":${s.sports},\"guide\":${s.guide},\"vod\":${s.vod}}"
        }
        return "{\"locked\":false,\"items\":[$items]}"
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;")

    private fun page(token: String, texts: Texts, accent: String): String = """<!doctype html>
<html lang="${esc(texts.languageTag)}" dir="${if (texts.isRtl) "rtl" else "ltr"}"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>${esc(texts.title)}</title>
<style>
:root{--accent:${esc(accent)}}
*{box-sizing:border-box}
body{margin:0;background:#0E0E12;color:#F2F2F5;font-family:-apple-system,Roboto,"Segoe UI",sans-serif}
main{max-width:480px;margin:0 auto;padding:28px 20px 32px;display:flex;flex-direction:column;gap:20px}
.top{display:flex;flex-direction:column;align-items:center;gap:14px}
.logo{width:220px;height:auto}
.chip{display:flex;align-items:center;gap:8px;background:#17171D;border:1px solid #26262F;border-radius:999px;padding:6px 12px;font-size:13px;color:#C9C9D3}
.dot{width:8px;height:8px;border-radius:50%;background:#3DDC97}
h1{margin:0 0 4px;font-size:24px}
.sub{margin:0;font-size:14px;color:#A9A9B5;line-height:1.45}
.tabs{display:grid;grid-template-columns:1fr 1fr 1fr 1fr;gap:4px;background:#17171D;border-radius:12px;padding:4px}
.modes{grid-template-columns:1fr 1fr}
.tabs button{min-height:44px;border:0;border-radius:9px;background:transparent;color:#A9A9B5;font-size:13px;padding:0 4px;font-weight:500;font-family:inherit}
.tabs button[aria-pressed=true]{background:#2A2A35;color:#fff;font-weight:600}
form{display:flex;flex-direction:column;gap:16px}
.field{display:flex;flex-direction:column;gap:6px}
label{font-size:13px;font-weight:600;color:#C9C9D3}
label span{font-weight:400;color:#8E8E9B}
input[type=text],input[type=url],input[type=password]{height:48px}
input[type=text],input[type=url],input[type=password],textarea{background:#17171D;border:1px solid #2E2E39;border-radius:10px;padding:0 14px;color:#F2F2F5;font-size:16px;font-family:inherit;width:100%}
textarea{min-height:96px;padding:12px 14px;resize:vertical;line-height:1.4}
input:focus,textarea:focus{outline:none;border-color:var(--accent)}
.check{display:flex;align-items:center;gap:10px;font-size:15px;color:#C9C9D3;min-height:44px}
.check span{color:inherit;font-weight:600}
.check small{display:block;margin-top:2px;font-size:13px;font-weight:400;line-height:1.4;color:#8E8E9B}
#list{display:flex;flex-direction:column;gap:10px}
#list button{min-height:60px;padding:10px 14px;background:#17171D;border:1px solid #2E2E39;border-radius:12px;color:#F2F2F5;font-size:16px;font-weight:600;line-height:1.35;font-family:inherit;text-align:start;overflow-wrap:anywhere}
#list button:focus,#list button:active{outline:none;border-color:var(--accent)}
#list small{display:block;font-size:13px;font-weight:400;color:#8E8E9B}
.back{min-height:48px;border:1px solid #2E2E39;border-radius:12px;background:transparent;color:#F2F2F5;font-size:15px;font-weight:600;font-family:inherit}
.check input{flex:none;width:22px;height:22px;accent-color:var(--accent)}
summary{font-size:14px;font-weight:600;color:#C9C9D3;min-height:44px;display:flex;align-items:center;cursor:pointer}
details .hint{margin:0 0 12px;font-size:12px;color:#8E8E9B}
details .field{margin-bottom:16px}
.send{height:52px;border:0;border-radius:12px;background:var(--accent);color:#0B0B10;font-size:16px;font-weight:700;font-family:inherit;margin-top:4px}
.send:disabled{opacity:.6}
#msg{min-height:20px;font-size:15px;text-align:center;line-height:1.4}
#msg.ok{color:#3DDC97}#msg.bad{color:#FF8A80}
.note{margin:0;font-size:12px;color:#8E8E9B;text-align:center;line-height:1.5}
[hidden]{display:none!important}
</style></head><body><main>
<div class="top">
<img class="logo" src="/${esc(token)}/logo.png" alt="${esc(texts.brandName)}" onerror="this.hidden=true">
<div class="chip"><span class="dot"></span><span>${esc(texts.connectedTo)}</span></div>
</div>
<div><h1 id="heading">${esc(texts.heading)}</h1><p class="sub" id="how">${esc(texts.instructions)}</p></div>
<div class="tabs modes" role="group" id="modes" hidden>
<button type="button" data-mode="add" aria-pressed="true">${esc(texts.modeAdd)}</button>
<button type="button" data-mode="edit" aria-pressed="false">${esc(texts.modeEdit)}</button>
</div>
<p class="sub" id="pick" hidden></p>
<div id="list" hidden></div>
<div class="tabs" id="kinds" role="group" aria-label="${esc(texts.whatToAdd)}">
<button type="button" data-kind="m3u" aria-pressed="true">${esc(texts.m3uTab)}</button>
<button type="button" data-kind="xtream" aria-pressed="false">${esc(texts.xtreamTab)}</button>
<button type="button" data-kind="stalker" aria-pressed="false">${esc(texts.stalkerTab)}</button>
<button type="button" data-kind="epg" aria-pressed="false">${esc(texts.epgTab)}</button>
</div>
<form id="f" autocomplete="off">
<div class="field"><label for="name">${esc(texts.nameLabel)}</label><input id="name" name="name" type="text" dir="auto" placeholder="${esc(texts.providerPlaceholder)}"></div>
<div class="field" data-for="m3u"><label for="url">${esc(texts.playlistLabel)}</label><input id="url" name="url" type="url" dir="ltr" inputmode="url" autocapitalize="off" autocorrect="off" spellcheck="false" placeholder="${esc(texts.playlistPlaceholder)}"></div>
<div class="field" data-for="xtream" hidden><label for="server">${esc(texts.serverLabel)}</label><input id="server" name="server" type="url" dir="ltr" inputmode="url" autocapitalize="off" autocorrect="off" spellcheck="false" placeholder="${esc(texts.serverPlaceholder)}"></div>
<div class="field" data-for="xtream" hidden><label for="user">${esc(texts.usernameLabel)}</label><input id="user" name="user" type="text" dir="auto" autocapitalize="off" autocorrect="off" spellcheck="false"></div>
<div class="field" data-for="xtream" hidden><label for="pass">${esc(texts.passwordLabel)}</label><input id="pass" name="pass" type="password" dir="ltr" autocapitalize="off" autocorrect="off" spellcheck="false"></div>
<div class="field" data-for="m3u xtream"><label for="ua">${esc(texts.userAgentLabel)}</label><input id="ua" name="ua" type="text" dir="ltr" autocapitalize="off" autocorrect="off" spellcheck="false" placeholder="${esc(texts.userAgentPlaceholder)}"></div>
<div class="field" data-for="xtream" hidden><label for="backup">${esc(texts.backupLabel)}</label><textarea id="backup" dir="ltr" inputmode="url" autocapitalize="off" autocorrect="off" spellcheck="false" placeholder="${esc(BACKUP_EXAMPLE)}"></textarea></div>
<div class="field" data-for="stalker" hidden><label for="portal">${esc(texts.portalLabel)}</label><input id="portal" type="url" dir="ltr" autocapitalize="off" autocorrect="off" spellcheck="false" placeholder="https://…/stalker_portal/c/" inputmode="url"></div>
<div class="field" data-for="stalker" hidden><label for="mac">${esc(texts.macLabel)}</label><input id="mac" type="text" dir="ltr" autocapitalize="off" autocorrect="off" spellcheck="false" placeholder="00:00:00:00:00:00"></div>
<div class="field" data-for="stalker" hidden><label for="suser">${esc(texts.usernameOptional)}</label><input id="suser" type="text" dir="auto" autocapitalize="off" autocorrect="off" spellcheck="false"></div>
<div class="field" data-for="stalker" hidden><label for="spass">${esc(texts.passwordOptional)}</label><input id="spass" type="password" dir="ltr" autocapitalize="off" autocorrect="off" spellcheck="false"></div>
<details data-for="stalker" hidden><summary>${esc(texts.advanced)}</summary><p class="hint">${esc(texts.advancedNote)}</p>
<div class="field"><label for="serial">${esc(texts.serialLabel)}</label><input id="serial" type="text" dir="ltr" autocapitalize="off" autocorrect="off" spellcheck="false"></div>
<div class="field"><label for="devid">${esc(texts.deviceIdLabel)}</label><input id="devid" type="text" dir="ltr" autocapitalize="off" autocorrect="off" spellcheck="false"></div>
<div class="field"><label for="devid2">${esc(texts.deviceId2Label)}</label><input id="devid2" type="text" dir="ltr" autocapitalize="off" autocorrect="off" spellcheck="false"></div>
<div class="field"><label for="sig">${esc(texts.signatureLabel)}</label><input id="sig" type="text" dir="ltr" autocapitalize="off" autocorrect="off" spellcheck="false"></div>
<div class="field"><label for="tz">${esc(texts.timezoneLabel)}</label><input id="tz" type="text" dir="ltr" autocapitalize="off" autocorrect="off" spellcheck="false" placeholder="UTC"></div>
<div class="field"><label for="lang">${esc(texts.languageLabel)}</label><input id="lang" type="text" dir="ltr" autocapitalize="off" autocorrect="off" spellcheck="false" placeholder="en"></div>
</details>
<label class="check" data-for="xtream stalker" hidden><input id="live" type="checkbox" checked><span>${esc(texts.includeLive)}<small>${esc(texts.includeLiveNote)}</small></span></label>
<label class="check" data-for="m3u xtream stalker" data-live><input id="sports" type="checkbox"><span>${esc(texts.sportsOnly)}<small>${esc(texts.sportsOnlyNote)}</small></span></label>
<label class="check" data-for="m3u xtream stalker" data-live><input id="guide" type="checkbox" checked><span id="guidelabel">${esc(texts.loadLinkedGuide)}</span></label>
<label class="check" data-for="m3u xtream stalker"><input id="vod" type="checkbox" checked><span>${esc(texts.includeVod)}<small>${esc(texts.includeVodNote)}</small></span></label>
<div class="field" data-for="m3u xtream stalker" data-add><label for="epg">${esc(texts.epgOptionalLabel)}</label><input id="epg" name="epg" type="url" dir="ltr" inputmode="url" autocapitalize="off" autocorrect="off" spellcheck="false" placeholder="${esc(texts.epgPlaceholder)}"></div>
<div class="field" data-for="epg" hidden><label for="eurl">${esc(texts.epgLabel)}</label><input id="eurl" type="url" dir="ltr" inputmode="url" autocapitalize="off" autocorrect="off" spellcheck="false" placeholder="${esc(texts.epgPlaceholder)}"></div>
<div class="field" data-for="epg" data-add hidden><label for="efile">${esc(texts.epgFileLabel)}</label><input id="efile" type="file" accept=".xml,.gz,.xmltv,application/xml,text/xml,application/gzip"></div>
<div class="field" data-for="epg" hidden><label for="eua">${esc(texts.userAgentLabel)}</label><input id="eua" type="text" dir="ltr" autocapitalize="off" autocorrect="off" spellcheck="false" placeholder="${esc(texts.userAgentPlaceholder)}"></div>
<button class="send" type="submit" id="send">${esc(texts.send)}</button>
<div id="msg" role="status"></div>
<button class="back" type="button" id="back" hidden>${esc(texts.back)}</button>
</form>
<p class="note">${esc(texts.networkNote)}</p>
</main>
<script>
var labels={provider:${quote(texts.providerPlaceholder)},guide:${quote(texts.guidePlaceholder)},sending:${quote(texts.sending)},unreachable:${quote(texts.unreachable)},file:${quote(texts.epgFileSending)},send:${quote(texts.send)},add:${quote(texts.heading)},edit:${quote(texts.modeEdit)},save:${quote(texts.save)},pick:${quote(texts.editPick)},locked:${quote(texts.editLocked)},keep:${quote(texts.keepSaved)},ownGuide:${quote(texts.loadGuide)},linkedGuide:${quote(texts.loadLinkedGuide)},
kinds:{m3u:${quote(texts.m3uTab)},xtream:${quote(texts.xtreamTab)},stalker:${quote(texts.stalkerTab)},epg:${quote(texts.epgLabel)}}};
var kind='m3u',mode='add',editing=null,saved={locked:false,items:[]};
function el(id){return document.getElementById(id)}
var tabs=document.querySelectorAll('#kinds button'),modes=document.querySelectorAll('#modes button');
var boxes=document.querySelectorAll('#f input:not([type=checkbox]):not([type=file]),#f textarea');
boxes.forEach(function(i){i.dataset.hint=i.placeholder});
function fit(){var form=mode==='add'||!!editing;
el('modes').hidden=!saved.locked&&!saved.items.length&&mode==='add';el('kinds').hidden=mode!=='add';el('f').hidden=!form;
el('heading').textContent=mode==='add'?labels.add:labels.edit;el('how').hidden=mode!=='add';
el('list').hidden=form;el('pick').hidden=form;el('pick').textContent=saved.locked?labels.locked:labels.pick;el('back').hidden=!editing;
el('send').textContent=editing?labels.save:labels.send;el('guidelabel').textContent=kind==='m3u'?labels.linkedGuide:labels.ownGuide;
document.querySelectorAll('[data-for]').forEach(function(e){e.hidden=e.dataset.for.split(' ').indexOf(kind)<0||(!!editing&&e.hasAttribute('data-add'))||(e.hasAttribute('data-live')&&kind!=='m3u'&&!el('live').checked)})}
function show(k){kind=k;tabs.forEach(function(b){b.setAttribute('aria-pressed',b.dataset.kind===k)});
el('name').placeholder=k==='epg'?labels.guide:labels.provider;fit();msg('','')}
function empty(){boxes.forEach(function(i){i.value='';i.placeholder=i.dataset.hint});el('efile').value=''}
function checks(s){el('live').checked=s.live;el('sports').checked=s.sports;el('guide').checked=s.guide;el('vod').checked=s.vod}
function box(k,f){return el(k==='epg'?{url:'eurl',ua:'eua'}[f]:f)}
function edit(s){editing=s;empty();show(s.kind);el('name').value=s.name;
Object.keys(s.values).forEach(function(f){box(s.kind,f).value=s.values[f]});
s.hidden.forEach(function(f){box(s.kind,f).placeholder=labels.keep});checks(s);fit();scrollTo(0,0)}
function pickMode(m){mode=m;editing=null;empty();checks({live:true,sports:false,guide:true,vod:true});
modes.forEach(function(b){b.setAttribute('aria-pressed',b.dataset.mode===m)});show(m==='add'?kind:'m3u');if(m==='edit')load()}
modes.forEach(function(b){b.onclick=function(){pickMode(b.dataset.mode)}});
el('back').onclick=function(){pickMode('edit');scrollTo(0,0)};
el('live').onchange=fit;
function load(){fetch(location.pathname.replace(/\/$/,'')+'/saved').then(function(r){return r.json()}).then(function(j){saved=j;
var l=el('list');l.textContent='';j.items.forEach(function(s){var b=document.createElement('button'),t=document.createElement('small');b.type='button';
b.textContent=s.name;b.dir='auto';t.textContent=labels.kinds[s.kind];b.appendChild(t);b.onclick=function(){edit(s)};l.appendChild(b)});fit()}).catch(function(){})}
tabs.forEach(function(b){b.onclick=function(){show(b.dataset.kind)}});
function msg(t,c){var m=document.getElementById('msg');m.textContent=t;m.className=c}
function v(id){return document.getElementById(id).value.trim()}
document.getElementById('f').onsubmit=function(e){e.preventDefault();
var gf=document.getElementById('efile').files[0];
if(kind==='epg'&&gf){var fb=document.getElementById('send');fb.disabled=true;msg(labels.file,'');
fetch(location.pathname.replace(/\/$/,'')+'/epgfile?name='+encodeURIComponent(v('name')||gf.name.replace(/\.(xml|gz|xmltv)+$/i,'')),{method:'POST',headers:{'Content-Type':'application/octet-stream'},body:gf})
.then(function(r){return r.json()}).then(function(j){if(j.ok){msg(j.message,'ok');document.getElementById('efile').value='';document.getElementById('name').value=''}else msg(j.message,'bad')})
.catch(function(){msg(labels.unreachable,'bad')}).finally(function(){fb.disabled=false});return}
var p=new URLSearchParams();p.set('kind',kind);p.set('name',v('name'));if(editing)p.set('id',editing.id);
function on(id){p.set(id,el(id).checked?'1':'0')}
if(kind!=='epg')['live','sports','guide','vod'].forEach(on);
if(kind==='m3u'){p.set('url',v('url'));p.set('epg',v('epg'));p.set('ua',v('ua'))}
else if(kind==='xtream'){p.set('server',v('server'));p.set('user',v('user'));p.set('ua',v('ua'));p.set('backup',v('backup'));p.set('pass',document.getElementById('pass').value);p.set('epg',v('epg'))}
else if(kind==='stalker'){['portal','mac','suser','serial','devid','devid2','sig','tz','lang'].forEach(function(id){p.set(id,v(id))});p.set('spass',document.getElementById('spass').value);p.set('epg',v('epg'))}
else{p.set('url',v('eurl'));p.set('ua',v('eua'))}
var b=document.getElementById('send');b.disabled=true;msg(labels.sending,'');
fetch(location.pathname.replace(/\/$/,'')+'/add',{method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded'},body:p.toString()})
.then(function(r){return r.json()}).then(function(j){
if(j.ok){msg(j.message,'ok');if(editing)editing.hidden.forEach(function(f){box(kind,f).value=''});else empty();setTimeout(load,1000)}
else msg(j.message,'bad')})
.catch(function(){msg(labels.unreachable,'bad')})
.finally(function(){b.disabled=false})};
load();
</script>
</body></html>"""
}
