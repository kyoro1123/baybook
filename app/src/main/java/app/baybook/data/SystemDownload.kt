package app.baybook.data

import android.app.DownloadManager
import androidx.core.net.toUri
import java.io.File

/** A download as the system reports it. [file] is where it actually landed: not always the name asked for. */
class SystemDownload(val status: Int, val reason: Int, val bytes: Long, val total: Long, val file: File?)

/** Null when there is no such download: it was cancelled or cleared from the system's own list. */
fun DownloadManager.find(id: Long): SystemDownload? = query(DownloadManager.Query().setFilterById(id))?.use {
    if (!it.moveToFirst()) return null
    SystemDownload(
        status = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
        reason = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON)),
        bytes = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
        total = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)),
        file = it.getString(it.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI))?.toUri()?.path?.let(::File),
    )
}
