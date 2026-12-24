package app.baybook.data

import java.security.MessageDigest

/** SHA-1 of [text], in hex: the file name of something kept under what it was made from. */
fun sha1(text: String): String = MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).hex()

fun ByteArray.hex(): String = joinToString("") { "%02x".format(it) }
