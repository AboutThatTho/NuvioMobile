package com.nuvio.tv.core.launcher

/**
 * The page the TV serves to a phone on the same Wi-Fi: a short wizard in the look of the TV's first-run screen. On first
 * run it opens with Nuvio sign-in, so the account syncs while the rest runs, then offers Setup Sync and YouTube with
 * Music ([PhoneAccountBridge]); each opens the service's own page, so no password is ever typed here.
 * It polls the TV's status, so each step moves on by itself as the user flips the switch on the TV; once debugging is on, the whole setup runs at once (Home button,
 * notifications; the background settings and the speed-up compile follow quietly). A phone can't run ADB, so the TV runs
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
.wrap{max-width:420px;min-height:100vh;min-height:100dvh;margin:0 auto;padding:28px 24px 24px;display:flex;flex-direction:column;text-align:center}
.brand{display:block;width:132px;height:auto;margin:0 auto;font-weight:800;font-size:17px}
.dots{display:flex;gap:6px;justify-content:center;margin:22px 0 0}
.dots i{width:28px;height:4px;border-radius:2px;background:rgba(255,255,255,.14)}.dots i.on{background:linear-gradient(90deg,#9b6bff,#4fb4f5)}
.page{margin:auto 0;padding:28px 0}
.ico{width:84px;height:84px;margin:0 auto 24px;border-radius:26px;background:linear-gradient(140deg,#7a3ff0,#3a7cf7 60%,#3fd1e8);display:flex;align-items:center;justify-content:center;box-shadow:0 14px 44px rgba(98,72,240,.45)}
.ico svg{width:42px;height:42px;fill:none;stroke:#fff;stroke-width:2;stroke-linecap:round;stroke-linejoin:round}
h1{font-size:28px;line-height:1.2;margin:0 0 8px;font-weight:700;text-wrap:balance}
p{color:#b9b0cd;font-size:16px;line-height:1.45;margin:0 0 24px;text-wrap:balance}
#doneMsg{white-space:pre-line}#debugTitle{text-transform:capitalize}
.warn{color:#f3c579;font-size:13px}
button,a{font:inherit;border:0;cursor:pointer;text-decoration:none}
.primary{display:block;width:100%;padding:17px;border-radius:30px;font-size:17px;font-weight:700;color:#150c25;background:#fff;margin:0}
.primary.off{opacity:.45;pointer-events:none}
.quiet{width:100%;padding:16px;background:none;color:#b9b0cd;font-size:16px;font-weight:600;margin:4px 0 0}
.wait{display:inline-flex;gap:10px;align-items:center;color:#b9b0cd;font-size:15px}
.spin{width:16px;height:16px;border:2px solid rgba(255,255,255,.2);border-top-color:#9b7bff;border-radius:50%;animation:s 1s linear infinite;flex:none}@keyframes s{to{transform:rotate(360deg)}}
.steps{display:flex;flex-direction:column;gap:18px;margin:8px auto 24px;width:max-content;max-width:100%;text-align:left}
.step{display:flex;gap:14px;align-items:center;opacity:.45}
.step .ic{width:24px;height:24px;border-radius:50%;border:2px solid rgba(255,255,255,.25);flex:none;display:flex;align-items:center;justify-content:center}
.step b{display:block;font-size:17px;font-weight:600}.step span{display:block;font-size:14px;color:#b9b0cd;line-height:1.4}
.step.now{opacity:1}.step.now .ic{border-top-color:#9b7bff;animation:s 1s linear infinite}
.step.ok{opacity:1}.step.ok .ic{border:0;background:linear-gradient(135deg,#7a3ff0,#3fd1e8)}
.step.ok .ic:after{content:'';width:9px;height:5px;border-left:2px solid #fff;border-bottom:2px solid #fff;transform:rotate(-45deg) translate(1px,-1px)}
.step.no{opacity:1}.step.no .ic{border:0;color:#f3c579;font-size:22px}.step.no .ic:after{content:'\26A0'}
.ask{background:rgba(243,197,121,.12);border-radius:18px;padding:14px 18px;color:#f3d79c;font-size:16px;line-height:1.45;margin:0 0 20px}
#code{font-size:32px;letter-spacing:12px;text-indent:12px;text-align:center;width:100%;padding:14px 0;border-radius:20px;border:1px solid rgba(255,255,255,.15);background:rgba(255,255,255,.06);color:#fff;font-family:inherit}
.chip{color:#b9b0cd;font-size:14px;margin:14px 0 0}.chip b{color:#fff;letter-spacing:1px;white-space:nowrap;user-select:all;-webkit-user-select:all}
.err{color:#ff9a90;font-size:14px;line-height:1.4;min-height:20px;margin:10px 0}.err:empty.fold{display:none}
details{border-top:1px solid rgba(255,255,255,.08);padding-top:14px}summary{font-size:14px;color:#8f86a5;cursor:pointer}
details details{margin-top:14px;text-align:left}
h4{font-size:12px;letter-spacing:.12em;text-transform:uppercase;color:#a99fc0;margin:22px 0 8px;font-weight:700}
.cmd{background:rgba(0,0,0,.3);border-radius:12px;padding:12px;margin:8px 0}.cmd b{font-size:13px}
pre{background:rgba(0,0,0,.4);border-radius:8px;padding:8px;margin:6px 0;font-size:12px;white-space:pre-wrap;word-break:break-all;color:#d7d0e8}
.copy{font-size:13px;padding:6px 14px;border-radius:8px;background:#fff;color:#111}
.hide{display:none!important}
</style></head><body><div class="wrap">
<img class="brand" src="/logo.png" alt="%%TITLE%%">
<div class="dots hide" id="dots"><i></i><i></i><i></i><i></i></div>

<div id="welcome" class="page">
<div class="ico"><svg viewBox="0 0 24 24"><rect x="3" y="4" width="18" height="13" rx="2.5"/><path d="M8 21h8"/></svg></div><h1>Set Up Your TV</h1>
<p>Takes about two minutes.</p>
<button class="primary" id="start">Start</button>
</div>

<div id="signin" class="page hide">
<div class="ico"><svg viewBox="0 0 24 24"><circle cx="12" cy="8" r="4"/><path d="M4.5 20.5c1-4 4-5.5 7.5-5.5s6.5 1.5 7.5 5.5"/></svg></div><h1>Sign In to Nuvio</h1>
<p>Come back to this tab once it says “Device linked”.</p>
<a class="primary off" id="signBtn">Sign In</a>
<button class="quiet" id="signSkip">Skip</button>
</div>

<div id="account" class="page hide">
<div class="acc" id="iconSync"><div class="ico"><svg viewBox="0 0 24 24"><path d="M20 11A8 8 0 0 0 5.5 6.5L4 8M4 4v4h4M4 13a8 8 0 0 0 14.5 4.5L20 16M20 20v-4h-4"/></svg></div></div><div class="acc" id="iconYoutube"><div class="ico"><svg viewBox="0 0 24 24"><rect x="2.5" y="5" width="19" height="14" rx="4"/><path d="M10.5 9.3v5.4l4.5-2.7z" fill="#fff"/></svg></div></div><h1 id="accTitle"></h1>
<p id="accBody"></p>
<div class="err fold" id="accErr"></div>
<a class="primary" id="accYes"></a>
<div class="chip" id="accCodeBox">Code <b id="accCode"></b></div>
<button class="quiet" id="accNo">Skip</button>
</div>

<div id="dev" class="page hide">
<div class="ico"><svg viewBox="0 0 24 24"><rect x="3" y="4" width="18" height="13" rx="2.5"/><path d="M8 21h8"/></svg></div><h1>Turn On Developer Options</h1>
<p id="devPath"></p>
<div class="wait"><div class="spin"></div>Waiting for the TV</div>
</div>

<div id="debug" class="page hide">
<div class="ico"><svg viewBox="0 0 24 24"><rect x="2.5" y="7" width="19" height="10" rx="5"/><circle cx="16.5" cy="12" r="2"/></svg></div><h1 id="debugTitle"></h1>
<p id="debugPath"></p>
<div class="wait"><div class="spin"></div>Waiting for the TV</div>
</div>

<div id="pair" class="page hide">
<div class="ico"><svg viewBox="0 0 24 24"><rect x="3" y="6" width="18" height="12" rx="3"/><path d="M8 12v.01M12 12v.01M16 12v.01"/></svg></div><h1>Enter the Pairing Code</h1>
<p id="pairHint"></p>
<input id="code" inputmode="numeric" maxlength="6" autocomplete="one-time-code" placeholder="000000">
<div class="err" id="codeErr"></div>
<button class="primary" id="pairBtn">Pair</button>
</div>

<div id="work" class="page hide">
<div class="ico"><svg viewBox="0 0 24 24"><rect x="3" y="4" width="18" height="13" rx="2.5"/><path d="M8 21h8"/></svg></div><h1>Almost Done</h1>
<p></p>
<div class="ask hide" id="tunnel">On your remote, press <b>Down</b>, then <b>OK</b>.</div>
<div class="ask hide" id="allow">On your TV, tick <b>Always allow</b>, then choose <b>Allow</b>.</div>
<div class="steps">
<div class="step" data-s="connect"><div class="ic"></div><b>Connecting</b></div>
<div class="step" data-s="home"><div class="ic"></div><b>Home button</b></div>
<div class="step" data-s="notifications"><div class="ic"></div><b>Notifications</b></div>
<div class="step" data-s="checks"><div class="ic"></div><b>Picture and speed</b></div>
</div>
</div>

<div id="done" class="page hide">
<div class="ico"><svg viewBox="0 0 24 24"><path d="M5 12.5l4.5 4.5L19 7.5"/></svg></div><h1>You're All Set</h1>
<p id="doneMsg"></p>
</div>

<div id="fail" class="page hide">
<div class="ico"><svg viewBox="0 0 24 24"><path d="M12 7v6M12 17v.01"/><circle cx="12" cy="12" r="9.5"/></svg></div><h1>Setup Didn't Finish</h1>
<p id="failMsg"></p>
<div class="steps" id="failChecks">
<div class="step" id="failDev"><div class="ic"></div><div><b></b><span></span></div></div>
<div class="step" id="failDebug"><div class="ic"></div><div><b></b><span></span></div></div>
</div>
<p id="failTip"></p>
<button class="primary" id="retry">Try Again</button>
</div>

<details id="more"><summary>More options</summary>
<button class="quiet" id="rerun">Run Setup Again</button>
<details><summary>Use a computer instead</summary>%%REFERENCE%%</details>
</details>
</div>
<script>
var signTab=null,tabFor='',accId='',lostSince=0,info=null,started=false,asked=false,setupDone=false,signinDone=false,signSince=0,last='',steps=['connect','home','notifications','checks'];
function el(i){return document.getElementById(i)}
function show(id){['welcome','dev','debug','pair','work','signin','account','done','fail'].forEach(function(s){el(s).classList.toggle('hide',s!==id)});
 el('more').classList.toggle('hide',['welcome','done','fail'].indexOf(id)<0);
 var at=id==='signin'?0:id==='account'?(accId==='sync'?1:2):id==='welcome'||id==='fail'?-1:3;
 el('dots').classList.toggle('hide',at<0);el('dots').querySelectorAll('i').forEach(function(i,n){i.className=n<=at?'on':''})}
function post(url,body){return fetch(url,{method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded'},body:body||''}).then(function(r){return r.json()})}
function runSetup(code){asked=true;setupDone=false;post('/api/setup',code?('code='+code):'').then(function(d){if(d.state==='failed'&&code){el('codeErr').textContent=d.message;asked=false}})}
function ticks(step){var i=steps.indexOf(step==='allow'||step==='tunnel'?'connect':step);
 document.querySelectorAll('#work .step').forEach(function(row,n){row.className='step'+(n<i?' ok':(n===i?' now':''))});
 el('allow').classList.toggle('hide',step!=='allow');el('tunnel').classList.toggle('hide',step!=='tunnel')}
function render(d){
 last=d.state==='working'?(d.step||'connect'):d.state;info=d;lostSince=0;
 if(signTab&&tabFor!==(d.signInPending?'nuvio':(d.account?d.account.id:''))){try{signTab.close()}catch(e){}signTab=null;window.focus()}
 if(!started){el('start').textContent=d.setUpBefore?'Run Setup Again':'Start';return}
 // First run: Nuvio sign-in comes first (or Skip), so the account syncs on the TV while the rest runs.
 if(d.signInPending&&!signinDone&&d.state==='idle'){signIn(d);return}
 if(d.accountsPending&&d.state==='idle'){if(d.account)account(d.account);return}
 if(d.state==='working'){show('work');ticks(d.step||'connect');return}
 if(d.state==='needs_code'){show('pair');el('pairHint').innerHTML=d.pairingOpen?'It\'s on your TV.':'On the TV, open Wireless debugging and choose <b>Pair device with pairing code</b>.';asked=false;return}
 if(d.state==='done'){setupDone=true;show('done');el('doneMsg').textContent=d.message||'';return}
 if(d.state==='failed'){fail(d.message||'',d);return}
 if(!d.devOptions){show('dev');el('devPath').textContent=d.devPath;return}
 if(!d.debugging){show('debug');el('debugTitle').textContent='Turn On '+d.debugName;el('debugPath').textContent=d.debugPath;return}
 if(!asked){show('work');ticks('connect');runSetup()}}
// What to check, with the TV's own answer about each switch. Without an answer (d missing) only the tips show.
function fail(msg,d){
 show('fail');el('failMsg').textContent=msg;el('failChecks').classList.toggle('hide',!d);var w=(d||info||{}).wireless;
 el('failTip').textContent=w?'Same Wi-Fi, no VPN, and a fresh pairing code.':'Same Wi-Fi, no VPN, and choose Allow on the TV.';
 if(!d)return;row('failDev',d.devOptions,'Developer options',d.devPath);row('failDebug',d.debugging,d.debugName,d.debugPath)}
function row(id,on,name,path){var e=el(id);e.className='step '+(on?'ok':'no');e.querySelector('b').textContent=name+(on?' is on':' is off');e.querySelector('span').textContent=on?'':path}
function signIn(d){
 if(!signSince)signSince=Date.now();show('signin');var u=d.signInUrl;
 // Greyed out until the link arrives, so nothing moves under your finger.
 var b=el('signBtn');b.classList.toggle('off',!u);if(u)b.href=u}
// The optional accounts, one after the other. The service's code is already here, so one tap copies it and opens the page.
var ACC={sync:{title:'Sync This TV?',body:'Kept in your own Google Drive.',locked:'Keeps your setup the same on all your devices. It\'s locked on this TV before it\'s saved, so only your own devices can open it.',yes:'Turn On Sync'},
youtube:{title:'Connect YouTube and Music',body:'One sign-in for both.',yes:'Connect'}};
function account(a){
 var t=ACC[a.id],ready=!!(a.link&&a.code),busy=a.started&&!ready&&!a.message;accId=a.id;show('account');
 el('iconSync').classList.toggle('hide',a.id!=='sync');el('iconYoutube').classList.toggle('hide',a.id==='sync');
 el('accTitle').textContent=t.title;el('accBody').textContent=a.locked?t.locked:t.body;el('accErr').textContent=ready?'':(a.message||'');
 el('accCode').textContent=a.code||'';el('accCodeBox').style.visibility=ready?'visible':'hidden';
 var y=el('accYes');y.classList.toggle('off',busy);y.textContent=!ready&&a.message?'Try Again':t.yes;
 if(ready)y.href=a.link;else y.removeAttribute('href')}
function answer(yes){post('/api/account','id='+accId+'&yes='+(yes?1:0)).then(poll).catch(poll)}
// No answer from the TV. While you're in its Settings, or while it connects, it's only out of reach: keep asking. The
// last steps can restart Nuvio, so give those a while too, then say plainly that the phone couldn't confirm them.
function unreachable(){
 if(setupDone||!started)return;
 if(!lostSince)lostSince=Date.now();var gone=Date.now()-lostSince;
 if(last==='needs_code'){el('pairHint').innerHTML='Can\'t reach the TV. Keep this page open.';return}
 if(gone<5000||((last==='home'||last==='notifications'||last==='checks')&&gone<40000))return;
 if(last==='home'||last==='notifications'||last==='checks')fail('Nuvio restarted. Check your TV for the result.');
 else fail('Can\'t reach the TV. Keep Nuvio open there, and this page open here.')}
var timer=0;
function poll(){clearTimeout(timer);var stop=window.AbortController?new AbortController():null,limit=setTimeout(function(){if(stop)stop.abort()},6000);
 fetch('/api/status',stop?{signal:stop.signal}:{}).then(function(r){return r.json()}).then(render).catch(unreachable)
 .then(function(){clearTimeout(limit);clearTimeout(timer);timer=setTimeout(poll,1000)})}
document.addEventListener('visibilitychange',function(){if(!document.hidden)poll()});
// Opened from here, the sign-in tab can be closed from here too, which brings this page back.
// Not Nuvio's: its site cuts a tab off from the page that opened it (Cross-Origin-Opener-Policy) and takes no return
// address, so that step says to come back.
function openTab(e,a,what){var t=window.open(a.href,'nuvioSignIn');if(t){e.preventDefault();signTab=t;tabFor=what}}
el('signBtn').onclick=function(e){openTab(e,this,'nuvio')};
el('accYes').onclick=function(e){if(!this.href){e.preventDefault();this.classList.add('off');answer(true);return}
 fb(el('accCode').textContent,function(){});openTab(e,this,accId)};
el('accNo').onclick=function(){answer(false)};
el('signSkip').onclick=function(){signinDone=true;post('/api/skip-signin')};
el('start').onclick=function(){started=true;el('welcome').classList.add('hide')};
el('retry').onclick=function(){asked=false;show('work');ticks('connect');runSetup()};
el('rerun').onclick=function(){started=true;asked=false;el('more').open=false;show('work');ticks('connect');runSetup();window.scrollTo(0,0)};
el('code').oninput=function(){this.value=this.value.replace(/\D/g,'').slice(0,6);el('codeErr').textContent=''};
el('pairBtn').onclick=function(){var c=el('code').value;if(c.length!==6){el('codeErr').textContent='Enter the 6-digit code.';return}
 show('work');ticks('connect');runSetup(c)};
function copyCmd(btn){var t=btn.parentNode.querySelector('pre').innerText;
var done=function(){btn.textContent='Copied';setTimeout(function(){btn.textContent='Copy'},1500)};
if(navigator.clipboard&&window.isSecureContext){navigator.clipboard.writeText(t).then(done,function(){fb(t,done)})}else{fb(t,done)}}
function fb(t,done){var a=document.createElement('textarea');a.value=t;document.body.appendChild(a);a.select();try{document.execCommand('copy');done()}catch(e){}document.body.removeChild(a)}
poll();
</script></body></html>"""
}
