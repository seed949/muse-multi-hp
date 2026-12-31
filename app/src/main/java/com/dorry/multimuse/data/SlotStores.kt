package com.dorry.multimuse.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.dorry.multimuse.LoginState
import com.dorry.multimuse.LoginStatus
import com.dorry.multimuse.ProxyConf
import com.dorry.multimuse.ProxyLogic
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Penyimpanan antar-proses v0.15.
 *
 * Tiap slot jalan di proses sendiri, jadi SharedPreferences tidak bisa
 * dipercaya untuk data yang ditulis dashboard lalu dibaca proses slot
 * (cache per proses). Semua tanda kecil antar-proses lewat file di
 * filesDir/shared, ditulis atomik (file sementara + rename).
 */
object SharedFiles {
    private fun dir(context: Context): File =
        File(context.filesDir, "shared").apply { mkdirs() }

    fun write(context: Context, name: String, text: String) {
        try {
            val tmp = File(dir(context), "$name.tmp")
            tmp.writeText(text)
            tmp.renameTo(File(dir(context), name))
        } catch (e: Exception) {
            // Gagal tulis tanda kecil tidak boleh menjatuhkan aplikasi.
        }
    }

    fun read(context: Context, name: String): String? = try {
        val f = File(dir(context), name)
        if (f.exists()) f.readText() else null
    } catch (e: Exception) {
        null
    }

    fun delete(context: Context, name: String) {
        try { File(dir(context), name).delete() } catch (e: Exception) { }
    }
}

/** Tema dashboard dibaca proses slot dari file bersama (fitur 7). */
object ThemeFile {
    private const val NAME = "theme.txt"
    fun write(context: Context, themeName: String) =
        SharedFiles.write(context, NAME, themeName.lowercase())

    fun read(context: Context): String? = SharedFiles.read(context, NAME)?.trim()
}

/** Folder unduhan pilihan Seed (URI pohon SAF), dibaca proses slot. */
object DownloadDirFile {
    private const val NAME = "download_dir.txt"
    fun write(context: Context, uri: Uri?) {
        if (uri == null) SharedFiles.delete(context, NAME)
        else SharedFiles.write(context, NAME, uri.toString())
    }

    fun read(context: Context): Uri? =
        SharedFiles.read(context, NAME)?.trim()?.takeIf { it.isNotEmpty() }?.let { Uri.parse(it) }
}

/**
 * Status login per slot (fitur 2). Proses slot menulis "in"/"out" +
 * waktu; dashboard hanya membaca tanda itu. Nilai cookie tidak pernah
 * disimpan atau dikirim ke mana pun.
 */
object LoginStatusStore {
    private fun name(slot: Int) = "login_status_$slot.txt"

    fun write(context: Context, slot: Int, state: LoginState) {
        if (state == LoginState.UNKNOWN) return
        SharedFiles.write(
            context, name(slot),
            "${LoginStatus.storedValue(state)} ${System.currentTimeMillis()}",
        )
    }

    fun read(context: Context, slot: Int): LoginState {
        val raw = SharedFiles.read(context, name(slot)) ?: return LoginState.UNKNOWN
        return LoginStatus.parseStored(raw.substringBefore(' '))
    }

    /** v0.18.5: keadaan + kapan terakhir dicek proses slot (0 = belum pernah). */
    fun readWithTime(context: Context, slot: Int): Pair<LoginState, Long> {
        val raw = SharedFiles.read(context, name(slot))?.trim()
            ?: return LoginState.UNKNOWN to 0L
        val parts = raw.split(' ')
        return LoginStatus.parseStored(parts[0]) to
            (parts.getOrNull(1)?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L)
    }

    fun clear(context: Context, slot: Int) = SharedFiles.delete(context, name(slot))
}

/**
 * Proxy per slot (fitur 1). v0.19.8 perintah Zeed: password proxy
 * tidak usah dienkripsi — disimpan sederhana apa adanya di file
 * privat aplikasi supaya terlihat tersimpan dan bisa dicek di
 * dialog (titik-titik + tombol Lihat). Tetap tidak pernah di-log
 * dan hanya dikirim ke proxy slot itu sendiri.
 *
 * Migrasi: file lama terenkripsi AES/GCM (proxy_<slot>.enc) tetap
 * dibaca sekali lalu ditulis ulang sederhana; file barunya
 * proxy_<slot>.txt. Dekripsi lama hanya untuk migrasi ini.
 */
