package com.dorry.multimuse

import org.json.JSONObject

/**
 * Adapter JS per situs chat untuk Ruangan Diskusi.
 *
 * SATU file ini adalah satu-satunya tempat yang tahu DOM tiap situs.
 * DiskusiActivity hanya memanggil [SiteAdapter.sendScript] /
 * [SiteAdapter.readLastScript] / [SiteAdapter.isGeneratingScript] dan
 * tidak pernah menulis JavaScript sendiri.
 *
 * =====================================================================
 * PERINGATAN — FRAGILE, BACA DULU SEBELUM MENYALAHKAN APLIKASI:
 * Selector di bawah ini adalah TEBAKAN TERBAIK dari struktur DOM umum
 * tiap situs (textarea / contenteditable, tombol kirim ber-aria-label,
 * wadah pesan asisten). Pemilik situs bisa mengubah DOM kapan saja tanpa
 * pemberitahuan — dan tiga situs ini memang sering berubah.
 *
 * Kalau sebuah panel berhenti merespons tombol "Kirim ke semua" /
 * "Minta dikoreksi" / estafet, KEMUNGKINAN BESAR DOM situsnya berubah,
 * bukan aplikasinya yang rusak. Fallback yang selalu tersedia: ketik
 * manual di panel itu (panel tetap WebView biasa yang bisa dipakai
 * seperti browser). Perbaiki file ini dengan selector baru, naikkan
 * versionCode, dan rilis lagi — tidak ada yang perlu diubah di
 * DiskusiActivity untuk itu.
 * =====================================================================
 *
 * Strategi umum (bukan per-situs):
 * - Cari kotak input dengan DAFTAR selector berurutan, ambil yang
 *   pertama yang terlihat (offsetParent != null).
 * - Isi teks dengan native setter (textarea/input, supaya React
 *   mendeteksinya) atau execCommand('insertText') (contenteditable).
 * - Kirim lewat tombol kirim (aria-label) kalau ketemu; kalau tidak,
 *   fallback tekan Enter di kotak input.
 * - Baca pesan asisten terakhir dengan DAFTAR selector berurutan,
 *   ambil yang terakhir dan panjangnya >= 20 karakter.
 * - Deteksi "sedang menjawab" lewat tombol Stop yang terlihat.
 *
 * Hasil JS selalu string sederhana supaya gampang dibaca Kotlin:
 * - send: "ok" | "ok-enter" | "no-input" | "no-send" | "error:<pesan>"
 * - readLast: teks pesan (string kosong kalau tidak ketemu)
 * - isGenerating: "1" | "0"
 *
 * TIDAK ADA API key, TIDAK ADA server, TIDAK ADA layanan berbayar —
 * semua lewat WebView yang sudah login di HP Seed.
 */
object DiskusiAdapters {

    /** Satu panel di ruangan: nama, URL, dan adapter situsnya. */
    data class Panel(
        val id: String,
        val name: String,
        val url: String,
        val adapter: SiteAdapter,
    )

    interface SiteAdapter {
        /** JS yang mengisi kotak input dengan [textJson] lalu mengirim.
         *  [textJson] HARUS hasil JSONObject.quote(teks) — jangan
         *  memasukkan teks mentah (tanda kutip akan merusak JS). */
        fun sendScript(textJson: String): String

        /** JS yang mengembalikan teks pesan asisten TERAKHIR, atau "" */
        fun readLastScript(): String

        /** JS yang mengembalikan "1" kalau AI sedang menjawab, "0" kalau tidak. */
        fun isGeneratingScript(): String
    }

    // ------------------------------------------------------------------
    // Inti generik — dipakai ketiga situs, hanya selector yang berbeda.
    // ------------------------------------------------------------------

    private fun buildSendJs(textJson: String, composer: List<String>, send: List<String>): String {
        // Bangun array JSON manual — selector kita tulis sendiri, tidak
        // mengandung karakter aneh; JSONObject.quote mengamankan kutip.
        val composerArr = composer.joinToString(",", "[", "]") { JSONObject.quote(it) }
        val sendArr = send.joinToString(",", "[", "]") { JSONObject.quote(it) }
        return "(function(){" +
            "var TEXT=$textJson;" +
            "var COMPOSER=$composerArr;" +
            "var SEND=$sendArr;" +
            "function vis(el){return !!el && el.offsetParent!==null;}" +
            "try{" +
            "var box=null;" +
            "for(var i=0;i<COMPOSER.length;i++){" +
            "var els=document.querySelectorAll(COMPOSER[i]);" +
            "for(var j=0;j<els.length;j++){if(vis(els[j])){box=els[j];break;}}" +
            "if(box)break;" +
            "}" +
            "if(!box)return 'no-input';" +
            "box.focus();" +
            "if(box.tagName==='TEXTAREA'||box.tagName==='INPUT'){" +
            "var proto=box.tagName==='TEXTAREA'?window.HTMLTextAreaElement.prototype:window.HTMLInputElement.prototype;" +
            "var setter=Object.getOwnPropertyDescriptor(proto,'value').set;" +
            "setter.call(box,TEXT);" +
            "}else{" +
            "try{document.execCommand('selectAll',false,null);}catch(e){}" +
            "var okIns=false;" +
            "try{okIns=document.execCommand('insertText',false,TEXT);}catch(e){}" +
            "if(!okIns){box.textContent=TEXT;}" +
            "}" +
            "box.dispatchEvent(new Event('input',{bubbles:true}));" +
            "box.dispatchEvent(new Event('change',{bubbles:true}));" +
            "for(var k=0;k<SEND.length;k++){" +
            "var btns=document.querySelectorAll(SEND[k]);" +
            "for(var m=0;m<btns.length;m++){var b=btns[m];" +
            "if(vis(b)&&!b.disabled){b.click();return 'ok';}}" +
            "}" +
            "var ev=new KeyboardEvent('keydown',{key:'Enter',code:'Enter',keyCode:13,which:13,bubbles:true,cancelable:true});" +
            "box.dispatchEvent(ev);" +
            "return 'ok-enter';" +
            "}catch(e){return 'error:'+(e&&e.message?e.message:'unknown');}" +
            "})()"
    }

