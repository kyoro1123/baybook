package app.baybook.domain.book

/**
 * A book as a format reader found it, before anything is cleaned.
 *
 * Every format — EPUB, MOBI/AZW3, plain text — is read into this one shape, so that
 * cleaning and layout ([BookCleaner]) are written once and a new format only has to
 * say what its file contains. Readers translate markup into structure here (a heading
 * is a [Block.Heading], a `<hr>` a [Block.Break]) and drop only what the markup itself
 * declares unspoken; judging the words is the cleaner's job.
 */
data class SourceBook(
    val title: String,
    val author: String?,
    val cover: Cover?,
    val chapters: List<SourceChapter>,
)

class Cover(val bytes: ByteArray, val extension: String)

data class SourceChapter(
    /**
     * Stable across re-imports of the same file: reading progress is stored against it,
     * and a book re-cleaned by a newer pipeline must land the reader back where they were.
     */
    val id: String,
    val title: String,
    val blocks: List<Block>,
    /** The file itself says nobody reads this aloud: a table of contents, a copyright page, an index. */
    val skip: Boolean = false,
    /** What the table of contents files it under: a volume, one book of several. */
    val part: String = "",
)

sealed interface Block {
    val text: String

    data class Heading(override val text: String) : Block
    data class Para(override val text: String) : Block

    /** A scene break: drawn as a small divider and heard as a pause, never read out. */
    data object Break : Block {
        override val text: String get() = SCENE_BREAK
    }

    companion object {
        /** How a scene break is written into the stored text, whatever the book used. */
        const val SCENE_BREAK = "⁂"
    }
}
