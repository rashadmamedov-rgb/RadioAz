package com.radioaz.app

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageButton
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.Collections

class EditStationsActivity : AppCompatActivity() {

    private lateinit var prefs: Prefs
    private lateinit var stations: MutableList<Station>
    private lateinit var adapter: EditAdapter

    private fun tr(az: String, ru: String, en: String): String {
        return when (prefs.languageCode) {
            "az" -> az
            "en" -> en
            else -> ru
        }
    }

    private fun setTextIfPresent(idName: String, text: String) {
        val id = resources.getIdentifier(idName, "id", packageName)
        if (id != 0) {
            findViewById<View>(id)?.let { v ->
                if (v is TextView) {
                    v.text = text
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = Prefs(this)
        prefs.applyLanguage()
        prefs.applyTheme()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_edit_stations)

        setTextIfPresent(
            "tvEditStationsTitle",
            tr("Kanalları dəyişdir", "Редактирование каналов", "Edit Stations")
        )
        setTextIfPresent(
            "tvEditStationsHint",
            tr(
                "Sıranı dəyişmək üçün sürüşdürün, ★ seçilmişdir, ✎ redaktədir",
                "Перетаскивайте для сортировки, ★ — избранное, ✎ — редактировать",
                "Drag to reorder, ★ — favorite, ✎ — edit"
            )
        )

        val btnClose = findViewById<TextView>(R.id.btnCloseEdit)
        btnClose.text = tr("Bağla", "Закрыть", "Close")
        btnClose.setOnClickListener { finish() }

        stations = StationRepository.loadAllStations(this)

        val rv = findViewById<RecyclerView>(R.id.rvEditStations)
        rv.layoutManager = LinearLayoutManager(this)
        adapter = EditAdapter(stations)
        rv.adapter = adapter

        val touchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN,
            0
        ) {
            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                val from = viewHolder.bindingAdapterPosition
                val to = target.bindingAdapterPosition
                if (from != RecyclerView.NO_POSITION && to != RecyclerView.NO_POSITION) {
                    Collections.swap(stations, from, to)
                    adapter.notifyItemMoved(from, to)
                    StationRepository.saveStations(this@EditStationsActivity, stations)
                    RadioService.reloadPlaylist(this@EditStationsActivity)
                    return true
                }
                return false
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}
        })
        touchHelper.attachToRecyclerView(rv)
    }

    private fun showEditStationDialog(position: Int) {
        if (position !in stations.indices) return
        val station = stations[position]

        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_edit_station, null, false)
        val etName = dialogView.findViewById<EditText>(R.id.etStationName)
        val etSubtitle = dialogView.findViewById<EditText>(R.id.etStationSubtitle)
        val etUrl = dialogView.findViewById<EditText>(R.id.etStationUrl)
        val etLogoUrl = dialogView.findViewById<EditText>(R.id.etStationLogoUrl)
        val cbExtra = dialogView.findViewById<CheckBox>(R.id.cbExtraStation)
        val cbFav = dialogView.findViewById<CheckBox>(R.id.cbFavStation)
        val tvVol = dialogView.findViewById<TextView>(R.id.tvStationVolume)
        val sbVol = dialogView.findViewById<SeekBar>(R.id.sbStationVolume)

        // Локализация подписей полей внутри диалога, если они присутствуют в макете
        fun setHintOrText(idName: String, text: String) {
            val resId = resources.getIdentifier(idName, "id", packageName)
            if (resId != 0) {
                dialogView.findViewById<View>(resId)?.let { v ->
                    when (v) {
                        is EditText -> v.hint = text
                        is TextView -> v.text = text
                    }
                }
            }
        }

        setHintOrText("tvLabelStationName", tr("Kanalın adı", "Название станции", "Station name"))
        setHintOrText("tvLabelStationSubtitle", tr("Alt başlıq", "Подпись", "Subtitle"))
        setHintOrText("tvLabelStationUrl", tr("Yayım keçidi", "Ссылка на поток", "Stream URL"))
        setHintOrText("tvLabelStationLogoUrl", tr("Loqo keçidi", "Ссылка на логотип", "Logo URL"))

        etName.hint = tr("Kanalın adı", "Название станции", "Station name")
        etSubtitle.hint = tr("Alt başlıq", "Подпись", "Subtitle")
        etUrl.hint = tr("Yayım keçidi", "Ссылка на поток", "Stream URL")
        etLogoUrl.hint = tr("Loqo keçidi", "Ссылка на логотип", "Logo URL")

        etName.setText(station.name)
        etSubtitle.setText(station.subtitle)
        etUrl.setText(station.streamUrl)
        etLogoUrl.setText(station.logoUrl ?: "")
        cbExtra.text = tr("Əlavə kanal", "Дополнительный канал", "Extra channel")
        cbExtra.isChecked = station.isExtra
        cbFav.text = tr("Seçilmişlərdə", "В избранном", "Favorite")
        cbFav.isChecked = prefs.isFavorite(station.id)

        val initVol = station.volumePercent.coerceIn(50, 150)
        tvVol.text = tr(
            "Kanalın səsi: $initVol%",
            "Громкость канала: $initVol%",
            "Channel volume: $initVol%"
        )
        sbVol.max = 100
        sbVol.progress = initVol - 50
        sbVol.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                val pct = p + 50
                tvVol.text = tr(
                    "Kanalın səsi: $pct%",
                    "Громкость канала: $pct%",
                    "Channel volume: $pct%"
                )
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })

        AlertDialog.Builder(this)
            .setTitle(tr("Kanalı dəyişdir", "Изменить станцию", "Edit Station"))
            .setView(dialogView)
            .setPositiveButton(tr("Yadda saxla", "Сохранить", "Save")) { _, _ ->
                val newName = etName.text.toString().trim()
                val newUrl = etUrl.text.toString().trim()
                val newSubtitle = etSubtitle.text.toString().trim()
                val newLogoUrl = etLogoUrl.text.toString().trim().ifBlank { null }
                val newVol = (sbVol.progress + 50).coerceIn(50, 150)

                if (newName.isNotEmpty()) station.name = newName
                if (newUrl.isNotEmpty()) station.streamUrl = newUrl
                station.subtitle = newSubtitle
                station.logoUrl = newLogoUrl
                station.isExtra = cbExtra.isChecked
                station.volumePercent = newVol

                val isCurrentlyFav = prefs.isFavorite(station.id)
                if (cbFav.isChecked != isCurrentlyFav) {
                    prefs.toggleFavorite(station.id)
                }

                StationRepository.saveStations(this, stations)
                adapter.notifyItemChanged(position)
                RadioService.reloadPlaylist(this)
                RadioService.refreshAudioLeveling()
            }
            .setNegativeButton(tr("Ləğv et", "Отмена", "Cancel"), null)
            .show()
    }

    inner class EditAdapter(private val items: List<Station>) : RecyclerView.Adapter<EditAdapter.VH>() {

        inner class VH(view: View) : RecyclerView.ViewHolder(view) {
            val tvName: TextView = view.findViewById(R.id.tvEditStationName)
            val tvGroup: TextView = view.findViewById(R.id.tvEditStationGroup)
            val btnFav: ImageButton = view.findViewById(R.id.btnEditFav)
            val btnEdit: ImageButton = view.findViewById(R.id.btnEditItem)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_edit_station, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val st = items[position]
            holder.tvName.text = st.name
            holder.tvGroup.text = if (st.isExtra) {
                tr("Əlavə", "Доп.", "Extra")
            } else {
                tr("Əsas", "Осн.", "Main")
            }

            val fav = prefs.isFavorite(st.id)
            holder.btnFav.setImageResource(if (fav) R.drawable.ic_star_filled else R.drawable.ic_star_outline)
            holder.btnFav.setOnClickListener {
                val pos = holder.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) {
                    val cur = items[pos]
                    val nowFav = prefs.toggleFavorite(cur.id)
                    notifyItemChanged(pos)
                    val msg = if (nowFav) {
                        tr("Seçilmişlərə əlavə edildi", "Добавлено в избранное", "Added to favorites")
                    } else {
                        tr("Seçilmişlərdən çıxarıldı", "Убрано из избранного", "Removed from favorites")
                    }
                    Toast.makeText(this@EditStationsActivity, msg, Toast.LENGTH_SHORT).show()
                }
            }

            holder.btnEdit.setOnClickListener {
                val pos = holder.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) {
                    showEditStationDialog(pos)
                }
            }
        }

        override fun getItemCount(): Int = items.size
    }
}
