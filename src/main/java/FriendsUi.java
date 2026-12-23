import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Friends while the app is open: tells friends you're online, and shows a friend's
 * challenge as a small popup (Accept / Decline) -- once you're back on the menus, never
 * in the middle of a game.
 */
final class FriendsUi {
    private FriendsUi() { }

    private static final ConcurrentLinkedQueue<Friends.Challenge> WAITING = new ConcurrentLinkedQueue<>();
    private static Timer showTimer;
    private static JDialog open;

    /** Right after signing in (or being signed back in at startup). */
    static void signedIn() {
        Thread t = new Thread(() -> {
            Friends.updatePresence();
            Friends.saveProfileVisibility();
            Friends.listenForChallenges(c -> {
                if (!AppSettings.gameInvitations()) { Friends.answerChallenge(c.fromUid); return; }  // Settings > Notifications
                WAITING.add(c);
            });
        }, "friends-start");
        t.setDaemon(true);
        t.start();
        SwingUtilities.invokeLater(() -> {
            if (showTimer == null) {
                showTimer = new Timer(2000, e -> showNext());
                showTimer.start();
            }
        });
    }

    /** Signing out: stop showing as online, and stop listening. */
    static void signedOut() {
        WAITING.clear();
        Friends.updatePresence();
        Friends.listenForChallenges(c -> { });
        SwingUtilities.invokeLater(() -> { if (open != null) open.dispose(); });
    }

    private static boolean inGame() {
        for (Frame f : Frame.getFrames()) {
            if (f instanceof ChessGame && f.isShowing()) return true;
        }
        return false;
    }

    private static MainMenu menu() {
        for (Frame f : Frame.getFrames()) if (f instanceof MainMenu && f.isShowing()) return (MainMenu) f;
        return null;
    }

    private static void showNext() {
        Friends.setPlaying(inGame());
        if (open != null && open.isDisplayable()) return;
        if (inGame()) return;
        MainMenu mm = menu();
        if (mm == null) return;
        Friends.Challenge c;
        while ((c = WAITING.poll()) != null) {
            long age = FirebaseLink.serverNow() - c.at;
            if (age < Friends.CHALLENGE_MAX_AGE_MS - 5000) break;
        }
        if (c == null) return;
        show(mm, c);
    }

    private static void show(MainMenu mm, Friends.Challenge c) {
        // drawn inside the app window, top right; the menu behind stays usable
        BigPopup.InDialog d = new BigPopup.InDialog(mm, "Challenge", Dialog.ModalityType.MODELESS);
        d.floating = true;
        open = d;
        d.setUndecorated(true);
        // Another popup (like Account) blocks every other window while it's open -- this one
        // stays clickable anyway, and stays in front of it
        d.setModalExclusionType(Dialog.ModalExclusionType.APPLICATION_EXCLUDE);
        d.setAlwaysOnTop(true);
        // the card: picture, name, the variant and clock, then Decline / (Schedule) / Accept.
        // Schedule only while in a game: the challenge is then played right after it.
        boolean inGame = mm.gameOnScreen();
        Object[] parts = new Object[4];
        JPanel p = ChallengeUi.incoming(c.fromName, c.variant, c.timeLabel, inGame, !ScheduledGame.active(), parts);
        PlayerCard.CardButton no = (PlayerCard.CardButton) parts[0];
        PlayerCard.CardButton later = (PlayerCard.CardButton) parts[1];
        PlayerCard.CardButton yes = (PlayerCard.CardButton) parts[2];
        JPanel row = (JPanel) parts[3];
        no.addActionListener(e -> {
            SoundManager.playExtraSound("tap.wav");
            d.dispose();
            answerLater(c);
        });
        if (later != null) later.addActionListener(e -> {
            SoundManager.playExtraSound("tap.wav");
            d.dispose();
            ScheduledGame.scheduleAsGuest(mm, c);
        });
        if (yes != null) yes.addActionListener(e -> {
            SoundManager.playExtraSound("tap.wav");
            d.dispose();
            answerLater(c);
            closeOtherPopups(d);           // e.g. the Account popup, so the game isn't stuck behind it
            mm.acceptChallenge(c.code);
        });
        d.setContentPane(p);
        d.pack();
        try { d.setShape(new RoundRectangle2D.Float(0, 0, d.getWidth(), d.getHeight(), 26, 26)); } catch (Exception ignored) { }
        // top right of the window, like the achievement card
        Rectangle b = mm.getBounds();
        d.setLocation(b.x + b.width - d.getWidth() - 32, b.y + 32);
        // gone when the challenge runs out
        long left = Math.max(5000, Friends.CHALLENGE_MAX_AGE_MS - (FirebaseLink.serverNow() - c.at));
        Timer expire = new Timer((int) left, e -> d.dispose());
        expire.setRepeats(false);
        expire.start();
        // the challenger took it back: the two buttons become one wide red "Cancelled"
        // (click it, or it goes by itself a few seconds later)
        String me = FirebaseLink.accountId();
        boolean[] checking = {false};
        Timer watch = new Timer(2000, null);
        watch.addActionListener(e -> {
            if (!d.isDisplayable()) { watch.stop(); return; }
            if (checking[0] || me == null) return;
            checking[0] = true;
            Thread check = new Thread(() -> {
                boolean gone;
                try {
                    Object v = FirebaseLink.get("challenges/" + me + "/" + c.fromUid);
                    gone = !(v instanceof java.util.Map) || !c.code.equals(FirebaseLink.str(FirebaseLink.asMap(v).get("code")));
                } catch (Exception ex) {
                    gone = false;                               // can't tell right now: keep it
                }
                boolean cancelled = gone;
                SwingUtilities.invokeLater(() -> {
                    checking[0] = false;
                    if (!cancelled || !d.isDisplayable()) return;
                    watch.stop();
                    expire.stop();
                    row.removeAll();
                    row.setLayout(new GridLayout(1, 1));
                    PlayerCard.CardButton gone2 = new PlayerCard.CardButton("Cancelled", UiTheme.c(206, 72, 62));
                    gone2.setToolTipText(NameRules.plain(c.fromName) + " cancelled the challenge");
                    gone2.addActionListener(ev -> d.dispose());
                    row.add(gone2);
                    row.revalidate();
                    row.repaint();
                    Timer close = new Timer(5000, ev -> d.dispose());
                    close.setRepeats(false);
                    close.start();
                });
            }, "challenge-check");
            check.setDaemon(true);
            check.start();
        });
        watch.start();
        d.setVisible(true);      // (the popup sound plays by itself, see PopupSound)
    }

    /** How far down the top-right corner the challenge card reaches (the achievement card goes under it), or 0. */
    static int occupiedTop() {
        javax.swing.JDialog d = open;
        if (d == null || !d.isShowing()) return 0;
        return d.getHeight() + 16;
    }

    /** Closes any popup that's blocking the app's windows, apart from {@code keep}. */
    private static void closeOtherPopups(Window keep) {
        for (Window w : Window.getWindows()) {
            if (w != keep && w instanceof Dialog && ((Dialog) w).isModal() && w.isShowing()) w.dispose();
        }
        BigPopup.closeAllModal();          // and the popups drawn inside the window
    }

    private static void answerLater(Friends.Challenge c) {
        Thread t = new Thread(() -> Friends.answerChallenge(c.fromUid), "answer-challenge");
        t.setDaemon(true);
        t.start();
    }
}
