/******************************************************************************
 *                                                                            *
 * Copyright (C) 2021 Matsuri authors                                         *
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
import android.content.res.Resources
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.content.res.TypedArrayUtils
import androidx.core.graphics.drawable.DrawableCompat
import androidx.core.view.setPadding
import androidx.core.widget.NestedScrollView
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import com.google.android.flexbox.FlexWrap
import com.google.android.flexbox.FlexboxLayout
import com.google.android.flexbox.JustifyContent
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.ktx.dp2px
import io.nekohasekai.sagernet.ktx.getColorAttr
import io.nekohasekai.sagernet.utils.Theme
import kotlin.math.roundToInt

@SuppressLint("RestrictedApi")
class ColorPickerPreference
@JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = TypedArrayUtils.getAttr(
        context,
        androidx.preference.R.attr.editTextPreferenceStyle,
        android.R.attr.editTextPreferenceStyle
    )
) : Preference(
    context, attrs, defStyle
) {

    var inited = false

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)

        val widgetFrame = holder.findViewById(android.R.id.widget_frame) as LinearLayout

        if (!inited) {
            inited = true
            // NextClave (accent precision): the theme circle must show the
            // THEME's own color. The themed context resolves AFTER the
            // runtime overlays were applied, so before the fix this circle
            // drifted to the chosen accent palette color and all three
            // palette rows showed the same dot. Resolve from the raw theme
            // style chain instead.
            var color = Theme.rawStyleColor(
                context, android.R.attr.colorPrimary,
                context.getColorAttr(android.R.attr.colorPrimary)
            )
            if (color == ContextCompat.getColor(context, R.color.white)) {
                color = ContextCompat.getColor(context, R.color.material_light_black)
            }

            widgetFrame.addView(
                getImageViewAtColor(
                    color,
                    36,
                    0
                )
            )
            widgetFrame.visibility = View.VISIBLE
        }
    }

    fun getImageViewAtColor(color: Int, sizeDp: Int, paddingDp: Int): ImageView {
        // dp to pixel
        val factor = context.resources.displayMetrics.density
        val size = (sizeDp * factor).roundToInt()
        val paddingSize = (paddingDp * factor).roundToInt()

        return ImageView(context).apply {
            layoutParams = ViewGroup.LayoutParams(size, size)
            setPadding(paddingSize)
            setImageDrawable(getColor(resources, color))
        }
    }

    fun getColor(res: Resources, color: Int): Drawable {
        val drawable = ResourcesCompat.getDrawable(
            res,
            R.drawable.ic_baseline_fiber_manual_record_24,
            null
        )!!
        DrawableCompat.setTint(drawable.mutate(), color)
        return drawable
    }

    override fun onClick() {
        super.onClick()

        lateinit var dialog: AlertDialog

        val flexbox = FlexboxLayout(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            flexWrap = FlexWrap.WRAP
            justifyContent = JustifyContent.SPACE_BETWEEN

            // NextClave: the material color grid (the "traffic light" — 20
            // bright swatches mapping to themes RED..BLACK) is retired from
            // this picker; the coal themes are the only choices now. Legacy
            // persisted values (1..21) still resolve through Theme.getTheme()
            // with their own styles untouched, so nothing breaks for an old
            // install - the dialog simply no longer offers the bright set.
            // ExtPoint coal themes: black circle with colored outline
            val coalThemes = listOf(
                io.nekohasekai.sagernet.utils.Theme.COAL_TURQUOISE to ContextCompat.getColor(context, R.color.coal_turquoise),
                io.nekohasekai.sagernet.utils.Theme.COAL_PINK to ContextCompat.getColor(context, R.color.coal_pink),
                io.nekohasekai.sagernet.utils.Theme.COAL_BLACK to ContextCompat.getColor(context, R.color.coal_green),
            )
            for ((id, color) in coalThemes) {
                val inner = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.BLACK)
                    setStroke(dp2px(4), color)
                }
                // the near-black outline of the coal black swatch needs a hairline
                // gray ring to stay visible/selectable inside the dark dialog
                val drawable = if (id == io.nekohasekai.sagernet.utils.Theme.COAL_BLACK) {
                    val ring = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.TRANSPARENT)
                        setStroke(dp2px(1), Color.parseColor("#6B6B6B"))
                    }
                    LayerDrawable(arrayOf(ring, inner)).apply {
                        setLayerInset(1, dp2px(1), dp2px(1), dp2px(1), dp2px(1))
                    }
                } else {
                    inner
                }
                val view = ImageView(context).apply {
                    layoutParams = ViewGroup.LayoutParams(dp2px(64), dp2px(64))
                    setImageDrawable(drawable)
                    setOnClickListener {
                        persistInt(id)
                        dialog.dismiss()
                        callChangeListener(id)
                    }
                }
                addView(view)
            }
        }

        val scrollView = NestedScrollView(context).apply {
            setPadding(dp2px(16), dp2px(16), dp2px(16), 0)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            addView(flexbox)
        }

        dialog = MaterialAlertDialogBuilder(context).setTitle(title)
            .setView(scrollView)
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}