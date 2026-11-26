package com.scaccomatto.core.spell;

/**
 * A Spell Chess position as far as moving pieces goes: the pieces with their spell effects,
 * whose turn it is, and -- while an Enderman teleport is being played -- the square of the
 * piece that has been lifted off the board.
 */
public final class SpellBoard {
    final SpellPiece[][] squares;
    final boolean whiteToMove;
    /** Enderman: the lifted piece's square as row * 8 + col (it's out of the way), or -1. */
    final int lifted;

    public SpellBoard(SpellPiece[][] squares, boolean whiteToMove, int liftedRow, int liftedCol) {
        this.squares = new SpellPiece[8][];
        for (int r = 0; r < 8; r++) this.squares[r] = squares[r].clone();
        this.whiteToMove = whiteToMove;
        this.lifted = liftedRow < 0 ? -1 : liftedRow * 8 + liftedCol;
    }

    public SpellPiece at(int row, int col) {
        return squares[row][col];
    }

    public boolean whiteToMove() {
        return whiteToMove;
    }
}
