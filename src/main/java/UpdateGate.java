import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

/**
 * Updates are required. At start-up the game asks Firebase which version is the newest
 * (meta/latest). If this copy is older, it goes no further than the big SCACCOMATTO title
 * screen: a popup says an update is needed, with Download (opens the download page) and
 * Quit, and nothing else can be opened until the new version is installed.
 *
 * <p>With no internet the check can't be made, so the game opens as usual (everything
 * that needs the internet would fail anyway). The answer comes in the background; if it
 * arrives after the player has already moved on, the popup shows wherever they are.
 *
 * <p>Careful: set meta/latest only once the new download is really up, or everyone is
 * locked out with nowhere to get it from.
 */
final class UpdateGate {
    private UpdateGate() { }

    private static volatile boolean required;
    private static volatile String latest = "", url = "";
    private static volatile boolean showing;

    /** Asks in the background right away; shows the popup as soon as the answer says so. */
    static void check(JFrame frame, java.util.function.BooleanSupplier introRunning) {
        Thread t = new Thread(() -> {
            try {
                String[] info = new AccountApiClient().latestVersion();
                String l = info[0].trim();
                if (!AppVersion.isNewer(l)) return;
                latest = l;
                url = info[1].trim();
                required = true;
                SwingUtilities.invokeLater(() -> showWhenReady(frame, introRunning));
            } catch (Throwable ignored) {
                // offline or no answer: nothing to say
            }
        }, "update-gate");
        t.setDaemon(true);
        t.start();
    }

    /** True if the game may go on; false (after showing the popup) when an update is needed. */
    static boolean allows(JFrame frame) {
        if (!required) return true;
        show(frame);
        return false;
    }

    private static void showWhenReady(JFrame frame, java.util.function.BooleanSupplier introRunning) {
        if (introRunning != null && introRunning.getAsBoolean() || !frame.isShowing()) {
            Timer again = new Timer(300, e -> showWhenReady(frame, introRunning));
            again.setRepeats(false);
            again.start();
            return;
        }
        show(frame);
    }

    private static void show(JFrame frame) {
        if (showing) return;
        showing = true;
        try {
            BigPopup.Options o = new BigPopup.Options();
            // Download keeps the popup open (the page opens in the browser); only Quit closes it
            o.keepOpen = i -> {
                if (i == 1) {
                    try {
                        if (!url.isEmpty()) java.awt.Desktop.getDesktop().browse(java.net.URI.create(url));
                    } catch (Exception ignored) {
                    }
                    return true;
                }
                return false;
            };
            BigPopup.show(frame, BigPopup.Tone.PRIMARY, BigPopup.Icon.INFO, "Update required",
                    AppVersion.sameShown(latest)
                            ? "A fixed copy of Scaccomatto " + AppVersion.CURRENT + " is out. "
                                    + "Download it to keep playing."
                            : "Scaccomatto " + AppVersion.shown(latest) + " is out. This version ("
                                    + AppVersion.CURRENT + ") can't be used any more. Download the new one to keep playing.",
                    null, new String[] {"Quit", "Download"}, 1, -1, o);
        } finally {
            showing = false;
        }
        // the only way out of the popup without updating
        System.exit(0);
    }
}
