package com.suijian.notes.domain.markdown

/**
 * A deliberately small, non-HTML Markdown parser used for preview.
 *
 * It never interprets raw HTML: angle-bracket text stays text, and only known Markdown syntax
 * produces styled spans. Links are carried as raw strings and must be checked by [LinkPolicy]
 * before being opened.
 */
object MarkdownParser {

    sealed interface Block {
        data class Heading(val level: Int, val raw: String) : Block
        data class Paragraph(val raw: String) : Block
        data class Quote(val raw: String) : Block
        data class CodeBlock(val language: String?, val code: String) : Block
        data class BulletList(val items: List<ListItem>) : Block
        data class OrderedList(val start: Int, val items: List<ListItem>) : Block
        data object Divider : Block
        data class Image(val alt: String, val target: String) : Block
    }

    data class ListItem(
        val raw: String,
        val checked: Boolean? = null,
        val indent: Int = 0,
    )

    private val headingRegex = Regex("^(#{1,6})\\s+(.*)$")
    private val bulletRegex = Regex("^(\\s*)[-*+]\\s+(.*)$")
    private val orderedRegex = Regex("^(\\s*)(\\d{1,9})[.)]\\s+(.*)$")
    private val taskRegex = Regex("^\\[( |x|X)]\\s+(.*)$")
    private val imageOnlyRegex = Regex("^!\\[([^\\]]*)]\\(([^)]+)\\)$")
    private val dividerRegex = Regex("^\\s*([-*_])(\\s*\\1){2,}\\s*$")

    fun parse(source: String): List<Block> {
        val text = source.replace("\r\n", "\n").replace('\r', '\n')
        if (text.isBlank()) return emptyList()
        val lines = text.split('\n')
        val blocks = mutableListOf<Block>()
        var index = 0
        val paragraph = StringBuilder()

        fun flushParagraph() {
            if (paragraph.isNotEmpty()) {
                blocks += Block.Paragraph(paragraph.toString().trim())
                paragraph.clear()
            }
        }

        while (index < lines.size) {
            val line = lines[index]
            when {
                line.startsWith("```") -> {
                    flushParagraph()
                    val language = line.removePrefix("```").trim().ifEmpty { null }
                    val code = StringBuilder()
                    index++
                    while (index < lines.size && !lines[index].startsWith("```")) {
                        if (code.isNotEmpty()) code.append('\n')
                        code.append(lines[index])
                        index++
                    }
                    blocks += Block.CodeBlock(language, code.toString())
                }

                line.isBlank() -> flushParagraph()

                dividerRegex.matches(line) -> {
                    flushParagraph()
                    blocks += Block.Divider
                }

                headingRegex.matches(line) -> {
                    flushParagraph()
                    val match = headingRegex.matchEntire(line)!!
                    blocks += Block.Heading(match.groupValues[1].length, match.groupValues[2].trim())
                }

                line.trimStart().startsWith(">") -> {
                    flushParagraph()
                    val quoteLines = mutableListOf<String>()
                    while (index < lines.size && lines[index].trimStart().startsWith(">")) {
                        quoteLines += lines[index].trimStart().removePrefix(">").removePrefix(" ").trimEnd()
                        index++
                    }
                    blocks += Block.Quote(quoteLines.joinToString("\n"))
                    continue
                }

                bulletRegex.matches(line) -> {
                    flushParagraph()
                    val items = mutableListOf<ListItem>()
                    while (index < lines.size) {
                        val current = lines[index]
                        val match = bulletRegex.matchEntire(current) ?: break
                        val indent = match.groupValues[1].replace("\t", "    ").length / 2
                        val content = match.groupValues[2].trim()
                        val task = taskRegex.matchEntire(content)
                        if (task != null) {
                            items += ListItem(
                                raw = task.groupValues[2],
                                checked = task.groupValues[1].equals("x", ignoreCase = true),
                                indent = indent,
                            )
                        } else {
                            items += ListItem(raw = content, indent = indent)
                        }
                        index++
                    }
                    blocks += Block.BulletList(items)
                    continue
                }

                orderedRegex.matches(line) -> {
                    flushParagraph()
                    val items = mutableListOf<ListItem>()
                    var startNumber = 1
                    while (index < lines.size) {
                        val current = lines[index]
                        val match = orderedRegex.matchEntire(current) ?: break
                        if (items.isEmpty()) {
                            startNumber = match.groupValues[2].toIntOrNull() ?: 1
                        }
                        items += ListItem(
                            raw = match.groupValues[3].trim(),
                            indent = match.groupValues[1].length / 2,
                        )
                        index++
                    }
                    blocks += Block.OrderedList(startNumber, items)
                    continue
                }

                else -> {
                    val trimmed = line.trim()
                    val image = imageOnlyRegex.matchEntire(trimmed)
                    if (image != null) {
                        flushParagraph()
                        blocks += Block.Image(image.groupValues[1], image.groupValues[2])
                    } else {
                        if (paragraph.isNotEmpty()) paragraph.append('\n')
                        paragraph.append(line)
                    }
                }
            }
            index++
        }
        flushParagraph()
        return blocks
    }

    /** Quick plain-text projection used for previews and share sheets. */
    fun toPlainText(source: String, maxLength: Int = Int.MAX_VALUE): String {
        val text = source
            .replace(Regex("```[\\s\\S]*?```"), " ")
            .replace(Regex("!\\[([^\\]]*)]\\([^)]*\\)"), "$1")
            .replace(Regex("\\[([^\\]]*)]\\([^)]*\\)"), "$1")
            .replace(Regex("[`*_~#>]+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        return if (text.length <= maxLength) text else text.take(maxLength).trimEnd() + "…"
    }
}
