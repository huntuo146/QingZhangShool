package com.campusledger.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [ReleaseNotesParser] 纯 JVM 单元测试。
 */
class ReleaseNotesParserTest {

    @Test
    fun parsesReleaseNotesMarkdownIntoCleanStructuredBlocks() {
        val markdown = """
            # 轻账校园 v1.3 发布说明

            本次 `v1.3` 重点完成 **平板适配** 与 50MB 账单导入。

            ## 亮点更新

            ### 1. Android 平板 UI 适配
            - **三态导航**：手机底栏，平板左侧栏。
              - **洞察首页**：双列仪表盘展示。
            - 支持查看 [文档说明](https://example.com) 了解更多。

            ---

            ## 安装与部署说明
            - 直接下载本页附件 `campus-ledger-v1.3-release.apk` 安装即可。
        """.trimIndent()

        val blocks = ReleaseNotesParser.parse(markdown)

        // 应剥离重复的一级标题、“亮点更新”容器标题以及分隔线后的“安装与部署说明”
        assertTrue(blocks.first() is ReleaseNoteBlock.Paragraph)
        val headings = blocks.filterIsInstance<ReleaseNoteBlock.SectionHeading>()
        assertEquals(listOf("1. Android 平板 UI 适配"), headings.map { it.title })

        val bullets = blocks.filterIsInstance<ReleaseNoteBlock.BulletItem>()
        assertEquals(3, bullets.size)
        assertEquals(0, bullets[0].indentLevel)
        assertEquals(1, bullets[1].indentLevel)

        // 验证加粗与代码片断正确提取且不残留原始 Markdown 符号
        val firstPara = blocks.first() as ReleaseNoteBlock.Paragraph
        assertTrue(firstPara.spans.any { it.style == ReleaseNoteSpanStyle.CODE && it.text == "v1.3" })
        assertTrue(firstPara.spans.any { it.style == ReleaseNoteSpanStyle.BOLD && it.text == "平板适配" })

        // 验证 Markdown 链接保留显示文字、去掉 URL 与方括号
        val linkBulletText = bullets[2].spans.joinToString("") { it.text }
        assertEquals("支持查看 文档说明 了解更多。", linkBulletText)

        // 不应包含任何安装说明或裸露 `###` / `**`
        val allRendered = blocks.joinToString("\n") { block ->
            when (block) {
                is ReleaseNoteBlock.SectionHeading -> block.title
                is ReleaseNoteBlock.BulletItem -> block.spans.joinToString("") { it.text }
                is ReleaseNoteBlock.Paragraph -> block.spans.joinToString("") { it.text }
            }
        }
        assertFalse(allRendered.contains("###"))
        assertFalse(allRendered.contains("**"))
        assertFalse(allRendered.contains("安装与部署说明"))
    }

    @Test
    fun fallsBackGracefullyWhenOnlyPlainTextProvided() {
        val blocks = ReleaseNotesParser.parse("• 修复已知问题\n• 优化响应速度")
        val bullets = blocks.filterIsInstance<ReleaseNoteBlock.BulletItem>()
        assertEquals(2, bullets.size)
        assertEquals("修复已知问题", bullets[0].spans.joinToString("") { it.text })
    }

    @Test
    fun returnsEmptyForBlankInput() {
        assertTrue(ReleaseNotesParser.parse("   \n  ").isEmpty())
    }
}
