package com.jjchess.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
        assertEquals("rnbakabnr/9/1c5c1/p1p1p1p1p/9/P8/2P1P1P1P/1C5C1/9/RNBAKABNR b - - 0 1", position.toFen())
    }

    @Test
    fun recognizedSingleMoveInfersNextSideToMove() {
        val previous = BoardPosition().apply { setInitialPosition() }
        val next = BoardPosition().apply {
            copyFrom(previous)
            assertEquals(MoveResult.MOVED, movePiece(6, 0, 5, 0))
        }

        assertEquals(false, previous.inferNextSideToMove(next))

        val afterBlackMove = BoardPosition().apply {
            copyFrom(next)
            assertEquals(MoveResult.MOVED, movePiece(3, 0, 4, 0))
        }
        assertEquals(true, next.inferNextSideToMove(afterBlackMove))
    }

    @Test
    fun unchangedRecognitionDoesNotChangeSideToMove() {
        val previous = BoardPosition().apply { setInitialPosition() }
        val next = BoardPosition().apply { copyFrom(previous) }

        assertNull(previous.inferNextSideToMove(next))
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

    @Test
    fun horseCanMoveWhenItsLegIsClear() {
        val position = BoardPosition().apply { setInitialPosition() }

        assertEquals(MoveResult.MOVED, position.movePiece(9, 1, 7, 2))
    }

    @Test
    fun cannonCaptureRequiresExactlyOneScreen() {
        val position = kingsWithScreen().apply {
            place(5, 0, 'C')
            place(5, 1, 'P')
            place(5, 3, 'p')
        }

        assertEquals(MoveResult.CAPTURED, position.movePiece(5, 0, 5, 3))
    }

    @Test
    fun cannonCannotCaptureWithoutAScreen() {
        val position = kingsWithScreen().apply {
            place(5, 0, 'C')
            place(5, 3, 'p')
        }

        assertEquals(MoveResult.ILLEGAL, position.movePiece(5, 0, 5, 3))
    }

    @Test
    fun advisorMovesDiagonallyInsidePalace() {
        val position = BoardPosition().apply { setInitialPosition() }

        assertEquals(MoveResult.MOVED, position.movePiece(9, 3, 8, 4))
    }

    @Test
    fun kingMovesOneStepInsidePalace() {
        val position = BoardPosition().apply { setInitialPosition() }

        assertEquals(MoveResult.MOVED, position.movePiece(9, 4, 8, 4))
    }

    @Test
    fun elephantCannotCrossRiver() {
        val position = BoardPosition().apply { setInitialPosition() }

        assertEquals(MoveResult.MOVED, position.movePiece(9, 2, 7, 4))
        position.setRedToMove(true)
        assertEquals(MoveResult.MOVED, position.movePiece(7, 4, 5, 2))
        position.setRedToMove(true)
        assertEquals(MoveResult.ILLEGAL, position.movePiece(5, 2, 3, 0))
    }

    @Test
    fun crossedPawnMayMoveSideways() {
        val position = BoardPosition().apply { setInitialPosition() }
        assertEquals(MoveResult.MOVED, position.movePiece(6, 0, 5, 0))
        assertEquals(MoveResult.MOVED, position.movePiece(3, 8, 4, 8))
        assertEquals(MoveResult.MOVED, position.movePiece(5, 0, 4, 0))
        position.setRedToMove(true)

        assertEquals(MoveResult.MOVED, position.movePiece(4, 0, 4, 1))
    }

    @Test
    fun rookCanCaptureAndReportsCapture() {
        val position = kingsWithScreen().apply {
            place(5, 0, 'R')
            place(5, 3, 'p')
        }

        assertEquals(MoveResult.CAPTURED, position.movePiece(5, 0, 5, 3))
        assertEquals('R', position.pieceAt(5, 3))
        assertEquals(BoardPosition.EMPTY, position.pieceAt(5, 0))
        assertEquals(false, position.redToMove)
    }

    @Test
    fun cannotExposeOwnKingToFlyingGeneral() {
        val position = kingsWithScreen()
        val before = position.toFen()

        assertEquals(MoveResult.ILLEGAL, position.movePiece(4, 4, 4, 5))
        assertEquals(before, position.toFen())
    }

    private fun kingsWithScreen() = BoardPosition().apply {
        place(0, 4, 'k')
        place(9, 4, 'K')
        place(4, 4, 'P')
        setRedToMove(true)
    }
}
