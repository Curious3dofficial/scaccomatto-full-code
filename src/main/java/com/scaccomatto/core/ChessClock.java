package com.scaccomatto.core;

/**
 * A chess clock: each side's time left in milliseconds, with an increment added after each
 * move. It doesn't tick by itself -- whoever runs the game tells it how much time was used
 * ({@link #spend}) -- so it works the same on the desktop, on Android and in tests.
 */
public final class ChessClock {
    /** What a premove costs on the clock (as on chess.com): a tenth of a second. */
    public static final long PREMOVE_COST_MS = 100L;

    private long whiteMs, blackMs;
    private final long incrementMs;

    public ChessClock(long startMs, long incrementMs) {
        this.whiteMs = startMs;
        this.blackMs = startMs;
        this.incrementMs = incrementMs;
    }

    public long timeLeft(boolean white) {
        return white ? whiteMs : blackMs;
    }

    public void set(boolean white, long ms) {
        if (white) whiteMs = Math.max(0L, ms); else blackMs = Math.max(0L, ms);
    }

    /** Takes {@code usedMs} off {@code white}'s clock (never below zero) and returns what's left. */
    public long spend(boolean white, long usedMs) {
        long left = afterSpending(timeLeft(white), usedMs);
        set(white, left);
        return left;
    }

    /** The increment, after {@code white} has moved. */
    public void addIncrement(boolean white) {
        set(white, timeLeft(white) + incrementMs);
    }

    /** A premove played itself: it still costs {@link #PREMOVE_COST_MS}. */
    public long chargePremove(boolean white) {
        return spend(white, PREMOVE_COST_MS);
    }

    public boolean flagged(boolean white) {
        return timeLeft(white) <= 0;
    }

    /** {@code before} minus {@code usedMs}, never below zero. */
    public static long afterSpending(long before, long usedMs) {
        return Math.max(0L, before - usedMs);
    }

    /** True if the clock just went from above {@code thresholdMs} to at or below it. */
    public static boolean crossed(long before, long after, long thresholdMs) {
        return before > thresholdMs && after <= thresholdMs;
    }

    /**
     * Clock text: under ten seconds with hundredths ("09.87"), otherwise rounded up to whole
     * seconds: "MM:SS", "H:MM:SS", or days and hours for very long games ("4d 23h").
     */
    public static String format(long ms) {
        if (ms < 0) ms = 0;
        if (ms < 10_000L) {
            long hundredths = ms / 10;
            return String.format("%02d.%02d", hundredths / 100, hundredths % 100);
        }
        return formatSeconds((int) ((ms + 999) / 1000));
    }

    /** Whole seconds as "MM:SS", "H:MM:SS", or days and hours ("4d 23h"). */
    public static String formatSeconds(int totalSeconds) {
        if (totalSeconds < 0) totalSeconds = 0;
        if (totalSeconds >= 86_400) {
            return (totalSeconds / 86_400) + "d " + ((totalSeconds % 86_400) / 3600) + "h";
        }
        if (totalSeconds >= 3600) {
            return String.format("%d:%02d:%02d", totalSeconds / 3600, (totalSeconds % 3600) / 60, totalSeconds % 60);
        }
        return String.format("%02d:%02d", totalSeconds / 60, totalSeconds % 60);
    }
}
