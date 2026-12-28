package com.dorry.multimuse

/**
 * v0.18.7: delapan tema aplikasi pilihan pengguna. Murni angka warna
 * (tanpa Android) supaya kontrasnya teruji unit.
 *
 * Hubungan dengan pilihan lama (tidak ada yang dibuang):
 * - Setiap tema punya varian terang DAN gelap.
 * - Mode lama tetap mengatur terang/gelapnya: "Sesuai tema" memakai
 *   rupa asli tema, "Gelap" memaksa varian gelap tema yang sama,
 *   "Terang" memaksa varian terangnya, "Gambar sendiri" memakai
 *   wallpaper pengguna dengan kartu/peredup mengikuti tema.
 * - Memilih tema baru langsung berlaku dengan rupa aslinya.
 * Warna ikon slot pilihan pengguna dan logo tidak diubah.
 */
data class ThemeVariant(
    val dark: Boolean,
    val bgStops: IntArray,
    val cardStops: IntArray,
    val primaryStops: IntArray,
    val text: Int,
    val muted: Int,
    /** Warna teks aksen (mis. judul ringkasan); kontras >= 4,5. */
    val accentText: Int,
    /** Aksen hias (garis, tepi kartu); bukan untuk teks kecil. */
    val accent: Int,
    val deep: Int,
    val chipBg: Int,
) {
    val accentSoft: Int get() = (accent and 0x00FFFFFF) or 0x66000000
    val onPrimary: Int get() = 0xFFFFFFFF.toInt()
    /** Teks peringatan/bahaya yang terbaca di varian ini. */
    val dangerText: Int get() = if (dark) 0xFFFFAB9E.toInt() else 0xFFA31B1B.toInt()
    val warnText: Int get() = if (dark) 0xFFFFC46B.toInt() else 0xFF7A4800.toInt()
    val okText: Int get() = if (dark) 0xFF7BD88F.toInt() else 0xFF1B5E20.toInt()
    /** Peredup wallpaper gambar sendiri: nyaris pekat, ikut tema. */
    fun wallpaperScrim(): Int = (bgStops[0] and 0x00FFFFFF) or 0xE8000000.toInt()
    fun dockStops(): IntArray =
        bgStops.map { (it and 0x00FFFFFF) or 0xF7000000.toInt() }.toIntArray()
}

