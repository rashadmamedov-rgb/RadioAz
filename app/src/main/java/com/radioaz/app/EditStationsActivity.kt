package com.radioaz.app

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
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

    private fun findId(name: String): Int = resources.getIdentifier(name, "id", packageName)

    private fun findDrawableId(name: String): Int = resources.getIdentifier(name, "drawable", packageName)

    private fun setTextIfPresent(idName: String, text: String) {
        val id = findId(idName)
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

        val layoutId = resources.getIdentifier("activity_edit_stations", "layout", packageName)
        if (layoutId != 0) {
            setContentView(layoutId)
        }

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

        val closeId = findId("btnCloseEdit")
        if (closeId != 0) {
            findViewById<TextView>(closeId)?.apply {
                text = tr("Bağla", "Закрыть", "Close")
                setOnClickListener { finish() }
            }
        }

        stations = StationRepository.loadAllStations(this)

        val rvId = findId("rvEditStations")
        if (rvId != 0) {
            findViewById<RecyclerView>(rvId)?.let { rv ->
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
        }
    }

    private fun autofillFromStreamUrl(
        url: String,
        etName: EditText?,
        etSubtitle: EditText?,
        etLogoUrl: EditText?,
        showFeedback: Boolean
    ) {
        if (url.isBlank()) {
            if (showFeedback) {
                Toast.makeText(
                    this,
                    tr("Əvvəlcə yayım keçidini daxil edin", "Сначала укажите ссылку на поток", "Enter a stream URL first"),
                    Toast.LENGTH_SHORT
                ).show()
            }
            return
        }

        if (showFeedback) {
            Toast.makeText(
                this,
                tr("Keçiddən məlumat oxunur...", "Читаем данные по ссылке...", "Fetching info from URL..."),
                Toast.LENGTH_SHORT
            ).show()
        }

        LogoLoader.resolveMetadataFromStream(url) { meta ->
            if (isFinishing) return@resolveMetadataFromStream
            var updatedAny = false

            if (!meta.stationName.isNullOrBlank() && etName != null && etName.text.isNullOrBlank()) {
                etName.setText(meta.stationName)
                updatedAny = true
            }
            if (!meta.genreOrSubtitle.isNullOrBlank() && etSubtitle != null && etSubtitle.text.isNullOrBlank()) {
                etSubtitle.setText(meta.genreOrSubtitle)
                updatedAny = true
            }
            if (!meta.logoUrl.isNullOrBlank() && etLogoUrl != null && etLogoUrl.text.isNullOrBlank()) {
                etLogoUrl.setText(meta.logoUrl)
                updatedAny = true
            }

            if (showFeedback) {
                val msg = if (updatedAny) {
                    tr("Məlumat və loqo tapıldı", "Данные и логотип подставлены", "Metadata and logo filled")
                } else {
                    tr("Yeni məlumat tapılmadı", "Дополнительные данные не найдены", "No extra metadata found")
                }
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun showEditStationDialog(position: Int) {
        if (position !in stations.indices) return
        val station = stations[position]

        val dialogLayoutId = resources.getIdentifier("dialog_edit_station", "layout", packageName)
        val dialogView: View = if (dialogLayoutId != 0) {
            LayoutInflater.from(this).inflate(dialogLayoutId, null, false)
        } else {
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(40, 24, 40, 12)
            }
        }

        fun <T : View> findInDialog(idName: String): T? {
            val id = findId(idName)
            if (id == 0) return null
            @Suppress("UNCHECKED_CAST")
            return dialogView.findViewById<T>(id)
        }

        val etName = findInDialog<EditText>("etStationName")
        val etSubtitle = findInDialog<EditText>("etStationSubtitle")
        val etUrl = findInDialog<EditText>("etStationUrl")
        val etLogoUrl = findInDialog<EditText>("etStationLogoUrl")
        val cbExtra = findInDialog<CheckBox>("cbExtraStation")
        val cbFav = findInDialog<CheckBox>("cbFavStation")
        val tvVol = findInDialog<TextView>("tvStationVolume")
        val sbVol = findInDialog<SeekBar>("sbStationVolume")

        etName?.hint = tr("Kanalın adı", "Название станции", "Station name")
        etSubtitle?.hint = tr("Alt başlıq", "Подпись", "Subtitle")
        etUrl?.hint = tr("Yayım keçidi", "Ссылка на поток", "Stream URL")
        etLogoUrl?.hint = tr("Loqo keçidi", "Ссылка на логотип", "Logo URL")

        etName?.setText(station.name)
        etSubtitle?.setText(station.subtitle)
        etUrl?.setText(station.streamUrl)
        etLogoUrl?.setText(station.logoUrl ?: "")

        if (dialogView is LinearLayout) {
            val autoBtn = Button(this).apply {
                text = tr("Keçiddən avtomatik doldur", "Автозаполнить по ссылке", "Auto-fill from URL")
                isAllCaps = false
                setOnClickListener {
                    val curUrl = etUrl?.text?.toString()?.trim().orEmpty()
                    autofillFromStreamUrl(curUrl, etName, etSubtitle, etLogoUrl, showFeedback = true)
                }
            }
            val insertIdx = if (etLogoUrl != null) {
                (dialogView.indexOfChild(etLogoUrl) + 1).coerceAtMost(dialogView.childCount)
            } else {
                0
            }
            dialogView.addView(autoBtn, insertIdx)
        }

        cbExtra?.text = tr("Əlavə kanal", "Дополнительный канал", "Extra channel")
        cbExtra?.isChecked = station.isExtra

        cbFav?.text = tr("Seçilmişlərdə", "В избранном", "Favorite")
        cbFav?.isChecked = prefs.isFavorite(station.id)

        val initVol = station.volumePercent.coerceIn(50, 150)
        tvVol?.text = tr(
            "Kanalın səsi: $initVol%",
            "Громкость канала: $initVol%",
            "Channel volume: $initVol%"
        )
        sbVol?.max = 100
        sbVol?.progress = initVol - 50
        sbVol?.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                val pct = p + 50
                tvVol?.text = tr(
                    "Kanalın səsi: $pct%",
                    "Громкость канала: $pct%",
                    "Channel volume: $pct%"
                )
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })

        val builder = AlertDialog.Builder(this)
            .setTitle(tr("Kanalı dəyişdir", "Изменить станцию", "Edit Station"))
            .setPositiveButton(tr("Yadda saxla", "Сохранить", "Save")) { _, _ ->
                val newName = etName?.text?.toString()?.trim().orEmpty()
                val newUrl = etUrl?.text?.toString()?.trim().orEmpty()
                val newSubtitle = etSubtitle?.text?.toString()?.trim().orEmpty()
                val newLogoUrl = etLogoUrl?.text?.toString()?.trim()?.ifBlank { null }
                val newVol = ((sbVol?.progress ?: (initVol - 50)) + 50).coerceIn(50, 150)

                if (newName.isNotEmpty()) station.name = newName
                if (newUrl.isNotEmpty()) station.streamUrl = newUrl
                station.subtitle = newSubtitle
                station.logoUrl = newLogoUrl
                station.isExtra = cbExtra?.isChecked ?: station.isExtra
                station.volumePercent = newVol

                val isCurrentlyFav = prefs.isFavorite(station.id)
                val targetFav = cbFav?.isChecked ?: isCurrentlyFav
                if (targetFav != isCurrentlyFav) {
                    prefs.toggleFavorite(station.id)
                }

                if (station.streamUrl.isNotBlank() && (station.logoUrl.isNullOrBlank() || station.name.isBlank())) {
                    LogoLoader.resolveMetadataFromStream(station.streamUrl) { meta ->
                        var changed = false
                        if (station.name.isBlank() && !meta.stationName.isNullOrBlank()) {
                            station.name = meta.stationName
                            changed = true
                        }
                        if (station.subtitle.isBlank() && !meta.genreOrSubtitle.isNullOrBlank()) {
                            station.subtitle = meta.genreOrSubtitle
                            changed = true
                        }
                        if (station.logoUrl.isNullOrBlank() && !meta.logoUrl.isNullOrBlank()) {
                            station.logoUrl = meta.logoUrl
                            changed = true
                        }
                        if (changed) {
                            StationRepository.saveStations(this@EditStationsActivity, stations)
                            adapter.notifyItemChanged(position)
                            RadioService.reloadPlaylist(this@EditStationsActivity)
                        }
                    }
                }

                StationRepository.saveStations(this, stations)
                adapter.notifyItemChanged(position)
                RadioService.reloadPlaylist(this)
                RadioService.refreshAudioLeveling()
            }
            .setNegativeButton(tr("Ləğv et", "Отмена", "Cancel"), null)

        if (dialogLayoutId != 0) {
            builder.setView(dialogView)
        }
        builder.show()
    }

    inner class EditAdapter(private val items: List<Station>) : RecyclerView.Adapter<EditAdapter.VH>() {

        inner class VH(view: View) : RecyclerView.ViewHolder(view) {
            val tvName: TextView? = view.findViewById(findId("tvEditStationName"))
            val tvGroup: TextView? = view.findViewById(findId("tvEditStationGroup"))
            val btnFav: ImageButton? = view.findViewById(findId("btnEditFav"))
            val btnEdit: ImageButton? = view.findViewById(findId("btnEditItem"))
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val itemLayoutId = resources.getIdentifier("item_edit_station", "layout", packageName)
            val v = if (itemLayoutId != 0) {
                LayoutInflater.from(parent.context).inflate(itemLayoutId, parent, false)
            } else {
                LinearLayout(parent.context)
            }
            return VH(v)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val st = items[position]
            holder.tvName?.text = st.name
            holder.tvGroup?.text = if (st.isExtra) {
                tr("Əlavə", "Доп.", "Extra")
            } else {
                tr("Əsas", "Осн.", "Main")
            }

            val fav = prefs.isFavorite(st.id)
            val starFilledId = findDrawableId("ic_star_filled")
            val starOutlineId = findDrawableId("ic_star_outline")
            if (fav && starFilledId != 0) {
                holder.btnFav?.setImageResource(starFilledId)
            } else if (!fav && starOutlineId != 0) {
                holder.btnFav?.setImageResource(starOutlineId)
            } else {
                holder.btnFav?.contentDescription = if (fav) "★" else "☆"
            }

            holder.btnFav?.setOnClickListener {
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

            holder.btnEdit?.setOnClickListener {
                val pos = holder.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) {
                    showEditStationDialog(pos)
                }
            }
        }

        override fun getItemCount(): Int = items.size
    }
}
