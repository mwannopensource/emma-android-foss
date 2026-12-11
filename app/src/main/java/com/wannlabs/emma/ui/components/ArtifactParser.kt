package com.wannlabs.emma.ui.components

data class WannlabsAppInfo(
    val key: String,
    val name: String,
    val subtitle: String,
    val url: String,
    val quickPrompt: String,
    val category: String
)

sealed class MessageBlock {
    data class Text(val text: String) : MessageBlock()
    data class Code(
        val language: String,
        val code: String,
        val runnable: Boolean
    ) : MessageBlock()
    data class Image(val alt: String, val url: String) : MessageBlock()
    data class AppCard(
        val app: WannlabsAppInfo,
        val url: String,
        val label: String
    ) : MessageBlock()
}

object WannlabsAppsCatalog {
    val ALL_APPS: List<WannlabsAppInfo> = listOf(
        WannlabsAppInfo(
            key = "docs",
            name = "Wannlabs Docs",
            subtitle = "WordCraft · Documents",
            url = "https://docs.wannlabs.com/",
            quickPrompt = "Create a professional document in Wannlabs Docs about ",
            category = "Office"
        ),
        WannlabsAppInfo(
            key = "ppt",
            name = "Wannlabs Slides",
            subtitle = "DeckCraft · Presentations",
            url = "https://ppt.wannlabs.com/",
            quickPrompt = "Create a 6-slide presentation with images in Wannlabs Slides about ",
            category = "Office"
        ),
        WannlabsAppInfo(
            key = "sheets",
            name = "Wannlabs Sheets",
            subtitle = "GridCraft · Spreadsheets",
            url = "https://sheets.wannlabs.com/",
            quickPrompt = "Create a spreadsheet with formulas in Wannlabs Sheets for ",
            category = "Office"
        ),
        WannlabsAppInfo(
            key = "imagewin",
            name = "Wannlabs Image",
            subtitle = "PhotoCraft · AI Pictures",
            url = "https://imagewin.wannlabs.com/",
            quickPrompt = "Generate a high-quality picture of ",
            category = "Creative"
        ),
        WannlabsAppInfo(
            key = "light",
            name = "Wannlabs Photo Lab",
            subtitle = "LightCraft · Photo Touch-ups",
            url = "https://light.wannlabs.com/",
            quickPrompt = "Edit and enhance my photo in Wannlabs Photo Lab: ",
            category = "Creative"
        ),
        WannlabsAppInfo(
            key = "vector",
            name = "Wannlabs Vector",
            subtitle = "VectorCraft · Logos & SVG",
            url = "https://vector.wannlabs.com/",
            quickPrompt = "Create a clean SVG logo in Wannlabs Vector for ",
            category = "Creative"
        ),
        WannlabsAppInfo(
            key = "pdf",
            name = "Wannlabs PDF",
            subtitle = "PdfCraft · PDF Editor",
            url = "https://pdf.wannlabs.com/",
            quickPrompt = "Help me work with my PDF in Wannlabs PDF: ",
            category = "Office"
        ),
        WannlabsAppInfo(
            key = "drive",
            name = "Wannlabs Drive",
            subtitle = "Cloud Files & Folders",
            url = "https://drive.wannlabs.com/",
            quickPrompt = "List my recent files in Wannlabs Drive",
            category = "Workspace"
        ),
        WannlabsAppInfo(
            key = "build",
            name = "Wannlabs Builder",
            subtitle = "Build Full Apps & Sites",
            url = "https://build.wannlabs.com/",
            quickPrompt = "Write and run an interactive HTML/JS app that ",
            category = "Code"
        ),
        WannlabsAppInfo(
            key = "fig",
            name = "Wannlabs Design",
            subtitle = "FigCraft · UI Design",
            url = "https://fig.wannlabs.com/",
            quickPrompt = "Design an interactive UI mockup in HTML/CSS for ",
            category = "Creative"
        ),
        WannlabsAppInfo(
            key = "design",
            name = "Wannlabs Layout",
            subtitle = "DesignCraft · Print Layouts",
            url = "https://design.wannlabs.com/",
            quickPrompt = "Create a printable poster/flyer layout for ",
            category = "Creative"
        ),
        WannlabsAppInfo(
            key = "film",
            name = "Wannlabs Video",
            subtitle = "FilmCraft · Video Editor",
            url = "https://film.wannlabs.com/",
            quickPrompt = "Open Wannlabs Video",
            category = "Media"
        ),
        WannlabsAppInfo(
            key = "effects",
            name = "Wannlabs Effects",
            subtitle = "EffectCraft · Motion FX",
            url = "https://effects.wannlabs.com/",
            quickPrompt = "Open Wannlabs Effects",
            category = "Media"
        ),
        WannlabsAppInfo(
            key = "sound",
            name = "Wannlabs Audio",
            subtitle = "SoundCraft · Audio Studio",
            url = "https://sound.wannlabs.com/",
            quickPrompt = "Open Wannlabs Audio",
            category = "Media"
        ),
        WannlabsAppInfo(
            key = "cad",
            name = "Wannlabs CAD",
            subtitle = "CADCraft · 3D & CAD",
            url = "https://cad.wannlabs.com/",
            quickPrompt = "Open Wannlabs CAD",
            category = "Creative"
        ),
        WannlabsAppInfo(
            key = "forms",
            name = "Wannlabs Forms",
            subtitle = "Surveys & Intake Forms",
            url = "https://wannlabs.com/forms/",
            quickPrompt = "Open Wannlabs Forms",
            category = "Workspace"
        ),
        WannlabsAppInfo(
            key = "mail",
            name = "Wannlabs Mail",
            subtitle = "Email Inbox",
            url = "https://mail.wannlabs.com/",
            quickPrompt = "Open Wannlabs Mail",
            category = "Workspace"
        ),
        WannlabsAppInfo(
            key = "calendar",
            name = "Wannlabs Calendar",
            subtitle = "Schedule & Meetings",
            url = "https://wannlabs.com/calendar/",
            quickPrompt = "What's on my Wannlabs Calendar today?",
            category = "Workspace"
        )
    )

