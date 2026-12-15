package com.dorry.multimuse

import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.dorry.multimuse.data.Space

/**
 * Kartu dashboard elegan v0.14: sudut membulat, bayangan lembut
 * (elevation), ikon slot, status jujur (pernah dibuka / belum — BUKAN
 * klaim login), dan terakhir dibuka.
 */
class SpaceAdapter(
    private var spaces: List<Space>,
    private val onOpen: (Space) -> Unit,
    private val onLongPress: (Space) -> Unit,
) : RecyclerView.Adapter<SpaceAdapter.ViewHolder>() {

    /** Warna kartu mengikuti tema dashboard; diatur MainActivity. */
    var cardColor: Int = 0xFFFFFFFF.toInt()
    var titleColor: Int = 0xFF241722.toInt()
    var mutedColor: Int = 0xFF7A6472.toInt()
    var lastOpened: (Space) -> Long = { 0L }

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val icon: TextView = view.findViewById(R.id.space_icon)
        val name: TextView = view.findViewById(R.id.space_name)
        val status: TextView = view.findViewById(R.id.space_status)
        val url: TextView = view.findViewById(R.id.space_url)
        val chevron: TextView = view.findViewById(R.id.space_chevron)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_space, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val space = spaces[position]
        val density = holder.itemView.resources.displayMetrics.density
        holder.itemView.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 22f * density
            setColor(cardColor)
        }
        holder.icon.text = space.icon.ifEmpty { "M" }
        holder.icon.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(space.color)
        }
        holder.name.text = space.name
        holder.name.setTextColor(titleColor)
        val opened = lastOpened(space)
        holder.status.text = if (opened > 0L) {
            "Slot ${space.slot} • Terakhir dibuka ${DashboardLogic.relativeLabel(opened, System.currentTimeMillis())}"
        } else {
            "Slot ${space.slot} • Belum pernah dibuka"
        }
        holder.url.text = space.homeUrl
        holder.url.setTextColor(mutedColor)
        holder.chevron.setTextColor(mutedColor)
        holder.itemView.setOnClickListener { onOpen(space) }
        holder.itemView.setOnLongClickListener { onLongPress(space); true }
    }

    override fun getItemCount(): Int = spaces.size

    fun update(newSpaces: List<Space>) {
        spaces = newSpaces
        notifyDataSetChanged()
    }
}
