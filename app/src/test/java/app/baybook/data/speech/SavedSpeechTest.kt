package app.baybook.data.speech

import android.app.Application
import android.net.Uri
import android.os.Looper
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import app.baybook.data.db.AppDatabase
import app.baybook.data.repository.BookRepository
import app.baybook.data.repository.SettingsStore
import app.baybook.domain.error.AppException
import app.baybook.domain.error.ErrorCode
import app.baybook.domain.model.Book
import app.baybook.domain.model.Language
import app.baybook.domain.model.Speaker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** What stops the saving of speech, and what must not. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SavedSpeechTest {

    @get:Rule
    val tmp = TemporaryFolder()

    /** Says each passage in a few milliseconds, or not at all while [held]. */
    private class FakeVoice : Voice {
        val asked = AtomicInteger()
        val said = CopyOnWriteArrayList<String>()
        val finished = CopyOnWriteArrayList<String>()
        /** How many passages each go was asked for. */
        val takes = CopyOnWriteArrayList<Int>()
        @Volatile var held = false
        /** Which passage, counted from the first ever said, it is [held] in. */
        @Volatile var holdsAt = 0
        @Volatile var speaking = false
        @Volatile var broken: AppException? = null
        /** The passage it only gets through alone. */
        @Volatile var hard: String? = null

        override fun say(passages: List<SpeechRequest>, sink: PcmSink): Boolean {
            val texts = passages.map { it.text }
            asked.incrementAndGet()
            broken?.let { throw it }
            takes += texts.size
            speaking = true
            try {
                texts.forEachIndexed { i, text ->
                    if (text == hard && texts.size > 1) return false
                    said += text
                    if (said.size == holdsAt) held = true
                    var steps = 0
                    while (steps < 3 || held) {
                        if (!sink.isWanted()) return false
                        Thread.sleep(1)
                        if (steps++ < 3) sink.onPcm(sound(text))
                    }
                    sink.onPassage(600 * (i + 1))
                    finished += text
                }
                return true
            } finally {
                speaking = false
            }
        }

    }

    private companion object {
        /** Every passage a sound of its own. */
        fun sound(text: String) = ByteArray(200) { text.hashCode().toByte() }
    }

    /** Keeps the sound as it is, on a phone that may have run out of room: [full]. */
    private class Plain : SpeechPacker {
        @Volatile var full = false

        override fun pack(pcm: ByteArray): ByteArray {
            // Android's own words for it.
            if (full) throw IOException("write failed: ENOSPC (No space left on device)")
            return pcm
        }

        override fun unpack(packed: ByteArray, sink: (ByteArray) -> Unit) = sink(packed)
    }

    private val context: Application = RuntimeEnvironment.getApplication()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val books = BookRepository(db.bookDao(), context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val voice = FakeVoice()
    private val packer = Plain()
    private val gate = InferenceGate()
    private val settings = SettingsStore(PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "settings.preferences_pb") })
    private lateinit var cache: SpeechCache
    private lateinit var files: SavedSpeechFiles
    private lateinit var synthesizer: SpeechSynthesizer
    private lateinit var store: SavedSpeechStore
    private lateinit var book: Book

    private val saving get() = store.state.value.saving
    private val asked get() = saving?.chapters?.map { it.id }
    private val ids get() = book.chapters.map { it.id }

    @Before
    fun setUp() = runBlocking {
        cache = SpeechCache(tmp.newFolder("speech"))
        files = SavedSpeechFiles(tmp.newFolder("saved"))
        synthesizer = SpeechSynthesizer(voice, gate, files, cache, packer, settings)
        store = SavedSpeechStore(files, SpeechRecorder(voice, gate), packer, books, scope) {}
        book = import("甲")
        assertEquals(3, book.chapters.size)
    }

    @After
    fun tearDown() {
        scope.cancel()
        db.close()
    }

    private suspend fun import(name: String): Book {
        val text = listOf("一", "二", "三").joinToString("\n") { n ->
            "第${n}章 $name\n" + (1..12).joinToString("\n") { "这是${name}书第${n}章的第${it}句话，讲的是很久以前的一件小事，后来谁也不记得了。" }
        }
        val file = File(context.cacheDir, "$name.txt").apply { writeText(text) }
        return books.importBook(Uri.fromFile(file)).let { books.observeBook(it.id).first()!! }
    }

    private suspend fun until(what: String, condition: () -> Boolean) =
        try {
            withTimeout(5_000) { while (!condition()) delay(2) }
        } catch (e: Exception) {
            throw AssertionError("never: $what; saving = $saving", e)
        }

    private suspend fun passages(chapter: Int) = books.loadChapter(book.id, ids[chapter]).speech(book.voice)

    /** Two passages saved, and in the middle of the third. */
    private suspend fun midway() {
        val before = store.state.value.bytes[book.id] ?: 0
        voice.holdsAt = voice.said.size + 3
        store.add(book, ids)
        until("two passages saved") { (store.state.value.bytes[book.id] ?: 0) == before + 1200 }
        until("in a passage") { voice.held }
    }

    private suspend fun goesOn() {
        assertEquals(false, saving?.paused)
        voice.held = false
        until("done") { saving == null }
        assertTrue(ids.all { store.state.value.parts[it] == 1f })
    }

    @Test
    fun `chapters are saved whole, apart from what was heard`() = runBlocking {
        store.add(book, listOf(ids[0], ids[2]))
        until("done") { saving == null }
        assertEquals(mapOf(ids[0] to 1f, ids[2] to 1f), store.state.value.parts)
        assertEquals(files.bytes(book.id), store.state.value.bytes[book.id])
        assertTrue(files.bytes(book.id) > 0)
        assertEquals(0L, cache.sizeBytes())
        // Counted afresh from the files, it is the same.
        val seen = store.state.value
        store.look(book)
        assertEquals(seen, store.state.value)
    }

    @Test
    fun `passages said in one go are told apart`() = runBlocking {
        store.add(book, listOf(ids[0]))
        until("done") { saving == null }
        assertTrue(voice.takes.first() > 1)
        for (passage in passages(0)) {
            assertArrayEquals(sound(passage.text) + sound(passage.text) + sound(passage.text), files.get(passage)!!.readBytes())
        }
    }

    @Test
    fun `a passage it loses its way in is said alone, and none is left out`() = runBlocking {
        val hard = passages(0)[1]
        voice.hard = hard.text
        store.add(book, listOf(ids[0]))
        until("done") { saving == null }
        assertEquals(passages(0).map { it.text }, voice.finished)
        for (passage in passages(0)) assertEquals(600, files.get(passage)!!.length().toInt())
        assertEquals(1, voice.takes[1])
    }

    @Test
    fun `listening goes first and the saving goes on after`() = runBlocking {
        midway()
        val wanted = passages(2).last()
        val stream = synthesizer.open(wanted)
        until("the wanted passage begun") { voice.said.last() == wanted.text }
        assertEquals(false, saving?.paused)
        voice.held = false
        val buffer = ByteArray(100)
        assertTrue(stream.read(0, buffer, 0, 100) > 0)
        until("heard") { wanted.text in voice.finished }
        synthesizer.close(stream)
        goesOn()
    }

    @Test
    fun `the very passage being saved can be listened to`() = runBlocking {
        midway()
        val current = passages(0).first { it.text == voice.said.last() }
        val stream = synthesizer.open(current)
        voice.held = false
        val buffer = ByteArray(100)
        assertTrue(stream.read(0, buffer, 0, 100) > 0)
        synthesizer.close(stream)
        goesOn()
    }

    @Test
    fun `a translation is waited for`() = runBlocking {
        midway()
        // It does not wait for the rest of the take.
        val takes = gate.take(Turn.TRANSLATING) {
            voice.held = false
            val before = voice.said.size
            Thread.sleep(50)
            assertEquals(before, voice.said.size)
            assertEquals(false, saving?.paused)
            voice.takes.size
        }
        goesOn()
        // And goes on with several at a time.
        assertTrue(voice.takes[takes] > 1)
    }

    @Test
    fun `clearing what was heard and the way of reading leave it alone`() = runBlocking {
        midway()
        cache.clear()
        settings.setSavedSpeechOnly(true)
        settings.setSavedSpeechOnly(false)
        store.look(book)
        goesOn()
    }

    @Test
    fun `paused, it stays so, and goes on without doing anything twice`() = runBlocking {
        midway()
        store.pause()
        assertEquals(true, saving?.paused)
        until("silent") { !voice.speaking }
        voice.held = false
        val done = voice.finished.toList()
        delay(50)
        assertEquals(done, voice.finished)
        assertEquals(ids, asked)

        store.resume()
        goesOn()
        assertEquals(voice.finished.distinct(), voice.finished)
    }

    @Test
    fun `another voice or language pauses it`() = runBlocking {
        for (change in listOf<suspend () -> Unit>(
            { books.setVoice(book.id, Speaker.ZH_FEMALE_2.id) },
            { books.setLanguage(book.id, Language.EN) },
        )) {
            midway()
            change()
            until("paused") { saving?.paused == true }
            assertNull(saving?.error)
            voice.held = false
            store.remove(book, ids.toSet())
            until("deleted") { store.state.value.bytes[book.id] == 0L }
            book = books.observeBook(book.id).first()!!
        }
    }

    @Test
    fun `what is saved in another voice does not count, and can still be deleted`() = runBlocking {
        store.add(book, listOf(ids[0]))
        until("done") { saving == null }
        books.setVoice(book.id, Speaker.ZH_FEMALE_2.id)
        book = books.observeBook(book.id).first()!!
        store.look(book)
        assertEquals(emptyMap<String, Float>(), store.state.value.parts)
        assertTrue(store.state.value.bytes.getValue(book.id) > 0)
        store.remove(book, setOf(ids[0]))
        until("deleted") { store.state.value.bytes[book.id] == 0L && files.bytes(book.id) == 0L }
    }

    @Test
    fun `a deleted chapter does not come back while the rest goes on`() = runBlocking {
        midway()
        store.remove(book, setOf(ids[0]))
        until("deleted") { files.names(book.id, ids[0]).isEmpty() }
        assertEquals(listOf(ids[1], ids[2]), asked)
        voice.held = false
        until("done") { saving == null }
        assertTrue(files.names(book.id, ids[0]).isEmpty())
        assertEquals(setOf(ids[1], ids[2]), store.state.value.parts.keys)
    }

    @Test
    fun `asked for while another is made, a chapter waits its turn`() = runBlocking {
        voice.held = true
        store.add(book, listOf(ids[2]))
        until("in a passage") { voice.speaking }
        store.add(book, listOf(ids[0]))
        assertEquals(listOf(ids[2], ids[0]), asked)
        assertEquals(1, voice.asked.get())
        voice.held = false
        until("done") { saving == null }
        assertEquals((passages(2) + passages(0)).map { it.text }, voice.finished)
    }

    @Test
    fun `touched while all is paused, a chapter comes first, and nothing done is lost`() = runBlocking {
        midway()
        store.pause()
        val half = store.state.value.parts.getValue(ids[0])
        assertTrue(half > 0f && half < 1f)
        store.add(book, listOf(ids[2]))
        assertEquals(listOf(ids[2], ids[0], ids[1]), asked)
        goesOn()
        assertEquals(voice.finished.distinct(), voice.finished)
        assertTrue(voice.finished.indexOf(passages(2).last().text) < voice.finished.indexOf(passages(0).last().text))
    }

    @Test
    fun `not wanted after all, a half done chapter goes, and can be asked for again at once`() = runBlocking {
        midway()
        store.remove(book, setOf(ids[0]))
        store.add(book, listOf(ids[0]))
        voice.held = false
        until("done") { saving == null }
        for (chapter in ids.indices) for (passage in passages(chapter)) assertEquals(600, files.get(passage)?.length()?.toInt())
    }

    @Test
    fun `all of it can go while it is being made`() = runBlocking {
        midway()
        store.remove(book, ids.toSet())
        assertNull(saving)
        voice.held = false
        until("deleted") { files.bytes(book.id) == 0L && !voice.speaking }
        delay(50)
        assertEquals(0L, files.bytes(book.id))
        assertEquals(0L, store.state.value.bytes[book.id])
    }

    @Test
    fun `what was half done when the app closed is there to go on with`() = runBlocking {
        midway()
        store.pause()
        until("silent") { !voice.speaking }
        store = SavedSpeechStore(files, SpeechRecorder(voice, gate), packer, books, scope) {}
        store.look(book)
        assertEquals(Saving(listOf(Asked(book.id, ids[0])), paused = true), saving)
        voice.held = false
        store.add(book, listOf(ids[0]))
        until("done") { saving == null }
        assertEquals(voice.finished.distinct(), voice.finished)
    }

    @Test
    fun `with every unfinished chapter deleted there is nothing to go on with`() = runBlocking {
        midway()
        store.pause()
        store.remove(book, ids.toSet())
        assertNull(saving)
    }

    @Test
    fun `a book that goes takes its speech along`() = runBlocking {
        midway()
        store.forget(book.id)
        assertNull(saving)
        voice.held = false
        delay(50)
        assertEquals(0L, files.bytes(book.id))
    }

    @Test
    fun `another book waits its turn, and is read in the voice it has by then`() = runBlocking {
        midway()
        val other = import("乙")
        val chapter = other.chapters[0].id
        store.add(other, listOf(chapter))
        assertEquals(ids + chapter, asked)
        assertNotNull(store.state.value.saving(other.id))
        books.setVoice(other.id, Speaker.ZH_FEMALE_2.id)
        goesOn()
        val now = books.observeBook(other.id).first()!!
        for (passage in books.loadChapter(other.id, chapter).speech(now.voice)) assertNotNull(files.get(passage))
        assertEquals(1f, store.state.value.parts[chapter])
    }

    @Test
    fun `a book that goes, or is not wanted, leaves the others waiting`() = runBlocking {
        val other = import("乙")
        val chapter = other.chapters[0].id
        midway()
        store.add(other, listOf(chapter))
        store.remove(book, ids.toSet())
        assertEquals(listOf(chapter), asked)
        store.add(book, ids)
        store.forget(book.id)
        assertEquals(listOf(chapter), asked)
        voice.held = false
        until("done") { saving == null }
        assertEquals(1f, store.state.value.parts[chapter])
        assertEquals(0L, files.bytes(book.id))
    }

    @Test
    fun `when it cannot go on it pauses and says why`() = runBlocking {
        voice.broken = AppException(ErrorCode.MODEL_MISSING)
        store.add(book, ids)
        until("paused") { saving?.paused == true }
        assertEquals(ErrorCode.MODEL_MISSING, saving?.error)
        voice.broken = null
        store.resume()
        assertNull(saving?.error)
        goesOn()
    }

    @Test
    fun `with the phone full it pauses, keeps what it has and goes on when there is room`() = runBlocking {
        midway()
        packer.full = true
        voice.held = false
        until("paused") { saving?.paused == true }
        assertEquals(ErrorCode.DISK_FULL, saving?.error)
        assertEquals(ids, asked)
        assertEquals(1200L, store.state.value.bytes[book.id])
        packer.full = false
        store.resume()
        goesOn()
    }

    @Test
    fun `reading only what is saved never wakes the voice`() = runBlocking {
        store.add(book, listOf(ids[0]))
        until("done") { saving == null }
        settings.setSavedSpeechOnly(true)
        val made = voice.said.size
        assertNotNull(synthesizer.open(passages(0).first()))
        val missing = assertThrows(AppException::class.java) { runBlocking { synthesizer.open(passages(1).first()) } }
        assertEquals(ErrorCode.SPEECH_NOT_SAVED, missing.code)
        // Trying a voice out belongs to no book.
        synthesizer.open(passages(1).first().copy(shelf = null))
        until("the sample said") { voice.said.size == made + 1 }
    }

    @Test
    fun `what went wrong reaches the reading screen, at once`() = runBlocking {
        voice.broken = AppException(ErrorCode.MODEL_MISSING)
        var told: PlaybackException? = null
        val player = speechPlayer(context, synthesizer).build()
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) { told = error }
        })
        player.setMediaItem(MediaItem.fromUri(passages(0).first().toUri()))
        player.prepare()
        until("told") { shadowOf(Looper.getMainLooper()).idleFor(10, TimeUnit.MILLISECONDS); told != null }
        player.release()
        assertEquals(ErrorCode.MODEL_MISSING, errorCodeOf(told!!))
        assertEquals(1, voice.asked.get())
    }
}
