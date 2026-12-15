/******************************************************************************
 *                                                                            *
 * Copyright (C) 2021 by nekohasekai <contact-sagernet@sekai.icu>             *
 *                                                                            *
 * This program is free software: you can redistribute it and/or modify       *
 * it under the terms of the GNU General Public License as published by       *
 * the Free Software Foundation, either version 3 of the License, or          *
 * (at your option) any later version.                                        *
 *                                                                            *
 * This program is distributed in the hope that it will be useful,            *
 * but WITHOUT ANY WARRANTY; without even the implied warranty of             *
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the              *
 * GNU General Public License for more details.                               *
 *                                                                            *
 * You should have received a copy of the GNU General Public License          *
 * along with this program. If not, see <http://www.gnu.org/licenses/>.       *
 *                                                                            *
 ******************************************************************************/

package io.nekohasekai.sagernet.ktx

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import androidx.annotation.AttrRes
import androidx.recyclerview.widget.RecyclerView

import io.nekohasekai.sagernet.database.DataStore
import java.util.Random

// NextClave "directional" themes: the signature effects of the four dark
// directions chosen over the coal base («Обсидиан» / «Бездна» / «Уголёк» /
// «Лунный камень»). Colors live in values/interface_palettes.xml and are
// applied by Theme.applyInterfacePalette; everything here is tint, light and
// motion only — no screen gains or loses an element, nothing in the layouts
// changes. The shared curve is cubic-bezier(.22, 1, .36, 1) with damped
// timings (300 / 450 / 900 ms).

// Palette row indexes of the directional themes inside
// DataStore.interfacePalette (1-based; rows 1..4 are the original palettes,
// the picker builds its rows in the same order).
const val PALETTE_OBSIDIAN = 5
const val PALETTE_ABYSS = 6
const val PALETTE_EMBER = 7
const val PALETTE_MOON = 8

private val DIRECTIONAL_EASE = PathInterpolator(0.22f, 1f, 0.36f, 1f)

/**
 * Resolve a color-typed theme attribute defensively. Unlike the raw
 * TypedValue.data pattern this handles @color/… style items (a resource
 * reference) the same way Utils.getColorAttr does, and falls back to 0 when
 * the attribute is absent or not a color — callers treat 0 as "no value".
 */
fun Context.safeColorAttr(@AttrRes attr: Int): Int = try {
    getColorAttr(attr)
} catch (_: Exception) {
    0
}

/**
 * «Бездна»: the visible list "surfaces" when the node connects — every
 * visible row rises 6dp and fades in, staggered 40 ms. Pure view-property
 * animation, no RecyclerView item-animator churn.
 */
fun RecyclerView.abyssRise() {
    val step = 6f * resources.displayMetrics.density
    for (index in 0 until childCount) {
        val child = getChildAt(index)
        child.animate().cancel()
        child.translationY = step
        child.alpha = 0.35f
        child.animate()
            .translationY(0f)
            .alpha(1f)
            .setDuration(300L)
            .setStartDelay(index * 40L)
            .setInterpolator(DIRECTIONAL_EASE)
            .start()
    }
}

/**
 * «Лунный камень»: the list develops like a photo print — rows fade in
 * while their blur melts to sharp (RenderEffect, Android 12+), staggered
 * 40 ms. Without blur support (or when the user disabled glass effects)
 * the same cascade runs as a plain fade so the motion stays coherent.
 */
fun RecyclerView.moonstoneReveal() {
    for (index in 0 until childCount) {
        val child = getChildAt(index)
        child.animate().cancel()
        child.alpha = 0.3f
        child.animate()
            .alpha(1f)
            .setDuration(450L)
            .setStartDelay(index * 40L)
            .setInterpolator(DIRECTIONAL_EASE)
            .start()
        // Direct SDK_INT early-exits: the NewApi lint check (fatal in
        // lintVitalRelease) follows this pattern; an aliased boolean
        // condition it does not reliably track.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) continue
        if (!DataStore.glassEffects) continue
        // API 31+ only: animate the blur radius down to zero. The animator
        // holds the view reference, so a view recycled mid-flight is still
        // cleaned up on end (RenderEffect reset) — nothing leaks into a
        // reused row.
        ValueAnimator.ofFloat(16f, 0f).apply {
            duration = 450L
            startDelay = index * 40L
            interpolator = DIRECTIONAL_EASE
            addUpdateListener { animation ->
                val radius = animation.animatedValue as Float
                child.setRenderEffect(
                    if (radius <= 0.5f) null else RenderEffect.createBlurEffect(
                        radius, radius, Shader.TileMode.CLAMP
                    )
                )
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    child.setRenderEffect(null)
                }
            })
            start()
        }
    }
}

/**
 * «Уголёк»: three sparks pop over the FAB the moment the handshake
 * completes and rise while fading (900 ms, staggered 90 ms) — a once-per-
 * connection event, not an ambient loop. The anchor must be a direct child
 * of this ViewGroup (MainActivity passes the coordinator and its FAB, so
 * the coordinate spaces match).
 */