enum class AppPalette(
    val id: String,
    val label: String,
    val description: String,
    val naturalDark: Boolean,
    private val calmTarget: Int,
    val light: ThemeVariant,
    val darkVariant: ThemeVariant,
) {
    BIRU_METALIK("biru_metalik", "Biru Metalik", "Biru metalik khas Seed, perak platinum dan amber tipis", naturalDark=false, calmTarget=0x5B7FA6,
        light = ThemeVariant(dark=false, bgStops=intArrayOf(0xFFF4F8FC.toInt(), 0xFFE8F0F8.toInt(), 0xFFEEF4FA.toInt(), 0xFFDCE8F4.toInt(), 0xFFEAF1F8.toInt()), cardStops=intArrayOf(0xFFFFFFFF.toInt(), 0xFFF5F9FD.toInt(), 0xFFFFFFFF.toInt(), 0xFFE7EFF7.toInt()), primaryStops=intArrayOf(0xFF1D6FD1.toInt(), 0xFF155AAD.toInt(), 0xFF0E478C.toInt(), 0xFF1D6FD1.toInt()), text=0xFF0B2440.toInt(), muted=0xFF4E6478.toInt(), accentText=0xFF155AAD.toInt(), accent=0xFFD9930D.toInt(), deep=0xFF0A2A52.toInt(), chipBg=0xFFE3EDF7.toInt()),
        darkVariant = ThemeVariant(dark=true, bgStops=intArrayOf(0xFF071426.toInt(), 0xFF0B1F3A.toInt(), 0xFF081A30.toInt(), 0xFF102A4A.toInt(), 0xFF0A2138.toInt()), cardStops=intArrayOf(0xFF102A4A.toInt(), 0xFF17365C.toInt(), 0xFF0D2340.toInt()), primaryStops=intArrayOf(0xFF1D6FD1.toInt(), 0xFF155AAD.toInt(), 0xFF0E478C.toInt(), 0xFF1D6FD1.toInt()), text=0xFFF2F7FC.toInt(), muted=0xFFA9BED2.toInt(), accentText=0xFF8FC1F2.toInt(), accent=0xFFD9930D.toInt(), deep=0xFF0A2A52.toInt(), chipBg=0xFF17365C.toInt())),
    DARK_BLUE_METALIK("dark_blue_metalik", "Dark Blue Metalik", "Biru malam metalik yang dalam dan tenang", naturalDark=true, calmTarget=0x4A6FA5,
        light = ThemeVariant(dark=false, bgStops=intArrayOf(0xFFEEF3FA.toInt(), 0xFFDCE7F5.toInt(), 0xFFE6EEF8.toInt(), 0xFFCFDDF0.toInt()), cardStops=intArrayOf(0xFFFFFFFF.toInt(), 0xFFEFF5FC.toInt(), 0xFFFFFFFF.toInt(), 0xFFE2ECF7.toInt()), primaryStops=intArrayOf(0xFF1B5FA8.toInt(), 0xFF144A8A.toInt(), 0xFF0D3868.toInt(), 0xFF1B5FA8.toInt()), text=0xFF0A1E3C.toInt(), muted=0xFF46586E.toInt(), accentText=0xFF144A8A.toInt(), accent=0xFF7FB2E5.toInt(), deep=0xFF081831.toInt(), chipBg=0xFFDCE7F5.toInt()),
        darkVariant = ThemeVariant(dark=true, bgStops=intArrayOf(0xFF040B1C.toInt(), 0xFF081831.toInt(), 0xFF050F24.toInt(), 0xFF0C2242.toInt(), 0xFF06142A.toInt()), cardStops=intArrayOf(0xFF0C2242.toInt(), 0xFF132F57.toInt(), 0xFF091B36.toInt()), primaryStops=intArrayOf(0xFF1E63B4.toInt(), 0xFF174E8C.toInt(), 0xFF103C6E.toInt(), 0xFF1E63B4.toInt()), text=0xFFEDF4FD.toInt(), muted=0xFF9FB6D4.toInt(), accentText=0xFF93C2F5.toInt(), accent=0xFF7FB2E5.toInt(), deep=0xFF081831.toInt(), chipBg=0xFF132F57.toInt())),
    WHITE_BLUE_OCEAN("white_blue_ocean", "White Blue Ocean", "Putih bersih dengan biru laut segar", naturalDark=false, calmTarget=0x5E97AD,
        light = ThemeVariant(dark=false, bgStops=intArrayOf(0xFFFFFFFF.toInt(), 0xFFEAF6FB.toInt(), 0xFFF4FBFE.toInt(), 0xFFDFF1F8.toInt(), 0xFFEEF8FC.toInt()), cardStops=intArrayOf(0xFFFFFFFF.toInt(), 0xFFF2FAFD.toInt(), 0xFFFFFFFF.toInt(), 0xFFE6F4FA.toInt()), primaryStops=intArrayOf(0xFF06748F.toInt(), 0xFF046A8A.toInt(), 0xFF03546E.toInt(), 0xFF06748F.toInt()), text=0xFF07304A.toInt(), muted=0xFF3D6076.toInt(), accentText=0xFF046A8A.toInt(), accent=0xFF12A5C4.toInt(), deep=0xFF046A8A.toInt(), chipBg=0xFFDFF1F8.toInt()),
        darkVariant = ThemeVariant(dark=true, bgStops=intArrayOf(0xFF04222F.toInt(), 0xFF073244.toInt(), 0xFF052A3A.toInt(), 0xFF0A3D52.toInt(), 0xFF062F40.toInt()), cardStops=intArrayOf(0xFF0A3D52.toInt(), 0xFF0F4C66.toInt(), 0xFF083446.toInt()), primaryStops=intArrayOf(0xFF06748F.toInt(), 0xFF046A8A.toInt(), 0xFF03546E.toInt(), 0xFF06748F.toInt()), text=0xFFEAF7FC.toInt(), muted=0xFFA5CBDC.toInt(), accentText=0xFF7FD4EE.toInt(), accent=0xFF12A5C4.toInt(), deep=0xFF046A8A.toInt(), chipBg=0xFF0F4C66.toInt())),
    ZAMRUD_PASIR("zamrud_pasir", "Zamrud Pasir", "Hijau zamrud hangat di atas pasir lembut", naturalDark=false, calmTarget=0x6E8B74,
        light = ThemeVariant(dark=false, bgStops=intArrayOf(0xFFF7F1E3.toInt(), 0xFFEFE6D2.toInt(), 0xFFF4EDDC.toInt(), 0xFFE7DCC2.toInt(), 0xFFF1EAD8.toInt()), cardStops=intArrayOf(0xFFFFFDF7.toInt(), 0xFFF8F2E4.toInt(), 0xFFFFFDF7.toInt(), 0xFFEFE5CF.toInt()), primaryStops=intArrayOf(0xFF12805C.toInt(), 0xFF0B6B4F.toInt(), 0xFF08523C.toInt(), 0xFF12805C.toInt()), text=0xFF123B2E.toInt(), muted=0xFF4C5F52.toInt(), accentText=0xFF0B6B4F.toInt(), accent=0xFFC9A227.toInt(), deep=0xFF0B4A38.toInt(), chipBg=0xFFE7DCC2.toInt()),
        darkVariant = ThemeVariant(dark=true, bgStops=intArrayOf(0xFF06231B.toInt(), 0xFF0A3327.toInt(), 0xFF072A20.toInt(), 0xFF0E4232.toInt(), 0xFF082E24.toInt()), cardStops=intArrayOf(0xFF0E4232.toInt(), 0xFF14543F.toInt(), 0xFF0B3629.toInt()), primaryStops=intArrayOf(0xFF12805C.toInt(), 0xFF0B6B4F.toInt(), 0xFF08523C.toInt(), 0xFF12805C.toInt()), text=0xFFEFF7EF.toInt(), muted=0xFFAEC9B8.toInt(), accentText=0xFF8FD8B4.toInt(), accent=0xFFC9A227.toInt(), deep=0xFF0B4A38.toInt(), chipBg=0xFF14543F.toInt())),
    UNGU_SENJA("ungu_senja", "Ungu Senja", "Ungu senja dalam dengan sentuhan jingga", naturalDark=true, calmTarget=0x8A6FA8,
        light = ThemeVariant(dark=false, bgStops=intArrayOf(0xFFF6EFF8.toInt(), 0xFFEBDFF2.toInt(), 0xFFF2E9F5.toInt(), 0xFFE2D2EC.toInt()), cardStops=intArrayOf(0xFFFFFBFF.toInt(), 0xFFF6EFF9.toInt(), 0xFFFFFBFF.toInt(), 0xFFEADFF2.toInt()), primaryStops=intArrayOf(0xFF7E35B8.toInt(), 0xFF6D28A8.toInt(), 0xFF551E86.toInt(), 0xFF7E35B8.toInt()), text=0xFF33184A.toInt(), muted=0xFF5D4A6E.toInt(), accentText=0xFF6D28A8.toInt(), accent=0xFFF2A65A.toInt(), deep=0xFF2E1747.toInt(), chipBg=0xFFE2D2EC.toInt()),
        darkVariant = ThemeVariant(dark=true, bgStops=intArrayOf(0xFF170A26.toInt(), 0xFF241038.toInt(), 0xFF1C0D30.toInt(), 0xFF2E1747.toInt(), 0xFF1F1136.toInt()), cardStops=intArrayOf(0xFF2E1747.toInt(), 0xFF3B1F5C.toInt(), 0xFF26133E.toInt()), primaryStops=intArrayOf(0xFF7E35B8.toInt(), 0xFF6D28A8.toInt(), 0xFF551E86.toInt(), 0xFF7E35B8.toInt()), text=0xFFF7EFFC.toInt(), muted=0xFFC4AEDC.toInt(), accentText=0xFFD9A7F2.toInt(), accent=0xFFF2A65A.toInt(), deep=0xFF2E1747.toInt(), chipBg=0xFF3B1F5C.toInt())),
    HITAM_EMAS("hitam_emas", "Hitam Emas", "Hitam pekat dengan aksen emas mewah", naturalDark=true, calmTarget=0x8A7A4A,
        light = ThemeVariant(dark=false, bgStops=intArrayOf(0xFFF7F2E4.toInt(), 0xFFEFE6CF.toInt(), 0xFFF4EDDA.toInt(), 0xFFE8DCBE.toInt()), cardStops=intArrayOf(0xFFFFFDF5.toInt(), 0xFFF8F1DE.toInt(), 0xFFFFFDF5.toInt(), 0xFFEFE3C4.toInt()), primaryStops=intArrayOf(0xFF8A6D1F.toInt(), 0xFF75590F.toInt(), 0xFF5C460A.toInt(), 0xFF8A6D1F.toInt()), text=0xFF241A05.toInt(), muted=0xFF5C4E30.toInt(), accentText=0xFF7A5A00.toInt(), accent=0xFFD4AF37.toInt(), deep=0xFF14110A.toInt(), chipBg=0xFFE8DCBE.toInt()),
        darkVariant = ThemeVariant(dark=true, bgStops=intArrayOf(0xFF0A0906.toInt(), 0xFF14110A.toInt(), 0xFF0E0C08.toInt(), 0xFF1C1810.toInt(), 0xFF100E09.toInt()), cardStops=intArrayOf(0xFF1C1810.toInt(), 0xFF28220F.toInt(), 0xFF15120B.toInt()), primaryStops=intArrayOf(0xFF8A6D1F.toInt(), 0xFF75590F.toInt(), 0xFF5C460A.toInt(), 0xFF8A6D1F.toInt()), text=0xFFFAF3DF.toInt(), muted=0xFFD8C69A.toInt(), accentText=0xFFF0C75E.toInt(), accent=0xFFD4AF37.toInt(), deep=0xFF14110A.toInt(), chipBg=0xFF28220F.toInt())),
    MERAH_RUBI("merah_rubi", "Merah Rubi", "Merah rubi dalam yang berani", naturalDark=true, calmTarget=0xA85E72,
        light = ThemeVariant(dark=false, bgStops=intArrayOf(0xFFFBF0F2.toInt(), 0xFFF6DEE3.toInt(), 0xFFF9E9EC.toInt(), 0xFFF0D2D9.toInt()), cardStops=intArrayOf(0xFFFFFBFC.toInt(), 0xFFFBEEF1.toInt(), 0xFFFFFBFC.toInt(), 0xFFF6DFE5.toInt()), primaryStops=intArrayOf(0xFFB3123F.toInt(), 0xFF9E1239.toInt(), 0xFF7C0E2E.toInt(), 0xFFB3123F.toInt()), text=0xFF420C1C.toInt(), muted=0xFF6E4450.toInt(), accentText=0xFF9E1239.toInt(), accent=0xFFE75480.toInt(), deep=0xFF4D1026.toInt(), chipBg=0xFFF0D2D9.toInt()),
        darkVariant = ThemeVariant(dark=true, bgStops=intArrayOf(0xFF1E050D.toInt(), 0xFF2E0815.toInt(), 0xFF260610.toInt(), 0xFF3D0B1D.toInt(), 0xFF2A0712.toInt()), cardStops=intArrayOf(0xFF3D0B1D.toInt(), 0xFF4D1026.toInt(), 0xFF330A19.toInt()), primaryStops=intArrayOf(0xFFB3123F.toInt(), 0xFF9E1239.toInt(), 0xFF7C0E2E.toInt(), 0xFFB3123F.toInt()), text=0xFFFCEEF2.toInt(), muted=0xFFE0ACBC.toInt(), accentText=0xFFF49BBB.toInt(), accent=0xFFE75480.toInt(), deep=0xFF4D1026.toInt(), chipBg=0xFF4D1026.toInt())),
    MINT_SEGAR("mint_segar", "Mint Segar", "Hijau mint terang dan segar", naturalDark=false, calmTarget=0x5FA88C,
        light = ThemeVariant(dark=false, bgStops=intArrayOf(0xFFEFFBF4.toInt(), 0xFFDFF6E9.toInt(), 0xFFEAF9F0.toInt(), 0xFFD2F0DF.toInt(), 0xFFE6F8EE.toInt()), cardStops=intArrayOf(0xFFFFFFFF.toInt(), 0xFFF2FCF6.toInt(), 0xFFFFFFFF.toInt(), 0xFFE2F6EA.toInt()), primaryStops=intArrayOf(0xFF07875F.toInt(), 0xFF067A55.toInt(), 0xFF045C40.toInt(), 0xFF07875F.toInt()), text=0xFF0A3527.toInt(), muted=0xFF3E6052.toInt(), accentText=0xFF056B4A.toInt(), accent=0xFF2FBF8F.toInt(), deep=0xFF067A55.toInt(), chipBg=0xFFD2F0DF.toInt()),
        darkVariant = ThemeVariant(dark=true, bgStops=intArrayOf(0xFF04231A.toInt(), 0xFF073327.toInt(), 0xFF052A20.toInt(), 0xFF0A4030.toInt(), 0xFF062E23.toInt()), cardStops=intArrayOf(0xFF0A4030.toInt(), 0xFF0F5240.toInt(), 0xFF08362A.toInt()), primaryStops=intArrayOf(0xFF07875F.toInt(), 0xFF067A55.toInt(), 0xFF045C40.toInt(), 0xFF07875F.toInt()), text=0xFFEAFBF2.toInt(), muted=0xFFA3D8C2.toInt(), accentText=0xFF6FE3B4.toInt(), accent=0xFF2FBF8F.toInt(), deep=0xFF067A55.toInt(), chipBg=0xFF0F5240.toInt())),
    ;

    fun variant(dark: Boolean): ThemeVariant = if (dark) darkVariant else light
    fun natural(): ThemeVariant = variant(naturalDark)

    /** Tenangkan warna ikon slot untuk bilah bawah ke arah tema ini;
     *  identitas warna slot tetap kelihatan (seperti v0.18.6). */
    fun calm(color: Int): Int {
        fun mix(shift: Int): Int {
            val v = (color shr shift) and 0xFF
            val target = (calmTarget shr shift) and 0xFF
            return (v * 0.55f + target * 0.45f).toInt().coerceIn(0, 255)
        }
        return (0xFF shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
    }

    companion object {
        val DEFAULT: AppPalette = BIRU_METALIK
        fun parse(raw: String?): AppPalette =
            entries.firstOrNull { it.id == raw?.lowercase() } ?: DEFAULT
    }
}

/**
 * Ukuran huruf chat (v0.19.1, keluhan Zeed huruf chat kecil-kecil).
 * Diterapkan sebagai textZoom WebView slot/diskusi: teks membesar
 * relatif tanpa mengubah tata letak halaman. Bawaan Besar.
 */
enum class ChatFontSize(
    val id: String,
    val label: String,
    /** textZoom WebView: huruf ikut terbaca, bukan dibesarkan membabi buta. */
    val textZoom: Int,
    /** Skala tampilan halaman chat (initialScale relatif, persen). */
    val viewScale: Int,
    /** Lebar maksimum gelembung pesan, persen lebar layar. */
    val bubbleWidthPct: Int,
    /** Jarak lega antar pesan, px CSS. */
    val gapPx: Int,
) {
    KECIL("font90", "Kecil", 92, 96, 88, 8),
    NORMAL("font100", "Normal", 100, 100, 92, 10),
    BESAR("font115", "Besar", 110, 108, 96, 14),
    SANGAT_BESAR("font130", "Sangat besar", 120, 116, 98, 18),
    ;

    companion object {
        val DEFAULT: ChatFontSize = BESAR
        fun parse(raw: String?): ChatFontSize =
            entries.firstOrNull { it.id == raw?.lowercase() } ?: DEFAULT
    }
}

/** Logika gabungan tema aplikasi + mode terang/gelap lama. Murni. */
object AppThemeLogic {
    /**
     * Gelap atau terang yang benar-benar tampil. Mode lama dihormati:
     * DARK selalu gelap, LIGHT selalu terang, PINK ("Sesuai tema") dan
     * CUSTOM (gambar sendiri) mengikuti rupa asli tema terpilih.
     */
    fun effectiveDark(mode: DashboardTheme, palette: AppPalette): Boolean =
        when (mode) {
            DashboardTheme.DARK -> true
            DashboardTheme.LIGHT -> false
            DashboardTheme.PINK, DashboardTheme.CUSTOM -> palette.naturalDark
        }

    fun variant(mode: DashboardTheme, palette: AppPalette): ThemeVariant =
        palette.variant(effectiveDark(mode, palette))

    /** Isi file tema bersama untuk proses slot:
     *  "gelap/terang|id_tema|chat1/chat0" (v0.18.8: warnai chat).
     *  Format lama ("dark"/"pink"/"dark|id_tema") tetap terbaca,
     *  warnai chat dianggap mati. */
    fun fileContent(
        mode: DashboardTheme,
        palette: AppPalette,
        chatTint: Boolean = false,
        chatFont: ChatFontSize = ChatFontSize.DEFAULT,
    ): String =
        (if (effectiveDark(mode, palette)) "dark" else "light") + "|" +
            palette.id + "|" + (if (chatTint) "chat1" else "chat0") +
            "|" + chatFont.id

    data class FileState(
        val dark: Boolean,
        val palette: AppPalette,
        val chatTint: Boolean,
        val chatFont: ChatFontSize = ChatFontSize.DEFAULT,
    )

    fun parseFileFull(raw: String?): FileState {
        val parts = raw?.trim()?.lowercase()?.split("|")
            ?: return FileState(false, AppPalette.DEFAULT, false)
        return FileState(
            dark = parts.firstOrNull() == "dark",
            palette = AppPalette.parse(parts.getOrNull(1)),
            chatTint = parts.getOrNull(2) == "chat1",
            chatFont = ChatFontSize.parse(parts.getOrNull(3)),
        )
    }

    fun parseFile(raw: String?): Pair<Boolean, AppPalette> {
        val s = parseFileFull(raw)
        return s.dark to s.palette
    }
}
