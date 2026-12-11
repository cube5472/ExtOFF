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

package io.nekohasekai.sagernet.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.TextPaint
import android.text.format.DateUtils
import android.view.*
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.view.menu.ActionMenuItemView
import androidx.appcompat.widget.ActionMenuView
import androidx.appcompat.widget.PopupMenu
import androidx.appcompat.widget.SearchView
import androidx.appcompat.widget.Toolbar
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.color.MaterialColors
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.tabs.TabLayout
import com.google.android.material.tabs.TabLayoutMediator
import io.nekohasekai.sagernet.*
import io.nekohasekai.sagernet.aidl.TrafficStats
import io.nekohasekai.sagernet.bg.BaseService
import io.nekohasekai.sagernet.bg.test.BATCH_URL_TEST_SIZE
import io.nekohasekai.sagernet.bg.test.BatchTestItem
import io.nekohasekai.sagernet.bg.test.V2RayBatchTestInstance
import io.nekohasekai.sagernet.bg.test.V2RayTestInstance
import io.nekohasekai.sagernet.bg.test.batchUrlTestCompatible
import io.nekohasekai.sagernet.fmt.buildV2RayConfig
import io.nekohasekai.sagernet.database.*
import io.nekohasekai.sagernet.databinding.LayoutProfileListBinding
import io.nekohasekai.sagernet.fmt.AbstractBean
import io.nekohasekai.sagernet.fmt.exportBackup
import io.nekohasekai.sagernet.fmt.v2ray.StandardV2RayBean
import io.nekohasekai.sagernet.fmt.wireguard.toConf
import io.nekohasekai.sagernet.group.GroupUpdater
import io.nekohasekai.sagernet.group.Protocols
import io.nekohasekai.sagernet.group.RawUpdater
import io.nekohasekai.sagernet.ktx.*
import io.nekohasekai.sagernet.plugin.PluginManager
import io.nekohasekai.sagernet.ui.profile.*
import io.nekohasekai.sagernet.widget.QRCodeDialog
import io.nekohasekai.sagernet.widget.UndoSnackbarManager
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.*
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.zip.ZipInputStream
import kotlin.concurrent.timerTask
import kotlin.math.ceil
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.fmt.internal.BalancerBean
import io.nekohasekai.sagernet.fmt.internal.ChainBean
import io.nekohasekai.sagernet.utils.FormatFileSizeCompat

@android.annotation.SuppressLint("ClickableViewAccessibility")
fun View.suppressDragWhilePressed(setPressed: (Boolean) -> Unit) {
    setOnTouchListener { _, event ->
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> setPressed(true)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> setPressed(false)
        }
        false
    }
}

