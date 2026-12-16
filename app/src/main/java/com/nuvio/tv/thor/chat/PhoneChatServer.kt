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
<title>Watch Together chat</title>
<style>
:root{--bg:#0e1014;--card:#1a1d24;--text:#fff;--muted:#b4bac4;--gold:#f5c451}
*{box-sizing:border-box}html,body{margin:0;height:100%;background:var(--bg);color:var(--text);font:16px/1.4 -apple-system,system-ui,Segoe UI,Roboto,sans-serif}
header{display:flex;align-items:center;gap:10px;padding:14px 16px;border-bottom:1px solid #222}
header h1{font-size:18px;margin:0;flex:1}
button{font:inherit;border:0;border-radius:999px;padding:10px 16px;background:var(--card);color:var(--text)}
button.primary{background:var(--gold);color:#1a1300;font-weight:700}
#log{position:absolute;top:58px;bottom:76px;left:0;right:0;overflow-y:auto;padding:12px 16px;display:flex;flex-direction:column;gap:8px}
.msg{max-width:85%;padding:8px 12px;border-radius:16px;background:var(--card)}
.msg.mine{align-self:flex-end;background:#2a3142}
.msg b{display:block;font-size:13px}
#bar{position:fixed;left:0;right:0;bottom:0;display:flex;gap:8px;padding:12px 12px calc(12px + env(safe-area-inset-bottom));background:var(--bg);border-top:1px solid #222}
#text{flex:1;font:inherit;padding:12px 14px;border-radius:999px;border:1px solid #333;background:var(--card);color:var(--text)}
#quick{display:flex;gap:6px;padding:0 16px 8px}
#quick button{padding:6px 10px}
#sheet{position:fixed;inset:0;background:rgba(0,0,0,.6);display:none}
#sheet .panel{position:absolute;left:0;right:0;bottom:0;background:#14171d;border-radius:20px 20px 0 0;padding:18px 16px calc(18px + env(safe-area-inset-bottom));max-height:85%;overflow:auto}
.grid{display:grid;grid-template-columns:repeat(3,1fr);gap:6px;margin:8px 0 14px}
.grid button,.row button{padding:10px 6px;border-radius:12px}
.on{outline:2px solid var(--gold)}
.row{display:flex;gap:6px;flex-wrap:wrap;margin:8px 0 14px}
h3{margin:6px 0 0;font-size:14px;color:var(--muted);font-weight:600}
.empty{color:var(--muted);text-align:center;margin-top:30%}
</style></head><body>
<header><h1>Watch Together</h1><button id="opts">Chat on TV</button></header>
<div id="log"><div class="empty">Messages show up here and on the TV.</div></div>
<div id="bar"><input id="text" placeholder="Say something…" maxlength="280" autocomplete="off"><button class="primary" id="send">Send</button></div>
<div id="sheet"><div class="panel">
<h3>Where the chat sits on the TV</h3><div class="grid" id="pos"></div>
<h3>Nuvitars</h3><div class="row" id="av"></div>
<h3>Size</h3><div class="row" id="size"></div>
<h3>Messages stay</h3><div class="row" id="fade"></div>
<h3>Chat on the TV</h3><div class="row" id="en"></div>
<button class="primary" id="done" style="width:100%;margin-top:6px">Done</button>
</div></div>
<script>
const k=new URLSearchParams(location.search).get('k');let since=0,settings={},me='';const log=document.getElementById('log');
const q=(p,o)=>fetch(p+(p.includes('?')?'&':'?')+'k='+k,o).then(r=>r.json());
function esc(t){const d=document.createElement('div');d.textContent=t;return d.innerHTML}
function add(m){const e=log.querySelector('.empty');if(e)e.remove();const d=document.createElement('div');d.className='msg'+(m.mine?' mine':'');
d.innerHTML='<b style="color:'+m.color+'">'+esc(m.mine?'You':m.name)+'</b>'+esc(m.text);log.appendChild(d);log.scrollTop=log.scrollHeight}
async function poll(){try{const s=await q('/api/state?since='+since);settings=s.settings;me=s.me;
if(!s.inParty){log.innerHTML='<div class="empty">Join or start a Watch Together party on the TV to chat.</div>';since=0}
s.messages.forEach(m=>{add(m);since=Math.max(since,m.at)});render()}catch(e){}setTimeout(poll,1500)}
async function send(t){t=(t||'').trim();if(!t)return;document.getElementById('text').value='';await q('/api/send',{method:'POST',body:JSON.stringify({text:t})})}
document.getElementById('send').onclick=()=>send(document.getElementById('text').value);
document.getElementById('text').addEventListener('keydown',e=>{if(e.key==='Enter')send(e.target.value)});
const P=[['TopLeft','↖'],['Top','↑'],['TopRight','↗'],['Left','←'],['',''],['Right','→'],['BottomLeft','↙'],['Bottom','↓'],['BottomRight','↘']];
const AV=[['Beside','Beside messages'],['Row','Above the chat'],['Off','Names only']];
const SZ=[[0,'Small'],[1,'Medium'],[2,'Large']];const FD=[[6,'6 s'],[12,'12 s'],[30,'30 s'],[0,'Always']];const EN=[[true,'On'],[false,'Off']];
function opts(id,list,key){const el=document.getElementById(id);el.innerHTML='';list.forEach(([v,l])=>{const b=document.createElement('button');b.textContent=l;
if(v===''){b.style.visibility='hidden'}if(settings[key]===v)b.className='on';b.onclick=async()=>{const p={};p[key]=v;settings=await q('/api/settings',{method:'POST',body:JSON.stringify(p)});render()};el.appendChild(b)})}
function render(){opts('pos',P,'position');opts('av',AV,'avatars');opts('size',SZ,'size');opts('fade',FD,'fadeSeconds');opts('en',EN,'enabled')}
document.getElementById('opts').onclick=()=>{document.getElementById('sheet').style.display='block';render()};
document.getElementById('done').onclick=()=>document.getElementById('sheet').style.display='none';
poll();
</script></body></html>"""
}
