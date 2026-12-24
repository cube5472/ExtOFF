/******************************************************************************
 *                                                                            *
 * Copyright (C) 2024  dyhkwong                                               *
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
 * along with this program. If not, see <https://www.gnu.org/licenses/>.      *
 *                                                                            *
 ******************************************************************************/

package io.nekohasekai.sagernet.group

import androidx.core.net.toUri
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.GroupManager
import io.nekohasekai.sagernet.GroupOrder
import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.database.ProxyGroup
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.database.SubscriptionBean
import io.nekohasekai.sagernet.fmt.AbstractBean
import io.nekohasekai.sagernet.fmt.clashr.ClashRules
import io.nekohasekai.sagernet.fmt.mieru.MieruBean
import io.nekohasekai.sagernet.fmt.shadowsocks.parseShadowsocksConfig
import io.nekohasekai.sagernet.fmt.wireguard.parseWireGuardConfig
import io.nekohasekai.sagernet.ktx.*
import libexclavecore.Libexclavecore
import org.yaml.snakeyaml.DumperOptions
import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.Constructor
import org.yaml.snakeyaml.nodes.MappingNode
import org.yaml.snakeyaml.nodes.Node
import org.yaml.snakeyaml.nodes.ScalarNode
import org.yaml.snakeyaml.nodes.SequenceNode
import org.yaml.snakeyaml.nodes.Tag
import org.yaml.snakeyaml.representer.Representer
import org.yaml.snakeyaml.resolver.Resolver
import java.util.regex.Pattern

@Suppress("EXPERIMENTAL_API_USAGE")
object RawUpdater : GroupUpdater() {

    // NextClave: some panels hand the mieru node out only to mihomo-core
    // clients: a mihomo/1.19.x or clash.meta/1.19.x User-Agent receives a
    // Clash YAML whose proxies: list contains the mieru node, while other
    // User-Agents (ours included) receive a share-link list without any
    // mieru:// entry at all. The complement fetch below presents such a UA
    // once per update when needed; keep it a current mihomo-core version.
    private const val MIERU_COMPLEMENT_USER_AGENT = "mihomo/1.19.2"

