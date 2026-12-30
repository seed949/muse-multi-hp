package com.dorry.multimuse

/**
 * "Warnai chat mengikuti tema" — lapisan warna di atas halaman
 * muse.ai (slot + ruang diskusi Muse), pilihan pengguna,
 * bawaan MATI.
 *
 * Riwayat dari tangkapan layar Zeed:
 * - v0.18.8 pemilih kelas generik ([class*="primary"] dsb.)
 *   mengenai wadah teks bersarang -> blok pekat. Dilarang lagi.
 * - v0.18.9 hanya gradasi html/body + main transparan -> tidak
 *   terlihat sama sekali, karena wadah aplikasi muse.ai yang
 *   opak (putih) menutupi gradasi di bawahnya.
 * - v0.19.0 pendekatan terukur di halaman: skrip mengukur wadah
 *   besar (menutupi sebagian besar layar) yang latar opaknya
 *   sama/nyaris sama dengan warna latar halaman, lalu hanya
 *   wadah-wadah itu yang dibuat transparan (gaya sebaris, bisa
 *   dicabut persis). Gradasi tema di html/body jadi terlihat.
 *   Gelembung pesan tidak disentuh: ukurannya jauh lebih kecil
 *   dari ambang wadah besar dan warnanya beda dari latar.
 *   Warna teks, ikon, dan tata letak tidak diubah.
 * - Gradasi varian terang diperkuat memakai warna chip tema
 *   supaya benar-benar terlihat di halaman terang, tetap kontras
 *   >= 4,5 terhadap teks gelap asli Muse (dikunci unit test).
 *
 * Varian terang/gelap mengikuti halaman Muse yang sedang tampil
 * (dideteksi dari warna latar halaman), bukan tema aplikasi.
 * Satu penanda sendiri (#multy-chat-tint), idempoten, hanya host
 * muse.ai, pengamat DOM memasang ulang lapisan saat halaman
 * SPA mengganti wadahnya, mematikan pilihan mencabut penanda
 * dan memulihkan gaya wadah tanpa muat ulang.
 */
object ChatTint {
    const val STYLE_ID = "multy-chat-tint"

    /** Ambang wadah besar, dikunci unit test. */
    const val MIN_WIDTH_RATIO = 0.5
    const val MIN_HEIGHT_RATIO = 0.4
    const val MAX_CHANNEL_DIFF = 28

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

