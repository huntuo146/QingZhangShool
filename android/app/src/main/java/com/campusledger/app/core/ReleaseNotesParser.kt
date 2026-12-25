package com.campusledger.app.core

/** 行内富文本片段类型（彻底去除原始 Markdown 符号，交由原生 Compose 渲染） */
enum class ReleaseNoteSpanStyle {
    PLAIN,
    BOLD,
    CODE
}

data class ReleaseNoteSpan(
    val text: String,
    val style: ReleaseNoteSpanStyle
)

/** 结构化更新说明块 */
sealed interface ReleaseNoteBlock {
    data class SectionHeading(val title: String) : ReleaseNoteBlock
    data class BulletItem(
        val spans: List<ReleaseNoteSpan>,
        val indentLevel: Int = 0
    ) : ReleaseNoteBlock
    data class Paragraph(val spans: List<ReleaseNoteSpan>) : ReleaseNoteBlock
}

/**
 * Release Notes Markdown 解析器（纯 JVM 可单测）：
 * - 自动剥离弹窗顶部已展示的顶层 `# 轻账校园 vX.Y 发布说明` 与无信息量的 `## 亮点更新` 容器标题
 * - 自动隐藏 `---` 分割线后的「安装说明 / 安装与部署说明」纯网页下载尾注（App 内更新场景无需重复显示）
 * - 解析小节标题、多级列表项以及 `**加粗**`、`` `行内代码` ``、`[文字](url)`，杜绝弹窗出现裸露 Markdown 符号
 */
object ReleaseNotesParser {

    private val HEADING_REGEX = Regex("^(#{1,6})\\s+(.+)$")
    private val BULLET_REGEX = Regex("^(\\s*)(?:[-*•]|\\d+[.)])\\s+(.+)$")
    private val HORIZONTAL_RULE_REGEX = Regex("^\\s*[-*_]{3,}\\s*$")
    private val LINK_REGEX = Regex("\\[([^\\]]+)]\\(([^)]+)\\)")
    private val INLINE_TOKEN_REGEX = Regex("(\\*\\*([^*]+)\\*\\*|`([^`]+)`)")
    private val WRAPPER_HEADINGS = setOf("亮点更新", "更新内容", "更新日志", "changelog", "what's new")
    private val FOOTER_SECTION_MARKERS = listOf("安装说明", "安装与部署说明", "部署说明", "下载说明")

    fun parse(rawMarkdown: String): List<ReleaseNoteBlock> {
        val normalized = rawMarkdown.replace("\r\n", "\n").replace('\r', '\n').trim()
        if (normalized.isEmpty()) return emptyList()

        val rawLines = normalized.lines()
        val blocks = parseLines(rawLines, stopAtFooter = true)
        if (blocks.isNotEmpty()) return blocks
        // 若整篇只有安装说明之类的内容，则退回不截断解析，避免空白
        return parseLines(rawLines, stopAtFooter = false)
    }

    private fun parseLines(
        lines: List<String>,
        stopAtFooter: Boolean
    ): List<ReleaseNoteBlock> {
        val result = mutableListOf<ReleaseNoteBlock>()
        val paragraphBuffer = mutableListOf<String>()

        fun flushParagraph() {
            if (paragraphBuffer.isEmpty()) return
            val joined = paragraphBuffer.joinToString(" ").trim()
            paragraphBuffer.clear()
            if (joined.isNotEmpty()) {
                val spans = parseInlineSpans(joined)
                if (spans.isNotEmpty()) {
                    result.add(ReleaseNoteBlock.Paragraph(spans))
                }
            }
        }

        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) {
                flushParagraph()
                continue
            }

            // 分隔线（通常后面紧跟「安装与部署说明」纯网页下载尾注）
            if (HORIZONTAL_RULE_REGEX.matches(trimmed)) {
                flushParagraph()
                if (stopAtFooter && result.isNotEmpty()) {
                    break
                }
                continue
            }

