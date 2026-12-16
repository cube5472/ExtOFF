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
 * NextClave: the background phantom — one large, very faint decorative
 * watermark drawn BEHIND the profile cards. This view is placed under the
 * list's FastScrollRecyclerView in layout_group.xml, so opaque card
 * surfaces cover it and it shows only through the gaps between cards and
 * in the empty area under a short list — like a paper watermark.
 *
 * Off by default; selectable in Settings -> "Background phantom" (see
 * BackgroundPhantomPreference). The phantom is fully static: no animation,
 * no touch handling, not clickable, not focusable — it never interferes
 * with the main interface. Rendering: four vector line-art/fill motifs
 * (broken glass, city, forest, gears) plus a graffiti "NextClave" drawn
 * as tilted bold-italic marker text with an underline swash.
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

        // barely-there: same opacity class as the home screen card
        // watermarks, with a small lift so the artwork stays readable in
        // the gaps between the opaque cards and around the list edges.
        const val PHANTOM_ALPHA = 0.12f
    }

    // when set (preference dialog previews), overrides the persisted value
    var previewId: Int? = null

    private var phantomId = PHANTOM_OFF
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
        phantomId = previewId ?: DataStore.backgroundPhantom
        val base = context.getColorAttr(android.R.attr.textColorPrimary)
        phantomColor = Color.argb(
            (255f * PHANTOM_ALPHA).roundToInt(),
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
        if (phantomId == PHANTOM_OFF) return
        val w = width
        val h = height
        if (w == 0 || h == 0) return

        val res = phantomRes(phantomId)
        if (res != null) {
            val drawable = AppCompatResources.getDrawable(context, res) ?: return
            // centered square, 80% of the shorter side — a full phantom, not
            // a corner icon — biased slightly above the middle so the
            // floating action button does not sit on its densest part. With
            // a packed list it reads through the card gaps; with a short
            // list / empty group it shows whole.
            val size = (minOf(w, h) * 0.80f).roundToInt()
            val left = (w - size) / 2
            val top = ((h - size) * 0.42f).roundToInt()
            drawable.setBounds(left, top, left + size, top + size)
            drawable.mutate()
            drawable.setTint(phantomColor)
            drawable.draw(canvas)
            return
        }

        if (phantomId == PHANTOM_NEXTCLAVE) {
            // graffiti pass: bold italic marker text, tilted, with a swash
            canvas.save()
            canvas.rotate(-7f, w / 2f, h / 2f)
            graffitiPaint.color = phantomColor
            graffitiPaint.textSize = w * 0.16f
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
