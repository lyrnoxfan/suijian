package com.suijian.notes.domain.markdown

/**
 * Inline Markdown parser producing a flat list of styled runs.
 *
 * Raw HTML is never converted to markup; it remains literal text. Link targets are returned as
 * strings for [com.suijian.notes.util.LinkPolicy] to validate at click time.
 */
object InlineParser {

    data class Run(
        val text: String,
        val bold: Boolean = false,
        val italic: Boolean = false,
        val strikethrough: Boolean = false,
        val code: Boolean = false,
        /** Non-null when this run is part of a link label. */
        val link: String? = null,
    )

    fun parse(source: String): List<Run> {
        if (source.isEmpty()) return emptyList()
        val runs = mutableListOf<Run>()
        val buffer = StringBuilder()

        fun flush(style: Style = Style()) {
            if (buffer.isNotEmpty()) {
                runs += style.toRun(buffer.toString())
                buffer.clear()
            }
        }

        var i = 0
        while (i < source.length) {
            val ch = source[i]
            when {
                ch == '\\' && i + 1 < source.length -> {
                    buffer.append(source[i + 1])
                    i += 2
                }

                ch == '`' -> {
                    val end = source.indexOf('`', startIndex = i + 1)
                    if (end > i + 1) {
                        flush()
                        runs += Run(source.substring(i + 1, end), code = true)
                        i = end + 1
                    } else {
                        buffer.append(ch)
                        i++
                    }
                }

                ch == '!' && i + 1 < source.length && source[i + 1] == '[' -> {
                    val parsed = parseLink(source, i + 1, image = true)
                    if (parsed != null) {
                        flush()
                        // Inline image syntax stays as a readable placeholder in flowing text.
                        runs += Run(parsed.label.ifEmpty { "图片" }, italic = true)
                        i = parsed.end
                    } else {
                        buffer.append(ch)
                        i++
                    }
                }

                ch == '[' -> {
                    val parsed = parseLink(source, i, image = false)
                    if (parsed != null) {
                        flush()
                        val inner = parse(parsed.label)
                        if (inner.isEmpty()) {
                            runs += Run(parsed.label, link = parsed.target)
                        } else {
                            runs += inner.map { it.copy(link = parsed.target) }
                        }
                        i = parsed.end
                    } else {
                        buffer.append(ch)
                        i++
                    }
                }

                ch == '*' && i + 1 < source.length && source[i + 1] == '*' -> {
                    val end = source.indexOf("**", startIndex = i + 2)
                    if (end > i + 2 && isFlanked(source.substring(i + 2, end))) {
                        flush()
                        runs += parse(source.substring(i + 2, end)).map { it.copy(bold = true) }
                        i = end + 2
                    } else {
                        buffer.append(ch)
                        i++
                    }
                }

                ch == '~' && i + 1 < source.length && source[i + 1] == '~' -> {
                    val end = source.indexOf("~~", startIndex = i + 2)
                    if (end > i + 2 && isFlanked(source.substring(i + 2, end))) {
                        flush()
                        runs += parse(source.substring(i + 2, end)).map { it.copy(strikethrough = true) }
                        i = end + 2
                    } else {
                        buffer.append(ch)
                        i++
                    }
                }

                ch == '*' -> {
                    val end = source.indexOf('*', startIndex = i + 1)
                    if (end > i + 1 && isFlanked(source.substring(i + 1, end)) &&
                        !source.substring(i + 1, end).contains('\n')
                    ) {
                        flush()
                        runs += parse(source.substring(i + 1, end)).map { it.copy(italic = true) }
                        i = end + 1
                    } else {
                        buffer.append(ch)
                        i++
                    }
                }

                ch == '_' -> {
                    // Only intraword-safe emphasis: both sides must not be word characters.
                    val prev = if (i > 0) source[i - 1] else ' '
                    val end = source.indexOf('_', startIndex = i + 1)
                    val next = if (end + 1 < source.length) source[end + 1] else ' '
                    if (end > i + 1 && !prev.isLetterOrDigit() && !next.isLetterOrDigit() &&
                        isFlanked(source.substring(i + 1, end))
                    ) {
                        flush()
                        runs += parse(source.substring(i + 1, end)).map { it.copy(italic = true) }
                        i = end + 1
                    } else {
                        buffer.append(ch)
                        i++
                    }
                }

                else -> {
                    buffer.append(ch)
                    i++
                }
            }
        }
        flush()
        return runs
    }

    private data class Style(
        val bold: Boolean = false,
        val italic: Boolean = false,
        val strikethrough: Boolean = false,
        val code: Boolean = false,
    ) {
        fun toRun(text: String) = Run(text, bold = bold, italic = italic, strikethrough = strikethrough, code = code)
    }

    private data class ParsedLink(val label: String, val target: String, val end: Int)

    private fun parseLink(source: String, bracketIndex: Int, image: Boolean): ParsedLink? {
        if (source.getOrNull(bracketIndex) != '[') return null
        val closeBracket = findClosing(source, bracketIndex, '[', ']') ?: return null
        if (source.getOrNull(closeBracket + 1) != '(') return null
        val closeParen = findClosing(source, closeBracket + 1, '(', ')') ?: return null
        val label = source.substring(bracketIndex + 1, closeBracket)
        val rawTarget = source.substring(closeBracket + 2, closeParen).trim()
        if (rawTarget.isEmpty() || label.contains('\n')) return null
        // Strip an optional title: [text](url "title")
        val target = if (rawTarget.startsWith("<") && rawTarget.contains(">")) {
            rawTarget.substringAfter('<').substringBefore('>')
        } else {
            rawTarget.substringBefore(' ').trim()
        }
        return ParsedLink(label = label, target = target, end = closeParen + 1)
    }

    /** Markdown emphasis requires non-whitespace at both ends of the delimited content. */
    private fun isFlanked(content: String): Boolean =
        content.isNotEmpty() && !content.first().isWhitespace() && !content.last().isWhitespace()

    private fun findClosing(source: String, start: Int, open: Char, close: Char): Int? {
        var depth = 0
        var i = start
        while (i < source.length) {
            when (source[i]) {
                '\\' -> i++ // skip escaped char
                open -> depth++
                close -> {
                    depth--
                    if (depth == 0) return i
                }
            }
            i++
        }
        return null
    }
}
