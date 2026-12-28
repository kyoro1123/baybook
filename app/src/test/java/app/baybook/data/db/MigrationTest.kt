package app.baybook.data.db

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import app.baybook.domain.model.Star
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** A shelf from an older version opens in this one with its books and places intact. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class MigrationTest {

    @Test
    fun `a shelf from version 2 keeps its books and places, and can be starred`() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        val file = app.getDatabasePath("old.db").apply { parentFile!!.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
            createTables(old, version = 2)
            old.execSQL("INSERT INTO books VALUES ('b', '三体', '刘慈欣', NULL, 1, 'zh', '', 'c', 2, 5)")
            old.execSQL("INSERT INTO chapters VALUES ('c', 'b', '一', 0, 100)")
            old.execSQL("INSERT INTO reading_progress VALUES ('b', 'c', 42)")
        }

        val db = Room.databaseBuilder(app, AppDatabase::class.java, "old.db")
            .addMigrations(*MIGRATIONS).allowMainThreadQueries().build()

        val book = db.bookDao().observeWithChapters("b").first()!!.book
        assertEquals("三体", book.title)
        assertNull(book.star)
        assertEquals(42, db.readingProgressDao().allForBook("b").single().sentenceIndex)
        db.bookDao().setStar("b", Star.GOLD.name)
        assertEquals("GOLD", db.bookDao().observeWithChapters("b").first()!!.book.star)
        db.close()
    }

    /** The tables exactly as that version made them, from the schema Room wrote down then. */
    private fun createTables(db: SQLiteDatabase, version: Int) {
        val schema = JSONObject(File("schemas/app.baybook.data.db.AppDatabase/$version.json").readText()).getJSONObject("database")
        val entities = schema.getJSONArray("entities")
        for (i in 0 until entities.length()) {
            val entity = entities.getJSONObject(i)
            fun sql(of: JSONObject) = of.getString("createSql").replace("\${TABLE_NAME}", entity.getString("tableName"))
            db.execSQL(sql(entity))
            val indices = entity.optJSONArray("indices") ?: continue
            for (j in 0 until indices.length()) db.execSQL(sql(indices.getJSONObject(j)))
        }
        val setup = schema.getJSONArray("setupQueries")
        for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
        db.version = version
    }
}
