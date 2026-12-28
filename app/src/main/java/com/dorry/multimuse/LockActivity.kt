package com.dorry.multimuse

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.dorry.multimuse.data.SpaceStore

/**
 * Layar kunci v2 — tampil sebelum dashboard / Space kalau kunci aktif dan
 * sesi sudah kedaluwarsa (aplikasi tidak dipakai 3 menit).
 *
 * Berjalan di proses MAIN (tanpa android:process di manifest) dan TIDAK
 * PERNAH membuat WebView — jadi tidak ada sesi Space yang bisa bocor dari
 * sini. Pintu masuknya satu-satunya: MainActivity.onResume dan
 * SpaceActivity.onCreate/onResume (termasuk Space yang dibuka lewat
 * shortcut aplikasi — shortcut mengarah ke SpaceActivity, dan gerbang
 * kunci di sana melempar ke sini dulu).
 *
 * PIN dimasukkan lewat keypad di layar ini (bukan keyboard sistem).
 * Biometrik (sidik jari / wajah) ditawarkan otomatis kalau diaktifkan di
 * pengaturan dan HP mendukung; tombol "Pakai PIN" selalu tersedia.
 *
 * Tombol Back HP TIDAK menutup layar ini (moveTaskToBack) — kalau tidak,
 * dashboard di belakangnya akan terlihat tanpa buka kunci.
 *
 * Kalau lupa PIN: tidak ada jalan pintas — peringatan ini ditulis di
 * bawah keypad. Satu-satunya cara masuk lagi adalah hapus data aplikasi
 * (semua login Space ikut hilang).
 */
class LockActivity : FragmentActivity() {

    companion object {
        const val TARGET_MAIN = "main"
        const val TARGET_SPACE = "space"
        const val TARGET_OPEN_LINK = "open_link"
        const val TARGET_DISKUSI = "diskusi"
        private const val EXTRA_TARGET = "lock_target"
        private const val EXTRA_SLOT = "lock_slot"
        /** URL tautan yang sedang dibuka (hanya untuk TARGET_OPEN_LINK). */
        const val EXTRA_URL = "open_link_url"

        fun intentFor(context: Context, target: String, slot: Int): Intent =
            Intent(context, LockActivity::class.java).apply {
                putExtra(EXTRA_TARGET, target)
                putExtra(EXTRA_SLOT, slot)
            }

        /** True kalau HP ini punya biometrik yang terdaftar (sidik jari /
         *  wajah) dan bisa dipakai BiometricPrompt. */
        fun isBiometricAvailable(context: Context): Boolean {
            val mgr = BiometricManager.from(context)
            return mgr.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
                BiometricManager.BIOMETRIC_SUCCESS
        }
    }

    private var target: String = TARGET_MAIN
    private var slot: Int = 0
    /** URL tautan yang sedang dibuka (hanya untuk TARGET_OPEN_LINK). */
    private var openUrl: String? = null
    private val entered = StringBuilder()
    private lateinit var dotsView: TextView
    private lateinit var messageView: TextView
    private lateinit var unlockButton: Button
    private lateinit var biometricButton: Button
    private val keyButtons = mutableListOf<Button>()
    private var biometricShown = false
    private val handler = Handler(Looper.getMainLooper())
    private var lockoutRunnable: Runnable? = null

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        target = intent.getStringExtra(EXTRA_TARGET) ?: TARGET_MAIN
        slot = intent.getIntExtra(EXTRA_SLOT, 0)
        openUrl = intent.getStringExtra(EXTRA_URL)

        // Pertahanan: kalau kunci nonaktif atau sesi masih berlaku (mis.
        // layar kunci terlanjur dibuka dua kali), langsung terus — jangan
        // memaksa Seed membuka kunci yang tidak perlu.
        if (!LockStore.isEnabled(this) || LockStore.isUnlocked(this)) {
            proceed()
            return
        }

