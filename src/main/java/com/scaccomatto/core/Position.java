package com.scaccomatto.core;

/**
 * A chess position: where the pieces are, whose turn it is, who may still castle and with
 * which rook, whether en passant is possible, and the move counters. This is everything
 * FEN holds, and nothing about screens, sounds or animation.
 *
 * <p>Positions don't change once made; playing a move ({@link ClassicRules#play}) gives a
 * new one. Rows and columns are counted like the game board: row 0 is rank 8, column 0 is
 * the a-file.
 */
public final class Position {
    final CorePiece[][] squares;
    final boolean whiteToMove;
    /** Castling rooks' columns: [white kingside, white queenside, black kingside, black queenside], -1 = gone. */
    final int[] castleRooks;
    /** The column of a pawn that has just moved two squares (en passant may be possible), or -1. */
    final int epCol;
    final int halfmoveClock;
    final int fullmoveNumber;
    /** Three-check: how many checks each side has given so far (always 0 in other games). */
    final int whiteChecks, blackChecks;
    /** Duck chess: the duck's square as row * 8 + col, or -1 (no duck, or not Duck chess). */
    final int duck;

    Position(CorePiece[][] squares, boolean whiteToMove, int[] castleRooks, int epCol, int halfmoveClock, int fullmoveNumber) {
        this(squares, whiteToMove, castleRooks, epCol, halfmoveClock, fullmoveNumber, 0, 0);
    }

    Position(CorePiece[][] squares, boolean whiteToMove, int[] castleRooks, int epCol, int halfmoveClock,
             int fullmoveNumber, int whiteChecks, int blackChecks) {
        this(squares, whiteToMove, castleRooks, epCol, halfmoveClock, fullmoveNumber, whiteChecks, blackChecks, -1);
    }

    Position(CorePiece[][] squares, boolean whiteToMove, int[] castleRooks, int epCol, int halfmoveClock,
             int fullmoveNumber, int whiteChecks, int blackChecks, int duck) {
        this.duck = duck;
        this.squares = squares;
        this.whiteToMove = whiteToMove;
        this.castleRooks = castleRooks;
        this.epCol = epCol;
        this.halfmoveClock = halfmoveClock;
        this.fullmoveNumber = fullmoveNumber;
        this.whiteChecks = whiteChecks;
        this.blackChecks = blackChecks;
    }

    /** The same position with Three-check's check counts set. */
    public Position withChecks(int whiteChecks, int blackChecks) {
        return new Position(squares, whiteToMove, castleRooks, epCol, halfmoveClock, fullmoveNumber,
                Math.max(0, whiteChecks), Math.max(0, blackChecks), duck);
    }

    /** The same position with the duck on (row, col); (-1, -1) takes it off. */
    public Position withDuck(int row, int col) {
        return new Position(squares, whiteToMove, castleRooks, epCol, halfmoveClock, fullmoveNumber,
                whiteChecks, blackChecks, row < 0 ? -1 : row * 8 + col);
    }

    /** Duck chess: the duck's square as {row, col}, or null. */
    public int[] duck() {
        return duck < 0 ? null : new int[] {duck / 8, duck % 8};
    }

    /** True if the duck stands on (row, col). */
    public boolean isDuck(int row, int col) {
        return duck >= 0 && duck == row * 8 + col;
    }

    /**
     * A position from its parts (for a board that keeps its own pieces, like the game
     * screen). {@code castleRooks}: the castling rooks' columns as
     * [white kingside, white queenside, black kingside, black queenside], -1 = none.
     */
    public static Position of(CorePiece[][] squares, boolean whiteToMove, int[] castleRooks,
                              int enPassantCol, int halfmoveClock, int fullmoveNumber) {
        return new Position(ClassicRules.copy(squares), whiteToMove, castleRooks.clone(),
                enPassantCol, halfmoveClock, Math.max(1, fullmoveNumber));
    }

    public static final String START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";

    public static Position start() {
        return fromFen(START_FEN);
    }

