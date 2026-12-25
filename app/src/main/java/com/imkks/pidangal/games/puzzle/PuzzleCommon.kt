package com.imkks.pidangal.games.puzzle

/**
 * Shared vocabulary for the Batch 5 puzzle/memory engines (plan §4.2).
 *
 * Everything in `games/puzzle` is pure Kotlin: zero Android imports, seeded
 * RNG everywhere (a puzzle is fully replayable from its seed), no wall-clock
 * reads. Grids are flat row-major `List<Int>` unless documented otherwise;
 * cell index = `row * size + col`, 0 means blank in Sudoku/KenKen grids.
 */

/** A board coordinate. [index] converts to the flat row-major cell index. */
data class CellPos(val row: Int, val col: Int) {
    fun index(size: Int): Int = row * size + col

    companion object {
        fun of(index: Int, size: Int): CellPos = CellPos(index / size, index % size)
    }
}

/** Arithmetic operators used by CrossMath and Math Maze. */
enum class MathOp(val symbol: String) {
    ADD("+"),
    SUB("−"),
    MULT("×"),
    DIV("÷"),
    ;

    /**
     * `a op b`, or null when the result is not an integer (division by zero
     * or a non-exact division). Puzzle arithmetic is integer-only by design:
     * an inexact division is an invalid move, never a fraction.
     */
    fun apply(a: Int, b: Int): Int? = when (this) {
        ADD -> a + b
        SUB -> a - b
        MULT -> a * b
        DIV -> if (b == 0 || a % b != 0) null else a / b
    }
}
