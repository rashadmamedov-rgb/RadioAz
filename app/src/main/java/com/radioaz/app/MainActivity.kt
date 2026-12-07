package com.radioaz.app

import android.Manifest
import android.animation.ValueAnimator
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.database.ContentObserver
import android.graphics.Color
import android.graphics.Typeface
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
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.AlphaAnimation
import android.view.animation.Animation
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
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.google.common.util.concurrent.ListenableFuture
import kotlin.math.max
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
    private var playerContainer: View? = null
    private var stationsHeader: View? = null
    private var controlsRow: View? = null
    private var volumeRow: View? = null
    private var coverMarkContainer: LinearLayout? = null
    private var coverSplitTrafficBox: View? = null
    private var tvCoverTrafficLabel: TextView? = null
    private var tvCoverTrafficValue: TextView? = null
    private var tvCoverSplitOnline: TextView? = null
    private var tvUpdateBadge: TextView? = null
    private var gridUpdateBadge: TextView? = null
    private var tvBottomTelemetry: TextView? = null

    private var gridThemeContainer: View? = null
    private var tvGridHeaderWeather: TextView? = null
    private var vpGridPages: ViewPager2? = null
    private var tvGridPageIndicator: TextView? = null
    private var tvGridTelemetry: TextView? = null
    private var tvGridNowStation: TextView? = null
    private var btnGridPrev: ImageButton? = null
    private var btnGridPlayPause: ImageButton? = null
    private var btnGridNext: ImageButton? = null
    private var tvGridDailyTraffic: TextView? = null
    private var gridPagerAdapter: GridPagesAdapter? = null
    private var lastGridLayoutStyle: Int = -1
    private var lastGridPerPage: Int = 1
    private var lastGridViewportW: Int = -1
    private var lastGridViewportH: Int = -1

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

    private var airTimeMs: Long = 0L
    private var lastAirTickMs: Long = 0L

    private var currentAmbientTopColor: Int = Color.parseColor("#140C18")
    private var ambientAnimator: ValueAnimator? = null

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
            updateGridHeaderWeatherText()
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

    private fun tr(az: String, ru: String, en: String): String {
        return when (prefs.languageCode) {
            "az" -> az
            "en" -> en
            else -> ru
        }
    }

    private fun showTrafficResetToast() {
        Toast.makeText(
            this,
            tr(
                "Günlük trafik sıfırlandı",
                "Дневной трафик сброшен",
                "Daily traffic reset"
            ),
            Toast.LENGTH_SHORT
        ).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = Prefs(this)
        prefs.ensureDefaultAzerbaijaniOnce()
        prefs.applyLanguage()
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
        maybeShowWhatsNewOrFirstLaunch()
        UpdateChecker.checkForUpdates(this, silentIfUpToDate = true) { info ->
            applyUpdateBadge(info)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateResponsiveDashboardVisibility()
        if (prefs.layoutStyle == 1) {
            lastGridViewportW = -1
            lastGridViewportH = -1
            rebuildTileGridPages(force = true)
        } else {
            centerStationInCarousel(stationAdapter.activeIndex, instant = true)
        }
    }

    override fun onResume() {
        super.onResume()
        FloatingPanelService.stop(this)
        prefs.applyLanguage()
        registerVolumeListeners()
        syncVolumeSeekBarFromSystem()
        UpdateChecker.availableUpdate?.let { applyUpdateBadge(it) }
        updateResponsiveDashboardVisibility()
        refreshWeather(force = false)
        startGpsSpeedUpdates()

        val updated = StationRepository.loadStations(this)
        val styleChanged = lastGridLayoutStyle != prefs.layoutStyle
        if (updated != stations || styleChanged) {
            lastGridLayoutStyle = prefs.layoutStyle
            stations = updated
            tvStationCount.text = stations.size.toString()
            stationAdapter.updateStations(stations)
            if (prefs.layoutStyle == 1) {
                lastGridViewportW = -1
                lastGridViewportH = -1
                rebuildTileGridPages(force = true)
            }
            val idx = (mediaController?.currentMediaItemIndex ?: prefs.lastStationIndex)
                .coerceIn(0, stations.lastIndex.coerceAtLeast(0))
            updateUiForStation(idx, instantScroll = true)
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
        val isGridTheme = prefs.layoutStyle == 1
        val screenWidthDp = resources.configuration.screenWidthDp
        val isPhoneProfile = prefs.deviceProfile == "phone"
        val isCarMode = !isPhoneProfile
        val isWideLandscape = isCarMode && rightDashboardBox != null && screenWidthDp >= 720
        val isPhoneLandscape = isPhoneProfile &&
            resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

        if (isGridTheme) {
            gridThemeContainer?.visibility = View.VISIBLE
            tvGridHeaderWeather?.visibility = if (prefs.weatherEnabled) View.VISIBLE else View.GONE
            weatherWidgetBox.visibility = View.GONE
            rightDashboardBox?.visibility = View.GONE
            playerContainer?.visibility = View.GONE
            stationsHeader?.visibility = View.GONE
            rvStations.visibility = View.GONE
            btnSlot1.visibility = View.GONE
            btnSlot2.visibility = View.GONE
            btnEq.visibility = View.GONE

            coverBox.visibility = View.GONE
            tvStationTitle.visibility = View.GONE
            tvTrackTitle.visibility = View.GONE
            controlsRow?.visibility = View.GONE
            volumeRow?.visibility = View.GONE

            ensureGridHeaderUpdateBadge()
            updateGridHeaderWeatherText()
            UpdateChecker.availableUpdate?.let { applyUpdateBadge(it) }
            rebuildTileGridPages(force = false)
            updateRightDashboardClockAndTelemetry()
            return
        }

        gridThemeContainer?.visibility = View.GONE
        tvGridHeaderWeather?.visibility = View.GONE
        gridUpdateBadge?.clearAnimation()
        gridUpdateBadge?.visibility = View.GONE
        playerContainer?.visibility = View.VISIBLE
        stationsHeader?.visibility = View.VISIBLE
        rvStations.visibility = View.VISIBLE
        btnSlot1.visibility = View.VISIBLE
        btnSlot2.visibility = View.VISIBLE
        btnEq.visibility = View.VISIBLE
        coverBox.visibility = View.VISIBLE
        tvStationTitle.visibility = View.VISIBLE
        tvTrackTitle.visibility = View.VISIBLE
        controlsRow?.visibility = View.VISIBLE
        volumeRow?.visibility = View.VISIBLE

        rightDashboardBox?.visibility = if (isWideLandscape) View.VISIBLE else View.GONE
        weatherWidgetBox.visibility = if (prefs.weatherEnabled && !isPhoneLandscape) View.VISIBLE else View.GONE

        val d = resources.displayMetrics.density
        if (isPhoneProfile) {
            if (isPhoneLandscape) {
                coverBox.layoutParams = coverBox.layoutParams.apply {
                    width = (86 * d).toInt()
                    height = (86 * d).toInt()
                }
                tvStationTitle.textSize = 18f
                tvStationTitle.visibility = View.VISIBLE
                tvTrackTitle.textSize = 12f
                tvTrackTitle.visibility = View.VISIBLE
                rvStations.layoutParams = rvStations.layoutParams.apply {
                    height = (90 * d).toInt()
                }
                tvBottomTelemetry?.visibility = View.GONE
                tvCoverMark.textSize = 26f
                tvCoverFm.textSize = 11f
            } else {
                coverBox.layoutParams = coverBox.layoutParams.apply {
                    width = (156 * d).toInt()
                    height = (156 * d).toInt()
                }
                tvStationTitle.textSize = 24f
                tvTrackTitle.textSize = 14f
                rvStations.layoutParams = rvStations.layoutParams.apply {
                    height = (122 * d).toInt()
                }
                tvBottomTelemetry?.visibility = View.VISIBLE
                tvCoverMark.textSize = 44f
                tvCoverFm.textSize = 15f
            }
            coverBox.requestLayout()
            rvStations.requestLayout()
        } else {
            if (isWideLandscape) {
                tvWeatherLocationDate.textSize = 26f
                tvWeatherDetails.textSize = 19f
                tvWeatherDetails.maxLines = 1
            } else {
                tvWeatherLocationDate.textSize = 22f
                tvWeatherDetails.textSize = 17f
                tvWeatherDetails.maxLines = 2
            }

            val showSplitTraffic = (rightDashboardBox != null) && !isWideLandscape
            coverSplitTrafficBox?.visibility = if (showSplitTraffic) View.VISIBLE else View.GONE
            tvCoverOnline.visibility = if (showSplitTraffic) View.GONE else View.VISIBLE
            if (showSplitTraffic) {
                coverMarkContainer?.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                coverMarkContainer?.setPadding(0, (4 * d).toInt(), 0, (76 * d).toInt())
                tvCoverMark.textSize = 36f
                tvCoverFm.textSize = 15f
            } else {
                coverMarkContainer?.gravity = Gravity.CENTER
                coverMarkContainer?.setPadding(0, 0, 0, (18 * d).toInt())
                tvCoverMark.textSize = 52f
                tvCoverFm.textSize = 18f
            }
        }

        UpdateChecker.availableUpdate?.let { applyUpdateBadge(it) }
        updateRightDashboardClockAndTelemetry()
    }

    private fun updateGridHeaderWeatherText() {
        val tv = tvGridHeaderWeather ?: return
        if (tv.visibility != View.VISIBLE) return
        val lang = prefs.languageCode
        val info = latestWeather
        val city = info?.cityName(lang) ?: WeatherHelper.currentCityName(this)
        val detail = info?.detailedLine(lang) ?: ""
        val isCompactWidth = resources.configuration.screenWidthDp < 720
        val cleanDetail = if (isCompactWidth && detail.isNotBlank()) {
            detail
                .replace(", ощущается ", " (ощ. ")
                .replace(", hiss olunur ", " (hiss ")
                .replace(", feels like ", " (feels ")
                .replace(", пасмурно,", ") •")
                .replace(", облачно,", ") •")
                .replace(", ясно,", ") •")
                .replace(", дождь,", ") •")
                .replace(", снег,", ") •")
                .replace(", туман,", ") •")
                .replace(", buludlu,", ") •")
                .replace(", açıq,", ") •")
                .replace(", yağış,", ") •")
                .replace(", qar,", ") •")
                .replace(", duman,", ") •")
                .replace(", cloudy,", ") •")
                .replace(", clear,", ") •")
                .replace(", rain,", ") •")
                .replace(", snow,", ") •")
                .replace(", fog,", ") •")
                .replace("ветер ", "💨 ")
                .replace("külək ", "💨 ")
                .replace("wind ", "💨 ")
        } else {
            detail
        }
        tv.text = if (cleanDetail.isNotBlank()) "$city • $cleanDetail" else city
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
                    "az" -> "Mobil"
                    "en" -> "Mobile"
                    else -> "Мобильная"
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
        val speedUnit = when (lang) {
            "az" -> "km/s"
            "en" -> "km/h"
            else -> "км/ч"
        }
        val speedStr = currentSpeedKmh?.let { "$it $speedUnit" } ?: "—"
        val courseStr = formatCourseDir(currentBearingDeg, lang)

        tvDashSpeedValue?.text = currentSpeedKmh?.toString() ?: "—"
        tvDashGpsHint?.text = if (gpsTrackingActive) "GPS" else tr("GPS sönülü", "GPS выкл", "GPS off")
        findViewById<TextView>(R.id.tvDashSpeedUnit)?.text = speedUnit

        tvDashCourseLabel?.text = when (lang) {
            "az" -> "İSTİQAMƏT"
            "en" -> "COURSE"
            else -> "КУРС"
        }
        tvDashCourseValue?.text = courseStr

        RadioService.instance?.flushTrafficUsage()
        val dayBytes = prefs.getDailyTrafficBytes()
        val monthBytes = prefs.getMonthlyTrafficBytes()

        fun fmtTraffic(bytes: Long): String {
            val mb = bytes / (1024.0 * 1024.0)
            return if (mb >= 1024.0) {
                String.format(java.util.Locale.US, "%.2f GB", mb / 1024.0)
            } else {
                String.format(java.util.Locale.US, "%.1f MB", mb)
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
        tvGridDailyTraffic?.text = when (lang) {
            "az" -> "Günlük: $dayStr"
            "en" -> "Today: $dayStr"
            else -> "За день: $dayStr"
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

        tvGridTelemetry?.text = "$speedStr • $courseStr • $netName • ${br}k"
        tvBottomTelemetry?.text = "$speedStr • $courseStr • $dayStr • $netName • ${br}k$saveLabel"
    }

    private fun startGpsSpeedUpdates() {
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
            updateRightDashboardClockAndTelemetry()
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
        playerContainer = findViewById(R.id.playerContainer)
        stationsHeader = findViewById(R.id.stationsHeader)
        controlsRow = findViewById(R.id.controlsRow)
        volumeRow = findViewById(R.id.volumeRow)

        gridThemeContainer = findViewById(R.id.gridThemeContainer)
        tvGridHeaderWeather = findViewById(R.id.tvGridHeaderWeather)
        vpGridPages = findViewById(R.id.vpGridPages)
        tvGridPageIndicator = findViewById(R.id.tvGridPageIndicator)
        tvGridTelemetry = findViewById(R.id.tvGridTelemetry)
        tvGridNowStation = findViewById(R.id.tvGridNowStation)
        btnGridPrev = findViewById(R.id.btnGridPrev)
        btnGridPlayPause = findViewById(R.id.btnGridPlayPause)
        btnGridNext = findViewById(R.id.btnGridNext)
        tvGridDailyTraffic = findViewById(R.id.tvGridDailyTraffic)
        tvBottomTelemetry = findViewById(R.id.tvBottomTelemetry)

        vpGridPages?.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (prefs.layoutStyle == 1) {
                val newW = right - left
                val newH = bottom - top
                val oldW = oldRight - oldLeft
                val oldH = oldBottom - oldTop
                if (newW > 0 && newH > 0 && (newW != oldW || newH != oldH)) {
                    rebuildTileGridPages(force = false)
                }
            }
        }

        findViewById<View>(R.id.dashTrafficCard)?.setOnLongClickListener {
            prefs.resetDailyTraffic()
            updateRightDashboardClockAndTelemetry()
            showTrafficResetToast()
            true
        }
        tvDashNetStatus = findViewById(R.id.tvDashNetStatus)
        tvDashBitrateStatus = findViewById(R.id.tvDashBitrateStatus)
        playerEqWave = findViewById(R.id.playerEqWave)
        coverMarkContainer = findViewById(R.id.coverMarkContainer)
        coverSplitTrafficBox = findViewById(R.id.coverSplitTrafficBox)
        tvCoverTrafficLabel = findViewById(R.id.tvCoverTrafficLabel)
        tvCoverTrafficValue = findViewById(R.id.tvCoverTrafficValue)
        tvCoverSplitOnline = findViewById(R.id.tvCoverSplitOnline)
        tvUpdateBadge = findViewById(R.id.tvUpdateBadge)
        tvUpdateBadge?.setOnClickListener {
            val info = UpdateChecker.availableUpdate ?: return@setOnClickListener
            UpdateChecker.startDownloadAndInstall(this, info)
        }

        coverSplitTrafficBox?.setOnLongClickListener {
            prefs.resetDailyTraffic()
            updateRightDashboardClockAndTelemetry()
            showTrafficResetToast()
            true
        }

        tvGridDailyTraffic?.setOnLongClickListener {
            prefs.resetDailyTraffic()
            updateRightDashboardClockAndTelemetry()
            showTrafficResetToast()
            true
        }

        weatherWidgetBox.setOnClickListener { showWeatherDialog() }
        tvGridHeaderWeather?.setOnClickListener { showWeatherDialog() }

        val togglePlayPause = {
            val c = mediaController
            if (c != null) {
                if (c.isPlaying) {
                    c.pause()
                } else {
                    c.prepare()
                    c.play()
                }
            }
        }

        btnPlayPause.setOnClickListener { togglePlayPause() }
        btnGridPlayPause?.setOnClickListener { togglePlayPause() }

        btnPrev.setOnClickListener { mediaController?.seekToPreviousMediaItem() }
        btnGridPrev?.setOnClickListener { mediaController?.seekToPreviousMediaItem() }

        btnNext.setOnClickListener { mediaController?.seekToNextMediaItem() }
        btnGridNext?.setOnClickListener { mediaController?.seekToNextMediaItem() }

        btnToggleExtra.setOnClickListener {
            prefs.showFavoritesOnly = false
            prefs.showExtraStations = !prefs.showExtraStations
            reloadStationListAndService()
        }

        btnFilterFavorites.setOnClickListener {
            if (!prefs.showFavoritesOnly && prefs.favoriteStationIds.isEmpty()) {
                val msg = tr(
                    "Seçilmişlər siyahısı hələ boşdur — ☆ düyməsinə toxunun",
                    "Список избранных пока пуст — нажмите ☆ чтобы добавить канал",
                    "Favorites list is empty — tap ☆ to add a station"
                )
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            prefs.showFavoritesOnly = !prefs.showFavoritesOnly
            reloadStationListAndService()
        }

        btnAddCurrentFav.setOnClickListener {
            val cur = stations.getOrNull(stationAdapter.activeIndex) ?: return@setOnClickListener
            val added = prefs.toggleFavorite(cur.id)
            refreshGroupButtonsUi()
            val msg = if (added) "★ ${cur.name}" else "☆ ${cur.name}"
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
        if (prefs.layoutStyle == 1) {
            rebuildTileGridPages(force = true)
        }
        RadioService.reloadPlaylist(this)
        val idx = (mediaController?.currentMediaItemIndex ?: 0).coerceIn(0, stations.lastIndex.coerceAtLeast(0))
        updateUiForStation(idx, instantScroll = true)
        refreshGroupButtonsUi()
        updateRightDashboardClockAndTelemetry()
    }

    private fun refreshGroupButtonsUi() {
        val lang = prefs.languageCode
        val accent = Color.parseColor("#3B82F6")
        val normalText = ContextCompat.getColor(this, R.color.text_primary)

        findViewById<TextView>(R.id.tvStationsSectionTitle)?.text = when (lang) {
            "az" -> "Radiostansiyalar"
            "en" -> "Radio Stations"
            else -> "Радиостанции"
        }

        val extraLabel = when (lang) {
            "az" -> if (prefs.showExtraStations && !prefs.showFavoritesOnly) "✓ Əlavə kanallar" else "+ Əlavə kanallar"
            "en" -> if (prefs.showExtraStations && !prefs.showFavoritesOnly) "✓ Extra channels" else "+ Extra channels"
            else -> if (prefs.showExtraStations && !prefs.showFavoritesOnly) "✓ Доп. каналы" else "+ Доп. каналы"
        }
        btnToggleExtra.text = extraLabel
        btnToggleExtra.setTextColor(if (prefs.showExtraStations && !prefs.showFavoritesOnly) accent else normalText)

        val favsLabel = when (lang) {
            "az" -> if (prefs.showFavoritesOnly) "★ Seçilmişlər ✓" else "★ Seçilmişlər"
            "en" -> if (prefs.showFavoritesOnly) "★ Favorites ✓" else "★ Favorites"
            else -> if (prefs.showFavoritesOnly) "★ Избранные ✓" else "★ Избранные"
        }
        btnFilterFavorites.text = favsLabel
        btnFilterFavorites.setTextColor(if (prefs.showFavoritesOnly) accent else normalText)

        val cur = stations.getOrNull(stationAdapter.activeIndex)
        val isFav = cur != null && prefs.isFavorite(cur.id)
        btnAddCurrentFav.text = when (lang) {
            "az" -> if (isFav) "★ Seçilmişdə" else "☆ Seçilmişə"
            "en" -> if (isFav) "★ Favorited" else "☆ Favorite"
            else -> if (isFav) "★ В избр." else "☆ В избр."
        }

        btnEditStations.text = when (lang) {
            "az" -> "Dəyişdir"
            "en" -> "Edit"
            else -> "Изменить"
        }
    }

    private fun setupStationList() {
        lastGridLayoutStyle = prefs.layoutStyle
        stations = StationRepository.loadStations(this)
        tvStationCount.text = stations.size.toString()

        stationAdapter = StationAdapter(
            stations = stations,
            isGridMode = false,
            onSelect = { index -> selectStationByIndex(index) },
            onOrderChanged = null
        )

        layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvStations.layoutManager = layoutManager
        rvStations.adapter = stationAdapter
        rvStations.overScrollMode = View.OVER_SCROLL_NEVER
        rvStations.setPadding(0, 0, 0, 0)

        val startIdx = prefs.lastStationIndex.coerceIn(0, stations.lastIndex.coerceAtLeast(0))
        updateUiForStation(startIdx, instantScroll = true)
        refreshGroupButtonsUi()
    }

    private fun selectStationByIndex(index: Int) {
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

    private fun rebuildTileGridPages(force: Boolean = false) {
        val vp = vpGridPages ?: return
        if (stations.isEmpty()) return

        vp.post {
            val d = resources.displayMetrics.density
            val availW = vp.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
            val availH = vp.height.takeIf { it > 0 } ?: (resources.displayMetrics.heightPixels - (120 * d).toInt())

            if (!force && availW == lastGridViewportW && availH == lastGridViewportH && gridPagerAdapter != null) {
                return@post
            }
            lastGridViewportW = availW
            lastGridViewportH = availH

            val isPhoneLandscape = prefs.deviceProfile == "phone" &&
                resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

            val tileW = (108 * d).toInt().coerceAtLeast(1)
            val tileH = (if (isPhoneLandscape) 86 * d else 96 * d).toInt().coerceAtLeast(1)
            val minRows = if (isPhoneLandscape) 2 else 3

            val cols = max(3, availW / tileW)
            val rows = max(minRows, availH / tileH)
            val perPage = (cols * rows).coerceAtLeast(1)
            lastGridPerPage = perPage

            val pages = stations.chunked(perPage).map { it.toMutableList() }
            val activeId = stations.getOrNull(stationAdapter.activeIndex)?.id
            val playing = mediaController?.isPlaying ?: RadioService.isPlayingNow

            gridPagerAdapter = GridPagesAdapter(
                pages = pages,
                cols = cols,
                activeStationId = activeId,
                isPlaying = playing,
                onStationSelected = { selectedStation ->
                    val globalIdx = stations.indexOfFirst { it.id == selectedStation.id }
                    if (globalIdx >= 0) {
                        selectStationByIndex(globalIdx)
                    }
                },
                onPageOrderChanged = { pageIdx, reorderedPage ->
                    val startOffset = pageIdx * perPage
                    for (i in reorderedPage.indices) {
                        if (startOffset + i < stations.size) {
                            stations[startOffset + i] = reorderedPage[i]
                        }
                    }
                    StationRepository.saveStations(this, stations)
                    stationAdapter.updateStations(stations)
                    RadioService.reloadPlaylist(this)
                }
            )
            vp.adapter = gridPagerAdapter

            val activePage = (stationAdapter.activeIndex / perPage).coerceIn(0, pages.lastIndex)
            vp.setCurrentItem(activePage, false)
            tvGridPageIndicator?.text = "${activePage + 1} / ${pages.size}"

            vp.unregisterOnPageChangeCallback(gridPageCallback)
            vp.registerOnPageChangeCallback(gridPageCallback)
        }
    }

    private val gridPageCallback = object : ViewPager2.OnPageChangeCallback() {
        override fun onPageSelected(position: Int) {
            val total = gridPagerAdapter?.itemCount ?: 1
            tvGridPageIndicator?.text = "${position + 1} / $total"
        }
    }

    inner class GridPagesAdapter(
        private val pages: List<MutableList<Station>>,
        private val cols: Int,
        private var activeStationId: String?,
        private var isPlaying: Boolean,
        private val onStationSelected: (Station) -> Unit,
        private val onPageOrderChanged: (Int, List<Station>) -> Unit
    ) : RecyclerView.Adapter<GridPagesAdapter.PageVH>() {

        private val pageAdapters = mutableMapOf<Int, StationAdapter>()

        fun updatePlaybackState(stationId: String?, playing: Boolean) {
            activeStationId = stationId
            isPlaying = playing
            pageAdapters.values.forEach {
                it.activeStationId = stationId
                it.isPlaying = playing
            }
        }

        inner class PageVH(val rv: RecyclerView) : RecyclerView.ViewHolder(rv)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageVH {
            val rv = RecyclerView(parent.context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                overScrollMode = View.OVER_SCROLL_NEVER
                clipToPadding = false
            }
            return PageVH(rv)
        }

        override fun onBindViewHolder(holder: PageVH, position: Int) {
            val pageItems = pages[position]
            val pageAdapter = StationAdapter(
                stations = pageItems,
                isGridMode = true,
                onSelect = { localIdx ->
                    pageItems.getOrNull(localIdx)?.let { onStationSelected(it) }
                },
                onOrderChanged = { updatedList ->
                    val pagePos = holder.bindingAdapterPosition
                    if (pagePos != RecyclerView.NO_POSITION) {
                        onPageOrderChanged(pagePos, updatedList)
                    }
                }
            )
            pageAdapter.activeStationId = this@GridPagesAdapter.activeStationId
            pageAdapter.isPlaying = this@GridPagesAdapter.isPlaying

            pageAdapters[position] = pageAdapter
            holder.rv.layoutManager = GridLayoutManager(holder.itemView.context, cols)
            holder.rv.adapter = pageAdapter

            val touchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
                ItemTouchHelper.UP or ItemTouchHelper.DOWN or ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT,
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
                        pageAdapter.moveItem(from, to)
                        return true
                    }
                    return false
                }

                override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}
            })
            touchHelper.attachToRecyclerView(holder.rv)
        }

        override fun getItemCount(): Int = pages.size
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
            tvGridHeaderWeather?.visibility = View.GONE
            return
        }
        val isPhoneLandscape = prefs.deviceProfile == "phone" &&
            resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        if (prefs.layoutStyle == 1) {
            weatherWidgetBox.visibility = View.GONE
            tvGridHeaderWeather?.visibility = View.VISIBLE
        } else {
            weatherWidgetBox.visibility = if (isPhoneLandscape) View.GONE else View.VISIBLE
            tvGridHeaderWeather?.visibility = View.GONE
        }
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
            updateGridHeaderWeatherText()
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
            Toast.makeText(
                this,
                tr(
                    "Tətbiq tapılmadı",
                    "Приложение не найдено",
                    "App not found"
                ),
                Toast.LENGTH_SHORT
            ).show()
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
                tr("tətbiq", "приложение", "app")
            }
            AlertDialog.Builder(this)
                .setTitle(
                    tr(
                        "$appLabel üzərində üzən panel",
                        "Плавающая панель поверх $appLabel",
                        "Floating panel over $appLabel"
                    )
                )
                .setMessage(
                    tr(
                        "$appLabel açıldıqda radio idarəetmə panelinin solda görünməsi üçün RadioAz-a digər tətbiqlərin üzərində göstərməyə icazə verin.",
                        "Разрешите RadioAz отображаться поверх других окон, чтобы панель управления радио появлялась слева при запуске $appLabel.",
                        "Allow RadioAz to display over other apps so the radio control panel appears on the left when launching $appLabel."
                    )
                )
                .setPositiveButton(tr("İcazə ver", "Разрешить", "Allow")) { _, _ ->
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
                .setNegativeButton(tr("Yenə də aç", "Всё равно открыть", "Open anyway")) { _, _ ->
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
        val clearLabel = when (prefs.languageCode) {
            "az" -> "Yuva təmizlə"
            "en" -> "Clear slot"
            else -> "Очистить слот"
        }
        labels.add(0, clearLabel)

        val slotTitle = when (prefs.languageCode) {
            "az" -> "Yuva $slot"
            "en" -> "Slot $slot"
            else -> "Слот $slot"
        }

        AlertDialog.Builder(this)
            .setTitle(slotTitle)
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
            Toast.makeText(
                this,
                tr(
                    "Ekvalayzer əlçatan deyil",
                    "Эквалайзер недоступен",
                    "Equalizer unavailable"
                ),
                Toast.LENGTH_SHORT
            ).show()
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
            "Rock" to floatArrayOf(0.55f, 0.25f, -0.15f, 0.30f, 0.60f),
            "Pop" to floatArrayOf(-0.15f, 0.30f, 0.50f, 0.25f, -0.10f),
            "Bass" to floatArrayOf(0.80f, 0.55f, 0.10f, 0.0f, 0.0f),
            "Vocal" to floatArrayOf(-0.20f, 0.10f, 0.55f, 0.45f, 0.15f)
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
                }
            }
            presetRow.addView(btn)
        }
        container.addView(presetRow)

        for (i in 0 until bands) {
            val freqHz = eq.getCenterFreq(i.toShort()) / 1000
            val hzUnit = tr("Hs", "Гц", "Hz")
            val khzUnit = tr("kHs", "кГц", "kHz")
            val label = if (freqHz >= 1000) "${freqHz / 1000} $khzUnit" else "$freqHz $hzUnit"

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

        val lang = prefs.languageCode
        AlertDialog.Builder(this)
            .setTitle(when (lang) { "az" -> "Ekvalayzer"; "en" -> "Equalizer"; else -> "Эквалайзер" })
            .setView(container)
            .setPositiveButton(when (lang) { "az" -> "Bağla"; "en" -> "Close"; else -> "Закрыть" }, null)
            .setNeutralButton(when (lang) { "az" -> "Sıfırla"; "en" -> "Reset"; else -> "Сброс" }) { _, _ ->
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
        val curId = stations.getOrNull(stationAdapter.activeIndex)?.id
        gridPagerAdapter?.updatePlaybackState(curId, playing)

        val iconRes = if (playing) R.drawable.ic_pause else R.drawable.ic_play
        btnPlayPause.setImageResource(iconRes)
        btnGridPlayPause?.setImageResource(iconRes)

        val statusText = if (playing) "ONLINE" else "PAUSED"
        val statusColor = if (playing) Color.parseColor("#76FF03") else Color.parseColor("#CBD5E1")
        tvCoverOnline.text = statusText
        tvCoverOnline.setTextColor(statusColor)
        tvCoverSplitOnline?.text = statusText
        tvCoverSplitOnline?.setTextColor(statusColor)
    }

    private fun updateUiForStation(index: Int, instantScroll: Boolean = false) {
        if (index !in stations.indices) return
        val station = stations[index]
        val accentInt = station.accentColorInt()
        val playing = mediaController?.isPlaying ?: RadioService.isPlayingNow

        stationAdapter.activeIndex = index
        gridPagerAdapter?.updatePlaybackState(station.id, playing)

        if (prefs.layoutStyle == 1) {
            val totalPages = gridPagerAdapter?.itemCount ?: 1
            val targetPage = (index / lastGridPerPage.coerceAtLeast(1)).coerceIn(0, totalPages - 1)
            if (vpGridPages?.currentItem != targetPage) {
                vpGridPages?.setCurrentItem(targetPage, !instantScroll)
            }
        } else {
            centerStationInCarousel(index, instant = instantScroll)
        }

        refreshGroupButtonsUi()
        applyAmbientBackground(accentInt, animate = true)
        playerEqWave?.setAccentColor(accentInt)
        updateRightDashboardClockAndTelemetry()

        tvStationTitle.text = station.name
        tvGridNowStation?.text = station.name
        tvTrackTitle.text = station.subtitle

        val bg = GradientDrawable().apply {
            cornerRadius = (26 * resources.displayMetrics.density)
            setColor(accentInt)
        }
        coverBox.background = bg

        val expectedTag = "${station.id}_${station.logoUrl}"
        ivCoverLogo.tag = expectedTag
        ivCoverLogo.visibility = View.GONE
        tvCoverMark.visibility = View.VISIBLE
        tvCoverMark.text = station.displayMark()
        tvCoverFm.visibility = if (station.isFrequencyMark()) View.VISIBLE else View.GONE

        LogoLoader.load(this, station) { bmp ->
            if (ivCoverLogo.tag == expectedTag && bmp != null) {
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

            updateUiForStation(controller.currentMediaItemIndex, instantScroll = true)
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

    private fun currentReleaseNotes(): String {
        return when (prefs.languageCode) {
            "az" -> "RadioAz 2.0: telefon ekranının çevrilməsi düzəldildi və menyu tam tərcümə olundu."
            "en" -> "RadioAz 2.0: fixed phone screen rotation in tile grid & classic mode, and completed menu translations."
            else -> "RadioAz 2.0: исправлен поворот экрана на телефоне в плитках и классике, завершён перевод меню."
        }
    }

    private fun maybeShowWhatsNewOrFirstLaunch() {
        if (!prefs.firstLaunchDone) {
            prefs.lastSeenVersionCode = BuildConfig.VERSION_CODE
            showFirstLaunchLanguageDialog()
            return
        }
        val currentCode = BuildConfig.VERSION_CODE
        if (prefs.lastSeenVersionCode < currentCode) {
            prefs.lastSeenVersionCode = currentCode
            val notes = currentReleaseNotes().trim()
            if (notes.isNotEmpty()) {
                showWhatsNewDialog(notes)
            }
        }
    }

    private fun showWhatsNewDialog(notes: String) {
        val lang = prefs.languageCode
        val title = when (lang) {
            "az" -> "Yeniliklər (${BuildConfig.VERSION_NAME})"
            "en" -> "What's New (${BuildConfig.VERSION_NAME})"
            else -> "Что нового (${BuildConfig.VERSION_NAME})"
        }
        val okBtn = when (lang) {
            "az" -> "Əla!"
            "en" -> "Great!"
            else -> "Отлично!"
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(notes)
            .setPositiveButton(okBtn, null)
            .show()
    }

    private fun showFirstLaunchLanguageDialog() {
        val options = arrayOf("Azərbaycanca", "Русский", "English")
        val codes = arrayOf("az", "ru", "en")
        val initialIdx = codes.indexOf(prefs.languageCode).coerceAtLeast(0)

        AlertDialog.Builder(this)
            .setTitle("Dil seçin / Выберите язык / Language")
            .setCancelable(false)
            .setSingleChoiceItems(options, initialIdx) { dlg, which ->
                val chosenLang = codes.getOrElse(which) { "az" }
                prefs.languageCode = chosenLang
                prefs.applyLanguage()
                dlg.dismiss()
                showFirstLaunchProfileDialog(chosenLang)
            }
            .setPositiveButton("OK") { dlg, _ ->
                val checkedPos = (dlg as? AlertDialog)?.listView?.checkedItemPosition ?: initialIdx
                val chosenLang = codes.getOrElse(checkedPos) { "az" }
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
                prefs.deviceProfile = if (whichOrDefault(checkedPos, defaultIdx) == 0) "phone" else "car"
                prefs.firstLaunchDone = true
                updateResponsiveDashboardVisibility()
                refreshWeather(force = false)
                dlg.dismiss()
            }
            .show()
    }

    private fun whichOrDefault(checkedPos: Int, defaultIdx: Int): Int {
        return if (checkedPos >= 0) checkedPos else defaultIdx
    }

    private fun ensureGridHeaderUpdateBadge(): TextView? {
        if (gridUpdateBadge != null) return gridUpdateBadge
        val weatherTv = tvGridHeaderWeather ?: return null
        val parent = weatherTv.parent as? ViewGroup ?: return null

        val d = resources.displayMetrics.density
        val badge = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            setPadding((8 * d).toInt(), (2 * d).toInt(), (8 * d).toInt(), (2 * d).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 10 * d
                setColor(Color.parseColor("#E53935"))
            }
            visibility = View.GONE
            setOnClickListener {
                val info = UpdateChecker.availableUpdate ?: return@setOnClickListener
                UpdateChecker.startDownloadAndInstall(this@MainActivity, info)
            }
        }

        if (parent is LinearLayout) {
            if (parent.orientation == LinearLayout.HORIZONTAL) {
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginStart = (8 * d).toInt()
                }
                badge.layoutParams = lp
                parent.addView(badge)
            } else {
                val idx = parent.indexOfChild(weatherTv).coerceAtLeast(0)
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = (4 * d).toInt()
                }
                badge.layoutParams = lp
                parent.addView(badge, idx + 1)
            }
            gridUpdateBadge = badge
        }
        return gridUpdateBadge
    }

    private fun startBlinkAnimation(view: View) {
        view.clearAnimation()
        val anim = AlphaAnimation(1.0f, 0.2f).apply {
            duration = 550L
            repeatMode = Animation.REVERSE
            repeatCount = Animation.INFINITE
        }
        view.startAnimation(anim)
    }

    private fun applyUpdateBadge(info: ReleaseUpdateInfo) {
        val label = "↑ ${info.versionName}"

        tvUpdateBadge?.let { badge ->
            badge.text = label
            badge.visibility = View.VISIBLE
            startBlinkAnimation(badge)
        }

        if (prefs.layoutStyle == 1) {
            ensureGridHeaderUpdateBadge()?.let { gBadge ->
                gBadge.text = label
                gBadge.visibility = View.VISIBLE
                startBlinkAnimation(gBadge)
            }
        }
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
