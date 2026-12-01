package com.radioaz.app

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast

class FloatingPanelService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var prefs: Prefs

    private var panelView: View? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var bubbleView: View? = null
    private var bubbleParams: WindowManager.LayoutParams? = null

    private var isMinimized = false
    private val clockHandler = Handler(Looper.getMainLooper())
    private val clockRunnable = object : Runnable {
        override fun run() {
            updateClockAndWeather()
            clockHandler.postDelayed(this, 30_000L)
        }
    }

    companion object {
        var instance: FloatingPanelService? = null

        fun start(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            context.startService(Intent(context, FloatingPanelService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingPanelService::class.java))
        }

        fun updateTransparency() {
            instance?.applyPanelAlpha()
        }
    }

    private val stateListener: () -> Unit = {
        refreshUi()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        prefs = Prefs(this)
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }

        showFullPanel()
        RadioService.addStateListener(stateListener)
        clockHandler.post(clockRunnable)
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    private fun overlayType(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
    }

    private fun showFullPanel() {
        removeBubble()
        if (panelView != null) return
        isMinimized = false

        val themedCtx = ContextThemeWrapper(this, R.style.Theme_RadioAz)
        val view = LayoutInflater.from(themedCtx).inflate(R.layout.layout_floating_panel, null)
        val params = WindowManager.LayoutParams(
            dp(prefs.panelWidthDp),
            dp(prefs.panelHeightDp),
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.panelX
            y = prefs.panelY
        }

        panelView = view
        panelParams = params

        applyPanelAlpha()
        setupPanelControls(view, params)
        windowManager.addView(view, params)
        refreshUi()
    }

    private fun showBubble() {
        removePanel()
        if (bubbleView != null) return
        isMinimized = true

        val themedCtx = ContextThemeWrapper(this, R.style.Theme_RadioAz)
        val view = LayoutInflater.from(themedCtx).inflate(R.layout.layout_floating_bubble, null)
        val params = WindowManager.LayoutParams(
            dp(58),
            dp(58),
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.panelX
            y = prefs.panelY
        }

        bubbleView = view
        bubbleParams = params

        val wave = view.findViewById<AzWaveView>(R.id.bubbleWave)
        wave.setAnimating(RadioService.isPlayingNow)

        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (kotlin.math.abs(dx) > 8 || kotlin.math.abs(dy) > 8) moved = true
                    params.x = startX + dx
                    params.y = startY + dy
                    windowManager.updateViewLayout(view, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        showFullPanel()
                    } else {
                        prefs.panelX = params.x
                        prefs.panelY = params.y
                    }
                    true
                }
                else -> false
            }
        }

        windowManager.addView(view, params)
    }

    fun applyPanelAlpha() {
        val v = panelView ?: return
        val root = v.findViewById<View>(R.id.floatingRoot)
        val alphaInt = (prefs.panelAlphaPercent * 255 / 100).coerceIn(75, 255)
        val bg = GradientDrawable().apply {
            cornerRadius = dp(20).toFloat()
            setColor(Color.argb(alphaInt, 15, 23, 42))
            setStroke(dp(1), Color.argb(110, 148, 163, 184))
        }
        root.background = bg
    }

    private fun setupPanelControls(view: View, params: WindowManager.LayoutParams) {
        val header = view.findViewById<View>(R.id.floatHeader)
        val btnPrev = view.findViewById<ImageButton>(R.id.btnFloatPrev)
        val btnPlay = view.findViewById<ImageButton>(R.id.btnFloatPlay)
        val btnNext = view.findViewById<ImageButton>(R.id.btnFloatNext)
        val btnExpand = view.findViewById<ImageButton>(R.id.btnFloatExpand)
        val btnMin = view.findViewById<ImageButton>(R.id.btnFloatMinimize)
        val btnClose = view.findViewById<ImageButton>(R.id.btnFloatClose)
        val resizeHandle = view.findViewById<View>(R.id.floatResizeHandle)

        val tilePrev = view.findViewById<View>(R.id.miniTilePrev)
        val tileNext = view.findViewById<View>(R.id.miniTileNext)

        btnPrev.setOnClickListener { RadioService.prevStation() }
        btnPlay.setOnClickListener { RadioService.playPause() }
        btnNext.setOnClickListener { RadioService.nextStation() }

        tilePrev.setOnClickListener { RadioService.prevStation() }
        tileNext.setOnClickListener { RadioService.nextStation() }

        btnExpand.setOnClickListener {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            startActivity(intent)
            stopSelf()
        }

        btnMin.setOnClickListener { showBubble() }
        btnClose.setOnClickListener { stopSelf() }

        // Long-press header to lock/unlock position & size
        header.setOnLongClickListener {
            prefs.panelLocked = !prefs.panelLocked
            val msg = if (prefs.panelLocked) "Панель зафиксирована" else "Панель разблокирована"
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            refreshUi()
            true
        }

        // Dragging panel via header
        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        header.setOnTouchListener { v, event ->
            if (prefs.panelLocked) return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    params.x = startX + dx
                    params.y = startY + dy
                    windowManager.updateViewLayout(view, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    prefs.panelX = params.x
                    prefs.panelY = params.y
                    v.performClick()
                    false
                }
                else -> false
            }
        }

        // Resizing panel via bottom-right handle
        var startW = 0
        var startH = 0
        var rTouchX = 0f
        var rTouchY = 0f
        resizeHandle.setOnTouchListener { _, event ->
            if (prefs.panelLocked) {
                if (event.action == MotionEvent.ACTION_DOWN) {
                    Toast.makeText(this, "Панель зафиксирована (удерживайте верх для разблокировки)", Toast.LENGTH_SHORT).show()
                }
                return@setOnTouchListener true
            }
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startW = params.width
                    startH = params.height
                    rTouchX = event.rawX
                    rTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val minW = dp(170)
                    val maxW = dp(420)
                    val minH = dp(280)
                    val maxH = dp(640)
                    params.width = (startW + (event.rawX - rTouchX).toInt()).coerceIn(minW, maxW)
                    params.height = (startH + (event.rawY - rTouchY).toInt()).coerceIn(minH, maxH)
                    windowManager.updateViewLayout(view, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val density = resources.displayMetrics.density
                    prefs.panelWidthDp = (params.width / density).toInt()
                    prefs.panelHeightDp = (params.height / density).toInt()
                    true
                }
                else -> false
            }
        }
    }

    private fun refreshUi() {
        val stations = RadioService.currentStations.ifEmpty { StationRepository.loadStations(this) }
        if (stations.isEmpty()) return
        val idx = RadioService.currentStationIndex.coerceIn(0, stations.lastIndex)
        val playing = RadioService.isPlayingNow

        if (isMinimized) {
            bubbleView?.findViewById<AzWaveView>(R.id.bubbleWave)?.setAnimating(playing)
            return
        }

        val view = panelView ?: return
        val cur = stations[idx]
        val prev = stations[(idx - 1 + stations.size) % stations.size]
        val next = stations[(idx + 1) % stations.size]

        val tvName = view.findViewById<TextView>(R.id.tvFloatStationName)
        tvName.text = if (prefs.panelLocked) "🔒 ${cur.name}" else cur.name

        updateClockAndWeather()

        val btnPlay = view.findViewById<ImageButton>(R.id.btnFloatPlay)
        btnPlay.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)

        // Main cover inside floating panel
        val coverBox = view.findViewById<View>(R.id.floatCoverBox)
        val ivLogo = view.findViewById<ImageView>(R.id.ivFloatCoverLogo)
        val tvMark = view.findViewById<TextView>(R.id.tvFloatCoverMark)
        val tvFm = view.findViewById<TextView>(R.id.tvFloatCoverFm)
        val tvOnline = view.findViewById<TextView>(R.id.tvFloatCoverOnline)

        val coverBg = GradientDrawable().apply {
            cornerRadius = dp(16).toFloat()
            setColor(cur.accentColorInt())
        }
        coverBox.background = coverBg

        tvOnline.text = if (playing) "ONLINE" else "PAUSED"
        tvOnline.setTextColor(if (playing) Color.parseColor("#76FF03") else Color.parseColor("#94A3B8"))

        ivLogo.tag = cur.id
        ivLogo.visibility = View.GONE
        tvMark.visibility = View.VISIBLE
        tvMark.text = cur.displayMark()
        tvFm.visibility = if (cur.isFrequencyMark()) View.VISIBLE else View.GONE

        LogoLoader.load(this, cur) { bmp ->
            if (ivLogo.tag == cur.id && bmp != null) {
                ivLogo.setImageBitmap(bmp)
                ivLogo.visibility = View.VISIBLE
                tvMark.visibility = View.GONE
                tvFm.visibility = View.GONE
            }
        }

        // 3-station mini-carousel
        bindMiniTile(view.findViewById(R.id.miniTilePrev), prev, false)
        bindMiniTile(view.findViewById(R.id.miniTileCur), cur, true)
        bindMiniTile(view.findViewById(R.id.miniTileNext), next, false)
    }


    private fun updateClockAndWeather() {
        val view = panelView ?: return
        val tvCityDate = view.findViewById<TextView>(R.id.tvFloatCityDate)
        val tvClock = view.findViewById<TextView>(R.id.tvFloatClock)
        val tvWeather = view.findViewById<TextView>(R.id.tvFloatWeather)

        tvCityDate.text = WeatherHelper.formatCityDate(this)
        tvClock.text = WeatherHelper.formatTime()

        if (prefs.weatherEnabled) {
            WeatherHelper.fetchWeather(this) { info ->
                if (info != null) {
                    tvWeather.text = info.shortLine(prefs.languageCode)
                    tvWeather.visibility = View.VISIBLE
                } else {
                    tvWeather.visibility = View.GONE
                }
            }
        } else {
            tvWeather.visibility = View.GONE
        }
    }

    private fun bindMiniTile(tile: View, station: Station, isCurrent: Boolean) {
        val tv = tile.findViewById<TextView>(R.id.tvMiniTileMark)
        val bg = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            setColor(station.accentColorInt())
            if (isCurrent) {
                setStroke(dp(2), Color.WHITE)
            }
        }
        tile.background = bg
        tile.alpha = if (isCurrent) 1.0f else 0.7f
        tv.text = station.displayMark()
    }

    private fun removePanel() {
        panelView?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
        }
        panelView = null
        panelParams = null
    }

    private fun removeBubble() {
        bubbleView?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
        }
        bubbleView = null
        bubbleParams = null
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        clockHandler.removeCallbacks(clockRunnable)
        RadioService.removeStateListener(stateListener)
        removePanel()
        removeBubble()
        super.onDestroy()
    }
}
