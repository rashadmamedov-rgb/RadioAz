package com.radioaz.app

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView

class StationAdapter(
    private val stations: List<Station>,
    private val onSelect: (Int) -> Unit
) : RecyclerView.Adapter<StationAdapter.VH>() {

    var activeIndex: Int = 0
        set(value) {
            val old = field
            field = value
            notifyItemChanged(old)
            notifyItemChanged(value)
        }

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val card: MaterialCardView = view.findViewById(R.id.stationCard)
        val badgeText: TextView = view.findViewById(R.id.stationBadgeText)
        val nameText: TextView = view.findViewById(R.id.stationName)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_station, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val station = stations[position]
        holder.nameText.text = station.name
        holder.badgeText.text = station.name.replace(" FM", "").trim()

        val bg = GradientDrawable().apply {
            cornerRadius = 24f
            setColor(Color.parseColor(station.colorHex))
        }
        holder.badgeText.background = bg

        val isSelected = position == activeIndex
        val strokeColor = if (isSelected) {
            ContextCompat.getColor(holder.itemView.context, R.color.accent_blue)
        } else {
            Color.TRANSPARENT
        }
        holder.card.strokeColor = strokeColor
        holder.card.strokeWidth = if (isSelected) 6 else 0

        holder.itemView.setOnClickListener {
            onSelect(position)
        }
    }

    override fun getItemCount(): Int = stations.size
}
