package com.dorry.multimuse

import android.content.Context
import android.net.Uri

/** Tema dashboard v0.14. CUSTOM = gambar pilihan Seed sendiri. */
enum class DashboardTheme { PINK, DARK, LIGHT, CUSTOM }

/**
 * Logika murni dashboard (ringkasan sesi, label waktu, tema) — dipisah
 * dari Activity supaya bisa diuji unit tanpa Android UI.
 * Status login TIDAK pernah ditebak dari sini: yang diketahui aplikasi
 * hanya "pernah dibuka / belum", bukan "sudah login".
 */
object DashboardLogic {
    fun parseTheme(raw: String?): DashboardTheme = when (raw?.lowercase()) {
        "dark" -> DashboardTheme.DARK
        "light" -> DashboardTheme.LIGHT
        "custom" -> DashboardTheme.CUSTOM
        else -> DashboardTheme.PINK
    }

    fun relativeLabel(openedMs: Long, nowMs: Long): String {
        if (openedMs <= 0L) return "belum pernah dibuka"
        val diff = (nowMs - openedMs).coerceAtLeast(0L)
        val minutes = diff / 60_000L
        val hours = diff / 3_600_000L
        val days = diff / 86_400_000L
        return when {
            minutes < 1 -> "baru saja"
            minutes < 60 -> "$minutes menit lalu"
            hours < 24 -> "$hours jam lalu"
            else -> "$days hari lalu"
        }
    }

    fun summary(
        totalSlots: Int,
        filled: Int,
        lastName: String?,
        lastOpenedMs: Long,
        nowMs: Long,
    ): String {
        val head = "$filled dari $totalSlots slot terisi"
        return if (lastName.isNullOrBlank() || lastOpenedMs <= 0L) {
            "$head • Belum ada Space dibuka"
        } else {
            "$head • Terakhir: $lastName (${relativeLabel(lastOpenedMs, nowMs)})"
        }
    }
}

/** Pilihan tema + wallpaper dashboard, tersimpan di SharedPreferences.
 *  Gambar sendiri disimpan sebagai URI dokumen dengan izin baca persisten
 *  (ACTION_OPEN_DOCUMENT) — file aslinya tetap milik Seed, tidak disalin,
 *  tidak diunggah ke mana pun. */
object DashboardPrefs {
    private const val PREFS = "muse_multi_dashboard"
    private const val KEY_THEME = "theme"
    private const val KEY_WALLPAPER = "wallpaper_uri"
    private const val KEY_PALETTE = "app_palette"
    private const val KEY_CHAT_TINT = "chat_tint"
    private const val KEY_CHAT_FONT = "chat_font"

    fun theme(context: Context): DashboardTheme =
        DashboardLogic.parseTheme(
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_THEME, null),
        )

    fun setTheme(context: Context, theme: DashboardTheme) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_THEME, theme.name.lowercase()).apply()
    }

    /** v0.18.7: tema aplikasi terpilih (8 pilihan), menetap. */
    fun palette(context: Context): AppPalette =
        AppPalette.parse(
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_PALETTE, null),
        )

    /** Pilih tema: langsung berlaku dengan rupa aslinya (mode
     *  "Sesuai tema"); Gelap/Terang/Gambar sendiri tetap bisa dipilih
     *  sesudahnya dan memakai tema yang sama. */
    fun setPalette(context: Context, palette: AppPalette) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PALETTE, palette.id)
            .putString(KEY_THEME, DashboardTheme.PINK.name.lowercase())
            .apply()
    }

    /** Gelap/terang yang benar-benar tampil (mode lama + tema). */
    fun effectiveDark(context: Context): Boolean =
        AppThemeLogic.effectiveDark(theme(context), palette(context))

    /** Varian warna yang sedang tampil. */
    fun variant(context: Context): ThemeVariant =
        AppThemeLogic.variant(theme(context), palette(context))

    /** v0.18.8: warnai chat mengikuti tema. Bawaan MATI. */
    fun chatTint(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_CHAT_TINT, false)

    fun setChatTint(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_CHAT_TINT, on).apply()
    }

    /** v0.19.1: ukuran huruf chat. Bawaan Besar. */
    fun chatFont(context: Context): ChatFontSize =
        ChatFontSize.parse(
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_CHAT_FONT, null),
        )

    fun setChatFont(context: Context, size: ChatFontSize) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_CHAT_FONT, size.id).apply()
    }

    fun wallpaperUri(context: Context): Uri? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_WALLPAPER, null)?.let { Uri.parse(it) }

    fun setWallpaper(context: Context, uri: Uri) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_WALLPAPER, uri.toString())
            .putString(KEY_THEME, DashboardTheme.CUSTOM.name.lowercase())
            .apply()
    }
}

/** Ukuran ikon dock bawah (v0.15.1): semua ikon harus muat selebar layar,
 *  tidak meluber kepotong tepi seperti laporan Seed 18 Des 2026. */
object DockLogic {
    const val GAP_DP = 6
    private const val MAX_ICON_DP = 52
    private const val MIN_ICON_DP = 32
    // Margin dock 8dp kiri+kanan, padding dock 8dp kiri+kanan.
    private const val CHROME_DP = 16 + 16

    fun iconSizeDp(screenWidthDp: Int, iconCount: Int): Int {
        if (iconCount <= 0) return MAX_ICON_DP
        val available = screenWidthDp - CHROME_DP - GAP_DP * (iconCount - 1)
        return (available / iconCount).coerceIn(MIN_ICON_DP, MAX_ICON_DP)
    }
}
