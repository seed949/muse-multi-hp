package com.dorry.multimuse

/**
 * Logika murni config WireGuard (v0.16.6) — tanpa Android, bisa dites unit.
 *
 * Tugasnya dua: memastikan teks yang diimpor Seed memang config WireGuard
 * lengkap, dan membatasi VPN hanya untuk aplikasi ini dengan menyisipkan
 * `IncludedApplications` ke bagian [Interface] (format wg-quick resmi yang
 * dipahami library WireGuard). Isi config lain tidak diubah sama sekali.
 */
object VpnLogic {

    /** Null bila config lengkap; selain itu alasan penolakan bahasa sederhana. */
    fun validate(text: String): String? {
        val t = text.trim()
        if (t.isEmpty()) return "Config kosong."
        val iface = section(t, "Interface")
            ?: return "Tidak ada bagian [Interface]. Ini bukan config WireGuard?"
        val peer = section(t, "Peer")
            ?: return "Tidak ada bagian [Peer]. Ini bukan config WireGuard?"
        if (!hasKey(iface, "PrivateKey")) return "PrivateKey tidak ada di [Interface]."
        if (!hasKey(iface, "Address")) return "Address tidak ada di [Interface]."
        if (!hasKey(peer, "PublicKey")) return "PublicKey tidak ada di [Peer]."
        if (!hasKey(peer, "Endpoint")) return "Endpoint tidak ada di [Peer]."
        if (!hasKey(peer, "AllowedIPs")) return "AllowedIPs tidak ada di [Peer]."
        return null
    }

    /**
     * Salinan config yang VPN-nya hanya berlaku untuk [packageName]:
     * baris IncludedApplications/ExcludedApplications lama dibuang, lalu
     * IncludedApplications paket ini disisipkan tepat sesudah [Interface].
     */
    fun onlyThisApp(text: String, packageName: String): String {
        val bersih = text.lines().filterNot { line ->
            val k = line.substringBefore('=').trim()
            k.equals("IncludedApplications", ignoreCase = true) ||
                k.equals("ExcludedApplications", ignoreCase = true)
        }
        val out = mutableListOf<String>()
        var disisipkan = false
        for (line in bersih) {
            out.add(line)
            if (!disisipkan && line.trim().equals("[Interface]", ignoreCase = true)) {
                out.add("IncludedApplications = $packageName")
                disisipkan = true
            }
        }
        return out.joinToString("\n")
    }

    /** Nilai Endpoint pertama (server:port), untuk ditampilkan sebagai status. */
    fun endpointOf(text: String): String? {
        val peer = section(text, "Peer") ?: return null
        return peer.lines()
            .firstOrNull { it.substringBefore('=').trim().equals("Endpoint", true) }
            ?.substringAfter('=')?.trim()
            ?.takeIf { it.isNotEmpty() }
    }

    /** Isi satu bagian [Nama] sampai bagian berikutnya; null bila tidak ada. */
    private fun section(text: String, name: String): String? {
        val lines = text.lines()
        val start = lines.indexOfFirst {
            it.trim().equals("[$name]", ignoreCase = true)
        }
        if (start < 0) return null
        val body = mutableListOf<String>()
        for (i in start + 1 until lines.size) {
            val line = lines[i]
            if (line.trim().startsWith("[") && line.trim().endsWith("]")) break
            body.add(line)
        }
        return body.joinToString("\n")
    }

    private fun hasKey(sectionBody: String, key: String): Boolean =
        sectionBody.lines().any { line ->
            line.substringBefore('=').trim().equals(key, ignoreCase = true) &&
                line.substringAfter('=', "").trim().isNotEmpty()
        }
}
