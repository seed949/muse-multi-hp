package com.dorry.multimuse

/**
 * Logika murni "Tempel gambar" (v0.15.1, permintaan Seed: kirim
 * screenshot lewat tempel seperti di desktop). Membaca clipboard hanya
 * saat Seed menekan tombolnya (di SpaceActivity); file ini hanya
 * aturan main + naskah JavaScript yang disuntikkan ke halaman.
 * Gambar tidak disimpan ke mana pun — hanya diteruskan ke halaman.
 */
object PasteLogic {

    const val MAX_BYTES = 12 * 1024 * 1024

    fun isImageMime(mime: String?): Boolean =
        mime != null && mime.lowercase().startsWith("image/")

    fun extensionFor(mime: String?): String = when (mime?.lowercase()) {
        "image/png" -> "png"
        "image/jpeg", "image/jpg" -> "jpg"
        "image/webp" -> "webp"
        "image/gif" -> "gif"
        else -> "png"
    }

    fun fileName(mime: String?, nowMs: Long): String =
        "tempel-$nowMs.${extensionFor(mime)}"

    /** Pesan Bahasa Indonesia sederhana untuk hasil tempel. */
    fun messageFor(result: String?): String = when {
        result == null -> "Tempel gagal, coba lagi ya"
        result.contains("paste") -> "Gambar ditempel — cek kotak chat, lalu kirim"
        result.contains("file") -> "Gambar dilampirkan — cek kotak chat, lalu kirim"
        result.contains("none") -> "Kotak chat tidak ketemu — ketuk kotak chat dulu, lalu tempel lagi"
        else -> "Tempel gagal, coba lagi ya"
    }

    /**
     * Naskah JS: ubah base64 jadi File, lalu kirim event paste ke kotak
     * chat (textarea/contenteditable yang sedang fokus, atau yang
     * pertama ketemu). Kalau tidak ada kotak chat, isi input file.
     * Mengembalikan "paste" / "file" / "none" / "error:…".
     */
    fun jsScript(base64: String, mime: String, name: String): String {
        val safeMime = mime.replace("'", "")
        val safeName = name.replace("'", "").replace("\\", "")
        return """
            (function(){try{
            var b=atob('$base64');var a=new Uint8Array(b.length);
            for(var i=0;i<b.length;i++){a[i]=b.charCodeAt(i);}
            var f=new File([a],'$safeName',{type:'$safeMime'});
            var dt=new DataTransfer();dt.items.add(f);
            var el=document.activeElement;
            var target=null;
            if(el&&(el.tagName==='TEXTAREA'||el.isContentEditable)){target=el;}
            if(!target){target=document.querySelector('textarea,[contenteditable="true"]');}
            if(target){target.focus();
              var ev=new ClipboardEvent('paste',{bubbles:true,cancelable:true});
              try{Object.defineProperty(ev,'clipboardData',{value:dt});}catch(e){}
              target.dispatchEvent(ev);
              return 'paste';}
            var input=document.querySelector('input[type="file"]');
            if(input){input.files=dt.files;
              input.dispatchEvent(new Event('change',{bubbles:true}));
              return 'file';}
            return 'none';
            }catch(e){return 'error:'+e.message;}})()
        """.trimIndent()
    }
}
