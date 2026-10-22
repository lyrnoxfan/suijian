package com.suijian.notes.data

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import com.suijian.notes.data.db.AttachmentEntity
import com.suijian.notes.data.db.AttachmentDao
import com.suijian.notes.domain.Attachment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID

/**
 * Owns the app-private attachment directory. Only images the user explicitly picks are copied here.
 * Nothing is read from or written to shared storage without a user-driven SAF/Photo Picker action.
 */
class AttachmentStore(
    private val context: Context,
    private val dao: AttachmentDao,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val directory: File
        get() = File(context.filesDir, "attachments").apply { mkdirs() }

    fun fileFor(fileName: String): File = File(directory, fileName)

    fun fileFor(attachment: Attachment): File = fileFor(attachment.fileName)

    /**
     * Copies [uri] into private storage and records it. Caps file size to [maxBytes]; on any
     * failure the partial file is removed and nothing is written to the database.
     */
    suspend fun importImage(
        noteId: String,
        uri: Uri,
        maxBytes: Long = MAX_IMAGE_BYTES,
        now: Long = System.currentTimeMillis(),
        displayName: String? = null,
    ): Result<Attachment> = withContext(io) {
        val input = try {
            context.contentResolver.openInputStream(uri)
        } catch (e: SecurityException) {
            null
        } catch (e: IOException) {
            null
        } ?: return@withContext Result.failure(
            IOException("无法读取所选图片，可能已被移动或访问权限已失效"),
        )

        val mime = resolveMimeType(uri, displayName)
        if (!mime.startsWith("image/")) {
            input.closeQuietly()
            return@withContext Result.failure(IOException("所选文件不是图片"))
        }
        val extension = extensionForMime(mime) ?: "img"
        val id = UUID.randomUUID().toString()
        val fileName = "$id.$extension"
        val target = File(directory, fileName)
        var size = 0L
        val digest = MessageDigest.getInstance("SHA-256")
        try {
            input.use { source ->
                FileOutputStream(target).use { sink ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val read = source.read(buffer)
                        if (read < 0) break
                        size += read
                        if (size > maxBytes) {
                            throw IOException("图片过大，单张上限为 ${maxBytes / (1024 * 1024)} MB")
                        }
                        digest.update(buffer, 0, read)
                        sink.write(buffer, 0, read)
                    }
                }
            }
            if (size == 0L) throw IOException("图片内容为空")
            val hash = digest.digest().toHex()
            val entity = AttachmentEntity(
                id = id,
                noteId = noteId,
                fileName = fileName,
                mimeType = mime,
                sizeBytes = size,
                sha256 = hash,
                createdAt = now,
            )
            dao.insert(entity)
            Result.success(entity.toDomain())
        } catch (e: CancellationException) {
            target.delete()
            throw e
        } catch (e: Exception) {
            target.delete()
            Result.failure(if (e is IOException) e else IOException("保存图片失败", e))
        }
    }

    suspend fun getForNote(noteId: String): List<Attachment> = withContext(io) {
        dao.getForNote(noteId).map { it.toDomain() }
    }

    suspend fun deleteAttachment(id: String) = withContext(io) {
        val entity = dao.getById(id) ?: return@withContext
        dao.delete(id)
        // Remove the file only when no other attachment row still points at it.
        if (dao.getAll().none { it.fileName == entity.fileName }) {
            fileFor(entity.fileName).delete()
        }
    }

    /** Removes files with no attachment row. Never called implicitly on user data. */
    suspend fun cleanupOrphanFiles() = withContext(io) {
        val referenced = dao.getAll().map { it.fileName }.toSet()
        directory.listFiles()?.forEach { file ->
            if (file.isFile && file.name !in referenced) file.delete()
        }
    }

    /**
     * Deletes only the files that belonged to [fileNames] and are no longer referenced.
     * Narrower than [cleanupOrphanFiles], so a concurrent import cannot lose its fresh file.
     */
    suspend fun deleteFilesIfUnreferenced(fileNames: Collection<String>) = withContext(io) {
        val referenced = dao.getAll().map { it.fileName }.toSet()
        fileNames.distinct().forEach { name ->
            if (name !in referenced) fileFor(name).delete()
        }
    }

    suspend fun getAttachment(id: String): Attachment? = withContext(io) {
        dao.getById(id)?.toDomain()
    }

    /** Copies arbitrary readable content (e.g. CSV/JSON for import) up to a limit. */
    suspend fun readAllBytes(input: InputStream, maxBytes: Long): ByteArray = withContext(io) {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        input.use { stream ->
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                total += read
                if (total > maxBytes) throw IOException("文件过大")
                out.write(buffer, 0, read)
            }
        }
        out.toByteArray()
    }

    private fun resolveMimeType(uri: Uri, displayName: String?): String {
        val fromResolver = try {
            context.contentResolver.getType(uri)
        } catch (e: Exception) {
            null
        }
        if (!fromResolver.isNullOrBlank() && fromResolver != "application/octet-stream") {
            return fromResolver
        }
        // Many providers report only application/octet-stream; fall back to the extension.
        val name = displayName ?: uri.lastPathSegment.orEmpty()
        val ext = name.substringAfterLast('.', "").lowercase()
        val fromExtension = IMAGE_MIME_BY_EXTENSION[ext]
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
        if (!fromExtension.isNullOrBlank()) return fromExtension
        return fromResolver ?: "application/octet-stream"
    }

    companion object {
        const val MAX_IMAGE_BYTES = 25L * 1024 * 1024

        private val IMAGE_MIME_BY_EXTENSION = mapOf(
            "jpg" to "image/jpeg",
            "jpeg" to "image/jpeg",
            "png" to "image/png",
            "webp" to "image/webp",
            "gif" to "image/gif",
            "bmp" to "image/bmp",
            "heic" to "image/heic",
            "heif" to "image/heif",
        )

        fun sha256(input: InputStream): String {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            input.use { stream ->
                while (true) {
                    val read = stream.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().toHex()
        }

        fun sha256(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).toHex()

        fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

        fun extensionForMime(mime: String): String? = when (mime.lowercase()) {
            "image/jpeg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/gif" -> "gif"
            "image/bmp" -> "bmp"
            "image/heic", "image/heif" -> "heic"
            else -> null
        }

        /** Attachment markdown reference inserted into note bodies. */
        fun markdownFor(attachment: Attachment): String =
            "![图片](attachment:${attachment.id})"
    }
}

private fun InputStream.closeQuietly() {
    try {
        close()
    } catch (_: IOException) {
        // Ignore cleanup failures.
    }
}
