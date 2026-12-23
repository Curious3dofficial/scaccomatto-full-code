import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What usernames and profile names may (and may not) say.
 *
 * <p>Three lists:
 * <ul>
 *   <li><b>Inappropriate</b> -- swear words, slurs, sexual and hateful words, in English and
 *       the languages players here are most likely to use (Hindi/Urdu, Russian, Spanish,
 *       Portuguese, French, German, Italian, written in Latin letters). A name with one of
 *       these is refused, and the player is told exactly why.</li>
 *   <li><b>Reserved</b> -- names that would pretend to be us or part of the game (admin,
 *       moderator, Scaccomatto, the bots...). Refused.</li>
 *   <li><b>Famous players</b> -- names that look like a well-known chess player or streamer
 *       (Magnus, mugnus, m4gnus...). Allowed, but quietly sent to us to check, since
 *       someone may be pretending to be them.</li>
 * </ul>
 *
 * <p>Names are checked the way people try to sneak words past a filter: upper/lower case,
 * accents, l33t-speak (4 = a, 3 = e, 0 = o, 1 = i/l, 5 = s, $ = s, @ = a ...), dots, dashes
 * and underscores between letters, and stretched letters (fuuuck). Ordinary words that
 * happen to contain a bad one (class, Scunthorpe, Dickens, Kshitij, cocktail, grape...)
 * are let through.
 */
final class NameRules {
    /**
     * Someone else's name or message, made safe to show: Swing treats any text starting
     * with "<html>" as a little web page (which can even fetch pictures from the internet),
     * so a leading "<" is swapped for a look-alike.
     */
    static String plain(String s) {
        return s != null && s.startsWith("<") ? "\u2039" + s.substring(1) : s;
    }

    private NameRules() { }

    // ── the lists ───────────────────────────────────────────────────────────

    /**
     * Found anywhere in a name, even inside other letters. Only words that almost never
     * turn up by accident inside normal words or names (the rest are in {@link #BAD_WHOLE}).
     */
    static final String[] BAD_ANYWHERE = {
        // English
        "fuck", "fucc", "phuck", "fvck", "fuxk", "motherf", "mthrfk", "cunt", "nigger", "nigga", "nigg", "niqqa",
        "ngger", "nword", "faggot", "fagot", "fagg", "phag", "whore", "slut", "bitch", "biatch", "bytch",
        "bastard", "cocksuck", "cock", "dick", "asshole", "arsehole", "dumbass", "jackass", "retard",
        "rapist", "rape", "raping", "molest", "pedophil", "paedophil", "paedo", "penis", "vagina", "pussy",
        "dildo", "blowjob", "handjob", "rimjob", "jizz", "cumshot", "cumslut", "porn", "hentai", "milf",
        "horny", "boob", "titty", "titties", "tranny", "shemale", "hitler", "nazi", "kkk", "twat", "wank",
        "shit", "piss", "anal", "anus", "semen", "sperm", "orgasm", "masturb", "erotic", "nude", "naked",
        "sexy", "xxx", "bukkake", "incest", "bestial", "zoophil", "necrophil", "genocide", "suicide",
        "killyourself", "killurself", "wetback", "beaner", "towelhead", "raghead", "sandnigg", "jigaboo",
        "porchmonk", "coonass", "gollywog", "golliwog", "kafir", "kaffir", "chingchong", "pajeet",
        "cuck", "incel", "skank", "hooker", "pimp", "stripper", "testicle", "scrotum", "ballsack",
        "nutsack", "clit", "labia", "boner", "erection", "viagra", "fetish", "bdsm", "bondage", "spank",
        "cocaine", "crackhead",
        // Hindi / Urdu (as people write them in Latin letters)
        "chutiya", "chutia", "chootiya", "choot", "chut", "madarchod", "maderchod", "madarjaat",
        "behenchod", "bhenchod", "benchod", "bhencho", "bhosd", "bhosad", "bhosri", "gaand", "gandu",
        "gaandu", "lauda", "lavda", "lawda", "lodu", "jhant", "chinal", "harami", "haramzada", "haramkhor",
        "kamina", "kameena", "raand", "chod", "chodu", "bsdk", "terimaa", "terimaki", "maakichut",
        "bhadwa", "bhadva",
        // Russian (in Latin letters)
        "blyat", "blyad", "bljad", "pizd", "yebat", "yoban", "yobany", "mudak", "mudila", "pidor", "pidar",
        "pidr", "gandon", "zalupa", "dolboeb", "dolbaeb", "shluha", "shlyuha", "khuy", "huesos", "hujlo",
        "huilo", "suchka",
        // Spanish / Portuguese
        "pendejo", "pendeja", "cabron", "mierda", "joder", "chinga", "culero", "culera", "maricon",
        "putita", "follar", "caralho", "merda", "fodase", "buceta", "viado", "arrombado",
        // French
        "putain", "salope", "connard", "connasse", "encule", "merde", "batard", "niquer",
        // German
        "scheisse", "arschloch", "fotze", "wichser", "hurensohn", "schlampe", "missgeburt",
        // Italian
        "cazzo", "stronzo", "vaffanculo", "minchia", "puttana", "coglione", "frocio",
    };