        SystemBars.paint(this, 0xFF1A1A2E.toInt())
        setContentView(buildUi())
        updateDots()
        if (LockStore.isLockedOut(this)) {
            showLockout()
        } else if (LockStore.isBiometricEnabled(this) && isBiometricAvailable(this)) {
            showBiometric()
        }
    }

    /** Seluruh tampilan dibangun dari kode (gaya yang sama dengan
     *  MainActivity) — latar gelap, teks putih, keypad angka besar. */
    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(0xFF1A1A2E.toInt())
            setPadding(dp(24), dp(48), dp(24), dp(24))
        }

        val icon = TextView(this).apply {
            text = "🔒"
            textSize = 44f
            gravity = Gravity.CENTER
        }
        root.addView(icon)

        val title = TextView(this).apply {
            text = "Multy Seed"
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, 0)
        }
        root.addView(title)

        val subtitle = TextView(this).apply {
            text = "Masukkan PIN untuk membuka"
            textSize = 15f
            setTextColor(0xFFBBBBBB.toInt())
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, 0)
        }
        root.addView(subtitle)

        dotsView = TextView(this).apply {
            textSize = 30f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, dp(28), 0, dp(8))
        }
        root.addView(dotsView)

        messageView = TextView(this).apply {
            textSize = 14f
            setTextColor(0xFFFF9A9A.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(12))
        }
        root.addView(messageView)

        // Keypad: 4 baris tombol angka.
        val rows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf("", "0", "⌫"),
        )
        for (row in rows) {
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            for (label in row) {
                if (label.isEmpty()) {
                    // Sel kosong penyeimbang di baris terakhir.
                    val spacer = View(this).apply {
                        layoutParams = LinearLayout.LayoutParams(dp(72), dp(72)).apply {
                            setMargins(dp(6), dp(6), dp(6), dp(6))
                        }
                    }
                    rowLayout.addView(spacer)
                } else {
                    val btn = Button(this).apply {
                        text = label
                        textSize = 22f
                        setTextColor(Color.WHITE)
                        setBackgroundColor(0xFF2E2E4A.toInt())
                        layoutParams = LinearLayout.LayoutParams(dp(72), dp(72)).apply {
                            setMargins(dp(6), dp(6), dp(6), dp(6))
                        }
                        setOnClickListener { onKey(label) }
                    }
                    keyButtons.add(btn)
                    rowLayout.addView(btn)
                }
            }
            root.addView(rowLayout)
        }

        unlockButton = Button(this).apply {
            text = "✓ Buka kunci"
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
            setTextColor(0xFF1A1A2E.toInt())
            setBackgroundColor(0xFF155AAD.toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(16) }
            isEnabled = false
            setOnClickListener { onUnlockPressed() }
        }
        root.addView(unlockButton)

        biometricButton = Button(this).apply {
            text = "Pakai sidik jari / wajah"
            textSize = 15f
            setTextColor(Color.WHITE)
            setBackgroundColor(0xFF2E2E4A.toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(10) }
            visibility =
                if (LockStore.isBiometricEnabled(this@LockActivity) &&
                    isBiometricAvailable(this@LockActivity)
                ) View.VISIBLE else View.GONE
            setOnClickListener { showBiometric() }
        }
        root.addView(biometricButton)

        val warning = TextView(this).apply {
            text = "Lupa PIN? Satu-satunya cara masuk lagi adalah hapus data aplikasi — semua login Space ikut hilang."
            textSize = 12f
            setTextColor(0xFF999999.toInt())
            gravity = Gravity.CENTER
            setPadding(0, dp(24), 0, 0)
        }
        root.addView(warning)

        return root
    }

    private fun onKey(label: String) {
        if (LockStore.isLockedOut(this)) return
        when (label) {
            "⌫" -> if (entered.isNotEmpty()) entered.deleteCharAt(entered.length - 1)
            else -> if (entered.length < LockStore.MAX_PIN_LEN) entered.append(label)
        }
        messageView.text = ""
        updateDots()
    }

    private fun updateDots() {
        val filled = "●".repeat(entered.length)
        val empty = "○".repeat(LockStore.MAX_PIN_LEN - entered.length)
        dotsView.text = "$filled$empty"
        unlockButton.isEnabled =
            entered.length >= LockStore.MIN_PIN_LEN && !LockStore.isLockedOut(this)
    }

    private fun onUnlockPressed() {
        if (LockStore.isLockedOut(this)) {
            showLockout()
            return
        }
        val pin = entered.toString()
        if (pin.length < LockStore.MIN_PIN_LEN) return
        if (LockStore.verifyPin(this, pin)) {
            proceed()
        } else {
            entered.clear()
            updateDots()
            if (LockStore.isLockedOut(this)) {
                showLockout()
            } else {
                messageView.text = "PIN salah, coba lagi."
                Toast.makeText(this, "PIN salah", Toast.LENGTH_SHORT).show()
            }
        }
    }

    /** 5x PIN salah — keypad dimatikan 30 detik. */
    private fun showLockout() {
        keyButtons.forEach { it.isEnabled = false }
        unlockButton.isEnabled = false
        val secs = LockStore.lockoutRemainingSec(this)
        messageView.text = "Terlalu banyak PIN salah. Coba lagi dalam $secs detik."
        lockoutRunnable?.let { handler.removeCallbacks(it) }
        val r = Runnable {
            keyButtons.forEach { it.isEnabled = true }
            messageView.text = ""
            updateDots()
        }
        lockoutRunnable = r
        handler.postDelayed(r, secs * 1000L)
    }

    /** Tawarkan biometrik lewat BiometricPrompt (sidik jari / wajah).
     *  Gagal / dibatalkan = kembali ke keypad PIN, tidak ada jalan lain. */
    private fun showBiometric() {
        if (biometricShown) return
        biometricShown = true
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this, executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(
                    result: BiometricPrompt.AuthenticationResult,
                ) {
                    proceed()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    // ERROR_NEGATIVE_BUTTON = Seed menekan "Pakai PIN";
                    // ERROR_USER_CANCELED = menekan Back di prompt.
                    // Keduanya normal — biarkan keypad PIN yang bekerja.
                    if (errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                        errorCode != BiometricPrompt.ERROR_USER_CANCELED
                    ) {
                        messageView.text = errString.toString()
                    }
                }

                override fun onAuthenticationFailed() {
                    messageView.text = "Sidik jari / wajah tidak cocok — coba lagi atau pakai PIN."
                }
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Buka kunci Multy Seed")
            .setSubtitle("Pakai sidik jari atau wajah")
            .setNegativeButtonText("Pakai PIN")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .build()
        try {
            prompt.authenticate(info)
        } catch (e: Exception) {
            // Biometrik gagal dibuka (mis. sensor bermasalah) — PIN tetap jalan.
            messageView.text = "Biometrik tidak bisa dibuka, pakai PIN."
        }
    }

    /** Kunci terbuka: tandai sesi, lalu terus ke tujuan (dashboard,
     *  Space yang diminta, atau pemilih Space untuk tautan yang sedang
     *  dibuka). Sesi login Space TIDAK disentuh — hanya tampilannya
     *  yang tadi dihalangi. */
    private fun proceed() {
        if (isFinishing) return
        LockStore.unlock(this)
        if (target == TARGET_OPEN_LINK) {
            // Tautan dari aplikasi lain: kembali ke pemilih Space dengan
            // URL yang sama (OpenLinkActivity singleTask — instance yang
            // tadi menutup diri diganti instance baru).
            val url = openUrl
            if (!url.isNullOrBlank() && OpenLinkActivity.isWebUrl(url)) {
                startActivity(OpenLinkActivity.intentFor(this, url))
            }
        } else if (target == TARGET_SPACE && slot in 1..SpaceStore.MAX_SPACES) {
            SpaceStore.bySlot(this, slot)?.let { space ->
                startActivity(Shortcuts.spaceIntent(this, space))
            }
        } else if (target == TARGET_DISKUSI) {
            // Ruangan Diskusi: buka lagi ruangannya setelah buka kunci —
            // tab pertama (Muse 1). Instance panel yang melempar ke sini
            // menutup diri; panel lain masih di tumpukan di bawah.
            startActivity(Intent(this, DiskusiMuse1Activity::class.java))
        }
        finish()
    }

    /** Back HP di layar kunci = sembunyikan aplikasi (task ke background),
     *  BUKAN menutup layar kunci — kalau tidak, dashboard di belakangnya
     *  akan terlihat tanpa buka kunci. */
    @SuppressLint("MissingSuperCall") // sengaja: super akan menutup layar kunci
    @Deprecated("Back di layar kunci sengaja tidak menutup activity.")
    override fun onBackPressed() {
        moveTaskToBack(true)
    }

    override fun onDestroy() {
        lockoutRunnable?.let { handler.removeCallbacks(it) }
        super.onDestroy()
    }
}
