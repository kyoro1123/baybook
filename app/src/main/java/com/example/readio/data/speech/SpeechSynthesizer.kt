package com.example.readio.data.speech

import android.util.Log
import com.example.readio.domain.error.Codes
import com.example.readio.domain.error.ReadioException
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
 * Turns sentences into sound, one at a time, in the order the player asks for them.
 *
 * There is no prefetch list and no plan. The player already reads ahead — ExoPlayer
 * buffers the next items of the playlist while the current one plays — so whatever it
 * opens is, by construction, what is needed next. The rules are only these:
 *
 *  - The most recent request goes first. Tapping a sentence far ahead opens it while
 *    the old position may still be being made; the new one is what the reader wants.
 *  - Work nobody is reading any more is stopped. When the player abandons a sentence
 *    (a jump, a chapter change) it closes the source, and the running synthesis is
 *    cancelled within about one audio frame.
 *  - A finished sentence goes into the cache, so the next time it is a file.
 *
 * One worker thread, because the native engine is single-threaded and the CPU has
 * nothing to spare for a second one. It yields to translation between pieces
 * ([InferenceGate]) and gives the model's memory back after a while with nothing to do.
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

    private val _failure = MutableStateFlow<ReadioException?>(null)

    /** The last synthesis failure, so the reader can be told why the voice stopped. */
    val failure: StateFlow<ReadioException?> = _failure.asStateFlow()

    /**
     * Set by the player while someone is listening to silence — just after a tap, or when
     * synthesis has fallen behind. Then the next sentence streams, so sound starts within
     * a fraction of a second. Otherwise the player has audio in hand and sentences are
     * made whole, which is faster overall and lets the voice pull ahead again.
     */
    @Volatile var listenerWaiting: Boolean = true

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
            for (piece in speechPieces(request.text)) {
                val streaming = listenerWaiting
                val done = gate.speaking {
                    engine.synthesize(piece, request.speaker, request.language, request.seed, streaming) { pcm, n ->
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
                stream.withBytes { bytes, length -> cache.put(request.key, bytes, length) }
                stream.finish()
                _failure.value = null
            } else {
                stream.abort()
            }
        } catch (e: ReadioException) {
            Log.w(TAG, "synthesis failed: ${e.message}")
            _failure.value = e
            stream.fail(e)
        } catch (e: Exception) {
            Log.e(TAG, "synthesis failed", e)
            val wrapped = ReadioException(Codes.TTS_FAILED, e.message, e)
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
 * One sentence's PCM as it is being made: a growing buffer that readers block on.
 *
 * Readers read by absolute byte position, so ExoPlayer can retry a load from where it
 * stopped — which it does after [abort], when a sentence was cancelled under a reader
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

    /** Blocks until there are bytes at [position]; -1 once the sentence is complete. */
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
