package app.baybook.data.speech

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

/** How speech is packed for keeping; apart from [SpeechCodec], which only runs on a phone. */
interface SpeechPacker {
    fun pack(pcm: ByteArray, length: Int): ByteArray

    /** Hands [sink] the sound as it comes, a buffer and how much of it. */
    fun unpack(packed: ByteArray, sink: (ByteArray, Int) -> Unit)
}

/**
 * Speech packed for keeping: AAC, a tenth of the raw size, by the coder every Android has.
 *
 * A passage comes back exactly as long as it went in, so the player needs no idea that it
 * was ever packed and one passage joins the next as it did before.
 *
 * A packed passage is its length in bytes unpacked, then each AAC frame after its size.
 */
object SpeechCodec : SpeechPacker {
    override fun pack(pcm: ByteArray, length: Int): ByteArray {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, NativeTts.SAMPLE_RATE, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
        }
        val frames = ByteArrayOutputStream(length / 8)
        val codec = MediaCodec.createByCodecName(ENCODER)
        var at = 0
        codec.run(format, MediaCodec.CONFIGURE_FLAG_ENCODE, feed = { buffer ->
            // As much silence after the end as the coder puts in front, to push the end out.
            val n = minOf(buffer.remaining(), length + LEAD_BYTES - at)
            val sound = minOf(n, length - at).coerceAtLeast(0)
            buffer.put(pcm, at.coerceAtMost(length), sound).put(ByteArray(n - sound))
            at += n
            n
        }) { buffer ->
            val n = buffer.remaining()
            frames.write(n shr 8)
            frames.write(n)
            frames.write(ByteArray(n).also(buffer::get))
        }
        return ByteBuffer.allocate(Int.SIZE_BYTES + frames.size()).putInt(length).put(frames.toByteArray()).array()
    }

    override fun unpack(packed: ByteArray, sink: (ByteArray, Int) -> Unit) {
        val input = ByteBuffer.wrap(packed)
        var left = input.getInt()
        var skip = LEAD_BYTES
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, NativeTts.SAMPLE_RATE, 1).apply {
            setByteBuffer("csd-0", ByteBuffer.wrap(CONFIG))
        }
        MediaCodec.createByCodecName(DECODER).run(format, 0, feed = { buffer ->
            if (!input.hasRemaining()) 0
            else {
                val n = (input.get().toInt() and 0xFF shl 8) or (input.get().toInt() and 0xFF)
                buffer.put(packed, input.position(), n)
                input.position(input.position() + n)
                n
            }
        }) { buffer ->
            val dropped = minOf(skip, buffer.remaining())
            skip -= dropped
            buffer.position(buffer.position() + dropped)
            val pcm = ByteArray(minOf(buffer.remaining(), left)).also(buffer::get)
            left -= pcm.size
            sink(pcm, pcm.size)
        }
    }

    /** One input frame at a time until [feed] gives nothing, and everything that comes out of it. */
    private fun MediaCodec.run(
        format: MediaFormat, flags: Int, feed: (ByteBuffer) -> Int, take: (ByteBuffer) -> Unit,
    ) = try {
        configure(format, null, null, flags)
        start()
        val info = MediaCodec.BufferInfo()
        var fed = false
        while (true) {
            if (!fed) {
                val i = dequeueInputBuffer(0)
                if (i >= 0) {
                    val n = feed(getInputBuffer(i)!!)
                    fed = n == 0
                    queueInputBuffer(i, 0, n, 0, if (fed) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                }
            }
            val o = dequeueOutputBuffer(info, if (fed) WAIT_US else 0)
            if (o < 0) continue
            // The set-up bytes come first; they are the same for every passage.
            if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                take(getOutputBuffer(o)!!.apply { position(info.offset).limit(info.offset + info.size) })
            }
            releaseOutputBuffer(o, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
        }
    } finally {
        release()
    }

    /** Android's own, by name: a maker's might put a different length of silence in front. */
    private const val ENCODER = "c2.android.aac.encoder"
    private const val DECODER = "c2.android.aac.decoder"

    /** Hears like the original up to 16 kHz; at 48 000 everything over 12 kHz was gone. */
    private const val BIT_RATE = 64_000

    /** The silence the coder puts in front: 2048 samples, measured, since it does not say. */
    private const val LEAD_BYTES = 2048 * 2
    private const val WAIT_US = 10_000L

    /** AAC-LC, 44.1 kHz, one channel. */
    private val CONFIG = byteArrayOf(0x12, 0x08)
}
