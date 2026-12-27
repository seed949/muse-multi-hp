package com.dorry.multimuse

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import com.dorry.multimuse.data.AutoBackupStore
import com.dorry.multimuse.data.SpaceBackup

/**
 * Backup otomatis terjadwal v0.17.
 *
 * Mekanisme paling ringan tanpa dependensi baru: AlarmManager tidak
 * persis (inexact, hemat baterai, tanpa izin alarm persis) harian +
 * BroadcastReceiver. Isi file sama persis backup manual v2 (metadata
 * saja; proxy hanya bila Seed mencentang sendiri di pengaturan backup
 * otomatis). Tujuan folder pilihan Seed lewat SAF dengan izin
 * persisten; folder belum dipilih / izin hilang = tidak jalan dan
 * keadaan itu ditampilkan apa adanya di dialog pengaturan, bukan
 * gagal diam-diam. Rotasi menyimpan 7 file terakhir.
 *
 * Batas jujur: alarm inexact bisa bergeser oleh penghemat baterai HP;
 * backup jalan saat HP bangun, bukan tepat pada jamnya.
 */
object AutoBackupScheduler {
    private const val REQUEST_CODE = 1701
    const val ACTION_AUTO_BACKUP = "com.dorry.multimuse.AUTO_BACKUP"

    /** Jadwalkan (atau batalkan) alarm berikutnya sesuai pengaturan. */
    fun schedule(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = pendingIntent(context)
        if (!AutoBackupStore.enabled(context) ||
            AutoBackupStore.folderUri(context) == null
        ) {
            am.cancel(pending)
            return
        }
        val next = AutoBackupLogic.nextRunMs(
            AutoBackupStore.lastRunMs(context),
            System.currentTimeMillis(),
        )
        try {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pending)
        } catch (e: Exception) {
            // HP menolak alarm — backup berikutnya dicoba saat aplikasi dibuka.
        }
    }

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, AutoBackupReceiver::class.java)
            .setAction(ACTION_AUTO_BACKUP)
        return PendingIntent.getBroadcast(
            context, REQUEST_CODE, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /**
     * Tulis satu backup otomatis sekarang. Mengembalikan nama file
     * yang ditulis, atau null + sebab di [lastError] bila gagal.
     */
    var lastError: String? = null
        private set

    fun runNow(context: Context): String? {
        val tree = AutoBackupStore.folderUri(context)
        if (tree == null) {
            lastError = "Folder backup otomatis belum dipilih."
            AutoBackupStore.setLastError(context, lastError)
            return null
        }
        return try {
            val now = System.currentTimeMillis()
            val name = AutoBackupLogic.fileName(now)
            val treeDocId = DocumentsContract.getTreeDocumentId(tree)
            val parentDoc = DocumentsContract.buildDocumentUriUsingTree(tree, treeDocId)
            val created = DocumentsContract.createDocument(
                context.contentResolver, parentDoc, "application/json", name,
            ) ?: run {
                lastError = "Folder tujuan tidak bisa ditulis."
                return null
            }
            val json = SpaceBackup.buildJson(
                context, includeProxy = AutoBackupStore.includeProxy(context),
            )
            context.contentResolver.openOutputStream(created)?.use { out ->
                out.write(json.toString(2).toByteArray(Charsets.UTF_8))
            } ?: run {
                lastError = "File backup tidak bisa ditulis."
                return null
            }
            rotate(context, tree, treeDocId)
            AutoBackupStore.setLastRunMs(context, now)
            // v0.18.5: sinyal pengingat + kegagalan terlihat di dialog.
            AutoBackupStore.setLastBackupMs(context, now)
            AutoBackupStore.setLastError(context, null)
            lastError = null
            name
        } catch (e: Exception) {
            lastError = "Backup otomatis gagal: ${e.message ?: "sebab tidak dikenal"}"
            AutoBackupStore.setLastError(context, lastError)
            null
        }
    }

    /** Hapus backup otomatis lama, sisakan 7 terbaru. */
    private fun rotate(context: Context, tree: Uri, treeDocId: String) {
        try {
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
                tree, treeDocId,
            )
            val byName = mutableMapOf<String, String>()
            context.contentResolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                ),
                null, null, null,
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getString(0) ?: continue
                    val display = cursor.getString(1) ?: continue
                    byName[display] = id
                }
            }
            AutoBackupLogic.filesToDelete(byName.keys.toList()).forEach { name ->
                val id = byName[name] ?: return@forEach
                try {
                    DocumentsContract.deleteDocument(
                        context.contentResolver,
                        DocumentsContract.buildDocumentUriUsingTree(tree, id),
                    )
                } catch (e: Exception) {
                    // File lama tidak terhapus bukan kegagalan backup baru.
                }
            }
        } catch (e: Exception) {
            // Rotasi gagal tidak menggagalkan backup yang baru ditulis.
        }
    }
}

/** Penerima alarm backup otomatis + boot (jadwal ulang setelah restart). */
class AutoBackupReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action
        if (action == Intent.ACTION_BOOT_COMPLETED) {
            AutoBackupScheduler.schedule(context)
            return
        }
        if (action != AutoBackupScheduler.ACTION_AUTO_BACKUP) return
        if (!AutoBackupStore.enabled(context)) return
        if (AutoBackupLogic.shouldRun(
                AutoBackupStore.lastRunMs(context), System.currentTimeMillis(),
            )
        ) {
            val pending = goAsync()
            Thread {
                try {
                    AutoBackupScheduler.runNow(context)
                } finally {
                    AutoBackupScheduler.schedule(context)
                    pending.finish()
                }
            }.start()
        } else {
            AutoBackupScheduler.schedule(context)
        }
    }
}
