import java.util.Locale;

/**
 * Turns what went wrong into words a player can read. Java's own error texts ("HTTP connect
 * timed out", "Connection refused", "java.net.UnknownHostException: ...") never reach the
 * screen: they become a plain sentence about the internet or the server, and anything else
 * technical becomes the fallback. Messages the game wrote itself ("Wrong email or
 * password.") pass through as they are.
 */
final class Friendly {
    private Friendly() { }

    static final String GENERIC = "Something went wrong. Please try again.";
    static final String SLOW = "The connection is too slow right now. Check your internet and try again.";
    static final String NO_SERVER = "Couldn't reach the server. Check your internet connection and try again.";
    static final String SECURE = "Couldn't make a safe connection. Check your internet, and that your computer's date and time are right.";
    static final String DROPPED = "The connection dropped. Please try again.";

    /** A sentence for {@code t} (the generic one when there's nothing readable). */
    static String of(Throwable t) { return of(t, GENERIC); }

    static String of(Throwable t, String fallback) {
        if (t == null) return fallback;
        // the deepest cause usually says what really happened (a timeout inside a wrapper)
        Throwable c = t;
        while (c.getCause() != null && c.getCause() != c) c = c.getCause();
        String byType = byType(c);
        if (byType == null && c != t) byType = byType(t);
        if (byType != null) return byType;
        if (t instanceof AccountApiClient.ApiException) return text(t.getMessage(), fallback);
        return text(t.getMessage(), fallback);
    }

    private static String byType(Throwable t) {
        if (t instanceof java.net.SocketTimeoutException || t instanceof java.net.http.HttpTimeoutException) return SLOW;
        if (t instanceof java.net.UnknownHostException || t instanceof java.net.ConnectException
                || t instanceof java.net.NoRouteToHostException) return NO_SERVER;
        if (t instanceof javax.net.ssl.SSLException) return SECURE;
        if (t instanceof java.net.SocketException) return DROPPED;
        return null;
    }

    /** {@code raw} if it reads like a sentence the game wrote, else a plain one in its place. */
    static String text(String raw, String fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        String m = raw.toLowerCase(Locale.ROOT);
        if (m.contains("timed out") || m.contains("timeout")) return SLOW;
        if (m.contains("ssl") || m.contains("handshake") || m.contains("certificate") || m.contains("pkix")) return SECURE;
        if (m.contains("connection refused") || m.contains("unknown host") || m.contains("unknownhost")
                || m.contains("unreachable") || m.contains("no route") || m.contains("connect ")
                || m.endsWith("connect") || m.contains("name resolution") || m.contains("nodename")) return NO_SERVER;
        if (m.contains("connection reset") || m.contains("broken pipe") || m.contains("socket closed")
                || m.contains("stream closed") || m.contains("eof")) return DROPPED;
        if (looksTechnical(raw)) return fallback;
        return raw;
    }

    /** Java names, web addresses, codes in capitals (EMAIL_NOT_FOUND), braces: not for players. */
    private static boolean looksTechnical(String raw) {
        String m = raw.toLowerCase(Locale.ROOT);
        if (m.contains("exception") || m.contains("java.") || m.contains("javax.") || m.contains("http")
                || m.contains("://") || m.contains("socket") || m.contains("null") || m.contains("errno")
                || m.contains("status ") || m.contains("stack")) return true;
        if (raw.contains("{") || raw.contains("}") || raw.contains("<") || raw.contains("\t")) return true;
        if (raw.matches(".*\\b[A-Z]{2,}_[A-Z_]{2,}\\b.*")) return true;      // EMAIL_NOT_FOUND and the like
        return false;
    }
}
