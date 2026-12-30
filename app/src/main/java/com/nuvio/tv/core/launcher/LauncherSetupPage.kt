package com.nuvio.tv.core.launcher

/**
 * The page the TV serves to a phone on the same Wi-Fi, in the look of the TV's first-run screen. All it needs the phone
 * for is the Nuvio sign-in, on Nuvio's own page, so no password is ever typed here. A TV with Wireless debugging that
 * isn't paired yet needs its code typed first: that comes before the sign-in, because nothing can bring the phone back
 * from Nuvio's page. The TV's own setup starts by itself meanwhile ([PhonePairingSession.startWhenReady]) and shows its
 * steps, problems and retry on the TV (SetupProgressPage).
 * The page polls the TV's status, so each step moves on by itself. A phone can't run ADB, so the TV runs
 * the commands on itself (see [LocalAdbSetup]). "More options" has Run setup again and the commands for a computer; the
 * other launcher tools are on the TV, in Settings → Launcher → Advanced Launcher Options.
 */
internal object LauncherSetupPage {

    fun html(appName: String, sections: List<SetupSection>): String {
        val reference = buildString {
            sections.forEach { section ->
                append("<h4>").append(esc(section.title)).append("</h4>")
                section.warning?.let { append("<p class=\"warn\">").append(esc(it)).append("</p>") }
                section.commands.forEach { c ->
                    append("<div class=\"cmd\"><b>").append(esc(c.title)).append("</b>")
                    append("<pre>").append(esc(c.command)).append("</pre>")
                    append("<button type=\"button\" class=\"copy\" onclick=\"copyCmd(this)\">Copy</button></div>")
                }
            }
        }
        return TEMPLATE
            .replace("%%TITLE%%", esc(appName))
            .replace("%%REFERENCE%%", reference)
    }

