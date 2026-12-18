package com.example.player

import android.annotation.SuppressLint
import android.content.ComponentCallbacks
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.text.TextUtils
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.example.MainActivity
import com.example.data.DsfTrackEntity
import com.example.data.LrcParser
import com.example.data.LyricLine
import kotlin.math.abs

class DesktopLyricsOverlayManager(
    private val context: Context,
) {
    private val windowManager: WindowManager? =
        context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

    private var rootView: LinearLayout? = null
    private var topBarView: LinearLayout? = null
    private var lyricBlockView: LinearLayout? = null
    private var headerTextView: TextView? = null
    private var lockButtonView: TextView? = null
    private var lyricTextView: TextView? = null
    private var translationTextView: TextView? = null
    private var unlockedBackground: GradientDrawable? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var onCloseRequested: (() -> Unit)? = null
    private var onLockRequested: (() -> Unit)? = null
    private var lastRenderedLine: String = ""
    private var lastRenderedTranslation: String = ""
    private var lastRenderedHeader: String = ""
    private var currentLocked: Boolean = false
    private var currentLyricColor: Int = DEFAULT_LYRIC_COLOR
    private var componentCallbacksRegistered: Boolean = false

    private val configCallbacks = object : ComponentCallbacks {
        override fun onConfigurationChanged(newConfig: Configuration) {
            adaptOverlayToCurrentOrientation()
        }

        @Deprecated("Deprecated in Java")
        override fun onLowMemory() = Unit
    }

    fun setOnCloseRequested(listener: () -> Unit) {
        onCloseRequested = listener
    }

    fun setOnLockRequested(listener: () -> Unit) {
        onLockRequested = listener
    }

    fun canDrawOverlays(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(context)
        } else {
            true
        }
    }

    fun update(
        enabled: Boolean,
        locked: Boolean,
        track: DsfTrackEntity?,
        lines: List<LyricLine>,
        isInstrumental: Boolean,
        positionMs: Long,
        lyricColorInt: Int = DEFAULT_LYRIC_COLOR,
    ) {
        if (!enabled || track == null || !canDrawOverlays()) {
            removeOverlay()
            return
        }

        val headerText = "${track.title} · ${track.artist}"
        val (lyricText, translationText) = when {
            isInstrumental -> "纯音乐，请欣赏" to ""
            lines.isNotEmpty() -> {
                val activeIdx = LrcParser.findActiveLineIndex(lines, positionMs)
                val activeLine = if (activeIdx >= 0) lines[activeIdx] else lines.first()
                activeLine.text to activeLine.translation.orEmpty()
            }
            else -> "${track.title} - ${track.artist}" to ""
        }

        ensureOverlayAttached(locked, lyricColorInt)
        if (locked != currentLocked) {
            applyLockState(locked)
        }
        if (lyricColorInt != currentLyricColor) {
            applyLyricColor(lyricColorInt)
        }
        if (headerText != lastRenderedHeader) {
            lastRenderedHeader = headerText
            headerTextView?.text = headerText
        }
        if (lyricText != lastRenderedLine || translationText != lastRenderedTranslation) {
            lastRenderedLine = lyricText
            lastRenderedTranslation = translationText
            lyricTextView?.text = lyricText
            translationTextView?.apply {
                if (translationText.isBlank()) {
                    text = ""
                    visibility = View.GONE
                } else {
                    text = translationText
                    visibility = View.VISIBLE
                }
            }
        }
    }

    private fun applyLyricColor(colorInt: Int) {
        currentLyricColor = colorInt
        lyricTextView?.setTextColor(colorInt)
        translationTextView?.setTextColor(colorInt)
        lockButtonView?.setTextColor(colorInt)
        val borderColor = Color.argb(
            0x78,
            Color.red(colorInt),
            Color.green(colorInt),
            Color.blue(colorInt),
        )
        unlockedBackground?.setStroke(dp(1f), borderColor)
    }

    private fun dp(value: Float): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value,
            context.resources.displayMetrics,
        ).toInt()
    }

    private fun getCurrentScreenSizePx(): Pair<Int, Int> {
        val wm = windowManager
        if (wm != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bounds = runCatching { wm.currentWindowMetrics.bounds }.getOrNull()
                if (bounds != null && bounds.width() > 0 && bounds.height() > 0) {
                    return bounds.width() to bounds.height()
                }
            } else {
                @Suppress("DEPRECATION")
                val metrics = DisplayMetrics()
                @Suppress("DEPRECATION")
                val ok = runCatching { wm.defaultDisplay?.getRealMetrics(metrics) }.isSuccess
                if (ok && metrics.widthPixels > 0 && metrics.heightPixels > 0) {
                    return metrics.widthPixels to metrics.heightPixels
                }
            }
        }
        val dm = context.resources.displayMetrics
        return dm.widthPixels.coerceAtLeast(dp(320f)) to dm.heightPixels.coerceAtLeast(dp(480f))
    }

    private fun computeAdaptiveWidthPx(screenW: Int, screenH: Int): Int {
        val isLandscape = screenW > screenH
        return if (isLandscape) {
            (screenW * 0.68f).toInt().coerceIn(dp(280f), dp(580f))
        } else {
            (screenW * 0.90f).toInt().coerceAtLeast(dp(240f))
        }
    }

    private fun clampLayoutParamsToScreen(lp: WindowManager.LayoutParams) {
        val (screenW, screenH) = getCurrentScreenSizePx()
        val targetW = computeAdaptiveWidthPx(screenW, screenH)
        lp.width = targetW
        val maxAbsX = ((screenW - targetW) / 2).coerceAtLeast(0)
        lp.x = lp.x.coerceIn(-maxAbsX, maxAbsX)
        val maxY = (screenH - dp(128f)).coerceAtLeast(0)
        lp.y = lp.y.coerceIn(0, maxY)
    }

    private fun adaptOverlayToCurrentOrientation() {
        val view = rootView ?: return
        val lp = layoutParams ?: return
        clampLayoutParamsToScreen(lp)
        runCatching { windowManager?.updateViewLayout(view, lp) }
    }

    private fun applyLockState(locked: Boolean) {
        currentLocked = locked
        val container = rootView ?: return
        val topRow = topBarView
        val blockView = lyricBlockView
        val lyricView = lyricTextView
        val transView = translationTextView
        val lp = layoutParams ?: return

        if (locked) {
            topRow?.visibility = View.GONE
            container.background = null
            container.elevation = 0f
            container.setPadding(dp(12f), dp(4f), dp(12f), dp(4f))
            blockView?.setPadding(0, 0, 0, 0)
            // 外语原文与中文译文保持完全一致字号与阴影，作为一个整体呈现
            listOfNotNull(lyricView, transView).forEach { tv ->
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                tv.setShadowLayer(8f, 0f, 2f, Color.parseColor("#E6000000"))
            }
            lp.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        } else {
            topRow?.visibility = View.VISIBLE
            container.background = unlockedBackground
            container.elevation = dp(8f).toFloat()
            container.setPadding(dp(14f), dp(8f), dp(10f), dp(10f))
            blockView?.setPadding(0, dp(3f), 0, 0)
            listOfNotNull(lyricView, transView).forEach { tv ->
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                tv.setShadowLayer(4f, 0f, 1.5f, Color.parseColor("#AA000000"))
            }
            lp.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        }

        clampLayoutParamsToScreen(lp)
        runCatching { windowManager?.updateViewLayout(container, lp) }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun ensureOverlayAttached(initialLocked: Boolean, initialColorInt: Int) {
        if (rootView != null || windowManager == null) return
        val dm = context.resources.displayMetrics

        val initialBorderColor = Color.argb(
            0x78,
            Color.red(initialColorInt),
            Color.green(initialColorInt),
            Color.blue(initialColorInt),
        )
        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 18f, dm)
            setColor(Color.parseColor("#DC1B1420"))
            setStroke(dp(1f), initialBorderColor)
        }
        unlockedBackground = bg

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = bg
            setPadding(dp(14f), dp(8f), dp(10f), dp(10f))
            elevation = dp(8f).toFloat()
        }

        val topRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val headerView = TextView(context).apply {
            setTextColor(Color.parseColor("#CCEBDAE4"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val lockView = TextView(context).apply {
            text = "锁定"
            setTextColor(initialColorInt)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(10f), dp(4f), dp(8f), dp(4f))
            contentDescription = "锁定桌面歌词"
            setOnClickListener {
                onLockRequested?.invoke()
            }
        }

        val closeView = TextView(context).apply {
            text = "✕"
            setTextColor(Color.parseColor("#FFD9C4D0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER
            setPadding(dp(8f), dp(4f), dp(4f), dp(4f))
            contentDescription = "关闭桌面歌词"
            setOnClickListener {
                onCloseRequested?.invoke()
                removeOverlay()
            }
        }

        topRow.addView(headerView)
        topRow.addView(lockView)
        topRow.addView(closeView)

        val lyricBlock = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(3f), 0, 0)
        }

        val mainLyricView = TextView(context).apply {
            setTextColor(initialColorInt)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER_HORIZONTAL
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setShadowLayer(4f, 0f, 1.5f, Color.parseColor("#AA000000"))
        }

        val transLyricView = TextView(context).apply {
            setTextColor(initialColorInt)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER_HORIZONTAL
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setShadowLayer(4f, 0f, 1.5f, Color.parseColor("#AA000000"))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(2f)
            }
        }

        lyricBlock.addView(mainLyricView)
        lyricBlock.addView(transLyricView)

        container.addView(topRow)
        container.addView(lyricBlock)

        val typeFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val (screenW, screenH) = getCurrentScreenSizePx()
        val initialW = computeAdaptiveWidthPx(screenW, screenH)
        val lp = WindowManager.LayoutParams(
            initialW,
            WindowManager.LayoutParams.WRAP_CONTENT,
            typeFlag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = 0
            y = dp(96f).coerceIn(0, (screenH - dp(128f)).coerceAtLeast(0))
        }

        var initX = 0
        var initY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        container.setOnTouchListener { _: View, event: MotionEvent ->
            if (currentLocked) return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initX = lp.x
                    initY = lp.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 8 || abs(dy) > 8) {
                        moved = true
                        lp.x = initX + dx
                        lp.y = initY + dy
                        clampLayoutParamsToScreen(lp)
                        runCatching { windowManager?.updateViewLayout(container, lp) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        runCatching {
                            context.startActivity(
                                Intent(context, MainActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                },
                            )
                        }
                    }
                    true
                }
                else -> false
            }
        }

        val wm = windowManager
        val added = if (wm != null) {
            runCatching {
                wm.addView(container, lp)
                true
            }.getOrDefault(false)
        } else {
            false
        }

        if (added) {
            rootView = container
            topBarView = topRow
            lyricBlockView = lyricBlock
            headerTextView = headerView
            lockButtonView = lockView
            lyricTextView = mainLyricView
            translationTextView = transLyricView
            layoutParams = lp
            currentLocked = false
            currentLyricColor = initialColorInt
            if (!componentCallbacksRegistered) {
                runCatching {
                    context.applicationContext.registerComponentCallbacks(configCallbacks)
                    componentCallbacksRegistered = true
                }
            }
            if (initialLocked) {
                applyLockState(true)
            }
        }
    }

    fun removeOverlay() {
        if (componentCallbacksRegistered) {
            runCatching { context.applicationContext.unregisterComponentCallbacks(configCallbacks) }
            componentCallbacksRegistered = false
        }
        val view = rootView ?: return
        rootView = null
        topBarView = null
        lyricBlockView = null
        headerTextView = null
        lockButtonView = null
        lyricTextView = null
        translationTextView = null
        unlockedBackground = null
        layoutParams = null
        currentLocked = false
        lastRenderedLine = ""
        lastRenderedTranslation = ""
        lastRenderedHeader = ""
        runCatching { windowManager?.removeViewImmediate(view) }
    }

    companion object {
        val DEFAULT_LYRIC_COLOR: Int = Color.parseColor("#FFFFB6C1")
    }
}
