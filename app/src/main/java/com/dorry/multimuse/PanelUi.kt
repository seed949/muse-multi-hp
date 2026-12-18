package com.dorry.multimuse

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/**
 * v0.16.3: gaya bersama dialog panel (tugas, RAM, update) supaya
 * selaras pink metalik dashboard, bukan putih polos bawaan.
 * Murni tampilan; tidak ada logika di sini.
 */
object PanelUi {

    fun dp(activity: Activity, v: Int): Int =
        (v * activity.resources.displayMetrics.density).toInt()

    fun titleColor(dark: Boolean): Int =
        if (dark) 0xFFF6EEF4.toInt() else 0xFF241722.toInt()

    fun mutedColor(dark: Boolean): Int =
        if (dark) 0xFFB9A6B8.toInt() else 0xFF7A6472.toInt()

    /** Wadah dialog: latar pink metalik (atau gelap) + judul besar. */
    fun container(activity: Activity, dark: Boolean, title: String): LinearLayout {
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 20), dp(activity, 18), dp(activity, 20), dp(activity, 14))
            background = if (dark) GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(activity, 24).toFloat()
                setColor(0xFF241D2B.toInt())
            } else Metallic.background().apply {
                cornerRadius = dp(activity, 24).toFloat()
            }
        }
        root.addView(TextView(activity).apply {
            text = title
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            setTextColor(titleColor(dark))
        })
        return root
    }

    /** Kartu putih metalik (atau gelap) untuk satu baris panel. */
    fun card(activity: Activity, dark: Boolean, attention: Boolean = false): LinearLayout =
        LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(activity, 14), dp(activity, 12), dp(activity, 14), dp(activity, 12))
            background = when {
                attention -> GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(0xFFFFF3E0.toInt(), 0xFFFFE0B2.toInt(), 0xFFFFF8E1.toInt()),
                ).apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(activity, 18).toFloat()
                    setStroke(dp(activity, 2), 0xFFE64A19.toInt())
                }
                dark -> GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(activity, 18).toFloat()
                    setColor(0xFF2E2438.toInt())
                    setStroke(1, 0x33FFFFFF)
                }
                else -> Metallic.card(dp(activity, 18).toFloat())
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

    /** Tombol utama pink metalik selebar wadah. */
    fun primaryButton(activity: Activity, label: String, onClick: () -> Unit): TextView =
        TextView(activity).apply {
            text = label
            textSize = 15f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(0, dp(activity, 13), 0, dp(activity, 13))
            background = Metallic.primaryButton(dp(activity, 16).toFloat())
            setOnClickListener { onClick() }
        }

    /** Tombol teks redup (mis. Nanti saja). */
    fun quietButton(activity: Activity, dark: Boolean, label: String, onClick: () -> Unit): TextView =
        TextView(activity).apply {
            text = label
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(mutedColor(dark))
            setPadding(0, dp(activity, 11), 0, dp(activity, 4))
            setOnClickListener { onClick() }
        }

    fun spacer(activity: Activity, heightDp: Int): View = View(activity).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(activity, heightDp),
        )
    }

    fun note(activity: Activity, dark: Boolean, text: String): TextView =
        TextView(activity).apply {
            this.text = text
            textSize = 12.5f
            setTextColor(mutedColor(dark))
        }
}
