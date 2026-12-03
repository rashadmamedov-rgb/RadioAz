package com.radioaz.app

import android.Manifest
import android.animation.ValueAnimator
import android.content.ComponentName
import android.content.Context
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.database.ContentObserver
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.LinearSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.google.common.util.concurrent.ListenableFuture
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: Prefs
    private lateinit var audioManager: AudioManager
    private lateinit var stationAdapter: StationAdapter
    private lateinit var layoutManager: LinearLayoutManager
    private var stations: MutableList<Station> = mutableListOf()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null

    private lateinit var mainRoot: View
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
    private lateinit var btnToggleExtra: TextView
    private lateinit var btnFilterFavorites: TextView
    private lateinit var btnAddCurrentFav: TextView
    private lateinit var btnEditStations: TextView
    private lateinit var weatherWidgetBox: View
    private lateinit var tvWeatherLocationDate: TextView
    private lateinit var tvWeatherDetails: TextView

    // Fullscreen right telemetry views (present in layout-land, hidden in split-screen)
    private var rightDashboardBox: View? = null
    private var tvDashSpeedValue: TextView? = null
    private var tvDashGpsHint: TextView? = null
    private var tvDashCourseLabel: TextView? = null
    private var tvDashCourseValue: TextView? = null
    private var tvDashTrafficDayLabel: TextView? = null
    private var tvDashTrafficDayValue: TextView? = null
    private var tvDashTrafficMonthValue: TextView? = null
    private var tvDashNetStatus: TextView? = null
    private var tvDashBitrateStatus: TextView? = null
    private var playerEqWave: PlayerEqWaveView? = null
    private var coverMarkContainer: LinearLayout? = null
    private var coverSplitTrafficBox: View? = null
    private var tvCoverTrafficLabel: TextView? = null
    private var tvCoverTrafficValue: TextView? = null
    private var tvUpdateBadge: TextView? = null
    private var isSyncingVolumeFromSystem = false
    private var volumeObserver: ContentObserver? = null

    private val volumeChangeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == "android.media.VOLUME_CHANGED_ACTION") {
                syncVolumeSeekBarFromSystem()
            }
        }
    }

    private var locationManager: LocationManager? = null
    private var currentSpeedKmh: Int? = null
    private var currentBearingDeg: Float? = null
    private var gpsTrackingActive = false

    private val sessionStartMs: Long = System.currentTimeMillis()
    private var airTimeMs: Long = 0L
    private var lastAirTickMs: Long = 0L

    private var currentAmbientTopColor: Int = Color.parseColor("#140C18")
    private var ambientAnimator: ValueAnimator? = null
    private var isSyncingScroll = false

    private var latestWeather: WeatherInfo? = null
    private val clockHandler = Handler(Looper.getMainLooper())
    private val clockRunnable = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            if (lastAirTickMs > 0L) {
                val delta = (now - lastAirTickMs).coerceIn(0L, 5_000L)
                val playing = mediaController?.isPlaying ?: RadioService.isPlayingNow
                if (playing) {
                    airTimeMs += delta
                }
            }
            lastAirTickMs = now

            if (::tvWeatherLocationDate.isInitialized) {
                tvWeatherLocationDate.text = WeatherHelper.formatCityDateTime(this@MainActivity)
            }
            updateRightDashboardClockAndTelemetry()
            clockHandler.postDelayed(this, 1_000L)
        }
    }

    private val gpsListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            if (location.hasSpeed()) {
                val kmh = (location.speed * 3.6f).roundToInt().coerceAtLeast(0)
                currentSpeedKmh = if (kmh < 2) 0 else kmh
            } else {
                currentSpeedKmh = 0
            }
            if (location.hasBearing() && (currentSpeedKmh ?: 0) >= 3) {
                currentBearingDeg = ((location.bearing % 360f) + 360f) % 360f
            }
            updateRightDashboardClockAndTelemetry()
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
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
        updateResponsiveDashboardVisibility()
        refreshWeather(force = false)
        maybeRunFirstLaunchSetup()
        UpdateChecker.checkForUpdates(this, silentIfUpToDate = true) { info ->
            applyUpdateBadge(info)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateResponsiveDashboardVisibility()
        centerStationInCarousel(stationAdapter.activeIndex, instant = true)
    }

    override fun onResume() {
        super.onResume()
        FloatingPanelService.stop(this)
        registerVolumeListeners()
        syncVolumeSeekBarFromSystem()
        UpdateChecker.availableUpdate?.let { applyUpdateBadge(it) }
        updateResponsiveDashboardVisibility()
        refreshWeather(force = false)
        startGpsSpeedUpdates()

        val updated = StationRepository.loadStations(this)
        if (updated != stations) {
            stations = updated
            tvStationCount.text = stations.size.toString()
            stationAdapter.updateStations(stations)
            val idx = mediaController?.currentMediaItemIndex ?: prefs.lastStationIndex
            updateUiForStation(idx.coerceIn(0, stations.lastIndex.coerceAtLeast(0)))
        }
        refreshGroupButtonsUi()
    }

    override fun onPause() {
        unregisterVolumeListeners()
        stopGpsSpeedUpdates()
        super.onPause()
    }

    private fun isNightThemeActive(): Boolean {
        return when (prefs.themeMode) {
            1 -> false
            2 -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            else -> true
        }
    }

    private fun applyAmbientBackground(accentColor: Int, animate: Boolean = true) {
        val isDark = isNightThemeActive()
        val baseTop = if (isDark) Color.parseColor("#0B0E17") else Color.parseColor("#F1F5F9")
        val baseBottom = if (isDark) Color.parseColor("#070910") else Color.parseColor("#E2E8F0")
        val blendRatio = if (isDark) 0.34f else 0.22f
        val targetTop = ColorUtils.blendARGB(baseTop, accentColor, blendRatio)

        ambientAnimator?.cancel()
        if (!animate) {
            currentAmbientTopColor = targetTop
            mainRoot.background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(targetTop, baseBottom)
            )
            return
        }

        val startTop = currentAmbientTopColor
        ambientAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 320L
            addUpdateListener { anim ->
                val f = anim.animatedValue as Float
                val blended = ColorUtils.blendARGB(startTop, targetTop, f)
                currentAmbientTopColor = blended
                mainRoot.background = GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(blended, baseBottom)
                )
            }
            start()
        }
    }

    private fun updateResponsiveDashboardVisibility() {
        val screenWidthDp = resources.configuration.screenWidthDp
        val isCarMode = prefs.deviceProfile != "phone"
        val isWideLandscape = isCarMode && rightDashboardBox != null && screenWidthDp >= 720
        rightDashboardBox?.visibility = if (isWideLandscape) View.VISIBLE else View.GONE
        weatherWidgetBox.visibility = if (prefs.weatherEnabled) View.VISIBLE else View.GONE

        // Weather font sizing: larger on fullscreen, 2-line readable on split-screen
        if (isWideLandscape) {
            tvWeatherLocationDate.textSize = 27f
            tvWeatherDetails.textSize = 20f
            tvWeatherDetails.maxLines = 1
        } else {
            tvWeatherLocationDate.textSize = 22f
            tvWeatherDetails.textSize = 17f
            tvWeatherDetails.maxLines = 2
        }

        // Split-screen active tile: push channel mark & ONLINE cleanly up, leave breathing room above daily traffic
        val showSplitTraffic = (rightDashboardBox != null) && !isWideLandscape
        coverSplitTrafficBox?.visibility = if (showSplitTraffic) View.VISIBLE else View.GONE
        val d = resources.displayMetrics.density
        if (showSplitTraffic) {
            coverMarkContainer?.gravity = android.view.Gravity.TOP or android.view.Gravity.CENTER_HORIZONTAL
            coverMarkContainer?.setPadding(0, (2 * d).toInt(), 0, (74 * d).toInt())
            tvCoverMark.textSize = 32f
            tvCoverFm.textSize = 14f
            (tvCoverOnline.layoutParams as? android.widget.FrameLayout.LayoutParams)?.let { lp ->
                lp.gravity = android.view.Gravity.TOP or android.view.Gravity.CENTER_HORIZONTAL
                lp.topMargin = (54 * d).toInt()
                lp.bottomMargin = 0
                tvCoverOnline.layoutParams = lp
            }
            tvCoverOnline.textSize = 11f
        } else {
            coverMarkContainer?.gravity = android.view.Gravity.CENTER
            coverMarkContainer?.setPadding(0, 0, 0, (18 * d).toInt())
            tvCoverMark.textSize = 52f
            tvCoverFm.textSize = 18f
            (tvCoverOnline.layoutParams as? android.widget.FrameLayout.LayoutParams)?.let { lp ->
                lp.gravity = android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL
                lp.topMargin = 0
                lp.bottomMargin = (2 * d).toInt()
                tvCoverOnline.layoutParams = lp
            }
            tvCoverOnline.textSize = 14f
        }

        updateRightDashboardClockAndTelemetry()
    }

    private fun formatCourseDir(deg: Float?, lang: String): String {
        if (deg == null) return "—"
        val dirsRu = arrayOf("С", "СВ", "В", "ЮВ", "Ю", "ЮЗ", "З", "СЗ")
        val dirsAz = arrayOf("Ş", "ŞŞ", "Şq", "CŞ", "C", "CQ", "Q", "ŞQ")
        val dirsEn = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        val idx = (((deg + 22.5f) % 360f) / 45f).toInt().coerceIn(0, 7)
        val label = when (lang) {
            "az" -> dirsAz[idx]
            "en" -> dirsEn[idx]
            else -> dirsRu[idx]
        }
        return "$label (${deg.roundToInt()}°)"
    }

    private fun formatHms(durationMs: Long): String {
        val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return String.format(java.util.Locale.US, "%02d:%02d:%02d", h, m, s)
    }

    private fun currentNetworkLabel(lang: String): String {
        return try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val net = cm.activeNetwork
            val caps = if (net != null) cm.getNetworkCapabilities(net) else null
            when {
                caps == null -> when (lang) {
                    "az" -> "Şəbəkə yoxdur"
                    "en" -> "No network"
                    else -> "Нет сети"
                }
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> when (lang) {
                    "az" -> "Mobil internet"
                    "en" -> "Mobile data"
                    else -> "Мобильный интернет"
                }
                else -> when (lang) {
                    "az" -> "Şəbəkə"
                    "en" -> "Network"
                    else -> "Сеть"
                }
            }
        } catch (_: Exception) {
            "—"
        }
    }

    private fun updateRightDashboardClockAndTelemetry() {
        val lang = prefs.languageCode
        tvDashSpeedValue?.text = currentSpeedKmh?.toString() ?: "—"
        tvDashGpsHint?.text = if (gpsTrackingActive) "GPS" else "GPS off"

        tvDashCourseLabel?.text = when (lang) {
            "az" -> "İSTİQAMƏT"
            "en" -> "COURSE"
            else -> "КУРС"
        }
        tvDashCourseValue?.text = formatCourseDir(currentBearingDeg, lang)

        RadioService.instance?.flushTrafficUsage()
        val dayBytes = prefs.getDailyTrafficBytes()
        val monthBytes = prefs.getMonthlyTrafficBytes()

        fun fmtTraffic(bytes: Long): String {
            val mb = bytes / (1024.0 * 1024.0)
            return if (mb >= 1024.0) {
                String.format(java.util.Locale.US, "%.2f ГБ", mb / 1024.0)
            } else {
                String.format(java.util.Locale.US, "%.1f МБ", mb)
            }
        }

        tvDashTrafficDayLabel?.text = when (lang) {
            "az" -> "GÜNLÜK TRAFİK"
            "en" -> "DAILY TRAFFIC"
            else -> "ТРАФИК ЗА ДЕНЬ"
        }
        val dayStr = fmtTraffic(dayBytes)
        tvDashTrafficDayValue?.text = dayStr
        tvCoverTrafficValue?.text = dayStr
        tvCoverTrafficLabel?.text = when (lang) {
            "az" -> "Günlük"
            "en" -> "Today"
            else -> "За день"
        }
        tvDashTrafficMonthValue?.text = when (lang) {
            "az" -> "Ay ərzində: ${fmtTraffic(monthBytes)}"
            "en" -> "This month: ${fmtTraffic(monthBytes)}"
            else -> "За месяц: ${fmtTraffic(monthBytes)}"
        }

        val netName = currentNetworkLabel(lang)
        val stateLabel = if (RadioService.isBufferingNow) {
            when (lang) {
                "az" -> "Buferləmə"
                "en" -> "Buffering"
                else -> "Буферизация"
            }
        } else {
            when (lang) {
                "az" -> "Sabit"
                "en" -> "Stable"
                else -> "Стабильно"
            }
        }
        tvDashNetStatus?.text = when (lang) {
            "az" -> "Şəbəkə: $netName • $stateLabel"
            "en" -> "Network: $netName • $stateLabel"
            else -> "Сеть: $netName • $stateLabel"
        }

        val br = RadioService.currentBitrateKbps.takeIf { it > 0 } ?: 128
        val saveLabel = if (prefs.mobileDataMode == 1) {
            when (lang) {
                "az" -> " • Qənaət"
                "en" -> " • Saver"
                else -> " • Эконом"
            }
        } else ""
        tvDashBitrateStatus?.text = when (lang) {
            "az" -> "Yayım: $br kbit/s$saveLabel"
            "en" -> "Stream: $br kbps$saveLabel"
            else -> "Поток: $br кбит/с$saveLabel"
        }
    }

    private fun startGpsSpeedUpdates() {
        if (rightDashboardBox == null) return
        val fineGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fineGranted && !coarseGranted) {
            if (!prefs.spHasAskedLocation()) {
                prefs.markAskedLocation()
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                    401
                )
            }
            return
        }

        try {
            val lm = locationManager ?: (getSystemService(Context.LOCATION_SERVICE) as LocationManager).also {
                locationManager = it
            }
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1500L, 1f, gpsListener, Looper.getMainLooper())
                gpsTrackingActive = true
            } else if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 3000L, 5f, gpsListener, Looper.getMainLooper())
                gpsTrackingActive = true
            }
        } catch (_: Exception) {
            gpsTrackingActive = false
        }
        updateRightDashboardClockAndTelemetry()
    }

    private fun stopGpsSpeedUpdates() {
        try {
            locationManager?.removeUpdates(gpsListener)
        } catch (_: Exception) {
        }
        gpsTrackingActive = false
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 401 && grantResults.any { it == PackageManager.PERMISSION_GRANTED }) {
            startGpsSpeedUpdates()
        }
    }

    private fun bindViews() {
        mainRoot = findViewById(R.id.mainRoot)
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
        btnToggleExtra = findViewById(R.id.btnToggleExtra)
        btnFilterFavorites = findViewById(R.id.btnFilterFavorites)
        btnAddCurrentFav = findViewById(R.id.btnAddCurrentFav)
        btnEditStations = findViewById(R.id.btnEditStations)
        weatherWidgetBox = findViewById(R.id.weatherWidgetBox)
        tvWeatherLocationDate = findViewById(R.id.tvWeatherLocationDate)
        tvWeatherDetails = findViewById(R.id.tvWeatherDetails)

        rightDashboardBox = findViewById(R.id.rightDashboardBox)
        tvDashSpeedValue = findViewById(R.id.tvDashSpeedValue)
        tvDashGpsHint = findViewById(R.id.tvDashGpsHint)
        tvDashCourseLabel = findViewById(R.id.tvDashCourseLabel)
        tvDashCourseValue = findViewById(R.id.tvDashCourseValue)
        tvDashTrafficDayLabel = findViewById(R.id.tvDashTrafficDayLabel)
        tvDashTrafficDayValue = findViewById(R.id.tvDashTrafficDayValue)
        tvDashTrafficMonthValue = findViewById(R.id.tvDashTrafficMonthValue)

        findViewById<View>(R.id.dashTrafficCard)?.setOnLongClickListener {
            prefs.resetDailyTraffic()
            updateRightDashboardClockAndTelemetry()
            Toast.makeText(this, "Дневной счётчик трафика обнулён", Toast.LENGTH_SHORT).show()
            true
        }
        tvDashNetStatus = findViewById(R.id.tvDashNetStatus)
        tvDashBitrateStatus = findViewById(R.id.tvDashBitrateStatus)
        playerEqWave = findViewById(R.id.playerEqWave)
        coverMarkContainer = findViewById(R.id.coverMarkContainer)
        coverSplitTrafficBox = findViewById(R.id.coverSplitTrafficBox)
        tvCoverTrafficLabel = findViewById(R.id.tvCoverTrafficLabel)
        tvCoverTrafficValue = findViewById(R.id.tvCoverTrafficValue)
        tvUpdateBadge = findViewById(R.id.tvUpdateBadge)
        tvUpdateBadge?.setOnClickListener {
            val info = UpdateChecker.availableUpdate ?: return@setOnClickListener
            UpdateChecker.startDownloadAndInstall(this, info)
        }

        coverSplitTrafficBox?.setOnLongClickListener {
            prefs.resetDailyTraffic()
            updateRightDashboardClockAndTelemetry()
            Toast.makeText(this, "Дневной счётчик трафика обнулён", Toast.LENGTH_SHORT).show()
            true
        }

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

        btnToggleExtra.setOnClickListener {
            prefs.showFavoritesOnly = false
            prefs.showExtraStations = !prefs.showExtraStations
            reloadStationListAndService()
        }

        btnFilterFavorites.setOnClickListener {
            if (!prefs.showFavoritesOnly && prefs.favoriteStationIds.isEmpty()) {
                Toast.makeText(this, "Список избранных пока пуст — нажмите ☆ чтобы добавить канал", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            prefs.showFavoritesOnly = !prefs.showFavoritesOnly
            reloadStationListAndService()
        }

        btnAddCurrentFav.setOnClickListener {
            val cur = stations.getOrNull(stationAdapter.activeIndex) ?: return@setOnClickListener
            val added = prefs.toggleFavorite(cur.id)
            refreshGroupButtonsUi()
            val msg = if (added) "★ ${cur.name} добавлено в избранное" else "Убрано из избранного: ${cur.name}"
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            if (prefs.showFavoritesOnly && !added) {
                reloadStationListAndService()
            }
        }

        btnEditStations.setOnClickListener {
            startActivity(Intent(this, EditStationsActivity::class.java))
        }
    }

    private fun reloadStationListAndService() {
        stations = StationRepository.loadStations(this)
        tvStationCount.text = stations.size.toString()
        stationAdapter.updateStations(stations)
        RadioService.reloadPlaylist(this)
        val idx = (mediaController?.currentMediaItemIndex ?: 0).coerceIn(0, stations.lastIndex.coerceAtLeast(0))
        updateUiForStation(idx)
        refreshGroupButtonsUi()
        updateRightDashboardClockAndTelemetry()
    }

    private fun refreshGroupButtonsUi() {
        val accent = Color.parseColor("#3B82F6")
        val normalText = ContextCompat.getColor(this, R.color.text_primary)

        btnToggleExtra.text = if (prefs.showExtraStations && !prefs.showFavoritesOnly) "✓ Доп. каналы" else "+ Доп. каналы"
        btnToggleExtra.setTextColor(if (prefs.showExtraStations && !prefs.showFavoritesOnly) accent else normalText)

        btnFilterFavorites.text = if (prefs.showFavoritesOnly) "★ Избранные ✓" else "★ Избранные"
        btnFilterFavorites.setTextColor(if (prefs.showFavoritesOnly) accent else normalText)

        val cur = stations.getOrNull(stationAdapter.activeIndex)
        val isFav = cur != null && prefs.isFavorite(cur.id)
        btnAddCurrentFav.text = if (isFav) "★ В избр." else "☆ В избр."
    }

    private fun setupStationList() {
        stations = StationRepository.loadStations(this)
        tvStationCount.text = stations.size.toString()

        stationAdapter = StationAdapter(stations) { index ->
            updateUiForStation(index)
            val c = mediaController
            if (c != null) {
                c.seekTo(index, 0)
                c.prepare()
                c.play()
            } else {
                RadioService.selectStation(index)
            }
        }

        layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvStations.layoutManager = layoutManager
        rvStations.adapter = stationAdapter
        rvStations.overScrollMode = View.OVER_SCROLL_NEVER
        rvStations.setPadding(0, 0, 0, 0)

        val startIdx = prefs.lastStationIndex.coerceIn(0, stations.lastIndex.coerceAtLeast(0))
        updateUiForStation(startIdx, instantScroll = true)
        refreshGroupButtonsUi()
    }

    private fun centerStationInCarousel(index: Int, instant: Boolean = false) {
        if (index !in stations.indices) return
        rvStations.post {
            val width = rvStations.width
            if (width <= 0) {
                layoutManager.scrollToPosition(index)
                return@post
            }
            val itemW = (114 * resources.displayMetrics.density).toInt()
            val targetOffset = ((width - itemW) / 2).coerceAtLeast(0)
            layoutManager.scrollToPositionWithOffset(index, targetOffset)
        }
    }

    private fun setupVolumeControl() {
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        seekVolume.max = maxVol
        seekVolume.progress = curVol

        seekVolume.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser && !isSyncingVolumeFromSystem) {
                    val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                    val targetVol = if (seekVolume.max == maxVol) {
                        progress
                    } else {
                        ((progress.toFloat() / seekVolume.max.coerceAtLeast(1)) * maxVol).roundToInt()
                    }.coerceIn(0, maxVol)
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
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
        val baseBody = info?.dialogBody(lang) ?: when (lang) {
            "az" -> "Hava məlumatı yüklənir..."
            "en" -> "Loading weather data..."
            else -> "Загрузка данных о погоде..."
        }
        val forecastExtra = if (info != null && info.nextHoursSummary.isNotBlank()) {
            "\n\n${info.nextHoursSummary}"
        } else ""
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
            .setMessage(baseBody + forecastExtra)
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
        playerEqWave?.setAnimating(playing)
        stationAdapter.isPlaying = playing
        btnPlayPause.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
        tvCoverOnline.text = if (playing) "ONLINE" else "PAUSED"
        tvCoverOnline.setTextColor(
            if (playing) Color.parseColor("#76FF03") else Color.parseColor("#CBD5E1")
        )
    }

    private fun updateUiForStation(index: Int, instantScroll: Boolean = false) {
        if (index !in stations.indices) return
        val station = stations[index]
        val accentInt = station.accentColorInt()

        stationAdapter.activeIndex = index
        centerStationInCarousel(index, instant = instantScroll)
        refreshGroupButtonsUi()
        applyAmbientBackground(accentInt, animate = true)
        playerEqWave?.setAccentColor(accentInt)
        updateRightDashboardClockAndTelemetry()

        tvStationTitle.text = station.name
        tvTrackTitle.text = station.subtitle

        val bg = GradientDrawable().apply {
            cornerRadius = (26 * resources.displayMetrics.density)
            setColor(accentInt)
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
        lastAirTickMs = System.currentTimeMillis()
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
                    val curIdx = controller.currentMediaItemIndex
                    val st = stations.getOrNull(curIdx)
                    val artist = mediaMetadata.artist?.toString()?.trim()
                    val title = mediaMetadata.title?.toString()?.trim()
                    val liveInfo = when {
                        !artist.isNullOrBlank() && artist != st?.subtitle -> artist
                        !title.isNullOrBlank() && st != null && title.startsWith("${st.name} • ") ->
                            title.removePrefix("${st.name} • ").trim()
                        !title.isNullOrBlank() && title != st?.name && title != st?.subtitle -> title
                        else -> null
                    }
                    tvTrackTitle.text = if (!liveInfo.isNullOrBlank()) liveInfo else (st?.subtitle ?: "")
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
        lastAirTickMs = 0L
        clockHandler.removeCallbacks(clockRunnable)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        super.onStop()
    }

    private fun maybeRunFirstLaunchSetup() {
        if (prefs.firstLaunchDone) return
        showFirstLaunchLanguageDialog()
    }

    private fun showFirstLaunchLanguageDialog() {
        val options = arrayOf("Azərbaycanca", "Русский", "English")
        val codes = arrayOf("az", "ru", "en")
        val initialIdx = codes.indexOf(prefs.languageCode).coerceAtLeast(1)

        AlertDialog.Builder(this)
            .setTitle("Dil seçin / Выберите язык / Language")
            .setCancelable(false)
            .setSingleChoiceItems(options, initialIdx) { dlg, which ->
                val chosenLang = codes.getOrElse(which) { "ru" }
                prefs.languageCode = chosenLang
                prefs.applyLanguage()
                dlg.dismiss()
                showFirstLaunchProfileDialog(chosenLang)
            }
            .setPositiveButton("OK") { dlg, _ ->
                val checkedPos = (dlg as? AlertDialog)?.listView?.checkedItemPosition ?: initialIdx
                val chosenLang = codes.getOrElse(checkedPos) { "ru" }
                prefs.languageCode = chosenLang
                prefs.applyLanguage()
                dlg.dismiss()
                showFirstLaunchProfileDialog(chosenLang)
            }
            .show()
    }

    private fun showFirstLaunchProfileDialog(lang: String) {
        val title = when (lang) {
            "az" -> "Cihaz rejimini seçin"
            "en" -> "Choose device mode"
            else -> "Выберите режим устройства"
        }
        val phoneLabel = when (lang) {
            "az" -> "Telefon"
            "en" -> "Phone"
            else -> "Телефон"
        }
        val carLabel = when (lang) {
            "az" -> "Avtomobil"
            "en" -> "Car"
            else -> "Автомобиль"
        }

        val items = arrayOf(phoneLabel, carLabel)
        val defaultIdx = if (resources.configuration.screenWidthDp >= 720) 1 else 0

        AlertDialog.Builder(this)
            .setTitle(title)
            .setCancelable(false)
            .setSingleChoiceItems(items, defaultIdx) { dlg, which ->
                prefs.deviceProfile = if (which == 0) "phone" else "car"
                prefs.firstLaunchDone = true
                updateResponsiveDashboardVisibility()
                refreshWeather(force = false)
                dlg.dismiss()
            }
            .setPositiveButton("OK") { dlg, _ ->
                val checkedPos = (dlg as? AlertDialog)?.listView?.checkedItemPosition ?: defaultIdx
                prefs.deviceProfile = if (checkedPos == 0) "phone" else "car"
                prefs.firstLaunchDone = true
                updateResponsiveDashboardVisibility()
                refreshWeather(force = false)
                dlg.dismiss()
            }
            .show()
    }

    private fun applyUpdateBadge(info: ReleaseUpdateInfo) {
        val badge = tvUpdateBadge ?: return
        badge.text = "Обновление ${info.versionName}"
        badge.visibility = View.VISIBLE
    }

    private fun syncVolumeSeekBarFromSystem() {
        if (!::seekVolume.isInitialized || !::audioManager.isInitialized) return
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, maxVol)
        val mapped = if (seekVolume.max == maxVol) {
            curVol
        } else {
            ((curVol.toFloat() / maxVol) * seekVolume.max).roundToInt().coerceIn(0, seekVolume.max)
        }
        if (seekVolume.progress != mapped) {
            isSyncingVolumeFromSystem = true
            seekVolume.progress = mapped
            isSyncingVolumeFromSystem = false
        }
    }

    private fun registerVolumeListeners() {
        try {
            val filter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(volumeChangeReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                registerReceiver(volumeChangeReceiver, filter)
            }
        } catch (_: Exception) {
        }

        if (volumeObserver == null) {
            volumeObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    syncVolumeSeekBarFromSystem()
                }
            }
            try {
                contentResolver.registerContentObserver(
                    Settings.System.CONTENT_URI,
                    true,
                    volumeObserver!!
                )
            } catch (_: Exception) {
            }
        }
    }

    private fun unregisterVolumeListeners() {
        try {
            unregisterReceiver(volumeChangeReceiver)
        } catch (_: Exception) {
        }
        volumeObserver?.let { obs ->
            try {
                contentResolver.unregisterContentObserver(obs)
            } catch (_: Exception) {
            }
        }
        volumeObserver = null
    }
}
