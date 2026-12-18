package com.dorry.multimuse

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Update dalam aplikasi v0.16.
 *
 * Jalur paling sensitif, jadi aturannya ketat:
 * - hanya dari GitHub Releases repo kita sendiri (seed949/muse-multi-hp);
 * - APK unduhan WAJIB sertifikat penandatangannya sama persis dengan
 *   aplikasi yang sedang terpasang, kalau beda ditolak;
 * - Seed yang menekan Pasang di installer sistem — tidak ada pasang
 *   diam-diam, tidak ada update otomatis di latar.
 */
object UpdateManager {
    private const val LATEST_URL =
        "https://api.github.com/repos/seed949/muse-multi-hp/releases/latest"

    fun check(activity: Activity) {
        Toast.makeText(activity, "Mengecek versi baru…", Toast.LENGTH_SHORT).show()
        Thread {
            try {
                val json = httpGet(LATEST_URL)
                val release = UpdateLogic.parseRelease(json)
                    ?: throw Exception("rilis tidak terbaca")
                val current = currentVersion(activity)
                activity.runOnUiThread {
                    if (UpdateLogic.isNewer(release.tag, current)) {
                        offerDownload(activity, release, current)
                    } else {
                        Toast.makeText(
                            activity,
                            "Sudah versi terbaru ($current)",
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    Toast.makeText(
                        activity,
                        "Cek update gagal: ${e.message}",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }.start()
    }

    private fun currentVersion(activity: Activity): String = try {
        activity.packageManager.getPackageInfo(activity.packageName, 0).versionName ?: "0"
    } catch (e: Exception) { "0" }


    /** v0.16.3: dialog update selaras pink metalik panel lain. */
    private fun panelDialog(
        activity: Activity,
        title: String,
        message: String,
        primaryLabel: String,
        onPrimary: () -> Unit,
        quietLabel: String? = null,
    ) {
        val dark = DashboardPrefs.theme(activity) == DashboardTheme.DARK
        val root = PanelUi.container(activity, dark, title)
        root.addView(PanelUi.spacer(activity, 10))
        root.addView(PanelUi.note(activity, dark, message).apply { textSize = 14f })
        root.addView(PanelUi.spacer(activity, 14))
        lateinit var dialog: AlertDialog
        root.addView(PanelUi.primaryButton(activity, primaryLabel) {
            dialog.dismiss(); onPrimary()
        })
        if (quietLabel != null) {
            root.addView(PanelUi.quietButton(activity, dark, quietLabel) { dialog.dismiss() })
        }
        dialog = AlertDialog.Builder(activity).setView(root).create()
        dialog.show()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
    }

    private fun offerDownload(activity: Activity, release: ReleaseInfo, current: String) {
        panelDialog(
            activity, "Versi baru ${release.tag}",
            "Versi terpasang $current. Unduh ${release.apkName} dari " +
                "GitHub repo kita? Tanda tangannya dicek dulu sebelum " +
                "kamu diminta memasang. Login semua slot tetap aman " +
                "(install menimpa, jangan uninstall).",
            "Unduh", { download(activity, release) }, "Nanti saja",
        )
    }

    private fun download(activity: Activity, release: ReleaseInfo) {
        Toast.makeText(activity, "Mengunduh ${release.apkName}…", Toast.LENGTH_LONG).show()
        Thread {
            try {
                val file = File(activity.cacheDir, release.apkName)
                httpDownload(release.apkUrl, file)
                val ok = sameSigner(activity, file)
                activity.runOnUiThread {
                    if (!ok) {
                        file.delete()
                        panelDialog(
                            activity, "Update ditolak",
                            "Tanda tangan APK unduhan BEDA dengan aplikasi " +
                                "ini, jadi tidak dipasang. File dihapus.",
                            "OK", {},
                        )
                    } else {
                        offerInstall(activity, file, release)
                    }
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    Toast.makeText(
                        activity, "Unduh update gagal: ${e.message}",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }.start()
    }

    private fun offerInstall(activity: Activity, file: File, release: ReleaseInfo) {
        panelDialog(
            activity, "Siap dipasang",
            "${release.tag} terunduh dan tanda tangannya sama. " +
                "Tekan Pasang, lalu setujui di installer HP. " +
                "Install menimpa — login slot tetap.",
            "Pasang", { install(activity, file) }, "Nanti saja",
        )
    }

    private fun install(activity: Activity, file: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !activity.packageManager.canRequestPackageInstalls()
        ) {
            Toast.makeText(
                activity,
                "Izinkan dulu \"pasang aplikasi dari sumber ini\", lalu tekan Update lagi",
                Toast.LENGTH_LONG,
            ).show()
            try {
                activity.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${activity.packageName}"),
                    ),
                )
            } catch (e: Exception) { /* pengaturan tidak ada di HP ini */ }
            return
        }
        val uri = FileProvider.getUriForFile(
            activity, "${activity.packageName}.fileprovider", file,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        activity.startActivity(intent)
    }

    /** Sertifikat APK unduhan harus sama persis dengan aplikasi terpasang. */
    private fun sameSigner(activity: Activity, apk: File): Boolean {
        val pm = activity.packageManager
        val mine = signerSha256(
            pm.getPackageInfo(
                activity.packageName,
                PackageManager.GET_SIGNING_CERTIFICATES,
            ).signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray(),
        ) ?: return false
        val theirs = signerSha256(
            pm.getPackageArchiveInfo(
                apk.absolutePath,
                PackageManager.GET_SIGNING_CERTIFICATES,
            )?.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray(),
        ) ?: return false
        return mine == theirs
    }

    private fun signerSha256(cert: ByteArray?): String? {
        if (cert == null) return null
        return MessageDigest.getInstance("SHA-256").digest(cert)
            .joinToString("") { "%02x".format(it) }
    }

    private fun httpGet(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 15_000
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", "MuseMultiHP")
        try {
            if (conn.responseCode !in 200..299) {
                throw Exception("server menjawab ${conn.responseCode}")
            }
            return conn.inputStream.bufferedReader().readText()
        } finally {
            conn.disconnect()
        }
    }

    private fun httpDownload(url: String, dest: File) {
        var current = url
        repeat(5) {
            val conn = URL(current).openConnection() as HttpURLConnection
            conn.connectTimeout = 20_000
            conn.readTimeout = 60_000
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("User-Agent", "MuseMultiHP")
            try {
                when (conn.responseCode) {
                    in 200..299 -> {
                        conn.inputStream.use { input ->
                            dest.outputStream().use { input.copyTo(it) }
                        }
                        return
                    }
                    301, 302, 303, 307, 308 -> {
                        current = conn.getHeaderField("Location")
                            ?: throw Exception("pengalihan tanpa alamat")
                    }
                    else -> throw Exception("server menjawab ${conn.responseCode}")
                }
            } finally {
                conn.disconnect()
            }
        }
        throw Exception("terlalu banyak pengalihan")
    }
}
