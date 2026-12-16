import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Friends, for signed-in players.
 *
 *   friendRequests/TO/FROM   a request waiting for TO to accept or decline
 *   friends/A/B              A and B are friends (always written both ways)
 *   online/UID               "I have the game open" (refreshed every minute; friends can read it)
 *   challenges/TO/FROM       FROM invites TO to a game: the private game's code, variant and clock
 *
 * The database rules make sure only the right person can write each of these.
 */
final class Friends {
    private Friends() { }

    /** A friend, as the friends list shows them. */
    static final class Friend {
        String uid, name, username;
        Double rating;

        boolean online, playing;
        /** When they last had the game open (0 = not known). */
        long lastSeen;
    }

    /** A friend request waiting for you. */
    static final class Request {
        String uid, name, username;
        /** When it was sent (0 = not known). */
        long at;
    }

    /** A game invitation from a friend. */
    static final class Challenge {
        String fromUid, fromName, code, variant, timeLabel;
        int initialSeconds, incrementSeconds;
        long at;
    }

    static final long ONLINE_WINDOW_MS = 150_000;
    static final long CHALLENGE_MAX_AGE_MS = 120_000;

    private static String me() throws IOException {
        if (!FirebaseLink.signedInToAccount()) throw new IOException("Sign in to use friends.");
        return FirebaseLink.uid();
    }

    // ── requests ────────────────────────────────────────────────────────────

    /**
     * Sends a friend request to @username (or straight away accepts theirs, if they already
     * sent you one). Returns a short message for the screen.
     */
    static String addByUsername(String username) throws IOException {
        String u = username == null ? "" : username.trim().replaceFirst("^@", "").toLowerCase(Locale.ROOT);
        if (!u.matches(AccountApiClient.USERNAME_RULE)) return "Type their username, like @gary_99.";
        Object who = FirebaseLink.get("usernames/" + u);
        if (!(who instanceof String)) return "There's no player called @" + u + ".";
        return add((String) who, "@" + u);
    }

    /** Blocks a player by their @username. Returns the line to show under the box. */
    static String blockByUsername(String username) throws IOException {
        String u = username == null ? "" : username.trim().replaceFirst("^@", "").toLowerCase(Locale.ROOT);
        if (!u.matches(AccountApiClient.USERNAME_RULE)) return "Type their username, like @gary_99.";
        String me = me();
        Object who = FirebaseLink.get("usernames/" + u);
        if (!(who instanceof String)) return "There's no player called @" + u + ".";
        String uid = (String) who;
        if (uid.equals(me)) return "That's you!";
        if (Moderation.isBlocked(uid)) return "@" + u + " is already blocked.";
        String name = "@" + u;
        try {
            Object n = FirebaseLink.get("players/" + uid + "/name");
            if (n instanceof String && !((String) n).isBlank()) name = (String) n;
        } catch (Exception ignored) {
        }
        Moderation.setBlocked(uid, name, true);
        return name + " is blocked.";
    }

    /** Friend request (or accept) by account id. */
    private static final java.util.ArrayDeque<Long> REQUEST_TIMES = new java.util.ArrayDeque<>();

    /** Muted, or friend requests paused: why not (else null). Too many at once counts as spam. */
    private static String requestsBlocked() {
        long until = Math.max(Sanctions.chatMutedUntil(), Sanctions.requestsBlockedUntil());
        if (until > 0) return "You can't send friend requests or challenges right now ("
                + (until >= Sanctions.PERMANENT ? "permanently" : Sanctions.timeLeft(until) + " left") + ").";
        long now = System.currentTimeMillis();
        synchronized (REQUEST_TIMES) {
            while (!REQUEST_TIMES.isEmpty() && now - REQUEST_TIMES.peekFirst() > 60_000) REQUEST_TIMES.removeFirst();
            REQUEST_TIMES.addLast(now);
            if (REQUEST_TIMES.size() > 10) {
                REQUEST_TIMES.clear();
                Sanctions.punishMyself(Offense.REQUESTS);
                return "That's a lot of requests at once, so friend requests are paused for a while.";
            }
        }
        return null;
    }

