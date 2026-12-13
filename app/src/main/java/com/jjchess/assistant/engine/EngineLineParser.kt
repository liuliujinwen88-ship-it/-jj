package com.jjchess.assistant.engine

data class CandidateMove(
    val multipv: Int,
    val depth: Int,
    val score: String,
    val pv: String,
    val nodes: Long,
    val nps: Long
)

object EngineLineParser {
    fun parse(line: String): CandidateMove? {
        if (!line.startsWith("info ")) return null
        val fields = line.split(Regex("\\s+"))
        fun value(name: String): String? {
            val index = fields.indexOf(name)
            return if (index >= 0 && index + 1 < fields.size) fields[index + 1] else null
        }
        val depth = value("depth")?.toIntOrNull() ?: return null
        val multipv = value("multipv")?.toIntOrNull() ?: 1
        val scoreIndex = fields.indexOf("score")
        val score = if (scoreIndex >= 0) {
            val end = if (scoreIndex + 2 < fields.size && fields[scoreIndex + 1] in setOf("cp", "mate")) {
                scoreIndex + 3
            } else {
                scoreIndex + 2
            }
            fields.subList(scoreIndex + 1, end.coerceAtMost(fields.size)).joinToString(" ")
        } else ""
        val pvIndex = fields.indexOf("pv")
        val pv = if (pvIndex >= 0) fields.drop(pvIndex + 1).joinToString(" ") else ""
        return CandidateMove(
            multipv,
            depth,
            score,
            pv,
            value("nodes")?.toLongOrNull() ?: 0,
            value("nps")?.toLongOrNull() ?: 0
        )
    }

    fun parseBestmove(line: String): String? =
        if (line.startsWith("bestmove ")) line.substringAfter("bestmove ").substringBefore(' ') else null
}
