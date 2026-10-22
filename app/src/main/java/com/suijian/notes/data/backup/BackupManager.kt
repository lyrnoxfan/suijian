package com.suijian.notes.data.backup

import com.suijian.notes.data.AttachmentStore
import com.suijian.notes.data.AttachmentStore.Companion.toHex
import com.suijian.notes.data.db.AppDatabase
import com.suijian.notes.data.db.AttachmentEntity
import com.suijian.notes.data.db.FolderEntity
import com.suijian.notes.data.db.NoteEntity
import com.suijian.notes.data.db.NoteTagCrossRef
import com.suijian.notes.data.db.TagEntity
import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Creates and restores versioned ZIP backups. No network access is involved; the caller supplies
 * an OutputStream/InputStream from a user-selected SAF document.
 */
class BackupManager(
    private val db: AppDatabase,
    private val attachmentStore: AttachmentStore,
    private val appVersion: String = "",
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    // ---------------------------------------------------------------- Export

    suspend fun exportTo(output: OutputStream) = withContext(io) {
        val folders = db.folderDao().getAll()
        val tags = db.tagDao().getAll()
        val notes = db.noteDao().getAllIncludingDeleted()
        val attachments = db.attachmentDao().getAll()
        val links = db.tagDao().getAllLinks()

        val attachmentEntries = mutableListOf<Pair<BackupAttachment, File>>()
        attachments.forEach { entity ->
            val source = attachmentStore.fileFor(entity.fileName)
            if (!source.isFile) {
                throw BackupException("附件文件缺失，无法创建完整备份：${entity.fileName}")
            }
            attachmentEntries += BackupAttachment(
                id = entity.id,
                noteId = entity.noteId,
                path = "$ATTACHMENT_PREFIX${entity.fileName}",
                mimeType = entity.mimeType,
                sizeBytes = entity.sizeBytes,
                sha256 = entity.sha256,
                createdAt = entity.createdAt,
            ) to source
        }

        val data = BackupData(
            folders = folders.map { BackupFolder(it.id, it.name, it.createdAt, it.sortOrder) },
            tags = tags.map { BackupTag(it.id, it.name, it.createdAt) },
            notes = notes.map {
                BackupNote(
                    id = it.id,
                    title = it.title,
                    body = it.body,
                    createdAt = it.createdAt,
                    updatedAt = it.updatedAt,
                    folderId = it.folderId,
                    originalFolderId = it.originalFolderId,
                    pinned = it.pinned,
                    archived = it.archived,
                    deletedAt = it.deletedAt,
                )
            },
            noteTags = links.map { BackupNoteTag(it.noteId, it.tagId) },
            attachments = attachmentEntries.map { it.first },
        )

        val dataBytes = json.encodeToString(BackupData.serializer(), data).toByteArray(Charsets.UTF_8)
        val manifest = BackupManifest(
            formatVersion = BACKUP_FORMAT_VERSION,
            appVersion = appVersion,
            exportedAtEpochMillis = System.currentTimeMillis(),
            counts = BackupCounts(
                notes = data.notes.size,
                folders = data.folders.size,
                tags = data.tags.size,
                attachments = data.attachments.size,
            ),
            dataSha256 = sha256(dataBytes),
            attachments = data.attachments.map {
                BackupAttachmentEntry(it.path, it.mimeType, it.sizeBytes, it.sha256)
            },
        )
        val manifestBytes = json.encodeToString(BackupManifest.serializer(), manifest).toByteArray(Charsets.UTF_8)

        ZipOutputStream(output.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(MANIFEST_ENTRY))
            zip.write(manifestBytes)
            zip.closeEntry()

            zip.putNextEntry(ZipEntry(DATA_ENTRY))
            zip.write(dataBytes)
            zip.closeEntry()

            attachmentEntries.forEach { (meta, file) ->
                zip.putNextEntry(ZipEntry(meta.path))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    // ------------------------------------------------------------ Inspection

    /**
     * Fully parses and validates a backup without touching the database. The returned parsed
     * payload can be applied later; it contains attachment bytes verified against SHA-256.
     */
    suspend fun inspect(input: InputStream): ParsedBackup = withContext(io) {
        parse(input).parsed ?: throw BackupException("备份没有可导入的内容")
    }

    /** Validates then atomically imports. The whole database change is one transaction. */
    suspend fun import(
        input: InputStream,
        mode: ImportMode,
    ): ImportSummary = withContext(io) {
        val parsed = parse(input).parsed
            ?: throw BackupException("备份没有可导入的内容")
        applyParsed(parsed, mode)
    }

    /** Convenience for import-preflight UIs: parse once, preview counts against local data. */
    suspend fun readForPreview(input: InputStream): ParseResult = withContext(io) {
        parse(input)
    }

    data class ParseResult(val parsed: ParsedBackup?, val preview: BackupPreview)

    private suspend fun parse(input: InputStream): ParseResult {
        var totalUncompressed = 0L
        var entryCount = 0
        val entries = linkedMapOf<String, ByteArray>()

        try {
            ZipInputStream(input.buffered()).use { zip ->
                var entry: ZipEntry? = zip.nextEntry
                while (entry != null) {
                    entryCount++
                    if (entryCount > ZipSafety.MAX_ENTRIES) throw BackupException("备份包含过多文件，已拒绝导入")
                    val name = entry.name
                    ZipSafety.requireSafeEntryName(name)
                    if (entry.isDirectory) {
                        zip.closeEntry()
                        entry = zip.nextEntry
                        continue
                    }
                    if (entries.containsKey(name)) throw BackupException("备份包含重复文件路径：$name")
                    val bytes = readEntry(zip, name)
                    totalUncompressed += bytes.size
                    if (totalUncompressed > ZipSafety.MAX_TOTAL_BYTES) {
                        throw BackupException("备份解压后体积过大，已拒绝导入")
                    }
                    if (bytes.size > MAX_JOB_BYTES) {
                        throw BackupException("备份内文件过大，已拒绝导入")
                    }
                    entries[name] = bytes
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        } catch (e: ZipException) {
            throw BackupException("无法读取备份文件，文件可能已损坏或不是有效的 ZIP", e)
        } catch (e: SecurityException) {
            throw BackupException("无法读取备份文件：访问权限已失效", e)
        } catch (e: IOException) {
            throw BackupException("读取备份时出错，文件可能不完整", e)
        }

        val manifestBytes = entries[MANIFEST_ENTRY]
            ?: throw BackupException("备份缺少 manifest.json，可能不是随笺备份")
        val dataBytes = entries[DATA_ENTRY]
            ?: throw BackupException("备份缺少 data.json，数据不完整")

        val manifest = decode<BackupManifest>(manifestBytes, "manifest.json")
        if (manifest.format != "suijian-backup") {
            throw BackupException("不是随笺备份文件")
        }
        if (manifest.formatVersion <= 0) throw BackupException("备份格式版本无效")
        if (manifest.formatVersion > BACKUP_FORMAT_VERSION) {
            throw BackupException(
                "此备份由更新版本的应用创建（格式 v${manifest.formatVersion}）。请先升级随笺后再导入；当前不会改动任何本地数据。",
            )
        }
        if (manifest.formatVersion < BACKUP_FORMAT_VERSION) {
            // Only v1 exists so far. A future migration must be added here explicitly, never assumed.
            throw BackupException("不支持的旧备份格式 v${manifest.formatVersion}")
        }

        val actualDataHash = sha256(dataBytes)
        if (!actualDataHash.equals(manifest.dataSha256, ignoreCase = true)) {
            throw BackupException("备份校验失败（数据校验和不匹配），文件可能损坏")
        }

        val data = decode<BackupData>(dataBytes, "data.json")
        if (data.formatVersion > BACKUP_FORMAT_VERSION) {
            throw BackupException("备份数据版本过新，无法安全导入")
        }
        if (data.formatVersion != BACKUP_FORMAT_VERSION) {
            throw BackupException("不支持的备份数据版本 v${data.formatVersion}")
        }
        validateData(data)
        val declared = manifest.counts
        if (declared.notes != data.notes.size ||
            declared.folders != data.folders.size ||
            declared.tags != data.tags.size ||
            declared.attachments != data.attachments.size
        ) {
            throw BackupException("备份 manifest 记录的数量与数据不一致，已拒绝导入")
        }

        // Every manifest attachment must exist inside the ZIP and match its hash.
        val zipAttachments = mutableMapOf<String, ByteArray>()
        val declaredPaths = manifest.attachments.map { it.path }.toSet()
        data.attachments.forEach { attachment ->
            if (attachment.path !in declaredPaths) {
                throw BackupException("备份 manifest 与数据不一致（缺少附件声明）")
            }
            ZipSafety.requireSafeEntryName(attachment.path)
            if (!attachment.path.startsWith(ATTACHMENT_PREFIX)) {
                throw BackupException("附件路径不在 attachments/ 目录中")
            }
            val bytes = entries[attachment.path]
                ?: throw BackupException("备份缺少附件文件：${attachment.path.substringAfterLast('/')}")
            if (bytes.size.toLong() != attachment.sizeBytes) {
                throw BackupException("附件大小校验失败：${attachment.path.substringAfterLast('/')}")
            }
            val hash = sha256(bytes)
            if (!hash.equals(attachment.sha256, ignoreCase = true)) {
                throw BackupException("附件校验失败（SHA-256 不匹配）：${attachment.path.substringAfterLast('/')}")
            }
            zipAttachments[attachment.path] = bytes
        }

        val noteIds = data.notes.map { it.id }.toSet()
        val folderIds = data.folders.map { it.id }.toSet()
        val tagIds = data.tags.map { it.id }.toSet()
        data.noteTags.forEach { link ->
            if (link.noteId !in noteIds || link.tagId !in tagIds) {
                throw BackupException("标签关联引用了不存在的记录")
            }
        }
        data.attachments.forEach { attachment ->
            if (attachment.noteId !in noteIds) {
                throw BackupException("附件引用了不存在的笔记")
            }
        }
        data.notes.forEach { note ->
            if (note.folderId != null && note.folderId !in folderIds) {
                throw BackupException("笔记引用了不存在的文件夹")
            }
        }

        val localNoteIds = db.noteDao().getAllIncludingDeleted().map { it.id }.toSet()
        val localFolderIds = db.folderDao().getAll().map { it.id }.toSet()
        val localTagIds = db.tagDao().getAll().map { it.id }.toSet()
        val preview = BackupPreview(
            formatVersion = manifest.formatVersion,
            exportedAtEpochMillis = manifest.exportedAtEpochMillis,
            appVersion = manifest.appVersion,
            noteCount = data.notes.size,
            folderCount = data.folders.size,
            tagCount = data.tags.size,
            attachmentCount = data.attachments.size,
            duplicateNoteCount = data.notes.count { it.id in localNoteIds },
            duplicateFolderCount = data.folders.count { it.id in localFolderIds },
            duplicateTagCount = data.tags.count { it.id in localTagIds },
            totalBytes = entries.values.sumOf { it.size.toLong() },
        )

        return ParseResult(
            parsed = ParsedBackup(manifest, data, zipAttachments),
            preview = preview,
        )
    }

    private fun readEntry(zip: ZipInputStream, name: String): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        val limit = if (name == DATA_ENTRY) ZipSafety.MAX_JSON_BYTES else MAX_JOB_BYTES
        var total = 0L
        while (true) {
            val read = zip.read(buffer)
            if (read < 0) break
            total += read
            if (total > limit) throw BackupException("备份内文件过大，已拒绝导入")
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun validateData(data: BackupData) {
        if (data.notes.size > ZipSafety.MAX_NOTES) throw BackupException("备份包含的笔记过多")
        if (data.folders.size > ZipSafety.MAX_NOTES || data.tags.size > ZipSafety.MAX_NOTES) {
            throw BackupException("备份包含的文件夹或标签过多")
        }
        val ids = mutableSetOf<String>()
        (data.notes.map { it.id } + data.folders.map { it.id } + data.tags.map { it.id } + data.attachments.map { it.id })
            .forEach { id ->
                if (id.isBlank() || id.length > 128) throw BackupException("备份包含无效的标识符")
                if (!ids.add(id)) throw BackupException("备份包含重复的标识符")
            }
        if (data.folders.map { it.name.lowercase() }.toSet().size != data.folders.size) {
            throw BackupException("备份包含重名文件夹")
        }
        if (data.tags.map { it.name.lowercase() }.toSet().size != data.tags.size) {
            throw BackupException("备份包含重名标签")
        }
        data.notes.forEach { note ->
            if (note.title.length > 10_000) throw BackupException("备份中的标题超出长度限制")
            if (note.body.length > 10_000_000) throw BackupException("备份中的正文超出长度限制")
        }
    }

    private suspend fun applyParsed(parsed: ParsedBackup, mode: ImportMode): ImportSummary {
        val data = parsed.data
        var addedNotes = 0
        var skippedNotes = 0
        var copiedNotes = 0
        var addedFolders = 0
        var addedTags = 0
        var addedAttachments = 0
        val writtenFiles = mutableListOf<File>()

        try {
            db.withTransaction {
                val existingNotes = db.noteDao().getAllIncludingDeleted().map { it.id }.toSet()
                val existingFolders = db.folderDao().getAll().associateBy { it.id }.toMutableMap()
                val existingTags = db.tagDao().getAll().associateBy { it.id }.toMutableMap()

                // Folder ID mapping: existing folder with the same ID wins.
                val folderIdMap = mutableMapOf<String, String?>()
                data.folders.forEach { folder ->
                    if (folder.id in existingFolders) {
                        folderIdMap[folder.id] = folder.id
                    } else {
                        // A different ID can still collide by name; reuse the existing folder.
                        val byName = db.folderDao().findByName(folder.name)
                        if (byName != null) {
                            folderIdMap[folder.id] = byName.id
                        } else {
                            db.folderDao().insert(
                                FolderEntity(folder.id, folder.name, folder.createdAt, folder.sortOrder),
                            )
                            folderIdMap[folder.id] = folder.id
                            addedFolders++
                        }
                    }
                }

                val tagIdMap = mutableMapOf<String, String?>()
                data.tags.forEach { tag ->
                    if (tag.id in existingTags) {
                        tagIdMap[tag.id] = tag.id
                    } else {
                        // Name collisions with a different ID are merged into the existing tag.
                        val byName = db.tagDao().findByName(tag.name)
                        if (byName != null) {
                            tagIdMap[tag.id] = byName.id
                        } else {
                            db.tagDao().insert(TagEntity(tag.id, tag.name, tag.createdAt))
                            tagIdMap[tag.id] = tag.id
                            addedTags++
                        }
                    }
                }

                val noteIdMap = mutableMapOf<String, String?>()
                data.notes.forEach { note ->
                    val existsById = note.id in existingNotes
                    if (existsById && mode == ImportMode.SKIP_DUPLICATES) {
                        skippedNotes++
                        noteIdMap[note.id] = null
                        return@forEach
                    }
                    val newId = if (existsById && mode == ImportMode.IMPORT_AS_COPY) {
                        UUID.randomUUID().toString()
                    } else {
                        note.id
                    }
                    if (existsById) copiedNotes++ else addedNotes++
                    val folderId = note.folderId?.let { folderIdMap[it] }
                    val originalFolderId = note.originalFolderId?.let { folderIdMap[it] }
                    db.noteDao().insert(
                        NoteEntity(
                            id = newId,
                            title = note.title,
                            body = note.body,
                            createdAt = note.createdAt,
                            updatedAt = note.updatedAt,
                            folderId = folderId,
                            originalFolderId = originalFolderId,
                            pinned = if (existsById) false else note.pinned,
                            archived = if (existsById) false else note.archived,
                            deletedAt = if (existsById) null else note.deletedAt,
                        ),
                    )
                    noteIdMap[note.id] = newId
                }

                data.noteTags.forEach { link ->
                    val noteId = noteIdMap[link.noteId] ?: return@forEach
                    val tagId = tagIdMap[link.tagId] ?: return@forEach
                    db.tagDao().link(NoteTagCrossRef(noteId, tagId))
                }

                data.attachments.forEach { attachment ->
                    val newNoteId = noteIdMap[attachment.noteId]
                    if (newNoteId == null) {
                        // Note was skipped; its attachment is intentionally not imported.
                        return@forEach
                    }
                    val bytes = parsed.attachmentBytes[attachment.path]
                        ?: throw BackupException("内部错误：附件数据缺失")
                    val fileName = "${UUID.randomUUID()}.${attachment.path.substringAfterLast('.', "img")}"
                    val target = attachmentStore.fileFor(fileName)
                    target.parentFile?.mkdirs()
                    FileOutputStream(target).use { it.write(bytes) }
                    writtenFiles += target
                    db.attachmentDao().insert(
                        AttachmentEntity(
                            id = UUID.randomUUID().toString(),
                            noteId = newNoteId,
                            fileName = fileName,
                            mimeType = attachment.mimeType,
                            sizeBytes = attachment.sizeBytes,
                            sha256 = attachment.sha256,
                            createdAt = attachment.createdAt,
                        ),
                    )
                    addedAttachments++
                }
            }
        } catch (e: CancellationException) {
            // Transaction rolled back; still remove copied files, then propagate cancellation.
            writtenFiles.forEach { it.delete() }
            throw e
        } catch (e: Exception) {
            // Transaction already rolled back; remove files we copied so no half-import remains.
            writtenFiles.forEach { it.delete() }
            throw when (e) {
                is BackupException -> e
                else -> BackupException("导入失败，数据库未做任何修改", e)
            }
        }

        return ImportSummary(
            addedNotes = addedNotes,
            skippedNotes = skippedNotes,
            copiedNotes = copiedNotes,
            addedFolders = addedFolders,
            addedTags = addedTags,
            addedAttachments = addedAttachments,
        )
    }

    private inline fun <reified T> decode(bytes: ByteArray, label: String): T {
        return try {
            json.decodeFromString<T>(bytes.toString(Charsets.UTF_8))
        } catch (e: SerializationException) {
            throw BackupException("备份中的 $label 格式错误，已拒绝导入", e)
        } catch (e: IllegalArgumentException) {
            throw BackupException("备份中的 $label 无法解析，已拒绝导入", e)
        }
    }

    data class ParsedBackup(
        val manifest: BackupManifest,
        val data: BackupData,
        val attachmentBytes: Map<String, ByteArray>,
    ) {
        fun toPreview(
            existingNoteIds: Set<String>,
            existingFolderIds: Set<String>,
            existingTagIds: Set<String>,
            totalBytes: Long,
        ) = BackupPreview(
            formatVersion = manifest.formatVersion,
            exportedAtEpochMillis = manifest.exportedAtEpochMillis,
            appVersion = manifest.appVersion,
            noteCount = data.notes.size,
            folderCount = data.folders.size,
            tagCount = data.tags.size,
            attachmentCount = data.attachments.size,
            duplicateNoteCount = data.notes.count { it.id in existingNoteIds },
            duplicateFolderCount = data.folders.count { it.id in existingFolderIds },
            duplicateTagCount = data.tags.count { it.id in existingTagIds },
            totalBytes = totalBytes,
        )
    }

    companion object {
        fun sha256(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).toHex()

        fun sha256(input: InputStream): String =
            MessageDigest.getInstance("SHA-256").digest(input.readBytes()).toHex()
    }
}

/** Largest single entry we will buffer; kept separate from the total to bound memory. */
private const val MAX_JOB_BYTES = 64L * 1024 * 1024
