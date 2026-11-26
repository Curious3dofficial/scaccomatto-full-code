package com.scaccomatto.core.spell;

import com.scaccomatto.core.PieceType;

/**
 * A piece in Spell Chess: an ordinary chess piece (or a Zoglin) plus what spells have done
 * to it. Spell Chess is only in the full version, so this whole package lives with the
 * full version's code.
 */
public final class SpellPiece {
    /** The kind of piece; null for a Zoglin (moves like a queen and a knight). */
    public final PieceType type;
    public final boolean white;
    /** Turns left frozen (can't move). */
    public final int frozen;
    /** Turns left shielded (can't be taken). */
    public final int shielded;
    /** Turns left as a bomb rook. */
    public final int bombRook;
    /** Turns left before a piece brought back by Uriel may move. */
    public final int resurrectCooldown;
    /** King or rook: has it moved (no castling with it then)? */
    public final boolean moved;
    /** Pawn: did it just move two squares (en passant possible)? */
    public final boolean justMovedTwo;

    public SpellPiece(PieceType type, boolean white, int frozen, int shielded, int bombRook,
                      int resurrectCooldown, boolean moved, boolean justMovedTwo) {
        this.type = type;
        this.white = white;
        this.frozen = frozen;
        this.shielded = shielded;
        this.bombRook = bombRook;
        this.resurrectCooldown = resurrectCooldown;
        this.moved = moved;
        this.justMovedTwo = justMovedTwo;
    }

    /** A plain piece with no spells on it. */
    public static SpellPiece plain(PieceType type, boolean white) {
        return new SpellPiece(type, white, 0, 0, 0, 0, false, false);
    }

    public boolean isZoglin() {
        return type == null;
    }

    public boolean is(PieceType t) {
        return type == t;
    }
}
