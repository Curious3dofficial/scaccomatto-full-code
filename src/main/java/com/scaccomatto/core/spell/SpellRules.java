package com.scaccomatto.core.spell;

import com.scaccomatto.core.CoreMove;
import com.scaccomatto.core.PieceType;

import java.util.ArrayList;
import java.util.List;

/**
 * Which moves are allowed in Spell Chess. The pieces move as in normal chess (plus the
 * Zoglin), you may not leave your king in check, and on top of that:
 * <ul>
 *   <li>a frozen piece, or one Uriel has just brought back, can't move;</li>
 *   <li>a shielded piece can't be taken (en passant included);</li>
 *   <li>during an Enderman teleport the lifted piece is out of the way, and nothing may
 *       land on its square.</li>
 * </ul>
 * This follows exactly how the game board has always decided it -- castling included, which
 * here only needs king and rook unmoved, a clear way, and the king not ending in check.
 * Casting the spells themselves is still done by the game screen.
 */
public final class SpellRules {

    private SpellRules() {
    }

    /** Every move the side to move may make, as {fromRow, fromCol, toRow, toCol}. */
    public static List<int[]> legalMoves(SpellBoard b) {
        boolean white = b.whiteToMove;
        SpellPiece[][] work = copy(b.squares);
        int liftedRow = b.lifted < 0 ? -1 : b.lifted / 8, liftedCol = b.lifted < 0 ? -1 : b.lifted % 8;
        boolean lift = liftedRow >= 0;
        if (lift) work[liftedRow][liftedCol] = null;

        List<int[]> out = new ArrayList<>();
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                SpellPiece p = work[r][c];
                if (p == null || p.white != white) continue;
                for (int tr = 0; tr < 8; tr++) {
                    for (int tc = 0; tc < 8; tc++) {
                        if (!canMove(work, r, c, tr, tc)) continue;
                        if (leavesKingAttacked(work, r, c, tr, tc, white)) continue;
                        // the spell effects, judged on the real board
                        SpellPiece moving = b.squares[r][c];
                        if (moving == null) continue;
                        if (moving.frozen > 0 || moving.resurrectCooldown > 0) continue;
                        if (lift && tr == liftedRow && tc == liftedCol) continue;
                        SpellPiece target = b.squares[tr][tc];
                        if (target != null && target.white != white && target.shielded > 0) continue;
                        if (moving.is(PieceType.PAWN) && target == null && c != tc) {
                            SpellPiece passed = b.squares[r][tc];
                            if (passed != null && passed.white != white && passed.shielded > 0) continue;
                        }
                        out.add(new int[] {r, c, tr, tc});
                    }
                }
            }
        }
        return out;
    }

    /** Is {@code white}'s king attacked (by any piece that could move onto its square)? */
    public static boolean inCheck(SpellBoard b, boolean white) {
        return kingAttacked(b.squares, white);
    }

    // ── how each piece moves (as on the game board) ─────────────────────────

    static boolean canMove(SpellPiece[][] b, int sr, int sc, int er, int ec) {
        if (er < 0 || er > 7 || ec < 0 || ec > 7) return false;
        SpellPiece p = b[sr][sc];
        SpellPiece target = b[er][ec];
        boolean white = p.white;
        int dr = Math.abs(sr - er), dc = Math.abs(sc - ec);
        if (p.isZoglin()) {
            if (sr == er && sc == ec) return false;
            if (target != null && target.white == white) return false;
            if (dr * dc == 2) return true;
            if (sr != er && sc != ec && dr != dc) return false;
            return clear(b, sr, sc, er, ec);
        }
        switch (p.type) {
            case PAWN: {
                int dir = white ? -1 : 1;
                if (sc == ec && er == sr + dir && target == null) return true;
                if (sc == ec && white && sr == 6 && er == 4 && b[5][sc] == null && b[4][sc] == null) return true;
                if (sc == ec && !white && sr == 1 && er == 3 && b[2][sc] == null && b[3][sc] == null) return true;
                if (dc == 1 && er == sr + dir) {
                    if (target != null && target.white != white) return true;
                    SpellPiece passed = b[sr][ec];
                    return target == null && passed != null && passed.is(PieceType.PAWN)
                            && passed.white != white && passed.justMovedTwo;
                }
                return false;
            }
            case KNIGHT:
                return dr * dc == 2 && (target == null || target.white != white);
            case BISHOP:
                return dr == dc && dr > 0 && clear(b, sr, sc, er, ec) && (target == null || target.white != white);
            case ROOK:
                return (sr == er) != (sc == ec) && clear(b, sr, sc, er, ec) && (target == null || target.white != white);
            case QUEEN:
                return ((sr == er) != (sc == ec) || (dr == dc && dr > 0))
                        && clear(b, sr, sc, er, ec) && (target == null || target.white != white);
            case KING: {
                if (dr <= 1 && dc <= 1 && !(dr == 0 && dc == 0)) return target == null || target.white != white;
                if (!p.moved && dr == 0 && dc == 2) {
                    int rookCol = ec == 6 ? 7 : 0;
                    SpellPiece rook = b[sr][rookCol];
                    if (rook == null || !rook.is(PieceType.ROOK) || rook.moved) return false;
                    int step = rookCol > sc ? 1 : -1;
                    for (int c = sc + step; c != rookCol; c += step) if (b[sr][c] != null) return false;
                    return true;
                }
                return false;
            }
            default:
                return false;
        }
    }

    private static boolean clear(SpellPiece[][] b, int sr, int sc, int er, int ec) {
        int rs = Integer.compare(er, sr), cs = Integer.compare(ec, sc);
        for (int r = sr + rs, c = sc + cs; r != er || c != ec; r += rs, c += cs) {
            if (r < 0 || r > 7 || c < 0 || c > 7 || b[r][c] != null) return false;
        }
        return true;
    }

    /** Plays the move on a copy, as the game board's check test does (en passant takes its pawn). */
    private static boolean leavesKingAttacked(SpellPiece[][] b, int r, int c, int tr, int tc, boolean white) {
        SpellPiece p = b[r][c], captured = b[tr][tc], passed = null;
        if (p.is(PieceType.PAWN) && captured == null && tc != c) {
            passed = b[r][tc];
            b[r][tc] = null;
        }
        b[tr][tc] = p;
        b[r][c] = null;
        boolean attacked = kingAttacked(b, white);
        b[r][c] = p;
        b[tr][tc] = captured;
        if (passed != null) b[r][tc] = passed;
        return attacked;
    }

    private static boolean kingAttacked(SpellPiece[][] b, boolean white) {
        int kr = -1, kc = -1;
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                SpellPiece p = b[r][c];
                if (p != null && p.is(PieceType.KING) && p.white == white) { kr = r; kc = c; }
            }
        }
        if (kr < 0) return false;
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                SpellPiece p = b[r][c];
                if (p != null && p.white != white && canMove(b, r, c, kr, kc)) return true;
            }
        }
        return false;
    }

    private static SpellPiece[][] copy(SpellPiece[][] src) {
        SpellPiece[][] out = new SpellPiece[8][];
        for (int r = 0; r < 8; r++) out[r] = src[r].clone();
        return out;
    }

    /** The UCI text of a move written as {fromRow, fromCol, toRow, toCol}. */
    public static String uci(int[] m) {
        return CoreMove.square(m[0], m[1]) + CoreMove.square(m[2], m[3]);
    }
}
