package com.icaruseffect.booxsync

data class Book(
    val id: String,
    val name: String?,
    val title: String?,
    val authors: String?,
    val type: String?,
    val progressRaw: String?,
    val readingStatus: Int,
    val lastAccess: Long,
    val path: String?
)
