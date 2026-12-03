package com.dorry.multimuse

import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.dorry.multimuse.data.Space

class SpaceAdapter(
    private var spaces: List<Space>,
    private val onOpen: (Space) -> Unit,
    private val onLongPress: (Space) -> Unit,
) : RecyclerView.Adapter<SpaceAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val icon: TextView = view.findViewById(R.id.space_icon)
        val name: TextView = view.findViewById(R.id.space_name)
        val url: TextView = view.findViewById(R.id.space_url)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_space, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val space = spaces[position]
        holder.icon.text = space.icon.ifEmpty { "M" }
        holder.icon.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(space.color)
        }
        holder.name.text = space.name
        holder.url.text = space.homeUrl
        holder.itemView.setOnClickListener { onOpen(space) }
        holder.itemView.setOnLongClickListener { onLongPress(space); true }
    }

    override fun getItemCount(): Int = spaces.size

    fun update(newSpaces: List<Space>) {
        spaces = newSpaces
        notifyDataSetChanged()
    }
}
