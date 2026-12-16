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
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import androidx.appcompat.content.res.AppCompatResources
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.ktx.getColorAttr
import kotlin.math.roundToInt

/**
 * NextClave: the background phantom — one large decorative watermark drawn
 * OVER the profile list. The previous revision placed this view under the
 * FastScrollRecyclerView, but the card surfaces are nearly opaque, so on a
 * full list the artwork was visible only in the few-pixel gaps between
 * cards — effectively invisible. Now layout_group.xml stacks this view
 * ABOVE the list: the motif is drawn over the cards and the background
 * alike, like a paper watermark stamp. Tinted with the primary text color
 * at the calibrated opacity it never drowns the list content, and it is
 * not clickable/focusable, so touches pass straight through to the list.
 *
 * Selected in Settings -> "Background phantom" (see
 * BackgroundPhantomPreference), which also carries two calibration knobs:
 * opacity (how strong the artwork is drawn, percent) and scale (artwork
 * size relative to the shorter side of the view, percent). Both persisted
 * via DataStore; the dialog also drives this view live through
 * [setLive] so what you calibrate is what you get.
 *
 * Store-driven views (the one on the profiles screen) re-read the
 * persisted values when they regain window focus (returning from the
 * settings screen) and whenever the preference dialog applies new values
 * ([notifyStoreChanged]) — no app restart needed.
 *
 * The phantom is fully static: no animation, no touch handling, not
 * clickable, not focusable — it never interferes with the main interface.
 * Rendering: four vector line-art/fill motifs (broken glass, city, forest,
 * gears) plus a graffiti "NextClave" drawn as tilted bold-italic marker
 * text with an underline swash.
 */
class PhantomView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0,
) : View(context, attrs, defStyle) {

    companion object {
        // phantom ids, persisted as DataStore.backgroundPhantom
        const val PHANTOM_OFF = 0
        const val PHANTOM_BROKEN_GLASS = 1
        const val PHANTOM_CITY = 2
        const val PHANTOM_FOREST = 3
        const val PHANTOM_GEARS = 4
        const val PHANTOM_NEXTCLAVE = 5

        // calibration ranges (percent), shared with the preference dialog.
        // Opacity up to 100 so the user can make it unmistakably visible;
        // scale up to 120 lets the motif run slightly past the screen edge
        // for a bolder watermark.
        const val MAX_OPACITY_PERCENT = 100
        const val MIN_SCALE_PERCENT = 40
        const val MAX_SCALE_PERCENT = 120

        // defaults used when nothing is persisted yet; 12% proved
        // invisible in practice, 35% over the coal surfaces reads as a
        // clearly visible but calm watermark
        const val DEFAULT_OPACITY_PERCENT = 35
        const val DEFAULT_SCALE_PERCENT = 80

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

    private val graffitiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC)
        letterSpacing = 0.06f
    }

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
        // id key, e.g. 106) must degrade to OFF — res == null would draw
        // nothing while the dialog still showed a "reset" state
        phantomId = if (id in PHANTOM_OFF..PHANTOM_NEXTCLAVE) id else PHANTOM_OFF
        opacityPercent = opacity.coerceIn(0, MAX_OPACITY_PERCENT)
        scalePercent = scale.coerceIn(MIN_SCALE_PERCENT, MAX_SCALE_PERCENT)
        val base = context.getColorAttr(android.R.attr.textColorPrimary)
        phantomColor = Color.argb(
            (255f * opacityPercent / 100f).roundToInt(),
            Color.red(base), Color.green(base), Color.blue(base)
        )
    }

    private fun phantomRes(id: Int): Int? = when (id) {
        PHANTOM_BROKEN_GLASS -> R.drawable.phantom_broken_glass
        PHANTOM_CITY -> R.drawable.phantom_city
        PHANTOM_FOREST -> R.drawable.phantom_forest
        PHANTOM_GEARS -> R.drawable.phantom_gears
        else -> null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (phantomId == PHANTOM_OFF || opacityPercent == 0) return
        val w = width
        val h = height
        if (w == 0 || h == 0) return

        val scaleFraction = scalePercent / 100f

        val res = phantomRes(phantomId)
        if (res != null) {
            val drawable = AppCompatResources.getDrawable(context, res) ?: return
            // centered square sized by the scale knob — a full phantom, not
            // a corner icon — biased slightly above the middle so the
            // floating action button does not sit on its densest part.
            val size = (minOf(w, h) * scaleFraction).roundToInt()
            val left = (w - size) / 2
            val top = ((h - size) * 0.42f).roundToInt()
            drawable.setBounds(left, top, left + size, top + size)
            drawable.mutate()
            drawable.setTint(phantomColor)
            drawable.draw(canvas)
            return
        }

        if (phantomId == PHANTOM_NEXTCLAVE) {
            // graffiti pass: bold italic marker text, tilted, with a swash;
            // 0.16f/0.8f keeps the old proportion at the default 80% scale
            canvas.save()
            canvas.rotate(-7f, w / 2f, h / 2f)
            graffitiPaint.color = phantomColor
            graffitiPaint.textSize = w * 0.16f * scaleFraction / 0.8f
            val text = "NextClave"
            val tw = graffitiPaint.measureText(text)
            val x = (w - tw) / 2f
            val baseline = h * 0.52f
            // marker outline
            graffitiPaint.style = Paint.Style.STROKE
            graffitiPaint.strokeWidth = w * 0.008f
            graffitiPaint.strokeJoin = Paint.Join.ROUND
            canvas.drawText(text, x, baseline, graffitiPaint)
            // fill
            graffitiPaint.style = Paint.Style.FILL
            canvas.drawText(text, x, baseline, graffitiPaint)
            // underline swash
            graffitiPaint.style = Paint.Style.STROKE
            graffitiPaint.strokeWidth = w * 0.006f
            val swashY = baseline + w * 0.05f
            canvas.drawLine(x, swashY, x + tw, swashY - w * 0.02f, graffitiPaint)
            canvas.restore()
        }
    }
}
