# Aturan keep R8 Multy Seed (v0.18.5, minify release pertama kali).
# Hanya yang terbukti perlu dari kode; kelas yang disebut manifest/
# layout sudah dijaga otomatis oleh AAPT/R8, tidak diulang di sini
# kecuali SparklineView di bawah sebagai pengaman eksplisit.

# Jembatan JavaScript WebView: halaman memanggil metode
# @JavascriptInterface DownloadBridge (saveBase64, beginBlob,
# blobChunk, endBlob, failed) lewat nama aslinya dari JS
# (window.SeedDownload.*). Kalau nama metode diacak R8, unduhan
# blob putus diam-diam.
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Library WireGuard (VPN di dalam aplikasi): backend Go/JNI-nya
# memanggil balik kelas Java lewat nama, dan VpnService-nya disebut
# di manifest. Dijaga utuh supaya tunnel tidak rusak oleh pengacakan.
-keep class com.wireguard.** { *; }

# Enum yang namanya disimpan sebagai string di file/prefs, jadi nama
# konstanta tidak boleh diacak — kalau berubah, data lama tidak
# terbaca lagi setelah update:
# - DashboardTheme: disimpan theme.name (DashboardPrefs + ThemeFile).
# - SortMode: disimpan sortMode.name di prefs "sort_mode".
# - AutoCardKind: disimpan kind.name di file aturan auto-approve,
#   dibaca balik dengan mencocokkan nama konstanta.
-keepclassmembers enum com.dorry.multimuse.DashboardTheme {
    <fields>;
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keepclassmembers enum com.dorry.multimuse.SortMode {
    <fields>;
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keepclassmembers enum com.dorry.multimuse.AutoCardKind {
    <fields>;
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# SparklineView disebut sebagai custom view di layout item_space.xml
# dan dibuat lewat refleksi inflater dengan konstruktor
# (Context, AttributeSet). AAPT sebenarnya sudah menjaga ini,
# ditulis eksplisit supaya tidak bergantung pada aturan turunan.
-keep class com.dorry.multimuse.SparklineView {
    public <init>(android.content.Context, android.util.AttributeSet);
}

# Anotasi compile-time WireGuard (NonNullForAll) tidak ada di runtime
# Android dan tidak dibutuhkan saat jalan — R8 cukup diperingatkan diam.
-dontwarn javax.annotation.**