object ProxyStore {
    private const val KEY_ALIAS = "muse_multi_proxy_key"
    private fun name(slot: Int) = "proxy_$slot.txt"
    private fun legacyName(slot: Int) = "proxy_$slot.enc"

    fun save(context: Context, slot: Int, proxy: ProxyConf?) {
        SharedFiles.delete(context, legacyName(slot))
        if (proxy == null) {
            SharedFiles.delete(context, name(slot))
            return
        }
        SharedFiles.write(context, name(slot), ProxyLogic.serialize(proxy))
    }

    fun load(context: Context, slot: Int): ProxyConf? {
        SharedFiles.read(context, name(slot))?.trim()
            ?.let { ProxyLogic.parse(it) }
            ?.let { return it }
        // Migrasi file terenkripsi versi lama, sekali saja.
        val raw = SharedFiles.read(context, legacyName(slot))?.trim()
            ?: return null
        val migrated = try {
            val parts = raw.split(":", limit = 2)
            if (parts.size != 2) return null
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val body = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
            ProxyLogic.parse(String(cipher.doFinal(body), Charsets.UTF_8))
        } catch (e: Exception) {
            null
        }
        if (migrated != null) save(context, slot, migrated)
        return migrated
    }

    fun clear(context: Context, slot: Int) {
        SharedFiles.delete(context, name(slot))
        SharedFiles.delete(context, legacyName(slot))
    }

    /** Kunci lama, hanya untuk membaca file terenkripsi migrasi. */
    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return gen.generateKey()
    }
}

/**
 * v0.19.10: diagnosis proxy terakhir per slot, ditulis proses
 * slot saat layar error terdeteksi (sudah termasuk hasil tes
 * rantai), dibaca dashboard supaya Zeed bisa menyalinnya satu
 * ketuk dari dialog proxy walau slotnya sudah tertutup.
 * Isinya tanpa password dan tanpa username proxy.
 */
object ProxyDiagStore {
    private fun name(slot: Int) = "proxy_diag_$slot.txt"

    fun write(context: Context, slot: Int, text: String) =
        SharedFiles.write(context, name(slot), text)

    fun read(context: Context, slot: Int): String? =
        SharedFiles.read(context, name(slot))?.trim()?.ifEmpty { null }
}

/** Avatar gambar per Space (fitur 4): salinan kecil 256px di filesDir/avatars. */
object AvatarStore {
    private fun dir(context: Context): File =
        File(context.filesDir, "avatars").apply { mkdirs() }

    fun file(context: Context, fileName: String): File = File(dir(context), fileName)

    /** Salin gambar pilihan Seed jadi PNG 256x256 (potong tengah). Null kalau gagal. */
    fun saveFromUri(context: Context, spaceId: String, uri: Uri): String? {
        return try {
            val input = context.contentResolver.openInputStream(uri) ?: return null
            val src = input.use { BitmapFactory.decodeStream(it) } ?: return null
            val side = minOf(src.width, src.height)
            val x = (src.width - side) / 2
            val y = (src.height - side) / 2
            val cropped = Bitmap.createBitmap(src, x, y, side, side)
            val scaled = Bitmap.createScaledBitmap(cropped, 256, 256, true)
            val name = "avatar_$spaceId.png"
            file(context, name).outputStream().use { out ->
                scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            name
        } catch (e: Exception) {
            null
        }
    }

    fun load(context: Context, fileName: String?): Bitmap? {
        if (fileName.isNullOrEmpty()) return null
        return try {
            val f = file(context, fileName)
            if (f.exists()) BitmapFactory.decodeFile(f.absolutePath) else null
        } catch (e: Exception) {
            null
        }
    }

    fun delete(context: Context, fileName: String?) {
        if (fileName.isNullOrEmpty()) return
        try { file(context, fileName).delete() } catch (e: Exception) { }
    }
}

/**
 * Keadaan slot v0.16 (kuota, tugas, badge): proses slot menulis hasil
 * probe baca-saja, dashboard membaca. Isinya hanya angka ringkas +
 * waktu baca — tidak ada cookie, token, atau isi percakapan.
 */
object SlotStateStore {
    fun writeQuota(context: Context, slot: Int, q: com.dorry.multimuse.QuotaInfo) {
        SharedFiles.write(context, "quota_$slot.txt", com.dorry.multimuse.QuotaLogic.serialize(q))
        // v0.17: riwayat kuota ikut dicatat di titik yang sama.
        QuotaHistoryStore.append(context, slot, q)
    }

