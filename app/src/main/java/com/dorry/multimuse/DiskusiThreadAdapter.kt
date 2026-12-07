package com.dorry.multimuse

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Adapter thread grup Ruangan Diskusi v0.12.0 — SATU daftar chat ala
 * grup WhatsApp: gelembung Seed (kanan, teal), gelembung AI (kiri,
 * putih + nama pengirim + dot warna per worker), baris sistem (tengah,
 * abu-abu: "Muse 3: tidak terkirim — …", "Estafet selesai — …").
 *
 * TIDAK ADA panel/tab/WebView di layar diskusi — WebView keenam worker
 * tersembunyi di DiskusiWorkerPool; yang terlihat di sini hanya thread.
 */
class DiskusiThreadAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    enum class Kind { SEED, AI, SYSTEM }

    data class ChatMessage(
        val kind: Kind,
        /** Index worker 0..5 untuk AI; -1 untuk Seed/sistem. */
        val senderIndex: Int,
        val senderName: String,
        val text: String,
        val timeMs: Long = System.currentTimeMillis(),
    ) {
        companion object {
            fun seed(text: String) = ChatMessage(Kind.SEED, -1, "Seed", text)
            fun ai(index: Int, name: String, text: String) =
                ChatMessage(Kind.AI, index, name, text)

            fun system(text: String) = ChatMessage(Kind.SYSTEM, -1, "", text)
        }
    }

    private val messages = mutableListOf<ChatMessage>()

    /** Dot warna per worker (Muse 1-5 + Claude) — sama di gelembung AI
     *  dan chip status, supaya mata langsung mengenali pengirim. */
    companion object {
        val WORKER_COLORS = intArrayOf(
            0xFF0E9F8A.toInt(), // Muse 1 — teal
            0xFF3D7EDB.toInt(), // Muse 2 — biru
            0xFF8E44AD.toInt(), // Muse 3 — ungu
            0xFFE67E22.toInt(), // Muse 4 — oranye
            0xFFC0392B.toInt(), // Muse 5 — merah
            0xFF6B7C5E.toInt(), // Claude — hijau zaitun
        )

        private const val VIEW_SEED = 0
        private const val VIEW_AI = 1
        private const val VIEW_SYSTEM = 2
    }

    fun add(message: ChatMessage) {
        messages.add(message)
        notifyItemInserted(messages.size - 1)
    }

    /** Pesan AI terakhir dari worker [index], atau null. Dipakai alur
     *  "Minta dikoreksi" — jawaban diambil dari MEMORI THREAD, bukan
     *  baca ulang DOM. */
    fun lastAiMessage(index: Int): String? {
        for (i in messages.size - 1 downTo 0) {
            val m = messages[i]
            if (m.kind == Kind.AI && m.senderIndex == index) return m.text
        }
        return null
    }

    /** Transkrip seluruh thread — format "[jam] Nama: teks" per baris. */
    fun snapshotForTranscript(): String {
        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        return buildString {
            for (m in messages) {
                val time = fmt.format(Date(m.timeMs))
                when (m.kind) {
                    Kind.SEED -> append("[$time] Seed: ${m.text}\n")
                    Kind.AI -> append("[$time] ${m.senderName}: ${m.text}\n")
                    Kind.SYSTEM -> append("[$time] — ${m.text}\n")
                }
            }
        }.trimEnd()
    }

    fun isEmpty(): Boolean = messages.isEmpty()

    override fun getItemCount(): Int = messages.size

    override fun getItemViewType(position: Int): Int = when (messages[position].kind) {
        Kind.SEED -> VIEW_SEED
        Kind.AI -> VIEW_AI
        Kind.SYSTEM -> VIEW_SYSTEM
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            VIEW_SEED -> SeedViewHolder(
                inflater.inflate(R.layout.item_diskusi_seed, parent, false),
            )
            VIEW_AI -> AiViewHolder(
                inflater.inflate(R.layout.item_diskusi_ai, parent, false),
            )
            else -> SystemViewHolder(
                inflater.inflate(R.layout.item_diskusi_system, parent, false),
            )
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val m = messages[position]
        when (holder) {
            is SeedViewHolder -> holder.bind(m)
            is AiViewHolder -> holder.bind(m)
            is SystemViewHolder -> holder.bind(m)
        }
    }

    private class SeedViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val textView: TextView = view.findViewById(R.id.msg_text)
        private val timeView: TextView = view.findViewById(R.id.msg_time)
        private val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        fun bind(m: ChatMessage) {
            textView.text = m.text
            timeView.text = fmt.format(Date(m.timeMs))
        }
    }

    private class AiViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val nameView: TextView = view.findViewById(R.id.msg_sender)
        private val dotView: TextView = view.findViewById(R.id.msg_dot)
        private val textView: TextView = view.findViewById(R.id.msg_text)
        private val timeView: TextView = view.findViewById(R.id.msg_time)
        private val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        fun bind(m: ChatMessage) {
            nameView.text = m.senderName
            val color = WORKER_COLORS.getOrElse(m.senderIndex) { 0xFF888888.toInt() }
            dotView.setTextColor(color)
            nameView.setTextColor(color)
            textView.text = m.text
            timeView.text = fmt.format(Date(m.timeMs))
        }
    }

    private class SystemViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val textView: TextView = view.findViewById(R.id.msg_text)
        fun bind(m: ChatMessage) {
            textView.text = m.text
        }
    }
}
