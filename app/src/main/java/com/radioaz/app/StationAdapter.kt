package com.radioaz.app

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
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
            if (old in stations.indices) notifyItemChanged(old)
            if (value in stations.indices) notifyItemChanged(value)
        }

    var isPlaying: Boolean = false
        set(value) {
            field = value
            if (activeIndex in stations.indices) notifyItemChanged(activeIndex)
        }

    fun updateStations(newStations: List<Station>) {
        stations = newStations
        notifyDataSetChanged()
    }

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val card: MaterialCardView = view.findViewById(R.id.stationCard)
        val tileBg: View = view.findViewById(R.id.stationTileBg)
        val ivLogo: ImageView = view.findViewById(R.id.ivStationLogo)
        val tvMark: TextView = view.findViewById(R.id.tvStationMark)
        val tvFm: TextView = view.findViewById(R.id.tvStationFm)
        val miniWave: AzWaveView = view.findViewById(R.id.miniStationWave)
        val nameText: TextView = view.findViewById(R.id.stationName)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_station, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val station = stations[position]
        val isSelected = position == activeIndex
        val accentColor = station.accentColorInt()

        holder.nameText.text = station.name
        holder.card.strokeColor = if (isSelected) accentColor else Color.TRANSPARENT
        holder.card.strokeWidth = if (isSelected) 6 else 0

        holder.miniWave.visibility = if (isSelected) View.VISIBLE else View.GONE
        holder.miniWave.setAnimating(isSelected && isPlaying)

        val bg = GradientDrawable().apply {
            cornerRadius = 28f
            setColor(accentColor)
        }
        holder.tileBg.background = bg

        holder.ivLogo.tag = station.id
        holder.ivLogo.visibility = View.GONE
        holder.tvMark.visibility = View.VISIBLE
        holder.tvMark.text = station.displayMark()
        holder.tvFm.visibility = if (station.isFrequencyMark()) View.VISIBLE else View.GONE

        LogoLoader.load(holder.itemView.context, station) { bmp ->
            if (holder.ivLogo.tag == station.id && bmp != null) {
                holder.ivLogo.setImageBitmap(bmp)
                holder.ivLogo.visibility = View.VISIBLE
                holder.tvMark.visibility = View.GONE
                holder.tvFm.visibility = View.GONE
            }
        }

        holder.itemView.setOnClickListener {
            onSelect(position)
        }
    }

    override fun getItemCount(): Int = stations.size
}