    /** The piece on (row, col), or null. */
    public CorePiece at(int row, int col) {
        return squares[row][col];
    }

    public boolean whiteToMove() {
        return whiteToMove;
    }

    /** The column of the rook that {@code white} may still castle with on that side, or -1. */
    public int castleRook(boolean white, boolean kingside) {
        return castleRooks[(white ? 0 : 2) + (kingside ? 0 : 1)];
    }

    /** The column of a pawn that just moved two squares, or -1. */
    public int enPassantCol() {
        return epCol;
    }

    public int halfmoveClock() {
        return halfmoveClock;
    }

    public int fullmoveNumber() {
        return fullmoveNumber;
    }

    /** Three-check: how many checks {@code white} has given. */
    public int checksGiven(boolean white) {
        return white ? whiteChecks : blackChecks;
    }

    /** Where {@code white}'s king is, as {row, col}, or null if it has none. */
    public int[] king(boolean white) {
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                CorePiece p = squares[r][c];
                if (p != null && p.type == PieceType.KING && p.white == white) return new int[] {r, c};
            }
        }
        return null;
    }

    // ── FEN ─────────────────────────────────────────────────────────────────

    /**
     * Reads FEN. Castling may be written KQkq (the outermost rook on that side of the king)
     * or with the rook's file (Shredder-FEN, "HAha"), so Chess960 positions work too.
     */
    public static Position fromFen(String fen) {
        String[] p = fen.trim().split("\\s+");
        CorePiece[][] sq = new CorePiece[8][8];
        int duckSq = -1;
        String[] rows = p[0].split("/");
        if (rows.length != 8) throw new IllegalArgumentException("FEN needs 8 rows: " + fen);
        for (int r = 0; r < 8; r++) {
            int c = 0;
            for (char ch : rows[r].toCharArray()) {
                if (Character.isDigit(ch)) {
                    c += ch - '0';
                } else if (ch == '*') {               // the duck
                    duckSq = r * 8 + c++;
                } else {
                    CorePiece piece = CorePiece.fromFen(ch);
                    if (piece == null || c > 7) throw new IllegalArgumentException("bad FEN row: " + rows[r]);
                    sq[r][c++] = piece;
                }
            }
        }
        boolean white = p.length < 2 || !p[1].equals("b");
        int[] rooks = {-1, -1, -1, -1};
        String castling = p.length > 2 ? p[2] : "-";
        for (char ch : castling.toCharArray()) {
            if (ch == '-') continue;
            boolean w = Character.isUpperCase(ch);
            int row = w ? 7 : 0;
            int kingCol = -1;
            for (int c = 0; c < 8; c++) {
                CorePiece k = sq[row][c];
                if (k != null && k.type == PieceType.KING && k.white == w) kingCol = c;
            }
            if (kingCol < 0) continue;
            char l = Character.toLowerCase(ch);
            int rookCol = -1;
            if (l == 'k' || l == 'q') {
                boolean kingside = l == 'k';
                // the outermost rook on that side
                for (int c = kingside ? 7 : 0; kingside ? c > kingCol : c < kingCol; c += kingside ? -1 : 1) {
                    CorePiece rk = sq[row][c];
                    if (rk != null && rk.type == PieceType.ROOK && rk.white == w) { rookCol = c; break; }
                }
            } else if (l >= 'a' && l <= 'h') {
                rookCol = l - 'a';
            }
            if (rookCol < 0) continue;
            CorePiece rk = sq[row][rookCol];
            if (rk == null || rk.type != PieceType.ROOK || rk.white != w) continue;
            rooks[(w ? 0 : 2) + (rookCol > kingCol ? 0 : 1)] = rookCol;
        }
        int epCol = -1;
        if (p.length > 3 && p[3].length() == 2 && p[3].charAt(0) >= 'a' && p[3].charAt(0) <= 'h') {
            epCol = p[3].charAt(0) - 'a';
        }
        int half = 0, full = 1;
        try { if (p.length > 4) half = Integer.parseInt(p[4]); } catch (NumberFormatException ignored) { }
        try { if (p.length > 5) full = Math.max(1, Integer.parseInt(p[5])); } catch (NumberFormatException ignored) { }
        // Three-check, lichess style: "+1+0" at the end = checks White and Black have given
        int wc = 0, bc = 0;
        if (p.length > 6 && p[6].matches("\\+\\d+\\+\\d+")) {
            String[] n = p[6].substring(1).split("\\+");
            wc = Integer.parseInt(n[0]);
            bc = Integer.parseInt(n[1]);
        }
        return new Position(sq, white, rooks, epCol, half, full, wc, bc, duckSq);
    }

    /** FEN; in Three-check, once a check has been given, with "+W+B" (checks given) at the end. */
    public String toFen() {
        String fen = placement() + " " + (whiteToMove ? "w" : "b") + " " + castlingText() + " "
                + enPassantText() + " " + halfmoveClock + " " + fullmoveNumber;
        return whiteChecks + blackChecks > 0 ? fen + " +" + whiteChecks + "+" + blackChecks : fen;
    }

    /**
     * What counts for repetition: pieces, side to move, castling and en passant. Two
     * positions with the same key are the same position.
     */
    public String key() {
        String key = placement() + " " + (whiteToMove ? "w" : "b") + " " + castlingText() + " " + enPassantText();
        return whiteChecks + blackChecks > 0 ? key + " +" + whiteChecks + "+" + blackChecks : key;
    }

    String placement() {
        StringBuilder sb = new StringBuilder();
        for (int r = 0; r < 8; r++) {
            int empty = 0;
            for (int c = 0; c < 8; c++) {
                CorePiece piece = squares[r][c];
                boolean duckHere = isDuck(r, c);
                if (piece == null && !duckHere) { empty++; continue; }
                if (empty > 0) { sb.append(empty); empty = 0; }
                sb.append(duckHere ? '*' : piece.fenChar());
            }
            if (empty > 0) sb.append(empty);
            if (r < 7) sb.append('/');
        }
        return sb.toString();
    }

    private String castlingText() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            int col = castleRooks[i];
            if (col < 0) continue;
            boolean white = i < 2, kingside = i % 2 == 0;
            // KQkq when it's the outermost rook (always so in normal chess), else the file
            boolean outermost = true;
            int row = white ? 7 : 0;
            for (int c = col + (kingside ? 1 : -1); c >= 0 && c < 8; c += kingside ? 1 : -1) {
                CorePiece rk = squares[row][c];
                if (rk != null && rk.type == PieceType.ROOK && rk.white == white) outermost = false;
            }
            char ch = outermost ? (kingside ? 'k' : 'q') : (char) ('a' + col);
            sb.append(white ? Character.toUpperCase(ch) : ch);
        }
        return sb.length() == 0 ? "-" : sb.toString();
    }

    /**
     * The en passant square, written only when a pawn is next to the one that moved two
     * squares and could take it (the same rule the game board has always used).
     */
    private String enPassantText() {
        if (epCol < 0) return "-";
        int pawnRow = whiteToMove ? 3 : 4;             // the pawn that just moved two squares
        CorePiece pawn = squares[pawnRow][epCol];
        if (pawn == null || pawn.type != PieceType.PAWN || pawn.white == whiteToMove) return "-";
        for (int dc = -1; dc <= 1; dc += 2) {
            int c = epCol + dc;
            if (c < 0 || c > 7) continue;
            CorePiece p = squares[pawnRow][c];
            if (p != null && p.type == PieceType.PAWN && p.white == whiteToMove) {
                return CoreMove.square(whiteToMove ? 2 : 5, epCol);
            }
        }
        return "-";
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Position && toFen().equals(((Position) o).toFen());
    }

    @Override
    public int hashCode() {
        return toFen().hashCode();
    }

    @Override
    public String toString() {
        return toFen();
    }
}
