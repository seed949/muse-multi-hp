package com.dorry.multimuse

/** Logika murni zoom halaman slot (v0.16.4): langkah persen tetap. */
object ZoomLogic {
    val STEPS = listOf(100, 125, 150, 200, 250, 300)

    fun normalize(percent: Int): Int =
        STEPS.minByOrNull { kotlin.math.abs(it - percent) } ?: 100

    fun next(percent: Int): Int {
        val i = STEPS.indexOf(normalize(percent))
        return STEPS[minOf(i + 1, STEPS.lastIndex)]
    }

    fun prev(percent: Int): Int {
        val i = STEPS.indexOf(normalize(percent))
        return STEPS[maxOf(i - 1, 0)]
    }

    fun factor(from: Int, to: Int): Float = to.toFloat() / from.toFloat()
    fun label(percent: Int): String = "${normalize(percent)}%"
    fun parseStored(raw: String?): Int = normalize(raw?.trim()?.toIntOrNull() ?: 100)
}
