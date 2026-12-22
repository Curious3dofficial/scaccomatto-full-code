import javax.swing.SwingUtilities;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.prefs.Preferences;

/**
 * Mutes, bans and warnings: the signed-in player's own (what they're not allowed to do
 * right now, and why), and -- for admins -- handing them out.
 *
 * <p>In Firebase:
 * <ul>
 *   <li><b>sanctions/UID/ID</b> -- the history, one entry per punishment: the offense, what
 *       it took away, from when until when, and whether the game or an admin gave it.</li>
 *   <li><b>restrictions/UID</b> -- what's in force now, as end times: chatUntil,
 *       searchUntil (Join Game), reportsUntil, requestsUntil; plus mustRename. The database
 *       rules read these, so a changed copy of the game can't get around them.</li>
 *   <li><b>admins/UID</b> = true -- who can punish (set by hand in the Firebase console).</li>
 * </ul>
 * A "ban" only closes Join Game (the search for an opponent). Private games and friends'
 * challenges still work.
 */
final class Sanctions {
    private Sanctions() { }

    /** The end time of something permanent (the year 3000). */
    static final long PERMANENT = 32_503_680_000_000L;

    /** Where appeals go (a placeholder until the appeal page exists). */
    static final String APPEAL_URL = "https://curious3dofficial.github.io/scaccomatto-appeal/";
    static final String APPEAL_SHOWN = "curious3dofficial.github.io/scaccomatto-appeal";

    /** One punishment in someone's history. */
    static final class Sanction implements Offense.Past {
        String id, offenseId, note, by;
        Offense.Kind kind;
        long start, until;
        boolean rename, resetRating, removePicture;

        @Override public String offense() { return offenseId; }
        @Override public Offense.Kind kind() { return kind; }
        @Override public long start() { return start; }
        @Override public long until() { return until; }

        Offense offenseOrNull() { return Offense.byId(offenseId); }

        /** "Insulting or harassing players" (or the id, for one this version doesn't know). */
        String reason() {
            Offense o = offenseOrNull();
            return o != null ? o.title : offenseId;
        }

        boolean activeAt(long now) {
            return kind != Offense.Kind.WARNING && until > now;
        }

        Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("offense", offenseId);
            m.put("kind", kind.name());
            m.put("start", start);
            m.put("until", until);
            m.put("by", by);
            if (note != null && !note.isBlank()) m.put("note", note.length() > 300 ? note.substring(0, 300) : note);
            if (rename) m.put("rename", true);
            if (resetRating) m.put("reset", true);
            if (removePicture) m.put("picture", true);
            return m;
        }

