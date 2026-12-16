import java.util.prefs.Preferences;

/**
 * Rated games can't be dodged by quitting.
 *
 * <p>As soon as a rated (Quick Match) game is under way, this computer writes down "this
 * game counts as a loss unless it finishes properly". When the game ends the normal way,
 * the real result replaces it and, once the rating has moved, the note is wiped. If the
 * app is closed, killed or crashes in the middle instead, the note is still there next
 * time: right after signing in, the leftover result is sent like any other, so a player
 * who quits a losing game loses the rating points anyway (the opponent already gets the
 * win after a few minutes, see the database rules).
 *
 * <p>The same goes for a result that couldn't be sent at the end of a game (no internet
 * just then): it's sent next time instead of being lost.
 */
final class RatedGuard {
    private RatedGuard() { }

    private static final Preferences ROOT =
            Preferences.userNodeForPackage(RatedGuard.class).node("ratedPending");

    /** This account's notes (null while signed out). */
    private static Preferences mine() {
        String me = FirebaseLink.accountId();
        return me == null ? null : ROOT.node(me);
    }

    /** Preference node names can't hold every character a game code can. */
    private static String key(String code) {
        return code.replaceAll("[^A-Za-z0-9]", "_");
    }

    /**
     * A rated game has started (called on every move; only the first one writes the note).
     * Returns the game's code once it's noted, else null.
     */
    static synchronized String started(NetworkManager net, Double opponentRating) {
        if (net == null || !net.isRated()) return null;
        Preferences p = mine();
        String code = net.onlineCode(), opp = net.opponentUid();
        if (p == null || code == null || opp == null) return null;
        Preferences g = p.node(key(code));
        if (g.get("opp", null) == null) {
            g.put("code", code);
            g.put("opp", opp);
            g.put("result", "loss");             // until the game says otherwise
            if (opponentRating != null) g.putDouble("oppRating", opponentRating);
            g.putLong("at", System.currentTimeMillis());
            flush(p);
        }
        return code;
    }

    /** The game finished: this is its real result ("win", "loss" or "draw"). */
    static synchronized void result(String code, String result) {
        Preferences p = mine();
        if (p == null || code == null || result == null) return;
        try {
            if (!p.nodeExists(key(code))) return;
        } catch (Exception e) {
            return;
        }
        p.node(key(code)).put("result", result);
        flush(p);
    }

    /** The rating has moved (or the game must not count at all): nothing left to send. */
    static synchronized void settled(String code) {
        Preferences p = mine();
        if (p == null || code == null) return;
        try {
            if (p.nodeExists(key(code))) p.node(key(code)).removeNode();
        } catch (Exception ignored) {
        }
        flush(p);
    }

    /**
     * After signing in (and after a game ends without its own way to send the result):
     * sends every result still waiting, in the background. One that the database refuses
     * (the game was already counted, or the results don't match) is dropped; one that
     * fails for lack of internet waits for next time.
     */
    static void sendLeftovers() {
        Thread t = new Thread(() -> {
            Preferences p;
            String[] games;
            synchronized (RatedGuard.class) {
                p = mine();
                if (p == null) return;
                try { games = p.childrenNames(); } catch (Exception e) { return; }
            }
            AccountApiClient api = new AccountApiClient();
            for (String k : games) {
                Preferences g = p.node(k);
                String code = g.get("code", null), opp = g.get("opp", null), result = g.get("result", "loss");
                double r = g.getDouble("oppRating", -1);
                if (code == null || opp == null) { settled(code); continue; }
                try {
                    api.recordOnlineResult(result, code, opp, r > 0 ? r : null);
                    settled(code);
                } catch (AccountApiClient.ApiException e) {
                    if (e.getStatusCode() >= 400 && e.getStatusCode() < 500) settled(code);   // refused for good
                } catch (Exception e) {
                    // no internet right now: try again next time
                }
            }
        }, "rated-leftovers");
        t.setDaemon(true);
        t.start();
    }

    private static void flush(Preferences p) {
        try { p.flush(); } catch (Exception ignored) { }
    }
}
