package com.v2ray.ang.handler

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.entities.PolicyGroupCriteria
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.dto.entities.ServerAffiliationInfo
import com.v2ray.ang.extension.isComplexType
import com.v2ray.ang.util.LogUtil
import com.v2ray.ang.util.Utils

/**
 * A policy group's membership, resolved in one place.
 *
 * Three surfaces answer "what is in this group": the generated core configuration, the home page
 * card that counts the members, and the topology map that names the exit. They used to repeat the
 * same two conditions; with probe conditions added they must not drift, so all three call here.
 *
 * Order of the conditions: subscription scope, then the remarks regex, then the probe conditions.
 * The probe conditions never widen a group: an unprobed node passes neither a line-type nor a speed
 * condition.
 */
object PolicyGroupMembers {

    internal fun isEligibleNode(profile: ProfileItem): Boolean {
        val server = profile.server?.takeIf { it.isNotEmpty() } ?: return false
        return !profile.configType.isComplexType() && (Utils.isPureIpAddress(server) || Utils.isValidUrl(server))
    }

    /**
     * Members that satisfy the conditions which need no measurement: subscription scope plus the
     * remarks regex. [all] holds every stored profile as (guid, profile).
     */
    fun candidates(
        group: ProfileItem,
        all: List<Pair<String, ProfileItem>>,
    ): List<Pair<String, ProfileItem>> {
        val regex = group.policyGroupFilter?.takeIf { it.isNotBlank() }?.let { filter ->
            runCatching { Regex(filter) }.getOrNull()
        }
        val subscriptionId = group.policyGroupSubscriptionId
        return all.filter { (_, profile) ->
            (subscriptionId.isNullOrBlank() || profile.subscriptionId == subscriptionId) &&
                (regex == null || regex.containsMatchIn(profile.remarks))
        }
    }

    /**
     * The group's members as the core will build them.
     *
     * A group whose probe conditions currently exclude everything — the normal state right after it
     * is created, before anyone probed the nodes — keeps its unfiltered members: a balancer with no
     * member cannot be routed through, so the alternative is a tunnel that refuses to start. The
     * group behaves as unfiltered until enough nodes are probed, and the log says so.
     */
    fun resolve(
        group: ProfileItem,
        all: List<Pair<String, ProfileItem>>,
    ): List<Pair<String, ProfileItem>> {
        return resolveCandidates(group, candidates(group, all))
    }

    internal fun resolveCandidates(
        group: ProfileItem,
        candidates: List<Pair<String, ProfileItem>>,
    ): List<Pair<String, ProfileItem>> {
        val criteria = PolicyGroupCriteria.fromJson(group.policyGroupCriteria) ?: return candidates
        val matched = candidates.filter { (guid, profile) ->
            criteria.matches(
                remarks = profile.remarks,
                probe = MmkvManager.decodeServerProbe(guid),
                delayMillis = MmkvManager.decodeServerAffiliationInfo(guid)?.testDelayMillis ?: 0L,
            )
        }
        return fallbackToCandidates(group, candidates, matched)
    }

    /** Resolves already-decoded measurements without re-reading MMKV for every candidate. */
    internal fun resolveCandidates(
        group: ProfileItem,
        candidates: List<Pair<String, ProfileItem>>,
        measurements: Map<String, ServerAffiliationInfo?>,
    ): List<Pair<String, ProfileItem>> {
        val criteria = PolicyGroupCriteria.fromJson(group.policyGroupCriteria) ?: return candidates
        val matched = candidates.filter { (guid, profile) ->
            val affiliation = measurements[guid]
            criteria.matches(
                remarks = profile.remarks,
                probe = affiliation?.probe,
                delayMillis = affiliation?.testDelayMillis ?: 0L,
            )
        }
        return fallbackToCandidates(group, candidates, matched)
    }

    private fun fallbackToCandidates(
        group: ProfileItem,
        candidates: List<Pair<String, ProfileItem>>,
        matched: List<Pair<String, ProfileItem>>,
    ): List<Pair<String, ProfileItem>> {
        if (matched.isEmpty() && candidates.isNotEmpty()) {
            LogUtil.w(
                AppConfig.TAG,
                "Policy group '${group.remarks}' conditions matched no probed node; using its unfiltered members"
            )
            return candidates
        }
        return matched
    }
}
