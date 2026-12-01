package com.quackify.backend.model

enum class RecentItemKind { TRACK, PLAYLIST, ARTIST }

data class RecentItem(
    val uri: String,
    val kind: RecentItemKind,
    val title: String,
    val subtitle: String,
    val imageUrl: String,
    val addedAtMs: Long,
    val explicit: Boolean = false,
    val durationMs: Long = 0L,
    val albumUri: String = "",
    val artistUris: List<String> = emptyList(),
)
