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

package io.nekohasekai.sagernet.utils

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import android.os.Build
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.ktx.app
import io.nekohasekai.sagernet.ktx.listenForPackageChanges
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean

object PackageCache {

    lateinit var installedPackages: Map<String, PackageInfo>
    lateinit var installedApps: Map<String, ApplicationInfo>
    lateinit var packageMap: Map<String, Int>
    val uidMap = HashMap<Int, HashSet<String>>()
    val loaded = Mutex(true)
    var registered = AtomicBoolean(false)

    fun register() {
        if (registered.getAndSet(true)) return
        reload()
        app.listenForPackageChanges(false) {
            reload()
            labelMap.clear()
            iconCache.evictAll()
        }
        loaded.unlock()
    }

    @SuppressLint("InlinedApi")
    fun reload() {
        installedPackages = if (DataStore.queryAllPackagesAlternativeMethod) {
            app.packageManager.getPackagesHoldingPermissions(
                arrayOf(Manifest.permission.INTERNET),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    PackageManager.MATCH_UNINSTALLED_PACKAGES
                } else {
                    @Suppress("DEPRECATION")
                    PackageManager.GET_UNINSTALLED_PACKAGES
                }
            )
        } else {
            app.packageManager.getInstalledPackages(
                PackageManager.GET_PERMISSIONS or
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                            PackageManager.MATCH_UNINSTALLED_PACKAGES
                        } else {
                            @Suppress("DEPRECATION")
                            PackageManager.GET_UNINSTALLED_PACKAGES
                        }
            ).filter {
                when (it.packageName) {
                    "android" -> true
                    else -> it.requestedPermissions?.contains(Manifest.permission.INTERNET) == true
                }
            }
        }.associateBy { it.packageName }

        val installed = if (DataStore.queryAllPackagesAlternativeMethod) {
            installedPackages.map { it.value.applicationInfo }
        } else {
            app.packageManager.getInstalledApplications(PackageManager.GET_META_DATA)
        }
        installedApps = installed.associateBy { it.packageName }
        packageMap = installed.associate { it.packageName to it.uid }
        uidMap.clear()
        for (info in installed) {
            val uid = info.uid
            uidMap.getOrPut(uid) { HashSet() }.add(info.packageName)
        }
    }

    operator fun get(uid: Int) = uidMap[uid]
    operator fun get(packageName: String) = packageMap[packageName]

    fun awaitLoadSync() {
        if (::packageMap.isInitialized) {
            return
        }
        if (!registered.get()) {
            register()
            return
        }
        runBlocking {
            loaded.withLock {
                // just await
            }
        }
    }

    private val labelMap = mutableMapOf<String, String>()
    fun loadLabel(packageName: String): String {
        var label = labelMap[packageName]
        if (label != null) return label
        val info = installedApps[packageName] ?: return packageName
        label = info.loadLabel(app.packageManager).toString()
        labelMap[packageName] = label
        return label
    }

    // NextClave fix20: the traffic stats / active apps / app-list screens used
    // to call loadIcon() on every rebind (the traffic screen rebinds on every
    // stats tick). Each call re-decodes the app icon at full resource size
    // (~0.5-1.5 MB of native bitmap per icon) and the churn piles up between
    // GCs - a dump showed 155 live bitmaps / ~140 MB native heap plus a
    // matching GPU texture churn. Rasterize every icon ONCE at row size
    // (48dp) into a small bitmap and hand out the cached drawable.
    private val iconCache = LruCache<String, BitmapDrawable>(128)

    fun loadIcon(packageName: String): BitmapDrawable? {
        iconCache.get(packageName)?.let { return it }
        val info = installedApps[packageName] ?: return null
        return try {
            val drawable = info.loadIcon(app.packageManager)
            val side = (48 * app.resources.displayMetrics.density).toInt().coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, side, side)
            drawable.draw(canvas)
            BitmapDrawable(app.resources, bitmap).also { iconCache.put(packageName, it) }
        } catch (e: Exception) {
            null
        }
    }

}