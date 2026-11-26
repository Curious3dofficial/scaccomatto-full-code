package com.scaccomatto.core;

/**
 * Something that happened in a game, announced by the board for whoever cares: the sounds,
 * the move list, a future Android screen. The board says what happened; it doesn't decide
 * what it sounds or looks like.
 */
public final class GameEvent {

    public enum Kind {
        /** A move was played (capture/castle/promotion/check say what kind). */
        MOVE_PLAYED,
        /** A move was shown again while stepping through the game's history. */
        MOVE_SHOWN,
        /** A premove was queued. */
        PREMOVE_QUEUED,
        /** The player tried a move that isn't allowed. */
        ILLEGAL_MOVE,
        /** A capture bounced off a protected piece. */
        CAPTURE_BLOCKED,
        /** Atomic: a capture went off. */
        EXPLOSION,
        /** Duck chess: the duck appeared for the first time. */
        DUCK_APPEARED,
        /** Duck chess: the duck landed on its new square. */
        DUCK_LANDED,
        /** Three-check: the third check -- the king is about to go. */
        THIRD_CHECK,
        /** Checkmate ({@link #whiteWon} says who won). */
        CHECKMATE
    }

    public final Kind kind;
    public final boolean capture, castle, promotion, check;
    /** CHECKMATE: true if White won. */
    public final boolean whiteWon;

    private GameEvent(Kind kind, boolean capture, boolean castle, boolean promotion, boolean check, boolean whiteWon) {
        this.kind = kind;
        this.capture = capture;
        this.castle = castle;
        this.promotion = promotion;
        this.check = check;
        this.whiteWon = whiteWon;
    }

    public static GameEvent of(Kind kind) {
        return new GameEvent(kind, false, false, false, false, false);
    }

    public static GameEvent move(boolean capture, boolean castle, boolean promotion, boolean check) {
        return new GameEvent(Kind.MOVE_PLAYED, capture, castle, promotion, check, false);
    }

    public static GameEvent moveShown(boolean capture, boolean castle, boolean promotion, boolean check) {
        return new GameEvent(Kind.MOVE_SHOWN, capture, castle, promotion, check, false);
    }

    public static GameEvent checkmate(boolean whiteWon) {
        return new GameEvent(Kind.CHECKMATE, false, false, false, false, whiteWon);
    }

    @Override
    public String toString() {
        return kind + (capture ? " capture" : "") + (castle ? " castle" : "") + (promotion ? " promotion" : "")
                + (check ? " check" : "") + (kind == Kind.CHECKMATE ? (whiteWon ? " white" : " black") : "");
    }
}
