import java.awt.Graphics2D;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.prefs.Preferences;

/**
 * What's different about the full version, in one place. The free version has its own
 * Edition.java with the same names (Scaccomatto_unified/free/java), so code in shared/
 * calls Edition.something() and gets the right thing for whichever version is being built.
 * Nothing in here may be needed by the free version's own Edition.java.
 */
final class Edition {
    private Edition() { }

    static final boolean FREE = false;
    static final String NAME = "Scaccomatto";

    /** Before anything else: true if the game started again with a newer Argus (see ArgusBoot). */
    static boolean relaunched(String[] args) {
        return ArgusBoot.relaunch(args);
    }

    /** At start-up, once the crash log and popups are set up. */
    static void onStartup() {
        // closing the app: stop showing as online to friends straight away
        Runtime.getRuntime().addShutdownHook(new Thread(Friends::clearPresence, "presence-off"));
        // signing out: stop talking to Firebase as the account, achievements go back to
        // this computer's, and friends stop seeing us online (in that order, as before)
        AccountSession.onSignOut(FirebaseLink::useGuest);
        AccountSession.onSignOut(() -> Achievements.useProfile(null));
        AccountSession.onSignOut(FriendsUi::signedOut);
        AccountSession.onSignOut(Sanctions::signedOut);
    }

    /** After the main menu has been asked to open. */
    static void afterLaunch() {
        ArgusUpdater.start();                  // keeps Argus up to date, quietly
    }

    /** An error nobody caught. */
    static void noticeCrash(Throwable error) {
        try { ArgusUpdater.noticeCrash(error); } catch (Throwable ignored) { }
    }

    /** Where the local player profiles keep their settings. */
    static Preferences localPlayersPrefs() {
        return Preferences.userNodeForPackage(LocalPlayers.class);
    }

    /** One rating star (the bot cards' difficulty stars). */
    static void paintStar(Graphics2D g, float cx, float cy, float size, boolean full) {
        Achievements.paintStar(g, cx, cy, size, full);
    }

    /** A picture the player picked, scaled down to at most 1024 px. */
    static BufferedImage loadAnyImage(File file) {
        return AccountPopup.loadAnyImage(file);
    }

    /** Dims the window behind a popup; run what it returns to take the dim off. */
    static Runnable dimBehind(Window owner) {
        return AccountPopup.dimBehind(owner);
    }

    /** The words on a bot that's too strong for the engine right now. */
    static String botLockedText(String botName) {
        return "Looks like you're a bit early here — " + botName + " is rated higher than our "
                + "engine can currently handle. Keep an eye out, this one unlocks as the engine "
                + "gets stronger!";
    }
}