    private val byKey: Map<String, WannlabsAppInfo> = ALL_APPS.associateBy { it.key }

    fun findByUrl(url: String): WannlabsAppInfo? {
        val trimmed = url.trim()
        val pathMatch = Regex("""^https?://(?:www\.)?wannlabs\.com/(calendar|forms)(?:/|\?|$)""", RegexOption.IGNORE_CASE).find(trimmed)
        if (pathMatch != null) {
            return byKey[pathMatch.groupValues[1].lowercase()]
        }
        val match = Regex("""^https?://([a-z0-9-]+)\.wannlabs\.com""", RegexOption.IGNORE_CASE).find(trimmed)
            ?: return null
        val sub = match.groupValues[1].lowercase()
        return byKey[sub]
    }
}

object ArtifactParser {
    private val FENCE_REGEX = Regex("""(?s)```([a-zA-Z0-9_+-]*)\s*\n(.*?)```""")
    private val MD_IMAGE_REGEX = Regex("""!\[([^\]]*)]\((https?://[^)\s]+)\)""")
    private val MD_LINK_REGEX = Regex("""\[([^\]]+)]\((https?://[^)\s]+)\)""")
    private val BARE_WANNLABS_URL_REGEX = Regex("""https?://[a-z0-9-]+\.wannlabs\.com[^\s)\]>"]*""", RegexOption.IGNORE_CASE)

    private val RUNNABLE_LANGS = setOf("html", "htm", "svg", "js", "javascript", "css")

    fun isRunnableLanguage(lang: String, code: String): Boolean {
        val norm = lang.trim().lowercase()
        if (norm in RUNNABLE_LANGS) return true
        val trimmed = code.trimStart()
        if (trimmed.startsWith("<!DOCTYPE html", ignoreCase = true) ||
            trimmed.startsWith("<html", ignoreCase = true) ||
            trimmed.startsWith("<svg", ignoreCase = true)
        ) {
            return true
        }
        return false
    }

