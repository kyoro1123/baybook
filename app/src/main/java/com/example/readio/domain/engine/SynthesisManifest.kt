package com.example.readio.domain.engine

import kotlinx.serialization.Serializable

/**
 * What sits in one chapter's cache directory.
 *
 * Per-sentence durations rather than absolute timestamps: start offsets are a prefix
 * sum away, and a single sequence cannot fall out of step with itself. The manifest
 * records its own [audioKey] so the artifact states which voice made it, instead of
 * that being inferred from where it happens to be filed.
 *
 * Nothing here mentions display chunks — chunk size is a reading preference, and
 * baking it into an audio artifact would invalidate the artifact the moment it changed.
 */
@Serializable
data class SynthesisManifest(
    val version: Int = 3,
    val audioKey: String,
    val audioFileName: String,
    val durations: List<Long>,
) {
    /** Start time of each sentence, in order. */
    fun sentenceStartsMs(): LongArray {
        val starts = LongArray(durations.size)
        var running = 0L
        durations.forEachIndexed { index, duration ->
            starts[index] = running
            running += duration
        }
        return starts
    }
}
