package com.scaccomatto.core;

/**
 * King of the Hill: normal chess, but walking your king onto one of the four centre
 * squares (d4, e4, d5, e5) also wins. The pieces move exactly as in {@link ClassicRules}.
 */
public class KingOfTheHillRules extends ClassicRules {

    public static final KingOfTheHillRules INSTANCE = new KingOfTheHillRules();

    /** True for the hill: d4, e4, d5 and e5 (rows 3-4, columns 3-4). */
    public static boolean onHill(int row, int col) {
        return (row == 3 || row == 4) && (col == 3 || col == 4);
    }

    @Override
    public GameStatus status(Position p) {
        int[] white = p.king(true), black = p.king(false);
        boolean whiteOn = white != null && onHill(white[0], white[1]);
        boolean blackOn = black != null && onHill(black[0], black[1]);
        if (whiteOn && blackOn) return GameStatus.BOTH_KINGS_ON_HILL;
        if (whiteOn || blackOn) return GameStatus.KING_ON_HILL;
        return super.status(p);
    }
}
