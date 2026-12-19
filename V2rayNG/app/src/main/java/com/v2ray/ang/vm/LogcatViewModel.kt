package com.v2ray.ang.vm

import android.app.Application
import android.net.Uri
import androidx.annotation.StringRes
import androidx.core.content.FileProvider
import androidx.lifecycle.viewModelScope
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.handler.CrashLogStore
import com.v2ray.ang.handler.UpdateLog
import com.v2ray.ang.handler.UpdateLogFile
import com.v2ray.ang.util.LogUtil
import com.v2ray.ang.util.Utils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class LogcatViewModel(application: Application) : BaseViewModel(application) {

    sealed interface LogcatViewModelEvent : ViewModelEvent {
        data class ShareLogcat(val uri: Uri, val title: String) : LogcatViewModelEvent
    }

    private val logsetsAll: MutableList<String> = mutableListOf()
    private var currentFilter: String = ""

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _filteredLogs = MutableStateFlow<List<String>>(emptyList())
    val filteredLogs: StateFlow<List<String>> = _filteredLogs.asStateFlow()
    val logEntries: StateFlow<List<LogcatEntry>> = filteredLogs
        .map(::createLogcatEntries)
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _category = MutableStateFlow(LogCategory.All)
    val category: StateFlow<LogCategory> = _category.asStateFlow()

    /** Switches the tag category; the search box narrows the same list on top of it. */
    fun selectCategory(category: LogCategory) {
        if (_category.value == category) return
        _category.value = category
        applyFilter()
    }

    fun loadLogcat() {
        launchLoading {
            try {
                val lst = LinkedHashSet<String>()
                lst.add("logcat")
                lst.add("-b")
                lst.add("all")
                lst.add("-d")
                lst.add("-v")
                lst.add("time")
                lst.add("-s")
                // 更新链路的分区日志：`com.v2ray.ang` 是本应用的 tag（AppConfig.TAG），
                // `Update` / `Route` 是更新这一块自己的两个分区（见 UpdateLog）：前者说「这一步
                // 发生了什么」，后者说「这一趟走的是图床还是 GitHub」。没有这两个 tag，用户点完
                // 「安装」在日志页里就只能从几千行内核日志里翻。
                // `PackageInstaller` / `InstallPackageHelper` 是系统安装器在拒绝一个包时打
                // `INSTALL_FAILED_*` 的地方。
                lst.add(
                    // Probe 必须在这里列出：`logcat -s` 只输出列出的 tag，测速日志由 `:tasks`
                    // 进程打（同一 UID，可读），漏掉它日志页的「测速」分类就永远是空的。
                    "GoLog,${AppConfig.ANG_PACKAGE},Update,Route,Switch,Probe," +
                        "AndroidRuntime,System.err,PackageInstaller,InstallPackageHelper," +
                        "DEBUG,DEBUGGERD,DEBUGGERD64,libc,tombstoned"
                )
                val process = Runtime.getRuntime().exec(lst.toTypedArray())
                val allText = process.inputStream.bufferedReader().use { it.readLines() }.reversed()

                logsetsAll.clear()
                logsetsAll.addAll(allText)
                logsetsAll.addAll(0, UpdateLog.persistedLines().asReversed())
                logsetsAll.addAll(0, CrashLogStore.read().asReversed().map { "CRASH(0): $it" })
                val uniqueLines = LinkedHashSet(logsetsAll)
                logsetsAll.clear()
                logsetsAll.addAll(uniqueLines)
                while (logsetsAll.size > 4_000) logsetsAll.removeAt(logsetsAll.lastIndex)
                applyFilter()
            } catch (e: IOException) {
                LogUtil.e(AppConfig.TAG, "Failed to get logcat", e)
            }
        }
    }

    fun copyLogcat() {
        val all = filteredLogs.value.joinToString("\n")
        Utils.setClipboard(app, all)
        toast(R.string.toast_success)
    }

    fun clearLogcat() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val lst = LinkedHashSet<String>()
                lst.add("logcat")
                lst.add("-c")
                val process = Runtime.getRuntime().exec(lst.toTypedArray())
                process.waitFor()

                logsetsAll.clear()
                UpdateLogFile.rewrite { false }
                CrashLogStore.clear()
                _filteredLogs.value = emptyList()
            } catch (e: IOException) {
                LogUtil.e(AppConfig.TAG, "Failed to clear logcat", e)
            }
        }
    }

    fun shareLogcat(cacheDir: File) {
        viewModelScope.launch(Dispatchers.IO) {
            val logText = filteredLogs.value.joinToString("\n")

            try {
                val shareDir = File(cacheDir, "shared_logs").apply {
                    mkdirs()
                }

                shareDir.listFiles()?.forEach { it.delete() }

                val timestamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
                val logFile = File(shareDir, "v2rayNG_logcat_$timestamp.txt")
                logFile.writeText(logText, Charsets.UTF_8)

                val uri = FileProvider.getUriForFile(
                    app,
                    "${app.packageName}.cache",
                    logFile
                )

                _viewModelEvent.send(LogcatViewModelEvent.ShareLogcat(uri, logFile.name))
            } catch (e: Exception) {
                LogUtil.e(AppConfig.TAG, "Failed to share Logcat", e)
                toastError(R.string.toast_failure)
            }
        }
    }

    fun filter(content: String?) {
        _searchQuery.value = content ?: ""
        currentFilter = content?.trim() ?: ""
        applyFilter()
    }

    private fun applyFilter() {
        val category = _category.value
        val query = currentFilter
        _filteredLogs.value = logsetsAll.filter { line ->
            category.matches(line) &&
                (query.isEmpty() || line.contains(query, ignoreCase = true))
        }
    }
}

