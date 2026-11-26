package com.scaccomatto.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A game as it's played: the starting position, the moves, and every position along the
 * way. It knows the one rule a single position can't: repetition.
 */
public final class GameRecord {
    private final Rules rules;
    private final List<Position> positions = new ArrayList<>();
    private final List<CoreMove> moves = new ArrayList<>();
    private final Map<String, Integer> seen = new HashMap<>();

    public GameRecord(Rules rules, Position start) {
        this.rules = rules;
        positions.add(start);
        seen.merge(start.key(), 1, Integer::sum);
    }

    public Position current() {
        return positions.get(positions.size() - 1);
    }

    public List<CoreMove> moves() {
        return Collections.unmodifiableList(moves);
    }

    public List<Position> positions() {
        return Collections.unmodifiableList(positions);
    }

    /** Plays {@code move} (it must be legal) and returns the new position. */
    public Position play(CoreMove move) {
        if (!rules.legalMoves(current()).contains(move)) {
            throw new IllegalArgumentException(move + " isn't legal in " + current().toFen());
        }
        Position next = rules.play(current(), move);
        positions.add(next);
        moves.add(move);
        seen.merge(next.key(), 1, Integer::sum);
        return next;
    }

    /** Takes the last move back. */
    public void undo() {
        if (moves.isEmpty()) return;
        Position last = positions.remove(positions.size() - 1);
        moves.remove(moves.size() - 1);
        seen.merge(last.key(), -1, Integer::sum);
    }

    /** How many times the current position has stood on the board. */
    public int repetitions() {
        return seen.getOrDefault(current().key(), 0);
    }

    /**
     * Whether the game is over: everything {@link Rules#status} checks, plus three- and
     * fivefold repetition (mate and stalemate come first, as in the laws of chess).
     */
    public GameStatus status() {
        GameStatus s = rules.status(current());
        if (s == GameStatus.CHECKMATE || s == GameStatus.STALEMATE || s == GameStatus.INSUFFICIENT_MATERIAL) return s;
        int reps = repetitions();
        if (reps >= 5) return GameStatus.FIVEFOLD_REPETITION;
        if (reps >= 3) return GameStatus.THREEFOLD_REPETITION;
        return s;
    }
}
