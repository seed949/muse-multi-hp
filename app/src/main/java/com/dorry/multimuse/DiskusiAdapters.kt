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
 * Selector Muse di bawah ini DIVERIFIKASI terhadap DOM live muse.ai
 * pada 2026-12-08 dari tiga proyek independen yang mengotomasi
 * muse.ai di produksi dan membaca DOM live:
 *  - agentstudio/beeper-muse (composer `textarea[aria-label="Message"]`,
 *    tombol `button[aria-label="Send"]`, bubble user
 *    `.bg-chat-user-bubble`, bubble agen
 *    `.hatch-chat-groupable-bubble:not(.bg-chat-user-bubble)`,
 *    Stop `button[aria-label*="Stop" i]`, thread baru via
 *    `window.next.router.push('/thread/new')`);
 *  - muse2api (composer yang sama, pesan ber-atribut
 *    `[data-message-item][data-message-id][data-message-role]`,
 *    log pesan `[role="log"][aria-label="Chat messages"]`, isi
 *    composer lewat native setter + event input — terverifikasi
 *    berhasil mengirim);
 *  - hackmit (2026-09-19: muse.ai TIDAK PUNYA tombol kirim —
 *    "send | none — Enter submits", thread baru lewat sidebar).
 * Selector lama v0.12.0 (`[data-message-author-role='user']`,
 * `[class*='user-message']`, `[class*='assistant']`) adalah markup
 * gaya ChatGPT dan TIDAK ADA di muse.ai (aplikasi Tailwind tanpa
 * test-id stabil di bubble) — karena itu verifikasi kirim SELALU
 * gagal dan semua pesan dilaporkan "tidak terkirim" di tes live
 * 2026-12-08, meskipun composer mungkin sudah terisi.
 * Pemilik situs bisa mengubah DOM kapan saja tanpa pemberitahuan —
 * dan situs-situs ini memang sering berubah.
 *
 * Dua akar masalah kirim v0.12.0 (tes live Seed, 2026-12-08):
 *  (1) Verifikasi buta: selector baca/verifikasi tidak cocok dengan
 *      DOM muse.ai, jadi `pollVerify` tidak pernah menemukan bubble
 *      user → `Failed("unverified")` untuk SEMUA worker.
 *  (2) Jalur submit tidak andal: tombol kirim diklik di tick yang
 *      sama dengan pengisian — sebelum React mengaktifkan tombol —
 *      lalu jatuh ke synthetic Enter keydown yang TIDAK memicu
 *      submit form native; muse.ai juga tidak selalu menampilkan
 *      tombol kirim (hackmit). Akibatnya pesan kemungkinan tidak
 *      pernah keluar dari composer.
 * Perbaikan v0.12.1: selector muse.ai yang terverifikasi; kirim
 * bertahap (isi + baca-balik → tunggu tombol aktif → klik → fallback
 * form.requestSubmit() → Enter synthetic terakhir); verifikasi dua
 * jalur (teks bubble ATAU jumlah bubble bertambah + composer kosong);
 * thread baru via router Next.js (`window.next.router.push`) dengan
 * fallback muat `/thread/new`, dan verifikasi thread segar — supaya
 * 5 worker Muse benar-benar di 5 percakapan berbeda (GATE W1–W5).
 *
 * DOM claude.ai TIDAK diverifikasi live (tidak ada sumber independen
 * yang dibaca) — selector Claude tetap kandidat berlapis seperti
 * v0.12.0, ditambah `[data-message-role]` sebagai kandidat ekstra.
 * Hasil akhir SELALU diverifikasi (lihat DiskusiWorkerPool.send:
 * pesan user harus benar-benar muncul di DOM sebelum dilaporkan
 * terkirim). JANGAN pernah lapor sukses tanpa bukti DOM.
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
 *   pertama yang terlihat (getClientRects + visibility — BUKAN
 *   offsetParent, karena offsetParent null untuk elemen fixed).
 * - Isi teks dengan native setter (textarea/input, supaya React
 *   mendeteksinya) atau execCommand('insertText') (contenteditable),
 *   lalu BACA-BALIK panjang teks yang terisi ("ok:<len>").
 * - Kirim BERTAHAP: tunggu ~500 ms supaya React mengaktifkan tombol,
 *   klik tombol kirim ASLI (aria-label) kalau aktif; kalau tidak ada
 *   tombol / masih disabled, submit form lewat requestSubmit();
 *   synthetic Enter hanya upaya terakhir. Sukses HANYA setelah pesan
 *   user terverifikasi muncul di DOM (verifyUserMessageScript) ATAU
 *   jumlah bubble user bertambah + composer kosong.
 * - Baca pesan asisten terakhir dengan DAFTAR selector berurutan,
 *   ambil yang terakhir dan panjangnya >= 20 karakter.
 * - Deteksi "sedang menjawab" lewat tombol Stop yang terlihat.
 * - Setiap querySelectorAll dibungkus try/catch (helper qall) supaya
 *   satu selector yang tidak didukung WebView lama tidak mematikan
 *   seluruh skrip.
 *
 * Hasil JS selalu string sederhana supaya gampang dibaca Kotlin:
 * - fill: "ok:<len>" | "no-input" | "fill-failed"
 * - clickSend: "clicked" | "disabled" | "missing"
 * - submitForm: "submitted" | "no-form"
 * - enterFallback: "ok-enter" | "no-input"
 * - isComposerEmpty: "1" | "0"
 * - readLast: teks pesan (string kosong kalau tidak ketemu)
 * - isGenerating: "1" | "0"
 * - isLoggedIn: "1" (login) | "0" (belum) | "unknown" (halaman belum siap)
 * - countUserMessages: angka (string)
 * - verifyUserMessage: "1" (pesan user terakhir mengandung teks) | "0"
 * - stopGenerating / newChat: "1" (tombol terklik) | "0" (tidak ketemu)
 * - newThread: "ok-router" | "no-router" | "unsupported"
 * - freshThread: "1" (thread segar) | "0"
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
        /** JS yang mengisi kotak input dengan [textJson] (bukan mengirim).
         *  [textJson] HARUS hasil JSONObject.quote(teks) — jangan
         *  memasukkan teks mentah (tanda kutip akan merusak JS).
         *  Balikan: "ok:<len>" | "no-input" | "fill-failed".
         *  v0.12.1: isi + kirim DIPISAH — tombol kirim tidak boleh
         *  diklik di tick yang sama dengan pengisian (React belum
         *  mengaktifkannya). Lihat DiskusiWorkerPool.send. */
        fun fillScript(textJson: String): String

        /** JS yang mengklik tombol kirim yang sedang AKTIF.
         *  Balikan: "clicked" | "disabled" | "missing". */
        fun clickSendScript(): String

        /** JS yang men-submit form pembungkus composer lewat
         *  `form.requestSubmit()` (memicu handler submit React).
         *  Balikan: "submitted" | "no-form". */
        fun submitFormScript(): String

        /** JS fallback terakhir: synthetic Enter keydown di composer.
         *  Balikan: "ok-enter" | "no-input". Synthetic keydown TIDAK
         *  memicu submit form native — hanya upaya terakhir. */
        fun enterFallbackScript(): String

        /** JS yang mengembalikan "1" kalau composer kosong, "0" kalau
         *  berisi teks / tidak ada. */
        fun isComposerEmptyScript(): String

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

        /** JS yang membuka percakapan baru via router Next.js
         *  (`window.next.router.push('/thread/new')`).
         *  Balikan: "ok-router" | "no-router" | "unsupported". */
        fun newThreadScript(): String

        /** JS yang mengembalikan "1" kalau halaman ini thread segar:
         *  URL `/thread/...` + composer ada + BELUM ada bubble pesan
         *  user. Dipakai memverifikasi thread baru benar-benar dibuat. */
        fun freshThreadScript(): String
    }

    // ------------------------------------------------------------------
    // Inti generik — dipakai kedua situs, hanya selector yang berbeda.
    // ------------------------------------------------------------------

    /** querySelectorAll yang aman: selector yang tidak didukung WebView
     *  (mis. :has() di WebView lama) mengembalikan daftar kosong,
     *  bukan melempar dan mematikan seluruh skrip. */
    private const val QALL =
        "function qall(s){try{return document.querySelectorAll(s);}catch(e){return [];}}"

    /** `vis(el)`: elemen terlihat — punya kotak layout DAN tidak
     *  `visibility:hidden`. Sengaja TIDAK memakai `offsetParent !==
     *  null`: offsetParent bernilai null untuk elemen `position:fixed`,
     *  sehingga tombol kirim / composer yang fixed akan salah dibaca
     *  "tidak terlihat". */
    private const val VIS =
        "function vis(el){try{return !!el&&el.getClientRects().length>0&&" +
            "getComputedStyle(el).visibility!=='hidden';}catch(e){return !!el&&el.offsetParent!==null;}}"

    private fun jsonArr(items: List<String>): String =
        items.joinToString(",", "[", "]") { JSONObject.quote(it) }

    /** Cari composer yang terlihat (selector pertama yang cocok). */
    private const val FIND_BOX =
        "var box=null;" +
            "for(var i=0;i<COMPOSER.length;i++){" +
            "var els=qall(COMPOSER[i]);" +
            "for(var j=0;j<els.length;j++){if(vis(els[j])){box=els[j];break;}}" +
            "if(box)break;" +
            "}"

    /** Tahap 1 — isi composer, lalu BACA-BALIK panjang teks yang terisi.
     *  Percobaan pertama: native setter + event input (cara muse2api,
     *  terverifikasi mengirim di muse.ai). Percobaan kedua:
     *  execCommand insertText (jalur hackmit Input.insertText). */
    private fun buildFillJs(textJson: String, composer: List<String>): String {
        val composerArr = jsonArr(composer)
        return "(function(){" +
            "var TEXT=$textJson;" +
            "var COMPOSER=$composerArr;" +
            QALL + ";" +
            VIS + ";" +
            "try{" +
            FIND_BOX +
            "if(!box)return 'no-input';" +
            "function readLen(){try{if(box.tagName==='TEXTAREA'||box.tagName==='INPUT')" +
            "return (box.value||'').length;return (box.innerText||box.textContent||'').length;}" +
            "catch(e){return 0;}}" +
            "box.focus();" +
            "if(box.tagName==='TEXTAREA'||box.tagName==='INPUT'){" +
            "var proto=box.tagName==='TEXTAREA'?window.HTMLTextAreaElement.prototype:window.HTMLInputElement.prototype;" +
            "var setter=Object.getOwnPropertyDescriptor(proto,'value').set;" +
            "if(setter){setter.call(box,TEXT);}else{box.value=TEXT;}" +
            "}else{" +
            "try{document.execCommand('selectAll',false,null);}catch(e){}" +
            "var okIns=false;" +
            "try{okIns=document.execCommand('insertText',false,TEXT);}catch(e){}" +
            "if(!okIns){box.textContent=TEXT;}" +
            "}" +
            "box.dispatchEvent(new Event('input',{bubbles:true}));" +
            "box.dispatchEvent(new Event('change',{bubbles:true}));" +
            "if(readLen()>0)return 'ok:'+readLen();" +
            "try{box.focus();document.execCommand('insertText',false,TEXT);}" +
            "catch(e){}" +
            "try{box.dispatchEvent(new Event('input',{bubbles:true}));}catch(e){}" +
            "if(readLen()>0)return 'ok:'+readLen();" +
            "return 'fill-failed';" +
            "}catch(e){return 'error:'+(e&&e.message?e.message:'unknown');}" +
            "})()"
    }

    /** Tahap 2 — klik tombol kirim yang terlihat dan tidak disabled.
     *  "disabled" berarti React belum mengaktifkan tombol — panggil
     *  lagi setelah jeda, jangan langsung fallback ke Enter. */
    private fun buildClickSendJs(send: List<String>): String {
        val sendArr = jsonArr(send)
        return "(function(){" +
            "var SEND=$sendArr;" +
            QALL + ";" +
            VIS + ";" +
            "try{" +
            "var sawDisabled=false;" +
            "for(var k=0;k<SEND.length;k++){" +
            "var btns=qall(SEND[k]);" +
            "for(var m=0;m<btns.length;m++){var b=btns[m];" +
            "if(!vis(b))continue;" +
            "if(b.disabled){sawDisabled=true;continue;}" +
            "b.click();return 'clicked';}}" +
            "return sawDisabled?'disabled':'missing';" +
            "}catch(e){return 'error:'+(e&&e.message?e.message:'unknown');}" +
            "})()"
    }

    /** Tahap 3 — submit form pembungkus composer via requestSubmit()
     *  (memicu handler submit React — TIDAK memakai form.submit()
     *  yang melewati handler). */
    private fun buildSubmitFormJs(composer: List<String>): String {
        val composerArr = jsonArr(composer)
        return "(function(){" +
            "var COMPOSER=$composerArr;" +
            QALL + ";" +
            VIS + ";" +
            "try{" +
            FIND_BOX +
            "if(!box)return 'no-form';" +
            "var f=null;try{f=box.closest?box.closest('form'):null;}catch(e){f=null;}" +
            "if(!f)return 'no-form';" +
            "if(typeof f.requestSubmit==='function'){f.requestSubmit();return 'submitted';}" +
            "return 'no-form';" +
            "}catch(e){return 'no-form';}" +
            "})()"
    }

    /** Tahap 4 (terakhir) — synthetic Enter keydown di composer.
     *  Di muse.ai ini sering TIDAK memicu submit — hanya upaya
     *  terakhir sebelum dilaporkan gagal lewat verifikasi. */
    private fun buildEnterJs(composer: List<String>): String {
        val composerArr = jsonArr(composer)
        return "(function(){" +
            "var COMPOSER=$composerArr;" +
            QALL + ";" +
            VIS + ";" +
            "try{" +
            FIND_BOX +
            "if(!box)return 'no-input';" +
            "box.focus();" +
            "var ev=new KeyboardEvent('keydown',{key:'Enter',code:'Enter',keyCode:13,which:13,bubbles:true,cancelable:true});" +
            "box.dispatchEvent(ev);" +
            "return 'ok-enter';" +
            "}catch(e){return 'no-input';}" +
            "})()"
    }

    /** "1" kalau composer kosong (untuk jalur verifikasi kedua:
     *  jumlah bubble bertambah + composer kosong = terkirim). */
    private fun buildComposerEmptyJs(composer: List<String>): String {
        val composerArr = jsonArr(composer)
        return "(function(){" +
            "var COMPOSER=$composerArr;" +
            QALL + ";" +
            VIS + ";" +
            "try{" +
            "for(var i=0;i<COMPOSER.length;i++){" +
            "var els=qall(COMPOSER[i]);" +
            "for(var j=0;j<els.length;j++){var b=els[j];if(!vis(b))continue;" +
            "var v='';if(b.tagName==='TEXTAREA'||b.tagName==='INPUT')v=b.value||'';" +
            "else v=b.innerText||b.textContent||'';" +
            "return v.trim().length===0?'1':'0';}}" +
            "return '0';" +
            "}catch(e){return '0';}" +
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
            VIS + ";" +
            "try{" +
            "for(var i=0;i<SELS.length;i++){" +
            "var els=qall(SELS[i]);" +
            "for(var j=0;j<els.length;j++){if(vis(els[j]))return '1';}" +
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
            VIS + ";" +
            "try{" +
            "var u=location.href.toLowerCase();" +
            "if(u.indexOf('/login')!==-1||u.indexOf('/auth')!==-1||" +
            "u.indexOf('signin')!==-1||u.indexOf('signup')!==-1)return '0';" +
            "var anyComposer=false;" +
            "for(var i=0;i<COMPOSER.length;i++){" +
            "var els=qall(COMPOSER[i]);" +
            "for(var j=0;j<els.length;j++){" +
            "if(vis(els[j]))return '1';" +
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
            VIS + ";" +
            "try{" +
            "for(var i=0;i<SELS.length;i++){" +
            "var els=qall(SELS[i]);" +
            "for(var j=0;j<els.length;j++){var b=els[j];" +
            "if(vis(b)&&!b.disabled){b.click();return '1';}}" +
            "}" +
            "return '0';" +
            "}catch(e){return '0';}" +
            "})()"
    }

    /** Thread baru via router Next.js — cara muse2api (SOFT_NEW_THREAD):
     *  `window.next.router.push('/thread/new')`. Tanpa navigasi penuh,
     *  jadi login + state WebView tetap utuh. */
    private fun buildNewThreadJs(): String {
        return "(function(){try{var r=window.next&&window.next.router;" +
            "if(r&&typeof r.push==='function'){r.push('/thread/new');return 'ok-router';}" +
            "return 'no-router';}catch(e){return 'no-router';}})()"
    }

    /** Thread segar = URL `/thread/...` (termasuk `/thread/new`) +
     *  composer ada + BELUM ada bubble pesan user. Kalau halaman masih
     *  di `/` (home) atau masih di thread lama, ini '0'. */
    private fun buildFreshThreadJs(userMessages: List<String>, composer: List<String>): String {
        val selUser = jsonArr(userMessages)
        val selComp = jsonArr(composer)
        return "(function(){" +
            "var UA=$selUser;" +
            "var CA=$selComp;" +
            QALL + ";" +
            "try{" +
            "var p=location.pathname||'';" +
            "if(p.indexOf('/thread/')!==0)return '0';" +
            "var hasComp=false;" +
            "for(var i=0;i<CA.length;i++){if(qall(CA[i]).length>0){hasComp=true;break;}}" +
            "if(!hasComp)return '0';" +
            "for(var j=0;j<UA.length;j++){if(qall(UA[j]).length>0)return '0';}" +
            "return '1';" +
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
        private val supportsRouter: Boolean,
    ) : SiteAdapter {
        override fun fillScript(textJson: String): String =
            buildFillJs(textJson, composer)

        override fun clickSendScript(): String =
            buildClickSendJs(send)

        override fun submitFormScript(): String =
            buildSubmitFormJs(composer)

        override fun enterFallbackScript(): String =
            buildEnterJs(composer)

        override fun isComposerEmptyScript(): String =
            buildComposerEmptyJs(composer)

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

        override fun newThreadScript(): String =
            if (supportsRouter) buildNewThreadJs()
            else "(function(){return 'unsupported';})()"

        override fun freshThreadScript(): String =
            buildFreshThreadJs(userMessages, composer)
    }

    // ------------------------------------------------------------------
    // Per situs. Selector Muse = DIVERIFIKASI DOM live 2026-12-08
    // (lihat peringatan FRAGILE di atas). Urutan = yang paling spesifik
    // dulu, yang generik terakhir. Selector Claude = kandidat berlapis
    // (belum diverifikasi live) — adapter harus defensif.
    // ------------------------------------------------------------------

    /** Muse — Muse web (https://muse.ai). */
    val Muse: SiteAdapter = GenericAdapter(
        // composer — terverifikasi live (agentstudio/beeper-muse,
        // muse2api): muse.ai memakai textarea[aria-label="Message"].
        composer = listOf(
            "textarea[aria-label=\"Message\"]",
            "textarea",
            "div[contenteditable='true']",
            "div[role='textbox']",
            "form textarea",
        ),
        // tombol kirim — agentstudio memvalidasi
        // button[aria-label="Send"]; hackmit (2026-09-19) mencatat
        // muse.ai TIDAK PUNYA tombol kirim ("send | none — Enter
        // submits"), jadi daftar ini hanya kandidat dan pool selalu
        // punya fallback form.requestSubmit() + Enter.
        send = listOf(
            "button[aria-label=\"Send\"]",
            "button[aria-label*=\"Send\" i]",
            "button[type=\"submit\"]",
            "form button[type=\"submit\"]",
            "[data-testid*=\"send\" i]",
        ),
        // bubble asisten — terverifikasi live (beeper-muse, muse2api).
        // `[class*='assistant']` lama TIDAK ADA di muse.ai — dihapus.
        messages = listOf(
            ".hatch-chat-groupable-bubble:not(.bg-chat-user-bubble)",
            "div[class*=\"hatch-agent-bubble-bg\"]",
            "[data-message-item][data-message-role=\"assistant\"]",
            "[data-message-role=\"assistant\"]",
        ),
        // bubble user — terverifikasi live (beeper-muse, muse2api).
        // Selector lama gaya ChatGPT ([data-message-author-role='user'],
        // [class*='user-message']) TIDAK ADA di muse.ai — dihapus.
        userMessages = listOf(
            ".bg-chat-user-bubble",
            "[data-message-item][data-message-role=\"user\"]",
            "[data-message-role=\"user\"]",
        ),
        // tombol Stop — terverifikasi (muse2api, beeper-muse).
        stop = listOf(
            "button[aria-label*=\"Stop\" i]",
            "button[aria-label*=\"Stop generating\" i]",
        ),
        // tombol percakapan baru — fallback lama (sidebar; di viewport
        // 1x1px kemungkinan tersembunyi, jadi BUKAN jalur utama lagi).
        newChat = listOf(
            "button[aria-label=\"New chat\"]",
            "button[aria-label*=\"New chat\" i]",
            "button[aria-label*=\"New conversation\" i]",
            "button[title*=\"New chat\" i]",
            "a[href=\"/thread/new\"]",
            "[data-testid*=\"new-chat\" i]",
        ),
        supportsRouter = true,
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
            "[data-message-role=\"assistant\"]",
        ),
        userMessages = listOf(
            "[data-message-author-role='user']",
            "[class*='user-message']",
            "[data-message-role=\"user\"]",
        ),
        stop = listOf(
            "button[aria-label='Stop response']",
            "button[aria-label*='Stop' i]",
        ),
        newChat = emptyList(),
        supportsRouter = false,
    )

    /** Enam worker tetap ruangan, sesuai urutan chip di layar: lima Muse
     *  + Claude. v0.12.0: kelima Muse BERBAGI SATU login (satu proses,
     *  satu folder data WebView — lihat DiskusiWorkerPool) dan HARUS
     *  berada di 5 percakapan berbeda (gate live, lihat
     *  ensureDistinctConversations). v0.12.1: thread baru dibuat via
     *  router Next.js + diverifikasi segar (bukan klik tombol sidebar
     *  yang tersembunyi di viewport 1x1px). Gemini DIHAPUS di v0.11.0
     *  atas keputusan Seed (ruangan 6 worker: 5 Muse + Claude). */
    val PANELS: List<Panel> = listOf(
        Panel("muse1", "Muse 1", "https://muse.ai", Muse),
        Panel("muse2", "Muse 2", "https://muse.ai", Muse),
        Panel("muse3", "Muse 3", "https://muse.ai", Muse),
        Panel("muse4", "Muse 4", "https://muse.ai", Muse),
        Panel("muse5", "Muse 5", "https://muse.ai", Muse),
        Panel("claude", "Claude", "https://claude.ai", Claude),
    )
}
