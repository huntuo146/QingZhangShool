package com.campusledger.app.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.campusledger.app.R
import java.io.File
import java.io.FileOutputStream

/**
 * OCR 上传前的图片压缩工具（纯 Android，不依赖 Compose）。
 *
 * 目标：小票 / 外卖截图原始文件动辄 5–20MB，直接上传慢且容易超时，
 * 这里统一做「EXIF 方向校正 + 长边 ≤1280 + JPEG 85」处理。
 *
 * 注意：调用方上传结束后必须删除返回的临时文件。
 */
object ImageCompressor {

    const val DEFAULT_MAX_EDGE = 1280
    const val DEFAULT_QUALITY = 85

    /**
     * 压缩图片并返回缓存目录中的 JPEG 临时文件。
     *
     * @throws IllegalStateException 图片无法读取 / 解码 / 压缩时
     */
    fun compressForOcr(
        context: Context,
        sourceUri: Uri,
        maxEdge: Int = DEFAULT_MAX_EDGE,
        quality: Int = DEFAULT_QUALITY
    ): File {
        require(maxEdge > 0) { "maxEdge must be > 0" }
        val resolver = context.contentResolver

        // 1) 读 EXIF 方向（无 EXIF / 不支持时不报错）
        val orientation = runCatching {
            resolver.openInputStream(sourceUri)?.use { input ->
                ExifInterface(input).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        // 2) 只读尺寸，计算 2 的幂 inSampleSize，避免大图 OOM
        val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(sourceUri)?.use { input ->
            BitmapFactory.decodeStream(input, null, boundsOptions)
        }
        if (boundsOptions.outWidth <= 0 || boundsOptions.outHeight <= 0) {
            throw IllegalStateException(AppStrings.get(R.string.img_err_bounds, "无法读取图片尺寸，请重新选择图片"))
        }

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(boundsOptions.outWidth, boundsOptions.outHeight, maxEdge)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = resolver.openInputStream(sourceUri)?.use { input ->
            BitmapFactory.decodeStream(input, null, decodeOptions)
        } ?: throw IllegalStateException(AppStrings.get(R.string.img_err_decode, "图片解码失败，请重新选择图片"))

        var working = decoded

        // 3) EXIF 旋转 / 镜像校正（可能返回新 Bitmap，回收旧的）
        val transformed = applyExifTransform(working, orientation)
        if (transformed !== working) {
            working.recycle()
            working = transformed
        }

        // 4) 等比缩放到长边 <= maxEdge（原图更小则不放大）
        val scaled = scaleDown(working, maxEdge)
        if (scaled !== working) {
            working.recycle()
            working = scaled
        }

        // 5) 写 JPEG 到 cacheDir
        val outputFile = File(context.cacheDir, "ocr_upload_${System.currentTimeMillis()}.jpg")
        try {
            FileOutputStream(outputFile).use { stream ->
                if (!working.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(1, 100), stream)) {
                    throw IllegalStateException(AppStrings.get(R.string.img_err_compress, "图片压缩失败，请重新选择图片"))
                }
            }
        } finally {
            working.recycle()
        }

        return outputFile
    }

    /**
     * 在 cacheDir 创建拍照用临时文件（配合 `FileProvider.getUriForFile` 与 `TakePicture`）。
     */
    fun createCameraTempFile(context: Context): File {
        val file = File(context.cacheDir, "camera_${System.currentTimeMillis()}.jpg")
        file.parentFile?.mkdirs()
        runCatching { if (!file.exists()) file.createNewFile() }
        return file
    }

    /** 计算 2 的幂采样率：保证解码后长边仍然 >= maxEdge，兼顾清晰度与内存 */
    private fun calculateInSampleSize(width: Int, height: Int, maxEdge: Int): Int {
        var sampleSize = 1
        val longEdge = maxOf(width, height)
        while (longEdge / (sampleSize * 2) >= maxEdge) {
            sampleSize *= 2
        }
        return sampleSize
    }

    /** 按 EXIF 方向做旋转 / 镜像；无需校正时原样返回 */
    private fun applyExifTransform(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }

            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }

            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> return bitmap
        }

        return runCatching {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }.getOrDefault(bitmap)
    }

    /** 长边超过 maxEdge 时等比缩小，否则原样返回 */
    private fun scaleDown(bitmap: Bitmap, maxEdge: Int): Bitmap {
        val longEdge = maxOf(bitmap.width, bitmap.height)
        if (longEdge <= maxEdge) return bitmap

        val ratio = maxEdge.toFloat() / longEdge.toFloat()
        val targetWidth = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val targetHeight = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetWidth, targetHeight, true)
    }
}
