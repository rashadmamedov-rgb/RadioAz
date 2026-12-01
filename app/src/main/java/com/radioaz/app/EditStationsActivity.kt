package com.radioaz.app

import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.Collections

class EditStationsActivity : AppCompatActivity() {

    private lateinit var stations: MutableList<Station>
    private lateinit var adapter: EditAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        Prefs(this).applyTheme()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_edit_stations)

        stations = StationRepository.loadStations(this)

        val btnClose = findViewById<TextView>(R.id.btnCloseEdit)
        val rv = findViewById<RecyclerView>(R.id.rvEditStations)

        adapter = EditAdapter(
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

        var selectedVol = st.volumePercent
        val tvVol = TextView(this).apply {
            text = "Громкость канала: $selectedVol%"
            setPadding(0, 24, 0, 8)
            textSize = 15f
        }
        val sbVol = SeekBar(this).apply {
            max = 100 // 50%..150%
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
        container.addView(tvVol)
        container.addView(sbVol)

        AlertDialog.Builder(this)
            .setTitle("Изменить станцию")
            .setView(container)
            .setPositiveButton("Сохранить") { _, _ ->
                val newName = etName.text.toString().trim()
                val newUrl = etUrl.text.toString().trim()
                if (newName.isNotEmpty() && newUrl.isNotEmpty()) {
                    st.name = newName
                    st.subtitle = etSub.text.toString().trim()
                    st.streamUrl = newUrl
                    st.volumePercent = selectedVol
                    adapter.notifyItemChanged(position)
                    saveChanges()
                    RadioService.refreshAudioLeveling()
                }
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    class EditAdapter(
        private val stations: List<Station>,
        private val onMoveUp: (Int) -> Unit,
        private val onMoveDown: (Int) -> Unit,
        private val onEdit: (Int) -> Unit
    ) : RecyclerView.Adapter<EditAdapter.VH>() {

        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val logoBox: View = v.findViewById(R.id.editLogoBox)
            val ivLogo: ImageView = v.findViewById(R.id.ivEditLogo)
            val tvMark: TextView = v.findViewById(R.id.tvEditMark)
            val tvName: TextView = v.findViewById(R.id.tvEditName)
            val tvSub: TextView = v.findViewById(R.id.tvEditSubtitle)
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
            holder.tvSub.text = "${st.subtitle}$volNote"

            val bg = GradientDrawable().apply {
                cornerRadius = 18f
                setColor(st.accentColorInt())
            }
            holder.logoBox.background = bg

            holder.ivLogo.tag = st.id
            holder.ivLogo.visibility = View.GONE
            holder.tvMark.visibility = View.VISIBLE
            holder.tvMark.text = st.displayMark()

            LogoLoader.load(holder.itemView.context, st) { bmp ->
                if (holder.ivLogo.tag == st.id && bmp != null) {
                    holder.ivLogo.setImageBitmap(bmp)
                    holder.ivLogo.visibility = View.VISIBLE
                    holder.tvMark.visibility = View.GONE
                }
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
