package com.jjchess.assistant

/** Xiangqi board: 10 ranks by 9 files. Piece letters follow the common Xiangqi FEN convention. */
class BoardPosition {
    private val squares = Array(RANKS) { CharArray(FILES) { EMPTY } }

    var redToMove: Boolean = true
        private set

    fun pieceAt(rank: Int, file: Int): Char {
        require(rank in 0 until RANKS && file in 0 until FILES)
        return squares[rank][file]
    }

    fun place(rank: Int, file: Int, piece: Char) {
        require(rank in 0 until RANKS && file in 0 until FILES)
        require(piece == EMPTY || piece in PIECES)
        squares[rank][file] = piece
    }

    fun clear() {
        for (rank in 0 until RANKS) squares[rank].fill(EMPTY)
    }

    fun copyFrom(other: BoardPosition) {
        clear()
        for (rank in 0 until RANKS) {
            for (file in 0 until FILES) {
                squares[rank][file] = other.pieceAt(rank, file)
            }
        }
        redToMove = other.redToMove
    }

    fun setInitialPosition() {
        clear()
        val backRank = "rnbakabnr"
        for (file in 0 until FILES) {
            place(0, file, backRank[file])
            place(9, file, backRank[file].uppercaseChar())
        }
        for (file in listOf(1, 7)) {
            place(2, file, 'c')
            place(7, file, 'C')
        }
        for (file in listOf(0, 2, 4, 6, 8)) {
            place(3, file, 'p')
            place(6, file, 'P')
        }
        redToMove = true
    }

    fun setRedToMove(red: Boolean) {
        redToMove = red
    }

    fun toFen(): String {
        val placement = (0 until RANKS).joinToString("/") { rank ->
            buildString {
                var emptyCount = 0
                for (file in 0 until FILES) {
                    val piece = squares[rank][file]
                    if (piece == EMPTY) {
                        emptyCount++
                    } else {
                        if (emptyCount > 0) append(emptyCount)
                        append(piece)
                        emptyCount = 0
                    }
                }
                if (emptyCount > 0) append(emptyCount)
            }
        }
        return "$placement ${if (redToMove) "w" else "b"} - - 0 1"
    }

    companion object {
        const val RANKS = 10
        const val FILES = 9
        const val EMPTY = '.'
        val PIECES = setOf('K', 'A', 'B', 'N', 'R', 'C', 'P', 'k', 'a', 'b', 'n', 'r', 'c', 'p')
    }
}
