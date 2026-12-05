package com.icaruseffect.booxsync

object RowParser {

    private val rowPrefix = Regex("^Row:\\s*\\d+\\s+(.*)$")
    private val kvSeparator = Regex(", (?=[A-Za-z_]+=)")

    fun parseRow(line: String): Map<String, String>? {
        val match = rowPrefix.find(line.trim()) ?: return null
        val fields = linkedMapOf<String, String>()
        for (part in kvSeparator.split(match.groupValues[1])) {
            val eq = part.indexOf('=')
            if (eq <= 0) continue
            fields[part.substring(0, eq)] = part.substring(eq + 1)
        }
        return fields
    }

    fun parseRows(text: String): List<Map<String, String>> =
        text.lineSequence().mapNotNull { parseRow(it) }.toList()
}
