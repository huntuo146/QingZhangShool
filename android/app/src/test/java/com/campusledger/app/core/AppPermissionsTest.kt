package com.campusledger.app.core

import android.Manifest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 验证不同 Android SDK 版本下的运行时权限清单拆分是否符合安卓规范。
 */
class AppPermissionsTest {

    @Test
    fun `android 12 and below uses camera and legacy external storage`() {
        val specs26 = AppPermissions.requiredSpecs(sdkInt = 26)
        val specs32 = AppPermissions.requiredSpecs(sdkInt = 32)

        assertEquals(2, specs26.size)
        assertEquals(2, specs32.size)
        assertEquals(
            listOf(Manifest.permission.CAMERA, Manifest.permission.READ_EXTERNAL_STORAGE),
            specs32.map { it.manifestPermission }
        )
    }

    @Test
    fun `android 13 and above uses camera granular media images and notifications`() {
        val specs33 = AppPermissions.requiredSpecs(sdkInt = 33)
        val specs35 = AppPermissions.requiredSpecs(sdkInt = 35)

        assertEquals(3, specs33.size)
        assertEquals(3, specs35.size)
        assertEquals(
            listOf(
                Manifest.permission.CAMERA,
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.POST_NOTIFICATIONS
            ),
            specs35.map { it.manifestPermission }
        )
    }

    @Test
    fun `formatDeniedNames joins labels cleanly in Chinese`() {
        val specs = AppPermissions.requiredSpecs(sdkInt = 35)
        val text = AppPermissions.formatDeniedNames(specs)
        assertTrue(text.contains("相机"))
        assertTrue(text.contains("相册图片"))
        assertTrue(text.contains("消息通知"))
        assertEquals("相机、相册图片、消息通知", text)
    }
}
