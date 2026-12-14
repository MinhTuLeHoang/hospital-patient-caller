package com.hospital.patientcaller.ui

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.hospital.patientcaller.data.AppLogger
import com.hospital.patientcaller.data.AppThemeId

/**
 * Đổi App Icon trên màn hình chính Android tự động theo Theme đang chọn
 * thông qua `<activity-alias>` trong AndroidManifest.xml.
 */
object AppIconManager {

    private fun aliasClassName(themeId: AppThemeId): String = when (themeId) {
        AppThemeId.BLUSH_PETAL -> "com.hospital.patientcaller.LauncherBlush"
        AppThemeId.LAVENDER_MIST -> "com.hospital.patientcaller.LauncherLavender"
        AppThemeId.WARM_MOCHA -> "com.hospital.patientcaller.LauncherMocha"
        AppThemeId.EDITORIAL_SLATE -> "com.hospital.patientcaller.LauncherSlate"
    }

    fun syncLauncherIcon(context: Context, themeId: AppThemeId) {
        runCatching {
            val pm = context.packageManager
            val targetAlias = aliasClassName(themeId)
            val targetComp = ComponentName(context, targetAlias)

            val currentState = pm.getComponentEnabledSetting(targetComp)
            val isDefaultAndAlreadyEnabled =
                themeId == AppThemeId.BLUSH_PETAL &&
                    currentState == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
            if (currentState == PackageManager.COMPONENT_ENABLED_STATE_ENABLED || isDefaultAndAlreadyEnabled) {
                return
            }

            // Bật alias mới trước rồi mới tắt các alias cũ để launcher không bị mất icon
            pm.setComponentEnabledSetting(
                targetComp,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
            AppThemeId.entries.forEach { other ->
                if (other != themeId) {
                    val otherComp = ComponentName(context, aliasClassName(other))
                    pm.setComponentEnabledSetting(
                        otherComp,
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP
                    )
                }
            }
        }.onFailure { err ->
            AppLogger.warn("AppIconManager", "Không thể đổi app icon: ${err.message}")
        }
    }
}