    override suspend fun doUpdate(
        proxyGroup: ProxyGroup,
        subscription: SubscriptionBean,
        userInterface: GroupManager.Interface?,
        byUser: Boolean
    ) {

        val link = subscription.link
        var proxies: List<AbstractBean>
        if (link.startsWith("content://", ignoreCase = true)) {
            val contentText = app.contentResolver.openInputStream(link.toUri())
                ?.bufferedReader()
                ?.use { it.readText() }

            // NextClave: clash-r — cache Clash rules BEFORE node parsing so that
            // routing-only Clash configs (rules without proxies:) are still
            // registered even when the subscription yields no profiles
            if (contentText != null) {
                ClashRules.onSubscriptionContent(contentText)
            }
            // NextClave: panel metadata from the body's `#key: value` comments
            // (no response headers exist for a content:// link)
            if (contentText != null) {
                applyMetadata(SubscriptionMetadata.read({ "" }, contentText), subscription)
            }
            proxies = contentText?.let { parseRaw(contentText) }
                ?: error(app.getString(R.string.no_proxies_found_in_subscription))
        } else {
            val response = Libexclavecore.newHttpClient().apply {
                if (subscription.pinnedCertificateSha256.isNotEmpty()) {
                    pinCertificateSha256(subscription.pinnedCertificateSha256)
                }
                if (subscription.allowInsecure) {
                    insecureSkipVerify()
                }
                if (SagerNet.started && DataStore.startedProfile > 0) {
                    useUDS(SagerNet.deviceStorage.noBackupFilesDir.toString() + "/ipc.sock")
                }
            }.newRequest().apply {
                setURL(subscription.link)
                if (subscription.customUserAgent.isNotEmpty()) {
                    setUserAgent(subscription.customUserAgent)
                } else {
                    setUserAgent(USER_AGENT)
                }
                if (subscription.httpHeaders.isNotEmpty()) {
                    for (header in subscription.httpHeaders.replace("\r\n", "\n").split("\n")) {
                        if (header.isEmpty()) continue
                        if (!header.contains(":")) error("invalid http header")
                        setHeader(header.substringBefore(":"), header.substringAfter(":").trimStart())
                    }
                }
                if ((subscription.spoofClient ?: 0) > 0) {
                    // NextClave: present the client identity the panel expects —
                    // UA and HWID are built into the mod and applied automatically
                    // from the dropdown selection; overrides the custom UA and
                    // custom headers above
                    val client = subscription.spoofClient
                    setUserAgent(ClientSpoof.userAgent(client))
                    for ((name, value) in ClientSpoof.headers(client)) {
                        setHeader(name, value)
                    }
                    Logs.i("NextClave: subscription fetch spoofed as ${ClientSpoof.clientName(client)} (x-hwid: ${ClientSpoof.hwid(client)})")
                }
            }.execute()

            // NextClave: clash-r — cache Clash rules BEFORE node parsing so that
            // routing-only Clash configs (rules without proxies:) are still
            // registered even when the subscription yields no profiles
            ClashRules.onSubscriptionContent(response.contentString)
            proxies = parseRaw(response.contentString).orEmpty()

            // NextClave: mieru complement — a panel may publish the mieru node
            // only to mihomo-core User-Agents (a Clash YAML proxies entry) and
            // never emit mieru:// share links, so mieru would stay invisible no
            // matter how well the app parses it. When the primary response
            // produced no mieru profile, re-fetch once with a mihomo UA and
            // merge in the mieru nodes that are not already present; mieru then
            // imports exactly like every other protocol. A failed or empty
            // complement fetch never fails the subscription update.
            if (proxies.none { it is MieruBean }) {
                try {
                    val complementResponse = Libexclavecore.newHttpClient().apply {
                        if (SagerNet.started && DataStore.startedProfile > 0) {
                            useUDS(SagerNet.deviceStorage.noBackupFilesDir.toString() + "/ipc.sock")
                        }
                    }.newRequest().apply {
                        setURL(subscription.link)
                        setUserAgent(MIERU_COMPLEMENT_USER_AGENT)
                    }.execute()
                    val complementMieru = parseRaw(complementResponse.contentString)
                        .orEmpty()
                        .filterIsInstance<MieruBean>()
                    val existingNames = proxies.mapTo(HashSet()) { it.displayName() }
                    val merged = complementMieru.filter { existingNames.add(it.displayName()) }
                    if (merged.isNotEmpty()) {
                        proxies = proxies + merged
                        Logs.i("NextClave: mieru complement fetch added ${merged.size} node(s): " +
                            merged.joinToString(", ") { it.displayName() })
                    }
                } catch (e: Exception) {
                    Logs.w("NextClave: mieru complement fetch failed: ${e.message}")
                }
            }

            if (proxies.isEmpty()) {
                error(app.getString(R.string.no_proxies_found))
            }

            // NextClave: panel metadata (Throne's SubscriptionMetadata) —
            // Subscription-UserInfo quota/expiry, Profile-Title, Announce and
            // profile-update-interval headers, then the body's leading
            // `#key: value` comment lines for whatever the headers left out
            applyMetadata(SubscriptionMetadata.read(response::getHeader, response.contentString), subscription)
        }

        proxies.forEach { it.applyDefaultValues() }

        // NextClave: Throne-style include/exclude name filters (subscription
        // editor: "exclude name regex" / "include name regex"). Matching is
        // case-insensitive like Throne's SubscriptionNameFilter; an invalid
        // regex is logged and ignored instead of failing the whole update.
        var filterDropped = 0
        if (subscription.nameFilter.isNotEmpty()) {
            try {
                val pattern = Regex(subscription.nameFilter, RegexOption.IGNORE_CASE)
                val before = proxies.size
                proxies = proxies.filter { !pattern.containsMatchIn(it.displayName()) }
                val dropped = before - proxies.size
                if (dropped > 0) {
                    Logs.i("NextClave: exclude filter '${subscription.nameFilter}' dropped $dropped nodes")
                }
                filterDropped += dropped
            } catch (e: Exception) {
                Logs.w("NextClave: invalid exclude regex '${subscription.nameFilter}' ignored (${e.message})")
            }
        }
        if (subscription.nameFilter1.isNotEmpty()) {
            try {
                val pattern = Regex(subscription.nameFilter1, RegexOption.IGNORE_CASE)
                val before = proxies.size
                proxies = proxies.filter { pattern.containsMatchIn(it.displayName()) }
                Logs.i("NextClave: include filter '${subscription.nameFilter1}' kept ${proxies.size}/$before nodes")
                filterDropped += before - proxies.size
            } catch (e: Exception) {
                Logs.w("NextClave: invalid include regex '${subscription.nameFilter1}' ignored (${e.message})")
            }
        }

        val proxiesMap = LinkedHashMap<String, AbstractBean>()
        for (proxy in proxies) {
            var index = 0
            var name = proxy.displayName()
            while (proxiesMap.containsKey(name)) {
                println("Exists name: $name")
                index++
                name = name.replace(" (${index - 1})", "")
                name = "$name ($index)"
                proxy.name = name
            }
            proxiesMap[proxy.displayName()] = proxy
        }
        proxies = proxiesMap.values.toList()

        val exists = SagerDatabase.proxyDao.getByGroup(proxyGroup.id)
        val duplicate = ArrayList<String>()
        if (subscription.deduplication) {
            val uniqueProxies = LinkedHashSet<Protocols.Deduplication>()
            val uniqueNames = HashMap<Protocols.Deduplication, String>()
            for (p in proxies) {
                val proxy = Protocols.Deduplication(p, p.javaClass.toString())
                if (!uniqueProxies.add(proxy)) {
                    val index = uniqueProxies.indexOf(proxy)
                    if (uniqueNames.containsKey(proxy)) {
                        val name = uniqueNames[proxy]!!.replace(" ($index)", "")
                        if (name.isNotEmpty()) {
                            duplicate.add("$name ($index)")
                            uniqueNames[proxy] = ""
                        }
                    }
                    duplicate.add(p.displayName() + " ($index)")
                } else {
                    uniqueNames[proxy] = p.displayName()
                }
            }
            uniqueProxies.retainAll(uniqueNames.keys)
            proxies = uniqueProxies.toList().map { it.bean }
        }

        val nameMap = proxies.associateBy { bean ->
            bean.displayName()
        }

        val toDelete = ArrayList<ProxyEntity>()
        val toReplace = exists.mapNotNull { entity ->
            val name = entity.displayName()
            if (nameMap.contains(name)) name to entity else let {
                toDelete.add(entity)
                null
            }
        }.toMap()

        val toUpdate = ArrayList<ProxyEntity>()
        val added = mutableListOf<String>()
        val updated = mutableMapOf<String, String>()
        val deleted = toDelete.map { it.displayName() }

        // NextClave: when the group is in manual (ORIGIN) order, keep the
        // user's drag arrangement across subscription updates: existing
        // profiles keep their userOrder, new profiles are appended at the
        // end. Otherwise the subscription order wins, as upstream.
        val preserveManualOrder = proxyGroup.order == GroupOrder.ORIGIN
        val manualOrderBase = if (preserveManualOrder) {
            SagerDatabase.proxyDao.getByGroup(proxyGroup.id).maxOfOrNull { it.userOrder } ?: 0L
        } else 0L
        var manualOrderSeq = 0L
        var userOrder = 1L
        var changed = toDelete.size
        for ((name, bean) in nameMap.entries) {
            if (toReplace.contains(name)) {
                val entity = toReplace[name]!!
                val existsBean = entity.requireBean()
                existsBean.applyFeatureSettings(bean)
                when {
                    existsBean != bean -> {
                        changed++
                        entity.putBean(bean)
                        toUpdate.add(entity)
                        updated[entity.displayName()] = name
                    }
                    !preserveManualOrder && entity.userOrder != userOrder -> {
                        entity.putBean(bean)
                        toUpdate.add(entity)
                        entity.userOrder = userOrder
                    }
                }
            } else {
                changed++
                SagerDatabase.proxyDao.addProxy(ProxyEntity(
                    groupId = proxyGroup.id,
                    userOrder = if (preserveManualOrder) {
                        manualOrderBase + (++manualOrderSeq)
                    } else userOrder
                ).apply {
                    putBean(bean)
                })
                added.add(name)
            }
            userOrder++
        }

        SagerDatabase.proxyDao.updateProxy(toUpdate)
        SagerDatabase.proxyDao.deleteProxy(toDelete)

        subscription.lastUpdated = System.currentTimeMillis() / 1000
        SagerDatabase.groupDao.updateGroup(proxyGroup)
        finishUpdate(proxyGroup)

        if (byUser && userInterface != null) {
            userInterface.onUpdateSuccess(proxyGroup, changed, added, updated, deleted, duplicate, filterDropped)
        }
    }

