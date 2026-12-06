package com.campusledger.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [BillFileValidator] 纯 JVM 单元测试。
 */
class BillFileValidatorTest {

    private val maxBytes = 10L * 1024L * 1024L

    // ---------------- 合法文件 ----------------

    @Test
    fun acceptsCsvAndXlsx() {
        assertValid("bills.csv", "bills.csv")
        assertValid("bills.xlsx", "bills.xlsx")
    }

    @Test
    fun acceptsExtensionsCaseInsensitively() {
        assertValid("Bills.CSV", "Bills.CSV")
        assertValid("Report.XLSX", "Report.XLSX")
        assertValid("2024-05 bills.CsV", "2024-05 bills.CsV")
    }

    @Test
    fun acceptsPathPrefixedNames() {
        assertValid("账单-2024.csv", "downloads/账单-2024.csv")
        assertValid("bills.xlsx", "C:\\temp\\bills.xlsx")
    }

    @Test
    fun acceptsExactlyMaxSize() {
        assertValid("bills.csv", "bills.csv", maxBytes)
    }

    @Test
    fun acceptsUnknownSize() {
        // 部分 ContentResolver 场景拿不到文件大小，放行交由服务端兜底
        assertValid("bills.csv", "bills.csv", null)
    }

    // ---------------- 拒绝 ----------------

    @Test
    fun rejectsBlankOrEmptyName() {
        assertRejected(null)
        assertRejected("")
        assertRejected("   ")
        assertRejected("\n\t")
    }

    @Test
    fun rejectsMissingExtension() {
        assertRejected("bills")
        assertRejected("账单文件")
        assertRejected("bills.")          // 结尾点
        assertRejected("archive.tar.gz.bak") // 只看最后一段，bak 非法
    }

    @Test
    fun rejectsHiddenFileWithoutBaseName() {
        assertRejected(".csv")
        assertRejected(".xlsx")
    }

    @Test
    fun rejectsUnsupportedExtensions() {
        assertRejected("bills.pdf")
        assertRejected("bills.txt")
        assertRejected("bills.xls")
        assertRejected("bills.CSV.exe")
    }

    @Test
    fun rejectsEmptyFile() {
        assertRejected("bills.csv", 0L)
        assertRejected("bills.xlsx", -1L)
    }

    @Test
    fun rejectsOversizedFile() {
        assertRejected("bills.csv", maxBytes + 1L)
        assertRejected("bills.xlsx", maxBytes + 1L)
    }

    // ---------------- 辅助断言 ----------------

    private fun assertValid(expected: String, name: String?, size: Long? = 1024L) {
        val result = BillFileValidator.validate(name, size)
        assertTrue(
            "期望通过: <$name> (size=$size)，实际失败: ${result.exceptionOrNull()?.message}",
            result.isSuccess
        )
        assertEquals("规范化文件名不符: <$name>", expected, result.getOrNull())
    }

    private fun assertRejected(name: String?, size: Long? = 1024L) {
        val result = BillFileValidator.validate(name, size)
        assertTrue(
            "期望被拒绝: <$name> (size=$size)，实际通过: ${result.getOrNull()}",
            result.isFailure
        )
        assertTrue(
            "失败原因不应为空: <$name>",
            !result.exceptionOrNull()?.message.isNullOrBlank()
        )
    }
}
