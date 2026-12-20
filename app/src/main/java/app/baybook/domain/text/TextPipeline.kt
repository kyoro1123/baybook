package app.baybook.domain.text

/**
 * Which revision of the text pipeline (format readers, `domain/book/BookCleaner`,
 * sentence splitting) a book on the shelf was cleaned with.
 *
 * `sentenceCount` is counted once at import, and the sentence index is what reading
 * position, synthesised audio and the highlight are all addressed by — so any change
 * to how text is extracted, cleaned or split silently invalidates every book already
 * imported. Nothing crashes; the progress bar is just quietly wrong and the highlight
 * drifts away from the voice.
 *
 * Bump this in the same commit as such a change and the shelf re-cleans itself from
 * the original files on next open. Grouping sentences into chunks does not count.
 *
 * 1: the 2.0 baseline.
 */
object TextPipeline {
    const val VERSION = 1
}
