package com.radioaz.app

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView
import java.util.Collections
import kotlin.math.roundToInt

class StationAdapter(
    private var stations: MutableList<Station>,
    private val isGridMode: Boolean = false,
    private val onSelect: (Int) -> Unit,
    private val onOrderChanged: ((List<Station>) -> Unit)? = null
) : RecyclerView.Adapter<StationAdapter.VH>() {

    var activeIndex: Int = 0
        set(value) {
            val old = field
            field = value
            if (old in stations.indices) notifyItemChanged(old)
            if (value in stations.indices) notifyItemChanged(value)
        }

    var activeStationId: String? = null
        set(value) {
            if (field == value) return
            field = value
            notifyDataSetChanged()
        }

    var isPlaying: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (!isGridMode && activeIndex in stations.indices) {
                notifyItemChanged(activeIndex)
            } else if (isGridMode) {
                notifyDataSetChanged()
            }
        }

    fun updateStations(newStations: List<Station>) {
        stations = newStations.toMutableList()
        notifyDataSetChanged()
    }

    fun moveItem(fromPosition: Int, toPosition: Int) {
        if (fromPosition !in stations.indices || toPosition !in stations.indices) return
        if (fromPosition < toPosition) {
            for (i in fromPosition until toPosition) {
                Collections.swap(stations, i, i + 1)
            }
        } else {
            for (i in fromPosition downTo toPosition + 1) {
                Collections.swap(stations, i, i - 1)
            }
        }
        notifyItemMoved(fromPosition, toPosition)
        onOrderChanged?.invoke(stations.toList())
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
        val d = parent.resources.displayMetrics.density
        if (isGridMode) {
            val padH = (6 * d).roundToInt()
            val padV = (5 * d).roundToInt()
            v.layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(padH, padV, padH, padV)
            }
            (v as? ViewGroup)?.apply {
                clipChildren = false
                clipToPadding = false
            }
        } else {
            val isTabletOrCar = parent.resources.configuration.screenWidthDp >= 600
            val tileSize = if (isTabletOrCar) (68 * d).roundToInt() else (74 * d).roundToInt()
            v.findViewById<View>(R.id.stationTileBg)?.layoutParams?.let { bgLp ->
                bgLp.width = tileSize
                bgLp.height = tileSize
                v.findViewById<View>(R.id.stationTileBg)?.layoutParams = bgLp
            }
            v.findViewById<TextView>(R.id.stationName)?.apply {
                textSize = if (isTabletOrCar) 11.5f else 12f
                includeFontPadding = true
            }
        }
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val station = stations[position]
        val d = holder.itemView.resources.displayMetrics.density
        val isSelected = if (isGridMode) {
            activeStationId != null && station.id == activeStationId
        } else {
            position == activeIndex
        }
        val accentColor = station.accentColorInt()
        val highlightBorderColor = ColorUtils.blendARGB(accentColor, Color.WHITE, 0.45f)

        holder.nameText.text = station.name
        holder.card.strokeColor = if (isSelected) highlightBorderColor else Color.TRANSPARENT
        holder.card.strokeWidth = if (isSelected) (3.5f * d).roundToInt().coerceAtLeast(3) else 0
        holder.card.scaleX = if (isSelected && isGridMode) 1.03f else 1.0f
        holder.card.scaleY = if (isSelected && isGridMode) 1.03f else 1.0f

        holder.miniWave.visibility = if (isSelected) View.VISIBLE else View.GONE
        holder.miniWave.setAnimating(isSelected && isPlaying)

        val bg = GradientDrawable().apply {
            cornerRadius = 28f
            setColor(accentColor)
            if (isSelected) {
                setStroke((2f * d).roundToInt().coerceAtLeast(2), Color.WHITE)
            }
        }
        holder.tileBg.background = bg

        val tagKey = "${station.id}_${station.logoUrl}_${station.name}"
        holder.ivLogo.tag = tagKey
        holder.ivLogo.visibility = View.GONE
        holder.tvMark.visibility = View.VISIBLE
        holder.tvMark.text = station.displayMark()
        holder.tvFm.visibility = if (station.isFrequencyMark()) View.VISIBLE else View.GONE

        LogoLoader.load(holder.itemView.context, station) { bmp ->
            if (holder.ivLogo.tag == tagKey && bmp != null) {
                holder.ivLogo.setImageBitmap(bmp)
                holder.ivLogo.visibility = View.VISIBLE
                holder.tvMark.visibility = View.GONE
                holder.tvFm.visibility = View.GONE
            }
        }

        holder.itemView.setOnClickListener {
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION) {
                onSelect(pos)
            }
        }
    }

    override fun getItemCount(): Int = stations.size
}
