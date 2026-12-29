package com.campusledger.app.core

import com.campusledger.app.R

/**
 * 账单导入文件校验（纯 JVM，可单测）。
 *
 * 规则：
 * - 文件名不能为空 / 纯空白
 * - 扩展名必须存在且为 `csv` / `xlsx`（不区分大小写，允许 `report.CSV`）
 * - 文件大小已知且 `<= 0` 时视为空文件，拒绝
 * - 文件大小超过 [MAX_BILL_FILE_BYTES]（50MB）时拒绝
 * - 大小未知（`sizeBytes == null`，部分 ContentResolver 场景）时放行，交由服务端兜底
 */
object BillFileValidator {

    /** 最大支持上传的账单文件大小（MB） */
    const val MAX_BILL_FILE_MB: Int = 50

    /** 50MB 上限 */
    const val MAX_BILL_FILE_BYTES: Long = MAX_BILL_FILE_MB.toLong() * 1024L * 1024L

    /** 允许的扩展名（小写） */
    val SUPPORTED_EXTENSIONS: Set<String> = setOf("csv", "xlsx")

    /**
     * 校验导入文件。
     *
     * @return 成功时返回规范化后的**文件名**（去掉路径前缀、保留原始大小写），失败时返回具体中文原因
     */
    fun validate(fileName: String?, sizeBytes: Long?): Result<String> {
        val raw = fileName?.trim().orEmpty()
        if (raw.isEmpty()) {
            return failure(AppStrings.get(R.string.file_err_choose, "请选择要导入的账单文件"))
        }

        // 兼容外部传入带路径的文件名（如 content://... 里取出的 "downloads/账单.csv"）
        val baseName = raw.substringAfterLast('/').substringAfterLast('\\').trim()
        if (baseName.isEmpty()) {
            return failure(AppStrings.get(R.string.file_err_choose, "请选择要导入的账单文件"))
        }

        val dotIndex = baseName.lastIndexOf('.')
        if (dotIndex <= 0 || dotIndex == baseName.length - 1) {
            return failure(AppStrings.get(R.string.file_err_no_ext, "文件名缺少有效扩展名，仅支持 CSV 或 XLSX"))
        }

        val extension = baseName.substring(dotIndex + 1).lowercase()
        if (extension !in SUPPORTED_EXTENSIONS) {
            return failure(
                AppStrings.get(
                    R.string.file_err_bad_ext_fmt,
                    "不支持的文件类型 .%1\$s，仅支持 CSV 或 XLSX",
                    extension
                )
            )
        }

        if (sizeBytes != null) {
            if (sizeBytes <= 0L) {
                return failure(AppStrings.get(R.string.file_err_empty, "文件内容为空，请选择有内容的 CSV 或 XLSX 文件"))
            }
            if (sizeBytes > MAX_BILL_FILE_BYTES) {
                val limitMb = MAX_BILL_FILE_BYTES / (1024L * 1024L)
                return failure(
                    AppStrings.get(
                        R.string.file_err_too_large_fmt,
                        "文件超过 %1\$dMB 上限，请拆分后分批导入",
                        limitMb
                    )
                )
            }
        }

        return Result.success(baseName)
    }

    private fun failure(message: String): Result<String> =
        Result.failure(IllegalArgumentException(message))
}
