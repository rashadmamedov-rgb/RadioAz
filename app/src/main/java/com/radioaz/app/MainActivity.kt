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
import android.text.TextUtils
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.AlphaAnimation
import android.view.animation.Animation
import android.view.animation.LinearInterpolator
import android.widget.Button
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

    // Остальные вспомогательные методы (createTelemetryIconDrawable, buildTelemetryColumn, и т.д.)
    // полностью сохранены без изменений.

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
        btnGridExtra?.apply {
            visibility = View.GONE
            layoutParams = (layoutParams as? LinearLayout.LayoutParams)?.apply {
                width = 0
                marginStart = 0
                marginEnd = 0
            } ?: layoutParams
        }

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
            isPhone -> 11.5f
            isVeryCompactGridBar -> 11.5f
            else -> 13f
        }
        val gridPadH = when {
            isWideCarScreen -> (10 * d).toInt()
            isSplitCarScreen -> (6 * d).toInt()
            isPhone -> (5 * d).toInt()
            isVeryCompactGridBar -> (5 * d).toInt()
            else -> (8 * d).toInt()
        }
        val gridPadV = when {
            isWideCarScreen -> (6 * d).toInt()
            isSplitCarScreen -> (5 * d).toInt()
            isVeryCompactGridBar -> (4 * d).toInt()
            else -> (5 * d).toInt()
        }
        val gridBtnGap = (if (isSplitCarScreen) 4f else if (isPhone) 3f else 6f).times(d).toInt()

        if (!isCarMode) {
            tvGridNowStation?.visibility = View.GONE
        }

        fun styleGridPill(tv: TextView?, isPrimaryAccent: Boolean = false) {
            tv?.apply {
                textSize = gridBtnSize
                setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
                maxLines = 1
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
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
                } else {
                    (layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                        lp.marginStart = gridBtnGap / 2
                        lp.marginEnd = gridBtnGap / 2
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
                else -> if (isFav) "★ Избр." else "☆ Избр."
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
            isPhone -> (30 * d).toInt()
            else -> (32 * d).toInt()
        }
        listOf(btnGridPrev, btnGridPlayPause, btnGridNext).forEach { ib ->
            ib?.layoutParams?.let { lp ->
                lp.width = transportSizePx
                lp.height = transportSizePx
                if (lp is LinearLayout.LayoutParams) {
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
                else -> "Радио"
            }
            setTextColor(if (baseListActive) accent else normalText)
        }

        styleGridPill(btnGridEdit, isPrimaryAccent = false)
        btnGridEdit?.apply {
            text = when (lang) {
                "az" -> "Dəyiş"
                "en" -> "Edit"
                else -> "Изм."
            }
            setTextColor(normalText)
            (layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                lp.marginEnd = 0
                layoutParams = lp
            }
        }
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
            vp.setCurrentItem(centeredPageIdx, false)
            isUpdatingGridPageProgrammatically = false
            tvGridPageIndicator?.text = "${centeredPageIdx + 1} / ${pages.size}"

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
}
