package com.dorry.multimuse

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Base64
import com.dorry.multimuse.data.DownloadDirFile
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Authenticator
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.PasswordAuthentication
import java.net.Proxy
import java.net.URL

/**
 * Unduhan rapi v0.15 (fitur 5), diperbaiki v0.16.1:
 * - Batal menutup stream + memutus koneksi aktif, jadi read() yang
 *   memblokir langsung lepas dan bar bisa hilang saat itu juga.
 * - Redirect diikuti manual (tautan bertanda tangan sering redirect;
 *   HttpURLConnection tidak mengikuti http->https sendiri).
 * - Satu percobaan ulang untuk kegagalan jaringan sementara (mis.
 *   tersendat saat video sedang diputar), bukan untuk 4xx/Batal.
 * - Blob besar diterima per potongan ke file sementara, bukan satu
 *   base64 utuh di memori.
 * - File setengah jadi dibersihkan di semua jalur tujuan.
 * Gambar masuk galeri (Pictures/MuseMulti), video Movies/MuseMulti,
 * file lain Download/MuseMulti — atau folder pilihan Seed (SAF).
 * Unduhan lewat proxy slot ini kalau proxy dipasang.
 */
class SlotDownloader(private val context: Context) {

    @Volatile var cancelled = false
        private set

    @Volatile private var activeConnection: HttpURLConnection? = null
    @Volatile private var activeInput: InputStream? = null

    /** Batal: tandai + lepas read() yang memblokir sekarang juga. */
    fun cancel() {
        cancelled = true
        try { activeInput?.close() } catch (e: Exception) { /* sudah tertutup */ }
        try { activeConnection?.disconnect() } catch (e: Exception) { /* sudah putus */ }
    }

    private fun throwIfCancelled() {
        if (cancelled) throw DownloadException(DownloadFix.CANCELLED_MESSAGE)
    }

    /**
     * Unduh http/https ke file sementara dulu, baru disimpan rapi.
     * File sementara membuat percobaan ulang bisa MENYAMBUNG unduhan
     * sebagian (Range) alih-alih mulai dari nol, dan file setengah
     * jadi tidak pernah muncul di galeri/folder tujuan.
     * cookieProvider ditanya per URL tujuan (termasuk setelah
     * redirect), jadi cookie sesi hanya dikirim ke host yang memang
     * memilikinya di CookieManager slot ini.
     * onProgress(persen 0..100, -1 = tidak diketahui).
     */
    fun downloadHttp(
        url: String,
        userAgent: String,
        cookieProvider: (String) -> String?,
        referer: String?,
        fileName: String,
        mimeType: String?,
        proxy: ProxyConf?,
        onProgress: (Int) -> Unit,
    ): String {
        if (DownloadFix.isStreamingUrl(url)) {
            throw DownloadException(DownloadFix.streamingMessage())
        }
        val temp = File.createTempFile("unduhan-http-", ".tmp", context.cacheDir)
        try {
            var attempt = 0
            var mime = mimeType
            while (true) {
                throwIfCancelled()
                try {
                    mime = downloadHttpOnce(
                        url, userAgent, cookieProvider, referer, proxy, temp, onProgress,
                    ) ?: mime
                    break
                } catch (e: DownloadException) {
                    if (!DownloadFix.shouldRetry(e.httpCode, cancelled, attempt)) throw e
                    attempt += 1
                } catch (e: Exception) {
                    if (cancelled) throw DownloadException(DownloadFix.CANCELLED_MESSAGE)
                    if (!DownloadFix.shouldRetry(null, cancelled, attempt)) {
                        throw DownloadException(DownloadFix.errorForException(e))
                    }
                    attempt += 1
                }
            }
            throwIfCancelled()
            val finalMime = DownloadLogic.mimeFor(fileName, mime)
            FileInputStream(temp).use { input ->
                return saveStream(input, fileName, finalMime, temp.length(), onProgress)
            }
        } finally {
            try { temp.delete() } catch (e: Exception) { /* abaikan */ }
        }
    }