    /**
     * Bad only as a whole word -- the name itself, or one of its parts between dashes,
     * underscores or numbers -- because inside other words they're innocent (ass/class,
     * cum/cucumber, sex/Sussex, tit/title, hoe/shoe, pedo/torpedo, coon/raccoon...).
     */
    static final String[] BAD_WHOLE = {
        "ass", "asses", "arse", "cum", "cums", "sex", "tit", "tits", "hoe", "hoes", "nig", "nigs", "fag", "fags",
        "coon", "coons", "gook", "spic", "spick", "chink", "kike", "jap", "paki", "negro", "pedo", "prick",
        "kys", "kms", "stfu", "gtfo", "wtf", "dyke", "lesbo", "thot", "jerkoff", "slag", "tosser", "bellend",
        "knobhead", "minge", "punani", "schlong", "pecker", "kill", "murder", "jihad", "terrorist",
        "lund", "randi", "loda", "tatti", "suka", "puta", "puto", "porra", "foda", "verga", "marica",
        "nique", "pute", "troia",
    };

    /**
     * Ordinary words that contain a bad one by accident. They're blanked out before looking,
     * so "class", "Scunthorpe" or "Kshitij" never get refused.
     */
    private static final String[] INNOCENT = {
        "scunthorpe", "kshitij", "shitij", "shitake", "shiitake", "cocktail", "cockpit", "cockroach",
        "hancock", "peacock", "woodcock", "shuttlecock", "cockatoo", "cockatiel", "cockney", "cockburn",
        "babcock", "cocksure", "dickens", "dickinson", "dickson", "dickey", "dickie", "benedick", "riddick",
        "analys", "analog", "analyt", "analia", "canal", "banal", "janus", "manus", "uranus", "anush",
        "basement", "casement", "grape", "drape", "scrape", "trape", "rapeseed", "therapist", "therapy",
        "nazir", "nazim", "nazia", "nazif", "nazish", "naziha", "sussex", "essex", "middlesex", "pissarro",
        "mississ", "parachute", "chute", "chutney", "chutzpah", "chodorow", "milford", "thorny", "swank",
        "clitheroe", "condominium", "cuckoo", "puttanesca", "pimpernel", "gaandeev", "gaandiv", "nikilauda",
        "nudel", "spermac", "peniston", "penistone",
    };

    /**
     * Names that would pretend to be us, our staff or part of the game. Refused when the
     * name IS one of these (also l33t-spelled), or starts with one followed by more
     * (admin_2, scaccomatto-team).
     */
    static final String[] RESERVED = {
        "admin", "administrator", "mod", "mods", "moderator", "moderation", "staff", "support",
        "helpdesk", "help", "official", "system", "sysop", "owner", "dev", "devs", "developer",
        "root", "superuser", "null", "undefined", "anonymous", "guest", "player", "unknown", "deleted",
        "scaccomatto", "scacco", "alekhine", "alekhinestudios", "alekhinestudio", "studio", "team",
        "argus", "grandmotherlevi", "bot", "bots", "engine",
        "chesscom", "lichess", "fide", "uscf", "stockfish", "leela", "komodo",
        "anthropic", "claude", "openai", "chatgpt", "google", "firebase", "itchio",
        "everyone", "server", "security", "billing", "payments", "verify", "verified",
    };

    /** Prefixes no name may start with (mod_bob, admin1, staff-x...). */
    private static final String[] RESERVED_PREFIX = {
        "admin", "moderator", "staff", "official", "scaccomatto", "alekhine", "support", "system",
    };

