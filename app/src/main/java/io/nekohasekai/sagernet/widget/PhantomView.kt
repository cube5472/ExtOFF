/******************************************************************************
 *                                                                            *
 * NextClave: background phantom watermark                                    *
 *                                                                            *
 * This program is free software: you can redistribute it and/or modify       *
 * it under the terms of the GNU General Public License as published by       *
 * the Free Software Foundation, either version 3 of the License, or          *
 *  (at your option) any later version.                                       *
 *                                                                            *
 ******************************************************************************/
package io.nekohasekai.sagernet.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.util.AttributeSet
import android.util.LruCache
import android.view.View
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.ktx.getColorAttr
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * NextClave: the background phantom — a tiled marker-text watermark drawn
 * OVER the profile list. Several tilted copies of the selected inscription
 * cover the whole screen in a staggered grid, like a paper watermark
 * pattern: a single centered mark looked bare, so the motif is now
 * repeated. The grid adapts to the view size, which keeps the same look
 * on the profiles screen, in the dialog preview and in the tiny settings
 * swatches alike. The view is stacked ABOVE the list in
 * layout_group.xml/layout_group_list.xml: the cards are nearly opaque, so
 * under them the artwork was invisible. Tinted with the primary text
 * color at the calibrated opacity it never drowns the list content, and
 * it is not clickable/focusable, so touches pass straight through to the
 * list.
 *
 * Selected in Settings -> "Background phantom" (see
 * BackgroundPhantomPreference), which also carries two calibration knobs:
 * opacity (how strong the artwork is drawn, percent) and scale
 * (inscription size relative to the shorter side of the view, percent).
 * Both persisted via DataStore; the dialog also drives this view live
 * through [setLive] so what you calibrate is what you get.
 *
 * Store-driven views (the one on the profiles screen) re-read the
 * persisted values when they regain window focus (returning from the
 * settings screen) and whenever the preference dialog applies new values
 * ([notifyStoreChanged]) — no app restart needed.
 *
 * The phantom is fully static: no animation, no touch handling, not
 * clickable, not focusable — it never interferes with the main interface.
 *
 * Rendering: every variant is bold-italic marker text drawn with a
 * stroke-then-fill graffiti pass and an underline swash, repeated on a
 * tilted (-7°) staggered grid. The old single-motif drawables (broken
 * glass, city, forest, gears) are retired: nothing references them
 * anymore, their files simply stay unused in the repo.
 *
 * Performance: the full grid of stroked text is far too expensive to
 * rasterize on every frame the framework happens to ask for — during a
 * list fling that stuttered the whole screen (and visibly bounced the
 * connection button). Store-driven screens (the profiles overlay) render
 * the grid ONCE into a cached ALPHA_8 mask (1 byte per pixel) and
 * [onDraw] only blits that mask with a tint paint. The mask lives in a
 * shared process-wide LruCache keyed by (variant, opacity, scale, size):
 * views recreated by rotation or theme switches find their mask already
 * rendered, several same-sized views share one bitmap, and evicted masks
 * release their memory automatically — no per-view bitmap that outlives
 * its usefulness. Live previews (the calibration dialog and its swatches)
 * take the opposite path: they paint the grid straight onto the canvas,
 * so dragging the calibration knobs re-issues pure draw calls and never
 * allocates or rasterizes a bitmap (the previous per-view cache built a
 * fresh preview mask on every SeekBar tick and let the old ones pile up
 * for the garbage collector). Both paths share one [paintGrid] body, so
 * the stroke/fill/swash artwork is defined exactly once.
 */
