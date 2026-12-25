package com.nuvio.tv.core.server

import android.content.Context
import com.nuvio.tv.R
import com.nuvio.tv.core.server.ThemeUploadServer.Companion.title
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.domain.model.AppSkin
import org.json.JSONObject

/** The page a phone or computer sends a theme file from. */
internal object ThemeWebPage {

    fun html(base: Context): String {
        val context = base.withAppLocale()
        fun text(id: Int) = context.getString(id).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        fun script(id: Int) = JSONObject.quote(context.getString(id)).replace("<", "\\u003c")
        val appName = text(R.string.app_name)
        val samples = AppSkin.entries.joinToString("") { """<a class="btn" href="${ThemeUploadServer.SAMPLE}${it.name.lowercase()}.json" download>${it.title()}</a>""" }

        return """
<!DOCTYPE html>
<html ${WebPageDirection.htmlAttributes(base)}>
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>$appName - ${text(R.string.my_themes_add)}</title>
<style>
  * { margin: 0; padding: 0; box-sizing: border-box; -webkit-tap-highlight-color: transparent; }
  body { font-family: Inter, -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; background: #0d0d0f; color: #fff; min-height: 100vh; line-height: 1.5; }
  .page { max-width: 600px; margin: 0 auto; padding: 2rem 1.25rem 4rem; }
  .logo { display: block; height: 40px; margin: 0 auto 2rem; }
  h1 { font-size: 1.35rem; }
  h2 { font-size: 1rem; margin-top: 2.5rem; }
  p { color: #b3b3b8; font-size: 0.95rem; margin-top: 0.25rem; }
  .row { display: flex; flex-wrap: wrap; gap: 0.75rem; margin-top: 1rem; }
  .btn { flex: 1; min-width: 7rem; text-align: center; background: #1c2126; border: 0; border-radius: 100px; padding: 0.9rem 1.2rem; color: #fff; font-size: 0.95rem; font-weight: 600; text-decoration: none; cursor: pointer; }
  .main, .btn:hover, .btn:focus-visible { background: #fff; color: #111; }
  input[type=file] { position: absolute; opacity: 0; width: 1px; height: 1px; }
  input:focus-visible + .btn { outline: 3px solid #42a5f5; }
  #status { min-height: 1.5rem; margin-top: 1rem; text-align: center; color: #87efac; overflow-wrap: anywhere; }
  #status.bad { color: #ff8a94; }
</style>
</head>
<body>
<div class="page">
  <img src="/logo.png" alt="$appName" class="logo">
  <h1>${text(R.string.my_themes_add)}</h1>
  <p>${text(R.string.my_themes_web_about)}</p>
  <div class="row">
    <input id="file" type="file" accept=".json,application/json">
    <label class="btn main" for="file">${text(R.string.my_themes_web_choose)}</label>
  </div>
  <div id="status" role="status"></div>
  <h2>${text(R.string.my_themes_web_start)}</h2>
  <p>${text(R.string.my_themes_web_start_about)}</p>
  <div class="row">$samples</div>
</div>
<script>
const input = document.getElementById('file'), status = document.getElementById('status');
function show(text, bad) { status.textContent = text; status.className = bad ? 'bad' : ''; }
input.addEventListener('change', async () => {
  const file = input.files[0];
  if (!file) return;
  show(${script(R.string.web_subtitle_font_uploading)}, false);
  try {
    const answer = await fetch('/api/theme', { method: 'POST', headers: { 'X-Nuvio-Theme': '1' }, body: file });
    const got = await answer.json();
    if (answer.ok) show(${script(R.string.web_subtitle_font_added)} + ': ' + got.name, false);
    else show(got.error === 'full' ? ${script(R.string.my_themes_full)} : ${script(R.string.my_themes_web_wrong)}, true);
  } catch (e) { show(${script(R.string.web_subtitle_font_connection_error)}, true); }
  input.value = '';
});
</script>
${WebPageDirection.AUTO_DIRECTION_SCRIPT}
</body>
</html>
""".trimIndent()
    }
}
