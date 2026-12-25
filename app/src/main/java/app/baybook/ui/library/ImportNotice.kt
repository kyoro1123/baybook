package app.baybook.ui.library

import androidx.annotation.StringRes
import app.baybook.R
import app.baybook.domain.error.ErrorCode
import app.baybook.ui.error.describe

/** Which file of how many is being imported. */
data class ImportProgress(val at: Int, val total: Int)

/** What did not work out, as a string and what goes into it. */
data class ImportNotice(@param:StringRes val text: Int, val args: List<Any> = emptyList())

/**
 * One notice for a whole import of [total] files, and only when there is something to say:
 * books that arrived show by themselves. When every file met the same end, the reason;
 * otherwise how many were left out. Books already here are not counted as such: choosing a
 * whole folder again for the new ones in it is a normal thing to do.
 */
internal fun importNotice(failures: List<ErrorCode>, total: Int): ImportNotice? {
    if (ErrorCode.DISK_FULL in failures) return ImportNotice(ErrorCode.DISK_FULL.describe())
    if (failures.size == total && failures.distinct().size == 1) return ImportNotice(failures[0].describe())
    val left = failures.count { it != ErrorCode.BOOK_DUPLICATE }
    return if (left == 0) null else ImportNotice(R.string.import_left_out, listOf(total, left))
}
