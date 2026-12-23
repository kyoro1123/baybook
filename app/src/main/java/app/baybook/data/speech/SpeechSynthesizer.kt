package app.baybook.data.speech

import android.util.Log
import app.baybook.domain.error.AppException
import app.baybook.domain.error.ErrorCode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.concurrent.withLock

/**
 * Turns chunks of text into sound, one at a time, in the order the player asks for them.
 *
 * There is no prefetch list and no plan. The player already reads ahead — ExoPlayer
 * buffers the next items of the playlist while the current one plays — so whatever it
 * opens is, by construction, what is needed next. The rules are only these:
 *
 *  - The most recent request goes first. Tapping a paragraph far ahead opens it while
 *    the old position may still be being made; the new one is what the reader wants.
 *  - Work nobody is reading any more is stopped. When the player abandons a chunk
 *    (a jump, a chapter change) it closes the source, and the running synthesis is
 *    cancelled within about one audio frame.
 *  - A finished chunk goes into the cache, so the next time it is a file.
 *
 * One worker thread, because the native engine is single-threaded and the CPU has
 * nothing to spare for a second one. It yields to translation between pieces
 * ([InferenceGate]) and gives the model's memory back after a while with nothing to do.
 *
 * It never steps aside for the screen: sharing the processor between synthesis and the
 * page is the system scheduler's job, and the UI thread already outranks this one.
 */
@Singleton
class SpeechSynthesizer @Inject constructor(
    private val engine: SpeechEngine,
    private val cache: SpeechCache,
    private val gate: InferenceGate,
) {
    sealed interface Source {
        class Cached(val file: File) : Source
        class Live(val stream: SpeechStream) : Source
    }

    private val lock = ReentrantLock()
    private val work = lock.newCondition()

    /** Not yet finished, in order of the latest request; the last is next. */
    private val queue = LinkedHashMap<String, SpeechStream>()
    private var running: SpeechStream? = null

    private val _failure = MutableStateFlow<AppException?>(null)

    /** The last synthesis failure, so the reader can be told why the voice stopped. */
    val failure: StateFlow<AppException?> = _failure.asStateFlow()

    private val worker = Thread(::loop, "speech").apply {
        isDaemon = true
        start()
    }

    fun open(request: SpeechRequest): Source {
        cache.get(request.key)?.let { return Source.Cached(it) }
        lock.withLock {
            val stream = queue.remove(request.key) ?: running?.takeIf { it.request.key == request.key && it.usable }
                ?: SpeechStream(request)
            stream.readers++
            if (stream !== running) queue[request.key] = stream
            work.signalAll()
            return Source.Live(stream)
        }
    }

    fun close(stream: SpeechStream) = lock.withLock {
        stream.readers--
        if (stream.readers > 0) return@withLock
        if (stream === running) engine.cancel() else queue.remove(stream.request.key)
    }

    private fun loop() {
        while (true) {
            val next = lock.withLock {
                var idle = false
                while (queue.isEmpty()) {
                    if (idle) {
                        // Minutes with nothing to say: the ~1 GB model goes back to the system.
                        engine.release()
                        work.await()
                    } else {
                        idle = !work.await(IDLE_RELEASE_MINUTES, TimeUnit.MINUTES)
                    }
                }
                val key = queue.keys.last()
                queue.remove(key)!!.also { running = it }
            }
            make(next)
            lock.withLock { running = null }
        }
    }

    private fun make(stream: SpeechStream) {
        val request = stream.request
        if (units(request.text) == 0) {
            // Punctuation only, or nothing at all: a beat of silence, not a model run that
            // might wander. Not cached — it costs nothing to make again.
            stream.appendSilence(SILENCE_MS)
            stream.finish()
            return
        }
        try {
            var complete = true
            for ((i, piece) in speechPieces(request.text).withIndex()) {
                // A cancel only reaches a piece in the engine; between pieces, look.
                if (lock.withLock { stream.readers == 0 }) {
                    complete = false
                    break
                }
                val done = gate.speaking {
                    // Only the chunk's first piece opens with a pause; the rest join on.
                    val lead = when {
                        i > 0 -> Lead.NONE
                        request.opensParagraph -> Lead.PARAGRAPH
                        else -> Lead.SENTENCE
                    }
                    engine.synthesize(piece, request.speaker, request.language, request.seed, lead) { pcm, n ->
                        stream.append(pcm, n)
                        true
                    }
                }
                if (!done) {
                    complete = false
                    break
                }
            }
            if (complete) {
                stream.finish()
                // It has been spoken either way: a full disk costs the next listen, not this one.
                runCatching { stream.withBytes { bytes, length -> cache.put(request.key, bytes, length) } }
                    .onFailure { Log.w(TAG, "not cached", it) }
                _failure.value = null
            } else {
                stream.abort()
            }
        } catch (e: AppException) {
            Log.w(TAG, "synthesis failed: ${e.message}")
            _failure.value = e
            stream.fail(e)
        } catch (e: Exception) {
            Log.e(TAG, "synthesis failed", e)
            val wrapped = AppException(ErrorCode.TTS_FAILED, e.message, e)
            _failure.value = wrapped
            stream.fail(wrapped)
        }
    }

    private companion object {
        const val TAG = "SpeechSynthesizer"
        const val IDLE_RELEASE_MINUTES = 5L
        const val SILENCE_MS = 300
    }
}

