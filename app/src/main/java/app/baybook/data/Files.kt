package app.baybook.data

import java.io.File
import java.security.MessageDigest

/** SHA-1 of [text], in hex: the file name of something kept under what it was made from. */
fun sha1(text: String): String = MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).hex()

fun ByteArray.hex(): String = joinToString("") { "%02x".format(it) }

/** The ending of a file still being written. */
const val PART = ".part"

/** Written beside its place and moved there: nobody ever sees half a file. */
fun File.writeWhole(bytes: ByteArray) {
    parentFile?.mkdirs()
    val part = File(path + PART)
    try {
        part.writeBytes(bytes)
        part.renameTo(this)
    } finally {
        part.delete()
    }
}
