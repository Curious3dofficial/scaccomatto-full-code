package com.scaccomatto.core;

/**
 * Whether a game goes on, and if not, why it ended. When a game is won (not a draw), the
 * winner is always the side that just moved -- the one NOT to move in the final position.
 */
public enum GameStatus {
    PLAYING(false),
    CHECKMATE(false),
    STALEMATE(true),
    INSUFFICIENT_MATERIAL(true),
    THREEFOLD_REPETITION(true),
    FIVEFOLD_REPETITION(true),
    FIFTY_MOVES(true),
    SEVENTY_FIVE_MOVES(true),
    /** Three-check: the side that just moved has given its third check. */
    THREE_CHECKS(false),
    /** King of the Hill: the side that just moved has its king on d4, e4, d5 or e5. */
    KING_ON_HILL(false),
    /** King of the Hill: both kings on the hill (only from a set-up position). */
    BOTH_KINGS_ON_HILL(true),
    /** Atomic: the side that just moved blew up the other king. */
    KING_EXPLODED(false),
    /**
     * Atomic: the side that just moved blew up its OWN king (even if the other went too).
     * The one exception to the rule above: here the side to move is the winner.
     */
    OWN_KING_EXPLODED(false),
    /** Duck chess, Fog of War: the side that just moved took the other king. */
    KING_CAPTURED(false);

    public final boolean draw;

    GameStatus(boolean draw) {
        this.draw = draw;
    }

    public boolean over() {
        return this != PLAYING;
    }
}
