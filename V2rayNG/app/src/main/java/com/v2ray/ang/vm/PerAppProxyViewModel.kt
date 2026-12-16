package com.v2ray.ang.vm

import android.app.Application
import androidx.lifecycle.viewModelScope
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.dto.AppInfo
import com.v2ray.ang.dto.UrlContentRequest
import com.v2ray.ang.handler.AppListCollector
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.SettingsChangeManager
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.ui.mobile.AppSelection
import com.v2ray.ang.util.AppManagerUtil
import com.v2ray.ang.util.HttpUtil
import com.v2ray.ang.util.LogUtil
import com.v2ray.ang.util.Utils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.Collator

/**
 * ViewModel for PerAppProxy screen.
 * Holds all UI state and business logic.
 */
class PerAppProxyViewModel(application: Application) : BaseViewModel(application) {

    // Blacklist (apps to be proxied or bypassed)
    private val _blacklist = MutableStateFlow(loadBlacklist())
    val blacklist: StateFlow<Set<String>> = _blacklist.asStateFlow()

    // UI states
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _displayedApps = MutableStateFlow<List<AppInfo>>(emptyList())
    val displayedApps: StateFlow<List<AppInfo>> = _displayedApps.asStateFlow()

    /**
     * True when the app list came back with nothing but this app.
     *
     * `QUERY_ALL_PACKAGES` is a normal permission: Android grants it at install time and has no
     * runtime prompt for it, so there is nothing the app could request. Some vendor builds
     * (HyperOS/MIUI among them) turn it into a user-controlled switch that defaults to denied for
     * sideloaded packages, which is why this screen has to point at the system settings instead of
     * silently showing a one-entry list.
     */
    private val _appListRestricted = MutableStateFlow(false)
    val appListRestricted: StateFlow<Boolean> = _appListRestricted.asStateFlow()

    private val _perAppProxyEnabled = MutableStateFlow(
        MmkvManager.decodeSettingsBool(AppConfig.PREF_PER_APP_PROXY, false)
    )
    val perAppProxyEnabled: StateFlow<Boolean> = _perAppProxyEnabled.asStateFlow()

    private val _bypassApps = MutableStateFlow(
        MmkvManager.decodeSettingsBool(AppConfig.PREF_BYPASS_APPS, false)
    )
    val bypassApps: StateFlow<Boolean> = _bypassApps.asStateFlow()

    // Optional contribution of this device's selection to the package-name corpus.
    private val _collectEnabled = MutableStateFlow(
        MmkvManager.decodeSettingsBool(AppConfig.PREF_APP_LIST_COLLECT, false)
    )
    val collectEnabled: StateFlow<Boolean> = _collectEnabled.asStateFlow()

    /** How many selected packages no list carries yet: the size of a contribution right now. */
    private val _collectPending = MutableStateFlow(0)
    val collectPending: StateFlow<Int> = _collectPending.asStateFlow()

    /** How many package names this device has already contributed. */
    private val _collectUploaded = MutableStateFlow(0)
    val collectUploaded: StateFlow<Int> = _collectUploaded.asStateFlow()

    // Bundled list, read once per screen lifetime instead of on every tick.
    private var knownPackages: Set<String>? = null
    private var autoUploadJob: Job? = null

    // One reconciliation per screen lifetime: it only repairs history written by an older build.
    private var historyReconciled = false

    // Cached full list for filtering
    private var appsAll: List<AppInfo>? = null
    private var currentQuery = ""
    private var isAppListLoading = false

    // Blacklist operations
    fun toggle(packageName: String) {
        val currentSelection = _blacklist.value
        val newSelection = if (packageName in currentSelection) {
            currentSelection - packageName
        } else {
            currentSelection + packageName
        }
        replaceBlacklist(newSelection)
        SettingsChangeManager.makeRestartService()
    }

    private fun loadBlacklist(): Set<String> {
        return MmkvManager.decodeSettingsStringSet(AppConfig.PREF_PER_APP_PROXY_SET)?.toSet() ?: emptySet()
    }