/**
 * One chunk's PCM as it is being made: a growing buffer that readers block on.
 *
 * Readers read by absolute byte position, so ExoPlayer can retry a load from where it
 * stopped — which it does after [abort], when a chunk was cancelled under a reader
 * that still wanted it.
 */
class SpeechStream internal constructor(val request: SpeechRequest) {
    private val lock = ReentrantLock()
    private val grew = lock.newCondition()
    private var data = ByteArray(INITIAL)
    private var size = 0
    private var finished = false
    private var error: IOException? = null

    /** Guarded by the synthesizer's lock, not this one. */
    internal var readers = 0

    internal fun append(pcm: ShortArray, count: Int) = lock.withLock {
        ensure(size + count * 2)
        for (i in 0 until count) {
            val s = pcm[i].toInt()
            data[size++] = s.toByte()
            data[size++] = (s shr 8).toByte()
        }
        grew.signalAll()
    }

    internal fun appendSilence(ms: Int) = lock.withLock {
        val bytes = NativeTts.SAMPLE_RATE * ms / 1000 * 2
        ensure(size + bytes)
        size += bytes
        grew.signalAll()
    }

    internal fun withBytes(block: (ByteArray, Int) -> Unit) = lock.withLock { block(data, size) }

    internal fun finish() = lock.withLock { finished = true; grew.signalAll() }

    /** False once it has failed or been aborted: a new reader must get a fresh attempt. */
    internal val usable: Boolean get() = lock.withLock { error == null }

    /** Stopped while someone still reads: they get an error and retry, which starts it again. */
    internal fun abort() = fail(IOException("synthesis cancelled"))

    internal fun fail(cause: Exception) = lock.withLock {
        error = cause as? IOException ?: IOException(cause)
        grew.signalAll()
    }

    /** Blocks until there are bytes at [position]; -1 once the chunk is complete. */
    fun read(position: Long, buffer: ByteArray, offset: Int, length: Int): Int {
        lock.lock()
        try {
            while (true) {
                error?.let { throw it }
                if (position < size) {
                    val n = minOf(length.toLong(), size - position).toInt()
                    System.arraycopy(data, position.toInt(), buffer, offset, n)
                    return n
                }
                if (finished) return -1
                grew.await()
            }
        } finally {
            lock.unlock()
        }
    }

    private fun ensure(capacity: Int) {
        if (capacity <= data.size) return
        data = data.copyOf(maxOf(capacity, data.size * 2))
    }

    private companion object {
        /** About five seconds of speech. */
        const val INITIAL = 256 * 1024
    }
}
