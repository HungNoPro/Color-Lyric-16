package shop.terramoor.github.io.systemui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import shop.terramoor.github.io.lyrics.LyricCountdown
import shop.terramoor.github.io.settings.LineMotion
import shop.terramoor.github.io.settings.LyricAlignment
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Expands ColorOS 16's lockscreen/shade Seedling music card (OplusCustomRow)
 * with a dedicated bottom lyrics area (2-line main lyric + 1-line translation/next line)
 * inside the native blurred rounded card.
 */
internal class LockscreenLyricOverlay {
    private var hostRef = WeakReference<ViewGroup>(null)
    private var musicBgRef = WeakReference<View>(null)
    private val musicRowCache = WeakHashMap<ViewGroup, Boolean>()
    private data class LyricSlot(
        val column: LinearLayout,
        val mainTv: TextView,
        val subTv: TextView,
    )

    private var bgMirrorView: ImageView? = null
    private var lastMirroredDrawableId: Int = 0
    private var container: LinearLayout? = null
    private var dotsView: LockscreenCountdownDotsView? = null
    private var slots: Array<LyricSlot>? = null
    private var activeSlotIdx = 0
    private var active = false
    private var lastMain: String? = null
    private var lastSub: String? = null
    private var lastCountdown: LyricCountdown? = null
    private var lastAlignment: LyricAlignment = LyricAlignment.CENTER
    private var extraHeightPx = 0
    private var attachPosted = false
    private var lastBgActualHeight = -1

    val isVisibleOnScreen: Boolean
        get() {
            val host = hostRef.get() ?: return false
            return active && host.isAttachedToWindow && host.isShown
        }

    fun onCustomRowMeasured(row: ViewGroup) {
        if (!isMusicCustomRow(row)) return
        if (hostRef.get() !== row) {
            hostRef = WeakReference(row)
            lastBgActualHeight = -1
            lastMirroredDrawableId = 0
        }
        val density = row.resources.displayMetrics.density
        extraHeightPx = (EXTRA_HEIGHT_DP * density).roundToInt()

        val strip = container
        if (strip == null || strip.parent !== row) {
            scheduleAttach(row)
            return
        }

        val extra = if (active) extraHeightPx else 0
        strip.visibility = if (extra > 0) View.VISIBLE else View.GONE
        if (extra <= 0) {
            bgMirrorView?.visibility = View.GONE
            return
        }

        val width = row.measuredWidth
        val baseHeight = row.measuredHeight
        if (width <= 0 || baseHeight <= 0) return

        val newHeight = baseHeight + extra
        val wSpec = View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY)
        val fullHSpec = View.MeasureSpec.makeMeasureSpec(newHeight, View.MeasureSpec.EXACTLY)
        val stripHSpec = View.MeasureSpec.makeMeasureSpec(extra, View.MeasureSpec.EXACTLY)

