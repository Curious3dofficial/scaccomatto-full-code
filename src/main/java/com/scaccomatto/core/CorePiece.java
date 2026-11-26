package com.scaccomatto.core;

/**
 * A piece on the board: what it is and whose it is. There are only twelve, so they're
 * shared ({@link #of}) and can be compared with ==.
 */
public final class CorePiece {
    public final PieceType type;
    public final boolean white;

    private CorePiece(PieceType type, boolean white) {
        this.type = type;
        this.white = white;
    }

    private static final CorePiece[][] ALL = new CorePiece[2][PieceType.values().length];
    static {
        for (PieceType t : PieceType.values()) {
            ALL[0][t.ordinal()] = new CorePiece(t, true);
            ALL[1][t.ordinal()] = new CorePiece(t, false);
        }
    }

    public static CorePiece of(PieceType type, boolean white) {
        return ALL[white ? 0 : 1][type.ordinal()];
    }

    /** From a FEN letter: upper case is White ("N"), lower case Black ("n"). Null if not a piece. */
    public static CorePiece fromFen(char c) {
        PieceType t = PieceType.fromLetter(c);
        return t == null ? null : of(t, Character.isUpperCase(c));
    }

    public char fenChar() {
        return white ? Character.toUpperCase(type.letter) : type.letter;
    }

    public boolean is(PieceType t) {
        return type == t;
    }

    @Override
    public String toString() {
        return String.valueOf(fenChar());
    }
}
