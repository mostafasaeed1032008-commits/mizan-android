package com.mizan.screenguard.service

import android.app.AppOpsManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat

data class ProtectionState(
    val usageAccess: Boolean,
    val accessibility: Boolean,
    val overlay: Boolean,
    val deviceAdmin: Boolean,
    val notifications: Boolean,
    val batteryOptimized: Boolean
) {
    val allRequired: Boolean
        get() = usageAccess && accessibility && overlay && deviceAdmin

    val fullyOptimized: Boolean
        get() = allRequired && notifications && !batteryOptimized
}

object ProtectionChecker {
    fun state(context: Context): ProtectionState = ProtectionState(
        usageAccess = hasUsageAccess(context),
        accessibility = isAccessibilityEnabled(context),
        overlay = Settings.canDrawOverlays(context),
        deviceAdmin = isDeviceAdmin(context),
        notifications = NotificationManagerCompat.from(context).areNotificationsEnabled(),
        batteryOptimized = !isIgnoringBatteryOptimizations(context)
    )

    fun missingLabels(state: ProtectionState): List<String> = buildList {
        if (!state.usageAccess) add("صلاحية بيانات الاستخدام")
        if (!state.accessibility) add("خدمة إمكانية الوصول")
        if (!state.overlay) add("الظهور فوق التطبيقات")
        if (!state.deviceAdmin) add("مسؤول الجهاز")
    }

    fun hasUsageAccess(context: Context): Boolean {
        val ops = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION")
        return ops.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            android.os.Process.myUid(),
            context.packageName
        ) == AppOpsManager.MODE_ALLOWED
    }

    fun isAccessibilityEnabled(context: Context): Boolean {
        val services = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        val expected = ComponentName(context, MizanAccessibilityService::class.java)
        return services.split(':').any { entry ->
            ComponentName.unflattenFromString(entry) == expected
        }
    }

    fun isDeviceAdmin(context: Context): Boolean {
        val manager = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val component = ComponentName(context, MizanDeviceAdminReceiver::class.java)
        return manager.isAdminActive(component)
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return power.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun isInstalled(context: Context, packageName: String): Boolean = try {
        context.packageManager.getApplicationInfo(packageName, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }
}
