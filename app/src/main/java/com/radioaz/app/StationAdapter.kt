package com.radioaz.app

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView

class StationAdapter(
    private var stations: List<Station>,
    private val onSelect: (Int) -> Unit
) : RecyclerView.Adapter<StationAdapter.VH>() {

    var activeIndex: Int = 0
        set(value) {
            val old = field
            field = value
            notifyItemChanged(old)
            notifyItemChanged(value)
        }

    var isPlaying: Boolean = false
        set(value) {
            field = value
            notifyItemChanged(activeIndex)
        }

    fun updateStations(newStations: List<Station>) {
        stations = newStations
        notifyDataSetChanged()
    }

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val card: MaterialCardView = view.findViewById(R.id.stationCard)
        val ivLogo: ImageView = view.findViewById(R.id.ivStationLogo)
        val waveFallback: AzWaveView = view.findViewById(R.id.waveStationFallback)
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

        val isSelected = position == activeIndex
        val strokeColor = if (isSelected) {
            ContextCompat.getColor(holder.itemView.context, R.color.accent_blue)
        } else {
            Color.TRANSPARENT
        }
        holder.card.strokeColor = strokeColor
        holder.card.strokeWidth = if (isSelected) 6 else 0

        holder.ivLogo.tag = station.id
        holder.ivLogo.visibility = View.GONE
        holder.waveFallback.visibility = View.VISIBLE
        holder.waveFallback.setAnimating(isSelected && isPlaying)

        LogoLoader.load(holder.itemView.context, station) { bmp ->
            if (holder.ivLogo.tag == station.id && bmp != null) {
                holder.ivLogo.setImageBitmap(bmp)
                holder.ivLogo.visibility = View.VISIBLE
                holder.waveFallback.visibility = View.GONE
                holder.waveFallback.setAnimating(false)
            }
        }

        holder.itemView.setOnClickListener {
            onSelect(position)
        }
    }

    override fun getItemCount(): Int = stations.size
}
