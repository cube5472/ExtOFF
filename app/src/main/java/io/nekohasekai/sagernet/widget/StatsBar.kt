/******************************************************************************
 *                                                                            *
 * Copyright (C) 2021 by nekohasekai <contact-sagernet@sekai.icu>             *
 * Copyright (C) 2021 by Max Lv <max.c.lv@gmail.com>                          *
 * Copyright (C) 2021 by Mygod Studio <contact-shadowsocks-android@mygod.be>  *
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
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.os.Build
import android.util.AttributeSet
import android.util.Patterns
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import android.widget.TextView
import androidx.appcompat.widget.TooltipCompat
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.doOnPreDraw
import com.google.android.material.bottomappbar.BottomAppBar
import com.google.android.material.shape.MaterialShapeDrawable
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.bg.BaseService
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.ProfileManager
import io.nekohasekai.sagernet.fmt.AbstractBean
import io.nekohasekai.sagernet.fmt.internal.BalancerBean
import io.nekohasekai.sagernet.ktx.*
import libexclavecore.Libexclavecore
import io.nekohasekai.sagernet.ui.MainActivity
import io.nekohasekai.sagernet.utils.FormatFileSizeCompat
import io.nekohasekai.sagernet.utils.Theme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.cancellation.CancellationException
import java.lang.ref.WeakReference
import java.net.InetAddress

class StatsBar @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null,
    defStyleAttr: Int = com.google.android.material.R.attr.bottomAppBarStyle,
) : BottomAppBar(context, attrs, defStyleAttr) {
    private var testJob: Job? = null
    private lateinit var statusText: TextView
    private lateinit var txText: TextView
    private lateinit var rxText: TextView
    private lateinit var behavior: YourBehavior

    // NextClave (directional): the static outline color (the current accent,
    // via coalBorderColor) and the palette glow color (statsBarGlowColor) —
    // while the VPN is connected the outline sways between a faint and a
    // fuller glow of that color (7 s breathe). Palettes without a glow keep
    // the static outline.
    private val strokeOutline: Int
    private val glowColor: Int
    private var glowAnimator: ValueAnimator? = null

    init {
        // NextClave: trace the panel outline (top edge, rounded corners and
        // the FAB cradle arc — the whole Material shape path) in the current
        // accent color, so the connection panel reads as one highlighted
        // element instead of a flat strip. coalBorderColor IS the accent on
        // coal themes (re-defined by every CoalAccent overlay) and is
        // transparent in themes without a border color — then no stroke is
        // drawn. The accent overlay is applied to the activity theme before
        // layout inflation (Theme.apply), so resolving here picks the
        // user-selected palette shade.
        // NextClave (directional): resolve through the attribute properly —
        // resolveAttribute() hands back a resource reference for @color/…
        // style items, so tv.data alone is a resource id, not an ARGB int.
        // safeColorAttr mirrors Utils.getColorAttr (resolve → resourceId →
        // getColor) and returns 0 when the attribute is absent.
        val shape = background as? MaterialShapeDrawable
        val outline = context.safeColorAttr(R.attr.coalBorderColor)
        if (shape != null && outline != 0) {
            shape.strokeWidth = 1.5f * resources.displayMetrics.density
            shape.strokeColor = ColorStateList.valueOf(outline)
        }
        strokeOutline = outline
        glowColor = context.safeColorAttr(R.attr.statsBarGlowColor)
    }

    companion object {
        // NextClave: last detected "flag + server address" line for the
        // currently selected profile, so it stays displayed after reconnects.
        private var cachedProfileId = 0L
        private var cachedAddressText: String? = null
        private var cachedCountryCode: String? = null

        // NextClave: scope for calls that may block forever inside JNI
        // (gomobile HTTP, binder, DNS) — see blockingTimeout().
        private val blockingScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    // NextClave: a coroutine timeout cannot interrupt a call that is already
    // blocked inside JNI — withTimeoutOrNull() around gomobile HTTP, binder
    // or DNS used to fire only AFTER the kernel gave up (minutes on a dead
    // node), so the status line stayed on "Testing…" forever. The blocking
    // work now runs in a dedicated IO scope while we merely await it:
    // await() is a suspension point, the deadline really fires and the stuck
    // call is simply abandoned (its thread frees when the OS unblocks it).
    // Returns null both on timeout and on a caught failure.
    private suspend fun <T> blockingTimeout(millis: Long, block: suspend () -> T?): T? {
        val deferred = blockingScope.async {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logs.w(e)
                null
            }
        }
        val result = try {
            withTimeoutOrNull(millis) { deferred.await() }
        } catch (e: CancellationException) {
            throw e // our own job was cancelled (e.g. state changed) — bail out
        } catch (e: Exception) {
            Logs.w(e)
            null
        }
        if (result == null && !deferred.isCompleted) deferred.cancel()
        return result
    }

    override fun getBehavior(): YourBehavior {
        if (!this::behavior.isInitialized) behavior = YourBehavior()
        return behavior
    }

    private val setNavigationBarColor = DataStore.setNavigationBarColor

    override fun performShow() {
        super.performShow()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !setNavigationBarColor
            && isNavigationBarAtBottom(this)) {
            val activity = context.findActivity<MainActivity>()!!
            val insetController = WindowInsetsControllerCompat(activity.window, activity.window.decorView)
            insetController.isAppearanceLightNavigationBars =
                if (DataStore.appTheme == Theme.BLACK) !Theme.usingNightMode() else false
        }
    }

    override fun performHide() {
        super.performHide()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !setNavigationBarColor
            && isNavigationBarAtBottom(this)) {
            val activity = context.findActivity<MainActivity>()!!
            val insetController = WindowInsetsControllerCompat(activity.window, activity.window.decorView)
            insetController.isAppearanceLightNavigationBars = !Theme.usingNightMode()
        }
    }

    private fun isNavigationBarAtBottom(view: View): Boolean {
        val insets = ViewCompat.getRootWindowInsets(view)!!
        val navigationBar = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
        return navigationBar.bottom > 0 && navigationBar.left == 0 && navigationBar.right == 0
    }

    class YourBehavior : Behavior() {
        private fun isNavigationBarAtBottom(child: View): Boolean {
            val insets = ViewCompat.getRootWindowInsets(child)!!
            val navigationBar = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            return navigationBar.bottom > 0 && navigationBar.left == 0 && navigationBar.right == 0
        }

        private val setNavigationBarColor = DataStore.setNavigationBarColor

        override fun onNestedScroll(
            coordinatorLayout: CoordinatorLayout, child: BottomAppBar, target: View,
            dxConsumed: Int, dyConsumed: Int, dxUnconsumed: Int, dyUnconsumed: Int,
            type: Int, consumed: IntArray,
        ) {
            super.onNestedScroll(
                coordinatorLayout,
                child,
                target,
                dxConsumed,
                dyConsumed + dyUnconsumed,
                dxUnconsumed,
                0,
                type,
                consumed
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !setNavigationBarColor
                && isNavigationBarAtBottom(child)) {
                val activity = child.context.findActivity<MainActivity>()!!
                val insetController = WindowInsetsControllerCompat(activity.window, activity.window.decorView)
                when {
                    dyConsumed + dyUnconsumed > 0 -> {
                        insetController.isAppearanceLightNavigationBars = !Theme.usingNightMode()
                    }
                    dyConsumed + dyUnconsumed < 0 -> {
                        insetController.isAppearanceLightNavigationBars =
                            if (DataStore.appTheme == Theme.BLACK) !Theme.usingNightMode() else false
                    }
                }
            }
        }
    }


    override fun setOnClickListener(l: OnClickListener?) {
        statusText = findViewById(R.id.status)
        txText = findViewById(R.id.tx)
        rxText = findViewById(R.id.rx)
        super.setOnClickListener(l)
    }

    // NextClave (graphite): fast-out/slow-in settle curve for the status
    // swap — framework PathInterpolator, the FastOutSlowIn easing itself.
    private val statusEase = PathInterpolator(0.4f, 0f, 0.2f, 1f)

    private fun setStatus(text: CharSequence) {
        if (!this::statusText.isInitialized) statusText = findViewById(R.id.status)
        val tv = statusText
        TooltipCompat.setTooltipText(this, text)
        if (tv.text.toString() == text.toString()) return
        // NextClave (graphite): calm line swap instead of an instant repaint.
        // The old line briefly fades out (110 ms), the new one fades back in
        // (210 ms) on the shared FastOutSlowIn curve. A rapid sequence of
        // updates just retargets the running fade (ViewPropertyAnimator is a
        // per-view singleton and withEndAction does not fire on cancel), so
        // connecting/testing/dead-node transitions never flicker or stack.
        tv.animate().cancel()
        tv.animate()
            .alpha(0f)
            .setDuration(110L)
            .setInterpolator(statusEase)
            .withEndAction {
                tv.text = text
                tv.animate()
                    .alpha(1f)
                    .setDuration(210L)
                    .setInterpolator(statusEase)
                    .start()
            }
            .start()
    }

    // NextClave (directional): outline breathing for the palettes that
    // define a glow color (statsBarGlowColor). The stroke color sways
    // between 24% and 56% alpha of the glow on a 7 s loop (3.5 s each way,
    // linear — a breathe reads best without an easing curve). Cancelled on
    // every state change away from Connected; repeated startGlow calls (fast
    // reconnects) just retarget the existing animator.
    private fun startGlow() {
        val shape = background as? MaterialShapeDrawable ?: return
        if (glowColor == 0) return
        glowAnimator?.cancel()
        glowAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 3_500L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            interpolator = LinearInterpolator()
            addUpdateListener { animation ->
                val t = animation.animatedValue as Float
                val alpha = (0x3C + 0x50 * t).toInt().coerceIn(0, 255)
                shape.strokeColor = ColorStateList.valueOf(
                    ColorUtils.setAlphaComponent(glowColor, alpha)
                )
            }
            start()
        }
    }

    private fun stopGlow() {
        glowAnimator?.cancel()
        glowAnimator = null
        if (strokeOutline != 0) {
            (background as? MaterialShapeDrawable)?.strokeColor =
                ColorStateList.valueOf(strokeOutline)
        }
    }

    fun changeState(state: BaseService.State) {
        if ((state == BaseService.State.Connected).also { hideOnScroll = it }) {
            // NextClave (directional): the palette aurora breathes only while
            // the node is actually connected.
            startGlow()
            doOnPreDraw {
                performShow()
                // NextClave: keep the detected node address visible across
                // reconnects instead of resetting to a generic "Connected".
                val cached = cachedAddressText?.takeIf { cachedProfileId == DataStore.selectedProxy }
                setStatus(cached ?: context.getText(R.string.vpn_connected))
            }
            isEnabled = true
        } else {
            // NextClave (directional): back to the static accent outline.
            stopGlow()
            doOnPreDraw {
                performHide()
            }
            testJob?.cancel()
            updateTraffic(0, 0)
            setStatus(
                context.getText(
                    when (state) {
                        BaseService.State.Connecting -> R.string.connecting
                        BaseService.State.Stopping -> R.string.stopping
                        else -> R.string.not_connected
                    }
                )
            )
        }
    }

    @SuppressLint("SetTextI18n")
    fun updateTraffic(txRate: Long, rxRate: Long) {
        txText.text = "▲  ${
            context.getString(
                R.string.speed, FormatFileSizeCompat.formatFileSize(context, txRate, DataStore.useIECUnit)
            )
        }"
        rxText.text = "▼  ${
            context.getString(
                R.string.speed, FormatFileSizeCompat.formatFileSize(context, rxRate, DataStore.useIECUnit)
            )
        }"
    }

    fun testConnection() {
        testJob?.cancel()
        val activity = context.findActivity<MainActivity>()!!
        // fix23: a timed-out test keeps running inside blockingScope -
        // the underlying binder/JNI call stays blocked for minutes on a
        // dead node and its abandoned coroutine used to pin the whole
        // MainActivity. Hand the coroutine only a WeakReference.
        val activityRef = WeakReference(activity)
        isEnabled = false
        setStatus(context.getText(R.string.connection_test_testing))
        testJob = runOnDefaultDispatcher {
            val elapsed = blockingTimeout(10_000L) {
                activityRef.get()?.urlTest()
            }
            onMainDispatcher {
                isEnabled = true
                if (elapsed == null || elapsed <= 0) {
                    // NextClave: the node never answered — say it plainly
                    // instead of hanging on "Testing…" (or burying the user
                    // in a useless error message).
                    setStatus(
                        if (SagerNet.started) "😵 " + context.getText(R.string.node_dead_label)
                        else context.getText(R.string.not_connected)
                    )
                } else {
                    setStatus(
                        context.getString(
                            if (DataStore.connectionTestURL.startsWith("https://", ignoreCase = true)) {
                                R.string.connection_test_available
                            } else {
                                R.string.connection_test_available_http
                            }, elapsed
                        )
                    )
                }
            }
        }
    }

    // NextClave: tap on the stats bar (and the auto-show on connect) resolve
    // the node's server address to an IP, look up its country for the flag
    // emoji and measure the latency. The result stays in the status line
    // (and is re-shown by changeState) until the profile changes.
    @SuppressLint("SetTextI18n")
    fun showNodeAddress() {
        testJob?.cancel()
        val activity = context.findActivity<MainActivity>()!!
        // fix23: same as testConnection - the abandoned coroutine of a
        // timed-out call must not pin MainActivity after it is closed.
        val activityRef = WeakReference(activity)
        isEnabled = false
        setStatus(context.getText(R.string.connection_test_testing))
        val profileId = DataStore.selectedProxy
        testJob = runOnDefaultDispatcher {
            // NextClave: for a balancer the service identifies the member
            // that actually carries the test connection (its traffic
            // counters grow) and returns the latency of that very
            // connection — one call, one test, so the ping and the
            // flag/IP always belong to the same node.
            var fixedPing: Int? = null
            var bean: AbstractBean? = try {
                ProfileManager.getProfile(profileId)?.requireBean()
            } catch (e: Exception) {
                Logs.w(e)
                null
            }
            if (bean is BalancerBean) {
                val (memberId, elapsed) = blockingTimeout(20_000L) {
                    activityRef.get()?.workingNodeInfo()
                } ?: (0L to -1)
                bean = if (memberId > 0L) {
                    try {
                        ProfileManager.getProfile(memberId)?.requireBean()
                    } catch (e: Exception) {
                        Logs.w(e)
                        null
                    }
                } else null
                fixedPing = elapsed.takeIf { it >= 0 }
            }

            // NextClave: one explicit latency measurement decides life or
            // death. If the node did not answer, the corpse is announced
            // immediately and every DNS/geo lookup is skipped — through a
            // dead tunnel (or with no usable direct network) they used to
            // blackhole for minutes and the status line just hung on
            // "Testing…".
            val ping = fixedPing ?: blockingTimeout(8_000L) {
                activityRef.get()?.urlTest()
            }
            if (ping == null || ping <= 0) {
                // the cached line for this profile is stale by definition
                cachedAddressText = cachedAddressText?.takeIf { cachedProfileId != profileId }
                onMainDispatcher {
                    isEnabled = true
                    setStatus("😵 " + context.getText(R.string.node_dead_label))
                }
                return@runOnDefaultDispatcher
            }
            val addressDeferred = async {
                try {
                    val b = bean ?: return@async null
                    val host = b.serverAddress?.trim().orEmpty()
                    if (host.isEmpty() || host == "127.0.0.1" || host == "localhost" || host == "::1") {
                        return@async null
                    }
                    val ip = if (Patterns.IP_ADDRESS.matcher(host).matches()) host
                    else blockingTimeout(4_000L) {
                        InetAddress.getAllByName(host).firstOrNull()?.hostAddress
                    } ?: return@async null
                    // NextClave: fresh lookup with several providers; if all
                    // of them fail, fall back to the country cached for this
                    // profile so the flag does not blink away.
                    val fresh = withTimeoutOrNull(12_000L) { lookupCountryCode(ip) }
                    if (fresh != null) {
                        cachedCountryCode = fresh
                        cachedProfileId = profileId
                    }
                    val country = fresh ?: cachedCountryCode?.takeIf { cachedProfileId == profileId }
                    ip to country
                } catch (e: Exception) {
                    Logs.w(e)
                    null
                }
            }
            val address = addressDeferred.await()
            val finalText = buildString {
                if (address != null) {
                    append(address.second?.let { flagEmoji(it) + " " }.orEmpty() + address.first)
                }
                if (ping != null) {
                    if (isNotEmpty()) append(" · ")
                    append(ping.toString() + " ms")
                }
            }
            onMainDispatcher {
                isEnabled = true
                if (finalText.isEmpty()) {
                    setStatus(context.getText(R.string.vpn_connected))
                } else {
                    setStatus(finalText)
                    cachedProfileId = profileId
                    cachedAddressText = finalText
                }
            }
        }
    }
    // NextClave: several free geo providers, each on its own HTTP client.
    // ip2location.io is the primary source: first through the tunnel (the
    // app's own direct network may be unusable), then the same API directly.
    // geojs.io and two more fallbacks follow. A single silent failure used
    // to lose the flag entirely.
    private suspend fun lookupCountryCode(ip: String): String? {
        // fix23: the geo HTTP calls block inside gomobile JNI; when they
        // outlive the outer timeout, their abandoned coroutines used to
        // retain this view (and through its context the whole activity).
        val selfRef = WeakReference(this)
        if (SagerNet.started && DataStore.startedProfile > 0) {
            blockingTimeout(6_000L) { selfRef.get()?.ip2LocationCountry(ip, viaTunnel = true) }?.let { return it }
        }
        blockingTimeout(6_000L) { selfRef.get()?.ip2LocationCountry(ip, viaTunnel = false) }?.let { return it }
        if (SagerNet.started && DataStore.startedProfile > 0) {
            blockingTimeout(6_000L) { selfRef.get()?.geojsCountry(ip, viaTunnel = true) }?.let { return it }
        }
        blockingTimeout(6_000L) { selfRef.get()?.geojsCountry(ip, viaTunnel = false) }?.let { return it }
        blockingTimeout(6_000L) { selfRef.get()?.ipApiCountry(ip) }?.let { return it }
        blockingTimeout(6_000L) { selfRef.get()?.ipWhoIsCountry(ip) }?.let { return it }
        return null
    }

    // ip2location.io answer: {"ip":"1.2.3.4","country_code":"US",...}.
    // The free no-key endpoint is limited (e.g. 1000 queries/day); on
    // overload it replies with an error object that has no "country_code",
    // so the parse below just returns null and the next provider is tried.
    private suspend fun ip2LocationCountry(ip: String, viaTunnel: Boolean): String? = try {
        val client = Libexclavecore.newHttpClient().apply {
            if (viaTunnel) {
                useUDS(SagerNet.deviceStorage.noBackupFilesDir.toString() + "/ipc.sock")
            }
        }
        val body = client.newRequest().apply {
            setURL("https://api.ip2location.io/?ip=$ip")
        }.execute().contentString
        parseJson(body).asJsonObject.get("country_code")?.asString
            ?.takeIf { it.length == 2 }?.uppercase()
    } catch (e: Exception) {
        Logs.w(e)
        null
    }

    private suspend fun geojsCountry(ip: String, viaTunnel: Boolean): String? = try {
        val client = Libexclavecore.newHttpClient().apply {
            if (viaTunnel) {
                useUDS(SagerNet.deviceStorage.noBackupFilesDir.toString() + "/ipc.sock")
            }
        }
        val body = client.newRequest().apply {
            setURL("https://get.geojs.io/v1/ip/country/$ip.json")
        }.execute().contentString
        // geojs.io answer: {"country":"US","country_3":"USA","ip":...,"name":...}
        // the alpha-2 code lives in the "country" field (NOT "country_code") —
        // that mismatch is why the flag never showed.
        parseJson(body).asJsonObject.get("country")?.asString
            ?.takeIf { it.length == 2 }?.uppercase()
    } catch (e: Exception) {
        Logs.w(e)
        null
    }

    private suspend fun ipApiCountry(ip: String): String? = try {
        val client = Libexclavecore.newHttpClient()
        val body = client.newRequest().apply {
            setURL("http://ip-api.com/json/$ip?fields=countryCode")
        }.execute().contentString
        parseJson(body).asJsonObject.get("countryCode")?.asString
            ?.takeIf { it.length == 2 }?.uppercase()
    } catch (e: Exception) {
        Logs.w(e)
        null
    }

    private suspend fun ipWhoIsCountry(ip: String): String? = try {
        val client = Libexclavecore.newHttpClient()
        val body = client.newRequest().apply {
            setURL("https://ipwho.is/$ip")
        }.execute().contentString
        parseJson(body).asJsonObject.get("country_code")?.asString
            ?.takeIf { it.length == 2 }?.uppercase()
    } catch (e: Exception) {
        Logs.w(e)
        null
    }

    private fun flagEmoji(countryCode: String): String {
        if (countryCode.length != 2) return ""
        val codePoints = countryCode.uppercase()
            .map { 0x1F1E6 + (it - 'A') }
            .filter { it in 0x1F1E6..0x1F1FF }
            .toIntArray()
        if (codePoints.size != 2) return ""
        return String(codePoints, 0, 2)
    }

}
