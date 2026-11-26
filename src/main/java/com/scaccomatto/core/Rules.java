package com.scaccomatto.core;

import java.util.List;

/**
 * The rules of one kind of chess. Classic chess is {@link ClassicRules}; each variant
 * (Atomic, Three-check, ...) gets its own Rules that changes only what's different.
 */
public interface Rules {
    /** Every move the side to move may play. */
    List<CoreMove> legalMoves(Position position);

    /** The position after {@code move}, which must be one of {@link #legalMoves}. */
    Position play(Position position, CoreMove move);

    /**
     * Whether the game is over in this position on its own (mate, stalemate, material,
     * the move-count rules). Repetition needs the game so far: see {@link GameRecord}.
     */
    GameStatus status(Position position);
}
