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

    fun inferNextSideToMove(next: BoardPosition): Boolean? {
        var movingPiece = EMPTY
        var destinationRank = -1
        var destinationFile = -1
        var removedSquares = 0
        var addedSquares = 0
        for (rank in 0 until RANKS) {
            for (file in 0 until FILES) {
                val before = pieceAt(rank, file)
                val after = next.pieceAt(rank, file)
                if (before == after) continue
                when {
                    before != EMPTY && after == EMPTY -> {
                        movingPiece = before
                        removedSquares++
                    }
                    after != EMPTY -> {
                        destinationRank = rank
                        destinationFile = file
                        addedSquares++
                    }
                    else -> return null
                }
            }
        }
        if (removedSquares != 1 || addedSquares != 1 ||
            next.pieceAt(destinationRank, destinationFile) != movingPiece ||
            isRed(movingPiece) != redToMove
        ) return null
        return !redToMove
    }

    fun movePiece(fromRank: Int, fromFile: Int, toRank: Int, toFile: Int): MoveResult {
        if (fromRank !in 0 until RANKS || fromFile !in 0 until FILES ||
            toRank !in 0 until RANKS || toFile !in 0 until FILES ||
            (fromRank == toRank && fromFile == toFile)
        ) return MoveResult.ILLEGAL

        val piece = squares[fromRank][fromFile]
        val target = squares[toRank][toFile]
        if (piece == EMPTY || isRed(piece) != redToMove ||
            target != EMPTY && isRed(target) == redToMove ||
            target.lowercaseChar() == 'k'
        ) return MoveResult.ILLEGAL

        if (!canMove(piece, fromRank, fromFile, toRank, toFile)) return MoveResult.ILLEGAL

        squares[fromRank][fromFile] = EMPTY
        squares[toRank][toFile] = piece
        if (findKing(redToMove) == null || isInCheck(redToMove)) {
            squares[fromRank][fromFile] = piece
            squares[toRank][toFile] = target
            return MoveResult.ILLEGAL
        }

        redToMove = !redToMove
        return if (target == EMPTY) MoveResult.MOVED else MoveResult.CAPTURED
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

    private fun canMove(piece: Char, fromRank: Int, fromFile: Int, toRank: Int, toFile: Int): Boolean {
        val rankDelta = toRank - fromRank
        val fileDelta = toFile - fromFile
        val absRank = kotlin.math.abs(rankDelta)
        val absFile = kotlin.math.abs(fileDelta)
        val red = isRed(piece)

        return when (piece.lowercaseChar()) {
            'r' -> (rankDelta == 0 || fileDelta == 0) && countBetween(fromRank, fromFile, toRank, toFile) == 0
            'c' -> if (rankDelta != 0 && fileDelta != 0) false else {
                val screens = countBetween(fromRank, fromFile, toRank, toFile)
                if (squares[toRank][toFile] == EMPTY) screens == 0 else screens == 1
            }
            'n' -> when {
                absRank == 2 && absFile == 1 ->
                    squares[fromRank + rankDelta.sign()][fromFile] == EMPTY
                absRank == 1 && absFile == 2 ->
                    squares[fromRank][fromFile + fileDelta.sign()] == EMPTY
                else -> false
            }
            'b' -> absRank == 2 && absFile == 2 &&
                squares[fromRank + rankDelta.sign()][fromFile + fileDelta.sign()] == EMPTY &&
                if (red) toRank >= 5 else toRank <= 4
            'a' -> absRank == 1 && absFile == 1 && inPalace(red, fromRank, fromFile) &&
                inPalace(red, toRank, toFile)
            'k' -> {
                val flyingCapture = fileDelta == 0 && squares[toRank][toFile].lowercaseChar() == 'k' &&
                    countBetween(fromRank, fromFile, toRank, toFile) == 0
                flyingCapture || absRank + absFile == 1 &&
                    inPalace(red, fromRank, fromFile) && inPalace(red, toRank, toFile)
            }
            'p' -> if (red) {
                rankDelta == -1 && fileDelta == 0 ||
                    fromRank <= 4 && rankDelta == 0 && absFile == 1
            } else {
                rankDelta == 1 && fileDelta == 0 ||
                    fromRank >= 5 && rankDelta == 0 && absFile == 1
            }
            else -> false
        }
    }

    private fun isInCheck(red: Boolean): Boolean {
        val king = findKing(red) ?: return true
        return isSquareAttacked(king.first, king.second, !red)
    }

    private fun findKing(red: Boolean): Pair<Int, Int>? {
        val king = if (red) 'K' else 'k'
        for (rank in 0 until RANKS) {
            for (file in 0 until FILES) {
                if (squares[rank][file] == king) return rank to file
            }
        }
        return null
    }

    private fun isSquareAttacked(rank: Int, file: Int, byRed: Boolean): Boolean {
        for (fromRank in 0 until RANKS) {
            for (fromFile in 0 until FILES) {
                val piece = squares[fromRank][fromFile]
                if (piece == EMPTY || isRed(piece) != byRed) continue
                if (attacksSquare(piece, fromRank, fromFile, rank, file)) return true
            }
        }
        return false
    }

    private fun attacksSquare(piece: Char, fromRank: Int, fromFile: Int, rank: Int, file: Int): Boolean {
        val rankDelta = rank - fromRank
        val fileDelta = file - fromFile
        val absRank = kotlin.math.abs(rankDelta)
        val absFile = kotlin.math.abs(fileDelta)
        val red = isRed(piece)
        return when (piece.lowercaseChar()) {
            'r' -> (rankDelta == 0 || fileDelta == 0) && countBetween(fromRank, fromFile, rank, file) == 0
            'c' -> (rankDelta == 0 || fileDelta == 0) && countBetween(fromRank, fromFile, rank, file) == 1
            'n' -> when {
                absRank == 2 && absFile == 1 ->
                    squares[fromRank + rankDelta.sign()][fromFile] == EMPTY
                absRank == 1 && absFile == 2 ->
                    squares[fromRank][fromFile + fileDelta.sign()] == EMPTY
                else -> false
            }
            'b' -> absRank == 2 && absFile == 2 &&
                squares[fromRank + rankDelta.sign()][fromFile + fileDelta.sign()] == EMPTY &&
                if (red) rank >= 5 else rank <= 4
            'a' -> absRank == 1 && absFile == 1 && inPalace(red, rank, file)
            'k' -> absRank + absFile == 1 && inPalace(red, rank, file) ||
                fileDelta == 0 && countBetween(fromRank, fromFile, rank, file) == 0
            'p' -> if (red) {
                rankDelta == -1 && fileDelta == 0 ||
                    fromRank <= 4 && rankDelta == 0 && absFile == 1
            } else {
                rankDelta == 1 && fileDelta == 0 ||
                    fromRank >= 5 && rankDelta == 0 && absFile == 1
            }
            else -> false
        }
    }

    private fun countBetween(fromRank: Int, fromFile: Int, toRank: Int, toFile: Int): Int {
        val rankStep = (toRank - fromRank).sign()
        val fileStep = (toFile - fromFile).sign()
        var rank = fromRank + rankStep
        var file = fromFile + fileStep
        var count = 0
        while (rank != toRank || file != toFile) {
            if (squares[rank][file] != EMPTY) count++
            rank += rankStep
            file += fileStep
        }
        return count
    }

    private fun inPalace(red: Boolean, rank: Int, file: Int): Boolean =
        file in 3..5 && if (red) rank in 7..9 else rank in 0..2

    private fun isRed(piece: Char): Boolean = piece.isUpperCase()
    private fun Int.sign(): Int = when {
        this < 0 -> -1
        this > 0 -> 1
        else -> 0
    }

    companion object {
        const val RANKS = 10
        const val FILES = 9
        const val EMPTY = '.'
        val PIECES = setOf('K', 'A', 'B', 'N', 'R', 'C', 'P', 'k', 'a', 'b', 'n', 'r', 'c', 'p')
    }
}

enum class MoveResult {
    ILLEGAL,
    MOVED,
    CAPTURED
}