    fun parse(raw: String): List<MessageBlock> {
        if (raw.isBlank()) return emptyList()
        val blocks = mutableListOf<MessageBlock>()
        var cursor = 0

        for (m in FENCE_REGEX.findAll(raw)) {
            if (m.range.first > cursor) {
                parseTextSegment(raw.substring(cursor, m.range.first), blocks)
            }
            val lang = m.groupValues[1].trim().lowercase().ifBlank { detectLanguage(m.groupValues[2]) }
            val code = m.groupValues[2].trimEnd()
            if (code.isNotBlank()) {
                blocks.add(
                    MessageBlock.Code(
                        language = lang,
                        code = code,
                        runnable = isRunnableLanguage(lang, code)
                    )
                )
            }
            cursor = m.range.last + 1
        }

        if (cursor < raw.length) {
            parseTextSegment(raw.substring(cursor), blocks)
        }
        return blocks
    }

    fun extractFirstRunnableCode(raw: String): MessageBlock.Code? =
        parse(raw).filterIsInstance<MessageBlock.Code>().firstOrNull { it.runnable }

    fun extractAppCards(raw: String): List<MessageBlock.AppCard> =
        parse(raw).filterIsInstance<MessageBlock.AppCard>()

    private fun parseTextSegment(segment: String, out: MutableList<MessageBlock>) {
        val seenAppUrls = mutableSetOf<String>()
        val extractedAppCards = mutableListOf<MessageBlock.AppCard>()

        // Collect markdown links to Wannlabs apps
        for (m in MD_LINK_REGEX.findAll(segment)) {
            val label = m.groupValues[1].trim()
            val url = m.groupValues[2].trim()
            val app = WannlabsAppsCatalog.findByUrl(url)
            if (app != null && seenAppUrls.add(url)) {
                extractedAppCards.add(MessageBlock.AppCard(app = app, url = url, label = label.ifBlank { "Open in ${app.name}" }))
            }
        }
        // Also catch bare Wannlabs URLs
        for (m in BARE_WANNLABS_URL_REGEX.findAll(segment)) {
            val url = m.value.trimEnd('.', ',', ';')
            val app = WannlabsAppsCatalog.findByUrl(url)
            if (app != null && seenAppUrls.add(url)) {
                extractedAppCards.add(MessageBlock.AppCard(app = app, url = url, label = "Open in ${app.name}"))
            }
        }

        // Split out markdown images ![alt](url)
        var cursor = 0
        for (img in MD_IMAGE_REGEX.findAll(segment)) {
            if (img.range.first > cursor) {
                val txt = segment.substring(cursor, img.range.first).trim()
                if (txt.isNotBlank()) out.add(MessageBlock.Text(txt))
            }
            out.add(MessageBlock.Image(alt = img.groupValues[1].ifBlank { "Image" }, url = img.groupValues[2]))
            cursor = img.range.last + 1
        }
        if (cursor < segment.length) {
            val txt = segment.substring(cursor).trim()
            if (txt.isNotBlank()) out.add(MessageBlock.Text(txt))
        }

        out.addAll(extractedAppCards)
    }

    private fun detectLanguage(code: String): String {
        val t = code.trimStart()
        return when {
            t.startsWith("<!DOCTYPE html", true) || t.startsWith("<html", true) -> "html"
            t.startsWith("<svg", true) -> "svg"
            else -> "code"
        }
    }

