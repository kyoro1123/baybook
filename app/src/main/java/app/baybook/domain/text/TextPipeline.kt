package app.baybook.domain.text

/**
 * Which revision of the text pipeline (format readers, `domain/book/BookCleaner`,
 * sentence splitting) a book on the shelf was cleaned with.
 *
 * `sentenceCount` is counted once at import, and the sentence index is what reading
 * positions are stored as — so any change to how text is extracted, cleaned or split
 * silently invalidates every book already imported. Nothing crashes; the progress bar
 * is just quietly wrong and a saved place lands somewhere else.
 *
 * Bump this in the same commit as such a change and the shelf re-cleans itself from
 * the original files on next open. Grouping sentences into chunks does not count.
 *
 * 1: the 2.0 baseline.
 * 2: an overlong sentence is cut at a clause by size, so that it fits in one chunk.
 * 3: a long quotation is cut at the full stops inside it, and a sentence stays whole
 *    up to a screenful.
 * 4: straight quotation marks count as quotation marks, an apostrophe does not close
 *    one, and "Oh! what fun" and "那个……我想" are one sentence; self-closed tags no
 *    longer swallow a page.
 * 5: an EPUB file holding several chapters is cut into them.
 * 6: contents pages made by hand, Chinese copyright data and notes marked 【1】 go; a file
 *    without a title is not named after its first sentence.
 * 7: chapters of the same name say which volume they are in; bare note numbers and
 *    copyright pages in traditional Chinese go.
 * 9: a book with no contents is cut at its own headings; volumes name repeated chapters.
 * 8: Kindle chapters are named by the book's own contents; more ways a TXT writes a heading.
 */
object TextPipeline {
    const val VERSION = 9
}
