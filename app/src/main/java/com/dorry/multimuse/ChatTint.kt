package com.dorry.multimuse

/**
 * v0.18.8: "Warnai chat mengikuti tema" — lapisan warna CSS di atas
 * halaman muse.ai (slot + ruang diskusi Muse), pilihan pengguna,
 * bawaan MATI.
 *
 * v0.18.9 (perbaikan dari tangkapan layar Zeed): pemilih lama terlalu
 * luas — [class*="primary"], [class*="message"], [class*="bubble"]
 * mengenai kelas utilitas dan wadah teks bersarang di seluruh
 * halaman, sehingga hampir semua blok teks jadi kotak pekat seperti
 * teks terpilih dan bilah samping ikut terwarnai. Sekarang lapisan
 * dipersempit drastis, hanya:
 * - latar halaman (html, body) gradasi tema;
 * - permukaan besar main/[role="main"] dibuat transparan supaya
 *   gradasi terlihat, tanpa menyentuh wadah di dalamnya;
 * - aksen garis fokus kotak ketik (border/outline saja).
 * Gelembung pesan, wadah teks, bilah samping, ikon, dan warna teks
 * TIDAK diubah sama sekali — tetap asli Muse, jadi keterbacaan dan
 * tata letak tidak bisa dirusak lapisan ini.
 *
 * Varian terang/gelap mengikuti halaman Muse yang sedang tampil
 * (dideteksi dari warna latar halaman), bukan tema aplikasi: tema
 * aplikasi gelap di atas halaman Muse terang tidak lagi memaksa
 * latar gelap di bawah teks gelap.
 *
 * Aturan aman lain tetap: satu penanda sendiri (#multy-chat-tint),
 * idempoten, hanya host muse.ai, struktur tidak dikenal berhenti
 * bersih, mematikan pilihan mencabut penanda tanpa muat ulang.
 * Ini lapisan di atas halaman Muse: bila Muse mengubah
 * tampilannya, warna bisa berubah atau berhenti berlaku —
 * dinyatakan di aplikasi.
 */
object ChatTint {
    const val STYLE_ID = "multy-chat-tint"

    /** Pemilih yang boleh disentuh lapisan. Dikunci unit test. */
    val ALLOWED_SELECTORS = setOf(
        "html", "body", "main", "[role=\"main\"]",
        "textarea:focus", "input[type=\"text\"]:focus",
        "[contenteditable=\"true\"]:focus",
    )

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

    /**
     * CSS lapisan warna untuk satu varian tema. Murni, teruji unit.
     * Hanya latar halaman + permukaan besar transparan + aksen garis
     * fokus. Tidak ada warna teks, tidak ada latar wadah pesan.
     */
    fun css(v: ThemeVariant): String {
        val bg = v.bgStops.joinToString(",") { hex(it) }
        val accentLine = rgba(v.accent, 0.65)
        return """
            html,body{
              background:linear-gradient(160deg,$bg) !important;
            }
            main,[role="main"]{
              background:transparent !important;
            }
            textarea:focus,input[type="text"]:focus,[contenteditable="true"]:focus{
              border-color:$accentLine !important;
              outline-color:$accentLine !important;
            }
        """.trimIndent()
    }

    private fun jsString(s: String): String =
        "'" + s.replace("\\", "\\\\").replace("'", "\\'")
            .replace("\n", "\\n") + "'"

    /**
     * Skrip pasang/ganti lapisan untuk satu palet. Varian terang atau
     * gelap dipilih di halaman dari warna latar Muse yang sedang
     * tampil, supaya teks asli Muse tetap terbaca. Idempoten: satu
     * penanda dipakai ulang. Berhenti bersih bila bukan muse.ai atau
     * struktur halaman tidak dikenal.
     */
    fun applyScript(palette: AppPalette): String {
        val light = jsString(css(palette.light))
        val dark = jsString(css(palette.darkVariant))
        return """
            (function(){
              try{
                var h=(location.hostname||'').toLowerCase();
                if(h!=='muse.ai' && !h.endsWith('.muse.ai')) return 'skip-host';
                if(!document.head || !document.body) return 'skip-structure';
                var el=document.getElementById('$STYLE_ID');
                if(el && el.parentNode) el.parentNode.removeChild(el);
                function lum(c){
                  var m=/rgba?\((\d+),\s*(\d+),\s*(\d+)(?:,\s*([\d.]+))?\)/.exec(c||'');
                  if(!m) return -1;
                  if(m[4]!==undefined && parseFloat(m[4])===0) return -1;
                  return (0.299*m[1]+0.587*m[2]+0.114*m[3])/255;
                }
                var pageDark=null;
                var cands=[document.querySelector('main'),document.body,document.documentElement];
                for(var i=0;i<cands.length;i++){
                  if(!cands[i]) continue;
                  var l=lum(getComputedStyle(cands[i]).backgroundColor);
                  if(l>=0){ pageDark=l<0.5; break; }
                }
                if(pageDark===null){
                  pageDark=!!(window.matchMedia &&
                    window.matchMedia('(prefers-color-scheme: dark)').matches);
                }
                var css=pageDark ? $dark : $light;
                el=document.createElement('style');
                el.id='$STYLE_ID';
                el.textContent=css;
                document.head.appendChild(el);
                return pageDark ? 'applied-dark' : 'applied-light';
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
