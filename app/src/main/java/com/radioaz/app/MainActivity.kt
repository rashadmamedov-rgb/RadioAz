package com.radioaz.app

import android.Manifest
import android.animation.ValueAnimator
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.database.ContentObserver
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.InputType
import android.text.TextUtils
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.AlphaAnimation
import android.view.animation.Animation
import android.view.animation.LinearInterpolator
import android.widget.Button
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
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.graphics.ColorUtils
import androidx.media3.common.MediaItem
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
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

class MainActivity : AppCompatActivity() {

    private companion object {
        const val TRIP_PAUSE_PROMPT_THRESHOLD_MS = 10L * 60L * 1000L // 10 минут
        const val TOTAL_CHANNELS_COUNT = 48
        const val ELECTRIC_BLUE_BITRATE = "#00E5FF"
    }

    private enum class TelemetryIconType {
        SPEED, COURSE, NETWORK, DAY_TRAFFIC, MONTH_TRAFFIC, TRIP
    }

    private data class TelemetryColumnUi(
        val container: LinearLayout,
        val labelTv: TextView,
        val resetIconTv: TextView?,
        val valueTv: TextView
    )

    private data class TelemetryCardUi(
        val card: LinearLayout,
        val speedCol: TelemetryColumnUi,
        val tripDistCol: TelemetryColumnUi,
        val tripTimeCol: TelemetryColumnUi,
        val tripMaxCol: TelemetryColumnUi,
        val courseCol: TelemetryColumnUi,
        val networkCol: TelemetryColumnUi,
        val dayCol: TelemetryColumnUi,
        val monthCol: TelemetryColumnUi
    )

    private data class CompactTripBarUi(
        val bar: LinearLayout,
        val titleTv: TextView,
        val resetBtn: TextView,
        val distLabelTv: TextView,
        val distValueTv: TextView,
        val timeLabelTv: TextView,
        val timeValueTv: TextView,
        val maxLabelTv: TextView,
        val maxValueTv: TextView
    )

    private data class WideRightTelemetryUi(
        val root: LinearLayout,
        val speedLabelTv: TextView,
        val speedValueTv: TextView,
        val gpsHintTv: TextView,
        val courseLabelTv: TextView,
        val courseValueTv: TextView,
        val dayLabelTv: TextView,
        val dayValueTv: TextView,
        val dayResetIconTv: TextView,
        val monthLabelTv: TextView,
        val monthValueTv: TextView,
        val monthResetIconTv: TextView,
        val netMainTv: TextView,
        val netSubTv: TextView,
        val tripTitleTv: TextView,
        val tripResetBtn: TextView,
        val tripDistLabelTv: TextView,
        val tripDistValueTv: TextView,
        val tripTimeLabelTv: TextView,
        val tripTimeValueTv: TextView,
        val tripMaxLabelTv: TextView,
        val tripMaxValueTv: TextView
    )

