package app.baybook.data.speech

import java.io.ByteArrayOutputStream
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.runInterruptible

/** Speech made to be kept, in the time neither listening nor translating needs. */
class SpeechRecorder @Inject constructor(
    private val voice: Voice,
    private val gate: InferenceGate,
) {
    /**
     * [passages], which follow one another, said in one go: the PCM of each as it is done. It
     * ends early when something more urgent came: what is in hand is dropped, a few seconds of
     * work against someone who waits, and is to be asked for again.
     */
    fun record(passages: List<SpeechRequest>): Flow<ByteArray> = channelFlow {
        var done = 0
        fun goesOn() = isActive && !gate.isWantedBefore(Turn.SAVING)
        /** False when it lost its way. Told from an interruption while who interrupts still waits: a moment later nobody does. */
        fun say(passages: List<SpeechRequest>) = gate.take(Turn.SAVING) {
            voice.say(passages, object : PcmSink {
                private val sound = ByteArrayOutputStream()
                private var start = 0

                override fun isWanted() = goesOn()
                override fun onPcm(pcm: ByteArray) = sound.write(pcm, 0, pcm.size)
                override fun onPassage(end: Int) {
                    trySend(sound.toByteArray().copyOfRange(start, end))
                    start = end
                    done++
                }
            }) || !goesOn()
        }
        runInterruptible(Dispatchers.IO) {
            // One it could not get through among the others is said alone, as it is when listening.
            if (!say(passages)) say(listOf(passages[done]))
        }
    }.buffer(Channel.UNLIMITED)
}