    /**
     * Stores a new selection.
     *
     * [autoUpload] stays false for bulk edits (select all, invert, list import/auto selection):
     * they replace the whole selection in one step, so letting them feed the collector would
     * publish the device's entire app inventory instead of the few apps the user picked.
     */
    private fun replaceBlacklist(newBlacklist: Set<String>, autoUpload: Boolean = true) {
        if (newBlacklist == _blacklist.value) return

        val previous = _blacklist.value
        _blacklist.value = newBlacklist
        MmkvManager.encodeSettings(AppConfig.PREF_PER_APP_PROXY_SET, newBlacklist.toMutableSet())
        refreshCollectStats()
        if (autoUpload) scheduleAutoUpload()
        withdrawStoppedProxyApps(previous, newBlacklist)
    }

    /**
     * Retracts the contribution of every app that stopped using the proxy.
     *
     * A contributed name means "this app routes through the proxy". Unticking it — one by one or by
     * replacing the whole selection — has to remove that name again, otherwise the table keeps
     * advertising apps the user no longer proxies. The consent switch gates this too: with
     * contribution off, the device sends nothing at all.
     */
    private fun withdrawStoppedProxyApps(previous: Set<String>, current: Set<String>) {
        if (!_collectEnabled.value) return
        val installed = appsAll.orEmpty().map { it.packageName }
        val dropped = AppListCollector.withdrawCandidates(
            previousProxy = AppListCollector.proxyPackages(installed, previous, _bypassApps.value),
            currentProxy = AppListCollector.proxyPackages(installed, current, _bypassApps.value),
            uploaded = AppListCollector.uploadedSet()
        )
        if (dropped.isEmpty()) return
        viewModelScope.launch {
            if (AppListCollector.withdraw(dropped)) {
                _collectUploaded.value = AppListCollector.uploadedSet().size
                refreshCollectStats()
            }
        }
    }

    /**
     * Recomputes the contribution counts after the selection changed.
     *
     * The bundled list is read once and kept: it is an asset that cannot change while the process
     * lives, and reading it on every checkbox tick would put a file read behind each tap.
     */
    private fun refreshCollectStats() {
        viewModelScope.launch {
            val known = knownPackages ?: withContext(Dispatchers.IO) {
                AppListCollector.knownFromAsset(app)
            }.also { knownPackages = it }
            val uploaded = AppListCollector.uploadedSet()
            _collectPending.value =
                AppListCollector.pending(proxyPackagesForContribution(), known, uploaded).size
            _collectUploaded.value = uploaded.size
        }
    }

    /**
     * Turns automatic contribution on or off. Enabling it sends the current selection, subject to
     * the bulk limit; later single-app changes are sent automatically after a short debounce.
     */
    fun setCollectEnabled(enabled: Boolean) {
        if (_collectEnabled.value != enabled) {
            _collectEnabled.value = enabled
            MmkvManager.encodeSettings(AppConfig.PREF_APP_LIST_COLLECT, enabled)
        }
        if (enabled) {
            scheduleAutoUpload(delayMillis = 0)
        } else {
            autoUploadJob?.cancel()
            autoUploadJob = null
            refreshCollectStats()
        }
    }

    private fun scheduleAutoUpload(delayMillis: Long = 600) {
        autoUploadJob?.cancel()
        if (!_collectEnabled.value) return
        autoUploadJob = viewModelScope.launch {
            if (delayMillis > 0) delay(delayMillis)
            if (!_collectEnabled.value) return@launch
            val selected = proxyPackagesForContribution()
            val pendingCount = withContext(Dispatchers.IO) {
                val known = knownPackages ?: AppListCollector.knownFromAsset(app).also {
                    knownPackages = it
                }
                AppListCollector.pending(
                    selected = selected,
                    known = known,
                    uploaded = AppListCollector.uploadedSet()
                ).size
            }
            // A wide selection is a bulk edit, not a curated one. Sending it would publish every
            // installed app of this device; leave the names pending instead.
            if (!AppListCollector.isAutoUploadAllowed(pendingCount)) {
                LogUtil.w(
                    AppConfig.TAG,
                    "Skipped automatic contribution of $pendingCount package names; above the bulk limit"
                )
                refreshCollectStats()
                return@launch
            }
            val outcome = AppListCollector.collect(
                context = app,
                selected = selected
            )
            if (!_collectEnabled.value) return@launch
            _collectUploaded.value = AppListCollector.uploadedSet().size
            if (outcome.result == AppListCollector.UploadResult.Failed) {
                toastError(R.string.toast_app_list_collect_failed)
            }
            refreshCollectStats()
        }
    }