    private inner class CarTunerVisualizerView(context: Context) : View(context) {
        private val barCount = 32
        private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = Paint.Cap.ROUND
            style = Paint.Style.FILL
        }
        private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#6694A3B8")
            strokeCap = Paint.Cap.ROUND
        }
        private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

        private var accentColor: Int = Color.parseColor("#EC4899")
        private var animatedEnergy: Float = 0.25f
        private var targetEnergy: Float = 0.25f

        fun setAccent(color: Int) {
            accentColor = color
            invalidate()
        }

        fun setPlayingActive(playing: Boolean) {
            targetEnergy = if (playing) 1.0f else 0.14f
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (width <= 0 || height <= 0) return

            val d = resources.displayMetrics.density
            val phaseSec = SystemClock.uptimeMillis() / 1000.0
            animatedEnergy += (targetEnergy - animatedEnergy) * 0.28f

            val scaleLabelH = 13f * d
            val waveBottom = (height - scaleLabelH - 5f * d).coerceAtLeast(14f * d)
            val waveTop = 2f * d
            val maxBarH = (waveBottom - waveTop).coerceAtLeast(8f * d)

            val padH = 4f * d
            val availW = (width - padH * 2f).coerceAtLeast(24f)
            val stepW = availW / barCount
            val barW = (stepW * 0.52f).coerceIn(2f * d, 6.5f * d)

            val activeColor = ColorUtils.blendARGB(accentColor, Color.WHITE, 0.24f)
            val dimColor = ColorUtils.setAlphaComponent(accentColor, 135)

            for (i in 0 until barCount) {
                val normPos = i.toFloat() / (barCount - 1).coerceAtLeast(1)
                val centerEnvelope = 0.45f + 0.55f * sin(normPos * Math.PI).toFloat()
                val wave1 = 0.5f + 0.5f * sin(phaseSec * 5.4 + i * 0.48).toFloat()
                val wave2 = 0.5f + 0.5f * cos(phaseSec * 8.1 - i * 0.33).toFloat()
                val rawAmp = (0.28f + 0.72f * (0.6f * wave1 + 0.4f * wave2)) *
                    centerEnvelope *
                    (0.18f + 0.82f * animatedEnergy)
                val barH = max(3f * d, maxBarH * rawAmp.coerceIn(0.08f, 1.0f))

                val cx = padH + (i + 0.5f) * stepW
                val left = cx - barW / 2f
                val right = cx + barW / 2f
                val top = waveBottom - barH

                barPaint.color = if (rawAmp > 0.52f) activeColor else dimColor
                canvas.drawRoundRect(
                    RectF(left, top, right, waveBottom),
                    barW / 2f,
                    barW / 2f,
                    barPaint
                )
            }

            val tickYTop = waveBottom + 2f * d
            val totalTicks = 25
            for (t in 0 until totalTicks) {
                val frac = t.toFloat() / (totalTicks - 1)
                val tx = padH + frac * availW
                val isMajor = t == 0 || t == totalTicks / 2 || t == totalTicks - 1
                val tickH = if (isMajor) 5f * d else 2.8f * d
                tickPaint.strokeWidth = if (isMajor) 1.4f * d else 0.9f * d
                canvas.drawLine(tx, tickYTop, tx, tickYTop + tickH, tickPaint)
            }

            labelPaint.textSize = 9.5f * d
            val baseY = height - 1.5f * d
            labelPaint.textAlign = Paint.Align.LEFT
            canvas.drawText("87.5", padH, baseY, labelPaint)
            labelPaint.textAlign = Paint.Align.CENTER
            canvas.drawText("101.3", padH + availW * 0.5f, baseY, labelPaint)
            labelPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText("108.0 FM", width - padH, baseY, labelPaint)
        }
    }

    private data class CarTunerDeckUi(
        val root: LinearLayout,
        val visualizerView: CarTunerVisualizerView,
        val freqValueTv: TextView,
        val statusBadgeTv: TextView
    )

    private lateinit var prefs: Prefs
    private lateinit var audioManager: AudioManager
    private lateinit var stationAdapter: StationAdapter
    private lateinit var layoutManager: LinearLayoutManager
    private var stations: MutableList<Station> = mutableListOf()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null

    private lateinit var mainRoot: View
    private lateinit var topLogoWave: AzWaveView
    private var bgWaveView: AzWaveView? = null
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

    private var wideTelemetryPanel: LinearLayout? = null
    private var stationsHeader: View? = null
    private var stationsHeaderRow1: LinearLayout? = null
    private var stationsHeaderRow2: LinearLayout? = null
    private var stationsHeaderSpacer: View? = null
    private var controlsRow: View? = null
    private var volumeRow: View? = null
    private var tvCoverStreamBitrate: TextView? = null
    private var carTunerDeckUi: CarTunerDeckUi? = null
    private var tvUpdateBadge: TextView? = null
    private var gridUpdateBadge: TextView? = null
    private var tvBottomTelemetry: TextView? = null
    private var btnRoadNavigator: TextView? = null

    private var gridThemeContainer: View? = null
    private var tvGridHeaderWeather: TextView? = null
    private var vpGridPages: ViewPager2? = null
    private var tvGridPageIndicator: TextView? = null
    private var tvGridTelemetry: TextView? = null
    private var tvGridNowStation: TextView? = null
    private var tvGridNowTrack: TextView? = null
    private var gridStationScrollAnimator: ValueAnimator? = null
    private var lastAppliedGridStationText: String? = null
    private var gridTrackScrollAnimator: ValueAnimator? = null
    private var lastAppliedGridTrackText: String? = null
    private var btnGridFavFilter: TextView? = null
    private var btnGridAddFav: TextView? = null
    private var btnGridStations: TextView? = null
    private var btnGridExtra: TextView? = null
    private var btnGridEdit: TextView? = null
    private var btnGridPrev: ImageButton? = null
    private var btnGridPlayPause: ImageButton? = null
    private var btnGridNext: ImageButton? = null
    private var tvGridDailyTraffic: TextView? = null
    private var gridPagerAdapter: GridPagesAdapter? = null
    private var lastGridLayoutStyle: Int = -1
    private var lastGridPerPage: Int = 1
    private var lastGridViewportW: Int = -1
    private var lastGridViewportH: Int = -1
    private var lastCenteredGridStationId: String? = null
    private var gridAnchorStationId: String? = null
    private var isUpdatingGridPageProgrammatically: Boolean = false

    private var gridTelemetryCard: TelemetryCardUi? = null
    private var gridTripResetBtn: TextView? = null
    private var classicBottomTelemetryCard: TelemetryCardUi? = null
    private var classicBottomTripBar: CompactTripBarUi? = null
    private var wideRightTelemetryUi: WideRightTelemetryUi? = null

    private var trackScrollAnimator: ValueAnimator? = null
    private var coverMarkScrollAnimator: ValueAnimator? = null
    private var lastAppliedTrackText: String? = null
    private var lastAppliedTrackCarMode: Boolean? = null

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

    private var tripDayKey: String = currentDayKey()
    private var tripDistanceMeters: Double = 0.0
    private var tripMovingTimeMs: Long = 0L
    private var tripMaxSpeedKmh: Int = 0
    private var lastTripTickMs: Long = 0L
    private var lastTripLocation: Location? = null
    private var tripPausePromptShownForCurrentStop = false
    private var tripPromptDialog: AlertDialog? = null

    private var airTimeMs: Long = 0L
    private var lastAirTickMs: Long = 0L

    private var currentAmbientTopColor: Int = Color.parseColor("#140C18")
    private var ambientAnimator: ValueAnimator? = null

    private var latestWeather: WeatherInfo? = null
    private val clockHandler = Handler(Looper.getMainLooper())
    private val clockRunnable = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            ensureTripDayFresh(now)

            if (lastAirTickMs > 0L) {
                val delta = (now - lastAirTickMs).coerceIn(0L, 5_000L)
                val playing = mediaController?.isPlaying ?: RadioService.isPlayingNow
                if (playing) {
                    airTimeMs += delta
                }
            }
            lastAirTickMs = now

            val movingNow = isCurrentlyMoving(now)
            if (movingNow && lastTripTickMs > 0L) {
                val moveDelta = (now - lastTripTickMs).coerceIn(0L, 5_000L)
                tripMovingTimeMs += moveDelta
            }
            lastTripTickMs = now

            if (movingNow || lastTripTickMs > 0L) {
                persistTripSessionState(now)
            }

            if (::tvWeatherLocationDate.isInitialized) {
                tvWeatherLocationDate.text = WeatherHelper.formatCityDateTime(this@MainActivity)
            }
            updateGridHeaderWeatherText()
            updateRightDashboardClockAndTelemetry()
            carTunerDeckUi?.visualizerView?.let { wave ->
                if (wave.visibility == View.VISIBLE) {
                    wave.invalidate()
                }
            }
            clockHandler.postDelayed(this, 80L)
        }
    }

    private fun updateChannelCounterDisplay() {
        val countToShow = maxOf(stations.size, TOTAL_CHANNELS_COUNT)
        tvStationCount.text = countToShow.toString()
    }

    private fun showFatalErrorDialog(title: String, throwable: Throwable) {
        val stack = Log.getStackTraceString(throwable)
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("RadioAz Crash", stack))
        } catch (_: Exception) {
        }
        try {
            AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(stack.take(2800))
                .setPositiveButton("Скопировать") { _, _ ->
                    try {
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("RadioAz Crash", stack))
                    } catch (_: Exception) {
                    }
                }
                .show()
        } catch (_: Exception) {
        }
    }

    private fun currentDayKey(): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }

    private fun hasAccumulatedTripData(): Boolean {
        return tripDistanceMeters >= 5.0 || tripMovingTimeMs >= 5_000L || tripMaxSpeedKmh >= 3
    }

    private fun resetTripSessionCounters(
        dayKey: String = currentDayKey(),
        clearPersisted: Boolean = true,
        showToast: Boolean = false
    ) {
        tripDayKey = dayKey
        tripDistanceMeters = 0.0
        tripMovingTimeMs = 0L
        tripMaxSpeedKmh = 0
        lastTripLocation = null
        currentSpeedKmh = null
        currentBearingDeg = null
        tripPausePromptShownForCurrentStop = false
        if (clearPersisted && ::prefs.isInitialized) {
            prefs.clearTripSession()
            prefs.saveTripSession(
                dayKey = tripDayKey,
                distanceMeters = 0.0,
                movingTimeMs = 0L,
                maxSpeedKmh = 0,
                elapsedRealtimeMs = SystemClock.elapsedRealtime(),
                wallClockMs = System.currentTimeMillis()
            )
        }
        updateRightDashboardClockAndTelemetry()
        if (showToast) {
            Toast.makeText(
                this,
                tr(
                    "GPS səfər göstəriciləri sıfırlandı",
                    "Показатели GPS поездки обнулены",
                    "GPS trip counters reset"
                ),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun initOrRestoreTripSession(nowWallMs: Long = System.currentTimeMillis()) {
        if (!::prefs.isInitialized) return
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowWallMs))
        val saved = prefs.loadTripSession()

        if (saved == null || saved.dayKey != today) {
            resetTripSessionCounters(today, clearPersisted = true, showToast = false)
            return
        }

        tripDayKey = saved.dayKey
        tripDistanceMeters = saved.distanceMeters.coerceAtLeast(0.0)
        tripMovingTimeMs = saved.movingTimeMs.coerceAtLeast(0L)
        tripMaxSpeedKmh = saved.maxSpeedKmh.coerceAtLeast(0)

        val pauseDurationMs = if (saved.lastWallClockMs > 0L && nowWallMs >= saved.lastWallClockMs) {
            nowWallMs - saved.lastWallClockMs
        } else {
            0L
        }

        if (pauseDurationMs > TRIP_PAUSE_PROMPT_THRESHOLD_MS && hasAccumulatedTripData()) {
            if (!tripPausePromptShownForCurrentStop) {
                tripPausePromptShownForCurrentStop = true
                showTripContinueOrResetDialog(pauseDurationMs)
            }
        } else {
            tripPausePromptShownForCurrentStop = false
        }

        persistTripSessionState(nowWallMs)
    }

    private fun showTripContinueOrResetDialog(pauseDurationMs: Long) {
        if (isFinishing || isDestroyed) return
        val minutesAway = max(1L, pauseDurationMs / 60_000L)
        val title = tr(
            "GPS səfər göstəriciləri",
            "Показатели поездки GPS",
            "GPS Trip Counters"
        )
        val message = tr(
            "Fasilə $minutesAway dəq çəkdi. Cari günün GPS göstəricilərini davam etdirək, yoxsa sıfırlayaq?",
            "Пауза составила $minutesAway мин. Продолжить текущие показатели GPS за сегодня или обнулить?",
            "Pause lasted $minutesAway min. Continue today's GPS trip counters or reset them?"
        )
        val continueBtn = tr("Davam et", "Продолжить", "Continue")
        val resetBtn = tr("Sıfırla", "Обнулить", "Reset")

        tripPromptDialog?.dismiss()
        tripPromptDialog = AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setCancelable(false)
            .setPositiveButton(continueBtn) { _, _ ->
                tripPausePromptShownForCurrentStop = false
                persistTripSessionState(System.currentTimeMillis())
                updateRightDashboardClockAndTelemetry()
            }
            .setNegativeButton(resetBtn) { _, _ ->
                resetTripSessionCounters(currentDayKey(), clearPersisted = true, showToast = true)
            }
            .create()
            .also { it.show() }
    }

    private fun persistTripSessionState(nowWallMs: Long = System.currentTimeMillis()) {
        if (!::prefs.isInitialized) return
        prefs.saveTripSession(
            dayKey = tripDayKey,
            distanceMeters = tripDistanceMeters,
            movingTimeMs = tripMovingTimeMs,
            maxSpeedKmh = tripMaxSpeedKmh,
            elapsedRealtimeMs = SystemClock.elapsedRealtime(),
            wallClockMs = nowWallMs
        )
    }

    private fun ensureTripDayFresh(nowMs: Long = System.currentTimeMillis()) {
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))
        if (today != tripDayKey) {
            tripPromptDialog?.dismiss()
            tripPromptDialog = null
            resetTripSessionCounters(today, clearPersisted = true, showToast = false)
        }
    }

    private fun isCurrentlyMoving(nowMs: Long = System.currentTimeMillis()): Boolean {
        val speed = currentSpeedKmh ?: 0
        if (speed >= 3) return true
        val loc = lastTripLocation ?: return false
        val ageMs = nowMs - loc.time
        return ageMs in 0L..4_000L && loc.hasSpeed() && loc.speed >= 0.8f
    }

    private val gpsListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            val nowMs = System.currentTimeMillis()
            ensureTripDayFresh(nowMs)

            val speedKmh = if (location.hasSpeed()) {
                val kmh = (location.speed * 3.6f).roundToInt().coerceAtLeast(0)
                if (kmh < 2) 0 else kmh
            } else {
                0
            }
            currentSpeedKmh = speedKmh

            if (speedKmh in 3..350 && speedKmh > tripMaxSpeedKmh) {
                tripMaxSpeedKmh = speedKmh
            }

            if (location.hasBearing() && speedKmh >= 3) {
                currentBearingDeg = ((location.bearing % 360f) + 360f) % 360f
            }

            val prev = lastTripLocation
            if (prev != null) {
                val segMeters = prev.distanceTo(location).toDouble()
                val accuracyOk = !location.hasAccuracy() || location.accuracy <= 35f
                val plausibleJump = segMeters < 2_500.0
                if (accuracyOk && plausibleJump && (segMeters >= 2.0 || speedKmh >= 3)) {
                    tripDistanceMeters += segMeters
                }
            }
            lastTripLocation = location

            persistTripSessionState(nowMs)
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

    private fun createTripResetButton(largeCarMode: Boolean): TextView {
        val d = resources.displayMetrics.density
        return TextView(this).apply {
            textSize = if (largeCarMode) 12.5f else 10.5f
            setTextColor(Color.parseColor("#FCA5A5"))
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                cornerRadius = 10 * d
                setColor(Color.parseColor("#387F1D1D"))
                setStroke((1 * d).toInt().coerceAtLeast(1), Color.parseColor("#88F87171"))
            }
            setPadding(
                (if (largeCarMode) 10 else 7) * d.toInt(),
                (if (largeCarMode) 4 else 2) * d.toInt(),
                (if (largeCarMode) 10 else 7) * d.toInt(),
                (if (largeCarMode) 4 else 2) * d.toInt()
            )
            setOnClickListener {
                resetTripSessionCounters(currentDayKey(), clearPersisted = true, showToast = true)
            }
        }
    }

    private fun createMiniTrafficResetIcon(
        sizeDp: Int,
        isMonthly: Boolean
    ): TextView {
        val d = resources.displayMetrics.density
        val px = (sizeDp * d).toInt().coerceAtLeast((16 * d).toInt())
        return TextView(this).apply {
            text = "↺"
            textSize = (sizeDp * 0.62f).coerceIn(10.5f, 15.5f)
            setTextColor(Color.parseColor("#FCA5A5"))
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(px, px).apply {
                marginStart = (4 * d).toInt()
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#407F1D1D"))
                setStroke((1 * d).toInt().coerceAtLeast(1), Color.parseColor("#88F87171"))
            }
            setOnClickListener {
                if (isMonthly) resetMonthlyTrafficAction() else resetDailyTrafficAction()
            }
        }
    }

    private fun triggerUpdateAction() {
        val info = UpdateChecker.availableUpdate
        if (info == null) {
            Toast.makeText(
                this,
                tr(
                    "Yeniləmə məlumatı yoxdur",
                    "Данные обновления не найдены",
                    "No update info available"
                ),
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val apkFile = findDownloadedApkFile(info)
        if (apkFile != null && apkFile.exists() && apkFile.length() > 100_000L) {
            launchApkInstallerSafely(apkFile)
        } else {
            try {
                UpdateChecker.startDownloadAndInstall(this, info)
            } catch (e: Exception) {
                Toast.makeText(
                    this,
                    tr(
                        "Yeniləmə xətası: ${e.message ?: "naməlum"}",
                        "Ошибка обновления: ${e.message ?: "неизвестно"}",
                        "Update error: ${e.message ?: "unknown"}"
                    ),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun findDownloadedApkFile(info: ReleaseUpdateInfo): File? {
        val candidates = mutableListOf<File>()
        getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)?.let { dir ->
            dir.listFiles()?.filter { it.name.endsWith(".apk", ignoreCase = true) }?.let { candidates.addAll(it) }
        }
        cacheDir.listFiles()?.filter { it.name.endsWith(".apk", ignoreCase = true) }?.let { candidates.addAll(it) }
        File(cacheDir, "updates").listFiles()?.filter { it.name.endsWith(".apk", ignoreCase = true) }?.let { candidates.addAll(it) }
        getExternalFilesDir(null)?.listFiles()?.filter { it.name.endsWith(".apk", ignoreCase = true) }?.let { candidates.addAll(it) }

        return candidates
            .filter {
                it.exists() &&
                    it.length() > 0L &&
                    it.name.contains(info.versionName, ignoreCase = true)
            }
            .maxByOrNull { it.lastModified() }
    }

    private fun launchApkInstallerSafely(apkFile: File) {
        try {
            val authority = "$packageName.fileprovider"
            val apkUri: Uri = FileProvider.getUriForFile(this, authority, apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                clipData = ClipData.newRawUri("RadioAz APK", apkUri)
            }

            val resolved = packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            if (resolved.isEmpty()) {
                Toast.makeText(
                    this,
                    tr(
                        "APK quraşdırıcı sistemdə tapılmadı",
                        "Системный установщик APK не найден на устройстве",
                        "System APK installer not found"
                    ),
                    Toast.LENGTH_LONG
                ).show()
                return
            }

            for (info in resolved) {
                val targetPkg = info.activityInfo?.packageName ?: continue
                grantUriPermission(targetPkg, apkUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(
                this,
                tr(
                    "Quraşdırıcı işə düşmədi: ${e.javaClass.simpleName}: ${e.message ?: ""}",
                    "Сбой запуска установщика: ${e.javaClass.simpleName}: ${e.message ?: ""}",
                    "Installer launch failed: ${e.javaClass.simpleName}: ${e.message ?: ""}"
                ),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun showTrafficResetToast(isMonthly: Boolean) {
        val msg = if (isMonthly) {
            tr(
                "Aylıq trafik sıfırlandı",
                "Месячный трафик сброшен",
                "Monthly traffic reset"
            )
        } else {
            tr(
                "Günlük trafik sıfırlandı",
                "Дневной трафик сброшен",
                "Daily traffic reset"
            )
        }
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun resetDailyTrafficAction() {
        prefs.resetDailyTraffic()
        updateRightDashboardClockAndTelemetry()
        showTrafficResetToast(isMonthly = false)
    }

    private fun resetMonthlyTrafficAction() {
        prefs.resetMonthlyTraffic()
        updateRightDashboardClockAndTelemetry()
        showTrafficResetToast(isMonthly = true)
    }

    private fun updateCoverBitrateBlink(playing: Boolean) {
        val bitrateTv = tvCoverStreamBitrate ?: return
        if (bitrateTv.visibility != View.VISIBLE) {
            bitrateTv.clearAnimation()
            return
        }
        if (playing) {
            startBlinkAnimation(bitrateTv)
        } else {
            bitrateTv.clearAnimation()
            bitrateTv.alpha = 1.0f
        }
    }

    private fun ensureCoverStreamBitrateLabel() {
        val d = resources.displayMetrics.density
        val existing = tvCoverStreamBitrate
        if (existing != null) {
            existing.textSize = 15f
            existing.setTextColor(Color.parseColor(ELECTRIC_BLUE_BITRATE))
            existing.setTypeface(existing.typeface, Typeface.BOLD)
            return
        }
        val parent = tvCoverOnline.parent as? ViewGroup ?: return

        val bitrateTv = TextView(this).apply {
            textSize = 15f
            setTextColor(Color.parseColor(ELECTRIC_BLUE_BITRATE))
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            maxLines = 1
            isSingleLine = true
            visibility = View.GONE
        }

        if (parent is FrameLayout) {
            val lp = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply {
                bottomMargin = (6 * d).toInt()
            }
            bitrateTv.layoutParams = lp
            parent.addView(bitrateTv)
        }
        tvCoverStreamBitrate = bitrateTv
    }

    private fun stopCoverMarkScrollAnimator() {
        coverMarkScrollAnimator?.cancel()
        coverMarkScrollAnimator = null
        tvCoverMark.setLayerType(View.LAYER_TYPE_NONE, null)
        tvCoverMark.scrollTo(0, 0)
    }

    private fun startSmoothCoverMarkScrollIfNeeded(text: String) {
        stopCoverMarkScrollAnimator()
        tvCoverMark.maxLines = 1
        tvCoverMark.isSingleLine = true
        tvCoverMark.setHorizontallyScrolling(true)
        tvCoverMark.ellipsize = null
        tvCoverMark.isSelected = false
        tvCoverMark.text = text

        tvCoverMark.post {
            if (isFinishing || isDestroyed) return@post
            if (tvCoverMark.text?.toString() != text) return@post
            val availW = (tvCoverMark.width - tvCoverMark.paddingLeft - tvCoverMark.paddingRight).coerceAtLeast(1)
            val textW = tvCoverMark.paint.measureText(text).roundToInt()
            val overflowPx = textW - availW
            if (overflowPx <= 6) {
                tvCoverMark.scrollTo(0, 0)
                return@post
            }

            val distance = overflowPx + (16 * resources.displayMetrics.density).roundToInt()
            val durationMs = (distance * 42L).coerceIn(2_400L, 12_000L)

            tvCoverMark.setLayerType(View.LAYER_TYPE_HARDWARE, null)
            coverMarkScrollAnimator = ValueAnimator.ofInt(0, distance).apply {
                duration = durationMs
                startDelay = 800L
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.RESTART
                interpolator = LinearInterpolator()
                addUpdateListener { anim ->
                    val x = anim.animatedValue as Int
                    tvCoverMark.scrollTo(x, 0)
                }
                start()
            }
        }
    }

    private fun configureCoverMarkSingleLine(maxSp: Float) {
        val d = resources.displayMetrics.density
        val padH = (6 * d).toInt()
        val isSplitCar = prefs.deviceProfile != "phone" &&
            prefs.layoutStyle == 0 &&
            resources.configuration.screenWidthDp < 720

        tvCoverMark.apply {
            maxLines = 1
            isSingleLine = true
            setPadding(padH, 0, padH, 0)
            if (isSplitCar) {
                setHorizontallyScrolling(true)
                ellipsize = null
                isSelected = false
                textSize = maxSp.coerceIn(13f, 16f)
            } else {
                setHorizontallyScrolling(true)
                ellipsize = null
                isSelected = false
                textSize = maxSp.coerceIn(14f, 22f)
            }
        }
        val current = tvCoverMark.text?.toString().orEmpty()
        if (current.isNotEmpty()) {
            startSmoothCoverMarkScrollIfNeeded(current)
        }
    }

    private fun applyCoverMarqueeIfNeeded(text: String) {
        val isSplitCar = prefs.deviceProfile != "phone" &&
            prefs.layoutStyle == 0 &&
            resources.configuration.screenWidthDp < 720

        if (isSplitCar) {
            tvCoverMark.textSize = when {
                text.length >= 16 -> 13f
                text.length >= 12 -> 14.5f
                else -> 16f
            }
        }
        startSmoothCoverMarkScrollIfNeeded(text)
    }

    private fun stopTrackScrollAnimator() {
        trackScrollAnimator?.cancel()
        trackScrollAnimator = null
        tvTrackTitle.setLayerType(View.LAYER_TYPE_NONE, null)
        tvTrackTitle.scrollTo(0, 0)
    }

    private fun stopGridTrackScrollAnimator() {
        gridTrackScrollAnimator?.cancel()
        gridTrackScrollAnimator = null
        tvGridNowTrack?.setLayerType(View.LAYER_TYPE_NONE, null)
        tvGridNowTrack?.scrollTo(0, 0)
    }

    private fun stopGridStationScrollAnimator() {
        gridStationScrollAnimator?.cancel()
        gridStationScrollAnimator = null
        tvGridNowStation?.setLayerType(View.LAYER_TYPE_NONE, null)
        tvGridNowStation?.scrollTo(0, 0)
    }

    private fun startSmoothGridStationScrollIfNeeded(tv: TextView, text: String) {
        stopGridStationScrollAnimator()
        tv.maxLines = 1
        tv.isSingleLine = true
        tv.setHorizontallyScrolling(true)
        tv.ellipsize = null
        tv.isSelected = false
        tv.text = text

        tv.post {
            if (isFinishing || isDestroyed) return@post
            if (tv.text?.toString() != text) return@post
            val availW = (tv.width - tv.paddingLeft - tv.paddingRight).coerceAtLeast(1)
            val textW = tv.paint.measureText(text).roundToInt()
            val overflowPx = textW - availW
            if (overflowPx <= 6) {
                tv.scrollTo(0, 0)
                return@post
            }

            val distance = overflowPx + (18 * resources.displayMetrics.density).roundToInt()
            val durationMs = (distance * 40L).coerceIn(2_400L, 12_000L)

            tv.setLayerType(View.LAYER_TYPE_HARDWARE, null)
            gridStationScrollAnimator = ValueAnimator.ofInt(0, distance).apply {
                duration = durationMs
                startDelay = 750L
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.RESTART
                interpolator = LinearInterpolator()
                addUpdateListener { anim ->
                    val x = anim.animatedValue as Int
                    tv.scrollTo(x, 0)
                }
                start()
            }
        }
    }

    private fun startSmoothGridTrackScrollIfNeeded(tv: TextView, text: String) {
        stopGridTrackScrollAnimator()
        tv.maxLines = 1
        tv.isSingleLine = true
        tv.setHorizontallyScrolling(true)
        tv.ellipsize = null
        tv.isSelected = false
        tv.text = text

        tv.post {
            if (isFinishing || isDestroyed) return@post
            if (tv.text?.toString() != text) return@post
            val availW = (tv.width - tv.paddingLeft - tv.paddingRight).coerceAtLeast(1)
            val textW = tv.paint.measureText(text).roundToInt()
            val overflowPx = textW - availW
            if (overflowPx <= 6) {
                tv.scrollTo(0, 0)
                return@post
            }

            val distance = overflowPx + (20 * resources.displayMetrics.density).roundToInt()
            val durationMs = (distance * 35L).coerceIn(2_400L, 14_000L)

            tv.setLayerType(View.LAYER_TYPE_HARDWARE, null)
            gridTrackScrollAnimator = ValueAnimator.ofInt(0, distance).apply {
                duration = durationMs
                startDelay = 750L
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.RESTART
                interpolator = LinearInterpolator()
                addUpdateListener { anim ->
                    val x = anim.animatedValue as Int
                    tv.scrollTo(x, 0)
                }
                start()
            }
        }
    }

    private fun ensureGridCarUpperCard(isWideCarScreen: Boolean, isSplitCarScreen: Boolean): TextView? {
        val d = resources.displayMetrics.density
        val bottomBar = findViewById<LinearLayout>(R.id.gridBottomBar) ?: return null
        val gridContainer = gridThemeContainer as? LinearLayout ?: return null
        val stationTv = tvGridNowStation
        val favFilterBtn = btnGridFavFilter
        val addFavBtn = btnGridAddFav
        val prevBtn = btnGridPrev
        val playPauseBtn = btnGridPlayPause
        val nextBtn = btnGridNext
        val stationsBtn = btnGridStations
        val editBtn = btnGridEdit

        var upperCard = gridContainer.findViewWithTag<LinearLayout>("gridCarUpperCard")
        if (upperCard == null) {
            val barIdx = gridContainer.indexOfChild(bottomBar).coerceAtLeast(0)
            upperCard = LinearLayout(this).apply {
                tag = "gridCarUpperCard"
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
            }
            upperCard.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (2 * d).toInt()
                bottomMargin = (3 * d).toInt()
            }
            gridContainer.addView(upperCard, barIdx)
        }

        upperCard.visibility = View.VISIBLE
        upperCard.background = GradientDrawable().apply {
            cornerRadius = 15 * d
            setColor(Color.parseColor("#2412263A"))
            setStroke((1.3f * d).toInt().coerceAtLeast(1), Color.parseColor("#6660A5FA"))
        }
        upperCard.setPadding(
            (10 * d).toInt(),
            (6 * d).toInt(),
            (10 * d).toInt(),
            (7 * d).toInt()
        )

        if (bottomBar.parent !== upperCard) {
            (bottomBar.parent as? ViewGroup)?.removeView(bottomBar)
            upperCard.addView(bottomBar, 0)
        }

        bottomBar.orientation = LinearLayout.HORIZONTAL
        bottomBar.gravity = Gravity.CENTER_VERTICAL
        bottomBar.background = null
        bottomBar.setPadding(0, 0, 0, 0)
        (bottomBar.layoutParams as? LinearLayout.LayoutParams)?.let { bLp ->
            bLp.width = LinearLayout.LayoutParams.MATCH_PARENT
            bLp.height = LinearLayout.LayoutParams.WRAP_CONTENT
            bLp.topMargin = 0
            bLp.bottomMargin = 0
            bottomBar.layoutParams = bLp
        }

        var leftSideGroup = bottomBar.findViewWithTag<LinearLayout>("gridCarLeftSideGroup")
        var rightSideGroup = bottomBar.findViewWithTag<LinearLayout>("gridCarRightSideGroup")
        if (leftSideGroup == null || rightSideGroup == null) {
            val allControlViews = listOfNotNull(
                stationTv, favFilterBtn, addFavBtn,
                prevBtn, playPauseBtn, nextBtn,
                stationsBtn, editBtn
            )
            allControlViews.forEach { v ->
                (v.parent as? ViewGroup)?.removeView(v)
            }
            bottomBar.removeAllViews()

            leftSideGroup = LinearLayout(this).apply {
                tag = "gridCarLeftSideGroup"
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                )
            }
            stationTv?.let { leftSideGroup.addView(it) }
            favFilterBtn?.let { leftSideGroup.addView(it) }
            addFavBtn?.let { leftSideGroup.addView(it) }

            val centerTransportGroup = LinearLayout(this).apply {
                tag = "gridCarCenterTransportGroup"
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginStart = (4 * d).toInt()
                    marginEnd = (4 * d).toInt()
                }
            }
            prevBtn?.let { centerTransportGroup.addView(it) }
            playPauseBtn?.let { centerTransportGroup.addView(it) }
            nextBtn?.let { centerTransportGroup.addView(it) }

            rightSideGroup = LinearLayout(this).apply {
                tag = "gridCarRightSideGroup"
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL or Gravity.END
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                )
            }
            stationsBtn?.let { rightSideGroup.addView(it) }
            editBtn?.let { rightSideGroup.addView(it) }

            bottomBar.addView(leftSideGroup)
            bottomBar.addView(centerTransportGroup)
            bottomBar.addView(rightSideGroup)
        }

        if (stationTv != null) {
            stationTv.visibility = View.VISIBLE
            stationTv.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            stationTv.setTextColor(Color.parseColor("#FF453A"))
            stationTv.textSize = when {
                isWideCarScreen -> 17.5f
                isSplitCarScreen -> 15f
                else -> 14f
            }
            stationTv.setPadding(0, 0, (6 * d).toInt(), 0)
            (stationTv.layoutParams as? LinearLayout.LayoutParams)?.let { sLp ->
                sLp.width = 0
                sLp.weight = 1f
                sLp.marginEnd = (6 * d).toInt()
                stationTv.layoutParams = sLp
            }
        }

        var trackTv = tvGridNowTrack
        if (trackTv == null || trackTv.parent !== upperCard) {
            (trackTv?.parent as? ViewGroup)?.removeView(trackTv)
            trackTv = TextView(this).apply {
                maxLines = 1
                isSingleLine = true
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                setTextColor(Color.parseColor("#F1F5F9"))
                setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD))
                setPadding(
                    (2 * d).toInt(),
                    (2 * d).toInt(),
                    (2 * d).toInt(),
                    0
                )
            }
            trackTv.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (5 * d).toInt()
            }
            upperCard.addView(trackTv)
            tvGridNowTrack = trackTv
        }

        trackTv.visibility = View.VISIBLE
        trackTv.textSize = when {
            isWideCarScreen -> 20f
            isSplitCarScreen -> 17.5f
            else -> 15.5f
        }
        return trackTv
    }

    private fun updateGridCarNowPlaying(stationName: String, rawTrackText: String) {
        val isCarGrid = prefs.layoutStyle == 1 && prefs.deviceProfile != "phone"
        if (!isCarGrid) {
            stopGridTrackScrollAnimator()
            stopGridStationScrollAnimator()
            lastAppliedGridStationText = null
            lastAppliedGridTrackText = null
            gridThemeContainer?.findViewWithTag<View>("gridCarUpperCard")?.visibility = View.GONE
            tvGridNowTrack?.visibility = View.GONE
            tvGridNowStation?.text = stationName
            return
        }

        val screenWidthDp = resources.configuration.screenWidthDp
        val isWideCarScreen = screenWidthDp >= 720
        val isSplitCarScreen = !isWideCarScreen
        val trackTv = ensureGridCarUpperCard(
            isWideCarScreen = isWideCarScreen,
            isSplitCarScreen = isSplitCarScreen
        ) ?: return

        val stationTv = tvGridNowStation
        val cleanStation = stationName.trim().ifEmpty { "RadioAz" }
        if (stationTv != null && lastAppliedGridStationText != cleanStation) {
            lastAppliedGridStationText = cleanStation
            startSmoothGridStationScrollIfNeeded(stationTv, cleanStation)
        }

        val cleanTrack = rawTrackText.trim().removePrefix("🎵").trim().ifEmpty { "LIVE BROADCAST" }
        val displayTrack = "🎵 $cleanTrack"

        if (lastAppliedGridTrackText != displayTrack) {
            lastAppliedGridTrackText = displayTrack
            startSmoothGridTrackScrollIfNeeded(trackTv, displayTrack)
        }
    }

    private fun startSmoothTrackScrollIfNeeded(text: String) {
        stopTrackScrollAnimator()
        tvTrackTitle.maxLines = 1
        tvTrackTitle.isSingleLine = true
        tvTrackTitle.setHorizontallyScrolling(true)
        tvTrackTitle.ellipsize = null
        tvTrackTitle.isSelected = false
        tvTrackTitle.text = text

        tvTrackTitle.post {
            if (isFinishing || isDestroyed) return@post
            val currentText = tvTrackTitle.text?.toString() ?: return@post
            val availW = (tvTrackTitle.width - tvTrackTitle.paddingLeft - tvTrackTitle.paddingRight).coerceAtLeast(1)
            val textW = tvTrackTitle.paint.measureText(currentText).roundToInt()
            val overflowPx = textW - availW
            if (overflowPx <= 6) {
                tvTrackTitle.scrollTo(0, 0)
                return@post
            }

            val distance = overflowPx + (18 * resources.displayMetrics.density).roundToInt()
            val durationMs = (distance * 38L).coerceIn(2_400L, 13_000L)

            tvTrackTitle.setLayerType(View.LAYER_TYPE_HARDWARE, null)
            trackScrollAnimator = ValueAnimator.ofInt(0, distance).apply {
                duration = durationMs
                startDelay = 800L
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.RESTART
                interpolator = LinearInterpolator()
                addUpdateListener { anim ->
                    val x = anim.animatedValue as Int
                    tvTrackTitle.scrollTo(x, 0)
                }
                start()
            }
        }
    }

    private fun applyTrackMarqueeIfNeeded(text: String) {
        val isCarMode = prefs.deviceProfile != "phone" && prefs.layoutStyle == 0
        val cleanText = text.trim()

        if (!isCarMode) {
            if (lastAppliedTrackText != cleanText || lastAppliedTrackCarMode != false) {
                stopTrackScrollAnimator()
                tvTrackTitle.maxLines = 1
                tvTrackTitle.isSingleLine = true
                tvTrackTitle.setHorizontallyScrolling(false)
                tvTrackTitle.isSelected = false
                tvTrackTitle.ellipsize = TextUtils.TruncateAt.END
                tvTrackTitle.text = cleanText
                lastAppliedTrackText = cleanText
                lastAppliedTrackCarMode = false
            }
            return
        }

        if (lastAppliedTrackText != cleanText || lastAppliedTrackCarMode != true) {
            lastAppliedTrackText = cleanText
            lastAppliedTrackCarMode = true
            startSmoothTrackScrollIfNeeded(cleanText)
        }
    }

    private fun ensureCarTunerDeckAttached(isWideFullCar: Boolean, isSplitCar: Boolean) {
        val root = mainRoot as? ConstraintLayout ?: return
        val d = resources.displayMetrics.density

        var deck = carTunerDeckUi
        if (deck == null) {
            val tunerRoot = LinearLayout(this).apply {
                id = View.generateViewId()
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                minimumWidth = 0
                clipChildren = true
                clipToPadding = true
            }

            val viz = CarTunerVisualizerView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    (40f * d).toInt()
                )
            }

            val bottomMetaRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = (3 * d).toInt()
                }
            }

            val freqTv = TextView(this).apply {
                text = "101.3 FM"
                textSize = 15f
                setTextColor(Color.WHITE)
                setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD), Typeface.BOLD)
                gravity = Gravity.CENTER_VERTICAL or Gravity.END
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                ).apply {
                    marginEnd = (8 * d).toInt()
                }
            }

            val badgeTv = TextView(this).apply {
                text = "ONLINE / LIVE"
                textSize = 9.5f
                setTextColor(Color.parseColor("#86EFAC"))
                setTypeface(typeface, Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    cornerRadius = 999f
                    setColor(Color.parseColor("#2616A34A"))
                    setStroke((1.1f * d).toInt().coerceAtLeast(1), Color.parseColor("#994ADE80"))
                }
                setPadding(
                    (7 * d).toInt(),
                    (2 * d).toInt(),
                    (7 * d).toInt(),
                    (2 * d).toInt()
                )
            }

            bottomMetaRow.addView(freqTv)
            bottomMetaRow.addView(badgeTv)

            tunerRoot.addView(viz)
            tunerRoot.addView(bottomMetaRow)
            root.addView(tunerRoot)

            deck = CarTunerDeckUi(
                root = tunerRoot,
                visualizerView = viz,
                freqValueTv = freqTv,
                statusBadgeTv = badgeTv
            )
            carTunerDeckUi = deck
        }

        val vizLp = deck.visualizerView.layoutParams as? LinearLayout.LayoutParams
        vizLp?.height = (if (isWideFullCar) 42f else 36f).times(d).toInt()
        deck.visualizerView.layoutParams = vizLp
        deck.freqValueTv.textSize = if (isWideFullCar) 16f else 14f
        deck.statusBadgeTv.textSize = if (isWideFullCar) 10f else 9.5f

        deck.root.visibility = View.VISIBLE
        deck.visualizerView.setPlayingActive(mediaController?.isPlaying ?: RadioService.isPlayingNow)
    }

    private fun createTelemetryIconDrawable(type: TelemetryIconType): Drawable {
        val iconColor = Color.parseColor("#60A5FA")
        return object : Drawable() {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = iconColor
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = iconColor
                style = Paint.Style.FILL
            }

            override fun draw(canvas: Canvas) {
                val b = bounds
                val cx = b.exactCenterX()
                val cy = b.exactCenterY()
                val r = (minOf(b.width(), b.height()) * 0.42f).coerceAtLeast(6f)
                paint.strokeWidth = max(2f, r * 0.14f)

                when (type) {
                    TelemetryIconType.SPEED -> {
                        val arcRect = RectF(cx - r, cy - r, cx + r, cy + r)
                        canvas.drawArc(arcRect, 145f, 250f, false, paint)
                        val rad = Math.toRadians(-35.0)
                        val nx = cx + (r * 0.72f * cos(rad)).toFloat()
                        val ny = cy + (r * 0.72f * sin(rad)).toFloat()
                        canvas.drawLine(cx, cy, nx, ny, paint)
                        canvas.drawCircle(cx, cy, max(2.2f, r * 0.14f), fillPaint)
                    }
                    TelemetryIconType.COURSE -> {
                        canvas.drawCircle(cx, cy, r, paint)
                        val tipX = cx + r * 0.34f
                        val tipY = cy - r * 0.34f
                        val leftX = cx - r * 0.10f
                        val leftY = cy - r * 0.10f
                        val rightX = cx + r * 0.10f
                        val rightY = cy + r * 0.10f
                        val tailX = cx - r * 0.42f
                        val tailY = cy + r * 0.42f
                        canvas.drawLine(tailX, tailY, tipX, tipY, paint)
                        canvas.drawLine(tipX, tipY, leftX, leftY, paint)
                        canvas.drawLine(tipX, tipY, rightX, rightY, paint)
                    }
                    TelemetryIconType.NETWORK -> {
                        canvas.drawCircle(cx, cy + r * 0.22f, max(2.2f, r * 0.15f), fillPaint)
                        val r1 = r * 0.45f
                        val r2 = r * 0.78f
                        canvas.drawArc(
                            RectF(cx - r1, cy - r1 * 0.65f, cx + r1, cy + r1 * 1.35f),
                            215f, 110f, false, paint
                        )
                        canvas.drawArc(
                            RectF(cx - r2, cy - r2 * 0.65f, cx + r2, cy + r2 * 1.35f),
                            215f, 110f, false, paint
                        )
                    }
                    TelemetryIconType.DAY_TRAFFIC -> {
                        val box = RectF(cx - r, cy - r * 0.85f, cx + r, cy + r * 0.92f)
                        canvas.drawRoundRect(box, r * 0.22f, r * 0.22f, paint)
                        canvas.drawLine(box.left, box.top + r * 0.45f, box.right, box.top + r * 0.45f, paint)
                        canvas.drawLine(cx - r * 0.32f, cy + r * 0.22f, cx - r * 0.06f, cy + r * 0.48f, paint)
                        canvas.drawLine(cx - r * 0.06f, cy + r * 0.48f, cx + r * 0.40f, cy + r * 0.02f, paint)
                    }
                    TelemetryIconType.MONTH_TRAFFIC -> {
                        val box = RectF(cx - r, cy - r * 0.85f, cx + r, cy + r * 0.92f)
                        canvas.drawRoundRect(box, r * 0.22f, r * 0.22f, paint)
                        canvas.drawLine(box.left, box.top + r * 0.45f, box.right, box.top + r * 0.45f, paint)
                        val dotR = max(1.8f, r * 0.10f)
                        val rowsY = floatArrayOf(cy + r * 0.08f, cy + r * 0.48f)
                        val colsX = floatArrayOf(cx - r * 0.45f, cx, cx + r * 0.45f)
                        for (ry in rowsY) {
                            for (dx in colsX) {
                                canvas.drawCircle(dx, ry, dotR, fillPaint)
                            }
                        }
                    }
                    TelemetryIconType.TRIP -> {
                        val p1x = cx - r * 0.72f
                        val p1y = cy + r * 0.55f
                        val p2x = cx - r * 0.22f
                        val p2y = cy - r * 0.55f
                        val p3x = cx + r * 0.28f
                        val p3y = cy + r * 0.45f
                        val p4x = cx + r * 0.74f
                        val p4y = cy - r * 0.48f
                        canvas.drawLine(p1x, p1y, p2x, p2y, paint)
                        canvas.drawLine(p2x, p2y, p3x, p3y, paint)
                        canvas.drawLine(p3x, p3y, p4x, p4y, paint)
                        canvas.drawCircle(p1x, p1y, max(2.4f, r * 0.16f), fillPaint)
                        canvas.drawCircle(p4x, p4y, max(2.4f, r * 0.16f), fillPaint)
                    }
                }
            }

            override fun setAlpha(alpha: Int) {
                paint.alpha = alpha
                fillPaint.alpha = alpha
            }

            override fun setColorFilter(colorFilter: ColorFilter?) {
                paint.colorFilter = colorFilter
                fillPaint.colorFilter = colorFilter
            }

            @Deprecated("Deprecated in Java")
            override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
        }
    }

    private fun buildTelemetryColumn(
        type: TelemetryIconType,
        compact: Boolean,
        iconSizeDp: Int,
        labelSizeSp: Float,
        valueSizeSp: Float,
        showIcon: Boolean = true,
        weight: Float = 1f,
        allowTwoLinesValue: Boolean = false,
        trafficResetMonthly: Boolean? = null
    ): TelemetryColumnUi {
        val d = resources.displayMetrics.density
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight)
            setPadding((2 * d).toInt(), (2 * d).toInt(), (2 * d).toInt(), (2 * d).toInt())
        }

        val labelTv = TextView(this).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = labelSizeSp
            setTypeface(typeface, Typeface.BOLD)
        }

        var resetIconTv: TextView? = null
        if (trafficResetMonthly != null) {
            val headerRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            labelTv.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            val badgeSize = if (compact) 17 else 21
            val miniIcon = createMiniTrafficResetIcon(
                sizeDp = badgeSize,
                isMonthly = trafficResetMonthly
            )
            headerRow.addView(labelTv)
            headerRow.addView(miniIcon)
            col.addView(headerRow)
            resetIconTv = miniIcon
        } else {
            labelTv.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            col.addView(labelTv)
        }

        if (showIcon) {
            val iconView = ImageView(this).apply {
                val px = (iconSizeDp * d).toInt()
                layoutParams = LinearLayout.LayoutParams(px, px).apply {
                    topMargin = (if (compact) 2f else 4f).times(d).toInt()
                    bottomMargin = (if (compact) 2f else 4f).times(d).toInt()
                }
                setImageDrawable(createTelemetryIconDrawable(type))
            }
            col.addView(iconView)
        }

        val valueTv = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                if (!showIcon) {
                    topMargin = (2 * d).toInt()
                }
            }
            gravity = Gravity.CENTER
            if (allowTwoLinesValue) {
                maxLines = 2
                ellipsize = null
            } else {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            setTextColor(Color.WHITE)
            textSize = valueSizeSp
            setTypeface(typeface, Typeface.BOLD)
        }

        col.addView(valueTv)
        return TelemetryColumnUi(col, labelTv, resetIconTv, valueTv)
    }

    private fun buildFiveColumnTelemetryCard(
        compact: Boolean,
        screenWidthDp: Int,
        includeSpeedAndCourse: Boolean,
        includeTripColumns: Boolean = false,
        showIcons: Boolean = true,
        largeCarMode: Boolean = false
    ): TelemetryCardUi {
        val d = resources.displayMetrics.density
        val veryNarrow = screenWidthDp < 440
        val iconSizeDp = when {
            veryNarrow -> 18
            compact -> 22
            else -> 32
        }
        val labelSizeSp = when {
            includeTripColumns && largeCarMode && !showIcons -> if (screenWidthDp >= 720) 13.5f else 11.5f
            largeCarMode && !showIcons -> if (screenWidthDp >= 720) 16f else 13.5f
            largeCarMode -> 13f
            compact -> 9.5f
            else -> 11.5f
        }
        val valueSizeSp = when {
            includeTripColumns && largeCarMode && !showIcons -> if (screenWidthDp >= 720) 21f else 16.5f
            largeCarMode && !showIcons -> if (screenWidthDp >= 720) 27f else 21f
            largeCarMode -> 19f
            veryNarrow -> 11f
            compact -> 12.5f
            else -> 17f
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = 15 * d
                setColor(Color.parseColor("#2412263A"))
                setStroke((1.3f * d).toInt().coerceAtLeast(1), Color.parseColor("#6660A5FA"))
            }
            setPadding(
                (if (largeCarMode) 8f else if (compact) 5f else 12f).times(d).toInt(),
                (if (largeCarMode) 6f else if (compact) 4f else 8f).times(d).toInt(),
                (if (largeCarMode) 8f else if (compact) 5f else 12f).times(d).toInt(),
                (if (largeCarMode) 6f else if (compact) 4f else 8f).times(d).toInt()
            )
        }

        val speedCol = buildTelemetryColumn(
            type = TelemetryIconType.SPEED,
            compact = compact,
            iconSizeDp = iconSizeDp,
            labelSizeSp = labelSizeSp,
            valueSizeSp = valueSizeSp,
            showIcon = showIcons,
            weight = 1.05f,
            allowTwoLinesValue = true
        )
        val tripDistCol = buildTelemetryColumn(
            type = TelemetryIconType.TRIP,
            compact = compact,
            iconSizeDp = iconSizeDp,
            labelSizeSp = labelSizeSp,
            valueSizeSp = valueSizeSp,
            showIcon = showIcons,
            weight = 1.0f,
            allowTwoLinesValue = false
        )
        val tripTimeCol = buildTelemetryColumn(
            type = TelemetryIconType.TRIP,
            compact = compact,
            iconSizeDp = iconSizeDp,
            labelSizeSp = labelSizeSp,
            valueSizeSp = valueSizeSp,
            showIcon = showIcons,
            weight = 0.95f,
            allowTwoLinesValue = false
        )
        val tripMaxCol = buildTelemetryColumn(
            type = TelemetryIconType.TRIP,
            compact = compact,
            iconSizeDp = iconSizeDp,
            labelSizeSp = labelSizeSp,
            valueSizeSp = valueSizeSp,
            showIcon = showIcons,
            weight = 1.0f,
            allowTwoLinesValue = false
        )
        val courseCol = buildTelemetryColumn(
            type = TelemetryIconType.COURSE,
            compact = compact,
            iconSizeDp = iconSizeDp,
            labelSizeSp = labelSizeSp,
            valueSizeSp = valueSizeSp,
            showIcon = showIcons,
            weight = 1.05f,
            allowTwoLinesValue = true
        )
        val networkCol = buildTelemetryColumn(
            type = TelemetryIconType.NETWORK,
            compact = compact,
            iconSizeDp = iconSizeDp,
            labelSizeSp = labelSizeSp,
            valueSizeSp = valueSizeSp,
            showIcon = showIcons,
            weight = 1.05f,
            allowTwoLinesValue = false
        )
        val dayCol = buildTelemetryColumn(
            type = TelemetryIconType.DAY_TRAFFIC,
            compact = compact,
            iconSizeDp = iconSizeDp,
            labelSizeSp = labelSizeSp,
            valueSizeSp = valueSizeSp,
            showIcon = showIcons,
            weight = 1.08f,
            allowTwoLinesValue = false,
            trafficResetMonthly = false
        )
        val monthCol = buildTelemetryColumn(
            type = TelemetryIconType.MONTH_TRAFFIC,
            compact = compact,
            iconSizeDp = iconSizeDp,
            labelSizeSp = labelSizeSp,
            valueSizeSp = valueSizeSp,
            showIcon = showIcons,
            weight = 1.08f,
            allowTwoLinesValue = false,
            trafficResetMonthly = true
        )

        dayCol.container.setOnLongClickListener {
            resetDailyTrafficAction()
            true
        }
        monthCol.container.setOnLongClickListener {
            resetMonthlyTrafficAction()
            true
        }

        if (includeSpeedAndCourse) {
            card.addView(speedCol.container)
            if (includeTripColumns) {
                card.addView(tripDistCol.container)
                card.addView(tripTimeCol.container)
                card.addView(tripMaxCol.container)
            } else {
                tripDistCol.container.visibility = View.GONE
                tripTimeCol.container.visibility = View.GONE
                tripMaxCol.container.visibility = View.GONE
            }
            card.addView(courseCol.container)
        } else {
            speedCol.container.visibility = View.GONE
            tripDistCol.container.visibility = View.GONE
            tripTimeCol.container.visibility = View.GONE
            tripMaxCol.container.visibility = View.GONE
            courseCol.container.visibility = View.GONE
        }
        card.addView(networkCol.container)
        card.addView(dayCol.container)
        card.addView(monthCol.container)

        return TelemetryCardUi(
            card = card,
            speedCol = speedCol,
            tripDistCol = tripDistCol,
            tripTimeCol = tripTimeCol,
            tripMaxCol = tripMaxCol,
            courseCol = courseCol,
            networkCol = networkCol,
            dayCol = dayCol,
            monthCol = monthCol
        )
    }

    private fun buildCompactTripBar(largeCarMode: Boolean = false): CompactTripBarUi {
        val d = resources.displayMetrics.density
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = 14 * d
                setColor(Color.parseColor("#2412263A"))
                setStroke((1.3f * d).toInt().coerceAtLeast(1), Color.parseColor("#6660A5FA"))
            }
            setPadding(
                (if (largeCarMode) 10 else 8) * d.toInt(),
                (if (largeCarMode) 8 else 4) * d.toInt(),
                (if (largeCarMode) 10 else 8) * d.toInt(),
                (if (largeCarMode) 8 else 4) * d.toInt()
            )
        }

        val iconView = ImageView(this).apply {
            val px = ((if (largeCarMode) 24 else 20) * d).toInt()
            layoutParams = LinearLayout.LayoutParams(px, px).apply {
                marginEnd = (6 * d).toInt()
            }
            setImageDrawable(createTelemetryIconDrawable(TelemetryIconType.TRIP))
        }

        val titleBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = (8 * d).toInt()
            }
        }

        val titleTv = TextView(this).apply {
            textSize = if (largeCarMode) 12.5f else 10.5f
            setTextColor(Color.parseColor("#93C5FD"))
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
        }

        val resetBtn = createTripResetButton(largeCarMode = largeCarMode).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (3 * d).toInt()
            }
        }
        titleBox.addView(titleTv)
        titleBox.addView(resetBtn)

        fun makeItem(weight: Float): Pair<TextView, TextView> {
            val itemBox = LinearLayout(this).apply {
                orientation = if (largeCarMode) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight)
            }
            val lbl = TextView(this).apply {
                textSize = if (largeCarMode) 11.5f else 10f
                setTextColor(Color.parseColor("#CBD5E1"))
                setTypeface(typeface, Typeface.BOLD)
                maxLines = 1
                if (!largeCarMode) {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        marginEnd = (3 * d).toInt()
                    }
                }
            }
            val valTv = TextView(this).apply {
                textSize = if (largeCarMode) 17f else 11.5f
                setTextColor(Color.WHITE)
                setTypeface(typeface, Typeface.BOLD)
                maxLines = 1
                ellipsize = null
            }
            itemBox.addView(lbl)
            itemBox.addView(valTv)
            bar.addView(itemBox)
            return lbl to valTv
        }

        bar.addView(iconView)
        bar.addView(titleBox)
        val (distLabelTv, distValueTv) = makeItem(1.05f)
        val (timeLabelTv, timeValueTv) = makeItem(0.95f)
        val (maxLabelTv, maxValueTv) = makeItem(1.05f)

        return CompactTripBarUi(
            bar = bar,
            titleTv = titleTv,
            resetBtn = resetBtn,
            distLabelTv = distLabelTv,
            distValueTv = distValueTv,
            timeLabelTv = timeLabelTv,
            timeValueTv = timeValueTv,
            maxLabelTv = maxLabelTv,
            maxValueTv = maxValueTv
        )
    }

    private fun buildWideRightFourRowTelemetryCard(): WideRightTelemetryUi {
        val d = resources.displayMetrics.density

        fun cardBg(): GradientDrawable = GradientDrawable().apply {
            cornerRadius = 16 * d
            setColor(Color.parseColor("#2412263A"))
            setStroke((1.3f * d).toInt().coerceAtLeast(1), Color.parseColor("#6660A5FA"))
        }

        fun iconView(type: TelemetryIconType, sizeDp: Int): ImageView = ImageView(this).apply {
            val px = (sizeDp * d).toInt()
            layoutParams = LinearLayout.LayoutParams(px, px).apply {
                marginEnd = (10 * d).toInt()
            }
            setImageDrawable(createTelemetryIconDrawable(type))
        }

        fun dividerView(heightDp: Int = 52): View = View(this).apply {
            layoutParams = LinearLayout.LayoutParams((1 * d).toInt().coerceAtLeast(1), (heightDp * d).toInt()).apply {
                marginStart = (10 * d).toInt()
                marginEnd = (10 * d).toInt()
            }
            setBackgroundColor(Color.parseColor("#3394A3B8"))
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.TOP
        }

        val row1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = cardBg()
            setPadding((14 * d).toInt(), (11 * d).toInt(), (14 * d).toInt(), (11 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1.08f
            ).apply {
                bottomMargin = (8 * d).toInt()
            }
        }

        val speedHalf = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.05f)
        }
        val speedTextCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val speedLabelTv = TextView(this).apply {
            textSize = 13.5f
            setTextColor(Color.parseColor("#CBD5E1"))
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
        }
        val speedValueTv = TextView(this).apply {
            textSize = 26f
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 2
            ellipsize = null
        }
        val gpsHintTv = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.parseColor("#94A3B8"))
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
        }
        speedTextCol.addView(speedLabelTv)
        speedTextCol.addView(speedValueTv)
        speedTextCol.addView(gpsHintTv)
        speedHalf.addView(iconView(TelemetryIconType.SPEED, 34))
        speedHalf.addView(speedTextCol)

        val courseHalf = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.15f)
        }
        val courseTextCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val courseLabelTv = TextView(this).apply {
            textSize = 13.5f
            setTextColor(Color.parseColor("#CBD5E1"))
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
        }
        val courseValueTv = TextView(this).apply {
            textSize = 24f
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 2
            ellipsize = null
        }
        courseTextCol.addView(courseLabelTv)
        courseTextCol.addView(courseValueTv)
        courseHalf.addView(iconView(TelemetryIconType.COURSE, 34))
        courseHalf.addView(courseTextCol)

        row1.addView(speedHalf)
        row1.addView(dividerView())
        row1.addView(courseHalf)

        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = cardBg()
            setPadding((14 * d).toInt(), (11 * d).toInt(), (14 * d).toInt(), (11 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            ).apply {
                bottomMargin = (8 * d).toInt()
            }
        }

        val dayHalf = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnLongClickListener {
                resetDailyTrafficAction()
                true
            }
        }
        val dayTextCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val dayLabelTv = TextView(this).apply {
            textSize = 12.5f
            setTextColor(Color.parseColor("#CBD5E1"))
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val dayValueTv = TextView(this).apply {
            textSize = 23f
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
        }
        dayTextCol.addView(dayLabelTv)
        dayTextCol.addView(dayValueTv)
        val dayResetIconTv = createMiniTrafficResetIcon(sizeDp = 24, isMonthly = false)
        dayHalf.addView(iconView(TelemetryIconType.DAY_TRAFFIC, 30))
        dayHalf.addView(dayTextCol)
        dayHalf.addView(dayResetIconTv)

        val monthHalf = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnLongClickListener {
                resetMonthlyTrafficAction()
                true
            }
        }
        val monthTextCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val monthLabelTv = TextView(this).apply {
            textSize = 12.5f
            setTextColor(Color.parseColor("#CBD5E1"))
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val monthValueTv = TextView(this).apply {
            textSize = 23f
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
        }
        monthTextCol.addView(monthLabelTv)
        monthTextCol.addView(monthValueTv)
        val monthResetIconTv = createMiniTrafficResetIcon(sizeDp = 24, isMonthly = true)
        monthHalf.addView(iconView(TelemetryIconType.MONTH_TRAFFIC, 30))
        monthHalf.addView(monthTextCol)
        monthHalf.addView(monthResetIconTv)

        row2.addView(dayHalf)
        row2.addView(dividerView())
        row2.addView(monthHalf)

        val row3 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = cardBg()
            setPadding((16 * d).toInt(), (10 * d).toInt(), (16 * d).toInt(), (10 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                0.95f
            ).apply {
                bottomMargin = (8 * d).toInt()
            }
        }
        val netTextCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val netMainTv = TextView(this).apply {
            textSize = 18.5f
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val netSubTv = TextView(this).apply {
            textSize = 15.5f
            setTextColor(Color.parseColor("#CBD5E1"))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        netTextCol.addView(netMainTv)
        netTextCol.addView(netSubTv)
        row3.addView(iconView(TelemetryIconType.NETWORK, 32))
        row3.addView(netTextCol)

        val row4 = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            background = cardBg()
            setPadding((14 * d).toInt(), (10 * d).toInt(), (14 * d).toInt(), (10 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1.05f
            )
        }

        val tripHeaderRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = (6 * d).toInt()
            }
        }
        val tripTitleTv = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.parseColor("#93C5FD"))
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
            )
        }
        val tripResetBtn = createTripResetButton(largeCarMode = true)
        tripHeaderRow.addView(iconView(TelemetryIconType.TRIP, 26))
        tripHeaderRow.addView(tripTitleTv)
        tripHeaderRow.addView(tripResetBtn)

        val tripMetricsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        fun makeTripCol(weight: Float): Pair<TextView, TextView> {
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight)
            }
            val lbl = TextView(this).apply {
                textSize = 12f
                setTextColor(Color.parseColor("#CBD5E1"))
                setTypeface(typeface, Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            val valTv = TextView(this).apply {
                textSize = 20f
                setTextColor(Color.WHITE)
                setTypeface(typeface, Typeface.BOLD)
                maxLines = 1
                ellipsize = null
            }
            col.addView(lbl)
            col.addView(valTv)
            tripMetricsRow.addView(col)
            return lbl to valTv
        }

        val (tripDistLabelTv, tripDistValueTv) = makeTripCol(1.05f)
        tripMetricsRow.addView(dividerView(34))
        val (tripTimeLabelTv, tripTimeValueTv) = makeTripCol(0.95f)
        tripMetricsRow.addView(dividerView(34))
        val (tripMaxLabelTv, tripMaxValueTv) = makeTripCol(1.05f)

        row4.addView(tripHeaderRow)
        row4.addView(tripMetricsRow)

        root.addView(row1)
        root.addView(row2)
        root.addView(row3)
        root.addView(row4)

        return WideRightTelemetryUi(
            root = root,
            speedLabelTv = speedLabelTv,
            speedValueTv = speedValueTv,
            gpsHintTv = gpsHintTv,
            courseLabelTv = courseLabelTv,
            courseValueTv = courseValueTv,
            dayLabelTv = dayLabelTv,
            dayValueTv = dayValueTv,
            dayResetIconTv = dayResetIconTv,
            monthLabelTv = monthLabelTv,
            monthValueTv = monthValueTv,
            monthResetIconTv = monthResetIconTv,
            netMainTv = netMainTv,
            netSubTv = netSubTv,
            tripTitleTv = tripTitleTv,
            tripResetBtn = tripResetBtn,
            tripDistLabelTv = tripDistLabelTv,
            tripDistValueTv = tripDistValueTv,
            tripTimeLabelTv = tripTimeLabelTv,
            tripTimeValueTv = tripTimeValueTv,
            tripMaxLabelTv = tripMaxLabelTv,
            tripMaxValueTv = tripMaxValueTv
        )
    }

    private fun ensureWideRightTelemetryAttached() {
        val dashBox = wideTelemetryPanel ?: findViewById<LinearLayout>(R.id.wideTelemetryPanel) ?: return
        wideTelemetryPanel = dashBox
        if (wideRightTelemetryUi != null && wideRightTelemetryUi?.root?.parent === dashBox) return
        dashBox.removeAllViews()
        val ui = buildWideRightFourRowTelemetryCard()
        ui.root.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.MATCH_PARENT
        )
        dashBox.addView(ui.root)
        wideRightTelemetryUi = ui
    }

    private fun ensureGridTelemetryCardAttached() {
        val gridContainer = gridThemeContainer as? LinearLayout ?: return
        val bottomBar = findViewById<View>(R.id.gridBottomBar) ?: return
        val isCarMode = prefs.deviceProfile != "phone"
        val upperCard = gridContainer.findViewWithTag<View>("gridCarUpperCard")
        val anchorView = if (isCarMode && upperCard != null && upperCard.parent === gridContainer) {
            upperCard
        } else {
            bottomBar
        }
        val idx = (gridContainer.indexOfChild(anchorView) + 1).coerceIn(0, gridContainer.childCount)
        val d = resources.displayMetrics.density
        val screenW = resources.configuration.screenWidthDp
        val compact = isCarMode && screenW < 720 || prefs.deviceProfile == "phone"

        gridTelemetryCard?.card?.let { (it.parent as? ViewGroup)?.removeView(it) }
        gridTripResetBtn?.let { (it.parent as? ViewGroup)?.removeView(it) }
        gridTripResetBtn = null

        val built = buildFiveColumnTelemetryCard(
            compact = compact,
            screenWidthDp = screenW,
            includeSpeedAndCourse = isCarMode,
            includeTripColumns = isCarMode,
            showIcons = !isCarMode,
            largeCarMode = isCarMode
        )
        built.card.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = (2 * d).toInt()
            bottomMargin = (3 * d).toInt()
        }
        gridContainer.addView(built.card, idx)
        gridTelemetryCard = built

        tvGridTelemetry?.visibility = View.GONE
        tvGridDailyTraffic?.visibility = View.GONE
    }

    private fun updateClassicBottomTelemetryCard(show: Boolean, isPhone: Boolean) {
        val root = mainRoot as? ConstraintLayout ?: return
        val header = stationsHeader ?: return
        val d = resources.displayMetrics.density

        classicBottomTelemetryCard?.card?.let { (it.parent as? ViewGroup)?.removeView(it) }
        classicBottomTelemetryCard = null
        classicBottomTripBar?.bar?.let { (it.parent as? ViewGroup)?.removeView(it) }
        classicBottomTripBar = null

        if (!show) {
            (header.layoutParams as? ConstraintLayout.LayoutParams)?.let { hLp ->
                hLp.topToBottom = ConstraintLayout.LayoutParams.UNSET
                hLp.bottomToTop = R.id.rvStations
                hLp.bottomMargin = (4 * d).toInt()
                header.layoutParams = hLp
            }
            return
        }

        val screenW = resources.configuration.screenWidthDp
        val isLand = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val isSplitCarTelemetry = !isPhone && screenW < 720
        val includeSpeedAndCourse = !isPhone && !isSplitCarTelemetry
        val showTripBar = !isPhone
        val compact = isPhone || screenW < 760

        val built = buildFiveColumnTelemetryCard(
            compact = compact,
            screenWidthDp = screenW,
            includeSpeedAndCourse = includeSpeedAndCourse,
            includeTripColumns = false,
            showIcons = isPhone,
            largeCarMode = !isPhone
        )
        built.card.id = View.generateViewId()

        if (showTripBar) {
            (header.layoutParams as? ConstraintLayout.LayoutParams)?.let { hLp ->
                hLp.topToBottom = ConstraintLayout.LayoutParams.UNSET
                hLp.bottomToTop = R.id.rvStations
                hLp.bottomMargin = (6 * d).toInt()
                header.layoutParams = hLp
            }

            val tripBar = buildCompactTripBar(largeCarMode = true)
            tripBar.bar.id = View.generateViewId()
            val tripLp = ConstraintLayout.LayoutParams(
                0,
                ConstraintLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                startToStart = ConstraintLayout.LayoutParams.PARENT_ID
                endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
                bottomToTop = R.id.stationsHeader
                bottomMargin = (6 * d).toInt()
            }
            tripBar.bar.layoutParams = tripLp
            root.addView(tripBar.bar)
            classicBottomTripBar = tripBar

            val cardLp = ConstraintLayout.LayoutParams(
                0,
                ConstraintLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                startToStart = ConstraintLayout.LayoutParams.PARENT_ID
                endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
                bottomToTop = tripBar.bar.id
                bottomMargin = (6 * d).toInt()
            }
            built.card.layoutParams = cardLp
            root.addView(built.card)
        } else {
            val lp = ConstraintLayout.LayoutParams(
                0,
                ConstraintLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                startToStart = ConstraintLayout.LayoutParams.PARENT_ID
                endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
                bottomToTop = R.id.rvStations
                bottomMargin = ((if (isLand) 4f else 6f) * d).toInt()
            }
            built.card.layoutParams = lp
            root.addView(built.card)

            (header.layoutParams as? ConstraintLayout.LayoutParams)?.let { hLp ->
                hLp.topToBottom = ConstraintLayout.LayoutParams.UNSET
                hLp.bottomToTop = built.card.id
                hLp.bottomMargin = ((if (isLand) 3f else 5f) * d).toInt()
                header.layoutParams = hLp
            }

            (volumeRow?.layoutParams as? ConstraintLayout.LayoutParams)?.let { vLp ->
                vLp.bottomToTop = R.id.stationsHeader
                vLp.bottomMargin = (8 * d).toInt()
                volumeRow?.layoutParams = vLp
            }
        }
        classicBottomTelemetryCard = built

        tvBottomTelemetry?.visibility = View.GONE
        header.requestLayout()
        built.card.requestLayout()
    }

    private fun refreshFiveColumnTelemetryLabels(
        speedStr: String,
        tripDistStr: String,
        tripTimeStr: String,
        tripMaxStr: String,
        courseStr: String,
        netCompactStr: String,
        dayStr: String,
        monthStr: String
    ) {
        val lang = prefs.languageCode
        val lblSpeed = when (lang) { "az" -> "HIZ"; "en" -> "SPEED"; else -> "СКОРОСТЬ" }
        val lblTripDist = when (lang) { "az" -> "MƏSAFƏ"; "en" -> "DIST"; else -> "ПУТЬ" }
        val lblTripTime = when (lang) { "az" -> "VAXT"; "en" -> "TIME"; else -> "ВРЕМЯ" }
        val lblTripMax = when (lang) { "az" -> "MAKS."; "en" -> "MAX"; else -> "МАКС." }
        val lblCourse = when (lang) { "az" -> "SƏMT"; "en" -> "COURSE"; else -> "КУРС" }
        val lblNet = when (lang) { "az" -> "ŞƏBƏKƏ"; "en" -> "NETWORK"; else -> "СЕТЬ" }
        val lblDay = when (lang) { "az" -> "GÜNLÜK"; "en" -> "DAILY"; else -> "ЗА ДЕНЬ" }
        val lblMonth = when (lang) { "az" -> "AYLIQ"; "en" -> "MONTHLY"; else -> "ЗА МЕСЯЦ" }

        val isCarMode = prefs.deviceProfile != "phone"
        val isWide = resources.configuration.screenWidthDp >= 720

        listOfNotNull(gridTelemetryCard, classicBottomTelemetryCard).forEach { ui ->
            val hasTripCols = ui === gridTelemetryCard && isCarMode
            val speedTextSize = if (isCarMode) {
                when {
                    hasTripCols && isWide -> if (speedStr.length >= 8) 18f else 21f
                    hasTripCols -> if (speedStr.length >= 8) 14.5f else 16.5f
                    isWide -> if (speedStr.length >= 8) 22f else 27f
                    speedStr.length >= 8 -> 17.5f
                    else -> 21f
                }
            } else {
                if (speedStr.length >= 8) 10.5f else 12.5f
            }

            val courseTextSize = if (isCarMode) {
                when {
                    hasTripCols && isWide -> if (courseStr.length >= 9) 17f else 20.5f
                    hasTripCols -> if (courseStr.length >= 9) 13.5f else 16f
                    isWide -> if (courseStr.length >= 9) 20f else 26f
                    courseStr.length >= 9 -> 15.5f
                    else -> 21f
                }
            } else {
                if (courseStr.length >= 9) 10f else 12.5f
            }

            val standardValSize = if (isCarMode) {
                when {
                    hasTripCols && isWide -> 20.5f
                    hasTripCols -> 16.5f
                    isWide -> 25f
                    else -> 19.5f
                }
            } else {
                12.5f
            }

            ui.speedCol.labelTv.text = lblSpeed
            ui.speedCol.valueTv.textSize = speedTextSize
            ui.speedCol.valueTv.text = speedStr

            ui.tripDistCol.labelTv.text = lblTripDist
            ui.tripDistCol.valueTv.textSize = standardValSize
            ui.tripDistCol.valueTv.text = tripDistStr

            ui.tripTimeCol.labelTv.text = lblTripTime
            ui.tripTimeCol.valueTv.textSize = standardValSize
            ui.tripTimeCol.valueTv.text = tripTimeStr

            ui.tripMaxCol.labelTv.text = lblTripMax
            ui.tripMaxCol.valueTv.textSize = standardValSize
            ui.tripMaxCol.valueTv.text = tripMaxStr

            ui.courseCol.labelTv.text = lblCourse
            ui.courseCol.valueTv.textSize = courseTextSize
            ui.courseCol.valueTv.text = courseStr

            ui.networkCol.labelTv.text = lblNet
            ui.networkCol.valueTv.textSize = standardValSize
            ui.networkCol.valueTv.text = netCompactStr

            ui.dayCol.labelTv.text = lblDay
            ui.dayCol.valueTv.textSize = standardValSize
            ui.dayCol.valueTv.text = dayStr

            ui.monthCol.labelTv.text = lblMonth
            ui.monthCol.valueTv.textSize = standardValSize
            ui.monthCol.valueTv.text = monthStr
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        Thread.setDefaultUncaughtExceptionHandler { _, throwable ->
            val stack = Log.getStackTraceString(throwable)
            try {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("RadioAz Crash", stack))
            } catch (_: Exception) {
            }
            android.os.Process.killProcess(android.os.Process.myPid())
        }

        try {
            prefs = Prefs(this)
            prefs.ensureDefaultAzerbaijaniOnce()
            prefs.applyLanguage()
            prefs.applyTheme()
        } catch (e: Throwable) {
            super.onCreate(savedInstanceState)
            showFatalErrorDialog("Ошибка инициализации Prefs", e)
            return
        }

        super.onCreate(savedInstanceState)

        try {
            setContentView(R.layout.activity_main)
        } catch (e: Throwable) {
            showFatalErrorDialog("Ошибка разметки activity_main.xml", e)
            return
        }

        try {
            initOrRestoreTripSession()
            audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager

            bindViews()
            setupStationList()
            setupVolumeControl()
            setupShortcuts()
            setupTopBar()
            updateResponsiveDashboardVisibility()
            refreshWeather(force = false)
            maybeShowWhatsNewOrFirstLaunch()

            UpdateChecker.clearStaleUpdateIfInstalled(this)
            UpdateChecker.checkForUpdates(this, silentIfUpToDate = true) { info ->
                applyUpdateBadge(info)
            }
        } catch (e: Throwable) {
            showFatalErrorDialog("Ошибка запуска MainActivity", e)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateResponsiveDashboardVisibility()
        if (prefs.layoutStyle == 1) {
            lastGridViewportW = -1
            lastGridViewportH = -1
            lastCenteredGridStationId = null
            rebuildTileGridPages(force = true)
        } else {
            centerStationInCarousel(stationAdapter.activeIndex, instant = true)
        }
    }

    override fun onResume() {
        super.onResume()
        val nowMs = System.currentTimeMillis()
        initOrRestoreTripSession(nowMs)
        lastTripTickMs = nowMs
        FloatingPanelService.stop(this)
        prefs.applyLanguage()
        registerVolumeListeners()
        syncVolumeSeekBarFromSystem()
        UpdateChecker.clearStaleUpdateIfInstalled(this)
        UpdateChecker.resumePendingInstallIfNeeded(this)
        UpdateChecker.availableUpdate?.let { applyUpdateBadge(it) }
        updateResponsiveDashboardVisibility()
        refreshWeather(force = false)
        startGpsSpeedUpdates()

        val updated = StationRepository.loadStations(this)
        val styleChanged = lastGridLayoutStyle != prefs.layoutStyle
        if (updated != stations || styleChanged) {
            lastGridLayoutStyle = prefs.layoutStyle
            stations = updated
            updateChannelCounterDisplay()
            stationAdapter.updateStations(stations)
            if (prefs.layoutStyle == 1) {
                lastGridViewportW = -1
                lastGridViewportH = -1
                lastCenteredGridStationId = null
                rebuildTileGridPages(force = true)
            }
            val idx = (mediaController?.currentMediaItemIndex ?: prefs.lastStationIndex)
                .coerceIn(0, stations.lastIndex.coerceAtLeast(0))
            updateUiForStation(idx, instantScroll = true)
        }
        refreshGroupButtonsUi()
    }

    override fun onPause() {
        persistTripSessionState()
        lastTripTickMs = 0L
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

    private fun resetNonSplitTopRightConstraints() {
        val d = resources.displayMetrics.density
        (topLogoWave.layoutParams as? ConstraintLayout.LayoutParams)?.let { waveLp ->
            waveLp.startToStart = ConstraintLayout.LayoutParams.PARENT_ID
            waveLp.topToTop = ConstraintLayout.LayoutParams.PARENT_ID
            waveLp.topToBottom = ConstraintLayout.LayoutParams.UNSET
            waveLp.topMargin = 0
            topLogoWave.layoutParams = waveLp
        }
        (btnSettings.layoutParams as? ConstraintLayout.LayoutParams)?.let { sLp ->
            sLp.topToTop = ConstraintLayout.LayoutParams.PARENT_ID
            sLp.topToBottom = ConstraintLayout.LayoutParams.UNSET
            sLp.startToStart = ConstraintLayout.LayoutParams.UNSET
            sLp.startToEnd = ConstraintLayout.LayoutParams.UNSET
            sLp.endToStart = ConstraintLayout.LayoutParams.UNSET
            sLp.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
            sLp.topMargin = 0
            btnSettings.layoutParams = sLp
        }
        (btnEq.layoutParams as? ConstraintLayout.LayoutParams)?.let { eLp ->
            eLp.topToTop = ConstraintLayout.LayoutParams.PARENT_ID
            eLp.topToBottom = ConstraintLayout.LayoutParams.UNSET
            eLp.startToStart = ConstraintLayout.LayoutParams.UNSET
            eLp.startToEnd = ConstraintLayout.LayoutParams.UNSET
            eLp.endToStart = R.id.btnSettings
            eLp.endToEnd = ConstraintLayout.LayoutParams.UNSET
            eLp.topMargin = 0
            eLp.marginEnd = (6 * d).toInt()
            btnEq.layoutParams = eLp
        }
        (weatherWidgetBox.layoutParams as? ConstraintLayout.LayoutParams)?.let { wLp ->
            wLp.width = 0
            wLp.height = ConstraintLayout.LayoutParams.WRAP_CONTENT
            wLp.matchConstraintMinWidth = 0
            wLp.matchConstraintPercentWidth = 1.0f
            wLp.startToStart = ConstraintLayout.LayoutParams.PARENT_ID
            wLp.startToEnd = ConstraintLayout.LayoutParams.UNSET
            wLp.endToStart = ConstraintLayout.LayoutParams.UNSET
            wLp.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
            wLp.topToTop = ConstraintLayout.LayoutParams.UNSET
            wLp.topToBottom = R.id.headerBottomBarrier
            wLp.bottomToTop = ConstraintLayout.LayoutParams.UNSET
            wLp.bottomToBottom = ConstraintLayout.LayoutParams.UNSET
            wLp.marginStart = 0
            wLp.marginEnd = 0
            wLp.topMargin = (8 * d).toInt()
            wLp.bottomMargin = 0
            weatherWidgetBox.layoutParams = wLp
        }
        weatherWidgetBox.minimumWidth = 0
    }

    private fun applyCarClassicConstraints(
        isWideFullCar: Boolean,
        isSplitCar: Boolean
    ) {
        val d = resources.displayMetrics.density
        val weatherLp = weatherWidgetBox.layoutParams as? ConstraintLayout.LayoutParams
        val coverLp = coverBox.layoutParams as? ConstraintLayout.LayoutParams
        val titleLp = tvStationTitle.layoutParams as? ConstraintLayout.LayoutParams
        val trackLp = tvTrackTitle.layoutParams as? ConstraintLayout.LayoutParams
        val ctrlLp = controlsRow?.layoutParams as? ConstraintLayout.LayoutParams
        val volLp = volumeRow?.layoutParams as? ConstraintLayout.LayoutParams
        val slot1Lp = btnSlot1.layoutParams as? ConstraintLayout.LayoutParams
        val slot2Lp = btnSlot2.layoutParams as? ConstraintLayout.LayoutParams

        ensureCarTunerDeckAttached(isWideFullCar = isWideFullCar, isSplitCar = isSplitCar)
        val deck = carTunerDeckUi ?: return

        tvStationTitle.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC)
        tvStationTitle.letterSpacing = 0.02f
        tvStationTitle.maxLines = 1
        tvStationTitle.ellipsize = TextUtils.TruncateAt.END
        tvTrackTitle.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        tvTrackTitle.setTextColor(Color.parseColor("#E2E8F0"))

        if (isWideFullCar) {
            resetNonSplitTopRightConstraints()

            weatherLp?.let {
                it.startToStart = ConstraintLayout.LayoutParams.PARENT_ID
                it.endToEnd = ConstraintLayout.LayoutParams.UNSET
                it.matchConstraintPercentWidth = 0.48f
                it.topMargin = (8 * d).toInt()
                weatherWidgetBox.layoutParams = it
            }

            slot1Lp?.let {
                it.topToBottom = R.id.headerBottomBarrier
                it.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
                it.topMargin = (10 * d).toInt()
                btnSlot1.layoutParams = it
            }

            slot2Lp?.let {
                it.topToBottom = R.id.btnSlot1
                it.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
                btnSlot2.layoutParams = it
            }

            titleLp?.let {
                it.width = 0
                it.startToStart = ConstraintLayout.LayoutParams.PARENT_ID
                it.startToEnd = ConstraintLayout.LayoutParams.UNSET
                it.endToEnd = R.id.weatherWidgetBox
                it.endToStart = ConstraintLayout.LayoutParams.UNSET
                it.topToBottom = R.id.weatherWidgetBox
                it.topToTop = ConstraintLayout.LayoutParams.UNSET
                it.bottomToTop = R.id.tvTrackTitle
                it.bottomToBottom = ConstraintLayout.LayoutParams.UNSET
                it.marginStart = 0
                it.marginEnd = 0
                it.topMargin = (8 * d).toInt()
                tvStationTitle.layoutParams = it
            }
            tvStationTitle.gravity = Gravity.CENTER
            tvStationTitle.textSize = 32f

            trackLp?.let {
                it.width = 0
                it.startToStart = ConstraintLayout.LayoutParams.PARENT_ID
                it.endToEnd = R.id.weatherWidgetBox
                it.endToStart = ConstraintLayout.LayoutParams.UNSET
                it.topToBottom = R.id.tvStationTitle
                it.bottomToTop = R.id.coverBox
                it.bottomToBottom = ConstraintLayout.LayoutParams.UNSET
                it.marginStart = (12 * d).toInt()
                it.marginEnd = (12 * d).toInt()
                it.topMargin = (2 * d).toInt()
                tvTrackTitle.layoutParams = it
            }
            tvTrackTitle.gravity = Gravity.CENTER_VERTICAL
            tvTrackTitle.textSize = 20f
            lastAppliedTrackText = null
            applyTrackMarqueeIfNeeded(tvTrackTitle.text?.toString() ?: "")

            val tileW = (156 * d).toInt()
            val tileH = (168 * d).toInt()
            if (coverLp != null) {
                coverLp.width = tileW
                coverLp.height = tileH
                coverLp.startToStart = ConstraintLayout.LayoutParams.PARENT_ID
                coverLp.endToEnd = ConstraintLayout.LayoutParams.UNSET
                coverLp.endToStart = ConstraintLayout.LayoutParams.UNSET
                coverLp.topToBottom = R.id.tvTrackTitle
                coverLp.topToTop = ConstraintLayout.LayoutParams.UNSET
                coverLp.bottomToTop = R.id.stationsHeader
                coverLp.bottomToBottom = ConstraintLayout.LayoutParams.UNSET
                coverLp.topMargin = (8 * d).toInt()
                coverLp.bottomMargin = (8 * d).toInt()
                coverLp.verticalBias = 0.5f
                coverBox.layoutParams = coverLp
            }

            (deck.root.layoutParams as? ConstraintLayout.LayoutParams ?: ConstraintLayout.LayoutParams(
                0,
                ConstraintLayout.LayoutParams.WRAP_CONTENT
            )).let { dLp ->
                dLp.width = 0
                dLp.height = ConstraintLayout.LayoutParams.WRAP_CONTENT
                dLp.startToEnd = R.id.coverBox
                dLp.startToStart = ConstraintLayout.LayoutParams.UNSET
                dLp.endToEnd = R.id.weatherWidgetBox
                dLp.endToStart = ConstraintLayout.LayoutParams.UNSET
                dLp.topToTop = R.id.coverBox
                dLp.topToBottom = ConstraintLayout.LayoutParams.UNSET
                dLp.bottomToTop = R.id.controlsRow
                dLp.bottomToBottom = ConstraintLayout.LayoutParams.UNSET
                dLp.marginStart = (14 * d).toInt()
                dLp.marginEnd = (4 * d).toInt()
                dLp.topMargin = 0
                deck.root.layoutParams = dLp
            }

            ctrlLp?.let {
                it.width = 0
                it.startToEnd = R.id.coverBox
                it.startToStart = ConstraintLayout.LayoutParams.UNSET
                it.endToEnd = R.id.weatherWidgetBox
                it.endToStart = ConstraintLayout.LayoutParams.UNSET
                it.topToBottom = deck.root.id
                it.topToTop = ConstraintLayout.LayoutParams.UNSET
                it.bottomToTop = R.id.volumeRow
                it.bottomToBottom = ConstraintLayout.LayoutParams.UNSET
                it.marginStart = (14 * d).toInt()
                it.marginEnd = (4 * d).toInt()
                it.topMargin = (4 * d).toInt()
                controlsRow?.layoutParams = it
            }
            btnPrev.layoutParams = btnPrev.layoutParams.apply {
                width = (48 * d).toInt()
                height = (48 * d).toInt()
            }
            btnPlayPause.layoutParams = btnPlayPause.layoutParams.apply {
                width = (62 * d).toInt()
                height = (62 * d).toInt()
            }
            btnNext.layoutParams = btnNext.layoutParams.apply {
                width = (48 * d).toInt()
                height = (48 * d).toInt()
            }

            volLp?.let {
                it.width = 0
                it.startToEnd = R.id.coverBox
                it.startToStart = ConstraintLayout.LayoutParams.UNSET
                it.endToEnd = R.id.weatherWidgetBox
                it.endToStart = ConstraintLayout.LayoutParams.UNSET
                it.topToBottom = R.id.controlsRow
                it.topToTop = ConstraintLayout.LayoutParams.UNSET
                it.bottomToBottom = R.id.coverBox
                it.bottomToTop = ConstraintLayout.LayoutParams.UNSET
                it.marginStart = (14 * d).toInt()
                it.marginEnd = (8 * d).toInt()
                it.topMargin = (2 * d).toInt()
                it.bottomMargin = 0
                volumeRow?.layoutParams = it
            }

            tvCoverOnline.visibility = View.GONE
            tvCoverStreamBitrate?.visibility = View.GONE
            updateCoverBitrateBlink(false)
            configureCoverMarkSingleLine(20f)
            tvCoverFm.textSize = 14f
        } else if (isSplitCar) {
            weatherLp?.let {
                it.width = 0
                it.height = ConstraintLayout.LayoutParams.WRAP_CONTENT
                it.matchConstraintMinWidth = 0
                it.matchConstraintPercentWidth = 1.0f
                it.startToStart = ConstraintLayout.LayoutParams.PARENT_ID
                it.startToEnd = ConstraintLayout.LayoutParams.UNSET
                it.endToStart = ConstraintLayout.LayoutParams.UNSET
                it.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
                it.topToTop = ConstraintLayout.LayoutParams.PARENT_ID
                it.topToBottom = ConstraintLayout.LayoutParams.UNSET
                it.bottomToTop = ConstraintLayout.LayoutParams.UNSET
                it.bottomToBottom = ConstraintLayout.LayoutParams.UNSET
                it.marginStart = 0
                it.marginEnd = 0
                it.topMargin = 0
                it.bottomMargin = 0
                weatherWidgetBox.layoutParams = it
            }
            weatherWidgetBox.minimumWidth = 0
            weatherWidgetBox.minimumHeight = 0
            (weatherWidgetBox as? ViewGroup)?.apply {
                clipChildren = false
                clipToPadding = false
            }
            weatherWidgetBox.setPadding(
                (14 * d).toInt(),
                (9 * d).toInt(),
                (14 * d).toInt(),
                (9 * d).toInt()
            )
            tvWeatherLocationDate.textSize = 17.5f
            tvWeatherLocationDate.setTypeface(tvWeatherLocationDate.typeface, Typeface.BOLD)
            tvWeatherLocationDate.includeFontPadding = true
            tvWeatherDetails.textSize = 18f
            tvWeatherDetails.setTypeface(tvWeatherDetails.typeface, Typeface.BOLD)
            tvWeatherDetails.includeFontPadding = true
            tvWeatherDetails.maxLines = 2
            tvWeatherDetails.ellipsize = TextUtils.TruncateAt.END

            (topLogoWave.layoutParams as? ConstraintLayout.LayoutParams)?.let { waveLp ->
                waveLp.startToStart = ConstraintLayout.LayoutParams.PARENT_ID
                waveLp.topToTop = ConstraintLayout.LayoutParams.UNSET
                waveLp.topToBottom = R.id.weatherWidgetBox
                waveLp.topMargin = (10 * d).toInt()
                topLogoWave.layoutParams = waveLp
            }

            (btnSettings.layoutParams as? ConstraintLayout.LayoutParams)?.let { sLp ->
                sLp.width = (38 * d).toInt()
                sLp.height = (38 * d).toInt()
                sLp.topToTop = ConstraintLayout.LayoutParams.UNSET
                sLp.topToBottom = R.id.weatherWidgetBox
                sLp.startToStart = ConstraintLayout.LayoutParams.UNSET
                sLp.startToEnd = ConstraintLayout.LayoutParams.UNSET
                sLp.endToStart = ConstraintLayout.LayoutParams.UNSET
                sLp.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
                sLp.topMargin = (8 * d).toInt()
                btnSettings.layoutParams = sLp
            }

            (btnEq.layoutParams as? ConstraintLayout.LayoutParams)?.let { eLp ->
                eLp.width = (38 * d).toInt()
                eLp.height = (38 * d).toInt()
                eLp.topToTop = ConstraintLayout.LayoutParams.UNSET
                eLp.topToBottom = R.id.btnSettings
                eLp.startToStart = ConstraintLayout.LayoutParams.UNSET
                eLp.startToEnd = ConstraintLayout.LayoutParams.UNSET
                eLp.endToStart = ConstraintLayout.LayoutParams.UNSET
                eLp.endToEnd = R.id.btnSettings
                eLp.topMargin = (6 * d).toInt()
                eLp.marginEnd = 0
                btnEq.layoutParams = eLp
            }

            slot1Lp?.let {
                it.topToBottom = R.id.btnEq
                it.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
                it.topMargin = (8 * d).toInt()
                btnSlot1.layoutParams = it
            }

            slot2Lp?.let {
                it.topToBottom = R.id.btnSlot1
                it.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
                btnSlot2.layoutParams = it
            }

            titleLp?.let {
                it.width = 0
                it.height = ConstraintLayout.LayoutParams.WRAP_CONTENT
                it.startToStart = ConstraintLayout.LayoutParams.UNSET
                it.startToEnd = R.id.tvAppName
                it.endToStart = R.id.btnSettings
                it.endToEnd = ConstraintLayout.LayoutParams.UNSET
                it.topToBottom = R.id.weatherWidgetBox
                it.topToTop = ConstraintLayout.LayoutParams.UNSET
                it.bottomToTop = ConstraintLayout.LayoutParams.UNSET
                it.bottomToBottom = ConstraintLayout.LayoutParams.UNSET
                it.marginStart = (10 * d).toInt()
                it.marginEnd = (8 * d).toInt()
                it.topMargin = (7 * d).toInt()
                tvStationTitle.layoutParams = it
            }
            tvStationTitle.gravity = Gravity.CENTER
            tvStationTitle.textSize = 21f

            trackLp?.let {
                it.width = 0
                it.height = ConstraintLayout.LayoutParams.WRAP_CONTENT
                it.startToStart = ConstraintLayout.LayoutParams.UNSET
                it.startToEnd = R.id.tvAppName
                it.endToStart = R.id.btnSettings
                it.endToEnd = ConstraintLayout.LayoutParams.UNSET
                it.topToBottom = R.id.tvStationTitle
                it.topToTop = ConstraintLayout.LayoutParams.UNSET
                it.bottomToTop = ConstraintLayout.LayoutParams.UNSET
                it.bottomToBottom = ConstraintLayout.LayoutParams.UNSET
                it.marginStart = (10 * d).toInt()
                it.marginEnd = (8 * d).toInt()
                it.topMargin = (2 * d).toInt()
                tvTrackTitle.layoutParams = it
            }
            tvTrackTitle.gravity = Gravity.CENTER_VERTICAL
            tvTrackTitle.textSize = 16.5f
            tvTrackTitle.visibility = View.VISIBLE
            lastAppliedTrackText = null
            applyTrackMarqueeIfNeeded(tvTrackTitle.text?.toString() ?: "")

            val bottomAnchorId = classicBottomTelemetryCard?.card?.id ?: R.id.stationsHeader
            val splitTileW = (132 * d).toInt()
            val splitTileH = (146 * d).toInt()
            if (coverLp != null) {
                coverLp.width = splitTileW
                coverLp.height = splitTileH
                coverLp.startToStart = ConstraintLayout.LayoutParams.PARENT_ID
                coverLp.endToEnd = ConstraintLayout.LayoutParams.UNSET
                coverLp.endToStart = ConstraintLayout.LayoutParams.UNSET
                coverLp.topToBottom = R.id.tvTrackTitle
                coverLp.topToTop = ConstraintLayout.LayoutParams.UNSET
                coverLp.bottomToTop = bottomAnchorId
                coverLp.bottomToBottom = ConstraintLayout.LayoutParams.UNSET
                coverLp.topMargin = (6 * d).toInt()
                coverLp.bottomMargin = (6 * d).toInt()
                coverLp.verticalBias = 0.5f
                coverBox.layoutParams = coverLp
            }

            (deck.root.layoutParams as? ConstraintLayout.LayoutParams ?: ConstraintLayout.LayoutParams(
                0,
                ConstraintLayout.LayoutParams.WRAP_CONTENT
            )).let { dLp ->
                dLp.width = 0
                dLp.height = ConstraintLayout.LayoutParams.WRAP_CONTENT
                dLp.startToEnd = R.id.coverBox
                dLp.startToStart = ConstraintLayout.LayoutParams.UNSET
                dLp.endToStart = R.id.btnSlot1
                dLp.endToEnd = ConstraintLayout.LayoutParams.UNSET
                dLp.topToTop = R.id.coverBox
                dLp.topToBottom = ConstraintLayout.LayoutParams.UNSET
                dLp.bottomToTop = R.id.controlsRow
                dLp.bottomToBottom = ConstraintLayout.LayoutParams.UNSET
                dLp.marginStart = (10 * d).toInt()
                dLp.marginEnd = (6 * d).toInt()
                dLp.topMargin = 0
                deck.root.layoutParams = dLp
            }

            ctrlLp?.let {
                it.width = 0
                it.startToEnd = R.id.coverBox
                it.startToStart = ConstraintLayout.LayoutParams.UNSET
                it.endToStart = R.id.btnSlot1
                it.endToEnd = ConstraintLayout.LayoutParams.UNSET
                it.topToBottom = deck.root.id
                it.topToTop = ConstraintLayout.LayoutParams.UNSET
                it.bottomToTop = R.id.volumeRow
                it.bottomToBottom = ConstraintLayout.LayoutParams.UNSET
                it.marginStart = (10 * d).toInt()
                it.marginEnd = (6 * d).toInt()
                it.topMargin = (2 * d).toInt()
                controlsRow?.layoutParams = it
            }
            btnPrev.layoutParams = btnPrev.layoutParams.apply {
                width = (44 * d).toInt()
                height = (44 * d).toInt()
            }
            btnPlayPause.layoutParams = btnPlayPause.layoutParams.apply {
                width = (56 * d).toInt()
                height = (56 * d).toInt()
            }
            btnNext.layoutParams = btnNext.layoutParams.apply {
                width = (44 * d).toInt()
                height = (44 * d).toInt()
            }

            volLp?.let {
                it.width = 0
                it.startToEnd = R.id.coverBox
                it.startToStart = ConstraintLayout.LayoutParams.UNSET
                it.endToStart = R.id.btnSlot1
                it.endToEnd = ConstraintLayout.LayoutParams.UNSET
                it.topToBottom = R.id.controlsRow
                it.topToTop = ConstraintLayout.LayoutParams.UNSET
                it.bottomToBottom = R.id.coverBox
                it.bottomToTop = ConstraintLayout.LayoutParams.UNSET
                it.marginStart = (10 * d).toInt()
                it.marginEnd = (6 * d).toInt()
                it.topMargin = (2 * d).toInt()
                it.bottomMargin = 0
                volumeRow?.layoutParams = it
            }

            tvCoverOnline.visibility = View.GONE
            ensureCoverStreamBitrateLabel()
            tvCoverStreamBitrate?.visibility = View.VISIBLE
            tvCoverStreamBitrate?.textSize = 15f
            tvCoverStreamBitrate?.setTextColor(Color.parseColor(ELECTRIC_BLUE_BITRATE))
            updateCoverBitrateBlink(mediaController?.isPlaying ?: RadioService.isPlayingNow)
            configureCoverMarkSingleLine(15.5f)
            tvCoverFm.textSize = 12f
        }
    }

    private fun applyPhoneLandscapeClassicLayout(d: Float) {
        resetNonSplitTopRightConstraints()
        carTunerDeckUi?.root?.visibility = View.GONE
        val coverLp = coverBox.layoutParams as? ConstraintLayout.LayoutParams
        val titleLp = tvStationTitle.layoutParams as? ConstraintLayout.LayoutParams
        val trackLp = tvTrackTitle.layoutParams as? ConstraintLayout.LayoutParams
        val ctrlLp = controlsRow?.layoutParams as? ConstraintLayout.LayoutParams
        val volLp = volumeRow?.layoutParams as? ConstraintLayout.LayoutParams
        val headerLp = stationsHeader?.layoutParams as? ConstraintLayout.LayoutParams
        val slot1Lp = btnSlot1.layoutParams as? ConstraintLayout.LayoutParams
        val slot2Lp = btnSlot2.layoutParams as? ConstraintLayout.LayoutParams

        coverLp?.let {
            it.width = (82 * d).toInt()
            it.height = (82 * d).toInt()
            it.startToStart = ConstraintLayout.LayoutParams.PARENT_ID
            it.endToEnd = ConstraintLayout.LayoutParams.UNSET
            it.topToBottom = R.id.headerBottomBarrier
            it.bottomToTop = ConstraintLayout.LayoutParams.UNSET
            it.topMargin = (2 * d).toInt()
            coverBox.layoutParams = it
        }

        slot1Lp?.let {
            it.topToBottom = R.id.headerBottomBarrier
            it.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
            it.topMargin = (2 * d).toInt()
            btnSlot1.layoutParams = it
        }

        slot2Lp?.let {
            it.topToBottom = R.id.btnSlot1
            it.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
            it.topMargin = (6 * d).toInt()
            btnSlot2.layoutParams = it
        }

        titleLp?.let {
            it.width = 0
            it.startToEnd = R.id.coverBox
            it.startToStart = ConstraintLayout.LayoutParams.UNSET
            it.endToStart = R.id.btnSlot1
            it.endToEnd = ConstraintLayout.LayoutParams.UNSET
            it.topToTop = R.id.coverBox
            it.topToBottom = ConstraintLayout.LayoutParams.UNSET
            it.bottomToTop = ConstraintLayout.LayoutParams.UNSET
            it.marginStart = (10 * d).toInt()
            it.marginEnd = (8 * d).toInt()
            it.topMargin = 0
            tvStationTitle.layoutParams = it
        }
        tvStationTitle.gravity = Gravity.START or Gravity.CENTER_VERTICAL
        tvStationTitle.textSize = 17f

        trackLp?.let {
            it.width = 0
            it.startToStart = R.id.tvStationTitle
            it.endToEnd = R.id.tvStationTitle
            it.topToBottom = R.id.tvStationTitle
            it.bottomToTop = ConstraintLayout.LayoutParams.UNSET
            it.topMargin = (1 * d).toInt()
            tvTrackTitle.layoutParams = it
        }
        tvTrackTitle.gravity = Gravity.START or Gravity.CENTER_VERTICAL
        tvTrackTitle.textSize = 12.5f

        ctrlLp?.let {
            it.width = ConstraintLayout.LayoutParams.WRAP_CONTENT
            it.startToStart = R.id.tvStationTitle
            it.endToEnd = R.id.tvStationTitle
            it.topToBottom = R.id.tvTrackTitle
            it.topToTop = ConstraintLayout.LayoutParams.UNSET
            it.bottomToTop = ConstraintLayout.LayoutParams.UNSET
            it.bottomToBottom = ConstraintLayout.LayoutParams.UNSET
            it.topMargin = (4 * d).toInt()
            controlsRow?.layoutParams = it
        }

        btnPrev.layoutParams = btnPrev.layoutParams.apply {
            width = (38 * d).toInt()
            height = (38 * d).toInt()
        }
        btnPlayPause.layoutParams = btnPlayPause.layoutParams.apply {
            width = (48 * d).toInt()
            height = (48 * d).toInt()
        }
        btnNext.layoutParams = btnNext.layoutParams.apply {
            width = (38 * d).toInt()
            height = (38 * d).toInt()
        }

        volLp?.let {
            it.width = 0
            it.startToStart = ConstraintLayout.LayoutParams.PARENT_ID
            it.endToStart = R.id.btnSlot1
            it.endToEnd = ConstraintLayout.LayoutParams.UNSET
            it.topToBottom = R.id.controlsRow
            it.topToTop = ConstraintLayout.LayoutParams.UNSET
            it.bottomToTop = R.id.stationsHeader
            it.bottomToBottom = ConstraintLayout.LayoutParams.UNSET
            it.marginStart = (8 * d).toInt()
            it.marginEnd = (10 * d).toInt()
            it.topMargin = (6 * d).toInt()
            it.bottomMargin = (4 * d).toInt()
            volumeRow?.layoutParams = it
        }

        headerLp?.let {
            it.topToBottom = ConstraintLayout.LayoutParams.UNSET
            it.bottomToTop = R.id.rvStations
            it.bottomMargin = (3 * d).toInt()
            stationsHeader?.layoutParams = it
        }

        rvStations.layoutParams = rvStations.layoutParams.apply {
            height = (102 * d).toInt()
        }
        configureCoverMarkSingleLine(16f)
        tvCoverFm.textSize = 10f
    }

    private fun updateResponsiveDashboardVisibility() {
        val isGridTheme = prefs.layoutStyle == 1
        val screenWidthDp = resources.configuration.screenWidthDp
        val isPhoneProfile = prefs.deviceProfile == "phone"
        val isCarMode = !isPhoneProfile
        val isWideLandscape = isCarMode && screenWidthDp >= 720
        val isCompactSplitCar = isCarMode && !isWideLandscape
        val isPhoneLandscape = isPhoneProfile &&
            resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

        val widePanel = wideTelemetryPanel ?: findViewById<LinearLayout>(R.id.wideTelemetryPanel)
        wideTelemetryPanel = widePanel

        if (isGridTheme) {
            stopTrackScrollAnimator()
            stopCoverMarkScrollAnimator()
            resetNonSplitTopRightConstraints()
            bgWaveView?.setAnimating(false)
            bgWaveView?.visibility = View.GONE
            carTunerDeckUi?.root?.visibility = View.GONE
            gridThemeContainer?.visibility = View.VISIBLE
            tvGridHeaderWeather?.visibility = if (prefs.weatherEnabled) View.VISIBLE else View.GONE
            weatherWidgetBox.visibility = View.GONE
            widePanel?.visibility = View.GONE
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
            updateClassicBottomTelemetryCard(show = false, isPhone = isPhoneProfile)

            val d = resources.displayMetrics.density
            val gridBottomBar = findViewById<LinearLayout>(R.id.gridBottomBar)
            if (gridBottomBar != null) {
                if (isCarMode) {
                    ensureGridCarUpperCard(
                        isWideCarScreen = isWideLandscape,
                        isSplitCarScreen = isCompactSplitCar
                    )
                } else {
                    stopGridTrackScrollAnimator()
                    stopGridStationScrollAnimator()
                    gridThemeContainer?.findViewWithTag<View>("gridCarUpperCard")?.visibility = View.GONE
                    tvGridNowTrack?.visibility = View.GONE
                    gridBottomBar.setPadding((10 * d).toInt(), (8 * d).toInt(), (10 * d).toInt(), (8 * d).toInt())
                    val lp = gridBottomBar.layoutParams as? LinearLayout.LayoutParams
                    if (lp != null) {
                        lp.height = LinearLayout.LayoutParams.WRAP_CONTENT
                        lp.topMargin = (2 * d).toInt()
                        lp.bottomMargin = (2 * d).toInt()
                        gridBottomBar.layoutParams = lp
                    }
                }
            }

            ensureGridHeaderUpdateBadge()
            ensureGridTelemetryCardAttached()
            updateGridHeaderWeatherText()
            UpdateChecker.availableUpdate?.let { applyUpdateBadge(it) }
            updateRoadNavigatorButton()
            refreshGroupButtonsUi()
            rebuildTileGridPages(force = true)
            updateRightDashboardClockAndTelemetry()
            return
        }

        stopGridTrackScrollAnimator()
        stopGridStationScrollAnimator()
        val playingNow = mediaController?.isPlaying ?: RadioService.isPlayingNow
        bgWaveView?.visibility = View.VISIBLE
        bgWaveView?.setAnimating(playingNow)

        gridThemeContainer?.visibility = View.GONE
        tvGridHeaderWeather?.visibility = View.GONE
        gridUpdateBadge?.clearAnimation()
        gridUpdateBadge?.visibility = View.GONE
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

        ensureCoverStreamBitrateLabel()

        val d = resources.displayMetrics.density
        if (isWideLandscape) {
            widePanel?.visibility = View.VISIBLE
            tvBottomTelemetry?.visibility = View.GONE
            ensureWideRightTelemetryAttached()
            updateClassicBottomTelemetryCard(show = false, isPhone = false)
        } else if (isPhoneLandscape) {
            widePanel?.visibility = View.GONE
            tvBottomTelemetry?.visibility = View.GONE
            updateClassicBottomTelemetryCard(show = false, isPhone = true)
        } else {
            widePanel?.visibility = View.GONE
            updateClassicBottomTelemetryCard(
                show = isPhoneProfile || isCompactSplitCar,
                isPhone = isPhoneProfile
            )
        }

        if (isCarMode) {
            applyCarClassicConstraints(
                isWideFullCar = isWideLandscape,
                isSplitCar = isCompactSplitCar
            )
        } else {
            resetNonSplitTopRightConstraints()
        }

        weatherWidgetBox.visibility = if (prefs.weatherEnabled && !isPhoneLandscape) View.VISIBLE else View.GONE

        if (isPhoneProfile) {
            carTunerDeckUi?.root?.visibility = View.GONE
            tvCoverStreamBitrate?.visibility = View.GONE
            updateCoverBitrateBlink(false)
            if (isPhoneLandscape) {
                applyPhoneLandscapeClassicLayout(d)
            } else {
                btnPrev.layoutParams = btnPrev.layoutParams.apply {
                    width = (48 * d).toInt()
                    height = (48 * d).toInt()
                }
                btnPlayPause.layoutParams = btnPlayPause.layoutParams.apply {
                    width = (64 * d).toInt()
                    height = (64 * d).toInt()
                }
                btnNext.layoutParams = btnNext.layoutParams.apply {
                    width = (48 * d).toInt()
                    height = (48 * d).toInt()
                }
                coverBox.layoutParams = coverBox.layoutParams.apply {
                    width = (124 * d).toInt()
                    height = (124 * d).toInt()
                }
                tvStationTitle.textSize = 22f
                tvTrackTitle.textSize = 14.5f
                rvStations.setPadding(0, 0, 0, (4 * d).toInt())
                rvStations.layoutParams = rvStations.layoutParams.apply {
                    height = (138 * d).toInt()
                }
                configureCoverMarkSingleLine(18f)
                tvCoverFm.textSize = 14f
            }
            coverBox.requestLayout()
            rvStations.requestLayout()
        } else {
            tvWeatherLocationDate.setTypeface(tvWeatherLocationDate.typeface, Typeface.BOLD)
            tvWeatherDetails.setTypeface(tvWeatherDetails.typeface, Typeface.BOLD)
            if (isWideLandscape) {
                weatherWidgetBox.setPadding(
                    (14 * d).toInt(),
                    (9 * d).toInt(),
                    (14 * d).toInt(),
                    (9 * d).toInt()
                )
                tvCoverOnline.visibility = View.GONE
                tvCoverStreamBitrate?.visibility = View.GONE
                updateCoverBitrateBlink(false)
                tvWeatherLocationDate.textSize = 13f
                tvWeatherDetails.textSize = 18.5f
                tvWeatherDetails.maxLines = 2
                rvStations.setPadding(0, 0, 0, (6 * d).toInt())
                rvStations.layoutParams = rvStations.layoutParams.apply {
                    height = (142 * d).toInt()
                }
            } else {
                tvCoverOnline.visibility = View.GONE
                tvCoverStreamBitrate?.visibility = View.VISIBLE
                updateCoverBitrateBlink(playingNow)
                tvWeatherLocationDate.textSize = 17.5f
                tvWeatherDetails.textSize = 18f
                tvWeatherDetails.maxLines = 2
                rvStations.setPadding(0, 0, 0, (6 * d).toInt())
                rvStations.layoutParams = rvStations.layoutParams.apply {
                    height = (142 * d).toInt()
                }
            }
            weatherWidgetBox.requestLayout()
            coverBox.requestLayout()
            rvStations.requestLayout()
        }

        refreshGroupButtonsUi()
        UpdateChecker.availableUpdate?.let { applyUpdateBadge(it) }
        updateRoadNavigatorButton()
        updateRightDashboardClockAndTelemetry()
    }

    private fun updateGridHeaderWeatherText() {
        val tv = tvGridHeaderWeather ?: return
        if (tv.visibility != View.VISIBLE) return
        val lang = prefs.languageCode
        val info = latestWeather
        val city = info?.cityName(lang) ?: WeatherHelper.currentCityName(this)
        val detail = info?.detailedLine(lang) ?: ""
        val isWideScreen = resources.configuration.screenWidthDp >= 720
        val hasBadge = gridUpdateBadge?.visibility == View.VISIBLE
        val cleanDetail = if (detail.isNotBlank()) {
            detail
                .replace(", ощущается ", ", ощ. ")
                .replace(", hiss olunur ", ", hiss ")
                .replace(", feels like ", ", feels ")
                .replace(", пасмурно,", ",")
                .replace(", облачно,", ",")
                .replace(", ясно,", ",")
                .replace(", дождь,", ",")
                .replace(", снег,", ",")
                .replace(", туман,", ",")
                .replace(", buludlu,", ",")
                .replace(", açıq,", ",")
                .replace(", yağış,", ",")
                .replace(", qar,", ",")
                .replace(", duman,", ",")
                .replace(", cloudy,", ",")
                .replace(", clear,", ",")
                .replace(", rain,", ",")
                .replace(", snow,", ",")
                .replace(", fog,", ",")
                .replace("ветер ", "💨")
                .replace("külək ", "💨")
                .replace("wind ", "💨")
        } else {
            ""
        }
        val combined = if (cleanDetail.isNotBlank()) "$city • $cleanDetail" else city
        tv.text = combined
        tv.setTypeface(tv.typeface, Typeface.BOLD)
        tv.textSize = when {
            isWideScreen && !hasBadge && combined.length <= 36 -> 22f
            isWideScreen && combined.length <= 42 -> 20f
            isWideScreen -> 18.5f
            combined.length <= 30 -> 18.5f
            else -> 17f
        }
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

    private fun formatTripDuration(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
        } else {
            String.format(Locale.US, "%02d:%02d", mins, secs)
        }
    }

    private fun updateRightDashboardClockAndTelemetry() {
        ensureTripDayFresh()
        val lang = prefs.languageCode
        val isWideCarMode = prefs.deviceProfile != "phone" && resources.configuration.screenWidthDp >= 720
        val speedUnit = when (lang) {
            "az" -> "km/s"
            "en" -> "km/h"
            else -> "км/ч"
        }
        val distUnit = when (lang) {
            "az" -> "km"
            "en" -> "km"
            else -> "км"
        }
        val speedStr = currentSpeedKmh?.let { "$it $speedUnit" } ?: "0 $speedUnit"
        val courseStr = formatCourseDir(currentBearingDeg, lang)

        val distKm = tripDistanceMeters / 1000.0
        val tripDistStr = String.format(Locale.US, "%.1f %s", distKm, distUnit)
        val tripTimeStr = formatTripDuration(tripMovingTimeMs)
        val tripMaxStr = "$tripMaxSpeedKmh $speedUnit"
        val resetLabel = when (lang) {
            "az" -> "↺ Sıfırla"
            "en" -> "↺ Reset"
            else -> "↺ Сброс"
        }

        RadioService.instance?.flushTrafficUsage()
        val dayBytes = prefs.getDailyTrafficBytes()
        val monthBytes = prefs.getMonthlyTrafficBytes()

        fun fmtTraffic(bytes: Long): String {
            val mb = bytes / (1024.0 * 1024.0)
            return if (mb >= 1024.0) {
                String.format(Locale.US, "%.2f GB", mb / 1024.0)
            } else {
                String.format(Locale.US, "%.1f MB", mb)
            }
        }

        val dayStr = fmtTraffic(dayBytes)
        val monthStr = fmtTraffic(monthBytes)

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
        val netMainStr = when (lang) {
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
        val tileBitrateStr = when (lang) {
            "az" -> "$br kbit/s$saveLabel"
            "en" -> "$br kbps$saveLabel"
            else -> "$br кбит/с$saveLabel"
        }
        val netSubStr = when (lang) {
            "az" -> "Yayım: $tileBitrateStr"
            "en" -> "Stream: $tileBitrateStr"
            else -> "Поток: $tileBitrateStr"
        }

        val playingNow = mediaController?.isPlaying ?: RadioService.isPlayingNow
        if (isWideCarMode) {
            tvCoverStreamBitrate?.visibility = View.GONE
            updateCoverBitrateBlink(false)
            tvBottomTelemetry?.visibility = View.GONE
        } else if (prefs.deviceProfile != "phone" && prefs.layoutStyle == 0) {
            tvCoverStreamBitrate?.visibility = View.VISIBLE
            tvCoverStreamBitrate?.textSize = 15f
            tvCoverStreamBitrate?.setTextColor(Color.parseColor(ELECTRIC_BLUE_BITRATE))
            tvCoverStreamBitrate?.text = tileBitrateStr
            updateCoverBitrateBlink(playingNow)
        } else {
            tvCoverStreamBitrate?.text = tileBitrateStr
            updateCoverBitrateBlink(playingNow && tvCoverStreamBitrate?.visibility == View.VISIBLE)
        }

        wideRightTelemetryUi?.let { wUi ->
            wUi.speedLabelTv.text = when (lang) { "az" -> "HIZ"; "en" -> "SPEED"; else -> "СКОРОСТЬ" }
            wUi.speedValueTv.textSize = if (speedStr.length >= 8) 21f else 26f
            wUi.speedValueTv.text = speedStr
            wUi.gpsHintTv.text = if (gpsTrackingActive) "GPS" else tr("GPS sönülü", "GPS выкл", "GPS off")

            wUi.courseLabelTv.text = when (lang) { "az" -> "İSTİQAMƏT"; "en" -> "COURSE"; else -> "КУРС" }
            wUi.courseValueTv.textSize = if (courseStr.length >= 9) 19f else 24f
            wUi.courseValueTv.text = courseStr

            wUi.dayLabelTv.text = when (lang) { "az" -> "GÜNLÜK TRAFİK"; "en" -> "DAILY TRAFFIC"; else -> "ТРАФИК ЗА ДЕНЬ" }
            wUi.dayValueTv.text = dayStr

            wUi.monthLabelTv.text = when (lang) { "az" -> "AYLIQ TRAFİK"; "en" -> "MONTHLY TRAFFIC"; else -> "ТРАФИК ЗА МЕСЯЦ" }
            wUi.monthValueTv.text = monthStr

            wUi.netMainTv.text = netMainStr
            wUi.netSubTv.text = netSubStr

            wUi.tripTitleTv.text = when (lang) {
                "az" -> "SƏFƏR (GPS)"
                "en" -> "TRIP (GPS)"
                else -> "ПОЕЗДКА (GPS)"
            }
            wUi.tripResetBtn.text = resetLabel

            wUi.tripDistLabelTv.text = when (lang) { "az" -> "MƏSAFƏ"; "en" -> "DISTANCE"; else -> "ПУТЬ" }
            wUi.tripDistValueTv.text = tripDistStr

            wUi.tripTimeLabelTv.text = when (lang) { "az" -> "VAXT"; "en" -> "TIME"; else -> "ВРЕМЯ" }
            wUi.tripTimeValueTv.text = tripTimeStr

            wUi.tripMaxLabelTv.text = when (lang) { "az" -> "MAKS."; "en" -> "MAX"; else -> "МАКС." }
            wUi.tripMaxValueTv.textSize = if (tripMaxStr.length >= 8) 17f else 20f
            wUi.tripMaxValueTv.text = tripMaxStr
        }

        classicBottomTripBar?.let { tBar ->
            tBar.titleTv.text = when (lang) {
                "az" -> "SƏFƏR (GPS)"
                "en" -> "TRIP (GPS)"
                else -> "ПОЕЗДКА (GPS)"
            }
            tBar.resetBtn.text = resetLabel

            tBar.distLabelTv.text = when (lang) { "az" -> "MƏSAFƏ"; "en" -> "DIST"; else -> "ПУТЬ" }
            tBar.distValueTv.text = tripDistStr

            tBar.timeLabelTv.text = when (lang) { "az" -> "VAXT"; "en" -> "TIME"; else -> "ВРЕМЯ" }
            tBar.timeValueTv.text = tripTimeStr

            tBar.maxLabelTv.text = when (lang) { "az" -> "MAKS."; "en" -> "MAX"; else -> "МАКС." }
            tBar.maxValueTv.text = tripMaxStr
        }

        gridTripResetBtn?.text = "GPS $resetLabel"

        tvGridDailyTraffic?.text = when (lang) { "az" -> "Günlük: $dayStr"; "en" -> "Today: $dayStr"; else -> "За день: $dayStr" }
        tvGridTelemetry?.text = "$speedStr • $tripDistStr • $tripTimeStr • $tripMaxStr • $courseStr • $netName • ${br}k"
        if (!isWideCarMode) {
            tvBottomTelemetry?.text = "$netName • $dayStr • $monthStr"
        }

        val isClassicSplitCar = prefs.layoutStyle == 0 &&
            prefs.deviceProfile != "phone" &&
            resources.configuration.screenWidthDp < 720
        val netColumnValue = if (isClassicSplitCar) netName else "$netName • ${br}k"
        refreshFiveColumnTelemetryLabels(
            speedStr = speedStr,
            tripDistStr = tripDistStr,
            tripTimeStr = tripTimeStr,
            tripMaxStr = tripMaxStr,
            courseStr = courseStr,
            netCompactStr = netColumnValue,
            dayStr = dayStr,
            monthStr = monthStr
        )

        if (prefs.layoutStyle == 1 && prefs.deviceProfile != "phone") {
            val activeSt = stations.getOrNull(stationAdapter.activeIndex)
            if (activeSt != null) {
                val artist = mediaController?.mediaMetadata?.artist?.toString()?.trim()
                val title = mediaController?.mediaMetadata?.title?.toString()?.trim()
                val liveTrack = when {
                    !artist.isNullOrBlank() && !title.isNullOrBlank() -> "$artist — $title"
                    !artist.isNullOrBlank() -> artist
                    !title.isNullOrBlank() -> title
                    else -> if (activeSt.subtitle.isNotBlank()) activeSt.subtitle else "LIVE BROADCAST"
                }
                updateGridCarNowPlaying(activeSt.name, liveTrack)
            }
        }
    }

    private fun startGpsSpeedUpdates() {
        if (prefs.deviceProfile == "phone") {
            updateRightDashboardClockAndTelemetry()
            return
        }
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

    private fun toggleFavoriteFilterAction() {
        if (!prefs.showFavoritesOnly && prefs.favoriteStationIds.isEmpty()) {
            val msg = tr(
                "Seçilmişlər siyahısı hələ boşdur — ☆ düyməsinə toxunun",
                "Список избранных пока пуст — нажмите ☆ чтобы добавить канал",
                "Favorites list is empty — tap ☆ to add a station"
            )
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            return
        }
        prefs.showFavoritesOnly = !prefs.showFavoritesOnly
        if (prefs.showFavoritesOnly) {
            prefs.showExtraStations = false
        }
        reloadStationListAndService(resetToFirstPage = true)
    }

    private fun toggleCurrentStationFavoriteAction() {
        val activeStation = stations.getOrNull(stationAdapter.activeIndex)
            ?: gridPagerAdapter?.currentSelectedOrActiveStation()
            ?: stations.firstOrNull()
            ?: return
        val added = prefs.toggleFavorite(activeStation.id)
        refreshGroupButtonsUi()
        val msg = if (added) "★ ${activeStation.name}" else "☆ ${activeStation.name}"
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        if (prefs.showFavoritesOnly && !added) {
            reloadStationListAndService(resetToFirstPage = true)
        }
    }

    private fun bindViews() {
        mainRoot = findViewById(R.id.mainRoot)
        topLogoWave = findViewById(R.id.topLogoWave)
        bgWaveView = findViewById(R.id.bgWaveView)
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

        wideTelemetryPanel = findViewById(R.id.wideTelemetryPanel)
        stationsHeader = findViewById(R.id.stationsHeader)
        stationsHeaderRow1 = findViewById(R.id.stationsHeaderRow1)
        stationsHeaderRow2 = findViewById(R.id.stationsHeaderRow2)
        stationsHeaderSpacer = findViewById(R.id.stationsHeaderSpacer)
        controlsRow = findViewById(R.id.controlsRow)
        volumeRow = findViewById(R.id.volumeRow)

        gridThemeContainer = findViewById(R.id.gridThemeContainer)
        tvGridHeaderWeather = findViewById(R.id.tvGridHeaderWeather)
        vpGridPages = findViewById(R.id.vpGridPages)
        tvGridPageIndicator = findViewById(R.id.tvGridPageIndicator)
        tvGridTelemetry = findViewById(R.id.tvGridTelemetry)
        tvGridNowStation = findViewById(R.id.tvGridNowStation)
        btnGridFavFilter = findViewById(R.id.btnGridFavFilter)
        btnGridAddFav = findViewById(R.id.btnGridAddFav)
        btnGridStations = findViewById(R.id.btnGridStations)
        btnGridExtra = findViewById(R.id.btnGridExtra)
        btnGridEdit = findViewById(R.id.btnGridEdit)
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

        tvUpdateBadge = findViewById(R.id.tvUpdateBadge)
        tvUpdateBadge?.setOnClickListener { triggerUpdateAction() }

        tvGridDailyTraffic?.setOnLongClickListener {
            resetDailyTrafficAction()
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

        btnToggleExtra.visibility = View.GONE
        btnGridExtra?.visibility = View.GONE

        btnGridStations?.setOnClickListener {
            var changed = false
            if (prefs.showFavoritesOnly) {
                prefs.showFavoritesOnly = false
                changed = true
            }
            if (prefs.showExtraStations) {
                prefs.showExtraStations = false
                changed = true
            }
            if (changed) {
                reloadStationListAndService(resetToFirstPage = true)
            } else {
                refreshGroupButtonsUi()
            }
        }

        btnFilterFavorites.setOnClickListener { toggleFavoriteFilterAction() }
        btnGridFavFilter?.setOnClickListener { toggleFavoriteFilterAction() }

        btnAddCurrentFav.setOnClickListener { toggleCurrentStationFavoriteAction() }
        btnGridAddFav?.setOnClickListener { toggleCurrentStationFavoriteAction() }

        val openEditAction = {
            startActivity(Intent(this, EditStationsActivity::class.java))
        }
        btnEditStations.setOnClickListener { openEditAction() }
        btnGridEdit?.setOnClickListener { openEditAction() }
    }

    private fun reloadStationListAndService(resetToFirstPage: Boolean = false) {
        val prevActiveStationId = stations.getOrNull(stationAdapter.activeIndex)?.id
            ?: gridPagerAdapter?.currentSelectedOrActiveStation()?.id

        stations = StationRepository.loadStations(this)
        updateChannelCounterDisplay()
        stationAdapter.updateStations(stations)
        RadioService.reloadPlaylist(this)

        val matchedIdx = if (!resetToFirstPage && !prevActiveStationId.isNullOrBlank()) {
            stations.indexOfFirst { it.id == prevActiveStationId }.takeIf { it >= 0 } ?: 0
        } else {
            0
        }

        if (prefs.layoutStyle == 1) {
            lastGridViewportW = -1
            lastGridViewportH = -1
            lastCenteredGridStationId = null
            gridAnchorStationId = null
            rebuildTileGridPages(
                force = true,
                resetToFirstPage = resetToFirstPage,
                preferredStationIndex = matchedIdx
            )
        }
        updateUiForStation(matchedIdx, instantScroll = true)
        refreshGroupButtonsUi()
        updateRightDashboardClockAndTelemetry()
    }

    private fun refreshGroupButtonsUi() {
        val lang = prefs.languageCode
        val accent = Color.parseColor("#3B82F6")
        val normalText = ContextCompat.getColor(this, R.color.text_primary)
        val isPhone = prefs.deviceProfile == "phone"
        val isCarMode = !isPhone
        val screenWidthDp = resources.configuration.screenWidthDp
        val isWideCarScreen = isCarMode && screenWidthDp >= 720
        val isSplitCarScreen = isCarMode && !isWideCarScreen
        val isVeryCompactGridBar = screenWidthDp < 840
        val isCompactPortraitPhone = isPhone &&
            resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
        val isPhoneLandscape = isPhone &&
            resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

        btnToggleExtra.visibility = View.GONE
        btnGridExtra?.visibility = View.GONE

        val row1 = stationsHeaderRow1 ?: findViewById(R.id.stationsHeaderRow1)
        val row2 = stationsHeaderRow2 ?: findViewById(R.id.stationsHeaderRow2)
        val spacer = stationsHeaderSpacer ?: findViewById(R.id.stationsHeaderSpacer)
        stationsHeaderRow1 = row1
        stationsHeaderRow2 = row2
        stationsHeaderSpacer = spacer

        if (row1 != null && row2 != null) {
            if (!isPhone) {
                if (btnAddCurrentFav.parent !== row1) {
                    (btnAddCurrentFav.parent as? ViewGroup)?.removeView(btnAddCurrentFav)
                    row1.addView(btnAddCurrentFav)
                }
                if (spacer != null && spacer.parent !== row1) {
                    (spacer.parent as? ViewGroup)?.removeView(spacer)
                    row1.addView(spacer)
                }
                if (btnEditStations.parent !== row1) {
                    (btnEditStations.parent as? ViewGroup)?.removeView(btnEditStations)
                    row1.addView(btnEditStations)
                }
                row2.visibility = View.GONE
            } else {
                if (btnAddCurrentFav.parent !== row2) {
                    (btnAddCurrentFav.parent as? ViewGroup)?.removeView(btnAddCurrentFav)
                    row2.addView(btnAddCurrentFav)
                }
                if (spacer != null && spacer.parent !== row2) {
                    (spacer.parent as? ViewGroup)?.removeView(spacer)
                    row2.addView(spacer)
                }
                if (btnEditStations.parent !== row2) {
                    (btnEditStations.parent as? ViewGroup)?.removeView(btnEditStations)
                    row2.addView(btnEditStations)
                }
                row2.visibility = View.VISIBLE
            }
        }

        val headerTextSize = when {
            !isPhone -> 17.5f
            isPhoneLandscape -> 13.5f
            else -> 15f
        }
        val d = resources.displayMetrics.density
        findViewById<TextView>(R.id.tvStationsSectionTitle)?.apply {
            textSize = headerTextSize
            text = when (lang) {
                "az" -> "Radiostansiyalar"
                "en" -> "Radio Stations"
                else -> "Радиостанции"
            }
        }
        tvStationCount.textSize = headerTextSize

        val favsLabel = if (isCompactPortraitPhone) {
            when (lang) {
                "az" -> if (prefs.showFavoritesOnly) "★ Seçil. ✓" else "★ Seçil."
                "en" -> if (prefs.showFavoritesOnly) "★ Favs ✓" else "★ Favs"
                else -> if (prefs.showFavoritesOnly) "★ Избр. ✓" else "★ Избр."
            }
        } else {
            when (lang) {
                "az" -> if (prefs.showFavoritesOnly) "★ Seçilmişlər ✓" else "★ Seçilmişlər"
                "en" -> if (prefs.showFavoritesOnly) "★ Favorites ✓" else "★ Favorites"
                else -> if (prefs.showFavoritesOnly) "★ Избранные ✓" else "★ Избранные"
            }
        }
        btnFilterFavorites.text = favsLabel
        btnFilterFavorites.textSize = headerTextSize
        btnFilterFavorites.setTextColor(if (prefs.showFavoritesOnly) accent else normalText)

        val cur = stations.getOrNull(stationAdapter.activeIndex)
            ?: gridPagerAdapter?.currentSelectedOrActiveStation()
        val isFav = cur != null && prefs.isFavorite(cur.id)
        btnAddCurrentFav.text = when (lang) {
            "az" -> if (isFav) "★ Seçilmişdə" else "☆ Seçilmişə"
            "en" -> if (isFav) "★ Favorited" else "☆ Favorite"
            else -> if (isFav) "★ В избр." else "☆ В избр."
        }
        btnAddCurrentFav.textSize = headerTextSize
        (btnAddCurrentFav.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
            lp.marginStart = if (!isPhone) (6 * d).toInt() else 0
            btnAddCurrentFav.layoutParams = lp
        }

        val editLabel = when (lang) {
            "az" -> "Dəyişdir"
            "en" -> "Edit"
            else -> "Изменить"
        }
        btnEditStations.textSize = headerTextSize
        btnEditStations.text = editLabel

        val gridBtnSize = when {
            isWideCarScreen -> 16.5f
            isSplitCarScreen -> 14f
            isVeryCompactGridBar -> 11.5f
            else -> 13f
        }
        val gridPadH = when {
            isWideCarScreen -> (10 * d).toInt()
            isSplitCarScreen -> (6 * d).toInt()
            isVeryCompactGridBar -> (5 * d).toInt()
            else -> (8 * d).toInt()
        }
        val gridPadV = when {
            isWideCarScreen -> (6 * d).toInt()
            isSplitCarScreen -> (5 * d).toInt()
            isVeryCompactGridBar -> (4 * d).toInt()
            else -> (5 * d).toInt()
        }
        val gridBtnGap = (if (isSplitCarScreen) 4f else 6f).times(d).toInt()

        if (!isCarMode) {
            tvGridNowStation?.apply {
                visibility = if (screenWidthDp >= 640) View.VISIBLE else View.GONE
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                setTextColor(Color.WHITE)
                textSize = if (isVeryCompactGridBar) 12f else 13.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, 0, (8 * d).toInt(), 0)
            }
        }

        fun styleGridPill(tv: TextView?, isPrimaryAccent: Boolean = false) {
            tv?.apply {
                textSize = gridBtnSize
                setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
                maxLines = 1
                gravity = Gravity.CENTER
                if (isCarMode) {
                    background = GradientDrawable().apply {
                        cornerRadius = 11 * d
                        setColor(Color.parseColor("#241E293B"))
                        setStroke(
                            (1 * d).toInt().coerceAtLeast(1),
                            if (isPrimaryAccent) Color.parseColor("#8860A5FA") else Color.parseColor("#475569")
                        )
                    }
                    (layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                        lp.marginEnd = gridBtnGap
                        layoutParams = lp
                    }
                }
                setPadding(gridPadH, gridPadV, gridPadH, gridPadV)
            }
        }

        styleGridPill(btnGridFavFilter, isPrimaryAccent = prefs.showFavoritesOnly)
        btnGridFavFilter?.apply {
            text = when (lang) {
                "az" -> if (prefs.showFavoritesOnly) "★ Seçil. ✓" else "★ Seçil."
                "en" -> if (prefs.showFavoritesOnly) "★ Favs ✓" else "★ Favs"
                else -> if (prefs.showFavoritesOnly) "★ Избр. ✓" else "★ Избр."
            }
            setTextColor(if (prefs.showFavoritesOnly) accent else normalText)
        }

        styleGridPill(btnGridAddFav, isPrimaryAccent = isFav)
        btnGridAddFav?.apply {
            text = when (lang) {
                "az" -> if (isFav) "★ Seçil." else "☆ Seçil."
                "en" -> if (isFav) "★ Fav" else "☆ Fav"
                else -> if (isFav) "★ В избр." else "☆ В избр."
            }
            setTextColor(if (isFav) Color.parseColor("#FBBF24") else Color.parseColor("#60A5FA"))
            if (isCarMode) {
                (layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                    lp.marginEnd = 0
                    layoutParams = lp
                }
            }
        }

        val transportSizePx = when {
            isWideCarScreen -> (38 * d).toInt()
            isSplitCarScreen -> (34 * d).toInt()
            else -> (32 * d).toInt()
        }
        listOf(btnGridPrev, btnGridPlayPause, btnGridNext).forEach { ib ->
            ib?.layoutParams?.let { lp ->
                lp.width = transportSizePx
                lp.height = transportSizePx
                if (lp is LinearLayout.LayoutParams && isCarMode) {
                    lp.marginStart = (2 * d).toInt()
                    lp.marginEnd = (2 * d).toInt()
                }
                ib.layoutParams = lp
            }
        }

        val baseListActive = !prefs.showFavoritesOnly
        styleGridPill(btnGridStations, isPrimaryAccent = baseListActive)
        btnGridStations?.apply {
            text = when (lang) {
                "az" -> "Kanallar"
                "en" -> "Stations"
                else -> "Радиостанции"
            }
            setTextColor(if (baseListActive) accent else normalText)
        }

        styleGridPill(btnGridEdit, isPrimaryAccent = false)
        btnGridEdit?.apply {
            text = when (lang) {
                "az" -> "Dəyiş"
                "en" -> "Edit"
                else -> "Измен."
            }
            setTextColor(normalText)
            if (isCarMode) {
                (layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                    lp.marginEnd = 0
                    layoutParams = lp
                }
            }
        }
    }

    private fun setupStationList() {
        lastGridLayoutStyle = prefs.layoutStyle
        stations = StationRepository.loadStations(this)
        updateChannelCounterDisplay()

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
        if (index !in stations.indices) return
        gridAnchorStationId = stations[index].id
        updateUiForStation(index)
        val c = mediaController
        if (c != null && index < c.mediaItemCount) {
            c.seekTo(index, 0)
            c.prepare()
            c.play()
        } else {
            RadioService.selectStation(index)
        }
    }

    private fun buildCenteredGridPages(
        allStations: List<Station>,
        perPage: Int,
        centerGlobalIndex: Int
    ): List<MutableList<Station>> {
        if (allStations.isEmpty()) return emptyList()
        val safePerPage = perPage.coerceAtLeast(1)
        val n = allStations.size
        val centerOffset = (safePerPage / 2).coerceIn(0, safePerPage - 1)
        val safeCenter = centerGlobalIndex.coerceIn(0, n - 1)

        val centerPage = MutableList(safePerPage) { slot ->
            val rel = slot - centerOffset
            val idx = (((safeCenter + rel) % n) + n) % n
            allStations[idx]
        }

        if (n <= safePerPage) {
            return listOf(centerPage)
        }

        val pages = mutableListOf<MutableList<Station>>()
        var cursor = 0
        var insertedCenterPage = false
        while (cursor < n) {
            val end = minOf(cursor + safePerPage, n)
            val slice = allStations.subList(cursor, end).toMutableList()
            val containsActive = slice.any { it.id == allStations[safeCenter].id }
            if (containsActive) {
                pages.add(centerPage)
                insertedCenterPage = true
            } else {
                pages.add(slice)
            }
            cursor = end
        }
        if (!insertedCenterPage) {
            pages.add(centerPage)
        }
        return pages
    }

    private fun rebuildTileGridPages(
        force: Boolean = false,
        resetToFirstPage: Boolean = false,
        preferredStationIndex: Int = stationAdapter.activeIndex
    ) {
        val vp = vpGridPages ?: return
        if (stations.isEmpty()) return

        vp.post {
            val d = resources.displayMetrics.density
            val availW = vp.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
            val availH = vp.height.takeIf { it > 0 } ?: (resources.displayMetrics.heightPixels - (160 * d).toInt())

            val safeIdx = preferredStationIndex.coerceIn(0, stations.lastIndex)
            val activeId = stations.getOrNull(safeIdx)?.id
            val anchorId = activeId ?: gridAnchorStationId
            gridAnchorStationId = anchorId
            val anchorIdx = stations.indexOfFirst { it.id == anchorId }.takeIf { it >= 0 } ?: safeIdx
            val centerStationChanged = anchorId != lastCenteredGridStationId

            if (!force && !centerStationChanged && availW == lastGridViewportW && availH == lastGridViewportH && gridPagerAdapter != null) {
                return@post
            }
            lastGridViewportW = availW
            lastGridViewportH = availH
            lastCenteredGridStationId = anchorId

            val isCarGrid = prefs.deviceProfile != "phone"
            val cols: Int
            val perPage: Int

            if (isCarGrid) {
                cols = 5
                perPage = 15
            } else {
                val isPhoneLandscape =
                    resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                val tileW = (112 * d).toInt().coerceAtLeast(1)
                val tileH = (if (isPhoneLandscape) 86 * d else 96 * d).toInt().coerceAtLeast(1)
                val rows = max(1, availH / tileH)
                cols = max(3, availW / tileW)
                perPage = (cols * rows).coerceAtLeast(1)
            }
            lastGridPerPage = perPage

            val pages = buildCenteredGridPages(
                allStations = stations,
                perPage = perPage,
                centerGlobalIndex = anchorIdx
            )
            val playing = mediaController?.isPlaying ?: RadioService.isPlayingNow

            val newAdapter = GridPagesAdapter(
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
                onPageOrderChanged = { _, _ -> }
            )
            gridPagerAdapter = newAdapter
            isUpdatingGridPageProgrammatically = true
            vp.adapter = null
            vp.adapter = newAdapter

            val centeredPageIdx = pages.indexOfFirst { page ->
                page.any { it.id == anchorId }
            }.coerceAtLeast(0)
            val targetPage = if (resetToFirstPage) {
                centeredPageIdx
            } else {
                centeredPageIdx
            }
            vp.setCurrentItem(targetPage, false)
            isUpdatingGridPageProgrammatically = false
            tvGridPageIndicator?.text = "${targetPage + 1} / ${pages.size}"

            vp.unregisterOnPageChangeCallback(gridPageCallback)
            vp.registerOnPageChangeCallback(gridPageCallback)
        }
    }

    private val gridPageCallback = object : ViewPager2.OnPageChangeCallback() {
        override fun onPageSelected(position: Int) {
            val total = gridPagerAdapter?.itemCount ?: 1
            tvGridPageIndicator?.text = "${position + 1} / $total"
            if (isUpdatingGridPageProgrammatically || stations.isEmpty()) return

            val currentActiveIdx = stationAdapter.activeIndex.coerceIn(0, stations.lastIndex)
            val currentActiveId = stations.getOrNull(currentActiveIdx)?.id
            val pageItems = gridPagerAdapter?.pageItemsAt(position)
            if (!pageItems.isNullOrEmpty() && currentActiveId != null) {
                val centerSlotIdx = (pageItems.size / 2).coerceIn(0, pageItems.lastIndex)
                val candidateStation = pageItems[centerSlotIdx]
                val globalIdx = stations.indexOfFirst { it.id == candidateStation.id }
                if (globalIdx >= 0 && candidateStation.id != gridAnchorStationId) {
                    gridAnchorStationId = candidateStation.id
                    lastCenteredGridStationId = candidateStation.id
                    rebuildTileGridPages(
                        force = true,
                        resetToFirstPage = false,
                        preferredStationIndex = globalIdx
                    )
                }
            }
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

        fun pageItemsAt(position: Int): List<Station>? = pages.getOrNull(position)

        fun currentSelectedOrActiveStation(): Station? {
            if (!activeStationId.isNullOrBlank()) {
                pages.forEach { page ->
                    page.firstOrNull { it.id == activeStationId }?.let { return it }
                }
            }
            return pages.firstOrNull()?.firstOrNull()
        }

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
                clipChildren = false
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
                        ((progress.toFloat() / seekVolume.max.coerceAtLeast(1)) * maxVol).roundToInt().coerceIn(0, maxVol)
                    }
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
        if (info == null || info.dailyForecast.isEmpty()) {
            refreshWeather(force = true)
        }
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
        val threeDayBlock = info?.threeDayForecastText(lang)?.takeIf { it.isNotBlank() } ?: ""
        val hoursExtra = info?.nextHoursSummary?.takeIf { it.isNotBlank() } ?: ""
        val fullMessage = listOf(baseBody, threeDayBlock, hoursExtra)
            .filter { it.isNotBlank() }
            .joinToString("\n\n")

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
            .setMessage(fullMessage)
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
        bgWaveView?.setAnimating(playing && prefs.layoutStyle != 1)
        carTunerDeckUi?.visualizerView?.setPlayingActive(playing)
        updateCoverBitrateBlink(playing)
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

        carTunerDeckUi?.statusBadgeTv?.apply {
            text = if (playing) "ONLINE / LIVE" else "PAUSED"
            setTextColor(if (playing) Color.parseColor("#86EFAC") else Color.parseColor("#CBD5E1"))
        }
    }

    private fun updateUiForStation(index: Int, instantScroll: Boolean = false) {
        if (index !in stations.indices) return
        val station = stations[index]
        val accentInt = station.accentColorInt()
        val playing = mediaController?.isPlaying ?: RadioService.isPlayingNow

        stationAdapter.activeIndex = index
        gridPagerAdapter?.updatePlaybackState(station.id, playing)

        if (prefs.layoutStyle == 1) {
            gridAnchorStationId = station.id
            if (lastCenteredGridStationId != station.id) {
                rebuildTileGridPages(
                    force = true,
                    resetToFirstPage = false,
                    preferredStationIndex = index
                )
            } else {
                val totalPages = gridPagerAdapter?.itemCount ?: 1
                val targetPage = gridPagerAdapter?.let { adapter ->
                    (0 until adapter.itemCount).firstOrNull { p ->
                        p < totalPages && adapter.pageItemsAt(p)?.any { it.id == station.id } == true
                    }
                } ?: 0
                if (vpGridPages?.currentItem != targetPage) {
                    isUpdatingGridPageProgrammatically = true
                    vpGridPages?.setCurrentItem(targetPage, !instantScroll)
                    isUpdatingGridPageProgrammatically = false
                }
            }
        } else {
            centerStationInCarousel(index, instant = instantScroll)
        }

        refreshGroupButtonsUi()
        applyAmbientBackground(accentInt, animate = true)
        updateRightDashboardClockAndTelemetry()

        tvStationTitle.text = station.name
        val trackText = if (prefs.deviceProfile != "phone" && prefs.layoutStyle == 0) {
            val sub = station.subtitle.trim()
            if (sub.isEmpty()) "LIVE BROADCAST" else "$sub • LIVE BROADCAST"
        } else {
            station.subtitle
        }
        applyTrackMarqueeIfNeeded(trackText)
        if (prefs.layoutStyle == 1 && prefs.deviceProfile != "phone") {
            updateGridCarNowPlaying(station.name, station.subtitle)
        } else {
            tvGridNowStation?.text = station.name
        }

        val d = resources.displayMetrics.density
        val isCarClassic = prefs.deviceProfile != "phone" && prefs.layoutStyle == 0
        val bg = GradientDrawable().apply {
            cornerRadius = (if (isCarClassic) 22f else 26f) * d
            setColor(accentInt)
            if (isCarClassic) {
                setStroke((1.5f * d).toInt().coerceAtLeast(1), Color.parseColor("#E6FFFFFF"))
            }
        }
        coverBox.background = bg

        carTunerDeckUi?.visualizerView?.setAccent(accentInt)
        carTunerDeckUi?.freqValueTv?.text = if (station.isFrequencyMark()) {
            "${station.displayMark()} FM"
        } else {
            "LIVE FM"
        }

        val expectedTag = "${station.id}_${station.logoUrl}"
        ivCoverLogo.tag = expectedTag
        ivCoverLogo.visibility = View.GONE
        tvCoverMark.visibility = View.VISIBLE
        val markText = if (isCarClassic) {
            station.name.trim()
        } else {
            station.displayMark()
        }
        applyCoverMarqueeIfNeeded(markText)
        tvCoverFm.visibility = View.GONE

        LogoLoader.load(this, station) { bmp ->
            if (ivCoverLogo.tag == expectedTag && bmp != null) {
                stopCoverMarkScrollAnimator()
                ivCoverLogo.setImageBitmap(bmp)
                ivCoverLogo.visibility = View.VISIBLE
                tvCoverMark.visibility = View.GONE
                tvCoverFm.visibility = View.GONE
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val nowMs = System.currentTimeMillis()
        initOrRestoreTripSession(nowMs)
        lastAirTickMs = nowMs
        lastTripTickMs = nowMs
        clockHandler.post(clockRunnable)
        val sessionToken = SessionToken(this, ComponentName(this, RadioService::class.java))
        val future = MediaController.Builder(this, sessionToken).buildAsync()
        controllerFuture = future
        future.addListener({
            val controller = try {
                if (future.isCancelled) return@addListener
                future.get()
            } catch (_: Exception) {
                return@addListener
            } ?: return@addListener
            mediaController = controller

            controller.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    updatePlayingState(isPlaying)
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    updateUiForStation(controller.currentMediaItemIndex)
                }

                override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                    val curIdx = controller.currentMediaItemIndex
                    val st = stations.getOrNull(curIdx)
                    val artist = mediaMetadata.artist?.toString()?.trim()
                    val title = mediaMetadata.title?.toString()?.trim()
                    val combined = when {
                        !artist.isNullOrBlank() && !title.isNullOrBlank() &&
                            !title.contains(artist, ignoreCase = true) &&
                            artist != st?.subtitle && title != st?.name -> "$artist — $title"
                        !artist.isNullOrBlank() && artist != st?.subtitle -> artist
                        !title.isNullOrBlank() && st != null && title.startsWith("${st.name} • ") ->
                            title.removePrefix("${st.name} • ").trim()
                        !title.isNullOrBlank() && title != st?.name && title != st?.subtitle -> title
                        else -> null
                    }
                    val fallback = if (prefs.deviceProfile != "phone" && prefs.layoutStyle == 0) {
                        val sub = st?.subtitle?.trim().orEmpty()
                        if (sub.isEmpty()) "LIVE BROADCAST" else "$sub • LIVE BROADCAST"
                    } else {
                        st?.subtitle ?: ""
                    }
                    applyTrackMarqueeIfNeeded(if (!combined.isNullOrBlank()) combined else fallback)
                    updateRightDashboardClockAndTelemetry()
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
        stopTrackScrollAnimator()
        stopCoverMarkScrollAnimator()
        stopGridTrackScrollAnimator()
        stopGridStationScrollAnimator()
        persistTripSessionState()
        lastAirTickMs = 0L
        lastTripTickMs = 0L
        clockHandler.removeCallbacks(clockRunnable)
        tripPromptDialog?.dismiss()
        tripPromptDialog = null
        controllerFuture?.let {
            try {
                MediaController.releaseFuture(it)
            } catch (_: Exception) {
            }
        }
        controllerFuture = null
        mediaController = null
        super.onStop()
    }

    private fun currentReleaseNotes(): String {
        return when (prefs.languageCode) {
            "az" -> "• Avtomobil və planşet rejimi üçün Yol bələdçisi əlavə edildi: funksiya ayarlarda aktivləşdirildikdə 🧭 düyməsi görünür.\n• Bildiriş icazəsi vasitəsilə Waze canlı statusunun göstərilməsi.\n• Sürətli marşrut düymələri (Ev, İş, Bağ, Tras) — GPS koordinatlarının yadda saxlanması və bir toxunuşla Waze-də naviqasiyanın başladılması."
            "en" -> "• Added Road Navigator for car/tablet mode: tap 🧭 once enabled in Settings.\n• Live Waze status preview via notification listener permission.\n• Quick route presets (Home, Work, Dacha, Highway) with coordinate saving (including current GPS) and one-tap Waze navigation."
            else -> "• Добавлен Дорожный штурман для автомобильного и планшетного режима: кнопка 🧭 появляется после включения функции в настройках.\n• Отображение живого статуса Waze через доступ к уведомлениям.\n• Быстрые кнопки маршрутов (Дом, Работа, Дача, Трасса) с сохранением координат (в т.ч. по текущему GPS) и быстрым запуском навигации в Waze."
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
            "az" -> "Avtomobil / Planşet"
            "en" -> "Car / Tablet"
            else -> "Автомобиль / Планшет"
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
        val root = mainRoot as? ConstraintLayout ?: return null
        val d = resources.displayMetrics.density
        val badge = gridUpdateBadge ?: TextView(this).apply {
            id = View.generateViewId()
            textSize = 12f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            setPadding((9 * d).toInt(), (3 * d).toInt(), (9 * d).toInt(), (3 * d).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 11 * d
                setColor(Color.parseColor("#E53935"))
            }
            visibility = View.GONE
            setOnClickListener { triggerUpdateAction() }
            val lp = ConstraintLayout.LayoutParams(
                ConstraintLayout.LayoutParams.WRAP_CONTENT,
                ConstraintLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                endToStart = R.id.btnSettings
                topToTop = R.id.btnSettings
                bottomToBottom = R.id.btnSettings
                marginEnd = (6 * d).toInt()
            }
            layoutParams = lp
            root.addView(this)
            gridUpdateBadge = this
        }

        (tvGridHeaderWeather?.layoutParams as? ConstraintLayout.LayoutParams)?.let { wLp ->
            wLp.endToStart = if (badge.visibility == View.VISIBLE) badge.id else R.id.btnSettings
            tvGridHeaderWeather?.layoutParams = wLp
        }
        return badge
    }

    private fun ensureRoadNavigatorButtonAttached(): TextView? {
        val root = mainRoot as? ConstraintLayout ?: return null
        val existing = btnRoadNavigator
        if (existing != null) return existing

        val d = resources.displayMetrics.density
        val sizePx = (40 * d).toInt()
        val btn = TextView(this).apply {
            id = View.generateViewId()
            text = "🧭"
            textSize = 19f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#3310B981"))
                setStroke((1.5f * d).toInt().coerceAtLeast(1), Color.parseColor("#9934D399"))
            }
            visibility = View.GONE
            setOnClickListener { showRoadNavigatorDialog() }
            layoutParams = ConstraintLayout.LayoutParams(sizePx, sizePx).apply {
                topToBottom = R.id.btnSettings
                endToEnd = R.id.btnSettings
                topMargin = (6 * d).toInt()
            }
        }
        root.addView(btn)
        btnRoadNavigator = btn
        return btn
    }

    private fun updateRoadNavigatorButton() {
        val shouldShow = prefs.deviceProfile != "phone" && prefs.roadNavigatorEnabled
        if (!shouldShow) {
            btnRoadNavigator?.visibility = View.GONE
            return
        }
        val btn = ensureRoadNavigatorButtonAttached() ?: return
        val d = resources.displayMetrics.density
        val isWide = resources.configuration.screenWidthDp >= 720
        val lp = btn.layoutParams as? ConstraintLayout.LayoutParams ?: return

        if (prefs.layoutStyle == 1) {
            lp.topToTop = ConstraintLayout.LayoutParams.UNSET
            lp.bottomToBottom = ConstraintLayout.LayoutParams.UNSET
            lp.endToStart = ConstraintLayout.LayoutParams.UNSET
            lp.topToBottom = R.id.btnSettings
            lp.endToEnd = R.id.btnSettings
            lp.topMargin = (6 * d).toInt()
            lp.marginEnd = 0
        } else if (isWide) {
            lp.topToBottom = ConstraintLayout.LayoutParams.UNSET
            lp.endToEnd = ConstraintLayout.LayoutParams.UNSET
            lp.topToTop = R.id.btnSettings
            lp.bottomToBottom = R.id.btnSettings
            lp.endToStart = R.id.btnEq
            lp.topMargin = 0
            lp.marginEnd = (8 * d).toInt()
        } else {
            lp.topToTop = R.id.btnSettings
            lp.bottomToBottom = R.id.btnSettings
            lp.topToBottom = ConstraintLayout.LayoutParams.UNSET
            lp.endToEnd = ConstraintLayout.LayoutParams.UNSET
            lp.endToStart = R.id.btnSettings
            lp.topMargin = 0
            lp.marginEnd = (6 * d).toInt()
        }
        btn.layoutParams = lp
        btn.visibility = View.VISIBLE
        btn.bringToFront()
    }

    private fun distanceKmFromCurrent(lat: Double, lon: Double): Double? {
        val loc = lastTripLocation ?: return null
        val results = FloatArray(1)
        Location.distanceBetween(loc.latitude, loc.longitude, lat, lon, results)
        return (results[0] / 1000.0)
    }

    private fun showRoadNavigatorDialog() {
        val d = resources.displayMetrics.density
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((18 * d).toInt(), (12 * d).toInt(), (18 * d).toInt(), (12 * d).toInt())
        }

        val wazeCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((12 * d).toInt(), (10 * d).toInt(), (12 * d).toInt(), (10 * d).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 12 * d
                setColor(Color.parseColor("#240F172A"))
                setStroke((1 * d).toInt().coerceAtLeast(1), Color.parseColor("#6660A5FA"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = (12 * d).toInt()
            }
        }

        val wazePermOk = WazeNotificationListener.isPermissionEnabled(this)
        val wazeLive = WazeNotificationListener.currentActiveInfo()
        val wazeTitleTv = TextView(this).apply {
            text = tr("🧭 Waze (canlı status)", "🧭 Waze (живой статус)", "🧭 Waze (live status)")
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#60A5FA"))
        }
        val wazeBodyTv = TextView(this).apply {
            textSize = 13.5f
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (4 * d).toInt()
            }
            text = when {
                !wazePermOk -> tr(
                    "Waze bildirişlərinə icazə verilməyib. Ayarlarda aktiv edin.",
                    "Нет доступа к уведомлениям Waze. Нажмите ниже, чтобы включить.",
                    "Waze notification access is off. Tap below to enable."
                )
                wazeLive != null -> wazeLive.summaryLine()
                else -> tr(
                    "Hazırda aktiv Waze marşrutu yoxdur.",
                    "Активный маршрут в Waze сейчас не найден.",
                    "No active Waze route right now."
                )
            }
        }
        wazeCard.addView(wazeTitleTv)
        wazeCard.addView(wazeBodyTv)

        if (!wazePermOk) {
            val openPermBtn = Button(this).apply {
                text = tr("İcazəni aç", "Открыть доступ к уведомлениям", "Open Notification Access")
                isAllCaps = false
                setOnClickListener {
                    try {
                        startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    } catch (_: Exception) {
                    }
                }
            }
            wazeCard.addView(openPermBtn)
        }
        container.addView(wazeCard)

        val presetsTitle = TextView(this).apply {
            text = tr(
                "Sürətli marşrutlar (uzun bas — redaktə)",
                "Быстрые маршруты (долгое нажатие — изменить)",
                "Quick routes (long-press to edit)"
            )
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#CBD5E1"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = (6 * d).toInt()
            }
        }
        container.addView(presetsTitle)

        val presets = RoutePresetRepository.loadPresets(this)
        val activeRouteId = RoutePresetRepository.getActivePresetId(this)

        for (preset in presets) {
            val isActive = preset.id == activeRouteId
            val distKm = if (preset.hasCoords()) distanceKmFromCurrent(preset.lat, preset.lon) else null
            val subtitle = when {
                !preset.hasCoords() -> tr("Koordinat təyin edilməyib", "Координаты не заданы", "No coordinates saved")
                distKm != null -> String.format(Locale.US, "~%.1f km", distKm)
                else -> String.format(Locale.US, "%.4f, %.4f", preset.lat, preset.lon)
            }

            val rowBtn = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isClickable = true
                isFocusable = true
                setPadding((12 * d).toInt(), (10 * d).toInt(), (12 * d).toInt(), (10 * d).toInt())
                background = GradientDrawable().apply {
                    cornerRadius = 11 * d
                    setColor(if (isActive) Color.parseColor("#3310B981") else Color.parseColor("#241E293B"))
                    setStroke(
                        (1.2f * d).toInt().coerceAtLeast(1),
                        if (isActive) Color.parseColor("#9934D399") else Color.parseColor("#475569")
                    )
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = (6 * d).toInt()
                }
                setOnClickListener {
                    RoutePresetRepository.setActivePresetId(this@MainActivity, preset.id)
                    if (preset.hasCoords()) {
                        val launched = RoutePresetRepository.launchWazeNavigation(this@MainActivity, preset)
                        if (!launched) {
                            Toast.makeText(
                                this@MainActivity,
                                tr("Waze tapılmadı", "Waze не найден", "Waze not found"),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    } else {
                        showEditRoutePresetDialog(preset, presets)
                    }
                }
                setOnLongClickListener {
                    showEditRoutePresetDialog(preset, presets)
                    true
                }
            }

            val textCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            textCol.addView(TextView(this).apply {
                text = if (isActive) "✓ ${preset.title}" else preset.title
                textSize = 15.5f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(Color.WHITE)
            })
            textCol.addView(TextView(this).apply {
                text = subtitle
                textSize = 12f
                setTextColor(Color.parseColor("#94A3B8"))
            })

            val editIcon = TextView(this).apply {
                text = "✎"
                textSize = 17f
                setTextColor(Color.parseColor("#93C5FD"))
                setPadding((10 * d).toInt(), (4 * d).toInt(), (4 * d).toInt(), (4 * d).toInt())
                setOnClickListener { showEditRoutePresetDialog(preset, presets) }
            }

            rowBtn.addView(textCol)
            rowBtn.addView(editIcon)
            container.addView(rowBtn)
        }

        val courseInfo = formatCourseDir(currentBearingDeg, prefs.languageCode)
        val weatherLine = latestWeather?.detailedLine(prefs.languageCode).orEmpty()
        val footerTv = TextView(this).apply {
            textSize = 12.5f
            setTextColor(Color.parseColor("#CBD5E1"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (6 * d).toInt()
            }
            text = listOf(
                if (courseInfo != "—") "${tr("İstiqamət", "Курс", "Course")}: $courseInfo" else "",
                if (weatherLine.isNotBlank()) weatherLine else ""
            ).filter { it.isNotBlank() }.joinToString("\n")
        }
        if (footerTv.text.isNotBlank()) {
            container.addView(footerTv)
        }

        AlertDialog.Builder(this)
            .setTitle(tr("Yol bələdçisi", "Дорожный штурман", "Road Navigator"))
            .setView(container)
            .setPositiveButton(tr("Bağla", "Закрыть", "Close"), null)
            .show()
    }

    private fun showEditRoutePresetDialog(preset: RoutePreset, allPresets: MutableList<RoutePreset>) {
        val d = resources.displayMetrics.density
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((18 * d).toInt(), (10 * d).toInt(), (18 * d).toInt(), (10 * d).toInt())
        }
        val titleInput = EditText(this).apply {
            hint = tr("Ad (məs. Ev, Bağ)", "Название (например, Дача)", "Title")
            setText(preset.title)
        }
        val latInput = EditText(this).apply {
            hint = "Latitude (40.5175)"
            inputType = InputType.TYPE_CLASS_NUMBER or
                InputType.TYPE_NUMBER_FLAG_DECIMAL or
                InputType.TYPE_NUMBER_FLAG_SIGNED
            if (preset.hasCoords()) setText(preset.lat.toString())
        }
        val lonInput = EditText(this).apply {
            hint = "Longitude (50.1142)"
            inputType = InputType.TYPE_CLASS_NUMBER or
                InputType.TYPE_NUMBER_FLAG_DECIMAL or
                InputType.TYPE_NUMBER_FLAG_SIGNED
            if (preset.hasCoords()) setText(preset.lon.toString())
        }

        val useGpsBtn = Button(this).apply {
            text = tr("Cari GPS koordinatlarını götür", "Взять текущие координаты GPS", "Use current GPS coordinates")
            isAllCaps = false
            setOnClickListener {
                val loc = lastTripLocation
                if (loc != null) {
                    latInput.setText(String.format(Locale.US, "%.6f", loc.latitude))
                    lonInput.setText(String.format(Locale.US, "%.6f", loc.longitude))
                } else {
                    Toast.makeText(
                        this@MainActivity,
                        tr("GPS siqnalı hələ yoxdur", "Сигнал GPS пока не получен", "No GPS fix yet"),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

        box.addView(titleInput)
        box.addView(latInput)
        box.addView(lonInput)
        box.addView(useGpsBtn)

        AlertDialog.Builder(this)
            .setTitle(tr("Marşrutu redaktə et", "Редактировать маршрут", "Edit route"))
            .setView(box)
            .setPositiveButton(tr("Yadda saxla", "Сохранить", "Save")) { _, _ ->
                preset.title = titleInput.text.toString().trim().ifEmpty { preset.title }
                preset.lat = latInput.text.toString().trim().replace(',', '.').toDoubleOrNull() ?: 0.0
                preset.lon = lonInput.text.toString().trim().replace(',', '.').toDoubleOrNull() ?: 0.0
                RoutePresetRepository.savePresets(this, allPresets)
                showRoadNavigatorDialog()
            }
            .setNegativeButton(tr("Ləğv et", "Отмена", "Cancel"), null)
            .show()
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

        if (prefs.layoutStyle == 1) {
            tvUpdateBadge?.clearAnimation()
            tvUpdateBadge?.visibility = View.GONE
            ensureGridHeaderUpdateBadge()?.let { gBadge ->
                gBadge.text = label
                gBadge.visibility = View.VISIBLE
                startBlinkAnimation(gBadge)
                (tvGridHeaderWeather?.layoutParams as? ConstraintLayout.LayoutParams)?.let { wLp ->
                    wLp.endToStart = gBadge.id
                    tvGridHeaderWeather?.layoutParams = wLp
                }
            }
            updateGridHeaderWeatherText()
        } else {
            gridUpdateBadge?.clearAnimation()
            gridUpdateBadge?.visibility = View.GONE
            tvUpdateBadge?.let { badge ->
                badge.text = label
                badge.visibility = View.VISIBLE
                startBlinkAnimation(badge)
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
            ((curVol.toFloat() / maxVol) * seekVolume.max).roundToInt().coerceIn(0, maxVol)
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
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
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
