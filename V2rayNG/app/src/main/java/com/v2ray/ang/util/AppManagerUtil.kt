package com.v2ray.ang.util

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import com.v2ray.ang.dto.AppInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object AppManagerUtil {
    /**
     * Load the list of network applications.
     *
     * @param context The context to use.
     * @return A list of AppInfo objects representing the network applications.
     */
    suspend fun loadNetworkAppList(context: Context): ArrayList<AppInfo> =
        withContext(Dispatchers.IO) {
            val packageManager = context.packageManager
            val packages = packageManager.getInstalledPackages(PackageManager.GET_PERMISSIONS)
            val apps = ArrayList<AppInfo>()

            for (pkg in packages) {
                val applicationInfo = pkg.applicationInfo ?: continue

                val appName = applicationInfo.loadLabel(packageManager).toString()
                val isSystemApp = applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM > 0

                val appInfo = AppInfo(appName, pkg.packageName, isSystemApp, 0)
                apps.add(appInfo)
            }

            return@withContext apps
        }

    fun getLastUpdateTime(context: Context): Long =
        context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime

    /**
     * Package names of every installed app that can open its own connections.
     *
     * Used to pre-fill the per-app proxy selection, so enabling it starts from "everything is
     * proxied" and the user only has to untick what should go direct.
     */
    suspend fun loadInternetPackages(context: Context): List<String> =
        withContext(Dispatchers.IO) {
            val packageManager = context.packageManager
            val packages = packageManager.getInstalledPackages(PackageManager.GET_PERMISSIONS)
            packages.mapNotNull { pkg ->
                val applicationInfo = pkg.applicationInfo ?: return@mapNotNull null
                if (applicationInfo.packageName.isNullOrEmpty()) return@mapNotNull null
                val hasInternet = pkg.requestedPermissions
                    ?.contains(android.Manifest.permission.INTERNET) == true
                if (!hasInternet) return@mapNotNull null
                applicationInfo.packageName
            }.distinct()
        }

}
