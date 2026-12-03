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
import android.os.SystemClock
import android.provider.Settings
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.LinearSnapHelper
import androidx.recyclerview.widget.RecyclerView

class FloatingPanelService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var prefs: Prefs

    private var panelView: View? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var bubbleView: View? = null
    private var bubbleParams: WindowManager.LayoutParams? = null

    private var carouselRv: RecyclerView? = null
    private var carouselLayoutManager: LinearLayoutManager? = null
    private var carouselAdapter: FloatCarouselAdapter? = null
    private var isSyncingCarousel = false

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

    private fun setupCarousel(view: View) {
        val rv = view.findViewById<RecyclerView>(R.id.rvFloatCarousel)
        val stations = RadioService.currentStations.ifEmpty { StationRepository.loadStations(this) }
        val lm = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        val adapter = FloatCarouselAdapter(stations, RadioService.currentStationIndex) { clickedIdx ->
            centerCarouselOn(clickedIdx, smooth = true)
            RadioService.selectStation(clickedIdx)
        }

        rv.layoutManager = lm
        rv.adapter = adapter
        rv.overScrollMode = View.OVER_SCROLL_NEVER

        val snapHelper = LinearSnapHelper()
        snapHelper.attachToRecyclerView(rv)

        var lastRvWidth = 0
        val updateSidePadding = {
            val w = rv.width
            if (w > 0 && w != lastRvWidth) {
                lastRvWidth = w
                val slotW = ((w - dp(8)) / 3).coerceAtLeast(dp(44))
                val sidePad = ((w - slotW) / 2).coerceAtLeast(0)
                rv.setPadding(sidePad, 0, sidePad, 0)
                adapter.slotWidthPx = slotW
                adapter.notifyDataSetChanged()
                centerCarouselOn(RadioService.currentStationIndex, smooth = false)
            }
        }

        rv.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            updateSidePadding()
        }

        rv.setOnTouchListener { v, _ ->
            v.parent?.requestDisallowInterceptTouchEvent(true)
            false
        }

        rv.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (isSyncingCarousel) return
                if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    val snapped = snapHelper.findSnapView(lm)
                    if (snapped != null) {
                        val pos = lm.getPosition(snapped)
                        if (pos in adapter.stations.indices && pos != RadioService.currentStationIndex) {
                            RadioService.selectStation(pos)
                        }
                    }
                }
            }
        })

        carouselRv = rv
        carouselLayoutManager = lm
        carouselAdapter = adapter
    }

    private fun centerCarouselOn(index: Int, smooth: Boolean) {
        val rv = carouselRv ?: return
        val lm = carouselLayoutManager ?: return
        val adapter = carouselAdapter ?: return
        if (index !in adapter.stations.indices) return

        adapter.activeIndex = index
        rv.post {
            val w = rv.width
            if (w <= 0) return@post
            val slotW = adapter.slotWidthPx.takeIf { it > 0 } ?: ((w - dp(8)) / 3).coerceAtLeast(dp(44))
            val offset = ((w - slotW) / 2).coerceAtLeast(0)
            isSyncingCarousel = true
            if (smooth) {
                rv.smoothScrollToPosition(index)
            } else {
                lm.scrollToPositionWithOffset(index, offset)
            }
            rv.postDelayed({ isSyncingCarousel = false }, 220L)
        }
    }

    private fun setupPanelControls(view: View, params: WindowManager.LayoutParams) {
        val root = view.findViewById<View>(R.id.floatingRoot)
        val btnPrev = view.findViewById<ImageButton>(R.id.btnFloatPrev)
        val btnPlay = view.findViewById<ImageButton>(R.id.btnFloatPlay)
        val btnNext = view.findViewById<ImageButton>(R.id.btnFloatNext)
        val btnExpand = view.findViewById<ImageButton>(R.id.btnFloatExpand)
        val btnMin = view.findViewById<ImageButton>(R.id.btnFloatMinimize)
        val btnClose = view.findViewById<ImageButton>(R.id.btnFloatClose)
        val resizeHandle = view.findViewById<View>(R.id.floatResizeHandle)

        setupCarousel(view)

        btnPrev.setOnClickListener { RadioService.prevStation() }
        btnPlay.setOnClickListener { RadioService.playPause() }
        btnNext.setOnClickListener { RadioService.nextStation() }

        btnExpand.setOnClickListener {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            startActivity(intent)
            stopSelf()
        }

        btnMin.setOnClickListener { showBubble() }
        btnClose.setOnClickListener { stopSelf() }

        // Double-tap to toggle lock; press & drag on panel body/header to move freely
        // until locked by double-tap (which immediately stops moving).
        val doubleTapTimeout = ViewConfiguration.getDoubleTapTimeout().toLong().coerceIn(180L, 350L)
        var lastTapTime = 0L
        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        var dragging = false
        var lockEngagedMidGesture = false

        root.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val now = SystemClock.uptimeMillis()
                    if (now - lastTapTime <= doubleTapTimeout) {
                        lastTapTime = 0L
                        prefs.panelLocked = !prefs.panelLocked
                        lockEngagedMidGesture = prefs.panelLocked
                        dragging = false
                        val msg = if (prefs.panelLocked) "Панель зафиксирована (двойной тап для снятия)" else "Панель разблокирована"
                        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                        refreshUi()
                        return@setOnTouchListener true
                    }
                    lastTapTime = now
                    lockEngagedMidGesture = false
                    startX = params.x
                    startY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    dragging = false
                    !prefs.panelLocked
                }
                MotionEvent.ACTION_MOVE -> {
                    if (prefs.panelLocked || lockEngagedMidGesture) return@setOnTouchListener false
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (!dragging && (kotlin.math.abs(dx) > 6 || kotlin.math.abs(dy) > 6)) {
                        dragging = true
                    }
                    if (dragging) {
                        params.x = startX + dx
                        params.y = startY + dy
                        windowManager.updateViewLayout(view, params)
                    }
                    dragging
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragging) {
                        prefs.panelX = params.x
                        prefs.panelY = params.y
                        dragging = false
                        true
                    } else {
                        false
                    }
                }
                else -> false
            }
        }

        // Responsive resizing via bottom-right handle
        var startW = 0
        var startH = 0
        var rTouchX = 0f
        var rTouchY = 0f
        var pendingW = 0
        var pendingH = 0
        var resizeScheduled = false
        val resizeFlushRunnable = Runnable {
            resizeScheduled = false
            val curParams = panelParams ?: return@Runnable
            val curView = panelView ?: return@Runnable
            curParams.width = pendingW
            curParams.height = pendingH
            try {
                windowManager.updateViewLayout(curView, curParams)
            } catch (_: Exception) {
            }
        }

        resizeHandle.setOnTouchListener { _, event ->
            if (prefs.panelLocked) {
                if (event.action == MotionEvent.ACTION_DOWN) {
                    Toast.makeText(this, "Панель зафиксирована (двойной тап для разблокировки)", Toast.LENGTH_SHORT).show()
                }
                return@setOnTouchListener true
            }
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startW = params.width.takeIf { it > 0 } ?: dp(prefs.panelWidthDp)
                    startH = params.height.takeIf { it > 0 } ?: dp(prefs.panelHeightDp)
                    pendingW = startW
                    pendingH = startH
                    rTouchX = event.rawX
                    rTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val minW = dp(165)
                    val maxW = dp(460)
                    val minH = dp(270)
                    val maxH = dp(700)
                    pendingW = (startW + ((event.rawX - rTouchX) * 1.35f).toInt()).coerceIn(minW, maxW)
                    pendingH = (startH + ((event.rawY - rTouchY) * 1.35f).toInt()).coerceIn(minH, maxH)
                    if (!resizeScheduled) {
                        resizeScheduled = true
                        clockHandler.post(resizeFlushRunnable)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    clockHandler.removeCallbacks(resizeFlushRunnable)
                    resizeScheduled = false
                    params.width = pendingW
                    params.height = pendingH
                    windowManager.updateViewLayout(view, params)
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

        val tvName = view.findViewById<TextView>(R.id.tvFloatStationName)
        tvName.text = if (prefs.panelLocked) "🔒 ${cur.name}" else cur.name

        updateClockAndWeather()

        val btnPlay = view.findViewById<ImageButton>(R.id.btnFloatPlay)
        btnPlay.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)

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

        carouselAdapter?.updateStations(stations, idx)
        centerCarouselOn(idx, smooth = false)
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

    private class FloatCarouselAdapter(
        var stations: List<Station>,
        var activeIndex: Int,
        private val onSelect: (Int) -> Unit
    ) : RecyclerView.Adapter<FloatCarouselAdapter.VH>() {

        var slotWidthPx: Int = 0

        fun updateStations(newList: List<Station>, newActive: Int) {
            stations = newList
            activeIndex = newActive
            notifyDataSetChanged()
        }

        class VH(val tile: View, val tv: TextView) : RecyclerView.ViewHolder(tile)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_mini_tile, parent, false)
            return VH(v, v.findViewById(R.id.tvMiniTileMark))
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            if (slotWidthPx > 0) {
                val lp = holder.tile.layoutParams
                if (lp.width != slotWidthPx) {
                    lp.width = slotWidthPx
                    holder.tile.layoutParams = lp
                }
            }
            val st = stations[position]
            val isCurrent = position == activeIndex
            val density = holder.tile.resources.displayMetrics.density
            val bg = GradientDrawable().apply {
                cornerRadius = 10f * density
                setColor(st.accentColorInt())
                if (isCurrent) {
                    setStroke((2f * density).toInt(), Color.WHITE)
                }
            }
            holder.tile.background = bg
            holder.tile.alpha = if (isCurrent) 1.0f else 0.72f
            holder.tv.text = st.displayMark()
            holder.tile.setOnClickListener {
                val p = holder.bindingAdapterPosition
                if (p != RecyclerView.NO_POSITION) onSelect(p)
            }
        }

        override fun getItemCount(): Int = stations.size
    }

    private fun removePanel() {
        panelView?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
        }
        panelView = null
        panelParams = null
        carouselRv = null
        carouselLayoutManager = null
        carouselAdapter = null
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
