package com.dorry.multimuse

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.dorry.multimuse.data.Space

/**
 * Notifikasi lokal per Space (v2, item 5).
 *
 * HASIL PENYELIDIKAN — baca dulu sebelum mengira ini push asli:
 *
 * 1. WebView TIDAK BISA menerima push. Source Chromium sendiri
 *    (android_webview/lib/aw_main_delegate.cc) mematikan keduanya:
 *    "Web Notification API and the Push API are not supported
 *    (crbug.com/434712)" — dan MDN mencatat PushManager + Notification
 *    sebagai unsupported di Android WebView. Service worker memang jalan
 *    di WebView (API 24+, untuk cache offline), tapi PushManager dan
 *    ServiceWorkerRegistration.showNotification() tetap tidak didukung —
 *    jadi walaupun muse.ai mendaftarkan service worker, tidak ada
 *    subscription push yang bisa dibuat.
 *
 * 2. Push asli (FCM) butuh server + kredensial FCM + backend yang tahu
 *    kapan sebuah akun Muse ada aktivitas. Kita tidak punya ketiganya
 *    (tidak ada akses ke server Muse, tidak ada proyek FCM untuk aplikasi
 *    ini). Karena itu push asli TIDAK DIBANGUN — dan tidak dipalsukan.
 *
 * Yang BENAR-BENAR dibangun di sini — notifikasi lokal:
 * - Saat proses Space masih hidup di latar belakang, SpaceActivity
 *   memantau perubahan halaman WebView-nya (judul halaman lewat
 *   WebChromeClient.onReceivedTitle + cek berkala indikator generik di DOM
 *   lewat evaluateJavascript). Kalau ada perubahan SELAMA Space di latar
 *   belakang, aplikasi menampilkan satu notifikasi lokal Android.
 * - Satu channel notifikasi per slot (channelId "space_N", nama channel =
 *   nama Space). TIDAK ADA group key — jadi notifikasi dari 2 Space
 *   muncul sebagai kartu TERPISAH berlabel nama Space-nya, tidak menumpuk.
 *   Satu Space selalu menimpa notifikasi lamanya sendiri (satu
 *   notificationId per slot).
 * - Teks notifikasi SELALU generik ("Ada perubahan di ...") — aplikasi
 *   tidak bisa tahu apakah itu balasan baru atau bukan, jadi tidak ada
 *   klaim yang tidak bisa dibuktikan.
 *
 * BATASAN JUJUR (juga ditulis di dialog izin saat pertama dipakai):
 * - Hanya jalan selama proses Space masih hidup di latar belakang.
 *   Kalau Space ditutup (digeser dari Recents) atau dimatikan sistem
 *   karena RAM, TIDAK ADA notifikasi sampai Space dibuka lagi.
 * - Bukan push dari server Muse. Tidak ada polling server, tidak ada
 *   FCM, tidak ada service yang jalan terus di latar belakang.
 *
 * WARNA PROFIL SPACE (tambahan Seed 2026-12-04): tiap notifikasi memakai
 * warna Space itu — warna yang sama dengan yang tampil di dashboard dan
 * di bilah atas Space (misal Space 1 teal, Space 2 violet). Caranya dua:
 * setColor(warna Space) untuk aksen notifikasi, dan ikon besar berupa
 * lingkaran berwarna Space dengan huruf/inisial Space di tengahnya.
 * Jadi kartu notifikasi Space 1 dan Space 2 langsung terlihat beda.
 *
 * File ini TIDAK PERNAH membuat WebView — hanya NotificationManager.
 * Ketuk notifikasi membuka SpaceActivity slot itu (gerbang kunci PIN di
 * SpaceActivity tetap berlaku).
 */
object SpaceNotifier {

    /** Satu channel per slot — nama channel = nama Space (bisa berubah). */
    fun channelId(slot: Int): String = "space_$slot"

    /** Satu ID notifikasi per slot — Space menimpa notifikasinya sendiri. */
    fun notificationId(slot: Int): Int = 1000 + slot

    /** ID notifikasi peringatan dini per slot (terpisah dari perubahan). */
    fun alertNotificationId(slot: Int): Int = 2000 + slot

    /** True kalau aplikasi diizinkan menampilkan notifikasi (Android 13+). */
    fun areNotificationsEnabled(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    /** Buat/perbarui channel slot ini (nama ikut nama Space terbaru). */
    fun ensureChannel(context: Context, space: Space) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            channelId(space.slot),
            space.name,
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Perubahan di ${space.name} saat Space berjalan di latar belakang"
        }
        manager.createNotificationChannel(channel)
    }

    /** Ikon besar: lingkaran warna Space + huruf/inisial Space di tengah. */
    private fun makeLargeIcon(space: Space): Bitmap {
        val size = 192
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val circle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = space.color }
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, circle)
        val letter = space.icon.firstOrNull()?.toString()
            ?: space.name.firstOrNull()?.toString() ?: "M"
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = size * 0.45f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        val y = size / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(letter, size / 2f, y, textPaint)
        return bitmap
    }

    /**
     * Tampilkan notifikasi lokal untuk Space ini. Diam saja kalau izin
     * notifikasi belum diberikan — tidak ada nagging dari sini.
     * Teks sengaja generik: aplikasi hanya tahu halamannya berubah,
     * bukan apa yang berubah.
     */
    fun notifyChange(context: Context, space: Space) {
        if (!areNotificationsEnabled(context)) return
        ensureChannel(context, space)
        val intent = Shortcuts.spaceIntent(context, space).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            context,
            space.slot,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, channelId(space.slot))
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setLargeIcon(makeLargeIcon(space))
            .setColor(space.color)
            .setContentTitle(space.name)
            .setContentText("Ada perubahan di ${space.name} — ketuk untuk membuka.")
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        val manager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(notificationId(space.slot), notification)
    }

    /**
     * Peringatan dini v0.17 (kuota rendah / login kedaluwarsa / tugas
     * menunggu persetujuan). Teks spesifik karena sinyalnya memang
     * terbaca, bukan tebakan. Ketuk = buka slotnya; persetujuan tetap
     * Seed tekan sendiri di dalam slot.
     */
    fun notifyAlert(context: Context, space: Space, title: String, text: String) {
        if (!areNotificationsEnabled(context)) return
        ensureChannel(context, space)
        val intent = Shortcuts.spaceIntent(context, space).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            context,
            5000 + space.slot,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, channelId(space.slot))
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setLargeIcon(makeLargeIcon(space))
            .setColor(space.color)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        val manager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(alertNotificationId(space.slot), notification)
    }
}