    fun readQuota(context: Context, slot: Int): com.dorry.multimuse.QuotaInfo? =
        com.dorry.multimuse.QuotaLogic.deserialize(SharedFiles.read(context, "quota_$slot.txt"))

    /** v0.18.6: alasan bacaan kuota terakhir gagal (waktu|alasan). */
    fun writeQuotaFailure(context: Context, slot: Int, reason: String) {
        SharedFiles.write(
            context, "quota_fail_$slot.txt",
            "${System.currentTimeMillis()}|${reason.replace("|", " ")}",
        )
    }

    fun readQuotaFailure(context: Context, slot: Int): Pair<Long, String>? {
        val raw = SharedFiles.read(context, "quota_fail_$slot.txt")?.trim()
            ?: return null
        val at = raw.substringBefore('|').toLongOrNull() ?: return null
        val reason = raw.substringAfter('|', "").trim()
        return if (reason.isEmpty()) null else at to reason
    }

    fun clearQuotaFailure(context: Context, slot: Int) =
        SharedFiles.delete(context, "quota_fail_$slot.txt")

    /** v0.18.5: hapus kuota berjalan saja (riwayat dipertahankan) —
     *  dipakai saat sesi keluar/reset supaya % akun lama tidak tampil. */
    fun clearQuotaCurrent(context: Context, slot: Int) =
        SharedFiles.delete(context, "quota_$slot.txt")

    fun writeTasks(context: Context, slot: Int, t: com.dorry.multimuse.TaskCounts) =
        SharedFiles.write(
            context, "tasks_$slot.txt",
            com.dorry.multimuse.TaskLogic.serialize(t, System.currentTimeMillis()),
        )

    fun readTasks(context: Context, slot: Int): com.dorry.multimuse.TaskCounts? =
        com.dorry.multimuse.TaskLogic.deserialize(SharedFiles.read(context, "tasks_$slot.txt"))

    fun writeUnread(context: Context, slot: Int, unread: Int) =
        SharedFiles.write(context, "unread_$slot.txt", "$unread ${System.currentTimeMillis()}")

    fun readUnread(context: Context, slot: Int): Int =
        SharedFiles.read(context, "unread_$slot.txt")
            ?.substringBefore(' ')?.trim()?.toIntOrNull() ?: 0

    fun clear(context: Context, slot: Int) {
        SharedFiles.delete(context, "quota_$slot.txt")
        SharedFiles.delete(context, "quota_fail_$slot.txt")
        SharedFiles.delete(context, "tasks_$slot.txt")
        SharedFiles.delete(context, "unread_$slot.txt")
        QuotaHistoryStore.clear(context, slot)
        AlertStateStore.clear(context, slot)
        ApprovalStore.clear(context, slot)
        AutoApproveStore.clearSlot(context, slot)
    }
}

/** Zoom halaman per slot (v0.16.4), persen langkah ZoomLogic. */
object ZoomStore {
    private fun name(slot: Int) = "zoom_$slot.txt"
    fun save(context: Context, slot: Int, percent: Int) =
        SharedFiles.write(context, name(slot), percent.toString())
    fun load(context: Context, slot: Int): Int =
        com.dorry.multimuse.ZoomLogic.parseStored(SharedFiles.read(context, name(slot)))
}


/** Riwayat kuota per slot v0.17 (waktu + persen sisa, maks 200 titik). */
object QuotaHistoryStore {
    private fun name(slot: Int) = "quota_history_$slot.txt"

