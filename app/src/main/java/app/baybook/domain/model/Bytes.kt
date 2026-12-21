package app.baybook.domain.model

/**
 * Bytes as the number people are shown. Sizes are only quoted to decide whether
 * something is worth keeping, so whole megabytes (of 1024²) are all the precision needed.
 */
val Long.megabytes: Long get() = this / (1024 * 1024)
