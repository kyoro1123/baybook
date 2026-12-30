package app.baybook.data.speech

import android.content.Context
import android.util.Log
import app.baybook.SavingService
import app.baybook.data.repository.BookRepository
import app.baybook.domain.error.AppException
import app.baybook.domain.error.ErrorCode
import app.baybook.domain.error.orDiskFull
import app.baybook.domain.model.Book
import app.baybook.domain.model.Speaker
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * What was asked to be saved, in the order it is done, the chapters already done included.
 * Kept while [paused].
 */
data class Saving(
    val bookId: String,
    val chapters: List<String>,
    val paused: Boolean = false,
    /** Why it paused, when nobody asked it to. */
    val error: ErrorCode? = null,
)

data class SavedSpeech(
    /** Chapter id to how much of it is saved in its book's present voice, 0 to 1. */
    val parts: Map<String, Float> = emptyMap(),
    /** Chapter id to a voice it is saved in, when it is not the present one. */
    val others: Map<String, Speaker> = emptyMap(),
    /** Book id to the bytes its saved speech takes, in whatever voice. */
    val bytes: Map<String, Long> = emptyMap(),
    /** Null while there is nothing under way or left to go on with. */
    val saving: Saving? = null,
) {
    /** The chapter being saved, or paused in: the first asked for that is not done. */
    val current: String? get() = saving?.chapters?.firstOrNull { (parts[it] ?: 0f) < 1f }
}

/**
 * Chapters spoken ahead of time and kept: one book at a time, a few passages at a time
 * ([takeFrom]), in the order they were asked for, until done.
 *
 * A chapter is wanted ([add]) or it is not ([remove]), and nothing of an unwanted one is kept,
 * so what is half done is always part of what was asked for. Only the whole can be paused:
 * by the reader, by the voice changing under it, or by not being able to go on. Listening,
 * translating or leaving the screen only make it wait its [Turn]. Every screen shows this one [state].
 */