        static Sanction from(String id, Map<String, Object> m) {
            Sanction s = new Sanction();
            s.id = id;
            s.offenseId = FirebaseLink.str(m.get("offense"));
            try { s.kind = Offense.Kind.valueOf(FirebaseLink.str(m.get("kind"))); } catch (Exception e) { s.kind = Offense.Kind.WARNING; }
            s.start = FirebaseLink.num(m.get("start"), 0);
            s.until = FirebaseLink.num(m.get("until"), 0);
            s.by = FirebaseLink.str(m.get("by"));
            s.note = FirebaseLink.str(m.get("note"));
            s.rename = Boolean.TRUE.equals(m.get("rename"));
            s.resetRating = Boolean.TRUE.equals(m.get("reset"));
            s.removePicture = Boolean.TRUE.equals(m.get("picture"));
            return s;
        }
    }

    // ── the signed-in player's own ──────────────────────────────────────────

    private static volatile Map<String, Object> mine = new LinkedHashMap<>();
    private static volatile List<Sanction> myHistory = new ArrayList<>();
    private static volatile boolean admin;
    private static FirebaseLink.Listening listening;
    private static final List<Runnable> LISTENERS = new java.util.concurrent.CopyOnWriteArrayList<>();
    private static final Preferences SEEN = Preferences.userNodeForPackage(Sanctions.class).node("sanctionsSeen");

    /** Runs (on the UI thread) whenever the player's restrictions change. */
    static void onChange(Runnable r) { if (r != null) LISTENERS.add(r); }
    static void removeOnChange(Runnable r) { LISTENERS.remove(r); }

    /**
     * "has been muted for 1 hour", "has been permanently banned", "has been warned": how a
     * punishment reads in a game's chat (after the player's name). Null for ones the chat
     * doesn't mention (paused reports or friend requests).
     */
    static String chatLine(Offense.Kind kind, long durationMs) {
        String how = durationMs < 0 || durationMs >= PERMANENT ? null : spoken(durationMs);
        switch (kind) {
            case WARNING: return "has been warned";
            case MUTE: return how == null ? "has been permanently muted" : "has been muted for " + how;
            case BAN: return how == null ? "has been permanently banned" : "has been banned for " + how;
            default: return null;
        }
    }

    /** 10 minutes, 1 hour, 3 days. */
    static String spoken(long ms) {
        if (ms % Offense.DAY == 0) { long d = ms / Offense.DAY; return d + (d == 1 ? " day" : " days"); }
        if (ms % Offense.HOUR == 0) { long h = ms / Offense.HOUR; return h + (h == 1 ? " hour" : " hours"); }
        long m = Math.max(1, ms / Offense.MIN);
        return m + (m == 1 ? " minute" : " minutes");
    }

    /** After signing in: load what's in force, keep listening, and say so once if it's new. */
    static synchronized void signedIn() {
        stopListening();
        String me = FirebaseLink.accountId();
        if (me == null) return;
        Thread t = new Thread(() -> {
            try { admin = Boolean.TRUE.equals(FirebaseLink.get("admins/" + me)); } catch (Exception e) { admin = false; }
            reloadMine();
            SwingUtilities.invokeLater(SanctionPanel::showIfNew);
        }, "sanctions-load");
        t.setDaemon(true);
        t.start();
        // a new mute or ban takes effect straight away, mid-game too
        listening = FirebaseLink.listen("restrictions/" + me, (path, data) -> reloadLater(), null);
        historyListening = FirebaseLink.listen("sanctions/" + me, (path, data) -> reloadLater(), null);
    }

    static synchronized void signedOut() {
        stopListening();
        mine = new LinkedHashMap<>();
        myHistory = new ArrayList<>();
        admin = false;
        fire();
    }

    private static FirebaseLink.Listening historyListening;

    private static void reloadLater() {
        Thread r = new Thread(() -> {
            reloadMine();
            SwingUtilities.invokeLater(SanctionPanel::showIfNew);
        }, "sanctions-reload");
        r.setDaemon(true);
        r.start();
    }

    private static void stopListening() {
        if (listening != null) listening.stop();
        listening = null;
        if (historyListening != null) historyListening.stop();
        historyListening = null;
    }

    private static void reloadMine() {
        String me = FirebaseLink.accountId();
        if (me == null) return;
        try {
            mine = new LinkedHashMap<>(FirebaseLink.asMap(FirebaseLink.get("restrictions/" + me)));
        } catch (Exception e) {
            return;                                    // keep what we had
        }
        try {
            myHistory = history(me);
        } catch (Exception ignored) {
        }
        applyToMe(me);
        fire();
    }

    /**
     * A new punishment that took the picture or reset the name: this copy of the game drops
     * the picture it still has in memory and fetches the new name, straight away (not only
     * after a restart). Each punishment does it once.
     */
    private static void applyToMe(String me) {
        String key = "applied:" + me;
        long done = SEEN.getLong(key, -1);
        long newest = 0;
        boolean picture = false, name = false;
        for (Sanction s : myHistory) {
            newest = Math.max(newest, s.start);
            if (done >= 0 && s.start > done) {
                picture |= s.removePicture;
                name |= s.rename;
            }
        }
        if (newest > done) {
            SEEN.putLong(key, newest);
            try { SEEN.flush(); } catch (Exception ignored) { }
        }
        // (the first time on this computer: what's on the account is already current)
        if (done < 0 || !(picture || name)) return;
        boolean p = picture, n = name;
        SwingUtilities.invokeLater(() -> AccountPopup.punishmentApplied(p, n));
    }

    private static void fire() {
        SwingUtilities.invokeLater(() -> { for (Runnable r : LISTENERS) { try { r.run(); } catch (Exception ignored) { } } });
    }

    static boolean isAdmin() { return admin; }

    /**
     * Asks again whether this account is an admin (in the background); if it turns out it is
     * (and wasn't known yet), runs {@code onAdmin} on the UI thread -- so a page built before
     * the answer came can add its Moderation button.
     */
    static void checkAdmin(Runnable onAdmin) {
        String me = FirebaseLink.accountId();
        if (me == null || admin) return;
        Thread t = new Thread(() -> {
            boolean yes;
            try { yes = Boolean.TRUE.equals(FirebaseLink.get("admins/" + me)); }
            catch (Exception e) {
                System.err.println("Admin check failed (are the latest database rules published?): " + e.getMessage());
                return;
            }
            if (yes && !admin) {
                admin = true;
                if (onAdmin != null) SwingUtilities.invokeLater(onAdmin);
            }
        }, "admin-check");
        t.setDaemon(true);
        t.start();
    }

    private static long until(String field) {
        return FirebaseLink.num(mine.get(field), 0);
    }

    static long now() { return FirebaseLink.serverNow(); }

    /** When the chat mute ends (0 = not muted). */
    static long chatMutedUntil() { long u = until("chatUntil"); return u > now() ? u : 0; }
    /** When the Join Game ban ends (0 = not banned). */
    static long searchBannedUntil() { long u = until("searchUntil"); return u > now() ? u : 0; }
    static long reportsBlockedUntil() { long u = until("reportsUntil"); return u > now() ? u : 0; }
    static long requestsBlockedUntil() { long u = until("requestsUntil"); return u > now() ? u : 0; }
    static boolean mustRename() { return Boolean.TRUE.equals(mine.get("mustRename")); }

    /** The newest punishment of this kind still in force (for its reason), or null. */
    static Sanction active(Offense.Kind kind) {
        long now = now();
        Sanction best = null;
        for (Sanction s : myHistory) {
            if (s.kind == kind && s.activeAt(now) && (best == null || s.start > best.start)) best = s;
        }
        return best;
    }

    /** The player's own history (for the game's own punishments). */
    static List<Sanction> myHistory() { return myHistory; }

    // ── "you've been punished" shows once per punishment ───────────────────

    /** The newest punishment not yet shown to the player (a warning, or one still in force), or null. */
    static Sanction unseen() {
        String me = FirebaseLink.accountId();
        if (me == null) return null;
        long seen = SEEN.getLong(me, 0);
        long now = now();
        Sanction newest = null;
        for (Sanction s : myHistory) {
            if (s.start <= seen) continue;
            if (s.kind != Offense.Kind.WARNING && !s.activeAt(now)) continue;
            if ("auto".equals(s.by) && s.kind == Offense.Kind.WARNING) continue;    // (said in the chat already)
            if (newest == null || s.start > newest.start) newest = s;
        }
        return newest;
    }

    static void markSeen(Sanction s) {
        String me = FirebaseLink.accountId();
        if (me == null || s == null) return;
        SEEN.putLong(me, Math.max(SEEN.getLong(me, 0), s.start));
        try { SEEN.flush(); } catch (Exception ignored) { }
    }

    // ── handing out ─────────────────────────────────────────────────────────

    /** Anyone's history (admins; or your own), newest first. */
    static List<Sanction> history(String uid) throws java.io.IOException {
        List<Sanction> out = new ArrayList<>();
        for (Map.Entry<String, Object> e : FirebaseLink.asMap(FirebaseLink.get("sanctions/" + uid)).entrySet()) {
            out.add(Sanction.from(e.getKey(), FirebaseLink.asMap(e.getValue())));
        }
        out.sort((a, b) -> Long.compare(b.start, a.start));
        return out;
    }

    /**
     * Punishes {@code uid} for {@code offense}: works out the step from their history,
     * saves it, and puts it in force (plus a name reset / rating reset / picture removal
     * when the step says so). {@code by} is "auto" (the game, on the player's own computer)
     * or "admin". Returns what was given.
     */
    static Sanction punish(String uid, Offense offense, String note, String by) throws java.io.IOException {
        List<Sanction> past = history(uid);
        long now = now();
        Offense.Step step = offense.next(past, now);
        Sanction s = new Sanction();
        s.id = Long.toString(now, 36) + Integer.toString(new java.util.Random().nextInt(1296), 36);
        s.offenseId = offense.id;
        s.kind = step.kind;
        s.start = now;
        s.until = step.kind == Offense.Kind.WARNING ? 0 : step.duration == Offense.FOREVER ? PERMANENT : now + step.duration;
        s.by = by;
        s.note = note;
        s.rename = step.rename;
        s.resetRating = step.resetRating;
        s.removePicture = step.removePicture;
        FirebaseLink.put("sanctions/" + uid + "/" + s.id, s.toMap());

        Map<String, Object> r = FirebaseLink.asMap(FirebaseLink.get("restrictions/" + uid));
        String field = field(s.kind);
        if (field != null) {
            long current = FirebaseLink.num(r.get(field), 0);
            if (s.until > current) FirebaseLink.put("restrictions/" + uid + "/" + field, s.until);
        }
        if ("admin".equals(by)) {
            if (s.rename) {
                // the name it had, so it can't simply be put back (and returns on an undo)
                Object old = FirebaseLink.get("players/" + uid + "/name");
                if (old instanceof String && !((String) old).isBlank()) FirebaseLink.put("restrictions/" + uid + "/oldName", old);
                FirebaseLink.put("restrictions/" + uid + "/mustRename", true);
                FirebaseLink.put("players/" + uid + "/name", "Player " + (1000 + new java.util.Random().nextInt(9000)));
            }
            if (s.resetRating) {
                Map<String, Object> reset = new LinkedHashMap<>();
                reset.put("players/" + uid + "/rating", 200);
                reset.put("players/" + uid + "/w", 0);
                reset.put("players/" + uid + "/l", 0);
                reset.put("players/" + uid + "/d", 0);
                FirebaseLink.update(reset);
            }
            if (s.removePicture) {
                FirebaseLink.delete("avatars/" + uid);
                // no new picture for a while (the database holds them to it too)
                long lock = Math.max(FirebaseLink.num(r.get("pictureUntil"), 0), now + PICTURE_LOCK);
                FirebaseLink.put("restrictions/" + uid + "/pictureUntil", lock);
            }
            // everyone showing this player (mid-game too) fetches the name and picture again
            if (s.rename || s.removePicture || s.resetRating) bumpProfile(uid);
        }
        if (uid.equals(FirebaseLink.accountId())) reloadMine();
        return s;
    }

    /**
     * Takes a punishment back (admins): it leaves the history, and what's in force is worked
     * out again from what's left.
     */
    static void undo(String uid, String sanctionId) throws java.io.IOException {
        Sanction gone = null;
        try { gone = Sanction.from(sanctionId, FirebaseLink.asMap(FirebaseLink.get("sanctions/" + uid + "/" + sanctionId))); }
        catch (Exception ignored) { }
        FirebaseLink.delete("sanctions/" + uid + "/" + sanctionId);
        List<Sanction> left = history(uid);
        long now = now();
        Map<String, Long> ends = new LinkedHashMap<>();
        for (Offense.Kind k : Offense.Kind.values()) if (field(k) != null) ends.put(field(k), 0L);
        for (Sanction s : left) {
            String f = field(s.kind);
            if (f != null && s.until > now) ends.put(f, Math.max(ends.get(f), s.until));
        }
        Map<String, Object> r = new LinkedHashMap<>();
        for (Map.Entry<String, Long> e : ends.entrySet()) {
            r.put("restrictions/" + uid + "/" + e.getKey(), e.getValue() > 0 ? e.getValue() : null);
        }
        // the picture lock: only as long as a picture punishment that's left still asks for
        long pictureEnd = 0;
        boolean renameLeft = false;
        for (Sanction s : left) {
            if (s.removePicture) pictureEnd = Math.max(pictureEnd, s.start + PICTURE_LOCK);
            renameLeft |= s.rename;
        }
        r.put("restrictions/" + uid + "/pictureUntil", pictureEnd > now ? pictureEnd : null);
        FirebaseLink.update(r);
        // a name reset taken back: the old name returns (if it still passes the name rules)
        if (gone != null && gone.rename && !renameLeft) {
            Map<String, Object> rest = FirebaseLink.asMap(FirebaseLink.get("restrictions/" + uid));
            Object old = rest.get("oldName");
            if (old instanceof String) {
                try { FirebaseLink.put("players/" + uid + "/name", old); } catch (Exception ignored) { }
            }
            Map<String, Object> clear = new LinkedHashMap<>();
            clear.put("restrictions/" + uid + "/oldName", null);
            clear.put("restrictions/" + uid + "/mustRename", null);
            FirebaseLink.update(clear);
        }
        if (gone != null && (gone.rename || gone.removePicture || gone.resetRating)) bumpProfile(uid);
    }

    /** How long a player can't put up a new picture after one was removed. */
    static final long PICTURE_LOCK = 7 * Offense.DAY;

    /** Tells every copy of the game showing this player to fetch their name and picture again. */
    private static void bumpProfile(String uid) {
        try { FirebaseLink.put("players/" + uid + "/pv", now()); }
        catch (Exception e) { System.err.println("Couldn't tell others about the profile change: " + e.getMessage()); }
    }

    /** Until when this account can't change its picture (0 = it can). */
    static long pictureLockedUntil() { long u = until("pictureUntil"); return u > now() ? u : 0; }

    /** Whether {@code name} is the name a moderator reset (it can't be taken again). */
    static boolean isResetName(String name) {
        Object old = mine.get("oldName");
        return old instanceof String && name != null
                && ((String) old).trim().replaceAll("\\s+", " ").equalsIgnoreCase(name.trim().replaceAll("\\s+", " "));
    }

    /** The game's own punishments (spam, swearing, links in the chat...): the player's own computer gives them. */
    static Sanction punishMyself(Offense offense) {
        String me = FirebaseLink.accountId();
        if (me == null || !offense.auto) return null;
        try {
            return punish(me, offense, null, "auto");
        } catch (Exception e) {
            System.err.println("Couldn't save the chat warning: " + e.getMessage());
            return null;
        }
    }

    /** What the game would give for this right now (to say it in the chat before it's saved). */
    static Offense.Step preview(Offense offense) {
        return offense.next(myHistory, now());
    }

    /** The restrictions field a kind of punishment sets, or null (a warning sets none). */
    static String field(Offense.Kind kind) {
        switch (kind) {
            case MUTE: return "chatUntil";
            case BAN: return "searchUntil";
            case NO_REPORTS: return "reportsUntil";
            case NO_REQUESTS: return "requestsUntil";
            default: return null;
        }
    }

    /** "2 days 4 h", "13 min", "less than a minute", or "Permanent". */
    static String timeLeft(long until) {
        if (until >= PERMANENT) return "Permanent";
        long ms = Math.max(0, until - now());
        long d = ms / Offense.DAY, h = (ms % Offense.DAY) / Offense.HOUR, m = (ms % Offense.HOUR) / Offense.MIN;
        if (d > 0) return d + (d == 1 ? " day " : " days ") + h + " h";
        if (h > 0) return h + " h " + m + " min";
        if (m > 0) return m + " min";
        return "less than a minute";
    }

    /** "12 Dec 2026, 18:40", or "Never" for permanent. */
    static String endDate(long until) {
        if (until >= PERMANENT) return "Never";
        return new java.text.SimpleDateFormat("d MMM yyyy, HH:mm").format(new java.util.Date(until));
    }

    /** Clears the "pick a new name" flag once the player has (their own copy only). */
    static void renamed() {
        String me = FirebaseLink.accountId();
        if (me == null) return;
        try { FirebaseLink.put("restrictions/" + me + "/mustRename", false); } catch (Exception ignored) { }
        mine.put("mustRename", false);
    }
}