        val mirror = bgMirrorView
        for (i in 0 until row.childCount) {
            val child = row.getChildAt(i) ?: continue
            if (child.visibility == View.GONE) continue
            when {
                child === strip -> child.measure(wSpec, stripHSpec)
                child === mirror || isBackgroundView(child) -> child.measure(wSpec, fullHSpec)
            }
        }
        runCatching {
            setMeasuredDimensionMethod.invoke(row, width, newHeight)
        }
    }

    fun onCustomRowLayout(row: ViewGroup) {
        if (!isMusicCustomRow(row)) return
        val strip = container ?: return
        if (strip.parent !== row) return
        val extra = if (active) extraHeightPx else 0
        if (extra <= 0) {
            if (strip.visibility != View.GONE) strip.visibility = View.GONE
            bgMirrorView?.let { if (it.visibility != View.GONE) it.visibility = View.GONE }
            syncMusicBackgroundUniformity(row, uniform = false)
            return
        }
        val w = row.width
        val h = row.height
        if (w <= 0 || h <= extra) return

        val mirror = bgMirrorView
        for (i in 0 until row.childCount) {
            val child = row.getChildAt(i) ?: continue
            if (isBackgroundView(child)) {
                if (child.left != 0 || child.top != 0 || child.right != w || child.bottom != h) {
                    child.layout(0, 0, w, h)
                }
                if (lastBgActualHeight != h) {
                    lastBgActualHeight = h
                    runCatching {
                        child.javaClass.getMethod("setActualHeight", Int::class.javaPrimitiveType).invoke(child, h)
                    }
                }
            } else if (child === mirror) {
                if (child.left != 0 || child.top != 0 || child.right != w || child.bottom != h) {
                    child.layout(0, 0, w, h)
                }
            }
        }
        if (strip.visibility != View.VISIBLE) strip.visibility = View.VISIBLE
        strip.layout(0, h - extra, w, h)
        syncTextBlockCentering(row)
        syncMusicBackgroundUniformity(row, uniform = true)
    }

    fun update(
        enabled: Boolean,
        playing: Boolean = false,
        main: String? = null,
        sub: String? = null,
        countdown: LyricCountdown? = null,
        positionMs: Long = 0L,
        motion: LineMotion = LineMotion.UP,
        alignment: LyricAlignment = LyricAlignment.CENTER,
    ) {
        val cleanMain = if (countdown != null) null else main?.trim()?.takeIf { it.isNotEmpty() }
        val cleanSub = if (countdown != null) null else sub?.trim()?.takeIf { it.isNotEmpty() && it != cleanMain }
        val nextActive = enabled && (cleanMain != null || countdown != null)
        val activeChanged = active != nextActive
        active = nextActive

        if (!nextActive) {
            lastMain = null
            lastSub = null
            lastCountdown = null
            lastBgActualHeight = -1
            dotsView?.let { dv ->
                dv.stopWave()
                dv.visibility = View.GONE
            }
            container?.visibility = View.GONE
            hostRef.get()?.let { syncMusicBackgroundUniformity(it, uniform = false) }
            if (activeChanged) requestHostRelayout()
            return
        }

        val host = hostRef.get()
        if (host != null && isMusicCustomRow(host) && (container == null || container?.parent !== host)) {
            scheduleAttach(host)
        }
        container?.visibility = View.VISIBLE

        val hadPrevious = lastMain != null
        val wasCountdown = lastCountdown != null
        val mainChanged = lastMain != cleanMain
        val subChanged = lastSub != cleanSub
        val alignmentChanged = lastAlignment != alignment
        lastMain = cleanMain
        lastSub = cleanSub
        lastCountdown = countdown
        lastAlignment = alignment

        val pair = slots
        if (countdown != null) {
            dotsView?.let { dv ->
                dv.updateCountdown(
                    elapsedMs = (positionMs - countdown.startMs).coerceAtLeast(0L),
                    durationMs = (countdown.endMs - countdown.startMs).coerceAtLeast(1L),
                    moving = playing,
                )
                if (dv.visibility != View.VISIBLE) dv.visibility = View.VISIBLE
                if (playing) dv.startWave() else dv.stopWave()
            }
            pair?.forEach { slot ->
                slot.column.animate().cancel()
                if (slot.column.visibility != View.INVISIBLE) slot.column.visibility = View.INVISIBLE
                slot.column.translationY = 0f
                slot.column.alpha = 1f
            }
        } else {
            dotsView?.let { dv ->
                dv.stopWave()
                if (dv.visibility != View.GONE) dv.visibility = View.GONE
            }
            if (pair != null && (mainChanged || subChanged || wasCountdown || alignmentChanged)) {
                if (mainChanged && hadPrevious && !wasCountdown && !activeChanged && motion != LineMotion.NONE) {
                    val outgoing = pair[activeSlotIdx]
                    val nextIdx = 1 - activeSlotIdx
                    val incoming = pair[nextIdx]
                    activeSlotIdx = nextIdx

                    bindSlot(incoming, cleanMain, cleanSub, host)
                    val slidePx = if (motion == LineMotion.UP) {
                        SLIDE_DISTANCE_DP * incoming.column.resources.displayMetrics.density
                    } else 0f
                    val outScale = if (motion == LineMotion.UP) 0.97f else 1f
                    val inScale = if (motion == LineMotion.UP) 0.98f else 1f

                    outgoing.column.animate().cancel()
                    outgoing.column.visibility = View.VISIBLE
                    outgoing.column.animate()
                        .translationY(-slidePx)
                        .alpha(0f)
                        .scaleX(outScale)
                        .scaleY(outScale)
                        .setDuration(SCROLL_UP_DURATION_MS)
                        .setInterpolator(SCROLL_UP_INTERPOLATOR)
                        .withEndAction {
                            outgoing.column.visibility = View.INVISIBLE
                            outgoing.column.translationY = 0f
                            outgoing.column.scaleX = 1f
                            outgoing.column.scaleY = 1f
                        }
                        .start()

                    incoming.column.animate().cancel()
                    incoming.column.visibility = View.VISIBLE
                    incoming.column.alpha = 0f
                    incoming.column.translationY = slidePx
                    incoming.column.scaleX = inScale
                    incoming.column.scaleY = inScale
                    incoming.column.animate()
                        .translationY(0f)
                        .alpha(1f)
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(SCROLL_UP_DURATION_MS)
                        .setInterpolator(SCROLL_UP_INTERPOLATOR)
                        .start()
                } else {
                    val activeSlot = pair[activeSlotIdx]
                    val inactiveSlot = pair[1 - activeSlotIdx]
                    inactiveSlot.column.animate().cancel()
                    inactiveSlot.column.visibility = View.INVISIBLE
                    bindSlot(activeSlot, cleanMain, cleanSub, host)
                    if (wasCountdown && !activeChanged && motion != LineMotion.NONE) {
                        val slidePx = if (motion == LineMotion.UP) {
                            SLIDE_DISTANCE_DP * activeSlot.column.resources.displayMetrics.density
                        } else 0f
                        val inScale = if (motion == LineMotion.UP) 0.98f else 1f
                        activeSlot.column.animate().cancel()
                        activeSlot.column.visibility = View.VISIBLE
                        activeSlot.column.alpha = 0f
                        activeSlot.column.translationY = slidePx
                        activeSlot.column.scaleX = inScale
                        activeSlot.column.scaleY = inScale
                        activeSlot.column.animate()
                            .translationY(0f)
                            .alpha(1f)
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(SCROLL_UP_DURATION_MS)
                            .setInterpolator(SCROLL_UP_INTERPOLATOR)
                            .start()
                    } else {
                        activeSlot.column.animate().cancel()
                        activeSlot.column.visibility = View.VISIBLE
                        activeSlot.column.alpha = 1f
                        activeSlot.column.translationY = 0f
                        activeSlot.column.scaleX = 1f
                        activeSlot.column.scaleY = 1f
                    }
                }
            } else {
                syncTextBlockCentering(host)
            }
        }

        if (activeChanged) requestHostRelayout()
        else if (host != null) syncMusicBackgroundUniformity(host, uniform = true)
    }

    private fun bindSlot(slot: LyricSlot, main: String?, sub: String?, host: ViewGroup?) {
        slot.mainTv.text = main.orEmpty()
        if (sub == null) {
            slot.subTv.visibility = View.GONE
        } else {
            slot.subTv.text = sub
            slot.subTv.visibility = View.VISIBLE
        }
        centerSlot(slot, main, sub, host)
    }

    private fun syncTextBlockCentering(host: ViewGroup?) {
        val activeSlot = slots?.get(activeSlotIdx) ?: return
        centerSlot(activeSlot, lastMain, lastSub, host)
    }

    private fun centerSlot(slot: LyricSlot, main: String?, sub: String?, host: ViewGroup?) {
        val col = slot.column
        val gravity = Gravity.START
        if (slot.mainTv.gravity != gravity) slot.mainTv.gravity = gravity
        if (slot.subTv.gravity != gravity) slot.subTv.gravity = gravity
        if (lastAlignment == LyricAlignment.LEFT) {
            if (col.translationX != 0f) col.translationX = 0f
            return
        }
        val availW = (col.width - col.paddingLeft - col.paddingRight).takeIf { it > 0 }
            ?: host?.let { it.width - (32f * it.resources.displayMetrics.density).roundToInt() }
            ?: return
        if (availW <= 0) return
        val mainW = main?.let { android.text.Layout.getDesiredWidth(it, slot.mainTv.paint) } ?: 0f
        val subW = sub?.let { android.text.Layout.getDesiredWidth(it, slot.subTv.paint) } ?: 0f
        val maxLineW = maxOf(mainW, subW)
        val safeLimit = availW * 0.82f
        val targetTx = if (maxLineW in 1f..safeLimit) ((availW - maxLineW) * 0.5f) else 0f
        if (col.translationX != targetTx) col.translationX = targetTx
    }

    fun clear() {
        update(enabled = false, main = null, sub = null)
    }

    private fun isBackgroundView(view: View): Boolean =
        view.javaClass.simpleName == "NotificationBackgroundView"

    private fun syncMusicBackgroundUniformity(row: ViewGroup, uniform: Boolean) {
        val bgSwitcher = (musicBgRef.get()?.takeIf { it.isAttachedToWindow }
            ?: findMusicBackgroundSwitcher(row, depth = 0)?.also { musicBgRef = WeakReference(it) })
        val mirror = bgMirrorView
        if (!uniform) {
            bgSwitcher?.let { if (it.alpha != 1f) it.alpha = 1f }
            mirror?.let { if (it.visibility != View.GONE) it.visibility = View.GONE }
            return
        }
        if (bgSwitcher == null) return
        if (bgSwitcher.alpha != 0f) {
            bgSwitcher.alpha = 0f
        }
        if (mirror == null) return

        var bestIv: ImageView? = null
        var bestAlpha = -1f
        if (bgSwitcher is ViewGroup) {
            for (i in 0 until bgSwitcher.childCount) {
                val iv = bgSwitcher.getChildAt(i) as? ImageView ?: continue
                if (iv.drawable == null) continue
                if (iv.alpha > bestAlpha) {
                    bestAlpha = iv.alpha
                    bestIv = iv
                }
            }
        }
        val srcDrawable: Drawable? = bestIv?.drawable
        if (srcDrawable != null) {
            val id = System.identityHashCode(srcDrawable)
            if (lastMirroredDrawableId != id || mirror.drawable == null) {
                lastMirroredDrawableId = id
                val cloned = runCatching { srcDrawable.constantState?.newDrawable(row.resources)?.mutate() }.getOrNull()
                mirror.setImageDrawable(cloned ?: srcDrawable)
                mirror.colorFilter = bestIv.colorFilter
                mirror.imageAlpha = bestIv.imageAlpha
            }
            if (mirror.visibility != View.VISIBLE) mirror.visibility = View.VISIBLE
        } else if (mirror.visibility != View.GONE) {
            mirror.visibility = View.GONE
        }
    }

    private fun findMusicBackgroundSwitcher(view: View, depth: Int): View? {
        if (depth > 14) return null
        if (view.javaClass.name.contains("MusicBackgroundCrossFadeSwitcher")) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                val child = view.getChildAt(i) ?: continue
                if (child === container || child === bgMirrorView) continue
                findMusicBackgroundSwitcher(child, depth + 1)?.let { return it }
            }
        }
        return null
    }

    private fun isMusicCustomRow(row: ViewGroup): Boolean {
        musicRowCache[row]?.let { cached ->
            if (cached) return true
        }
        val detected = containsMusicDescendant(row, depth = 0)
        if (detected || row.childCount > 2) {
            musicRowCache[row] = detected
        }
        return detected
    }

    private fun containsMusicDescendant(view: View, depth: Int): Boolean {
        if (depth > 14) return false
        val name = view.javaClass.name
        if (name.contains("MusicBackgroundCrossFadeSwitcher") || name.contains("customview.music.")) {
            return true
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                val child = view.getChildAt(i) ?: continue
                if (child === container || child === bgMirrorView) continue
                if (containsMusicDescendant(child, depth + 1)) return true
            }
        }
        return false
    }

    private fun scheduleAttach(row: ViewGroup) {
        if (attachPosted) return
        attachPosted = true
        row.post {
            attachPosted = false
            if (!row.isAttachedToWindow) return@post
            ensureAttachedNow(row)
            requestHostRelayout()
        }
    }

    private fun ensureAttachedNow(row: ViewGroup) {
        val density = row.resources.displayMetrics.density
        extraHeightPx = (EXTRA_HEIGHT_DP * density).roundToInt()

        var strip = container
        if (strip == null) {
            val ctx = row.context
            val divider = View(ctx).apply {
                setBackgroundColor(Color.argb(42, 255, 255, 255))
            }
            fun buildSlot(): LyricSlot {
                val mainTv = TextView(ctx).apply {
                    setTextColor(Color.argb(245, 255, 255, 255))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                    typeface = Typeface.DEFAULT_BOLD
                    gravity = Gravity.START
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                    includeFontPadding = false
                    setLineSpacing(1.5f * density, 1f)
                    setShadowLayer(2f * density, 0f, 1f * density, Color.argb(95, 0, 0, 0))
                }
                val subTv = TextView(ctx).apply {
                    setTextColor(Color.argb(180, 255, 255, 255))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    typeface = Typeface.DEFAULT
                    gravity = Gravity.START
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    includeFontPadding = false
                    visibility = View.GONE
                }
                val col = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_VERTICAL or Gravity.START
                    val padH = (16f * density).roundToInt()
                    setPadding(padH, (6f * density).roundToInt(), padH, (8f * density).roundToInt())
                    addView(
                        mainTv,
                        LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                        ),
                    )
                    addView(
                        subTv,
                        LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                        ).apply { topMargin = (3f * density).roundToInt() },
                    )
                }
                return LyricSlot(col, mainTv, subTv)
            }

            val dots = LockscreenCountdownDotsView(ctx).apply {
                visibility = View.GONE
            }
            val slotA = buildSlot()
            val slotB = buildSlot().apply { column.visibility = View.INVISIBLE }
            val viewport = FrameLayout(ctx).apply {
                clipChildren = true
                clipToPadding = true
                addView(
                    dots,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        Gravity.CENTER,
                    ),
                )
                addView(
                    slotA.column,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    ),
                )
                addView(
                    slotB.column,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    ),
                )
            }
            strip = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                clipChildren = true
                clipToPadding = true
                val divMargin = (18f * density).roundToInt()
                addView(
                    divider,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        maxOf(1, (0.75f * density).roundToInt()),
                    ).apply {
                        leftMargin = divMargin
                        rightMargin = divMargin
                    },
                )
                addView(
                    viewport,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        0,
                        1f,
                    ),
                )
                visibility = if (active) View.VISIBLE else View.GONE
            }
            container = strip
            dotsView = dots
            slots = arrayOf(slotA, slotB)
            activeSlotIdx = 0
            if (lastMain != null) {
                bindSlot(slotA, lastMain, lastSub, row)
            } else if (lastCountdown != null) {
                slotA.column.visibility = View.INVISIBLE
                dots.visibility = View.VISIBLE
            }
        }

        if (bgMirrorView == null) {
            val radiusPx = 16f * density
            bgMirrorView = ImageView(row.context).apply {
                scaleType = ImageView.ScaleType.FIT_XY
                clipToOutline = true
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
                    }
                }
                isClickable = false
                isFocusable = false
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                visibility = View.GONE
            }
        }
        val mirror = bgMirrorView!!
        if (mirror.parent !== row) {
            (mirror.parent as? ViewGroup)?.removeView(mirror)
            var insertIdx = 0
            for (i in 0 until row.childCount) {
                if (isBackgroundView(row.getChildAt(i))) {
                    insertIdx = i + 1
                    break
                }
            }
            row.addView(
                mirror,
                insertIdx.coerceAtMost(row.childCount),
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ),
            )
        }

        if (strip.parent !== row) {
            (strip.parent as? ViewGroup)?.removeView(strip)
            row.addView(
                strip,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    extraHeightPx,
                    Gravity.BOTTOM,
                ),
            )
        }
    }

    private fun requestHostRelayout() {
        val host = hostRef.get() ?: return
        host.post {
            if (!host.isAttachedToWindow) return@post
            host.requestLayout()
            runCatching {
                host.javaClass.getMethod("notifyHeightChanged", Boolean::class.javaPrimitiveType)
                    .invoke(host, false)
            }
            (host.parent as? View)?.requestLayout()
        }
    }

    /** Larger wave-bobbing 3 dots with left-to-right countdown brightening for lockscreen intro/interlude. */
    private class LockscreenCountdownDotsView(context: Context) : View(context) {
        private val density = resources.displayMetrics.density
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            setShadowLayer(2f * density, 0f, 1f * density, Color.argb(95, 0, 0, 0))
        }
        private var phaseRad: Float = 0f
        private var baseElapsedMs: Long = 0L
        private var baseRealtimeMs: Long = 0L
        private var durationMs: Long = 1L
        private var moving: Boolean = false
        private var animator: ValueAnimator? = null

        fun updateCountdown(elapsedMs: Long, durationMs: Long, moving: Boolean) {
            this.baseElapsedMs = elapsedMs
            this.baseRealtimeMs = SystemClock.elapsedRealtime()
            this.durationMs = durationMs.coerceAtLeast(1L)
            this.moving = moving
            invalidate()
        }

        fun startWave() {
            if (animator?.isRunning == true) return
            animator = ValueAnimator.ofFloat(0f, (2.0 * PI).toFloat()).apply {
                duration = WAVE_CYCLE_MS
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.RESTART
                interpolator = LinearInterpolator()
                addUpdateListener { anim ->
                    phaseRad = anim.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }

        fun stopWave() {
            animator?.cancel()
            animator = null
        }

        override fun onDetachedFromWindow() {
            super.onDetachedFromWindow()
            stopWave()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val liveElapsed = if (moving && baseRealtimeMs > 0L) {
                (baseElapsedMs + (SystemClock.elapsedRealtime() - baseRealtimeMs)).coerceIn(0L, durationMs)
            } else baseElapsedMs
            val progress = (liveElapsed.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            val baseRadius = 5.0f * density
            val step = 20.5f * density
            val amplitude = 2.6f * density
            val cx = w * 0.5f
            val cy = h * 0.5f
            repeat(3) { index ->
                val wave = sin((phaseRad - index * 0.9f).toDouble()).toFloat()
                val dy = -wave * amplitude
                val radius = baseRadius * (1f + 0.10f * wave)
                val segStart = index / 3f
                val segEnd = (index + 1) / 3f
                val fill = ((progress - segStart) / (segEnd - segStart)).coerceIn(0f, 1f)
                val alphaFactor = (0.28f + 0.72f * fill + 0.06f * wave).coerceIn(0.24f, 1f)
                paint.alpha = (255 * alphaFactor).roundToInt().coerceIn(60, 255)
                canvas.drawCircle(cx + (index - 1) * step, cy + dy, radius, paint)
            }
        }
    }

    private companion object {
        const val EXTRA_HEIGHT_DP = 72f
        const val SLIDE_DISTANCE_DP = 32f
        const val SCROLL_UP_DURATION_MS = 320L
        const val WAVE_CYCLE_MS = 1_700L
        val SCROLL_UP_INTERPOLATOR = PathInterpolator(0.22f, 1f, 0.36f, 1f)
        val setMeasuredDimensionMethod = View::class.java.getDeclaredMethod(
            "setMeasuredDimension",
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
        ).apply { isAccessible = true }
    }
}