    /**
     * Satu percobaan unduh ke [temp] (menyambung isinya bila server
     * menghormati Range). Mengembalikan Content-Type server bila ada.
     */
    private fun downloadHttpOnce(
        startUrl: String,
        userAgent: String,
        cookieProvider: (String) -> String?,
        referer: String?,
        proxy: ProxyConf?,
        temp: File,
        onProgress: (Int) -> Unit,
    ): String? {
        val javaProxy = proxy?.let {
            Proxy(
                if (it.scheme.startsWith("socks")) Proxy.Type.SOCKS else Proxy.Type.HTTP,
                InetSocketAddress(it.host, it.port),
            )
        }
        if (proxy != null && !proxy.username.isNullOrEmpty()) {
            // Proses ini hanya milik satu slot; kredensial proxy slot ini
            // saja, dan HANYA untuk tantangan dari proxy (CONNECT https /
            // 407 http / SOCKS) — bukan untuk server tujuan yang meminta
            // Basic auth, supaya sandi proxy tidak bocor ke server.
            Authenticator.setDefault(object : Authenticator() {
                override fun getPasswordAuthentication(): PasswordAuthentication? =
                    if (requestorType == RequestorType.PROXY) {
                        PasswordAuthentication(proxy.username, proxy.password.orEmpty().toCharArray())
                    } else {
                        null
                    }
            })
        }
        var url = startUrl
        var redirects = 0
        var restarts = 0
        while (true) {
            throwIfCancelled()
            val bytesDone = if (temp.exists()) temp.length() else 0L
            val conn = if (javaProxy != null) {
                URL(url).openConnection(javaProxy) as HttpURLConnection
            } else {
                URL(url).openConnection() as HttpURLConnection
            }
            activeConnection = conn
            try {
                conn.connectTimeout = 20_000
                conn.readTimeout = 60_000
                conn.instanceFollowRedirects = false
                conn.setRequestProperty("User-Agent", userAgent)
                conn.setRequestProperty("Accept", "*/*")
                conn.setRequestProperty("Accept-Encoding", "identity")
                if (!referer.isNullOrBlank()) conn.setRequestProperty("Referer", referer)
                val cookie = try { cookieProvider(url) } catch (e: Exception) { null }
                if (!cookie.isNullOrEmpty()) conn.setRequestProperty("Cookie", cookie)
                DownloadFix.rangeHeader(bytesDone)?.let {
                    conn.setRequestProperty("Range", it)
                }
                if (proxy != null && !proxy.username.isNullOrEmpty() &&
                    DownloadFix.proxyAuthHeaderNeeded(proxy.scheme, url)
                ) {
                    val cred = "${proxy.username}:${proxy.password.orEmpty()}"
                    val b64 = Base64.encodeToString(cred.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
                    conn.setRequestProperty("Proxy-Authorization", "Basic $b64")
                }
                val code = conn.responseCode
                throwIfCancelled()
                if (DownloadFix.isRedirect(code)) {
                    val location = conn.getHeaderField("Location")
                    if (location.isNullOrBlank() || redirects >= 5) {
                        throw DownloadException(DownloadFix.friendlyError(code), code)
                    }
                    url = URL(URL(url), location).toString()
                    redirects += 1
                    continue
                }
                when (DownloadFix.resumeAction(code, bytesDone, conn.getHeaderField("Content-Range"))) {
                    ResumeAction.FAIL ->
                        throw DownloadException(DownloadFix.friendlyError(code), code)
                    ResumeAction.RESTART -> {
                        if (code == 200) {
                            // Server kirim dari awal: kosongkan lalu tulis
                            // badan jawaban ini, jangan minta ulang.
                            FileOutputStream(temp, false).close()
                            return readBody(conn, temp, 0L, onProgress)
                        }
                        if (restarts >= 2) {
                            throw DownloadException(DownloadFix.friendlyError(code), code)
                        }
                        restarts += 1
                        FileOutputStream(temp, false).close()
                        continue
                    }
                    ResumeAction.APPEND -> return readBody(conn, temp, bytesDone, onProgress)
                }
            } finally {
                if (activeConnection === conn) activeConnection = null
                activeInput = null
                conn.disconnect()
            }
        }
    }

    /** Salin badan jawaban ke file sementara (append dari [bytesDone]). */
    private fun readBody(
        conn: HttpURLConnection,
        temp: File,
        bytesDone: Long,
        onProgress: (Int) -> Unit,
    ): String? {
        val length = conn.contentLengthLong
        val total = if (length > 0) bytesDone + length else -1L
        val input = conn.inputStream
        activeInput = input
        FileOutputStream(temp, true).use { out ->
            copyWithProgress(input, out, total, onProgress, alreadyDone = bytesDone)
        }
        return conn.contentType
    }

    /** Simpan data: URL kecil (base64 utuh dari halaman). */
    fun saveBase64(
        base64: String,
        fileName: String,
        mimeType: String?,
        onProgress: (Int) -> Unit,
    ): String {
        throwIfCancelled()
        val bytes = Base64.decode(base64, Base64.DEFAULT)
        val mime = DownloadLogic.mimeFor(fileName, mimeType)
        return saveStream(bytes.inputStream(), fileName, mime, bytes.size.toLong(), onProgress)
    }

    // ---- Blob per potongan (v0.16.1) ----

    private var blobTempFile: File? = null
    private var blobOut: FileOutputStream? = null
    private var blobDone = 0L
    private var blobTotal = 0L

    /** Mulai terima blob. False = sudah dibatalkan, halaman berhenti. */
    fun beginBlob(totalBytes: Long): Boolean {
        if (cancelled) return false
        closeBlobTemp(delete = true)
        val file = File.createTempFile("unduhan-blob-", ".tmp", context.cacheDir)
        blobTempFile = file
        blobOut = FileOutputStream(file)
        blobDone = 0
        blobTotal = totalBytes
        return true
    }

    /** Terima satu potongan base64. False = batal, halaman berhenti kirim. */
    fun blobChunk(base64: String, onProgress: (Int) -> Unit): Boolean {
        if (cancelled) {
            closeBlobTemp(delete = true)
            return false
        }
        val out = blobOut ?: return false
        val bytes = Base64.decode(base64, Base64.DEFAULT)
        out.write(bytes)
        blobDone += bytes.size
        onProgress(DownloadFix.percentOf(blobDone, blobTotal))
        return !cancelled
    }

    /** Semua potongan diterima: simpan file sementara ke tujuan rapi. */
    fun finishBlob(fileName: String, mimeType: String?, onProgress: (Int) -> Unit): String {
        throwIfCancelled()
        val file = blobTempFile ?: throw DownloadException(DownloadFix.friendlyError(null))
        try { blobOut?.flush() } catch (e: Exception) { /* ditutup di bawah */ }
        try { blobOut?.close() } catch (e: Exception) { /* sudah tertutup */ }
        blobOut = null
        try {
            val mime = DownloadLogic.mimeFor(fileName, mimeType)
            FileInputStream(file).use { input ->
                return saveStream(input, fileName, mime, file.length(), onProgress)
            }
        } finally {
            closeBlobTemp(delete = true)
        }
    }

    /** Buang blob setengah jadi (batal/gagal dari halaman). */
    fun abortBlob() {
        closeBlobTemp(delete = true)
    }

    private fun closeBlobTemp(delete: Boolean) {
        try { blobOut?.close() } catch (e: Exception) { /* sudah tertutup */ }
        blobOut = null
        if (delete) {
            try { blobTempFile?.delete() } catch (e: Exception) { /* abaikan */ }
        }
        blobTempFile = null
        blobDone = 0
        blobTotal = 0
    }

    private fun saveStream(
        input: InputStream,
        fileName: String,
        mime: String,
        total: Long,
        onProgress: (Int) -> Unit,
    ): String {
        val safeName = DownloadLogic.safeFileName(fileName)
        val kind = DownloadLogic.kind(mime, safeName)
        val customDir = DownloadDirFile.read(context)
        if (customDir != null) {
            val uri = createInTree(customDir, safeName, mime)
                ?: throw DownloadException("folder unduhan pilihan tidak bisa ditulis")
            try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    copyWithProgress(input, out, total, onProgress)
                } ?: throw DownloadException("folder unduhan pilihan tidak bisa dibuka")
            } catch (e: Exception) {
                // File setengah jadi dibersihkan, termasuk saat Batal.
                try { DocumentsContract.deleteDocument(context.contentResolver, uri) }
                catch (ignored: Exception) { /* abaikan */ }
                throw e
            }
            return "tersimpan di folder pilihanmu: $safeName"
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val collection = when (kind) {
                DownloadKind.IMAGE -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                DownloadKind.VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                DownloadKind.FILE -> MediaStore.Downloads.EXTERNAL_CONTENT_URI
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, safeName)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, DownloadLogic.relativeFolder(kind))
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(collection, values)
                ?: throw DownloadException("galeri menolak file ini")
            try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    copyWithProgress(input, out, total, onProgress)
                } ?: throw DownloadException("tidak bisa menulis ke galeri")
            } catch (e: Exception) {
                context.contentResolver.delete(uri, null, null)
                throw e
            }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            context.contentResolver.update(uri, values, null, null)
            val where = when (kind) {
                DownloadKind.IMAGE -> "galeri (Pictures/MuseMulti)"
                DownloadKind.VIDEO -> "folder video (Movies/MuseMulti)"
                DownloadKind.FILE -> "folder Download/MuseMulti"
            }
            return "tersimpan di $where: $safeName"
        }
        // Android 9 ke bawah: folder publik biasa.
        val dirType = when (kind) {
            DownloadKind.IMAGE -> Environment.DIRECTORY_PICTURES
            DownloadKind.VIDEO -> Environment.DIRECTORY_MOVIES
            DownloadKind.FILE -> Environment.DIRECTORY_DOWNLOADS
        }
        val dir = File(Environment.getExternalStoragePublicDirectory(dirType), "MuseMulti")
        dir.mkdirs()
        val file = File(dir, safeName)
        try {
            FileOutputStream(file).use { out -> copyWithProgress(input, out, total, onProgress) }
        } catch (e: Exception) {
            try { file.delete() } catch (ignored: Exception) { /* abaikan */ }
            throw e
        }
        return "tersimpan di ${file.absolutePath}"
    }

    private fun createInTree(treeUri: Uri, name: String, mime: String): Uri? {
        return try {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val parent = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            DocumentsContract.createDocument(context.contentResolver, parent, mime, name)
        } catch (e: Exception) {
            null
        }
    }

    private fun copyWithProgress(
        input: InputStream,
        out: OutputStream,
        total: Long,
        onProgress: (Int) -> Unit,
        alreadyDone: Long = 0L,
    ) {
        val buffer = ByteArray(64 * 1024)
        var done = alreadyDone
        var lastPercent = -2
        while (true) {
            if (cancelled) throw DownloadException(DownloadFix.CANCELLED_MESSAGE)
            val read = try {
                input.read(buffer)
            } catch (e: Exception) {
                // Batal menutup stream dari thread UI: read() lepas di sini.
                if (cancelled) throw DownloadException(DownloadFix.CANCELLED_MESSAGE)
                throw e
            }
            if (read < 0) break
            out.write(buffer, 0, read)
            done += read
            val percent = DownloadFix.percentOf(done, total)
            if (percent != lastPercent) {
                lastPercent = percent
                onProgress(percent)
            }
        }
        if (cancelled) throw DownloadException(DownloadFix.CANCELLED_MESSAGE)
        out.flush()
        onProgress(100)
    }
}
