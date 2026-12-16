import javax.swing.JRootPane;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.util.Map;

/**
 * A friend's challenge put off until the game in progress is over ("Schedule").
 *
 * <p>The challenged player (the guest) presses Schedule while in a game. Their challenge card
 * closes and a toast in the bottom right says the game is scheduled. The moment their
 * current game is over and the loading curtains have opened back onto the menus, the curtains
 * close again straight away and the scheduled game is joined.
 *
 * <p>The challenger (the host) keeps their game open and waiting meanwhile. Their card says
 * it's scheduled and can be closed; then a toast says the same, and that no other game can
 * be joined until it starts. Wherever they are when it starts -- the menus, a bot game, the
 * analysis board -- they're taken straight into it.
 *
 * <p>Either can cancel from the toast: the other one's Cancel turns into a red "Cancelled",
 * and their toast leaves 10 seconds later.
 *
 * <p>In Firebase: schedules/HOST/GUEST = {state: scheduled | starting | cancelled, seen}.
 * The guest's app updates "seen" every 30 seconds, so a guest who closed the game doesn't
 * keep the host waiting forever.
 */
final class ScheduledGame {
    private static ScheduledGame current;

    private final boolean host;
    private final String hostUid, guestUid, otherName, variant, timeLabel;
    private final String code;                    // (the guest's: what to join)
    private ChallengeUi.ScheduleToast toast;
    private Runnable stopHosting;                 // (the host's: closes their waiting game)
    private Runnable onOff;                       // (the host's card, while open: it's off)
    private final Timer poll;
    private long lastBeat;
    private long missingSince;
    private boolean over;

    private ScheduledGame(boolean host, String hostUid, String guestUid, String otherName,
                          String variant, String timeLabel, String code) {
        this.host = host;
        this.hostUid = hostUid;
        this.guestUid = guestUid;
        this.otherName = otherName;
        this.variant = variant;
        this.timeLabel = timeLabel;
        this.code = code;
        poll = new Timer(3000, e -> check());
    }

    /** A game is scheduled right now (on either side). */
    static boolean active() { return current != null; }

    /**
     * The host may not start or join another game while one is scheduled: says so (with the
     * reason) and returns true.
     */
    static boolean blocksOtherGames(java.awt.Component anchor) {
        if (current == null || !current.host) return false;
        BigPopup.info(anchor, BigPopup.Tone.PRIMARY, BigPopup.Icon.INFO, "Game scheduled",
                "You have a game scheduled with " + current.otherName + ". Cancel it first to play a different one.",
                "OK");
        return true;
    }

    // ── the guest ───────────────────────────────────────────────────────────

    /** Pressed Schedule on a friend's challenge while in a game. */
    static void scheduleAsGuest(MainMenu mm, Friends.Challenge c) {
        String me = FirebaseLink.accountId();
        if (me == null || mm == null) return;
        if (current != null) current.finish(false);
        ScheduledGame g = new ScheduledGame(false, c.fromUid, me, c.fromName, c.variant, c.timeLabel, c.code);
        current = g;
        background(() -> {
            Friends.setSchedule(c.fromUid, me, "scheduled");
            Friends.answerChallenge(c.fromUid);           // the challenge itself is answered
        });
        g.lastBeat = System.currentTimeMillis();
        g.showToast(mm.getRootPane(), "It starts when this game ends.");
        g.poll.start();
    }

    /**
     * The curtains have just opened onto the menus (a game was left): if a game is scheduled
     * here, it starts now -- the curtains come straight back.
     */
    static void afterCurtainsOpened(MainMenu mm) {
        ScheduledGame g = current;
        if (g == null || g.host || mm.gameOnScreen()) return;
        current = null;
        g.over = true;
        g.poll.stop();
        if (g.toast != null) g.toast.close();
        background(() -> Friends.setSchedule(g.hostUid, g.guestUid, "starting"));
        // a short beat on the menu (so it reads as "back, and straight into the next game")
        Timer go = new Timer(300, e -> mm.acceptChallenge(g.code));
        go.setRepeats(false);
        go.start();
        // the note is tidied away once the game has had time to start
        Timer tidy = new Timer(20_000, e -> background(() -> Friends.clearSchedule(g.hostUid, g.guestUid)));
        tidy.setRepeats(false);
        tidy.start();
    }

