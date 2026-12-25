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
*{box-sizing:border-box}
body{margin:0;min-height:100vh;font-family:-apple-system,Roboto,Inter,sans-serif;color:#f2eefa;background:radial-gradient(130% 70% at 0% 0%,#2b1350 0%,#150c25 45%,#09080d 100%) fixed}
.wrap{max-width:440px;margin:0 auto;padding:28px 22px 60px}
.brand{display:block;width:210px;height:auto;margin:0 0 34px;font-weight:800;font-size:19px}
.small{font-size:13px;color:#a99fc0;margin:0 0 6px;letter-spacing:.02em}
h1{font-size:30px;line-height:1.15;margin:0 0 12px;font-weight:700}
p{color:#c4bcd6;font-size:16px;line-height:1.5;margin:0 0 18px}
#doneMsg{white-space:pre-line}
.warn{color:#f3c579;font-size:13px}
button{font:inherit;border:0;cursor:pointer}
.primary{width:100%;padding:16px;border-radius:16px;font-size:17px;font-weight:700;color:#fff;background:linear-gradient(100deg,#7a3ff0,#3a7cf7);margin:10px 0}
.wait{display:flex;gap:12px;align-items:center;background:rgba(255,255,255,.06);border:1px solid rgba(255,255,255,.08);border-radius:14px;padding:14px 16px;color:#c4bcd6;font-size:15px;margin:16px 0}
.spin{width:18px;height:18px;border:2px solid rgba(255,255,255,.2);border-top-color:#9b7bff;border-radius:50%;animation:s 1s linear infinite;flex:none}@keyframes s{to{transform:rotate(360deg)}}
.steps{display:flex;flex-direction:column;gap:12px;margin:18px 0}
.step{display:flex;gap:14px;align-items:flex-start;padding:14px 16px;border-radius:16px;background:rgba(255,255,255,.04);border:1px solid rgba(255,255,255,.06);opacity:.55}
.step .ic{width:26px;height:26px;border-radius:50%;border:2px solid rgba(255,255,255,.25);flex:none;display:flex;align-items:center;justify-content:center;margin-top:1px}
.step b{display:block;font-size:16px;font-weight:600}.step span{display:block;font-size:13.5px;color:#a99fc0;margin-top:3px;line-height:1.4}
.step.now{opacity:1;border-color:rgba(155,123,255,.5);background:rgba(155,123,255,.10)}.step.now .ic{border-color:transparent;border-top-color:#9b7bff;border-right-color:#9b7bff;animation:s 1s linear infinite}
.step.ok{opacity:1}.step.ok .ic{border:0;background:linear-gradient(135deg,#7a3ff0,#3fd1e8)}
.step.ok .ic:after{content:'';width:9px;height:5px;border-left:2px solid #fff;border-bottom:2px solid #fff;transform:rotate(-45deg) translate(1px,-1px)}
.ask{background:rgba(243,197,121,.10);border:1px solid rgba(243,197,121,.35);border-radius:14px;padding:14px 16px;color:#f3d79c;font-size:15px;line-height:1.45;margin:4px 0 6px}
#code{font-size:30px;letter-spacing:12px;text-align:center;width:100%;padding:14px;border-radius:16px;border:1px solid rgba(255,255,255,.15);background:rgba(255,255,255,.06);color:#fff;font-family:inherit}
.code{font-size:min(30px,8vw);letter-spacing:2px;white-space:nowrap;text-align:center;padding:14px 8px;border-radius:16px;border:1px solid rgba(255,255,255,.15);background:rgba(255,255,255,.06);color:#fff;font-weight:700;user-select:all;-webkit-user-select:all}
a.primary:not(.hide){display:block}
.err{color:#ff9a90;font-size:14px;min-height:1.3em;margin:8px 0}
.big{width:64px;height:64px;border-radius:50%;background:linear-gradient(135deg,#7a3ff0,#3fd1e8);display:flex;align-items:center;justify-content:center;margin:6px 0 20px}
.big:after{content:'';width:22px;height:11px;border-left:4px solid #fff;border-bottom:4px solid #fff;transform:rotate(-45deg) translate(2px,-3px)}
details{margin-top:34px;border-top:1px solid rgba(255,255,255,.08);padding-top:16px}summary{font-size:15px;color:#b7a2ff;cursor:pointer;font-weight:600}
h4{font-size:12px;letter-spacing:.12em;text-transform:uppercase;color:#a99fc0;margin:22px 0 8px;font-weight:700}
.tool{display:block;width:100%;text-align:left;padding:14px 16px;border-radius:14px;background:rgba(255,255,255,.05);border:1px solid rgba(255,255,255,.08);color:#f2eefa;margin:8px 0}
.tool b{display:block;font-size:15px}.tool span{display:block;font-size:13px;color:#a99fc0;margin-top:4px;line-height:1.4;font-weight:400}
.out{white-space:pre-wrap;font-size:14px;color:#e6defa;background:rgba(155,123,255,.10);border:1px solid rgba(155,123,255,.3);border-radius:12px;padding:12px;margin:12px 0;display:none}
.cmd{background:rgba(0,0,0,.3);border-radius:12px;padding:12px;margin:8px 0}.cmd b{font-size:13px}
pre{background:rgba(0,0,0,.4);border-radius:8px;padding:8px;margin:6px 0;font-size:12px;white-space:pre-wrap;word-break:break-all;color:#d7d0e8}
.copy{font-size:13px;padding:6px 14px;border-radius:8px;background:#fff;color:#111}
.tips{margin:14px 0 18px;padding-left:20px;color:#c4bcd6;font-size:15px;line-height:1.5}.tips li{margin:0 0 10px}
.step.no{opacity:1;border-color:rgba(243,197,121,.45);background:rgba(243,197,121,.10)}.step.no .ic{border:0;color:#f3c579;font-size:22px}.step.no .ic:after{content:'\26A0'}
.hide{display:none}
</style></head><body><div class="wrap">
<img class="brand" src="/logo.png" alt="%%TITLE%%">

<div id="welcome">
<h1>Make Nuvio Your Home Screen</h1>
<p>About two minutes, all from this page. Sign in, choose what to connect, then your phone tells you what to switch on at the TV. Everything else happens by itself.</p>
<button class="primary" id="start">Start</button>
</div>

<div id="dev" class="hide">
<p class="small">Step 1 of 3</p><h1>Turn On Developer Options</h1>
<p id="devPath"></p>
<div class="wait"><div class="spin"></div>Waiting for the TV</div>
</div>

<div id="debug" class="hide">
<p class="small">Step 2 of 3</p><h1 id="debugTitle"></h1>
<p id="debugPath"></p>
<div class="wait"><div class="spin"></div>Waiting for the TV</div>
</div>

<div id="pair" class="hide">
<p class="small">Step 3 of 3</p><h1>Enter the Pairing Code</h1>
<p id="pairHint"></p>
<input id="code" inputmode="numeric" maxlength="6" autocomplete="one-time-code" placeholder="000000">
<div class="err" id="codeErr"></div>
<button class="primary" id="pairBtn">Pair</button>
</div>

<div id="work" class="hide">
<p class="small">Setting up</p><h1>Almost Done</h1>
<div class="ask hide" id="tunnel">Your TV is showing a <b>Connection request</b> from Nuvio. It only lets the setup reach this TV and closes when setup ends. On the remote, press <b>Down</b>, then <b>OK</b>.</div>
<div class="ask hide" id="allow">Your TV is asking <b>Allow debugging?</b> Tick <b>Always allow</b>, then choose <b>Allow</b> with your remote. If nothing is highlighted, press <b>Down</b> first.</div>
<div class="steps">
<div class="step" data-s="connect"><div class="ic"></div><div><b>Connecting to your TV</b><span>Through the debugging switch you just turned on.</span></div></div>
<div class="step" data-s="home"><div class="ic"></div><div><b>Taking over the Home button</b><span>So pressing Home on your remote opens Nuvio.</span></div></div>
<div class="step" data-s="notifications"><div class="ic"></div><div><b>Allowing notifications</b><span>So the bell on Nuvio's Home shows your TV's notifications.</span></div></div>
<div class="step" data-s="checks"><div class="ic"></div><div><b>Checking your TV</b><span>What it can play and your internet speed, so Nuvio picks streams that play smoothly. About 10 seconds.</span></div></div>
</div>
</div>

<div id="signin" class="hide">
<p class="small">Optional</p><h1>Sign In to Nuvio</h1>
<p>Brings your add-ons, library and watch progress to this TV, and gets them loading while you finish the setup. You can also do it later in the TV's Settings.</p>
<a class="primary" id="signBtn" style="display:block;text-align:center;text-decoration:none;opacity:.5;pointer-events:none">Sign in</a>
<p class="small">Sign-in opens in a new tab. Once you're signed in, this page carries on by itself; if that tab stays open, close it to come back here.</p>
<button class="tool" id="signSkip" style="text-align:center"><b>Skip sign-in</b></button>
</div>

<div id="account" class="hide">
<p class="small">Optional</p><h1 id="accTitle"></h1>
<p id="accBody"></p>
<div id="accCodeBox" class="hide"><p class="small" id="accCodeHint"></p><div class="code" id="accCode"></div></div>
<div class="err" id="accErr"></div>
<button class="primary" id="accYes"></button>
<a class="primary hide" id="accOpen" style="text-align:center;text-decoration:none"></a>
<p class="small hide" id="accNote">It opens in a new tab. Once you've allowed it, this page carries on by itself; if that tab stays open, close it to come back here.</p>
<button class="tool" id="accNo" style="text-align:center"><b></b></button>
</div>

<div id="done" class="hide">
<div class="big"></div>
<h1>You're All Set</h1>
<p id="doneMsg"></p>
<p class="small">You can switch debugging off again on the TV if you like. Leaving it on lets Nuvio stay fast after updates.</p>
</div>

<div id="fail" class="hide">
<p class="small">Something went wrong</p><h1>Setup Didn't Finish</h1>
<p id="failMsg"></p>
<div class="steps" id="failChecks">
<div class="step" id="failDev"><div class="ic"></div><div><b>Developer options</b><span></span></div></div>
<div class="step" id="failDebug"><div class="ic"></div><div><b></b><span></span></div></div>
</div>
<h4>Try this</h4>
<ul class="tips">
<li>On the TV, choose <b>?</b> on the setup screen, then <b>Check TV Settings</b>. When it says <b>Ready for Launch!</b>, you're good to go.</li>
<li>Put your phone and the TV on the same Wi-Fi. Turn off any VPN on the phone, and don't use a guest network.</li>
<li class="tWireless">Pairing codes change every time. Type the one on the TV right now, and leave its box open while you pair.</li>
<li class="tNetwork">If the TV asks <b>Allow debugging?</b>, tick <b>Always allow</b>, then choose <b>Allow</b> with the remote.</li>
<li>Still stuck? Switch debugging off and on again on the TV, then try again.</li>
</ul>
<button class="primary" id="retry">Try again</button>
</div>

<details id="more"><summary>More options</summary>
<h4>Something not right?</h4>
<button class="tool" id="rerun"><b>Run setup again</b><span>Repeats every step. Safe to do any time, for example after an update or if Home stops opening Nuvio. More launcher tools are on the TV, in Settings → Launcher → Advanced Launcher Options.</span></button>
<details><summary>Use a computer instead</summary>%%REFERENCE%%</details>
</details>
</div>
<script>
var signTab=null,tabFor='',accId='',lostSince=0,info=null,started=false,asked=false,setupDone=false,signinDone=false,signSince=0,last='',steps=['connect','home','notifications','checks'];
function el(i){return document.getElementById(i)}
function show(id){['welcome','dev','debug','pair','work','signin','account','done','fail'].forEach(function(s){el(s).classList.toggle('hide',s!==id)})}
function post(url,body){return fetch(url,{method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded'},body:body||''}).then(function(r){return r.json()})}
function runSetup(code){asked=true;setupDone=false;post('/api/setup',code?('code='+code):'').then(function(d){if(d.state==='failed'&&code){el('codeErr').textContent=d.message;asked=false}})}
function ticks(step){var i=steps.indexOf(step==='allow'||step==='tunnel'?'connect':step);
 document.querySelectorAll('.step').forEach(function(row,n){row.className='step'+(n<i?' ok':(n===i?' now':''))});
 el('allow').classList.toggle('hide',step!=='allow');el('tunnel').classList.toggle('hide',step!=='tunnel')}
function render(d){
 last=d.state==='working'?(d.step||'connect'):d.state;info=d;lostSince=0;
 if(signTab&&tabFor!==(d.signInPending?'nuvio':(d.account?d.account.id:''))){try{signTab.close()}catch(e){}signTab=null;window.focus()}
 if(!started){el('start').textContent=d.setUpBefore?'Run setup again':'Start';return}
 // First run: Nuvio sign-in comes first (or Skip), so the account syncs on the TV while the rest runs.
 if(d.signInPending&&!signinDone&&d.state==='idle'){signIn(d);return}
 if(d.accountsPending&&d.state==='idle'){if(d.account)account(d.account);return}
 if(d.state==='working'){show('work');ticks(d.step||'connect');return}
 if(d.state==='needs_code'){show('pair');el('pairHint').innerHTML=d.pairingOpen?'Enter the code shown on the TV.':'On the TV, under Wireless debugging, choose <b>Pair device with pairing code</b>. A code appears; type it here.';asked=false;return}
 if(d.state==='done'){setupDone=true;show('done');el('doneMsg').textContent=d.message||'';return}
 if(d.state==='failed'){fail(d.message||'',d);return}
 if(!d.devOptions){show('dev');el('devPath').textContent=d.devPath;return}
 if(!d.debugging){show('debug');el('debugTitle').textContent='Turn On '+d.debugName;el('debugPath').textContent=d.debugPath;return}
 if(!asked){show('work');ticks('connect');runSetup()}}
// What to check, with the TV's own answer about each switch. Without an answer (d missing) only the tips show.
function fail(msg,d){
 show('fail');el('failMsg').textContent=msg;el('failChecks').classList.toggle('hide',!d);var w=(d||info||{}).wireless;
 document.querySelectorAll('.tWireless').forEach(function(t){t.classList.toggle('hide',!w)});
 document.querySelectorAll('.tNetwork').forEach(function(t){t.classList.toggle('hide',!!w)});
 if(!d)return;row('failDev',d.devOptions,'Developer options',d.devPath);row('failDebug',d.debugging,d.debugName,d.debugPath)}
function row(id,on,name,path){var e=el(id);e.className='step '+(on?'ok':'no');e.querySelector('b').textContent=name+(on?' is on':' is off');e.querySelector('span').textContent=on?'':path}
function signIn(d){
 if(!signSince)signSince=Date.now();show('signin');var u=d.signInUrl;
 // The button stays where it is (greyed out until the sign-in link arrives), so nothing moves under your finger.
 var b=el('signBtn');b.style.opacity=u?'1':'.5';b.style.pointerEvents=u?'auto':'none';if(u)b.href=u;
 b.textContent=u?'Sign in':(Date.now()-signSince>25000?'Sign in later in the TV\'s Settings':'Sign in')}
// The optional accounts, one after the other: yes or no here, then the service's own page with the TV's code.
var ACC={sync:{title:'Sync Your Setup?',body:'Keeps your settings, playlists and logins the same on all your devices, and brings them back if you ever reset this TV.',drive:' They\'re saved in your own Google Drive.',locked:' They\'re locked on this TV before they\'re saved, so only your own devices can open them.',yes:'Turn On Sync',no:'Not Now',open:'Copy Code and Open Google',hint:'Google asks for this code:'},
youtube:{title:'Connect YouTube and Music?',body:'One Google sign-in for both. Brings your subscriptions, playlists and liked songs to your main profile; other profiles can sign in later on the TV. For Spotify, sign in later on the TV, in Music.',yes:'Connect YouTube',no:'Skip for Now',open:'Copy Code and Open YouTube',hint:'If YouTube asks for a code, enter this one:'}};
function account(a){
 var t=ACC[a.id],ready=!!(a.started&&a.link&&a.code),busy=a.started&&!ready&&!a.message;show('account');
 if(accId!==a.id){accId=a.id;window.scrollTo(0,0)}
 el('accTitle').textContent=t.title;el('accBody').textContent=t.body+((a.locked?t.locked:t.drive)||'');el('accCodeHint').textContent=t.hint;el('accCode').textContent=a.code||'';
 el('accErr').textContent=ready?'':(a.message||'');
 el('accCodeBox').classList.toggle('hide',!ready);el('accOpen').classList.toggle('hide',!ready);el('accNote').classList.toggle('hide',!ready);
 var y=el('accYes');y.classList.toggle('hide',ready);y.disabled=busy;y.style.opacity=busy?'.5':'1';y.textContent=busy?'Getting your code':(a.message?'Try Again':t.yes);
 if(ready)el('accOpen').href=a.link;el('accOpen').textContent=t.open;el('accNo').querySelector('b').textContent=t.no}
function answer(yes){post('/api/account','id='+accId+'&yes='+(yes?1:0)).then(poll).catch(poll)}
// No answer from the TV. While you're in its Settings, or while it connects, it's only out of reach: keep asking. The
// last steps can restart Nuvio, so give those a while too, then say plainly that the phone couldn't confirm them.
function unreachable(){
 if(setupDone||!started)return;
 if(!lostSince)lostSince=Date.now();var gone=Date.now()-lostSince;
 if(last==='needs_code'){el('pairHint').innerHTML='Can\'t reach the TV right now. Keep this page open: once the TV shows the code, type it here.';return}
 if(gone<5000||((last==='home'||last==='notifications'||last==='checks')&&gone<40000))return;
 if(last==='home'||last==='notifications'||last==='checks')fail('Nuvio restarted on the TV while finishing, so this page can\'t confirm the last steps. Look at the TV: its setup screen puts a check next to everything that is on.');
 else fail('Can\'t reach the TV right now. Keep this page open, with Nuvio open on the TV: it carries on when the TV answers.')}
var timer=0;
function poll(){clearTimeout(timer);var stop=window.AbortController?new AbortController():null,limit=setTimeout(function(){if(stop)stop.abort()},6000);
 fetch('/api/status',stop?{signal:stop.signal}:{}).then(function(r){return r.json()}).then(render).catch(unreachable)
 .then(function(){clearTimeout(limit);clearTimeout(timer);timer=setTimeout(poll,1000)})}
document.addEventListener('visibilitychange',function(){if(!document.hidden)poll()});
// Opened from here, the sign-in tab can be closed from here too, which brings this page back.
el('signBtn').onclick=function(e){var t=window.open(this.href,'nuvioSignIn');if(t){e.preventDefault();signTab=t;tabFor='nuvio'}};
el('accOpen').onclick=function(e){fb(el('accCode').textContent,function(){});var t=window.open(this.href,'nuvioSignIn');if(t){e.preventDefault();signTab=t;tabFor=accId}};
el('accYes').onclick=function(){this.disabled=true;answer(true)};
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