    /**
     * Well-known players and chess personalities. Names that are or look like these (also
     * misspelled by one letter, or l33t-spelled) are allowed but flagged for us to check.
     * Short or common words (Tal, So, Ding) only count when they're the whole name.
     */
    static final String[] FAMOUS = {
        "magnus", "carlsen", "hikaru", "nakamura", "fabiano", "caruana", "gukesh", "dommaraju",
        "praggnanandhaa", "pragg", "nepomniachtchi", "nepo", "firouzja", "liren", "vishyanand",
        "viswanathan", "kasparov", "karpov", "fischer", "polgar", "kramnik", "capablanca", "morphy",
        "botvinnik", "spassky", "petrosian", "smyslov", "steinitz", "gothamchess", "rozman", "botez",
        "naroditsky", "ericrosen", "niemann", "aronian", "vachier", "lagrave", "anishgiri", "yifan",
        "wenjun", "erigaisi", "gujrathi", "koneru", "humpy", "nodirbek", "abdusattorov", "radjabov",
        "mamedyarov", "topalov", "ivanchuk", "grischuk", "karjakin", "svidler", "esipenko", "chessbrah",
        "agadmator", "chessnetwork", "annacramling", "samayraina", "wesleyso",
    };

    /** Whole-name-only famous names (too short or too common to look for inside a name). */
    private static final String[] FAMOUS_WHOLE = { "tal", "ding", "giri", "mvl" };

    // ── checking ────────────────────────────────────────────────────────────

    /** Why a username isn't allowed (a full sentence for the player), or null if it's fine. */
    static String usernameProblem(String username) {
        String u = username == null ? "" : username.trim();
        String shape = AccountApiClient.usernameProblem(u);
        if (shape != null) return shape;
        return wordsProblem(u, "username");
    }

    /** Why a profile name isn't allowed, or null if it's fine. */
    static String profileNameProblem(String name) {
        String n = name == null ? "" : name.trim().replaceAll("\\s+", " ");
        if (n.isEmpty()) return "Type a name.";
        if (n.codePointCount(0, n.length()) < 2) return "Names need at least 2 characters.";
        if (n.codePointCount(0, n.length()) > 30) return "Names can be 30 characters at most.";
        if (hasInvisible(n)) return "Names can't have hidden or control characters.";
        if (!n.codePoints().anyMatch(Character::isLetterOrDigit)) return "Names need at least one letter or number.";
        if (Sanctions.isResetName(n)) return "A moderator reset that name. Pick a different one.";
        return wordsProblem(n, "name");
    }

    /** Swear words and reserved names: the reason, or null. {@code what} is "username" or "name". */
    static String wordsProblem(String text, String what) {
        String bad = inappropriateWord(text);
        if (bad != null) {
            return "This " + what + " can't be used: it contains a swear word or an offensive word.";
        }
        if (isReserved(text)) {
            return "This " + what + " is reserved. It could be mistaken for Scaccomatto staff or one of the game's bots.";
        }
        return null;
    }

    /** The bad word found in this text (as found, after unmasking), or null. */
    static String inappropriateWord(String text) {
        if (text == null || text.isBlank()) return null;
        for (String flat : spellings(text)) {
            String clean = blankInnocent(flat);
            for (String w : BAD_ANYWHERE) if (clean.contains(w)) return w;
        }
        for (String part : parts(text)) {
            for (String w : BAD_WHOLE) if (part.equals(w)) return w;
        }
        return null;
    }

    /** True if this name is (or starts like) one of ours. */
    static boolean isReserved(String text) {
        if (text == null || text.isBlank()) return false;
        for (String flat : spellings(text)) {
            String letters = flat.replaceAll("[0-9]+$", "");             // admin123 -> admin
            for (String r : RESERVED) if (flat.equals(r) || letters.equals(r)) return true;
            for (String p : RESERVED_PREFIX) if (flat.startsWith(p)) return true;
        }
        return false;
    }

    /**
     * The famous player this name looks like (e.g. "magnus" for "Mugnus_99"), or null.
     * Not a reason to refuse the name -- only to have a look at it.
     */
    static String looksLikeFamous(String text) {
        if (text == null || text.isBlank()) return null;
        List<String> parts = parts(text);
        for (String part : parts) for (String f : FAMOUS_WHOLE) if (part.equals(f)) return f;
        for (String flat : spellings(text)) {
            for (String f : FAMOUS) {
                if (flat.contains(f)) return f;
                if (f.length() >= 5 && withinOneEdit(flat, f)) return f;
            }
        }
        return null;
    }

    // ── unmasking ───────────────────────────────────────────────────────────

    /**
     * The ways to read a name: letters only, l33t turned back into letters (both readings
     * of 1: i and l), and with stretched letters squeezed (fuuuck -> fuck).
     */
    static List<String> spellings(String text) {
        String base = fold(text);
        List<String> out = new ArrayList<>();
        for (String one : new String[] {"i", "l"}) {
            String s = unleet(base, one).replaceAll("[^a-z]", "");
            add(out, s);
            add(out, squeeze(s));
        }
        // the name with digits simply dropped (m4gnus could also be "mgnus" -- caught by the edit check)
        add(out, base.replaceAll("[^a-z]", ""));
        return out;
    }

