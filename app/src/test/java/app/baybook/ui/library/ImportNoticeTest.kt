package app.baybook.ui.library

import app.baybook.R
import app.baybook.domain.error.ErrorCode.BOOK_DUPLICATE
import app.baybook.domain.error.ErrorCode.BOOK_MALFORMED
import app.baybook.domain.error.ErrorCode.BOOK_UNSUPPORTED
import app.baybook.domain.error.ErrorCode.DISK_FULL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ImportNoticeTest {
    @Test fun `books that arrived need no words`() {
        assertNull(importNotice(emptyList(), 12))
        assertNull(importNotice(listOf(BOOK_DUPLICATE, BOOK_DUPLICATE), 12))
    }

    @Test fun `one reason for all of them is told`() {
        assertEquals(R.string.error_book_malformed, importNotice(listOf(BOOK_MALFORMED), 1)?.text)
        assertEquals(R.string.error_book_duplicate, importNotice(listOf(BOOK_DUPLICATE, BOOK_DUPLICATE), 2)?.text)
        assertEquals(R.string.error_disk_full, importNotice(listOf(BOOK_MALFORMED, DISK_FULL), 12)?.text)
    }

    @Test fun `otherwise how many were left out`() {
        val failures = listOf(BOOK_UNSUPPORTED, BOOK_MALFORMED, BOOK_DUPLICATE)
        assertEquals(ImportNotice(R.string.import_left_out, listOf(12, 2)), importNotice(failures, 12))
    }
}
