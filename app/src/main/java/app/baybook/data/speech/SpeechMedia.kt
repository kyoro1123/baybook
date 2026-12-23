package app.baybook.data.speech

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import java.io.IOException
import java.io.RandomAccessFile

/**
 * How a `speech://` media item becomes sound in ExoPlayer: a data source that asks the
 * synthesizer, and an extractor for the raw PCM it returns. Used by the playback
 * service and by voice previews alike.
 */
@OptIn(UnstableApi::class)
fun speechMediaSourceFactory(synthesizer: SpeechSynthesizer): MediaSource.Factory =
    ProgressiveMediaSource.Factory(
        { SpeechDataSource(synthesizer) },
        ExtractorsFactory { arrayOf(SpeechExtractor()) },
    )

/**
 * A chunk's bytes: the cached file when it exists, otherwise the live stream, which
 * blocks [read] until the model has produced more. A blocked read is what ExoPlayer
 * shows as buffering — the player needs no idea that the audio is being made.
 */
@OptIn(UnstableApi::class)
class SpeechDataSource(private val synthesizer: SpeechSynthesizer) : BaseDataSource(false) {
    private var uri: Uri? = null
    private var file: RandomAccessFile? = null
    private var stream: SpeechStream? = null
    private var position = 0L

    override fun open(dataSpec: DataSpec): Long {
        val request = SpeechRequest.fromUri(dataSpec.uri.toString())
            ?: throw IOException("not a speech uri: ${dataSpec.uri}")
        uri = dataSpec.uri
        transferInitializing(dataSpec)
        position = dataSpec.position
        val length = when (val source = synthesizer.open(request)) {
            is SpeechSynthesizer.Source.Cached -> {
                val f = RandomAccessFile(source.file, "r")
                f.seek(position)
                file = f
                f.length() - position
            }
            is SpeechSynthesizer.Source.Live -> {
                stream = source.stream
                C.LENGTH_UNSET.toLong()
            }
        }
        transferStarted(dataSpec)
        return length
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        val n = file?.read(buffer, offset, length)
            ?: stream?.read(position, buffer, offset, length)
            ?: return C.RESULT_END_OF_INPUT
        if (n < 0) return C.RESULT_END_OF_INPUT
        position += n
        bytesTransferred(n)
        return n
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        file?.close()
        file = null
        stream?.let(synthesizer::close)
        stream = null
        if (uri != null) transferEnded()
        uri = null
    }
}

/**
 * Raw 16-bit mono PCM at [NativeTts.SAMPLE_RATE] with no header. WAV would need its length up front,
 * which a chunk still being spoken does not have; a made-up length becomes a
 * made-up duration on the lock screen. The true one is reported as soon as it is known:
 * at once for a cached chunk, and when the model has finished for a live one, which is
 * usually before its turn to be heard. Until then the player takes it for a live
 * broadcast, and the system's controls show 00:00.
 */
@OptIn(UnstableApi::class)
class SpeechExtractor : Extractor {
    private lateinit var extractorOutput: ExtractorOutput
    private lateinit var output: TrackOutput
    private var startUs = 0L
    private var samples = 0L
    private var pending = 0

    override fun sniff(input: ExtractorInput): Boolean = true

    override fun init(output: ExtractorOutput) {
        extractorOutput = output
        this.output = output.track(0, C.TRACK_TYPE_AUDIO)
        this.output.format(
            Format.Builder()
                .setSampleMimeType(MimeTypes.AUDIO_RAW)
                .setChannelCount(1)
                .setSampleRate(NativeTts.SAMPLE_RATE)
                .setPcmEncoding(C.ENCODING_PCM_16BIT)
                .build()
        )
        output.endTracks()
        output.seekMap(SeekMap.Unseekable(C.TIME_UNSET))
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        val n = output.sampleData(input, CHUNK_BYTES, true)
        if (n == C.RESULT_END_OF_INPUT) {
            emit(pending - pending % 2)
            extractorOutput.seekMap(SeekMap.Unseekable(startUs + durationUs(samples)))
            return Extractor.RESULT_END_OF_INPUT
        }
        pending += n
        // Whole samples only; an odd trailing byte waits for its other half.
        emit(pending - pending % 2)
        return Extractor.RESULT_CONTINUE
    }

    private fun emit(bytes: Int) {
        if (bytes <= 0) return
        val timeUs = startUs + durationUs(samples)
        output.sampleMetadata(timeUs, C.BUFFER_FLAG_KEY_FRAME, bytes, pending - bytes, null)
        samples += bytes / 2
        pending -= bytes
    }

    private fun durationUs(samples: Long) = samples * 1_000_000L / NativeTts.SAMPLE_RATE

    override fun seek(position: Long, timeUs: Long) {
        startUs = timeUs
        samples = 0
        pending = 0
    }

    override fun release() = Unit

    private companion object {
        /** About 85 ms: small enough that streamed audio reaches the player promptly. */
        const val CHUNK_BYTES = 4096
    }
}