    fun read(context: Context, slot: Int): List<com.dorry.multimuse.QuotaPoint> =
        com.dorry.multimuse.QuotaHistoryLogic.deserialize(SharedFiles.read(context, name(slot)))

    fun append(context: Context, slot: Int, q: com.dorry.multimuse.QuotaInfo) {
        val before = read(context, slot)
        val after = com.dorry.multimuse.QuotaHistoryLogic.append(
            before, q.readAtMs, q.percentLeft,
        )
        if (after !== before) {
            SharedFiles.write(
                context, name(slot),
                com.dorry.multimuse.QuotaHistoryLogic.serialize(after),
            )
        }
    }

    fun clear(context: Context, slot: Int) = SharedFiles.delete(context, name(slot))
}

/** Keadaan peringatan dini per slot v0.17 (anti-spam). */
object AlertStateStore {
    private fun name(slot: Int) = "alert_state_$slot.txt"

    fun read(context: Context, slot: Int): com.dorry.multimuse.AlertState =
        com.dorry.multimuse.AlertLogic.deserialize(SharedFiles.read(context, name(slot)))

    fun write(context: Context, slot: Int, state: com.dorry.multimuse.AlertState) =
        SharedFiles.write(context, name(slot), com.dorry.multimuse.AlertLogic.serialize(state))

    fun clear(context: Context, slot: Int) = SharedFiles.delete(context, name(slot))
}

/**
 * Saklar peringatan dini v0.17, dibaca semua proses slot dari file
 * bersama. Bawaan AKTIF; Seed bisa mematikan dari dashboard.
 */
object AlertPrefs {
    private const val NAME = "alerts_enabled.txt"
    fun enabled(context: Context): Boolean =
        SharedFiles.read(context, NAME)?.trim() != "0"

    fun setEnabled(context: Context, on: Boolean) =
        SharedFiles.write(context, NAME, if (on) "1" else "0")
}

/**
 * Permintaan segarkan kuota v0.17: dashboard menulis waktu permintaan,
 * proses slot yang masih hidup melihatnya pada cek berkala berikutnya
 * lalu menjalankan probe baca-saja. Slot yang tidur tidak dibangunkan.
 */
object QuotaRefreshStore {
    private const val NAME = "quota_refresh.txt"
    fun request(context: Context) =
        SharedFiles.write(context, NAME, System.currentTimeMillis().toString())

    fun requestedAt(context: Context): Long =
        SharedFiles.read(context, NAME)?.trim()?.toLongOrNull() ?: 0L
}

/**
 * Pengaturan backup otomatis v0.17: folder SAF pilihan Seed (izin
 * persisten), aktif/tidak, sertakan proxy (hanya bila Seed mencentang
 * sendiri), dan waktu jalan terakhir.
 */
object AutoBackupStore {
    private const val PREFS = "muse_multi_auto_backup"

    fun folderUri(context: Context): Uri? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("folder_uri", null)?.let { Uri.parse(it) }

    fun setFolderUri(context: Context, uri: Uri?) {
        val e = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        if (uri == null) e.remove("folder_uri") else e.putString("folder_uri", uri.toString())
        e.apply()
    }

    fun enabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean("enabled", false)

    fun setEnabled(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean("enabled", on).apply()
    }

    fun includeProxy(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean("include_proxy", false)

    fun setIncludeProxy(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean("include_proxy", on).apply()
    }

    fun lastRunMs(context: Context): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong("last_run_ms", 0L)

    fun setLastRunMs(context: Context, ms: Long) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putLong("last_run_ms", ms).apply()
    }

    // v0.18.5: sinyal pengingat cadangan. last_backup_ms = sukses manual
    // MAUPUN otomatis (terpisah dari last_run_ms agar jadwal otomatis
    // tidak bergeser); first_seen_ms = pertama kali dashboard dibuka
    // versi ini; snooze = "Nanti" pengingat; last_error = kegagalan
    // otomatis terakhir supaya terlihat, tidak diam saja.
    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun lastBackupMs(context: Context): Long = prefs(context).getLong("last_backup_ms", 0L)

