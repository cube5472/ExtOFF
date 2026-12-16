/******************************************************************************
 *                                                                            *
 * NextClave: background phantom preference                                   *
 *                                                                            *
 * This program is free software: you can redistribute it and/or modify       *
 * it under the terms of the GNU General Public License as published by       *
 * the Free Software Foundation, either version 3 of the License, or          *
 *  (at your option) any later version.                                       *
 *                                                                            *
 ******************************************************************************/
package io.nekohasekai.sagernet.widget

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.content.res.TypedArrayUtils
import androidx.core.widget.NestedScrollView
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.ktx.dp2px
import io.nekohasekai.sagernet.ktx.getColorAttr

/**
 * NextClave: background phantom preference. Lets the user pick the large
 * watermark drawn behind the profile cards (PhantomView in
 * layout_group.xml): broken glass, city, forest, gears or the graffiti
 * "NextClave", plus two calibration knobs — visibility (draw opacity) and
 * size. The dialog carries a large live preview driven by a real
 * PhantomView: tapping a motif and dragging the knobs redraws it instantly,
 * so what you calibrate is what you get. Nothing is persisted until
 * "Apply"; the settings screen recreates the activity afterwards and every
 * GroupFragment re-inflates with the new watermark.
 */
@SuppressLint("RestrictedApi")
class BackgroundPhantomPreference
@JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = TypedArrayUtils.getAttr(
        context,
        androidx.preference.R.attr.editTextPreferenceStyle,
        android.R.attr.editTextPreferenceStyle
    )
) : Preference(
    context, attrs, defStyle
) {

    private class Row(val id: Int, val nameRes: Int)

    companion object {
        private val ROWS = listOf(
            Row(PhantomView.PHANTOM_OFF, R.string.background_phantom_off),
            Row(PhantomView.PHANTOM_BROKEN_GLASS, R.string.background_phantom_broken_glass),
            Row(PhantomView.PHANTOM_CITY, R.string.background_phantom_city),
            Row(PhantomView.PHANTOM_FOREST, R.string.background_phantom_forest),
            Row(PhantomView.PHANTOM_GEARS, R.string.background_phantom_gears),
            Row(PhantomView.PHANTOM_NEXTCLAVE, R.string.background_phantom_nextclave),
        )

        // mini swatches in the choice rows are thumbnails, not honest
        // previews — draw them strong enough to actually recognize the
        // artwork (the big preview in the same dialog shows the real look)
        private const val SWATCH_OPACITY_PERCENT = 70
    }

    // dialog state
    private var currentId = PhantomView.PHANTOM_OFF
    private var currentOpacity = PhantomView.DEFAULT_OPACITY_PERCENT
    private var currentScale = PhantomView.DEFAULT_SCALE_PERCENT
    private var previewView: PhantomView? = null
    private var opacityLabel: TextView? = null
    private var scaleLabel: TextView? = null
    private var rowViews = listOf<Pair<Int, TextView>>()

    // "off" preview: a calm empty ring, mirroring the accent palette's
    // black "theme default" swatch language
    private fun offSwatch(): ImageView {
        return ImageView(context).apply {
            layoutParams = ViewGroup.LayoutParams(dp2px(36), dp2px(36))
            setImageDrawable(GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.TRANSPARENT)
                setStroke(dp2px(2), context.getColorAttr(android.R.attr.textColorSecondary))
            })
        }
    }

    // live miniature of the phantom (thumbnail at boosted opacity)
    private fun phantomSwatch(id: Int): View {
        return PhantomView(context).apply {
            previewId = id
            previewOpacityPercent = SWATCH_OPACITY_PERCENT
            previewScalePercent = 100
            layoutParams = ViewGroup.LayoutParams(dp2px(36), dp2px(36))
        }
    }

    private fun honestSwatch(id: Int): View {
        // the small swatch on the settings row reflects the real calibration
        return PhantomView(context).apply {
            previewId = id
            previewOpacityPercent = DataStore.backgroundPhantomOpacity
            previewScalePercent = 100
            layoutParams = ViewGroup.LayoutParams(dp2px(36), dp2px(36))
        }
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)

        val widgetFrame = holder.findViewById(android.R.id.widget_frame) as LinearLayout
        widgetFrame.removeAllViews()

        val index = DataStore.backgroundPhantom
        widgetFrame.addView(
            if (index == PhantomView.PHANTOM_OFF) {
                offSwatch()
            } else {
                honestSwatch(index)
            }
        )
        widgetFrame.visibility = View.VISIBLE
    }

    private fun rowLabel(text: String): TextView {
        return TextView(context).apply {
            val density = context.resources.displayMetrics.density
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(context.getColorAttr(android.R.attr.textColorPrimary))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp2px(8)
            }
            setPadding(0, (6 * density).toInt(), 0, (6 * density).toInt())
            this.text = text
        }
    }

    private fun knobLabel(): TextView {
        return TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(context.getColorAttr(android.R.attr.textColorSecondary))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setPadding(0, dp2px(10), 0, dp2px(2))
        }
    }

    private fun accent(): Int = context.getColorAttr(androidx.appcompat.R.attr.colorPrimary)

    private fun seekBar(max: Int, value: Int, onMove: (Int) -> Unit): SeekBar {
        val accent = ColorStateList.valueOf(accent())
        return SeekBar(context).apply {
            this.max = max
            progress = value
            progressTintList = accent
            thumbTintList = accent
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                    if (fromUser) onMove(progress)
                }

                override fun onStartTrackingTouch(bar: SeekBar) {}
                override fun onStopTrackingTouch(bar: SeekBar) {}
            })
        }
    }

    private fun refreshRows() {
        rowViews.forEach { (id, label) ->
            if (id == currentId) {
                label.setTextColor(accent())
                label.setTypeface(null, Typeface.BOLD)
            } else {
                label.setTextColor(context.getColorAttr(android.R.attr.textColorPrimary))
                label.setTypeface(null, Typeface.NORMAL)
            }
        }
    }

    private fun refreshLabels() {
        opacityLabel?.text = context.getString(R.string.background_phantom_opacity) +
                " — $currentOpacity%"
        scaleLabel?.text = context.getString(R.string.background_phantom_scale) +
                " — $currentScale%"
    }

    private fun refreshPreview() {
        previewView?.setLive(currentId, currentOpacity, currentScale)
    }

    override fun onClick() {
        super.onClick()

        currentId = DataStore.backgroundPhantom
        currentOpacity = DataStore.backgroundPhantomOpacity
            .coerceIn(0, PhantomView.MAX_OPACITY_PERCENT)
        currentScale = DataStore.backgroundPhantomScale
            .coerceIn(PhantomView.MIN_SCALE_PERCENT, 100)

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        // live preview panel: a hairline card outline, the phantom inside
        // redraws on every knob move — calibration, not guesswork
        val preview = PhantomView(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp2px(150)
            )
            setPadding(dp2px(8), dp2px(8), dp2px(8), dp2px(8))
        }
        val previewPanel = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp2px(4), 0, dp2px(8)) }
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp2px(12).toFloat()
                setColor(Color.TRANSPARENT)
                setStroke(dp2px(1), context.getColorAttr(android.R.attr.textColorSecondary))
            }
            setPadding(dp2px(4), dp2px(4), dp2px(4), dp2px(4))
            addView(preview)
        }
        previewView = preview
        container.addView(previewPanel)

        // motif rows: whole row selects, thumbnail mirrors the artwork
        val builtRows = mutableListOf<Pair<Int, TextView>>()
        ROWS.forEach { row ->
            val label = rowLabel(context.getString(row.nameRes))
            val rowView = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                setPadding(0, dp2px(4), 0, dp2px(4))
                addView(label)
                val swatch = if (row.id == PhantomView.PHANTOM_OFF) {
                    offSwatch()
                } else {
                    phantomSwatch(row.id)
                }
                addView(swatch)
                setOnClickListener {
                    currentId = row.id
                    refreshRows()
                    refreshPreview()
                }
            }
            builtRows.add(row.id to label)
            container.addView(rowView)
        }
        rowViews = builtRows

        // knob: visibility
        opacityLabel = knobLabel()
        container.addView(opacityLabel)
        container.addView(
            seekBar(PhantomView.MAX_OPACITY_PERCENT, currentOpacity) { value ->
                currentOpacity = value
                refreshLabels()
                refreshPreview()
            }
        )

        // knob: size (stored 40..100, seekbar range 0..60)
        scaleLabel = knobLabel()
        container.addView(scaleLabel)
        container.addView(
            seekBar(
                100 - PhantomView.MIN_SCALE_PERCENT,
                currentScale - PhantomView.MIN_SCALE_PERCENT
            ) { value ->
                currentScale = PhantomView.MIN_SCALE_PERCENT + value
                refreshLabels()
                refreshPreview()
            }
        )

        refreshRows()
        refreshLabels()
        refreshPreview()

        val scrollView = NestedScrollView(context).apply {
            setPadding(dp2px(16), dp2px(12), dp2px(16), 0)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            addView(container)
        }

        MaterialAlertDialogBuilder(context).setTitle(title)
            .setView(scrollView)
            .setPositiveButton(R.string.background_phantom_apply) { _, _ ->
                persistInt(currentId)
                persistInt(currentOpacity)
                persistInt(currentScale)
                // the settings screen listens on this preference and
                // recreates the activity, redrawing the watermark
                callChangeListener(currentId)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}
