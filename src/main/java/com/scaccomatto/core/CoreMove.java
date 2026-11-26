package com.scaccomatto.core;

/**
 * One move. Squares are row/column the way the game board counts them: row 0 is Black's
 * back rank (rank 8), row 7 is White's (rank 1), column 0 is the a-file.
 *
 * <p>Castling is written as the king moving to its final square (g or c file), in normal
 * chess and Chess960 alike; {@link #rookFromCol} says which rook goes with it.
 */
public final class CoreMove {
    public final int fromRow, fromCol, toRow, toCol;
    /** What a pawn turns into on the last rank, otherwise null. */
    public final PieceType promotion;
    public final boolean enPassant;
    public final boolean castle;
    /** For castling: the column the rook starts on (it ends next to the king). Otherwise -1. */
    public final int rookFromCol;
    /** Duck chess: where the duck goes after the piece has moved (row * 8 + col), otherwise -1. */
    public final int duckTo;

    private CoreMove(int fr, int fc, int tr, int tc, PieceType promotion, boolean enPassant, boolean castle, int rookFromCol) {
        this(fr, fc, tr, tc, promotion, enPassant, castle, rookFromCol, -1);
    }

    private CoreMove(int fr, int fc, int tr, int tc, PieceType promotion, boolean enPassant, boolean castle,
                     int rookFromCol, int duckTo) {
        this.duckTo = duckTo;
        this.fromRow = fr;
        this.fromCol = fc;
        this.toRow = tr;
        this.toCol = tc;
        this.promotion = promotion;
        this.enPassant = enPassant;
        this.castle = castle;
        this.rookFromCol = rookFromCol;
    }

    public static CoreMove normal(int fr, int fc, int tr, int tc) {
        return new CoreMove(fr, fc, tr, tc, null, false, false, -1);
    }

    public static CoreMove promotion(int fr, int fc, int tr, int tc, PieceType to) {
        return new CoreMove(fr, fc, tr, tc, to, false, false, -1);
    }

    public static CoreMove enPassant(int fr, int fc, int tr, int tc) {
        return new CoreMove(fr, fc, tr, tc, null, true, false, -1);
    }

    public static CoreMove castle(int row, int kingFromCol, int kingToCol, int rookFromCol) {
        return new CoreMove(row, kingFromCol, row, kingToCol, null, false, true, rookFromCol);
    }

    /** Duck chess: this piece move, followed by putting the duck on (row, col). */
    public CoreMove withDuck(int row, int col) {
        return new CoreMove(fromRow, fromCol, toRow, toCol, promotion, enPassant, castle, rookFromCol, row * 8 + col);
    }

    /** The same piece move without a duck square. */
    public CoreMove pieceMove() {
        return duckTo < 0 ? this : new CoreMove(fromRow, fromCol, toRow, toCol, promotion, enPassant, castle, rookFromCol, -1);
    }

    /** True if this move goes from (fr, fc) to (tr, tc), whatever else it does. */
    public boolean is(int fr, int fc, int tr, int tc) {
        return fromRow == fr && fromCol == fc && toRow == tr && toCol == tc;
    }

    /**
     * UCI text: "e2e4", "e7e8q", castling as the king's two-square move ("e1g1"). In Duck
     * chess the duck's square follows a comma, as lichess writes it: "e2e4,d5".
     */
    public String uci() {
        String s = square(fromRow, fromCol) + square(toRow, toCol);
        if (promotion != null) s += promotion.letter;
        return duckTo < 0 ? s : s + "," + square(duckTo / 8, duckTo % 8);
    }

    public static String square(int row, int col) {
        return "" + (char) ('a' + col) + (char) ('8' - row);
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof CoreMove)) return false;
        CoreMove m = (CoreMove) o;
        return is(m.fromRow, m.fromCol, m.toRow, m.toCol) && promotion == m.promotion
                && enPassant == m.enPassant && castle == m.castle && rookFromCol == m.rookFromCol && duckTo == m.duckTo;
    }

    @Override
    public int hashCode() {
        return (((fromRow * 8 + fromCol) * 64 + toRow * 8 + toCol) * 8 + (promotion == null ? 0 : promotion.ordinal() + 1)) * 65 + duckTo + 1;
    }

    @Override
    public String toString() {
        return uci();
    }
}
