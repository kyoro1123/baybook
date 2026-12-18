package com.example.readio.data.queue

import android.net.Uri
import com.example.readio.data.audio.cache.AudioCache
import com.example.readio.data.db.dao.SynthesisJobDao
import com.example.readio.data.db.entity.JobPhase
import com.example.readio.data.db.entity.SynthesisJobEntity
import com.example.readio.domain.engine.SynthesisManifest
import com.example.readio.domain.model.Chapter
import com.example.readio.domain.model.ChapterIndex
import com.example.readio.domain.model.EpubBook
import com.example.readio.domain.model.Language
import com.example.readio.domain.repository.EpubRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

/**
 * The queue's own rules, with the database and the cache replaced by memory and a
 * temporary directory. No server and no device are involved: what is under test is
 * which chapters get queued and which are skipped.
 */
class SynthesisQueueTest {

    private lateinit var root: File
    private lateinit var cache: AudioCache
    private lateinit var dao: FakeJobDao
    private lateinit var queue: SynthesisQueue

    private val book = EpubBook(
        id = "book-1",
        title = "三体",
        author = "刘慈欣",
        coverImagePath = null,
        chapters = (0 until 6).map {
            ChapterIndex("ch$it", "book-1", "第 $it 章", "ch$it.xhtml", it, sentenceCount = 2)
        },
        importedAt = 0,
        language = Language.ZH,
        voiceId = "laowang",
        lastChapterId = null,
    )

