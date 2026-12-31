package com.myjarvis.assistant.overlay

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.myjarvis.assistant.R
import com.myjarvis.assistant.core.AppConstants
import com.myjarvis.assistant.core.AppSettings
import com.myjarvis.assistant.core.OverlayStyle
import com.myjarvis.assistant.core.SafeLogger
import com.myjarvis.assistant.core.ServiceLocator
import com.myjarvis.assistant.voice.VoiceSessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Upgraded draggable overlay supporting:
 * - Circular Floating Companion (shows selected companion / custom image + live RMS glow ring)
 * - Minimal Pill
 * - Single-tap Listen/Stop
 * - Long-press / expand quick menu (Read Screen, Live Eye, Banking Pause, Kill Switch)
 * - Velocity-aware damped spring snap-to-edge physics
 * - Auto-hide before opening Android Settings so tapjacking protection never blocks the user.
 */
class FloatingPillService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var windowManager: WindowManager? = null
    private var rootContainer: LinearLayout? = null
    private var companionView: ImageView? = null
    private var pillRow: LinearLayout? = null
    private var menuRow: LinearLayout? = null
    private var listenBtn: ImageButton? = null
    private var readBtn: ImageButton? = null
    private var killBtn: ImageButton? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var snapAnimator: ValueAnimator? = null
    private var isTemporarilyHidden = false
    private var isMenuExpanded = false

    private val idleFadeRunnable = Runnable {
        val s = ServiceLocator.settingsRepository.current
        if (s.pillAutoFade && !isMenuExpanded &&
            ServiceLocator.assistantController.sessionState.value == VoiceSessionState.IDLE
        ) {
            rootContainer?.animate()?.alpha(0.42f)?.setDuration(260L)?.start()
        }
    }

    override fun onCreate() {
        super.onCreate()
        ServiceLocator.init(applicationContext)
        windowManager = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            AppConstants.ACTION_HIDE_PILL_FOR_SETTINGS -> {
                isTemporarilyHidden = true
                removeOverlayView()
                return START_NOT_STICKY
            }
            AppConstants.ACTION_SHOW_PILL -> {
                isTemporarilyHidden = false
            }
            AppConstants.ACTION_BANKING_PAUSE -> {
                ServiceLocator.assistantController.bankingModePause()
                removeOverlayView()
                stopSelf()
                return START_NOT_STICKY
            }
            AppConstants.ACTION_KILL_ALL -> {
                ServiceLocator.assistantController.killAll()
                ServiceLocator.settingsRepository.update { it.copy(floatingPillEnabled = false) }
                removeOverlayView()
                stopSelf()
                return START_NOT_STICKY
            }
        }

        if (!Settings.canDrawOverlays(this)) {
            SafeLogger.w("Overlay", "Overlay permission missing; stopping overlay service")
            stopSelf()
            return START_NOT_STICKY
        }

        if (!isTemporarilyHidden && rootContainer == null) {
            createAndAttachOverlay()
            observeLiveState()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        snapAnimator?.cancel()
        mainHandler.removeCallbacks(idleFadeRunnable)
        removeOverlayView()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createAndAttachOverlay() {
        val wm = windowManager ?: return
        val settings = ServiceLocator.settingsRepository.current

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }

        // Circular Floating Companion button
        val companion = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Tap to Listen/Stop, long-press for quick menu"
            elevation = dp(12f)
            setOnClickListener {
                wakeAlpha()
                performHapticIfEnabled(root)
                ServiceLocator.assistantController.toggleSession()
            }
            setOnLongClickListener {
                wakeAlpha()
                performHapticIfEnabled(root)
                isMenuExpanded = !isMenuExpanded
                menuRow?.visibility = if (isMenuExpanded) View.VISIBLE else View.GONE
                true
            }
        }

        // Minimal Pill row
        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            elevation = dp(10f)
        }
        val micButton = createIconButton(R.drawable.ic_mic_notification, "Listen or Stop") {
            wakeAlpha()
            performHapticIfEnabled(root)
            ServiceLocator.assistantController.toggleSession()
        }
        val readScreenButton = createIconButton(android.R.drawable.ic_menu_view, "Read Screen") {
            wakeAlpha()
            performHapticIfEnabled(root)
            ServiceLocator.assistantController.triggerManualReadScreen()
        }
        val killSwitchButton = createIconButton(android.R.drawable.ic_menu_close_clear_cancel, "Kill Switch") {
            performHapticIfEnabled(root)
            ServiceLocator.assistantController.killAll()
            ServiceLocator.settingsRepository.update { it.copy(floatingPillEnabled = false) }
            removeOverlayView()
            stopSelf()
        }
        pill.addView(micButton)
        pill.addView(readScreenButton)
        pill.addView(killSwitchButton)
        pill.setOnLongClickListener {
            isMenuExpanded = !isMenuExpanded
            menuRow?.visibility = if (isMenuExpanded) View.VISIBLE else View.GONE
            true
        }

        // Expandable quick menu (Read Screen, Live Eye, Banking Pause, Kill Switch)
        val menu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            elevation = dp(12f)
            setPadding(dp(10f).toInt(), dp(8f).toInt(), dp(10f).toInt(), dp(8f).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16f)
                setColor(Color.argb(242, 10, 14, 26))
                setStroke(dp(1.2f).toInt(), settings.accentHex.toInt())
            }
        }
        menu.addView(createMenuRow("Read Screen") {
            isMenuExpanded = false
            menu.visibility = View.GONE
            ServiceLocator.assistantController.triggerManualReadScreen()
        })
        menu.addView(createMenuRow("Toggle Live Eye") {
            isMenuExpanded = false
            menu.visibility = View.GONE
            ServiceLocator.assistantController.toggleLiveEye()
        })
        menu.addView(createMenuRow("Banking Pause") {
            isMenuExpanded = false
            menu.visibility = View.GONE
            ServiceLocator.assistantController.bankingModePause()
            removeOverlayView()
            stopSelf()
        })
        menu.addView(createMenuRow("Kill Switch", Color.parseColor("#FB7185")) {
            isMenuExpanded = false
            menu.visibility = View.GONE
            ServiceLocator.assistantController.killAll()
            ServiceLocator.settingsRepository.update { it.copy(floatingPillEnabled = false) }
            removeOverlayView()
            stopSelf()
        })

        root.addView(companion)
        root.addView(pill)
        root.addView(menu, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6f).toInt() })

        val metrics = resources.displayMetrics
        val margin = dp(10f).toInt()
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = metrics.widthPixels - dp(96f).toInt() - margin
            y = (metrics.heightPixels * 0.34f).toInt()
        }

        rootContainer = root
        companionView = companion
        pillRow = pill
        menuRow = menu
        listenBtn = micButton
        readBtn = readScreenButton
        killBtn = killSwitchButton
        layoutParams = params

        attachDragPhysics(root, params, listOf(companion, pill, micButton, readScreenButton, killSwitchButton))
        applyAppearance(settings, ServiceLocator.assistantController.sessionState.value, 0f)

        try {
            wm.addView(root, params)
            scheduleIdleFade()
        } catch (t: Throwable) {
            SafeLogger.e("Overlay", "Failed to add overlay view: ${t.javaClass.simpleName}")
            rootContainer = null
            stopSelf()
        }
    }

    private fun observeLiveState() {
        scope.launch {
            combine(
                ServiceLocator.settingsRepository.settings,
                ServiceLocator.assistantController.sessionState,
                ServiceLocator.assistantController.audioLevel
            ) { settings, voiceState, rms -> Triple(settings, voiceState, rms) }
                .collect { (settings, voiceState, rms) ->
                    if (!settings.floatingPillEnabled) {
                        removeOverlayView()
                        stopSelf()
                        return@collect
                    }
                    if (!isTemporarilyHidden) {
                        applyAppearance(settings, voiceState, rms)
                        if (voiceState != VoiceSessionState.IDLE) {
                            wakeAlpha()
                        } else {
                            scheduleIdleFade()
                        }
                    }
                }
        }
    }

    private fun applyAppearance(settings: AppSettings, state: VoiceSessionState, rms: Float) {
        val root = rootContainer ?: return
        val scale = settings.pillSize.coerceIn(0.75f, 1.35f)
        val accentColor = when (state) {
            VoiceSessionState.SPEAKING -> Color.parseColor("#34D399")
            VoiceSessionState.THINKING, VoiceSessionState.CONNECTING -> Color.parseColor("#FBBF24")
            VoiceSessionState.ERROR -> Color.parseColor("#FB7185")
            else -> settings.accentHex.toInt()
        }

        root.alpha = if (isMenuExpanded) 1.0f else settings.pillOpacity.coerceIn(0.35f, 1.0f)

        if (settings.overlayStyle == OverlayStyle.CIRCULAR_COMPANION) {
            companionView?.visibility = View.VISIBLE
            pillRow?.visibility = View.GONE
            val sizePx = dp(64f * scale).toInt()
            companionView?.layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
            val bmp = CompanionBitmapRenderer.renderCircular(
                sizePx = sizePx,
                style = settings.companionStyle,
                accentColor = accentColor,
                rms = rms,
                customPath = settings.customCompanionPath
            )
            companionView?.setImageBitmap(bmp)
        } else {
            companionView?.visibility = View.GONE
            pillRow?.visibility = View.VISIBLE
            val pill = pillRow ?: return
            val btnPx = dp(42f * scale).toInt()
            val padH = dp(6f * scale).toInt()
            val padV = dp(4f * scale).toInt()
            pill.setPadding(padH, padV, padH, padV)
            pill.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(999f)
                setColor(Color.argb(232, 9, 13, 24))
                setStroke(dp(1.5f).toInt(), accentColor)
            }
            listOf(listenBtn, readBtn, killBtn).forEach { btn ->
                btn?.layoutParams = LinearLayout.LayoutParams(btnPx, btnPx).apply {
                    marginStart = dp(2f * scale).toInt()
                    marginEnd = dp(2f * scale).toInt()
                }
            }
            listenBtn?.setColorFilter(if (state == VoiceSessionState.IDLE) Color.WHITE else accentColor)
            readBtn?.visibility = if (settings.pillShowReadScreen) View.VISIBLE else View.GONE
            readBtn?.setColorFilter(Color.parseColor("#E2E8F0"))
            killBtn?.visibility = if (settings.pillShowKillSwitch) View.VISIBLE else View.GONE
            killBtn?.setColorFilter(Color.parseColor("#FB7185"))
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDragPhysics(
        root: LinearLayout,
        params: WindowManager.LayoutParams,
        touchTargets: List<View>
    ) {
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        val dragListener = object : View.OnTouchListener {
            private var startRawX = 0f
            private var startRawY = 0f
            private var startX = 0
            private var startY = 0
            private var isDragging = false
            private var velocityTracker: VelocityTracker? = null

            override fun onTouch(v: View, event: MotionEvent): Boolean {
                val wm = windowManager ?: return false
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        snapAnimator?.cancel()
                        wakeAlpha()
                        startRawX = event.rawX
                        startRawY = event.rawY
                        startX = params.x
                        startY = params.y
                        isDragging = false
                        velocityTracker?.recycle()
                        velocityTracker = VelocityTracker.obtain().apply { addMovement(event) }
                        return false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        velocityTracker?.addMovement(event)
                        val dx = event.rawX - startRawX
                        val dy = event.rawY - startRawY
                        if (!isDragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                            isDragging = true
                        }
                        if (isDragging) {
                            val metrics = resources.displayMetrics
                            val maxX = (metrics.widthPixels - root.width).coerceAtLeast(0)
                            val maxY = (metrics.heightPixels - root.height).coerceAtLeast(0)
                            params.x = (startX + dx.toInt()).coerceIn(0, maxX)
                            params.y = (startY + dy.toInt()).coerceIn(dp(24f).toInt(), maxY)
                            runCatching { wm.updateViewLayout(root, params) }
                            return true
                        }
                        return false
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        velocityTracker?.addMovement(event)
                        velocityTracker?.computeCurrentVelocity(1000)
                        val vx = velocityTracker?.xVelocity ?: 0f
                        velocityTracker?.recycle()
                        velocityTracker = null

                        if (isDragging) {
                            val metrics = resources.displayMetrics
                            val settings = ServiceLocator.settingsRepository.current
                            val targetX = PillPhysics.chooseTargetX(
                                currentX = params.x,
                                velocityX = vx,
                                pillWidth = root.width,
                                screenWidth = metrics.widthPixels,
                                edgeMarginPx = dp(8f).toInt(),
                                snapPreference = settings.pillEdgeSnap
                            )
                            performHapticIfEnabled(root)
                            val animatorScale = runCatching {
                                Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
                            }.getOrDefault(1f)
                            snapAnimator = PillPhysics.animateSpringTo(
                                startX = params.x,
                                targetX = targetX,
                                initialVelocityPxPerSec = vx,
                                reduceMotion = settings.reduceMotion || animatorScale == 0f
                            ) { nextX ->
                                params.x = nextX
                                runCatching {
                                    if (root.isAttachedToWindow) wm.updateViewLayout(root, params)
                                }
                            }
                            scheduleIdleFade()
                            return true
                        }
                        scheduleIdleFade()
                        return false
                    }
                }
                return false
            }
        }
        root.setOnTouchListener(dragListener)
        touchTargets.forEach { child ->
            child.setOnTouchListener { v, event ->
                val handled = dragListener.onTouch(v, event)
                if (handled) true else v.onTouchEvent(event)
            }
        }
    }

    private fun createIconButton(iconRes: Int, desc: String, onClick: () -> Unit): ImageButton {
        return ImageButton(this).apply {
            setImageResource(iconRes)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(38, 255, 255, 255))
            }
            contentDescription = desc
            val pad = dp(9f).toInt()
            setPadding(pad, pad, pad, pad)
            setOnClickListener { onClick() }
        }
    }

    private fun createMenuRow(label: String, textColor: Int = Color.parseColor("#E5ECF4"), onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setPadding(dp(8f).toInt(), dp(7f).toInt(), dp(12f).toInt(), dp(7f).toInt())
            setOnClickListener { onClick() }
        }
    }

    private fun wakeAlpha() {
        mainHandler.removeCallbacks(idleFadeRunnable)
        val opacity = ServiceLocator.settingsRepository.current.pillOpacity.coerceIn(0.35f, 1.0f)
        rootContainer?.animate()?.alpha(opacity)?.setDuration(140L)?.start()
    }

    private fun scheduleIdleFade() {
        mainHandler.removeCallbacks(idleFadeRunnable)
        mainHandler.postDelayed(idleFadeRunnable, 3_800L)
    }

    private fun performHapticIfEnabled(view: View) {
        if (ServiceLocator.settingsRepository.current.hapticFeedbackEnabled) {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    private fun removeOverlayView() {
        val view = rootContainer ?: return
        rootContainer = null
        companionView = null
        pillRow = null
        menuRow = null
        runCatching { windowManager?.removeViewImmediate(view) }
    }

    private fun dp(value: Float): Float {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)
    }
}
