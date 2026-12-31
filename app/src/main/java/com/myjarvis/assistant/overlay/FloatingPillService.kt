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
import com.myjarvis.assistant.R
import com.myjarvis.assistant.core.AppConstants
import com.myjarvis.assistant.core.AppSettings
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
 * Draggable manual-trigger floating pill overlay using WindowManager + velocity-aware spring physics.
 * Auto-hides before opening Android Settings so tapjacking protection never blocks the user.
 */
class FloatingPillService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var windowManager: WindowManager? = null
    private var pillContainer: LinearLayout? = null
    private var listenBtn: ImageButton? = null
    private var readBtn: ImageButton? = null
    private var killBtn: ImageButton? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var snapAnimator: ValueAnimator? = null
    private var isTemporarilyHidden = false

    private val idleFadeRunnable = Runnable {
        val s = ServiceLocator.settingsRepository.current
        if (s.pillAutoFade && ServiceLocator.assistantController.sessionState.value == VoiceSessionState.IDLE) {
            pillContainer?.animate()?.alpha(0.38f)?.setDuration(280L)?.start()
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
            AppConstants.ACTION_KILL_ALL -> {
                ServiceLocator.assistantController.killAll()
                ServiceLocator.settingsRepository.update { it.copy(floatingPillEnabled = false) }
                removeOverlayView()
                stopSelf()
                return START_NOT_STICKY
            }
        }

        if (!Settings.canDrawOverlays(this)) {
            SafeLogger.w("Pill", "Overlay permission missing; stopping pill service")
            stopSelf()
            return START_NOT_STICKY
        }

        if (!isTemporarilyHidden && pillContainer == null) {
            createAndAttachPill()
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

    private fun createAndAttachPill() {
        val wm = windowManager ?: return
        val settings = ServiceLocator.settingsRepository.current

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            elevation = dp(10f)
        }

        val micButton = createActionButton(R.drawable.ic_mic_notification, "Listen or Stop") {
            wakeAlpha()
            performHapticIfEnabled(container)
            ServiceLocator.assistantController.toggleSession()
        }
        val readScreenButton = createActionButton(android.R.drawable.ic_menu_view, "Read Screen") {
            wakeAlpha()
            performHapticIfEnabled(container)
            ServiceLocator.assistantController.triggerManualReadScreen()
        }
        val killSwitchButton = createActionButton(android.R.drawable.ic_menu_close_clear_cancel, "Kill Switch") {
            performHapticIfEnabled(container)
            ServiceLocator.assistantController.killAll()
            ServiceLocator.settingsRepository.update { it.copy(floatingPillEnabled = false) }
            removeOverlayView()
            stopSelf()
        }

        container.addView(micButton)
        container.addView(readScreenButton)
        container.addView(killSwitchButton)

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
            x = metrics.widthPixels - dp(156f).toInt() - margin
            y = (metrics.heightPixels * 0.35f).toInt()
        }

        listenBtn = micButton
        readBtn = readScreenButton
        killBtn = killSwitchButton
        pillContainer = container
        layoutParams = params

        attachDragPhysics(container, params)
        applyAppearance(settings, ServiceLocator.assistantController.sessionState.value)

        try {
            wm.addView(container, params)
            scheduleIdleFade()
        } catch (t: Throwable) {
            SafeLogger.e("Pill", "Failed to add overlay view: ${t.javaClass.simpleName}")
            pillContainer = null
            stopSelf()
        }
    }

    private fun observeLiveState() {
        scope.launch {
            combine(
                ServiceLocator.settingsRepository.settings,
                ServiceLocator.assistantController.sessionState
            ) { settings, voiceState -> settings to voiceState }
                .collect { (settings, voiceState) ->
                    if (!settings.floatingPillEnabled) {
                        removeOverlayView()
                        stopSelf()
                        return@collect
                    }
                    if (!isTemporarilyHidden) {
                        applyAppearance(settings, voiceState)
                        if (voiceState != VoiceSessionState.IDLE) {
                            wakeAlpha()
                        } else {
                            scheduleIdleFade()
                        }
                    }
                }
        }
    }

    private fun applyAppearance(settings: AppSettings, state: VoiceSessionState) {
        val container = pillContainer ?: return
        val scale = settings.pillSize.coerceIn(0.75f, 1.35f)
        val btnPx = dp(42f * scale).toInt()
        val padH = dp(6f * scale).toInt()
        val padV = dp(4f * scale).toInt()
        container.setPadding(padH, padV, padH, padV)

        val accentColor = settings.accentHex.toInt()
        val bgColor = when (state) {
            VoiceSessionState.LISTENING -> Color.argb(235, 16, 44, 62)
            VoiceSessionState.SPEAKING -> Color.argb(240, 14, 58, 52)
            VoiceSessionState.THINKING, VoiceSessionState.CONNECTING -> Color.argb(235, 42, 34, 66)
            VoiceSessionState.ERROR -> Color.argb(235, 82, 24, 30)
            VoiceSessionState.IDLE -> Color.argb(225, 16, 23, 38)
        }
        container.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(999f)
            setColor(bgColor)
            setStroke(dp(1.5f).toInt(), accentColor)
        }
        container.alpha = settings.pillOpacity.coerceIn(0.35f, 1.0f)

        listOf(listenBtn, readBtn, killBtn).forEach { btn ->
            btn?.layoutParams = LinearLayout.LayoutParams(btnPx, btnPx).apply {
                marginStart = dp(2f * scale).toInt()
                marginEnd = dp(2f * scale).toInt()
            }
        }

        listenBtn?.setColorFilter(
            if (state == VoiceSessionState.IDLE) Color.WHITE else accentColor
        )
        readBtn?.visibility = if (settings.pillShowReadScreen) View.VISIBLE else View.GONE
        readBtn?.setColorFilter(Color.parseColor("#E2E8F0"))
        killBtn?.visibility = if (settings.pillShowKillSwitch) View.VISIBLE else View.GONE
        killBtn?.setColorFilter(Color.parseColor("#FB7185"))
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDragPhysics(container: LinearLayout, params: WindowManager.LayoutParams) {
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
                            val maxX = (metrics.widthPixels - container.width).coerceAtLeast(0)
                            val maxY = (metrics.heightPixels - container.height).coerceAtLeast(0)
                            params.x = (startX + dx.toInt()).coerceIn(0, maxX)
                            params.y = (startY + dy.toInt()).coerceIn(dp(24f).toInt(), maxY)
                            runCatching { wm.updateViewLayout(container, params) }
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
                                pillWidth = container.width,
                                screenWidth = metrics.widthPixels,
                                edgeMarginPx = dp(8f).toInt(),
                                snapPreference = settings.pillEdgeSnap
                            )
                            performHapticIfEnabled(container)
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
                                    if (container.isAttachedToWindow) {
                                        wm.updateViewLayout(container, params)
                                    }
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
        container.setOnTouchListener(dragListener)
        listOf(listenBtn, readBtn, killBtn).forEach { child ->
            child?.setOnTouchListener { v, event ->
                val handled = dragListener.onTouch(v, event)
                if (handled) true else v.onTouchEvent(event)
            }
        }
    }

    private fun createActionButton(
        iconRes: Int,
        desc: String,
        onClick: () -> Unit
    ): ImageButton {
        return ImageButton(this).apply {
            setImageResource(iconRes)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(40, 255, 255, 255))
            }
            contentDescription = desc
            val pad = dp(9f).toInt()
            setPadding(pad, pad, pad, pad)
            setOnClickListener { onClick() }
        }
    }

    private fun wakeAlpha() {
        mainHandler.removeCallbacks(idleFadeRunnable)
        val opacity = ServiceLocator.settingsRepository.current.pillOpacity.coerceIn(0.35f, 1.0f)
        pillContainer?.animate()?.alpha(opacity)?.setDuration(150L)?.start()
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
        val view = pillContainer ?: return
        pillContainer = null
        runCatching { windowManager?.removeViewImmediate(view) }
    }

    private fun dp(value: Float): Float {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)
    }
}
