package com.v2ray.ang.ui.mobile.main.component

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.v2ray.ang.R
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.extension.isComplexType
import com.v2ray.ang.ui.mobile.compose.AppDropdownMenuItems
import com.v2ray.ang.ui.mobile.compose.LiquidGlass
import com.v2ray.ang.ui.mobile.compose.LiquidGlassTopBarButton
import com.v2ray.ang.ui.mobile.compose.SelectListDialog
import com.v2ray.ang.ui.mobile.compose.verticalScrollbar
import com.v2ray.ang.ui.mobile.main.MainAction

internal enum class ImportMenuAction(@StringRes val labelRes: Int, val action: MainAction) {
    QRCode(R.string.menu_item_import_config_qrcode, MainAction.ImportQRcode),
    Clipboard(R.string.menu_item_import_config_clipboard, MainAction.ImportClipboard),
    LocalFile(R.string.menu_item_import_config_local, MainAction.ImportConfigLocal),
    // A policy group is not a configuration the profiles list holds: it is a strategy the node page
    // shows as its own card and edits itself, so the entry lives in that page's overflow menu.
    ProxyChain(R.string.menu_item_import_config_proxy_chain, MainAction.ImportManually(EConfigType.PROXYCHAIN.value)),
    Vmess(R.string.menu_item_import_config_manually_vmess, MainAction.ImportManually(EConfigType.VMESS.value)),
    Vless(R.string.menu_item_import_config_manually_vless, MainAction.ImportManually(EConfigType.VLESS.value)),
    Shadowsocks(R.string.menu_item_import_config_manually_ss, MainAction.ImportManually(EConfigType.SHADOWSOCKS.value)),
    Socks(R.string.menu_item_import_config_manually_socks, MainAction.ImportManually(EConfigType.SOCKS.value)),
    Http(R.string.menu_item_import_config_manually_http, MainAction.ImportManually(EConfigType.HTTP.value)),
    Trojan(R.string.menu_item_import_config_manually_trojan, MainAction.ImportManually(EConfigType.TROJAN.value)),
    WireGuard(R.string.menu_item_import_config_manually_wireguard, MainAction.ImportManually(EConfigType.WIREGUARD.value)),
    Hysteria2(R.string.menu_item_import_config_manually_hysteria2, MainAction.ImportManually(EConfigType.HYSTERIA2.value)),
    Masque(R.string.menu_item_import_config_manually_masque, MainAction.ImportManually(EConfigType.MASQUE.value))
}

enum class MainMoreMenuAction(@StringRes val labelRes: Int) {
    RestartService(R.string.title_service_restart),
    DeleteAll(R.string.title_del_all_config),
    DeleteDuplicate(R.string.title_del_duplicate_config),
    DeleteInvalid(R.string.title_del_invalid_config),
    ExportAll(R.string.title_export_all),
    LocateSelected(R.string.title_locate_selected_config),
    SortByTestResults(R.string.title_sort_by_test_results),
    TestAll(R.string.title_ping_all_server),
    TestAllRealPing(R.string.title_real_ping_all_server),
    ProbeAllNodes(R.string.title_probe_all_nodes),
    NewPolicyGroup(R.string.menu_item_new_policy_group),
    UpdateSubscriptions(R.string.title_sub_update),
    PerAppProxy(R.string.per_app_proxy_settings),
    // The node page's layout, density and group filters live in one panel now; the two old entries
    // toggled a single value each and could not show what the current setting was.
    NodePageSettings(R.string.nodes_page_settings)
}

/**
 * Actions the node page's overflow menu leaves out because the page or a sibling tab already
 * carries them: invalid nodes are pruned whenever a subscription updates, the locate shortcut sits
 * beside search, the floating button tests the whole list, the profiles tab updates every
 * subscription, and the home dashboard opens per-app proxy. The TV menu is a separate surface and
 * keeps its own selection.
 */
internal val nodeMenuHiddenActions = setOf(
    MainMoreMenuAction.DeleteInvalid,
    MainMoreMenuAction.LocateSelected,
    MainMoreMenuAction.TestAll,
    MainMoreMenuAction.UpdateSubscriptions,
    MainMoreMenuAction.PerAppProxy,
)

internal enum class ServerMenuAction(
    @StringRes val labelRes: Int,
    val isShareAction: Boolean,
    val supportsComplexProfiles: Boolean,
) {
    ShareQRCode(R.string.share_method_qrcode, isShareAction = true, supportsComplexProfiles = false),
    ShareClipboard(R.string.share_method_clipboard, isShareAction = true, supportsComplexProfiles = false),
    ShareFullContent(R.string.share_method_full_content, isShareAction = true, supportsComplexProfiles = true),
    Edit(R.string.action_edit, isShareAction = false, supportsComplexProfiles = true),
    ProbeSpeed(R.string.menu_probe_server_speed, isShareAction = false, supportsComplexProfiles = false),
    FavoriteServer(R.string.nodes_favorite_server, isShareAction = false, supportsComplexProfiles = true),
    HideServer(R.string.nodes_hide_server, isShareAction = false, supportsComplexProfiles = true),
    Delete(R.string.action_delete, isShareAction = false, supportsComplexProfiles = true),
}

