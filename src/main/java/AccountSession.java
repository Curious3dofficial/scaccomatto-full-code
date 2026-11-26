/**
 * Who is signed in, if anyone. It knows nothing about the screens: the parts of the app
 * that need to react to signing out register with {@link #onSignOut} (see Edition).
 */
public final class AccountSession {
    private static AccountApiClient.Session current;

    private AccountSession() {
    }

    public static synchronized AccountApiClient.Session get() {
        return current;
    }

    public static synchronized void set(AccountApiClient.Session session) {
        current = session;
    }

    public static synchronized void updateProfile(AccountApiClient.Profile profile) {
        if (current == null || profile == null) return;
        current = new AccountApiClient.Session(
                current.token(),
                current.expiresAt(),
                profile,
                current.rememberToken());
    }

    /** What runs when the player signs out (the parts of the app that care add themselves). */
    private static final java.util.List<Runnable> SIGN_OUT_LISTENERS = new java.util.concurrent.CopyOnWriteArrayList<>();

    /** Runs {@code r} whenever the player signs out. */
    public static void onSignOut(Runnable r) {
        if (r != null) SIGN_OUT_LISTENERS.add(r);
    }

    public static synchronized void clear() {
        current = null;
        for (Runnable r : SIGN_OUT_LISTENERS) r.run();
    }

    public static synchronized boolean isSignedIn() {
        return current != null;
    }
}
