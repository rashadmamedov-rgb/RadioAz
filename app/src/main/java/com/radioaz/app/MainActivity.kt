package com.radioaz.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.Bundle
import android.view.LayoutInflater
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: Prefs
    private lateinit var audioManager: AudioManager
    private lateinit var stationAdapter: StationAdapter

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null

    private lateinit var tvStationTitle: TextView
    private lateinit var tvTrackTitle: TextView
    private lateinit var tvLiveBadge: TextView
    private lateinit var tvCoverLogo: TextView
    private lateinit var btnPlayPause: ImageButton
    private lateinit var btnPrev: ImageButton
    private lateinit var btnNext: ImageButton
    private lateinit var seekVolume: SeekBar
    private lateinit var rvStations: RecyclerView
    private lateinit var btnEq: ImageButton
    private lateinit var btnSettings: ImageButton
    private lateinit var btnSlot1: ImageButton
    private lateinit var btnSlot2: ImageButton
    private lateinit var tvStationCount: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = Prefs(this)
        prefs.applyTheme()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager

        bindViews()
        setupStationList()
        setupVolumeControl()
        setupShortcuts()
        setupTopBar()
    }

    private fun bindViews() {
        tvStationTitle = findViewById(R.id.tvStationTitle)
        tvTrackTitle = findViewById(R.id.tvTrackTitle)
        tvLiveBadge = findViewById(R.id.tvLiveBadge)
        tvCoverLogo = findViewById(R.id.tvCoverLogo)
        btnPlayPause = findViewById(R.id.btnPlayPause)
        btnPrev = findViewById(R.id.btnPrev)
        btnNext = findViewById(R.id.btnNext)
        seekVolume = findViewById(R.id.seekVolume)
        rvStations = findViewById(R.id.rvStations)
        btnEq = findViewById(R.id.btnEq)
        btnSettings = findViewById(R.id.btnSettings)
        btnSlot1 = findViewById(R.id.btnSlot1)
        btnSlot2 = findViewById(R.id.btnSlot2)
        tvStationCount = findViewById(R.id.tvStationCount)

        btnPlayPause.setOnClickListener {
            val c = mediaController ?: return@setOnClickListener
            if (c.isPlaying) {
                c.pause()
            } else {
                c.prepare()
                c.play()
            }
        }

        btnPrev.setOnClickListener {
            mediaController?.seekToPreviousMediaItem()
        }

        btnNext.setOnClickListener {
            mediaController?.seekToNextMediaItem()
        }
    }

    private fun setupStationList() {
        val stations = StationRepository.defaultStations
        tvStationCount.text = stations.size.toString()

        stationAdapter = StationAdapter(stations) { index ->
            val c = mediaController ?: return@StationAdapter
            c.seekTo(index, 0)
            c.prepare()
            c.play()
            updateUiForStation(index)
        }

        rvStations.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvStations.adapter = stationAdapter
        updateUiForStation(prefs.lastStationIndex.coerceIn(0, stations.lastIndex))
    }

    private fun setupVolumeControl() {
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        seekVolume.max = maxVol
        seekVolume.progress = curVol

        seekVolume.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, progress, 0)
                }
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
    }

    private fun setupTopBar() {
        btnEq.setOnClickListener { showEqualizerDialog() }
        btnSettings.setOnClickListener { showSettingsDialog() }
    }

    private fun setupShortcuts() {
        refreshShortcutButton(btnSlot1, prefs.shortcut1Package)
        refreshShortcutButton(btnSlot2, prefs.shortcut2Package)

        btnSlot1.setOnClickListener {
            handleShortcutClick(1, prefs.shortcut1Package)
        }
        btnSlot1.setOnLongClickListener {
            showAppPickerDialog(1)
            true
        }

        btnSlot2.setOnClickListener {
            handleShortcutClick(2, prefs.shortcut2Package)
        }
        btnSlot2.setOnLongClickListener {
            showAppPickerDialog(2)
            true
        }
    }

    private fun handleShortcutClick(slot: Int, pkg: String?) {
        if (pkg.isNullOrEmpty()) {
            showAppPickerDialog(slot)
        } else {
            val intent = packageManager.getLaunchIntentForPackage(pkg)
            if (intent != null) {
                startActivity(intent)
            } else {
                Toast.makeText(this, "Приложение не найдено", Toast.LENGTH_SHORT).show()
                showAppPickerDialog(slot)
            }
        }
    }

    private fun refreshShortcutButton(btn: ImageButton, pkg: String?) {
        if (pkg.isNullOrEmpty()) {
            btn.setImageResource(R.drawable.ic_add)
        } else {
            try {
                val icon = packageManager.getApplicationIcon(pkg)
                btn.setImageDrawable(icon)
            } catch (_: PackageManager.NameNotFoundException) {
                btn.setImageResource(R.drawable.ic_add)
            }
        }
    }

    private fun showAppPickerDialog(slot: Int) {
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val apps = packageManager.queryIntentActivities(mainIntent, 0)
            .sortedBy { it.loadLabel(packageManager).toString().lowercase() }

        val labels = apps.map { it.loadLabel(packageManager).toString() }.toMutableList()
        labels.add(0, "Очистить слот")

        AlertDialog.Builder(this)
            .setTitle("Выберите приложение (слот $slot)")
            .setItems(labels.toTypedArray()) { _, which ->
                val selectedPkg = if (which == 0) null else apps[which - 1].activityInfo.packageName
                if (slot == 1) {
                    prefs.shortcut1Package = selectedPkg
                    refreshShortcutButton(btnSlot1, selectedPkg)
                } else {
                    prefs.shortcut2Package = selectedPkg
                    refreshShortcutButton(btnSlot2, selectedPkg)
                }
            }
            .show()
    }

    private fun showEqualizerDialog() {
        val eq = RadioService.currentEqualizer
        if (eq == null) {
            Toast.makeText(this, "Эквалайзер недоступен на этом устройстве", Toast.LENGTH_SHORT).show()
            return
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 32, 48, 32)
        }

        val minLevel = eq.bandLevelRange[0].toInt()
        val maxLevel = eq.bandLevelRange[1].toInt()
        val bands = eq.numberOfBands.toInt()

        for (i in 0 until bands) {
            val freqHz = eq.getCenterFreq(i.toShort()) / 1000
            val label = if (freqHz >= 1000) "${freqHz / 1000} kHz" else "$freqHz Hz"

            val tv = TextView(this).apply {
                text = label
                textSize = 14f
                setPadding(0, 16, 0, 4)
            }

            val sb = SeekBar(this).apply {
                max = maxLevel - minLevel
                progress = eq.getBandLevel(i.toShort()).toInt() - minLevel
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                        if (fromUser) {
                            val level = p + minLevel
                            eq.setBandLevel(i.toShort(), level.toShort())
                            prefs.saveEqBand(i, level)
                        }
                    }
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                })
            }
            container.addView(tv)
            container.addView(sb)
        }

        AlertDialog.Builder(this)
            .setTitle("Эквалайзер")
            .setView(container)
            .setPositiveButton("Закрыть", null)
            .setNeutralButton("Сброс") { _, _ ->
                for (i in 0 until bands) {
                    eq.setBandLevel(i.toShort(), 0)
                    prefs.saveEqBand(i, 0)
                }
            }
            .show()
    }

    private fun showSettingsDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_settings, null)

        val rgTheme = view.findViewById<RadioGroup>(R.id.rgTheme)
        val rgNav = view.findViewById<RadioGroup>(R.id.rgNavFocus)
        val swAutoPlay = view.findViewById<MaterialSwitch>(R.id.swAutoPlay)
        val tvStreamInfo = view.findViewById<TextView>(R.id.tvStreamInfo)

        when (prefs.themeMode) {
            1 -> rgTheme.check(R.id.rbThemeLight)
            2 -> rgTheme.check(R.id.rbThemeAuto)
            else -> rgTheme.check(R.id.rbThemeDark)
        }

        when (prefs.navFocusMode) {
            1 -> rgNav.check(R.id.rbNavPause)
            2 -> rgNav.check(R.id.rbNavIgnore)
            else -> rgNav.check(R.id.rbNavDuck)
        }

        swAutoPlay.isChecked = prefs.autoPlayOnStart

        val br = RadioService.currentBitrateKbps
        tvStreamInfo.text = if (br > 0) "Битрейт: $br кбит/с" else "Битрейт: определяется..."

        AlertDialog.Builder(this)
            .setTitle("Настройки")
            .setView(view)
            .setPositiveButton("Сохранить") { _, _ ->
                val newTheme = when (rgTheme.checkedRadioButtonId) {
                    R.id.rbThemeLight -> 1
                    R.id.rbThemeAuto -> 2
                    else -> 0
                }
                val themeChanged = newTheme != prefs.themeMode
                prefs.themeMode = newTheme

                prefs.navFocusMode = when (rgNav.checkedRadioButtonId) {
                    R.id.rbNavPause -> 1
                    R.id.rbNavIgnore -> 2
                    else -> 0
                }
                prefs.autoPlayOnStart = swAutoPlay.isChecked

                if (themeChanged) {
                    prefs.applyTheme()
                    recreate()
                }
            }
            .setNegativeButton("Закрыть", null)
            .show()
    }

    private fun updateUiForStation(index: Int) {
        val stations = StationRepository.defaultStations
        if (index !in stations.indices) return
        val station = stations[index]

        stationAdapter.activeIndex = index
        tvStationTitle.text = station.name
        tvTrackTitle.text = station.subtitle
        tvCoverLogo.text = station.name.replace(" FM", "").trim()

        val bg = GradientDrawable().apply {
            cornerRadius = 48f
            setColor(Color.parseColor(station.colorHex))
        }
        tvCoverLogo.background = bg
    }

    override fun onStart() {
        super.onStart()
        val sessionToken = SessionToken(this, ComponentName(this, RadioService::class.java))
        controllerFuture = MediaController.Builder(this, sessionToken).buildAsync()
        controllerFuture?.addListener({
            val controller = controllerFuture?.get() ?: return@addListener
            mediaController = controller

            controller.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    btnPlayPause.setImageResource(
                        if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play
                    )
                    tvLiveBadge.text = if (isPlaying) "● В ЭФИРЕ" else "● ПАУЗА"
                }

                override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                    updateUiForStation(controller.currentMediaItemIndex)
                }

                override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                    val title = mediaMetadata.title?.toString()
                    if (!title.isNullOrBlank()) {
                        tvTrackTitle.text = title
                    }
                }
            })

            updateUiForStation(controller.currentMediaItemIndex)
            btnPlayPause.setImageResource(
                if (controller.isPlaying) R.drawable.ic_pause else R.drawable.ic_play
            )
            tvLiveBadge.text = if (controller.isPlaying) "● В ЭФИРЕ" else "● ПАУЗА"

            if (prefs.autoPlayOnStart && !controller.isPlaying) {
                controller.prepare()
                controller.play()
            }
        }, MoreExecutors.directExecutor())
    }

    override fun onStop() {
        controllerFuture?.let { MediaController.releaseFuture(it) }
        super.onStop()
    }
}