    fun setLastBackupMs(context: Context, ms: Long) {
        prefs(context).edit().putLong("last_backup_ms", ms).apply()
    }

    fun firstSeenMs(context: Context): Long {
        val existing = prefs(context).getLong("first_seen_ms", 0L)
        if (existing > 0L) return existing
        val now = System.currentTimeMillis()
        prefs(context).edit().putLong("first_seen_ms", now).apply()
        return now
    }

    fun reminderSnoozeUntilMs(context: Context): Long =
        prefs(context).getLong("reminder_snooze_until_ms", 0L)

    fun setReminderSnoozeUntilMs(context: Context, ms: Long) {
        prefs(context).edit().putLong("reminder_snooze_until_ms", ms).apply()
    }

    fun lastError(context: Context): String? =
        prefs(context).getString("last_error", null)?.takeIf { it.isNotBlank() }

    fun setLastError(context: Context, error: String?) {
        val e = prefs(context).edit()
        if (error.isNullOrBlank()) e.remove("last_error")
        else e.putString("last_error", error)
        e.apply()
    }
}


/**
 * Kartu persetujuan terbaca per slot v0.17: proses slot menulis daftar
 * kartu (id + ringkasan), dashboard menampilkannya di panel Tugas.
 * Permintaan Setujui/Tolak dari dashboard ditulis sebagai file aksi;
 * proses slot yang masih hidup menjalankannya dengan mencocokkan
 * kartu yang sama, lalu menulis hasil. Slot tidur tidak dibangunkan.
 */
object ApprovalStore {
    private fun cardsName(slot: Int) = "approvals_$slot.txt"
    private fun actionName(slot: Int) = "approval_action_$slot.txt"
    private fun resultName(slot: Int) = "approval_result_$slot.txt"

    fun writeCards(
        context: Context, slot: Int,
        cards: List<com.dorry.multimuse.ApprovalCard>,
    ) = SharedFiles.write(
        context, cardsName(slot),
        com.dorry.multimuse.ApprovalLogic.serialize(cards),
    )

    fun readCards(context: Context, slot: Int): List<com.dorry.multimuse.ApprovalCard> =
        com.dorry.multimuse.ApprovalLogic.deserialize(
            slot, SharedFiles.read(context, cardsName(slot)),
        )

    /** Minta proses slot menekan Setujui/Tolak pada kartu [card]. */
    fun requestAction(
        context: Context, card: com.dorry.multimuse.ApprovalCard, approve: Boolean,
    ) {
        val summary64 = android.util.Base64.encodeToString(
            card.summary.toByteArray(Charsets.UTF_8),
            android.util.Base64.NO_WRAP,
        )
        SharedFiles.write(
            context, actionName(card.slot),
            "${if (approve) "approve" else "reject"}|${card.id}|$summary64|" +
                System.currentTimeMillis(),
        )
        SharedFiles.delete(context, resultName(card.slot))
    }

    data class ActionRequest(
        val approve: Boolean, val cardId: String, val summary: String, val atMs: Long,
    )

    fun readAction(context: Context, slot: Int): ActionRequest? {
        val raw = SharedFiles.read(context, actionName(slot))?.trim() ?: return null
        val parts = raw.split("|")
        if (parts.size != 4) return null
        val summary = try {
            String(
                android.util.Base64.decode(parts[2], android.util.Base64.NO_WRAP),
                Charsets.UTF_8,
            )
        } catch (e: Exception) { return null }
        return ActionRequest(
            approve = parts[0] == "approve",
            cardId = parts[1],
            summary = summary,
            atMs = parts[3].toLongOrNull() ?: 0L,
        )
    }

    fun clearAction(context: Context, slot: Int) =
        SharedFiles.delete(context, actionName(slot))

    /** Hasil aksi: "ok" / "notfound" / "ambiguous" + waktu. */
    fun writeResult(context: Context, slot: Int, result: String) =
        SharedFiles.write(
            context, resultName(slot),
            "$result|${System.currentTimeMillis()}",
        )

