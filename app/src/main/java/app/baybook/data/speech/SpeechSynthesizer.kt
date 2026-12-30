package app.baybook.data.speech

import android.util.Log
import app.baybook.data.repository.SettingsStore
import app.baybook.domain.error.AppException
import app.baybook.domain.error.ErrorCode
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.locks.ReentrantLock
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.concurrent.thread
import kotlin.concurrent.withLock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/**
 * A passage's sound for whoever listens: from what they saved, from what was heard lately,
 * or made now.
 *
 * There is no prefetch list and no plan. The player already reads ahead — ExoPlayer
 * buffers the next items of the playlist while the current one plays — so whatever it
 * opens is, by construction, what is needed next. The rules are only these:
 *
 *  - The most recent request goes first. Tapping a paragraph far ahead opens it while
 *    the old position may still be being made; the new one is what the reader wants.
 *  - Work nobody is reading any more is stopped. When the player abandons a passage
 *    (a jump, a chapter change) it closes the stream, and the voice stops within a frame.
 *  - A finished passage goes into the cache, so the next time it is a file.
 *
 * It never steps aside for the screen: sharing the processor between synthesis and the
 * page is the system scheduler's job, and the UI thread already outranks this one.
 */
@Singleton
class SpeechSynthesizer @Inject constructor(
    private val voice: Voice,
    private val gate: InferenceGate,
    private val saved: SavedSpeechFiles,
    private val cache: SpeechCache,
    private val packer: SpeechPacker,
    private val settings: SettingsStore,
) {
    private val lock = ReentrantLock()
    private val asked = lock.newCondition()

    /** Not yet begun, in order of the latest request; the last is next. */
    private val queue = LinkedHashMap<String, SpeechStream>()
    private var running: SpeechStream? = null

    /** Packs what was made and unpacks what is wanted, beside the voice so that neither waits. */
    private val packing = Executors.newCachedThreadPool { Thread(it, "speech-pack").apply { isDaemon = true } }

    init {
        thread(isDaemon = true, name = "speech") { while (true) speak(next()) }
    }

    fun open(request: SpeechRequest): SpeechStream {
        saved.get(request)?.let { return unpacked(request, it) }
        // A voice's sample is of no book, and is made either way.
        if (request.shelf != null && runBlocking { settings.savedSpeechOnly.first() }) throw AppException(ErrorCode.SPEECH_NOT_SAVED)
        cache.get(request.key)?.let { return unpacked(request, it) }
        lock.withLock {
            // The player may open a passage anew before it lets go of the old one.
            running?.takeIf { it.request.key == request.key }?.let { return it.apply { readers++ } }
            val stream = queue.remove(request.key) ?: SpeechStream(request)
            stream.readers++
            queue[request.key] = stream
            asked.signal()
            return stream
        }
    }

    fun close(stream: SpeechStream) = lock.withLock {
        stream.readers--
        if (stream.readers == 0) queue.remove(stream.request.key, stream)
    }

    private fun unpacked(request: SpeechRequest, file: File) = SpeechStream(request).also { stream ->
        packing.execute {
            try {
                packer.unpack(file.readBytes(), stream::append)
                stream.finish()
            } catch (e: Exception) {
                Log.w(TAG, "cannot unpack", e)
                stream.fail(IOException(e))
            }
        }
    }

    private fun next(): SpeechStream = lock.withLock {
        while (queue.isEmpty()) asked.await()
        queue.remove(queue.keys.last())!!.also { running = it }
    }

    private fun speak(stream: SpeechStream) {
        val sink = object : PcmSink {
            override fun isWanted() = lock.withLock { stream.readers > 0 }
            override fun onPcm(pcm: ByteArray) = stream.append(pcm)
        }
        val failure = try {
            val done = gate.take(Turn.LISTENING) { sink.isWanted() && voice.say(listOf(stream.request), sink) }
            // Not a failure to tell anyone of: a player that came back meanwhile asks again.
            if (done) null else IOException("stopped")
        } catch (e: Exception) {
            Log.w(TAG, "synthesis failed", e)
            e as? AppException ?: AppException(ErrorCode.TTS_FAILED, e.message, e)
        }
        // First, so that nobody joins a stream that is over.
        lock.withLock { running = null }
        if (failure != null) return stream.fail(failure)
        stream.finish()
        packing.execute {
            // It has been spoken either way: a full disk costs the next listen, not this one.
            runCatching { cache.put(stream.request.key, packer.pack(stream.bytes())) }.onFailure { Log.w(TAG, "not cached", it) }
        }
    }

    private companion object {
        const val TAG = "SpeechSynthesizer"
    }
}
