package com.suijian.notes.ui.editor

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.suijian.notes.data.NoteRepository
import com.suijian.notes.data.backup.SingleNoteExporter
import com.suijian.notes.domain.Attachment
import java.io.File

/**
 * Builds share intents and export payloads. All egress is user-initiated: tapping share/export
 * or choosing a destination in the system picker. Nothing is uploaded anywhere.
 */
class ShareExporter(private val repository: NoteRepository) {

    fun shareNote(context: Context, title: String, body: String) {
        val text = buildString {
            if (title.isNotBlank()) append(title.trim()).append("\n\n")
            append(body)
        }
        if (text.isBlank()) {
            return
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title.ifBlank { "无标题笔记" })
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "分享笔记"))
    }

    fun suggestedFileName(title: String): String = SingleNoteExporter.fileNameFor(title)

    suspend fun exportContent(noteId: String): Pair<String, String>? {
        val detail = repository.getDetail(noteId) ?: return null
        val fileName = SingleNoteExporter.fileNameFor(detail.note.title)
        val content = SingleNoteExporter.buildMarkdown(detail)
        return fileName to content
    }

    fun openAttachment(context: Context, file: File, attachment: Attachment) {
        if (!file.isFile) return
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, attachment.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { context.startActivity(intent) }
    }
}
