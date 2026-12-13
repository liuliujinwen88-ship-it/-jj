package com.jjchess.assistant

import com.jjchess.assistant.engine.EngineLineParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EngineLineParserTest {
    @Test
    fun parsesPikafishMultiPvScoreAndPrincipalVariation() {
        val line = "info depth 18 seldepth 25 multipv 2 score cp -34 nodes 34812 nps 182400 pv b2e2 b7e7"

        val candidate = EngineLineParser.parse(line)

        assertEquals(2, candidate?.multipv)
        assertEquals(18, candidate?.depth)
        assertEquals("cp -34", candidate?.score)
        assertEquals("b2e2 b7e7", candidate?.pv)
        assertEquals(34812L, candidate?.nodes)
    }

    @Test
    fun parsesMateScoreAndBestMove() {
        val candidate = EngineLineParser.parse("info depth 9 multipv 1 score mate 3 pv a0a1")

        assertEquals("mate 3", candidate?.score)
        assertEquals("a0a1", candidate?.pv)
        assertEquals("a0a1", EngineLineParser.parseBestmove("bestmove a0a1 ponder a9a8"))
    }

    @Test
    fun ignoresUnrelatedEngineLines() {
        assertNull(EngineLineParser.parse("info string NNUE loaded"))
        assertNull(EngineLineParser.parseBestmove("info depth 1"))
    }
}
