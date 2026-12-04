package com.radioaz.app

import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.Collections

class EditStationsActivity : AppCompatActivity() {

    private lateinit var prefs: Prefs
    private lateinit var stations: MutableList<Station>
    private lateinit var adapter: EditAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = Prefs(this)
        prefs.applyLanguage()
        prefs.applyTheme()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_edit_stations)

        stations = StationRepository.loadAllStations(this)

        val btnClose = findViewById<TextView>(R.id.btnCloseEdit)
        val rv = findViewById<RecyclerView>(R.id.rvEditStations)

        adapter = EditAdapter(
            prefs = prefs,
            stations = stations,
            onMoveUp = { pos ->
                if (pos > 0) {
                    Collections.swap(stations, pos, pos - 1)
                    adapter.notifyItemMoved(pos, pos - 1)
                    saveChanges()
                }
            },
            onMoveDown = { pos ->
                if (pos < stations.size - 1) {
                    Collections.swap(stations, pos, pos + 1)
                    adapter.notifyItemMoved(pos, pos + 1)
                    saveChanges()
                }
            },
            onToggleFav = { pos ->
                val st = stations[pos]
                val added = prefs.toggleFavorite(st.id)
                adapter.notifyItemChanged(pos)
                val msg = if (added) "Добавлено в избранное: ${st.name}" else "Убрано из избранного: ${st.name}"
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                RadioService.reloadPlaylist(this)
            },
            onToggleGroup = { pos ->
                val st = stations[pos]
                st.isExtra = !st.isExtra
                adapter.notifyItemChanged(pos)
                saveChanges()
                val msg = if (st.isExtra) "${st.name} → Дополнительные" else "${st.name} → Основные"
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            },
            onEdit = { pos ->
                showEditDialog(pos)
            }
        )

        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = adapter

        btnClose.setOnClickListener { finish() }
    }

    private fun saveChanges() {
        StationRepository.saveStations(this, stations)
        RadioService.reloadPlaylist(this)
    }

    private fun showEditDialog(position: Int) {
        val st = stations[position]
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 16)
        }
        val etName = EditText(this).apply {
            hint = "Название станции"
            setText(st.name)
        }
        val etSub = EditText(this).apply {
            hint = "Подпись"
            setText(st.subtitle)
        }
        val etUrl = EditText(this).apply {
            hint = "Ссылка на поток (URL)"
            setText(st.streamUrl)
        }
        val etLogoUrl = EditText(this).apply {
            hint = "Ссылка на логотип (logoUrl, необязательно)"
            setText(st.logoUrl ?: "")
        }

        val cbExtra = CheckBox(this).apply {
            text = "Дополнительный канал (если снято — основной)"
            isChecked = st.isExtra
        }

        val cbFav = CheckBox(this).apply {
            text = "В избранном (★)"
            isChecked = prefs.isFavorite(st.id)
        }

        var selectedVol = st.volumePercent
        val tvVol = TextView(this).apply {
            text = "Громкость канала: $selectedVol%"
            setPadding(0, 18, 0, 8)
            textSize = 15f
        }
        val sbVol = SeekBar(this).apply {
            max = 100
            progress = (selectedVol - 50).coerceIn(0, 100)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    selectedVol = p + 50
                    tvVol.text = "Громкость канала: $selectedVol%"
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }

        container.addView(etName)
        container.addView(etSub)
        container.addView(etUrl)
        container.addView(etLogoUrl)
        container.addView(cbExtra)
        container.addView(cbFav)
        container.addView(tvVol)
        container.addView(sbVol)

        AlertDialog.Builder(this)
            .setTitle("Изменить станцию")
            .setView(container)
            .setPositiveButton("Сохранить") { _, _ ->
                val newName = etName.text.toString().trim()
                val newUrl = etUrl.text.toString().trim()
                val newLogoUrl = etLogoUrl.text.toString().trim().ifBlank { null }
                if (newName.isNotEmpty() && newUrl.isNotEmpty()) {
                    val nameChanged = newName != st.name
                    st.name = newName
                    st.subtitle = etSub.text.toString().trim()
                    st.streamUrl = newUrl
                    st.logoUrl = newLogoUrl
                    if (nameChanged && !st.isFrequencyMark()) {
                        st.mark = newName.take(6)
                    }
                    st.volumePercent = selectedVol
                    st.isExtra = cbExtra.isChecked
                    val curFav = prefs.isFavorite(st.id)
                    if (cbFav.isChecked != curFav) {
                        prefs.toggleFavorite(st.id)
                    }
                    adapter.notifyItemChanged(position)
                    saveChanges()
                    RadioService.refreshAudioLeveling()
                }
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    class EditAdapter(
        private val prefs: Prefs,
        private val stations: List<Station>,
        private val onMoveUp: (Int) -> Unit,
        private val onMoveDown: (Int) -> Unit,
        private val onToggleFav: (Int) -> Unit,
        private val onToggleGroup: (Int) -> Unit,
        private val onEdit: (Int) -> Unit
    ) : RecyclerView.Adapter<EditAdapter.VH>() {

        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val logoBox: View = v.findViewById(R.id.editLogoBox)
            val ivLogo: ImageView = v.findViewById(R.id.ivEditLogo)
            val tvMark: TextView = v.findViewById(R.id.tvEditMark)
            val tvName: TextView = v.findViewById(R.id.tvEditName)
            val tvSub: TextView = v.findViewById(R.id.tvEditSubtitle)
            val btnFav: TextView = v.findViewById(R.id.btnToggleFav)
            val btnGroup: TextView = v.findViewById(R.id.btnToggleGroup)
            val btnEdit: ImageButton = v.findViewById(R.id.btnEditItem)
            val btnUp: ImageButton = v.findViewById(R.id.btnMoveUp)
            val btnDown: ImageButton = v.findViewById(R.id.btnMoveDown)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_edit_station, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val st = stations[position]
            holder.tvName.text = st.name
            val volNote = if (st.volumePercent != 100) " • ${st.volumePercent}%" else ""
            val groupNote = if (st.isExtra) "Доп." else "Осн."
            holder.tvSub.text = "$groupNote • ${st.subtitle}$volNote"

            val isFav = prefs.isFavorite(st.id)
            holder.btnFav.text = if (isFav) "★" else "☆"
            holder.btnGroup.text = if (st.isExtra) "Доп." else "Осн."

            val bg = GradientDrawable().apply {
                cornerRadius = 18f
                setColor(st.accentColorInt())
            }
            holder.logoBox.background = bg

            val tagKey = "${st.id}_${st.logoUrl}_${st.name}"
            holder.ivLogo.tag = tagKey
            holder.ivLogo.visibility = View.GONE
            holder.tvMark.visibility = View.VISIBLE
            holder.tvMark.text = st.displayMark()

            LogoLoader.load(holder.itemView.context, st) { bmp ->
                if (holder.ivLogo.tag == tagKey && bmp != null) {
                    holder.ivLogo.setImageBitmap(bmp)
                    holder.ivLogo.visibility = View.VISIBLE
                    holder.tvMark.visibility = View.GONE
                }
            }

            holder.btnFav.setOnClickListener {
                val p = holder.bindingAdapterPosition
                if (p != RecyclerView.NO_POSITION) onToggleFav(p)
            }
            holder.btnGroup.setOnClickListener {
                val p = holder.bindingAdapterPosition
                if (p != RecyclerView.NO_POSITION) onToggleGroup(p)
            }
            holder.btnEdit.setOnClickListener {
                val p = holder.bindingAdapterPosition
                if (p != RecyclerView.NO_POSITION) onEdit(p)
            }
            holder.btnUp.setOnClickListener {
                val p = holder.bindingAdapterPosition
                if (p != RecyclerView.NO_POSITION) onMoveUp(p)
            }
            holder.btnDown.setOnClickListener {
                val p = holder.bindingAdapterPosition
                if (p != RecyclerView.NO_POSITION) onMoveDown(p)
            }
        }

        override fun getItemCount(): Int = stations.size
    }
}
