package com.scaccomatto.core;

/** The six kinds of chess piece. */
public enum PieceType {
    PAWN('p'), KNIGHT('n'), BISHOP('b'), ROOK('r'), QUEEN('q'), KING('k');

    /** Lower-case letter, as in FEN and UCI ("q" for a queen). */
    public final char letter;

    PieceType(char letter) {
        this.letter = letter;
    }

    /** The type for a FEN/UCI letter (either case), or null. */
    public static PieceType fromLetter(char c) {
        char l = Character.toLowerCase(c);
        for (PieceType t : values()) if (t.letter == l) return t;
        return null;
    }
}