    static String add(String uid, String shownName) throws IOException {
        String me = me();
        String blocked = requestsBlocked();
        if (blocked != null) return blocked;
        if (uid.equals(me)) return "That's you!";
        if (Moderation.isBlocked(uid)) return "You've blocked " + shownName + ". Unblock them in the Blocked tab first.";
        if (isFriend(uid)) return "You're already friends with " + shownName + ".";
        if (FirebaseLink.get("friendRequests/" + me + "/" + uid) instanceof Map) {
            accept(uid);
            return "You and " + shownName + " are now friends.";
        }
        Map<String, Object> mine = FirebaseLink.asMap(FirebaseLink.get("players/" + me));
        Map<String, Object> req = new LinkedHashMap<>();
        req.put("name", String.valueOf(mine.getOrDefault("name", "Player")));
        req.put("username", String.valueOf(mine.getOrDefault("username", "")));
        req.put("at", FirebaseLink.SERVER_TIME);
        try {
            FirebaseLink.put("friendRequests/" + uid + "/" + me, req);
        } catch (FirebaseLink.FirebaseException e) {
            if (e.permissionDenied()) return "Couldn't send a request to " + shownName + ".";
            throw e;
        }
        String theirUsername = "";
        try {
            Object u = FirebaseLink.get("players/" + uid + "/username");
            if (u instanceof String) theirUsername = (String) u;
        } catch (Exception ignored) {
        }
        String theirName = shownName;
        try {
            Object n = FirebaseLink.get("players/" + uid + "/name");
            if (n instanceof String && !((String) n).isBlank()) theirName = (String) n;
        } catch (Exception ignored) {
        }
        rememberSent(me, uid, theirName, theirUsername);
        return "Friend request sent to " + shownName + ".";
    }

    static List<Request> requests() throws IOException {
        List<Request> out = new ArrayList<>();
        for (Map.Entry<String, Object> e : FirebaseLink.asMap(FirebaseLink.get("friendRequests/" + me())).entrySet()) {
            if (Moderation.isBlocked(e.getKey())) {           // blocked: their request quietly goes
                try { decline(e.getKey()); } catch (Exception ignored) { }
                continue;
            }
            Map<String, Object> m = FirebaseLink.asMap(e.getValue());
            Request r = new Request();
            r.uid = e.getKey();
            r.name = String.valueOf(m.getOrDefault("name", "Player"));
            r.username = String.valueOf(m.getOrDefault("username", ""));
            r.at = FirebaseLink.num(m.get("at"), 0);
            out.add(r);
        }
        return out;
    }

    static void accept(String uid) throws IOException {
        String me = me();
        Map<String, Object> both = new LinkedHashMap<>();
        both.put("friends/" + me + "/" + uid, true);
        both.put("friends/" + uid + "/" + me, true);
        both.put("friendRequests/" + me + "/" + uid, null);
        FirebaseLink.update(both);
        noteFriendsSince(me, uid);
    }

    static void decline(String uid) throws IOException {
        FirebaseLink.delete("friendRequests/" + me() + "/" + uid);
    }

    /**
     * After blocking someone: not friends any more, their request to me is gone and so is
     * mine to them. Each step on its own (one failing doesn't stop the rest).
     */
    static void cutTies(String uid) {
        if (uid == null || !FirebaseLink.signedInToAccount()) return;
        try { remove(uid); } catch (Exception ignored) { }
        try { decline(uid); } catch (Exception ignored) { }
        try { FirebaseLink.delete("friendRequests/" + uid + "/" + me()); } catch (Exception ignored) { }
    }

    /** Did I already ask them? (for the player card's "Request sent") */
    static boolean requestSentTo(String uid) {
        try {
            return FirebaseLink.get("friendRequests/" + uid + "/" + me()) instanceof Map;
        } catch (Exception e) {
            return false;
        }
    }

    // ── the friends list ────────────────────────────────────────────────────

    static boolean isFriend(String uid) {
        try {
            return Boolean.TRUE.equals(FirebaseLink.get("friends/" + me() + "/" + uid));
        } catch (Exception e) {
            return false;
        }
    }