internal fun serverMenuActions(
    isComplexProfile: Boolean,
    includeManagementActions: Boolean,
    includeFavorite: Boolean = false,
): List<ServerMenuAction> = ServerMenuAction.entries.filter { action ->
    (includeManagementActions || action.isShareAction) &&
        (action != ServerMenuAction.FavoriteServer || includeFavorite) &&
        (!isComplexProfile || action.supportsComplexProfiles)
}

@Composable
fun ImportMenuContent(onAction: (MainAction) -> Unit) = AppDropdownMenuItems(
    items = ImportMenuAction.entries,
    labelRes = { it.labelRes },
    onSelected = { onAction(it.action) }
)

@Composable
fun MoreMenuContent(onSelected: (MainMoreMenuAction) -> Unit) = AppDropdownMenuItems(
    items = MainMoreMenuAction.entries.filter { it !in nodeMenuHiddenActions },
    labelRes = { it.labelRes },
    onSelected = onSelected
)

/**
 * The import entry: a plus button that opens [ImportMenuContent]. Adding configurations belongs on
 * the profiles tab, next to the subscription list it feeds, so the node page itself only lists what
 * was already imported. A policy group is the exception: it is a strategy card on the node page, so
 * "new policy group" stays in that page's overflow menu ([MainMoreMenuAction.NewPolicyGroup]).
 */
@Composable
fun ImportMenuButton(
    onAction: (MainAction) -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
    liquidGlass: LiquidGlass = LiquidGlass.NONE,
) {
    var expanded by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()
    val statusBarHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarHeight = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val maxMenuHeight = LocalConfiguration.current.screenHeightDp.dp - statusBarHeight - navBarHeight - 20.dp
    Box(modifier = modifier.wrapContentSize(Alignment.TopEnd)) {
        LiquidGlassTopBarButton(
            onClick = { expanded = true },
            painter = painterResource(R.drawable.ic_cloud_download_24dp),
            contentDescription = stringResource(R.string.acc_add),
            backdrop = backdrop,
            liquidGlass = liquidGlass,
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            scrollState = scrollState,
            containerColor = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .heightIn(max = maxMenuHeight)
                .verticalScrollbar(scrollState)
        ) {
            ImportMenuContent(
                onAction = { action ->
                    expanded = false
                    onAction(action)
                }
            )
        }
    }
}

@Composable
fun ShareMethodDialog(
    guid: String,
    profile: ProfileItem,
    more: Boolean,
    onDismiss: () -> Unit,
    onAction: (MainAction) -> Unit,
    onRemove: (String, String) -> Unit,
    onHide: ((String) -> Unit)? = null,
    isFavorite: Boolean = false,
    onToggleFavorite: ((String) -> Unit)? = null,
) {
    val menuActions = serverMenuActions(
        isComplexProfile = profile.configType.isComplexType(),
        includeManagementActions = more,
        includeFavorite = onToggleFavorite != null,
    ).filter { action -> action != ServerMenuAction.HideServer || onHide != null }
    SelectListDialog(
        options = menuActions,
        optionText = {
            if (it == ServerMenuAction.FavoriteServer) {
                stringResource(if (isFavorite) R.string.nodes_unfavorite_server else R.string.nodes_favorite_server)
            } else {
                stringResource(it.labelRes)
            }
        },
        onSelected = { action ->
            onDismiss()
            action.dispatch(guid, profile, onAction, onRemove, onHide ?: {}, onToggleFavorite ?: {})
        },
        onDismiss = onDismiss
    )
}

internal fun ServerMenuAction.dispatch(
    guid: String,
    profile: ProfileItem,
    onAction: (MainAction) -> Unit,
    onRemove: (String, String) -> Unit,
    onHide: (String) -> Unit = {},
    onToggleFavorite: (String) -> Unit = {},
) {
    when (this) {
        ServerMenuAction.ShareQRCode -> onAction(MainAction.ShareQRCode(guid))
        ServerMenuAction.ShareClipboard -> onAction(MainAction.ShareClipboard(guid))
        ServerMenuAction.ShareFullContent -> onAction(MainAction.ShareFullContent(guid))
        ServerMenuAction.Edit -> onAction(MainAction.EditServer(guid, profile))
        ServerMenuAction.ProbeSpeed -> onAction(MainAction.ProbeServer(guid))
        ServerMenuAction.FavoriteServer -> onToggleFavorite(guid)
        ServerMenuAction.HideServer -> onHide(guid)
        ServerMenuAction.Delete -> onRemove(guid, profile.remarks)
    }
}