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
import io.nekohasekai.sagernet.utils.Theme

/**
 * NextClave: interface palette preference. Lets the user layer one of the
 * calm dark palettes (Coffee, Dusty rose, Pine, Midnight) and the four
 * directional dark themes (Obsidian, Abyss, Ember, Moonstone) over the
 * active coal theme: the palette repaints the surfaces (window background,
 * cards, app bar, navigation bar, item shapes) and - when no explicit accent
 * shade is selected - supplies its own muted accent. 0 = standard coal
 * surfaces. Applied by Theme.applyInterfacePalette on every themed
 * activity/dialog, only while a dark-only (coal) theme is active.
 *
 * Accuracy rules for the preview swatches - they must show what the
 * selection WILL render, never a static design token:
 *  - every circle is resolved from the same resource the applied overlay
 *    sets: [background] [surface] [card shape] [state ok] [state fail]
 *    [accent];
 *  - the accent circle shows the EFFECTIVE accent: while an explicit coal
 *    accent shade is chosen, Theme.applyInterfacePalette skips the palette
 *    accent overlay and the shade stays - the preview reflects that instead
 *    of advertising the palette's own accent;
 *  - on themes that are not dark-only the palette is not applied at all,
 *    and every row then honestly shows the current, unchanged look.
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

    // One Row per palette; every field is a resource the applied overlay
    // actually sets (values/interface_palettes.xml), so the preview can not
    // drift from the real colors anymore. Non-directional palettes do not
    // override the state colors - they keep the graphite base values
    // (ThemeOverlay.NextClave.StateColorsBase), encoded here as null.
    private class Row(
        val nameRes: Int,
        val bgRes: Int,
        val surfaceRes: Int,
        val shapeRes: Int,
        val accentRes: Int,
        val okRes: Int?,
        val failRes: Int?,
    )

    private val rows = listOf(
        Row(
            R.string.interface_palette_coffee,
            R.color.interface_coffee_bg, R.color.interface_coffee_surface,
            R.color.interface_coffee_shape, R.color.interface_coffee_accent,
            null, null
        ),
        Row(
            R.string.interface_palette_mauve,
            R.color.interface_mauve_bg, R.color.interface_mauve_surface,
            R.color.interface_mauve_shape, R.color.interface_mauve_accent,
            null, null
        ),
        Row(
            R.string.interface_palette_pine,
            R.color.interface_pine_bg, R.color.interface_pine_surface,
            R.color.interface_pine_shape, R.color.interface_pine_accent,
            null, null
        ),
        Row(
            R.string.interface_palette_midnight,
            R.color.interface_midnight_bg, R.color.interface_midnight_surface,
            R.color.interface_midnight_shape, R.color.interface_midnight_accent,
            null, null
        ),
        Row(
            R.string.interface_palette_obsidian,
            R.color.interface_obsidian_bg, R.color.interface_obsidian_surface,
            R.color.interface_obsidian_shape, R.color.interface_obsidian_accent,
            R.color.interface_obsidian_state_ok, R.color.interface_obsidian_state_fail
        ),
        Row(
            R.string.interface_palette_abyss,
            R.color.interface_abyss_bg, R.color.interface_abyss_surface,
            R.color.interface_abyss_shape, R.color.interface_abyss_accent,
            R.color.interface_abyss_state_ok, R.color.interface_abyss_state_fail
        ),
        Row(
            R.string.interface_palette_ember,
            R.color.interface_ember_bg, R.color.interface_ember_surface,
            R.color.interface_ember_shape, R.color.interface_ember_accent,
            R.color.interface_ember_state_ok, R.color.interface_ember_state_fail
        ),
        Row(
            R.string.interface_palette_moonstone,
            R.color.interface_moonstone_bg, R.color.interface_moonstone_surface,
            R.color.interface_moonstone_shape, R.color.interface_moonstone_accent,
            R.color.interface_moonstone_state_ok, R.color.interface_moonstone_state_fail
        ),
    )

    // ============ accuracy helpers ============

    // Explicit coal accent shade chosen: Theme.applyCoalAccent wins over
    // every palette accent overlay (applyInterfacePalette skips its accent
    // overlay while coalAccent >= 1, on dark-only themes only).
    private fun explicitCoalAccentActive(): Boolean =
        DataStore.coalAccent in 1..Theme.coalAccentStyleCount && Theme.isDarkOnlyTheme()

    // NextClave (accent precision): the explicit accent shade, read RAW
    // from the palette array. The themed context's colorPrimary no longer
    // mirrors it: since the precision fix the accent overlays scope their
    // colors to coalAccentColor and never touch colorPrimary.
    private fun currentAccent(): Int {
        val ta = context.resources.obtainTypedArray(R.array.coal_accent_colors)
        val color = if (DataStore.coalAccent in 1..ta.length()) {
            ta.getColor(DataStore.coalAccent - 1, 0)
        } else 0
        ta.recycle()
        return color
    }

    // The theme's own accent from the raw style chain (no runtime overlays).
    private fun themeAccentRaw(): Int = Theme.rawStyleColor(
        context, R.attr.coalAccentColor,
        context.getColorAttr(R.attr.coalAccentColor)
    )

    // Resolves an attribute from the ACTIVE THEME STYLE CHAIN only - the way
    // index 0 actually renders: the interface palette overlays are applied
    // at runtime with Theme.applyStyle and are not part of that chain, so
    // this sees the coal theme underneath, palette-free.
    private fun coalStyleColor(attr: Int, fallback: Int): Int {
        val typedArray = context.obtainStyledAttributes(
            null, intArrayOf(attr), 0, Theme.getTheme()
        )
        val color = typedArray.getColor(0, fallback)
        typedArray.recycle()
        return color
    }

    // The accent the UI will really end up with after applying palette
    // paletteIndex (0 = default).
    private fun effectiveAccent(paletteIndex: Int): Int = when {
        // not a dark-only theme: the accent palette is never applied there,
        // the UI keeps the raw theme accent
        !Theme.isDarkOnlyTheme() -> themeAccentRaw()
        // an explicit coal accent shade wins over every palette accent
        explicitCoalAccentActive() -> currentAccent()
        // default row: the coal theme's own accent (raw style chain)
        paletteIndex == 0 -> coalStyleColor(R.attr.coalAccentColor, themeAccentRaw())
        else -> ResourcesCompat.getColor(
            context.resources, rows[paletteIndex - 1].accentRes, null
        )
    }

    // What index 0 ("standard coal surfaces") really looks like right now:
    // the coal theme's own surfaces, the graphite base state colors
    // (ThemeOverlay.NextClave.StateColorsBase is always applied) and the
    // effective accent.
    private fun defaultRowColors(): IntArray {
        val background = coalStyleColor(android.R.attr.colorBackground, 0xFF14181D.toInt())
        val surface = coalStyleColor(
            com.google.android.material.R.attr.colorSurface, background
        )
        val shape = coalStyleColor(
            com.google.android.material.R.attr.itemShapeFillColor, surface
        )
        return intArrayOf(
            background,
            surface,
            shape,
            ResourcesCompat.getColor(
                context.resources, R.color.interface_graphite_state_ok, null
            ),
            ResourcesCompat.getColor(
                context.resources, R.color.interface_graphite_state_fail, null
            ),
            effectiveAccent(0),
        )
    }

    // What paletteIndex really looks like on the active coal theme: the same
    // color resources its overlay sets, plus the effective accent.
    private fun paletteRowColors(paletteIndex: Int): IntArray {
        val row = rows[paletteIndex - 1]
        fun color(res: Int): Int = ResourcesCompat.getColor(context.resources, res, null)
        return intArrayOf(
            color(row.bgRes),
            color(row.surfaceRes),
            color(row.shapeRes),
            color(row.okRes ?: R.color.interface_graphite_state_ok),
            color(row.failRes ?: R.color.interface_graphite_state_fail),
            effectiveAccent(paletteIndex),
        )
    }

    // On themes that are not dark-only the palette is not applied at all -
    // every row then shows the unchanged current look, exactly as picking
    // it would behave.
    private fun previewColors(paletteIndex: Int): IntArray = when {
        paletteIndex == 0 || !Theme.isDarkOnlyTheme() -> defaultRowColors()
        else -> paletteRowColors(paletteIndex)
    }

    private fun defaultSwatch(): ImageView {
        // mirrors the accent palette "theme default" swatch:
        // black circle with the current accent ring
        return ImageView(context).apply {
            layoutParams = ViewGroup.LayoutParams(dp2px(36), dp2px(36))
            setImageDrawable(GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.BLACK)
                setStroke(
                    dp2px(2), Theme.rawStyleColor(
                        context, android.R.attr.colorPrimary,
                        context.getColorAttr(android.R.attr.colorPrimary)
                    )
                )
            })
        }
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)

        val widgetFrame = holder.findViewById(android.R.id.widget_frame) as LinearLayout
        widgetFrame.removeAllViews()

        val index = DataStore.interfacePalette
        // The dot shows the accent the selection will really produce: the
        // palette's own accent only while no explicit coal accent shade
        // wins; on themes that are not dark-only nothing is applied, so the
        // default swatch is shown.
        val drawable = if (Theme.isDarkOnlyTheme() && index in 1..rows.size) {
            val color = effectiveAccent(index)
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

        // index 0 row: what "standard coal surfaces" actually renders right
        // now, with the same six-circle semantics as every palette row.
        container.addView(
            paletteColumn(
                context.getString(R.string.interface_palette_default),
                previewColors(0).map { color ->
                    swatchView(color).apply {
                        setOnClickListener {
                            persistInt(0)
                            dialog.dismiss()
                            callChangeListener(0)
                        }
                    }
                }
            )
        )

        rows.forEachIndexed { rowIndex, row ->
            container.addView(
                paletteColumn(
                    context.getString(row.nameRes),
                    previewColors(rowIndex + 1).map { color ->
                        swatchView(color).apply {
                            setOnClickListener {
                                persistInt(rowIndex + 1)
                                dialog.dismiss()
                                callChangeListener(rowIndex + 1)
                            }
                        }
                    }
                )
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