    static List<Friend> list() throws IOException {
        String me = me();
        List<Friend> out = new ArrayList<>();
        long now = FirebaseLink.serverNow();
        for (String uid : FirebaseLink.asMap(FirebaseLink.get("friends/" + me)).keySet()) {
            if (Moderation.isBlocked(uid)) {                  // blocked: no longer a friend
                try { remove(uid); } catch (Exception ignored) { }
                continue;
            }
            Map<String, Object> p = FirebaseLink.asMap(FirebaseLink.get("players/" + uid));
            if (p.isEmpty()) continue;      // their account is gone
            Friend f = new Friend();
            f.uid = uid;
            f.name = String.valueOf(p.getOrDefault("name", "Player"));
            f.username = String.valueOf(p.getOrDefault("username", ""));
            f.rating = p.get("rating") instanceof Number ? ((Number) p.get("rating")).doubleValue() : null;
            try {
                Map<String, Object> o = FirebaseLink.asMap(FirebaseLink.get("online/" + uid));
                long at = FirebaseLink.num(o.get("at"), 0);
                f.online = at > 0 && now - at < ONLINE_WINDOW_MS;
                f.lastSeen = at;
                f.playing = f.online && Boolean.TRUE.equals(o.get("playing"));
            } catch (Exception ignored) {
            }
            out.add(f);
        }
        out.sort((a, b) -> a.online != b.online ? (a.online ? -1 : 1) : a.name.compareToIgnoreCase(b.name));
        return out;
    }

    // ── kept on this computer: requests you sent, and when friendships began ──
    // (the database only says "friends: true", and a request sits under the other player)

    private static java.util.prefs.Preferences store(String kind, String me) {
        return java.util.prefs.Preferences.userNodeForPackage(Friends.class).node(kind).node(me);
    }

    private static void rememberSent(String me, String uid, String name, String username) {
        try {
            store("sentRequests", me).put(uid, System.currentTimeMillis() + "\t" + clean(name) + "\t" + clean(username));
        } catch (Exception ignored) {
        }
    }

    private static String clean(String t) { return t == null ? "" : t.replace("\t", " "); }

    /**
     * The requests you sent from this computer that are still waiting (ones they've
     * answered are dropped). Blocking: call off the UI thread.
     */
    static List<Request> sentRequests() throws IOException {
        String me = me();
        List<Request> out = new ArrayList<>();
        java.util.prefs.Preferences p = store("sentRequests", me);
        String[] keys;
        try { keys = p.keys(); } catch (Exception e) { return out; }
        for (String uid : keys) {
            String[] v = p.get(uid, "").split("\t", -1);
            if (!requestSentTo(uid)) {                                // answered (or cancelled elsewhere)
                if (isFriend(uid)) noteFriendsSince(me, uid);           // they said yes
                p.remove(uid);
                continue;
            }
            Request r = new Request();
            r.uid = uid;
            r.at = v.length > 0 ? parseLong(v[0]) : 0;
            r.name = v.length > 1 && !v[1].isBlank() ? v[1] : "Player";
            r.username = v.length > 2 ? v[2] : "";
            out.add(r);
        }
        out.sort((a, b) -> Long.compare(b.at, a.at));
        return out;
    }

    /** Takes back a request you sent. */
    static void cancelRequest(String uid) throws IOException {
        String me = me();
        FirebaseLink.delete("friendRequests/" + uid + "/" + me);
        try { store("sentRequests", me).remove(uid); } catch (Exception ignored) { }
    }

    private static long parseLong(String t) {
        try { return Long.parseLong(t.trim()); } catch (Exception e) { return 0; }
    }

    private static void noteFriendsSince(String me, String uid) {
        try {
            java.util.prefs.Preferences p = store("friendsSince", me);
            if (p.getLong(uid, 0) == 0) p.putLong(uid, System.currentTimeMillis());
        } catch (Exception ignored) {
        }
    }

    /** When you became friends with them, if it happened on this computer (else 0). */
    static long friendsSince(String uid) {
        try {
            return store("friendsSince", me()).getLong(uid, 0);
        } catch (Exception e) {
            return 0;
        }
    }

    static void remove(String uid) throws IOException {
        String me = me();
        Map<String, Object> both = new LinkedHashMap<>();
        both.put("friends/" + me + "/" + uid, null);
        both.put("friends/" + uid + "/" + me, null);
        FirebaseLink.update(both);
        try { store("friendsSince", me).remove(uid); } catch (Exception ignored) { }
    }

