package com.v2ray.ang.ui.mobile.telemetry

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import com.v2ray.ang.telemetrycleaner.data.CleanerRepository
import com.v2ray.ang.telemetrycleaner.data.packagemanager.DhizukuBridge
import com.v2ray.ang.telemetrycleaner.data.packagemanager.PrivilegeSessionManager
import com.v2ray.ang.telemetrycleaner.data.preferences.CleanerPreferences
import com.v2ray.ang.telemetrycleaner.data.preferences.CleanerSettings
import com.v2ray.ang.telemetrycleaner.feature.cleaner.CleanerViewModel
import com.v2ray.ang.telemetrycleaner.ui.cleaner.CleanerScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Owns the upstream cleaner dependencies only while its page is composed. */
private class TelemetryCleanerRuntime(context: Context) {
    private val appContext = context.applicationContext
    private val dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dataStore = PreferenceDataStoreFactory.create(
        scope = dataStoreScope,
        produceFile = { appContext.preferencesDataStoreFile("telemetry_cleaner") },
    )

    val settings = CleanerSettings(dataStore)
    val dhizukuBridge = DhizukuBridge(appContext)
    private val privilegeSessionManager = PrivilegeSessionManager(appContext, settings)
    val repository = CleanerRepository(appContext, settings, privilegeSessionManager, dhizukuBridge)

    fun close() {
        privilegeSessionManager.close()
        dataStoreScope.cancel()
    }
}

private class TelemetryCleanerViewModelFactory(
    private val runtime: TelemetryCleanerRuntime,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
        check(modelClass.isAssignableFrom(CleanerViewModel::class.java))
        return CleanerViewModel(runtime.repository, runtime.settings) as T
    }
}

private class CleanerPageViewModelStoreOwner : ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
}

/** Embeds the upstream cleaner screen in v3ray's settings-page stack. */
@Composable
fun TelemetryCleanerPage(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current.applicationContext
    val runtime = remember(context) { TelemetryCleanerRuntime(context) }
    val storeOwner = remember { CleanerPageViewModelStoreOwner() }
    DisposableEffect(runtime, storeOwner) {
        onDispose {
            storeOwner.viewModelStore.clear()
            runtime.close()
        }
    }

    CompositionLocalProvider(LocalViewModelStoreOwner provides storeOwner) {
        val cleanerViewModel: CleanerViewModel = viewModel(
            factory = remember(runtime) { TelemetryCleanerViewModelFactory(runtime) },
        )
        val state by cleanerViewModel.state.collectAsStateWithLifecycle()
        val preferences by runtime.settings.preferences.collectAsStateWithLifecycle(
            initialValue = CleanerPreferences(autoCleanupEnabled = false, selectedUserSerials = null),
        )
        val dhizukuStatus by runtime.dhizukuBridge.status.collectAsStateWithLifecycle()
        val scope = rememberCoroutineScope()

        CleanerScreen(
            state = state,
            onIntent = cleanerViewModel::dispatch,
            onBack = onBack,
            customPackageNames = preferences.customPackageNames,
            onRemoveCustomPackage = cleanerViewModel::removeCustomPackage,
            modifier = modifier,
            dhizukuFallbackEnabled = preferences.dhizukuFallbackEnabled,
            dhizukuStatus = dhizukuStatus,
            onRequestDhizukuPermission = {
                scope.launch { runtime.dhizukuBridge.requestPermission() }
            },
            onRefreshDhizukuStatus = {
                scope.launch { runtime.dhizukuBridge.refreshStatus() }
            },
        )
    }
}