@Singleton
class SavedSpeechStore(
    private val files: SavedSpeechFiles,
    private val recorder: SpeechRecorder,
    private val packer: SpeechPacker,
    private val books: BookRepository,
    private val scope: CoroutineScope,
    /** Keeps the app alive while there is something to save. */
    private val stayAlive: () -> Unit,
) {
    @Inject constructor(
        files: SavedSpeechFiles, recorder: SpeechRecorder, packer: SpeechPacker, books: BookRepository,
        @ApplicationContext context: Context,
    ) : this(
        files, recorder, packer, books, CoroutineScope(SupervisorJob() + Dispatchers.IO), { SavingService.start(context) },
    )

    private val _state = MutableStateFlow(SavedSpeech())
    val state = _state.asStateFlow()

    /** Counting what is there and adding to it take turns. */
    private val counting = Mutex()
    private var job: Job? = null
    /** What has to be over before [job] may begin. */
    private var clearing: Job? = null

    /** Counts what is saved of [book] in the voice it has now. */
    suspend fun look(book: Book) = counting.withLock {
        val names = book.chapters.associate { it.id to files.names(book.id, it.id) }.filterValues { it.isNotEmpty() }
        val parts = names.mapValues { (id, there) ->
            val passages = books.loadChapter(book.id, id).speech(book.voice)
            passages.count { it.keptAs in there }.toFloat() / passages.size
        }.filterValues { it > 0f }
        val others = (names - parts.keys).mapNotNull { (id, there) ->
            there.firstNotNullOfOrNull(SavedSpeechFiles::speakerOf)?.let { id to it }
        }
        val bytes = files.bytes(book.id)
        val ids = book.chapters.mapTo(mutableSetOf()) { it.id }
        // Half done and not asked for: the app was closed on it, or another book came first.
        val half = book.chapters.map { it.id }.filter { it in parts && parts.getValue(it) < 1f }
        _state.update {
            it.copy(
                parts = it.parts - ids + parts,
                others = it.others - ids + others,
                bytes = it.bytes + (book.id to bytes),
                saving = it.saving ?: if (half.isEmpty()) null else Saving(book.id, half, paused = true),
            )
        }
    }

    /**
     * After what is under way, or, with nothing under way, before what was paused: whatever is
     * touched while it is quiet begins at once.
     */
    fun add(book: Book, chapters: List<String>) {
        val before = _state.getAndUpdate { now ->
            val asked = now.saving?.takeIf { it.bookId == book.id }
            val all = when {
                asked == null -> chapters
                asked.paused -> chapters + asked.chapters
                else -> asked.chapters + chapters
            }
            now.copy(saving = Saving(book.id, all.distinct()))
        }.saving
        if (before == null || before.paused || before.bookId != book.id) {
            restart(book)
            stayAlive()
        }
    }

    fun resume(book: Book) = add(book, emptyList())

    /** What is done stays. */
    fun pause() {
        job?.cancel()
        _state.update { it.copy(saving = it.saving?.copy(paused = true)) }
    }

    /** No longer asked for, and nothing left of them, in any voice. */
    fun remove(book: Book, chapters: Set<String>) {
        val now = _state.updateAndGet { now ->
            val parts = now.parts - chapters
            val asked = now.saving?.let { it.copy(chapters = it.chapters - chapters) }
            // Nothing left to go on with once every unfinished chapter is gone.
            now.copy(parts = parts, saving = asked).let { if (it.current == null) it.copy(saving = null) else it }
        }
        val delete = suspend {
            counting.withLock { chapters.forEach { files.delete(book.id, it) } }
            look(book)
        }
        if (now.saving == null || now.saving.bookId == book.id) restart(book, delete) else clear(null, delete)
    }

    /** What runs stops, [first] is done, and then what is still asked for goes on. */
    private fun restart(book: Book, first: suspend () -> Unit = {}) {
        job?.cancel()
        val cleared = clear(job, first)
        job = scope.launch {
            cleared.join()
            run(book)
        }
    }

    /** One after another, and never cut short: a chapter asked for again must not find the old one half gone. */
    private fun clear(stopping: Job?, work: suspend () -> Unit): Job {
        val before = clearing
        return scope.launch {
            stopping?.join()
            before?.join()
            work()
        }.also { clearing = it }
    }

    private suspend fun run(book: Book) {
        try {
            coroutineScope {
                val change = launch {
                    books.observeBook(book.id).first { it?.voice != book.voice }
                    pause()
                }
                while (_state.value.saving?.paused == false) {
                    // Over in the same step as it is found to be, or a chapter added just then would be lost.
                    val now = _state.updateAndGet { if (it.current == null) it.copy(saving = null) else it }
                    save(book, now.current ?: break)
                }
                change.cancel()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "saving stopped", e)
            val code = (e.orDiskFull() as? AppException)?.code ?: ErrorCode.TTS_FAILED
            _state.update { it.copy(saving = it.saving?.copy(paused = true, error = code)) }
        }
    }

    private suspend fun save(book: Book, chapterId: String) {
        val passages = books.loadChapter(book.id, chapterId).speech(book.voice)
        val there = files.names(book.id, chapterId).toMutableSet()

        fun part() = if (passages.isEmpty()) 1f else passages.count { it.keptAs in there }.toFloat() / passages.size
        _state.update { it.copy(parts = it.parts + (chapterId to part())) }

        suspend fun keep(passage: SpeechRequest, pcm: ByteArray) {
            val packed = packer.pack(pcm)
            counting.withLock {
                files.put(passage, packed)
                there += passage.keptAs
                _state.update {
                    it.copy(
                        parts = it.parts + (chapterId to part()),
                        others = it.others - chapterId,
                        bytes = it.bytes + (book.id to (it.bytes[book.id] ?: 0) + packed.size),
                    )
                }
            }
        }

        var next = 0
        while (next < passages.size) {
            if (passages[next].keptAs in there) next++
            // Interrupted, it leaves off early, and the next go starts from there.
            else recorder.record(passages.takeFrom(next)).collect { keep(passages[next++], it) }
        }
    }

    /** The book is going: everything saved of it goes first, and nothing more is written. */
    suspend fun forget(bookId: String) {
        if (_state.value.saving?.bookId == bookId) {
            job?.cancelAndJoin()
            _state.update { it.copy(saving = null) }
        }
        clearing?.join()
        counting.withLock { files.deleteBook(bookId) }
    }

    private companion object {
        const val TAG = "SavedSpeech"
    }
}
