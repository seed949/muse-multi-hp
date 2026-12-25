package com.dorry.multimuse

import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.dorry.multimuse.data.AvatarStore
import com.dorry.multimuse.data.Space

/**
 * Kartu dashboard: avatar gambar atau ikon huruf, nama, label, status
 * login (dari tanda proses slot), terakhir dibuka, pegangan geser urutan.
 */
class SpaceAdapter(
    private var spaces: List<Space>,
    private val onOpen: (Space) -> Unit,
    private val onLongPress: (Space) -> Unit,
) : RecyclerView.Adapter<SpaceAdapter.ViewHolder>() {

    var cardColor: Int = 0xFFFFFFFF.toInt()
    /** Kartu pink metalik di tema terang (v0.15.1). */
    var metallicCards: Boolean = true
    var titleColor: Int = 0xFF241722.toInt()
    var mutedColor: Int = 0xFF7A6472.toInt()
    var lastOpened: (Space) -> Long = { 0L }
    var loginState: (Space) -> LoginState = { LoginState.UNKNOWN }
    /** v0.16: kuota terbaca + badge balasan baru per slot. */
    var quota: (Space) -> QuotaInfo? = { null }
    /** v0.17: riwayat kuota untuk grafik kecil di kartu. */
    var quotaHistory: (Space) -> List<QuotaPoint> = { emptyList() }
    var unread: (Space) -> Int = { 0 }
    /** v0.17: cache avatar supaya tidak decode PNG tiap kartu digambar. */
    private val avatarCache = mutableMapOf<String, android.graphics.Bitmap?>()
    /** Dipanggil saat pegangan ≡ disentuh — MainActivity mulai drag. */
    var onDragStart: ((RecyclerView.ViewHolder) -> Unit)? = null

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val avatar: ImageView = view.findViewById(R.id.space_avatar)
        val icon: TextView = view.findViewById(R.id.space_icon)
        val name: TextView = view.findViewById(R.id.space_name)
        val status: TextView = view.findViewById(R.id.space_status)
        val url: TextView = view.findViewById(R.id.space_url)
        val drag: TextView = view.findViewById(R.id.space_drag)
        val chevron: TextView = view.findViewById(R.id.space_chevron)
        val sparkline: SparklineView = view.findViewById(R.id.space_sparkline)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_space, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val space = spaces[position]
        val density = holder.itemView.resources.displayMetrics.density
        holder.itemView.background = if (metallicCards) {
            Metallic.card(20f * density)
        } else Metallic.darkCard(20f * density)
        val bitmap = if (space.avatarFile.isEmpty()) null else {
            avatarCache.getOrPut(space.avatarFile) {
                AvatarStore.load(holder.itemView.context, space.avatarFile)
            }
        }
        if (bitmap != null) {
            holder.avatar.setImageBitmap(bitmap)
            holder.avatar.visibility = View.VISIBLE
            holder.avatar.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setOval(0, 0, view.width, view.height)
                }
            }
            holder.avatar.clipToOutline = true
            holder.icon.visibility = View.GONE
        } else {
            holder.avatar.visibility = View.GONE
            holder.icon.visibility = View.VISIBLE
            holder.icon.text = space.icon.ifEmpty { "M" }
            holder.icon.background = Metallic.iconOval(space.color)
        }
        holder.name.text = space.name
        holder.name.setTextColor(titleColor)
        val opened = lastOpened(space)
        val openedLabel = if (opened > 0L) {
            "terakhir dibuka ${DashboardLogic.relativeLabel(opened, System.currentTimeMillis())}"
        } else {
            "belum pernah dibuka"
        }
        val dot = when (loginState(space)) {
            LoginState.LOGGED_IN -> "🟢"
            LoginState.LOGGED_OUT -> "⚪"
            LoginState.UNKNOWN -> "◌"
        }
        // v0.18.3: dua baris pendek supaya tidak terpotong di tengah
        // kata ("terakhi…"): baris 1 status+slot+label, baris 2
        // terakhir dibuka + kuota.
        val labelPart = if (space.label.isNotEmpty()) " • ${space.label}" else ""
        holder.status.text =
            "$dot ${LoginStatus.label(loginState(space))} • Slot ${space.slot}$labelPart"
        val badge = BadgeLogic.label(unread(space))
        holder.url.text = openedLabel.replaceFirstChar { it.uppercase() } +
            " • " + QuotaLogic.label(quota(space)) +
            (if (badge.isNotEmpty()) "  $badge" else "")
        val history = quotaHistory(space)
        holder.sparkline.points = history
        holder.sparkline.lineColor = space.color
        holder.sparkline.visibility =
            if (history.size >= 2) View.VISIBLE else View.GONE
        holder.status.setTextColor(mutedColor)
        holder.url.setTextColor(mutedColor)
        holder.chevron.setTextColor(mutedColor)
        holder.drag.setTextColor(mutedColor)
        // v0.16.9: tahan di mana pun pada kartu harus memunculkan menu.
        // Listener dipasang di kartu DAN view anak non-pegangan, supaya
        // sentuhan yang mendarat di avatar/nama/status tidak hilang.
        // Pegangan ≡ dikecualikan: itu khusus geser urutan.
        val click = View.OnClickListener { onOpen(space) }
        val longClick = View.OnLongClickListener { onLongPress(space); true }
        listOf<View>(
            holder.itemView, holder.avatar, holder.icon, holder.name,
            holder.status, holder.url, holder.chevron, holder.sparkline,
        ).forEach { v ->
            v.setOnClickListener(click)
            v.setOnLongClickListener(longClick)
            v.isLongClickable = true
        }
        holder.drag.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                onDragStart?.invoke(holder)
            }
            false
        }
    }

    override fun getItemCount(): Int = spaces.size

    fun update(newSpaces: List<Space>) {
        spaces = newSpaces
        notifyDataSetChanged()
    }

    fun current(): List<Space> = spaces

    /** Geser satu kartu saat drag — tanpa menggambar ulang semua. */
    fun moveItem(from: Int, to: Int, newOrder: List<Space>) {
        spaces = newOrder
        notifyItemMoved(from, to)
    }
}