    /**
     * Repairs the local contribution record against the public table.
     *
     * Builds before 2.4.4.445 could upload a whole app inventory and then report every name as
     * sent. When such a batch is rolled back on the server, the local history keeps claiming those
     * names and the row shows a "sent" count the table cannot back up, so the table is read once
     * per screen and the history is trimmed to what it still carries.
     */
    private fun reconcileContributionHistory() {
        if (historyReconciled) return
        historyReconciled = true
        viewModelScope.launch {
            val serverPackages = loadServerPackages() ?: return@launch
            val prior = AppListCollector.uploadedSet()
            if (AppListCollector.reconcileUploaded(serverPackages)) refreshCollectStats()
            reassertCurrentProxyApps(prior, serverPackages)
        }
    }

    /**
     * Re-sends the names this device still routes through the proxy but the table lost.
     *
     * A withdrawal removes a row for every device. A device that still proxies the same app has to
     * put the name back, which happens here when the contribution screen is opened and only while
     * contribution is enabled. These names were sent by this device before and are still selected,
     * so this is a re-assertion, not a new contribution; `collect` keeps the same bulk limit.
     */
    private suspend fun reassertCurrentProxyApps(prior: Set<String>, serverPackages: Set<String>) {
        if (!_collectEnabled.value) return
        val missing = AppListCollector.reassertCandidates(
            priorUploads = prior,
            currentProxy = proxyPackagesForContribution(),
            serverPackages = serverPackages
        )
        if (missing.isEmpty()) return
        val outcome = AppListCollector.collect(context = app, selected = missing)
        if (!_collectEnabled.value) return
        when (outcome.result) {
            AppListCollector.UploadResult.Success -> {
                _collectUploaded.value = AppListCollector.uploadedSet().size
                refreshCollectStats()
            }
            AppListCollector.UploadResult.Failed -> {
                toastError(R.string.toast_app_list_collect_failed)
            }
            else -> Unit
        }
    }

    /**
     * Reads the public package rows page by page.
     *
     * Returns null when the table cannot be read. An offline device must not look like an empty
     * table, otherwise reconciliation would erase a history that is still valid.
     */
    private suspend fun loadServerPackages(): Set<String>? = withContext(Dispatchers.IO) {
        val packages = linkedSetOf<String>()
        var offset = 0
        repeat(SERVER_PAGE_LIMIT) {
            val direct = HttpUtil.getAppwritePackageRows(
                url = AppConfig.APP_LIST_PUBLIC_ROWS_URL,
                projectId = AppConfig.APP_LIST_COLLECT_PROJECT_ID,
                limit = SERVER_PAGE_SIZE,
                offset = offset
            )
            val response = direct ?: HttpUtil.getAppwritePackageRows(
                url = AppConfig.APP_LIST_PUBLIC_ROWS_URL,
                projectId = AppConfig.APP_LIST_COLLECT_PROJECT_ID,
                limit = SERVER_PAGE_SIZE,
                offset = offset,
                httpPort = SettingsManager.getHttpPort(),
                proxyUsername = SettingsManager.getSocksUsername(),
                proxyPassword = SettingsManager.getSocksPassword()
            ) ?: return@withContext null
            packages += AppListCollector.parseAppwritePackageRows(response)
            val total = com.v2ray.ang.util.JsonUtil.parseString(response)?.get("total")?.asInt
                ?: return@withContext null
            offset += SERVER_PAGE_SIZE
            if (offset >= total) return@withContext packages
        }
        packages
    }

    // Per‑app proxy switch
    fun setPerAppProxyEnabled(enabled: Boolean) {
        if (_perAppProxyEnabled.value != enabled) {
            _perAppProxyEnabled.value = enabled
            MmkvManager.encodeSettings(AppConfig.PREF_PER_APP_PROXY, enabled)
        }
    }

