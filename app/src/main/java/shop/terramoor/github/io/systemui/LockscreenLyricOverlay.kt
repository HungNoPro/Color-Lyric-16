package shop.terramoor.github.io.systemui

import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import kotlin.math.roundToInt

/**
 * Expands ColorOS 16's lockscreen/shade Seedling music card (OplusCustomRow)
 * with a dedicated bottom lyrics area (2-line main lyric + 1-line translation/next line)
 * inside the native blurred rounded card.
 */
internal class LockscreenLyricOverlay {
    private var hostRef = WeakReference<ViewGroup>(null)
    private var musicBgRef = WeakReference<View>(null)
    private val musicRowCache = WeakHashMap<ViewGroup, Boolean>()
    private var bgMirrorView: ImageView? = null
    private var lastMirroredDrawableId: Int = 0
    private var container: LinearLayout? = null
    private var textColumnView: LinearLayout? = null
    private var mainView: TextView? = null
    private var subView: TextView? = null
    private var active = false
    private var lastMain: String? = null
    private var lastSub: String? = null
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

    fun update(enabled: Boolean, main: String?, sub: String?) {
        val cleanMain = main?.trim()?.takeIf { it.isNotEmpty() }
        val cleanSub = sub?.trim()?.takeIf { it.isNotEmpty() && it != cleanMain }
        val nextActive = enabled && cleanMain != null
        val activeChanged = active != nextActive
        active = nextActive

        if (!nextActive) {
            lastMain = null
            lastSub = null
            lastBgActualHeight = -1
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

        if (lastMain != cleanMain) {
            lastMain = cleanMain
            mainView?.let { tv ->
                tv.text = cleanMain
                tv.animate().cancel()
                tv.alpha = 0.25f
                tv.translationY = 4f * tv.resources.displayMetrics.density
                tv.animate().alpha(1f).translationY(0f).setDuration(200L).start()
            }
        }
        if (lastSub != cleanSub) {
            lastSub = cleanSub
            subView?.let { tv ->
                if (cleanSub == null) {
                    tv.visibility = View.GONE
                } else {
                    tv.text = cleanSub
                    tv.visibility = View.VISIBLE
                }
            }
        }

        syncTextBlockCentering(host)
        if (activeChanged) requestHostRelayout()
        else if (host != null) syncMusicBackgroundUniformity(host, uniform = true)
    }

    private fun syncTextBlockCentering(host: ViewGroup?) {
        val col = textColumnView ?: return
        val availW = (col.width - col.paddingLeft - col.paddingRight).takeIf { it > 0 }
            ?: host?.let { it.width - (32f * it.resources.displayMetrics.density).roundToInt() }
            ?: return
        if (availW <= 0) return
        val mainW = lastMain?.let { mainView?.paint?.measureText(it) } ?: 0f
        val subW = lastSub?.let { subView?.paint?.measureText(it) } ?: 0f
        val maxLineW = maxOf(mainW, subW)
        val targetTx = if (maxLineW in 1f..availW.toFloat()) ((availW - maxLineW) * 0.5f) else 0f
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
            val mainTv = TextView(ctx).apply {
                setTextColor(Color.argb(245, 255, 255, 255))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.START
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                includeFontPadding = false
                setLineSpacing(1.5f * density, 1f)
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    justificationMode = android.graphics.text.LineBreaker.JUSTIFICATION_MODE_INTER_WORD
                }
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
            val textColumn = LinearLayout(ctx).apply {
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
            strip = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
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
                    textColumn,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        0,
                        1f,
                    ),
                )
                visibility = if (active) View.VISIBLE else View.GONE
            }
            container = strip
            textColumnView = textColumn
            mainView = mainTv
            subView = subTv
            if (lastMain != null) mainTv.text = lastMain
            if (lastSub != null) {
                subTv.text = lastSub
                subTv.visibility = View.VISIBLE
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

    private companion object {
        const val EXTRA_HEIGHT_DP = 72f
        val setMeasuredDimensionMethod = View::class.java.getDeclaredMethod(
            "setMeasuredDimension",
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
        ).apply { isAccessible = true }
    }
}
