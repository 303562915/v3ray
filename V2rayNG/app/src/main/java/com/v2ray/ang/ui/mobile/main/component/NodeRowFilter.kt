package com.v2ray.ang.ui.mobile.main.component

/**
 * The rows a group renders on the node page.
 *
 * Hiding a server is a view filter, not a delete: the profile keeps its order and its GUID, so the
 * switch in the page settings brings every hidden row back in its original place. [showHidden] is
 * that switch; while it is off the hidden GUIDs are dropped and the remaining rows keep their order,
 * which is what stops a hide from renumbering the list under the user's thumb.
 */
internal fun filterNodeRows(
    rows: List<ServerRowUiModel>,
    hiddenGuids: Set<String>,
    showHidden: Boolean
): List<ServerRowUiModel> {
    if (showHidden || hiddenGuids.isEmpty()) return rows
    return rows.filterNot { it.guid in hiddenGuids }
}

/** Search reveals matches without persisting an expand-all operation. */
internal fun searchCollapsedGroups(saved: Set<String>, searching: Boolean): Set<String> =
    if (searching) emptySet() else saved