fun ViewGroup.emberSparks(anchor: View) {
    val density = resources.displayMetrics.density
    val size = (4f * density).toInt().coerceAtLeast(2)
    val rise = 42f * density
    val colors = intArrayOf(0xFFD4A574.toInt(), 0xFFC6A66B.toInt(), 0xFFB96F5F.toInt())
    val drift = floatArrayOf(-7f, 0f, 7f)
    anchor.post {
        if (anchor.windowToken == null || anchor.width == 0) return@post
        val centerX = anchor.x + anchor.width / 2f
        val baseY = anchor.y - 2f * density
        colors.forEachIndexed { index, color ->
            val spark = View(context)
            spark.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(color)
            }
            addView(spark, size, size)
            spark.alpha = 0f
            spark.x = centerX + drift[index] * density - size / 2f
            spark.y = baseY
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 900L
                startDelay = index * 90L
                interpolator = DIRECTIONAL_EASE
                addUpdateListener { animation ->
                    val t = animation.animatedValue as Float
                    spark.alpha = if (t < 0.22f) t / 0.22f else 1f - (t - 0.22f) / 0.78f
                    spark.y = baseY - rise * t
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        removeView(spark)
                    }
                })
                start()
            }
        }
    }
}

/**
 * «Обсидиан»: the window backdrop — the near-black base with a 2% grain
 * tile, so the screen reads as polished volcanic glass instead of plastic.
 * Static: no animator, no redraw cost beyond one drawRect.
 */
class ObsidianGrainDrawable : Drawable() {

    private val paint = Paint().apply {
        shader = BitmapShader(makeGrainTile(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    override fun draw(canvas: Canvas) {
        canvas.drawColor(0xFF05070B.toInt())
        if (bounds.isEmpty) return
        canvas.drawRect(bounds, paint)
    }

    // a 96x96 tile with ~2% of pixels carrying a faint cool sparkle; the
    // fixed seed keeps the pattern stable across redraws and launches.
    private fun makeGrainTile(): Bitmap {
        val size = 96
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(size * size)
        val random = Random(0x05C1A17L)
        for (i in pixels.indices) {
            if (random.nextInt(100) < 2) pixels[i] = 0x14C9D4DC
        }
        bitmap.setPixels(pixels, 0, size, 0, 0, size, size)
        return bitmap
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/**
 * «Бездна»: the window backdrop — the blue-black base with three barely
 * visible light pillars (max 4% alpha) drifting diagonally. The animator
 * drives a full 60 s loop but the drawable only invalidates when the
 * pattern moved enough to be perceivable (~2 redraws per second), so the
 * backdrop costs virtually nothing. Must be stopped by the host activity
 * (stop()) when it is destroyed.
 */
class AbyssRaysDrawable : Drawable() {

    companion object {
        private val BASE_COLOR = 0xFF060B12.toInt()
        private val RAY_COLOR = 0xFF9FC4D8.toInt()
    }

    private val paint = Paint()
    private var lastPhase = Float.NaN

    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 60_000L
        repeatCount = ValueAnimator.INFINITE
        repeatMode = ValueAnimator.RESTART
        interpolator = LinearInterpolator()
        addUpdateListener { animation ->
            val phase = animation.animatedValue as Float
            // throttle: one invalidation per ~1% of the loop (≈600 ms)
            if (lastPhase.isNaN() || Math.abs(phase - lastPhase) >= 0.01f) {
                lastPhase = phase
                invalidateSelf()
            }
        }
    }

    init {
        paint.color = RAY_COLOR
        animator.start()
    }

    fun stop() {
        animator.cancel()
    }

    override fun draw(canvas: Canvas) {
        val bounds = bounds
        canvas.drawColor(BASE_COLOR)
        if (bounds.isEmpty) return
        val width = bounds.width().toFloat()
        val height = bounds.height().toFloat()
        val diagonal = width + height
        val sweep = diagonal * 1.4f
        val phase = (animator.animatedValue as? Float) ?: 0f

        canvas.save()
        // a slight tilt turns columns into depth beams
        canvas.rotate(-12f, width / 2f, height / 2f)
        val bands = arrayOf(
            floatArrayOf(0.13f, 10f, 1.00f, 0.00f),
            floatArrayOf(0.085f, 8f, 0.63f, 0.42f),
            floatArrayOf(0.06f, 6f, 0.82f, 0.71f),
        )
        for (band in bands) {
            val widthFactor = band[0]
            paint.alpha = band[1].toInt()
            val speed = band[2]
            val offset = band[3]
            val position = ((phase * speed + offset) % 1f) * sweep - diagonal * 0.2f
            val left = position - diagonal * widthFactor / 2f
            canvas.drawRect(
                left, -height * 0.4f,
                left + diagonal * widthFactor, height * 1.4f, paint
            )
        }
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/**
 * Install the directional window backdrop for the active interface palette:
 * «Обсидиан» gets the static grain, «Бездна» gets the drifting light
 * pillars. Everything else keeps the plain theme window background.
 * Returns the animated drawable (if any) so the caller can stop its
 * animator in onDestroy; null when the backdrop is static or absent.
 */
fun Window.attachDirectionalBackdrop(): AbyssRaysDrawable? {
    val backdrop = when (DataStore.interfacePalette) {
        PALETTE_OBSIDIAN -> ObsidianGrainDrawable()
        PALETTE_ABYSS -> AbyssRaysDrawable()
        else -> null
    } ?: return null
    setBackgroundDrawable(backdrop)
    return backdrop as? AbyssRaysDrawable
}
