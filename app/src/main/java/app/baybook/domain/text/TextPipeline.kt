package app.baybook.domain.text

/**
 * Which revision of the text pipeline a book on the shelf was indexed with.
 *
 * `sentenceCount` is counted once at import, and the sentence index is what reading
 * position, synthesised audio and the highlight are all addressed by — so any change
 * to how text is extracted, normalised or split silently invalidates every book
 * already imported. Nothing crashes; the progress bar is just quietly wrong and the
 * highlight drifts away from the voice.
 *
 * Bump this in the same commit as such a change and the shelf reindexes itself on
 * next open. Forget to, and the only way back is asking the reader to delete the book
 * and import it again.
 *
 * 1: first tracked revision. The paragraph break is absorbed into the sentence before
 *    it rather than becoming a blank sentence of its own, and page numbers, footnote
 *    markers and footnote bodies are dropped before they reach the text.
 * 2: a sentence with nothing to say — a scene divider, a leftover mark — is sent as it
 *    cleans, empty and all, instead of being turned into a comma the model cannot say
 *    either.
 * 3: every format goes through one cleaner (`domain/book/BookCleaner`) at import:
 *    front and back matter, notes, site stamps and vote requests come out, and each
 *    chapter is stored as plain text, one paragraph a line.
 */
object TextPipeline {
    const val VERSION = 3
}
