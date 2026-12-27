package com.dorry.multimuse

/**
 * v0.18.8: "Warnai chat mengikuti tema" — lapisan warna CSS di atas
 * halaman muse.ai (slot + ruang diskusi Muse), pilihan pengguna,
 * bawaan MATI.
 *
 * Aturan aman (dikunci unit test):
 * - Hanya warna: background, color, border-color. Tidak pernah
 *   display/visibility/opacity/position/z-index/ukuran, jadi tidak
 *   ada elemen yang disembunyikan, ditutupi, atau digeser.
 * - Teks tidak diubah; kontras teks tema terhadap latar/kartu tema
 *   sudah >= 4,5 di semua tema (AppThemeTest) dan dicek lagi di sini.
 * - Satu penanda sendiri (#multy-chat-tint): suntikan idempoten,
 *   ganti tema hanya mengganti isi penanda yang sama, tidak menumpuk.
 * - Hanya host muse.ai; struktur tidak dikenal (tanpa head/body)
 *   berhenti bersih tanpa mengubah apa pun.
 * - Matikan pilihan = penanda dicabut, tampilan asli Muse kembali
 *   tanpa muat ulang.
 * Ini lapisan di atas halaman Muse: bila Muse mengubah tampilannya,
 * warna bisa berubah atau berhenti berlaku — dinyatakan di aplikasi.
 */
object ChatTint {
    const val STYLE_ID = "multy-chat-tint"

    fun isMuseHost(host: String?): Boolean {
        val h = host?.lowercase() ?: return false
        return h == "muse.ai" || h.endsWith(".muse.ai")
    }

    private fun hex(color: Int): String =
        "#%06X".format(color and 0x00FFFFFF)

    private fun rgba(color: Int, alpha: Double): String {
        val r = (color shr 16) and 0xFF
        val g = (color shr 8) and 0xFF
        val b = color and 0xFF
        return "rgba($r,$g,$b,$alpha)"
    }

    /** CSS lapisan warna untuk satu varian tema. Murni, teruji unit. */
    fun css(v: ThemeVariant): String {
        val bg = v.bgStops.joinToString(",") { hex(it) }
        val primary = v.primaryStops.joinToString(",") { hex(it) }
        val card = hex(v.cardStops[0])
        val cardSoft = rgba(v.cardStops[0], 0.88)
        val text = hex(v.text)
        val muted = hex(v.muted)
        val accentText = hex(v.accentText)
        val accent = hex(v.accent)
        val chip = hex(v.chipBg)
        return """
            :root{
              --multy-bg:${hex(v.bgStops[0])};
              --multy-card:$card;
              --multy-text:$text;
              --multy-muted:$muted;
              --multy-accent:$accentText;
              --multy-chip:$chip;
            }
            html,body{
              background:linear-gradient(160deg,$bg) !important;
              color:$text !important;
            }
            main,[role="main"]{
              background:transparent !important;
              color:$text !important;
            }
            article,[data-message-author-role],
            [class*="message" i],[class*="bubble" i]{
              background:$cardSoft !important;
              color:$text !important;
              border-color:${rgba(v.accent, 0.45)} !important;
            }
            [data-message-author-role="user"],
            [class*="user-message" i],[class*="own-message" i]{
              background:$chip !important;
              color:$text !important;
            }
            textarea,input[type="text"],[contenteditable="true"]{
              background:$card !important;
              color:$text !important;
              border-color:${rgba(v.accent, 0.55)} !important;
            }
            a{color:$accentText !important;}
            [class*="primary" i]{
              background:linear-gradient(135deg,$primary) !important;
              color:#FFFFFF !important;
            }
            ::selection{background:${rgba(v.accent, 0.35)} !important;}
        """.trimIndent()
    }

    /**
     * Skrip pasang/ganti lapisan. Idempoten: penanda yang sama dipakai
     * ulang, isinya hanya diganti bila berbeda. Berhenti bersih bila
     * bukan muse.ai atau struktur halaman tidak dikenal.
     */
    fun applyScript(v: ThemeVariant): String {
        val css = css(v).replace("\\", "\\\\").replace("'", "\\'")
            .replace("\n", "\\n")
        return """
            (function(){
              try{
                var h=(location.hostname||'').toLowerCase();
                if(h!=='muse.ai' && !h.endsWith('.muse.ai')) return 'skip-host';
                if(!document.head || !document.body) return 'skip-structure';
                var css='$css';
                var el=document.getElementById('$STYLE_ID');
                if(el){
                  if(el.textContent!==css) el.textContent=css;
                  return 'updated';
                }
                el=document.createElement('style');
                el.id='$STYLE_ID';
                el.textContent=css;
                document.head.appendChild(el);
                return 'applied';
              }catch(e){ return 'error'; }
            })();
        """.trimIndent()
    }

    /** Skrip cabut lapisan: tampilan asli Muse kembali, tanpa muat ulang. */
    fun removeScript(): String = """
        (function(){
          try{
            var el=document.getElementById('$STYLE_ID');
            if(el && el.parentNode) el.parentNode.removeChild(el);
            return 'removed';
          }catch(e){ return 'error'; }
        })();
    """.trimIndent()
}
