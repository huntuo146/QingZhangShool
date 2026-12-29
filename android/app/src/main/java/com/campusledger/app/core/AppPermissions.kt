package com.campusledger.app.core

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

/**
 * 轻账校园运行时权限定义与检查工具（对齐 Android 8–15 权限规范）。
 *
 * - Android 13 (API 33)+：相机 + 细粒度相册图片（READ_MEDIA_IMAGES，兼容 Android 14 部分选图）+ 通知权限
 * - Android 8–12 (API 26–32)：相机 + 外部存储读取（READ_EXTERNAL_STORAGE）
 */
enum class AppPermissionKey {
    CAMERA,
    MEDIA_IMAGES,
    NOTIFICATIONS
}

data class AppPermissionSpec(
    val key: AppPermissionKey,
    val manifestPermission: String,
    val title: String,
    val shortLabel: String,
    val usageDescription: String,
    val deniedImpact: String
)

data class AppPermissionStatus(
    val spec: AppPermissionSpec,
    val isGranted: Boolean
)

object AppPermissions {

    /**
     * 按目标系统版本返回本应用需要申请的运行时权限清单（纯函数，便于 JVM 单元测试）。
     */
    fun requiredSpecs(sdkInt: Int = Build.VERSION.SDK_INT): List<AppPermissionSpec> {
        val list = mutableListOf(
            AppPermissionSpec(
                key = AppPermissionKey.CAMERA,
                manifestPermission = Manifest.permission.CAMERA,
                title = "相机权限",
                shortLabel = "相机",
                usageDescription = "直接拍摄纸质小票、餐饮单据进行 OCR 智能识别记账与分账",
                deniedImpact = "无法使用「拍小票」拍照识别，但仍可手动记账或从相册选图"
            )
        )

        if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            list += AppPermissionSpec(
                key = AppPermissionKey.MEDIA_IMAGES,
                manifestPermission = Manifest.permission.READ_MEDIA_IMAGES,
                title = "相册与图片权限",
                shortLabel = "相册图片",
                usageDescription = "选取手机相册中的外卖、超市或支付截图进行 OCR 识别与账单导入",
                deniedImpact = "部分机型读取相册截图或导入账单图片可能受限"
            )
            list += AppPermissionSpec(
                key = AppPermissionKey.NOTIFICATIONS,
                manifestPermission = Manifest.permission.POST_NOTIFICATIONS,
                title = "通知提醒权限",
                shortLabel = "消息通知",
                usageDescription = "当本月消费接近或超出自设预算时及时发送预警提醒",
                deniedImpact = "无法接收预算预警通知，但应用内仍会正常显示超支提示"
            )
        } else {
            list += AppPermissionSpec(
                key = AppPermissionKey.MEDIA_IMAGES,
                manifestPermission = Manifest.permission.READ_EXTERNAL_STORAGE,
                title = "存储与相册权限",
                shortLabel = "相册存储",
                usageDescription = "读取相册截图与本地导出的微信/支付宝账单文件进行识别导入",
                deniedImpact = "读取本地相册截图或导入账单文件可能出现异常"
            )
        }

