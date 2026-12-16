import java.util.ArrayDeque;
import java.util.Deque;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The chat's rules, for one game.
 *
 * <p><b>Sending</b> (checked before a message leaves): a muted player can't send; a message
 * with a swear word, a slur or a link isn't sent; nor is a 6th message in 10 seconds, a
 * message less than a second after the last, or the same message a 3rd time in a row.
 * Swearing, links and spam (being stopped for speed again and again) count as offenses,
 * the game's own (see Offense): a warning first, then mutes. Slurs aren't punished by the
 * game -- they're just not sent, and a report lets an admin look.
 *
 * <p><b>Receiving</b> (so even a changed copy of the game can't get through): swear words
 * and slurs show as ✱✱✱, links as [link removed], and anything past 5 messages in 10
 * seconds is hidden; three floods in one game mute that player for the rest of it.
 */
final class ChatGuard {

    /** What happened to a message the player tried to send. */
    static final class Verdict {
        final boolean send;
        final String title, body;      // the warning in the chat (null when sent)
        final boolean serious;         // red (a mute or worse) rather than amber

        private Verdict(boolean send, String title, String body, boolean serious) {
            this.send = send; this.title = title; this.body = body; this.serious = serious;
        }

        static final Verdict OK = new Verdict(true, null, null, false);
    }

    private static final Pattern LINK = Pattern.compile(
            "(?i)\\b((https?://|www\\.)\\S+|[a-z0-9-]+\\.(com|net|org|io|gg|ru|in|xyz|ly|me|co|tk|top|site|link|app|dev|live|tv|shop|store|info|biz)(/\\S*)?)\\b");

    /** Slurs: never sent, never shown, but left to an admin rather than punished by the game. */
    private static final String[] SLURS = {
        "nigger", "nigga", "nigg", "niqqa", "ngger", "faggot", "fagot", "fagg", "kike", "chink", "spic",
        "gook", "coon", "wetback", "beaner", "towelhead", "raghead", "sandnigg", "jigaboo", "porchmonk",
        "tranny", "shemale", "paki", "chingchong", "pajeet", "kafir", "kaffir", "golliwog", "gollywog", "negro", "retard",
    };

    private final Deque<Long> sent = new ArrayDeque<>();
    private final Deque<Long> received = new ArrayDeque<>();
    private String lastText;
    private int sameInARow;
    private int speedStops;
    private long speedStopsSince;
    private int floods;
    private boolean floodNoted;

    // ── sending ──────────────────────────────────────────────────────────────

    Verdict checkOutgoing(String text) {
        long now = System.currentTimeMillis();
        long mutedUntil = Sanctions.chatMutedUntil();
        if (mutedUntil > 0) {
            return new Verdict(false, "You're muted",
                    "You can chat again in " + Sanctions.timeLeft(mutedUntil) + ".", true);
        }
        if (slurIn(text)) {
            return new Verdict(false, "Message not sent",
                    "It has a slur. Messages like this can get your account banned.", true);
        }
        if (badWordIn(text)) {
            return punished(Offense.SWEARING, "Message not sent", "It has a swear word.");
        }
        if (LINK.matcher(text).find()) {
            return punished(Offense.LINKS, "Message not sent", "Links can't be shared in the chat.");
        }
        while (!sent.isEmpty() && now - sent.peekFirst() > 10_000) sent.removeFirst();
        boolean tooFast = (!sent.isEmpty() && now - sent.peekLast() < 1000) || sent.size() >= 5;
        String norm = text.trim().toLowerCase(java.util.Locale.ROOT);
        boolean repeat = norm.equals(lastText) && sameInARow >= 2;
        if (tooFast || repeat) {
            if (now - speedStopsSince > 60_000) { speedStops = 0; speedStopsSince = now; }
            speedStops++;
            if (speedStops >= 3) {                             // kept at it: that's spam
                speedStops = 0;
                return punished(Offense.SPAM, "Message not sent", "That's a lot of messages at once.");
            }
            return new Verdict(false, repeat ? "You just said that" : "Slow down",
                    repeat ? "Try saying something new." : "Wait a moment before sending another message.", false);
        }
        sent.addLast(now);
        if (norm.equals(lastText)) sameInARow++; else { lastText = norm; sameInARow = 1; }
        return Verdict.OK;
    }

    /** Records the game's own offense and says what it cost (and what's next). */
    private Verdict punished(Offense o, String title, String why) {
        Offense.Step step = Sanctions.preview(o);
        String what = step.kind == Offense.Kind.WARNING ? "This is a warning."
                : "You've got a " + step.describe().toLowerCase(java.util.Locale.ROOT) + ".";
        Thread t = new Thread(() -> Sanctions.punishMyself(o), "chat-offense");
        t.setDaemon(true);
        t.start();
        return new Verdict(false, title, why + " " + what, step.kind != Offense.Kind.WARNING);
    }

    // ── receiving ────────────────────────────────────────────────────────────

    /** True if this message from the other player should be hidden (too many at once). */
    boolean floodIncoming() {
        long now = System.currentTimeMillis();
        while (!received.isEmpty() && now - received.peekFirst() > 10_000) received.removeFirst();
        received.addLast(now);
        if (received.size() <= 5) { floodNoted = false; return false; }
        if (!floodNoted) { floodNoted = true; floods++; }
        return true;
    }

    /** Hidden messages came in a 3rd separate burst: time to mute them. */
    boolean floodedTooOften() { return floods >= 3; }

    /** The other player's message as shown: swear words and slurs starred out, links removed. */
    static String clean(String text) {
        if (text == null) return "";
        String out = LINK.matcher(text).replaceAll("[link removed]");
        StringBuilder b = new StringBuilder();
        Matcher m = Pattern.compile("[^\\s]+").matcher(out);
        int last = 0;
        while (m.find()) {
            b.append(out, last, m.start());
            String w = m.group();
            boolean bad = slur(w) != null || NameRules.inappropriateWord(w) != null;
            b.append(bad && !w.equals("[link") && !w.equals("removed]") ? stars(w) : w);
            last = m.end();
        }
        b.append(out.substring(last));
        return b.toString();
    }

    private static String stars(String w) {
        return "✱".repeat(Math.max(3, Math.min(6, w.codePointCount(0, w.length()))));
    }

    private static String slur(String text) {
        for (String flat : NameRules.spellings(text)) for (String s : SLURS) if (flat.contains(s)) return s;
        return null;
    }

    /**
     * The words of a sentence, checked one by one (joining them all would find a bad word
     * across two good ones: "this hit"), plus letters typed apart ("f u c k") joined back.
     */
    private static java.util.List<String> words(String text) {
        java.util.List<String> out = new java.util.ArrayList<>();
        StringBuilder spaced = new StringBuilder();
        for (String w : text.split("[\\s,!?;:]+")) {
            if (w.isEmpty()) continue;
            out.add(w);
            if (w.length() == 1) spaced.append(w);
            else { if (spaced.length() >= 3) out.add(spaced.toString()); spaced.setLength(0); }
        }
        if (spaced.length() >= 3) out.add(spaced.toString());
        return out;
    }

    private static boolean badWordIn(String text) {
        for (String w : words(text)) if (NameRules.inappropriateWord(w) != null) return true;
        return false;
    }

    private static boolean slurIn(String text) {
        for (String w : words(text)) if (slur(w) != null) return true;
        return false;
    }
}