    /**
     * Whether a player is online, and if so whether they're in a game: {online, playing}.
     * Null if it can't be seen (they've kept their Online status to friends, or to nobody).
     */
    static boolean[] presence(String uid) {
        try {
            Map<String, Object> o = FirebaseLink.asMap(FirebaseLink.get("online/" + uid));
            long at = FirebaseLink.num(o.get("at"), 0);
            boolean on = at > 0 && FirebaseLink.serverNow() - at < ONLINE_WINDOW_MS;
            return new boolean[] {on, on && Boolean.TRUE.equals(o.get("playing"))};
        } catch (Exception e) {
            return null;
        }
    }

    // ── "I'm online" ────────────────────────────────────────────────────────

    private static java.util.Timer presenceTimer;
    private static volatile boolean playing;

    /** In a game right now (shown to friends as "Playing"). */
    static void setPlaying(boolean p) { playing = p; }

    /** Starts (or stops) telling friends you're online, following Settings > Privacy. */
    static synchronized void updatePresence() {
        if (presenceTimer != null) presenceTimer.cancel();
        presenceTimer = null;
        boolean show = FirebaseLink.signedInToAccount() && !"Nobody".equals(AppSettings.onlineStatusVisibility());
        if (!show) {
            clearPresence();
            return;
        }
        presenceTimer = new java.util.Timer("presence", true);
        presenceTimer.schedule(new java.util.TimerTask() {
            @Override public void run() {
                if (!FirebaseLink.signedInToAccount()) { cancel(); return; }
                Map<String, Object> o = new LinkedHashMap<>();
                o.put("at", FirebaseLink.SERVER_TIME);
                o.put("playing", playing);
                // who may see it: Online status "Everyone" lets any signed-in player (the
                // leaderboard...), "Friends" only friends
                o.put("vis", "Everyone".equals(AppSettings.onlineStatusVisibility()) ? "everyone" : "friends");
                try {
                    FirebaseLink.put("online/" + FirebaseLink.uid(), o);
                } catch (Exception e) {
                    // database rules from before "vis" existed: write it the old way
                    o.remove("vis");
                    try { FirebaseLink.put("online/" + FirebaseLink.uid(), o); } catch (Exception ignored) { }
                }
            }
        }, 0, 60_000);
    }

    /** Signing out, closing the app, or Online status "Nobody": stop showing as online. */
    static void clearPresence() {
        try {
            if (FirebaseLink.signedInToAccount()) FirebaseLink.delete("online/" + FirebaseLink.uid());
        } catch (Exception ignored) {
        }
    }

    // ── profile visibility (Settings > Privacy) ─────────────────────────────

    /** "everyone", "friends" or "me", saved on your profile so others' apps can respect it. */
    static void saveProfileVisibility() {
        if (!FirebaseLink.signedInToAccount()) return;
        String v = AppSettings.profileVisibility();
        String code = "Only me".equals(v) ? "me" : "Friends".equals(v) ? "friends" : "everyone";
        Thread t = new Thread(() -> {
            try { FirebaseLink.put("players/" + FirebaseLink.uid() + "/vis", code); } catch (Exception ignored) { }
        }, "profile-visibility");
        t.setDaemon(true);
        t.start();
    }

    /** May I see this player's picture, join date and record? (their Profile visibility) */
    static boolean canSeeProfile(String uid) {
        try {
            Object v = FirebaseLink.get("players/" + uid + "/vis");
            if (v == null || "everyone".equals(v)) return true;
            if ("friends".equals(v)) return isFriend(uid);
            return false;
        } catch (Exception e) {
            return true;
        }
    }

    // ── challenges ──────────────────────────────────────────────────────────

    /** Sends a friend the code of the private game you're hosting for them. */
    static void sendChallenge(String toUid, String code, String variant, String timeLabel,
                              int initialSeconds, int incrementSeconds) throws IOException {
        String me = me();
        // a mute (no public chat) or a ban (no Join Game) doesn't stop a game with a friend;
        // only being barred from sending requests does
        long until = Sanctions.requestsBlockedUntil();
        if (until > 0) throw new IOException("You can't send challenges right now ("
                + (until >= Sanctions.PERMANENT ? "permanently" : Sanctions.timeLeft(until) + " left") + ").");
        Map<String, Object> mine = FirebaseLink.asMap(FirebaseLink.get("players/" + me));
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("name", String.valueOf(mine.getOrDefault("name", "A friend")));
        c.put("code", code);
        c.put("variant", variant);
        c.put("time", timeLabel);
        c.put("init", initialSeconds);
        c.put("inc", incrementSeconds);
        c.put("at", FirebaseLink.SERVER_TIME);
        FirebaseLink.put("challenges/" + toUid + "/" + me, c);
    }

