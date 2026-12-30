package app.baybook.data.speech

import android.app.Application
import android.net.Uri
import androidx.room.Room
import app.baybook.data.db.AppDatabase
import app.baybook.data.repository.BookRepository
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
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.CopyOnWriteArrayList

/** What stops the saving of speech, and what must not. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SavedSpeechTest {

    @get:Rule
    val tmp = TemporaryFolder()

    /** Says a passage in a few milliseconds, or not at all while [held]. */
    private class FakeVoice : Voice {
        val said = CopyOnWriteArrayList<String>()
        val finished = CopyOnWriteArrayList<String>()
        @Volatile var held = false
        @Volatile var speaking = false
        @Volatile var broken: AppException? = null
        @Volatile private var cancelled = false

        override fun synthesize(
            text: String, speaker: Speaker, language: Language, seed: Long, lead: Lead, sink: PcmSink,
        ): Boolean {
            cancelled = false
            broken?.let { throw it }
            said += text
            speaking = true
            try {
                var steps = 0
                while (steps < 3 || held) {
                    if (cancelled) return false
                    Thread.sleep(1)
                    if (steps++ < 3 && !sink.onPcm(ShortArray(100) { 1 }, 100)) return false
                }
                finished += text
                return true
            } finally {
                speaking = false
            }
        }

        override fun cancel() { cancelled = true }
        override fun release() = Unit
    }

    private object Plain : SpeechPacker {
        override fun pack(pcm: ByteArray, length: Int) = pcm.copyOf(length)
        override fun unpack(packed: ByteArray, sink: (ByteArray, Int) -> Unit) = sink(packed, packed.size)
    }

    private val context: Application = RuntimeEnvironment.getApplication()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val books = BookRepository(db.bookDao(), db.chapterDao(), context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val voice = FakeVoice()
    private val gate = InferenceGate()
    private lateinit var cache: SpeechCache
    private lateinit var files: SavedSpeechFiles
    private lateinit var synthesizer: SpeechSynthesizer
    private lateinit var store: SavedSpeechStore
    private lateinit var book: Book

    private val saving get() = store.state.value.saving
    private val ids get() = book.chapters.map { it.id }

    @Before
    fun setUp() = runBlocking {
        cache = SpeechCache(tmp.newFolder("speech"))
        files = SavedSpeechFiles(tmp.newFolder("saved"))
        synthesizer = SpeechSynthesizer(voice, cache, files, gate, Plain)
        store = SavedSpeechStore(files, cache, synthesizer, books, scope) {}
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

    /** Under way and in the middle of a passage. */
    private suspend fun midway() {
        val before = voice.finished.size
        store.save(book, ids.toSet())
        until("two passages saved") { voice.finished.size >= before + 2 }
        voice.held = true
        until("in a passage") { voice.speaking }
    }

    private suspend fun goesOn() {
        assertEquals(false, saving?.paused)
        voice.held = false
        until("done") { saving == null }
        assertTrue(ids.all { store.state.value.parts[it] == 1f })
    }

    @Test
    fun `chapters are saved whole, apart from what was heard`() = runBlocking {
        store.save(book, setOf(ids[0], ids[2]))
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
    fun `listening to the very passage being saved does not start it again`() = runBlocking {
        midway()
        val current = passages(0).first { it.text == voice.said.last() }
        val before = voice.said.size
        val stream = synthesizer.open(current)
        delay(50)
        assertEquals(before, voice.said.size)
        synthesizer.close(stream)
        goesOn()
    }

    @Test
    fun `a translation is waited for`() = runBlocking {
        midway()
        voice.held = false
        gate.translating {
            val before = voice.said.size
            delay(50)
            assertEquals(before, voice.said.size)
            assertEquals(false, saving?.paused)
        }
        goesOn()
    }

    @Test
    fun `clearing what was heard and the way of reading leave it alone`() = runBlocking {
        midway()
        cache.clear()
        synthesizer.savedOnly = true
        synthesizer.savedOnly = false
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
        assertEquals(ids, saving?.chapters)

        store.save(book, ids.toSet())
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
            store.delete(book, ids.toSet())
            until("deleted") { files.bytes(book.id) == 0L }
            book = books.observeBook(book.id).first()!!
        }
    }

    @Test
    fun `in another voice a chapter says whose it has`() = runBlocking {
        store.save(book, setOf(ids[0]))
        until("done") { saving == null }
        val before = book.voice.speaker
        books.setVoice(book.id, Speaker.ZH_FEMALE_2.id)
        book = books.observeBook(book.id).first()!!
        store.look(book)
        assertEquals(emptyMap<String, Float>(), store.state.value.parts)
        assertEquals(mapOf(ids[0] to before), store.state.value.others)
        store.delete(book, setOf(ids[0]))
        until("deleted") { store.state.value.others.isEmpty() && files.bytes(book.id) == 0L }
    }

    @Test
    fun `a deleted chapter does not come back while the rest goes on`() = runBlocking {
        midway()
        store.delete(book, setOf(ids[0]))
        until("deleted") { files.names(book.id, ids[0]).isEmpty() }
        assertEquals(listOf(ids[1], ids[2]), saving?.chapters)
        voice.held = false
        until("done") { saving == null }
        assertTrue(files.names(book.id, ids[0]).isEmpty())
        assertEquals(setOf(ids[1], ids[2]), store.state.value.parts.keys)
    }

    @Test
    fun `with every unfinished chapter deleted there is nothing to go on with`() = runBlocking {
        midway()
        store.pause()
        store.delete(book, ids.toSet())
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
    fun `another book takes over, and what was done stays`() = runBlocking {
        midway()
        val other = import("乙")
        store.save(other, setOf(other.chapters[0].id))
        voice.held = false
        until("done") { saving == null }
        assertEquals(1f, store.state.value.parts[other.chapters[0].id])
        assertTrue(files.bytes(book.id) > 0)
        assertFalse((store.state.value.parts[ids[2]] ?: 0f) > 0f)
    }

    @Test
    fun `when it cannot go on it pauses and says why`() = runBlocking {
        voice.broken = AppException(ErrorCode.MODEL_MISSING)
        store.save(book, ids.toSet())
        until("paused") { saving?.paused == true }
        assertEquals(ErrorCode.MODEL_MISSING, saving?.error)
        voice.broken = null
        store.save(book, ids.toSet())
        assertNull(saving?.error)
        goesOn()
    }

    @Test
    fun `what was heard already is not made again`() = runBlocking {
        for (passage in passages(0)) cache.put(passage.key, ByteArray(10))
        store.save(book, setOf(ids[0]))
        until("done") { saving == null }
        assertTrue(voice.said.isEmpty())
    }

    @Test
    fun `reading only what is saved never wakes the voice`() = runBlocking {
        store.save(book, setOf(ids[0]))
        until("done") { saving == null }
        synthesizer.savedOnly = true
        val made = voice.said.size
        assertNotNull(synthesizer.open(passages(0).first()))
        val missing = assertThrows(FileNotFoundException::class.java) { runBlocking { synthesizer.open(passages(1).first()) } }
        assertEquals(ErrorCode.SPEECH_NOT_SAVED, (missing.cause as AppException).code)
        assertEquals(ErrorCode.SPEECH_NOT_SAVED, synthesizer.failure?.code)
        // Trying a voice out belongs to no book.
        synthesizer.open(passages(1).first().copy(shelf = null))
        until("the sample said") { voice.said.size == made + 1 }
    }
}