        return list
    }

    /** 检查单条权限是否已授予（兼容 Android 14+ 部分照片访问授权）。 */
    fun isGranted(context: Context, spec: AppPermissionSpec): Boolean {
        if (ContextCompat.checkSelfPermission(context, spec.manifestPermission) == PackageManager.PERMISSION_GRANTED) {
            return true
        }
        // Android 14+ 用户选择「仅允许访问所选照片」时同样视为相册权限可用
        if (spec.key == AppPermissionKey.MEDIA_IMAGES &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        ) {
            val partialGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            ) == PackageManager.PERMISSION_GRANTED
            if (partialGranted) return true
        }
        return false
    }

    fun hasCameraPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    /** 获取全部所需权限的当前授权状态列表。 */
    fun getStatuses(context: Context): List<AppPermissionStatus> =
        requiredSpecs().map { spec ->
            AppPermissionStatus(spec = spec, isGranted = isGranted(context, spec))
        }

    /** 返回当前仍未授权的权限 Manifest 名称数组，供系统弹窗批量请求。 */
    fun missingPermissions(context: Context): Array<String> =
        getStatuses(context)
            .filter { !it.isGranted }
            .map { it.spec.manifestPermission }
            .toTypedArray()

    /**
     * 将系统权限回调结果映射为“被拒绝的权限规格列表”。
     * 注意：在 Android 14+ 回调中，用户选择「允许访问部分照片」时 READ_MEDIA_IMAGES 可能返回 false，
     * 需要结合 [isGranted] 二次核对避免误报。
     */
    fun resolveDeniedSpecs(
        context: Context,
        grantResults: Map<String, Boolean>
    ): List<AppPermissionSpec> {
        val specsByName = requiredSpecs().associateBy { it.manifestPermission }
        return grantResults.entries
            .filter { (permission, granted) ->
                if (granted) return@filter false
                val spec = specsByName[permission] ?: return@filter false
                !isGranted(context, spec)
            }
            .mapNotNull { specsByName[it.key] }
    }

    /**
     * 判断未授权权限中，是否全部已被用户勾选“不再询问”（系统不再弹框，需引导去系统设置）。
     */
    fun isPermanentlyDenied(
        activity: Activity?,
        deniedPermissions: List<String>,
        hasRequestedBefore: Boolean
    ): Boolean {
        if (!hasRequestedBefore || activity == null || deniedPermissions.isEmpty()) return false
        return deniedPermissions.all { perm ->
            !ActivityCompat.shouldShowRequestPermissionRationale(activity, perm)
        }
    }

    fun localizedTitle(context: Context, spec: AppPermissionSpec): String = when (spec.key) {
        AppPermissionKey.CAMERA -> context.getString(com.campusledger.app.R.string.perm_camera_title)
        AppPermissionKey.MEDIA_IMAGES -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getString(com.campusledger.app.R.string.perm_media_title)
        } else {
            context.getString(com.campusledger.app.R.string.perm_storage_title)
        }
        AppPermissionKey.NOTIFICATIONS -> context.getString(com.campusledger.app.R.string.perm_notif_title)
    }

    fun localizedShortLabel(context: Context, spec: AppPermissionSpec): String = when (spec.key) {
        AppPermissionKey.CAMERA -> context.getString(com.campusledger.app.R.string.perm_camera_short)
        AppPermissionKey.MEDIA_IMAGES -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getString(com.campusledger.app.R.string.perm_media_short)
        } else {
            context.getString(com.campusledger.app.R.string.perm_storage_short)
        }
        AppPermissionKey.NOTIFICATIONS -> context.getString(com.campusledger.app.R.string.perm_notif_short)
    }

    fun localizedUsage(context: Context, spec: AppPermissionSpec): String = when (spec.key) {
        AppPermissionKey.CAMERA -> context.getString(com.campusledger.app.R.string.perm_camera_usage)
        AppPermissionKey.MEDIA_IMAGES -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getString(com.campusledger.app.R.string.perm_media_usage)
        } else {
            context.getString(com.campusledger.app.R.string.perm_storage_usage)
        }
        AppPermissionKey.NOTIFICATIONS -> context.getString(com.campusledger.app.R.string.perm_notif_usage)
    }

    fun localizedDeniedImpact(context: Context, spec: AppPermissionSpec): String = when (spec.key) {
        AppPermissionKey.CAMERA -> context.getString(com.campusledger.app.R.string.perm_camera_impact)
        AppPermissionKey.MEDIA_IMAGES -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getString(com.campusledger.app.R.string.perm_media_impact)
        } else {
            context.getString(com.campusledger.app.R.string.perm_storage_impact)
        }
        AppPermissionKey.NOTIFICATIONS -> context.getString(com.campusledger.app.R.string.perm_notif_impact)
    }

    fun formatLocalizedDeniedNames(context: Context, deniedSpecs: List<AppPermissionSpec>): String =
        deniedSpecs.joinToString(" / ") { localizedShortLabel(context, it) }

    /** 汇总被拒绝权限的名称，如「相机、相册图片」。 */
    fun formatDeniedNames(deniedSpecs: List<AppPermissionSpec>): String =
        deniedSpecs.joinToString("、") { it.shortLabel }

    /** 跳转到当前应用的 Android 系统应用信息/权限设置页。 */
    fun openAppSettings(context: Context): Boolean = runCatching {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    }.getOrDefault(false)

    /** 从 Compose 的 LocalContext 中安全解包宿主 Activity。 */
    tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}
