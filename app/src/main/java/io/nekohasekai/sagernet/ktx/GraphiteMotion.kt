/******************************************************************************
 *                                                                            *
 * Copyright (C) 2021 by nekohasekai <contact-sagernet@sekai.icu>             *
 *                                                                            *
 * This program is free software: you can redistribute it and/or modify       *
 * it under the terms of the GNU General Public License as published by       *
 * the Free Software Foundation, either version 3 of the License, or          *
 *  (at your option) any later version.                                       *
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
import android.view.View
import android.view.animation.PathInterpolator
import android.widget.TextView

import io.nekohasekai.sagernet.R

// NextClave "graphite" motion: two tiny, calm helpers shared by the main
// status line (StatsBar), the url-test counter overlay and the per-node
// latency captions. Damped timings only (110-260 ms), no bounce, no rainbow
// — color carries meaning, light carries state, movement stays quiet so the
// existing interface keeps its character.

// The Material "fast out, slow in" curve expressed as a framework
// PathInterpolator (API 21+): accelerate fast, settle slowly. Framework
// class — no extra dependency on the classpath, builds everywhere.
private val GRAPHITE_EASE = PathInterpolator(0.4f, 0f, 0.2f, 1f)

/**
 * Calm fade-in used for overlays that appear on demand (url-test counter).
 * The view sinks down 4dp while fading in, so it reads as "arriving",
 * not as an alarm. Cancels any running fade first, so repeated calls
 * (test restarted) never stack animations.
 */
fun View.graphiteFadeIn(duration: Long = 180L) {
    animate().cancel()
    alpha = 0f
    translationY = -(4f * resources.displayMetrics.density)
    visibility = View.VISIBLE
    animate()
        .alpha(1f)
        .translationY(0f)
        .setDuration(duration)
        .setInterpolator(GRAPHITE_EASE)
        .start()
}

/**
 * Smooth text color transition instead of an instant repaint. Used for the
 * latency captions in the proxy list: when a url-test result lands, the
 * caption glides from its previous color to the muted sage/terracotta tone
 * (260 ms). On plain rebinds the start and target colors are equal and the
 * call is a no-op, so recycling views never animates garbage.
 * A rebind during a running transition cancels it via the view tag
 * (R.id.graphite_color_anim) and retargets — no leaked animators, no color
 * snap on cancel (the next transition simply continues from the momentary
 * color).
 */
fun TextView.animateTextColor(to: Int, duration: Long = 260L) {
    val from = currentTextColor
    if (from == to) return
    (getTag(R.id.graphite_color_anim) as? ValueAnimator)?.cancel()
    val animator = ValueAnimator.ofArgb(from, to).apply {
        this.duration = duration
        interpolator = GRAPHITE_EASE
        addUpdateListener { update -> setTextColor(update.animatedValue as Int) }
        addListener(object : AnimatorListenerAdapter() {
            private var cancelled = false
            override fun onAnimationCancel(animation: Animator) {
                cancelled = true
            }
            override fun onAnimationEnd(animation: Animator) {
                if (!cancelled) setTextColor(to)
                setTag(R.id.graphite_color_anim, null)
            }
        })
    }
    setTag(R.id.graphite_color_anim, animator)
    animator.start()
}
