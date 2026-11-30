package com.radioaz.app

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.Collections

class EditStationsActivity : AppCompatActivity() {

    private lateinit var stations: MutableList<Station>
    private lateinit var adapter: EditAdapter
    private var changed = false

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
        changed = true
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
        container.addView(etName)
        container.addView(etSub)
        container.addView(etUrl)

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
                    adapter.notifyItemChanged(position)
                    saveChanges()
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
            val ivLogo: ImageView = v.findViewById(R.id.ivEditLogo)
            val wave: AzWaveView = v.findViewById(R.id.waveEditFallback)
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
            holder.tvSub.text = st.subtitle

            holder.ivLogo.tag = st.id
            holder.ivLogo.visibility = View.GONE
            holder.wave.visibility = View.VISIBLE

            LogoLoader.load(holder.itemView.context, st) { bmp ->
                if (holder.ivLogo.tag == st.id && bmp != null) {
                    holder.ivLogo.setImageBitmap(bmp)
                    holder.ivLogo.visibility = View.VISIBLE
                    holder.wave.visibility = View.GONE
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
