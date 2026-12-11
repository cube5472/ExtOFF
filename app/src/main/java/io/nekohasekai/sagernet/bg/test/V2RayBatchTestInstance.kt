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

package io.nekohasekai.sagernet.bg.test

import android.net.Network
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import io.nekohasekai.sagernet.bg.GuardedProcessPool
import io.nekohasekai.sagernet.bg.LocalResolver
import io.nekohasekai.sagernet.bg.proto.V2RayInstance
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.fmt.TAG_AGENT
import io.nekohasekai.sagernet.fmt.TAG_BLOCK
import io.nekohasekai.sagernet.fmt.TAG_BYPASS
import io.nekohasekai.sagernet.fmt.TAG_DIRECT
import io.nekohasekai.sagernet.fmt.TAG_DNS_OUT
import io.nekohasekai.sagernet.fmt.V2rayBuildResult
import io.nekohasekai.sagernet.ktx.Logs
import io.nekohasekai.sagernet.ktx.parseJson
import io.nekohasekai.sagernet.ktx.readableMessage
import io.nekohasekai.sagernet.ktx.runOnDefaultDispatcher
import io.nekohasekai.sagernet.ktx.tryResume
import io.nekohasekai.sagernet.ktx.tryResumeWithException
import io.nekohasekai.sagernet.utils.DefaultNetworkListener
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import libexclavecore.Libexclavecore
import kotlin.coroutines.Continuation
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.suspendCoroutine

/**
 * Nodes per batch build (Throne uses 100; 50 keeps the single-instance memory
 * footprint conservative on 2-4 GB phones while still collapsing ~50 core
 * starts into one).
 */
const val BATCH_URL_TEST_SIZE = 50

/**
 * One prebuilt per-node config plus its profile: [io.nekohasekai.sagernet.fmt.buildV2RayConfig]
 * already ran with forTest = true, so every per-node NextClave behavior
 * (fragment/disorder, overrides, plugin socks ports, global front/landing
 * proxy hops, ...) is baked into the outbounds exactly as a single-node test
 * would see them.
 */
data class BatchTestItem(val profile: ProxyEntity, val build: V2rayBuildResult)

/**
 * Nodes that cannot share a merged batch core: a custom full config brings
 * its own inbounds (port conflicts), a balancer adds observatory/balancer
 * routing rules that would hijack the whole merged config. Both keep the
 * classic one-core-per-node test path. Chains (including chains with Naive
 * hops) are compatible: their dokodemo mapping inbounds, plugin socks ports
 * and process launches are merged per node and stay addressable.
 */
fun ProxyEntity.batchUrlTestCompatible(): Boolean {
    if (configBean != null) return false
    if (balancerBean != null) return false
    return true
}

/**
 * NextClave batch URL test: ONE core instance carries the whole chunk. The
 * merged config holds one outbound chain per node, the nodes' mapping
 * inbounds (for chains with external-plugin hops), and one routing rule per
 * slot that matches the slot's synthetic inbound tag:
 * urlTest(inboundTag) -> core dial -> routing context carries that tag ->
 * rule "inboundTag[i] -> outboundTag[i]" -> node i's chain.
 *
 * The two-warmup latency measurement itself is UNCHANGED: every probe still
 * goes through the patched libexclavecore UrlTest (v2rayNG-style warm
 * minimum), only the per-core overhead (init/launch/close per node) is
 * collapsed into one core per chunk.
 */
