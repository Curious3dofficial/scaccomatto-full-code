import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Signing in with a username instead of an email.
 *
 * The account service only signs in with an email, so the email has to be found from the
 * username first -- without putting anyone's email (or anything a password could be tested
 * against) where others can read it. So the game sends the username and password to the
 * game's own account server (Code.gs), which looks the email up out of sight and signs in
 * with Firebase there. Firebase's own limits on wrong passwords apply, plus the server's.
 *
 * (Older versions kept each email locked with its password under loginKeys/USERNAME, where
 * anyone could download it and test passwords against it offline. Those are no longer
 * readable, and each one is removed the next time its owner signs in.)
 */
final class UsernameLogin {
    private UsernameLogin() { }

    /** Where the old locked emails were kept (only ever removed now). */
    static final String PATH = "loginKeys/";

    /** Why a username sign-in didn't work, with the HTTP-like status the sign-in page expects. */
    static final class Problem extends Exception {
        final int status;
        Problem(int status, String message) { super(message); this.status = status; }
    }

    /**
     * Signs in with a username. Returns Firebase's sign-in answer (idToken, refreshToken,
     * localId, expiresIn) plus the account's "email".
     */
    static Map<String, Object> signIn(String typed, char[] password) throws Problem {
        String u = typed == null ? "" : typed.trim().replaceFirst("^@", "").toLowerCase(Locale.ROOT);
        if (!u.matches(AccountApiClient.USERNAME_RULE)) throw new Problem(400, "Type your email or your username.");
        if (password == null || password.length == 0) throw new Problem(400, "Type your password.");
        if (!FirebaseLink.emailCodesOn()) throw new Problem(400, "Sign in with your email.");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("action", "usernameSignIn");
        body.put("username", u);
        body.put("password", new String(password));
        Map<String, Object> r;
        try {
            r = FirebaseLink.emailCode(body);
        } catch (IOException e) {
            throw new Problem(503, FirebaseLink.friendlyError(e));
        }
        if (!Boolean.TRUE.equals(r.get("ok"))) {
            int status = (int) FirebaseLink.num(r.get("status"), 401);
            String error = FirebaseLink.str(r.get("error"));
            throw new Problem(status, error == null || error.isBlank() ? "Wrong username or password." : error);
        }
        if (FirebaseLink.str(r.get("idToken")) == null || FirebaseLink.str(r.get("email")) == null) {
            throw new Problem(503, "Couldn't sign in right now. Try again in a minute.");
        }
        return r;
    }

    /** Removes this account's old locked email, if it still has one. Never fails the sign-in. */
    static void forget(String username) {
        if (username == null) return;
        String u = username.trim().toLowerCase(Locale.ROOT);
        if (!u.matches(AccountApiClient.USERNAME_RULE)) return;
        Thread t = new Thread(() -> {
            try { FirebaseLink.delete(PATH + u); } catch (Exception ignored) { }
        }, "forget-login-key");
        t.setDaemon(true);
        t.start();
    }
}