/**
 * Tag categories shown as chips on the log screen.
 *
 * The app's own lines all carry one tag (`com.v2ray.ang`), so a category is a keyword filter over
 * the line text rather than a second logcat query: switching one must be instant and must also
 * narrow the copy/share result, because what the user copies is what they send back for diagnosis.
 */
enum class LogCategory(@StringRes val labelRes: Int) {
    All(R.string.logcat_category_all),
    Power(R.string.logcat_category_power),
    Switch(R.string.logcat_category_switch),
    Strategy(R.string.logcat_category_strategy),
    Subscription(R.string.logcat_category_subscription),
    Update(R.string.logcat_category_update),
    UpdateInstall(R.string.logcat_category_update_install),
    Probe(R.string.logcat_category_probe),
    Core(R.string.logcat_category_core),
    Error(R.string.logcat_category_error),
    Crash(R.string.logcat_category_crash);

    fun matches(line: String): Boolean = when (this) {
        All -> true
        Power -> line.contains("[POWER]", ignoreCase = true)
        Switch -> line.contains("[NODE]", ignoreCase = true)
        Strategy -> line.contains("[STRATEGY]", ignoreCase = true)
        Probe -> line.contains("[PROBE]", ignoreCase = true)
        Subscription -> SUBSCRIPTION_KEYS.any { line.contains(it, ignoreCase = true) }
        Update -> UPDATE_KEYS.any { line.contains(it, ignoreCase = true) }
        UpdateInstall -> INSTALL_KEYS.any { line.contains(it, ignoreCase = true) }
        Core -> CORE_KEYS.any { line.contains(it, ignoreCase = true) }
        Error -> ERROR_LEVEL_PATTERN.containsMatchIn(line)
        Crash -> line.startsWith("CRASH(") || CRASH_KEYS.any { line.contains(it, ignoreCase = true) }
    }

    private companion object {
        val SUBSCRIPTION_KEYS = listOf("Subscription", "PolicyGroup")
        val UPDATE_KEYS = listOf("Update", "Route", "PackageInstaller", "InstallPackageHelper")
        val INSTALL_KEYS = listOf(UpdateLog.INSTALL_PREFIX, "PackageInstaller", "InstallPackageHelper")
        val CORE_KEYS = listOf("GoLog", "kernel")
        val CRASH_KEYS = listOf(
            "FATAL EXCEPTION",
            "Fatal signal",
            "F/DEBUG",
            "F/libc",
            "DEBUG :",
            "MiBackgroundBlurBlend",
        )

        /** logcat's `time` format prints ` E/tag` for error and ` F/tag` for fatal. */
        val ERROR_LEVEL_PATTERN = Regex("\\s[EF]/")
    }
}

data class LogcatEntry(val key: String, val text: String)

internal fun createLogcatEntries(logs: List<String>): List<LogcatEntry> {
    val occurrences = HashMap<String, Int>()
    // Identical lines are valid. Count oldest-first so filtering other lines or
    // prepending newer entries does not change the keys of existing occurrences.
    return logs.asReversed().map { line ->
        val occurrence = occurrences.getOrDefault(line, 0)
        occurrences[line] = occurrence + 1
        LogcatEntry("$occurrence:$line", line)
    }.asReversed()
}