    private fun buildReadJs(messageSelectors: List<String>): String {
        val selArr = messageSelectors.joinToString(",", "[", "]") { JSONObject.quote(it) }
        return "(function(){" +
            "var SELS=$selArr;" +
            "function txt(el){return (el.innerText||el.textContent||'').trim();}" +
            "try{" +
            "for(var i=0;i<SELS.length;i++){" +
            "var els=document.querySelectorAll(SELS[i]);" +
            "for(var j=els.length-1;j>=0;j--){var t=txt(els[j]);" +
            "if(t.length>=20)return t;}" +
            "}" +
            "return '';" +
            "}catch(e){return '';}" +
            "})()"
    }

    private fun buildGeneratingJs(stopSelectors: List<String>): String {
        val selArr = stopSelectors.joinToString(",", "[", "]") { JSONObject.quote(it) }
        return "(function(){" +
            "var SELS=$selArr;" +
            "try{" +
            "for(var i=0;i<SELS.length;i++){" +
            "var els=document.querySelectorAll(SELS[i]);" +
            "for(var j=0;j<els.length;j++){if(els[j].offsetParent!==null)return '1';}" +
            "}" +
            "return '0';" +
            "}catch(e){return '0';}" +
            "})()"
    }

    /** Fallback generik untuk pesan asisten — dipakai di ekor tiap situs. */
    private val GENERIC_MSG = listOf(
        "[data-message-author-role='assistant']",
        "[class*='assistant-message']",
        "article",
    )

    private val GENERIC_STOP = listOf(
        "button[aria-label*='Stop' i]",
        "button[aria-label*='Berhenti' i]",
    )

    private class GenericAdapter(
        private val composer: List<String>,
        private val send: List<String>,
        private val messages: List<String>,
        private val stop: List<String>,
    ) : SiteAdapter {
        override fun sendScript(textJson: String): String =
            buildSendJs(textJson, composer, send)

        override fun readLastScript(): String =
            buildReadJs(messages + GENERIC_MSG)

        override fun isGeneratingScript(): String =
            buildGeneratingJs(stop + GENERIC_STOP)
    }

    // ------------------------------------------------------------------
    // Per situs. Selector = tebakan terbaik (lihat peringatan FRAGILE di
    // atas). Urutan = yang paling spesifik dulu, yang generik terakhir.
    // ------------------------------------------------------------------

    /** Dorry — Muse web (https://muse.ai). */
    val Muse: SiteAdapter = GenericAdapter(
        composer = listOf("textarea", "[contenteditable='true']", "div[role='textbox']"),
        send = listOf(
            "button[aria-label*='Send' i]",
            "button[aria-label*='Kirim' i]",
            "button[type='submit']",
        ),
        messages = listOf("[class*='assistant']"),
        stop = listOf("button[aria-label*='Stop' i]"),
    )

    /** Claude (https://claude.ai) — composer ProseMirror contenteditable. */
    val Claude: SiteAdapter = GenericAdapter(
        composer = listOf(
            "div[contenteditable='true']",
            "div[role='textbox']",
            "textarea",
        ),
        send = listOf(
            "button[aria-label='Send message']",
            "button[aria-label*='Send' i]",
        ),
        messages = listOf(
            ".font-claude-message",
            "[class*='claude-message']",
            "[class*='assistant']",
        ),
        stop = listOf(
            "button[aria-label='Stop response']",
            "button[aria-label*='Stop' i]",
        ),
    )

    /** Gemini (https://gemini.google.com) — composer contenteditable. */
    val Gemini: SiteAdapter = GenericAdapter(
        composer = listOf(
            "div[contenteditable='true']",
            "textarea[aria-label*='prompt' i]",
            "div[role='textbox']",
        ),
        send = listOf(
            "button[aria-label='Send message']",
            "button[aria-label*='Send' i]",
            "button[aria-label*='Kirim' i]",
        ),
        messages = listOf(
            "message-content",
            "[class*='model-response-text']",
            "[class*='model-response']",
            ".markdown",
        ),
        stop = listOf(
            "button[aria-label*='Stop' i]",
            "button[aria-label*='Berhenti' i]",
        ),
    )

    /** Tiga panel tetap ruangan, sesuai urutan tab di layar. */
    val PANELS: List<Panel> = listOf(
        Panel("dorry", "Dorry", "https://muse.ai", Muse),
        Panel("claude", "Claude", "https://claude.ai", Claude),
        Panel("gemini", "Gemini", "https://gemini.google.com", Gemini),
    )
}
