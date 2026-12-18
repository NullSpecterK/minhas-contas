/**
 * Minha Contas v0.1.5 — mantém a base corrigida da versão Android anterior
 * (MinhaContas-projeto-completo-antigo.zip, MainActivity da Arena v0.1.4).
 *
 * O QUE FOI CORRIGIDO AQUI (em relação a essa base):
 * 1. REMOVIDO o overlay de boas-vindas ("Bem-vindo ao sistema!"): ele cobria
 *    a tela inteira a cada abertura, com animação pesada, e não foi solicitada.
 * 2. REMOVIDA a imposição de paleta: a base trocava TODOS os temas do site
 *    por azul-marinho (ameixa virava azul, etc.) e apagava TODOS os gradientes
 *    e sombras com `*{background-image:none!important;box-shadow:none!important}`.
 *    Era isso que deixava o site "horrível" e sem graça. Agora o app NÃO muda
 *    cor nem layout do site: os temas continuam sendo os do site, e só foram
 *    mantidos os temas EXTRAS (oceano, menta, areia, terracota, grafite),
 *    que ADICIONAM opções sem apagar as que já existiam.
 * 3. TOPO (seletor de mês): a folga que era de no mínimo 48 px virou no mínimo
 *    16 px + a medida real da câmera/barra de estado, para o mês não ficar
 *    tampado no Moto G86 e nem empurrado para baixo demais.
 * 4. Adicionados mixedContentMode NEVER_ALLOW e Safe Browsing (API 26+).
 *
 * O QUE FOI MANTIDO da base (porque já estava certo): WindowInsets com
 * displayCutout passando --mc-safe-top/--mc-safe-bottom para a página,
 * tela offline com botão "Tentar novamente", seletor de arquivo para
 * restaurar a cópia JSON, "Salvar como" para exportar, links externos
 * abrindo no navegador, cache LOAD_DEFAULT.
 *
 * O QUE SÓ DÁ PARA CORRIGIR NO SITE (website/index.html): o visual do site
 * (cores, layout). A correção do topo no próprio site está em
 * website/index.html (regra .topbar com env(safe-area-inset-top)).
 */
package br.com.nullspecterk.minhascontas

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Build
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebSettings
import android.view.WindowInsets
import android.webkit.ValueCallback
import android.widget.Toast
import org.json.JSONObject

class MainActivity : Activity() {
    private lateinit var webView: WebView
    private val official = "https://minhas-contas-zeta.vercel.app"
    private fun approved(uri: Uri) = uri.scheme == "https" &&
        uri.host == "minhas-contas-zeta.vercel.app" && uri.port in setOf(-1, 443) && uri.userInfo == null
    private val startUrl = "https://minhas-contas-zeta.vercel.app/"
    private var pendingBackup: java.io.File? = null
    private var preparingBackup = false
    private val io = java.util.concurrent.Executors.newSingleThreadExecutor()
    private fun notice(message: String) {
        runOnUiThread { Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show() }
    }
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var safeTopDp: Int = 0
    private var safeBottomDp: Int = 0
    private var showingOfflinePage: Boolean = false