    // ── the host ────────────────────────────────────────────────────────────

    /**
     * The challenged friend chose Schedule. {@code stopHosting} closes the waiting game if
     * it's cancelled; {@code onOff} tells the open "Challenging" card it's off.
     */
    static ScheduledGame scheduledAsHost(String guestUid, String guestName, String variant, String timeLabel,
                                         Runnable stopHosting, Runnable onOff) {
        String me = FirebaseLink.accountId();
        if (me == null) return null;
        if (current != null) current.finish(false);
        ScheduledGame g = new ScheduledGame(true, me, guestUid, guestName, variant, timeLabel, null);
        g.stopHosting = stopHosting;
        g.onOff = onOff;
        current = g;
        g.poll.start();
        return g;
    }

    /** The host closed the "Challenging" card: the toast takes over. */
    void cardClosed(JRootPane root) {
        onOff = null;
        if (over || toast != null) return;
        showToast(root, "You can't join another game until it starts.");
    }

    /** The scheduled game has started (the host's game connected). */
    static void started() {
        ScheduledGame g = current;
        if (g == null) return;
        current = null;
        g.over = true;
        g.poll.stop();
        if (g.toast != null) g.toast.close();
    }

    // ── both ────────────────────────────────────────────────────────────────

    private void showToast(JRootPane root, String note) {
        if (root == null) return;
        toast = new ChallengeUi.ScheduleToast(root, otherName, variant, timeLabel, note, this::cancelByMe);
        toast.open();
    }

    /** Pressed Cancel on the toast. */
    private void cancelByMe() {
        if (over) return;
        background(() -> Friends.setSchedule(hostUid, guestUid, "cancelled"));
        finish(false);
        if (toast != null) toast.close();
    }

    /** The other player cancelled (or left): a red "Cancelled", gone in 10 seconds. */
    private void cancelledByThem(String why) {
        if (over) return;
        finish(true);
        if (toast != null) toast.showCancelled();
        if (onOff != null) onOff.run();
        else if (toast == null && host) {
            // (no card and no toast: nothing to show it on)
            System.err.println("Scheduled game off: " + why);
        }
    }

    private void finish(boolean byThem) {
        over = true;
        poll.stop();
        if (current == this) current = null;
        if (host && stopHosting != null) stopHosting.run();
        if (byThem) background(() -> Friends.clearSchedule(hostUid, guestUid));
    }

    private void check() {
        if (over) return;
        long now = System.currentTimeMillis();
        boolean beat = !host && now - lastBeat > 30_000;
        if (beat) lastBeat = now;
        background(() -> {
            if (beat) Friends.scheduleSeen(hostUid, guestUid);
            Map<String, Object> m;
            try {
                m = Friends.schedule(hostUid, guestUid);
            } catch (Exception e) {
                return;                                   // no answer right now: try again
            }
            SwingUtilities.invokeLater(() -> react(m));
        });
    }

    private void react(Map<String, Object> m) {
        if (over) return;
        String state = m == null || m.isEmpty() ? null : FirebaseLink.str(m.get("state"));
        long now = System.currentTimeMillis();
        if ("cancelled".equals(state)) {
            cancelledByThem(otherName + " cancelled the game.");
            return;
        }
        if (state == null) {
            // gone without a word: give it a moment (it's being started), then it's off
            if (missingSince == 0) missingSince = now;
            if (now - missingSince > 30_000) cancelledByThem(otherName + " cancelled the game.");
            return;
        }
        missingSince = 0;
        if (host && "scheduled".equals(state)) {
            long seen = FirebaseLink.num(m.get("seen"), 0);
            if (seen > 0 && FirebaseLink.serverTimeKnown() && FirebaseLink.serverNow() - seen > 150_000) {
                background(() -> Friends.setSchedule(hostUid, guestUid, "cancelled"));
                cancelledByThem(otherName + " left the game.");
            }
        }
    }

    private static void background(Runnable r) {
        Thread t = new Thread(() -> {
            try { r.run(); } catch (Exception e) { System.err.println("Scheduled game: " + e.getMessage()); }
        }, "scheduled-game");
        t.setDaemon(true);
        t.start();
    }
}
