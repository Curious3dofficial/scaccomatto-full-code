package com.scaccomatto.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Fog of War: you only see your own pieces and the squares they could move to or attack.
 * There's no check (you might not see it coming), so kings can be taken, and taking the
 * king wins. Castling is allowed as long as king and rook haven't moved and nothing stands
 * between them.
 *
 * <p>The rules don't hide anything themselves: {@link #visibility} says what a player sees,
 * and the screen draws the fog from it.
 */
public class FogOfWarRules extends ClassicRules {

    public static final FogOfWarRules INSTANCE = new FogOfWarRules();

    @Override
    public List<CoreMove> legalMoves(Position p) {
        List<CoreMove> out = new ArrayList<>(pseudoMoves(p));
        addCastlesWithoutCheckRules(p, out);
        return out;
    }

    @Override
    public GameStatus status(Position p) {
        return statusWithoutCheckRules(p);
    }

    /**
     * What {@code viewerWhite} sees: [row][col], true = visible. Their own pieces, and from
     * each one: a pawn's one (and from its start, two) empty squares ahead and both forward
     * diagonals; a knight's and a king's squares; a sliding piece's lines up to and
     * including the first piece in the way.
     */
    public static boolean[][] visibility(Position p, boolean viewerWhite) {
        boolean[][] seen = new boolean[8][8];
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                CorePiece piece = p.squares[r][c];
                if (piece == null || piece.white != viewerWhite) continue;
                seen[r][c] = true;
                switch (piece.type) {
                    case PAWN: {
                        int dir = piece.white ? -1 : 1, one = r + dir;
                        if (inside(one, c) && p.squares[one][c] == null) {
                            seen[one][c] = true;
                            int two = r + 2 * dir;
                            if (r == (piece.white ? 6 : 1) && inside(two, c) && p.squares[two][c] == null) seen[two][c] = true;
                        }
                        if (inside(one, c - 1)) seen[one][c - 1] = true;
                        if (inside(one, c + 1)) seen[one][c + 1] = true;
                        break;
                    }
                    case KNIGHT:
                        mark(seen, r, c, new int[][] {{-2, -1}, {-2, 1}, {-1, -2}, {-1, 2}, {1, -2}, {1, 2}, {2, -1}, {2, 1}});
                        break;
                    case KING:
                        mark(seen, r, c, new int[][] {{-1, -1}, {-1, 0}, {-1, 1}, {0, -1}, {0, 1}, {1, -1}, {1, 0}, {1, 1}});
                        break;
                    default: {
                        boolean diag = piece.type == PieceType.BISHOP || piece.type == PieceType.QUEEN;
                        boolean line = piece.type == PieceType.ROOK || piece.type == PieceType.QUEEN;
                        if (diag) for (int[] d : new int[][] {{-1, -1}, {-1, 1}, {1, -1}, {1, 1}}) ray(p, seen, r, c, d);
                        if (line) for (int[] d : new int[][] {{-1, 0}, {1, 0}, {0, -1}, {0, 1}}) ray(p, seen, r, c, d);
                    }
                }
            }
        }
        return seen;
    }

    private static void mark(boolean[][] seen, int r, int c, int[][] deltas) {
        for (int[] d : deltas) if (inside(r + d[0], c + d[1])) seen[r + d[0]][c + d[1]] = true;
    }

    private static void ray(Position p, boolean[][] seen, int r, int c, int[] d) {
        for (int rr = r + d[0], cc = c + d[1]; inside(rr, cc); rr += d[0], cc += d[1]) {
            seen[rr][cc] = true;
            if (p.squares[rr][cc] != null) break;
        }
    }
}