class ConfigurationFragment @JvmOverloads constructor(
    val select: Boolean = false, val selectedItem: ProxyEntity? = null, val titleRes: Int = 0
) : ToolbarFragment(R.layout.layout_group_list),
    PopupMenu.OnMenuItemClickListener,
    Toolbar.OnMenuItemClickListener {

    val onBackPressedCallback = object : OnBackPressedCallback(enabled = false) {
        override fun handleOnBackPressed() {
            searchView?.onActionViewCollapsed()
            searchView?.clearFocus()
        }
    }

    interface SelectCallback {
        fun returnProfile(profileId: Long)
    }

    lateinit var adapter: GroupPagerAdapter
    lateinit var tabLayout: TabLayout
    lateinit var groupPager: ViewPager2
    var searchView: SearchView? = null
    val selectedGroup get() = if (tabLayout.isGone && adapter.groupList.size > 0) adapter.groupList[0] else (if (adapter.groupList.size > 0 && tabLayout.selectedTabPosition > -1) adapter.groupList[tabLayout.selectedTabPosition] else ProxyGroup())
    val alwaysShowAddress by lazy { DataStore.alwaysShowAddress }

    fun refreshAllSelections() {
        if (!::adapter.isInitialized) return
        adapter.groupFragments.values.forEach {
            it.refreshSelection()
        }
    }

    val updateSelectedCallback = object : ViewPager2.OnPageChangeCallback() {
        override fun onPageScrolled(
            position: Int, positionOffset: Float, positionOffsetPixels: Int
        ) {
            if (adapter.groupList.size > position) {
                DataStore.selectedGroup = adapter.groupList[position].id
            }
        }
    }

    // NextClave: toolbar-sized grayscale 😵 for the mass dead-node cleanup
    // button — the very same emoji glyph and the same saturation-0 filter as
    // the per-card corpse marker (ConfigurationAdapter#getDeadNodeDrawable),
    // rendered once into a bitmap at toolbar icon size.
    private var deadNodeToolbarIcon: BitmapDrawable? = null

    private fun getDeadNodeToolbarIcon(context: Context): BitmapDrawable {
        deadNodeToolbarIcon?.let { return it }

        val dm = context.resources.displayMetrics
        val side = ceil(24f * dm.density).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = side * 0.72f
            colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
            textAlign = Paint.Align.CENTER
        }
        val fm = paint.fontMetrics
        val baseline = side / 2f - (fm.ascent + fm.descent) / 2f
        canvas.drawText("\uD83D\uDE35", side / 2f, baseline, paint)
        return BitmapDrawable(context.resources, bitmap).also { deadNodeToolbarIcon = it }
    }

    // NextClave: compact toolbar action row with a guaranteed three-dot overflow.
    // The appcompat style chain (Widget.AppCompat.ActionButton ->
    // abc_action_button_min_width_material) is supposed to shrink every action
    // button when that dimen is overridden to 40dp in values/dimens.xml, but the
    // released build ignores it (measured on-device: the row kept its stock 48dp
    // pitch), so the widths are pinned here instead. ActionMenuView is a plain
    // LinearLayout here (the Toolbar measures it AT_MOST), and LinearLayout
    // measures a child that has a fixed layout width via an EXACTLY spec —
    // which skips the minimum-width re-measure inside
    // ActionMenuItemView#onMeasure, so the button finally lands at 40dp.
    // The collapsed SearchView is a direct ActionMenuView child (not an
    // ActionMenuItemView), therefore its internal search_button is pinned
    // instead; that button is GONE while the search is expanded, so the
    // full-width search stays intact. The overflow button keeps its own ~36dp.
    // Six actions at 40dp plus the overflow now fit the 360dp bar again:
    // 5 x 40 (menu items) + 40 (collapsed search) + ~36 (dots) = ~276dp, well
    // inside the ~283dp the toolbar grants after the 56dp hamburger. The pass
    // re-runs on every layout pass (menu rebuilds recreate the item views)
    // and only in narrow portrait, because from screenWidthDp >= 480 or in
    // landscape ActionMenuItemView shows titles and a pinned width would clip
    // them.
    private fun compactToolbarActions() {
        val config = resources.configuration
        if (config.orientation != Configuration.ORIENTATION_PORTRAIT
            || (config.screenWidthDp > 0 && config.screenWidthDp >= 480)
        ) return
        val compact = (40 * resources.displayMetrics.density).toInt()
        for (i in 0 until toolbar.childCount) {
            val menuView = toolbar.getChildAt(i) as? ActionMenuView ?: continue
            for (j in 0 until menuView.childCount) {
                val target = when (val child = menuView.getChildAt(j)) {
                    is ActionMenuItemView -> child
                    is SearchView -> child.findViewById<View>(androidx.appcompat.R.id.search_button)
                    else -> null
                } ?: continue
                val lp = target.layoutParams ?: continue
                if (lp.width != compact) {
                    lp.width = compact
                    target.layoutParams = lp
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (savedInstanceState != null) {
            parentFragmentManager.beginTransaction()
                .setReorderingAllowed(false)
                .detach(this)
                .attach(this)
                .commit()
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (!select) {
            toolbar.inflateMenu(R.menu.add_profile_menu)
            toolbar.setOnMenuItemClickListener(this)
            // NextClave: the app-name title (which the toolbar menu truncated
            // to "N…" anyway) stays hidden; the live connections viewer is
            // opened from the toolbar antenna icon (action_open_connections
            // in add_profile_menu — a regular menu item, so it always shows).
            toolbar.title = ""
            // NextClave: the dead-node cleanup button wears the very same
            // grayscale 😵 the corpse cards show. That icon is a bitmap
            // rendered from the emoji glyph (a static XML drawable can not
            // embed an emoji), so it is attached here programmatically.
            toolbar.menu.findItem(R.id.action_delete_dead_nodes)?.icon =
                getDeadNodeToolbarIcon(requireContext())
            // NextClave: pin the compact action-button widths on every layout
            // pass (see compactToolbarActions) — menu rebuilds recreate the
            // item views, so this must not be a one-shot call.
            toolbar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                compactToolbarActions()
            }
            compactToolbarActions()
        } else {
            toolbar.setTitle(titleRes)
            toolbar.setNavigationIcon(R.drawable.ic_navigation_close)
            toolbar.setNavigationOnClickListener {
                requireActivity().finish()
            }
        }
        ViewCompat.setOnApplyWindowInsetsListener(view.findViewById(R.id.group_tab)) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars()
                        or WindowInsetsCompat.Type.displayCutout()
            )
            v.updatePadding(
                left = bars.left,
                right = bars.right,
            )
            insets
        }

        searchView = toolbar.findViewById(R.id.action_search)
        searchView?.maxWidth = Int.MAX_VALUE
        searchView?.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String?) = false
            override fun onQueryTextChange(query: String?): Boolean {
                query?.let {
                    try {
                        val fragment = (childFragmentManager.findFragmentByTag("f" + selectedGroup.id) as? GroupFragment)
                        fragment?.adapter?.filter(query)
                    } catch (e: Exception) {
                        Logs.w(e)
                    }
                }
                return false
            }
        })
        searchView?.setOnQueryTextFocusChangeListener { _, hasFocus ->
            onBackPressedCallback.isEnabled = hasFocus
        }
        searchView?.let {
            // override onBackPressedCallback of MainActivity
            (requireActivity() as? MainActivity)?.onBackPressedDispatcher?.addCallback(this, onBackPressedCallback)
        }

        groupPager = view.findViewById(R.id.group_pager)
        tabLayout = view.findViewById(R.id.group_tab)
        adapter = GroupPagerAdapter()
        ProfileManager.addListener(adapter)
        GroupManager.addListener(adapter)

        groupPager.adapter = adapter
        groupPager.offscreenPageLimit = 2

        tabLayout.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                searchView?.onActionViewCollapsed()
                searchView?.clearFocus()
            }

            override fun onTabUnselected(tab: TabLayout.Tab) {
                try {
                    val fragment = (childFragmentManager.findFragmentByTag("f" + selectedGroup.id) as? GroupFragment)
                    fragment?.adapter?.filter("")
                } catch (e: Exception) {
                    Logs.w(e)
                }
            }

            override fun onTabReselected(tab: TabLayout.Tab) {}

        })

        TabLayoutMediator(tabLayout, groupPager) { tab, position ->
            if (adapter.groupList.size > position) {
                // NextClave: tab title includes the proxy count, e.g. "Sub (25)"
                tab.text = adapter.tabTitle(position)
            }
            tab.view.setOnLongClickListener {
                // NextClave: long-press a group/subscription chip opens the
                // editor of that group (same screen as the pencil button in
                // the group list). Also keeps the default tab tooltip off.
                if (adapter.groupList.size > position) {
                    val group = adapter.groupList[position]
                    if (!group.ungrouped) {
                        startActivity(Intent(requireContext(), GroupSettingsActivity::class.java).apply {
                            putExtra(GroupSettingsActivity.EXTRA_GROUP_ID, group.id)
                        })
                    }
                }
                true
            }
        }.attach()

        toolbar.setOnClickListener {

            val fragment = (childFragmentManager.findFragmentByTag("f" + selectedGroup.id) as? GroupFragment)

            if (fragment != null) {
                val selectedProxy = selectedItem?.id ?: DataStore.selectedProxy
                val selectedProfileIndex = fragment.adapter.configurationIdList.indexOf(
                    selectedProxy
                )
                if (selectedProfileIndex != -1) {
                    val layoutManager = fragment.layoutManager
                    val first = layoutManager.findFirstVisibleItemPosition()
                    val last = layoutManager.findLastVisibleItemPosition()

                    if (selectedProfileIndex !in first..last) {
                        fragment.configurationListView.scrollTo(selectedProfileIndex, true)
                        return@setOnClickListener
                    }

                }

                fragment.configurationListView.scrollTo(0)
            }

        }

        toolbar.setOnLongClickListener {
            val selectedProxy = selectedItem
                ?: SagerDatabase.proxyDao.getById(DataStore.selectedProxy)
                ?: return@setOnLongClickListener true
            val groupIndex = adapter.groupList.indexOfFirst {
                it.id == selectedProxy.groupId
            }
            if (groupIndex < 0) return@setOnLongClickListener true
            DataStore.selectedGroup = selectedProxy.groupId
            groupPager.currentItem = groupIndex

            val fragment = (childFragmentManager.findFragmentByTag("f" + selectedGroup.id) as? GroupFragment)
            if (fragment != null) {
                val selectedProfileIndex = fragment.adapter.configurationIdList.indexOfFirst {
                    it == selectedProxy.id
                }
                if (selectedProfileIndex > 0) {
                    fragment.configurationListView.scrollTo(selectedProfileIndex, true)
                }
            }

            true
        }

        (requireActivity() as? MainActivity)?.onBackPressedCallback?.isEnabled = false
    }

    override fun onDestroy() {
        if (::adapter.isInitialized) {
            GroupManager.removeListener(adapter)
            ProfileManager.removeListener(adapter)
        }

        super.onDestroy()
    }

    override fun onKeyDown(ketCode: Int, event: KeyEvent): Boolean {
        val fragment = (childFragmentManager.findFragmentByTag("f" + selectedGroup.id) as? GroupFragment)
        fragment?.configurationListView?.apply {
            if (!hasFocus()) requestFocus()
        }
        return super.onKeyDown(ketCode, event)
    }

    val importFile = registerForActivityResult(ActivityResultContracts.GetContent()) { file ->
        var fileText = ""
        if (file != null) runOnDefaultDispatcher {
            try {
                val fileName = requireContext().contentResolver.query(file, null, null, null, null)
                    ?.use { cursor ->
                        cursor.moveToFirst()
                        cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)
                            .let(cursor::getString)
                    }

                val proxies = mutableListOf<AbstractBean>()
                if (fileName != null && fileName.endsWith(".zip")) {
                    // try parse wireguard zip
                    ZipInputStream(requireContext().contentResolver.openInputStream(file)!!).use { zip ->
                        while (true) {
                            val entry = zip.nextEntry ?: break
                            if (entry.isDirectory) continue
                            fileText = zip.bufferedReader().readText()
                            RawUpdater.parseRaw(fileText)?.let { pl -> proxies.addAll(pl) }
                            zip.closeEntry()
                        }
                    }
                } else {
                    fileText = requireContext().contentResolver.openInputStream(file)!!.use {
                        it.bufferedReader().readText()
                    }
                    RawUpdater.parseRaw(fileText)?.let { pl -> proxies.addAll(pl) }
                }

                if (proxies.isEmpty()) {
                    if (!fileText.contains("\n") && !fileText.contains("\r") && isHTTPorHTTPSURL(fileText)) {
                        (requireActivity() as? MainActivity)?.importSubscription(fileText)
                    } else {
                        onMainDispatcher {
                            snackbar(getString(R.string.no_proxies_found_in_file)).show()
                        }
                    }
                } else import(proxies)
            } catch (e: Exception) {
                Logs.w(e)
                onMainDispatcher {
                    snackbar(e.readableMessage).show()
                }
            }
        }
    }

    val importBackupFile = registerForActivityResult(ActivityResultContracts.GetContent()) { file ->
        if (file != null) runOnDefaultDispatcher {
            try {
                val text = requireContext().contentResolver.openInputStream(file)!!.use {
                    it.bufferedReader().readText()
                }
                val proxies = parseBackupLines(text)
                if (proxies.isNotEmpty()) {
                    import(proxies)
                } else onMainDispatcher {
                    snackbar(getString(R.string.no_proxies_found_in_file)).show()
                }
            } catch (e: Exception) {
                Logs.w(e)
                onMainDispatcher {
                    snackbar(e.readableMessage).show()
                }
            }
        }
    }

    suspend fun import(proxies: List<AbstractBean>) {
        if (proxies.size <= 32) {
            finishImport(proxies)
        } else {
            val name = SagerDatabase.groupDao.getById(DataStore.selectedGroupForImport())!!.displayName()
            onMainDispatcher {
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.profile_import)
                    .setMessage(resources.getQuantityString(R.plurals.profile_multi_import_message, proxies.size, proxies.size, name))
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        runOnDefaultDispatcher {
                            finishImport(proxies)
                        }
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
            }
        }
    }

    private suspend fun finishImport(proxies: List<AbstractBean>) {
        val targetId = DataStore.selectedGroupForImport()
        val targetIndex = adapter.groupList.indexOfFirst { it.id == targetId }

        for (proxy in proxies) {
            ProfileManager.createProfile(targetId, proxy)
        }
        onMainDispatcher {
            if (adapter.groupList.isEmpty() || selectedGroup.id != targetId) {
                if (targetIndex != -1) {
                    tabLayout.getTabAt(targetIndex)?.select()
                } else {
                    DataStore.selectedGroup = targetId
                    adapter.reload()
                }
            }

            snackbar(
                requireContext().resources.getQuantityString(
                    R.plurals.added, proxies.size, proxies.size
                )
            ).show()

            val group = SagerDatabase.groupDao.getById(targetId)!!
            GroupManager.updateGroup(group, reconfigureUpdater = false)
        }

    }

    override fun onMenuItemClick(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_open_connections -> {
                startActivity(Intent(requireContext(), ConnectionsActivity::class.java))
            }
            R.id.action_scan_qr_code -> {
                startActivity(Intent(context, ScannerActivity::class.java))
            }
            R.id.action_import_clipboard -> {
                val text = SagerNet.getClipboardText()
                if (text.isBlank()) {
                    snackbar(getString(R.string.clipboard_empty)).show()
                } else {
                    runOnDefaultDispatcher {
                        try {
                            val proxies = RawUpdater.parseRaw(text)
                            if (proxies.isNullOrEmpty()) {
                                if (!text.contains("\n") && !text.contains("\r") && isHTTPorHTTPSURL(text)) {
                                    (requireActivity() as? MainActivity)?.importSubscription(text)
                                } else onMainDispatcher {
                                    snackbar(getString(R.string.no_proxies_found_in_clipboard)).show()
                                }
                            } else {
                                import(proxies)
                            }
                        } catch (e: Exception) {
                            Logs.w(e)
                            onMainDispatcher {
                                snackbar(e.readableMessage).show()
                            }
                        }
                    }
                }
            }
            R.id.action_import_file -> {
                startFilesForResult(importFile, "*/*")
            }
            R.id.action_import_backup_clipboard -> {
                val text = SagerNet.getClipboardText()
                if (text.isBlank()) {
                    snackbar(getString(R.string.clipboard_empty)).show()
                } else {
                    runOnDefaultDispatcher {
                        try {
                            val proxies = parseBackupLines(text)
                            if (proxies.isNotEmpty()) {
                                import(proxies)
                            } else onMainDispatcher {
                                snackbar(getString(R.string.no_proxies_found_in_file)).show()
                            }
                        } catch (e: Exception) {
                            Logs.w(e)
                            onMainDispatcher {
                                snackbar(e.readableMessage).show()
                            }
                        }
                    }
                }
            }
            R.id.action_import_backup_file -> {
                startFilesForResult(importBackupFile, "*/*")
            }
            R.id.action_new_socks -> {
                startActivity(Intent(requireActivity(), SocksSettingsActivity::class.java))
            }
            R.id.action_new_http -> {
                startActivity(Intent(requireActivity(), HttpSettingsActivity::class.java))
            }
            R.id.action_new_ss -> {
                startActivity(Intent(requireActivity(), ShadowsocksSettingsActivity::class.java))
            }
            R.id.action_new_ssr -> {
                startActivity(Intent(requireActivity(), ShadowsocksRSettingsActivity::class.java))
            }
            R.id.action_new_vmess -> {
                startActivity(Intent(requireActivity(), VMessSettingsActivity::class.java))
            }
            R.id.action_new_vless -> {
                startActivity(Intent(requireActivity(), VLESSSettingsActivity::class.java))
            }
            R.id.action_new_trojan -> {
                startActivity(Intent(requireActivity(), TrojanSettingsActivity::class.java))
            }
            R.id.action_new_naive -> {
                startActivity(Intent(requireActivity(), NaiveSettingsActivity::class.java))
            }
            R.id.action_new_hysteria2 -> {
                startActivity(Intent(requireActivity(), Hysteria2SettingsActivity::class.java))
            }
            R.id.action_new_mieru -> {
                startActivity(Intent(requireActivity(), MieruSettingsActivity::class.java))
            }
            R.id.action_new_tuic5 -> {
                startActivity(Intent(requireActivity(), Tuic5SettingsActivity::class.java))
            }
            R.id.action_new_ssh -> {
                startActivity(Intent(requireActivity(), SSHSettingsActivity::class.java))
            }
            R.id.action_new_wg -> {
                startActivity(Intent(requireActivity(), WireGuardSettingsActivity::class.java))
            }
            R.id.action_new_juicity -> {
                startActivity(Intent(requireActivity(), JuicitySettingsActivity::class.java))
            }
            R.id.action_new_http3 -> {
                startActivity(Intent(requireActivity(), Http3SettingsActivity::class.java))
            }
            R.id.action_new_anytls -> {
                startActivity(Intent(requireActivity(), AnyTLSSettingsActivity::class.java))
            }
            R.id.action_new_shadowquic -> {
                startActivity(Intent(requireActivity(), ShadowQUICSettingsActivity::class.java))
            }
            R.id.action_new_trusttunnel -> {
                startActivity(Intent(requireActivity(), TrustTunnelSettingsActivity::class.java))
            }
            R.id.action_new_snell -> {
                startActivity(Intent(requireActivity(), SnellSettingsActivity::class.java))
            }
            R.id.action_new_masque -> {
                startActivity(Intent(requireActivity(), MASQUESettingsActivity::class.java))
            }
            R.id.action_new_config -> {
                startActivity(Intent(requireActivity(), ConfigSettingsActivity::class.java))
            }
            R.id.action_new_chain -> {
                startActivity(Intent(requireActivity(), ChainSettingsActivity::class.java))
            }
            R.id.action_new_balancer -> {
                startActivity(Intent(requireActivity(), BalancerSettingsActivity::class.java))
            }
            R.id.action_clear_traffic_statistics -> {
                runOnDefaultDispatcher {
                    val profiles = SagerDatabase.proxyDao.getByGroup(DataStore.currentGroupId())
                    val toClear = mutableListOf<ProxyEntity>()
                    if (profiles.isNotEmpty()) for (profile in profiles) {
                        if (profile.tx != 0L || profile.rx != 0L) {
                            profile.tx = 0
                            profile.rx = 0
                            toClear.add(profile)
                        }
                    }
                    if (toClear.isNotEmpty()) {
                        ProfileManager.updateProfile(toClear)
                    }
                }
            }
            R.id.action_connection_test_clear_results -> {
                runOnDefaultDispatcher {
                    val profiles = SagerDatabase.proxyDao.getByGroup(DataStore.currentGroupId())
                    val toClear = mutableListOf<ProxyEntity>()
                    if (profiles.isNotEmpty()) for (profile in profiles) {
                        if (profile.status != 0) {
                            profile.status = 0
                            profile.ping = 0
                            profile.error = null
                            toClear.add(profile)
                        }
                    }
                    if (toClear.isNotEmpty()) {
                        ProfileManager.updateProfile(toClear)
                    }
                }
            }
            R.id.action_remove_duplicate -> {
                runOnDefaultDispatcher {
                    val profiles = SagerDatabase.proxyDao.getByGroup(DataStore.currentGroupId())
                    val toClear = mutableListOf<ProxyEntity>()
                    val uniqueProxies = LinkedHashSet<Protocols.Deduplication>()
                    for (p in profiles) {
                        val proxy = Protocols.Deduplication(p.requireBean(), p.displayType())
                        if (!uniqueProxies.add(proxy)) {
                            toClear += p
                        }
                    }
                    if (toClear.isNotEmpty()) {
                        onMainDispatcher {
                            MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.confirm)
                                .setMessage(
                                    getString(R.string.delete_multi_confirm_prompt) + "\n" +
                                            toClear.mapIndexedNotNull { index, proxyEntity ->
                                                if (index < 20) {
                                                    proxyEntity.displayName()
                                                } else if (index == 20) {
                                                    "......"
                                                } else {
                                                    null
                                                }
                                            }.joinToString("\n")
                                )
                                .setPositiveButton(android.R.string.ok) { _, _ ->
                                    for (profile in toClear) {
                                        adapter.groupFragments[DataStore.selectedGroup]?.adapter?.apply {
                                            val index = configurationIdList.indexOf(profile.id)
                                            if (index >= 0) {
                                                configurationIdList.removeAt(index)
                                                configurationList.remove(profile.id)
                                                notifyItemRemoved(index)
                                            }
                                        }
                                    }
                                    runOnDefaultDispatcher {
                                        for (profile in toClear) {
                                            ProfileManager.deleteProfile2(
                                                profile.groupId, profile.id
                                            )
                                        }
                                        // NextClave: deleteProfile2 does not fire
                                        // onRemoved (cards are removed manually above),
                                        // so the tab chips kept a stale node count
                                        // until the fragment got recreated. Refresh
                                        // them explicitly; reload instead when the
                                        // current ungrouped group became empty.
                                        val group = DataStore.currentGroup()
                                        if (group.ungrouped && SagerDatabase.proxyDao.countByGroup(group.id) == 0L) {
                                            adapter.reload()
                                        } else {
                                            adapter.refreshCounts()
                                        }
                                    }
                                }
                                .setNegativeButton(android.R.string.cancel, null)
                                .show()
                        }
                    }
                }
            }
            R.id.action_connection_test_delete_unavailable -> {
                runOnDefaultDispatcher {
                    val profiles = SagerDatabase.proxyDao.getByGroup(DataStore.currentGroupId())
                    val toClear = mutableListOf<ProxyEntity>()
                    if (profiles.isNotEmpty()) for (profile in profiles) {
                        if (profile.status != -1 && profile.status != 0 && profile.status != 1) {
                            toClear.add(profile)
                        }
                    }
                    if (toClear.isNotEmpty()) {
                        onMainDispatcher {
                            MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.confirm)
                                .setMessage(
                                    getString(R.string.delete_multi_confirm_prompt) + "\n" +
                                            toClear.mapIndexedNotNull { index, proxyEntity ->
                                                if (index < 20) {
                                                    proxyEntity.displayName()
                                                } else if (index == 20) {
                                                    "......"
                                                } else {
                                                    null
                                                }
                                            }.joinToString("\n")
                                )
                                .setPositiveButton(android.R.string.ok) { _, _ ->
                                    for (profile in toClear) {
                                        adapter.groupFragments[DataStore.selectedGroup]?.adapter?.apply {
                                            val index = configurationIdList.indexOf(profile.id)
                                            if (index >= 0) {
                                                configurationIdList.removeAt(index)
                                                configurationList.remove(profile.id)
                                                notifyItemRemoved(index)
                                            }
                                        }
                                    }
                                    runOnDefaultDispatcher {
                                        for (profile in toClear) {
                                            ProfileManager.deleteProfile2(
                                                profile.groupId, profile.id
                                            )
                                        }
                                        // NextClave: deleteProfile2 does not fire
                                        // onRemoved (cards are removed manually above),
                                        // so the tab chips kept a stale node count
                                        // until the fragment got recreated. Refresh
                                        // them explicitly; reload instead when the
                                        // current ungrouped group became empty.
                                        val group = DataStore.currentGroup()
                                        if (group.ungrouped && SagerDatabase.proxyDao.countByGroup(group.id) == 0L) {
                                            adapter.reload()
                                        } else {
                                            adapter.refreshCounts()
                                        }
                                    }
                                }
                                .setNegativeButton(android.R.string.cancel, null)
                                .show()
                        }
                    }
                }
            }
            R.id.action_connection_url_test -> {
                urlTest()
            }
            R.id.action_delete_dead_nodes -> {
                runOnDefaultDispatcher {
                    val profiles = SagerDatabase.proxyDao.getByGroup(DataStore.currentGroupId())
                    val toClear = mutableListOf<ProxyEntity>()
                    // NextClave: status 3 is exactly the grayscale 😵 corpse
                    // marker the cards show after a failed url test — the
                    // button is a one-tap mass cleanup of those within the
                    // currently selected group/subscription.
                    for (profile in profiles) {
                        if (profile.status == 3) {
                            toClear.add(profile)
                        }
                    }
                    if (toClear.isEmpty()) {
                        onMainDispatcher {
                            snackbar(R.string.delete_dead_nodes_none).show()
                        }
                        return@runOnDefaultDispatcher
                    }
                    onMainDispatcher {
                        MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.confirm)
                            .setMessage(
                                getString(R.string.delete_multi_confirm_prompt) + "\n" +
                                        toClear.mapIndexedNotNull { index, proxyEntity ->
                                            if (index < 20) {
                                                proxyEntity.displayName()
                                            } else if (index == 20) {
                                                "......"
                                            } else {
                                                null
                                            }
                                        }.joinToString("\n")
                            )
                            .setPositiveButton(android.R.string.ok) { _, _ ->
                                for (profile in toClear) {
                                    adapter.groupFragments[DataStore.selectedGroup]?.adapter?.apply {
                                        val index = configurationIdList.indexOf(profile.id)
                                        if (index >= 0) {
                                            configurationIdList.removeAt(index)
                                            configurationList.remove(profile.id)
                                            notifyItemRemoved(index)
                                        }
                                    }
                                }
                                runOnDefaultDispatcher {
                                    for (profile in toClear) {
                                        ProfileManager.deleteProfile2(
                                            profile.groupId, profile.id
                                        )
                                    }
                                    // NextClave: deleteProfile2 does not fire
                                    // onRemoved (cards are removed manually above),
                                    // so the tab chips kept a stale node count
                                    // until the fragment got recreated. Refresh
                                    // them explicitly; reload instead when the
                                    // current ungrouped group became empty.
                                    val group = DataStore.currentGroup()
                                    if (group.ungrouped && SagerDatabase.proxyDao.countByGroup(group.id) == 0L) {
                                        adapter.reload()
                                    } else {
                                        adapter.refreshCounts()
                                    }
                                }
                            }
                            .setNegativeButton(android.R.string.cancel, null)
                            .show()
                    }
                }
            }
            R.id.action_update_subscription -> {
                runOnDefaultDispatcher {
                    val currentGroup = DataStore.currentGroup()
                    if (currentGroup.type == GroupType.SUBSCRIPTION) {
                        if (currentGroup.id !in GroupUpdater.updating) {
                            GroupUpdater.startUpdate(currentGroup, true)
                        }
                    } else {
                        snackbar(R.string.group_not_a_subscription).show()
                    }
                }
            }
        }
        return true
    }

    private fun ProxyEntity.useBrowserForwarder(): Boolean {
        return when (val bean = requireBean()) {
            is StandardV2RayBean -> {
                when (bean.type) {
                    "ws" -> bean.wsUseBrowserForwarder
                    "splithttp" -> bean.shUseBrowserForwarder
                    else -> false
                }
            }
            is ChainBean -> {
                SagerDatabase.proxyDao.getEntities(bean.proxies).any {
                    it.useBrowserForwarder()
                }
            }
            is BalancerBean -> {
                SagerDatabase.proxyDao.getEntities(bean.proxies).any {
                    it.useBrowserForwarder()
                }
            }
            else -> false
        }
    }

    @Suppress("EXPERIMENTAL_API_USAGE")
    fun urlTest() {
        val rootView = view ?: return
        val counterView = rootView.findViewById<TextView>(R.id.url_test_counter)
        counterView.isGone = false
        counterView.text = "…"

        // NextClave: narrow counter overlay instead of full dialog; tap to cancel
        var mainJob: Job? = null
        counterView.setOnClickListener {
            counterView.isGone = true
            mainJob?.cancel()
            runOnDefaultDispatcher {
                GroupManager.postReload(DataStore.currentGroupId())
            }
        }

        mainJob = runOnDefaultDispatcher {
            val group = DataStore.currentGroup()
            var profilesUnfiltered = SagerDatabase.proxyDao.getByGroup(group.id)
            profilesUnfiltered = profilesUnfiltered.filter {
                !it.useBrowserForwarder()
            }

            val profileCount = profilesUnfiltered.size
            var finishedProfileCount = 0

            val link = DataStore.connectionTestURL
            // NextClave: timeout (ms) is fully user-controlled in Settings,
            // right below the worker count: presets 500..10000 plus a custom
            // value, sane range 100..60000, default 1500. There is
            // deliberately NO hidden floor here: the previous hotfix-12/13
            // floors (5000/8000) silently overrode every smaller preset, so
            // picking 2000 in Settings had no effect at all. If fragmented
            // ClientHellos need a bigger budget on your links, raise the
            // value in Settings instead.
            val timeout = DataStore.urlTestTimeout.coerceIn(100, 60000)
            // NextClave: worker count is adjustable in Settings (default 3);
            // every run logs its parameters and per-node results to logcat
            // (visible in the built-in log viewer) so latency issues can be
            // diagnosed without adb.
            val workers = DataStore.urlTestWorkers.coerceIn(1, 6)
            val vpnRunning = SagerNet.started && DataStore.startedProfile > 0
                    && DataStore.serviceMode == Key.MODE_VPN
            val protectedDial = vpnRunning && DataStore.tunImplementation == TunImplementation.SYSTEM
            Logs.i("NextClave urltest: group \"${group.name}\" nodes=$profileCount workers=$workers " +
                    "timeout=${timeout}ms url=$link vpn=$vpnRunning tun=${DataStore.tunImplementation} " +
                    "protectedDial=$protectedDial")
            if (vpnRunning && !protectedDial) {
                Logs.w("NextClave VPN is running and TUN implementation is not 'system': " +
                        "test traffic will go THROUGH the VPN tunnel and every number will be " +
                        "roughly doubled. Disconnect the VPN before testing, or switch " +
                        "TUN implementation to 'system'.")
            }

            onMainDispatcher {
                counterView.text = "0/$profileCount"
            }

            // NextClave batch: shared per-node result bookkeeping for both
            // test paths (batch chunks and classic one-core-per-node tests);
            // statuses/pings/logs are written exactly like they were before.
            suspend fun finishWith(
                profile: ProxyEntity, ping: Int? = null,
                error: String? = null, pluginNotFound: Boolean = false,
            ) {
                if (error != null) {
                    profile.status = if (pluginNotFound) -1 else 3
                    profile.ping = 0
                    profile.error = error
                } else {
                    profile.status = 1
                    profile.ping = ping ?: 0
                    profile.error = null
                }
                onMainDispatcher {
                    finishedProfileCount++
                    counterView.text = "$finishedProfileCount/$profileCount"
                }
                ProfileManager.updateProfile(profile)
                // NextClave: per-node result line for diagnostics
                Logs.d("NextClave urltest: [${profile.displayName()}] -> " +
                        "${profile.ping} ms (status=${profile.status})")
            }

            // NextClave batch: nodes able to share one core build are tested in
            // chunks of BATCH_URL_TEST_SIZE through ONE V2RayBatchTestInstance
            // each — one core start instead of one per node, so a group of
            // e.g. 200 nodes initializes the core 4 times instead of 200. The
            // per-node latency measurement itself is untouched: every probe
            // still goes through the patched libexclavecore UrlTest (v2rayNG
            // two-warmup minimum), the merged config only routes each probe
            // to its node via a synthetic inbound tag. Custom configs (own
            // inbounds) and balancers (observatory + balancer rules would
            // hijack a merged config) keep the classic one-core-per-node path.
            val batchQueue = ConcurrentLinkedQueue(profilesUnfiltered.filter {
                it.batchUrlTestCompatible()
            }.chunked(BATCH_URL_TEST_SIZE))
            val soloProfiles = ConcurrentLinkedQueue(profilesUnfiltered.filterNot {
                it.batchUrlTestCompatible()
            })
            val protectPathNow = if (protectedDial) {
                SagerNet.deviceStorage.noBackupFilesDir.toString() + "/protect_path"
            } else ""

            val testJobs = mutableListOf<Job>()
            // NextClave: workers with a wide stagger. Every worker runs a
            // full separate Xray core and a full TLS handshake; parallel cores
            // contend for CPU on a phone and skew the measured latency upwards.
            // Timeout defaults to 1500 ms (configurable in Settings): nodes
            // that fail to answer within it are usually not worth using.
            // With the batch path a worker runs a full separate core per CHUNK
            // (BATCH_URL_TEST_SIZE nodes) instead of per node.
            repeat(workers) { index ->
                testJobs.add(launch {
                    delay(index * 500L)
                    while (isActive) {
                        val chunk = batchQueue.poll()
                        if (chunk != null) {
                            // NextClave batch: build the per-node configs up
                            // front, so a broken node fails alone and never
                            // poisons its whole chunk.
                            val items = ArrayList<BatchTestItem>()
                            for (profile in chunk) {
                                profile.status = 0
                                try {
                                    items.add(BatchTestItem(profile, buildV2RayConfig(profile, forTest = true)))
                                } catch (e: PluginManager.PluginNotFoundException) {
                                    finishWith(profile, error = e.readableMessage, pluginNotFound = true)
                                } catch (e: Exception) {
                                    finishWith(profile, error = e.readableMessage)
                                }
                            }
                            if (items.isNotEmpty()) {
                                try {
                                    V2RayBatchTestInstance(items, link, timeout, protectPath = protectPathNow).use {
                                        it.doTestBatch { profile, ping, error ->
                                            finishWith(profile, ping = ping, error = error)
                                        }
                                    }
                                } catch (e: PluginManager.PluginNotFoundException) {
                                    for (item in items) {
                                        finishWith(item.profile, error = e.readableMessage, pluginNotFound = true)
                                    }
                                } catch (e: Exception) {
                                    for (item in items) {
                                        finishWith(item.profile, error = e.readableMessage)
                                    }
                                }
                            }
                            continue
                        }

                        val profile = soloProfiles.poll() ?: break
                        profile.status = 0

                        try {
                            val instance = if (DataStore.tunImplementation == TunImplementation.SYSTEM && DataStore.serviceMode == Key.MODE_VPN && SagerNet.started && DataStore.startedProfile > 0) {
                                V2RayTestInstance(profile, link, timeout, protectPath = protectPathNow)
                            } else {
                                V2RayTestInstance(profile, link, timeout)
                            }
                            val result = instance.use {
                                it.doTest()
                            }
                            finishWith(profile, ping = result)
                        } catch (e: PluginManager.PluginNotFoundException) {
                            finishWith(profile, error = e.readableMessage, pluginNotFound = true)
                        } catch (e: Exception) {
                            finishWith(profile, error = e.readableMessage)
                        }
                    }
                })
            }

            testJobs.joinAll()
            onMainDispatcher {
                counterView.isGone = true
            }
        }
    }

    inner class GroupPagerAdapter : FragmentStateAdapter(this),
        ProfileManager.Listener,
        GroupManager.Listener {

        var selectedGroupIndex = 0
        var groupList: ArrayList<ProxyGroup> = ArrayList()
        var groupFragments: HashMap<Long, GroupFragment> = HashMap()

        // NextClave: cached proxy counts per group id, used by tabTitle()
        // ("subscription chips" show how many nodes a group contains)
        val groupCounts = HashMap<Long, Int>()

        fun tabTitle(position: Int): String {
            val group = groupList[position]
            val count = groupCounts[group.id]
            return if (count != null && count > 0) "${group.displayName()} ($count)" else group.displayName()
        }

        fun refreshCounts() = runOnDefaultDispatcher {
            val ids = ArrayList(groupList.map { it.id })
            val counts = HashMap<Long, Int>()
            for (id in ids) {
                counts[id] = SagerDatabase.proxyDao.countByGroup(id).toInt()
            }
            onMainDispatcher {
                groupCounts.clear()
                groupCounts.putAll(counts)
                for (i in groupList.indices) {
                    tabLayout.getTabAt(i)?.text = tabTitle(i)
                }
            }
        }

        fun reload(now: Boolean = false) {

            if (!select) {
                groupPager.unregisterOnPageChangeCallback(updateSelectedCallback)
            }

            runOnDefaultDispatcher {
                var newGroupList = ArrayList(SagerDatabase.groupDao.allGroups())
                if (newGroupList.isEmpty()) {
                    SagerDatabase.groupDao.createGroup(ProxyGroup(ungrouped = true))
                    newGroupList = ArrayList(SagerDatabase.groupDao.allGroups())
                }
                newGroupList.find { it.ungrouped }?.let {
                    if (SagerDatabase.proxyDao.countByGroup(it.id) == 0L) {
                        newGroupList.remove(it)
                    }
                }

                var selectedGroup = selectedItem?.groupId ?: DataStore.currentGroupId()
                var set = false
                if (selectedGroup > 0L) {
                    selectedGroupIndex = newGroupList.indexOfFirst { it.id == selectedGroup }
                    set = true
                } else if (groupList.size == 1) {
                    selectedGroup = groupList[0].id
                    if (DataStore.selectedGroup != selectedGroup) {
                        DataStore.selectedGroup = selectedGroup
                    }
                }

                try {
                    val runFunc = if (now) requireActivity()::runOnUiThread else groupPager::post
                    runFunc {
                        groupList = newGroupList
                        notifyDataSetChanged()
                        refreshCounts()
                        if (set) groupPager.setCurrentItem(selectedGroupIndex, false)
                        val hideTab = groupList.size < 2
                        tabLayout.isGone = hideTab
                        toolbar.elevation = if (hideTab) 0F else dp2px(4).toFloat()
                        if (!select) {
                            groupPager.registerOnPageChangeCallback(updateSelectedCallback)
                        }
                    }
                } catch (e: Exception) {
                    Logs.w(e)
                    return@runOnDefaultDispatcher
                }
            }
        }

        init {
            reload(true)
        }

        override fun getItemCount(): Int {
            return groupList.size
        }

        override fun createFragment(position: Int): Fragment {
            return GroupFragment().apply {
                proxyGroup = groupList[position]
                groupFragments[proxyGroup.id] = this
                if (position == selectedGroupIndex) {
                    selected = true
                }
            }
        }

        override fun getItemId(position: Int): Long {
            return groupList[position].id
        }

        override fun containsItem(itemId: Long): Boolean {
            return groupList.any { it.id == itemId }
        }

        override suspend fun groupAdd(group: ProxyGroup) {
            tabLayout.post {
                groupList.add(group)

                if (groupList.any { !it.ungrouped }) tabLayout.post {
                    tabLayout.visibility = View.VISIBLE
                }

                notifyItemInserted(groupList.size - 1)
                tabLayout.getTabAt(groupList.size - 1)?.select()
                refreshCounts()
            }
        }

        override suspend fun groupRemoved(groupId: Long) {
            tabLayout.post {
                val index = groupList.indexOfFirst { it.id == groupId }
                if (index == -1) return@post
                groupList.removeAt(index)
                notifyItemRemoved(index)
            }
        }

        override suspend fun groupUpdated(group: ProxyGroup) {
            val index = groupList.indexOfFirst { it.id == group.id }
            if (index == -1) return

            // NextClave fix(rename): replace the cached group copy BEFORE
            // painting the chips. tabTitle()/refreshCounts() rebuild every
            // chip text from groupList, so with the stale pre-rename copy
            // left behind the old name kept winning over the freshly set
            // one until the fragment got recreated (screen switch). Updating
            // the list first makes the rename visible immediately, with the
            // node count, exactly like the group management screen does.
            groupList[index] = group

            tabLayout.post {
                if (index < groupList.size && groupList[index].id == group.id) {
                    tabLayout.getTabAt(index)?.text = tabTitle(index)
                }
            }
            refreshCounts()
        }

        override suspend fun groupUpdated(groupId: Long) = Unit

        override suspend fun onAdd(profile: ProxyEntity) {
            if (groupList.find { it.id == profile.groupId } == null) {
                DataStore.selectedGroup = profile.groupId
                reload()
            } else {
                refreshCounts()
            }
        }

        override suspend fun onUpdated(profileId: Long, trafficStats: TrafficStats) = Unit

        override suspend fun onUpdated(profile: ProxyEntity) = Unit

        override suspend fun onRemoved(groupId: Long, profileId: Long) {
            val group = groupList.find { it.id == groupId } ?: return
            if (group.ungrouped && SagerDatabase.proxyDao.countByGroup(groupId) == 0L) {
                reload()
            } else {
                refreshCounts()
            }
        }
    }

    class GroupFragment : Fragment() {

        lateinit var proxyGroup: ProxyGroup
        var selected = false
        var scrolled = false
        val showBackup = DataStore.enableProfileBackup

        override fun onCreateView(
            inflater: LayoutInflater,
            container: ViewGroup?,
            savedInstanceState: Bundle?,
        ): View? {
            return LayoutProfileListBinding.inflate(inflater).root
        }

        lateinit var undoManager: UndoSnackbarManager<ProxyEntity>
        lateinit var adapter: ConfigurationAdapter

        override fun onSaveInstanceState(outState: Bundle) {
            super.onSaveInstanceState(outState)

            if (::proxyGroup.isInitialized) {
                outState.putParcelable("proxyGroup", proxyGroup)
            }
            if (::layoutManager.isInitialized) {
                outState.putInt("scrollPosition", layoutManager.findFirstVisibleItemPosition())
            }
        }

        override fun onViewStateRestored(savedInstanceState: Bundle?) {
            super.onViewStateRestored(savedInstanceState)

            savedInstanceState?.getParcelable<ProxyGroup>("proxyGroup")?.also {
                proxyGroup = it
                onViewCreated(requireView(), null)
            }
            savedInstanceState?.getInt("scrollPosition", -1)?.takeIf { it >= 0 }?.let { pos ->
                scrolled = true
                configurationListView.scrollToPosition(pos)
            }
        }

        private val isEnabled: Boolean
            get() {
                return ((activity as? MainActivity)
                    ?: return false).state.let { it.canStop || it == BaseService.State.Stopped }
            }

        private var actionButtonPressed = false

        private fun isProfileEditable(id: Long): Boolean {
            return ((activity as? MainActivity)
                ?: return false).state == BaseService.State.Stopped || id != DataStore.selectedProxy
        }

        lateinit var layoutManager: LinearLayoutManager
        lateinit var configurationListView: RecyclerView

        val parent get() = parentFragment as? ConfigurationFragment
        fun requirePrent() = requireParentFragment() as ConfigurationFragment

        fun refreshSelection() {
            if (::adapter.isInitialized) {
                adapter.refreshSelection()
            }
        }

        override fun onResume() {
            super.onResume()
            if (::adapter.isInitialized) {
                if (adapter.itemCount == 0) runOnDefaultDispatcher { adapter.reloadProfiles() }
                adapter.refreshSelection()
            } else {
                onViewCreated(requireView(), null)
            }
            checkOrderMenu()

            if (showBackup) {
                (parentFragment as? ToolbarFragment)
                    ?.toolbar?.menu?.findItem(R.id.action_import_backup)?.isVisible = true
            }

            if (::configurationListView.isInitialized) {
                configurationListView.requestFocus()
            }
        }

        fun checkOrderMenu() {
            if (parent?.select == true) return

            val pf = parentFragment as? ToolbarFragment ?: return
            val menu = pf.toolbar.menu
            val origin = menu.findItem(R.id.action_order_origin)
            val byName = menu.findItem(R.id.action_order_by_name)
            val byDelay = menu.findItem(R.id.action_order_by_delay)
            when (proxyGroup.order) {
                GroupOrder.ORIGIN -> {
                    origin.isChecked = true
                }
                GroupOrder.BY_NAME -> {
                    byName.isChecked = true
                }
                GroupOrder.BY_DELAY -> {
                    byDelay.isChecked = true
                }
            }

            fun updateTo(order: Int) {
                if (proxyGroup.order == order) return
                runOnDefaultDispatcher {
                    proxyGroup.order = order
                    GroupManager.updateGroup(proxyGroup, reconfigureUpdater = false)
                }
            }

            origin.setOnMenuItemClickListener {
                it.isChecked = true
                updateTo(GroupOrder.ORIGIN)
                true
            }
            byName.setOnMenuItemClickListener {
                it.isChecked = true
                updateTo(GroupOrder.BY_NAME)
                true
            }
            byDelay.setOnMenuItemClickListener {
                it.isChecked = true
                updateTo(GroupOrder.BY_DELAY)
                true
            }
        }

        override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
            val parent = parent ?: return
            if (!::proxyGroup.isInitialized) return

            configurationListView = view.findViewById(R.id.configuration_list)
            ViewCompat.setOnApplyWindowInsetsListener(configurationListView) { v, insets ->
                val bars = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars()
                            or WindowInsetsCompat.Type.displayCutout()
                )
                v.updatePadding(
                    left = bars.left + dp2px(4),
                    right = bars.right + dp2px(4),
                    bottom = bars.bottom + dp2px(64),
                )
                insets
            }
            layoutManager = FixedLinearLayoutManager(configurationListView)
            configurationListView.layoutManager = layoutManager
            adapter = ConfigurationAdapter()
            ProfileManager.addListener(adapter)
            GroupManager.addListener(adapter)
            configurationListView.adapter = adapter
            configurationListView.setItemViewCacheSize(20)

            if (!parent.select) {
                undoManager = UndoSnackbarManager(activity as MainActivity, adapter)
            }

            // NextClave: allow manual drag reordering for every group type
            // (BASIC and SUBSCRIPTION alike). See commitMove: the resulting
            // order is stored as userOrder and the group switches to ORIGIN
            // so the manual arrangement is actually visible.
            if (!parent.select) {
                ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
                    ItemTouchHelper.UP or ItemTouchHelper.DOWN, ItemTouchHelper.START
                ) {
                    override fun getSwipeDirs(
                        recyclerView: RecyclerView,
                        viewHolder: RecyclerView.ViewHolder,
                    ): Int {
                        return 0
                    }

                    override fun getDragDirs(
                        recyclerView: RecyclerView,
                        viewHolder: RecyclerView.ViewHolder,
                    ) = if (isEnabled && !actionButtonPressed) super.getDragDirs(
                        recyclerView, viewHolder
                    ) else 0

                    override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
                    }

                    override fun onMove(
                        recyclerView: RecyclerView,
                        viewHolder: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder,
                    ): Boolean {
                        adapter.move(
                            viewHolder.adapterPosition, target.adapterPosition
                        )
                        return true
                    }

                    override fun clearView(
                        recyclerView: RecyclerView,
                        viewHolder: RecyclerView.ViewHolder,
                    ) {
                        super.clearView(recyclerView, viewHolder)
                        adapter.commitMove()
                    }
                }).attachToRecyclerView(configurationListView)

            }

            // NextClave: Throne-style subscription info card above the list
            // (quota / expiry / title / announcement from panel metadata).
            bindSubscriptionInfo()

        }

        // NextClave: Throne's SubscriptionInfoCard. Bound from
        // proxyGroup.subscription (filled by group/SubscriptionMetadata.kt on
        // every update); the card hides itself when the tab is not a
        // subscription or the panel provided no metadata. Refreshed on group
        // updates through reloadProfiles().
        fun bindSubscriptionInfo() {
            val root = view ?: return
            val card = root.findViewById<View>(R.id.subscription_info_card) ?: return
            val subscription = proxyGroup.subscription
            if (subscription == null) {
                card.isVisible = false
                return
            }

            val titleView = root.findViewById<TextView>(R.id.subscription_info_title)
            val updatedView = root.findViewById<TextView>(R.id.subscription_info_updated)
            val progressView = root.findViewById<com.google.android.material.progressindicator.LinearProgressIndicator>(R.id.subscription_info_progress)
            val quotaView = root.findViewById<TextView>(R.id.subscription_info_quota)
            val expireView = root.findViewById<TextView>(R.id.subscription_info_expire)
            val announceView = root.findViewById<TextView>(R.id.subscription_info_announce)
            val context = card.context
            var hasInfo = false

            // Title: the panel's Profile-Title when provided, else the group name
            titleView.text = if (!subscription.subTitle.isNullOrEmpty()) {
                hasInfo = true
                subscription.subTitle
            } else {
                proxyGroup.displayName()
            }

            if (subscription.lastUpdated > 0L) {
                hasInfo = true
                updatedView.text = context.getString(
                    R.string.subscription_info_updated,
                    DateUtils.getRelativeTimeSpanString(subscription.lastUpdated * 1000L)
                )
                updatedView.isVisible = true
            } else {
                updatedView.isVisible = false
            }

            val used = subscription.bytesUsed
            val remaining = subscription.bytesRemaining
            if (used >= 0L || remaining > 0L) {
                hasInfo = true
                if (remaining > 0L) {
                    // Same semantics as the old inline userinfo parser: total = used + remaining
                    val safeUsed = used.coerceAtLeast(0L)
                    val total = safeUsed + remaining
                    val percent = ((safeUsed.toDouble() / total.toDouble()) * 100.0).toInt().coerceIn(0, 100)
                    quotaView.text = context.getString(
                        R.string.subscription_info_quota,
                        FormatFileSizeCompat.formatFileSize(context, safeUsed, DataStore.useIECUnit),
                        FormatFileSizeCompat.formatFileSize(context, total, DataStore.useIECUnit),
                        percent
                    )
                    quotaView.isVisible = true
                    progressView.isVisible = true
                    progressView.setProgressCompat(percent, true)
                    // Red bar when the quota is nearly exhausted (>= 90%)
                    progressView.setIndicatorColor(
                        if (percent >= 90) {
                            MaterialColors.getColor(progressView, androidx.appcompat.R.attr.colorError)
                        } else {
                            MaterialColors.getColor(progressView, R.attr.selectedColorPrimary)
                        }
                    )
                } else {
                    // no total reported by the panel — used bytes only
                    quotaView.text = context.getString(
                        R.string.subscription_used,
                        FormatFileSizeCompat.formatFileSize(context, used.coerceAtLeast(0L), DataStore.useIECUnit)
                    )
                    quotaView.isVisible = true
                    progressView.isVisible = false
                }
            } else {
                quotaView.isVisible = false
                progressView.isVisible = false
            }

            if (subscription.expiryDate > 0L) {
                hasInfo = true
                expireView.text = context.getString(
                    R.string.subscription_expire,
                    DateUtils.getRelativeTimeSpanString(context, subscription.expiryDate * 1000L)
                )
                expireView.isVisible = true
                // Urgent when <= 3 days left (Throne's SubscriptionInfoCard)
                val daysLeft = (subscription.expiryDate * 1000L - System.currentTimeMillis()) / 86400000L
                expireView.setTextColor(
                    if (daysLeft <= 3) {
                        MaterialColors.getColor(expireView, androidx.appcompat.R.attr.colorError)
                    } else {
                        MaterialColors.getColor(expireView, androidx.appcompat.R.attr.colorControlNormal)
                    }
                )
            } else {
                expireView.isVisible = false
            }

            val announce = subscription.announce?.trim().orEmpty()
            if (announce.isNotEmpty()) {
                hasInfo = true
                announceView.isVisible = true
                announceView.text = announce
                announceView.setOnClickListener {
                    if (!isAdded) return@setOnClickListener
                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.subscription_announce)
                        .setMessage(announce)
                        .setPositiveButton(android.R.string.ok, null)
                        .show()
                }
            } else {
                announceView.isVisible = false
                announceView.setOnClickListener(null)
            }

            card.isVisible = hasInfo
        }

        override fun onDestroy() {
            if (::adapter.isInitialized) {
                ProfileManager.removeListener(adapter)
                GroupManager.removeListener(adapter)
            }

            super.onDestroy()

            if (!::undoManager.isInitialized) return
            undoManager.flush()
        }

        inner class ConfigurationAdapter : RecyclerView.Adapter<ConfigurationHolder>(),
            ProfileManager.Listener,
            GroupManager.Listener,
            UndoSnackbarManager.Interface<ProxyEntity> {

            init {
                setHasStableIds(true)
            }

            var configurationIdList: MutableList<Long> = mutableListOf()
            val configurationList = HashMap<Long, ProxyEntity>()
            val pendingDeletedIds = java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()

            private fun getItem(profileId: Long): ProxyEntity? {
                var profile = configurationList[profileId]
                if (profile == null) {
                    profile = ProfileManager.getProfile(profileId)
                    if (profile != null) {
                        configurationList[profileId] = profile
                    }
                }
                return profile
            }

            private fun getItemAt(index: Int) = getItem(configurationIdList[index])

            fun showNodeTesting(profileId: Long) {
                if (!::configurationListView.isInitialized) return
                val index = configurationIdList.indexOf(profileId)
                if (index < 0) return
                configurationListView.post {
                    val holder = configurationListView.findViewHolderForAdapterPosition(index) as? ConfigurationHolder
                    if (holder != null && holder.entity.id == profileId) {
                        holder.showTesting()
                    }
                }
            }

            override fun onCreateViewHolder(
                parent: ViewGroup,
                viewType: Int,
            ): ConfigurationHolder {
                return ConfigurationHolder(
                    LayoutInflater.from(parent.context)
                        .inflate(R.layout.layout_profile, parent, false)
                )
            }

            override fun getItemId(position: Int): Long {
                return configurationIdList[position]
            }

            override fun onBindViewHolder(holder: ConfigurationHolder, position: Int) {
                try {
                    getItemAt(position)?.let {
                        holder.bind(it)
                    }
                } catch (ignored: NullPointerException) { // when group deleted
                }
            }

            override fun getItemCount(): Int {
                return configurationIdList.size
            }
            var activeSelectionId: Long = -1
            var activeStarted: Boolean = false
            var activeStartedProfile: Long = -1

            fun refreshSelection() {
                val newId = DataStore.selectedProxy
                val newStarted = SagerNet.started
                val newStartedProfile = DataStore.startedProfile

                if (activeSelectionId == newId && activeStarted == newStarted && activeStartedProfile == newStartedProfile) return

                val oldId = activeSelectionId
                val oldStartedProfile = activeStartedProfile

                activeSelectionId = newId
                activeStarted = newStarted
                activeStartedProfile = newStartedProfile

                listOf(oldId, newId, oldStartedProfile, newStartedProfile).filter { it != -1L }.distinct().forEach { id ->
                    val index = configurationIdList.indexOf(id)
                    if (index != -1) notifyItemChanged(index, "PAYLOAD_SELECTION_CHANGE")
                }
            }

            override fun onBindViewHolder(
                holder: ConfigurationHolder,
                position: Int,
                payloads: MutableList<Any>
            ) {
                if (payloads.isEmpty()) {
                    super.onBindViewHolder(holder, position, payloads)
                    return
                }

                val entityId = configurationIdList[position]

                if (payloads.contains("PAYLOAD_SELECTION_CHANGE")) {
                    holder.updateSelectionState(entityId)
                }

                if (payloads.contains("PAYLOAD_STATE_UPDATE")) {
                    getItemAt(position)?.let { profile ->
                        if (holder.entity.id == profile.id) {
                            holder.updateState(profile)
                        } else {
                            holder.bind(profile)
                        }
                    }
                }
            }

            private val updated = HashSet<ProxyEntity>()

            fun filter(name: String) {
                if (name.isEmpty()) {
                    reloadProfiles()
                    return
                }
                configurationIdList.clear()
                val lower = name.lowercase()
                configurationIdList.addAll(configurationList.filter {
                    it.value.displayName().lowercase().contains(lower) ||
                            it.value.displayType().lowercase().contains(lower) ||
                            it.value.displayAddress().lowercase().contains(lower)
                }.keys)
                notifyDataSetChanged()
            }

            fun move(from: Int, to: Int) {
                val first = getItemAt(from) ?: return
                var previousOrder = first.userOrder
                val (step, range) = if (from < to) Pair(1, from until to) else Pair(
                    -1, to + 1 downTo from
                )
                for (i in range) {
                    val next = getItemAt(i + step) ?: return
                    val order = next.userOrder
                    next.userOrder = previousOrder
                    previousOrder = order
                    configurationIdList[i] = next.id
                    updated.add(next)
                }
                first.userOrder = previousOrder
                configurationIdList[to] = first.id
                updated.add(first)
                notifyItemMoved(from, to)
            }

            fun commitMove() = runOnDefaultDispatcher {
                updated.forEach { SagerDatabase.proxyDao.updateProxy(it) }
                updated.clear()
                // NextClave: if the group was sorted by name/delay, a manual
                // drag would be invisible after the next reload — switch the
                // group to manual (ORIGIN) order once the user drags a node.
                if (proxyGroup.order != GroupOrder.ORIGIN) {
                    proxyGroup.order = GroupOrder.ORIGIN
                    SagerDatabase.groupDao.updateGroup(proxyGroup)
                    onMainDispatcher {
                        checkOrderMenu()
                    }
                }
            }

            fun remove(pos: Int) {
                if (pos < 0) return
                configurationIdList.removeAt(pos)
                notifyItemRemoved(pos)
            }

            override fun undo(actions: List<Pair<Int, ProxyEntity>>) {
                for ((index, item) in actions) {
                    pendingDeletedIds.remove(item.id)
                    configurationListView.post {
                        if (!configurationIdList.contains(item.id)) {
                            configurationList[item.id] = item
                            val safeIndex = index.coerceIn(0, configurationIdList.size)
                            configurationIdList.add(safeIndex, item.id)
                            notifyItemInserted(safeIndex)
                        }
                    }
                }
            }

            override fun commit(actions: List<Pair<Int, ProxyEntity>>) {
                val profiles = actions.map { it.second }
                runOnDefaultDispatcher {
                    for (entity in profiles) {
                        ProfileManager.deleteProfile(entity.groupId, entity.id)
                    }
                }
            }

            override suspend fun onAdd(profile: ProxyEntity) {
                if (profile.groupId != proxyGroup.id) return

                configurationListView.post {
                    if (::undoManager.isInitialized) {
                        undoManager.flush()
                    }
                    val pos = itemCount
                    configurationList[profile.id] = profile
                    configurationIdList.add(profile.id)
                    notifyItemInserted(pos)
                }
            }

            override suspend fun onUpdated(profile: ProxyEntity) {
                if (profile.groupId != proxyGroup.id) return
                configurationListView.post {
                    if (::undoManager.isInitialized) {
                        undoManager.flush()
                    }
                    configurationList[profile.id] = profile
                    // NextClave: urltest results arrive one by one through
                    // this callback. Apply the group sort order immediately
                    // instead of waiting for the next reloadProfiles() (which
                    // only ran on tab switch / screen re-entry, so the list
                    // looked unsorted until the user navigated away and back).
                    if (configurationIdList.contains(profile.id)) {
                        if (proxyGroup.order == GroupOrder.ORIGIN) {
                            notifyItemChanged(
                                configurationIdList.indexOf(profile.id),
                                "PAYLOAD_STATE_UPDATE"
                            )
                        } else {
                            reorderLive(profile.id)
                        }
                    }
                }
            }

            // NextClave: re-sort the currently displayed rows to match the
            // group order (by name / by latency) without a full reload.
            // Stable-sorts the CURRENT positions, so ties (untested nodes,
            // equal latency) keep their relative order and do not jump
            // around while urltest results stream in.
            fun reorderLive(changedId: Long) {
                val entities = configurationIdList.mapNotNull { configurationList[it] }
                if (entities.size != configurationIdList.size) return

                val sortedIds = when (proxyGroup.order) {
                    GroupOrder.BY_NAME -> entities.sortedBy { it.displayName() }.map { it.id }
                    GroupOrder.BY_DELAY -> entities.sortedBy { if (it.status == 1) it.ping else 114514 }.map { it.id }
                    else -> return
                }

                for (targetPos in sortedIds.indices) {
                    val wantId = sortedIds[targetPos]
                    val curPos = configurationIdList.indexOf(wantId)
                    if (curPos == targetPos) continue
                    configurationIdList.removeAt(curPos)
                    configurationIdList.add(targetPos, wantId)
                    notifyItemMoved(curPos, targetPos)
                }

                val changedPos = configurationIdList.indexOf(changedId)
                if (changedPos >= 0) {
                    notifyItemChanged(changedPos, "PAYLOAD_STATE_UPDATE")
                }
            }

            override suspend fun onUpdated(profileId: Long, trafficStats: TrafficStats) {
                val index = configurationIdList.indexOf(profileId)
                if (index != -1) {
                    val profile = configurationList[profileId]
                    if (profile != null) {
                        profile.stats = trafficStats
                        onMainDispatcher {
                            val holder = configurationListView.findViewHolderForAdapterPosition(index) as? ConfigurationHolder
                            if (holder != null && holder.entity.id == profileId) {
                                holder.updateTraffic(profile)
                            }
                        }
                    }
                }
            }

            override suspend fun onRemoved(groupId: Long, profileId: Long) {
                if (groupId != proxyGroup.id) return

                pendingDeletedIds.remove(profileId)
                configurationListView.post {
                    val index = configurationIdList.indexOf(profileId)
                    if (index >= 0) {
                        configurationIdList.removeAt(index)
                        configurationList.remove(profileId)
                        notifyItemRemoved(index)
                    }
                }
            }

            override suspend fun groupAdd(group: ProxyGroup) = Unit
            override suspend fun groupRemoved(groupId: Long) = Unit

            override suspend fun groupUpdated(group: ProxyGroup) {
                if (group.id != proxyGroup.id) return
                proxyGroup = group
                reloadProfiles()
            }

            override suspend fun groupUpdated(groupId: Long) {
                if (groupId != proxyGroup.id) return
                proxyGroup = SagerDatabase.groupDao.getById(groupId)!!
                reloadProfiles()
            }

            fun reloadProfiles() {
                val selectedItem = try {
                    requirePrent().selectedItem
                } catch (ignored: IllegalStateException) {
                    return
                }

                activeSelectionId = selectedItem?.id ?: DataStore.selectedProxy

                var newProfiles = SagerDatabase.proxyDao.getByGroup(proxyGroup.id)
                newProfiles = newProfiles.filter { it.id !in pendingDeletedIds }
                when (proxyGroup.order) {
                    GroupOrder.BY_NAME -> {
                        newProfiles = newProfiles.sortedBy { it.displayName() }

                    }
                    GroupOrder.BY_DELAY -> {
                        newProfiles = newProfiles.sortedBy { if (it.status == 1) it.ping else 114514 }
                    }
                }

                configurationList.clear()
                configurationList.putAll(newProfiles.associateBy { it.id })
                val newProfileIds = newProfiles.map { it.id }

                var selectedProfileIndex = -1

                if (selected) {
                    val selectedProxy = selectedItem?.id ?: DataStore.selectedProxy
                    selectedProfileIndex = newProfileIds.indexOf(selectedProxy)
                }

                configurationListView.post {
                    configurationIdList.clear()
                    configurationIdList.addAll(newProfileIds)
                    notifyDataSetChanged()

                    if (selectedProfileIndex != -1 && !scrolled) {
                        layoutManager.scrollToPositionWithOffset(selectedProfileIndex, 0)
                        scrolled = true
                    } else if (newProfiles.isNotEmpty() && !scrolled) {
                        layoutManager.scrollToPositionWithOffset(0, 0)
                        scrolled = true
                    }

                    // NextClave: rebind the subscription info card — group
                    // updates (subscription.lastUpdated / quota) arrive here
                    bindSubscriptionInfo()

                }
            }

        }

        // NextClave: tap on a node's url-test value re-runs the url test
        // for that single node. One core instance, the same test URL and
        // timeout setting and the same protected-dial logic as the group
        // test; the card repaints through ProfileManager.onUpdated.
        val singleNodeTests = java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()

        fun testSingleNode(profile: ProxyEntity) {
            if (!singleNodeTests.add(profile.id)) return

            runOnDefaultDispatcher {
                val link = DataStore.connectionTestURL
                // NextClave: same user-controlled timeout as the group test
                // (see the comment in urlTest()): the previous 8000 ms floor
                // silently overrode every smaller Settings value, making the
                // timeout setting a no-op for single-node tests.
                val timeout = DataStore.urlTestTimeout.coerceIn(100, 60000)
                Logs.i("NextClave urltest: single node \"${profile.displayName()}\" " +
                        "timeout=${timeout}ms url=$link vpn=${SagerNet.started && DataStore.startedProfile > 0}")
                if (::adapter.isInitialized) {
                    adapter.showNodeTesting(profile.id)
                }
                // NextClave fix(ut1): a balancer that is currently connected is
                // re-tested THROUGH the live session: workingNodeInfo() pushes
                // one real test connection through the running core, identifies
                // the member that carries it and returns that very connection's
                // latency — so the card keeps showing the test value of the node
                // the balancer has actually selected. A fresh V2RayTestInstance
                // would build a SECOND balancer whose member choice is unrelated
                // to the live session.
                if (profile.requireBean() is BalancerBean && SagerNet.started && DataStore.startedProfile == profile.id) {
                    val (memberId, elapsed) = (activity as? MainActivity)?.workingNodeInfo()
                        ?: (0L to -1)
                    if (memberId > 0L && elapsed >= 0) {
                        profile.status = 1
                        profile.ping = elapsed
                        Logs.i("NextClave urltest: single node [balancer] \"${profile.displayName()}\" member=$memberId -> $elapsed ms (status=1)")
                    } else {
                        // The live session did not answer (yet): keep the
                        // previous card value and never fake a corpse — the
                        // connection itself may be perfectly fine, and the
                        // stats bar reports the live state independently.
                        Logs.w("NextClave urltest: single node [balancer] \"${profile.displayName()}\" no working member (id=$memberId elapsed=$elapsed); card left as-is")
                    }
                    ProfileManager.updateProfile(profile)
                    singleNodeTests.remove(profile.id)
                    return@runOnDefaultDispatcher
                }
                try {
                    val instance = if (DataStore.tunImplementation == TunImplementation.SYSTEM && DataStore.serviceMode == Key.MODE_VPN && SagerNet.started && DataStore.startedProfile > 0) {
                        // NextClave fix(ut1): the protect socket is created by the
                        // running tun at app.cacheDir/protect_path (VpnService:
                        // config.protectPath). The previous noBackupFilesDir path
                        // has NO listener, so while the VPN was up every
                        // single-node test failed to protect its dial and died
                        // with "Get <url>: io: read/write on closed pipe"
                        // (the dispatcher pipe is torn down when the outbound
                        // dial fails). Same path as the group test, so the
                        // core-wide cached protect dialer is always created with
                        // the working path — the first non-empty path wins and
                        // is reused for the whole process lifetime.
                        V2RayTestInstance(profile, link, timeout, protectPath = app.cacheDir.toString() + "/protect_path")
                    } else {
                        V2RayTestInstance(profile, link, timeout)
                    }
                    val result = instance.use {
                        it.doTest()
                    }
                    profile.status = 1
                    profile.ping = result
                } catch (e: PluginManager.PluginNotFoundException) {
                    profile.status = -1
                    profile.error = e.readableMessage
                } catch (e: Exception) {
                    profile.status = 3
                    profile.error = e.readableMessage
                }
                ProfileManager.updateProfile(profile)
                singleNodeTests.remove(profile.id)
            }
        }

        val profileAccess = Mutex()
        val reloadAccess = Mutex()

        // NextClave: shared grayscale filter so the dead-node emoji renders
        // black-and-white on every device instead of the default colored emoji
        private val deadNodeGrayscaleFilter =
            ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })

        // NextClave: the grayscale 😵 is rendered ONCE into a bitmap (filter
        // baked into the pixels) and reused as a compound drawable; see the
        // status==3 branch of updateState() for why the paint filter approach
        // was replaced.
        private var deadNodeDrawable: BitmapDrawable? = null

        private fun getDeadNodeDrawable(context: Context): BitmapDrawable {
            deadNodeDrawable?.let { return it }

            val dm = context.resources.displayMetrics
            val textSizePx = 15f * dm.scaledDensity
            val side = ceil(textSizePx * 1.4f).toInt().coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = textSizePx
                colorFilter = deadNodeGrayscaleFilter
                textAlign = Paint.Align.CENTER
            }
            val fm = paint.fontMetrics
            val baseline = side / 2f - (fm.ascent + fm.descent) / 2f
            canvas.drawText("\uD83D\uDE35", side / 2f, baseline, paint)
            return BitmapDrawable(context.resources, bitmap).also { deadNodeDrawable = it }
        }

        inner class ConfigurationHolder(val view: View) : RecyclerView.ViewHolder(view),
            PopupMenu.OnMenuItemClickListener {

            lateinit var entity: ProxyEntity

            val profileName: TextView = view.findViewById(R.id.profile_name)
            val profileType: TextView = view.findViewById(R.id.profile_type)
            val profileAddress: TextView = view.findViewById(R.id.profile_address)
            val profileStatus: TextView = view.findViewById(R.id.profile_status)

            val trafficText: TextView = view.findViewById(R.id.traffic_text)
            val selectedView: LinearLayout = view.findViewById(R.id.selected_view)
            val editButton: ImageView = view.findViewById(R.id.edit)
            val shareLayout: LinearLayout = view.findViewById(R.id.share)
            val shareLayer: LinearLayout = view.findViewById(R.id.share_layer)
            val shareButton: ImageView = view.findViewById(R.id.shareIcon)
            val deleteButton: ImageView = view.findViewById(R.id.deleteIcon)

            fun bind(proxyEntity: ProxyEntity) {
                val parent = parent ?: return

                entity = proxyEntity

                if (parent.select) {
                    view.setOnClickListener {
                        (requireActivity() as SelectCallback).returnProfile(entity.id)
                    }
                } else {
                    val pa = activity as MainActivity

                    view.setOnClickListener {
                        runOnDefaultDispatcher {
                            val id = entity.id
                            var update: Boolean
                            profileAccess.withLock {
                                update = DataStore.selectedProxy != id
                                DataStore.selectedProxy = id
                            }

                            if (update) {
                                onMainDispatcher {
                                    adapter.refreshSelection()
                                }

                                if (pa.state.canStop && reloadAccess.tryLock()) {
                                    SagerNet.reloadService()
                                    reloadAccess.unlock()
                                }
                            } else if (SagerNet.isTv) {
                                if (SagerNet.started) {
                                    SagerNet.stopService()
                                } else {
                                    SagerNet.startService()
                                }
                            }
                        }
                    }
                }

                profileStatus.setOnClickListener {
                    // NextClave fix(ut2): tapping the url-test value re-tests
                    // the node in BOTH states — a dead 😵 card re-runs the url
                    // test too instead of only popping up the stored error
                    // (that dialog moved to the long tap below).
                    if (entity.status == 3 || entity.status == 1) {
                        // NextClave: tapping a node's url-test value re-tests
                        // just this one node
                        testSingleNode(entity)
                    }
                }
                profileStatus.setOnLongClickListener {
                    if (entity.status == 3) {
                        alert(entity.error ?: "<?>").show()
                        true
                    } else {
                        false
                    }
                }

                editButton.setOnClickListener {
                    entity.settingIntent(it.context, proxyGroup.type == GroupType.SUBSCRIPTION)?.let {
                        editProfileLauncher.launch(it)
                    }
                }

                deleteButton.setOnClickListener { view ->
                    view.post {
                        adapter.let {
                            val profile = entity
                            val index = it.configurationIdList.indexOf(profile.id)
                            if (index >= 0) {
                                it.remove(index)
                                it.pendingDeletedIds.add(profile.id)
                                undoManager.remove(index to profile)
                            }
                        }
                    }
                }

                // Suppress ItemTouchHelper drag while a row button is held to avoid conflict with parent item's long press.
                deleteButton.suppressDragWhilePressed { actionButtonPressed = it }
                editButton.suppressDragWhilePressed { actionButtonPressed = it }
                shareLayout.suppressDragWhilePressed { actionButtonPressed = it }

                if (!parent.select) {
                    shareLayout.setOnClickListener { anchor ->
                        val profile = entity
                        if (DataStore.profileSecurityAdvisory && profile.requireBean().isInsecure) {
                            MaterialAlertDialogBuilder(requireContext())
                                .setTitle(R.string.insecure_warn)
                                .setMessage(R.string.insecure_warning_detail)
                                .setPositiveButton(android.R.string.ok) { _, _ ->
                                    showShare(anchor)
                                }
                                .show()
                        } else {
                            showShare(anchor)
                        }
                    }
                } else {
                    shareLayout.setOnClickListener(null)
                }

                editButton.isGone = parent.select
                deleteButton.isGone = parent.select
                shareButton.isGone = parent.select

                updateState(proxyEntity)
                updateSelectionState(proxyEntity.id)
            }

            fun updateSelectionState(entityId: Long) {
                val isSelected = entityId == adapter.activeSelectionId
                val isStarted = SagerNet.started && DataStore.startedProfile == entityId

                selectedView.visibility = if (isSelected) View.VISIBLE else View.INVISIBLE
                deleteButton.isEnabled = !isStarted
            }

            fun updateState(proxyEntity: ProxyEntity) {
                val parent = parent ?: return

                entity = proxyEntity

                profileName.text = proxyEntity.displayName()
                // NextClave v32: mark profiles that dial through an entry profile
                var typeText = proxyEntity.displayType()
                if (proxyEntity.chainVia > 0L) {
                    val viaName = try {
                        ProfileManager.getProfile(proxyEntity.chainVia)?.displayName()
                    } catch (e: Exception) {
                        null
                    }
                    typeText += " → " + (viaName ?: "?")
                }
                profileType.text = typeText

                var rx = proxyEntity.rx
                var tx = proxyEntity.tx
                proxyEntity.stats?.let { stats ->
                    rx += stats.rxTotal
                    tx += stats.txTotal
                }

                val showTraffic = rx + tx != 0L
                trafficText.isVisible = showTraffic
                if (showTraffic) {
                    trafficText.text = view.context.getString(
                        R.string.traffic,
                        FormatFileSizeCompat.formatFileSize(view.context, tx, DataStore.useIECUnit),
                        FormatFileSizeCompat.formatFileSize(view.context, rx, DataStore.useIECUnit)
                    )
                }

                var address = proxyEntity.displayAddress()
                if (proxyEntity.requireBean().name.isEmpty() || !parent.alwaysShowAddress) {
                    address = ""
                }
                profileAddress.text = address
                // NextClave: the address/traffic row always occupies its space,
                // so the card size never changes when traffic appears on connect.
                when {
                    proxyEntity.status <= 0 -> {
                        if (showTraffic) {
                            profileStatus.text = trafficText.text
                            profileStatus.setTextColor(requireContext().getColorAttr(android.R.attr.textColorSecondary))
                            trafficText.text = ""
                        } else {
                            profileStatus.text = ""
                        }
                    }
                    proxyEntity.status == 1 -> {
                        profileStatus.text = getString(R.string.available, proxyEntity.ping)
                        profileStatus.setTextColor(requireContext().getColour(R.color.material_green_500))
                    }
                    proxyEntity.status == 2 -> {
                        profileStatus.text = proxyEntity.error
                        profileStatus.setTextColor(requireContext().getColour(R.color.material_red_500))
                    }
                    proxyEntity.status == 3 -> {
                        // NextClave: dead node shows a slightly larger grayscale
                        // 😵 instead of the "unavailable" text; tap still reveals
                        // the actual error. The grayscale is baked into a bitmap:
                        // a Paint colorFilter on the emoji text was visually lost
                        // when RecyclerView re-drew recycled views during scroll
                        // (the colored emoji came back), a pre-grayed bitmap can not.
                        profileStatus.text = ""
                        profileStatus.setCompoundDrawablesRelativeWithIntrinsicBounds(
                            null, null, getDeadNodeDrawable(view.context), null
                        )
                    }
                }

                if (proxyEntity.status != 3) {
                    profileStatus.setCompoundDrawablesRelativeWithIntrinsicBounds(
                        null, null, null, null
                    )
                }

                profileStatus.isClickable = proxyEntity.status == 3 || proxyEntity.status == 1

                if (!parent.select) {
                    val isInsecure = DataStore.profileSecurityAdvisory && proxyEntity.requireBean().isInsecure
                    if (isInsecure) {
                        // NextClave: small subtle warning icon instead of the ugly red square
                        shareLayer.setBackgroundColor(Color.TRANSPARENT)
                        shareButton.setImageResource(R.drawable.ic_baseline_warning_24)
                        shareButton.setColorFilter(requireContext().getColour(R.color.material_red_400))
                    } else {
                        shareLayer.setBackgroundColor(Color.TRANSPARENT)
                        shareButton.setImageResource(R.drawable.ic_social_share)
                        shareButton.setColorFilter(Color.GRAY)
                    }
                    shareButton.isVisible = true
                }
            }

            fun showShare(anchor: View) {
                val profile = entity
                val popup = PopupMenu(requireContext(), anchor)
                popup.menuInflater.inflate(R.menu.profile_share_menu, popup.menu)

                if (!profile.hasShareLink() && profile.wgBean == null) {
                    popup.menu.removeItem(R.id.action_qr)
                    popup.menu.removeItem(R.id.action_clipboard)
                }
                if (showBackup && profile.canExportBackup()) {
                    popup.menu.findItem(R.id.action_export_backup).isVisible = true
                }

                popup.setOnMenuItemClickListener(this@ConfigurationHolder)
                popup.show()
            }

            fun updateTraffic(proxyEntity: ProxyEntity) {
                val parent = parent ?: return
                if (!::entity.isInitialized) return

                entity.stats = proxyEntity.stats

                var rx = proxyEntity.rx
                var tx = proxyEntity.tx

                val stats = proxyEntity.stats
                if (stats != null) {
                    rx += stats.rxTotal
                    tx += stats.txTotal
                }

                val showTraffic = rx + tx != 0L
                trafficText.isVisible = showTraffic
                if (showTraffic) {
                    trafficText.text = view.context.getString(
                        R.string.traffic,
                        FormatFileSizeCompat.formatFileSize(view.context, tx, DataStore.useIECUnit),
                        FormatFileSizeCompat.formatFileSize(view.context, rx, DataStore.useIECUnit)
                    )
                }

                // NextClave: the address/traffic row always occupies its space
                // (reserved in layout), so the card size never jumps.

                if (proxyEntity.status <= 0) {
                    if (showTraffic) {
                        profileStatus.text = trafficText.text
                        profileStatus.setTextColor(requireContext().getColorAttr(android.R.attr.textColorSecondary))
                        trafficText.text = ""
                    } else {
                        profileStatus.text = ""
                    }
                }
            }

            fun showTesting() {
                if (!::entity.isInitialized) return
                profileStatus.text = "…"
                profileStatus.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    null, null, null, null
                )
                profileStatus.setTextColor(view.context.getColorAttr(android.R.attr.textColorSecondary))
            }

            fun showCode(link: String) {
                QRCodeDialog(link).showAllowingStateLoss(parentFragmentManager)
            }

            fun export(link: String) {
                val success = SagerNet.trySetPrimaryClip(link)
                (activity as MainActivity).snackbar(if (success) R.string.action_export_msg else R.string.action_export_err)
                    .show()
            }

            override fun onMenuItemClick(item: MenuItem): Boolean {
                try {
                    when (item.itemId) {
                        R.id.action_qr -> {
                            if (entity.wgBean != null) {
                                entity.wgBean?.toConf()?.let { showCode(it) }
                            } else {
                                entity.toLink()?.let { showCode(it) }
                            }
                        }
                        R.id.action_clipboard -> {
                            if (entity.wgBean != null) {
                                entity.wgBean?.toConf()?.let { export(it) }
                            } else {
                                entity.toLink()?.let { export(it) }
                            }
                        }
                        R.id.action_export_config_clipboard -> export(entity.exportConfig().first)
                        R.id.action_export_config_file -> {
                            val cfg = entity.exportConfig()
                            DataStore.serverConfig = cfg.first
                            startFilesForResult(
                                (parentFragment as ConfigurationFragment).exportConfig, cfg.second
                            )
                        }
                        R.id.action_export_backup_clipboard -> export(entity.requireBean().exportBackup())
                    }
                } catch (e: Exception) {
                    Logs.w(e)
                    (activity as MainActivity).snackbar(e.readableMessage).show()
                    return true
                }
                return true
            }
        }

        private val editProfileLauncher =
            registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                if (result.resultCode == Activity.RESULT_OK) {
                    if (DataStore.currentProfile == DataStore.editingId) {
                        needReload()
                    }
                }
            }

    }

    private val exportConfig = registerForActivityResult(ActivityResultContracts.CreateDocument()) { data ->
        if (data != null) {
            runOnDefaultDispatcher {
                try {
                    (requireActivity() as MainActivity).contentResolver.openOutputStream(data)!!
                        .bufferedWriter()
                        .use {
                            it.write(DataStore.serverConfig)
                        }
                    onMainDispatcher {
                        snackbar(getString(R.string.action_export_msg)).show()
                    }
                } catch (e: Exception) {
                    Logs.w(e)
                    onMainDispatcher {
                        snackbar(e.readableMessage).show()
                    }
                }

            }
        }
    }
}