    fun readResult(context: Context, slot: Int): String? =
        SharedFiles.read(context, resultName(slot))
            ?.substringBefore('|')?.trim()?.takeIf { it.isNotEmpty() }

    fun clear(context: Context, slot: Int) {
        SharedFiles.delete(context, cardsName(slot))
        SharedFiles.delete(context, actionName(slot))
        SharedFiles.delete(context, resultName(slot))
    }
}

/**
 * Auto-approve aman v0.18: aturan percaya + keadaan aktif + log,
 * lewat file bersama supaya dashboard (yang membuat aturan dari
 * tekanan Seed) dan proses slot (yang mengklik) melihat data sama.
 * Isi halaman web tidak pernah bisa menulis file ini — aturan hanya
 * lahir dari UI dashboard. Bawaan: tidak ada file = mati total.
 */
object AutoApproveStore {
    private const val RULES = "autoapprove_rules.txt"
    private const val STATE = "autoapprove_state.txt"
    private const val LOG = "autoapprove_log.txt"

    fun rules(context: Context): List<com.dorry.multimuse.TrustRule> =
        com.dorry.multimuse.AutoApproveLogic.deserializeRules(
            SharedFiles.read(context, RULES),
        )

    fun saveRules(context: Context, rules: List<com.dorry.multimuse.TrustRule>) =
        SharedFiles.write(
            context, RULES,
            com.dorry.multimuse.AutoApproveLogic.serializeRules(rules),
        )

    /** Tambah/segarkan satu aturan (slot+jenis+kunci sama = diganti). */
    fun addRule(context: Context, rule: com.dorry.multimuse.TrustRule) {
        val kept = rules(context).filterNot {
            it.slot == rule.slot && it.kind == rule.kind && it.key == rule.key
        }
        saveRules(context, kept + rule)
    }

    fun setRuleEnabled(
        context: Context,
        rule: com.dorry.multimuse.TrustRule,
        enabled: Boolean,
    ) = saveRules(
        context,
        rules(context).map {
            if (it.slot == rule.slot && it.kind == rule.kind &&
                it.key == rule.key
            ) {
                it.copy(enabled = enabled)
            } else {
                it
            }
        },
    )

    fun removeRule(context: Context, rule: com.dorry.multimuse.TrustRule) =
        saveRules(
            context,
            rules(context).filterNot {
                it.slot == rule.slot && it.kind == rule.kind &&
                    it.key == rule.key
            },
        )

    fun state(context: Context): com.dorry.multimuse.AutoApproveState =
        com.dorry.multimuse.AutoApproveLogic.deserializeState(
            SharedFiles.read(context, STATE),
        )

    fun saveState(context: Context, state: com.dorry.multimuse.AutoApproveState) =
        SharedFiles.write(
            context, STATE,
            com.dorry.multimuse.AutoApproveLogic.serializeState(state),
        )

    fun log(context: Context): List<com.dorry.multimuse.AutoLogEntry> =
        com.dorry.multimuse.AutoApproveLogic.deserializeLog(
            SharedFiles.read(context, LOG),
        )

    fun appendLog(context: Context, entry: com.dorry.multimuse.AutoLogEntry) =
        SharedFiles.write(
            context, LOG,
            com.dorry.multimuse.AutoApproveLogic.serializeLog(
                com.dorry.multimuse.AutoApproveLogic.appendLog(
                    log(context), listOf(entry),
                ),
            ),
        )

    fun clearLog(context: Context) = SharedFiles.delete(context, LOG)

    /** Slot direset/dihapus: aturan + keadaan aktif + log slot itu ikut bersih. */
    fun clearSlot(context: Context, slot: Int) {
        saveRules(context, rules(context).filterNot { it.slot == slot })
        val s = state(context)
        saveState(
            context,
            s.copy(activeUntilBySlot = s.activeUntilBySlot - slot),
        )
        SharedFiles.write(
            context, LOG,
            com.dorry.multimuse.AutoApproveLogic.serializeLog(
                log(context).filterNot { it.slot == slot },
            ),
        )
    }
}