    /** The words in a name: split at anything that isn't a letter (after unmasking l33t inside words). */
    static List<String> parts(String text) {
        String base = fold(text);
        List<String> out = new ArrayList<>();
        // split first on separators, then unmask each piece
        for (String piece : base.split("[\\s._\\-]+")) {
            if (piece.isEmpty()) continue;
            for (String one : new String[] {"i", "l"}) {
                String s = unleet(piece, one).replaceAll("[^a-z]", "");
                add(out, s);
                add(out, squeeze(s));
            }
            // a name like "cum69" or "tits4u": the letters before/after numbers on their own
            for (String w : piece.split("[^a-z]+")) add(out, w);
        }
        add(out, base.replaceAll("[^a-z]", ""));                   // the whole name, letters only
        return out;
    }

    private static void add(List<String> out, String s) {
        if (s != null && !s.isEmpty() && !out.contains(s)) out.add(s);
    }

    /** Lower case, accents off (é -> e), ß -> ss, Cyrillic look-alikes -> Latin. */
    static String fold(String text) {
        String s = Normalizer.normalize(text, Normalizer.Form.NFKD).replaceAll("\\p{M}+", "");
        s = s.toLowerCase(Locale.ROOT).replace("ß", "ss");
        StringBuilder b = new StringBuilder(s.length());
        for (char c : s.toCharArray()) b.append(LOOKALIKE.getOrDefault(c, c));
        return b.toString();
    }

    /** Cyrillic and Greek letters that look like Latin ones (а, е, о, р, с, х, у...). */
    private static final Map<Character, Character> LOOKALIKE = new LinkedHashMap<>();
    static {
        String cyr = "аеорсхукмтнвіјѕԁɡαεορτυνκ";
        String lat = "aeopcxykmthbijsdgaeoptuvk";
        for (int i = 0; i < cyr.length(); i++) LOOKALIKE.put(cyr.charAt(i), lat.charAt(i));
    }

    /** 4 -> a, 3 -> e, 0 -> o, 1 -> i (or l), 5/$ -> s, 7 -> t, 8 -> b, 9/6 -> g, @ -> a, ! / | -> i, ph -> f. */
    static String unleet(String s, String one) {
        StringBuilder b = new StringBuilder(s.length());
        for (char c : s.toCharArray()) {
            switch (c) {
                case '4': case '@': b.append('a'); break;
                case '3': b.append('e'); break;
                case '0': b.append('o'); break;
                case '1': case '!': case '|': b.append(one); break;
                case '5': case '$': b.append('s'); break;
                case '7': case '+': b.append('t'); break;
                case '8': b.append('b'); break;
                case '9': case '6': b.append('g'); break;
                case '2': b.append('z'); break;
                default: b.append(c);
            }
        }
        return b.toString().replace("ph", "f").replace("vv", "w");
    }

    /** fuuuuck -> fuck, biiitch -> bitch (any letter repeated 3+ times becomes one; doubles stay). */
    static String squeeze(String s) {
        return s.replaceAll("(.)\\1{2,}", "$1");
    }

    private static String blankInnocent(String s) {
        String out = s;
        for (String ok : INNOCENT) {
            if (out.contains(ok)) out = out.replace(ok, "#".repeat(ok.length()));
        }
        return out;
    }

    private static boolean hasInvisible(String s) {
        return s.codePoints().anyMatch(c -> Character.getType(c) == Character.FORMAT
                || Character.getType(c) == Character.CONTROL
                || Character.getType(c) == Character.PRIVATE_USE
                || Character.getType(c) == Character.UNASSIGNED);
    }

    /** True if some stretch of {@code text} as long as {@code word} differs from it by one letter at most. */
    static boolean withinOneEdit(String text, String word) {
        int n = word.length();
        for (int len = n - 1; len <= n + 1; len++) {
            for (int i = 0; i + len <= text.length(); i++) {
                if (editDistanceAtMostOne(text.substring(i, i + len), word)) return true;
            }
        }
        return false;
    }

    private static boolean editDistanceAtMostOne(String a, String b) {
        if (Math.abs(a.length() - b.length()) > 1) return false;
        int i = 0, j = 0, edits = 0;
        while (i < a.length() && j < b.length()) {
            if (a.charAt(i) == b.charAt(j)) { i++; j++; continue; }
            if (++edits > 1) return false;
            if (a.length() > b.length()) i++;
            else if (a.length() < b.length()) j++;
            else { i++; j++; }
        }
        edits += (a.length() - i) + (b.length() - j);
        return edits <= 1;
    }
}
