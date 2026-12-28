package com.dorry.multimuse

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.dorry.multimuse.data.Space
import com.dorry.multimuse.data.SpaceStore

/**
 * v2 — buka tautan dari aplikasi lain ke Space tertentu.
 *
 * Activity ini yang didaftarkan di manifest sebagai penerima tautan web
 * (ACTION_VIEW http/https + ACTION_SEND teks): saat Seed mengetuk tautan
 * di WhatsApp/Telegram/browser lalu memilih "Muse Multi HP", activity ini
 * yang dibuka Android.
 *
 * Alurnya: terima tautan → (kalau kunci PIN aktif dan sudah lewat jeda
 * 3 menit, lempar dulu ke LockActivity — tidak ada jalan masuk tanpa
 * kunci) → tampilkan pemilih Space (nama + warna tiap Space) → tautan
 * dimuat di WebView Space yang dipilih, di proses :spaceN milik slot itu
 * (sesi/login Space itu tetap terisolasi). lastUrl Space itu ikut
 * terbarui ke tautan tersebut, dan tombol "Kembali ke Muse" tetap bisa
 * dipakai untuk kembali ke muse.ai dari halaman itu.
 *
 * Activity ini TIDAK PERNAH membuat WebView — hanya dialog pemilih Space.
 * Berjalan di proses MAIN (tanpa android:process), launchMode singleTask
 * supaya satu tautan tidak menumpuk beberapa pemilih.
 *
 * Tautan yang bukan http/https ditolak dengan pesan yang jelas, bukan
 * crash. Kalau Space yang dipilih sudah terbuka, SpaceActivity yang
 * sudah ada itu yang dipakai (singleTask + onNewIntent) — bukan duplikat.
 */
class OpenLinkActivity : Activity() {

    companion object {
        private val URL_REGEX = Regex("https?://[^\\s\"'<>]+")

        /** Intent eksplisit ke activity ini dengan satu URL (dipakai
         *  LockActivity setelah buka kunci berhasil). */
        fun intentFor(context: Context, url: String): Intent =
            Intent(context, OpenLinkActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                data = Uri.parse(url)
                putExtra(LockActivity.EXTRA_URL, url)
            }

        /** Ambil URL web (http/https) dari intent masuk — ACTION_VIEW
         *  (data Uri / extra), atau ACTION_SEND (cari URL pertama di
         *  teks yang dibagikan). Null kalau tidak ada URL web. */
        fun extractUrl(intent: Intent?): String? {
            if (intent == null) return null
            val direct = intent.getStringExtra(LockActivity.EXTRA_URL)?.trim()
            if (!direct.isNullOrBlank() && isWebUrl(direct)) return direct
            if (intent.action == Intent.ACTION_VIEW) {
                val data = intent.dataString?.trim()
                if (!data.isNullOrBlank() && isWebUrl(data)) return data
            }
            if (intent.action == Intent.ACTION_SEND) {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: ""
                val found = URL_REGEX.find(text)?.value
                    ?.trimEnd('.', ',', ';', ':', '!', '?', ')', ']')
                if (!found.isNullOrBlank() && isWebUrl(found)) return found
            }
            return null
        }

        /** Hanya http/https yang boleh dibuka di WebView Space. Skema
         *  lain (aplikasi lain, ftp, dsb.) ditolak. */
        fun isWebUrl(url: String): Boolean {
            val t = url.trim()
            return t.startsWith("http://") || t.startsWith("https://")
        }
    }

    private var dialog: AlertDialog? = null

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SystemBars.paint(this, 0xFFF7F5F0.toInt())
        setContentView(buildPlaceholder())
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onDestroy() {
        dialog?.dismiss()
        dialog = null
        super.onDestroy()
    }

    /** Layar sementara di belakang dialog pemilih — supaya tidak ada
     *  jendela kosong saat dialog belum tampil. */
    private fun buildPlaceholder(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(0xFFF7F5F0.toInt())
            setPadding(dp(24), dp(24), dp(24), dp(24))
            addView(TextView(this@OpenLinkActivity).apply {
                text = "Membuka tautan…"
                textSize = 16f
                setTextColor(0xFF666666.toInt())
                gravity = Gravity.CENTER
            })
        }
    }

    private fun handleIntent(intent: Intent?) {
        val url = extractUrl(intent)
        if (url == null) {
            Toast.makeText(
                this,
                "Tidak ada tautan web (http/https) yang bisa dibuka",
                Toast.LENGTH_LONG,
            ).show()
            finish()
            return
        }
        // Gerbang kunci v2: kalau kunci aktif dan sesi kedaluwarsa, layar
        // kunci dulu (dengan tautan ini) — pemilih Space baru tampil
        // setelah buka kunci berhasil.
        if (LockStore.needsLock(this)) {
            val lockIntent = LockActivity.intentFor(this, LockActivity.TARGET_OPEN_LINK, 0)
            lockIntent.putExtra(LockActivity.EXTRA_URL, url)
            startActivity(lockIntent)
            finish()
            return
        }
        showSpacePicker(url)
    }

    /** Pemilih Space: satu baris per Space (lingkaran warna + ikon +
     *  nama). Seed memilih eksplisit setiap kali — jangan pernah
     *  membuka di Space terakhir dipakai tanpa ditanya. */
    private fun showSpacePicker(url: String) {
        var spaces = SpaceStore.load(this)
        if (spaces.isEmpty()) {
            SpaceStore.create(this, "Space 1", SpaceStore.DEFAULT_HOME_URL)
            spaces = SpaceStore.load(this)
        }
        if (spaces.isEmpty()) {
            Toast.makeText(this, "Tidak ada Space", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(4))
        }
        root.addView(TextView(this).apply {
            text = url
            textSize = 13f
            setTextColor(0xFF666666.toInt())
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, 0, 0, dp(12))
        })
        spaces.sortedBy { it.slot }.forEach { space ->
            root.addView(buildSpaceRow(space) { openInSpace(space, url) })
        }
        dialog?.dismiss()
        dialog = AlertDialog.Builder(this)
            .setTitle("Buka tautan di Space mana?")
            .setView(root)
            .setNegativeButton("Batal") { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .create()
        dialog?.show()
    }

    /** Satu baris Space: lingkaran warna + huruf ikon, lalu nama Space. */
    private fun buildSpaceRow(space: Space, onClick: () -> Unit): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(10), dp(4), dp(10))
            isClickable = true
            setOnClickListener { onClick() }
        }
        val dot = TextView(this).apply {
            text = space.icon
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(space.color)
            }
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
        }
        row.addView(dot)
        row.addView(TextView(this).apply {
            text = space.name
            textSize = 17f
            setTextColor(0xFF1A1A2E.toInt())
            setPadding(dp(14), 0, 0, 0)
        })
        return row
    }

    /** Buka tautan di WebView Space yang dipilih (proses :spaceN milik
     *  slot itu). Kalau Space itu sudah terbuka, instance yang sudah ada
     *  yang dipakai (singleTask + onNewIntent) — bukan duplikat. */
    private fun openInSpace(space: Space, url: String) {
        dialog?.dismiss()
        dialog = null
        val intent = Shortcuts.spaceIntent(this, space).apply {
            putExtra(SpaceActivity.EXTRA_OPEN_URL, url)
        }
        try {
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(this, "Gagal membuka ${space.name}", Toast.LENGTH_SHORT).show()
        }
        finish()
    }
}
