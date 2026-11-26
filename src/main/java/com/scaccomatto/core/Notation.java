package com.scaccomatto.core;

import java.util.List;

/**
 * Moves written the way people read them (standard algebraic notation): "Nf3", "exd5",
 * "O-O", "e8=Q+", "Rae1#". Used for move lists; no screen code, so the desktop and the
 * Android app write moves the same way.
 */
public final class Notation {
    private Notation() { }

    /** {@code move} (legal in {@code before} under {@code rules}) in algebraic notation. */
    public static String san(Rules rules, Position before, CoreMove move) {
        StringBuilder sb = new StringBuilder();
        CorePiece piece = before.at(move.fromRow, move.fromCol);
        if (move.castle) {
            sb.append(move.toCol > move.fromCol ? "O-O" : "O-O-O");
        } else if (piece != null && piece.type == PieceType.PAWN) {
            boolean capture = move.enPassant || move.fromCol != move.toCol;
            if (capture) sb.append(file(move.fromCol)).append('x');
            sb.append(CoreMove.square(move.toRow, move.toCol));
            if (move.promotion != null) sb.append('=').append(Character.toUpperCase(move.promotion.letter));
        } else if (piece != null) {
            sb.append(Character.toUpperCase(piece.type.letter));
            sb.append(disambiguation(rules.legalMoves(before), before, move, piece));
            if (before.at(move.toRow, move.toCol) != null) sb.append('x');
            sb.append(CoreMove.square(move.toRow, move.toCol));
        }
        Position after = rules.play(before, move);
        GameStatus status = rules.status(after);
        if (status == GameStatus.CHECKMATE) sb.append('#');
        else if (inCheck(rules, after)) sb.append('+');
        return sb.toString();
    }

    /** File, rank, or both -- just enough to tell this piece from another of its kind that could also go there. */
    private static String disambiguation(List<CoreMove> legal, Position p, CoreMove move, CorePiece piece) {
        boolean clash = false, sameFile = false, sameRank = false;
        for (CoreMove m : legal) {
            if (m.toRow != move.toRow || m.toCol != move.toCol || m.castle) continue;
            if (m.fromRow == move.fromRow && m.fromCol == move.fromCol) continue;
            if (p.at(m.fromRow, m.fromCol) != piece) continue;
            clash = true;
            if (m.fromCol == move.fromCol) sameFile = true;
            if (m.fromRow == move.fromRow) sameRank = true;
        }
        if (!clash) return "";
        if (!sameFile) return String.valueOf(file(move.fromCol));
        if (!sameRank) return String.valueOf(rank(move.fromRow));
        return CoreMove.square(move.fromRow, move.fromCol);
    }

    private static boolean inCheck(Rules rules, Position p) {
        ClassicRules classic = rules instanceof ClassicRules ? (ClassicRules) rules : ClassicRules.INSTANCE;
        return p.king(p.whiteToMove()) != null && classic.inCheck(p, p.whiteToMove());
    }

    private static char file(int col) { return (char) ('a' + col); }

    private static char rank(int row) { return (char) ('8' - row); }
}