    fun setBypassAppsEnabled(enabled: Boolean) {
        if (_bypassApps.value != enabled) {
            _bypassApps.value = enabled
            MmkvManager.encodeSettings(AppConfig.PREF_BYPASS_APPS, enabled)
            refreshCollectStats()
            scheduleAutoUpload(delayMillis = 0)
        }
    }

    /** In bypass mode `_blacklist` contains exceptions, so contribute its installed-app complement. */
    private fun proxyPackagesForContribution(): Set<String> {
        val selection = _blacklist.value
        if (_bypassApps.value && _appListRestricted.value) return emptySet()
        val installed = appsAll.orEmpty().map { it.packageName }
        return AppListCollector.proxyPackages(installed, selection, _bypassApps.value)
    }

    // Load and filter apps
    fun loadApps() {
        if (appsAll != null || isAppListLoading) return

        isAppListLoading = true
        launchLoading {
            try {
                val apps = withContext(Dispatchers.IO) {
                    val list = AppManagerUtil.loadNetworkAppList(app)
                    sortApps(list)
                }
                appsAll = apps
                // Only this app came back: the package visibility result was filtered by the
                // system, not a device that really has just one installed application.
                _appListRestricted.value = apps.none { it.packageName != app.packageName }
                _displayedApps.value = applyFilter(currentQuery)
                // Opening this screen only repairs what older builds recorded; nothing is sent
                // until the user switches contribution on or picks another app.
                reconcileContributionHistory()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogUtil.e(AppConfig.ANG_PACKAGE, "Error loading apps", e)
            } finally {
                isAppListLoading = false
                // Counted even when the list above failed: the contribution row has to show real
                // numbers rather than zeroes the user cannot explain.
                refreshCollectStats()
            }
        }
    }

    /**
     * Re-reads the app list when the previous read was withheld by the system.
     *
     * The user fixes package visibility in the system settings, so the only reliable moment to
     * notice the change is coming back to this screen. A complete list is left alone: it cannot
     * become incomplete while this screen is alive, and a package-manager sweep on every resume
     * costs more than it resolves.
     */
    fun reloadAppsIfRestricted() {
        if (!_appListRestricted.value || isAppListLoading) return
        appsAll = null
        loadApps()
    }

    fun filterApps(query: String) {
        _searchQuery.value = query
        currentQuery = query
        _displayedApps.value = applyFilter(query)
    }

    private fun applyFilter(query: String): List<AppInfo> {
        val apps = appsAll ?: return emptyList()
        if (query.isEmpty()) return apps

        return apps.filter {
            it.appName.contains(query, ignoreCase = true) ||
                    it.packageName.contains(query, ignoreCase = true)
        }
    }

    private fun sortApps(apps: List<AppInfo>): List<AppInfo> {
        val collator = Collator.getInstance()
        val selectedPackages = _blacklist.value
        return apps.sortedWith { p1, p2 ->
            val s1 = p1.packageName in selectedPackages
            val s2 = p2.packageName in selectedPackages
            when {
                s1 && !s2 -> -1
                !s1 && s2 -> 1
                p1.isSystemApp && !p2.isSystemApp -> 1
                !p1.isSystemApp && p2.isSystemApp -> -1
                else -> collator.compare(p1.appName, p2.appName)
            }
        }
    }

    // Bulk actions
    fun selectAll() {
        val displayedApps = _displayedApps.value
        val currentSelection = _blacklist.value
        val allSelected = displayedApps.all { it.packageName in currentSelection }
        val newSelection = currentSelection.toMutableSet().apply {
            displayedApps.forEach { app ->
                if (allSelected) remove(app.packageName) else add(app.packageName)
            }
        }
        replaceBlacklist(newSelection, autoUpload = false)
        enablePerAppProxyAndRestart()
    }

    fun invertSelection() {
        val packageNames = _displayedApps.value.map { it.packageName }
        replaceBlacklist(AppSelection.invert(_blacklist.value, packageNames), autoUpload = false)
        enablePerAppProxyAndRestart()
    }

