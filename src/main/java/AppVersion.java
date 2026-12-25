/**
 * The app's version, in one place. Shown on the loading screen and in Settings > About,
 * and compared with the newest version out (the full version asks the account server, the
 * free one reads the game's public Firebase note).
 *
 * <p>Bump this for every release you hand out (1.0.0 -> 1.0.1 for fixes, 1.1.0 for new
 * features) here AND in pom.xml. Once the new download is up, set meta/latest (meta/latestFree for the free version) in the Firebase
 * database to the same number so older copies show the "new version" note.
 *
 * <p>Quiet fixes: for a bug fix that isn't a new version, leave CURRENT alone and bump BUILD
 * instead (1.3.0 build 1, 2, ...), then set meta/latest to "1.3.0.<build>". Older builds of
 * the same version then get the update note too. BUILD is never shown to players: everything
 * they see (and online games, which must match versions) uses CURRENT only.
 */
final class AppVersion {
    private AppVersion() { }

    static final String CURRENT = "1.3.0";

    /** The hidden fix number within CURRENT (never shown). Bump it for each quiet fix. */
    static final int BUILD = 4;

    /** Whether {@code other} ("1.2.3") is a later version than this one. Junk counts as not newer. */
    static boolean isNewer(String other) {
        if (other == null || other.isBlank()) return false;
        int[] a = parts(other.trim()), b = parts(CURRENT);
        if (a == null || b == null) return false;
        b[3] = BUILD;
        for (int i = 0; i < 4; i++) {
            if (a[i] != b[i]) return a[i] > b[i];
        }
        return false;
    }

    /** A version as players see it: "1.3.0.4" -> "1.3.0" (the fix number stays hidden). */
    static String shown(String v) {
        if (v == null) return "";
        String[] p = v.trim().split("\\.");
        return p.length <= 3 ? v.trim() : p[0] + "." + p[1] + "." + p[2];
    }

    /** True when {@code other} is only a quiet fix of this same version (same 1.3.0, newer build). */
    static boolean sameShown(String other) {
        String s = shown(other);
        if (s.startsWith("v") || s.startsWith("V")) s = s.substring(1);
        return s.equals(CURRENT);
    }

    private static int[] parts(String v) {
        if (v.startsWith("v") || v.startsWith("V")) v = v.substring(1);
        String[] p = v.split("\\.");
        int[] out = new int[4];
        try {
            for (int i = 0; i < 4 && i < p.length; i++) out[i] = Integer.parseInt(p[i].replaceAll("[^0-9].*$", ""));
        } catch (NumberFormatException e) {
            return null;
        }
        return out;
    }
}
