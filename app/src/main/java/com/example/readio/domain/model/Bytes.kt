package com.example.readio.domain.model

/**
 * Bytes as the number people are shown.
 *
 * The division was written out at six call sites across four files, which is six
 * chances for one of them to drift into 1000 or to lose the rounding. Cache sizes are
 * only ever quoted to decide whether something is worth keeping, so whole megabytes are
 * the entire useful precision.
 */
val Long.megabytes: Long get() = this / (1024 * 1024)
