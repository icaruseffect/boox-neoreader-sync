package com.icaruseffect.booxsync

import java.security.MessageDigest

object Md5Util {

    fun md5Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("MD5").digest(bytes).toHexString()

    fun md5Hex(text: String): String = md5Hex(text.toByteArray(Charsets.UTF_8))
}
