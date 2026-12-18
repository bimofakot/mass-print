package com.massbim.massprint.core.workspace

import android.content.Context
import androidx.core.content.pm.PackageInfoCompat

object AppVersionInfo {
    const val CURRENT_VERSION_CODE = 1000
    const val CURRENT_VERSION_NAME = "0.10.0"

    const val CLIENT_HEADER_VALUE = "massprint-android-v1"
    const val REPORT_ENDPOINT = "https://report.massbim.my.id"
    const val SUPPORT_EMAIL = "bimo@massbim.my.id"
    const val WEBSITE_URL = "https://massbim.my.id"
    const val GITHUB_REPO_URL = "https://github.com/bimofakot/mass-print"
    const val UPDATE_METADATA_URL =
        "https://github.com/bimofakot/mass-print/releases/latest/download/version.json"

    fun resolveVersionCode(context: Context): Int {
        return runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            PackageInfoCompat.getLongVersionCode(info).toInt().takeIf { it > 0 } ?: CURRENT_VERSION_CODE
        }.getOrDefault(CURRENT_VERSION_CODE)
    }

    fun resolveVersionName(context: Context): String {
        return runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            info.versionName?.takeIf { it.isNotBlank() } ?: CURRENT_VERSION_NAME
        }.getOrDefault(CURRENT_VERSION_NAME)
    }
}
