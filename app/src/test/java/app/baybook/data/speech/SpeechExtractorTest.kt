package app.baybook.data.speech

import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream

@RunWith(RobolectricTestRunner::class)
class SpeechExtractorTest {

    @Test
    fun `a chunk made on the spot says how long it is once it is finished`() {
        val durations = mutableListOf<Long>()
        val track = object : TrackOutput {
            override fun format(format: Format) = Unit
            override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int =
                input.read(ByteArray(length), 0, length)
            override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) = Unit
            override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) = Unit
        }
        val output = object : ExtractorOutput {
            override fun track(id: Int, type: Int) = track
            override fun endTracks() = Unit
            override fun seekMap(seekMap: SeekMap) { durations += seekMap.durationUs }
        }
        val threeSeconds = ByteArrayInputStream(ByteArray(3 * 2 * NativeTts.SAMPLE_RATE))
        val input = DefaultExtractorInput({ buffer, offset, length -> threeSeconds.read(buffer, offset, length) }, 0, C.LENGTH_UNSET.toLong())

        val extractor = SpeechExtractor().apply { init(output) }
        while (extractor.read(input, PositionHolder()) != Extractor.RESULT_END_OF_INPUT) Unit

        assertEquals(listOf(C.TIME_UNSET, 3_000_000L), durations)
    }
}