    // ── scheduled games (see ScheduledGame) ─────────────────────────────────

    /** schedules/HOST/GUEST: "scheduled", "starting" or "cancelled" (never fails). */
    static void setSchedule(String hostUid, String guestUid, String state) {
        try {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("state", state);
            m.put("seen", FirebaseLink.SERVER_TIME);
            FirebaseLink.patch("schedules/" + hostUid + "/" + guestUid, m);
        } catch (Exception e) {
            System.err.println("Schedule not saved: " + e.getMessage());
        }
    }

    /** The guest's "still here" (every 30 seconds while a game is scheduled). */
    static void scheduleSeen(String hostUid, String guestUid) {
        try {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("seen", FirebaseLink.SERVER_TIME);
            FirebaseLink.patch("schedules/" + hostUid + "/" + guestUid, m);
        } catch (Exception ignored) {
        }
    }

    static Map<String, Object> schedule(String hostUid, String guestUid) throws IOException {
        return FirebaseLink.asMap(FirebaseLink.get("schedules/" + hostUid + "/" + guestUid));
    }

    static void clearSchedule(String hostUid, String guestUid) {
        try { FirebaseLink.delete("schedules/" + hostUid + "/" + guestUid); } catch (Exception ignored) { }
    }

    /** Is my invitation to this friend still waiting (not yet accepted or declined)? */
    static boolean challengeStillOpen(String toUid) {
        try {
            return FirebaseLink.get("challenges/" + toUid + "/" + me()) instanceof Map;
        } catch (Exception e) {
            return true;
        }
    }

    static void withdrawChallenge(String toUid) {
        try { FirebaseLink.delete("challenges/" + toUid + "/" + me()); } catch (Exception ignored) { }
    }

    /** Accepting or declining: the invitation is used up either way. */
    static void answerChallenge(String fromUid) {
        try { FirebaseLink.delete("challenges/" + me() + "/" + fromUid); } catch (Exception ignored) { }
    }

    private static FirebaseLink.Listening challengeListening;

    /** Signed in: hears invitations as they arrive (each one once). Signed out: stops. */
    static synchronized void listenForChallenges(Consumer<Challenge> onChallenge) {
        if (challengeListening != null) challengeListening.stop();
        challengeListening = null;
        if (!FirebaseLink.signedInToAccount()) return;
        final String me;
        try { me = me(); } catch (IOException e) { return; }
        java.util.Set<String> seen = java.util.Collections.synchronizedSet(new java.util.HashSet<>());
        challengeListening = FirebaseLink.listen("challenges/" + me, (path, data) -> {
            Map<String, Object> all = new LinkedHashMap<>();
            if ("/".equals(path)) all.putAll(FirebaseLink.asMap(data));
            else if (data instanceof Map) all.put(path.substring(1).split("/")[0], data);
            long now = FirebaseLink.serverNow();
            for (Map.Entry<String, Object> e : all.entrySet()) {
                Map<String, Object> m = FirebaseLink.asMap(e.getValue());
                String code = FirebaseLink.str(m.get("code"));
                if (code == null) continue;
                long at = FirebaseLink.num(m.get("at"), 0);
                if (now - at > CHALLENGE_MAX_AGE_MS) continue;         // too old: they've given up
                if (!seen.add(e.getKey() + "/" + code)) continue;
                if (Moderation.isBlocked(e.getKey())) { answerChallenge(e.getKey()); continue; }
                Challenge c = new Challenge();
                c.fromUid = e.getKey();
                c.fromName = String.valueOf(m.getOrDefault("name", "A friend"));
                c.code = code;
                c.variant = String.valueOf(m.getOrDefault("variant", "Classic"));
                c.timeLabel = String.valueOf(m.getOrDefault("time", ""));
                c.initialSeconds = (int) FirebaseLink.num(m.get("init"), 600);
                c.incrementSeconds = (int) FirebaseLink.num(m.get("inc"), 0);
                c.at = at;
                onChallenge.accept(c);
            }
        }, null);
    }
}