    /**
     * Wraps HTML, SVG, CSS, or JavaScript into a self-contained HTML5 page with console capture
     * so Emma Android can execute and display live interactive code safely in a WebView.
     */
    fun buildRunnableHtml(language: String, code: String): String {
        val norm = language.trim().lowercase()
        val consoleBridge = """
            <script>
            (function(){
              function send(level, args){
                try {
                  var msg = Array.prototype.slice.call(args).map(function(a){
                    if (typeof a === 'object') { try { return JSON.stringify(a, null, 2); } catch(e) { return String(a); } }
                    return String(a);
                  }).join(' ');
                  if (window.EmmaConsole && window.EmmaConsole.log) window.EmmaConsole.log(level, msg);
                } catch(e){}
              }
              ['log','info','warn','error'].forEach(function(k){
                var orig = console[k];
                console[k] = function(){ send(k, arguments); if (orig) orig.apply(console, arguments); };
              });
              window.addEventListener('error', function(e){
                send('error', [e.message + (e.lineno ? ' (line ' + e.lineno + ')' : '')]);
              });
            })();
            </script>
        """.trimIndent()

        return when {
            norm == "html" || norm == "htm" || code.trimStart().startsWith("<!DOCTYPE html", true) || code.trimStart().startsWith("<html", true) -> {
                if (code.contains("<head>", ignoreCase = true)) {
                    code.replaceFirst(Regex("<head>", RegexOption.IGNORE_CASE), "<head>\n$consoleBridge")
                } else {
                    "$consoleBridge\n$code"
                }
            }
            norm == "svg" || code.trimStart().startsWith("<svg", true) -> {
                """
                <!DOCTYPE html>
                <html><head><meta name="viewport" content="width=device-width,initial-scale=1.0">
                $consoleBridge
                <style>
                  html,body{margin:0;padding:16px;min-height:100vh;background:#111116;display:flex;align-items:center;justify-content:center;box-sizing:border-box;}
                  svg{max-width:100%;height:auto;}
                </style></head><body>$code</body></html>
                """.trimIndent()
            }
            norm == "css" -> {
                """
                <!DOCTYPE html>
                <html><head><meta name="viewport" content="width=device-width,initial-scale=1.0">
                $consoleBridge
                <style>$code</style></head>
                <body><div class="container"><h1>CSS Preview</h1><p>Styled by Emma</p><button>Action</button></div></body></html>
                """.trimIndent()
            }
            else -> {
                // JavaScript runner with live output area + DOM root
                """
                <!DOCTYPE html>
                <html><head><meta name="viewport" content="width=device-width,initial-scale=1.0">
                $consoleBridge
                <style>
                  body{margin:0;padding:16px;background:#111116;color:#F5F5F7;font-family:-apple-system,system-ui,monospace;font-size:14px;}
                  #output{white-space:pre-wrap;background:#1B1B24;border:1px solid #2E2E3A;border-radius:12px;padding:14px;line-height:1.5;}
                  .err{color:#FF6B6B;}
                </style></head>
                <body>
                  <div id="app"></div>
                  <div id="output"></div>
                  <script>
                    (function(){
                      var out = document.getElementById('output');
                      function appendLine(cls, txt){
                        var d = document.createElement('div');
                        if (cls) d.className = cls;
                        d.textContent = txt;
                        out.appendChild(d);
                      }
                      var origLog = console.log;
                      console.log = function(){
                        var msg = Array.prototype.slice.call(arguments).map(function(a){
                          return typeof a === 'object' ? JSON.stringify(a, null, 2) : String(a);
                        }).join(' ');
                        appendLine('', msg);
                        origLog.apply(console, arguments);
                      };
                      var origErr = console.error;
                      console.error = function(){
                        var msg = Array.prototype.slice.call(arguments).join(' ');
                        appendLine('err', 'Error: ' + msg);
                        origErr.apply(console, arguments);
                      };
                      try {
                        $code
                      } catch(e) {
                        console.error(e && e.message ? e.message : String(e));
                      }
                      if (!out.textContent && !document.getElementById('app').innerHTML) {
                        appendLine('', 'Code executed successfully (no console output).');
                      }
                    })();
                  </script>
                </body></html>
                """.trimIndent()
            }
        }
    }
}
