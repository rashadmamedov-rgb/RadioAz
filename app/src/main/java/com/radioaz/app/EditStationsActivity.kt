package com.radioaz.app

import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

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
                "Sıranı dəyişmək üçün sürüşdürün və ya oxları basın, ★ seçilmişdir, ✎ səs və ayarlar",
                "Перетаскивайте или жмите стрелки для порядка, ★ — избранное, ✎ — громкость и настройки",
                "Drag or tap arrows to reorder, ★ — favorite, ✎ — volume & settings"
            )
        )

        val closeId = findId("btnCloseEdit")
        if (closeId != 0) {
            findViewById<TextView>(closeId)?.apply {
                text = tr("Bağla", "Закрыть", "Close")
                setOnClickListener { finish() }
            }
        }

        stations = StationRepository.loadAllStations(this).toMutableList()

        val rvId = findId("rvEditStations")
        if (rvId != 0) {
            findViewById<RecyclerView>(rvId)?.let { rv ->
                rv.layoutManager = LinearLayoutManager(this)
                rv.setHasFixedSize(false)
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
                        if (from != RecyclerView.NO_POSITION && to != RecyclerView.NO_POSITION && from != to) {
                            moveStation(from, to)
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

    private fun moveStation(from: Int, to: Int) {
        if (from !in stations.indices || to !in stations.indices || from == to) return
        val item = stations.removeAt(from)
        stations.add(to, item)
        adapter.notifyItemMoved(from, to)
        val start = minOf(from, to)
        val count = kotlin.math.abs(from - to) + 1
        adapter.notifyItemRangeChanged(start, count)
        StationRepository.saveStations(this, stations)
        RadioService.reloadPlaylist(this)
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
        val d = resources.displayMetrics.density

        val dialogLayoutId = resources.getIdentifier("dialog_edit_station", "layout", packageName)
        val dialogView: View = if (dialogLayoutId != 0) {
            LayoutInflater.from(this).inflate(dialogLayoutId, null, false)
        } else {
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding((20 * d).toInt(), (12 * d).toInt(), (20 * d).toInt(), (8 * d).toInt())
            }
        }

        fun <T : View> findInDialog(idName: String): T? {
            val id = findId(idName)
            if (id == 0) return null
            @Suppress("UNCHECKED_CAST")
            return dialogView.findViewById<T>(id)
        }

        var etName = findInDialog<EditText>("etStationName")
        var etSubtitle = findInDialog<EditText>("etStationSubtitle")
        var etUrl = findInDialog<EditText>("etStationUrl")
        var etLogoUrl = findInDialog<EditText>("etStationLogoUrl")
        var cbExtra = findInDialog<CheckBox>("cbExtraStation")
        var cbFav = findInDialog<CheckBox>("cbFavStation")
        var tvVol = findInDialog<TextView>("tvStationVolume")
        var sbVol = findInDialog<SeekBar>("sbStationVolume")

        if (dialogView is LinearLayout && dialogLayoutId == 0) {
            etName = EditText(this).apply { setText(station.name) }
            etSubtitle = EditText(this).apply { setText(station.subtitle) }
            etUrl = EditText(this).apply { setText(station.streamUrl) }
            etLogoUrl = EditText(this).apply { setText(station.logoUrl ?: "") }
            cbExtra = CheckBox(this)
            cbFav = CheckBox(this)

            dialogView.addView(etName)
            dialogView.addView(etSubtitle)
            dialogView.addView(etUrl)
            dialogView.addView(etLogoUrl)
            dialogView.addView(cbExtra)
            dialogView.addView(cbFav)
        }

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
            val insertIdx = if (etLogoUrl != null && dialogView.indexOfChild(etLogoUrl) >= 0) {
                (dialogView.indexOfChild(etLogoUrl) + 1).coerceAtMost(dialogView.childCount)
            } else {
                dialogView.childCount
            }
            dialogView.addView(autoBtn, insertIdx)
        }

        cbExtra?.text = tr("Əlavə kanal", "Дополнительный канал", "Extra channel")
        cbExtra?.isChecked = station.isExtra

        cbFav?.text = tr("Seçilmişlərdə", "В избранном", "Favorite")
        cbFav?.isChecked = prefs.isFavorite(station.id)

        val initVol = station.volumePercent.coerceIn(50, 150)

        if (dialogView is LinearLayout && (tvVol == null || sbVol == null)) {
            if (tvVol == null) {
                tvVol = TextView(this).apply {
                    textSize = 14f
                    setPadding(0, (10 * d).toInt(), 0, (4 * d).toInt())
                }
                dialogView.addView(tvVol)
            }
            if (sbVol == null) {
                sbVol = SeekBar(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                }
                dialogView.addView(sbVol)
            }
        }

        tvVol?.visibility = View.VISIBLE
        sbVol?.visibility = View.VISIBLE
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
                val targetPos = stations.indexOfFirst { it.id == station.id }.takeIf { it >= 0 } ?: position
                if (targetPos !in stations.indices) return@setPositiveButton
                val targetStation = stations[targetPos]

                val newName = etName?.text?.toString()?.trim().orEmpty()
                val newUrl = etUrl?.text?.toString()?.trim().orEmpty()
                val newSubtitle = etSubtitle?.text?.toString()?.trim().orEmpty()
                val newLogoUrl = etLogoUrl?.text?.toString()?.trim()?.ifBlank { null }
                val newVol = ((sbVol?.progress ?: (initVol - 50)) + 50).coerceIn(50, 150)

                if (newName.isNotEmpty()) targetStation.name = newName
                if (newUrl.isNotEmpty()) targetStation.streamUrl = newUrl
                targetStation.subtitle = newSubtitle
                targetStation.logoUrl = newLogoUrl
                targetStation.isExtra = cbExtra?.isChecked ?: targetStation.isExtra
                targetStation.volumePercent = newVol

                val isCurrentlyFav = prefs.isFavorite(targetStation.id)
                val targetFav = cbFav?.isChecked ?: isCurrentlyFav
                if (targetFav != isCurrentlyFav) {
                    prefs.toggleFavorite(targetStation.id)
                }

                StationRepository.saveStations(this, stations)
                adapter.notifyItemChanged(targetPos)
                RadioService.reloadPlaylist(this)
                RadioService.refreshAudioLeveling()

                if (targetStation.streamUrl.isNotBlank() && (targetStation.logoUrl.isNullOrBlank() || targetStation.name.isBlank())) {
                    LogoLoader.resolveMetadataFromStream(targetStation.streamUrl) { meta ->
                        if (isFinishing) return@resolveMetadataFromStream
                        var changed = false
                        if (targetStation.name.isBlank() && !meta.stationName.isNullOrBlank()) {
                            targetStation.name = meta.stationName
                            changed = true
                        }
                        if (targetStation.subtitle.isBlank() && !meta.genreOrSubtitle.isNullOrBlank()) {
                            targetStation.subtitle = meta.genreOrSubtitle
                            changed = true
                        }
                        if (targetStation.logoUrl.isNullOrBlank() && !meta.logoUrl.isNullOrBlank()) {
                            targetStation.logoUrl = meta.logoUrl
                            changed = true
                        }
                        if (changed) {
                            StationRepository.saveStations(this@EditStationsActivity, stations)
                            val curIdx = stations.indexOfFirst { it.id == targetStation.id }.takeIf { it >= 0 } ?: targetPos
                            adapter.notifyItemChanged(curIdx)
                            RadioService.reloadPlaylist(this@EditStationsActivity)
                        }
                    }
                }
            }
            .setNegativeButton(tr("Ləğv et", "Отмена", "Cancel"), null)

        builder.setView(dialogView)
        builder.show()
    }

    inner class EditAdapter(private val items: MutableList<Station>) : RecyclerView.Adapter<EditAdapter.VH>() {

        init {
            setHasStableIds(true)
        }

        override fun getItemId(position: Int): Long {
            if (position !in items.indices) return RecyclerView.NO_ID
            return items[position].id.hashCode().toLong()
        }

        inner class VH(view: View) : RecyclerView.ViewHolder(view) {
            val logoBox: FrameLayout? = view.findViewById(findId("editLogoBox"))
            val ivLogo: ImageView? = view.findViewById(findId("ivEditLogo"))
            val tvMark: TextView? = view.findViewById(findId("tvEditMark"))
            val tvName: TextView? = view.findViewById(findId("tvEditName"))
            val tvSubtitle: TextView? = view.findViewById(findId("tvEditSubtitle"))
            val btnFav: TextView? = view.findViewById(findId("btnToggleFav"))
            val btnGroup: TextView? = view.findViewById(findId("btnToggleGroup"))
            val btnEdit: ImageButton? = view.findViewById(findId("btnEditItem"))
            val btnMoveUp: ImageButton? = view.findViewById(findId("btnMoveUp"))
            val btnMoveDown: ImageButton? = view.findViewById(findId("btnMoveDown"))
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
            if (position !in items.indices) return
            val st = items[position]
            val vol = st.volumePercent.coerceIn(50, 150)

            holder.logoBox?.background = GradientDrawable().apply {
                cornerRadius = 12 * resources.displayMetrics.density
                setColor(st.accentColorInt())
            }

            val tagKey = "${st.id}_${st.logoUrl}_${st.name}"
            holder.ivLogo?.tag = tagKey
            holder.ivLogo?.visibility = View.GONE
            holder.tvMark?.visibility = View.VISIBLE
            holder.tvMark?.text = st.displayMark()

            holder.ivLogo?.let { logoView ->
                LogoLoader.load(logoView.context, st) { bmp ->
                    if (logoView.tag == tagKey && bmp != null) {
                        logoView.setImageBitmap(bmp)
                        logoView.visibility = View.VISIBLE
                        holder.tvMark?.visibility = View.GONE
                    }
                }
            }

            holder.tvName?.text = st.name
            val volPrefix = if (vol != 100) "[$vol%] " else ""
            holder.tvSubtitle?.text = if (st.subtitle.isNotBlank()) {
                "$volPrefix${st.subtitle}"
            } else {
                "$volPrefix${st.streamUrl}"
            }

            holder.btnGroup?.text = if (st.isExtra) {
                tr("Əlavə", "Доп.", "Extra")
            } else {
                tr("Əsas", "Осн.", "Main")
            }
            holder.btnGroup?.setOnClickListener {
                val pos = holder.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION && pos in items.indices) {
                    val cur = items[pos]
                    cur.isExtra = !cur.isExtra
                    StationRepository.saveStations(this@EditStationsActivity, items)
                    notifyItemChanged(pos)
                    RadioService.reloadPlaylist(this@EditStationsActivity)
                    val msg = if (cur.isExtra) {
                        tr("Əlavə kanal edildi", "Сделан дополнительным каналом", "Set as extra channel")
                    } else {
                        tr("Əsas kanal edildi", "Сделан основным каналом", "Set as main channel")
                    }
                    Toast.makeText(this@EditStationsActivity, msg, Toast.LENGTH_SHORT).show()
                }
            }

            val fav = prefs.isFavorite(st.id)
            holder.btnFav?.text = if (fav) "★" else "☆"
            val accentId = resources.getIdentifier("accent_blue", "color", packageName)
            val secId = resources.getIdentifier("text_secondary", "color", packageName)
            if (accentId != 0 && secId != 0) {
                holder.btnFav?.setTextColor(
                    ContextCompat.getColor(this@EditStationsActivity, if (fav) accentId else secId)
                )
            }

            holder.btnFav?.setOnClickListener {
                val pos = holder.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION && pos in items.indices) {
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
                if (pos != RecyclerView.NO_POSITION && pos in items.indices) {
                    showEditStationDialog(pos)
                }
            }

            holder.btnMoveUp?.isEnabled = position > 0
            holder.btnMoveUp?.alpha = if (position > 0) 1.0f else 0.35f
            holder.btnMoveUp?.setOnClickListener {
                val pos = holder.bindingAdapterPosition
                if (pos > 0 && pos in items.indices) {
                    moveStation(pos, pos - 1)
                }
            }

            holder.btnMoveDown?.isEnabled = position < items.lastIndex
            holder.btnMoveDown?.alpha = if (position < items.lastIndex) 1.0f else 0.35f
            holder.btnMoveDown?.setOnClickListener {
                val pos = holder.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION && pos < items.lastIndex) {
                    moveStation(pos, pos + 1)
                }
            }
        }

        override fun getItemCount(): Int = items.size
    }
}