    /** Campur dua warna ARGB; [t] 0 = a penuh, 1 = b penuh. */
    fun blend(a: Int, b: Int, t: Double): Int {
        fun ch(shift: Int): Int {
            val x = (a shr shift) and 0xFF
            val y = (b shr shift) and 0xFF
            return (x + (y - x) * t).toInt().coerceIn(0, 255)
        }
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    /**
     * Hentian gradasi chat v0.19.2: tangkapan layar Zeed v0.19.1
     * warnanya masih pudar pastel (campuran warna utama hanya
     * 18–30% terang / 16% gelap). Campuran dinaikkan jauh —
     * terang 60%/45%, gelap 45% — supaya kejenuhan dan kedalaman
     * gradasi terasa hidup mengikuti tema, bukan washed out.
     * Batasnya kontras teks asli Muse >= 4,5 di semua tema
     * (terendah Merah Rubi terang 4,56) dan gelembung asli tidak
     * disentuh; keduanya dikunci unit test termasuk ambang
     * kejenuhan HSV supaya tidak kembali pudar.
     */
    fun gradientStops(v: ThemeVariant): List<Int> =
        if (v.dark) v.bgStops.map { blend(it, v.primaryStops[1], 0.45) }
        else listOf(
            blend(v.chipBg, v.primaryStops[1], 0.60),
            blend(v.bgStops[1], v.primaryStops[1], 0.45),
            blend(v.chipBg, v.primaryStops[0], 0.60),
            blend(v.bgStops[3 % v.bgStops.size], v.primaryStops[1], 0.45),
        )

    fun gradient(v: ThemeVariant): String =
        "linear-gradient(160deg," +
            gradientStops(v).joinToString(",") { hex(it) } + ")"

    /**
     * CSS dasar lapisan. Hanya latar halaman + aksen garis fokus;
     * transparansi wadah besar dilakukan skrip terukur, bukan
     * pemilih kelas.
     */
    fun css(v: ThemeVariant): String {
        val accentLine = rgba(v.accent, 0.65)
        return """
            html,body{
              background:${gradient(v)} !important;
              background-attachment:fixed !important;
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
     * Skrip pasang/ganti lapisan untuk satu palet. Mengukur wadah
     * besar opak sewarna latar halaman dan mentransparankannya;
     * menyimpan gaya asli tiap wadah untuk dipulihkan persis.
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
                function restore(){
                  var marked=document.querySelectorAll('[data-multy-tint]');
                  for(var i=0;i<marked.length;i++){
                    var e=marked[i];
                    var orig=e.getAttribute('data-multy-tint');
                    if(orig) e.style.cssText=orig;
                    else e.removeAttribute('style');
                    e.removeAttribute('data-multy-tint');
                  }
                }
                var old=document.getElementById('$STYLE_ID');
                if(old && old.parentNode) old.parentNode.removeChild(old);
                restore();
                window.__multyTintBase=null;
                function parse(c){
                  var m=/rgba?\((\d+),\s*(\d+),\s*(\d+)(?:,\s*([\d.]+))?\)/.exec(c||'');
                  if(!m) return null;
                  var a=m[4]===undefined?1:parseFloat(m[4]);
                  return {r:+m[1],g:+m[2],b:+m[3],a:a};
                }
                function lum(c){return (0.299*c.r+0.587*c.g+0.114*c.b)/255;}
                function bigEnough(e){
                  var r=e.getBoundingClientRect();
                  var vw=window.innerWidth||1, vh=window.innerHeight||1;
                  var wide=r.width>=vw*$MIN_WIDTH_RATIO && r.height>=vh*$MIN_HEIGHT_RATIO;
                  var tall=r.height>=vh*0.8 && r.width>=40;
                  return wide||tall;
                }
                function paint(){
                  var base=null;
                  var els=document.body.querySelectorAll('*');
                  var cands=[];
                  for(var i=0;i<els.length && cands.length<400;i++){
                    var e=els[i];
                    if(e.id==='$STYLE_ID') continue;
                    if(!bigEnough(e)) continue;
                    var cs=getComputedStyle(e);
                    if(cs.backgroundImage && cs.backgroundImage!=='none') continue;
                    var col=parse(cs.backgroundColor);
                    if(!col || col.a<0.9) continue;
                    cands.push({e:e,col:col,area:e.getBoundingClientRect().width*e.getBoundingClientRect().height});
                  }
                  cands.sort(function(x,y){return y.area-x.area;});
                  if(window.__multyTintBase) base=window.__multyTintBase;
                  else if(cands.length){ base=cands[0].col; window.__multyTintBase=base; }
                  if(!base){
                    var bc=parse(getComputedStyle(document.body).backgroundColor);
                    if(bc && bc.a>=0.9) base=bc;
                  }
                  var pageDark;
                  if(base) pageDark=lum(base)<0.5;
                  else pageDark=!!(window.matchMedia &&
                    window.matchMedia('(prefers-color-scheme: dark)').matches);
                  var el=document.getElementById('$STYLE_ID');
                  if(!el){
                    el=document.createElement('style');
                    el.id='$STYLE_ID';
                    document.head.appendChild(el);
                  }
                  el.textContent=pageDark ? $dark : $light;
                  var done=0;
                  if(base){
                    for(var j=0;j<cands.length && done<40;j++){
                      var c=cands[j];
                      if(Math.abs(c.col.r-base.r)>$MAX_CHANNEL_DIFF) continue;
                      if(Math.abs(c.col.g-base.g)>$MAX_CHANNEL_DIFF) continue;
                      if(Math.abs(c.col.b-base.b)>$MAX_CHANNEL_DIFF) continue;
                      if(c.e.hasAttribute('data-multy-tint')) continue;
                      c.e.setAttribute('data-multy-tint', c.e.style.cssText||'');
                      c.e.style.setProperty('background','transparent','important');
                      done++;
                    }
                  }
                  return (pageDark?'applied-dark':'applied-light')+':'+done;
                }
                var result=paint();
                if(window.__multyTintObs) window.__multyTintObs.disconnect();
                if(window.__multyTintThemeObs) window.__multyTintThemeObs.disconnect();
                var timer=null;
                var obs=new MutationObserver(function(){
                  if(timer) clearTimeout(timer);
                  timer=setTimeout(function(){ try{paint();}catch(e){} },300);
                });
                obs.observe(document.body,{childList:true,subtree:true});
                // Ganti terang/gelap halaman mengubah class/style
                // html/body: warna dasar lama tidak boleh dipakai lagi,
                // wadah lama dipulihkan lalu diukur ulang dari awal.
                var themeObs=new MutationObserver(function(){
                  if(timer) clearTimeout(timer);
                  timer=setTimeout(function(){
                    try{restore();window.__multyTintBase=null;paint();}catch(e){}
                  },300);
                });
                themeObs.observe(document.documentElement,
                  {attributes:true,attributeFilter:['class','style','data-theme']});
                themeObs.observe(document.body,
                  {attributes:true,attributeFilter:['class','style','data-theme']});
                window.__multyTintThemeObs=themeObs;
                window.__multyTintObs=obs;
                return result;
              }catch(e){ return 'error'; }
            })();
        """.trimIndent()
    }

    /**
     * Lapisan tampilan chat lapang (v0.19.1, koreksi Zeed: view
     * chat-nya yang diubah, bukan huruf dibesarkan membabi buta).
     * Terukur di halaman, tanpa pemilih kelas: gelembung dikenali
     * dari bentuknya (lebar sebagian layar, sudut membulat, latar
     * opak, berisi teks, bukan kotak ketik/tombol tetap), lalu
     * dilebarkan memakai layar lebih penuh dan diberi jarak lega.
     * Gaya asli disimpan dan dipulihkan persis saat diganti/dicabut.
     * Kotak ketik tidak disentuh: unsur yang memuat textarea/input/
     * contenteditable dan unsur fixed/sticky dilewati.
     */
    fun viewScript(size: ChatFontSize): String = """
        (function(){
          try{
            var h=(location.hostname||'').toLowerCase();
            if(h!=='muse.ai' && !h.endsWith('.muse.ai')) return 'skip-host';
            if(!document.body) return 'skip-structure';
            function restore(){
              var marked=document.querySelectorAll('[data-multy-view]');
              for(var i=0;i<marked.length;i++){
                var e=marked[i];
                var orig=e.getAttribute('data-multy-view');
                if(orig) e.style.cssText=orig;
                else e.removeAttribute('style');
                e.removeAttribute('data-multy-view');
              }
            }
            restore();
            function parse(c){
              var m=/rgba?\((\d+),\s*(\d+),\s*(\d+)(?:,\s*([\d.]+))?\)/.exec(c||'');
              if(!m) return null;
              return {a:m[4]===undefined?1:parseFloat(m[4])};
            }
            function paint(){
              restore();
              var vw=window.innerWidth||1, vh=window.innerHeight||1;
              var els=document.body.querySelectorAll('div,article,section,li');
              var cands=[];
              for(var i=0;i<els.length;i++){
                var e=els[i];
                var r=e.getBoundingClientRect();
                if(r.width<vw*0.35 || r.width>vw*0.985) continue;
                if(r.height<24 || r.height>vh*0.5) continue;
                if(!e.textContent || e.textContent.trim().length<2) continue;
                if(e.querySelector('textarea,input,[contenteditable="true"]')) continue;
                var cs=getComputedStyle(e);
                if(cs.position==='fixed' || cs.position==='sticky') continue;
                if(parseFloat(cs.borderTopLeftRadius||'0')<8) continue;
                var col=parse(cs.backgroundColor);
                if(!col || col.a<0.85) continue;
                cands.push({e:e,area:r.width*r.height});
              }
              cands.sort(function(x,y){return x.area-y.area;});
              var chosen=[];
              for(var j=0;j<cands.length && chosen.length<80;j++){
                var c=cands[j].e, nested=false;
                for(var k=0;k<chosen.length;k++){
                  if(c.contains(chosen[k]) || chosen[k].contains(c)){nested=true;break;}
                }
                if(!nested) chosen.push(c);
              }
              for(var n=0;n<chosen.length;n++){
                var b=chosen[n];
                b.setAttribute('data-multy-view', b.style.cssText||'');
                b.style.setProperty('max-width','${size.bubbleWidthPct}%','important');
                b.style.setProperty('margin-bottom','${size.gapPx}px','important');
                b.style.setProperty('line-height','1.55','important');
              }
              return 'view:'+chosen.length;
            }
            var result=paint();
            if(window.__multyViewObs) window.__multyViewObs.disconnect();
            var timer=null;
            var obs=new MutationObserver(function(){
              if(timer) clearTimeout(timer);
              timer=setTimeout(function(){ try{paint();}catch(e){} },400);
            });
            obs.observe(document.body,{childList:true,subtree:true});
            window.__multyViewObs=obs;
            return result;
          }catch(e){ return 'error'; }
        })();
    """.trimIndent()

    /** Skrip cabut lapisan: penanda, pengamat, dan gaya wadah dipulihkan. */
    fun removeScript(): String = """
        (function(){
          try{
            if(window.__multyTintObs){window.__multyTintObs.disconnect();window.__multyTintObs=null;}
            if(window.__multyTintThemeObs){window.__multyTintThemeObs.disconnect();window.__multyTintThemeObs=null;} window.__multyTintBase=null;
            if(window.__multyViewObs){window.__multyViewObs.disconnect();window.__multyViewObs=null;}
            var el=document.getElementById('$STYLE_ID');
            if(el && el.parentNode) el.parentNode.removeChild(el);
            var vmarked=document.querySelectorAll('[data-multy-view]');
            for(var v=0;v<vmarked.length;v++){
              var ve=vmarked[v];
              var vorig=ve.getAttribute('data-multy-view');
              if(vorig) ve.style.cssText=vorig;
              else ve.removeAttribute('style');
              ve.removeAttribute('data-multy-view');
            }
            var marked=document.querySelectorAll('[data-multy-tint]');
            for(var i=0;i<marked.length;i++){
              var e=marked[i];
              var orig=e.getAttribute('data-multy-tint');
              if(orig) e.style.cssText=orig;
              else e.removeAttribute('style');
              e.removeAttribute('data-multy-tint');
            }
            return 'removed';
          }catch(e){ return 'error'; }
        })();
    """.trimIndent()
}
