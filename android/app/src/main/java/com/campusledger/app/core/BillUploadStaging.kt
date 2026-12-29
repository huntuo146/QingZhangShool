package com.campusledger.app.core

import android.content.Context
import android.net.Uri
import com.campusledger.app.R
import java.io.File
import java.io.FileOutputStream

/**
 * 账单大文件（最大 50MB）流式暂存工具：
 * 按 64KB 分块把 ContentResolver 流拷贝至应用 cacheDir 临时文件并同步校验大小上限，
 * 避免将 50MB 文件一次性读入 ByteArray 导致移动端 OOM；上传完成后由调用方在 finally 中删除。
 */
object BillUploadStaging {

    private const val BUFFER_BYTES = 64 * 1024

    fun stageBillUriToTempFile(
        context: Context,
        uri: Uri,
        validFileName: String,
        maxBytes: Long = BillFileValidator.MAX_BILL_FILE_BYTES
    ): Result<File> {
        val ext = validFileName.substringAfterLast('.', "tmp").lowercase()
        val safeExt = if (ext in BillFileValidator.SUPPORTED_EXTENSIONS) ext else "tmp"
        val tempFile = File(
            context.cacheDir,
            "bill_upload_${System.currentTimeMillis()}_${System.nanoTime()}.$safeExt"
        )

        return try {
            val input = context.contentResolver.openInputStream(uri)
                ?: return Result.failure(
                    IllegalStateException(AppStrings.get(R.string.file_err_unreadable, "无法读取所选文件，请重新选择"))
                )
            var totalBytes = 0L
            input.use { stream ->
                FileOutputStream(tempFile).use { out ->
                    val buffer = ByteArray(BUFFER_BYTES)
                    while (true) {
                        val read = stream.read(buffer)
                        if (read <= 0) break
                        totalBytes += read
                        if (totalBytes > maxBytes) {
                            runCatching { tempFile.delete() }
                            val limitMb = maxBytes / (1024L * 1024L)
                            return Result.failure(
                                IllegalArgumentException(
                                    AppStrings.get(
                                        R.string.file_err_too_large_fmt,
                                        "文件超过 %1\$dMB 上限，请拆分后分批导入",
                                        limitMb
                                    )
                                )
                            )
                        }
                        out.write(buffer, 0, read)
                    }
                    out.flush()
                }
            }
            if (totalBytes <= 0L) {
                runCatching { tempFile.delete() }
                Result.failure(
                    IllegalArgumentException(AppStrings.get(R.string.file_err_empty, "文件内容为空，请选择有内容的 CSV 或 XLSX 文件"))
                )
            } else {
                Result.success(tempFile)
            }
        } catch (e: Exception) {
            runCatching { tempFile.delete() }
            Result.failure(
                IllegalStateException(AppStrings.get(R.string.common_file_read_failed, "读取文件失败，请重新选择"), e)
            )
        }
    }
}
