package com.suijian.notes.data.backup

import com.suijian.notes.domain.NoteDetail
import java.io.OutputStream

/** Exports a single note as UTF-8 Markdown with safe, human-readable filenames. */
object SingleNoteExporter {

    fun buildMarkdown(detail: NoteDetail, exportedAt: Long = System.currentTimeMillis()): String {
        val sb = StringBuilder()
        val title = detail.note.title.trim()
        sb.append("# ").append(title.ifEmpty { "无标题" }).append("\n\n")
        if (detail.note.body.isNotBlank()) {
            sb.append(detail.note.body.trimEnd()).append("\n\n")
        }
        sb.append("---\n")
        sb.append("导出时间（UTC）：").append(java.time.Instant.ofEpochMilli(exportedAt)).append('\n')
        sb.append("创建时间（UTC）：").append(java.time.Instant.ofEpochMilli(detail.note.createdAt)).append('\n')
        sb.append("最后编辑（UTC）：").append(java.time.Instant.ofEpochMilli(detail.note.updatedAt)).append('\n')
        detail.note.folderName?.let { sb.append("文件夹：").append(it.trim()).append('\n') }
        if (detail.tags.isNotEmpty()) {
            sb.append("标签：").append(detail.tags.joinToString("、") { it.name }).append('\n')
        }
        if (detail.attachments.isNotEmpty()) {
            sb.append("附件数量：").append(detail.attachments.size).append('\n')
            sb.append("说明：图片附件不包含在单篇 Markdown 中；请使用整库备份保留图片。\n")
        }
        return sb.toString()
    }

    fun write(detail: NoteDetail, output: OutputStream, exportedAt: Long = System.currentTimeMillis()) {
        output.use { it.write(buildMarkdown(detail, exportedAt).toByteArray(Charsets.UTF_8)) }
    }

    /** Produces a safe, readable file name: no path separators, reserved names or control chars. */
    fun fileNameFor(title: String, now: Long = System.currentTimeMillis()): String {
        val cleaned = sanitize(title.trim().ifEmpty { "无标题" })
        val stamp = java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
            .withZone(java.time.ZoneId.systemDefault())
            .format(java.time.Instant.ofEpochMilli(now))
        return "$cleaned-$stamp.md"
    }

    fun sanitize(raw: String): String {
        val cleaned = raw
            .replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trimEnd('.')
            .take(60)
        val reserved = setOf(
            "CON", "PRN", "AUX", "NUL",
            "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
            "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9",
        )
        val safe = if (cleaned.uppercase() in reserved || cleaned.isEmpty()) "笔记" else cleaned
        return safe
    }
}