    @Before
    fun setUp() {
        root = createTempDirectory("audio").toFile()
        cache = AudioCache(root)
        dao = FakeJobDao()
        queue = SynthesisQueue(dao, cache, FakeEpubRepository())
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    @Test
    fun `queues the requested number of chapters from the given point`() = runBlocking {
        assertEquals(3, queue.enqueueNext(book, fromIndex = 2, count = 3))
        assertEquals(listOf("ch2", "ch3", "ch4"), dao.rows.map { it.chapterId })
    }

    @Test
    fun `skips chapters that are already cached`() = runBlocking {
        markCached("ch3")
        // The window is 2..4; ch3 is already there, so only two are added.
        queue.enqueueNext(book, fromIndex = 2, count = 3)
        assertEquals(listOf("ch2", "ch4"), dao.rows.map { it.chapterId })
    }

    @Test
    fun `asking twice does not queue twice as much`() = runBlocking {
        queue.enqueueNext(book, fromIndex = 0, count = 2)
        val addedAgain = queue.enqueueNext(book, fromIndex = 0, count = 2)
        assertEquals(0, addedAgain)
        assertEquals(2, dao.rows.size)
    }

    @Test
    fun `a chapter that failed can be asked for again`() = runBlocking {
        // The only retry the app has. A failed row used to look exactly like work in
        // progress, so one bad moment of wifi put a chapter permanently out of reach —
        // the button would report it as already in hand and queue nothing.
        queue.enqueueNext(book, fromIndex = 0, count = 1)
        dao.upsert(dao.rows.single().copy(phase = JobPhase.FAILED.name, errorCode = "SRV_INTERNAL"))

        assertEquals(1, queue.enqueueNext(book, fromIndex = 0, count = 1))
        assertEquals(JobPhase.QUEUED.name, dao.rows.single().phase)
        assertNull(dao.rows.single().errorCode)
    }

    @Test
    fun `a failed chapter is counted in what the button would fetch`() = runBlocking {
        // The estimate has to agree with what pressing it does, or the reader is told
        // nothing will happen and then something does.
        queue.enqueueNext(book, fromIndex = 0, count = 1)
        dao.upsert(dao.rows.single().copy(phase = JobPhase.FAILED.name))

        assertEquals(1, queue.plan(book, fromIndex = 0, count = 1, freeBytes = Long.MAX_VALUE).chapters)
    }

    @Test
    fun `clearing everything leaves no chapter spoken for`() = runBlocking {
        // Wiping the audio without wiping the table would leave the cache empty and
        // unrefillable: every chapter still has a row claiming it is taken care of.
        queue.enqueueNext(book, fromIndex = 0, count = 3)
        queue.cancelEverything()

        assertEquals(0, dao.rows.size)
        assertEquals(3, queue.enqueueNext(book, fromIndex = 0, count = 3))
    }

    @Test
    fun `stops at the end of the book rather than padding`() = runBlocking {
        assertEquals(2, queue.enqueueNext(book, fromIndex = 4, count = 5))
    }

    @Test
    fun `queues nothing for the built-in voice`() = runBlocking {
        // The on-device voice synthesises as it plays; there is nothing to fetch.
        assertEquals(0, queue.enqueueNext(book.copy(voiceId = ""), fromIndex = 0, count = 3))
    }

    @Test
    fun `every job carries the voice it was made for`() = runBlocking {
        queue.enqueueNext(book, fromIndex = 0, count = 1)
        assertEquals(book.voice.audioKey.value, dao.rows.single().audioKey)
    }

    @Test
    fun `the same chapter in two voices is two separate jobs`() = runBlocking {
        queue.enqueueNext(book, fromIndex = 0, count = 1)
        queue.enqueueNext(book.copy(voiceId = "shen"), fromIndex = 0, count = 1)
        assertEquals(2, dao.rows.size)
        assertEquals(2, dao.rows.map { it.audioKey }.distinct().size)
    }

    @Test
    fun `two chapters with identical text are still two jobs`() = runBlocking {
        // The job id is the server's name for the work and is content-addressed, so
        // identical chapters share one. The client still owes both chapters a file.
        queue.enqueueNext(book, fromIndex = 0, count = 2)
        assertEquals(2, dao.rows.size)
        assertEquals(1, dao.rows.map { it.jobId }.distinct().size)
    }

    @Test
    fun `a chapter with nothing speakable is never queued`() = runBlocking {
        // A cover or a divider. The count was taken at import, so this costs no parse.
        val withCover = book.copy(
            chapters = listOf(book.chapters[0].copy(sentenceCount = 0)) + book.chapters.drop(1)
        )
        withCover.let { queue.enqueueNext(it, fromIndex = 0, count = 2) }
        assertEquals(listOf("ch1"), dao.rows.map { it.chapterId })
    }

    @Test
    fun `the estimate counts only what would actually be fetched`() = runBlocking {
        markCached("ch0")
        queue.enqueueNext(book, fromIndex = 1, count = 1)

        // ch0 is on disk and ch1 is already queued, so a window of three over 0..2 has
        // exactly one chapter left to pay for — and the figure has to match the button.
        val plan = queue.plan(book, fromIndex = 0, count = 3, freeBytes = Long.MAX_VALUE)
        assertEquals(1, plan.chapters)
        assertEquals(2, plan.sentences)
        assertTrue(plan.fits)
    }

    @Test
    fun `a full disk is refused before anything is queued`() = runBlocking {
        val plan = queue.plan(book, fromIndex = 0, count = 3, freeBytes = 1_000L)
        assertTrue(!plan.fits)
        assertTrue(dao.rows.isEmpty())
    }

    // ── Reported state ────────────────────────────────────────────────────────

    @Test
    fun `an unknown chapter reads as absent`() = runBlocking {
        assertEquals(ChapterCacheState.Absent, queue.state("ch0", book.voice).first())
    }

    @Test
    fun `a queued chapter reads as queued`() = runBlocking {
        queue.enqueueNext(book, fromIndex = 0, count = 1)
        assertEquals(ChapterCacheState.Queued, queue.state("ch0", book.voice).first())
    }

    @Test
    fun `a submitted chapter reports when it was handed over`() = runBlocking {
        queue.enqueueNext(book, fromIndex = 0, count = 1)
        dao.upsert(dao.rows.single().copy(phase = JobPhase.SUBMITTED.name, submittedAt = 1234L))
        assertEquals(ChapterCacheState.Working(1234), queue.state("ch0", book.voice).first())
    }

    @Test
    fun `audio on disk outranks whatever the table says`() = runBlocking {
        queue.enqueueNext(book, fromIndex = 0, count = 1)
        markCached("ch0")
        assertEquals(ChapterCacheState.Ready, queue.state("ch0", book.voice).first())
    }

    // ── Cancelling ────────────────────────────────────────────────────────────

    @Test
    fun `deleting a book leaves no work behind`() = runBlocking {
        queue.enqueueNext(book, fromIndex = 0, count = 3)
        queue.cancelBook(book.id)
        assertTrue(dao.rows.isEmpty())
    }

    @Test
    fun `cancelling one chapter removes its partial audio too`() = runBlocking {
        queue.enqueueNext(book, fromIndex = 0, count = 2)
        markCached("ch0")
        queue.cancel("ch0", book.voice)
        assertEquals(listOf("ch1"), dao.rows.map { it.chapterId })
        assertTrue(!cache.isReady(book.voice.audioKey, "ch0"))
    }

    // ── Doubles ───────────────────────────────────────────────────────────────

    private fun markCached(chapterId: String) {
        cache.writeManifest(
            cache.chapterDir(book.voice.audioKey, chapterId),
            SynthesisManifest(audioKey = book.voice.audioKey.value, audioFileName = "audio.opus", durations = listOf(100)),
        )
    }

    private class FakeJobDao : SynthesisJobDao {
        val rows = mutableListOf<SynthesisJobEntity>()
        private val stream = MutableStateFlow<List<SynthesisJobEntity>>(emptyList())

        private fun publish() { stream.value = rows.toList() }

        override fun observeAll(): Flow<List<SynthesisJobEntity>> = stream

        override suspend fun inPhase(phase: String) = rows.filter { it.phase == phase }.sortedBy { it.queuedAt }

        override suspend fun forChapter(chapterId: String, audioKey: String) =
            rows.firstOrNull { it.chapterId == chapterId && it.audioKey == audioKey }

        override suspend fun outstanding() =
            rows.count { it.phase == JobPhase.QUEUED.name || it.phase == JobPhase.SUBMITTED.name }

        override suspend fun upsert(job: SynthesisJobEntity) {
            rows.removeAll { it.chapterId == job.chapterId && it.audioKey == job.audioKey }
            rows += job
            publish()
        }

        override suspend fun delete(chapterId: String, audioKey: String) {
            rows.removeAll { it.chapterId == chapterId && it.audioKey == audioKey }; publish()
        }

        override suspend fun deleteForBook(bookId: String) {
            rows.removeAll { it.bookId == bookId }; publish()
        }

        override suspend fun deleteAll() {
            rows.clear(); publish()
        }

        override suspend fun deleteForVoice(audioKey: String) {
            rows.removeAll { it.audioKey == audioKey }; publish()
        }
    }

    private class FakeEpubRepository : EpubRepository {
        override fun observeBooks(): Flow<List<EpubBook>> = MutableStateFlow(emptyList())
        override fun observeBook(bookId: String): Flow<EpubBook?> = MutableStateFlow(null)
        override suspend fun importBook(sourceUri: Uri): EpubBook = error("not used")
        override suspend fun deleteBook(bookId: String) = Unit
        override suspend fun refreshLibrary() = Unit
        override suspend fun booksUsingVoice(voiceId: String): List<EpubBook> = emptyList()
        override suspend fun setVoice(bookId: String, voiceId: String) = Unit
        override suspend fun setLanguage(bookId: String, language: Language) = Unit
        override suspend fun loadChapter(bookId: String, chapterId: String, chunkSize: Int): Chapter =
            error("not used")

        override suspend fun chapterSentences(bookId: String, chapterId: String) =
            listOf("第一句。", "第二句。")
    }
}