class PhantomView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0,
) : View(context, attrs, defStyle) {

    companion object {
        // phantom ids, persisted as DataStore.backgroundPhantom; the
        // numeric values are stable, so a previously picked variant stays
        // the same variant after the update
        const val PHANTOM_OFF = 0
        const val PHANTOM_VLESS_XHTTP = 1
        const val PHANTOM_XRAY = 2
        const val PHANTOM_DEAD_INTERNET = 3
        const val PHANTOM_DONT_STALL = 4
        const val PHANTOM_NEXTCLAVE = 5
        const val PHANTOM_CRAPPY_PROXY = 6
        const val PHANTOM_LOVE_YANDEX = 7

        // calibration ranges (percent), shared with the preference dialog.
        // Opacity up to 100 so the user can make it unmistakably visible;
        // scale up to 120 lets the inscriptions grow past their default
        // footprint for a bolder watermark.
        const val MAX_OPACITY_PERCENT = 100
        const val MIN_SCALE_PERCENT = 40
        const val MAX_SCALE_PERCENT = 120

        // defaults used when nothing is persisted yet; 12% proved
        // invisible in practice, 35% over the coal surfaces reads as a
        // clearly visible but calm watermark
        const val DEFAULT_OPACITY_PERCENT = 35
        const val DEFAULT_SCALE_PERCENT = 80

        /**
         * Marker inscription for every phantom id. All variants are text
         * tiles now; these literals are exactly what is drawn on screen,
         * so the dialog labels match the watermark word for word.
         */
        fun markerText(id: Int): String? = when (id) {
            PHANTOM_VLESS_XHTTP -> "vless/xhttp"
            PHANTOM_XRAY -> "xray"
            PHANTOM_DEAD_INTERNET -> "мертвый интернет"
            PHANTOM_DONT_STALL -> "не тупи в настройках"
            PHANTOM_NEXTCLAVE -> "NextClave"
            PHANTOM_CRAPPY_PROXY -> "хуевый прокси"
            PHANTOM_LOVE_YANDEX -> "люблю Яндекс"
            else -> null
        }

        // the whole grid is tilted by this angle and alternate rows are
        // staggered by half a column pitch — the classic watermark flow
        private const val MARKER_ROTATION_DEGREES = -7f

        // base inscription size as a fraction of the shorter view side at
        // the default 80% scale: large enough to read, small enough that
        // several copies fit on one screen
        private const val MARKER_SIZE_FACTOR = 0.115f

        // horizontal/vertical breathing room between tiles, in fractions
        // of the inscription size
        private const val COLUMN_GAP_FACTOR = 0.75f
        private const val ROW_GAP_FACTOR = 1.9f

        // hard cap so no pathological size can spin the tiling loops forever
        private const val MAX_TILES = 600

        // the cached mask is reused while the view size wobbles within this
        // tolerance (e.g. transient relayouts); stretched slightly, then
        // re-rendered crisply once the size settles past it
        private const val CACHE_SIZE_TOLERANCE_PX = 24

        // shared mask cache budget: an ALPHA_8 mask costs width*height
        // bytes (~2.6 MB full-screen on a 1080x2400 phone), so this fixed
        // budget keeps a couple of full-screen masks plus the settings
        // swatch alive and can never grow unbounded
        private const val MASK_CACHE_MAX_BYTES = 4 * 1024 * 1024

        // cache key: views with identical variant/calibration AND size
        // share one mask instead of each holding a private copy
        private data class MaskKey(
            val id: Int, val opacity: Int, val scale: Int, val w: Int, val h: Int,
        )

        // process-wide mask store. Evicted entries simply lose their last
        // reference — no recycle() calls, so a bitmap can never be
        // recycled while another view is still blitting it
        private val maskCache = object : LruCache<MaskKey, Bitmap>(MASK_CACHE_MAX_BYTES) {
            override fun sizeOf(key: MaskKey, value: Bitmap): Int = value.byteCount
        }

        // every store-driven (non-preview) view attached to a window; the
        // preference dialog notifies them all when the user applies new
        // calibration values
        private val storeViews = ArrayList<PhantomView>()

        fun notifyStoreChanged() {
            val snapshot = synchronized(storeViews) { storeViews.toList() }
            snapshot.forEach { it.refreshFromStore() }
        }
    }

    // when set (miniature swatches and the dialog preview), overrides the
    // persisted values; preview views never touch the store registry
    var previewId: Int? = null
    var previewOpacityPercent: Int? = null
    var previewScalePercent: Int? = null

    private val isStoreDriven: Boolean
        get() = previewId == null && previewOpacityPercent == null &&
                previewScalePercent == null

    private var phantomId = PHANTOM_OFF
    private var opacityPercent = DEFAULT_OPACITY_PERCENT
    private var scalePercent = DEFAULT_SCALE_PERCENT
    private var phantomColor = Color.WHITE
    // the same color, opaque: used to tint the cached alpha mask
    private var phantomRgb = Color.WHITE

    private val markerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC)
        letterSpacing = 0.06f
    }

    // blit paint for the cached mask: the mask already carries the exact
    // calibrated alpha, so the paint supplies pure color
    private val tintPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    private val drawRect = Rect()

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // decorative only
        contentDescription = null
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        applyCalibration(
            previewId ?: DataStore.backgroundPhantom,
            previewOpacityPercent ?: DataStore.backgroundPhantomOpacity,
            previewScalePercent ?: DataStore.backgroundPhantomScale,
        )
        if (isStoreDriven) {
            synchronized(storeViews) { storeViews.add(this) }
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        if (isStoreDriven) {
            synchronized(storeViews) { storeViews.remove(this) }
        }
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        // returning to this screen (e.g. from the settings activity):
        // re-read the persisted calibration so changes apply instantly
        if (hasWindowFocus && isStoreDriven) {
            refreshFromStore()
        }
    }

    /**
     * Live calibration from the preference dialog: updates the artwork
     * immediately without touching DataStore.
     */
    fun setLive(id: Int, opacity: Int, scale: Int) {
        applyCalibration(id, opacity, scale)
        invalidate()
    }

    /**
     * Re-read the persisted values and redraw. Safe on attached and
     * detached views alike; detached views just refresh their state.
     */
    fun refreshFromStore() {
        applyCalibration(
            DataStore.backgroundPhantom,
            DataStore.backgroundPhantomOpacity,
            DataStore.backgroundPhantomScale,
        )
        invalidate()
    }

    private fun applyCalibration(id: Int, opacity: Int, scale: Int) {
        // a corrupted id (older builds persisted the scale value into the
        // id key, e.g. 106) must degrade to OFF — otherwise markerText()
        // would return null and draw nothing while the dialog still
        // showed a "reset" state
        phantomId = if (id in PHANTOM_OFF..PHANTOM_LOVE_YANDEX) id else PHANTOM_OFF
        opacityPercent = opacity.coerceIn(0, MAX_OPACITY_PERCENT)
        scalePercent = scale.coerceIn(MIN_SCALE_PERCENT, MAX_SCALE_PERCENT)
        val base = context.getColorAttr(android.R.attr.textColorPrimary)
        phantomColor = Color.argb(
            (255f * opacityPercent / 100f).roundToInt(),
            Color.red(base), Color.green(base), Color.blue(base)
        )
        phantomRgb = Color.rgb(
            Color.red(phantomColor), Color.green(phantomColor),
            Color.blue(phantomColor)
        )
        // a store-driven view turned off/fully transparent renders nothing:
        // hand the mask memory back right away instead of waiting for LRU
        // pressure — the next visible calibration rebuilds it on demand.
        // Preview views (dialog/swatches) never touch the shared cache:
        // they do not use masks at all, and their live knob state must not
        // evict the mask the profiles screen is still blitting behind the
        // dialog
        if (isStoreDriven && (phantomId == PHANTOM_OFF || opacityPercent == 0)) {
            maskCache.evictAll()
        }
    }

    /**
     * Return the shared cached watermark mask, rebuilding it when missing.
     * Masks with the same variant/calibration and a size within
     * [CACHE_SIZE_TOLERANCE_PX] are reused stretched, so transient
     * relayouts never trigger a re-rasterize. Returns null only if
     * allocation fails; callers then simply draw nothing this frame.
     */
    private fun obtainMask(w: Int, h: Int): Bitmap? {
        val key = MaskKey(phantomId, opacityPercent, scalePercent, w, h)
        maskCache.get(key)?.let { return it }
        for ((near, bmp) in maskCache.snapshot()) {
            if (near.id == phantomId && near.opacity == opacityPercent &&
                near.scale == scalePercent &&
                abs(near.w - w) <= CACHE_SIZE_TOLERANCE_PX &&
                abs(near.h - h) <= CACHE_SIZE_TOLERANCE_PX
            ) {
                return bmp
            }
        }
        val built = buildMask(w, h) ?: return null
        maskCache.put(key, built)
        return built
    }

    /**
     * Render the whole tilted tile grid ONCE into an ALPHA_8 mask. The
     * calibrated opacity is baked into the mask (paint alpha), so the
     * tinted blit in [onDraw] reproduces the direct draw pixel-for-pixel —
     * including the stroke/fill alpha stacking.
     */
    private fun buildMask(w: Int, h: Int): Bitmap? {
        val text = markerText(phantomId) ?: return null
        val mask = try {
            Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)
        } catch (e: OutOfMemoryError) {
            return null
        }
        paintGrid(Canvas(mask), text, 255, 255, 255, Color.alpha(phantomColor))
        return mask
    }

    /**
     * The artwork itself, drawn by both render paths: bold-italic marker
     * text with a stroke-then-fill graffiti pass and an underline swash,
     * repeated on the tilted (-7°) staggered grid. (r, g, b, alpha) carry
     * the target color — the mask bakes white with the calibrated alpha,
     * while the direct preview paints the real tinted color.
     */
    private fun paintGrid(canvas: Canvas, text: String, r: Int, g: Int, b: Int, alpha: Int) {
        val w = width
        val h = height
        markerPaint.color = Color.argb(alpha, r, g, b)
        markerPaint.textSize =
            minOf(w, h) * MARKER_SIZE_FACTOR * (scalePercent / 100f) / 0.8f

        val textWidth = markerPaint.measureText(text)
        val metrics = markerPaint.fontMetrics
        val textHeight = metrics.descent - metrics.ascent
        val colPitch = textWidth + markerPaint.textSize * COLUMN_GAP_FACTOR
        val rowPitch = textHeight + markerPaint.textSize * ROW_GAP_FACTOR

        // extent that covers the whole view once the grid is tilted
        val radians = Math.toRadians(MARKER_ROTATION_DEGREES.toDouble())
        val cosA = abs(cos(radians)).toFloat()
        val sinA = abs(sin(radians)).toFloat()
        val needWidth = w * cosA + h * sinA
        val needHeight = w * sinA + h * cosA
        val left = (w - needWidth) / 2f
        val top = (h - needHeight) / 2f

        canvas.save()
        canvas.rotate(MARKER_ROTATION_DEGREES, w / 2f, h / 2f)

        // stroke-then-fill graffiti pass plus an underline swash, repeated
        // on the tilted grid with staggered rows
        var tiles = 0
        var row = 0
        var y = top - rowPitch / 2f
        while (y < top + needHeight && tiles < MAX_TILES) {
            val baseline = y - metrics.ascent
            val stagger = if (row % 2 == 1) colPitch / 2f else 0f
            var x = left - colPitch + stagger
            while (x < left + needWidth && tiles < MAX_TILES) {
                markerPaint.style = Paint.Style.STROKE
                markerPaint.strokeWidth = markerPaint.textSize * 0.045f
                markerPaint.strokeJoin = Paint.Join.ROUND
                canvas.drawText(text, x, baseline, markerPaint)
                markerPaint.style = Paint.Style.FILL
                canvas.drawText(text, x, baseline, markerPaint)
                markerPaint.style = Paint.Style.STROKE
                markerPaint.strokeWidth = markerPaint.textSize * 0.03f
                val swashY = baseline + markerPaint.textSize * 0.32f
                canvas.drawLine(
                    x, swashY, x + textWidth, swashY - markerPaint.textSize * 0.12f,
                    markerPaint
                )
                x += colPitch
                tiles++
            }
            y += rowPitch
            row++
        }
        canvas.restore()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (phantomId == PHANTOM_OFF || opacityPercent == 0) return
        val w = width
        val h = height
        if (w == 0 || h == 0) return
        val text = markerText(phantomId) ?: return

        if (isStoreDriven) {
            // persistent screens: one blit of the shared cached mask, no
            // text rasterization on the hot path
            val mask = obtainMask(w, h) ?: return
            tintPaint.color = phantomRgb
            if (mask.width == w && mask.height == h) {
                // hot path: one blit, no text rasterization
                canvas.drawBitmap(mask, 0f, 0f, tintPaint)
            } else {
                // size wobbled within the tolerance: stretch the cached
                // mask, it is re-rendered crisply once the size settles
                // past it
                drawRect.set(0, 0, w, h)
                canvas.drawBitmap(mask, null, drawRect, tintPaint)
            }
        } else {
            // live previews (the calibration dialog and its swatches):
            // paint straight onto the canvas — dragging the calibration
            // knobs re-issues pure draw calls and never allocates or
            // rasterizes a bitmap
            paintGrid(
                canvas, text,
                Color.red(phantomRgb), Color.green(phantomRgb), Color.blue(phantomRgb),
                Color.alpha(phantomColor),
            )
        }
    }
}
