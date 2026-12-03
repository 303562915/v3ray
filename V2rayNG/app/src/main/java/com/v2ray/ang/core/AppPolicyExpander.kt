package com.v2ray.ang.core

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.entities.AppPolicyItem

/**
 * Flattens the app policy tree into an ordered rule list.
 *
 * Expansion order is the routing priority: policies are visited in list order, and inside one
 * policy the included policies are visited first, then the policy's own match fields. Because
 * every expanded rule carries the app set that is in effect at that point, a nested policy
 * inherits its parents' apps, and a policy without match fields still becomes a catch-all rule
 * for its apps.
 *
 * The expansion is pure: package names stay package names, and the caller resolves them to uids.
 */
object AppPolicyExpander {

    /** Guards against a hand-edited file that nests deeper than any UI can produce. */
    const val MAX_DEPTH = 8

    data class ExpandedRule(
        val policyId: String,
        val remarks: String?,
        val packages: List<String>,
        val domain: List<String>?,
        val ip: List<String>?,
        val port: String?,
        val network: String?,
        val protocol: List<String>?,
        val outboundTag: String,
    )

    fun expand(policies: List<AppPolicyItem>): List<ExpandedRule> {
        if (policies.isEmpty()) return emptyList()
        // A decoded policy may carry a null id when the stored JSON predates the field, so read it
        // through orEmpty() instead of trusting the declared non-null type.
        val byId = policies.filter { it.id.orEmpty().isNotBlank() }.associateBy { it.id.orEmpty() }
        val result = ArrayList<ExpandedRule>(policies.size)
        policies.filter { it.enabled }.forEach { policy ->
            val policyId = policy.id.orEmpty()
            if (policyId.isBlank()) return@forEach
            val chain = ArrayDeque<String>()
            chain.addLast(policyId)
            expandPolicy(policy, byId, emptyList(), 0, chain, result)
        }
        return result
    }

    private fun expandPolicy(
        policy: AppPolicyItem,
        byId: Map<String, AppPolicyItem>,
        inheritedPackages: List<String>,
        depth: Int,
        chain: ArrayDeque<String>,
        out: MutableList<ExpandedRule>,
    ) {
        if (depth > MAX_DEPTH) return
        val packages = mergePackages(inheritedPackages, policy.packages)
        policy.includes.orEmpty().forEach { rawId ->
            val childId = rawId.trim()
            if (childId.isEmpty() || childId in chain) return@forEach
            val child = byId[childId] ?: return@forEach
            if (!child.enabled) return@forEach
            chain.addLast(childId)
            expandPolicy(child, byId, packages, depth + 1, chain, out)
            chain.removeLast()
        }
        out.add(
            ExpandedRule(
                policyId = policy.id.orEmpty(),
                remarks = policy.remarks,
                packages = packages,
                domain = policy.domain.cleanList(),
                ip = policy.ip.cleanList(),
                port = policy.port?.trim()?.takeIf { it.isNotEmpty() },
                network = policy.network?.trim()?.takeIf { it.isNotEmpty() },
                protocol = policy.protocol.cleanList(),
                outboundTag = policy.outboundTag?.trim()?.takeIf { it.isNotEmpty() } ?: AppConfig.TAG_PROXY,
            )
        )
    }

    private fun mergePackages(inherited: List<String>, own: List<String>?): List<String> {
        if (own.isNullOrEmpty()) return inherited
        val merged = ArrayList<String>(inherited.size + own.size)
        merged.addAll(inherited)
        own.forEach { raw ->
            val packageName = raw.trim()
            if (packageName.isNotEmpty() && packageName !in merged) {
                merged.add(packageName)
            }
        }
        return merged
    }

    private fun List<String>?.cleanList(): List<String>? {
        if (this.isNullOrEmpty()) return null
        return map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .takeIf { it.isNotEmpty() }
    }
}
