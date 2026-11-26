package com.scaccomatto.core;

/**
 * Atomic chess as Scaccomatto plays it: pieces move and give check as in normal chess, and
 * every capture is an explosion. The capturing piece, the captured one and every piece on
 * the eight squares around the capture square are removed -- except pawns next to it, which
 * survive. Blowing up the other king wins; blowing up your own loses, even if theirs goes
 * with it.
 *
 * <p>Unlike some other sites' Atomic, the check rules are normal chess's (a king may capture,
 * and kings next to each other still count as check), which is how the game has always
 * played it.
 */
public class AtomicRules extends ClassicRules {

    public static final AtomicRules INSTANCE = new AtomicRules();

    /** Does a piece on a blast square go? The captured/capturing square always; around it, all but pawns. */
    public static boolean destroyedByBlast(boolean isPawn, boolean isCentre) {
        return isCentre || !isPawn;
    }

    @Override
    public Position play(Position p, CoreMove m) {
        boolean capture = m.enPassant || (!m.castle && p.squares[m.toRow][m.toCol] != null);
        Position next = super.play(p, m);
        if (!capture) return next;
        CorePiece[][] sq = copy(next.squares);
        for (int r = m.toRow - 1; r <= m.toRow + 1; r++) {
            for (int c = m.toCol - 1; c <= m.toCol + 1; c++) {
                if (!inside(r, c) || sq[r][c] == null) continue;
                boolean centre = r == m.toRow && c == m.toCol;
                if (destroyedByBlast(sq[r][c].type == PieceType.PAWN, centre)) sq[r][c] = null;
            }
        }
        // castling rooks (or kings) that went up take their castling rights with them
        int[] rooks = next.castleRooks.clone();
        for (int i = 0; i < 4; i++) {
            boolean white = i < 2;
            int row = white ? 7 : 0;
            if (rooks[i] < 0) continue;
            CorePiece rook = sq[row][rooks[i]];
            boolean kingHome = false;
            for (int c = 0; c < 8; c++) {
                CorePiece k = sq[row][c];
                if (k != null && k.type == PieceType.KING && k.white == white) kingHome = true;
            }
            if (rook == null || rook.type != PieceType.ROOK || rook.white != white || !kingHome) rooks[i] = -1;
        }
        return new Position(sq, next.whiteToMove, rooks, next.epCol, next.halfmoveClock, next.fullmoveNumber,
                next.whiteChecks, next.blackChecks, next.duck);
    }

    /**
     * Whether a move leaves your king in check is judged as in normal chess, before the
     * blast -- the way the game has always decided it.
     */
    @Override
    protected boolean leavesKingInCheck(Position p, CoreMove m) {
        return ClassicRules.INSTANCE.inCheck(ClassicRules.INSTANCE.play(p, m), p.whiteToMove);
    }

    @Override
    public GameStatus status(Position p) {
        boolean moverWhite = !p.whiteToMove;
        boolean moverKing = p.king(moverWhite) != null, otherKing = p.king(!moverWhite) != null;
        if (!moverKing) return GameStatus.OWN_KING_EXPLODED;
        if (!otherKing) return GameStatus.KING_EXPLODED;
        return super.status(p);
    }
}
