package com.nuvio.tv.core.server

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import com.nuvio.tv.R
import com.nuvio.tv.core.server.ThemeUploadServer.Companion.title
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.domain.model.AppSkin
import com.nuvio.tv.ui.theme.NuvioSkins
import com.nuvio.tv.ui.theme.ThemeColorPalette
import com.nuvio.tv.ui.theme.ThemeFile
import com.nuvio.tv.ui.theme.UserTheme
import java.util.Locale
import org.json.JSONObject

/** The page a phone or computer opens to add a theme file, or to make a theme: pick its colours and corners, and the TV shows each change. */
internal object ThemeWebPage {

    /** What can be picked: its name in the page's script, and its label. */
    private val COLORS = listOf(
        "background" to R.string.my_themes_web_page, "panel" to R.string.my_themes_web_panel, "card" to R.string.my_themes_web_card,
        "accent" to R.string.my_themes_web_accent, "ring" to R.string.my_themes_web_ring, "menu" to R.string.my_themes_web_menu,
        "text2" to R.string.my_themes_web_quiet
    )
    private val CORNERS = listOf("buttons" to R.string.my_themes_web_buttons, "rows" to R.string.my_themes_web_rows, "dialogs" to R.string.my_themes_web_windows)

    /** The built-in themes to start from: the file, and its colours as [base] makes them, for the pickers and the preview. */
    private fun starts(base: ThemeColorPalette) = JSONObject().apply {
        AppSkin.entries.forEach { id ->
            val skin = NuvioSkins.of(id, base)
            val p = skin.palette
            val colors = mapOf(
                "background" to p.background, "panel" to p.panel, "card" to p.backgroundCard, "accent" to p.secondary, "ring" to p.focusRing,
                "menu" to (skin.navFocus?.fill ?: Color.White), "text2" to skin.textSecondary // theme-check: ok: Classic's highlighted menu row
            )
            put(id.title(), JSONObject()
                .put("file", JSONObject(ThemeFile.write(UserTheme("-", "", NuvioSkins.spec(id)))))
                .put("colors", JSONObject(colors.mapValues { (_, c) -> hex(c.compositeOver(p.background)) })))
        }
    }

    private fun hex(color: Color) = "#%06X".format(Locale.ROOT, color.toArgb() and 0xFFFFFF)

    /** The made-up films' pictures (ThemeHome.kt's): sky, glow, light, and three hills from far to near. The last is the page's own. */
    private val FILMS = listOf(
        listOf("#1e4a8c", "#d81b60", "#ffb74d", "#7d2147", "#451a3a", "#060a1c"), listOf("#1c4f8f", "#3f9a45", "#64b5f6", "#1b5630", "#0b3428", "#04091a"),
        listOf("#8a2323", "#e53935", "#ffa726", "#8c1a17", "#4f0c0a", "#1c0303"), listOf("#4a1f7a", "#8e24aa", "#f06292", "#4d1569", "#2b0a45", "#0c0416"),
        listOf("#4a1f7a", "#d81b60", "#ffb74d", "#7d2147", "#451a3a", "#120a1c")
    )
    private const val HERO = 4

    private fun scenery(film: Int): String {
        val (sky, glow, light, far) = FILMS[film]
        val sun = if (film == HERO) 128 else 198
        return """<svg viewBox="0 0 320 180" preserveAspectRatio="xMidYMid slice"><defs><linearGradient id="f$film" x2="0" y2="1"><stop stop-color="$sky"/><stop offset=".45" stop-color="$glow"/><stop offset=".8" stop-color="$light"/></linearGradient>""" +
            """<radialGradient id="g$film"><stop stop-color="$light"/><stop offset="1" stop-color="$light" stop-opacity="0"/></radialGradient></defs><path fill="url(#f$film)" d="M0 0h320v180H0z"/>""" +
            """<circle cx="$sun" cy="90" r="80" fill="url(#g$film)"/><circle cx="$sun" cy="90" r="21" fill="#ffe3b8"/>""" +
            """<path fill="$far" d="M0 112C80 83 128 140 192 108S288 90 320 104v76H0z"/><path fill="${FILMS[film][4]}" d="M0 137C80 115 128 158 192 131S288 115 320 126v54H0z"/>""" +
            """<path fill="${FILMS[film][5]}" d="M0 151C80 137 128 166 192 157S288 155 320 162v18H0z"/></svg>"""
    }

