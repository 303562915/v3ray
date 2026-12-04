package com.v2ray.ang.handler

/**
 * One editable node-filter rule, the unit the settings page adds, reorders, disables and deletes.
 *
 * [pattern] is a plain regular expression evaluated against a server remark by [NodeFilter.isFiltered]: what the user
 * reads in the dialog is exactly what runs during a subscription parse. Nothing is appended to it and nothing is
 * implied beside it, so `流量` alone would delete "HK 大流量" unless the user writes `流量\s*[:：]` themselves.
 *
 * @param label Readable name shown in the settings list; also used in the skip log when [pattern] does not compile.
 * @param pattern Regular expression, case-insensitive at match time.
 * @param enabled A disabled rule stays in the list but never removes anything.
 */
data class NodeFilterRule(
    val label: String,
    val pattern: String,
    val enabled: Boolean = true,
)
