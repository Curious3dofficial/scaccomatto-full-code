import java.util.List;

/**
 * Everything a player can be punished for, and what each offense costs the 1st, 2nd,
 * 3rd... time. An admin only picks the offense: the punishment comes from this list and
 * the player's history (see {@link #next}).
 *
 * <p>How history counts:
 * <ul>
 *   <li>each earlier offense of the same kind moves one step along its row;</li>
 *   <li>light offenses count for 30 days, medium ones for 6 months, serious ones forever;</li>
 *   <li>every 3 months without any offense takes one step off light and medium ones;</li>
 *   <li>a player banned in the last 90 days starts one step higher;</li>
 *   <li>past the end of a row, the last step repeats.</li>
 * </ul>
 * {@link #auto} says whether the game itself hands it out (never above 7 days) or only an
 * admin does. That part is private: the public list of rules leaves it out.
 */
enum Offense {
    // ── chat ──
    SPAM("spam", "Spamming the chat", Weight.LIGHT, true,
            warn(), mute(10 * Offense.MIN), mute(Offense.HOUR), mute(Offense.DAY)),
    SWEARING("swearing", "Swearing in the chat", Weight.LIGHT, true,
            warn(), mute(Offense.HOUR), mute(Offense.DAY), mute(3 * Offense.DAY)),
    LINKS("links", "Posting links or ads", Weight.MEDIUM, true,
            warn(), mute(Offense.DAY), mute(7 * Offense.DAY), ban(7 * Offense.DAY)),
    INSULTS("insults", "Insulting or harassing players", Weight.MEDIUM, false,
            mute(Offense.DAY), mute(3 * Offense.DAY), ban(7 * Offense.DAY), ban(30 * Offense.DAY)),
    HATE("hate", "Hate speech", Weight.SERIOUS, false,
            ban(7 * Offense.DAY), ban(30 * Offense.DAY), ban(Offense.FOREVER)),
    THREATS("threats", "Threats or sharing someone's personal information", Weight.SERIOUS, false,
            ban(30 * Offense.DAY), ban(Offense.FOREVER)),
    SEXUAL("sexual", "Sexual content, or targeting minors", Weight.SERIOUS, false,
            ban(Offense.FOREVER)),
    // ── fair play ──
    CHEATING("cheating", "Cheating (getting help from an engine)", Weight.SERIOUS, false,
            ban(90 * Offense.DAY).withReset(), ban(Offense.FOREVER)),
    BOOSTING("boosting", "Boosting or win trading", Weight.SERIOUS, false,
            ban(30 * Offense.DAY).withReset(), ban(Offense.FOREVER)),
    SANDBAGGING("sandbagging", "Losing on purpose", Weight.MEDIUM, false,
            ban(7 * Offense.DAY), ban(30 * Offense.DAY), ban(Offense.FOREVER)),
    STALLING("stalling", "Stalling instead of resigning", Weight.LIGHT, false,
            warn(), ban(Offense.DAY), ban(7 * Offense.DAY)),
    BUGS("bugs", "Using bugs on purpose", Weight.MEDIUM, false,
            ban(7 * Offense.DAY), ban(30 * Offense.DAY), ban(Offense.FOREVER)),
    // ── names and pictures ──
    BAD_NAME("name", "Inappropriate name", Weight.MEDIUM, false,
            warn().withRename(), ban(Offense.DAY).withRename(), ban(7 * Offense.DAY).withRename()),
    FAMOUS("impersonation", "Pretending to be a famous player", Weight.MEDIUM, false,
            warn().withRename(), ban(7 * Offense.DAY).withRename(), ban(Offense.FOREVER)),
    STAFF("staff", "Pretending to be Scaccomatto staff", Weight.SERIOUS, false,
            ban(7 * Offense.DAY).withRename(), ban(Offense.FOREVER)),
    PICTURE("picture", "Inappropriate profile picture", Weight.MEDIUM, false,
            warn().withPictureRemoved(), ban(7 * Offense.DAY).withPictureRemoved(), ban(Offense.FOREVER).withPictureRemoved()),
    EVASION("evasion", "Getting around a ban with another account", Weight.SERIOUS, false,
            ban(Offense.FOREVER)),
    // ── the report and friend systems ──
    FALSE_REPORTS("reports", "False or spam reports", Weight.MEDIUM, false,
            warn(), noReports(7 * Offense.DAY), noReports(30 * Offense.DAY)),
    REQUESTS("requests", "Spamming friend requests or challenges", Weight.LIGHT, true,
            noRequests(Offense.HOUR), noRequests(Offense.DAY), noRequests(7 * Offense.DAY));

    static final long MIN = 60_000L, HOUR = 60 * MIN, DAY = 24 * HOUR;
    /** A "duration" that never ends. */
    static final long FOREVER = -1;

