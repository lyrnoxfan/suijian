package com.suijian.notes.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Migration coverage built from the checked-in exported schemas.
 *
 * v1 is created exactly as the exported schema describes, seeded with real rows, then opened with
 * the production Room builder plus all migrations. Room's own schema validation runs on open, so a
 * mismatch fails the test rather than damaging data at runtime.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MigrationTest {

    private val dbName = "migration-test.db"
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        context.deleteDatabase(dbName)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(dbName)
    }

    @Test
    fun `migrate 1 to 2 preserves notes folders tags and attachment references`() {
        createVersionOneDatabase()

        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()

        runBlocking {
            val note = db.noteDao().getById("n1")
            assertNotNull("笔记在升级后必须保留", note)
            assertEquals("周报", note!!.title)
            assertEquals("本周完成导入导出", note.body)
            assertEquals("f1", note.folderId)
            assertTrue(note.pinned)
            assertEquals(100, note.createdAt)

            val folder = db.folderDao().getById("f1")
            assertNotNull(folder)
            assertEquals("工作", folder!!.name)

            assertEquals(listOf("总结"), db.tagDao().getTagsForNote("n1").map { it.name })

            val attachments = db.attachmentDao().getForNote("n1")
            assertEquals(1, attachments.size)
            assertEquals("x.png", attachments.single().fileName)
            assertEquals("hash", attachments.single().sha256)
            assertEquals("n1", attachments.single().noteId)
        }

        // The v2 index now exists and was created without dropping data.
        context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null).use { raw ->
            raw.rawQuery("PRAGMA index_list('attachments')", null).use { cursor ->
                var found = false
                while (cursor.moveToNext()) {
                    if (cursor.getString(cursor.getColumnIndexOrThrow("name")) == "index_attachments_noteId_sha256") {
                        found = true
                    }
                }
                assertTrue("migration 1→2 must create the attachment hash index", found)
            }
            raw.rawQuery("SELECT COUNT(*) FROM notes", null).use {
                it.moveToFirst()
                assertEquals(2, it.getInt(0))
            }
        }
        db.close()
    }

    @Test
    fun `opening a v1 database with the app builder upgrades and keeps rows`() {
        createVersionOneDatabase()
        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
            .build()
        val note = runBlocking { db.noteDao().getById("legacy") }
        assertNotNull(note)
        assertEquals("升级前笔记", note!!.title)
        db.close()
    }

    @Test
    fun `schema version matches latest exported schema`() {
        val schema = readSchema(AppDatabase.VERSION)
        assertEquals(AppDatabase.VERSION, schema.getJSONObject("database").getInt("version"))
    }

    private fun createVersionOneDatabase() {
        val schema = readSchema(1)
        val db = context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null)
        val entities = schema.getJSONObject("database").getJSONArray("entities")
        for (i in 0 until entities.length()) {
            val entity = entities.getJSONObject(i)
            val table = entity.getString("tableName")
            val createSql = entity.getString("createSql").replace("\${TABLE_NAME}", table)
            db.execSQL(createSql)
            val indices = entity.optJSONArray("indices") ?: continue
            for (j in 0 until indices.length()) {
                val indexSql = indices.getJSONObject(j).getString("createSql")
                    .replace("\${TABLE_NAME}", table)
                db.execSQL(indexSql)
            }
        }
        db.execSQL("INSERT INTO folders (id, name, createdAt, sortOrder) VALUES ('f1', '工作', 100, 0)")
        db.execSQL(
            "INSERT INTO notes (id, title, body, createdAt, updatedAt, folderId, originalFolderId, pinned, archived, deletedAt) " +
                "VALUES ('n1', '周报', '本周完成导入导出', 100, 200, 'f1', NULL, 1, 0, NULL)",
        )
        db.execSQL(
            "INSERT INTO notes (id, title, body, createdAt, updatedAt, folderId, originalFolderId, pinned, archived, deletedAt) " +
                "VALUES ('legacy', '升级前笔记', '内容仍在', 1, 2, NULL, NULL, 0, 0, NULL)",
        )
        db.execSQL("INSERT INTO tags (id, name, createdAt) VALUES ('t1', '总结', 100)")
        db.execSQL("INSERT INTO note_tags (noteId, tagId) VALUES ('n1', 't1')")
        db.execSQL(
            "INSERT INTO attachments (id, noteId, fileName, mimeType, sizeBytes, sha256, createdAt) " +
                "VALUES ('a1', 'n1', 'x.png', 'image/png', 8, 'hash', 100)",
        )
        db.version = 1
        db.close()
    }

    private fun readSchema(version: Int): JSONObject {
        val path = "com.suijian.notes.data.db.AppDatabase/$version.json"
        val stream = javaClass.classLoader!!.getResourceAsStream(path)
            ?: error("缺少导出的 Room schema: $path")
        return stream.use { JSONObject(it.readBytes().toString(Charsets.UTF_8)) }
    }
}
