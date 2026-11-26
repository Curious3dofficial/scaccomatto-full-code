package com.scaccomatto.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Duck chess as Scaccomatto plays it. A turn is two parts: move a piece, then put the duck
 * on any empty square other than the one it's on. The duck blocks: nothing may land on it
 * or pass through it. There is no check -- kings can be taken, and taking the king wins.
 * The duck first appears after White's first move.
 *
 * <p>Castling works as on the game board: king and rook unmoved, nothing between them
 * (the duck included); there is no check, so attacked squares don't matter.
 *
 * <p>{@link #legalMoves} gives every whole turn (piece move plus duck square). A screen
 * that asks for the two parts one after the other uses {@link #pieceMoves} and then
 * {@link #duckSquares}.
 */
public class DuckRules extends ClassicRules {

    public static final DuckRules INSTANCE = new DuckRules();

    /** Every whole turn: each piece move with each square the duck may then go to. */
    @Override
    public List<CoreMove> legalMoves(Position p) {
        List<CoreMove> out = new ArrayList<>();
        for (CoreMove m : pieceMoves(p)) {
            Position after = super.play(p, m);
            for (int sq : emptySquares(after)) out.add(m.withDuck(sq / 8, sq % 8));
        }
        return out;
    }

    /** The first half of a turn: the piece moves the side to move may make. */
    public List<CoreMove> pieceMoves(Position p) {
        List<CoreMove> out = new ArrayList<>();
        for (CoreMove m : pseudoMoves(p)) {
            if (!blockedByDuck(p, m)) out.add(m);
        }
        addCastlesWithoutCheckRules(p, out);
        return out;
    }

    /** The second half: where the duck may go once the piece has moved ({@code afterPieceMove}). */
    public List<int[]> duckSquares(Position afterPieceMove) {
        List<int[]> out = new ArrayList<>();
        for (int sq : emptySquares(afterPieceMove)) out.add(new int[] {sq / 8, sq % 8});
        return out;
    }

    /** Empty squares, not counting the one the duck is on now (it has to move). */
    private static List<Integer> emptySquares(Position p) {
        List<Integer> out = new ArrayList<>();
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                if (p.squares[r][c] == null && !p.isDuck(r, c)) out.add(r * 8 + c);
            }
        }
        return out;
    }

    /** The piece move alone, the duck staying where it is (the screen's first half of a turn). */
    public Position playPieceMove(Position p, CoreMove m) {
        return super.play(p, m.pieceMove());
    }

    @Override
    public Position play(Position p, CoreMove m) {
        Position after = super.play(p, m.pieceMove());
        if (m.duckTo < 0) return after;
        return after.withDuck(m.duckTo / 8, m.duckTo % 8);
    }

    @Override
    public boolean isLegal(Position p, CoreMove move) {
        if (move.duckTo < 0) return pieceMoves(p).contains(move);
        return legalMoves(p).contains(move);
    }

    @Override
    public GameStatus status(Position p) {
        return statusWithoutCheckRules(p);
    }

    /** Does the duck stand on the move's landing square, or in its way? */
    private static boolean blockedByDuck(Position p, CoreMove m) {
        if (p.duck < 0) return false;
        if (p.isDuck(m.toRow, m.toCol)) return true;
        CorePiece piece = p.squares[m.fromRow][m.fromCol];
        if (piece.type == PieceType.KNIGHT || piece.type == PieceType.KING) return false;
        int dr = Integer.compare(m.toRow, m.fromRow), dc = Integer.compare(m.toCol, m.fromCol);
        for (int r = m.fromRow + dr, c = m.fromCol + dc; r != m.toRow || c != m.toCol; r += dr, c += dc) {
            if (p.isDuck(r, c)) return true;
        }
        return false;
    }
}
