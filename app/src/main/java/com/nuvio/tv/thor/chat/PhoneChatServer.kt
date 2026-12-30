package com.nuvio.tv.thor.chat

import android.util.Log
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom
import java.util.concurrent.Executors
import org.json.JSONObject

/**
 * Small web pages this device serves on the home Wi-Fi, for typing on a phone what is awkward to type here: Daily
 * Dose's Gemini key and Anime's AniList sign-in. Scanning the QR code opens one; a secret key in its link keeps other
 * people on the network out. (Watch Party's chat is Nuvio Launcher's own.)
 */
object PhoneChatServer {
    private const val TAG = "PhoneChat"
    private var server: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool()
    val key: String = ByteArray(9).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

    @Synchronized
    fun start() {
        if (server != null) return
        pool.execute {
            try {
                val socket = ServerSocket(0)
                server = socket
                Log.i(TAG, "Phone chat on port ${socket.localPort}")
                while (!socket.isClosed) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    if (!client.inetAddress.isSiteLocalAddress && !client.inetAddress.isLoopbackAddress && !client.inetAddress.isLinkLocalAddress) {
                        runCatching { client.close() }
                        continue
                    }
                    pool.execute { handle(client) }
                }
            } catch (error: Throwable) {
                Log.w(TAG, "Phone chat server stopped", error)
                server = null
            }
        }
    }

    /** The link the QR code holds, or null when the TV isn't on Wi-Fi yet. */
    fun url(): String? {
        val port = server?.localPort ?: return null
        val ip = lanAddress() ?: return null
        return "http://$ip:$port/?k=$key"
    }

    private fun lanAddress(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && !it.name.startsWith("tun") }
            .sortedBy { if (it.name.startsWith("wlan")) 0 else if (it.name.startsWith("eth")) 1 else 2 }
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress
    }.getOrNull()

    private fun handle(socket: Socket) {
        socket.use { s ->
            s.soTimeout = 15_000
            val input = BufferedInputStream(s.getInputStream())
            val requestLine = readLine(input) ?: return
            var length = 0
            while (true) {
                val header = readLine(input) ?: break
                if (header.isEmpty()) break
                if (header.startsWith("Content-Length:", ignoreCase = true)) length = header.substringAfter(':').trim().toIntOrNull() ?: 0
            }
            val body = if (length in 1..16_384) ByteArray(length).also { buf ->
                var read = 0
                while (read < length) {
                    val n = input.read(buf, read, length - read)
                    if (n < 0) break
                    read += n
                }
            }.toString(Charsets.UTF_8) else ""
            val parts = requestLine.split(' ')
            val method = parts.getOrNull(0).orEmpty()
            val target = parts.getOrNull(1).orEmpty()
            val path = target.substringBefore('?')
            val query = target.substringAfter('?', "").split('&').filter { it.contains('=') }
                .associate { URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
            val out = s.getOutputStream()
            fun respond(code: Int, type: String, text: String) {
                val bytes = text.toByteArray(Charsets.UTF_8)
                out.write("HTTP/1.1 $code OK\r\nContent-Type: $type\r\nContent-Length: ${bytes.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n".toByteArray())
                out.write(bytes)
                out.flush()
            }
            fun respondBytes(type: String, bytes: ByteArray) {
                out.write("HTTP/1.1 200 OK\r\nContent-Type: $type\r\nContent-Length: ${bytes.size}\r\nCache-Control: max-age=86400\r\nConnection: close\r\n\r\n".toByteArray())
                out.write(bytes)
                out.flush()
            }
            if (query["k"] != key) {
                respond(403, "text/plain", "Scan the QR code on your TV to open the chat.")
                return
            }
            when {
                path == "/live" && method == "GET" -> respond(200, "text/html; charset=utf-8", LIVE_PAGE)
                path == "/api/live" -> respond(200, "application/json", liveJson().toString())
                path == "/api/live/add" && method == "POST" -> {
                    val j = runCatching { JSONObject(body) }.getOrDefault(JSONObject())
                    val ok = addFromPhone(j)
                    respond(200, "application/json", JSONObject().put("ok", ok).toString())
                }
                path == "/anime" && method == "GET" -> respond(200, "text/html; charset=utf-8", ANIME_PAGE)
                path == "/api/anime/token" && method == "POST" -> {
                    val token = runCatching { JSONObject(body).optString("token") }.getOrDefault("").trim()
                    com.nuvio.tv.thor.media.AnimeData.token = token.ifBlank { null }
                    respond(200, "application/json", JSONObject().put("ok", true).toString())
                }
                path == "/dose" && method == "GET" -> respond(200, "text/html; charset=utf-8", DOSE_PAGE)
                path == "/api/dose/key" && method == "POST" -> {
                    val k = runCatching { JSONObject(body).optString("key") }.getOrDefault("").trim()
                    val ok = k.isEmpty() || Regex("^[A-Za-z0-9._-]{20,200}$").matches(k)
                    if (ok) com.nuvio.tv.thor.dose.DoseData.aiKey = k.ifBlank { null }
                    respond(200, "application/json", JSONObject().put("ok", ok).toString())
                }
                else -> respond(404, "text/plain", "Not found")
            }
        }
    }

    // Nuvio Launcher Thor: Live TV is Nuvio Launcher's own (its playlists are added in its Live TV settings).
    private fun liveJson(): JSONObject = JSONObject().put("playlists", org.json.JSONArray()).put("epg", org.json.JSONArray()).put("status", "")

    @Suppress("UNUSED_PARAMETER")
    private fun addFromPhone(j: JSONObject): Boolean = false

    private val ANIME_PAGE = """<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Anime dub schedule</title>
<style>body{margin:0;background:#0e1014;color:#fff;font:16px/1.45 -apple-system,system-ui,sans-serif;padding:22px}
h1{font-size:21px;margin:0 0 8px}p{color:#b4bac4}ol{color:#b4bac4;padding-left:20px}a{color:#f5c451}
input{width:100%;box-sizing:border-box;font:inherit;padding:12px 14px;border-radius:12px;border:1px solid #333;background:#1a1d24;color:#fff;margin:10px 0}
button{font:inherit;border:0;border-radius:999px;padding:12px 18px;background:#f5c451;color:#1a1300;font-weight:700;width:100%}
#msg{margin-top:12px;color:#f5c451}</style></head><body>
<h1>English dub schedule</h1>
<p>Nuvio TV Thor gets the dub schedule from AnimeSchedule.net. If it asks for a key, add your own free one:</p>
<ol><li>Make a free account at <a href="https://animeschedule.net" target="_blank">animeschedule.net</a></li>
<li>Open your account settings, then the API tab, and create an app</li><li>Copy its <b>app token</b> and paste it here</li></ol>
<input id="t" placeholder="App token" autocomplete="off"><button id="s">Save to my TV</button><div id="msg"></div>
<script>
const k=new URLSearchParams(location.search).get('k');
document.getElementById('s').onclick=async()=>{const t=document.getElementById('t').value.trim();
const r=await fetch('/api/anime/token?k='+k,{method:'POST',body:JSON.stringify({token:t})}).then(r=>r.json()).catch(()=>({ok:false}));
document.getElementById('msg').textContent=r.ok?(t?'Saved. Open Anime on the TV again.':'Removed.'):'Couldn\'t reach the TV.'};
</script></body></html>"""

    private val DOSE_PAGE = """<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Your Daily Dose: AI rows</title>
<style>body{margin:0;background:#0e1014;color:#fff;font:16px/1.45 -apple-system,system-ui,sans-serif;padding:22px}
h1{font-size:21px;margin:0 0 8px}p{color:#b4bac4}ol{color:#b4bac4;padding-left:20px}a{color:#f5c451}
input{width:100%;box-sizing:border-box;font:inherit;padding:12px 14px;border-radius:12px;border:1px solid #333;background:#1a1d24;color:#fff;margin:10px 0}
button{font:inherit;border:0;border-radius:999px;padding:12px 18px;background:#f5c451;color:#1a1300;font-weight:700;width:100%;margin-top:6px}
button.quiet{background:#1a1d24;color:#fff}#msg{margin-top:12px;color:#f5c451}</style></head><body>
<h1>AI rows for Your Daily Dose</h1>
<p>Optional. With a free Gemini key, a few of each day's rows are invented by AI from a short summary of your taste. Your key stays on your TV.</p>
<ol><li>Open <a href="https://aistudio.google.com/app/apikey" target="_blank">aistudio.google.com/app/apikey</a> and create a key</li><li>Paste it here</li></ol>
<input id="t" placeholder="Gemini API key" autocomplete="off" autocapitalize="off" spellcheck="false"><button id="s">Save to my TV</button><button id="r" class="quiet">Remove the key</button><div id="msg"></div>
<script>
const k=new URLSearchParams(location.search).get('k');
async function send(key){const r=await fetch('/api/dose/key?k='+k,{method:'POST',body:JSON.stringify({key})}).then(r=>r.json()).catch(()=>({ok:false}));
document.getElementById('msg').textContent=r.ok?(key?'Saved. Press Done on the TV; today\'s rows will include AI picks.':'Removed. Daily Dose carries on without AI.'):(key?'That doesn\'t look like a key. Copy it again from AI Studio.':'Couldn\'t reach the TV.')}
document.getElementById('s').onclick=()=>send(document.getElementById('t').value.trim());
document.getElementById('r').onclick=()=>send('');
</script></body></html>"""

    private val LIVE_PAGE = """<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Live TV setup</title>
<style>
*{box-sizing:border-box}body{margin:0;background:#0e1014;color:#fff;font:16px/1.4 -apple-system,system-ui,Roboto,sans-serif;padding:18px}
h1{font-size:22px;margin:0 0 4px}p{color:#b4bac4;margin:0 0 16px}
label{display:block;font-size:13px;color:#b4bac4;margin:12px 0 4px}
input{width:100%;font:inherit;padding:12px;border-radius:12px;border:1px solid #333;background:#1a1d24;color:#fff}
.seg{display:flex;gap:8px;margin:8px 0}.seg button{flex:1}
button{font:inherit;border:0;border-radius:999px;padding:12px 16px;background:#1a1d24;color:#fff}
button.on,button.primary{background:#f5c451;color:#1a1300;font-weight:700}
#done{color:#5ad27c;margin-top:12px;min-height:1.4em}.list{margin-top:22px;color:#b4bac4;font-size:14px}
</style></head><body>
<h1>Live TV for your TV</h1><p>Add a playlist and its guide. It goes straight to Nuvio TV Thor.</p>
<div class="seg"><button id="m3u" class="on">M3U link</button><button id="xt">Xtream login</button></div>
<label>Name</label><input id="name" placeholder="My TV">
<div id="m3uf"><label>Playlist link (M3U)</label><input id="url" placeholder="http://…" autocapitalize="off" autocorrect="off"></div>
<div id="xtf" style="display:none"><label>Server</label><input id="server" placeholder="http://server:port" autocapitalize="off" autocorrect="off">
<label>Username</label><input id="user" autocapitalize="off" autocorrect="off"><label>Password</label><input id="pass" type="password"></div>
<label>Guide link (XMLTV, optional)</label><input id="epg" placeholder="http://…/epg.xml" autocapitalize="off" autocorrect="off">
<button class="primary" id="add" style="width:100%;margin-top:18px">Add to the TV</button>
<div id="done"></div><div class="list" id="list"></div>
<script>
const k=new URLSearchParams(location.search).get('k');let type='m3u';const $=id=>document.getElementById(id);
$('m3u').onclick=()=>{type='m3u';$('m3u').className='on';$('xt').className='';$('m3uf').style.display='';$('xtf').style.display='none'};
$('xt').onclick=()=>{type='xtream';$('xt').className='on';$('m3u').className='';$('xtf').style.display='';$('m3uf').style.display='none'};
async function list(){const r=await fetch('/api/live?k='+k).then(r=>r.json());$('list').innerHTML='<b>On the TV</b><br>'+(r.playlists.map(p=>p.name+' ('+p.kind+')').join('<br>')||'No playlists yet')+(r.epg.length?'<br>'+r.epg.length+' guide link(s)':'')+'<br>'+r.status}
$('add').onclick=async()=>{const body={type,name:$('name').value,url:$('url').value,server:$('server').value,username:$('user').value,password:$('pass').value,epg:$('epg').value};
const r=await fetch('/api/live/add?k='+k,{method:'POST',body:JSON.stringify(body)}).then(r=>r.json());$('done').textContent=r.ok?'Added. The TV is loading your channels.':'Check the link or login.';setTimeout(list,1500)};
list();setInterval(list,5000);
</script></body></html>"""

    private fun readLine(input: InputStream): String? {
        val bytes = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) return if (bytes.size() == 0) null else bytes.toString("UTF-8")
            if (b == '\n'.code) return bytes.toString("UTF-8").trimEnd('\r')
            if (bytes.size() > 8192) return null
            bytes.write(b)
        }
    }

}
