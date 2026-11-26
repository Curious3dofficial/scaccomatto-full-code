package com.scaccomatto.core;

/**
 * Three-check: normal chess, but giving check for the third time also wins. The pieces
 * move exactly as in {@link ClassicRules}; each position carries how many checks each side
 * has given ({@link Position#checksGiven}).
 */
public class ThreeCheckRules extends ClassicRules {

    public static final ThreeCheckRules INSTANCE = new ThreeCheckRules();

    /** Checks needed to win. */
    public static final int LIMIT = 3;

    @Override
    public Position play(Position p, CoreMove m) {
        Position next = super.play(p, m);
        if (!inCheck(next, next.whiteToMove)) return next;
        boolean moverWhite = p.whiteToMove;
        return next.withChecks(next.whiteChecks + (moverWhite ? 1 : 0), next.blackChecks + (moverWhite ? 0 : 1));
    }

    @Override
    public GameStatus status(Position p) {
        // the third check wins, even if it's also mate
        if (p.checksGiven(!p.whiteToMove) >= LIMIT) return GameStatus.THREE_CHECKS;
        return super.status(p);
    }
}
