package com.v2ray.ang.handler

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.entities.RulesetItem
import com.v2ray.ang.util.LogUtil
import java.util.UUID

/**
 * What one sync of the managed service switches has to do: the services that do not have a rule
 * yet, and the generated rules whose service was turned off.
 *
 * @param create services to write a routing rule for.
 * @param remove ids stored in the rules that are no longer enabled.
 */
internal data class ServiceRulePlan(
    val create: List<ManagedService>,
    val remove: List<String>,
) {
    val isEmpty: Boolean get() = create.isEmpty() && remove.isEmpty()
}

/**
 * Decides a sync from the enabled services and the rules that already exist. Pure, so the rule
 * "one rule per enabled service, and a disabled service loses its rule" is testable without MMKV.
 *
 * @param existingServiceIds the `serviceId` values already present in the routing table.
 */
internal fun planServiceRules(
    enabled: Set<String>,
    existingServiceIds: Set<String>
): ServiceRulePlan {
    val wanted = enabled.mapNotNull { ManagedServiceCatalog.byId(it) }
    val wantedIds = wanted.mapTo(HashSet()) { it.id }
    val create = wanted.filter { it.id !in existingServiceIds }
    val remove = existingServiceIds.filter { it !in wantedIds }
    return ServiceRulePlan(create = create, remove = remove)
}

/**
 * Writes the service switches into the routing table.
 *
 * Every generated rule carries the service id it came from, so the next sync can replace exactly its
 * own rules and never touch one the user wrote by hand. The rules are appended to the user list,
 * which keeps them after any rule the user wrote and before the app's own catch-all rule.
 */
object ManagedServiceRules {

    private const val TAG = "ManagedServiceRules"

    /** The generated rule that refuses QUIC: a separate switch, so it gets a fixed service id. */
    const val QUIC_SERVICE_ID = "quic-block"

    fun isGenerated(rule: RulesetItem): Boolean = !rule.serviceId.isNullOrBlank()

    /** The routing rule of one service, pointed at [target] unless the service is meant to be blocked. */
    fun serviceRule(service: ManagedService, target: String): RulesetItem = RulesetItem(
        id = UUID.randomUUID().toString(),
        remarks = service.name,
        domain = service.domains,
        outboundTag = if (service.block) AppConfig.TAG_BLOCKED else resolvedTarget(target),
        serviceId = service.id,
        enabled = true,
    )

    private fun quicRule(): RulesetItem = RulesetItem(
        id = UUID.randomUUID().toString(),
        remarks = "QUIC",
        network = "udp",
        port = "443",
        outboundTag = AppConfig.TAG_BLOCKED,
        serviceId = QUIC_SERVICE_ID,
        enabled = true,
    )

    /** An empty target means "whatever is selected right now", which the core calls `proxy`. */
    private fun resolvedTarget(target: String): String =
        target.takeIf { it.isNotBlank() } ?: AppConfig.TAG_PROXY

    /**
     * Applies the switches to the stored routing table and reports whether anything changed.
     *
     * [target] is the outbound every proxied service should use; [quicBlock] adds or removes the
     * QUIC refusal rule. Nothing is written when the table already matches.
     */
    fun sync(enabled: Set<String>, target: String, quicBlock: Boolean): Boolean {
        return try {
            val rules = MmkvManager.decodeRoutingRulesets()?.toMutableList() ?: mutableListOf()
            val before = rules.map { "${it.id}:${it.outboundTag}:${it.enabled}" }

            val wanted = enabled.mapNotNull { ManagedServiceCatalog.byId(it) }.associateBy { it.id }
            val existingIds = rules.mapNotNullTo(HashSet()) { it.serviceId }

            val plan = planServiceRules(enabled, existingIds.filter { it != QUIC_SERVICE_ID }.toSet())
            if (plan.remove.isNotEmpty()) {
                rules.removeAll { rule ->
                    val id = rule.serviceId ?: return@removeAll false
                    id in plan.remove
                }
            }
            // A changed target has to move the rules that are already stored, otherwise the switch
            // only affects services added afterwards.
            rules.forEach { rule ->
                val id = rule.serviceId ?: return@forEach
                val service = wanted[id] ?: return@forEach
                rule.outboundTag = if (service.block) AppConfig.TAG_BLOCKED else resolvedTarget(target)
            }
            rules.addAll(plan.create.map { serviceRule(it, target) })

            val hasQuicRule = rules.any { it.serviceId == QUIC_SERVICE_ID }
            when {
                quicBlock && !hasQuicRule -> rules.add(quicRule())
                !quicBlock && hasQuicRule -> rules.removeAll { it.serviceId == QUIC_SERVICE_ID }
            }

            val after = rules.map { "${it.id}:${it.outboundTag}:${it.enabled}" }
            if (before == after) return false
            MmkvManager.encodeRoutingRulesets(rules)
            true
        } catch (error: Exception) {
            LogUtil.e(TAG, "Failed to sync the managed service rules", error)
            false
        }
    }

    /** The rules the managed mode owns right now, for the page to show what is actually applied. */
    fun generatedRuleCount(): Int =
        MmkvManager.decodeRoutingRulesets()?.count { isGenerated(it) } ?: 0
}
