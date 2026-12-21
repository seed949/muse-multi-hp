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

    /**
     * Tentukan mime gambar clipboard v0.17: utamakan tipe dari
     * ContentResolver, jatuh ke mime yang dinyatakan ClipDescription.
     * Screenshot HP sering memberi URI yang getType()-nya null padahal
     * deskripsinya menyatakan image/png — versi lama menolaknya
     * sebagai "bukan gambar" sehingga tombol terasa tidak aktif.
     */
    fun resolveImageMime(resolverType: String?, descriptionMimes: List<String>): String? {
        if (isImageMime(resolverType)) return resolverType!!.lowercase()
        return descriptionMimes.firstOrNull { isImageMime(it) }?.lowercase()
            ?: if (descriptionMimes.any { it == "*/*" || it == "image/*" }) {
                "image/png"
            } else {
                null
            }
    }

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
            // Jalur 1 (paling andal): input file lampiran yang menerima
            // gambar. Event paste sintetis sering diabaikan halaman
            // modern karena clipboardData-nya kosong/tidak bisa diatur.
            var inputs=document.querySelectorAll('input[type="file"]');
            for(var k=0;k<inputs.length;k++){
              var acc=(inputs[k].getAttribute('accept')||'').toLowerCase();
              if(acc===''||acc.indexOf('image')>=0||acc.indexOf('*/*')>=0){
                try{inputs[k].files=dt.files;
                  inputs[k].dispatchEvent(new Event('input',{bubbles:true}));
                  inputs[k].dispatchEvent(new Event('change',{bubbles:true}));
                  return 'file';}catch(e){}
              }
            }
            // Jalur 2: event paste ke kotak chat fokus/pertama.
            var el=document.activeElement;
            var target=null;
            if(el&&(el.tagName==='TEXTAREA'||el.isContentEditable)){target=el;}
            if(!target){target=document.querySelector('textarea,[contenteditable="true"]');}
            if(target){target.focus();
              var ev=new ClipboardEvent('paste',{bubbles:true,cancelable:true});
              try{Object.defineProperty(ev,'clipboardData',{value:dt});}catch(e){}
              target.dispatchEvent(ev);
              return 'paste';}
            return 'none';
            }catch(e){return 'error:'+e.message;}})()
        """.trimIndent()
    }
}