    fun selectProxyAppAuto() {
        launchLoading {
            val url = AppConfig.ANDROID_PACKAGE_NAME_LIST_URL
            var githubList = withContext(Dispatchers.IO) {
                HttpUtil.getUrlContent(
                    UrlContentRequest(
                        url = url,
                        timeout = 5000
                    )
                )
            }
            if (githubList.isNullOrEmpty()) {
                val proxyUsername = SettingsManager.getSocksUsername()
                val proxyPassword = SettingsManager.getSocksPassword()
                val httpPort = SettingsManager.getHttpPort()
                githubList = withContext(Dispatchers.IO) {
                    HttpUtil.getUrlContent(
                        UrlContentRequest(
                            url = url,
                            timeout = 5000,
                            httpPort = httpPort,
                            proxyUsername = proxyUsername,
                            proxyPassword = proxyPassword
                        )
                    )
                }
            }
            val appwritePackages = withContext(Dispatchers.IO) {
                val allPackages = linkedSetOf<String>()
                val installedNames = appsAll.orEmpty().mapTo(hashSetOf()) { it.packageName }
                val pageSize = 500
                var offset = 0
                var total = Int.MAX_VALUE
                while (offset < total && installedNames.isNotEmpty() && !allPackages.containsAll(installedNames)) {
                    val direct = HttpUtil.getAppwritePackageRows(
                        url = AppConfig.APP_LIST_PUBLIC_ROWS_URL,
                        projectId = AppConfig.APP_LIST_COLLECT_PROJECT_ID,
                        limit = pageSize,
                        offset = offset
                    )
                    val response = direct ?: HttpUtil.getAppwritePackageRows(
                        url = AppConfig.APP_LIST_PUBLIC_ROWS_URL,
                        projectId = AppConfig.APP_LIST_COLLECT_PROJECT_ID,
                        limit = pageSize,
                        offset = offset,
                        httpPort = SettingsManager.getHttpPort(),
                        proxyUsername = SettingsManager.getSocksUsername(),
                        proxyPassword = SettingsManager.getSocksPassword()
                    ) ?: break
                    val pagePackages = AppListCollector.parseAppwritePackageRows(response)
                    allPackages.addAll(pagePackages.filter { it in installedNames })
                    total = com.v2ray.ang.util.JsonUtil.parseString(response)?.get("total")?.asInt ?: break
                    offset += pageSize
                }
                allPackages
            }
            val content = AppListCollector.mergeProxyLists(githubList, appwritePackages)
            val success = applyProxyAppList(
                content = content,
                forceGoogleApps = true
            )
            if (success) {
                enablePerAppProxyAndRestart()
            }
        }
    }

    fun importProxyApp() {
        val content = Utils.getClipboard(app)
        if (content.isNullOrEmpty()) return

        launchLoading {
            val success = applyProxyAppList(
                content = content,
                forceGoogleApps = false
            )
            if (success) {
                enablePerAppProxyAndRestart()
            }
        }
    }

    fun exportProxyApp() {
        val export = buildString {
            append(_bypassApps.value)
            _blacklist.value.forEach { packageName ->
                append(System.lineSeparator())
                append(packageName)
            }
        }
        Utils.setClipboard(app, export)
        toastSuccess(R.string.toast_success)
    }

    private suspend fun applyProxyAppList(content: String, forceGoogleApps: Boolean): Boolean {
        val installedApps = appsAll ?: return false

        try {
            val proxyAppList = if (content.isEmpty()) {
                withContext(Dispatchers.IO) {
                    Utils.readTextFromAssets(app, "proxy_package_name")
                }
            } else content
            if (proxyAppList.isNullOrEmpty()) return false

            val bypassApps = _bypassApps.value
            val newBlacklist = withContext(Dispatchers.Default) {
                AppSelection.fromProxyList(
                    packageNames = installedApps.map { it.packageName },
                    proxyAppList = proxyAppList,
                    bypassApps = bypassApps,
                    forceGoogleApps = forceGoogleApps
                )
            }
            replaceBlacklist(newBlacklist, autoUpload = false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "Error selecting proxy app", e)
            return false
        }
        return true
    }

    private fun enablePerAppProxyAndRestart() {
        setPerAppProxyEnabled(true)
        SettingsChangeManager.makeRestartService()
    }

    private companion object {
        const val SERVER_PAGE_SIZE = 500

        /** Bounds the history reconciliation: 20 pages is far more than the table holds today. */
        const val SERVER_PAGE_LIMIT = 20
    }
}
