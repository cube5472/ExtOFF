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

package io.nekohasekai.sagernet.widget

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.res.ResourcesCompat
import androidx.core.content.res.TypedArrayUtils
import androidx.core.graphics.drawable.DrawableCompat
import androidx.core.widget.NestedScrollView
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.ktx.dp2px
import io.nekohasekai.sagernet.ktx.getColorAttr

/**
 * NextClave: interface palette preference. Lets the user layer one of the
 * calm dark palettes (Coffee, Dusty rose, Pine, Midnight) and the four
 * directional dark themes (Obsidian, Abyss, Ember, Moonstone) over the
 * active coal theme: the palette repaints the surfaces (window background,
 * cards, app bar, navigation bar, item shapes) and — when no explicit accent
 * shade is selected — supplies its own muted accent. 0 = standard coal
 * surfaces. Applied by Theme.applyInterfacePalette on every themed
 * activity/dialog, only while a dark-only (coal) theme is active.
 */
@SuppressLint("RestrictedApi")
class InterfacePalettePreference
@JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = TypedArrayUtils.getAttr(
        context,
        androidx.preference.R.attr.editTextPreferenceStyle,
        android.R.attr.editTextPreferenceStyle
    )
) : Preference(
    context, attrs, defStyle
) {

    private class Row(val nameRes: Int, val accentRes: Int, val tones: IntArray)

    companion object {
        // Palette identity tones (dark -> light), shown as preview swatches;
        // these are fixed design tokens, not theme-dependent resources.
        private val COFFEE_TONES = intArrayOf(
            0xFF20140F.toInt(), 0xFF4A3026.toInt(), 0xFF8A6454.toInt(),
            0xFFD1B5A6.toInt(), 0xFFF7EAE1.toInt(),
        )
        private val MAUVE_TONES = intArrayOf(
            0xFF3E3239.toInt(), 0xFF6B5560.toInt(), 0xFF9E8189.toInt(),
            0xFFC7A9A3.toInt(), 0xFFE8D2C4.toInt(), 0xFFF7EFE7.toInt(),
        )
        private val PINE_TONES = intArrayOf(
            0xFF051F20.toInt(), 0xFF0B2B26.toInt(), 0xFF163832.toInt(),
            0xFF235347.toInt(), 0xFF8EB69B.toInt(), 0xFFDAF1DE.toInt(),
        )
        private val MIDNIGHT_TONES = intArrayOf(
            0xFF06141B.toInt(), 0xFF11212D.toInt(), 0xFF253745.toInt(),
            0xFF4A5C6A.toInt(), 0xFF9BA8AB.toInt(), 0xFFCCD0CF.toInt(),
        )
        private val OBSIDIAN_TONES = intArrayOf(
            0xFF05070B.toInt(), 0xFF0E141B.toInt(), 0xFF1B2733.toInt(),
            0xFF86B29A.toInt(), 0xFFC6A66B.toInt(), 0xFFC98B7D.toInt(),
        )
        private val ABYSS_TONES = intArrayOf(
            0xFF060B12.toInt(), 0xFF0B1420.toInt(), 0xFF16283A.toInt(),
            0xFF6FB3A2.toInt(), 0xFFC0A57B.toInt(), 0xFFC98B7D.toInt(),
        )
        private val EMBER_TONES = intArrayOf(
            0xFF0C0F13.toInt(), 0xFF12171D.toInt(), 0xFF1E2530.toInt(),
            0xFFD4A574.toInt(), 0xFFC6A66B.toInt(), 0xFFB96F5F.toInt(),
        )
        private val MOONSTONE_TONES = intArrayOf(
            0xFF0A0C0F.toInt(), 0xFF101318.toInt(), 0xFF1A212B.toInt(),
            0xFFE6EAEE.toInt(), 0xFFA8967F.toInt(), 0xFFA8837B.toInt(),
        )
    }

    private val rows = listOf(
        Row(R.string.interface_palette_coffee, R.color.interface_coffee_accent, COFFEE_TONES),
        Row(R.string.interface_palette_mauve, R.color.interface_mauve_accent, MAUVE_TONES),
        Row(R.string.interface_palette_pine, R.color.interface_pine_accent, PINE_TONES),
        Row(R.string.interface_palette_midnight, R.color.interface_midnight_accent, MIDNIGHT_TONES),
        Row(R.string.interface_palette_obsidian, R.color.interface_obsidian_accent, OBSIDIAN_TONES),
        Row(R.string.interface_palette_abyss, R.color.interface_abyss_accent, ABYSS_TONES),
        Row(R.string.interface_palette_ember, R.color.interface_ember_accent, EMBER_TONES),
        Row(R.string.interface_palette_moonstone, R.color.interface_moonstone_accent, MOONSTONE_TONES),
    )

    private fun defaultSwatch(): ImageView {
        // mirrors the accent palette "theme default" swatch:
        // black circle with the current accent ring
        return ImageView(context).apply {
            layoutParams = ViewGroup.LayoutParams(dp2px(36), dp2px(36))
            setImageDrawable(GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.BLACK)
                setStroke(dp2px(2), context.getColorAttr(android.R.attr.colorPrimary))
            })
        }
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)

        val widgetFrame = holder.findViewById(android.R.id.widget_frame) as LinearLayout
        widgetFrame.removeAllViews()

        val index = DataStore.interfacePalette
        val drawable = if (index in 1..rows.size) {
            val color = ResourcesCompat.getColor(
                context.resources, rows[index - 1].accentRes, null
            )
            ResourcesCompat.getDrawable(
                context.resources,
                R.drawable.ic_baseline_fiber_manual_record_24,
                null
            )!!.apply { DrawableCompat.setTint(this.mutate(), color) }
        } else {
            null
        }

        widgetFrame.addView(
            if (drawable != null) {
                ImageView(context).apply {
                    layoutParams = ViewGroup.LayoutParams(dp2px(36), dp2px(36))
                    setImageDrawable(drawable)
                }
            } else {
                defaultSwatch()
            }
        )
        widgetFrame.visibility = View.VISIBLE
    }

    private fun rowLabel(text: String): TextView {
        // NextClave: the label occupies its own full-width line ABOVE the
        // tone row. Sharing the line with six 30dp swatches left the label
        // ~70dp on narrow screens and long names ("Пыльная роза", "Полночь")
        // wrapped into one-letter-per-line stacks.
        return TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(context.getColorAttr(android.R.attr.textColorPrimary))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp2px(4)
            }
            this.text = text
        }
    }

    private fun paletteColumn(label: String, swatches: List<ImageView>): LinearLayout {
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setPadding(0, dp2px(6), 0, dp2px(6))
        }
        column.addView(rowLabel(label))
        val toneRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        swatches.forEach { toneRow.addView(it) }
        column.addView(toneRow)
        return column
    }

    private fun swatchView(color: Int): ImageView {
        return ImageView(context).apply {
            val density = context.resources.displayMetrics.density
            layoutParams = LinearLayout.LayoutParams(dp2px(30), dp2px(30)).apply {
                marginEnd = dp2px(6)
            }
            setImageDrawable(GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(color)
                setStroke(dp2px(1), 0x33808080)
            })
        }
    }

    @SuppressLint("SetTextI18n")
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

        // "standard coal surfaces" row — mirrors the accent palette default
        val defaultSwatch = defaultSwatch()
        defaultSwatch.setOnClickListener {
            persistInt(0)
            dialog.dismiss()
            callChangeListener(0)
        }
        container.addView(
            paletteColumn(
                context.getString(R.string.interface_palette_default),
                listOf(defaultSwatch)
            )
        )

        rows.forEachIndexed { rowIndex, row ->
            val swatches = row.tones.map { color ->
                swatchView(color).apply {
                    setOnClickListener {
                        persistInt(rowIndex + 1)
                        dialog.dismiss()
                        callChangeListener(rowIndex + 1)
                    }
                }
            }
            container.addView(
                paletteColumn(context.getString(row.nameRes), swatches)
            )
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
