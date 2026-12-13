package com.safari.zyra.core.data.chat

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import com.safari.zyra.core.data.memory.MemoryFact

@RunWith(AndroidJUnit4::class)
class ZyraDatabaseMigrationTest {
    private var database: ZyraDatabase? = null

    @After
    fun closeDatabase() { database?.close() }

    @Test
    fun migratesVersionTwoMessagesAndCreatesMemoryTableInVersionFour() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "zyra-v2-migration-test.db"
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name)
        file.parentFile?.mkdirs()
        val old = SQLiteDatabase.openOrCreateDatabase(file, null)
        old.execSQL("CREATE TABLE chat_messages (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, role TEXT NOT NULL, text TEXT NOT NULL, imagePath TEXT, timestamp INTEGER NOT NULL)")
        old.execSQL("CREATE INDEX index_chat_messages_timestamp ON chat_messages(timestamp)")
        old.execSQL("INSERT INTO chat_messages (id, role, text, imagePath, timestamp) VALUES (7, 'user', 'keep this message', NULL, 1234)")
        old.version = 2
        old.close()

        database = Room.databaseBuilder(context, ZyraDatabase::class.java, name)
            .addMigrations(ZyraDatabase.MIGRATION_2_3, ZyraDatabase.MIGRATION_3_4, ZyraDatabase.MIGRATION_4_5)
            .allowMainThreadQueries()
            .build()
        val migrated = database!!.chatMessageDao().latest(5, 1)
        assertEquals(1, migrated.size)
        assertEquals(7L, migrated.single().id)
        assertEquals(1L, migrated.single().conversation_id)
        assertEquals("keep this message", migrated.single().text)
        assertNotNull(database!!.conversationDao().getById(1))
        database!!.memoryFactDao().upsert(MemoryFact(factKey = "language", factValue = "Roman Urdu"))
        assertEquals("Roman Urdu", database!!.memoryFactDao().latest(5).single().factValue)
        database!!.actionLogDao().upsert(
            com.safari.zyra.core.data.audit.ActionLogEntity("id-1", "device_info", "check", "SUCCESS", "ok", 100L)
        )
        assertEquals(1, database!!.actionLogDao().observeRecent(5).first().size)
    }
}
