package com.v2ray.ang.dto.entities

import java.util.UUID

/**
 * A named routing policy that can be bound to one or more apps.
 *
 * Policies can include other policies. The included ids keep their declared order, and each
 * included policy is expanded before the parent's own match fields, so a nested policy always
 * wins over its parent. The order of the stored list is the priority order between policies.
 *
 * Empty [packages] means the policy applies to every app, which makes it a global policy. A
 * nested policy inherits the apps of its parents and can add its own.
 */
data class AppPolicyItem(
    var id: String = "",
    var remarks: String? = "",
    var enabled: Boolean = true,
    /** Package names bound to this policy. */
    var packages: List<String>? = null,
    /** Included policy ids, in priority order. */
    var includes: List<String>? = null,
    var domain: List<String>? = null,
    var ip: List<String>? = null,
    var port: String? = null,
    var network: String? = null,
    var protocol: List<String>? = null,
    /** Builtin tag (proxy/direct/block), node remarks, or policy-group tag. */
    var outboundTag: String? = null,
)

/** Keep the first occurrence: stored policies precede imported ones when the lists are combined. */
internal fun List<AppPolicyItem>.ensureUniquePolicyIds(): Boolean {
    val seen = mutableSetOf<String>()
    var changed = false
    for (item in this) {
        if (item.id.isNullOrBlank() || !seen.add(item.id)) {
            item.id = UUID.randomUUID().toString()
            seen.add(item.id)
            changed = true
        }
    }
    return changed
}