    internal fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private const val TEMPLATE = """<!doctype html><html><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><title>%%TITLE%% setup</title>
<style>
*{box-sizing:border-box}html{background:#09080d}
body{margin:0;font-family:-apple-system,Roboto,Inter,sans-serif;color:#f2eefa;background:radial-gradient(130% 60% at 50% -10%,#3a1a6e 0%,#150c25 50%,#09080d 100%) fixed;-webkit-tap-highlight-color:transparent}
.wrap{max-width:440px;min-height:100vh;min-height:100dvh;margin:0 auto;padding:28px 24px 24px;display:flex;flex-direction:column}
.brand{display:block;width:150px;height:auto;font-weight:800;font-size:17px}
.page{padding:36px 0 28px}
.ico{margin:0 0 16px}
.ico svg{display:block;width:34px;height:34px;fill:none;stroke:#f2eefa;stroke-width:1.7;stroke-linecap:round;stroke-linejoin:round}
h1{font-size:28px;line-height:1.2;margin:0 0 12px;font-weight:700;text-wrap:balance}
p{color:#c4bcd6;font-size:16px;line-height:1.5;margin:0 0 20px}
#doneMsg{white-space:pre-line}#debugTitle{text-transform:capitalize}
.small{font-size:13.5px;color:#a99fc0}.warn{color:#f3c579;font-size:13px}
button,a{font:inherit;border:0;cursor:pointer;text-decoration:none}
.primary{display:block;width:100%;padding:16px;border-radius:30px;font-size:17px;font-weight:700;color:#150c25;background:#fff;margin:0;text-align:center}
.primary.off{opacity:.45;pointer-events:none}
.quiet{width:100%;padding:16px;background:none;color:#b9b0cd;font-size:16px;font-weight:600;margin:4px 0 0}
.wait{display:flex;gap:12px;align-items:center;color:#c4bcd6;font-size:15px}
.spin{width:16px;height:16px;border:2px solid rgba(255,255,255,.2);border-top-color:#f2eefa;border-radius:50%;animation:s 1s linear infinite;flex:none}@keyframes s{to{transform:rotate(360deg)}}
.steps{display:flex;flex-direction:column;gap:20px;margin:4px 0 24px}
.step{display:flex;gap:14px;align-items:flex-start;opacity:.5}
.step .ic{width:24px;height:24px;border-radius:50%;border:2px solid rgba(255,255,255,.25);flex:none;display:flex;align-items:center;justify-content:center}
.step b{display:block;font-size:16px;font-weight:600;line-height:24px}.step span{display:block;font-size:14px;color:#b9b0cd;margin-top:2px;line-height:1.45}
.step.ok{opacity:1}.step.ok .ic{border:0;background:#f2eefa}
.step.ok .ic:after{content:'';width:9px;height:5px;border-left:2px solid #150c25;border-bottom:2px solid #150c25;transform:rotate(-45deg) translate(1px,-1px)}
.step.no{opacity:1}.step.no .ic{border:0;color:#f3c579;font-size:22px}.step.no .ic:after{content:'\26A0'}
#code{font-size:32px;letter-spacing:12px;text-indent:12px;text-align:center;width:100%;padding:14px 0;border-radius:20px;border:1px solid rgba(255,255,255,.15);background:rgba(255,255,255,.06);color:#fff;font-family:inherit}
.err{color:#ff9a90;font-size:14px;line-height:1.4;min-height:20px;margin:10px 0}
details{margin-top:auto;border-top:1px solid rgba(255,255,255,.08);padding-top:16px}summary{font-size:15px;color:#b9b0cd;cursor:pointer;font-weight:600}
details details{margin-top:14px}
.tips{margin:0 0 24px;padding-left:20px;color:#c4bcd6;font-size:15px;line-height:1.5}.tips li{margin:0 0 10px}
h4{font-size:12px;letter-spacing:.12em;text-transform:uppercase;color:#a99fc0;margin:22px 0 8px;font-weight:700}
.cmd{background:rgba(0,0,0,.3);border-radius:12px;padding:12px;margin:8px 0}.cmd b{font-size:13px}
pre{background:rgba(0,0,0,.4);border-radius:8px;padding:8px;margin:6px 0;font-size:12px;white-space:pre-wrap;word-break:break-all;color:#d7d0e8}
.copy{font-size:13px;padding:6px 14px;border-radius:8px;background:#fff;color:#111}
.hide{display:none!important}
</style></head><body><div class="wrap">
<img class="brand" src="/logo.png" alt="%%TITLE%%">
<div id="signin" class="page hide">
<div class="ico"><svg viewBox="0 0 24 24"><circle cx="12" cy="8" r="4"/><path d="M4.5 20.5c1-4 4-5.5 7.5-5.5s6.5 1.5 7.5 5.5"/></svg></div><h1>Sign In to Nuvio</h1>
<p>Your add-ons, library and watch progress load while the TV finishes setting itself up.</p>
<p><b>When Nuvio says “Device linked”, you're done here. The rest happens on the TV.</b></p>
<a class="primary off" id="signBtn" target="_blank" rel="noopener">Sign In</a>
<button class="quiet" id="signSkip">Skip Sign-In</button>
<p class="small">You can also sign in later in the TV's Settings.</p>
</div>

<div id="tv" class="page hide">
<div class="ico"><svg viewBox="0 0 24 24"><rect x="3" y="4" width="18" height="13" rx="2.5"/><path d="M8 21h8"/></svg></div><h1>Look at Your TV</h1>
<p id="tvMsg"></p>
<button class="primary hide" id="codeNow">Enter the Pairing Code</button>
</div>

<div id="hold" class="page">
<div class="ico"><svg viewBox="0 0 24 24"><rect x="3" y="4" width="18" height="13" rx="2.5"/><path d="M8 21h8"/></svg></div><h1>Connecting to Your TV</h1>
<div class="wait"><div class="spin"></div>This takes a moment</div>
</div>

<div id="dev" class="page hide">
<div class="ico"><svg viewBox="0 0 24 24"><rect x="3" y="4" width="18" height="13" rx="2.5"/><path d="M8 21h8"/></svg></div><h1>Turn On Developer Options</h1>
<p id="devPath"></p>
<div class="wait"><div class="spin"></div>Waiting for the TV</div>
<button class="quiet later">Do This Later</button>
</div>

<div id="debug" class="page hide">
<div class="ico"><svg viewBox="0 0 24 24"><rect x="2.5" y="7" width="19" height="10" rx="5"/><circle cx="16.5" cy="12" r="2"/></svg></div><h1 id="debugTitle"></h1>
<p id="debugPath"></p>
<div class="wait"><div class="spin"></div>Waiting for the TV</div>
<button class="quiet later">Do This Later</button>
</div>

<div id="pair" class="page hide">
<div class="ico"><svg viewBox="0 0 24 24"><rect x="3" y="6" width="18" height="12" rx="3"/><path d="M8 12v.01M12 12v.01M16 12v.01"/></svg></div><h1>Enter the Pairing Code</h1>
<p id="pairHint"></p>
<input id="code" inputmode="numeric" maxlength="6" autocomplete="one-time-code" placeholder="000000">
<div class="err" id="codeErr"></div>
<button class="primary" id="pairBtn">Pair</button>
<button class="quiet later">Do This Later</button>
</div>

<div id="done" class="page hide">
<div class="ico"><svg viewBox="0 0 24 24"><path d="M5 12.5l4.5 4.5L19 7.5"/></svg></div><h1>You're All Set</h1>
<p id="doneMsg"></p>
<p class="small">You can switch debugging off again on the TV if you like. Leaving it on lets Nuvio stay fast after updates.</p>
</div>

<div id="fail" class="page hide">
<div class="ico"><svg viewBox="0 0 24 24"><path d="M12 7v6M12 17v.01"/><circle cx="12" cy="12" r="9.5"/></svg></div><h1>Setup Didn't Finish</h1>
<p id="failMsg"></p>
<div class="steps" id="failChecks">
<div class="step" id="failDev"><div class="ic"></div><div><b></b><span></span></div></div>
<div class="step" id="failDebug"><div class="ic"></div><div><b></b><span></span></div></div>
</div>
<h4>Try This</h4>
<ul class="tips">
<li>On the TV, choose <b>?</b> on the setup screen, then <b>Check TV Settings</b>. When it says <b>Ready for Launch!</b>, you're good to go.</li>
<li>Put your phone and the TV on the same Wi-Fi. Turn off any VPN on the phone, and don't use a guest network.</li>
<li>Pairing codes change every time. Type the one on the TV right now, and leave its box open while you pair.</li>
<li>Still stuck? Switch debugging off and on again on the TV, then try again.</li>
</ul>
<button class="primary" id="retry">Try Again</button>
<button class="quiet later">Do This Later</button>
</div>

<details id="more"><summary>More options</summary>
<button class="quiet" id="rerun">Run Setup Again</button>
<p class="small">Repeats every step. Safe to do any time, for example after an update or if Home stops opening Nuvio. More launcher tools are on the TV, in Settings → Launcher → Advanced Launcher Options.</p>
<details><summary>Use a computer instead</summary>%%REFERENCE%%</details>
</details>
</div>
<script>
var lostSince=0,info=null,later=false;
function el(i){return document.getElementById(i)}
function show(id){['dev','debug','pair','hold','signin','tv','done','fail'].forEach(function(s){el(s).classList.toggle('hide',s!==id)});
 el('more').classList.toggle('hide',['tv','done','fail'].indexOf(id)<0)}
function post(url,body){return fetch(url,{method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded'},body:body||''}).then(function(r){return r.json()})}
function runSetup(code){return post('/api/setup',code?('code='+code):'').then(poll).catch(poll)}
// Only a TV that wants a pairing code needs the phone for more than the sign-in, and only until it has let the setup in.
function needsPhone(d){return !!d&&d.wireless&&!d.connected&&d.state!=='done'}
function render(d){
 info=d;lostSince=0;
 if(needsPhone(d)&&!later){
  if(d.state==='needs_code'){show('pair');el('pairHint').innerHTML=d.pairingOpen?'Enter the code shown on the TV.':'On the TV, under Wireless debugging, choose <b>Pair device with pairing code</b>. A code appears; type it here.';return}
  if(d.state==='failed'){fail(d.message||'',d);return}
  if(d.state==='idle'&&!d.devOptions){show('dev');el('devPath').textContent=d.devPath;return}
  if(d.state==='idle'&&!d.debugging){show('debug');el('debugTitle').textContent='Turn On '+d.debugName;el('debugPath').textContent=d.debugPath;return}
  show('hold');return}
 if(d.signInPending){signIn(d);return}
 if(d.state==='done'){show('done');el('doneMsg').textContent=(d.message||'').replace(/\n/g,'\n\n');return}
 var code=needsPhone(d);el('codeNow').classList.toggle('hide',!code);show('tv');
 el('tvMsg').textContent=code?'It still needs its pairing code before Nuvio can take over the Home button.':'You\'re done on the phone. The TV shows the rest, so you can close this page.'}
// What to check, with the TV's own answer about each switch. Without an answer (d missing) only the tips show.
function fail(msg,d){
 show('fail');el('failMsg').textContent=msg;el('failChecks').classList.toggle('hide',!d);
 if(!d)return;row('failDev',d.devOptions,'Developer options',d.devPath);row('failDebug',d.debugging,d.debugName,d.debugPath)}
function row(id,on,name,path){var e=el(id);e.className='step '+(on?'ok':'no');e.querySelector('b').textContent=name+(on?' is on':' is off');e.querySelector('span').textContent=on?'':path}
function signIn(d){
 // Greyed out until the link arrives, so nothing moves under your finger.
 show('signin');var u=d.signInUrl,b=el('signBtn');b.classList.toggle('off',!u);if(u)b.href=u}
// No answer from the TV. It's often only out of reach for a moment (its Settings are open, or Nuvio restarts), and the
// sign-in doesn't need it: only the pairing says so.
function unreachable(){
 if(!needsPhone(info)||later)return;
 if(!lostSince)lostSince=Date.now();
 if(info.state==='needs_code'){el('pairHint').innerHTML='Can\'t reach the TV right now. Keep this page open: once the TV shows the code, type it here.';return}
 if(Date.now()-lostSince>5000)fail('Can\'t reach the TV right now. Keep this page open, with Nuvio open on the TV: it carries on when the TV answers.')}
var timer=0;
function poll(){clearTimeout(timer);var stop=window.AbortController?new AbortController():null,limit=setTimeout(function(){if(stop)stop.abort()},6000);
 fetch('/api/status',stop?{signal:stop.signal}:{}).then(function(r){return r.json()}).then(render).catch(unreachable)
 .then(function(){clearTimeout(limit);clearTimeout(timer);timer=setTimeout(poll,1000)})}
document.addEventListener('visibilitychange',function(){if(!document.hidden)poll()});
el('signBtn').onclick=function(){this.textContent='Open Nuvio Again'};
el('signSkip').onclick=function(){post('/api/skip-signin').then(poll).catch(poll)};
document.querySelectorAll('.later').forEach(function(b){b.onclick=function(){later=true;if(info)render(info)}});
el('codeNow').onclick=function(){later=false;if(info)render(info)};
el('retry').onclick=function(){show('hold');runSetup()};
el('rerun').onclick=function(){el('more').open=false;runSetup();window.scrollTo(0,0)};
el('code').oninput=function(){this.value=this.value.replace(/\D/g,'').slice(0,6);el('codeErr').textContent=''};
el('pairBtn').onclick=function(){var c=el('code').value;if(c.length!==6){el('codeErr').textContent='Enter the 6-digit code.';return}
 show('hold');this.disabled=true;var b=this;runSetup(c).then(function(){b.disabled=false})};
function copyCmd(btn){var t=btn.parentNode.querySelector('pre').innerText;
var done=function(){btn.textContent='Copied';setTimeout(function(){btn.textContent='Copy'},1500)};
if(navigator.clipboard&&window.isSecureContext){navigator.clipboard.writeText(t).then(done,function(){fb(t,done)})}else{fb(t,done)}}
function fb(t,done){var a=document.createElement('textarea');a.value=t;document.body.appendChild(a);a.select();try{document.execCommand('copy');done()}catch(e){}document.body.removeChild(a)}
poll();
</script></body></html>"""
}
