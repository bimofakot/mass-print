package com.massbim.massprint.printer.permission

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * Zero startup permission pop-ups: permissions are checked & requested strictly Just-in-Time
 * when the user taps USB, Bluetooth, Wi-Fi discovery, or the Print button.
 */
object JustInTimePermissionHelper {

    const val ACTION_USB_PERMISSION = "com.massbim.massprint.USB_PERMISSION"

    fun hasUsbHostSupport(context: Context): Boolean {
        return context.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST)
    }

    fun requiredBluetoothPermissions(sdkInt: Int = Build.VERSION.SDK_INT): Array<String> {
        return if (sdkInt >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT,
            )
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    fun hasBluetoothPermissions(context: Context, sdkInt: Int = Build.VERSION.SDK_INT): Boolean {
        return requiredBluetoothPermissions(sdkInt).all { perm ->
            ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        }
    }

    /**
     * When using NsdManager System Picker (DiscoveryRequest.FLAG_SHOW_PICKER), Android does NOT
     * require NEARBY_WIFI_DEVICES or ACCESS_LOCAL_NETWORK. For direct background mDNS fallback
     * (without system picker), request the appropriate runtime permission per SDK level.
     */
    fun requiredWifiDirectDiscoveryPermissions(
        sdkInt: Int = Build.VERSION.SDK_INT,
        targetSdkVersion: Int = 36,
    ): Array<String> {
        return when {
            sdkInt >= 37 && targetSdkVersion >= 37 -> arrayOf("android.permission.ACCESS_LOCAL_NETWORK")
            sdkInt >= Build.VERSION_CODES.TIRAMISU -> arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES)
            else -> emptyArray()
        }
    }

    fun hasWifiDirectDiscoveryPermissions(
        context: Context,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): Boolean {
        val targetSdk = context.applicationInfo.targetSdkVersion
        return requiredWifiDirectDiscoveryPermissions(sdkInt, targetSdk).all { perm ->
            ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun requiredNotificationPermissions(sdkInt: Int = Build.VERSION.SDK_INT): Array<String> {
        return if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            emptyArray()
        }
    }

    fun hasNotificationPermission(context: Context, sdkInt: Int = Build.VERSION.SDK_INT): Boolean {
        return requiredNotificationPermissions(sdkInt).all { perm ->
            ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun hasCameraPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun createUsbPermissionPendingIntent(context: Context): PendingIntent {
        val explicitIntent = Intent(ACTION_USB_PERMISSION).apply {
            setPackage(context.packageName)
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        return PendingIntent.getBroadcast(context, 4001, explicitIntent, flags)
    }

    /**
     * Registers receivers cleanly with RECEIVER_NOT_EXPORTED for internal/explicit broadcasts
     * and RECEIVER_EXPORTED for system broadcasts (USB attach/detach, Bluetooth discovery).
     */
    fun registerInternalReceiver(
        context: Context,
        receiver: BroadcastReceiver,
        filter: IntentFilter,
    ) {
        ContextCompat.registerReceiver(
            context,
            receiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    fun registerSystemReceiver(
        context: Context,
        receiver: BroadcastReceiver,
        filter: IntentFilter,
    ) {
        ContextCompat.registerReceiver(
            context,
            receiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED,
        )
    }
}