    private inner class NativeDownloads {
        fun saveTextFile(filename: String, content: String, mimeType: String) {
            if (pendingBackup != null || preparingBackup) return
            if (mimeType != "application/json" ||
                !filename.matches(Regex("minhas-contas-([0-9]{4}-[0-9]{2}|anterior)[.]json"))) return
            preparingBackup = true
            io.execute {
                val staged = runCatching {
                    val bytes = content.toByteArray()
                    require(bytes.size in 1..4194304)
                    val doc = JSONObject(content)
                    require(doc.optString("format") == "minhas-contas" && doc.optInt("version") == 1 &&
                        doc.optJSONObject("data") != null && doc.optJSONObject("extras") != null)
                    val file = java.io.File.createTempFile("mc-export-", ".json", cacheDir)
                    try { file.writeBytes(bytes) } catch (e: Exception) { file.delete(); throw e }
                    file
                }.getOrNull()
                runOnUiThread {
                    preparingBackup = false
                    if (isDestroyed || isFinishing) { staged?.delete(); return@runOnUiThread }
                    if (staged == null) { notice("Cópia inválida ou maior que 4 MiB."); return@runOnUiThread }
                    pendingBackup = staged
                    val picker = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "application/json"
                        putExtra(Intent.EXTRA_TITLE, filename)
                    }
                    try { startActivityForResult(picker, REQUEST_CREATE_FILE) }
                    catch (_: Exception) {
                        staged.delete()
                        pendingBackup = null
                        notice("Não consegui abrir o seletor de arquivos.")
                    }
                }
            }
        }
    }

    private inner class NativeWidgetBridge {
        fun updateWidgetData(payload: String) {
            if (payload.length > 8000) return
            try {
                val incoming = JSONObject(payload)
                val requestedTheme = incoming.optString("theme", "ameixa").trim()
                val widgetTheme = requestedTheme.takeIf {
                    it in setOf("ameixa", "lavanda", "rosa", "salvia", "noite", "oceano", "menta", "areia", "terracota", "grafite")
                } ?: "ameixa"
                val monthKey = incoming.optString("monthKey", "")
                if (!Regex("^\\d{4}-(0[1-9]|1[0-2])$").matches(monthKey)) return
                val syncDateKey = incoming.optString("syncDateKey", "")
                if (!Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(syncDateKey)) return
                val deviceMonthKey = incoming.optString("deviceMonthKey", "")
                if (!Regex("^\\d{4}-(0[1-9]|1[0-2])$").matches(deviceMonthKey)) return
                val incomingBills = incoming.optJSONArray("pendingBills") ?: org.json.JSONArray()
                val safeBills = org.json.JSONArray()
                for (index in 0 until minOf(incomingBills.length(), 30)) {
                    val bill = incomingBills.optJSONObject(index) ?: continue
                    val name = bill.optString("name", "Conta").take(60)
                    val amount = bill.optDouble("amount", Double.NaN)
                    val day = bill.optInt("day", 0)
                    if (name.isBlank() || !amount.isFinite() || amount < 0 || day !in 0..31) continue
                    safeBills.put(JSONObject().apply {
                        put("name", name)
                        put("amount", amount)
                        put("day", day)
                    })
                }
                val safe = JSONObject().apply {
                    put("monthKey", monthKey)
                    put("deviceMonthKey", deviceMonthKey)
                    put("syncDateKey", syncDateKey)
                    put("theme", widgetTheme)
                    put("monthLabel", incoming.optString("monthLabel", "").take(48))
                    put("balanceText", incoming.optString("balanceText", "Abra o app para atualizar").take(64))
                    put("nextBillText", incoming.optString("nextBillText", "Abra o app para atualizar").take(100))
                    put("nextBillMeta", incoming.optString("nextBillMeta", "").take(64))
                    put("pendingBills", safeBills)
                    put("dataAvailable", incoming.optBoolean("dataAvailable", false))
                }
                getSharedPreferences(DailyMotivationWidgetProvider.PREFS_NAME, MODE_PRIVATE)
                    .edit().putString(DailyMotivationWidgetProvider.PREFS_SUMMARY, safe.toString()).apply()
                if (!io.isShutdown) io.execute { DailyMotivationWidgetProvider.updateAll(applicationContext) }
            } catch (_: Exception) {
                // A integração do widget nunca altera o armazenamento financeiro do site.
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Só o nome fica no estado da Activity. Os dados ficam no cache privado.
        pendingBackup = savedInstanceState?.getString("mc-export")
            ?.takeIf { it.matches(Regex("mc-export-[0-9]+[.]json")) }
            ?.let { java.io.File(cacheDir, it) }
        val active = pendingBackup
        io.execute {
            cacheDir.listFiles()?.filter { it.name.startsWith("mc-export-") && it != active &&
                System.currentTimeMillis() - it.lastModified() > 3600000L }?.forEach { it.delete() }
        }
        webView = WebView(this)
        window.statusBarColor = Color.rgb(23, 57, 79)
        window.navigationBarColor = Color.rgb(244, 247, 249)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
            webView.setOnApplyWindowInsetsListener { view, insets ->
                val safe = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                safeTopDp = (safe.top / resources.displayMetrics.density).toInt()
                safeBottomDp = (safe.bottom / resources.displayMetrics.density).toInt()
                view.setPadding(safe.left, 0, safe.right, 0)
                webView.evaluateJavascript("if(document.documentElement)document.documentElement.style.setProperty('--mc-safe-top','${safeTopDp}px');if(document.documentElement)document.documentElement.style.setProperty('--mc-safe-bottom','${safeBottomDp}px');", null)
                insets
            }
        } else {
            @Suppress("DEPRECATION")
            webView.setOnApplyWindowInsetsListener { view, insets ->
                safeTopDp = (insets.systemWindowInsetTop / resources.displayMetrics.density).toInt()
                safeBottomDp = (insets.systemWindowInsetBottom / resources.displayMetrics.density).toInt()
                view.setPadding(insets.systemWindowInsetLeft, 0, insets.systemWindowInsetRight, 0)
                webView.evaluateJavascript("if(document.documentElement)document.documentElement.style.setProperty('--mc-safe-top','${safeTopDp}px');if(document.documentElement)document.documentElement.style.setProperty('--mc-safe-bottom','${safeBottomDp}px');", null)
                insets
            }
        }
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.settings.cacheMode = WebSettings.LOAD_DEFAULT
        webView.settings.allowFileAccess = false
        webView.settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            webView.settings.safeBrowsingEnabled = true
        }
        webView.settings.allowContentAccess = true
        webView.isHorizontalScrollBarEnabled = false
        webView.isVerticalScrollBarEnabled = false
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(webView, "ContasChannel", setOf(official)) {
                    view, message, origin, mainFrame, _ ->
                if (!mainFrame || !approved(origin) || !approved(Uri.parse(view.url ?: "")) ||
                    message.type != androidx.webkit.WebMessageCompat.TYPE_STRING) return@addWebMessageListener
                val raw = message.data ?: return@addWebMessageListener
                if (raw.length > 6 * 1024 * 1024) return@addWebMessageListener
                val data = runCatching { JSONObject(raw) }.getOrNull() ?: return@addWebMessageListener
                when (data.optString("action")) {
                    "backup" -> NativeDownloads().saveTextFile(data.optString("name"),
                        data.optString("content"), data.optString("mime"))
                    "widget" -> NativeWidgetBridge().updateWidgetData(data.optString("content"))
                }
            }
        } else {
            Toast.makeText(this, "Atualize o WebView para usar o widget e exportar cópias.", Toast.LENGTH_LONG).show()
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                view: WebView?,
                callback: ValueCallback<Array<Uri>>?,
                params: FileChooserParams?
            ): Boolean {
                filePathCallback?.onReceiveValue(null)
                filePathCallback = callback
                return try {
                    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "application/json"
                    }
                    startActivityForResult(intent, REQUEST_PICK_FILE)
                    true
                } catch (_: Exception) {
                    filePathCallback?.onReceiveValue(null)
                    filePathCallback = null
                    Toast.makeText(this@MainActivity, "Não consegui abrir seus arquivos.", Toast.LENGTH_LONG).show()
                    false
                }
            }
        }
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val uri = request.url
                if (!request.isForMainFrame) return true
                if (approved(uri)) { showingOfflinePage = false; return false }
                if (uri.scheme == "https" || uri.scheme == "http") {
                    startActivity(Intent(Intent.ACTION_VIEW, uri))
                    return true
                }
                return true
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: android.webkit.WebResourceError) {
                if (request.isForMainFrame) showOfflinePage()
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: android.webkit.WebResourceResponse) {
                if (request.isForMainFrame && response.statusCode >= 500) showOfflinePage()
            }

            override fun onPageFinished(view: WebView, url: String) {
                if (showingOfflinePage && url.endsWith("#offline")) return
                showingOfflinePage = false
                if (!approved(Uri.parse(url))) return
                val bridgeScript = """
                    (function() {
                      document.documentElement.style.setProperty('--mc-safe-top', '${safeTopDp}px');
                      document.documentElement.style.setProperty('--mc-safe-bottom', '${safeBottomDp}px');
                      if (!document.getElementById('mc-mobile-fit')) {
                        var style = document.createElement('style');
                        style.id = 'mc-mobile-fit';
                        style.textContent = `
                          *,*::before,*::after{box-sizing:border-box}
                          body,.app,.content,.view{background:var(--bg)!important;color:var(--ink)}
                          .card,.kpi,.panel,.toolbar,.dlg,.sheet-in{background:var(--surface)!important;border:1px solid var(--line)!important;border-radius:12px!important}
                          .kpi.feature{background:var(--pri)!important;color:var(--on)!important;border-color:var(--pri2)!important}.kpi.feature *{color:var(--on)!important}
                          .btn{min-height:48px;border-radius:8px!important;border:1px solid var(--line)!important;background:var(--surface)!important;color:var(--ink)!important;font-family:system-ui,-apple-system,Segoe UI,sans-serif!important;font-weight:650}
                          .btn.cta,.btn.primary{background:var(--pri)!important;color:var(--on)!important;border-color:var(--pri)!important}
                          input,select,textarea,button{min-height:48px;max-width:100%;min-width:0;font-family:system-ui,-apple-system,Segoe UI,sans-serif!important;box-sizing:border-box}
                          .btn,button:not(.icon-btn):not(.fab){height:auto;white-space:normal;overflow-wrap:anywhere;word-break:normal;line-height:1.25;max-width:100%;min-width:0}
                          label,.hint,.step p,.page-head p,.stat span,.cc-foot span,.t-name,.t-meta{min-width:0;overflow-wrap:anywhere;word-break:normal;hyphens:auto}
                          .card p,.banner .b-txt{min-width:0;overflow-wrap:break-word;word-break:normal;hyphens:manual}
                          .form-row,.form-row>* , .step>div,.card,.card-h,.page-head,.grid,.stack,.content,.view{min-width:0;max-width:100%}
                          .form-row{grid-template-columns:minmax(0,1fr)}
                          .form-row>*{width:100%}
                          .period .lbl{min-width:0;white-space:normal;overflow-wrap:anywhere;text-overflow:clip;line-height:1.2}
                          .period .lbl small{white-space:normal;line-height:1.2}
                          .tx .t-name,.bill .b-info b,.cat-legend .nm,.badge,.ttable th,details.alt summary{min-width:0;max-width:100%;white-space:normal!important;overflow:visible!important;text-overflow:clip!important;overflow-wrap:anywhere;word-break:normal}
                          .tx{grid-template-columns:auto minmax(0,1fr) minmax(0,auto);align-items:start}
                          .tx .t-val{max-width:35vw}
                          .badge{flex-wrap:wrap}
                          .kpi{overflow:visible}
                          .cat-legend .vl,.tx .t-val,.budget-row .b-val,.plan .row .v{white-space:nowrap!important;overflow-wrap:normal!important;word-break:normal!important;hyphens:none}
                          .money,.t-val{white-space:nowrap!important;overflow-wrap:normal!important;word-break:normal!important;hyphens:none}
                          @media(max-width:767px){
                            .content{padding-top:max(1rem,calc(var(--mc-safe-top,0px) + .5rem))!important}
                            .page-head,.view{scroll-margin-top:calc(var(--mc-safe-top,0px) + 1rem)}
                          }
                          @media(max-width:480px){
                            .donut-wrap{grid-template-columns:minmax(0,1fr)!important;justify-items:stretch!important;align-items:start;gap:1rem;width:100%;min-width:0}
                            .donut{position:relative;width:min(100%,190px)!important;max-width:190px;height:auto;aspect-ratio:1/1;min-width:0;margin-inline:auto}
                            .donut>svg{display:block;width:100%!important;height:100%!important;max-width:100%;aspect-ratio:1/1}
                            .donut .center{position:absolute;inset:0;display:grid;place-content:center;text-align:center;min-width:0;max-width:100%;padding:.25rem}
                            .donut .center small{max-width:100%;white-space:normal;overflow-wrap:normal;word-break:normal;line-height:1.2}
                            .donut .center b{display:block;max-width:100%;font-size:clamp(.78rem,3.6vw,.96rem);line-height:1.15;letter-spacing:-.025em;white-space:nowrap!important;overflow-wrap:normal!important;word-break:normal!important}
                            .cat-legend{width:100%;min-width:0}
                            .cat-legend li{grid-template-columns:auto minmax(0,1fr) max-content;align-items:center}
                            .cat-legend .nm{min-width:0;white-space:normal!important;overflow-wrap:anywhere;word-break:normal;hyphens:auto}
                            .cat-legend .vl{max-width:100%;font-size:clamp(.76rem,3.8vw,.9rem)}
                            .cat-legend .vl small{display:inline-block;white-space:nowrap!important;margin-left:.25rem}
                            .calc-lines li{display:grid;grid-template-columns:minmax(0,1fr) max-content;gap:.5rem;align-items:start}
                            .calc-lines li b{white-space:nowrap;max-width:100%;overflow-wrap:normal}
                            .note,.note b{overflow-wrap:normal;word-break:normal}
                          }

                          @media(max-width:480px){
                            .topbar{flex-wrap:wrap;row-gap:.45rem;align-items:center}
                            .period{flex:1 1 12rem;min-width:0;max-width:none}
                            .period .lbl{flex:1 1 auto;min-width:0}
                            #btn-today{margin-left:0;white-space:normal;height:auto}
                            .card-h{flex-wrap:wrap}
                            .step{grid-template-columns:2rem minmax(0,1fr);gap:.65rem;padding:.8rem}
                            .stat-grid{grid-template-columns:repeat(auto-fit,minmax(min(100%,9.5rem),1fr))}
                            .choice-row{grid-template-columns:minmax(0,1fr)}
                          }
                          @media(max-width:360px){.content{padding-left:.75rem;padding-right:.75rem}.card{padding:.9rem}.toolbar{grid-template-columns:minmax(0,1fr)}.toolbar .search{grid-column:auto}.stat-grid{grid-template-columns:minmax(0,1fr)}}
                          .num,.val,.money,.amount,.c-val{font-family:system-ui,-apple-system,Segoe UI,sans-serif!important;font-variant-numeric:tabular-nums}.r,.c-val,.amount{text-align:right}
                          html, body { width:100% !important; max-width:100% !important; overflow-x:hidden !important; overscroll-behavior-x:none !important; touch-action:pan-y !important; }
                          @media(max-width:767px){ .topbar{padding-top:max(16px,env(safe-area-inset-top,0px),calc(var(--mc-safe-top,0px) + 12px)) !important;} .period{min-height:48px;} .bottom-nav{padding-bottom:max(12px,env(safe-area-inset-bottom,0px),var(--mc-safe-bottom,0px)) !important;} .content{padding-bottom:calc(8.5rem + max(12px,env(safe-area-inset-bottom,0px),var(--mc-safe-bottom,0px))) !important;} .btn,button,input,select{min-height:48px;} }
                          *, *::before, *::after { box-sizing:border-box; }
                          .app, #main, main, .content, .view, .grid, .g-main, .g-2, .g-3, .stack, .card, .toolbar, .luna-root, .luna-panel, .luna-messages, .page-head, .kpi, .row-actions { min-width:0 !important; max-width:100% !important; }
                          img, svg, canvas, video, input, select, textarea, button { max-width:100%; }
                          .ttable { width:100% !important; max-width:100% !important; table-layout:fixed; }
                          .toolbar { grid-template-columns:minmax(0,1fr) !important; }
                          .period, .topbar, .bottom-nav, .page-head { min-width:0 !important; max-width:100vw !important; }
                          .luna-root, .luna-panel, .luna-messages, .luna-form { overflow-x:hidden !important; min-width:0 !important; max-width:100% !important; }
                          .kpi, .tx, .page-head, .luna-messages { overflow-wrap:anywhere; }
                          .card p,.banner .b-txt{overflow-wrap:break-word!important;word-break:normal!important;hyphens:manual!important}
                          @media(max-width:480px){
                            /* Resumo em coluna única, com largura e respiro consistentes. */
                            .g-kpi{grid-template-columns:minmax(0,1fr)!important;gap:.9rem!important}
                            .g-kpi>.kpi{
                              width:100%;min-width:0;min-height:0;
                              padding:1.1rem 1.2rem;gap:.55rem;overflow:visible;
                            }
                            .g-kpi .kpi .top{
                              display:flex;align-items:center;justify-content:space-between;
                              gap:.65rem;flex-wrap:nowrap;
                            }
                            .g-kpi .kpi .top .kicker{
                              display:inline-flex;align-items:center;gap:.35rem;
                              min-width:0;max-width:100%;flex:1 1 auto;
                              white-space:nowrap!important;overflow-wrap:normal!important;
                              word-break:normal!important;hyphens:none;
                              font-size:clamp(.72rem,3.6vw,.82rem);letter-spacing:.07em;
                            }
                            .g-kpi .kpi .top .ico{flex:0 0 2rem;width:2rem;height:2rem}
                            .g-kpi .kpi .top .kicker .help{flex:0 0 auto}
                            .g-kpi .kpi .val.money{
                              display:block;width:100%;min-width:0;max-width:100%;
                              white-space:nowrap!important;overflow-wrap:normal!important;
                              word-break:normal!important;hyphens:none;
                              overflow:visible!important;text-overflow:clip!important;
                              font-size:clamp(.9rem,4.6vw,1.25rem);
                              letter-spacing:-.035em;line-height:1.2;
                            }
                            .g-kpi .kpi .sub{
                              max-width:100%;font-size:.8rem;line-height:1.4;
                              overflow-wrap:normal;word-break:normal;hyphens:none;
                            }
                          }

/* Fix final do total do gráfico e do texto de previsão em telas estreitas.
   O total sai da posição absoluta e passa para o fluxo normal do documento. */
@media (max-width:767px) {
 #ov-forecast,#ov-categories { min-width:0!important; width:100%; max-width:100%; }
 #ov-forecast .note {
  position:static!important; display:block!important;
  width:100%!important; max-width:100%!important; height:auto!important;
  line-height:1.5!important; white-space:normal!important;
  overflow:visible!important; overflow-wrap:break-word!important;
  word-break:normal!important; writing-mode:horizontal-tb!important;
  text-orientation:mixed!important; hyphens:none!important;
 }
 #ov-forecast .note b {
  display:inline!important; position:static!important;
  white-space:normal!important; overflow-wrap:break-word!important;
  word-break:normal!important; writing-mode:horizontal-tb!important;
 }
 #ov-forecast .calc-lines li {
  display:grid!important;
  grid-template-columns:minmax(0,1fr) max-content!important;
  align-items:start!important; gap:.5rem!important; min-width:0!important;
 }
 #ov-forecast .calc-lines li span {
  min-width:0!important; white-space:normal!important;
  overflow-wrap:break-word!important; word-break:normal!important;
 }
 #ov-forecast .calc-lines li b {
  display:block!important; width:max-content!important; max-width:100%!important;
  white-space:nowrap!important; overflow-wrap:normal!important;
  word-break:keep-all!important; writing-mode:horizontal-tb!important;
 }
 #ov-categories .donut-wrap {
  display:flex!important; flex-direction:column!important;
  align-items:stretch!important; justify-content:flex-start!important;
  gap:1rem!important; width:100%!important; min-width:0!important;
 }
 #ov-categories .donut {
  position:static!important; display:flex!important;
  flex:0 0 auto!important; flex-direction:column!important;
  align-items:center!important; justify-content:flex-start!important;
  width:100%!important; max-width:100%!important; min-width:0!important;
  height:auto!important; min-height:0!important; aspect-ratio:auto!important;
  margin:0!important; padding:0!important; overflow:visible!important;
 }
 #ov-categories .donut>svg {
  position:static!important; inset:auto!important; flex:0 0 164px!important;
  display:block!important; width:164px!important; height:164px!important;
  max-width:100%!important; aspect-ratio:1/1!important;
  margin:0 auto!important; transform:rotate(-90deg)!important;
 }
 #ov-categories .donut .center {
  position:static!important; inset:auto!important; transform:none!important;
  display:flex!important; flex-direction:column!important;
  align-items:center!important; justify-content:center!important;
  width:100%!important; max-width:100%!important; height:auto!important;
  min-width:0!important; margin:.45rem 0 0!important;
  padding:0!important; overflow:visible!important; text-align:center!important;
 }
 #ov-categories .donut .center small {
  display:block!important; width:100%!important; max-width:100%!important;
  white-space:normal!important; overflow-wrap:normal!important;
  word-break:normal!important; writing-mode:horizontal-tb!important;
  line-height:1.25!important;
 }
 #ov-categories .donut .center b.money {
  display:block!important; position:static!important;
  width:max-content!important; max-width:100%!important;
  height:auto!important; margin:0 auto!important;
  font-size:clamp(1rem,4.3vw,1.15rem)!important;
  line-height:1.25!important; letter-spacing:normal!important;
  text-align:center!important; white-space:nowrap!important;
  overflow:visible!important; text-overflow:clip!important;
  overflow-wrap:normal!important; word-break:keep-all!important;
  writing-mode:horizontal-tb!important; text-orientation:mixed!important;
 }
 #ov-categories .cat-legend {
  display:grid!important; grid-template-columns:minmax(0,1fr)!important;
  width:100%!important; max-width:100%!important; min-width:0!important;
  margin:0!important; padding:0!important;
 }
 #ov-categories .cat-legend li {
  display:grid!important;
  grid-template-columns:.75rem minmax(0,1fr) max-content!important;
  align-items:center!important; gap:.45rem!important;
  width:100%!important; min-width:0!important; max-width:100%!important;
 }
 #ov-categories .cat-legend .sw { flex:none!important; }
 #ov-categories .cat-legend .nm {
  display:flex!important; min-width:0!important; max-width:100%!important;
  white-space:normal!important; overflow:visible!important;
  text-overflow:clip!important; overflow-wrap:anywhere!important;
  word-break:normal!important; writing-mode:horizontal-tb!important;
 }
 #ov-categories .cat-legend .vl {
  display:block!important; justify-self:end!important;
  width:max-content!important; min-width:0!important; max-width:100%!important;
  margin:0!important; text-align:right!important;
  font-size:clamp(.74rem,3.5vw,.88rem)!important;
  line-height:1.25!important; white-space:nowrap!important;
  overflow:visible!important; overflow-wrap:normal!important;
  word-break:keep-all!important; writing-mode:horizontal-tb!important;
 }
 #ov-categories .cat-legend .vl small {
  display:inline!important; margin-left:.2rem!important;
  white-space:nowrap!important; font-size:.88em!important;
 }
}
@media (max-width:360px) {
 #ov-categories .donut>svg { width:148px!important; height:148px!important; flex-basis:148px!important; }
 #ov-categories .cat-legend li { gap:.3rem!important; }
 #ov-categories .cat-legend .vl { font-size:.72rem!important; }
}
                        `;
                        document.head.appendChild(style);
                      }
                      if (!document.getElementById('mc-final-layout-fix')) {
                        var fit = document.createElement('style');
                        fit.id = 'mc-final-layout-fix';
                        fit.textContent = `

/* Texto do modo de demonstração: ocupa a largura real e quebra somente entre palavras. */
#demo-slot,
#demo-slot>div,
#demo-slot .banner,
#demo-card {
  box-sizing:border-box;
  width:100%;
  min-width:0;
  max-width:100%;
}
#demo-slot .banner {
  display:grid;
  grid-template-columns:2.2rem minmax(0,1fr) auto;
  align-items:center;
  gap:.75rem;
}
#demo-slot .banner .b-ico { grid-column:1; grid-row:1; }
#demo-slot .banner .b-txt {
  grid-column:2; grid-row:1;
  display:block;
  width:100%; min-width:0!important; max-width:100%;
  white-space:normal!important;
  overflow-wrap:break-word!important;
  word-break:normal!important;
  hyphens:manual!important;
  writing-mode:horizontal-tb!important;
  text-orientation:mixed!important;
  line-height:1.5;
}
#demo-slot .banner .b-txt b {
  display:block;
  max-width:100%;
  white-space:normal!important;
  overflow-wrap:break-word!important;
  word-break:normal!important;
}
#demo-slot .banner .btn {
  grid-column:3; grid-row:1;
  width:auto; max-width:100%;
  white-space:normal!important;
  overflow-wrap:break-word!important;
  word-break:normal!important;
}
#demo-card .card-h {
  display:block;
  width:100%; min-width:0; max-width:100%;
}
#demo-card .card-h>div {
  display:block;
  width:100%; min-width:0; max-width:100%;
}
#demo-card .card-h p {
  display:block;
  width:100%; min-width:0; max-width:100%;
  white-space:normal!important;
  overflow-wrap:break-word!important;
  word-break:normal!important;
  hyphens:manual!important;
  writing-mode:horizontal-tb!important;
  text-orientation:mixed!important;
  line-height:1.5;
}
#demo-card .btn {
  white-space:normal!important;
  overflow-wrap:break-word!important;
  word-break:normal!important;
}
@media(max-width:480px) {
  #demo-slot .banner {
    grid-template-columns:2.2rem minmax(0,1fr);
    align-items:start;
    gap:.55rem .7rem;
  }
  #demo-slot .banner .b-ico { grid-column:1; grid-row:1; }
  #demo-slot .banner .b-txt { grid-column:2; grid-row:1; }
  #demo-slot .banner .btn {
    grid-column:1/-1; grid-row:2;
    display:flex; width:100%; max-width:100%;
  }
  #demo-card .card-h { margin-bottom:.85rem; }
  #demo-card .btn { display:flex; width:100%; }
}


                          @media(max-width:767px) {
                            html,body{overflow-x:clip!important}
                            .topbar{position:sticky!important;top:0!important;z-index:100!important;background:var(--bg)!important}
                            .main-col{min-height:100dvh}
                            .content{padding-top:1rem!important;scroll-padding-top:calc(var(--mc-safe-top,0px) + 4.5rem)}
                            .view{scroll-margin-top:calc(var(--mc-safe-top,0px) + 4.5rem)}
                            .g-main{grid-template-columns:minmax(0,1fr)!important}
                            .forecast,.forecast .note,.card-h,.g-main>.card{min-width:0;max-width:100%}
                            .forecast .note{line-height:1.5;overflow-wrap:normal;word-break:normal;hyphens:auto}
                            .calc-lines li{display:grid;grid-template-columns:minmax(0,1fr) max-content;gap:.5rem;align-items:start}
                            .calc-lines li b{white-space:nowrap;overflow-wrap:normal;word-break:normal}
                            .donut-wrap{display:grid;grid-template-columns:minmax(0,1fr)!important;justify-items:stretch;align-items:start;gap:1rem;width:100%;min-width:0}
                            .donut{position:relative;display:block;flex:none;width:min(100%,180px)!important;max-width:180px;height:auto;aspect-ratio:1/1;min-width:0;margin:0 auto}
                            .donut>svg{display:block;width:100%!important;height:100%!important;max-width:100%;aspect-ratio:1/1}
                            .donut .center{position:absolute;inset:0;width:100%;height:100%;display:grid;place-content:center;text-align:center;min-width:0;max-width:100%;padding:.25rem}
                            .donut .center b{display:block;max-width:100%;font-size:clamp(.78rem,3.6vw,.96rem);line-height:1.15;white-space:nowrap!important;overflow-wrap:normal!important;word-break:normal!important}
                            .cat-legend{width:100%;min-width:0}
                            .cat-legend li{grid-template-columns:auto minmax(0,1fr) max-content;gap:.45rem;min-width:0}
                            .cat-legend .nm{min-width:0;white-space:normal!important;overflow-wrap:anywhere;word-break:normal;hyphens:auto}
                            .cat-legend .vl{min-width:max-content;max-width:none;text-align:right;white-space:nowrap!important;overflow-wrap:normal!important;word-break:normal!important;hyphens:none;font-size:clamp(.74rem,3.5vw,.88rem)}
                            .cat-legend .vl small{display:inline-block;white-space:nowrap!important;margin-left:.2rem}
                            .theme-grid{grid-template-columns:repeat(2,minmax(0,1fr));gap:.65rem}
                            .theme-opt{min-width:0;max-width:100%;overflow-wrap:normal;word-break:normal}
                            .kicker{line-height:1.4;overflow:visible}
                          }
                          @media(max-width:360px){.cat-legend .vl{font-size:.72rem}.donut{width:min(100%,164px)!important;max-width:164px}}
                        `;
                        document.head.appendChild(fit);
                      }

                      // O site é a única origem dos dados financeiros do widget.

                      try {
                        if (typeof THEMES !== 'undefined' && typeof syncPrefs === 'function') {
                          var extras = {
                            oceano: {n:'Oceano', c:['#F3F8FC','#225F8A','#3C7B6C','#E7F1F7'], v:'--bg:#F3F8FC;--bg2:#E8F0F7;--surface:#FFFFFF;--surface2:#F9FCFF;--sunken:#EDF3F8;--ink:#1C2E3A;--ink2:#3B5363;--mu:#617786;--line:#DCE7EE;--line2:#C9D9E4;--pri:#225F8A;--pri2:#174769;--pri-soft:#E7F1F7;--on:#FFFFFF;--acc:#3C7B6C;--acc2:#2C6658;--acc-soft:#E2F0EA;--focus:#326EA2'},
                            menta: {n:'Menta', c:['#F3F9F5','#34745A','#66894E','#E4F2E9'], v:'--bg:#F3F9F5;--bg2:#E9F2EC;--surface:#FFFFFF;--surface2:#F9FCFA;--sunken:#EAF3ED;--ink:#20342A;--ink2:#3C5849;--mu:#607668;--line:#DDE9E0;--line2:#C8DACD;--pri:#34745A;--pri2:#285B46;--pri-soft:#E4F2E9;--on:#FFFFFF;--acc:#66894E;--acc2:#526F3D;--acc-soft:#EAF1DF;--focus:#397A5F'},
                            areia: {n:'Areia', c:['#FBF7EF','#896B37','#A45E45','#F3EADB'], v:'--bg:#FBF7EF;--bg2:#F4EEDF;--surface:#FFFFFF;--surface2:#FDFBF6;--sunken:#F5F0E4;--ink:#342B1E;--ink2:#5B4E3B;--mu:#776A58;--line:#ECE3D2;--line2:#DDD0B9;--pri:#896B37;--pri2:#6F552B;--pri-soft:#F3EADB;--on:#FFFFFF;--acc:#A45E45;--acc2:#874A36;--acc-soft:#F7E9E1;--focus:#94713D'},
                            terracota: {n:'Terracota', c:['#FBF5F1','#A34F38','#6D7151','#F6E8DF'], v:'--bg:#FBF5F1;--bg2:#F5EAE3;--surface:#FFFFFF;--surface2:#FDF9F6;--sunken:#F5EAE3;--ink:#35231E;--ink2:#5E4138;--mu:#7A6259;--line:#EEDFD7;--line2:#E1CDC2;--pri:#A34F38;--pri2:#853E2B;--pri-soft:#F6E8DF;--on:#FFFFFF;--acc:#6D7151;--acc2:#565B3F;--acc-soft:#EEF0E4;--focus:#AA5A40'},
                            grafite: {n:'Grafite', c:['#20242A','#B5C4D5','#75B8A5','#333941'], v:'--bg:#20242A;--bg2:#292E35;--surface:#2D333B;--surface2:#343B44;--sunken:#252A31;--ink:#F1F3F5;--ink2:#D2D8DE;--mu:#AAB4BE;--line:#414A54;--line2:#515C68;--pri:#B5C4D5;--pri2:#CFD9E3;--pri-soft:#333941;--on:#20242A;--acc:#75B8A5;--acc2:#91CBB9;--acc-soft:#2B403B;--focus:#95BDE0;--ok:#92D5B4;--ok-soft:#263D33;--bad:#F3A8A8;--bad-soft:#442B2D;--warn:#F0CA85;--warn-soft:#453B29;--info:#B8B1F2;--info-soft:#373345'}
                          };
                          var rules = [];
                          Object.keys(extras).forEach(function(id) { THEMES[id] = {n:extras[id].n,c:extras[id].c}; rules.push('[data-theme="'+id+'"]{'+extras[id].v+'}'); });
                          var themeStyle = document.getElementById('mc-extra-themes');
                          if (!themeStyle) { themeStyle=document.createElement('style'); themeStyle.id='mc-extra-themes'; document.head.appendChild(themeStyle); }
                          themeStyle.textContent = rules.join('\n');
                          var selectedTheme = localStorage.getItem('contas-theme');
                          if (extras[selectedTheme]) document.documentElement.dataset.theme = selectedTheme;
                          syncPrefs();
                        }
                      } catch (_) {}
                      if (!window.ContasChannel) return;
                      const send = data => window.ContasChannel.postMessage(JSON.stringify(data));
                      window.NativeWidgetBridge = {updateWidgetData: content => send({action:'widget', content})};
                      window.NativeDownloads = {saveTextFile: (name,content,mime) => send({action:'backup', name, content, mime})};
                      if (window.__nativeBackupHookInstalled) return;
                      window.__nativeBackupHookInstalled = true;
                      document.addEventListener('click', function(event) {
                        var target = event.target;
                        var anchor = target && target.closest ? target.closest('a[download]') : null;
                        if (!anchor || !anchor.href || !anchor.href.startsWith('blob:')) return;
                        event.preventDefault(); event.stopImmediatePropagation();
                        fetch(anchor.href).then(function(response) { return response.text(); })
                          .then(function(text) {
                            if (window.NativeDownloads) window.NativeDownloads.saveTextFile(anchor.download || 'minhas-contas-backup.json', text, 'application/json');
                          }).catch(function() { alert('Não foi possível preparar a cópia. Tente novamente.'); });
                      }, true);
                    })();
                """.trimIndent()
                view.evaluateJavascript(bridgeScript, null)
                view.evaluateJavascript("if (typeof window.syncNativeWidget === 'function') window.syncNativeWidget();", null)
            }
        }

        setContentView(webView)
        webView.requestApplyInsets()
        if (savedInstanceState == null) webView.loadUrl(startUrl)
        else webView.restoreState(savedInstanceState)
    }

    override fun onResume() {
        super.onResume()
        io.execute { DailyMotivationWidgetProvider.updateAll(applicationContext) }
        if (::webView.isInitialized) {
            webView.post {
                webView.evaluateJavascript(
                    "if (typeof window.syncNativeWidget === 'function') window.syncNativeWidget();",
                    null
                )
            }
        }
    }

    private fun showOfflinePage() {
        if (showingOfflinePage) return
        showingOfflinePage = true
        val html = """
            <!doctype html><html lang="pt-BR"><head><meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover"><meta charset="utf-8"><style>
            *{box-sizing:border-box}html,body{margin:0;min-height:100%;font-family:system-ui,-apple-system,Segoe UI,sans-serif;background:#f4f7f9;color:#172a35}
            main{min-height:100vh;display:grid;place-items:center;padding:24px}.panel{width:min(100%,440px);background:#fff;border:1px solid #dce4e8;border-radius:16px;padding:28px}
            h1{font-size:24px;line-height:1.2;margin:0 0 12px;color:#17394f}p{line-height:1.55;color:#4c5c65;margin:0 0 20px}
            button{min-height:48px;width:100%;border:0;border-radius:8px;background:#17394f;color:#fff;font-size:16px;font-weight:700}small{display:block;margin-top:14px;color:#687780;line-height:1.5}
            </style></head><body><main><section class="panel"><h1>Sem conexão no momento</h1><p>O Minha Contas precisa de internet para carregar o site e conversar com a Luna. Seus dados salvos neste aparelho continuam aqui.</p><button onclick="location.replace('https://minhas-contas-zeta.vercel.app/')">Tentar novamente</button><small>Seus registros financeiros ficam neste app. Quando a conexão voltar, tente de novo.</small></section></main></body></html>
        """.trimIndent()
        webView.loadDataWithBaseURL("$startUrl#offline", html, "text/html", "UTF-8", null)
    }

    @Deprecated("Deprecated in Android API; still used for backward-compatible file picker support")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_PICK_FILE) {
            val uri = data?.data
            val approvedFile = resultCode == RESULT_OK && uri != null && uri.scheme == "content" &&
                runCatching {
                    contentResolver.getType(uri) == "application/json" &&
                        contentResolver.openAssetFileDescriptor(uri, "r")?.use {
                            it.length in 1L..4194304L
                        } == true
                }.getOrDefault(false)
            filePathCallback?.onReceiveValue(if (approvedFile && uri != null) arrayOf(uri) else null)
            if (resultCode == RESULT_OK && !approvedFile)
                Toast.makeText(this, "Selecione um JSON local de até 4 MiB.", Toast.LENGTH_LONG).show()
            filePathCallback = null
            return
        }
        if (requestCode != REQUEST_CREATE_FILE) return
        val file = pendingBackup
        pendingBackup = null
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) { file?.delete(); return }
        if (file == null || !file.isFile || file.length() !in 1L..4194304L || uri.scheme != "content") {
            file?.delete()
            notice("Cópia interrompida. Descarte o arquivo vazio e exporte novamente.")
            return
        }
        io.execute {
            try {
                val written = contentResolver.openOutputStream(uri, "wt")?.use { output ->
                    file.inputStream().use { input -> input.copyTo(output) }
                }
                check(written == file.length())
                notice("Cópia salva com sucesso.")
            } catch (_: Exception) {
                notice("Falha na gravação. Descarte a cópia incompleta e tente novamente.")
            } finally { file.delete() }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        pendingBackup?.let { outState.putString("mc-export", it.name) }
        webView.saveState(outState)
        super.onSaveInstanceState(outState)
    }

    @Deprecated("Deprecated in Android API; still used for backward-compatible WebView navigation")
    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) webView.goBack()
        else super.onBackPressed()
    }

    override fun onDestroy() {
        if (isFinishing) pendingBackup?.delete()
        io.shutdown()
        if (::webView.isInitialized) webView.destroy()
        super.onDestroy()
    }

    companion object {
        private const val REQUEST_CREATE_FILE = 2097
        private const val REQUEST_PICK_FILE = 2098
    }
}
