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
 * The phone side of the Watch Together chat: a small web page the TV serves on the home Wi-Fi. Scanning the QR code
 * on the TV opens it; it shows the chat, lets you type, and has the chat's on-screen settings. A secret key in the
 * QR code's link keeps other people on the network out.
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
                path == "/" && method == "GET" -> respond(200, "text/html; charset=utf-8", PAGE)
                path == "/live" && method == "GET" -> respond(200, "text/html; charset=utf-8", LIVE_PAGE)
                path == "/api/live" -> respond(200, "application/json", liveJson().toString())
                path == "/api/live/add" && method == "POST" -> {
                    val j = runCatching { JSONObject(body) }.getOrDefault(JSONObject())
                    val ok = addFromPhone(j)
                    respond(200, "application/json", JSONObject().put("ok", ok).toString())
                }
                path == "/api/room" -> respond(200, "application/json", PartyChat.roomJson().toString())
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
                path.startsWith("/nuvitar/") && method == "GET" -> {
                    // The Nuvitar models (and their catalog), straight from the app's assets.
                    val file = path.removePrefix("/nuvitar/")
                    val ok = file == "catalog.json" || Regex("^(Male|Female)/[A-Za-z0-9_]+\\.glb$").matches(file) || Regex("^stages/[a-z]+\\.jpg$").matches(file)
                    val bytes = if (ok) runCatching { PartyChat.assets()?.open("thor_avatar/$file")?.use { it.readBytes() } }.getOrNull() else null
                    if (bytes == null) respond(404, "text/plain", "Not found")
                    else respondBytes(when { file.endsWith(".json") -> "application/json"; file.endsWith(".jpg") -> "image/jpeg"; else -> "model/gltf-binary" }, bytes)
                }
                path == "/api/state" -> respond(200, "application/json", PartyChat.stateJson(query["since"]?.toLongOrNull() ?: 0L).toString())
                path == "/api/send" && method == "POST" -> {
                    val text = runCatching { JSONObject(body).optString("text") }.getOrDefault("")
                    val ok = PartyChat.post(text, via = "phone")
                    respond(200, "application/json", JSONObject().put("ok", ok).toString())
                }
                path == "/api/settings" && method == "POST" -> {
                    runCatching { PartyChat.applyJson(JSONObject(body)) }
                    respond(200, "application/json", PartyChat.settings.value.toJson().toString())
                }
                else -> respond(404, "text/plain", "Not found")
            }
        }
    }

    private fun liveJson(): JSONObject {
        val setup = com.nuvio.tv.thor.live.LiveRepository.setup.value
        return JSONObject()
            .put("playlists", org.json.JSONArray(setup.playlists.map { JSONObject().put("name", it.name).put("kind", if (it.isXtream) "Xtream" else "M3U") }))
            .put("epg", org.json.JSONArray(setup.epgUrls))
            .put("status", com.nuvio.tv.thor.live.LiveRepository.status.value)
    }

    private fun addFromPhone(j: JSONObject): Boolean {
        val epg = j.optString("epg").trim()
        if (epg.startsWith("http")) com.nuvio.tv.thor.live.LiveRepository.addEpg(epg)
        val name = j.optString("name").trim()
        return when (j.optString("type")) {
            "xtream" -> {
                val server = j.optString("server").trim()
                if (server.isBlank() || j.optString("username").isBlank()) return epg.startsWith("http")
                com.nuvio.tv.thor.live.LiveRepository.addPlaylist(
                    com.nuvio.tv.thor.live.LivePlaylist(
                        id = "x" + System.currentTimeMillis().toString(36), name = name.ifBlank { server.substringAfter("://").substringBefore('/') },
                        server = server.trimEnd('/'), username = j.optString("username").trim(), password = j.optString("password"),
                    ),
                )
                true
            }
            else -> {
                val url = j.optString("url").trim()
                if (!url.startsWith("http")) return epg.startsWith("http")
                com.nuvio.tv.thor.live.LiveRepository.addPlaylist(
                    com.nuvio.tv.thor.live.LivePlaylist(id = "m" + System.currentTimeMillis().toString(36), name = name.ifBlank { "Playlist" }, url = url),
                )
                true
            }
        }
    }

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

    private val PAGE = """<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
<title>Watch Together</title>
<style>
:root{--bg:#0e1014;--card:#1a1d24;--text:#fff;--muted:#b4bac4;--gold:#f5c451}
*{box-sizing:border-box}html,body{margin:0;height:100%;background:var(--bg);color:var(--text);font:16px/1.4 -apple-system,system-ui,Segoe UI,Roboto,sans-serif;overflow:hidden}
header{display:flex;align-items:center;gap:8px;padding:12px 14px;border-bottom:1px solid #222;height:58px}
header h1{font-size:17px;margin:0;flex:1;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
button{font:inherit;border:0;border-radius:999px;padding:9px 14px;background:var(--card);color:var(--text)}
button.primary{background:var(--gold);color:#1a1300;font-weight:700}
.tabs{display:flex;background:var(--card);border-radius:999px;padding:3px}
.tabs button{padding:7px 12px;background:transparent;font-size:14px;font-weight:600}
.tabs button.sel{background:var(--gold);color:#1a1300}
main{position:absolute;top:58px;bottom:var(--barh,118px);left:0;right:0}
#room,#log{position:absolute;inset:0}
#room{background:#eef2f6 center bottom/cover no-repeat}
#room.light .tag b{color:#15181f}#room.light .tag span{color:#4a5260}#room.light #note{color:#4a5260}#room.light .person{color:#15181f}
#stageBtn{position:absolute;right:10px;top:10px;z-index:2;background:rgba(0,0,0,.45);color:#fff;font-size:13px;padding:7px 12px;backdrop-filter:blur(6px)}
#stages{position:fixed;inset:0;background:rgba(0,0,0,.6);display:none;z-index:6}
#stages .panel{position:absolute;left:0;right:0;bottom:0;background:#14171d;border-radius:20px 20px 0 0;padding:16px 14px calc(16px + env(safe-area-inset-bottom));max-height:80%;overflow:auto}
.sgrid{display:grid;grid-template-columns:repeat(3,1fr);gap:10px;margin-top:10px}
.sgrid button{padding:0;border-radius:12px;overflow:hidden;background:#000;display:block;position:relative;aspect-ratio:16/10;border:3px solid transparent;background-size:cover;background-position:center bottom}
.sgrid button.on{border-color:var(--gold)}
.sgrid span{position:absolute;left:0;right:0;bottom:0;font-size:11px;padding:3px 4px;background:linear-gradient(transparent,rgba(0,0,0,.75));color:#fff;text-align:left}
#stage{position:absolute;inset:0;width:100%;height:100%;display:block}
#tags,#bubbles{position:absolute;inset:0;pointer-events:none}
.tag{position:absolute;transform:translate(-50%,0);text-align:center;white-space:nowrap}
.tag b{display:block;font-size:14px}.tag span{font-size:11px;color:var(--muted)}
.bub{position:absolute;transform:translate(-50%,-100%);background:#fff;color:#111;border-radius:16px;padding:6px 11px;max-width:42vw;font-size:14px;text-align:center;box-shadow:0 4px 14px rgba(0,0,0,.4);animation:pop .18s ease-out}
.bub.big{font-size:26px;padding:4px 10px}
@keyframes pop{from{transform:translate(-50%,-100%) scale(.6);opacity:0}to{transform:translate(-50%,-100%) scale(1);opacity:1}}
#people{position:absolute;left:0;right:0;bottom:0;display:flex;gap:10px;padding:8px 12px;overflow-x:auto}
.person{width:64px;text-align:center;font-size:11px;flex:none}
.face{width:48px;height:48px;border-radius:50%;margin:0 auto 3px;display:flex;align-items:center;justify-content:center;font-weight:700;font-size:20px;background-size:cover;background-position:center;border:3px solid transparent}
.face.talk{border-color:var(--gold)}
#note{position:absolute;inset:0;display:flex;align-items:center;justify-content:center;text-align:center;color:var(--muted);padding:30px}
#log{overflow-y:auto;padding:12px 16px;display:none;flex-direction:column;gap:8px}
.msg{max-width:85%;padding:8px 12px;border-radius:16px;background:var(--card)}
.msg.mine{align-self:flex-end;background:#2a3142}
.msg b{display:block;font-size:13px}
#bottom{position:fixed;left:0;right:0;bottom:0;background:var(--bg);border-top:1px solid #222;padding:8px 12px calc(10px + env(safe-area-inset-bottom))}
#react{display:flex;gap:6px;margin-bottom:8px}#react button{flex:1;padding:6px 0;font-size:20px;border-radius:12px}
#bar{display:flex;gap:8px}
#text{flex:1;font:inherit;padding:11px 14px;border-radius:999px;border:1px solid #333;background:var(--card);color:var(--text);min-width:0}
#sheet{position:fixed;inset:0;background:rgba(0,0,0,.6);display:none;z-index:5}
#sheet .panel{position:absolute;left:0;right:0;bottom:0;background:#14171d;border-radius:20px 20px 0 0;padding:18px 16px calc(18px + env(safe-area-inset-bottom));max-height:85%;overflow:auto}
.grid{display:grid;grid-template-columns:repeat(3,1fr);gap:6px;margin:8px 0 14px}
.grid button,.row button{padding:10px 6px;border-radius:12px}
.on{outline:2px solid var(--gold)}
.row{display:flex;gap:6px;flex-wrap:wrap;margin:8px 0 14px}
h3{margin:6px 0 0;font-size:14px;color:var(--muted);font-weight:600}
.empty{color:var(--muted);text-align:center;margin-top:30%}
</style>
<script type="importmap">{"imports":{"three":"https://cdn.jsdelivr.net/npm/three@0.170.0/build/three.module.js","three/addons/":"https://cdn.jsdelivr.net/npm/three@0.170.0/examples/jsm/"}}</script>
</head><body>
<header><h1 id="title">Watch Together</h1><div class="tabs"><button id="tRoom" class="sel">Room</button><button id="tChat">Chat</button></div><button id="opts" aria-label="TV chat settings">⚙︎</button></header>
<main>
<div id="room"><button id="stageBtn">Stage ▾</button><canvas id="stage"></canvas><div id="tags"></div><div id="bubbles"></div><div id="people"></div><div id="note"></div></div>
<div id="log"><div class="empty">Messages show up here and on the TV.</div></div>
</main>
<div id="bottom"><div id="react"></div><div id="bar"><input id="text" placeholder="Say something to the room" maxlength="280" autocomplete="off"><button class="primary" id="send">Send</button></div></div>
<div id="stages"><div class="panel"><h3>Stage</h3><div class="sgrid" id="sgrid"></div><button class="primary" id="sdone" style="width:100%;margin-top:12px">Done</button></div></div>
<div id="sheet"><div class="panel">
<h3>Where the chat sits on the TV</h3><div class="grid" id="pos"></div>
<h3>Nuvitars on the TV</h3><div class="row" id="av"></div>
<h3>Size</h3><div class="row" id="size"></div>
<h3>Messages stay</h3><div class="row" id="fade"></div>
<h3>Chat on the TV</h3><div class="row" id="en"></div>
<button class="primary" id="done" style="width:100%;margin-top:6px">Done</button>
</div></div>
<script>
const k=new URLSearchParams(location.search).get('k');let since=0,settings={},me='',room={members:[]};
const el=id=>document.getElementById(id);const log=el('log');
const q=(p,o)=>fetch(p+(p.includes('?')?'&':'?')+'k='+k,o).then(r=>r.json());
function esc(t){const d=document.createElement('div');d.textContent=t;return d.innerHTML}
const talk={};// member id -> {text, at}
window.nuvitar={onMessage:()=>{}};
function add(m,fresh){const e=log.querySelector('.empty');if(e)e.remove();const d=document.createElement('div');d.className='msg'+(m.mine?' mine':'');
d.innerHTML='<b style="color:'+m.color+'">'+esc(m.mine?'You':m.name)+'</b>'+esc(m.text);log.appendChild(d);log.scrollTop=log.scrollHeight;
if(fresh){talk[m.member]={text:m.text,at:Date.now()};window.nuvitar.onMessage(m)}}
let first=true;
async function poll(){try{const s=await q('/api/state?since='+since);settings=s.settings;me=s.me;
if(!s.inParty){log.innerHTML='<div class="empty">Join or start a Watch Together party on the TV to chat.</div>';since=0}
s.messages.forEach(m=>{add(m,!first);since=Math.max(since,m.at)});first=false;render()}catch(e){}setTimeout(poll,1500)}
async function pollRoom(){try{room=await q('/api/room');el('title').textContent=room.title||'Watch Together';drawPeople();if(typeof markStages==='function')markStages();window.nuvitar.onRoom&&window.nuvitar.onRoom(room)}catch(e){}setTimeout(pollRoom,4000)}
async function send(t){t=(t||'').trim();if(!t)return;el('text').value='';await q('/api/send',{method:'POST',body:JSON.stringify({text:t})})}
el('send').onclick=()=>send(el('text').value);
el('text').addEventListener('keydown',e=>{if(e.key==='Enter')send(e.target.value)});
['👍','😂','😮','🔥','👏','😭'].forEach(r=>{const b=document.createElement('button');b.textContent=r;b.onclick=()=>send(r);el('react').appendChild(b)});
function tab(chat){el('tRoom').className=chat?'':'sel';el('tChat').className=chat?'sel':'';el('room').style.display=chat?'none':'block';log.style.display=chat?'flex':'none';el('react').style.display=chat?'none':'flex';
document.documentElement.style.setProperty('--barh',el('bottom').offsetHeight+'px');if(chat)log.scrollTop=log.scrollHeight}
el('tRoom').onclick=()=>tab(false);el('tChat').onclick=()=>tab(true);
const ST={Ready:'Watching',Loading:'Loading…',Buffering:'Buffering…',Behind:'Catching up',Browsing:'Browsing'};
window.statusOf=m=>[m.level?'Lv '+m.level:'',m.title||'',ST[m.status]||''].filter(Boolean).join(' · ');
let shown3d=new Set();
function drawPeople(){const box=el('people');box.innerHTML='';const n=el('note');
if(!room.inParty){n.textContent='Join or start a Watch Together party on the TV. Everyone in it shows up here.';return}
const without=room.members.filter(m=>!(m.body&&shown3d.has(m.id)));
n.textContent='';
without.forEach(m=>{const t=talk[m.id];const talking=t&&Date.now()-t.at<7000;const d=document.createElement('div');d.className='person';
const f=document.createElement('div');f.className='face'+(talking?' talk':'');f.style.background=m.color;if(m.photo)f.style.backgroundImage='url('+JSON.stringify(m.photo)+')';else f.textContent=(m.name||'?').charAt(0).toUpperCase();
d.appendChild(f);d.insertAdjacentHTML('beforeend','<div>'+esc(m.mine?'You':m.name)+'</div>'+(talking?'<div style="color:var(--gold)">'+esc(t.text)+'</div>':'<div style="color:var(--muted)">'+esc(statusOf(m))+'</div>'));box.appendChild(d)})}
window.setShown3d=s=>{shown3d=s;drawPeople()};
const P=[['TopLeft','↖'],['Top','↑'],['TopRight','↗'],['Left','←'],['',''],['Right','→'],['BottomLeft','↙'],['Bottom','↓'],['BottomRight','↘']];
const AV=[['Beside','Beside messages'],['Row','Above the chat'],['Off','Names only']];
const SZ=[[0,'Small'],[1,'Medium'],[2,'Large']];const FD=[[6,'6 s'],[12,'12 s'],[30,'30 s'],[0,'Always']];const EN=[[true,'On'],[false,'Off']];
function opts(id,list,key){const e=el(id);e.innerHTML='';list.forEach(([v,l])=>{const b=document.createElement('button');b.textContent=l;
if(v===''){b.style.visibility='hidden'}if(settings[key]===v)b.className='on';b.onclick=async()=>{const p={};p[key]=v;settings=await q('/api/settings',{method:'POST',body:JSON.stringify(p)});render()};e.appendChild(b)})}
function render(){opts('pos',P,'position');opts('av',AV,'avatars');opts('size',SZ,'size');opts('fade',FD,'fadeSeconds');opts('en',EN,'enabled')}
el('opts').onclick=()=>{el('sheet').style.display='block';render()};
el('done').onclick=()=>el('sheet').style.display='none';
const STAGES=[['white','White Stage',1],['theater','Movie Theater',0],['rooftop','Rooftop at Night',0],['beach','Sunset Beach',0],['arcade','Neon Arcade',0],['livingroom','Living Room',0],['space','Deep Space',0],['campfire','Campfire',0],['snow','Snow Day',1],['holiday','Holiday Lights',0],['midnight','Midnight',0],['sky','Sky',1],['mint','Mint',1],['peach','Peach',1],['lavender','Lavender',1],['rose','Rose',1],['gold','Gold',1]];
let stageId='white';try{stageId=localStorage.getItem('nuvitarStage')||'white'}catch(e){}
const REWARD_STAGES=['holiday','snow','space','arcade','campfire','rooftop','beach','gold'];
const stageLocked=id=>REWARD_STAGES.includes(id)&&room&&room.unlocked&&!room.unlocked.includes('stage:'+id);
function setStage(id){if(stageLocked(id))return;const st=STAGES.find(x=>x[0]===id)||STAGES[0];stageId=st[0];try{localStorage.setItem('nuvitarStage',stageId)}catch(e){}
  el('room').style.backgroundImage='url(/nuvitar/stages/'+stageId+'.jpg?k='+k+')';el('room').classList.toggle('light',!!st[2]);el('stageBtn').textContent='Stage · '+st[1]+' ▾';
  markStages()}
function markStages(){[...el('sgrid').children].forEach(b=>{b.classList.toggle('on',b.dataset.id===stageId);const l=stageLocked(b.dataset.id);b.style.opacity=l?0.45:1;b.querySelector('span').textContent=(l?'🔒 ':'')+b.dataset.label})}
STAGES.forEach(([id,label])=>{const b=document.createElement('button');b.dataset.id=id;b.dataset.label=label;b.style.backgroundImage='url(/nuvitar/stages/'+id+'.jpg?k='+k+')';b.innerHTML='<span>'+label+'</span>';b.onclick=()=>setStage(id);el('sgrid').appendChild(b)});
el('stageBtn').onclick=()=>{el('stages').style.display='block'};el('sdone').onclick=()=>{el('stages').style.display='none'};
setStage(stageId);
tab(false);poll();pollRoom();
</script>
<script type="module">
import * as THREE from 'three';
import {GLTFLoader} from 'three/addons/loaders/GLTFLoader.js';
import * as SkeletonUtils from 'three/addons/utils/SkeletonUtils.js';
const k=new URLSearchParams(location.search).get('k');
const canvas=document.getElementById('stage');
const renderer=new THREE.WebGLRenderer({canvas,antialias:true,alpha:true});
renderer.setPixelRatio(Math.min(devicePixelRatio,2));
renderer.toneMapping=THREE.NeutralToneMapping;
const scene=new THREE.Scene();
scene.add(new THREE.HemisphereLight(0xffffff,0x8090a0,1.9));
const sun=new THREE.DirectionalLight(0xfff6ea,2.0);sun.position.set(-2,4,4);scene.add(sun);
const rim=new THREE.DirectionalLight(0xcfe3ff,1.6);rim.position.set(2.5,3,-3);scene.add(rim);
const fill=new THREE.DirectionalLight(0xffffff,0.6);fill.position.set(3,1,3);scene.add(fill);
// Nuvitar proportions (Option D): big head, shorter legs.
const HEAD=1.7,LEGS=0.82;
const camera=new THREE.PerspectiveCamera(26,1,0.05,60);
const catalog=await fetch('/nuvitar/catalog.json?v=d&k='+k).then(r=>r.json());
const loader=new GLTFLoader();const files={};
const file=id=>files[id]||(files[id]=loader.loadAsync('/nuvitar/'+id+'.glb?v=d&k='+k));
const HAIR=new Set(['Hair','Hair_Black','Hair_Blond','Hair_Brown','Hair_White','Moustache']);
const SLOTS=['head','body','legs','feet'];
function shade(hex,f){const c=new THREE.Color(hex);c.multiplyScalar(f);return c}
async function build(look){
  const group=new THREE.Group();const mixers=[];const actions={};const bones=[];
  for(const slot of SLOTS){
    const id=look[slot];const outfit=catalog[id];if(!outfit||!outfit.parts[slot])continue;
    const part=outfit.parts[slot];const keep=part.node;const extra=slot==='head'?part.face:slot==='body'?part.shadow:null;
    const gltf=await file(id);const piece=SkeletonUtils.clone(gltf.scene);
    piece.traverse(o=>{
      if(!o.isMesh)return;
      let p=o,kept=false;while(p){if(p.name===keep||(extra&&p.name===extra)){kept=true;break}p=p.parent}
      o.visible=kept;o.frustumCulled=false;if(!kept)return;
      const mats=Array.isArray(o.material)?o.material:[o.material];
      const out=mats.map(m=>{const c=m.clone();const n=m.name;let hex=null;
        if(n==='Iris')hex=look.eyes;else if(['Eye_White','Pupil','Eye_Shine','Mouth','Shadow'].includes(n))return c;
        else if(n==='Skin')hex=look.skin;else if(n==='Skin_Darker'){c.color.copy(shade(look.skin,0.86));return c}
        else if(HAIR.has(n))hex=look.hair;else if(n==='Eye')hex=look.eyes;else if(n==='Eyebrows')hex=look.brows;
        else if(look.colors&&look.colors[slot+':'+n])hex=look.colors[slot+':'+n];
        if(hex)c.color.set(hex);return c});
      o.material=Array.isArray(o.material)?out:out[0];
    });
    group.add(piece);
    piece.traverse(o=>{if(!o.isBone)return;if(o.name==='Head')bones.push([o,HEAD,HEAD,HEAD]);else if(/^(UpperLeg|LowerLeg)/.test(o.name))bones.push([o,1,LEGS,1])});
    const mixer=new THREE.AnimationMixer(piece);mixers.push(mixer);
    gltf.animations.forEach(clip=>{(actions[clip.name]=actions[clip.name]||[]).push(mixer.clipAction(clip))});
  }
  return {group,mixers,actions,bones};
}
const rigs=new Map();// member id -> {key, rig, x}
let order=[];
function play(r,name,once){
  const list=r.actions[name]||r.actions['Idle_Neutral']||r.actions['Idle'];if(!list)return;
    Object.values(r.actions).flat().forEach(a=>{if(!list.includes(a))a.fadeOut(0.25)});
  list.forEach(a=>{a.reset();a.setLoop(once?THREE.LoopOnce:THREE.LoopRepeat);a.clampWhenFinished=false;a.fadeIn(0.25).play()});
  if(once){const d=list[0].getClip().duration;clearTimeout(r.back);r.back=setTimeout(()=>play(r,'Idle_Neutral',false),d*1000-150)}
}
async function sync(room){
  if(!room.inParty){for(const [id,e] of rigs){scene.remove(e.rig.group)}rigs.clear();order=[];window.setShown3d(new Set());return}
  const want=room.members.filter(m=>m.body&&catalog[m.body.body]);
  for(const [id,e] of rigs){if(!want.some(m=>m.id===id)){scene.remove(e.rig.group);rigs.delete(id)}}
  for(const m of want){
    const key=JSON.stringify(m.body);const have=rigs.get(m.id);
    if(have&&have.key===key)continue;
    const rig=await build(m.body);
    if(have)scene.remove(have.rig.group);
    scene.add(rig.group);rigs.set(m.id,{key,rig,m});play(rig,'Idle_Neutral',false);
    if(!have)setTimeout(()=>play(rig,'Wave',true),300);
  }
  for(const m of want){const e=rigs.get(m.id);if(e)e.m=m}
  order=want.map(m=>m.id).filter(id=>rigs.has(id));
  layout();window.setShown3d(new Set(order));
}
let spacing=1;
function layout(){
  const w=canvas.clientWidth,h=canvas.clientHeight;if(!w||!h)return;
  renderer.setSize(w,h,false);camera.aspect=w/h;
  const n=Math.max(order.length,1),vh=2.3;spacing=Math.max(vh*camera.aspect/n,0.95);
  order.forEach((id,i)=>{rigs.get(id).rig.group.position.x=-(n-1)*spacing/2+i*spacing});
  const t=Math.tan(THREE.MathUtils.degToRad(13));const width=n*spacing+0.1;
  const dist=Math.max((vh/2)/t,(width/2)/(t*camera.aspect))+0.3;
  camera.position.set(0,1.08,dist);camera.lookAt(0,1.04,0);camera.updateProjectionMatrix();
}
addEventListener('resize',layout);new ResizeObserver(layout).observe(canvas);
window.nuvitar.onRoom=r=>{sync(r).catch(e=>console.warn(e))};
window.nuvitar.onMessage=m=>{const e=rigs.get(m.member);if(!e)return;
  const short=[...m.text].length<=3&&!/[a-z0-9]/i.test(m.text);play(e.rig,short?'Interact':'Wave',true)};
const tags=document.getElementById('tags'),bubbles=document.getElementById('bubbles');
const v=new THREE.Vector3();const clock=new THREE.Clock();
function screen(x,y){v.set(x,y,0).project(camera);return [(v.x+1)/2*canvas.clientWidth,(1-v.y)/2*canvas.clientHeight]}
let lastHtml='';
function frame(){
  requestAnimationFrame(frame);
  const dt=clock.getDelta();for(const e of rigs.values()){e.rig.mixers.forEach(mx=>mx.update(dt));e.rig.bones.forEach(([b,x,y,z])=>b.scale.set(x,y,z))}
  renderer.render(scene,camera);
  let t='',b='';const now=Date.now();
  order.forEach(id=>{const e=rigs.get(id);if(!e)return;const x=e.rig.group.position.x;const m=e.m;
    const [fx,fy]=screen(x,-0.02);t+='<div class="tag" style="left:'+fx+'px;top:'+Math.min(fy,canvas.clientHeight-40)+'px"><b>'+(room.host===id?'👑 ':'')+escapeHtml(m.mine?'You':m.name)+'</b><span>'+escapeHtml(statusOf(m))+'</span></div>';
    const s=talk[id];if(s&&now-s.at<7000){const [bx,by]=screen(x,2.12);const big=[...s.text].length<=3;
      b+='<div class="bub'+(big?' big':'')+'" style="left:'+bx+'px;top:'+Math.max(by,40)+'px">'+escapeHtml(s.text)+'</div>'}});
  if(t+b!==lastHtml){tags.innerHTML=t;bubbles.innerHTML=b;lastHtml=t+b}
}
function escapeHtml(s){const d=document.createElement('div');d.textContent=s;return d.innerHTML}
layout();frame();
if(room&&room.inParty)sync(room).catch(()=>{});
</script></body></html>"""
}
