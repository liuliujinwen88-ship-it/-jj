package com.jjchess.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardPositionTest {
    @Test
    fun emptyPositionProducesTenRanksAndSideToMove() {
        val position = BoardPosition()
        val ranks = position.toFen().substringBefore(' ').split('/')

        assertEquals(10, ranks.size)
        assertTrue(ranks.all { it == "9" })
        assertEquals("w", position.toFen().split(' ')[1])
    }

    @Test
    fun placedPiecesUseCaseForSidesAndCompressEmptySquares() {
        val position = BoardPosition()
        position.place(0, 0, 'r')
        position.place(0, 8, 'R')
        position.setRedToMove(false)

        assertEquals("r7R/9/9/9/9/9/9/9/9/9 b - - 0 1", position.toFen())
    }

    @Test
    fun standardPositionHasExpectedPiecePlacement() {
        val position = BoardPosition()
        position.setInitialPosition()

        assertEquals("rnbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C5C1/9/RNBAKABNR w - - 0 1", position.toFen())
    }

    @Test
    fun legalPawnMoveUpdatesBoardAndSideToMove() {
        val position = BoardPosition().apply { setInitialPosition() }

        assertEquals(MoveResult.MOVED, position.movePiece(6, 0, 5, 0))
        assertEquals("rnbakabnr/9/1c5c1/p1p1p1p1p/9/P8/1P1P1P1P1/1C5C1/9/RNBAKABNR b - - 0 1", position.toFen())
    }

    @Test
    fun rejectsWrongSideAndIllegalPawnMoveWithoutChangingPosition() {
        val position = BoardPosition().apply { setInitialPosition() }
        val initialFen = position.toFen()

        assertEquals(MoveResult.ILLEGAL, position.movePiece(3, 0, 4, 0))
        assertEquals(MoveResult.ILLEGAL, position.movePiece(6, 0, 6, 1))
        assertEquals(initialFen, position.toFen())
    }

    @Test
    fun horseLegMustBeClear() {
        val position = BoardPosition().apply {
            setInitialPosition()
            place(8, 1, 'P')
        }

        assertEquals(MoveResult.ILLEGAL, position.movePiece(9, 1, 7, 2))
    }
}
