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
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * What was asked to be saved, in the order of the book, the chapters already done included.
 * Kept while [paused], less whatever is deleted meanwhile.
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
)

/**
 * Chapters spoken ahead of time and kept: one book at a time, a few passages at a time
 * ([takeFrom]), in the order of the book, until done.
 *
 * Whether it runs is decided here and nowhere else, and only three things end it: being
 * paused, the voice or the book itself changing under it, and not being able to go on.
 * Listening, translating or leaving the screen only make it wait its [Turn]. Every screen shows this one [state].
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
        _state.update {
            it.copy(parts = it.parts - ids + parts, others = it.others - ids + others, bytes = it.bytes + (book.id to bytes))
        }
    }

    fun save(book: Book, chapters: Set<String>) {
        job?.cancel()
        val todo = book.chapters.filter { it.id in chapters }.map { it.id }
        _state.update { it.copy(saving = Saving(book.id, todo)) }
        job = scope.launch {
            try {
                coroutineScope {
                    val change = launch {
                        books.observeBook(book.id).first { it?.voice != book.voice }
                        pause()
                    }
                    todo.forEach { save(book, it) }
                    change.cancel()
                }
                _state.update { it.copy(saving = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "saving stopped", e)
                val code = (e.orDiskFull() as? AppException)?.code ?: ErrorCode.TTS_FAILED
                _state.update { it.copy(saving = it.saving?.copy(paused = true, error = code)) }
            }
        }
        stayAlive()
    }

    private suspend fun save(book: Book, chapterId: String) {
        val passages = books.loadChapter(book.id, chapterId).speech(book.voice)
        val there = files.names(book.id, chapterId).toMutableSet()

        /** False when the chapter was deleted while this was being made: it must not come back. */
        suspend fun keep(passage: SpeechRequest, pcm: ByteArray): Boolean {
            val packed = packer.pack(pcm)
            counting.withLock {
                if (!isAsked(chapterId)) return false
                files.put(passage, packed)
                there += passage.keptAs
                val part = passages.count { it.keptAs in there }.toFloat() / passages.size
                _state.update {
                    it.copy(
                        parts = it.parts + (chapterId to part),
                        others = it.others - chapterId,
                        bytes = it.bytes + (book.id to (it.bytes[book.id] ?: 0) + packed.size),
                    )
                }
            }
            return true
        }

        var next = 0
        while (next < passages.size && isAsked(chapterId)) {
            if (passages[next].keptAs in there) next++
            // Interrupted, it leaves off early, and the next go starts from there.
            else recorder.record(passages.takeFrom(next)).takeWhile { keep(passages[next++], it) }.collect()
        }
    }

    private fun isAsked(chapterId: String) = _state.value.saving?.chapters.orEmpty().contains(chapterId)

    /** What is done stays; [save] with the rest goes on from there. */
    fun pause() {
        job?.cancel()
        _state.update { it.copy(saving = it.saving?.copy(paused = true)) }
    }

    /** In every voice. */
    fun delete(book: Book, chapters: Set<String>) {
        _state.update { now ->
            val parts = now.parts - chapters
            val asked = now.saving?.let { it.copy(chapters = it.chapters - chapters) }
            // Nothing left to go on with once every unfinished chapter is gone.
            now.copy(parts = parts, saving = asked?.takeIf { it.chapters.any { id -> (parts[id] ?: 0f) < 1f } })
        }
        scope.launch {
            counting.withLock { chapters.forEach { files.delete(book.id, it) } }
            look(book)
        }
    }

    /** The book is going: everything saved of it goes first, and nothing more is written. */
    suspend fun forget(bookId: String) {
        if (_state.value.saving?.bookId == bookId) {
            job?.cancelAndJoin()
            _state.update { it.copy(saving = null) }
        }
        counting.withLock { files.deleteBook(bookId) }
    }

    private companion object {
        const val TAG = "SavedSpeech"
    }
}
