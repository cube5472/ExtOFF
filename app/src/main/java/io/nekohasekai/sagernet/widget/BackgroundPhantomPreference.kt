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
 * NextClave: background phantom preference. Lets the user pick the tiled
 * marker-text watermark drawn over the profile list (PhantomView in
 * layout_group.xml/layout_group_list.xml): "vless/xhttp", "xray",
 * "мертвый интернет", "не тупи в настройках", "хуевый прокси",
 * "люблю Яндекс" or the graffiti "NextClave"
 * — several copies of the chosen inscription cover the screen — plus two
 * calibration knobs — visibility (draw opacity) and size. The dialog
 * carries a large live preview driven by a real PhantomView laid over
 * miniature fake cards: tapping a motif and dragging the knobs redraws it
 * instantly, so what you calibrate is what the profiles screen will look
 * like. Nothing is persisted until "Apply"; afterwards every live
 * PhantomView is refreshed through PhantomView.notifyStoreChanged(), so
 * the profiles screen updates without even an activity recreation.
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
            Row(PhantomView.PHANTOM_VLESS_XHTTP, R.string.background_phantom_vless_xhttp),
            Row(PhantomView.PHANTOM_XRAY, R.string.background_phantom_xray),
            Row(PhantomView.PHANTOM_DEAD_INTERNET, R.string.background_phantom_dead_internet),
            Row(PhantomView.PHANTOM_DONT_STALL, R.string.background_phantom_dont_stall),
            Row(PhantomView.PHANTOM_CRAPPY_PROXY, R.string.background_phantom_crappy_proxy),
            Row(PhantomView.PHANTOM_LOVE_YANDEX, R.string.background_phantom_love_yandex),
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
            if (index in PhantomView.PHANTOM_VLESS_XHTTP..PhantomView.PHANTOM_LOVE_YANDEX) {
                honestSwatch(index)
            } else {
                // OFF or a corrupted id (older builds persisted the scale
                // value into the id key, e.g. 106): show the empty swatch
                offSwatch()
            }
        )
        widgetFrame.visibility = View.VISIBLE
    }

    // miniature replica of a profile card for the honest preview:
    // translucent surface, accent outline, title bar + two text lines
    private fun fakeCard(): LinearLayout {
        fun bar(widthDp: Int, heightDp: Int, alpha: Int): View {
            return View(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    dp2px(widthDp), dp2px(heightDp)
                ).apply { bottomMargin = dp2px(7) }
                background = GradientDrawable().apply {
                    cornerRadius = dp2px(3).toFloat()
                    setColor(Color.argb(alpha, 255, 255, 255))
                }
            }
        }
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp2px(54)
            ).apply { bottomMargin = dp2px(6) }
            setPadding(dp2px(10), dp2px(8), dp2px(10), dp2px(8))
            background = GradientDrawable().apply {
                cornerRadius = dp2px(10).toFloat()
                setColor(Color.argb(22, 255, 255, 255))
                setStroke(dp2px(1), accent())
            }
            addView(bar(96, 9, 110))
            addView(bar(150, 7, 60))
            addView(bar(110, 7, 60))
        }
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

        // a corrupted id (older builds persisted the scale value into
        // this key, e.g. 106) must open the dialog with "Off" selected,
        // never with nothing highlighted
        currentId = DataStore.backgroundPhantom
            .takeIf { it in PhantomView.PHANTOM_OFF..PhantomView.PHANTOM_LOVE_YANDEX }
            ?: PhantomView.PHANTOM_OFF
        currentOpacity = DataStore.backgroundPhantomOpacity
            .coerceIn(0, PhantomView.MAX_OPACITY_PERCENT)
        currentScale = DataStore.backgroundPhantomScale
            .coerceIn(PhantomView.MIN_SCALE_PERCENT, PhantomView.MAX_SCALE_PERCENT)

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        // honest live preview: two miniature fake cards under a real
        // PhantomView overlay — exactly how the profiles screen renders it
        // now, so the knobs calibrate the real look, not an abstract box.
        // preview* props are pre-seeded: they survive the dialog view's
        // onAttachedToWindow (which otherwise re-reads the persisted values
        // and clobbers the live state)
        val preview = PhantomView(context).apply {
            previewId = currentId
            previewOpacityPercent = currentOpacity
            previewScalePercent = currentScale
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp2px(150)
            )
        }
        val fakeCards = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp2px(10), dp2px(10), dp2px(10), 0)
        }
        repeat(2) { fakeCards.addView(fakeCard()) }
        val previewPanel = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp2px(4), 0, dp2px(8)) }
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp2px(12).toFloat()
                setColor(context.getColorAttr(android.R.attr.colorBackground))
                setStroke(dp2px(1), context.getColorAttr(android.R.attr.textColorSecondary))
            }
            addView(
                fakeCards, FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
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

        // knob: size (stored 40..120, seekbar range 0..80)
        scaleLabel = knobLabel()
        container.addView(scaleLabel)
        container.addView(
            seekBar(
                PhantomView.MAX_SCALE_PERCENT - PhantomView.MIN_SCALE_PERCENT,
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
                // Each value MUST go into its OWN key. Preference.persistInt()
                // always writes THIS preference's single key, so the previous
                // three persistInt calls collapsed id/opacity/scale into one
                // int: backgroundPhantom ended up holding the scale (e.g. 106)
                // and the opacity/scale keys were never written at all —
                // nothing rendered and the dialog looked "reset". Direct
                // DataStore writes hit the same configuration store the
                // preference itself reads.
                DataStore.backgroundPhantom = currentId
                DataStore.backgroundPhantomOpacity = currentOpacity
                DataStore.backgroundPhantomScale = currentScale
                // redraw every live store-driven PhantomView right away —
                // the profiles screen updates even without the activity
                // recreation that callChangeListener triggers
                PhantomView.notifyStoreChanged()
                callChangeListener(currentId)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}
