package app.baybook.data.model

import androidx.annotation.StringRes
import app.baybook.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Where a model can come from; the reader picks, with each one's speed in front of them.
 * The same bytes everywhere — checked in 2026-12: same size and SHA-256 on all three —
 * and checked again on arrival.
 *
 * Hugging Face is mostly unreachable from China; ModelScope is its Chinese counterpart,
 * with a CDN inside the country, and carries both makers' own uploads; hf-mirror is a
 * volunteer mirror of Hugging Face, slow on big files but sometimes the only way.
 */
enum class ModelSource(@param:StringRes val label: Int) {
    MODELSCOPE(R.string.source_modelscope),
    HUGGINGFACE(R.string.source_huggingface),
    HF_MIRROR(R.string.source_hf_mirror);

    /**
     * ModelScope is read at master rather than at our pinned commit: its commits are its
     * own. The checksum is what keeps a re-upload there from changing the model.
     */
    fun url(file: ModelFile): String = when (this) {
        MODELSCOPE -> "https://modelscope.cn/models/${file.modelScopeRepo}/resolve/master/${file.repoPath}"
        HUGGINGFACE -> "https://huggingface.co/${file.repo}/resolve/${file.revision}/${file.repoPath}"
        HF_MIRROR -> "https://hf-mirror.com/${file.repo}/resolve/${file.revision}/${file.repoPath}"
    }
}

/**
 * Bytes per second from [url], or 0 if it does not answer. Real bytes for a moment rather
 * than a ping: a source can answer at once and then crawl.
 */
suspend fun measureSpeed(url: String): Long = withContext(Dispatchers.IO) {
    try {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = PROBE_TIMEOUT_MS
            readTimeout = PROBE_TIMEOUT_MS
            setRequestProperty("Range", "bytes=0-${PROBE_BYTES - 1}")
        }
        try {
            if (connection.responseCode !in 200..299) return@withContext 0
            val started = System.nanoTime()
            fun elapsedMs() = (System.nanoTime() - started) / 1_000_000
            var read = 0L
            val buffer = ByteArray(64 * 1024)
            while (read < PROBE_BYTES && elapsedMs() < PROBE_MS) {
                val n = connection.inputStream.read(buffer)
                if (n < 0) break
                read += n
            }
            read * 1000 / elapsedMs().coerceAtLeast(1)
        } finally {
            connection.disconnect()
        }
    } catch (_: IOException) {
        0
    }
}

private const val PROBE_BYTES = 4 * 1024 * 1024
private const val PROBE_MS = 3_000
private const val PROBE_TIMEOUT_MS = 6_000