    // NextClave: store what the panel said about itself into the subscription
    // bean. The quota semantics match the previous inline parser: traffic is
    // tracked when upload or download is present, remaining = total - used
    // when the panel reports a total; -1 = unknown.
    private fun applyMetadata(info: SubscriptionMetadata.Info, subscription: SubscriptionBean) {
        subscription.apply {
            if (info.upload > 0 || info.download > 0) {
                val used = maxOf(info.upload, 0L) + maxOf(info.download, 0L)
                bytesUsed = used
                bytesRemaining = if (info.total > 0) info.total - used else -1L
            } else {
                bytesUsed = -1L
                bytesRemaining = -1L
            }
            expiryDate = info.expire
            subTitle = info.title
            announce = info.announce
            serverInterval = info.serverInterval
        }
        val parts = mutableListOf<String>()
        if (info.title.isNotEmpty()) parts.add("title='${info.title}'")
        if (info.announce.isNotEmpty()) parts.add("announce=${info.announce.length} chars")
        if (info.serverInterval > 0) parts.add("update-interval=${info.serverInterval}h")
        if (info.hasQuota) parts.add("quota present")
        if (parts.isNotEmpty()) {
            Logs.i("NextClave: subscription metadata: " + parts.joinToString(", "))
        }
    }

    @Suppress("UNCHECKED_CAST")
    fun parseRaw(text: String): List<AbstractBean>? {
        try {
            val options = DumperOptions()
            val yaml = Yaml(YAMLConstructor(LoaderOptions()), Representer(options), options, object : Resolver() {
                override fun addImplicitResolver(tag: Tag, regexp: Pattern, first: String?, limit: Int) {
                    when (tag) {
                        Tag.FLOAT -> {}
                        Tag.BOOL -> super.addImplicitResolver(tag, Pattern.compile("^(?:true|True|TRUE|false|False|FALSE)$"), "tTfF", limit)
                        else -> super.addImplicitResolver(tag, regexp, first, limit)
                    }
                }
            }).apply {
                // https://github.com/SagerNet/SagerNet/blob/70e684bae81d4bb4203e860ab88c4319e88f944d/app/src/main/java/io/nekohasekai/sagernet/group/RawUpdater.kt#L229
                // IDK why but `!<str>` is obviously widely used in Clash ecology
                // https://github.com/search?q=!%3Cstr%3E&type=code
                // addTypeDescription(TypeDescription(String::class.java, "str"))
            }.loadAs(text, Map::class.java)
            (yaml["proxies"] as? List<Map<String, Any?>>)?.let { proxies ->
                parseClashProxies(proxies).takeIf { it.isNotEmpty() }?.let {
                    return it
                }
            }
        } catch (_: Exception) {}
        try {
            parseJSONConfig(text).takeIf { it.isNotEmpty() }?.let {
                return it
            }
        } catch (_: Exception) {}
        try {
            parseShareLinks(text.decodeBase64()).takeIf { it.isNotEmpty() }?.let {
                return it
            }
        } catch (_: Exception) {}
        try {
            parseShareLinks(text).takeIf { it.isNotEmpty() }?.let {
                return it
            }
        } catch (_: Exception) {}
        try {
            parseWireGuardConfig(text).takeIf { it.isNotEmpty() }?.let {
                return it
            }
        } catch (_: Exception) {}
        return null
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseJSONConfig(text: String): List<AbstractBean> {
        val jsonElement = parseJson(stripJson(text, stripTrailingCommas = true))
        if (jsonElement.isJsonArray) {
            // https://github.com/XTLS/Xray-core/discussions/3765 WTF
            val beans = ArrayList<AbstractBean>()
            jsonElement.asJsonArray.forEach {
                if (!it.isJsonObject) {
                    return listOf()
                }
                val prefix = it.asJsonObject.getString("remarks", ignoreCase = true)
                val outbounds = it.asJsonObject.getArray("outbounds", ignoreCase = true)
                outbounds?.forEach { outbound ->
                    val parsed = parseV2RayOutbound(outbound)
                    if (!prefix.isNullOrEmpty()) {
                        parsed.forEach { bean ->
                            bean.initializeDefaultValues()
                            bean.name = "$prefix ${bean.displayName()}"
                        }
                    }
                    beans.addAll(parsed)
                }
            }
            return beans
        }
        if (!jsonElement.isJsonObject) {
            return listOf()
        }
        val jsonObject = jsonElement.asJsonObject
        val beans = ArrayList<AbstractBean>()
        when {
            jsonObject.contains("protocol", ignoreCase = true) -> {
                // V2Ray JSONv4 outbound or V2Ray JSONv5 outbound
                return parseV2Ray5Outbound(jsonObject).takeIf { it.isNotEmpty() }
                    ?: parseV2RayOutbound(jsonObject)
            }
            jsonObject.contains("proxies", ignoreCase = true) -> {
                // Clash YAML
                return listOf()
            }
            jsonObject.getInt("version") != null && jsonObject.contains("servers") -> {
                // SIP008
                val element = parseJson(text)
                if (!element.isJsonObject) {
                    return listOf()
                }
                element.asJsonObject.getArray("servers")?.forEach { server ->
                    parseShadowsocksConfig(server)?.let {
                        beans.add(it)
                    }
                }
                return beans
            }
            jsonObject.contains("type") -> {
                // sing-box outbound/endpoint
                return parseSingBoxEndpoint(jsonObject).takeIf { it.isNotEmpty() }
                    ?: parseSingBoxOutbound(jsonObject)
            }
            else -> {
                val outbounds = jsonObject.getArray("outbounds", ignoreCase = true)
                val endpoints = jsonObject.getArray("endpoints", ignoreCase = true)
                val isV2Ray = !outbounds.isNullOrEmpty() && outbounds[0].contains("protocol", ignoreCase = true)
                if (isV2Ray) {
                    // V2Ray JSONv4 or V2Ray JSONv5
                    outbounds.forEach {
                        beans.addAll(parseV2Ray5Outbound(it).takeIf { it.isNotEmpty() }
                            ?: parseV2RayOutbound(it))
                    }
                    return beans
                }
                val isSingBox = !endpoints.isNullOrEmpty() || (!outbounds.isNullOrEmpty() && outbounds[0].contains("type"))
                if (isSingBox) {
                    // sing-box
                    outbounds?.forEach {
                        beans.addAll(parseSingBoxOutbound(it))
                    }
                    endpoints?.forEach {
                        beans.addAll(parseSingBoxEndpoint(it))
                    }
                    return beans
                }
                return listOf()
            }
        }
    }
}

class YAMLConstructor(
    options: LoaderOptions,
) : Constructor(options) {
    override fun constructObject(node: Node): Any? {
        when (node.tag) {
            Tag.NULL, Tag.BOOL, Tag.INT, Tag.FLOAT, Tag.STR, Tag.SEQ, Tag.MAP, Tag.BINARY,
            Tag.TIMESTAMP, Tag.SET, Tag.OMAP, Tag.PAIRS, Tag.YAML, Tag.MERGE -> {
                return super.constructObject(node)
            }
        }
        // ignore unknown tags
        return when (node) {
            is MappingNode -> constructMapping(node)
            is SequenceNode -> constructSequence(node)
            is ScalarNode -> constructScalar(node)
            else -> null
        }
    }
}
