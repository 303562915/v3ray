package com.v2ray.ang.telemetrycleaner.ui.components

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.v2ray.ang.R
import com.v2ray.ang.telemetrycleaner.data.AndroidUser
import com.v2ray.ang.telemetrycleaner.data.Carrier
import com.v2ray.ang.telemetrycleaner.data.ChangeFailure
import com.v2ray.ang.telemetrycleaner.data.DetectedPackage
import com.v2ray.ang.telemetrycleaner.data.PackageFamily
import com.v2ray.ang.telemetrycleaner.data.PackageScanIssue
import com.v2ray.ang.telemetrycleaner.data.PackageState
import com.v2ray.ang.telemetrycleaner.data.PrivilegeBackend
import com.v2ray.ang.telemetrycleaner.data.PrivilegeConnection
import com.v2ray.ang.telemetrycleaner.data.PrivilegeStatus

/** Returns the connection label for the active privilege backend. */
@StringRes
internal fun PrivilegeConnection.statusLabel(): Int = when (backend) {
    PrivilegeBackend.SHIZUKU -> when (status) {
        PrivilegeStatus.MISSING -> R.string.tc_shizuku_not_installed
        PrivilegeStatus.STOPPED -> R.string.tc_shizuku_disconnected
        PrivilegeStatus.PERMISSION_REQUIRED -> R.string.tc_shizuku_unauthorized
        PrivilegeStatus.CONNECTING -> R.string.tc_shizuku_connecting
        PrivilegeStatus.READY -> R.string.tc_shizuku_connected
        PrivilegeStatus.ERROR -> R.string.tc_shizuku_error
    }
    PrivilegeBackend.ROOT -> when (status) {
        PrivilegeStatus.MISSING -> R.string.tc_root_missing
        PrivilegeStatus.STOPPED -> R.string.tc_root_disconnected
        PrivilegeStatus.PERMISSION_REQUIRED -> R.string.tc_root_unauthorized
        PrivilegeStatus.CONNECTING -> R.string.tc_root_connecting
        PrivilegeStatus.READY -> R.string.tc_root_connected
        PrivilegeStatus.ERROR -> R.string.tc_root_error
    }
}

/** Localizes ColorOS's built-in clone label while preserving custom user names. */
@Composable
internal fun AndroidUser.displayName(): String =
    when {
        name == "system_clone" -> stringResource(R.string.tc_system_clone)
        id == 0 && (name == "机主" || name == "Owner") -> stringResource(R.string.tc_main_space)
        else -> name
    }

/** Returns the localized carrier name shared by scan results and the package directory. */
@StringRes
internal fun Carrier.label(): Int = when (this) {
    Carrier.UNICOM -> R.string.tc_carrier_unicom
    Carrier.TELECOM -> R.string.tc_carrier_telecom
    Carrier.MOBILE -> R.string.tc_carrier_mobile
}

/** Explains an unresolved installation state using the reason reported for that space. */
@StringRes
internal fun DetectedPackage.installationStatusLabel(userId: Int): Int = when (users[userId]) {
    PackageState.INSTALLED -> R.string.tc_status_installed
    PackageState.DISABLED -> {
        if (userId in userDisabledIds) R.string.tc_status_disabled else R.string.tc_status_disabled_by_system
    }
    PackageState.HIDDEN -> R.string.tc_status_hidden
    PackageState.RESTORABLE -> R.string.tc_status_restorable
    PackageState.NOT_FOUND -> R.string.tc_status_not_found
    PackageState.UNKNOWN, null -> when (scanIssues[userId]) {
        PackageScanIssue.QUERY_FAILED -> R.string.tc_scan_package_query_failed
        PackageScanIssue.PERMISSION_DENIED -> R.string.tc_scan_package_permission_denied
        PackageScanIssue.UNRECOGNIZED_RESPONSE -> R.string.tc_scan_package_response_invalid
        PackageScanIssue.USER_STATE_MISSING -> R.string.tc_scan_package_space_state_missing
        null -> R.string.tc_status_installation_recheck
    }
}

/** Resolves the localized label for a group in the bundled catalogue. */
@StringRes
internal fun PackageFamily.label(): Int = when (this) {
    PackageFamily.CROSS_VENDOR -> R.string.tc_package_family_cross_vendor
    PackageFamily.COLOR_OS -> R.string.tc_package_family_color_os
    PackageFamily.XIAOMI -> R.string.tc_package_family_xiaomi
    PackageFamily.VIVO -> R.string.tc_package_family_vivo
    PackageFamily.HUAWEI -> R.string.tc_package_family_huawei
    PackageFamily.HONOR -> R.string.tc_package_family_honor
    PackageFamily.FLYME -> R.string.tc_package_family_flyme
    PackageFamily.NUBIA -> R.string.tc_package_family_nubia
}

/** Resolves a structured change failure into localized UI copy or preserves raw system output. */
@Composable
internal fun ChangeFailure.displayMessage(): String = when (this) {
    is ChangeFailure.SystemError -> detail
    ChangeFailure.NotManaged -> stringResource(R.string.tc_change_error_not_managed)
    ChangeFailure.ProtectedSystemPackage -> stringResource(R.string.tc_change_error_protected_system_package)
    ChangeFailure.ShizukuDisconnected -> stringResource(R.string.tc_change_error_shizuku_disconnected)
    ChangeFailure.SpaceOperationDenied -> stringResource(R.string.tc_change_error_space_operation_denied)
    ChangeFailure.StateUnverified -> stringResource(R.string.tc_change_error_state_unverified)
    ChangeFailure.IdentityUnverified -> stringResource(R.string.tc_change_error_identity_unverified)
    ChangeFailure.SystemIdentityNotVerified -> stringResource(R.string.tc_change_error_system_identity_not_verified)
    ChangeFailure.SpaceStateUnverified -> stringResource(R.string.tc_change_error_space_state_unverified)
    ChangeFailure.DisabledBySystem -> stringResource(R.string.tc_change_error_disabled_by_system)
    ChangeFailure.HiddenByDeviceOwner -> stringResource(R.string.tc_change_error_hidden_by_device_owner)
    ChangeFailure.NotEnabledInSpace -> stringResource(R.string.tc_change_error_not_enabled_in_space)
    ChangeFailure.NoRestorableCopy -> stringResource(R.string.tc_change_error_no_restorable_copy)
    ChangeFailure.PostChangeStateUnverified -> stringResource(R.string.tc_change_error_post_change_state_unverified)
    ChangeFailure.OperationDenied -> stringResource(R.string.tc_change_error_operation_denied)
    ChangeFailure.StateUnchanged -> stringResource(R.string.tc_change_error_state_unchanged)
}
