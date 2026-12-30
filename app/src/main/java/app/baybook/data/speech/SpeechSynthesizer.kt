package app.baybook.data.speech

import android.util.Log
import app.baybook.domain.error.AppException
import app.baybook.domain.error.ErrorCode
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.concurrent.withLock
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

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
 *  - Speech to be saved ([make]) is only ever made while nothing is waiting to be heard. What
 *    is in hand is dropped the moment something is, and made again after: a few seconds of
 *    work against a reader who tapped and hears nothing.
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
    private val engine: Voice,
    private val cache: SpeechCache,
    private val saved: SavedSpeechFiles,
    private val gate: InferenceGate,
    private val packer: SpeechPacker,
) {
    private val lock = ReentrantLock()
    private val work = lock.newCondition()

    /** Not yet finished, in order of the latest request; the last is next. */
    private val queue = LinkedHashMap<String, SpeechStream>()
    private var running: SpeechStream? = null

    /** To be saved, when there is nothing in [queue]; and the one being spoken. */
    private var spare: Take? = null
    private var taking: Take? = null

    /** Read a book from what was saved of it and nothing else. */
    @Volatile var savedOnly = false

    /** The last synthesis failure, so the reader can be told why the voice stopped. */
    @Volatile var failure: AppException? = null
        private set

    /** Packs what was made and unpacks what is wanted, beside the worker so that neither waits. */
    private val packing = Executors.newCachedThreadPool { Thread(it, "speech-pack").apply { isDaemon = true } }

    private val worker = Thread(::loop, "speech").apply {
        isDaemon = true
        start()
    }

    /** To be heard, now or next. */
    fun open(request: SpeechRequest): SpeechStream {
        saved.get(request)?.let { return unpacked(request, it) }
        if (savedOnly && request.shelf != null) {
            val reason = AppException(ErrorCode.SPEECH_NOT_SAVED)
            failure = reason
            // The one kind of failure the player does not try again before it says so.
            throw FileNotFoundException().apply { initCause(reason) }
        }
        cache.get(request.key)?.let { return unpacked(request, it) }
        lock.withLock {
            val stream = queue.remove(request.key)
                ?: running?.takeIf { it.request.key == request.key && it.usable }
                ?: SpeechStream(request)
            stream.readers++
            if (stream !== running) queue[request.key] = stream
            if (taking != null) engine.cancel()
            work.signalAll()
            return stream
        }
    }

    /**
     * [passages], which follow one another, said in one go in time nobody else needs: the sound
     * of each, packed, as it is done. It ends early when something was wanted more; what was
     * not made by then is to be asked for again.
     */
    fun make(passages: List<SpeechRequest>): Flow<ByteArray> = flow {
        val take = Take(passages)
        lock.withLock {
            spare = take
            work.signalAll()
        }
        try {
            for (pcm in take.made) emit(packer.pack(pcm, pcm.size))
        } finally {
            lock.withLock {
                take.dropped = true
                if (take === spare) spare = null
                if (take === taking) engine.cancel()
            }
        }
    }

    fun close(stream: SpeechStream) = lock.withLock {
        stream.readers--
        if (stream.readers > 0) return@withLock
        if (stream === running) engine.cancel() else queue.remove(stream.request.key, stream)
    }

    private fun unpacked(request: SpeechRequest, file: File) = SpeechStream(request).also { stream ->
        stream.readers = 1
        packing.execute {
            try {
                packer.unpack(file.readBytes(), stream::append)
                stream.finish()
            } catch (e: Exception) {
                Log.w(TAG, "cannot unpack", e)
                stream.fail(e)
            }
        }
    }

    private fun isWanted(stream: SpeechStream) = lock.withLock { stream.readers > 0 }

    private fun isWanted(take: Take) = lock.withLock { !take.dropped && queue.isEmpty() } && !gate.wanted

    private fun loop() {
        while (true) {
            val next = lock.withLock {
                var idle = false
                while (queue.isEmpty() && spare == null) {
                    if (idle) {
                        // Minutes with nothing to say: the ~1 GB model goes back to the system.
                        engine.release()
                        work.await()
                    } else {
                        idle = !work.await(IDLE_RELEASE_MINUTES, TimeUnit.MINUTES)
                    }
                }
                running = queue.keys.lastOrNull()?.let(queue::remove)
                if (running == null) taking = spare.also { spare = null }
                running
            }
            if (next != null) speak(next) else speak(taking!!)
            lock.withLock { running = null; taking = null }
        }
    }

    private fun speak(take: Take) {
        val first = take.passages.first()
        try {
            if (units(first.text) == 0) {
                take.onPcm(ShortArray(NativeTts.SAMPLE_RATE * SILENCE_MS / 1000), NativeTts.SAMPLE_RATE * SILENCE_MS / 1000)
                take.finish()
                return
            }
            // One it could not get through among the others is said alone, as it is when listening.
            if (say(take, take.passages) || isWanted(take) && say(take, listOf(take.passages[take.count]))) take.finish()
            take.made.close()
        } catch (e: Exception) {
            Log.w(TAG, "saving failed", e)
            take.made.close(e as? AppException ?: AppException(ErrorCode.TTS_FAILED, e.message, e))
        }
    }

    private fun say(take: Take, passages: List<SpeechRequest>): Boolean {
        val first = passages.first()
        val lead = if (first.opensParagraph) Lead.PARAGRAPH else Lead.SENTENCE
        take.begin()
        return gate.speaking {
            isWanted(take) &&
                engine.synthesize(passages.map { it.text }, first.speaker, first.language, first.seed, lead, take)
        }
    }

    private fun speak(stream: SpeechStream) {
        val request = stream.request
        if (units(request.text) == 0) {
            // Punctuation only, or nothing at all: a beat of silence, not a model run that
            // might wander. Not cached — it costs nothing to make again.
            stream.appendSilence(SILENCE_MS)
            stream.finish()
            return
        }
        try {
            val complete = speechPieces(request.text).withIndex().all { (i, piece) ->
                // Only the chunk's first piece opens with a pause; the rest join on.
                val lead = when {
                    i > 0 -> Lead.NONE
                    request.opensParagraph -> Lead.PARAGRAPH
                    else -> Lead.SENTENCE
                }
                // A cancel only reaches a piece already in the engine. One that came while
                // this waited for a translation shows here, or at the first sound.
                gate.speaking {
                    isWanted(stream) && engine.synthesize(listOf(piece), request.speaker, request.language, request.seed, lead) { pcm, n ->
                        stream.append(pcm, n)
                        isWanted(stream)
                    }
                }
            }
            if (complete) {
                stream.finish()
                failure = null
                packing.execute {
                    // It has been spoken either way: a full disk costs the next listen, not this one.
                    runCatching { cache.put(request.key, stream.withBytes(packer::pack)) }
                        .onFailure { Log.w(TAG, "not cached", it) }
                }
            } else {
                stream.abort()
            }
        } catch (e: Exception) {
            Log.w(TAG, "synthesis failed", e)
            val reason = e as? AppException ?: AppException(ErrorCode.TTS_FAILED, e.message, e)
            failure = reason
            stream.fail(reason)
        }
    }

    /** Passages to be spoken in one go, and the sound of each as soon as it is known to be over. */
    private inner class Take(val passages: List<SpeechRequest>) : PcmSink {
        val made = Channel<ByteArray>(Channel.UNLIMITED)
        /** Nobody waits for it any more. Guarded by [lock]. */
        var dropped = false
        /** How many are done. */
        var count = 0
            private set
        private val pcm = ByteArrayOutputStream()
        /** The bytes of this go already sent off. */
        private var sent = 0

        fun begin() {
            pcm.reset()
            sent = 0
        }

        override fun onPcm(pcm: ShortArray, count: Int): Boolean {
            for (i in 0 until count) {
                this.pcm.write(pcm[i].toInt())
                this.pcm.write(pcm[i].toInt() shr 8)
            }
            return isWanted(this)
        }

        override fun onPassage(end: Int) {
            val heard = pcm.toByteArray()
            val length = end * 2 - sent
            made.trySend(heard.copyOf(length))
            count++
            sent += length
            pcm.reset()
            pcm.write(heard, length, heard.size - length)
        }

        /** What is left is the last one. */
        fun finish() {
            made.trySend(pcm.toByteArray())
            made.close()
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

    internal fun append(pcm: ByteArray, count: Int) = lock.withLock {
        ensure(size + count)
        System.arraycopy(pcm, 0, data, size, count)
        size += count
        grew.signalAll()
    }

    internal fun appendSilence(ms: Int) = lock.withLock {
        val bytes = NativeTts.SAMPLE_RATE * ms / 1000 * 2
        ensure(size + bytes)
        size += bytes
        grew.signalAll()
    }

    /** Once it is finished, when nothing changes any more: readers need not wait for [block]. */
    internal fun <T> withBytes(block: (ByteArray, Int) -> T): T {
        val (bytes, length) = lock.withLock { data to size }
        return block(bytes, length)
    }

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
