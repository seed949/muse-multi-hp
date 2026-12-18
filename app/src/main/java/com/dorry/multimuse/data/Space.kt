package com.dorry.multimuse.data

import org.json.JSONObject

/**
 * Satu Space = satu akun Muse. Slot 1–7 menentukan proses Android
 * (:space1..:space7) dan folder data WebView (app_webview_spaceN).
 * Slot tidak pernah berubah selama Space hidup; hapus Space membebaskan slotnya.
 */
data class Space(
    val id: String,
    val name: String,
    val homeUrl: String,
    val color: Int,
    val icon: String,
    val slot: Int,
    /** Label bebas untuk pencarian (v0.15), mis. "kerja" / "cadangan". */
    val label: String = "",
    /** Nama file avatar gambar di filesDir/avatars (v0.15), kosong = ikon huruf. */
    val avatarFile: String = "",
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("homeUrl", homeUrl)
        put("color", color)
        put("icon", icon)
        put("slot", slot)
        put("label", label)
        put("avatarFile", avatarFile)
    }

    companion object {
        fun fromJson(o: JSONObject): Space = Space(
            id = o.optString("id"),
            name = o.optString("name", "Space"),
            homeUrl = o.optString("homeUrl", "https://muse.ai"),
            color = o.optInt("color", 0xFF0E9F8A.toInt()),
            icon = o.optString("icon", "M"),
            slot = o.optInt("slot", 0),
            label = o.optString("label", ""),
            avatarFile = o.optString("avatarFile", ""),
        )
    }
}
