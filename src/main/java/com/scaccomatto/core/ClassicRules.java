package com.scaccomatto.core;

import java.util.ArrayList;
import java.util.List;

/**
 * The rules of normal chess, Chess960 castling included. Nothing here knows about the
 * screen: it takes a {@link Position} and answers questions about it.
 *
 * <p>Variants build on this: they reuse the move making and the attack checks and change
 * the parts that differ (see {@link Rules}).
 */
public class ClassicRules implements Rules {

    public static final ClassicRules INSTANCE = new ClassicRules();

    private static final int[][] KNIGHT = {{-2, -1}, {-2, 1}, {-1, -2}, {-1, 2}, {1, -2}, {1, 2}, {2, -1}, {2, 1}};
    private static final int[][] KING = {{-1, -1}, {-1, 0}, {-1, 1}, {0, -1}, {0, 1}, {1, -1}, {1, 0}, {1, 1}};
    private static final int[][] DIAGONALS = {{-1, -1}, {-1, 1}, {1, -1}, {1, 1}};
    private static final int[][] LINES = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};
    private static final PieceType[] PROMOTIONS = {PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT};

    // ── moves ───────────────────────────────────────────────────────────────

    @Override
    public List<CoreMove> legalMoves(Position p) {
        List<CoreMove> out = new ArrayList<>();
        for (CoreMove m : pseudoMoves(p)) {
            if (m.castle || !leavesKingInCheck(p, m)) out.add(m);
        }
        addCastles(p, out);
        return out;
    }

    /** True if {@code move} is legal here. */
    public boolean isLegal(Position p, CoreMove move) {
        return legalMoves(p).contains(move);
    }

    /** The legal move written as UCI ("e2e4", "e7e8q", "e1g1"), or null. */
    public CoreMove findMove(Position p, String uci) {
        for (CoreMove m : legalMoves(p)) if (m.uci().equals(uci)) return m;
        return null;
    }

    /**
     * Moves that follow how each piece moves, ignoring whether the own king is left in
     * check, and without castling. Variants that don't care about check (Atomic's own
     * rules, the duck) start from here.
     */
    public List<CoreMove> pseudoMoves(Position p) {
        List<CoreMove> out = new ArrayList<>();
        boolean white = p.whiteToMove;
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                CorePiece piece = p.squares[r][c];
                if (piece == null || piece.white != white) continue;
                switch (piece.type) {
                    case PAWN: pawnMoves(p, r, c, white, out); break;
                    case KNIGHT: steps(p, r, c, white, KNIGHT, out); break;
                    case BISHOP: slides(p, r, c, white, DIAGONALS, out); break;
                    case ROOK: slides(p, r, c, white, LINES, out); break;
                    case QUEEN: slides(p, r, c, white, DIAGONALS, out); slides(p, r, c, white, LINES, out); break;
                    case KING: steps(p, r, c, white, KING, out); break;
                    default: break;
                }
            }
        }
        return out;
    }

    private static void pawnMoves(Position p, int r, int c, boolean white, List<CoreMove> out) {
        int dir = white ? -1 : 1, startRow = white ? 6 : 1, lastRow = white ? 0 : 7;
        int r1 = r + dir;
        if (!inside(r1, c)) return;
        if (p.squares[r1][c] == null) {
            addPawn(r, c, r1, c, lastRow, out);
            int r2 = r + 2 * dir;
            if (r == startRow && p.squares[r2][c] == null) out.add(CoreMove.normal(r, c, r2, c));
        }
        for (int dc = -1; dc <= 1; dc += 2) {
            int tc = c + dc;
            if (!inside(r1, tc)) continue;
            CorePiece target = p.squares[r1][tc];
            if (target != null && target.white != white) {
                addPawn(r, c, r1, tc, lastRow, out);
            } else if (target == null && p.epCol == tc && r == (white ? 3 : 4)) {
                CorePiece passed = p.squares[r][tc];
                if (passed != null && passed.type == PieceType.PAWN && passed.white != white) {
                    out.add(CoreMove.enPassant(r, c, r1, tc));
                }
            }
        }
    }

    private static void addPawn(int r, int c, int tr, int tc, int lastRow, List<CoreMove> out) {
        if (tr == lastRow) {
            for (PieceType t : PROMOTIONS) out.add(CoreMove.promotion(r, c, tr, tc, t));
        } else {
            out.add(CoreMove.normal(r, c, tr, tc));
        }
    }

    private static void steps(Position p, int r, int c, boolean white, int[][] deltas, List<CoreMove> out) {
        for (int[] d : deltas) {
            int tr = r + d[0], tc = c + d[1];
            if (!inside(tr, tc)) continue;
            CorePiece target = p.squares[tr][tc];
            if (target == null || target.white != white) out.add(CoreMove.normal(r, c, tr, tc));
        }
    }

    private static void slides(Position p, int r, int c, boolean white, int[][] dirs, List<CoreMove> out) {
        for (int[] d : dirs) {
            int tr = r + d[0], tc = c + d[1];
            while (inside(tr, tc)) {
                CorePiece target = p.squares[tr][tc];
                if (target == null) {
                    out.add(CoreMove.normal(r, c, tr, tc));
                } else {
                    if (target.white != white) out.add(CoreMove.normal(r, c, tr, tc));
                    break;
                }
                tr += d[0];
                tc += d[1];
            }
        }
    }

    /**
     * Castling, normal and Chess960 alike: the king ends on g or c, the rook next to it on
     * f or d. The king and the rook may not have moved, every square either crosses or
     * lands on must be empty (apart from the two of them), and the king may not be in
     * check, pass through an attacked square or end in check.
     */
    private void addCastles(Position p, List<CoreMove> out) {
        boolean white = p.whiteToMove;
        int row = white ? 7 : 0;
        int[] k = p.king(white);
        if (k == null || k[0] != row) return;
        int kingCol = k[1];
        if (isAttacked(p, row, kingCol, !white)) return;
        for (int side = 0; side < 2; side++) {
            boolean kingside = side == 0;
            int rookCol = p.castleRook(white, kingside);
            if (rookCol < 0) continue;
            CorePiece rook = p.squares[row][rookCol];
            if (rook == null || rook.type != PieceType.ROOK || rook.white != white) continue;
            int kingTo = kingside ? 6 : 2, rookTo = kingside ? 5 : 3;
            int lo = Math.min(Math.min(kingCol, kingTo), Math.min(rookCol, rookTo));
            int hi = Math.max(Math.max(kingCol, kingTo), Math.max(rookCol, rookTo));
            boolean clear = true;
            for (int c = lo; c <= hi && clear; c++) {
                if (c != kingCol && c != rookCol && p.squares[row][c] != null) clear = false;
            }
            if (!clear) continue;
            // the king's path, with the rook already lifted off (in Chess960 it can stand
            // between the king and its square, shielding nothing)
            Position lifted = without(p, row, rookCol);
            boolean safe = true;
            int step = Integer.compare(kingTo, kingCol);
            for (int c = kingCol; safe; c += step) {
                if (isAttacked(lifted, row, c, !white)) safe = false;
                if (c == kingTo) break;
            }
            if (safe) out.add(CoreMove.castle(row, kingCol, kingTo, rookCol));
        }
    }

    private static Position without(Position p, int row, int col) {
        CorePiece[][] sq = copy(p.squares);
        sq[row][col] = null;
        return new Position(sq, p.whiteToMove, p.castleRooks, p.epCol, p.halfmoveClock, p.fullmoveNumber,
                p.whiteChecks, p.blackChecks, p.duck);
    }

    // ── playing a move ──────────────────────────────────────────────────────

    @Override
    public Position play(Position p, CoreMove m) {
        CorePiece[][] sq = copy(p.squares);
        CorePiece mover = sq[m.fromRow][m.fromCol];
        boolean white = mover.white;
        boolean capture = sq[m.toRow][m.toCol] != null || m.enPassant;
        int[] rooks = p.castleRooks.clone();

        if (m.castle) {
            CorePiece rook = sq[m.fromRow][m.rookFromCol];
            sq[m.fromRow][m.fromCol] = null;
            sq[m.fromRow][m.rookFromCol] = null;
            sq[m.toRow][m.toCol] = mover;
            sq[m.fromRow][m.toCol == 6 ? 5 : 3] = rook;
            capture = false;
        } else {
            if (m.enPassant) sq[m.fromRow][m.toCol] = null;
            sq[m.fromRow][m.fromCol] = null;
            sq[m.toRow][m.toCol] = m.promotion != null ? CorePiece.of(m.promotion, white) : mover;
        }

        // castling rights: a king that moves loses both, a rook that moves or is taken its own
        if (mover.type == PieceType.KING) {
            rooks[white ? 0 : 2] = -1;
            rooks[white ? 1 : 3] = -1;
        }
        for (int i = 0; i < 4; i++) {
            int row = i < 2 ? 7 : 0;
            if (rooks[i] < 0) continue;
            if ((m.fromRow == row && m.fromCol == rooks[i]) || (m.toRow == row && m.toCol == rooks[i] && !m.castle)) {
                rooks[i] = -1;
            }
        }

        int epCol = mover.type == PieceType.PAWN && Math.abs(m.toRow - m.fromRow) == 2 ? m.fromCol : -1;
        int half = mover.type == PieceType.PAWN || capture ? 0 : p.halfmoveClock + 1;
        int full = p.fullmoveNumber + (white ? 0 : 1);
        return new Position(sq, !white, rooks, epCol, half, full, p.whiteChecks, p.blackChecks, p.duck);
    }

    // ── check and attacks ───────────────────────────────────────────────────

    /** True if {@code white}'s king is attacked. A side with no king is never in check. */
    public boolean inCheck(Position p, boolean white) {
        int[] k = p.king(white);
        return k != null && isAttacked(p, k[0], k[1], !white);
    }

    /** True if a piece of {@code byWhite}'s attacks (row, col). */
    public boolean isAttacked(Position p, int row, int col, boolean byWhite) {
        // pawns: they attack diagonally forward, so look one row back from their side
        int pawnRow = row + (byWhite ? 1 : -1);
        for (int dc = -1; dc <= 1; dc += 2) {
            if (is(p, pawnRow, col + dc, PieceType.PAWN, byWhite)) return true;
        }
        for (int[] d : KNIGHT) if (is(p, row + d[0], col + d[1], PieceType.KNIGHT, byWhite)) return true;
        for (int[] d : KING) if (is(p, row + d[0], col + d[1], PieceType.KING, byWhite)) return true;
        return rayHits(p, row, col, byWhite, DIAGONALS, PieceType.BISHOP)
                || rayHits(p, row, col, byWhite, LINES, PieceType.ROOK);
    }

    private static boolean rayHits(Position p, int row, int col, boolean byWhite, int[][] dirs, PieceType slider) {
        for (int[] d : dirs) {
            int r = row + d[0], c = col + d[1];
            while (inside(r, c)) {
                CorePiece piece = p.squares[r][c];
                if (piece != null) {
                    if (piece.white == byWhite && (piece.type == slider || piece.type == PieceType.QUEEN)) return true;
                    break;
                }
                r += d[0];
                c += d[1];
            }
        }
        return false;
    }

    private static boolean is(Position p, int r, int c, PieceType type, boolean white) {
        if (!inside(r, c)) return false;
        CorePiece piece = p.squares[r][c];
        return piece != null && piece.type == type && piece.white == white;
    }

    /** True if playing {@code m} would leave the mover's own king attacked. */
    protected boolean leavesKingInCheck(Position p, CoreMove m) {
        boolean white = p.whiteToMove;
        return inCheck(play(p, m), white);
    }

    // ── end of the game ─────────────────────────────────────────────────────

    @Override
    public GameStatus status(Position p) {
        if (legalMoves(p).isEmpty()) {
            return inCheck(p, p.whiteToMove) ? GameStatus.CHECKMATE : GameStatus.STALEMATE;
        }
        if (!canMate(p, true) && !canMate(p, false)) return GameStatus.INSUFFICIENT_MATERIAL;
        if (p.halfmoveClock >= 150) return GameStatus.SEVENTY_FIVE_MOVES;
        if (p.halfmoveClock >= 100) return GameStatus.FIFTY_MOVES;
        return GameStatus.PLAYING;
    }

    /**
     * Whether {@code white} has enough to ever mate: any pawn, rook or queen, two bishops,
     * or a bishop and a knight. (Two knights alone don't count, as the game always had it.)
     */
    public boolean canMate(Position p, boolean white) {
        int bishops = 0, knights = 0;
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                CorePiece piece = p.squares[r][c];
                if (piece == null || piece.white != white) continue;
                switch (piece.type) {
                    case PAWN: case ROOK: case QUEEN: return true;
                    case BISHOP: bishops++; break;
                    case KNIGHT: knights++; break;
                    default: break;
                }
            }
        }
        return bishops >= 2 || (bishops >= 1 && knights >= 1);
    }

    // ── for the variants without check (Duck chess, Fog of War) ─────────────

    /**
     * Castling as the game board does it where there's no check: king on e1/e8 and the rook
     * in the corner, neither moved, and nothing between them (a duck included). Attacked
     * squares don't matter.
     */
    protected static void addCastlesWithoutCheckRules(Position p, List<CoreMove> out) {
        boolean white = p.whiteToMove;
        int row = white ? 7 : 0;
        int[] k = p.king(white);
        if (k == null || k[0] != row || k[1] != 4) return;
        for (int s = 0; s < 2; s++) {
            boolean kingside = s == 0;
            int rookCol = p.castleRook(white, kingside);
            if (rookCol != (kingside ? 7 : 0)) continue;
            boolean clear = true;
            for (int c = Math.min(4, rookCol) + 1; c < Math.max(4, rookCol); c++) {
                if (p.squares[row][c] != null || p.isDuck(row, c)) clear = false;
            }
            if (clear) out.add(CoreMove.castle(row, 4, kingside ? 6 : 2, rookCol));
        }
    }

    /** The end of the game where kings are taken rather than mated: a missing king, or a draw. */
    protected GameStatus statusWithoutCheckRules(Position p) {
        if (p.king(true) == null || p.king(false) == null) return GameStatus.KING_CAPTURED;
        if (!canMate(p, true) && !canMate(p, false)) return GameStatus.INSUFFICIENT_MATERIAL;
        if (p.halfmoveClock >= 150) return GameStatus.SEVENTY_FIVE_MOVES;
        if (p.halfmoveClock >= 100) return GameStatus.FIFTY_MOVES;
        return GameStatus.PLAYING;
    }

    // ── small helpers ───────────────────────────────────────────────────────

    static boolean inside(int r, int c) {
        return r >= 0 && r < 8 && c >= 0 && c < 8;
    }

    static CorePiece[][] copy(CorePiece[][] src) {
        CorePiece[][] out = new CorePiece[8][];
        for (int r = 0; r < 8; r++) out[r] = src[r].clone();
        return out;
    }
}
