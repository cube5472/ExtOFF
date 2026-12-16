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
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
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
 * faint watermark drawn behind the profile cards (PhantomView in
 * layout_group.xml): broken glass, city, forest, gears or the graffiti
 * "NextClave". 0 = off. Each row carries a live miniature of the phantom
 * itself (a real PhantomView in preview mode), so what you pick is what
 * you get. Applied on recreate: the settings screen recreates the
 * activity on change, every GroupFragment re-inflates and the backdrop
 * redraws.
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
    }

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

    // live miniature of the phantom (draws the same art at preview alpha)
    private fun phantomSwatch(id: Int): View {
        return PhantomView(context).apply {
            previewId = id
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
                phantomSwatch(index)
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

    override fun onClick() {
        super.onClick()

        lateinit var dialog: AlertDialog

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        ROWS.forEach { row ->
            val rowView = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                setPadding(0, dp2px(6), 0, dp2px(6))
                addView(rowLabel(context.getString(row.nameRes)))
                // whole row picks the phantom; the swatch mirrors it
                val swatch = if (row.id == PhantomView.PHANTOM_OFF) {
                    offSwatch()
                } else {
                    phantomSwatch(row.id)
                }
                swatch.setOnClickListener {
                    persistInt(row.id)
                    dialog.dismiss()
                    callChangeListener(row.id)
                }
                addView(swatch)
            }
            container.addView(rowView)
        }

        val scrollView = NestedScrollView(context).apply {
            setPadding(dp2px(16), dp2px(16), dp2px(16), 0)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            addView(container)
        }

        dialog = MaterialAlertDialogBuilder(context).setTitle(title)
            .setView(scrollView)
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

}
