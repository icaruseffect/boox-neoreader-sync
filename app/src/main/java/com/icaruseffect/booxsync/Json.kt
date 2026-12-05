package com.icaruseffect.booxsync

internal object Json {

    fun escape(value: String): String = buildString {
        for (c in value) {
            when (c) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
            }
        }
    }

    fun progressBody(
        document: String,
        progress: String,
        percentage: Double,
        device: String,
        deviceId: String
    ): String = buildString {
        append("{\"document\":\"").append(escape(document))
        append("\",\"progress\":\"").append(escape(progress))
        append("\",\"percentage\":").append(percentage.coerceIn(0.0, 1.0).toString())
        append(",\"device\":\"").append(escape(device))
        append("\",\"device_id\":\"").append(escape(deviceId))
        append("\"}")
    }

    fun registerBody(username: String, passwordKey: String): String =
        "{\"username\":\"${escape(username)}\",\"password\":\"${escape(passwordKey)}\"}"
}
