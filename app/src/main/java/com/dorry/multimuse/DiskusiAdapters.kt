package com.dorry.multimuse

import org.json.JSONObject

/**
 * Adapter JS per situs chat untuk Ruangan Diskusi.
 *
 * SATU file ini adalah satu-satunya tempat yang tahu DOM tiap situs.
 * DiskusiWorkerPool hanya memanggil fungsi-fungsi [SiteAdapter] dan
 * tidak pernah menulis JavaScript sendiri.
 *
 * =====================================================================
 * PERINGATAN — FRAGILE, BACA DULU SEBELUM MENYALAHKAN APLIKASI:
 * Selector di bawah ini adalah TEBAKAN TERBAIK dari struktur DOM umum
 * tiap situs (textarea / contenteditable, tombol kirim ber-aria-label,
 * wadah pesan asisten). Pemilik situs bisa mengubah DOM kapan saja tanpa
 * pemberitahuan — dan situs-situs ini memang sering berubah.
 *
 * DOM live muse.ai/claude.ai TIDAK BISA diverifikasi dari repo — semua
 * selector di sini adalah kandidat berlapis (paling spesifik dulu,
 * paling generik terakhir) dan hasil akhir SELALU diverifikasi
 * (lihat DiskusiWorkerPool.send: pesan user harus benar-benar muncul
 * di DOM sebelum dilaporkan terkirim). JANGAN pernah lapor sukses tanpa
 * bukti DOM.
 *
 * Kalau sebuah worker berhenti merespons tombol "Kirim ke semua" /
 * "Minta dikoreksi" / estafet, KEMUNGKINAN BESAR DOM situsnya berubah,
 * bukan aplikasinya yang rusak. Perbaiki file ini dengan selector baru,
 * naikkan versionCode, dan rilis lagi — tidak ada yang perlu diubah di
 * DiskusiWorkerPool / DiskusiActivity untuk itu.
 * =====================================================================
 *
 * Strategi umum (bukan per-situs):
 * - Cari kotak input dengan DAFTAR selector berurutan, ambil yang
 *   pertama yang terlihat (offsetParent != null).
 * - Isi teks dengan native setter (textarea/input, supaya React
 *   mendeteksinya) atau execCommand('insertText') (contenteditable).
 * - Kirim lewat tombol kirim ASLI (aria-label) kalau ketemu; kalau
 *   tidak, fallback tekan Enter di kotak input — TAPI hasil "ok-enter"
 *   BUKAN sukses: pengiriman baru dianggap berhasil setelah pesan user
 *   terverifikasi muncul di DOM (verifyUserMessageScript).
 * - Baca pesan asisten terakhir dengan DAFTAR selector berurutan,
 *   ambil yang terakhir dan panjangnya >= 20 karakter.
 * - Deteksi "sedang menjawab" lewat tombol Stop yang terlihat.
 * - Setiap querySelectorAll dibungkus try/catch (helper qall) supaya
 *   satu selector yang tidak didukung WebView lama tidak mematikan
 *   seluruh skrip.
 *
 * Hasil JS selalu string sederhana supaya gampang dibaca Kotlin:
 * - send: "ok" | "ok-enter" | "no-input" | "no-send" | "error:<pesan>"
 * - readLast: teks pesan (string kosong kalau tidak ketemu)
 * - isGenerating: "1" | "0"
 * - isLoggedIn: "1" (login) | "0" (belum) | "unknown" (halaman belum siap)
 * - countUserMessages: angka (string)
 * - verifyUserMessage: "1" (pesan user terakhir mengandung teks) | "0"
 * - stopGenerating / newChat: "1" (tombol terklik) | "0" (tidak ketemu)
 *
 * TIDAK ADA API key, TIDAK ADA server, TIDAK ADA layanan berbayar —
 * semua lewat WebView yang sudah login di HP Seed.
 */
object DiskusiAdapters {

    /** Satu worker di ruangan: nama, URL, dan adapter situsnya. */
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

        /** JS yang mengembalikan "1" kalau sudah login, "0" kalau belum,
         *  "unknown" kalau halaman belum bisa diputuskan. */
        fun isLoggedInScript(): String

        /** JS yang mengembalikan jumlah pesan user di thread ini. */
        fun countUserMessagesScript(): String

        /** JS yang mengembalikan "1" kalau pesan user TERAKHIR mengandung
         *  80 karakter pertama [textJson] (spasi dinormalisasi). */
        fun verifyUserMessageScript(textJson: String): String

        /** JS yang mengklik tombol Stop (berhenti menjawab) bila ada. */
        fun stopGeneratingScript(): String