    enum Weight {
        LIGHT(30 * DAY), MEDIUM(180 * DAY), SERIOUS(Long.MAX_VALUE);
        final long countsFor;
        Weight(long countsFor) { this.countsFor = countsFor; }
    }

    /** What a punishment takes away. */
    enum Kind {
        WARNING("Warning"),
        MUTE("Chat mute"),
        BAN("Banned from Join Game"),
        NO_REPORTS("Can't send reports"),
        NO_REQUESTS("Can't send friend requests or challenges");
        final String label;
        Kind(String label) { this.label = label; }
    }

    /** One step of a row. */
    static final class Step {
        final Kind kind;
        final long duration;              // ms, or FOREVER; 0 for a warning
        boolean rename, resetRating, removePicture;

        Step(Kind kind, long duration) { this.kind = kind; this.duration = duration; }

        Step withRename() { rename = true; return this; }
        Step withReset() { resetRating = true; return this; }
        Step withPictureRemoved() { removePicture = true; return this; }

        /** "3 day chat mute + rating reset" etc. */
        String describe() {
            StringBuilder b = new StringBuilder();
            if (kind == Kind.WARNING) b.append("Warning");
            else if (duration == FOREVER) b.append(kind == Kind.BAN ? "Permanent ban from Join Game" : "Permanent " + kind.label.toLowerCase());
            else b.append(length(duration)).append(" ").append(kind == Kind.MUTE ? "chat mute"
                    : kind == Kind.BAN ? "ban from Join Game" : kind.label.toLowerCase());
            if (rename) b.append(" + name reset");
            if (resetRating) b.append(" + rating reset");
            if (removePicture) b.append(" + picture removed");
            return b.toString();
        }
    }

    final String id;
    final String title;
    final Weight weight;
    final boolean auto;
    private final Step[] steps;

    Offense(String id, String title, Weight weight, boolean auto, Step... steps) {
        this.id = id;
        this.title = title;
        this.weight = weight;
        this.auto = auto;
        this.steps = steps;
    }

    static Offense byId(String id) {
        for (Offense o : values()) if (o.id.equals(id)) return o;
        return null;
    }

    /** A past punishment, as far as working out the next one goes. */
    interface Past {
        String offense();
        Kind kind();
        long start();
        long until();          // 0 for a warning, FOREVER (as Sanctions.PERMANENT) for permanent
    }

    /** The step this offense costs now, given the player's history. */
    Step next(List<? extends Past> history, long now) {
        int step = 0;
        long lastAny = 0;
        boolean recentBan = false;
        for (Past p : history) {
            lastAny = Math.max(lastAny, p.start());
            if (p.kind() == Kind.BAN && now - p.start() <= 90 * DAY) recentBan = true;
            if (id.equals(p.offense()) && (weight == Weight.SERIOUS || now - p.start() <= weight.countsFor)) step++;
        }
        // good behaviour: every 3 months clean takes one step off light and medium offenses
        if (weight != Weight.SERIOUS && lastAny > 0) step = Math.max(0, step - (int) ((now - lastAny) / (90 * DAY)));
        if (recentBan) step++;
        Step s = steps[Math.min(step, steps.length - 1)];
        // the game on its own never goes above 7 days
        if (auto && (s.duration == FOREVER || s.duration > 7 * DAY)) {
            Step capped = new Step(s.kind, 7 * DAY);
            capped.rename = s.rename;
            return capped;
        }
        return s;
    }

    /** Every step of the row, in order (for the admin panel). */
    java.util.List<Step> steps() { return java.util.Arrays.asList(steps); }

    /** Which step (1st, 2nd...) this would be -- for the admin's preview. */
    int stepNumber(List<? extends Past> history, long now) {
        Step s = next(history, now);
        for (int i = 0; i < steps.length; i++) if (steps[i] == s) return i + 1;
        return steps.length;
    }

    /** The whole row, for the admin panel: "Warning → 1 h chat mute → ...". */
    String ladder() {
        StringBuilder b = new StringBuilder();
        for (Step s : steps) { if (b.length() > 0) b.append("  →  "); b.append(s.describe()); }
        return b.toString();
    }

    private static Step warn() { return new Step(Kind.WARNING, 0); }
    private static Step mute(long d) { return new Step(Kind.MUTE, d); }
    private static Step ban(long d) { return new Step(Kind.BAN, d); }
    private static Step noReports(long d) { return new Step(Kind.NO_REPORTS, d); }
    private static Step noRequests(long d) { return new Step(Kind.NO_REQUESTS, d); }

    /** "10 min", "1 h", "3 day", "90 day". */
    static String length(long ms) {
        if (ms % DAY == 0) return (ms / DAY) + " day";
        if (ms % HOUR == 0) return (ms / HOUR) + " h";
        return Math.max(1, ms / MIN) + " min";
    }
}