class V2RayBatchTestInstance(
    val items: List<BatchTestItem>,
    val link: String,
    val timeout: Int,
    val protectPath: String = "",
) : V2RayInstance(items.first().profile), LocalResolver {

    lateinit var continuation: Continuation<Unit>

    /** The synthetic inbound tag routing slot [slot] matches on. */
    private fun batchInboundTag(slot: Int) = "nc-batch-t$slot"

    /**
     * Tests every node of the chunk on the shared core, sequentially inside
     * the chunk (parallel probes inside one instance would contend for
     * CPU/network and skew the measured latency; parallelism across chunks is
     * provided by the urlTest workers). [onResult] is invoked per node as
     * soon as its probe finished, so the counter and the cards update live.
     *
     * Stop cooperation: the probe loop below runs in a detached GlobalScope
     * coroutine — plain suspendCoroutine + runOnDefaultDispatcher do NOT
     * observe job cancellation, so tapping the url-test counter (mainJob
     * cancel in ConfigurationFragment.urlTest) could not stop a chunk and it
     * kept probing all its nodes. Instead the loop captures the CALLER's job
     * and checks it before every node: the in-flight probe finishes (bounded
     * by the user timeout), the rest of the chunk is skipped, the instance is
     * closed through the caller's use{} and the workers exit on their own
     * isActive check, so queued chunks never start.
     */
    suspend fun doTestBatch(onResult: suspend (ProxyEntity, Int, String?) -> Unit) {
        val callerJob: Job? = coroutineContext[Job]
        return suspendCoroutine { c ->
            continuation = c
            processes = GuardedProcessPool {
                Logs.w(it)
                c.tryResumeWithException(it)
            }
            runOnDefaultDispatcher {
                try {
                    init()
                    launch()
                    if (pluginConfigs.isNotEmpty()) {
                        delay(500L)
                    }
                    for ((slot, item) in items.withIndex()) {
                        // NextClave: the counter tap cancelled the caller's
                        // worker job — stop after the in-flight probe
                        if (callerJob?.isActive == false) break
                        try {
                            val result = Libexclavecore.urlTest(
                                v2rayPoint, batchInboundTag(slot), link,
                                timeout, DataStore.unifiedDelay
                            )
                            onResult(item.profile, result, null)
                        } catch (e: Throwable) {
                            onResult(item.profile, 0, e.readableMessage)
                        }
                    }
                    c.tryResume(Unit)
                } catch (e: Exception) {
                    c.tryResumeWithException(e)
                }
            }
        }
    }

    @Volatile
    override var underlyingNetwork: Network? = null

    override suspend fun init() {
        super.init()
        v2rayPoint.withLocalResolver(this)
        v2rayPoint.withAlternativeSystemDialer(protectPath)
        DefaultNetworkListener.start(this) {
            underlyingNetwork = it
        }
    }

    override fun close() {
        runOnDefaultDispatcher {
            DefaultNetworkListener.stop(this)
        }
        super.close()
    }

    /**
     * Merges the per-node forTest builds into one config:
     *  - common service outbounds (block/bypass/dns-out/direct) are taken
     *    once, with the blackhole FIRST so an unmatched dial dies instead of
     *    quietly falling through to a direct connection;
     *  - every node keeps its own outbound chain; each node's tags are
     *    prefixed ("nc-b<slot>-...") so nodes never collide, references
     *    (proxySettings.tag of the next chain hop, pastExternal routing
     *    rules) are renamed together with them;
     *  - ONLY group-shared last hops (tag "$TAG_AGENT-global-<id>": the group
     *    front/landing proxies, built identically and without proxySettings
     *    for every node of the group) are deduplicated: the first node
     *    contributes the outbound, the rest reference it. Chain-entry tags
     *    like "$TAG_AGENT" or "$TAG_AGENT-<id>" are NOT deduplicated — they
     *    belong to different nodes even when equal;
     *  - the nodes' mapping inbounds (dokodemo-door bridges for external
     *    plugin hops, unique localhost ports per node) are carried over with
     *    renamed tags, and so are their per-node routing rules;
     *  - routing gets exactly one slot rule per node plus the carried-over
     *    per-node rules. No route rules, no DNS routing — same AsIs posture
     *    as the single-node test build;
     *  - plugin process entries (Naive hops etc.) survive via config.index,
     *    their localhost socks ports were allocated per node at build time.
     */
    override fun buildConfig() {
        val commonOutbounds = ArrayList<JsonObject>()
        val seenGlobalTags = HashMap<String, String>() // shared-hop old tag -> merged tag
        val mergedInbounds = JsonArray()
        val profileOutbounds = JsonArray()
        val profileRules = JsonArray()
        val index = ArrayList<V2rayBuildResult.IndexEntity>()
        var log: JsonObject? = null
        var dns: JsonObject? = null
        var policy: JsonObject? = null

        items.forEachIndexed { slot, item ->
            val result = item.build
            val root = parseJson(result.config, lenient = true).asJsonObject
            if (result.requireWs || result.requireSh) {
                throw IllegalStateException(
                    "profile \"${item.profile.displayName()}\" needs a browser forwarder " +
                            "and cannot join a batch test"
                )
            }
            if (log == null) {
                log = root.getAsJsonObject("log")
                dns = root.getAsJsonObject("dns")
                policy = root.getAsJsonObject("policy")
            }
            index.addAll(result.index)

            val outbounds = root.getAsJsonArray("outbounds")
                ?: throw IllegalStateException("no outbounds in test build of \"${item.profile.displayName()}\"")

            val mapping = HashMap<String, String>()
            val freshTags = HashSet<String>()
            // pass 1: plan the tag mapping of this node's build
            for (element in outbounds) {
                val outbound = element.asJsonObject
                val oldTag = outbound.get("tag")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
                if (oldTag == TAG_BYPASS || oldTag == TAG_BLOCK || oldTag == TAG_DNS_OUT || oldTag == TAG_DIRECT) {
                    if (commonOutbounds.none { it.get("tag")?.asString == oldTag }) {
                        commonOutbounds.add(outbound.deepCopy())
                    }
                    continue
                }
                if (oldTag.isEmpty()) continue
                val mergedTag = if (oldTag.startsWith("$TAG_AGENT-global-")) {
                    seenGlobalTags.getOrPut(oldTag) { "nc-b$slot-$oldTag" }
                } else {
                    "nc-b$slot-$oldTag"
                }
                if (mergedTag == "nc-b$slot-$oldTag") freshTags.add(oldTag)
                mapping[oldTag] = mergedTag
            }
            // pass 2: rename this node's fresh outbounds and append them
            for (element in outbounds) {
                val outbound = element.asJsonObject
                val oldTag = outbound.get("tag")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
                if (oldTag.isEmpty() || oldTag !in freshTags) continue
                outbound.addProperty("tag", mapping[oldTag])
                renameTagsDeep(outbound, mapping)
                profileOutbounds.add(outbound)
            }
            // mapping inbounds (dokodemo-door bridges of external-plugin hops):
            // never deduplicated, every node gets its own port and tag
            val inbounds = root.getAsJsonArray("inbounds")
            if (inbounds != null) {
                for (element in inbounds) {
                    val inbound = element.asJsonObject
                    val oldTag = inbound.get("tag")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
                    if (oldTag.isNotEmpty()) {
                        val newTag = "nc-b$slot-$oldTag"
                        mapping[oldTag] = newTag
                        inbound.addProperty("tag", newTag)
                    }
                    mergedInbounds.add(inbound)
                }
            }
            // per-node routing rules (pastExternal chain hops, mapping
            // inbound -> direct): carried over with renamed tags
            val rules = root.getAsJsonObject("routing")?.getAsJsonArray("rules")
            if (rules != null) {
                for (element in rules) {
                    val rule = element.asJsonObject
                    renameTagsDeep(rule, mapping)
                    profileRules.add(rule)
                }
            }
            // the slot's routing rule: the synthetic inbound tag selects this node
            val agentTag = result.outboundTags.firstOrNull()
                ?: throw IllegalStateException("no agent tag in test build of \"${item.profile.displayName()}\"")
            val agentMerged = mapping[agentTag]
                ?: throw IllegalStateException("agent tag \"$agentTag\" not mapped in batch merge")
            profileRules.add(JsonObject().apply {
                addProperty("type", "field")
                add("inboundTag", JsonArray().apply { add(batchInboundTag(slot)) })
                addProperty("outboundTag", agentMerged)
            })
        }

        // blackhole first: the default outbound for any dial that somehow
        // misses its slot rule is "dead", never "direct"
        commonOutbounds.sortBy { if (it.get("tag")?.asString == TAG_BLOCK) 0 else 1 }
        val finalOutbounds = JsonArray()
        for (outbound in commonOutbounds) finalOutbounds.add(outbound)
        finalOutbounds.addAll(profileOutbounds)

        val finalRules = JsonArray()
        finalRules.addAll(profileRules)

        val merged = JsonObject().apply {
            add("log", log ?: JsonObject().apply { addProperty("loglevel", "warning") })
            add("dns", dns ?: JsonObject().apply { add("servers", JsonArray()) })
            add("routing", JsonObject().apply {
                addProperty("domainStrategy", "AsIs")
                add("rules", finalRules)
            })
            add("policy", policy ?: JsonObject())
            add("inbounds", mergedInbounds)
            add("outbounds", finalOutbounds)
        }

        Logs.i("NextClave urltest: batch merged ${items.size} node(s), " +
                "outbounds=${finalOutbounds.size()}, inbounds=${mergedInbounds.size()}, " +
                "rules=${finalRules.size()}")

        config = V2rayBuildResult(
            merged.toString(),
            index,
            false,
            0,
            false,
            0,
            emptyList(),
            emptyList(),
            emptyMap(),
            TAG_BYPASS,
            "",
            emptySet(),
            false,
            emptyList(),
            false,
        )
    }

    /**
     * Renames chain-tag references everywhere inside an element: "tag" and
     * "outboundTag" scalars, "inboundTag"/"subjectSelector" arrays, and any
     * nested object (proxySettings.tag of the next chain hop, ...). Only
     * exact matches of [mapping] keys are touched.
     */
    private fun renameTagsDeep(element: JsonElement, mapping: Map<String, String>) {
        if (element.isJsonObject) {
            val obj = element.asJsonObject
            for (key in obj.keySet().toList()) {
                val value = obj.get(key) ?: continue
                when {
                    (key == "tag" || key == "outboundTag") && value.isJsonPrimitive -> {
                        val mapped = mapping[value.asString]
                        if (mapped != null && mapped != value.asString) {
                            obj.addProperty(key, mapped)
                        }
                    }
                    (key == "inboundTag" || key == "subjectSelector") && value.isJsonArray -> {
                        val array = value.asJsonArray
                        for (i in 0 until array.size()) {
                            val entry = array.get(i)
                            if (entry.isJsonPrimitive) {
                                val mapped = mapping[entry.asString]
                                if (mapped != null && mapped != entry.asString) {
                                    array.set(i, JsonPrimitive(mapped))
                                }
                            }
                        }
                    }
                    else -> renameTagsDeep(value, mapping)
                }
            }
        } else if (element.isJsonArray) {
            for (entry in element.asJsonArray) {
                renameTagsDeep(entry, mapping)
            }
        }
    }

}
