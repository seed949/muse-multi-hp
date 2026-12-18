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
 * Unduhan rapi v0.15 (fitur 5): gambar masuk galeri (Pictures/MuseMulti),
 * video masuk Movies/MuseMulti, file lain Download/MuseMulti — atau
 * folder pilihan Seed sendiri (SAF) kalau diatur. Ada kemajuan + batal.
 * Unduhan lewat proxy slot ini kalau proxy dipasang.
 */
class SlotDownloader(private val context: Context) {

    @Volatile var cancelled = false
        private set

    fun cancel() {
        cancelled = true
    }

    /** Unduh http/https. onProgress(persen 0..100, -1 = tidak diketahui). */
    fun downloadHttp(
        url: String,
        userAgent: String,
        cookie: String?,
        fileName: String,
        mimeType: String?,
        proxy: ProxyConf?,
        onProgress: (Int) -> Unit,
    ): String {
        cancelled = false
        val javaProxy = proxy?.let {
            Proxy(
                if (it.scheme.startsWith("socks")) Proxy.Type.SOCKS else Proxy.Type.HTTP,
                InetSocketAddress(it.host, it.port),
            )
        }
        if (proxy != null && !proxy.username.isNullOrEmpty()) {
            // Proses ini hanya milik satu slot; kredensial proxy slot ini saja.
            Authenticator.setDefault(object : Authenticator() {
                override fun getPasswordAuthentication(): PasswordAuthentication =
                    PasswordAuthentication(proxy.username, proxy.password.orEmpty().toCharArray())
            })
        }
        val conn = if (javaProxy != null) {
            URL(url).openConnection(javaProxy) as HttpURLConnection
        } else {
            URL(url).openConnection() as HttpURLConnection
        }
        conn.connectTimeout = 20_000
        conn.readTimeout = 60_000
        conn.setRequestProperty("User-Agent", userAgent)
        if (!cookie.isNullOrEmpty()) conn.setRequestProperty("Cookie", cookie)
        if (proxy != null && !proxy.scheme.startsWith("socks") && !proxy.username.isNullOrEmpty()) {
            val cred = "${proxy.username}:${proxy.password.orEmpty()}"
            val b64 = Base64.encodeToString(cred.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
            conn.setRequestProperty("Proxy-Authorization", "Basic $b64")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw Exception("server menjawab $code")
            val total = conn.contentLengthLong
            val mime = DownloadLogic.mimeFor(fileName, mimeType ?: conn.contentType)
            conn.inputStream.use { input ->
                return saveStream(input, fileName, mime, total, onProgress)
            }
        } finally {
            conn.disconnect()
        }
    }

    /** Simpan data: URL / hasil blob: (base64 dari halaman). */
    fun saveBase64(
        base64: String,
        fileName: String,
        mimeType: String?,
        onProgress: (Int) -> Unit,
    ): String {
        cancelled = false
        val bytes = Base64.decode(base64, Base64.DEFAULT)
        val mime = DownloadLogic.mimeFor(fileName, mimeType)
        return saveStream(bytes.inputStream(), fileName, mime, bytes.size.toLong(), onProgress)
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
                ?: throw Exception("folder unduhan pilihan tidak bisa ditulis")
            context.contentResolver.openOutputStream(uri)?.use { out ->
                copyWithProgress(input, out, total, onProgress)
            } ?: throw Exception("folder unduhan pilihan tidak bisa dibuka")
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
                ?: throw Exception("galeri menolak file ini")
            try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    copyWithProgress(input, out, total, onProgress)
                } ?: throw Exception("tidak bisa menulis ke galeri")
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
        FileOutputStream(file).use { out -> copyWithProgress(input, out, total, onProgress) }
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
    ) {
        val buffer = ByteArray(64 * 1024)
        var done = 0L
        var lastPercent = -2
        while (true) {
            if (cancelled) throw Exception("unduhan dibatalkan")
            val read = input.read(buffer)
            if (read < 0) break
            out.write(buffer, 0, read)
            done += read
            val percent = if (total > 0) ((done * 100) / total).toInt().coerceIn(0, 100) else -1
            if (percent != lastPercent) {
                lastPercent = percent
                onProgress(percent)
            }
        }
        out.flush()
        onProgress(100)
    }
}