    fun html(base: Context, palette: ThemeColorPalette): String {
        val context = base.withAppLocale()
        fun text(id: Int) = context.getString(id).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        fun script(id: Int) = JSONObject.quote(context.getString(id)).replace("<", "\\u003c")
        val appName = text(R.string.app_name)
        val starts = AppSkin.entries.joinToString("") { """<label class="start"><input type="radio" name="start" value="${it.title()}"><i data-start="${it.title()}"><b></b><b></b><b></b></i><span>${it.title()}</span></label>""" }
        val colors = COLORS.joinToString("") { (key, label) -> """<label class="color"><input type="color" id="c-$key"><i id="s-$key"></i><span>${text(label)}<small id="h-$key" dir="ltr"></small></span></label>""" }
        val corners = CORNERS.joinToString("") { (key, label) -> """<label class="slide"><i id="k-$key"></i><span>${text(label)}</span><input type="range" min="0" max="40" id="r-$key"></label>""" }
        val cards = listOf(R.string.genre_adventure, R.string.genre_mystery, R.string.genre_drama, R.string.genre_fantasy).withIndex().joinToString("") { (i, genre) ->
            """<div class="tile${if (i == 0) " lit" else ""}">${scenery(i)}<span><b>${text(genre)}</b><small>${text(R.string.nav_series)}</small></span></div>"""
        }

        return """
<!DOCTYPE html>
<html ${WebPageDirection.htmlAttributes(base)}>
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>$appName - ${text(R.string.my_themes_add)}</title>
<style>
  * { margin: 0; padding: 0; box-sizing: border-box; -webkit-tap-highlight-color: transparent; }
  body { font-family: Inter, -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; background: #0b0b0e; color: #fff; min-height: 100vh; line-height: 1.4; }
  .page { max-width: 1160px; margin: 0 auto; padding: 1.25rem 1.25rem 8.5rem; }
  header { display: flex; align-items: center; gap: 1rem; margin-bottom: 1rem; }
  .logo { display: block; height: 32px; }
  h1 { font-size: 1.05rem; font-weight: 600; margin-inline-start: auto; text-align: end; }
  h2 { font-size: 1.05rem; font-weight: 650; margin-bottom: 0.85rem; }
  p { color: #a9a9b3; font-size: 0.9rem; }
  section { background: #15161b; border: 1px solid #23252d; border-radius: 22px; padding: 1.1rem; margin-top: 1rem; }
  .see { position: sticky; top: 0; z-index: 2; background: #0b0b0e; padding: 0.5rem 0 0.75rem; }
  .btn { flex: 1; display: block; text-align: center; background: #24262f; border: 0; border-radius: 100px; padding: 0.9rem 1.2rem; color: #fff; font: 600 0.95rem inherit; font-family: inherit; cursor: pointer; }
  .main { background: #fff; color: #111; }
  .file { position: absolute; opacity: 0; width: 1px; height: 1px; }
  .btn:focus-visible, .file:focus-visible + .btn, .start input:focus-visible + i, .color input:focus-visible + i, .switch input:focus-visible + i { outline: 3px solid #42a5f5; outline-offset: 3px; }

  /* The themes to start from */
  .starts { display: grid; grid-template-columns: repeat(${AppSkin.entries.size}, 1fr); gap: 0.75rem; }
  .start { position: relative; cursor: pointer; text-align: center; font-size: 0.9rem; color: #a9a9b3; }
  .start input { position: absolute; opacity: 0; }
  .start i { display: block; position: relative; height: 0; padding-top: 60%; border-radius: 14px; border: 1px solid #34363f; margin-bottom: 0.4rem; overflow: hidden; }
  .start b { position: absolute; }
  .start b:nth-child(1) { left: 10%; top: 16%; width: 34%; height: 16%; border-radius: 9px; }
  .start b:nth-child(2) { left: 10%; bottom: 16%; width: 37%; height: 36%; border-radius: 6px; }
  .start b:nth-child(3) { right: 10%; bottom: 16%; width: 37%; height: 36%; border-radius: 6px; }
  .start input:checked + i { box-shadow: 0 0 0 2px #15161b, 0 0 0 4px #fff; }
  .start input:checked ~ span { color: #fff; font-weight: 600; }

  /* Colors: the whole tile opens the picker */
  .colors { display: grid; grid-template-columns: 1fr 1fr; gap: 0.6rem; }
  .color { position: relative; display: flex; align-items: center; gap: 0.75rem; min-height: 4rem; padding: 0.6rem 0.75rem; background: #1d1f26; border-radius: 16px; font-size: 0.9rem; line-height: 1.25; hyphens: auto; overflow-wrap: anywhere; }
  .color input { position: absolute; inset: 0; width: 100%; height: 100%; opacity: 0; cursor: pointer; }
  .color i { flex: none; width: 2.4rem; height: 2.4rem; border-radius: 50%; border: 2px solid rgba(255,255,255,.28); }
  .color small { display: block; color: #a9a9b3; font-size: 0.78rem; margin-top: 0.15rem; }

  /* Corners */
  .slide, .switch { display: flex; align-items: center; gap: 0.9rem; min-height: 3.4rem; font-size: 0.95rem; }
  .slide i { flex: none; width: 1.9rem; height: 1.9rem; border: solid #fff; border-width: 3px 0 0 3px; }
  .slide span { flex: 1 1 30%; min-width: 0; overflow-wrap: anywhere; }
  .slide input { flex: 1 1 45%; min-width: 0; height: 2.75rem; accent-color: #fff; cursor: pointer; }
  .switch { position: relative; cursor: pointer; border-top: 1px solid #23252d; margin-top: 0.4rem; padding-top: 0.4rem; }
  .switch span { flex: 1; }
  .switch input { position: absolute; opacity: 0; }
  .switch i { flex: none; width: 3.2rem; height: 1.9rem; border-radius: 1rem; background: #34363f; padding: 0.2rem; transition: background .15s; }
  .switch i::after { content: ''; display: block; width: 1.5rem; height: 1.5rem; border-radius: 50%; background: #fff; transition: margin .15s, background .15s; }
  .switch input:checked + i { background: #fff; }
  .switch input:checked + i::after { margin-inline-start: 1.3rem; background: #15161b; }

  .names { display: grid; grid-template-columns: 1fr 1fr; gap: 0.75rem; }
  .names label { font-size: 0.85rem; color: #a9a9b3; }
  .names input { display: block; width: 100%; margin-top: 0.35rem; background: #1d1f26; color: #fff; border: 1px solid #34363f; border-radius: 14px; padding: 0.75rem 0.9rem; font: 1rem inherit; font-family: inherit; }
  .names input:focus { outline: 0; border-color: #fff; }

  /* The small Home (ThemeHome.kt). --d is one dp of a TV 960 wide, so corners look as they will there. */
  #look { position: relative; height: 0; padding-top: 56.25%; border-radius: 16px; overflow: hidden; background: var(--background); box-shadow: 0 0 0 1px #34363f, 0 18px 50px rgba(0,0,0,.5); color: #fff; line-height: 1.3; user-select: none; }
  #look > * { position: absolute; }
  #look svg { display: block; width: 100%; height: 100%; }
  #look .art { top: 0; inset-inline-end: 0; width: 73%; height: 72%; }
  #look .art::after { content: ''; position: absolute; inset: -2px; background: linear-gradient(to top, var(--background), transparent 65%), linear-gradient(to right, var(--background), transparent 70%); }
  [dir=rtl] #look .art::after { background: linear-gradient(to top, var(--background), transparent 65%), linear-gradient(to left, var(--background), transparent 70%); }
  [dir=rtl] #look .art svg { transform: scaleX(-1); }
  #look .side { inset-inline-start: calc(28 * var(--d)); top: 50%; transform: translateY(-50%); display: grid; gap: calc(26 * var(--d)); }
  #look .side i { width: calc(24 * var(--d)); height: calc(24 * var(--d)); border-radius: 50%; background: var(--text2); opacity: .75; }
  #look .side i:first-child { background: #fff; opacity: 1; box-shadow: 0 0 0 calc(9 * var(--d)) var(--card); }
  #look .hero { inset-inline-start: calc(104 * var(--d)); top: calc(66 * var(--d)); width: calc(420 * var(--d)); }
  #look .hero b { display: block; font-size: calc(40 * var(--d)); font-weight: 650; line-height: 1.15; max-height: 2.3em; overflow: hidden; overflow-wrap: anywhere; }
  #look .hero small { display: block; font-size: calc(17 * var(--d)); margin: calc(12 * var(--d)) 0 calc(16 * var(--d)); color: var(--text2); }
  #look .hero span { display: inline-block; font-size: calc(16 * var(--d)); font-weight: 600; padding: calc(10 * var(--d)) calc(22 * var(--d)); margin-inline-end: calc(12 * var(--d)); border-radius: var(--buttons); background: var(--card); }
  #look .hero .act { background: var(--accent); color: var(--accent-text); }
  #look .menu { top: calc(32 * var(--d)); inset-inline-end: calc(32 * var(--d)); width: calc(280 * var(--d)); padding: calc(22 * var(--d)); display: grid; gap: calc(12 * var(--d)); background: var(--panel); border-radius: var(--dialogs); font-size: calc(17 * var(--d)); box-shadow: 0 0 0 1px rgba(255,255,255,.12); }
  #look .menu > * { display: flex; align-items: center; justify-content: space-between; padding: calc(11 * var(--d)) calc(16 * var(--d)); border-radius: var(--rows); background: var(--card); white-space: nowrap; overflow: hidden; }
  #look .menu .on { justify-content: center; background: var(--menu); color: var(--menu-text); border-radius: var(--buttons); font-weight: 600; }
  #look .menu .ring { box-shadow: 0 0 0 calc(3 * var(--d)) var(--ring); }
  #look .menu i { flex: none; width: calc(40 * var(--d)); height: calc(22 * var(--d)); border-radius: calc(11 * var(--d)); background: rgba(255,255,255,.22); padding: calc(3 * var(--d)); }
  #look .menu i::after { content: ''; display: block; width: calc(16 * var(--d)); height: calc(16 * var(--d)); border-radius: 50%; background: #fff; }
  #look .menu .ring i { background: var(--accent); }
  #look .menu .ring i::after { margin-inline-start: auto; background: var(--accent-text); }
  #look .row { inset-inline: calc(104 * var(--d)) calc(32 * var(--d)); bottom: calc(26 * var(--d)); }
  #look .row > b { display: block; font-size: calc(22 * var(--d)); font-weight: 650; margin-bottom: calc(12 * var(--d)); }
  #look .row > div { display: grid; grid-template-columns: repeat(4, 1fr); gap: calc(16 * var(--d)); }
  #look .tile { min-width: 0; border-radius: calc(12 * var(--d)); overflow: hidden; background: var(--card); }
  #look .tile svg { height: calc(100 * var(--d)); }
  #look .tile span { display: block; padding: calc(8 * var(--d)) calc(12 * var(--d)); font-size: calc(15 * var(--d)); white-space: nowrap; }
  #look .tile small { display: block; font-size: calc(13 * var(--d)); color: var(--text2); }
  #look .lit { box-shadow: 0 0 0 calc(3 * var(--d)) var(--ring); }
  #look .lit.glow { box-shadow: 0 0 0 calc(3 * var(--d)) var(--ring), 0 0 calc(26 * var(--d)) calc(4 * var(--d)) var(--ring); }

  .bar { position: fixed; z-index: 3; inset: auto 0 0 0; background: #0b0b0e; border-top: 1px solid #23252d; padding: 0.5rem 1.25rem 1rem; }
  .bar div { max-width: 600px; margin: 0 auto; display: flex; gap: 0.75rem; }
  #status { min-height: 1.6rem; justify-content: center; color: #87efac; font-size: 0.9rem; overflow-wrap: anywhere; }
  #status.bad { color: #ff8a94; }

  @media (min-width: 900px) {
    .page { padding-top: 2rem; }
    .logo { height: 40px; }
    h1 { font-size: 1.5rem; }
    main { display: grid; grid-template-columns: minmax(0, 1.35fr) minmax(0, 1fr); gap: 2rem; align-items: start; }
    .see { top: 1.5rem; padding: 0; }
    [hidden] + section { margin-top: 0; }
  }
  /* Room for a long word beside the color. */
  @media (max-width: 429px) { .color { gap: 0.55rem; padding: 0.6rem; font-size: 0.82rem; } .color i { width: 2rem; height: 2rem; } }
  @media (max-width: 379px) { .colors { grid-template-columns: 1fr; } }
  /* A phone on its side: the preview would take the whole screen. */
  @media (max-width: 899px) and (max-height: 560px) { .see { position: static; } }
</style>
</head>
<body>
<div class="page">
  <header><img src="/logo.png" alt="$appName" class="logo"><h1>${text(R.string.my_themes_web_make)}</h1></header>
  <main>
    <div class="see">
      <div id="look" aria-hidden="true">
        <div class="art">${scenery(HERO)}</div>
        <div class="side"><i></i><i></i><i></i><i></i></div>
        <div class="hero"><b id="title"></b><small>${text(R.string.genre_adventure)} · ${text(R.string.genre_fantasy)}</small><span class="act">${text(R.string.hero_play)}</span><span>${text(R.string.tmdb_details_title)}</span></div>
        <div class="menu"><span class="on">${text(R.string.nav_settings)}</span><span class="ring">${text(R.string.playback_section_subtitles)}<i></i></span><span>${text(R.string.playback_section_up_next)}<i></i></span></div>
        <div class="row"><b>${text(R.string.continue_watching)}</b><div>$cards</div></div>
      </div>
    </div>
    <div>
      <p id="about">${text(R.string.my_themes_web_make_about)}</p>
      <section><h2>${text(R.string.my_themes_web_start)}</h2><div class="starts" role="radiogroup" aria-label="${text(R.string.my_themes_web_start)}">$starts</div></section>
      <section><h2>${text(R.string.my_themes_web_colors)}</h2><div class="colors">$colors</div></section>
      <section>
        <h2>${text(R.string.my_themes_web_corners)}</h2>
        $corners
        <label class="switch"><span>${text(R.string.my_themes_web_glow)}</span><input type="checkbox" id="glow"><i></i></label>
      </section>
      <section class="names">
        <label>${text(R.string.my_themes_web_name)}<input type="text" id="name" maxlength="${ThemeFile.MAX_NAME}"></label>
        <label>${text(R.string.my_themes_web_maker)}<input type="text" id="author" maxlength="${ThemeFile.MAX_NAME}"></label>
      </section>
      <section>
        <h2>${text(R.string.my_themes_web_file)}</h2>
        <input id="file" class="file" type="file" accept=".json,application/json">
        <label class="btn" for="file">${text(R.string.my_themes_web_choose)}</label>
      </section>
    </div>
  </main>
</div>
<div class="bar">
  <div id="status" role="status"></div>
  <div><button class="btn" id="save">${text(R.string.my_themes_web_save)}</button><button class="btn main" id="add">${text(R.string.my_themes_web_add)}</button></div>
</div>
<script>
const starts = ${starts(palette).toString().replace("<", "\\u003c")};
const el = id => document.getElementById(id);
const COLORS = ${COLORS.joinToString(",", "[", "]") { "'${it.first}'" }}, CORNERS = ${CORNERS.joinToString(",", "[", "]") { "'${it.first}'" }};
let picked = {}; // Only what was changed: the rest stays as the theme it starts from, so it still follows the accent
const status = el('status');
function show(text, bad) { status.textContent = text; status.className = bad ? 'bad' : ''; }
const ink = c => { const v = i => { const x = parseInt(c.substr(i, 2), 16) / 255; return x <= .04 ? x / 12.92 : ((x + .055) / 1.055) ** 2.4; };
  return .2126 * v(1) + .7152 * v(3) + .0722 * v(5) > .18 ? '#000' : '#fff'; };
const YOURS = ${script(R.string.my_themes_yours)};
const from = () => starts[document.querySelector('[name=start]:checked').value];
function look() {
  const s = el('look').style;
  COLORS.forEach(k => {
    const c = el('c-' + k).value;
    s.setProperty('--' + k, c);
    el('s-' + k).style.background = c;
    el('h-' + k).textContent = c.toUpperCase();
  });
  CORNERS.forEach(k => {
    const v = +el('r-' + k).value;
    s.setProperty('--' + k, v === 40 && k !== 'dialogs' ? '999px' : 'calc(' + v + ' * var(--d))');
    el('k-' + k).style.borderTopLeftRadius = v * .7 + 'px';
  });
  s.setProperty('--menu-text', ink(el('c-menu').value));
  s.setProperty('--accent-text', ink(el('c-accent').value));
  document.querySelector('.lit').classList.toggle('glow', el('glow').checked);
  el('title').textContent = el('name').value.trim() || YOURS;
  changed = true;
  if (!showing) showing = tell();
}
// The TV shows the theme as it is made: one try at a time, always the newest. A lost one doesn't matter, the next follows.
let changed = false, showing = null;
const post = (path, body) => fetch(path, { method: 'POST', headers: { 'X-Nuvio-Theme': '1' }, body });
async function tell() {
  while (changed) {
    changed = false;
    try { await post('/api/try', made()); } catch (e) { }
    await new Promise(r => setTimeout(r, 80));
  }
  showing = null;
}
function start() {
  const shapes = from().file.shapes;
  picked = {};
  COLORS.forEach(k => { el('c-' + k).value = from().colors[k]; });
  CORNERS.forEach(k => { el('r-' + k).value = shapes[k] === 'round' ? 40 : shapes[k]; });
  el('glow').checked = from().file.effects.glow;
  look();
}
function fit() { el('look').style.setProperty('--d', el('look').clientWidth / 960 + 'px'); }
document.querySelectorAll('[data-start]').forEach(i => {
  const c = starts[i.dataset.start].colors, parts = i.children;
  i.style.background = c.background;
  parts[0].style.background = c.accent;
  parts[1].style.background = parts[2].style.background = c.card;
  parts[1].style.boxShadow = '0 0 0 2px ' + c.ring;
});
document.querySelectorAll('[name=start]').forEach((r, i) => { r.checked = i === 0; r.addEventListener('change', start); });
COLORS.forEach(k => el('c-' + k).addEventListener('input', () => { picked[k] = true; look(); }));
CORNERS.forEach(k => el('r-' + k).addEventListener('input', () => { picked[k] = true; look(); }));
el('glow').addEventListener('change', look);
el('name').addEventListener('input', look);
addEventListener('resize', fit);
function made() {
  const t = JSON.parse(JSON.stringify(from().file));
  t.name = el('name').value.trim() || YOURS;
  t.author = el('author').value.trim();
  COLORS.filter(k => picked[k]).forEach(k => {
    const c = el('c-' + k).value;
    if (k === 'menu') { t.menus.highlighted = { fill: c, text: ink(c) === '#000' ? '#000000' : '#FFFFFF' }; return; }
    t.colors[k] = c;
    if (k === 'accent') t.colors.onAccent = ink(c) === '#000' ? '#000000' : '#FFFFFF';
    if (k === 'ring') delete t.controls.ring;
    if (k === 'panel') delete t.panels;
    if (k === 'background') { delete t.pageLight; t.effects.litPages = false; }
    if (k === 'card') { delete t.colors.inset; delete t.pages; }
  });
  if (picked.accent || picked.card) t.colors.highlight = 'mix(' + el('c-card').value + ', ' + (picked.accent ? el('c-accent').value : 'accent') + ', 20)'; // A highlighted row; the word accent is the profile's
  CORNERS.filter(k => picked[k]).forEach(k => { const v = +el('r-' + k).value; t.shapes[k] = v === 40 && k !== 'dialogs' ? 'round' : v; });
  t.effects.glow = el('glow').checked;
  return JSON.stringify(t, null, 2);
}
async function send(body) {
  show(${script(R.string.web_subtitle_font_uploading)}, false);
  try {
    changed = false;
    await showing; // Or a late try would cover what is added now
    const answer = await post('/api/theme', body);
    const got = await answer.json();
    if (answer.ok) show(${script(R.string.my_themes_added)}.replace('%1${'$'}s', () => got.name), false);
    else show(got.error === 'full' ? ${script(R.string.my_themes_full)} : ${script(R.string.my_themes_web_wrong)}, true);
  } catch (e) { show(${script(R.string.web_subtitle_font_connection_error)}, true); }
}
el('file').addEventListener('change', async () => { const f = el('file').files[0]; if (f && f.size > ${ThemeFile.MAX_BYTES}) show(${script(R.string.my_themes_web_wrong)}, true); else if (f) await send(f); el('file').value = ''; });
el('add').addEventListener('click', () => send(made()));
el('save').addEventListener('click', () => {
  const a = document.createElement('a'), t = made(), name = JSON.parse(t).name.replace(/[\\/:*?"<>|.]/g, ' ').trim() + '.json';
  if (window.NuvioApp) return NuvioApp.save(name, t); // Opened inside the app (MobileThemeMaker)
  a.href = URL.createObjectURL(new Blob([t], { type: 'application/json' }));
  a.download = name;
  a.click();
  setTimeout(() => URL.revokeObjectURL(a.href), 10000);
});
// The keyboard took half the page: the box typed in goes back in view, above the bar.
addEventListener('resize', () => { const at = document.activeElement; if (at && at.type === 'text') at.scrollIntoView({ block: 'center' }); });
fit();
start();
if (window.NuvioApp) el('about').hidden = true; // It speaks of the TV
</script>
${WebPageDirection.AUTO_DIRECTION_SCRIPT}
</body>
</html>
""".trimIndent()
    }
}