            // 标题行
            val headingMatch = HEADING_REGEX.matchEntire(trimmed)
            if (headingMatch != null) {
                flushParagraph()
                val level = headingMatch.groupValues[1].length
                val cleanTitle = stripInlineMarkup(headingMatch.groupValues[2]).trim()
                if (cleanTitle.isEmpty()) continue

                if (stopAtFooter && FOOTER_SECTION_MARKERS.any { cleanTitle.contains(it) }) {
                    break
                }
                // 弹窗顶部已经醒目展示了版本号与标题，跳过重复一级标题和“亮点更新”泛标题
                if (level == 1 && (cleanTitle.contains("发布说明") || cleanTitle.contains("轻账校园"))) {
                    continue
                }
                if (level == 2 && cleanTitle.lowercase() in WRAPPER_HEADINGS) {
                    continue
                }
                result.add(ReleaseNoteBlock.SectionHeading(cleanTitle))
                continue
            }

            // 列表项（兼容空格缩进二级条目与 Atom 转换后的 `• `）
            val bulletMatch = BULLET_REGEX.matchEntire(rawLine)
            if (bulletMatch != null) {
                flushParagraph()
                val leadingSpaces = bulletMatch.groupValues[1].replace("\t", "  ").length
                val indentLevel = if (leadingSpaces >= 2) 1 else 0
                val body = bulletMatch.groupValues[2].trim()
                val spans = parseInlineSpans(body)
                if (spans.isNotEmpty()) {
                    result.add(ReleaseNoteBlock.BulletItem(spans = spans, indentLevel = indentLevel))
                }
                continue
            }

            // 兼容国内镜像 releases.atom HTML 去标签后的独立小节行（如 “1. Android 平板适配”）
            if (stopAtFooter && FOOTER_SECTION_MARKERS.any { trimmed == it }) {
                flushParagraph()
                break
            }

            // 跳过引用前缀 `> `
            val cleanLine = trimmed.removePrefix(">").trim()
            if (cleanLine.isNotEmpty()) {
                paragraphBuffer.add(cleanLine)
            }
        }

        flushParagraph()
        return result
    }

    internal fun parseInlineSpans(rawText: String): List<ReleaseNoteSpan> {
        val linkExpanded = LINK_REGEX.replace(rawText) { match -> match.groupValues[1] }
        val spans = mutableListOf<ReleaseNoteSpan>()
        var cursor = 0

        for (match in INLINE_TOKEN_REGEX.findAll(linkExpanded)) {
            val start = match.range.first
            if (start > cursor) {
                val plain = cleanupResidualMarkup(linkExpanded.substring(cursor, start))
                if (plain.isNotEmpty()) {
                    spans.add(ReleaseNoteSpan(plain, ReleaseNoteSpanStyle.PLAIN))
                }
            }
            val boldContent = match.groupValues[2]
            val codeContent = match.groupValues[3]
            when {
                boldContent.isNotEmpty() -> {
                    val cleaned = cleanupResidualMarkup(boldContent)
                    if (cleaned.isNotEmpty()) {
                        spans.add(ReleaseNoteSpan(cleaned, ReleaseNoteSpanStyle.BOLD))
                    }
                }
                codeContent.isNotEmpty() -> {
                    spans.add(ReleaseNoteSpan(codeContent, ReleaseNoteSpanStyle.CODE))
                }
            }
            cursor = match.range.last + 1
        }

        if (cursor < linkExpanded.length) {
            val tail = cleanupResidualMarkup(linkExpanded.substring(cursor))
            if (tail.isNotEmpty()) {
                spans.add(ReleaseNoteSpan(tail, ReleaseNoteSpanStyle.PLAIN))
            }
        }

        return spans
    }

    private fun stripInlineMarkup(raw: String): String {
        val noLinks = LINK_REGEX.replace(raw) { it.groupValues[1] }
        return cleanupResidualMarkup(
            noLinks.replace("**", "").replace("`", "")
        )
    }

    private fun cleanupResidualMarkup(text: String): String {
        return text
            .replace("**", "")
            .replace("__", "")
            .replace("~~", "")
    }
}
