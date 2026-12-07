package com.radioaz.app

import android.Manifest
import android.animation.ValueAnimator
import android.app.ActivityOptions
import android.content.BroadcastReceiver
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
import android.graphics.Rect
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

class MainActivity : AppCompatActivity() {

    private enum class TelemetryIconType {
        SPEED, COURSE, NETWORK, DAY_TRAFFIC, MONTH_TRAFFIC, TRIP
    }

    private data class TelemetryColumnUi(
        val container: LinearLayout,
        val labelTv: TextView,
        val valueTv: TextView
    )

    private data class TelemetryCardUi(
        val card: LinearLayout,
        val speedCol: TelemetryColumnUi,
        val courseCol: TelemetryColumnUi,
        val networkCol: TelemetryColumnUi,
        val dayCol: TelemetryColumnUi,
        val monthCol: TelemetryColumnUi
    )

    private data class CompactTripBarUi(
        val bar: LinearLayout,
        val titleTv: TextView,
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
        val monthLabelTv: TextView,
        val monthValueTv: TextView,
        val netMainTv: TextView,
        val netSubTv: TextView,
        val tripTitleTv: TextView,
        val tripDistLabelTv: TextView,
        val tripDistValueTv: TextView,
        val tripTimeLabelTv: TextView,
        val tripTimeValueTv: TextView,
        val tripMaxLabelTv: TextView,
        val tripMaxValueTv: TextView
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
    private var tvDashTrafficMonthLabel: TextView? = null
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
    private var tvCoverStreamBitrate: TextView? = null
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

    private var gridTelemetryCard: TelemetryCardUi? = null
    private var classicBottomTelemetryCard: TelemetryCardUi? = null
    private var classicBottomTripBar: CompactTripBarUi? = null
    private var wideRightTelemetryUi: WideRightTelemetryUi? = null

    private var isSyncingVolumeFromSystem = false
    private var volumeObserver: ContentObserver? = null

    private var carAutoLaunchTriggeredThisSession = false
    private var carAutoLaunchRunnable: Runnable? = null

    private val autoLaunchSp by lazy {
        getSharedPreferences("radioaz_autolaunch_prefs", Context.MODE_PRIVATE)
    }

    private var carAutoLaunchEnabled: Boolean
        get() = autoLaunchSp.getBoolean("car_autolaunch_enabled", false)
        set(value) = autoLaunchSp.edit().putBoolean("car_autolaunch_enabled", value).apply()

    private var carAutoLaunchPackage: String?
        get() = autoLaunchSp.getString("car_autolaunch_pkg", null)
        set(value) = autoLaunchSp.edit().putString("car_autolaunch_pkg", value).apply()

    private var carAutoLaunchDelaySec: Int
        get() = autoLaunchSp.getInt("car_autolaunch_delay_sec", 3).coerceIn(1, 10)
        set(value) = autoLaunchSp.edit().putInt("car_autolaunch_delay_sec", value.coerceIn(1, 10)).apply()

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

            if (::tvWeatherLocationDate.isInitialized) {
                tvWeatherLocationDate.text = WeatherHelper.formatCityDateTime(this@MainActivity)
            }
            updateGridHeaderWeatherText()
            updateRightDashboardClockAndTelemetry()
            clockHandler.postDelayed(this, 1_000L)
        }
    }

    private fun currentDayKey(): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }

    private fun resetTripSessionCounters(dayKey: String = currentDayKey()) {
        tripDayKey = dayKey
        tripDistanceMeters = 0.0
        tripMovingTimeMs = 0L
        tripMaxSpeedKmh = 0
        lastTripLocation = null
        currentSpeedKmh = null
        currentBearingDeg = null
    }

    private fun ensureTripDayFresh(nowMs: Long = System.currentTimeMillis()) {
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))
        if (today != tripDayKey) {
            resetTripSessionCounters(today)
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
            ensureTripDayFresh(System.currentTimeMillis())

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

    private fun scheduleCarAutoLaunchIfNeeded() {
        if (carAutoLaunchTriggeredThisSession) return
        if (prefs.deviceProfile == "phone") return
        if (!carAutoLaunchEnabled) return
        val pkg = carAutoLaunchPackage ?: return
        if (pkg == packageName) return

        carAutoLaunchTriggeredThisSession = true
        val delayMs = carAutoLaunchDelaySec * 1000L
        carAutoLaunchRunnable?.let { clockHandler.removeCallbacks(it) }

        val runnable = Runnable {
            launchTargetAppInAdjacentSplit(pkg)
        }
        carAutoLaunchRunnable = runnable
        clockHandler.postDelayed(runnable, delayMs)
    }

    private fun launchTargetAppInAdjacentSplit(pkg: String) {
        val launchIntent = packageManager.getLaunchIntentForPackage(pkg)
        if (launchIntent == null) {
            Toast.makeText(
                this,
                tr("Avto-başlatma tətbiqi tapılmadı", "Программа автозапуска не найдена", "Auto-launch app not found"),
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        launchIntent.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT or
                Intent.FLAG_ACTIVITY_MULTIPLE_TASK
        )

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                val dm = resources.displayMetrics
                val rightHalfBounds = Rect(dm.widthPixels / 2, 0, dm.widthPixels, dm.heightPixels)
                val options = ActivityOptions.makeBasic().setLaunchBounds(rightHalfBounds)
                startActivity(launchIntent, options.toBundle())
            } else {
                startActivity(launchIntent)
            }
        } catch (_: Exception) {
            try {
                val fallback = packageManager.getLaunchIntentForPackage(pkg)?.apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
                }
                if (fallback != null) {
                    startActivity(fallback)
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun showCarAutoLaunchConfigDialog() {
        val currentPkg = carAutoLaunchPackage
        val appName = if (currentPkg.isNullOrEmpty()) {
            tr("Seçilməyib", "Не выбрана", "Not selected")
        } else {
            try {
                packageManager.getApplicationLabel(packageManager.getApplicationInfo(currentPkg, 0)).toString()
            } catch (_: Exception) {
                currentPkg
            }
        }

        val statusStr = if (carAutoLaunchEnabled) {
            tr("Aktivdir", "Включён", "Enabled")
        } else {
            tr("Sönülüdür", "Выключен", "Disabled")
        }

        val title = tr(
            "Avtomatik Split-Screen başlatma",
            "Автозапуск в Split-Screen (Авто)",
            "Auto-launch in Split-Screen (Car)"
        )
        val items = arrayOf(
            tr(
                "Status: $statusStr (dəyişdir)",
                "Статус: $statusStr (переключить)",
                "Status: $statusStr (toggle)"
            ),
            tr(
                "Proqram: $appName",
                "Программа: $appName",
                "App: $appName"
            ),
            tr(
                "Gecikmə: ${carAutoLaunchDelaySec} san.",
                "Задержка после старта: ${carAutoLaunchDelaySec} сек.",
                "Delay after start: ${carAutoLaunchDelaySec} sec"
            ),
            tr(
                "İndi yoxla",
                "Проверить запуск сейчас",
                "Test launch now"
            )
        )

        AlertDialog.Builder(this)
            .setTitle(title)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> {
                        if (!carAutoLaunchEnabled && carAutoLaunchPackage.isNullOrEmpty()) {
                            showCarAutoLaunchAppPickerDialog()
                        } else {
                            carAutoLaunchEnabled = !carAutoLaunchEnabled
                            val msg = if (carAutoLaunchEnabled) {
                                tr("Avto-başlatma aktiv edildi", "Автозапуск включён", "Auto-launch enabled")
                            } else {
                                tr("Avto-başlatma söndürüldü", "Автозапуск выключен", "Auto-launch disabled")
                            }
                            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                        }
                    }
                    1 -> showCarAutoLaunchAppPickerDialog()
                    2 -> showCarAutoLaunchDelayDialog()
                    3 -> {
                        val pkg = carAutoLaunchPackage
                        if (pkg.isNullOrEmpty()) {
                            showCarAutoLaunchAppPickerDialog()
                        } else {
                            launchTargetAppInAdjacentSplit(pkg)
                        }
                    }
                }
            }
            .setPositiveButton(tr("Bağla", "Закрыть", "Close"), null)
            .show()
    }

    private fun showCarAutoLaunchDelayDialog() {
        val delays = arrayOf(2, 3, 4, 5)
        val labels = delays.map { sec ->
            tr("$sec saniyə", "$sec сек.", "$sec sec")
        }.toTypedArray()
        val curIdx = delays.indexOf(carAutoLaunchDelaySec).coerceAtLeast(1)

        AlertDialog.Builder(this)
            .setTitle(tr("Başlatma gecikməsi", "Задержка после запуска радио", "Launch delay"))
            .setSingleChoiceItems(labels, curIdx) { dlg, which ->
                carAutoLaunchDelaySec = delays[which]
                dlg.dismiss()
                showCarAutoLaunchConfigDialog()
            }
            .show()
    }

    private fun showCarAutoLaunchAppPickerDialog() {
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val rawApps = packageManager.queryIntentActivities(mainIntent, 0)
            .filter { it.activityInfo.packageName != packageName }
            .sortedWith(
                compareByDescending<android.content.pm.ResolveInfo> {
                    it.activityInfo.packageName.contains("waze", ignoreCase = true)
                }.thenBy {
                    it.loadLabel(packageManager).toString().lowercase()
                }
            )

        val labels = rawApps.map { info ->
            val lbl = info.loadLabel(packageManager).toString()
            if (info.activityInfo.packageName.contains("waze", ignoreCase = true)) {
                "★ $lbl"
            } else {
                lbl
            }
        }.toMutableList()

        val disableLabel = tr("Söndür / Təmizlə", "Выключить / Очистить", "Disable / Clear")
        labels.add(0, disableLabel)

        AlertDialog.Builder(this)
            .setTitle(tr("Avto-başlatma üçün proqram", "Выберите программу (Waze и др.)", "Select auto-launch app"))
            .setItems(labels.toTypedArray()) { _, which ->
                if (which == 0) {
                    carAutoLaunchPackage = null
                    carAutoLaunchEnabled = false
                } else {
                    val chosen = rawApps[which - 1].activityInfo.packageName
                    carAutoLaunchPackage = chosen
                    carAutoLaunchEnabled = true
                    Toast.makeText(
                        this,
                        tr(
                            "Seçildi (${carAutoLaunchDelaySec} san. gecikmə ilə)",
                            "Сохранено (запуск через ${carAutoLaunchDelaySec} сек.)",
                            "Saved (launches after ${carAutoLaunchDelaySec}s)"
                        ),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            .show()
    }

    private fun ensureCoverStreamBitrateLabel() {
        if (tvCoverStreamBitrate != null) return
        val parent = tvCoverOnline.parent as? ViewGroup ?: return
        val d = resources.displayMetrics.density

        val bitrateTv = TextView(this).apply {
            textSize = 11f
            setTextColor(Color.parseColor("#E2E8F0"))
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            visibility = View.GONE
        }

        when (parent) {
            is LinearLayout -> {
                val idx = parent.indexOfChild(tvCoverOnline).coerceAtLeast(0)
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    topMargin = (1 * d).toInt()
                }
                bitrateTv.layoutParams = lp
                parent.addView(bitrateTv, idx + 1)
            }
            is android.widget.FrameLayout -> {
                val lp = android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                    android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                ).apply {
                    bottomMargin = (5 * d).toInt()
                }
                bitrateTv.layoutParams = lp
                (tvCoverOnline.layoutParams as? android.widget.FrameLayout.LayoutParams)?.let { onlineLp ->
                    onlineLp.bottomMargin = (19 * d).toInt()
                    tvCoverOnline.layoutParams = onlineLp
                }
                parent.addView(bitrateTv)
            }
            is androidx.constraintlayout.widget.ConstraintLayout -> {
                bitrateTv.id = View.generateViewId()
                val lp = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams(
                    androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.WRAP_CONTENT,
                    androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    startToStart = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
                    endToEnd = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
                    bottomToBottom = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
                    bottomMargin = (5 * d).toInt()
                }
                bitrateTv.layoutParams = lp
                (tvCoverOnline.layoutParams as? androidx.constraintlayout.widget.ConstraintLayout.LayoutParams)?.let { onlineLp ->
                    onlineLp.bottomToBottom = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.UNSET
                    onlineLp.bottomToTop = bitrateTv.id
                    onlineLp.bottomMargin = (1 * d).toInt()
                    tvCoverOnline.layoutParams = onlineLp
                }
                parent.addView(bitrateTv)
            }
        }
        tvCoverStreamBitrate = bitrateTv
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
        valueSizeSp: Float,
        weight: Float = 1f,
        allowTwoLinesValue: Boolean = false
    ): TelemetryColumnUi {
        val d = resources.displayMetrics.density
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight)
            setPadding((1.5f * d).toInt(), (1 * d).toInt(), (1.5f * d).toInt(), (1 * d).toInt())
        }

        val labelTv = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = if (compact) 9.5f else 11.5f
            setTypeface(typeface, Typeface.BOLD)
        }

        val iconView = ImageView(this).apply {
            val px = (iconSizeDp * d).toInt()
            layoutParams = LinearLayout.LayoutParams(px, px).apply {
                topMargin = (if (compact) 1.5f else 4f).times(d).toInt()
                bottomMargin = (if (compact) 1.5f else 4f).times(d).toInt()
            }
            setImageDrawable(createTelemetryIconDrawable(type))
        }

        val valueTv = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            gravity = Gravity.CENTER
            if (allowTwoLinesValue) {
                maxLines = 2
                ellipsize = null
            } else {
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            setTextColor(Color.WHITE)
            textSize = valueSizeSp
            setTypeface(typeface, Typeface.BOLD)
        }

        col.addView(labelTv)
        col.addView(iconView)
        col.addView(valueTv)
        return TelemetryColumnUi(col, labelTv, valueTv)
    }

    private fun buildFiveColumnTelemetryCard(
        compact: Boolean,
        screenWidthDp: Int,
        includeSpeedAndCourse: Boolean
    ): TelemetryCardUi {
        val d = resources.displayMetrics.density
        val veryNarrow = screenWidthDp < 440
        val iconSizeDp = when {
            veryNarrow -> 18
            compact -> 21
            else -> 32
        }
        val valueSizeSp = when {
            veryNarrow -> 11f
            compact -> 12.5f
            else -> 17f
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = 14 * d
                setColor(Color.parseColor("#2212263A"))
                setStroke((1.2f * d).toInt().coerceAtLeast(1), Color.parseColor("#6660A5FA"))
            }
            setPadding(
                (if (compact) 5f else 12f).times(d).toInt(),
                (if (compact) 3.5f else 8f).times(d).toInt(),
                (if (compact) 5f else 12f).times(d).toInt(),
                (if (compact) 3.5f else 8f).times(d).toInt()
            )
        }

        val speedCol = buildTelemetryColumn(
            type = TelemetryIconType.SPEED,
            compact = compact,
            iconSizeDp = iconSizeDp,
            valueSizeSp = valueSizeSp,
            weight = 1.08f,
            allowTwoLinesValue = true
        )
        val courseCol = buildTelemetryColumn(
            type = TelemetryIconType.COURSE,
            compact = compact,
            iconSizeDp = iconSizeDp,
            valueSizeSp = valueSizeSp,
            weight = 1.16f,
            allowTwoLinesValue = true
        )
        val networkCol = buildTelemetryColumn(
            type = TelemetryIconType.NETWORK,
            compact = compact,
            iconSizeDp = iconSizeDp,
            valueSizeSp = valueSizeSp,
            weight = 0.96f,
            allowTwoLinesValue = false
        )
        val dayCol = buildTelemetryColumn(
            type = TelemetryIconType.DAY_TRAFFIC,
            compact = compact,
            iconSizeDp = iconSizeDp,
            valueSizeSp = valueSizeSp,
            weight = 1.0f,
            allowTwoLinesValue = false
        )
        val monthCol = buildTelemetryColumn(
            type = TelemetryIconType.MONTH_TRAFFIC,
            compact = compact,
            iconSizeDp = iconSizeDp,
            valueSizeSp = valueSizeSp,
            weight = 1.0f,
            allowTwoLinesValue = false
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
            card.addView(courseCol.container)
        } else {
            speedCol.container.visibility = View.GONE
            courseCol.container.visibility = View.GONE
        }
        card.addView(networkCol.container)
        card.addView(dayCol.container)
        card.addView(monthCol.container)

        return TelemetryCardUi(card, speedCol, courseCol, networkCol, dayCol, monthCol)
    }

    private fun buildCompactTripBar(): CompactTripBarUi {
        val d = resources.displayMetrics.density
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = 13 * d
                setColor(Color.parseColor("#2212263A"))
                setStroke((1.2f * d).toInt().coerceAtLeast(1), Color.parseColor("#6660A5FA"))
            }
            setPadding((8 * d).toInt(), (4 * d).toInt(), (8 * d).toInt(), (4 * d).toInt())
        }

        val iconView = ImageView(this).apply {
            val px = (20 * d).toInt()
            layoutParams = LinearLayout.LayoutParams(px, px).apply {
                marginEnd = (6 * d).toInt()
            }
            setImageDrawable(createTelemetryIconDrawable(TelemetryIconType.TRIP))
        }

        val titleTv = TextView(this).apply {
            textSize = 10.5f
            setTextColor(Color.parseColor("#93C5FD"))
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = (8 * d).toInt()
            }
        }

        fun makeItem(weight: Float): Pair<TextView, TextView> {
            val itemBox = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight)
            }
            val lbl = TextView(this).apply {
                textSize = 10f
                setTextColor(Color.parseColor("#CBD5E1"))
                setTypeface(typeface, Typeface.BOLD)
                maxLines = 1
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = (3 * d).toInt()
                }
            }
            val valTv = TextView(this).apply {
                textSize = 11.5f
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
        bar.addView(titleTv)
        val (distLabelTv, distValueTv) = makeItem(1.05f)
        val (timeLabelTv, timeValueTv) = makeItem(0.95f)
        val (maxLabelTv, maxValueTv) = makeItem(1.05f)

        return CompactTripBarUi(
            bar = bar,
            titleTv = titleTv,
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
            setStroke((1.2f * d).toInt().coerceAtLeast(1), Color.parseColor("#6660A5FA"))
        }

        fun iconView(type: TelemetryIconType, sizeDp: Int): ImageView = ImageView(this).apply {
            val px = (sizeDp * d).toInt()
            layoutParams = LinearLayout.LayoutParams(px, px).apply {
                marginEnd = (10 * d).toInt()
            }
            setImageDrawable(createTelemetryIconDrawable(type))
        }

        fun dividerView(heightDp: Int = 42): View = View(this).apply {
            layoutParams = LinearLayout.LayoutParams((1 * d).toInt().coerceAtLeast(1), (heightDp * d).toInt()).apply {
                marginStart = (8 * d).toInt()
                marginEnd = (8 * d).toInt()
            }
            setBackgroundColor(Color.parseColor("#3394A3B8"))
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val row1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = cardBg()
            setPadding((12 * d).toInt(), (9 * d).toInt(), (12 * d).toInt(), (9 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = (7 * d).toInt()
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
            textSize = 11f
            setTextColor(Color.parseColor("#CBD5E1"))
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
        }
        val speedValueTv = TextView(this).apply {
            textSize = 18f
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 2
            ellipsize = null
        }
        val gpsHintTv = TextView(this).apply {
            textSize = 10.5f
            setTextColor(Color.parseColor("#94A3B8"))
            maxLines = 1
        }
        speedTextCol.addView(speedLabelTv)
        speedTextCol.addView(speedValueTv)
        speedTextCol.addView(gpsHintTv)
        speedHalf.addView(iconView(TelemetryIconType.SPEED, 30))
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
            textSize = 11f
            setTextColor(Color.parseColor("#CBD5E1"))
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
        }
        val courseValueTv = TextView(this).apply {
            textSize = 16.5f
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 2
            ellipsize = null
        }
        courseTextCol.addView(courseLabelTv)
        courseTextCol.addView(courseValueTv)
        courseHalf.addView(iconView(TelemetryIconType.COURSE, 30))
        courseHalf.addView(courseTextCol)

        row1.addView(speedHalf)
        row1.addView(dividerView())
        row1.addView(courseHalf)

        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = cardBg()
            setPadding((12 * d).toInt(), (9 * d).toInt(), (12 * d).toInt(), (9 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = (7 * d).toInt()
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
            textSize = 10.5f
            setTextColor(Color.parseColor("#CBD5E1"))
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        val dayValueTv = TextView(this).apply {
            textSize = 17.5f
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
        }
        dayTextCol.addView(dayLabelTv)
        dayTextCol.addView(dayValueTv)
        dayHalf.addView(iconView(TelemetryIconType.DAY_TRAFFIC, 28))
        dayHalf.addView(dayTextCol)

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
            textSize = 10.5f
            setTextColor(Color.parseColor("#CBD5E1"))
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        val monthValueTv = TextView(this).apply {
            textSize = 17.5f
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
        }
        monthTextCol.addView(monthLabelTv)
        monthTextCol.addView(monthValueTv)
        monthHalf.addView(iconView(TelemetryIconType.MONTH_TRAFFIC, 28))
        monthHalf.addView(monthTextCol)

        row2.addView(dayHalf)
        row2.addView(dividerView())
        row2.addView(monthHalf)

        val row3 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = cardBg()
            setPadding((14 * d).toInt(), (9 * d).toInt(), (14 * d).toInt(), (9 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = (7 * d).toInt()
            }
        }
        val netTextCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val netMainTv = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        val netSubTv = TextView(this).apply {
            textSize = 12.5f
            setTextColor(Color.parseColor("#CBD5E1"))
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        netTextCol.addView(netMainTv)
        netTextCol.addView(netSubTv)
        row3.addView(iconView(TelemetryIconType.NETWORK, 28))
        row3.addView(netTextCol)

        val row4 = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg()
            setPadding((12 * d).toInt(), (9 * d).toInt(), (12 * d).toInt(), (9 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val tripHeaderRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = (5 * d).toInt()
            }
        }
        val tripTitleTv = TextView(this).apply {
            textSize = 11.5f
            setTextColor(Color.parseColor("#93C5FD"))
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
        }
        tripHeaderRow.addView(iconView(TelemetryIconType.TRIP, 22))
        tripHeaderRow.addView(tripTitleTv)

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
                textSize = 10f
                setTextColor(Color.parseColor("#CBD5E1"))
                setTypeface(typeface, Typeface.BOLD)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            val valTv = TextView(this).apply {
                textSize = 14.5f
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
        tripMetricsRow.addView(dividerView(28))
        val (tripTimeLabelTv, tripTimeValueTv) = makeTripCol(0.95f)
        tripMetricsRow.addView(dividerView(28))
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
            monthLabelTv = monthLabelTv,
            monthValueTv = monthValueTv,
            netMainTv = netMainTv,
            netSubTv = netSubTv,
            tripTitleTv = tripTitleTv,
            tripDistLabelTv = tripDistLabelTv,
            tripDistValueTv = tripDistValueTv,
            tripTimeLabelTv = tripTimeLabelTv,
            tripTimeValueTv = tripTimeValueTv,
            tripMaxLabelTv = tripMaxLabelTv,
            tripMaxValueTv = tripMaxValueTv
        )
    }

    private fun ensureWideRightTelemetryAttached() {
        val dashBox = rightDashboardBox as? ViewGroup ?: return
        if (wideRightTelemetryUi != null && wideRightTelemetryUi?.root?.parent === dashBox) return
        dashBox.removeAllViews()
        val ui = buildWideRightFourRowTelemetryCard()
        ui.root.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        dashBox.addView(ui.root)
        wideRightTelemetryUi = ui
    }

    private fun ensureGridTelemetryCardAttached() {
        val gridContainer = gridThemeContainer as? LinearLayout ?: return
        val bottomBar = findViewById<View>(R.id.gridBottomBar) ?: return
        val idx = gridContainer.indexOfChild(bottomBar).coerceAtLeast(0)
        val d = resources.displayMetrics.density
        val isPhone = prefs.deviceProfile == "phone"
        val screenW = resources.configuration.screenWidthDp
        val compact = isPhone || screenW < 760

        gridTelemetryCard?.card?.let { (it.parent as? ViewGroup)?.removeView(it) }

        val built = buildFiveColumnTelemetryCard(
            compact = compact,
            screenWidthDp = screenW,
            includeSpeedAndCourse = !isPhone
        )
        built.card.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = (2 * d).toInt()
            bottomMargin = (4 * d).toInt()
        }
        gridContainer.addView(built.card, idx)
        gridTelemetryCard = built

        tvGridTelemetry?.visibility = View.GONE
        tvGridDailyTraffic?.visibility = View.GONE
    }

    private fun updateClassicBottomTelemetryCard(show: Boolean, isPhone: Boolean) {
        val root = mainRoot as? androidx.constraintlayout.widget.ConstraintLayout ?: return
        val header = stationsHeader ?: return
        val d = resources.displayMetrics.density

        if (!show) {
            classicBottomTelemetryCard?.card?.visibility = View.GONE
            classicBottomTripBar?.bar?.visibility = View.GONE
            (header.layoutParams as? androidx.constraintlayout.widget.ConstraintLayout.LayoutParams)?.let { hLp ->
                hLp.bottomToTop = R.id.rvStations
                hLp.bottomMargin = (6 * d).toInt()
                header.layoutParams = hLp
            }
            return
        }

        val screenW = resources.configuration.screenWidthDp
        val isLand = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val includeSpeedAndCourse = !isPhone
        val showTripBar = !isPhone
        val compact = isPhone || screenW < 760

        classicBottomTelemetryCard?.card?.let { (it.parent as? ViewGroup)?.removeView(it) }
        classicBottomTripBar?.bar?.let { (it.parent as? ViewGroup)?.removeView(it) }
        classicBottomTripBar = null

        val built = buildFiveColumnTelemetryCard(
            compact = compact,
            screenWidthDp = screenW,
            includeSpeedAndCourse = includeSpeedAndCourse
        )
        built.card.id = View.generateViewId()

        if (showTripBar) {
            val tripBar = buildCompactTripBar()
            tripBar.bar.id = View.generateViewId()
            val tripLp = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams(
                0,
                androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                startToStart = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
                endToEnd = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
                bottomToTop = R.id.rvStations
                bottomMargin = (3 * d).toInt()
            }
            tripBar.bar.layoutParams = tripLp
            root.addView(tripBar.bar)
            classicBottomTripBar = tripBar

            val cardLp = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams(
                0,
                androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                startToStart = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
                endToEnd = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
                bottomToTop = tripBar.bar.id
                bottomMargin = (4 * d).toInt()
            }
            built.card.layoutParams = cardLp
            root.addView(built.card)
        } else {
            val lp = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams(
                0,
                androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                startToStart = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
                endToEnd = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
                bottomToTop = R.id.rvStations
                bottomMargin = ((if (isLand) 4f else 6f) * d).toInt()
            }
            built.card.layoutParams = lp
            root.addView(built.card)
        }
        classicBottomTelemetryCard = built

        (header.layoutParams as? androidx.constraintlayout.widget.ConstraintLayout.LayoutParams)?.let { hLp ->
            hLp.bottomToTop = built.card.id
            hLp.bottomMargin = ((if (isLand) 3f else 5f) * d).toInt()
            header.layoutParams = hLp
        }

        tvBottomTelemetry?.visibility = View.GONE
        header.requestLayout()
        built.card.requestLayout()
    }

    private fun refreshFiveColumnTelemetryLabels(
        speedStr: String,
        courseStr: String,
        netCompactStr: String,
        dayStr: String,
        monthStr: String
    ) {
        val lang = prefs.languageCode
        val lblSpeed = when (lang) { "az" -> "HIZ"; "en" -> "SPEED"; else -> "СКОРОСТЬ" }
        val lblCourse = when (lang) { "az" -> "SƏMT"; "en" -> "COURSE"; else -> "КУРС" }
        val lblNet = when (lang) { "az" -> "ŞƏBƏKƏ"; "en" -> "NETWORK"; else -> "СЕТЬ" }
        val lblDay = when (lang) { "az" -> "GÜNLÜK"; "en" -> "DAILY"; else -> "ЗА ДЕНЬ" }
        val lblMonth = when (lang) { "az" -> "AYLIQ"; "en" -> "MONTHLY"; else -> "ЗА МЕСЯЦ" }

        val isNarrowSplit = resources.configuration.screenWidthDp < 720
        val speedTextSize = when {
            speedStr.length >= 8 -> if (isNarrowSplit) 10.5f else 12.5f
            speedStr.length >= 6 -> if (isNarrowSplit) 11.5f else 13.5f
            else -> if (isNarrowSplit) 12.5f else 15f
        }
        val courseTextSize = when {
            courseStr.length >= 12 -> if (isNarrowSplit) 9.5f else 11.5f
            courseStr.length >= 8 -> if (isNarrowSplit) 10.5f else 12.5f
            else -> if (isNarrowSplit) 12.5f else 15f
        }

        listOfNotNull(gridTelemetryCard, classicBottomTelemetryCard).forEach { ui ->
            ui.speedCol.labelTv.text = lblSpeed
            ui.speedCol.valueTv.textSize = speedTextSize
            ui.speedCol.valueTv.text = speedStr

            ui.courseCol.labelTv.text = lblCourse
            ui.courseCol.valueTv.textSize = courseTextSize
            ui.courseCol.valueTv.text = courseStr

            ui.networkCol.labelTv.text = lblNet
            ui.networkCol.valueTv.text = netCompactStr

            ui.dayCol.labelTv.text = lblDay
            ui.dayCol.valueTv.text = dayStr

            ui.monthCol.labelTv.text = lblMonth
            ui.monthCol.valueTv.text = monthStr
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = Prefs(this)
        prefs.ensureDefaultAzerbaijaniOnce()
        prefs.applyLanguage()
        prefs.applyTheme()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        resetTripSessionCounters()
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
        ensureTripDayFresh()
        lastTripTickMs = System.currentTimeMillis()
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

    private fun updateResponsiveDashboardVisibility() {
        val isGridTheme = prefs.layoutStyle == 1
        val screenWidthDp = resources.configuration.screenWidthDp
        val isPhoneProfile = prefs.deviceProfile == "phone"
        val isCarMode = !isPhoneProfile
        val isWideLandscape = isCarMode && rightDashboardBox != null && screenWidthDp >= 720
        val isCompactSplitCar = isCarMode && !isWideLandscape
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
            updateClassicBottomTelemetryCard(show = false, isPhone = isPhoneProfile)

            ensureGridHeaderUpdateBadge()
            ensureGridTelemetryCardAttached()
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

        ensureCoverStreamBitrateLabel()

        val d = resources.displayMetrics.density
        if (isWideLandscape) {
            rightDashboardBox?.visibility = View.VISIBLE
            ensureWideRightTelemetryAttached()
            updateClassicBottomTelemetryCard(show = false, isPhone = false)
        } else {
            rightDashboardBox?.visibility = View.GONE
            updateClassicBottomTelemetryCard(
                show = isPhoneProfile || isCompactSplitCar,
                isPhone = isPhoneProfile
            )
        }

        weatherWidgetBox.visibility = if (prefs.weatherEnabled && !isPhoneLandscape) View.VISIBLE else View.GONE

        if (isPhoneProfile) {
            tvCoverStreamBitrate?.visibility = View.GONE
            if (isPhoneLandscape) {
                coverBox.layoutParams = coverBox.layoutParams.apply {
                    width = (76 * d).toInt()
                    height = (76 * d).toInt()
                }
                tvStationTitle.textSize = 18f
                tvStationTitle.visibility = View.VISIBLE
                tvTrackTitle.textSize = 12f
                tvTrackTitle.visibility = View.VISIBLE
                rvStations.layoutParams = rvStations.layoutParams.apply {
                    height = (102 * d).toInt()
                }
                tvCoverMark.textSize = 24f
                tvCoverFm.textSize = 11f
            } else {
                coverBox.layoutParams = coverBox.layoutParams.apply {
                    width = (124 * d).toInt()
                    height = (124 * d).toInt()
                }
                tvStationTitle.textSize = 22f
                tvTrackTitle.textSize = 14f
                rvStations.layoutParams = rvStations.layoutParams.apply {
                    height = (122 * d).toInt()
                }
                tvCoverMark.textSize = 38f
                tvCoverFm.textSize = 14f
            }
            coverBox.requestLayout()
            rvStations.requestLayout()
        } else {
            coverSplitTrafficBox?.visibility = View.GONE
            tvCoverOnline.visibility = View.VISIBLE
            coverMarkContainer?.gravity = Gravity.CENTER
            coverMarkContainer?.setPadding(0, 0, 0, (24 * d).toInt())

            if (isWideLandscape) {
                tvCoverStreamBitrate?.visibility = View.GONE
                tvWeatherLocationDate.textSize = 26f
                tvWeatherDetails.textSize = 19f
                tvWeatherDetails.maxLines = 1
                coverBox.layoutParams = coverBox.layoutParams.apply {
                    width = (176 * d).toInt()
                    height = (176 * d).toInt()
                }
                tvCoverMark.textSize = 52f
                tvCoverFm.textSize = 18f
                rvStations.layoutParams = rvStations.layoutParams.apply {
                    height = (132 * d).toInt()
                }
                (playerContainer?.layoutParams as? androidx.constraintlayout.widget.ConstraintLayout.LayoutParams)?.let { pLp ->
                    pLp.verticalBias = 0.45f
                    playerContainer?.layoutParams = pLp
                }
            } else {
                tvCoverStreamBitrate?.visibility = View.VISIBLE
                tvWeatherLocationDate.textSize = 20f
                tvWeatherDetails.textSize = 15f
                tvWeatherDetails.maxLines = 2
                coverBox.layoutParams = coverBox.layoutParams.apply {
                    width = (126 * d).toInt()
                    height = (126 * d).toInt()
                }
                tvCoverMark.textSize = 35f
                tvCoverFm.textSize = 13f
                rvStations.layoutParams = rvStations.layoutParams.apply {
                    height = (114 * d).toInt()
                }
                (playerContainer?.layoutParams as? androidx.constraintlayout.widget.ConstraintLayout.LayoutParams)?.let { pLp ->
                    pLp.topMargin = (2 * d).toInt()
                    pLp.verticalBias = 0.08f
                    playerContainer?.layoutParams = pLp
                }
            }
            coverBox.requestLayout()
            rvStations.requestLayout()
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
        val speedStr = currentSpeedKmh?.let { "$it $speedUnit" } ?: "—"
        val courseStr = formatCourseDir(currentBearingDeg, lang)

        val distKm = tripDistanceMeters / 1000.0
        val tripDistStr = String.format(Locale.US, "%.1f %s", distKm, distUnit)
        val tripTimeStr = formatTripDuration(tripMovingTimeMs)
        val tripMaxStr = "$tripMaxSpeedKmh $speedUnit"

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

        tvCoverStreamBitrate?.text = tileBitrateStr

        wideRightTelemetryUi?.let { wUi ->
            wUi.speedLabelTv.text = when (lang) { "az" -> "HIZ"; "en" -> "SPEED"; else -> "СКОРОСТЬ" }
            wUi.speedValueTv.textSize = if (speedStr.length >= 8) 15.5f else 18f
            wUi.speedValueTv.text = speedStr
            wUi.gpsHintTv.text = if (gpsTrackingActive) "GPS" else tr("GPS sönülü", "GPS выкл", "GPS off")

            wUi.courseLabelTv.text = when (lang) { "az" -> "İSTİQAMƏT"; "en" -> "COURSE"; else -> "КУРС" }
            wUi.courseValueTv.textSize = if (courseStr.length >= 9) 14.5f else 17f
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
            wUi.tripDistLabelTv.text = when (lang) { "az" -> "MƏSAFƏ"; "en" -> "DISTANCE"; else -> "ПУТЬ" }
            wUi.tripDistValueTv.text = tripDistStr

            wUi.tripTimeLabelTv.text = when (lang) { "az" -> "VAXT"; "en" -> "TIME"; else -> "ВРЕМЯ" }
            wUi.tripTimeValueTv.text = tripTimeStr

            wUi.tripMaxLabelTv.text = when (lang) { "az" -> "MAKS."; "en" -> "MAX"; else -> "МАКС." }
            wUi.tripMaxValueTv.textSize = if (tripMaxStr.length >= 8) 13f else 14.5f
            wUi.tripMaxValueTv.text = tripMaxStr
        }

        classicBottomTripBar?.let { tBar ->
            tBar.titleTv.text = when (lang) {
                "az" -> "SƏFƏR (GPS)"
                "en" -> "TRIP (GPS)"
                else -> "ПОЕЗДКА (GPS)"
            }
            tBar.distLabelTv.text = when (lang) { "az" -> "MƏSAFƏ"; "en" -> "DIST"; else -> "ПУТЬ" }
            tBar.distValueTv.text = tripDistStr

            tBar.timeLabelTv.text = when (lang) { "az" -> "VAXT"; "en" -> "TIME"; else -> "ВРЕМЯ" }
            tBar.timeValueTv.text = tripTimeStr

            tBar.maxLabelTv.text = when (lang) { "az" -> "MAKS."; "en" -> "MAX"; else -> "МАКС." }
            tBar.maxValueTv.text = tripMaxStr
        }

        tvCoverTrafficValue?.text = dayStr
        tvCoverTrafficLabel?.text = when (lang) { "az" -> "Günlük"; "en" -> "Today"; else -> "За день" }
        tvGridDailyTraffic?.text = when (lang) { "az" -> "Günlük: $dayStr"; "en" -> "Today: $dayStr"; else -> "За день: $dayStr" }
        tvGridTelemetry?.text = "$speedStr • $courseStr • $netName • ${br}k"
        tvBottomTelemetry?.text = "$speedStr • $courseStr • $dayStr • $netName • ${br}k$saveLabel"

        val isSplitCarMode = prefs.deviceProfile != "phone" && resources.configuration.screenWidthDp < 720
        val netColumnValue = if (isSplitCarMode) netName else "$netName / ${br}k"
        refreshFiveColumnTelemetryLabels(
            speedStr = speedStr,
            courseStr = courseStr,
            netCompactStr = netColumnValue,
            dayStr = dayStr,
            monthStr = monthStr
        )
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
        tvDashTrafficMonthLabel = findViewById(R.id.tvDashTrafficMonthLabel)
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
            resetDailyTrafficAction()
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
            resetDailyTrafficAction()
            true
        }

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
        val isCompactPortraitPhone = prefs.deviceProfile == "phone" &&
            resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT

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
            val availH = vp.height.takeIf { it > 0 } ?: (resources.displayMetrics.heightPixels - (160 * d).toInt())

            if (!force && availW == lastGridViewportW && availH == lastGridViewportH && gridPagerAdapter != null) {
                return@post
            }
            lastGridViewportW = availW
            lastGridViewportH = availH

            val isPhoneLandscape = prefs.deviceProfile == "phone" &&
                resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

            val tileW = (112 * d).toInt().coerceAtLeast(1)
            val tileH = (if (isPhoneLandscape) 86 * d else 96 * d).toInt().coerceAtLeast(1)
            val rows = max(1, availH / tileH)

            val cols = max(3, availW / tileW)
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
        btnSettings.setOnLongClickListener {
            if (prefs.deviceProfile != "phone") {
                showCarAutoLaunchConfigDialog()
                true
            } else {
                false
            }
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

        val isCarSplitOrLandscape = prefs.deviceProfile != "phone" &&
            resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

        if (isCarSplitOrLandscape) {
            startActivity(intent)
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
        lastTripTickMs = System.currentTimeMillis()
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

            scheduleCarAutoLaunchIfNeeded()
        }, ContextCompat.getMainExecutor(this))
    }

    override fun onStop() {
        lastAirTickMs = 0L
        lastTripTickMs = 0L
        carAutoLaunchRunnable?.let { clockHandler.removeCallbacks(it) }
        clockHandler.removeCallbacks(clockRunnable)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        super.onStop()
    }

    private fun currentReleaseNotes(): String {
        return when (prefs.languageCode) {
            "az" -> "RadioAz 2.0: 3 günlük hava proqnozu (yağış ehtimalı ilə), split-screen və tam ekranda canlı GPS səfər telemetriyası və plitə üzərində axın məlumatı."
            "en" -> "RadioAz 2.0: 3-day weather forecast with rain chance, live GPS trip telemetry in split-screen and full-screen, and stream bitrate under ONLINE."
            else -> "RadioAz 2.0: прогноз погоды на 3 дня с вероятностью дождя, телеметрия поездки по GPS в разделённом и полном экранах и битрейт потока под ONLINE."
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