        /** JS yang mengklik tombol "percakapan baru" bila ada — dipakai
         *  supaya tiap worker Muse membuka percakapan berbeda. */
        fun newChatScript(): String
    }

    // ------------------------------------------------------------------
    // Inti generik — dipakai kedua situs, hanya selector yang berbeda.
    // ------------------------------------------------------------------

    /** querySelectorAll yang aman: selector yang tidak didukung WebView
     *  (mis. :has() di WebView lama) mengembalikan daftar kosong,
     *  bukan melempar dan mematikan seluruh skrip. */
    private const val QALL =
        "function qall(s){try{return document.querySelectorAll(s);}catch(e){return [];}}"

    private fun jsonArr(items: List<String>): String =
        items.joinToString(",", "[", "]") { JSONObject.quote(it) }

    private fun buildSendJs(textJson: String, composer: List<String>, send: List<String>): String {
        val composerArr = jsonArr(composer)
        val sendArr = jsonArr(send)
        return "(function(){" +
            "var TEXT=$textJson;" +
            "var COMPOSER=$composerArr;" +
            "var SEND=$sendArr;" +
            QALL + ";" +
            "function vis(el){return !!el && el.offsetParent!==null;}" +
            "try{" +
            "var box=null;" +
            "for(var i=0;i<COMPOSER.length;i++){" +
            "var els=qall(COMPOSER[i]);" +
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
            "var btns=qall(SEND[k]);" +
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
        val selArr = jsonArr(messageSelectors)
        return "(function(){" +
            "var SELS=$selArr;" +
            QALL + ";" +
            "function txt(el){return (el.innerText||el.textContent||'').trim();}" +
            "try{" +
            "for(var i=0;i<SELS.length;i++){" +
            "var els=qall(SELS[i]);" +
            "for(var j=els.length-1;j>=0;j--){var t=txt(els[j]);" +
            "if(t.length>=20)return t;}" +
            "}" +
            "return '';" +
            "}catch(e){return '';}" +
            "})()"
    }

    private fun buildGeneratingJs(stopSelectors: List<String>): String {
        val selArr = jsonArr(stopSelectors)
        return "(function(){" +
            "var SELS=$selArr;" +
            QALL + ";" +
            "try{" +
            "for(var i=0;i<SELS.length;i++){" +
            "var els=qall(SELS[i]);" +
            "for(var j=0;j<els.length;j++){if(els[j].offsetParent!==null)return '1';}" +
            "}" +
            "return '0';" +
            "}catch(e){return '0';}" +
            "})()"
    }

    /** Deteksi login: URL halaman login/auth → belum; composer terlihat
     *  (atau ada di DOM — composer hanya ada sesudah login di kedua
     *  situs) → login; tombol login/signup terlihat → belum; kalau tidak
     *  ada yang cocok, halaman belum siap → "unknown". */
    private fun buildLoginJs(composer: List<String>): String {
        val composerArr = jsonArr(composer)
        return "(function(){" +
            "var COMPOSER=$composerArr;" +
            QALL + ";" +
            "try{" +
            "var u=location.href.toLowerCase();" +
            "if(u.indexOf('/login')!==-1||u.indexOf('/auth')!==-1||" +
            "u.indexOf('signin')!==-1||u.indexOf('signup')!==-1)return '0';" +
            "var anyComposer=false;" +
            "for(var i=0;i<COMPOSER.length;i++){" +
            "var els=qall(COMPOSER[i]);" +
            "for(var j=0;j<els.length;j++){" +
            "if(els[j].offsetParent!==null)return '1';" +
            "anyComposer=true;" +
            "}}" +
            "if(anyComposer)return '1';" +
            "var btns=document.querySelectorAll('button, a');" +
            "for(var k=0;k<btns.length;k++){" +
            "var t=(btns[k].innerText||'').trim().toLowerCase();" +
            "if(t==='log in'||t==='login'||t==='sign in'||t==='masuk'||t==='sign up')return '0';" +
            "}" +
            "return 'unknown';" +
            "}catch(e){return 'unknown';}" +
            "})()"
    }

    private fun buildCountUserJs(userMessages: List<String>): String {
        val selArr = jsonArr(userMessages)
        return "(function(){" +
            "var SELS=$selArr;" +
            QALL + ";" +
            "try{" +
            "var seen=new Set();var n=0;" +
            "for(var i=0;i<SELS.length;i++){" +
            "var els=qall(SELS[i]);" +
            "for(var j=0;j<els.length;j++){if(!seen.has(els[j])){seen.add(els[j]);n++;}}" +
            "}" +
            "return String(n);" +
            "}catch(e){return '0';}" +
            "})()"
    }

    /** Verifikasi kirim: pesan user TERAKHIR harus mengandung 80 karakter
     *  pertama teks yang dikirim (spasi/newline dinormalisasi, karena
     *  situs bisa merender ulang spasi). */
    private fun buildVerifyUserJs(userMessages: List<String>, textJson: String): String {
        val selArr = jsonArr(userMessages)
        return "(function(){" +
            "var TEXT=$textJson;" +
            "var SELS=$selArr;" +
            QALL + ";" +
            "function norm(s){return (s||'').replace(/\\s+/g,' ').trim();}" +
            "var want=norm(TEXT).slice(0,80);" +
            "if(!want)return '0';" +
            "try{" +
            "var last='';" +
            "for(var i=0;i<SELS.length;i++){" +
            "var els=qall(SELS[i]);" +
            "for(var j=els.length-1;j>=0;j--){" +
            "var t=norm(els[j].innerText||els[j].textContent||'');" +
            "if(t.length>0){last=t;break;}}" +
            "if(last)break;" +
            "}" +
            "if(!last)return '0';" +
            "return last.indexOf(want)!==-1?'1':'0';" +
            "}catch(e){return '0';}" +
            "})()"
    }

    private fun buildClickFirstJs(selectors: List<String>): String {
        val selArr = jsonArr(selectors)
        return "(function(){" +
            "var SELS=$selArr;" +
            QALL + ";" +
            "try{" +
            "for(var i=0;i<SELS.length;i++){" +
            "var els=qall(SELS[i]);" +
            "for(var j=0;j<els.length;j++){var b=els[j];" +
            "if(b.offsetParent!==null&&!b.disabled){b.click();return '1';}}" +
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
        private val userMessages: List<String>,
        private val stop: List<String>,
        private val newChat: List<String>,
    ) : SiteAdapter {
        override fun sendScript(textJson: String): String =
            buildSendJs(textJson, composer, send)

        override fun readLastScript(): String =
            buildReadJs(messages + GENERIC_MSG)

        override fun isGeneratingScript(): String =
            buildGeneratingJs(stop + GENERIC_STOP)

        override fun isLoggedInScript(): String =
            buildLoginJs(composer)

        override fun countUserMessagesScript(): String =
            buildCountUserJs(userMessages)

        override fun verifyUserMessageScript(textJson: String): String =
            buildVerifyUserJs(userMessages, textJson)

        override fun stopGeneratingScript(): String =
            buildClickFirstJs(stop + GENERIC_STOP)

        override fun newChatScript(): String =
            buildClickFirstJs(newChat)
    }

    // ------------------------------------------------------------------
    // Per situs. Selector = tebakan terbaik (lihat peringatan FRAGILE di
    // atas). Urutan = yang paling spesifik dulu, yang generik terakhir.
    // DOM live TIDAK bisa diverifikasi dari repo — adapter harus defensif.
    // ------------------------------------------------------------------

    /** Muse — Muse web (https://muse.ai). */
    val Muse: SiteAdapter = GenericAdapter(
        composer = listOf(
            "textarea",
            "div[contenteditable='true']",
            "div[role='textbox']",
            "textarea[placeholder*='Message' i]",
            "textarea[placeholder*='Ask' i]",
            "form textarea",
            "form [contenteditable='true']",
        ),
        send = listOf(
            "button[aria-label*='Send' i]",
            "button[aria-label*='Kirim' i]",
            "button[type='submit']",
            "form button[type='submit']",
            "button:has(svg[aria-label*='Send' i])",
            "[data-testid*='send' i]",
            "[data-testid*='submit' i]",
        ),
        messages = listOf("[class*='assistant']"),
        userMessages = listOf(
            "[data-message-author-role='user']",
            "[class*='user-message']",
            "[class*='human-message']",
        ),
        stop = listOf("button[aria-label*='Stop' i]"),
        newChat = listOf(
            "button[aria-label*='New chat' i]",
            "button[aria-label*='New conversation' i]",
            "button[title*='New chat' i]",
            "[data-testid*='new-chat' i]",
        ),
    )

    /** Claude (https://claude.ai) — composer ProseMirror contenteditable. */
    val Claude: SiteAdapter = GenericAdapter(
        composer = listOf(
            "div[contenteditable='true']",
            "div[role='textbox']",
            "textarea",
            ".ProseMirror",
            "div.ProseMirror[contenteditable='true']",
            "div[contenteditable='true'][role='textbox']",
        ),
        send = listOf(
            "button[aria-label='Send message']",
            "button[aria-label*='Send' i]",
            "button[type='submit']",
            "button[aria-label*='Submit' i]",
            "[data-testid*='send' i]",
        ),
        messages = listOf(
            ".font-claude-message",
            "[class*='claude-message']",
            "[class*='assistant']",
        ),
        userMessages = listOf(
            "[data-message-author-role='user']",
            "[class*='user-message']",
        ),
        stop = listOf(
            "button[aria-label='Stop response']",
            "button[aria-label*='Stop' i]",
        ),
        newChat = emptyList(),
    )

    /** Enam worker tetap ruangan, sesuai urutan chip di layar: lima Muse
     *  + Claude. v0.12.0: kelima Muse BERBAGI SATU login (satu proses,
     *  satu folder data WebView — lihat DiskusiWorkerPool) dan HARUS
     *  berada di 5 percakapan berbeda (gate live, lihat
     *  ensureDistinctConversations). Gemini DIHAPUS di v0.11.0 atas
     *  keputusan Seed (ruangan 6 worker: 5 Muse + Claude). */
    val PANELS: List<Panel> = listOf(
        Panel("muse1", "Muse 1", "https://muse.ai", Muse),
        Panel("muse2", "Muse 2", "https://muse.ai", Muse),
        Panel("muse3", "Muse 3", "https://muse.ai", Muse),
        Panel("muse4", "Muse 4", "https://muse.ai", Muse),
        Panel("muse5", "Muse 5", "https://muse.ai", Muse),
        Panel("claude", "Claude", "https://claude.ai", Claude),
    )
}
