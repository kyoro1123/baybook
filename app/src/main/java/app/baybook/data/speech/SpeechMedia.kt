package app.baybook.data.speech

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import app.baybook.domain.error.AppException
import app.baybook.domain.error.ErrorCode
import java.io.IOException

/**
 * A player for the voice, the book's and a voice sample's alike: a `speech://` item becomes
 * sound through a data source that asks the synthesizer and an extractor for the raw PCM.
 *
 * A failure the reader has to be told of is not tried again here: see [errorCodeOf].
 *
 * It takes audio focus, so the system keeps to one sound at a time: a phone call or another
 * app starting to play pauses it, and a voice sample pauses the book.
 */
@OptIn(UnstableApi::class)
fun speechPlayer(context: Context, synthesizer: SpeechSynthesizer): ExoPlayer.Builder =
    ExoPlayer.Builder(context)
        .setMediaSourceFactory(
            ProgressiveMediaSource.Factory(
                { SpeechDataSource(synthesizer) },
                ExtractorsFactory { arrayOf(SpeechExtractor()) },
            ).setLoadErrorHandlingPolicy(object : DefaultLoadErrorHandlingPolicy() {
                override fun getRetryDelayMsFor(info: LoadErrorHandlingPolicy.LoadErrorInfo): Long =
                    if (info.exception is DataSourceException) C.TIME_UNSET else super.getRetryDelayMsFor(info)
            })
        )
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                .build(),
            /* handleAudioFocus = */ true,
        )

/** What the reader is to be told when a [speechPlayer] stopped: only a number gets through a media session. */
@OptIn(UnstableApi::class)
fun errorCodeOf(error: PlaybackException): ErrorCode =
    ErrorCode.entries.getOrNull(error.errorCode - PlaybackException.CUSTOM_ERROR_CODE_BASE) ?: ErrorCode.TTS_FAILED

@OptIn(UnstableApi::class)
private inline fun <T> numbered(block: () -> T): T = try {
    block()
} catch (e: AppException) {
    throw DataSourceException(e, PlaybackException.CUSTOM_ERROR_CODE_BASE + e.code.ordinal)
}

/**
 * A chunk's bytes, from a stream that blocks [read] until there are more, unpacked from a file
 * or produced by the model. A blocked read is what ExoPlayer
 * shows as buffering — the player needs no idea that the audio is being made.
 */
@OptIn(UnstableApi::class)
class SpeechDataSource(private val synthesizer: SpeechSynthesizer) : BaseDataSource(false) {
    private var uri: Uri? = null
    private var stream: SpeechStream? = null
    private var position = 0L

    override fun open(dataSpec: DataSpec): Long {
        val request = SpeechRequest.fromUri(dataSpec.uri.toString())
            ?: throw IOException("not a speech uri: ${dataSpec.uri}")
        uri = dataSpec.uri
        transferInitializing(dataSpec)
        position = dataSpec.position
        stream = numbered { synthesizer.open(request) }
        transferStarted(dataSpec)
        return C.LENGTH_UNSET.toLong()
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        val n = numbered { stream?.read(position, buffer, offset, length) } ?: return C.RESULT_END_OF_INPUT
        if (n < 0) return C.RESULT_END_OF_INPUT
        position += n
        bytesTransferred(n)
        return n
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        stream?.let(synthesizer::close)
        stream = null
        if (uri != null) transferEnded()
        uri = null
    }
}

/**
 * Raw 16-bit mono PCM at [NativeTts.SAMPLE_RATE] with no header. WAV would need its length up front,
 * which a chunk still being spoken does not have; a made-up length becomes a
 * made-up duration on the lock screen. The true one is reported at the end of the bytes,
 * which the player usually reaches before the chunk's turn to be heard. Until then it
 * takes the chunk for a live broadcast, and the system's controls show 00:00.
 */
@OptIn(UnstableApi::class)
class SpeechExtractor : Extractor {
    private lateinit var output: ExtractorOutput
    private lateinit var track: TrackOutput
    private var startUs = 0L
    private var samples = 0L
    private var pending = 0

    override fun sniff(input: ExtractorInput): Boolean = true

    override fun init(output: ExtractorOutput) {
        this.output = output
        track = output.track(0, C.TRACK_TYPE_AUDIO)
        track.format(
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
        val n = track.sampleData(input, CHUNK_BYTES, true)
        if (n == C.RESULT_END_OF_INPUT) {
            emit(pending - pending % 2)
            output.seekMap(SeekMap.Unseekable(startUs + durationUs(samples)))
            return Extractor.RESULT_END_OF_INPUT
        }
        pending += n
        // Whole samples only; an odd trailing byte waits for its other half.
        emit(pending - pending % 2)
        return Extractor.RESULT_CONTINUE
    }

    private fun emit(bytes: Int) {
        if (bytes <= 0) return
        track.sampleMetadata(startUs + durationUs(samples), C.BUFFER_FLAG_KEY_FRAME, bytes, pending - bytes, null)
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
