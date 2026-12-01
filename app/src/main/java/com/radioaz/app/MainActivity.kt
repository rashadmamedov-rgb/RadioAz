package com.radioaz.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.provider.Settings
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.LinearSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.google.common.util.concurrent.ListenableFuture

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: Prefs
    private lateinit var audioManager: AudioManager
    private lateinit var stationAdapter: StationAdapter
    private lateinit var layoutManager: LinearLayoutManager
    private var stations: MutableList<Station> = mutableListOf()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null

    private lateinit var topLogoWave: AzWaveView
    private lateinit var coverBox: View
    private lateinit var ivCoverLogo: ImageView
    private lateinit var tvCoverMark: TextView
    private lateinit var tvCoverFm: TextView
    private lateinit var tvCoverOnline: TextView
    private lateinit var tvStationTitle: TextView
    private lateinit var tvTrackTitle: TextView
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
    private lateinit var btnEditStations: TextView
    private lateinit var weatherWidgetBox: View
    private lateinit var tvWeatherLocationDate: TextView
    private lateinit var tvWeatherDetails: TextView
    private var latestWeather: WeatherInfo? = null
    private val clockHandler = Handler(Looper.getMainLooper())
    private val clockRunnable = object : Runnable {
        override fun run() {
            if (::tvWeatherLocationDate.isInitialized) {
                tvWeatherLocationDate.text = WeatherHelper.formatCityDateTime(this@MainActivity)
            }
            clockHandler.postDelayed(this, 30_000L)
        }
    }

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
        refreshWeather(force = false)
    }

    override fun onResume() {
        super.onResume()
        // Hide floating panel when returning to full-screen RadioAz
        FloatingPanelService.stop(this)
        refreshWeather(force = false)

        val updated = StationRepository.loadStations(this)
        if (updated != stations) {
            stations = updated
            tvStationCount.text = stations.size.toString()
            stationAdapter.updateStations(stations)
            val idx = mediaController?.currentMediaItemIndex ?: prefs.lastStationIndex
            updateUiForStation(idx.coerceIn(0, stations.lastIndex.coerceAtLeast(0)))
        }
    }

    private fun bindViews() {
        topLogoWave = findViewById(R.id.topLogoWave)
        coverBox = findViewById(R.id.coverBox)
        ivCoverLogo = findViewById(R.id.ivCoverLogo)
        tvCoverMark = findViewById(R.id.tvCoverMark)
        tvCoverFm = findViewById(R.id.tvCoverFm)
        tvCoverOnline = findViewById(R.id.tvCoverOnline)
        tvStationTitle = findViewById(R.id.tvStationTitle)
        tvTrackTitle = findViewById(R.id.tvTrackTitle)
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
        btnEditStations = findViewById(R.id.btnEditStations)
        weatherWidgetBox = findViewById(R.id.weatherWidgetBox)
        tvWeatherLocationDate = findViewById(R.id.tvWeatherLocationDate)
        tvWeatherDetails = findViewById(R.id.tvWeatherDetails)
        weatherWidgetBox.setOnClickListener { showWeatherDialog() }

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

        btnEditStations.setOnClickListener {
            startActivity(Intent(this, EditStationsActivity::class.java))
        }
    }

    private fun setupStationList() {
        stations = StationRepository.loadStations(this)
        tvStationCount.text = stations.size.toString()

        stationAdapter = StationAdapter(stations) { index ->
            val c = mediaController ?: return@StationAdapter
            c.seekTo(index, 0)
            c.prepare()
            c.play()
            updateUiForStation(index)
        }

        layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvStations.layoutManager = layoutManager
        rvStations.adapter = stationAdapter

        val snapHelper = LinearSnapHelper()
        snapHelper.attachToRecyclerView(rvStations)

        // Add side padding so the first and last items can sit dead-center
        rvStations.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            val width = right - left
            val oldWidth = oldRight - oldLeft
            if (width > 0 && width != oldWidth) {
                val itemW = (114 * resources.displayMetrics.density).toInt()
                val sidePad = ((width - itemW) / 2).coerceAtLeast(0)
                rvStations.setPadding(sidePad, 0, sidePad, 0)
                centerStationInCarousel(stationAdapter.activeIndex)
            }
        }

        val startIdx = prefs.lastStationIndex.coerceIn(0, stations.lastIndex.coerceAtLeast(0))
        updateUiForStation(startIdx)
    }

    private fun centerStationInCarousel(index: Int) {
        if (index !in stations.indices) return
        rvStations.post {
            layoutManager.scrollToPositionWithOffset(index, 0)
        }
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


    private fun refreshWeather(force: Boolean) {
        if (!prefs.weatherEnabled) {
            weatherWidgetBox.visibility = View.GONE
            return
        }
        weatherWidgetBox.visibility = View.VISIBLE
        tvWeatherLocationDate.text = WeatherHelper.formatCityDateTime(this)
        val lang = prefs.languageCode
        WeatherHelper.fetchWeather(this, force = force) { info ->
            latestWeather = info
            if (info != null) {
                tvWeatherDetails.text = info.detailedLine(lang)
            } else {
                tvWeatherDetails.text = when (lang) {
                    "az" -> "Hava məlumatı yoxdur"
                    "en" -> "No weather data"
                    else -> "Нет данных о погоде"
                }
            }
        }
    }

    private fun showWeatherDialog() {
        val lang = prefs.languageCode
        val info = latestWeather
        val city = info?.cityName(lang) ?: WeatherHelper.currentCityName(this)
        val titlePrefix = when (lang) {
            "az" -> "Hava"
            "en" -> "Weather"
            else -> "Погода"
        }
        val msg = info?.dialogBody(lang) ?: when (lang) {
            "az" -> "Hava məlumatı yüklənir..."
            "en" -> "Loading weather data..."
            else -> "Загрузка данных о погоде..."
        }
        val closeBtn = when (lang) {
            "az" -> "Bağla"
            "en" -> "Close"
            else -> "Закрыть"
        }
        val refreshBtn = when (lang) {
            "az" -> "Yenilə"
            "en" -> "Refresh"
            else -> "Обновить"
        }
        val refreshingMsg = when (lang) {
            "az" -> "Hava yenilənir..."
            "en" -> "Updating weather..."
            else -> "Обновляем погоду..."
        }
        AlertDialog.Builder(this)
            .setTitle("$titlePrefix — $city")
            .setMessage(msg)
            .setPositiveButton(closeBtn, null)
            .setNeutralButton(refreshBtn) { _, _ ->
                refreshWeather(force = true)
                Toast.makeText(this, refreshingMsg, Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun setupTopBar() {
        btnEq.setOnClickListener { showEqualizerDialog() }
        btnSettings.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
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
            return
        }
        val intent = packageManager.getLaunchIntentForPackage(pkg)
        if (intent == null) {
            Toast.makeText(this, "Приложение не найдено", Toast.LENGTH_SHORT).show()
            showAppPickerDialog(slot)
            return
        }

        if (Settings.canDrawOverlays(this)) {
            FloatingPanelService.start(this)
            startActivity(intent)
        } else {
            val appLabel = try {
                packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
            } catch (_: Exception) {
                "приложения"
            }
            AlertDialog.Builder(this)
                .setTitle("Плавающая панель поверх $appLabel")
                .setMessage("Разрешите RadioAz отображаться поверх других окон, чтобы при запуске $appLabel слева открывалась удобная панель управления радио.")
                .setPositiveButton("Разрешить") { _, _ ->
                    try {
                        startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:$packageName")
                            )
                        )
                    } catch (_: Exception) {
                        startActivity(intent)
                    }
                }
                .setNegativeButton("Просто открыть") { _, _ ->
                    startActivity(intent)
                }
                .show()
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
            setPadding(40, 24, 40, 24)
        }

        val minLevel = eq.bandLevelRange[0].toInt()
        val maxLevel = eq.bandLevelRange[1].toInt()
        val bands = eq.numberOfBands.toInt()
        val seekBars = mutableListOf<SeekBar>()

        // Preset buttons row: Обычный, Рок, Поп, Бас, Вокал
        val presetRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, 16)
        }

        val presets = listOf(
            "Рок" to floatArrayOf(0.55f, 0.25f, -0.15f, 0.30f, 0.60f),
            "Поп" to floatArrayOf(-0.15f, 0.30f, 0.50f, 0.25f, -0.10f),
            "Бас" to floatArrayOf(0.80f, 0.55f, 0.10f, 0.0f, 0.0f),
            "Вокал" to floatArrayOf(-0.20f, 0.10f, 0.55f, 0.45f, 0.15f)
        )

        presets.forEachIndexed { pIdx, (title, curve) ->
            val btn = Button(this).apply {
                text = title
                textSize = 12f
                isAllCaps = false
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = 6
                }
                setOnClickListener {
                    prefs.eqPreset = pIdx + 1
                    for (i in 0 until bands) {
                        val cIdx = (i * curve.size / bands.coerceAtLeast(1)).coerceIn(0, curve.lastIndex)
                        val level = (curve[cIdx] * maxLevel).toInt().coerceIn(minLevel, maxLevel)
                        eq.setBandLevel(i.toShort(), level.toShort())
                        prefs.saveEqBand(i, level)
                        if (i < seekBars.size) {
                            seekBars[i].progress = level - minLevel
                        }
                    }
                    Toast.makeText(this@MainActivity, "Пресет: $title", Toast.LENGTH_SHORT).show()
                }
            }
            presetRow.addView(btn)
        }
        container.addView(presetRow)

        for (i in 0 until bands) {
            val freqHz = eq.getCenterFreq(i.toShort()) / 1000
            val label = if (freqHz >= 1000) "${freqHz / 1000} kHz" else "$freqHz Hz"

            val tv = TextView(this).apply {
                text = label
                textSize = 14f
                setPadding(0, 12, 0, 4)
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
                            prefs.eqPreset = 0
                        }
                    }
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                })
            }
            seekBars.add(sb)
            container.addView(tv)
            container.addView(sb)
        }

        AlertDialog.Builder(this)
            .setTitle("Эквалайзер")
            .setView(container)
            .setPositiveButton("Закрыть", null)
            .setNeutralButton("Сброс") { _, _ ->
                prefs.eqPreset = 0
                for (i in 0 until bands) {
                    eq.setBandLevel(i.toShort(), 0)
                    prefs.saveEqBand(i, 0)
                }
            }
            .show()
    }

    private fun updatePlayingState(playing: Boolean) {
        topLogoWave.setAnimating(playing)
        stationAdapter.isPlaying = playing
        btnPlayPause.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
        tvCoverOnline.text = if (playing) "ONLINE" else "PAUSED"
        tvCoverOnline.setTextColor(
            if (playing) Color.parseColor("#76FF03") else Color.parseColor("#CBD5E1")
        )
    }

    private fun updateUiForStation(index: Int) {
        if (index !in stations.indices) return
        val station = stations[index]

        stationAdapter.activeIndex = index
        centerStationInCarousel(index)
        tvStationTitle.text = station.name
        tvTrackTitle.text = station.subtitle

        val bg = GradientDrawable().apply {
            cornerRadius = (26 * resources.displayMetrics.density)
            setColor(station.accentColorInt())
        }
        coverBox.background = bg

        ivCoverLogo.tag = station.id
        ivCoverLogo.visibility = View.GONE
        tvCoverMark.visibility = View.VISIBLE
        tvCoverMark.text = station.displayMark()
        tvCoverFm.visibility = if (station.isFrequencyMark()) View.VISIBLE else View.GONE

        LogoLoader.load(this, station) { bmp ->
            if (ivCoverLogo.tag == station.id && bmp != null) {
                ivCoverLogo.setImageBitmap(bmp)
                ivCoverLogo.visibility = View.VISIBLE
                tvCoverMark.visibility = View.GONE
                tvCoverFm.visibility = View.GONE
            }
        }
    }

    override fun onStart() {
        super.onStart()
        clockHandler.post(clockRunnable)
        val sessionToken = SessionToken(this, ComponentName(this, RadioService::class.java))
        controllerFuture = MediaController.Builder(this, sessionToken).buildAsync()
        controllerFuture?.addListener({
            val controller = controllerFuture?.get() ?: return@addListener
            mediaController = controller

            controller.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    updatePlayingState(isPlaying)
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
            updatePlayingState(controller.isPlaying)

            if (prefs.autoPlayOnStart && !controller.isPlaying) {
                controller.prepare()
                controller.play()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    override fun onStop() {
        clockHandler.removeCallbacks(clockRunnable)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        super.onStop()
    }
}
