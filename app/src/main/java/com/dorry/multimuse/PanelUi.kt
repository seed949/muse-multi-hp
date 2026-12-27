package com.dorry.multimuse

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/**
 * v0.16.3: gaya bersama dialog panel (tugas, RAM, update) supaya
 * selaras dashboard (v0.18.6 biru metalik), bukan putih polos bawaan.
 * Murni tampilan; tidak ada logika di sini.
 */
object PanelUi {

    fun dp(activity: Activity, v: Int): Int =
        (v * activity.resources.displayMetrics.density).toInt()

    /** v0.18.7: warna teks mengikuti tema aplikasi terpilih. */
    fun titleColor(context: Context, dark: Boolean): Int =
        DashboardPrefs.palette(context).variant(dark).text

    fun mutedColor(context: Context, dark: Boolean): Int =
        DashboardPrefs.palette(context).variant(dark).muted

    /**
     * v0.18.6: kartu perhatian selalu berlatar krem/amber terang di
     * dua tema, jadi teksnya selalu gelap — sebelumnya di tema gelap
     * nama slot putih di atas krem nyaris tidak terbaca (bukti
     * tangkapan layar Zeed).
     */
    fun cardTitleColor(context: Context, dark: Boolean, attention: Boolean): Int =
        if (attention) LuxuryTheme.ATTENTION_TEXT else titleColor(context, dark)

    fun cardMutedColor(context: Context, dark: Boolean, attention: Boolean): Int =
        if (attention) LuxuryTheme.ATTENTION_MUTED else mutedColor(context, dark)

    /** Wadah dialog: perak platinum (atau biru malam) + judul besar. */
    fun container(activity: Activity, dark: Boolean, title: String): LinearLayout {
        val v = DashboardPrefs.palette(activity).variant(dark)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 18), dp(activity, 16), dp(activity, 18), dp(activity, 14))
            background = Metallic.background(v).apply {
                cornerRadius = dp(activity, 28).toFloat()
                setStroke(1, v.accentSoft)
            }
            elevation = dp(activity, 8).toFloat()
        }
        root.addView(TextView(activity).apply {
            text = title
            textSize = 22f
            letterSpacing = 0.01f
            setTypeface(null, Typeface.BOLD)
            setTextColor(titleColor(activity, dark))
        })
        // Garis emas tipis di bawah judul panel (aksen mewah v0.17.3).
        root.addView(View(activity).apply {
            layoutParams = LinearLayout.LayoutParams(dp(activity, 44), dp(activity, 3)).apply {
                topMargin = dp(activity, 8); bottomMargin = dp(activity, 4)
            }
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(v.accent, v.accent and 0x00FFFFFF),
            ).apply { cornerRadius = dp(activity, 2).toFloat() }
        })
        return root
    }

    /** Kartu putih metalik (atau gelap) untuk satu baris panel. */
    fun card(activity: Activity, dark: Boolean, attention: Boolean = false): LinearLayout {
        val v = DashboardPrefs.palette(activity).variant(dark)
        return LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(activity, 14), dp(activity, 11), dp(activity, 14), dp(activity, 11))
            background = when {
                attention -> GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(0xFFFFF3E0.toInt(), 0xFFFFE0B2.toInt(), 0xFFFFF8E1.toInt()),
                ).apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(activity, 20).toFloat()
                    setStroke(dp(activity, 2), 0xFFE64A19.toInt())
                }
                else -> Metallic.card(v, dp(activity, 18).toFloat())
            }
        }
    }

    /** Pil status: angka besar + label kecil di bawahnya. */
    fun chip(
        activity: Activity,
        label: String,
        value: Int,
        bg: Int,
        fg: Int,
    ): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setPadding(dp(activity, 10), dp(activity, 5), dp(activity, 10), dp(activity, 5))
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(activity, 14).toFloat()
            setColor(bg)
        }
        addView(TextView(activity).apply {
            text = value.toString()
            textSize = 17f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(fg)
        })
        addView(TextView(activity).apply {
            text = label
            textSize = 10f
            gravity = Gravity.CENTER
            setTextColor(fg)
        })
    }

    /** Tombol utama biru metalik selebar wadah. */
    fun primaryButton(activity: Activity, label: String, onClick: () -> Unit): TextView =
        TextView(activity).apply {
            text = label
            textSize = 15f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(0, dp(activity, 13), 0, dp(activity, 13))
            background = Metallic.primaryButton(
                DashboardPrefs.palette(activity).variant(
                    DashboardPrefs.effectiveDark(activity),
                ), dp(activity, 18).toFloat(),
            )
            elevation = dp(activity, 4).toFloat()
            setOnClickListener { onClick() }
        }

    /** Tombol teks redup (mis. Nanti saja). */
    fun quietButton(activity: Activity, dark: Boolean, label: String, onClick: () -> Unit): TextView =
        TextView(activity).apply {
            text = label
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(mutedColor(activity, dark))
            setPadding(0, dp(activity, 11), 0, dp(activity, 4))
            setOnClickListener { onClick() }
        }

    fun spacer(activity: Activity, heightDp: Int): View = View(activity).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(activity, heightDp),
        )
    }

    fun note(
        activity: Activity, dark: Boolean, text: String,
        attention: Boolean = false,
    ): TextView =
        TextView(activity).apply {
            this.text = text
            textSize = 12.5f
            setTextColor(cardMutedColor(activity, dark, attention))
        }
}
