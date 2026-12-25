/**
 * Small finishing touches on move names: the check (+) and mate (#) signs, and castling in
 * Chess960, where the king can move just one square and the move would otherwise be shown
 * as plain squares ("d1c1").
 */
final class MoveMarks {
    private MoveMarks() { }

    /** {@code san} with "+" or "#" added if the move left the other side in check or mated. */
    static String withCheck(String san, String fenAfter) {
        if (san == null || san.isBlank() || fenAfter == null) return san;
        if (san.endsWith("+") || san.endsWith("#")) return san;
        try {
            argus.board.Board b = argus.board.Board.fromFen(fenAfter);
            if (!b.inCheck()) return san;
            argus.move.MoveList replies = new argus.move.MoveList();
            argus.move.MoveGen.generate(b, replies);
            return san + (replies.size == 0 ? "#" : "+");
        } catch (Exception e) {
            return san;     // a position the engine can't read (some variants): leave it as it is
        }
    }

    /**
     * "O-O" or "O-O-O" (with + or #) if the move from {@code before} to {@code after} was a
     * castle: the king and a rook of the same side both moved. Null otherwise.
     */
    static String castling(String before, String after) {
        char[][] a = board(before), b = board(after);
        if (a == null || b == null) return null;
        for (boolean white : new boolean[] {true, false}) {
            char king = white ? 'K' : 'k', rook = white ? 'R' : 'r';
            int[] ka = find(a, king), kb = find(b, king);
            if (ka == null || kb == null || (ka[0] == kb[0] && ka[1] == kb[1]) || ka[0] != kb[0]) continue;
            int rooksMoved = 0;
            for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) if ((a[r][c] == rook) != (b[r][c] == rook)) rooksMoved++;
            if (rooksMoved == 0) continue;           // just the king walking
            String san = kb[1] <= 3 ? "O-O-O" : "O-O";
            return withCheck(san, after);
        }
        return null;
    }

    private static int[] find(char[][] b, char p) {
        for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) if (b[r][c] == p) return new int[] {r, c};
        return null;
    }

    private static char[][] board(String fen) {
        if (fen == null) return null;
        String[] rows = fen.trim().split("\\s+")[0].split("/");
        if (rows.length != 8) return null;
        char[][] out = new char[8][8];
        for (int r = 0; r < 8; r++) {
            int c = 0;
            for (char ch : rows[r].toCharArray()) {
                if (Character.isDigit(ch)) c += ch - '0';
                else if (c < 8) out[r][c++] = ch;
            }
        }
        return out;
    }
}
