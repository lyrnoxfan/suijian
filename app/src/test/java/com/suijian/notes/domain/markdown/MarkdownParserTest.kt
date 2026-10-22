package com.suijian.notes.domain.markdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM tests for the preview parser and link policy. No WebView exists in the app, and raw
 * HTML must always remain literal text.
 */
class MarkdownParserTest {

    @Test
    fun `headings levels one through six`() {
        val blocks = MarkdownParser.parse("# 一\n## 二\n### 三\n#### 四\n##### 五\n###### 六")
        assertEquals(6, blocks.size)
        assertEquals((1..6).toList(), blocks.map { (it as MarkdownParser.Block.Heading).level })
        assertEquals("六", (blocks.last() as MarkdownParser.Block.Heading).raw)
    }

    @Test
    fun `bold italic strike code and links`() {
        val runs = InlineParser.parse("**粗体** *斜体* ~~删除~~ `code` [链接](https://example.com)")
        assertTrue(runs.any { it.text == "粗体" && it.bold })
        assertTrue(runs.any { it.text == "斜体" && it.italic })
        assertTrue(runs.any { it.text == "删除" && it.strikethrough })
        assertTrue(runs.any { it.text == "code" && it.code })
        assertTrue(runs.any { it.text == "链接" && it.link == "https://example.com" })
    }

    @Test
    fun `bullet ordered quote code block and task list parse`() {
        val md = """
            - 项目一
            - [x] 已完成
            - [ ] 未完成

            1. 第一
            2. 第二

            > 引用文字

            ```kotlin
            val x = 1
            ```
        """.trimIndent()
        val blocks = MarkdownParser.parse(md)
        val bullet = blocks.filterIsInstance<MarkdownParser.Block.BulletList>().first()
        assertEquals(3, bullet.items.size)
        assertEquals(true, bullet.items[1].checked)
        assertEquals(false, bullet.items[2].checked)
        val ordered = blocks.filterIsInstance<MarkdownParser.Block.OrderedList>().first()
        assertEquals(1, ordered.start)
        assertEquals(listOf("第一", "第二"), ordered.items.map { it.raw })
        assertTrue(blocks.filterIsInstance<MarkdownParser.Block.Quote>().single().raw.contains("引用文字"))
        val code = blocks.filterIsInstance<MarkdownParser.Block.CodeBlock>().single()
        assertEquals("kotlin", code.language)
        assertEquals("val x = 1", code.code)
    }

    @Test
    fun `raw html and scripts stay literal text`() {
        val md = "<script>alert('xss')</script>\n\n<img src=x onerror=alert(1)>"
        val blocks = MarkdownParser.parse(md)
        val text = blocks.filterIsInstance<MarkdownParser.Block.Paragraph>().joinToString("\n") { it.raw }
        assertTrue(text.contains("<script>"))
        assertTrue(text.contains("onerror"))
        // No block or inline type represents HTML, so nothing can execute.
        assertFalse(blocks.any { it.javaClass.simpleName.contains("Html") })
        val runs = InlineParser.parse("<b>加粗?</b>")
        assertEquals("<b>加粗?</b>", runs.joinToString("") { it.text })
    }

    @Test
    fun `long titles empty content emoji and huge text do not crash`() {
        val longTitle = "标题".repeat(5_000)
        val emoji = "😀🎉🧪".repeat(500)
        val huge = ("段落 **粗体** [链接](https://e.com)\n\n".repeat(5_000)) + "x".repeat(50_000)
        listOf(longTitle, emoji, huge, "", "   ").forEach { text ->
            MarkdownParser.parse(text)
            InlineParser.parse(text)
            MarkdownParser.toPlainText(text, maxLength = 200)
        }
        assertEquals(200 + 1, MarkdownParser.toPlainText("字".repeat(500), 200).length.coerceAtMost(201))
        assertEquals("", MarkdownParser.parse("").toString().let { if (it == "[]") "" else "unexpected" })
    }

    @Test
    fun `plain text projection strips markdown syntax`() {
        val plain = MarkdownParser.toPlainText("# 标题\n\n**加粗** 和 [链接](https://e.com) ![图](attachment:x)")
        assertTrue(plain.contains("标题"))
        assertTrue(plain.contains("加粗"))
        assertTrue(plain.contains("链接"))
        assertFalse(plain.contains("**"))
        assertFalse(plain.contains("https://"))
    }

    @Test
    fun `unclosed markup degrades to literal text`() {
        val runs = InlineParser.parse("**未闭合 *斜体 `代码")
        assertEquals("**未闭合 *斜体 `代码", runs.joinToString("") { it.text })
    }
}
