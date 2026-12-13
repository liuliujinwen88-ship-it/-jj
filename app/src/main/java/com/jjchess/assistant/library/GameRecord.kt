package com.jjchess.assistant.library

data class GameRecord(
    val title: String,
    val fen: String,
    val moves: String,
    val result: String,
    val source: String
)
