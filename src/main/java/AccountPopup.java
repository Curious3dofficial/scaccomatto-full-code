import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import com.scaccomatto.logic.Review;

/**
 * Account popup in the new cream theme ("Classic" card: white, 40px
 * corners, soft 3-layer shadow, thin warm border).
 *
 * Talks to the real account server (server/, H2 database) through
 * AccountApiClient: sign in (with "remember me"), create account, Google
 * sign-in, profile name changes, stats/Elo, and the profile picture (stored
 * in the database as a PNG). The signed-in session lives in AccountSession;
 * a remembered session is restored at startup (restoreSessionAsync()).
 *
 * Signed out: SIGN IN / CREATE ACCOUNT tabs.
 * Signed in: profile card (avatar, name, @username, Elo, member since),
 * stats (games, wins, losses, draws + win-rate bar), Edit profile, Sign out.
 */
final class AccountPopup {
    private AccountPopup() {
    }

    // ---- palette (same family as the Online / menu screens) ----
    private static final Color TEXT_DARK = UiTheme.c(28, 22, 14);
    private static final Color TEXT_MUTED = UiTheme.c(130, 117, 98);
    private static final Color CARD_BORDER = UiTheme.c(224, 217, 203);
    private static final Color HOVER_BG = UiTheme.c(252, 248, 238);
    private static final Color HOVER_BORDER = UiTheme.c(214, 196, 158);
    private static final Color GOLD = UiTheme.c(205, 150, 54);
    private static final Color GOLD_LIGHT = UiTheme.c(227, 165, 48);
    private static final Color CREAM = UiTheme.c(250, 236, 205);
    private static final Color GREEN = UiTheme.c(118, 171, 68);
    private static final Color GREEN_EDGE = UiTheme.c(88, 133, 47);
    private static final Color GREY = UiTheme.c(237, 234, 229);
    private static final Color GREY_HOVER = UiTheme.c(228, 224, 217);
    private static final Color RED = UiTheme.c(206, 72, 62);
    private static final Color RED_EDGE = UiTheme.c(165, 50, 42);
    /** Green and red for text (wins, losses, notes): brighter in dark mode so they stand out. */
    private static Color winGreen() { return GREEN_EDGE; }
    private static Color lossRed() { return RED_EDGE; }

    // Everything in the popup is drawn at S x its base size: 1.5x as asked,
    // but capped so the tallest page (Create Account, ~840px at 1x) still
    // fits on the screen.
    private static final float S = computeScale();

    private static float computeScale() {
        try {
            int screenH = GraphicsEnvironment.getLocalGraphicsEnvironment()
                    .getMaximumWindowBounds().height;
            return Math.max(1f, Math.min(1.5f, screenH * 0.95f / 840f));
        } catch (Exception e) {
            return 1.5f;
        }
    }

    private static int s(int v) {
        return Math.round(v * S);
    }

    private static float sf(float v) {
        return v * S;
    }

    /** Every page is this wide, so going from page to page never changes the popup's width. */
    private static final int W = AcctKit.s(660);
    private static final int CONTENT_W = W - AcctKit.s(64);
    private static final int WIDE_W = CONTENT_W;
    /** The friends, blocked and leaderboard lists scroll inside this height. */
    private static final int LIST_H = AcctKit.s(330);
    private static final int COVER = AcctKit.s(96), COVER_TALL = AcctKit.s(150);
    /** The page is the full page height, so the glue in it can spread things out. */
    private static void fillPage(JPanel p) {
        // (pages are as tall as what's in them now)
    }

    /** Space that grows with the room left over (at least {@code min}). */
    private static Component gap(int min) {
        return Box.createVerticalStrut(min);
    }

    /** Full width, at least {@code minH} tall, taking whatever height is left (lists). */
    private static <T extends JComponent> T stretch(T c, int minH) {
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        c.setPreferredSize(new Dimension(CONTENT_W, minH));
        c.setMinimumSize(new Dimension(CONTENT_W, minH));
        c.setMaximumSize(new Dimension(CONTENT_W, Short.MAX_VALUE));
        return c;
    }

    // Fixed height, the wide pages' width, left-aligned in a BoxLayout column.
    private static <T extends JComponent> T wide(T c, int h) {
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        c.setPreferredSize(new Dimension(WIDE_W, h));
        c.setMaximumSize(new Dimension(WIDE_W, h));
        c.setMinimumSize(new Dimension(WIDE_W, h));
        return c;
    }

    // ---- signed-in account (mirrors the server's profile) ----
    private static final class Profile {
        String name;
        String username;
        String email;
        int elo;
        int wins;
        int losses;
        int draws;
        String memberSince;
        java.awt.image.BufferedImage avatar; // cropped profile picture, or null

        int games() {
            return wins + losses + draws;
        }
    }

    private static Profile signedIn;

    // Other screens (the menu's round account button) show the signed-in
    // user's picture; they listen here to redraw when it changes.
    private static final List<Runnable> AVATAR_LISTENERS = new ArrayList<>();

    static void addAvatarListener(Runnable r) {
        if (r != null) AVATAR_LISTENERS.add(r);
    }

    /** Signed-in user's cropped profile picture, or null. */
    static java.awt.image.BufferedImage currentAvatar() {
        return signedIn == null ? null : signedIn.avatar;
    }

    /**
     * A punishment just took this account's picture and/or reset its name: the picture goes
     * from this copy of the game at once (the menu button, the game, the account panel), and
     * the new name is fetched.
     */
    static void punishmentApplied(boolean pictureRemoved, boolean renamed) {
        if (signedIn == null) return;
        if (pictureRemoved && signedIn.avatar != null) {
            signedIn.avatar = null;
            avatarChanged();
        }
        AccountApiClient.Session session = AccountSession.get();
        if (!renamed || session == null) return;
        new SwingWorker<AccountApiClient.Profile, Void>() {
            @Override protected AccountApiClient.Profile doInBackground() throws Exception {
                return API.getProfile(session.token());
            }
            @Override protected void done() {
                try {
                    AccountApiClient.Profile fresh = get();
                    AccountSession.updateProfile(fresh);
                    if (signedIn != null) signedIn = toProfile(fresh, signedIn.avatar);
                    avatarChanged();                 // (the menu's account button shows the name's letter)
                } catch (Exception ignored) {
                    // the name shows after the next sign-in
                }
            }
        }.execute();
    }

    private static void avatarChanged() {
        for (Runnable r : AVATAR_LISTENERS) {
            try {
                r.run();
            } catch (Exception ignored) {
            }
        }
    }

    private static final AccountApiClient API = new AccountApiClient();
    private static final java.util.prefs.Preferences PREFS =
            java.util.prefs.Preferences.userNodeForPackage(AccountPopup.class);
    // Same key the old AccountPanel used, so existing "remember me" logins carry over.
    private static final String REMEMBER_KEY = "rememberToken";

    /** Signs out without any window (Settings' Sign out): ends the server session in the background and forgets the login here. */
    static void signOutQuietly() {
        AccountApiClient.Session session = AccountSession.get();
        String remembered = PREFS.get(REMEMBER_KEY, "");
        PREFS.remove(REMEMBER_KEY);
        AccountSession.clear();
        signedIn = null;
        avatarChanged();
        Thread t = new Thread(() -> {
            try {
                if (session != null) API.logout(session.token());
                if (!remembered.isBlank()) API.deleteRememberToken(remembered);
            } catch (Exception ignored) {
            }
        }, "sign-out");
        t.setDaemon(true);
        t.start();
    }

    private static Profile toProfile(AccountApiClient.Profile ap, java.awt.image.BufferedImage avatar) {
        Profile p = new Profile();
        p.name = ap.profileName();
        p.username = ap.username();
        p.email = ap.email();
        p.elo = AccountApiClient.displayRating(ap.rating());
        p.wins = ap.wins();
        p.losses = ap.losses();
        p.draws = ap.draws();
        p.memberSince = monthYear(ap.createdAt());
        p.avatar = avatar;
        return p;
    }

    private static String monthYear(String isoTimestamp) {
        try {
            java.time.OffsetDateTime t = java.time.OffsetDateTime.parse(isoTimestamp);
            return t.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + t.getYear();
        } catch (Exception e) {
            try {
                java.time.Instant i = java.time.Instant.parse(isoTimestamp);
                LocalDate d = i.atZone(java.time.ZoneId.systemDefault()).toLocalDate();
                return d.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + d.getYear();
            } catch (Exception ignored) {
                return "\u2014";
            }
        }
    }

    private static java.awt.image.BufferedImage fetchAvatar(String token) {
        try {
            byte[] png = API.getAvatar(token);
            return png == null ? null : javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(png));
        } catch (Exception e) {
            return null;
        }
    }

    // Called on the EDT once a session is established.
    private static void adoptSession(AccountApiClient.Session session, boolean remember,
            java.awt.image.BufferedImage avatar) {
        AccountSession.set(session);
        if (remember && session.rememberToken() != null && !session.rememberToken().isBlank()) {
            PREFS.put(REMEMBER_KEY, session.rememberToken());
        }
        signedIn = toProfile(session.profile(), avatar);
        avatarChanged();
        CloudSave.signedIn();      // bring achievements from the account, save this computer's
        Sanctions.signedIn();      // any mute or ban: in force, and said once
        FriendsUi.signedIn();      // show as online to friends, hear their challenges
        CountryFlags.syncOnSignIn(); // your country with your account, for your flag online
    }

    /**
     * App startup: if "remember me" was ticked last time, sign back in
     * quietly in the background (and load the profile picture so the menu's
     * account button shows it).
     */
    static void restoreSessionAsync() {
        String token = PREFS.get(REMEMBER_KEY, "");
        if (token.isBlank() || AccountSession.isSignedIn()) return;
        Thread t = new Thread(() -> {
            try {
                AccountApiClient.Session session = API.remember(token);
                java.awt.image.BufferedImage avatar = fetchAvatar(session.token());
                SwingUtilities.invokeLater(() -> {
                    if (session.rememberToken() == null || session.rememberToken().isBlank()) {
                        adoptSession(new AccountApiClient.Session(session.token(), session.expiresAt(),
                                session.profile(), token), true, avatar);
                    } else {
                        adoptSession(session, true, avatar);
                    }
                });
            } catch (AccountApiClient.ApiException e) {
                if (e.getStatusCode() == 401 || e.getStatusCode() == 403) PREFS.remove(REMEMBER_KEY);
            } catch (Exception ignored) {
                // server offline -- try again next launch
            }
        }, "account-restore");
        t.setDaemon(true);
        t.start();
    }

    // Short button text for a failed request (the full message goes in the note line).
    private static String shortError(Throwable t) {
        if (t instanceof AccountApiClient.ApiException api) {
            switch (api.getStatusCode()) {
                case 401: return "WRONG LOGIN OR PASSWORD";
                case 403: return "ACCOUNT BLOCKED";
                case 409: return "ALREADY TAKEN";
                case 429: return "TOO MANY TRIES";
                case 413: return "PICTURE TOO BIG";
                default: return "CHECK YOUR DETAILS";
            }
        }
        String m = t.getMessage() == null ? "" : t.getMessage().toLowerCase(Locale.ROOT);
        if (m.contains("offline")) return "SERVER OFFLINE";
        if (m.contains("timed out") || m.contains("timeout")) return "TIMED OUT";
        return "SOMETHING WENT WRONG";
    }

    private static String fullError(Throwable t) {
        return Friendly.of(t);                       // never Java's own words ("HTTP connect timed out")
    }

    // =====================================================================
    // Popup
    // =====================================================================
    private JDialog dialog;
    private Card card;
    private JComponent page;

    /** From the main screen: the win-rate bar counts up as the popup opens. */
    static void show(Window owner) {
        show(owner, true);
    }

    /** {@code countUp} false (e.g. from Settings): the win-rate bar shows full straight away. */
    static void show(Window owner, boolean countUp) {
        if (!accountsAvailable()) {
            // no account server yet: say so, instead of a log-in form that can't connect
            MainMenu menu = owner instanceof MainMenu ? (MainMenu) owner : null;
            if (menu == null) {
                for (Frame f : Frame.getFrames()) if (f instanceof MainMenu && f.isShowing()) menu = (MainMenu) f;
            }
            if (menu != null) {
                menu.showUnderDevelopmentDialog("Accounts", "Accounts are on their way in a future update. "
                        + "Until then you play online as <b>" + AppSettings.guestName() + "</b>.");
            }
            return;
        }
        AccountPopup p = new AccountPopup();
        p.introAnimation = countUp;
        p.open(owner);
    }

    private boolean introAnimation = true, winRatePlayed;
    private WinRateBar lastWinRateBar;

    /**
     * Whether this copy has accounts at all: true when this build has Firebase settings (firebase.properties)
     * (or while building the app, where the TEST login stands in for one). A released copy
     * with no server lets everyone straight in as a guest.
     */
    static boolean accountsAvailable() {
        return !talksToThisComputer() || developerToolsShown();
    }

    private static boolean talksToThisComputer() {
        String server = API.baseUrl();
        return server.startsWith("http://127.0.0.1") || server.startsWith("http://localhost");
    }

    /** Started from the project folder (VS Code, mvn exec) rather than from the installed app's .jar. */
    private static boolean runningFromSource() {
        try {
            java.security.CodeSource src = AccountPopup.class.getProtectionDomain().getCodeSource();
            return src != null && !src.getLocation().getPath().toLowerCase().endsWith(".jar");
        } catch (Exception e) {
            return false;
        }
    }

    /** One option tile in the review-depth window: logo, tag, name and a line of copy. */
    private static final class DepthTile extends JComponent {
        private final String name, tag, copy;
        private final Review.MoveClass logoClass;
        private final boolean recommended;
        private final Fader hover = new Fader(this);

        DepthTile(String name, String tag, Review.MoveClass logoClass, String copy,
                  boolean recommended, Runnable action) {
            this.name = name;
            this.tag = tag;
            this.copy = copy;
            this.logoClass = logoClass;
            this.recommended = recommended;
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover.set(true); }
                @Override public void mouseExited(MouseEvent e) { hover.set(false); }
                @Override public void mouseClicked(MouseEvent e) {
                    SoundManager.playExtraSound("tap.wav");
                    action.run();
                }
            });
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            int w = getWidth(), h = getHeight();
            float t = hover.value();
            int arc = s(30);
            int lift = Math.round(t * s(3));
            g.setColor(UiTheme.c(25, 18, 10, Math.round(14 + 18 * t)));
            g.fillRoundRect(s(2), s(6), w - s(4), h - s(8), arc, arc);
            g.setColor(blend(recommended ? HOVER_BG : UiTheme.c(Color.WHITE), CREAM, t));
            g.fillRoundRect(0, s(2) - lift, w - 1, h - s(8), arc, arc);
            g.setColor(blend(CARD_BORDER, GOLD, Math.max(t, recommended ? 0.45f : 0f)));
            g.setStroke(new BasicStroke(sf(1.4f) + sf(1f) * t));
            g.drawRoundRect(0, s(2) - lift, w - 1, h - s(8), arc, arc);

            int y0 = s(2) - lift;
            int pad = s(28);
            int logo = s(64);
            Image img = AnalysisTheme.logo(logoClass, logo);

            // tag pill centred on top, then the logo, name and copy centred under it
            g.setFont(UiFonts.subtext(sf(15f)).deriveFont(Font.BOLD));
            FontMetrics fm = g.getFontMetrics();
            int pw = fm.stringWidth(tag) + s(24), ph = s(32);
            int px = (w - pw) / 2, py = y0 + pad;
            int top = py + ph + s(12) - pad;      // everything below sits this much lower
            if (img != null) g.drawImage(img, (w - logo) / 2, top + pad, logo, logo, null);
            g.setColor(recommended ? GOLD : GREY);
            g.fillRoundRect(px, py, pw, ph, ph, ph);
            g.setColor(recommended ? Color.WHITE : TEXT_MUTED);
            g.drawString(tag, px + s(12), py + (ph + fm.getAscent() - fm.getDescent()) / 2);

            g.setFont(MainMenu.variantDisplayFont(sf(34f)));
            g.setColor(TEXT_DARK);
            g.drawString(name, (w - g.getFontMetrics().stringWidth(name)) / 2, top + pad + logo + s(52));

            g.setFont(UiFonts.subtext(sf(19f)));
            g.setColor(TEXT_MUTED);
            FontMetrics cm = g.getFontMetrics();
            int y = top + pad + logo + s(88);
            StringBuilder line = new StringBuilder();
            for (String word : copy.split(" ")) {
                String next = line.length() == 0 ? word : line + " " + word;
                if (cm.stringWidth(next) > w - 2 * pad && line.length() > 0) {
                    g.drawString(line.toString(), (w - cm.stringWidth(line.toString())) / 2, y);
                    y += cm.getHeight();
                    line = new StringBuilder(word);
                } else {
                    line = new StringBuilder(next);
                }
            }
            if (line.length() > 0) g.drawString(line.toString(), (w - cm.stringWidth(line.toString())) / 2, y);
            g.dispose();
        }
    }

    /**
     * Gate for things that need an account (Play Online). Signed in: runs
     * {@code onSignedIn} straight away. Signed out: asks the player to log
     * in first -- LOG IN opens the account popup on its sign-in page, and if
     * they come out of it signed in, {@code onSignedIn} runs then.
     */
    /** Off: nothing in the game needs an account. */
    private static final boolean SIGN_IN_REQUIRED = false;

    static void requireSignIn(Window owner, Runnable onSignedIn) {
        requireSignIn(owner, "LOG IN TO PLAY ONLINE",
                "Online games are played from your account, so your rating and "
                + "stats are saved after every match.", onSignedIn);
    }

    /** The same "log in first" popup, with its own title and explanation. */
    static void requireSignIn(Window owner, String title, String message, Runnable onSignedIn) {
        // Accounts are optional: guests can do everything (they just aren't rated), so this
        // never stops anyone. The popup below is kept for a future "accounts only" feature.
        if (AccountSession.isSignedIn() || talksToThisComputer() || !SIGN_IN_REQUIRED) {
            if (onSignedIn != null) onSignedIn.run();
            return;
        }
        // no tap here: the button that opened this already played one
        BigPopup.InDialog d = AcctKit.dialog(owner, "Log in", true);
        JPanel body = AcctKit.column(AcctKit.s(58), AcctKit.s(30));
        body.add(AcctKit.heading(AcctKit.sentence(title), 32));
        body.add(AcctKit.gapV(6));
        body.add(AcctKit.sub(message, 390));
        body.add(AcctKit.gapV(24));
        final boolean[] wantsLogin = {false};
        AcctKit.KButton later = new AcctKit.KButton("Not now", AcctKit.Look.SECONDARY);
        later.addActionListener(e -> {
            SoundManager.playExtraSound(SoundManager.BACK);
            d.dispose();
        });
        AcctKit.KButton login = new AcctKit.KButton("Log in", AcctKit.Look.PRIMARY);
        login.addActionListener(e -> {
            wantsLogin[0] = true;
            d.dispose();
        });
        body.add(AcctKit.row(AcctKit.pair(later, login), AcctKit.s(52)));
        AcctKit.Cover cover = new AcctKit.Cover("Log in", AcctKit.BANNER_GOLD, COVER);
        cover.addRight(AcctKit.Ico.X, "Close", d::dispose);
        AcctKit.Ico icon = title.toLowerCase(Locale.ROOT).contains("achievement") ? AcctKit.Ico.TROPHY : AcctKit.Ico.USER;
        d.setContentPane(new AcctKit.Shell(AcctKit.s(460), cover, body,
                new AcctKit.Badge(icon, AcctKit.GOLD_DEEP), AcctKit.s(20), AcctKit.s(48)));
        AcctKit.escCloses(d);
        d.getRootPane().setDefaultButton(login);
        AcctKit.fit(d);
        d.setLocationRelativeTo(owner);
        d.setVisible(true);          // modal: returns once closed

        if (!wantsLogin[0]) return;
        show(owner);                 // sign-in page (modal)
        if (AccountSession.isSignedIn() && onSignedIn != null) onSignedIn.run();
    }

    private void open(Window owner) {
        SoundManager.playExtraSound("tap.wav");
        dialog = AcctKit.dialog(owner, "Account", true);
        ((BigPopup.InDialog) dialog).riseIn = true;           // fades in rising a little, in step with the blur
        card = new Card();
        card.setLayout(new BorderLayout());
        if (AccountSession.isSignedIn() && signedIn == null) {
            signedIn = toProfile(AccountSession.get().profile(), null);
        }
        if (!AccountSession.isSignedIn()) signedIn = null;
        setPage(signedIn == null ? keptSignInPage() : profilePage());
        // Create account made ahead, while nothing's happening, so switching to it is instant
        if (signedIn == null) AcctKit.later(900, () -> { if (keptCreate == null && page != null) keptCreate = createPage(); });
        if (signedIn != null) refreshProfileAsync();

        AcctKit.escCloses(dialog);
        dialog.setContentPane(card);
        AcctKit.fit(dialog);
        dialog.setLocationRelativeTo(owner);
        Runnable removeDim = dimBehind(owner);
        dialog.setVisible(true);
        removeDim.run();
    }

    private void applyRoundShape() {
        AcctKit.fit(dialog);
    }

    // Pulls fresh stats/Elo from the server and redraws the profile page.
    private void refreshProfileAsync() {
        AccountApiClient.Session session = AccountSession.get();
        if (session == null) return;
        new SwingWorker<AccountApiClient.Profile, Void>() {
            @Override
            protected AccountApiClient.Profile doInBackground() throws Exception {
                return API.getProfile(session.token());
            }

            @Override
            protected void done() {
                try {
                    AccountApiClient.Profile fresh = get();
                    AccountSession.updateProfile(fresh);
                    if (signedIn != null && onProfilePage && dialog != null && dialog.isShowing()) {
                        signedIn = toProfile(fresh, signedIn.avatar);
                        setPage(profilePage());
                    }
                } catch (Exception ignored) {
                    // keep showing what we have
                }
            }
        }.execute();
    }

    private boolean onProfilePage;
    /** What shows under your name: 0 = @username, 1 = email partly hidden, 2 = full email. */
    private int handleMode;

    private static String handleText(Profile me, int mode) {
        if (mode == 0 || me.email == null || me.email.isBlank()) return "@" + me.username;
        return mode == 1 ? maskEmail(me.email) : me.email;
    }

    /** "chandana02@gmail.com" -> "ch*******2@gmail.com": the first two and the last letter before the @. */
    static String maskEmail(String email) {
        int at = email.indexOf('@');
        if (at < 0) return email;
        String local = email.substring(0, at), domain = email.substring(at);
        int n = local.length();
        if (n <= 3) return local.charAt(0) + "*".repeat(Math.max(1, n - 1)) + domain;
        return local.substring(0, 2) + "*".repeat(n - 3) + local.charAt(n - 1) + domain;
    }

    /** Your banner colour (from your picture or your letter), or gold while signed out. */
    private static Color myBanner() {
        return signedIn == null ? AcctKit.BANNER_GOLD : AcctKit.bannerColor(signedIn.avatar, signedIn.name);
    }

    /** For panels outside this popup (the new-name prompt): the signed-in player's banner colour. */
    static Color myBannerColor() {
        return myBanner();
    }

    /** A page's banner: its title, the close X, and a back arrow and a refresh button where asked. */
    /** The banner colour your pages showed last (a change to it blends over). */
    private static Color lastMyBanner;

    private AcctKit.Cover cover(String title, Color base, boolean tall, Runnable back, Runnable refresh) {
        AcctKit.Cover c = new AcctKit.Cover(title, base, tall ? COVER_TALL : COVER);
        if (signedIn != null && base.equals(myBanner())) {
            if (lastMyBanner != null && !lastMyBanner.equals(base)) c.blendFrom(lastMyBanner);
            lastMyBanner = base;
        }
        c.addRight(AcctKit.Ico.X, "Close", () -> dialog.dispose());
        if (refresh != null) c.addRight(AcctKit.Ico.REFRESH, "Refresh", refresh);
        if (back != null) c.addBack(back);
        if (developerToolsShown()) addDevTools(c);
        return c;
    }

    /**
     * TEST (signs straight into an offline test account, no server needed) and DEV
     * (developer mode on/off -- green while on: unlocks unfinished modes and their
     * achievements). Tools for building the app only.
     */
    private void addDevTools(AcctKit.Cover c) {
        if (!AccountSession.isSignedIn()) {
            AcctKit.GlassPill test = new AcctKit.GlassPill("TEST", false);
            test.setToolTipText("Log in to a test account");
            test.addActionListener(e -> {
                SoundManager.playExtraSound("tap.wav");
                AccountApiClient.Profile p = new AccountApiClient.Profile(
                        "test-account", "tester", "test@scaccomatto.dev", "Test Player",
                        (int) AccountApiClient.START_RATING, 0, 0, 0, java.time.Instant.now().toString());
                adoptSession(new AccountApiClient.Session("test-token", "", p, null), false, null);
                setPage(profilePage());
            });
            c.addLeft(test);
        }
        AcctKit.GlassPill dev = new AcctKit.GlassPill("DEV", AppSettings.devMode());
        dev.setToolTipText(AppSettings.devMode() ? "Developer mode is on" : "Developer mode is off");
        dev.addActionListener(e -> {
            SoundManager.playExtraSound("tap.wav");
            boolean on = !AppSettings.devMode();
            AppSettings.setDevMode(on);
            dev.setOn(on);
            dev.setToolTipText(on ? "Developer mode is on" : "Developer mode is off");
        });
        c.addLeft(dev);
    }

    /** A page: the banner, the body under it, and a badge across the banner's edge. */
    private JComponent shell(AcctKit.Cover cover, JPanel body, AcctKit.Ico badge) {
        return new AcctKit.Shell(W, cover, body, badge == null ? null : new AcctKit.Badge(badge, AcctKit.GOLD_DEEP),
                AcctKit.s(20), AcctKit.s(48));
    }

    /** A page with a picture across the (tall) banner's edge. */
    private JComponent shell(AcctKit.Cover cover, JPanel body, AcctKit.Pic pic) {
        return new AcctKit.Shell(W, cover, body, pic, AcctKit.s(32), AcctKit.s(66));
    }

    /** Whether {@code c} is on the page showing now (a late answer for an old page is dropped). */
    private boolean isCurrent(Component c) {
        return page != null && c != null && (c == page || SwingUtilities.isDescendingFrom(c, page));
    }

    /**
     * The TEST login and DEV switch: for development only. Shown when started from the project
     * folder with no real server set, or with -Dscaccomatto.dev=true -- never in the installed app.
     */
    static boolean developerToolsShown() {
        if (Boolean.getBoolean("scaccomatto.dev") || "1".equals(System.getenv("SCACCOMATTO_DEV"))) return true;
        return runningFromSource() && talksToThisComputer();
    }


    /** The refresh button: fetches what this page shows again. */
    private void refreshPage() {
        if (page == null) return;
        if (Boolean.TRUE.equals(page.getClientProperty("friendsPage"))) setPage(friendsPage(null));
        else if (Boolean.TRUE.equals(page.getClientProperty("requestsPage"))) setPage(requestsPage(null));
        else if (Boolean.TRUE.equals(page.getClientProperty("bannedPage"))) setPage(bannedPage(null));
        else if (onProfilePage) refreshProfileAsync();
    }
    private void setPage(JComponent next) {
        JComponent prev = page;
        if (next.getClientProperty("kind") == null) {
            if (Boolean.TRUE.equals(next.getClientProperty("profilePage"))) next.putClientProperty("kind", "profile");
            else if (Boolean.TRUE.equals(next.getClientProperty("friendsPage"))) next.putClientProperty("kind", "friends");
            else if (Boolean.TRUE.equals(next.getClientProperty("requestsPage"))) next.putClientProperty("kind", "requests");
            else if (Boolean.TRUE.equals(next.getClientProperty("bannedPage"))) next.putClientProperty("kind", "blocked");
        }
        Object kindBefore = prev == null ? null : prev.getClientProperty("kind");
        boolean same = kindBefore != null && kindBefore.equals(next.getClientProperty("kind"));
        // a page coming in fresh slides (deeper / back) or fades (side by side); the same page
        // built again (fresh stats, a refresh) just swaps
        boolean animate = dialog != null && dialog.isShowing() && prev != null && prev != next && !same
                && card.getWidth() > 0 && !card.playing();
        // the old page's picture / badge is taken out of its picture and moved on its own (it
        // reaches across the banner and the rows: moving with them, it looked sliced)
        java.awt.image.BufferedImage oldOverlay = null;
        Rectangle oldOverlayAt = null;
        boolean sideBySide = tabIndex(kindBefore) >= 0 && tabIndex(next.getClientProperty("kind")) >= 0;   // (tabs: the badge flips instead)
        if (animate && !sideBySide && prev instanceof AcctKit.Shell && ((AcctKit.Shell) prev).overlay() != null
                && ((AcctKit.Shell) prev).overlay().isVisible()) {
            JComponent ov = ((AcctKit.Shell) prev).overlay();
            oldOverlayAt = SwingUtilities.convertRectangle(ov.getParent(), ov.getBounds(), card);
            oldOverlay = new java.awt.image.BufferedImage(Math.max(1, ov.getWidth()), Math.max(1, ov.getHeight()),
                    java.awt.image.BufferedImage.TYPE_INT_ARGB);
            Graphics2D og = oldOverlay.createGraphics();
            ov.printAll(og);
            og.dispose();
            ov.setVisible(false);
        }
        java.awt.image.BufferedImage before = animate ? snapshot(card) : null;
        Object kindNext = next.getClientProperty("kind");
        // Log in <-> Create account: its own transition (see Card.playAuth)
        // (the Friends / Requests / Blocked tabs switch the same way)
        // ...and every other page change too (the rows fold away and unfold in turn)
        int tabFrom = tabIndex(kindBefore), tabTo = tabIndex(kindNext);
        boolean tabbed = tabFrom >= 0 && tabTo >= 0 && tabFrom != tabTo && (tabFrom < 10) == (tabTo < 10);
        boolean auth = animate;
        java.util.List<Strip> stripsBefore = auth ? strips(prev) : null;
        if (auth && !tabbed && next instanceof AcctKit.Shell && ((AcctKit.Shell) next).overlay() != null) {
            ((AcctKit.Shell) next).overlay().setVisible(false);   // (it drops in once the page is there)
        }
        int oldH = card.getHeight();
        onProfilePage = Boolean.TRUE.equals(next.getClientProperty("profilePage"));
        page = next;
        if (animate && next instanceof AcctKit.Shell) next.putClientProperty("waitToDrop", Boolean.TRUE);
        card.removeAll();
        card.add(next, BorderLayout.CENTER);
        card.revalidate();
        card.repaint();
        if (dialog == null || !dialog.isShowing()) return;
        if (!animate) {
            AcctKit.fit(dialog);
            return;
        }
        // the new page laid out at its own height, pictured, then played in
        int newH = dialog.getRootPane().getPreferredSize().height;
        int w = card.getWidth();
        card.setSize(w, newH);
        card.validate();
        java.awt.image.BufferedImage after = snapshot(card);
        int dir = Integer.signum(depth(next) - depth(prev));
        java.util.List<Strip> stripsAfter = auth ? strips(next) : null;
        card.setSize(w, oldH);
        card.validate();
        if (auth && (stripsBefore.isEmpty() || stripsAfter.isEmpty())) auth = false;   // (no tabs found: the usual way)
        if (auth) {
            if (next instanceof AcctKit.Shell) next.putClientProperty("waitToDrop", null);
            if (tabbed && next instanceof AcctKit.Shell) ((AcctKit.Shell) next).reveal();
            int way = tabbed ? (tabTo > tabFrom ? 1 : -1) : (depth(next) < depth(prev) ? -1 : 1);
            card.oldOverlay = oldOverlay;
            card.oldOverlayAt = oldOverlayAt;
            card.playAuth(before, after, stripsBefore, stripsAfter, way, () -> {
                if (next instanceof AcctKit.Shell) ((AcctKit.Shell) next).reveal();   // its badge / picture drops in
            });
        } else card.play(before, after, dir, () -> {
            if (next instanceof AcctKit.Shell) {
                next.putClientProperty("waitToDrop", null);
                ((AcctKit.Shell) next).reveal();
            }
        });
        // the window's height follows smoothly
        if (Math.abs(newH - oldH) > AcctKit.s(4)) {
            Point centre = new Point(dialog.getX() + dialog.getWidth() / 2, dialog.getY() + dialog.getHeight() / 2);
            int dw = dialog.getWidth(), extra = dialog.getHeight() - oldH;
            AcctKit.Tween grow = new AcctKit.Tween((Runnable) null);
            final AcctKit.Tween[] g = {null};
            // (one move per frame; the outline is set again at the end -- its corners are drawn by the page)
            try { dialog.setShape(null); } catch (Exception ignored) { }
            g[0] = new AcctKit.Tween(() -> {
                int h = Math.round(oldH + (newH - oldH) * g[0].value()) + extra;
                dialog.setBounds(centre.x - dw / 2, centre.y - h / 2, dw, h);
            });
            if (auth) g[0].ease(AcctKit::easeOutBack);         // springs to its new height
            g[0].to(1f, auth ? 460 : AcctKit.SLOW, () -> AcctKit.fit(dialog));
        } else {
            AcctKit.later((auth ? 600 : AcctKit.SLOW) + 20, () -> AcctKit.fit(dialog));
        }
    }

    /** Pages that sit side by side on tabs, in tab order (sign-in pairs 0-1, friends 10-12); -1 = not one. */
    private static int tabIndex(Object kind) {
        if ("signin".equals(kind)) return 0;
        if ("create".equals(kind)) return 1;
        if ("friends".equals(kind)) return 10;
        if ("requests".equals(kind)) return 11;
        if ("blocked".equals(kind)) return 12;
        return -1;
    }

    /** One band of a page for the Log in / Create account transition. */
    private static final class Strip {
        static final int TOP = 0, HEAD = 1, TABS = 2, BODY = 3, BADGE = 4;
        final int kind;
        final Rectangle r;
        /** For a box both pages have ("email", "password"): matched up so it glides instead. */
        final String key;
        /** The live tabs (painted as they are, so their pill can stretch across). */
        final JComponent live;
        /** (a box both pages have) the height of its label row. */
        final int labelH;

        /** (the banner band) how tall the banner itself is; and the picture / badge over its edge. */
        int coverH;
        Rectangle overlay;
        boolean roundOverlay;

        Strip(int kind, Rectangle r, String key, JComponent live, int labelH) {
            this.kind = kind;
            this.r = r;
            this.key = key;
            this.live = live;
            this.labelH = labelH;
        }
    }

    /** A sign-in page cut into bands: the banner, the heading, the tabs, then each row below. */
    private java.util.List<Strip> strips(JComponent page) {
        java.util.List<Strip> out = new java.util.ArrayList<>();
        AcctKit.Segments tabs = find(page, AcctKit.Segments.class);
        AcctKit.Badge badge = find(page, AcctKit.Badge.class);
        Container column = tabs != null ? tabs.getParent()
                : page instanceof AcctKit.Shell && ((AcctKit.Shell) page).body instanceof Container
                ? (Container) ((AcctKit.Shell) page).body : null;
        if (column == null || column.getParent() == null) return out;
        Rectangle colR = SwingUtilities.convertRectangle(column.getParent(), column.getBounds(), card);
        out.add(new Strip(Strip.TOP, new Rectangle(0, 0, card.getWidth(), colR.y), null, null, 0));
        if (badge != null) out.add(new Strip(Strip.BADGE, SwingUtilities.convertRectangle(badge.getParent(), badge.getBounds(), card), null, null, 0));
        boolean pastTabs = tabs == null;              // (no tabs: every row of the column moves)
        int headTop = colR.y;
        for (Component c : column.getComponents()) {           // the heading starts at the first thing in the column
            if (c.isVisible() && c.getHeight() > 0 && !(c instanceof Box.Filler)) {
                headTop = SwingUtilities.convertRectangle(column, c.getBounds(), card).y;
                break;
            }
        }
        Strip topStrip = new Strip(Strip.TOP, new Rectangle(0, 0, card.getWidth(), headTop), null, null, 0);
        if (page instanceof AcctKit.Shell) {
            AcctKit.Shell sh = (AcctKit.Shell) page;
            topStrip.coverH = SwingUtilities.convertRectangle(sh, sh.cover.getBounds(), card).y + sh.cover.height;
            JComponent ov = sh.overlay();
            if (ov != null) {
                topStrip.overlay = SwingUtilities.convertRectangle(sh, ov.getBounds(), card);
                topStrip.roundOverlay = ov instanceof AcctKit.Pic;
            }
        }
        out.set(0, topStrip);
        for (Component c : column.getComponents()) {
            if (!c.isVisible() || c.getHeight() <= 0) continue;
            Rectangle r = SwingUtilities.convertRectangle(column, c.getBounds(), card);
            if (c == tabs) {
                out.add(new Strip(Strip.HEAD, new Rectangle(0, headTop, card.getWidth(), r.y - headTop), null, null, 0));
                out.add(new Strip(Strip.TABS, r, null, tabs, 0));
                pastTabs = true;
                continue;
            }
            if (!pastTabs) continue;
            if (c instanceof Box.Filler) continue;
            Field f = find((JComponent) c, Field.class);
            String key = null;
            int labelH = 0;
            if (f != null && SwingUtilities.getAncestorOfClass(JPanel.class, f) == c && ((JComponent) c).getComponentCount() >= 2) {
                key = f == signInEmail || f == createEmail ? "email" : f.secret ? "password" : null;
                labelH = f.getY();
            }
            out.add(new Strip(Strip.BODY, new Rectangle(0, r.y, card.getWidth(), r.height), key, null, labelH));
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static <T> T find(Component c, Class<T> type) {
        if (type.isInstance(c)) return (T) c;
        if (c instanceof Container) {
            for (Component k : ((Container) c).getComponents()) {
                T t = find(k, type);
                if (t != null) return t;
            }
        }
        return null;
    }

    // =====================================================================
    // Pages
    // =====================================================================
    private JComponent signInPage() {
        JPanel p = AcctKit.column(AcctKit.s(58), AcctKit.s(30));
        p.add(AcctKit.heading("Welcome back", 32));
        p.add(AcctKit.gapV(6));
        p.add(AcctKit.sub("Log in to play rated games and keep your stats.", 480));
        p.add(AcctKit.gapV(20));
        p.add(tabs(true));
        p.add(AcctKit.gapV(14));

        Field login = new Field("you@example.com or username", false).lead(AcctKit.Ico.MAIL);
        signInEmail = login;
        Field password = new Field("Password", true).lead(AcctKit.Ico.LOCK);
        FieldCheck.attach(login, null, t -> t.contains("@") ? emailNote(t)
                : t.toLowerCase(Locale.ROOT).replaceFirst("^@", "").matches(AccountApiClient.USERNAME_RULE)
                        ? null : "Type your email or your username");
        p.add(fieldBlock("Email or username", login));
        p.add(AcctKit.gapV(6));

        Btn forgot = new Btn("Forgot password?", Btn.LINK_STYLE);
        forgot.setPreferredSize(new Dimension(AcctKit.s(150), AcctKit.s(20)));
        forgot.addActionListener(e -> {
            if (forgot.isBusy() || forgot.isError()) return;
            if (!login.getText().contains("@")) {
                forgot.setError("TYPE YOUR EMAIL ABOVE");
                return;
            }
            String who = login.getText().trim();
            forgot.runTask("SENDING", () -> {
                API.sendPasswordReset(who);
                return new Object[0];
            }, result -> {
                forgot.note().setForeground(AcctKit.GREEN_TEXT);
                forgot.showNote("If there's an account for " + who + ", a link to pick a new password is on its way.");
            });
        });
        clearErrorOnEdit(forgot, login);
        p.add(fieldBlock("Password", password, forgot));
        p.add(forgot.note());
        p.add(AcctKit.gapV(8));

        Toggle remember = new Toggle("Remember me", true);
        remember.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(remember);
        p.add(AcctKit.gapV(18));

        Btn signIn = new Btn("Log in", Btn.GREEN_STYLE);
        Runnable submit = () -> {
            if (signIn.isBusy() || signIn.isError()) return;
            if (takeEmailFix(signIn, login)) return;
            if (login.getText().isBlank() || password.getPassword().length == 0) {
                signIn.setError("FILL IN BOTH FIELDS");
                return;
            }
            if (offerEmailFix(signIn, login)) return;
            String who = login.getText().trim();
            char[] pw = password.getPassword();
            boolean keep = remember.isOn();
            signIn.runTask("SIGNING IN", () -> {
                try {
                    AccountApiClient.Session session = API.login(who, pw, keep);
                    return new Object[] {session, fetchAvatar(session.token())};
                } catch (AccountApiClient.ApiException e) {
                    if (e.getStatusCode() == AccountApiClient.NEEDS_EMAIL_CONFIRMATION) return new Object[] {"confirm"};
                    if (e.getStatusCode() == AccountApiClient.NEEDS_PROFILE) return new Object[] {"profile"};
                    throw e;
                }
            }, result -> {
                if ("confirm".equals(result[0])) {
                    setPage(checkInboxPage());
                } else if ("profile".equals(result[0])) {
                    setPage(finishProfilePage(who, null));
                } else {
                    adoptSession((AccountApiClient.Session) result[0], keep,
                            (java.awt.image.BufferedImage) result[1]);
                    setPage(profilePage());
                }
            });
        };
        signIn.addActionListener(e -> submit.run());
        password.addActionListener(e -> submit.run());
        clearErrorOnEdit(signIn, login, password);
        p.add(full(signIn, AcctKit.s(52)));
        p.add(signIn.note());
        p.add(AcctKit.gapV(16));
        p.add(AcctKit.orDivider());
        p.add(AcctKit.gapV(16));

        Btn google = new Btn("Continue with Google", Btn.WHITE_STYLE).icon(AcctKit.Ico.GOOGLE);
        google.addActionListener(e -> {
            if (google.isBusy() || google.isError()) return;
            // Opens Google in the browser, then waits (up to 2 min) for the
            // server to report back.
            google.runTask("WAITING FOR GOOGLE", () -> {
                AccountApiClient.OAuthStart start = API.googleOAuthUrl();
                if (!Desktop.isDesktopSupported()
                        || !Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                    throw new java.io.IOException("Can't open a browser on this computer.");
                }
                Desktop.getDesktop().browse(java.net.URI.create(start.url()));
                long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.MINUTES.toNanos(2);
                while (System.nanoTime() < deadline) {
                    if (dialog == null || !dialog.isDisplayable()) throw new java.io.IOException("Cancelled.");
                    AccountApiClient.OAuthPending pending = API.oauthPending(start.state());
                    if ("session".equals(pending.status()) && pending.session() != null) {
                        AccountApiClient.Session session = pending.session();
                        return new Object[] {session, fetchAvatar(session.token())};
                    }
                    if ("needs_profile".equals(pending.status())) {
                        return new Object[] {start.state(), pending};
                    }
                    if ("error".equals(pending.status())) {
                        throw new java.io.IOException(pending.message() == null
                                ? "Google sign-in failed." : pending.message());
                    }
                    Thread.sleep(1000L);
                }
                throw new java.io.IOException("Google sign-in timed out. Try again.");
            }, result -> {
                if (result[0] instanceof AccountApiClient.Session session) {
                    adoptSession(session, true, (java.awt.image.BufferedImage) result[1]);
                    setPage(profilePage());
                } else {
                    setPage(googleUsernamePage((String) result[0],
                            (AccountApiClient.OAuthPending) result[1]));
                }
            });
        });
        p.add(full(google, AcctKit.s(52)));
        p.add(google.note());
        JComponent page = shell(cover("Account", AcctKit.BANNER_GOLD, false, null, null), p, AcctKit.Ico.USER);
        page.putClientProperty("kind", "signin");
        return page;
    }
    private String typoWarnedFor;

    /**
     * A likely typo in the email ("gmail.co")? The button turns red and asks
     * "DID YOU MEAN you@gmail.com?" -- still clickable. Returns true if it did.
     * Typing the same address again after editing it keeps it as typed.
     */
    private boolean offerEmailFix(Btn button, JTextField field) {
        String typed = field.getText().trim();
        String fixed = emailTypoFix(typed);
        if (fixed == null || typed.equalsIgnoreCase(typoWarnedFor)) return false;
        typoWarnedFor = typed;
        button.putClientProperty("emailFix", fixed);
        button.setConfirming("DID YOU MEAN " + fixed + "?", 600_000);
        // editing the address yourself drops the suggestion
        if (field.getClientProperty("emailFixListener") == null) {
            field.putClientProperty("emailFixListener", Boolean.TRUE);
            field.getDocument().addDocumentListener(new DocumentListener() {
                private void drop() {
                    if (Boolean.TRUE.equals(button.getClientProperty("applyingFix"))) return;
                    button.putClientProperty("emailFix", null);
                    button.clearConfirming();
                }
                @Override public void insertUpdate(DocumentEvent e) { drop(); }
                @Override public void removeUpdate(DocumentEvent e) { drop(); }
                @Override public void changedUpdate(DocumentEvent e) { drop(); }
            });
        }
        return true;
    }

    /** The red suggestion was clicked: put the fixed address in, button back to normal. */
    private boolean takeEmailFix(Btn button, JTextField field) {
        Object fixed = button.getClientProperty("emailFix");
        if (!(fixed instanceof String) || !button.isConfirming()) return false;
        SoundManager.playExtraSound("tap.wav");
        button.putClientProperty("applyingFix", Boolean.TRUE);
        field.setText((String) fixed);
        button.putClientProperty("applyingFix", null);
        button.putClientProperty("emailFix", null);
        button.clearConfirming();
        return true;
    }

    private static final java.util.Map<String, String> EMAIL_TYPOS = new java.util.HashMap<>();
    static {
        for (String t : new String[]{"gmail.co", "gmail.con", "gmail.cm", "gmail.om", "gmail.comm", "gmai.com",
                "gmial.com", "gmal.com", "gamil.com", "gnail.com", "gmaill.com", "gmail.c", "gmailcom"}) {
            EMAIL_TYPOS.put(t, "gmail.com");
        }
        for (String t : new String[]{"hotmail.co", "hotmail.con", "hotmal.com", "hotmial.com", "hotmai.com"}) {
            EMAIL_TYPOS.put(t, "hotmail.com");
        }
        for (String t : new String[]{"yahoo.con", "yahoo.cm", "yaho.com", "yahooo.com"}) EMAIL_TYPOS.put(t, "yahoo.com");
        for (String t : new String[]{"outlook.co", "outlook.con", "outlok.com", "outloo.com"}) EMAIL_TYPOS.put(t, "outlook.com");
        for (String t : new String[]{"icloud.co", "icloud.con", "iclod.com", "icoud.com"}) EMAIL_TYPOS.put(t, "icloud.com");
        for (String t : new String[]{"yandex.r", "yandex.ri", "yandx.ru"}) EMAIL_TYPOS.put(t, "yandex.ru");
        for (String t : new String[]{"mail.r", "mail.ri"}) EMAIL_TYPOS.put(t, "mail.ru");
    }

    /** The address with a common domain typo fixed (gmail.co -> gmail.com), or null if it looks fine. */
    static String emailTypoFix(String email) {
        int at = email == null ? -1 : email.lastIndexOf('@');
        if (at <= 0) return null;
        String domain = email.substring(at + 1).toLowerCase(Locale.ROOT);
        String fix = EMAIL_TYPOS.get(domain);
        return fix == null ? null : email.substring(0, at + 1) + fix;
    }

    // Switching between the Sign in and Create account tabs keeps what you've typed on each,
    // and the email you typed on one is filled in on the other.
    private JComponent keptSignIn, keptCreate;
    private Field signInEmail, createEmail;

    private JComponent keptSignInPage() {
        if (keptSignIn == null) keptSignIn = signInPage();
        copyEmail(createEmail, signInEmail);
        return keptSignIn;
    }

    private JComponent keptCreatePage() {
        if (keptCreate == null) keptCreate = createPage();
        copyEmail(signInEmail, createEmail);
        return keptCreate;
    }

    private static void copyEmail(Field from, Field to) {
        if (from == null || to == null) return;
        String typed = from.getText().trim();
        // only an email carries over (a username typed to sign in isn't one)
        if (typed.contains("@") && to.getText().trim().isEmpty()) to.setText(typed);
    }

    private JComponent createPage() {
        JPanel p = AcctKit.column(AcctKit.s(58), AcctKit.s(30));
        p.add(AcctKit.heading("Create your account", 32));
        p.add(AcctKit.gapV(6));
        p.add(AcctKit.sub("Free, and it keeps your rating, friends and achievements.", 480));
        p.add(AcctKit.gapV(18));
        p.add(tabs(false));
        p.add(AcctKit.gapV(12));

        Field name = new Field("What should we call you?", false);
        Field username = new Field("4-12 letters or numbers", false, "@");
        usernameOnly(username);
        Field email = new Field("you@example.com", false).lead(AcctKit.Ico.MAIL);
        createEmail = email;
        Field password = new Field("At least 10 characters", true).lead(AcctKit.Ico.LOCK);
        checkNameBox(name);
        checkUsernameBox(username);
        FieldCheck.attach(email, null, AccountPopup::emailNote);
        FieldCheck.attach(password, null, t -> t.length() < 10 ? "At least 10 characters" : null);
        JLabel userHint = new JLabel("4\u201312 letters");
        userHint.setFont(AcctKit.ui(13, 500));
        userHint.setForeground(AcctKit.FAINT);
        JPanel two = AcctKit.pair(fieldBlock("Name", name), fieldBlock("Username", username, userHint));
        p.add(AcctKit.row(two));
        p.add(AcctKit.gapV(4));
        p.add(fieldBlock("Email", email));
        p.add(AcctKit.gapV(4));
        p.add(fieldBlock("Password", password));
        StrengthBar strength = new StrengthBar(password);
        p.add(AcctKit.row(strength, AcctKit.s(22)));
        p.add(AcctKit.gapV(8));
        JLabel terms = new JLabel("<html><div style='width:" + Math.round((CONTENT_W - AcctKit.s(20)) * 0.75f) + "px'>By creating an account you confirm you're 13 or older"
                + " and agree to the Terms and Privacy Policy (Settings > About).</div></html>");
        terms.setFont(AcctKit.ui(13, 400));
        terms.setForeground(AcctKit.MUTED);
        terms.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(terms);
        p.add(AcctKit.gapV(14));

        Btn create = new Btn("Create account", Btn.GREEN_STYLE);
        Runnable submit = () -> {
            if (create.isBusy() || create.isError()) return;
            if (takeEmailFix(create, email)) return;
            String problem = null;
            if (name.getText().isBlank() || username.getText().isBlank()
                    || email.getText().isBlank() || password.getPassword().length == 0) {
                problem = "FILL IN ALL FIELDS";
            } else if (!validUsername(username.getText().trim())) {
                problem = usernameError(username.getText());
            } else if (FieldCheck.problemNow(username) != null) {
                problem = "USERNAME NOT ALLOWED";
            } else if (!email.getText().contains("@") || !email.getText().contains(".")) {
                problem = "INVALID EMAIL";
            } else if (name.getText().trim().length() < 2) {
                problem = "NAME TOO SHORT";
            } else if (FieldCheck.problemNow(name) != null) {
                problem = "NAME NOT ALLOWED";
            } else if (password.getPassword().length < 10) {
                problem = "PASSWORD TOO SHORT";
            }
            if (problem != null) {
                create.setError(problem);
                return;
            }
            String n = name.getText().trim();
            String u = username.getText().trim();
            String em = email.getText().trim();
            // "gmail.co", "gmial.com"...: fix it once and ask them to check (typing the same
            // address again keeps it, for the rare person whose address really is like that)
            if (offerEmailFix(create, email)) return;
            char[] pw = password.getPassword();
            create.runTask(AccountApiClient.usesEmailCodes() ? "SENDING CODE" : "SENDING LINK", () -> {
                API.startSignup(n, u, em, pw);
                return new Object[0];
            }, result -> setPage(checkInboxPage()));
        };
        create.addActionListener(e -> submit.run());
        password.addActionListener(e -> submit.run());
        clearErrorOnEdit(create, name, username, email, password);
        p.add(full(create, AcctKit.s(52)));
        p.add(create.note());
        p.add(AcctKit.gapV(12));
        JLabel after = new JLabel(AccountApiClient.usesEmailCodes()
                ? "We'll email you a 6-digit code to confirm it's you."
                : "We'll email you a link to confirm it's you.", SwingConstants.CENTER);
        after.setFont(AcctKit.ui(13, 400));
        after.setForeground(AcctKit.MUTED);
        p.add(AcctKit.row(centred(after)));
        JComponent page = shell(cover("Account", AcctKit.BANNER_GOLD, false, null, null), p, AcctKit.Ico.USER_PLUS);
        page.putClientProperty("kind", "create");
        return page;
    }

    /** {@code c} centred across the column. */
    private static JComponent centred(JComponent c) {
        JPanel w = AcctKit.clear(new FlowLayout(FlowLayout.CENTER, 0, 0));
        w.add(c);
        return w;
    }

    /**
     * Under the password box: four bars that fill as the password gets stronger (longer,
     * with numbers, capitals and symbols), and a word for how good it is.
     */
    private static final class StrengthBar extends JComponent {
        private final Field field;
        /** Each bar's fill (0..1): they fill one after another left to right, and drain right to left. */
        private final AcctKit.Tween[] bars = new AcctKit.Tween[4];
        /** The colour shifting from one level's to the next. */
        private final AcctKit.Tween shade = new AcctKit.Tween(this);
        private Color shadeFrom = AcctKit.RED, shadeTo = AcctKit.RED;
        /** The word rolling: the old one goes up and out, the new one comes up from below. */
        private final AcctKit.Tween roll = new AcctKit.Tween(this);
        private String word = "", oldWord = "";
        private Color wordInk = AcctKit.RED, oldInk = AcctKit.RED;
        /** "Strong": the last bar gives a little pulse. */
        private final AcctKit.Tween pulse = new AcctKit.Tween(this).ease(p -> p);
        private int score;

        StrengthBar(Field field) {
            this.field = field;
            for (int i = 0; i < 4; i++) bars[i] = new AcctKit.Tween(this).ease(AcctKit::easeOutBack);
            shade.set(1f);
            roll.set(1f);
            pulse.set(1f);
            Runnable update = () -> {
                char[] pw = field.getPassword();
                int sc = score(pw);
                int len = pw.length;
                java.util.Arrays.fill(pw, '\0');
                setScore(sc, len);
            };
            field.getDocument().addDocumentListener(new DocumentListener() {
                @Override public void insertUpdate(DocumentEvent e) { update.run(); }
                @Override public void removeUpdate(DocumentEvent e) { update.run(); }
                @Override public void changedUpdate(DocumentEvent e) { update.run(); }
            });
        }

        private static Color color(int sc) { return sc <= 1 ? AcctKit.RED : sc == 2 ? AcctKit.GOLD : AcctKit.GREEN; }

        private void setScore(int sc, int len) {
            String w = sc == 0 ? "" : sc == 1 ? (len >= 10 ? "Weak password" : "Too short")
                    : sc == 2 ? "Okay password" : sc == 3 ? "Good password" : "Strong password";
            Color ink = sc <= 1 ? AcctKit.RED : sc == 2 ? AcctKit.GOLD_DEEP : AcctKit.GREEN_TEXT;
            if (sc != score) {
                boolean up = sc > score;
                for (int i = 0; i < 4; i++) {
                    int k = i;
                    float target = i < sc ? 1f : 0f;
                    // filling: left bar first; draining: right bar first
                    int order = up ? Math.max(0, i - score) : Math.max(0, (score - 1) - i);
                    AcctKit.later(Math.max(1, order * 45), () -> bars[k].to(target, up ? 340 : 200));
                }
                if (sc > 0) {
                    shadeFrom = currentShade();
                    shadeTo = color(sc);
                    shade.set(0f);
                    shade.to(1f, AcctKit.SLOW);
                }
                if (sc == 4) AcctKit.later(4 * 45 + 200, () -> { pulse.set(0f); pulse.to(1f, 520); });
                score = sc;
            }
            if (!w.equals(word)) {
                oldWord = word;
                oldInk = wordInk;
                word = w;
                wordInk = ink;
                roll.set(0f);
                roll.to(1f, 240);
            }
        }

        private Color currentShade() { return AcctKit.mix(shadeFrom, shadeTo, Math.max(0f, Math.min(1f, shade.value()))); }

        static int score(char[] pw) {
            if (pw.length == 0) return 0;
            if (pw.length < 10) return 1;
            int s = 1;
            boolean digit = false, upper = false, lower = false, other = false;
            for (char c : pw) {
                if (Character.isDigit(c)) digit = true;
                else if (Character.isUpperCase(c)) upper = true;
                else if (Character.isLowerCase(c)) lower = true;
                else other = true;
            }
            if (digit) s++;
            if (upper && lower) s++;
            if (other || pw.length >= 14) s++;
            return Math.min(4, s);
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = AcctKit.quality(g0);
            g.setFont(AcctKit.ui(13, 500));
            FontMetrics fm = g.getFontMetrics();
            int textW = fm.stringWidth("Strong password") + AcctKit.s(14);
            int barW = getWidth() - textW, segW = (barW - AcctKit.s(5) * 3) / 4, h = AcctKit.s(5);
            int y = (getHeight() - h) / 2;
            Color c = currentShade();
            boolean any = false;
            for (int i = 0; i < 4; i++) if (bars[i].value() > 0.001f || bars[i].running()) any = true;
            if (!any && word.isEmpty() && roll.value() >= 1f) { g.dispose(); return; }
            float pv = pulse.value();
            float bump = pv < 1f ? (float) Math.sin(pv * Math.PI) : 0f;
            for (int i = 0; i < 4; i++) {
                float sx = i * (segW + AcctKit.s(5));
                g.setColor(AcctKit.LINE);
                g.fill(new RoundRectangle2D.Float(sx, y, segW, h, h, h));
                float part = Math.max(0f, Math.min(1.08f, bars[i].value()));
                if (part > 0.01f) {
                    float hh = h * (1f + (i == 3 ? 0.9f * bump : 0f));
                    float wv = Math.min(segW * 1.04f, Math.max(h, segW * part));
                    g.setColor(i == 3 && bump > 0f ? AcctKit.mix(c, Color.WHITE, 0.25f * bump) : c);
                    g.fill(new RoundRectangle2D.Float(sx, y - (hh - h) / 2f, wv, hh, hh, hh));
                }
            }
            float r = roll.value();
            float base = getHeight() / 2f + (fm.getAscent() - fm.getDescent()) / 2f;
            Graphics2D gt = (Graphics2D) g.create();
            gt.clip(new Rectangle(barW, 0, getWidth() - barW, getHeight()));
            if (r < 1f && !oldWord.isEmpty()) {
                gt.setColor(new Color(oldInk.getRed(), oldInk.getGreen(), oldInk.getBlue(), Math.round(255 * (1f - r))));
                gt.drawString(oldWord, getWidth() - fm.stringWidth(oldWord), base - r * getHeight() * 0.7f);
            }
            if (!word.isEmpty()) {
                gt.setColor(new Color(wordInk.getRed(), wordInk.getGreen(), wordInk.getBlue(), Math.round(255 * Math.min(1f, r))));
                gt.drawString(word, getWidth() - fm.stringWidth(word), base + (1f - r) * getHeight() * 0.7f);
            }
            gt.dispose();
            g.dispose();
        }
    }
    /**
     * "Check your inbox": the account only comes to life once the link in the email is
     * clicked. Checks by itself every few seconds; a mistyped address can start again.
     */
    private JComponent checkInboxPage() {
        if (AccountApiClient.usesEmailCodes()) return enterCodePage();
        JPanel p = AcctKit.column(AcctKit.s(58), AcctKit.s(30));
        String email = AccountApiClient.unconfirmedEmail();
        p.add(AcctKit.heading("Check your inbox", 32));
        p.add(AcctKit.gapV(6));
        p.add(AcctKit.sub("We sent a link to", 480));
        p.add(AcctKit.gapV(10));
        p.add(AcctKit.row(emailChip(email)));
        p.add(AcctKit.gapV(18));
        p.add(new AcctKit.Callout(AcctKit.Callout.Kind.INFO, AcctKit.Ico.INFO,
                "Click it to confirm it's your address, then come back here. It can take a minute. "
                        + "If it isn't there, look in <b>Spam</b> and mark it \"Not spam\".", 470));
        p.add(AcctKit.gapV(20));

        Btn done = new Btn("I've confirmed it", Btn.GREEN_STYLE);
        final boolean[] checking = {false};
        // what to do with a check's answer (from the button or the timer)
        java.util.function.Consumer<Object[]> onChecked = result -> {
            if (!isCurrent(p)) return;
            if (result[0] instanceof AccountApiClient.Session session) {
                adoptSession(session, true, null);
                setPage(profilePage());
            } else if ("profile".equals(result[0])) {
                setPage(finishProfilePage(email, (String) result[1]));
            }
        };
        java.util.concurrent.Callable<Object[]> check = () -> {
            try {
                AccountApiClient.Session session = API.checkConfirmed();
                return new Object[] {session == null ? "waiting" : session};
            } catch (AccountApiClient.ApiException e) {
                if (e.getStatusCode() == AccountApiClient.NEEDS_PROFILE) return new Object[] {"profile", e.getMessage()};
                throw e;
            }
        };
        done.addActionListener(e -> {
            if (done.isBusy() || done.isError() || checking[0]) return;
            done.runTask("CHECKING", check, result -> {
                if ("waiting".equals(result[0])) done.setError("NOT CONFIRMED YET");
                else onChecked.accept(result);
            });
        });
        p.add(full(done, AcctKit.s(52)));
        p.add(done.note());
        p.add(AcctKit.gapV(14));

        Btn resend = new Btn("Resend email", Btn.LINK_STYLE).alignLeft();
        resend.addActionListener(e -> {
            if (resend.isBusy() || resend.isError()) return;
            resend.runTask("SENDING", () -> {
                API.resendConfirmation();
                return new Object[0];
            }, result -> {
                resend.note().setForeground(AcctKit.GREEN_TEXT);
                resend.showNote("Sent again.");
            });
        });
        Btn back = new Btn("Wrong email?", Btn.LINK_MUTED_STYLE);
        back.addActionListener(e -> {
            SoundManager.playExtraSound(SoundManager.BACK);
            Thread t = new Thread(API::cancelSignup, "cancel-signup");
            t.setDaemon(true);
            t.start();
            setPage(keptCreatePage());      // the form as you filled it in, to fix the email
        });
        p.add(linkRow(resend, back));
        p.add(resend.note());

        // look every 4 seconds while this page is showing
        Timer poll = new Timer(4000, null);
        poll.addActionListener(e -> {
            if (!isCurrent(p) || dialog == null || !dialog.isDisplayable()) {
                poll.stop();
                return;
            }
            if (checking[0] || done.isBusy()) return;
            checking[0] = true;
            new SwingWorker<Object[], Void>() {
                @Override protected Object[] doInBackground() throws Exception { return check.call(); }
                @Override protected void done() {
                    checking[0] = false;
                    try {
                        Object[] result = get();
                        if (!"waiting".equals(result[0])) {
                            poll.stop();
                            onChecked.accept(result);
                        }
                    } catch (Exception ignored) {
                        // offline for a moment: try again next tick
                    }
                }
            }.execute();
        });
        poll.start();
        return shell(cover("Account", AcctKit.BANNER_GOLD, false, null, null), p, AcctKit.Ico.MAIL);
    }

    /** The email address in a grey pill with a little envelope. */
    private static JComponent emailChip(String email) {
        JLabel l = new JLabel(email == null ? "your email" : email, AcctKit.Ico.MAIL.icon(AcctKit.s(16), AcctKit.MUTED, 2f),
                SwingConstants.LEFT) {
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = AcctKit.quality(g0);
                RoundRectangle2D r = new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1, getHeight() - 1, getHeight(), getHeight());
                g.setColor(AcctKit.HOVER);
                g.fill(r);
                g.setColor(AcctKit.LINE);
                g.draw(r);
                g.dispose();
                super.paintComponent(g0);
            }
        };
        l.setFont(AcctKit.ui(15, 600));
        l.setForeground(AcctKit.INK);
        l.setIconTextGap(AcctKit.s(8));
        l.setBorder(new EmptyBorder(AcctKit.s(8), AcctKit.s(14), AcctKit.s(8), AcctKit.s(16)));
        JPanel w = AcctKit.clear(new FlowLayout(FlowLayout.LEFT, 0, 0));
        w.add(l);
        return w;
    }

    /** Two text links on one line: one on the left, one on the right. */
    private static JComponent linkRow(JComponent left, JComponent right) {
        JPanel r = AcctKit.clear(new BorderLayout());
        left.setPreferredSize(new Dimension(Math.max(AcctKit.s(160), left.getPreferredSize().width), AcctKit.s(24)));
        right.setPreferredSize(new Dimension(Math.max(AcctKit.s(120), right.getPreferredSize().width), AcctKit.s(24)));
        r.add(left, BorderLayout.WEST);
        r.add(right, BorderLayout.EAST);
        return AcctKit.row(r, AcctKit.s(24));
    }
    /**
     * "Enter the code": the email brings a 6-digit number; typing it in confirms the address
     * and finishes the account. Only digits go in, and the 6th one sends it by itself.
     */
    private JComponent enterCodePage() {
        JPanel p = AcctKit.column(AcctKit.s(58), AcctKit.s(30));
        String email = AccountApiClient.unconfirmedEmail();
        p.add(AcctKit.heading("Enter the code", 32));
        p.add(AcctKit.gapV(6));
        p.add(AcctKit.sub("The 6 digits from the email we sent to <b style='color:#595959'>"
                + escape(email == null ? "your email" : maskEmail(email)) + "</b>. It works for 10 minutes. "
                + "Can't find it? Look in your spam folder.", 480));
        p.add(AcctKit.gapV(22));

        CodeField code = new CodeField();
        FieldCheck.attach(code, null, t -> t.length() < 6 ? "Enter all 6 digits" : null);
        AcctKit.ProblemNote codeNote = new AcctKit.ProblemNote();
        code.putClientProperty(FieldCheck.HINT_LABEL, codeNote);
        p.add(AcctKit.row(code));
        codeNote.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(codeNote);
        p.add(AcctKit.gapV(12));

        Btn done = new Btn("Verify", Btn.GREEN_STYLE);
        done.setEnabled(false);
        Runnable submit = () -> {
            if (done.isBusy() || done.isError()) return;
            String typed = code.getText().trim();
            if (typed.length() != 6) {
                done.setError("ENTER ALL 6 DIGITS");
                return;
            }
            done.runTask("CHECKING", () -> {
                try {
                    return new Object[] {API.confirmWithCode(typed)};
                } catch (AccountApiClient.ApiException e) {
                    if (e.getStatusCode() == AccountApiClient.NEEDS_PROFILE) return new Object[] {"profile", e.getMessage()};
                    throw e;
                }
            }, result -> {
                if (!isCurrent(p)) return;
                // the right code: a green wave across the boxes first
                code.celebrate(() -> {
                    if (!isCurrent(p)) return;
                    if (result[0] instanceof AccountApiClient.Session session) {
                        adoptSession(session, true, null);
                        setPage(profilePage());
                    } else if ("profile".equals(result[0])) {
                        setPage(finishProfilePage(email, (String) result[1]));
                    }
                });
            });
        };
        done.onError = code::shake;
        done.addActionListener(e -> submit.run());
        code.addActionListener(e -> submit.run());
        // the 6th digit sends it
        code.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            private void changed() {
                done.setEnabled(code.getText().length() == 6);
                if (code.getText().length() == 6) SwingUtilities.invokeLater(submit);
            }
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { changed(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { done.setEnabled(false); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { }
        });
        clearErrorOnEdit(done, code);
        p.add(full(done, AcctKit.s(52)));
        p.add(done.note());
        p.add(AcctKit.gapV(14));

        // a new code can be asked for after a minute (the countdown shows until then)
        Btn resend = new Btn("Resend code", Btn.LINK_STYLE).alignLeft();
        final long[] canResendAt = {System.currentTimeMillis() + 60_000L};
        Timer countdown = new Timer(250, null);
        Runnable tick = () -> {
            long left = canResendAt[0] - System.currentTimeMillis();
            if (left > 0) {
                long secs = (left + 999) / 1000;
                resend.setEnabled(false);
                resend.relabel(String.format("Resend in %d:%02d", secs / 60, secs % 60));
                resend.icon(AcctKit.Ico.CLOCK);
            } else {
                resend.setEnabled(true);
                resend.relabel("Resend code");
                resend.icon(null);
            }
        };
        countdown.addActionListener(e -> {
            if (!isCurrent(p) || dialog == null || !dialog.isDisplayable()) { countdown.stop(); return; }
            if (!resend.isBusy()) tick.run();
        });
        tick.run();
        countdown.start();
        resend.addActionListener(e -> {
            if (resend.isBusy() || resend.isError() || !resend.isEnabled()) return;
            resend.runTask("SENDING", () -> {
                API.resendConfirmation();
                return new Object[0];
            }, result -> {
                code.setText("");
                canResendAt[0] = System.currentTimeMillis() + 60_000L;
                tick.run();
                resend.note().setForeground(AcctKit.GREEN_TEXT);
                resend.showNote("A new code is on its way.");
            });
        });
        Btn back = new Btn("Wrong email?", Btn.LINK_MUTED_STYLE);
        back.addActionListener(e -> {
            SoundManager.playExtraSound(SoundManager.BACK);
            Thread t = new Thread(API::cancelSignup, "cancel-signup");
            t.setDaemon(true);
            t.start();
            setPage(keptCreatePage());      // the form as you filled it in, to fix the email
        });
        p.add(linkRow(resend, back));
        p.add(resend.note());
        SwingUtilities.invokeLater(code::requestFocusInWindow);
        return shell(cover("Account", AcctKit.BANNER_GOLD, false, null, null), p, AcctKit.Ico.LOCK);
    }

    /**
     * The code box drawn as six boxes, one digit each (a dash after the third). Only digits
     * go in, six at most; pasting "123 456" or "Code: 123456" keeps just the digits.
     */
    private static final class CodeField extends JTextField {
        private final AcctKit.Tween pop = new AcctKit.Tween(this).ease(AcctKit::easeOutBack);
        private final AcctKit.Tween shakeT = new AcctKit.Tween(this).ease(p -> p);
        private int popIndex = -1, lastLength;

        /** Right: a green wave runs across the boxes, then {@code then}. */
        private final AcctKit.Tween wave = new AcctKit.Tween(this).ease(p -> p);
        private boolean waving;

        void celebrate(Runnable then) {
            waving = true;
            wave.set(0f);
            wave.to(1f, 650, then);
        }

        /** A gentle shake: three quick moves side to side, settling. */
        void shake() {
            shakeT.set(0f);
            shakeT.to(1f, 420);
        }

        CodeField() {
            setOpaque(false);
            setBorder(new EmptyBorder(0, 0, 0, 0));
            setCaretColor(new Color(0, 0, 0, 0));
            setForeground(new Color(0, 0, 0, 0));
            setSelectionColor(new Color(0, 0, 0, 0));
            setCursor(Cursor.getPredefinedCursor(Cursor.TEXT_CURSOR));
            ((javax.swing.text.AbstractDocument) getDocument()).setDocumentFilter(new javax.swing.text.DocumentFilter() {
                private String digits(javax.swing.text.Document d, int len, String s) {
                    String in = s == null ? "" : s.replaceAll("\\D", "");
                    int room = 6 - (d.getLength() - len);
                    return in.length() > room ? in.substring(0, Math.max(0, room)) : in;
                }
                @Override public void insertString(FilterBypass fb, int off, String s, javax.swing.text.AttributeSet a)
                        throws javax.swing.text.BadLocationException {
                    super.insertString(fb, fb.getDocument().getLength(), digits(fb.getDocument(), 0, s), a);
                }
                @Override public void replace(FilterBypass fb, int off, int len, String s, javax.swing.text.AttributeSet a)
                        throws javax.swing.text.BadLocationException {
                    super.replace(fb, off, len, digits(fb.getDocument(), len, s), a);
                }
            });
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { repaint(); }
                @Override public void focusLost(FocusEvent e) { repaint(); }
            });
            // the caret blinking in the next empty box
            Timer blink = new Timer(530, e -> repaint());
            blink.start();
            addHierarchyListener(e -> { if (!isDisplayable()) blink.stop(); });
            setPreferredSize(new Dimension(AcctKit.s(6 * 56 + 5 * 10 + 20) + AcctKit.s(20), AcctKit.s(66) + AcctKit.s(6)));
            shakeT.set(1f);
            pop.set(1f);
            getDocument().addDocumentListener(new DocumentListener() {
                private void changed() {
                    int n = getDocument().getLength();
                    if (n > lastLength) {                    // a digit went in: it pops
                        popIndex = n - 1;
                        pop.set(0f);
                        pop.to(1f, AcctKit.MID);
                    }
                    lastLength = n;
                }
                @Override public void insertUpdate(DocumentEvent e) { changed(); }
                @Override public void removeUpdate(DocumentEvent e) { changed(); }
                @Override public void changedUpdate(DocumentEvent e) { }
            });
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = AcctKit.quality(g0);
            String t = getText();
            int bw = AcctKit.s(56), bh = AcctKit.s(66), gap = AcctKit.s(10), dash = AcctKit.s(20);
            int y = AcctKit.s(3);
            boolean wrong = FieldCheck.shownProblem(this) != null;
            float st = shakeT.value();
            int x = AcctKit.s(13) + Math.round((float) Math.sin(st * Math.PI * 6) * (1f - st) * AcctKit.s(9));
            for (int i = 0; i < 6; i++) {
                if (i == 3) {
                    g.setColor(AcctKit.FAINT);
                    g.fill(new RoundRectangle2D.Float(x, y + bh / 2f - AcctKit.s(1), dash - gap, AcctKit.s(2), AcctKit.s(2), AcctKit.s(2)));
                    x += dash;
                }
                boolean here = isFocusOwner() && i == Math.min(5, t.length()) && t.length() < 6;
                Graphics2D gb = (Graphics2D) g.create();
                gb.translate(x - AcctKit.s(3), y - AcctKit.s(3));
                JComponent fake = new JComponent() { };
                fake.setSize(bw + AcctKit.s(6), bh + AcctKit.s(6));
                fake.putClientProperty(AcctKit.DIM, getClientProperty(AcctKit.DIM));   // greyed while checking
                float gw = waving ? Math.max(0f, Math.min(1f, wave.value() * 9f - i * 1.1f)) : 0f;
                float hop = (float) Math.sin(gw * Math.PI) * AcctKit.s(6);
                gb.translate(0, -hop);
                AcctKit.paintBox(gb, fake, here, wrong && t.length() < 6, false, AcctKit.s(3));
                if (gw > 0f) {
                    gb.setColor(new Color(82, 196, 26, Math.round(60 * Math.min(1f, gw * 2f))));
                    gb.fill(new RoundRectangle2D.Float(AcctKit.s(3), AcctKit.s(3), bw, bh, AcctKit.s(24), AcctKit.s(24)));
                    gb.setColor(AcctKit.mix(AcctKit.EDGE, AcctKit.GREEN, Math.min(1f, gw * 2f)));
                    gb.setStroke(new BasicStroke(AcctKit.sf(1.5f)));
                    gb.draw(new RoundRectangle2D.Float(AcctKit.s(3) + 0.5f, AcctKit.s(3) + 0.5f, bw - 1, bh - 1, AcctKit.s(24), AcctKit.s(24)));
                }
                gb.dispose();
                if (i < t.length()) {
                    float k = i == popIndex ? 0.6f + 0.4f * pop.value() : 1f;
                    g.setFont(AcctKit.display(30 * k));
                    FontMetrics fm = g.getFontMetrics();
                    String d = t.substring(i, i + 1);
                    g.setColor(gw > 0f ? AcctKit.mix(AcctKit.INK, AcctKit.GREEN_TEXT, Math.min(1f, gw * 2f)) : AcctKit.INK);
                    g.drawString(d, x + (bw - fm.stringWidth(d)) / 2f, y + bh / 2f + (fm.getAscent() - fm.getDescent()) / 2f + AcctKit.s(2) - hop);
                } else if (here && (System.currentTimeMillis() / 530) % 2 == 0) {
                    g.setColor(AcctKit.INK);
                    g.fillRect(x + bw / 2, y + bh / 2 - AcctKit.s(11), Math.max(1, AcctKit.s(1.5f)), AcctKit.s(22));
                }
                x += bw + gap;
            }
            g.dispose();
        }
    }
    /** Confirmed, but no profile yet (e.g. the app was closed before): pick a username. */
    private JComponent finishProfilePage(String email, String reason) {
        JComponent page = googleUsernamePage(null, new AccountApiClient.OAuthPending(
                "needs_profile", "password", null, email, null, reason, null));
        return page;
    }

    private JComponent profilePage() {
        // signed in: forget the sign-in forms (and the password typed into them)
        keptSignIn = null;
        keptCreate = null;
        signInEmail = null;
        createEmail = null;
        Profile me = signedIn;
        JPanel p = AcctKit.column(AcctKit.s(14), AcctKit.s(30));

        // --- who: picture (over the banner's edge), name, @username, member since, Elo
        AcctKit.Pic pic = new AcctKit.Pic(me.avatar, me.name, AcctKit.s(108), AcctKit.s(6));
        pic.editable(() -> pickAvatar(me, false));          // click to pick a new picture
        Box who = Box.createVerticalBox();
        // The name is the Edit Profile button: hover shows a pencil beside
        // it, clicking the name or the pencil opens Edit Profile.
        EditableName nameLabel = new EditableName(me.name, () -> {
            SoundManager.playExtraSound("tap.wav");
            setPage(editPage());
        });
        // click the @username to cycle: @username -> hidden email (ch*****3@...) -> full email
        boolean hasEmail = me.email != null && !me.email.isBlank();
        if (!hasEmail) handleMode = 0;
        JLabel handle = new JLabel(handleText(me, handleMode));
        handle.setFont(AcctKit.ui(15, 400));
        handle.setForeground(AcctKit.MUTED);
        if (hasEmail) {
            handle.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            handle.setToolTipText("Show your email");
            handle.addMouseListener(new java.awt.event.MouseAdapter() {
                @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                    if (!SwingUtilities.isLeftMouseButton(e)) return;
                    SoundManager.playExtraSound("tap.wav");
                    handleMode = (handleMode + 1) % 3;
                    handle.setText(handleText(me, handleMode));
                    handle.revalidate();
                    handle.repaint();
                }
                @Override public void mouseEntered(java.awt.event.MouseEvent e) { handle.setForeground(AcctKit.INK); }
                @Override public void mouseExited(java.awt.event.MouseEvent e) { handle.setForeground(AcctKit.MUTED); }
            });
        }
        JLabel since = new JLabel("  \u00B7  Member since " + me.memberSince);
        since.setFont(AcctKit.ui(15, 400));
        since.setForeground(AcctKit.MUTED);
        JPanel handleLine = AcctKit.clear(new FlowLayout(FlowLayout.LEFT, 0, 0));
        handleLine.add(handle);
        handleLine.add(since);
        String myUid = AccountSession.get() == null || AccountSession.get().profile() == null
                ? null : AccountSession.get().profile().id();
        if (myUid != null) knownTitle(myUid, me.elo);       // your own title, from your rating
        JComponent nameLine = withTitle(myUid, nameLabel, AcctKit.s(24));
        nameLine.setAlignmentX(Component.LEFT_ALIGNMENT);
        handleLine.setAlignmentX(Component.LEFT_ALIGNMENT);
        IdRow idRow = new IdRow(nameLine, handleLine, new AcctKit.EloBadge(String.valueOf(me.elo), true), AcctKit.s(140));
        p.add(AcctKit.row(idRow, idRow.getPreferredSize().height));
        p.add(AcctKit.gapV(18));

        // --- stats
        p.add(new AcctKit.StatStrip(
                new String[] {String.valueOf(me.games()), String.valueOf(me.wins), String.valueOf(me.losses), String.valueOf(me.draws)},
                new String[] {"Games", "Wins", "Losses", "Draws"},
                new Color[] {AcctKit.INK, AcctKit.GREEN_TEXT, AcctKit.RED_TEXT, AcctKit.MUTED}));
        p.add(AcctKit.gapV(16));
        // counts up once per opening from the main screen; coming back to this page (or the page
        // being rebuilt when fresh stats arrive) carries on or shows it full, never twice
        WinRateBar bar = new WinRateBar(me.wins, me.draws, me.losses, lastWinRateBar, introAnimation && !winRatePlayed);
        winRatePlayed = true;
        lastWinRateBar = bar;
        p.add(full(bar, AcctKit.s(40)));
        p.add(AcctKit.gapV(20));

        // --- where to go from here
        // (whether this account is an admin may only be known a moment later: then the page
        // is built again with the Moderation row)
        if (!Sanctions.isAdmin()) Sanctions.checkAdmin(() -> { if (onProfilePage) setPage(profilePage()); });
        AcctKit.ListBox list = new AcctKit.ListBox();
        // how many friends, and how many players on the leaderboard, just left of the arrow
        JLabel friendCount = countLabel(knownFriends), playerCount = countLabel(knownPlayers);
        list.add(navRow(AcctKit.tileBlue(AcctKit.Ico.USERS), "Friends", "Your friends, requests and challenges",
                friendCount, () -> setPage(friendsPage(null))));
        list.add(navRow(AcctKit.tileOrange(AcctKit.Ico.TROPHY), "Leaderboard", "See where you rank",
                playerCount, () -> setPage(leaderboardPage())));
        new SwingWorker<int[], Void>() {
            @Override protected int[] doInBackground() {
                int f = -1, n = -1;
                try { f = Friends.list().size(); } catch (Exception ignored) { }
                try { n = AccountApiClient.leaderboard(1000).size(); } catch (Exception ignored) { }
                return new int[] {f, n};
            }
            @Override protected void done() {
                try {
                    int[] c = get();
                    if (c[0] >= 0) knownFriends = c[0];
                    if (c[1] >= 0) knownPlayers = c[1];
                    setCount(friendCount, knownFriends);
                    setCount(playerCount, knownPlayers);
                } catch (Exception ignored) {
                }
            }
        }.execute();
        if (Sanctions.isAdmin()) {                         // admins only: mute / ban players
            AcctKit.ListRow mod = navRow(AcctKit.tilePurple(AcctKit.Ico.SHIELD), "Moderation",
                    "Reports, players and punishments", () -> ModerationPanel.open(dialog));
            mod.afterTitle(new AcctKit.Tag("Admin", AcctKit.Tag.Tone.GOLD));
            list.add(mod);
        }
        list.add(signOutRow());
        p.add(list);

        JComponent page = shell(cover("Account", myBanner(), true, null, null), p, pic);
        // the name sits up on the banner: its bottom edge runs between the name and the line
        // under it, through the middle of the Elo badge
        Insets pin = p.getInsets();
        ((AcctKit.Shell) page).overlapBanner(() -> pin.top + idRow.lineY());
        page.putClientProperty("profilePage", Boolean.TRUE);
        return page;
    }

    /**
     * The Account page's name row: the name, the @username line under it, the Elo badge on
     * the right -- placed so one line ({@link #lineY}) runs between the name and the line
     * under it and through the middle of the badge (the banner's bottom edge goes there).
     */
    private static final class IdRow extends JPanel {
        private final JComponent name, under, elo;
        private final int left;

        IdRow(JComponent name, JComponent under, JComponent elo, int left) {
            super(null);
            setOpaque(false);
            this.name = name;
            this.under = under;
            this.elo = elo;
            this.left = left;
            add(name);
            add(under);
            add(elo);
            setAlignmentX(Component.LEFT_ALIGNMENT);
        }

        private int gap() { return AcctKit.s(8); }

        /** Where the line runs, from the row's top. */
        int lineY() {
            int nh = name.getPreferredSize().height, eh = elo.getPreferredSize().height;
            return Math.max(nh + gap() / 2, eh / 2);
        }

        @Override public Dimension getPreferredSize() {
            int line = lineY();
            int eh = elo.getPreferredSize().height;
            int h = Math.max(line + gap() / 2 + under.getPreferredSize().height, line + eh / 2);
            return new Dimension(AcctKit.s(300), h);
        }

        @Override public void doLayout() {
            int line = lineY();
            Dimension n = name.getPreferredSize(), u = under.getPreferredSize(), e = elo.getPreferredSize();
            int textW = Math.max(0, getWidth() - left - e.width - AcctKit.s(16));
            name.setBounds(left, line - gap() / 2 - n.height, Math.min(textW, n.width), n.height);
            under.setBounds(left, line + gap() / 2, Math.min(textW, u.width), u.height);
            elo.setBounds(getWidth() - e.width, line - e.height / 2, e.width, e.height);
        }
    }

    /** A row that goes somewhere: icon tile, title, a line under it, and a chevron. */
    private static AcctKit.ListRow navRow(AcctKit.IconTile tile, String title, String detail, Runnable go) {
        return navRow(tile, title, detail, null, go);
    }

    /** The same, with a number (how many) just left of the chevron. */
    private static AcctKit.ListRow navRow(AcctKit.IconTile tile, String title, String detail, JLabel count, Runnable go) {
        AcctKit.ListRow r = new AcctKit.ListRow(tile, title, detail);
        if (count != null) r.addRight(count);
        r.addRight(new AcctKit.Chevron());
        r.clickable(() -> {
            SoundManager.playExtraSound("tap.wav");
            go.run();
        });
        return r;
    }

    /**
     * Sign out, in red. The first click asks to click again (the row goes pink for 3
     * seconds); the second signs out.
     */
    private AcctKit.ListRow signOutRow() {
        AcctKit.ListRow out = new AcctKit.ListRow(AcctKit.tileRed(AcctKit.Ico.SIGN_OUT), "Sign out", null);
        out.title.setForeground(AcctKit.RED);
        final boolean[] armed = {false}, busy = {false};
        Timer reset = new Timer(3000, e -> {
            armed[0] = false;
            ((AcctKit.RollLabel) out.title).roll("Sign out");
            out.sweepFill(null);
        });
        reset.setRepeats(false);
        out.clickable(() -> {
            if (busy[0]) return;
            if (!armed[0]) {
                SoundManager.playExtraSound("tap.wav");
                armed[0] = true;
                // the pink sweeps across, the words roll over and the row gives a little nudge
                ((AcctKit.RollLabel) out.title).roll("Click again to sign out");
                out.sweepFill(AcctKit.RED_SOFT);
                AcctKit.later(90, () -> AcctKit.shake(out));
                reset.restart();
                return;
            }
            reset.stop();
            busy[0] = true;
            ((AcctKit.RollLabel) out.title).roll("Signing out\u2026");
            AccountApiClient.Session session = AccountSession.get();
            String remembered = PREFS.get(REMEMBER_KEY, "");
            new SwingWorker<Void, Void>() {
                @Override protected Void doInBackground() {
                    // Best effort: end the session on the server too.
                    try {
                        if (session != null) API.logout(session.token());
                        if (!remembered.isBlank()) API.deleteRememberToken(remembered);
                    } catch (Exception ignored) {
                    }
                    return null;
                }
                @Override protected void done() {
                    PREFS.remove(REMEMBER_KEY);
                    AccountSession.clear();
                    signedIn = null;
                    avatarChanged();
                    setPage(signInPage());
                }
            }.execute();
        });
        return out;
    }
    /** The counts on the Friends and Requests tabs, as last loaded (-1 = not known yet). */
    private static int knownFriends = -1, knownRequests = -1;

    /** Requests you've already seen on the Requests tab (the tab only counts new ones). */
    private static java.util.Set<String> seenRequests() {
        String s = PREFS.get("seenRequests." + meId(), "");
        return new java.util.HashSet<>(java.util.Arrays.asList(s.isEmpty() ? new String[0] : s.split(",")));
    }

    private static void markRequestsSeen(java.util.List<Friends.Request> in) {
        StringBuilder b = new StringBuilder();
        for (Friends.Request q : in) { if (b.length() > 0) b.append(','); b.append(q.uid); }
        PREFS.put("seenRequests." + meId(), b.toString());
    }

    private static String meId() {
        try { return FirebaseLink.uid(); } catch (Exception e) { return "?"; }
    }

    /** How many requests haven't been looked at yet (-1 = none: no number on the tab). */
    private static int unseen(java.util.List<Friends.Request> in) {
        java.util.Set<String> seen = seenRequests();
        int n = 0;
        for (Friends.Request q : in) if (!seen.contains(q.uid)) n++;
        return n > 0 ? n : -1;
    }
    /** How many players are on the leaderboard, as last loaded (-1 = not known yet). */
    private static int knownPlayers = -1;

    private static JLabel countLabel(int n) {
        JLabel l = new JLabel();
        l.setFont(AcctKit.ui(14, 500));
        l.setForeground(AcctKit.MUTED);
        l.setBorder(new EmptyBorder(0, 0, 0, AcctKit.s(8)));
        setCount(l, n);
        return l;
    }

    private static void setCount(JLabel l, int n) {
        String t = n < 0 ? "" : String.format(Locale.ROOT, "%,d", n);
        if (t.equals(l.getText())) return;
        l.setText(t);
        l.revalidate();
        l.repaint();
    }

    /** Friends | Requests | Blocked. */
    private AcctKit.Segments friendsTabs(int which) {
        AcctKit.Segments seg = new AcctKit.Segments();
        seg.tab("Friends", AcctKit.Ico.USERS, -1, which == 0, () -> setPage(friendsPage(null)));    // (no count: it's on the Account page)
        seg.tab("Requests", null, knownRequests, which == 1, () -> setPage(requestsPage(null)));
        seg.tab("Blocked", AcctKit.Ico.BAN, -1, which == 2, () -> setPage(bannedPage(null)));
        return seg;
    }

    /** A list that scrolls inside the page (always as wide as the page). */
    private static JScrollPane scrollList(JPanel list, int height) {
        JScrollPane scroll = new JScrollPane(list,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(AcctKit.s(24));
        // the app's slim rounded bar (dark on these white pages), not the system's one
        scroll.putClientProperty(PopKit.LIGHT, Boolean.TRUE);
        scroll.getVerticalScrollBar().setOpaque(false);
        scroll.getVerticalScrollBar().setPreferredSize(new Dimension(PopKit.u(10), 10));
        scroll.getVerticalScrollBar().setUI(new PopKit.SlimBar());
        scroll.setAlignmentX(Component.LEFT_ALIGNMENT);
        scroll.setPreferredSize(new Dimension(CONTENT_W, height));
        scroll.setMinimumSize(new Dimension(0, height));
        scroll.setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
        return scroll;
    }

    /** A column for inside a scroll pane: as wide as the view, as tall as what's in it. */
    private static final class ListColumn extends JPanel implements Scrollable {
        ListColumn() {
            setOpaque(false);
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            putClientProperty(PopupCentring.KEEP_ALIGNMENT, Boolean.TRUE);
        }
        @Override protected void paintChildren(Graphics g) {
            AcctKit.paintRevealed(this, g, super::paintChildren);   // what loaded, uncovered by the light
        }
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return AcctKit.s(24); }
        @Override public int getScrollableBlockIncrement(Rectangle r, int o, int d) { return r.height - AcctKit.s(24); }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }

    private static JLabel loadingLabel(String text) {
        JLabel l = new JLabel(text);
        l.setFont(AcctKit.ui(15, 400));
        l.setForeground(AcctKit.MUTED);
        l.setBorder(new EmptyBorder(AcctKit.s(14), AcctKit.s(4), 0, 0));
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    /** The grey line under the add / block box (what just happened). */
    private static JLabel messageLine(String message) {
        JLabel l = new JLabel(message == null ? " " : message);
        l.setFont(AcctKit.ui(14, 500));
        l.setForeground(AcctKit.SUB);
        if (message != null) l.setIcon(AcctKit.Ico.INFO.icon(AcctKit.s(15), AcctKit.MUTED, 2f));
        l.setIconTextGap(AcctKit.s(6));
        l.setBorder(new EmptyBorder(AcctKit.s(6), AcctKit.s(2), 0, 0));
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    /** "@ username" box with a button beside it (Add, Block). */
    private static JComponent boxWithButton(Field box, JComponent button) {
        JPanel r = AcctKit.clear(new BorderLayout(AcctKit.s(10), 0));
        r.add(box, BorderLayout.CENTER);
        JPanel bw = AcctKit.clear(new GridBagLayout());
        button.setPreferredSize(new Dimension(Math.max(AcctKit.s(110), button.getPreferredSize().width), AcctKit.s(50)));
        bw.add(button);
        r.add(bw, BorderLayout.EAST);
        return AcctKit.row(r, box.getPreferredSize().height);
    }

    /**
     * Friends: add someone by @username, and see who's online -- with a Challenge button that
     * invites them to a game, and a ⋯ menu (remove, block, report).
     */
    private JComponent friendsPage(String message) {
        JPanel p = AcctKit.column(AcctKit.s(22), AcctKit.s(28));
        AcctKit.Segments tabs = friendsTabs(0);
        p.add(tabs);
        p.add(AcctKit.gapV(16));

        // add by username
        Field who = new Field("Add by username", false, "@");      // the @ stays put while you type
        usernameOnly(who);
        FieldCheck.attach(who, null, t -> AccountApiClient.usernameProblem(t) == null ? null : "That isn't a username");
        AcctKit.KButton add = new AcctKit.KButton("Add", AcctKit.Look.PRIMARY, AcctKit.Ico.USER_PLUS, false);
        p.add(boxWithButton(who, add));
        JLabel note = messageLine(message);
        who.putClientProperty(FieldCheck.HINT_LABEL, new AcctKit.ProblemNote() {
            @Override public void setText(String t) {
                super.setText(t);
                if (note != null && t != null && !t.isBlank()) { note.setText(t); note.setIcon(null); note.setForeground(AcctKit.RED); }
            }
        });
        p.add(note);
        Runnable submit = () -> {
            String name = who.getText().trim();
            if (name.isEmpty()) return;
            add.setEnabled(false);
            new SwingWorker<String, Void>() {
                @Override protected String doInBackground() {
                    try { return Friends.addByUsername(name); }
                    catch (Exception ex) { return FirebaseLink.friendlyError(ex); }
                }
                @Override protected void done() {
                    String msg;
                    try { msg = get(); } catch (Exception ex) { msg = "Something went wrong."; }
                    if (!isCurrent(p)) return;
                    setPage(friendsPage(msg));
                }
            }.execute();
        };
        add.addActionListener(e -> { SoundManager.playExtraSound("tap.wav"); submit.run(); });
        who.addActionListener(e -> submit.run());

        ListColumn list = new ListColumn();
        JLabel loading = loadingLabel("Loading\u2026");
        list.add(new AcctKit.Skeleton(4));
        p.add(scrollList(list, LIST_H));

        new SwingWorker<Object[], Void>() {
            @Override protected Object[] doInBackground() throws Exception {
                return new Object[] {Friends.requests(), Friends.list(), FirebaseLink.serverNow()};
            }
            @SuppressWarnings("unchecked")
            @Override protected void done() {
                if (!isCurrent(p)) return;
                list.removeAll();
                try {
                    Object[] r = get();
                    java.util.List<Friends.Request> reqs = (java.util.List<Friends.Request>) r[0];
                    java.util.List<Friends.Friend> fr = (java.util.List<Friends.Friend>) r[1];
                    long now = (Long) r[2];
                    knownFriends = fr.size();
                    knownRequests = unseen(reqs);
                    tabs.setCount(1, knownRequests);
                    if (fr.isEmpty()) {
                        list.add(AcctKit.gapV(14));
                        list.add(new AcctKit.Callout(AcctKit.Callout.Kind.INFO, AcctKit.Ico.INFO,
                                "No friends yet. Add a friend by their username above, or with Add Friend on a "
                                        + "player's card after an online game.", 520));
                    }
                    java.util.List<Friends.Friend> on = new java.util.ArrayList<>(), off = new java.util.ArrayList<>();
                    for (Friends.Friend f : fr) (f.online ? on : off).add(f);
                    for (int part = 0; part < 2; part++) {
                        java.util.List<Friends.Friend> group = part == 0 ? on : off;
                        if (group.isEmpty()) continue;
                        list.add(AcctKit.section((part == 0 ? "Online" : "Offline") + " \u00B7 " + group.size()));
                        AcctKit.ListBox box = new AcctKit.ListBox();
                        for (Friends.Friend f : group) box.add(friendItem(f, now));
                        list.add(box);
                    }
                } catch (Exception ex) {
                    loading.setText("Couldn't load your friends. " + FirebaseLink.friendlyError(ex));
                    list.add(loading);
                }
                AcctKit.shimmerReveal(list, 0);
                list.revalidate();
                list.repaint();
            }
        }.execute();

        JComponent page = shell(cover("Friends", myBanner(), false, () -> setPage(profilePage()), this::refreshPage), p,
                (AcctKit.Ico) null);
        page.putClientProperty("friendsPage", Boolean.TRUE);
        return page;
    }

    /** One friend: picture with their status dot, name, status, rating, Challenge and ⋯. */
    private AcctKit.ListRow friendItem(Friends.Friend f, long now) {
        AcctKit.Pic pic = new AcctKit.Pic(null, f.name, AcctKit.s(44), 0).live(() -> pictureOf(f.uid));
        lookUpPicture(f.uid, pic);
        pic.dot = f.online ? (f.playing ? AcctKit.PLAYING : AcctKit.ONLINE) : AcctKit.OFFLINE;
        if (f.online && !f.playing) pic.pulseOnce();             // one soft pulse round the green dot
        String status = f.playing ? "In a game" : f.online ? "Online"
                : f.lastSeen > 0 ? "Last seen " + AcctKit.ago(f.lastSeen, now) : "Offline";
        String colour = f.playing ? "#D48806" : f.online ? "#389E0D" : "#8C8C8C";
        AcctKit.ListRow r = new AcctKit.ListRow(pic, f.name,
                "<html>@" + escape(f.username) + " \u00B7 <span style='color:" + colour + "'>" + status + "</span></html>");
        knownTitle(f.uid, f.rating);
        STATUS.put(f.uid, java.util.Optional.of(pic.dot == AcctKit.OFFLINE ? OFFLINE : pic.dot));
        titleTagFor(r, f.uid);
        flagFor(r, f.uid);
        if (f.rating != null) r.addRight(ratingLabel(AccountApiClient.displayRating(f.rating)));
        AcctKit.KButton ch = new AcctKit.KButton(f.playing ? "In a game" : "Challenge", AcctKit.Look.PRIMARY,
                AcctKit.Ico.SWORDS, true);
        ch.setEnabled(f.online && !f.playing);
        ch.setToolTipText(f.online ? (f.playing ? "They're in a game" : "Invite them to a game")
                : "They need to have the game open");
        ch.addActionListener(e -> {
            SoundManager.playExtraSound("tap.wav");
            Window w = dialog;
            MainMenu mm = w != null && w.getOwner() instanceof MainMenu ? (MainMenu) w.getOwner() : null;
            if (mm == null) for (Frame fr2 : Frame.getFrames()) if (fr2 instanceof MainMenu) mm = (MainMenu) fr2;
            dialog.dispose();
            if (mm != null) mm.challengeFriend(f.uid, f.name);
        });
        r.addRight(ch);
        AcctKit.IconButton more = new AcctKit.IconButton(AcctKit.Ico.DOTS, "More");
        more.addActionListener(e -> showFriendMenu(more, f));
        r.addRight(more);
        addBlockReportMenu(r, f.uid, f.name);
        return r;
    }

    /** A friend's ⋯ menu: Remove friend, Block, Report. */
    private void showFriendMenu(JComponent under, Friends.Friend f) {
        java.util.List<AppMenu.Item> menu = new java.util.ArrayList<>();
        menu.add(new AppMenu.Item("Remove friend", PlayerCard.Glyph.REMOVE_FRIEND, false, true, () -> {
            if (PlayerCard.confirm(dialog, "Remove " + f.name + "?",
                    "You'll stop being friends. You can add each other again any time.", "Remove")) {
                friendAction(() -> Friends.remove(f.uid), null, this::friendsPage);
            }
        }));
        menu.add(new AppMenu.Item("Block", PlayerCard.Glyph.BLOCK, true, true, () -> {
            if (!PlayerCard.confirm(dialog, "Block " + f.name + "?",
                    "You'll stop being friends, they can't challenge you or send you requests, "
                            + "and Join Game won't match you with them. You can unblock them in the Blocked tab.",
                    "Block")) return;
            friendAction(() -> {
                Friends.cutTies(f.uid);
                Moderation.setBlocked(f.uid, f.name, true);
            }, f.name + " is blocked.", this::friendsPage);
        }));
        menu.add(new AppMenu.Item("Report", PlayerCard.Glyph.REPORT, true, true, () -> {
            PlayerCard.Info info = new PlayerCard.Info();
            info.playerId = f.uid;
            info.accountId = f.uid;
            info.name = f.name;
            ReportDialog.open(dialog, info);
            if (Moderation.isBlocked(f.uid)) friendAction(() -> Friends.cutTies(f.uid), null, this::friendsPage);
        }));
        AppMenu.show(under, 0, under.getHeight() + AcctKit.s(4), f.name, "@" + f.username, menu, null,
                pictureOf(f.uid), statusOf(f.uid), titleOf(f.uid));
    }

    /** A rating at the end of a row. */
    private static JLabel ratingLabel(int rating) {
        JLabel l = new JLabel(String.valueOf(rating));
        l.setFont(AcctKit.display(18));
        l.setForeground(AcctKit.INK);
        l.setBorder(new EmptyBorder(0, 0, 0, AcctKit.s(4)));
        return l;
    }

    /** The player's title tag (GM, IM...) just before their name. */
    private static void titleTagFor(AcctKit.ListRow r, String uid) {
        if (uid == null) return;
        r.titleLine.add(new TitleTag(uid, AcctKit.s(18)), 0);
    }

    /** Countries looked up once each (empty = none). */
    private static final java.util.Map<String, java.util.Optional<String>> COUNTRIES = new java.util.concurrent.ConcurrentHashMap<>();

    /** The player's flag after their name, once their country is known. */
    private static void flagFor(AcctKit.ListRow r, String uid) {
        if (uid == null) return;
        JPanel holder = AcctKit.clear(new FlowLayout(FlowLayout.LEFT, 0, 0));
        r.afterTitle(holder);
        java.util.Optional<String> known = COUNTRIES.get(uid);
        String shown = known == null ? null : known.orElse(null);
        if (shown != null) holder.add(AcctKit.flag(shown));
        // looked up again every time (a player may have changed their country since)
        LOOKUPS.submit(() -> {
            String c = CountryFlags.of(uid);
            COUNTRIES.put(uid, java.util.Optional.ofNullable(c));
            if (java.util.Objects.equals(c, shown)) return;
            SwingUtilities.invokeLater(() -> {
                holder.removeAll();
                if (c != null) holder.add(AcctKit.flag(c));
                r.revalidate();
                r.repaint();
            });
        });
    }

    /** Requests: the ones waiting for you (Accept / Decline), and the ones you sent (Cancel). */
    private JComponent requestsPage(String message) {
        JPanel p = AcctKit.column(AcctKit.s(22), AcctKit.s(28));
        AcctKit.Segments tabs = friendsTabs(1);
        p.add(tabs);
        JLabel note = messageLine(message);
        p.add(note);
        p.add(AcctKit.gapV(2));
        ListColumn list = new ListColumn();
        JLabel loading = loadingLabel("Loading\u2026");
        list.add(new AcctKit.Skeleton(4));
        p.add(scrollList(list, LIST_H + AcctKit.s(58)));
        new SwingWorker<Object[], Void>() {
            @Override protected Object[] doInBackground() throws Exception {
                return new Object[] {Friends.requests(), Friends.sentRequests(), FirebaseLink.serverNow()};
            }
            @SuppressWarnings("unchecked")
            @Override protected void done() {
                if (!isCurrent(p)) return;
                list.removeAll();
                try {
                    Object[] r = get();
                    java.util.List<Friends.Request> in = (java.util.List<Friends.Request>) r[0];
                    java.util.List<Friends.Request> out = (java.util.List<Friends.Request>) r[1];
                    long now = (Long) r[2];
                    markRequestsSeen(in);              // looked at now: no number any more
                    knownRequests = -1;
                    tabs.setCount(1, -1);
                    list.add(AcctKit.section("Want to be your friend"));
                    if (in.isEmpty()) {
                        list.add(new AcctKit.Callout(AcctKit.Callout.Kind.INFO, AcctKit.Ico.INFO,
                                "No friend requests right now.", 520));
                    } else {
                        AcctKit.ListBox box = new AcctKit.ListBox();
                        for (Friends.Request q : in) {
                            AcctKit.Pic pic = new AcctKit.Pic(null, q.name, AcctKit.s(44), 0).live(() -> pictureOf(q.uid));
                            lookUpPicture(q.uid, pic);
                            AcctKit.ListRow row = new AcctKit.ListRow(pic, q.name, "@" + q.username
                                    + (q.at > 0 ? " \u00B7 " + AcctKit.ago(q.at, now) : ""));
                            titleTagFor(row, q.uid);
                            flagFor(row, q.uid);
                            AcctKit.KButton no = new AcctKit.KButton("Decline", AcctKit.Look.SECONDARY, null, true);
                            AcctKit.KButton yes = new AcctKit.KButton("Accept", AcctKit.Look.GOLD, AcctKit.Ico.CHECK, true);
                            // Accept: the row turns green and closes up; Decline: it slides away
                            yes.addActionListener(e -> {
                                row.setFill(new Color(82, 196, 26, 46));
                                AcctKit.later(260, () -> row.closeUp(() -> friendAction(() -> Friends.accept(q.uid),
                                        q.name + " is now your friend.", AccountPopup.this::requestsPage)));
                            });
                            no.addActionListener(e -> row.leave(-1, () -> friendAction(() -> Friends.decline(q.uid), null,
                                    AccountPopup.this::requestsPage)));
                            row.addRight(no);
                            row.addRight(yes);
                            addBlockReportMenu(row, q.uid, q.name);
                            box.add(row);
                        }
                        list.add(box);
                    }
                    if (!out.isEmpty()) {
                        list.add(AcctKit.section("You sent"));
                        AcctKit.ListBox box = new AcctKit.ListBox();
                        for (Friends.Request q : out) {
                            AcctKit.Pic pic = new AcctKit.Pic(null, q.name, AcctKit.s(44), 0).live(() -> pictureOf(q.uid));
                            lookUpPicture(q.uid, pic);
                            AcctKit.ListRow row = new AcctKit.ListRow(pic, q.name,
                                    (q.username.isBlank() ? "" : "@" + q.username + " \u00B7 ") + "Waiting for them");
                            AcctKit.KButton cancel = new AcctKit.KButton("Cancel request", AcctKit.Look.SECONDARY, null, true);
                            cancel.addActionListener(e -> friendAction(() -> Friends.cancelRequest(q.uid),
                                    "Request to " + q.name + " cancelled.", AccountPopup.this::requestsPage));
                            row.addRight(cancel);
                            box.add(row);
                        }
                        list.add(box);
                    }
                } catch (Exception ex) {
                    loading.setText("Couldn't load your requests. " + FirebaseLink.friendlyError(ex));
                    list.add(loading);
                }
                AcctKit.shimmerReveal(list, 0);
                list.revalidate();
                list.repaint();
            }
        }.execute();
        JComponent page = shell(cover("Friends", myBanner(), false, () -> setPage(profilePage()), this::refreshPage), p,
                (AcctKit.Ico) null);
        page.putClientProperty("requestsPage", Boolean.TRUE);
        return page;
    }

    /**
     * Blocked: everyone you've blocked. Their chat is hidden and you're never matched with
     * them; Unblock undoes that.
     */
    private JComponent bannedPage(String message) {
        JPanel p = AcctKit.column(AcctKit.s(22), AcctKit.s(28));
        p.add(friendsTabs(2));
        p.add(AcctKit.gapV(16));

        // block by username, same box as Friends' Add
        Field who = new Field("Block by username", false, "@");
        usernameOnly(who);
        FieldCheck.attach(who, null, t -> AccountApiClient.usernameProblem(t) == null ? null : "That isn't a username");
        AcctKit.KButton block = new AcctKit.KButton("Block", AcctKit.Look.DANGER_SOFT, AcctKit.Ico.BAN, false);
        p.add(boxWithButton(who, block));
        p.add(messageLine(message));
        Runnable submit = () -> {
            String name = who.getText().trim();
            if (name.isEmpty()) return;
            block.setEnabled(false);
            new SwingWorker<String, Void>() {
                @Override protected String doInBackground() {
                    try { return Friends.blockByUsername(name); }
                    catch (Exception ex) { return FirebaseLink.friendlyError(ex); }
                }
                @Override protected void done() {
                    String msg;
                    try { msg = get(); } catch (Exception ex) { msg = "Something went wrong."; }
                    if (!isCurrent(p)) return;
                    setPage(bannedPage(msg));
                }
            }.execute();
        };
        block.addActionListener(e -> { SoundManager.playExtraSound("tap.wav"); submit.run(); });
        who.addActionListener(e -> submit.run());

        ListColumn list = new ListColumn();
        list.add(AcctKit.gapV(8));
        list.add(new AcctKit.Callout(AcctKit.Callout.Kind.INFO, AcctKit.Ico.INFO,
                "Blocked players can't challenge you, send you requests or chat with you, and you won't be matched with them.", 520));
        AcctKit.Skeleton loading = new AcctKit.Skeleton(2);
        list.add(loading);
        p.add(scrollList(list, LIST_H));

        new SwingWorker<java.util.Map<String, String>, Void>() {
            @Override protected java.util.Map<String, String> doInBackground() {
                Moderation.loadBlockListFromAccount();      // blocks made on your other computers too
                return Moderation.blockedPlayers();
            }
            @Override protected void done() {
                if (!isCurrent(p)) return;
                int revealTop = loading.getY();
                list.remove(loading);
                java.util.Map<String, String> blocked;
                try { blocked = get(); } catch (Exception ex) { blocked = java.util.Collections.emptyMap(); }
                list.add(AcctKit.section(blocked.isEmpty() ? "Nobody blocked" : "Blocked \u00B7 " + blocked.size()));
                if (!blocked.isEmpty()) {
                    AcctKit.ListBox box = new AcctKit.ListBox();
                    for (java.util.Map.Entry<String, String> b : blocked.entrySet()) {
                        String id = b.getKey(), name = b.getValue();
                        AcctKit.Pic pic = new AcctKit.Pic(null, name, AcctKit.s(44), 0);
                        AcctKit.ListRow row = new AcctKit.ListRow(pic, name, "Blocked");
                        AcctKit.KButton unblock = new AcctKit.KButton("Unblock", AcctKit.Look.SECONDARY, null, true);
                        unblock.addActionListener(e -> {
                            SoundManager.playExtraSound("tap.wav");
                            Moderation.setBlocked(id, name, false);
                            setPage(bannedPage(name + " is unblocked."));
                        });
                        row.addRight(unblock);
                        box.add(row);
                    }
                    list.add(box);
                }
                AcctKit.shimmerReveal(list, revealTop);
                list.revalidate();
                list.repaint();
            }
        }.execute();

        JComponent page = shell(cover("Friends", myBanner(), false, () -> setPage(profilePage()), this::refreshPage), p,
                (AcctKit.Ico) null);
        page.putClientProperty("bannedPage", Boolean.TRUE);
        return page;
    }

    private interface FriendTask { void run() throws Exception; }

    /** Runs a friends change in the background, then shows a page again (with a message). */
    private void friendAction(FriendTask task, String doneMessage, java.util.function.Function<String, JComponent> next) {
        SoundManager.playExtraSound("tap.wav");
        new SwingWorker<String, Void>() {
            @Override protected String doInBackground() {
                try { task.run(); return doneMessage; }
                catch (Exception ex) { return FirebaseLink.friendlyError(ex); }
            }
            @Override protected void done() {
                String msg;
                try { msg = get(); } catch (Exception ex) { msg = null; }
                setPage(next.apply(msg));
            }
        }.execute();
    }
    /** Right-click a friend (or a request): Block or Report them. */
    private void addBlockReportMenu(JComponent row, String uid, String name) {
        java.awt.event.MouseAdapter m = new java.awt.event.MouseAdapter() {
            @Override public void mousePressed(java.awt.event.MouseEvent e) { maybe(e); }
            @Override public void mouseReleased(java.awt.event.MouseEvent e) { maybe(e); }
            private void maybe(java.awt.event.MouseEvent e) {
                if (!e.isPopupTrigger() && !(SwingUtilities.isRightMouseButton(e) && e.getID() == java.awt.event.MouseEvent.MOUSE_PRESSED)) return;
                if (e.getID() == java.awt.event.MouseEvent.MOUSE_RELEASED) return;   // shown on press
                Point at = SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), row);
                showBlockReportMenu(row, at.x, at.y, uid, name);
            }
        };
        attachAll(row, m);
    }

    private static void attachAll(Component c, java.awt.event.MouseListener m) {
        c.addMouseListener(m);
        if (c instanceof Container) for (Component k : ((Container) c).getComponents()) attachAll(k, m);
    }

    /** Right-click a player on the leaderboard: Add friend, Block (or Unblock), Report. */
    private void addLeaderboardMenu(JComponent row, String uid, String name, String username) {
        attachAll(row, new java.awt.event.MouseAdapter() {
            @Override public void mousePressed(java.awt.event.MouseEvent e) {
                if (!e.isPopupTrigger() && !SwingUtilities.isRightMouseButton(e)) return;
                Point at = SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), row);
                showLeaderboardMenu(row, at.x, at.y, uid, name, username);
            }
        });
    }

    private void showLeaderboardMenu(JComponent row, int x, int y, String uid, String name, String username) {
        java.util.List<AppMenu.Item> menu = new java.util.ArrayList<>();
        boolean blocked = Moderation.isBlocked(uid);
        boolean me = Moderation.isMe(uid);                  // our own row: nothing here applies
        menu.add(new AppMenu.Item("Add friend", PlayerCard.Glyph.ADD_FRIEND, false, !blocked && !me, () -> {
            new SwingWorker<String, Void>() {
                @Override protected String doInBackground() {
                    try { return Friends.add(uid, name); }
                    catch (Exception ex) { return FirebaseLink.friendlyError(ex); }
                }
                @Override protected void done() {
                    String msg;
                    try { msg = get(); } catch (Exception ex) { msg = "Something went wrong."; }
                    // a note in the corner, not a panel to click away
                    boolean ok = msg != null && (msg.startsWith("Friend request sent") || msg.startsWith("You and"));
                    AcctKit.toast(dialog, ok ? (msg.startsWith("You and") ? "Friends now" : "Request sent") : "Couldn't add friend",
                            msg, ok ? ChallengeUi.GREEN : AcctKit.RED);
                }
            }.execute();
        }));
        menu.add(new AppMenu.Item(blocked ? "Unblock" : "Block", PlayerCard.Glyph.BLOCK, !blocked, !me, () -> {
            if (blocked) {
                Moderation.setBlocked(uid, name, false);
                PlayerCard.confirmOnly(dialog, "Unblocked", name + " is unblocked.");
                return;
            }
            if (!PlayerCard.confirm(dialog, "Block " + name + "?",
                    "If you're friends, that ends. They can't challenge you or send you requests, "
                            + "and Join Game won't match you with them. You can unblock them in Friends > Blocked.",
                    "Block")) return;
            Moderation.setBlocked(uid, name, true);         // (also ends any friendship, in the background)
        }));
        menu.add(new AppMenu.Item("Report", PlayerCard.Glyph.REPORT, true, !me, () -> {
            PlayerCard.Info info = new PlayerCard.Info();
            info.playerId = uid;
            info.accountId = uid;
            info.name = name;
            ReportDialog.open(dialog, info);
        }));
        AppMenu.show(row, x, y, name, "@" + username, menu,
                me ? "That's you" : blocked ? "You've blocked this player" : null,
                pictureOf(uid), statusOf(uid), titleOf(uid));
    }

    private void showBlockReportMenu(JComponent row, int x, int y, String uid, String name) {
        java.util.List<AppMenu.Item> menu = new java.util.ArrayList<>();
        menu.add(new AppMenu.Item("Block", PlayerCard.Glyph.BLOCK, true, true, () -> {
            if (!PlayerCard.confirm(dialog, "Block " + name + "?",
                    "You'll stop being friends, they can't challenge you or send you requests, "
                            + "and Join Game won't match you with them. You can unblock them in the Blocked tab.",
                    "Block")) return;
            friendAction(() -> {
                Friends.cutTies(uid);
                Moderation.setBlocked(uid, name, true);
            }, name + " is blocked.", this::friendsPage);
        }));
        menu.add(new AppMenu.Item("Report", PlayerCard.Glyph.REPORT, true, true, () -> {
            PlayerCard.Info info = new PlayerCard.Info();
            info.playerId = uid;
            info.accountId = uid;
            info.name = name;
            ReportDialog.open(dialog, info);
            // "Also block" ticked: they're gone from the list now
            if (Moderation.isBlocked(uid)) friendAction(() -> Friends.cutTies(uid), null, this::friendsPage);
        }));
        AppMenu.show(row, x, y, name, null, menu, null, pictureOf(uid), statusOf(uid), titleOf(uid));
    }

    private static JLabel listHeading(String text) {
        JLabel l = new JLabel(text);
        l.setFont(MainMenu.variantDisplayFont(sf(18f)));
        l.setForeground(TEXT_MUTED);
        l.setBorder(new EmptyBorder(s(4), 0, s(10), 0));
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    /** One line: an online dot, name, details, and two small buttons. */
    /** {@code src} scaled to a {@code size} px circle with soft (anti-aliased) edges. */
    private static java.awt.image.BufferedImage roundPicture(java.awt.image.BufferedImage src, int size) {
        size = Math.max(1, size);
        java.awt.image.BufferedImage out = new java.awt.image.BufferedImage(size, size, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setColor(Color.WHITE);
        g.fill(new Ellipse2D.Float(0, 0, size, size));          // the mask
        g.setComposite(AlphaComposite.SrcIn);
        // centre-crop to a square so the face isn't squashed
        int side = Math.min(src.getWidth(), src.getHeight());
        int sx = (src.getWidth() - side) / 2, sy = (src.getHeight() - side) / 2;
        g.drawImage(src, 0, 0, size, size, sx, sy, sx + side, sy + side, null);
        g.dispose();
        return out;
    }

    private static java.awt.image.BufferedImage pictureOf(String uid) {
        java.util.Optional<java.awt.image.BufferedImage> p = uid == null ? null : FRIEND_PICS.get(uid);
        return p == null ? null : p.orElse(null);
    }

    private static ChessTitle titleOf(String uid) {
        java.util.Optional<ChessTitle> t = uid == null ? null : TITLES.get(uid);
        return t == null ? ChessTitle.NONE : t.orElse(ChessTitle.NONE);
    }

    private static Color statusOf(String uid) {
        java.util.Optional<Color> c = uid == null ? null : STATUS.get(uid);
        return c == null ? null : c.orElse(null);
    }

    /** Friends' pictures, fetched once each while the popup is open (null = they have none). */
    private static final java.util.Map<String, java.util.Optional<java.awt.image.BufferedImage>> FRIEND_PICS =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** What's known about players' online status: green online, gold playing, grey offline (empty = can't tell). */
    private static final java.util.Map<String, java.util.Optional<Color>> STATUS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Color OFFLINE = UiTheme.c(176, 168, 154);
    private static final java.util.concurrent.ExecutorService LOOKUPS = java.util.concurrent.Executors.newFixedThreadPool(6, r -> {
        Thread t = new Thread(r, "player-lookups");
        t.setDaemon(true);
        return t;
    });

    /** Players' chess titles (GM, IM...), earned by their rating; empty = not known yet. */
    private static final java.util.Map<String, java.util.Optional<ChessTitle>> TITLES = new java.util.concurrent.ConcurrentHashMap<>();

    /** Works out a title from a rating we already have (the leaderboard, friends list...), so it isn't asked for. */
    private static void knownTitle(String uid, Object rating) {
        if (uid == null) return;
        ChessTitle t = rating instanceof Number ? ChessTitle.forRating(((Number) rating).doubleValue()) : ChessTitle.NONE;
        TITLES.put(uid, java.util.Optional.of(t));
    }

    /** Looks up a player's title once (in the background), then runs {@code then} on the UI thread. */
    private static void lookUpTitle(String uid, Runnable then) {
        if (uid == null || TITLES.containsKey(uid)) return;
        TITLES.put(uid, java.util.Optional.empty());
        LOOKUPS.submit(() -> {
            ChessTitle t = ChessTitle.NONE;
            try {
                Object v = FirebaseLink.get("players/" + uid + "/rating");
                if (v instanceof Number) t = ChessTitle.forRating(((Number) v).doubleValue());
            } catch (Exception ignored) {
            }
            TITLES.put(uid, java.util.Optional.of(t));
            if (then != null) SwingUtilities.invokeLater(then);
        });
    }

    /**
     * A player's title tag (the red GM / IM / FM... tag), shown just left of their name;
     * takes no room at all for a player without one.
     */
    private static final class TitleTag extends JComponent {
        private final String uid;
        private final int h;

        TitleTag(String uid, int height) {
            this.uid = uid;
            this.h = height;
            setOpaque(false);
            refresh();
            lookUpTitle(uid, this::refresh);
        }

        private ChessTitle title() {
            java.util.Optional<ChessTitle> t = uid == null ? null : TITLES.get(uid);
            return t == null ? ChessTitle.NONE : t.orElse(ChessTitle.NONE);
        }

        private void refresh() {
            ChessTitle t = title();
            int w = 0;
            if (t != ChessTitle.NONE) {
                java.awt.image.BufferedImage scratch = new java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB);
                Graphics2D g = scratch.createGraphics();
                w = t.width(g, h) + s(8);                      // the tag and a little gap before the name
                g.dispose();
            }
            Dimension d = new Dimension(w, w == 0 ? 0 : h);
            setPreferredSize(d);
            setMinimumSize(d);
            setMaximumSize(d);
            setVisible(w > 0);
            revalidate();
            repaint();
            Container p = getParent();
            if (p != null) { p.revalidate(); p.repaint(); }
        }

        @Override protected void paintComponent(Graphics g) {
            title().paint((Graphics2D) g, 0, getHeight() / 2f, h);
        }
    }

    /** {@code label} with the player's title tag on its left, both centred on one line. */
    private static JComponent withTitle(String uid, JComponent label, int tagHeight) {
        // always exactly as big as the tag and the name want (never squeezed: a squeezed
        // line cut the big profile name in half)
        JPanel line = new JPanel(new BorderLayout()) {
            @Override public Dimension getMinimumSize() { return getPreferredSize(); }
            @Override public Dimension getMaximumSize() { return getPreferredSize(); }
        };
        line.setOpaque(false);
        TitleTag tag = new TitleTag(uid, tagHeight);
        JPanel tagWrap = transparent(new GridBagLayout());     // the tag centred on the name's height
        tagWrap.add(tag);
        line.add(tagWrap, BorderLayout.WEST);
        line.add(label, BorderLayout.CENTER);
        return line;
    }

    /** Looks up a player's online status once (in the background), then redraws {@code c}. */
    private static void lookUpStatus(String uid, Component c) {
        if (uid == null || STATUS.containsKey(uid)) return;
        STATUS.put(uid, java.util.Optional.empty());
        LOOKUPS.submit(() -> {
            boolean[] p = Friends.presence(uid);
            Color col = p == null ? null : p[0] ? (p[1] ? GOLD : GREEN) : OFFLINE;
            STATUS.put(uid, java.util.Optional.ofNullable(col));
            if (c != null) SwingUtilities.invokeLater(c::repaint);
        });
    }

    /** Fetches a player's picture once (in the background), then redraws {@code c}. */
    private static void lookUpPicture(String uid, Component c) {
        if (uid == null || FRIEND_PICS.containsKey(uid)) return;
        FRIEND_PICS.put(uid, java.util.Optional.empty());
        LOOKUPS.submit(() -> {
            java.awt.image.BufferedImage img = null;
            try {
                byte[] bytes = AccountApiClient.avatarOf(uid);
                img = bytes == null ? null : javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(bytes));
            } catch (Exception ignored) {
            }
            FRIEND_PICS.put(uid, java.util.Optional.ofNullable(img));
            if (c != null) SwingUtilities.invokeLater(c::repaint);
        });
    }

    /**
     * A player's round picture (their initial until it loads, or if they have none), with a
     * status dot on its bottom-right like a chat app -- either a set colour (the friends
     * list) or whatever's been looked up for them ({@link #STATUS}).
     */
    private static final class PlayerPic extends JComponent {
        final String uid, name;
        final Color rowBg;
        Color fixedDot;
        boolean showStatus;
        /** The dot comes from the looked-up status (and only shows once it's known). */
        boolean liveStatus;

        PlayerPic(String uid, String name, Color rowBg) {
            this.uid = uid;
            this.name = name;
            this.rowBg = rowBg;
            lookUpPicture(uid, this);
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            Color dot = fixedDot;
            boolean status = showStatus;
            if (liveStatus) {
                java.util.Optional<Color> st = uid == null ? null : STATUS.get(uid);
                dot = st == null ? null : st.orElse(null);
                status = dot != null;
            }
            int box = Math.min(getWidth(), getHeight());
            // the picture is always the same size, so rows line up whether or not a dot shows
            int size = (int) Math.floor((box - s(3) - 2) / 1.052f);
            int span = Math.round(size * 1.052f) + s(3);
            int x = (getWidth() - span) / 2, y = (getHeight() - span) / 2;
            Ellipse2D.Float circle = new Ellipse2D.Float(x, y, size, size);
            java.util.Optional<java.awt.image.BufferedImage> pic = uid == null ? java.util.Optional.empty() : FRIEND_PICS.get(uid);
            if (pic != null && pic.isPresent()) {
                g.drawImage(roundPicture(pic.get(), size), x, y, null);
            } else {
                g.setColor(UiTheme.c(234, 226, 210));
                g.fill(circle);
                String letter = name == null || name.isBlank() ? "?" : name.trim().substring(0, 1).toUpperCase();
                g.setFont(MainMenu.variantDisplayFont(size * 0.5f));
                g.setColor(TEXT_DARK);
                FontMetrics fm = g.getFontMetrics();
                g.drawString(letter, x + (size - fm.stringWidth(letter)) / 2f,
                        y + size / 2f + (fm.getAscent() - fm.getDescent()) / 2f);
            }
            if (status) {
                int sz = Math.round(size * 0.34f);
                float dx = x + size - sz * 0.85f, dy = y + size - sz * 0.85f;
                g.setColor(rowBg);                       // a ring of the row's colour around the dot
                g.fill(new Ellipse2D.Float(dx - s(3), dy - s(3), sz + s(6), sz + s(6)));
                g.setColor(dot != null ? dot : OFFLINE);
                g.fill(new Ellipse2D.Float(dx, dy, sz, sz));
            }
            g.dispose();
        }
    }


    /** The top 50 players by rating (Quick Match games between accounts). */
    private JComponent leaderboardPage() {
        JPanel p = AcctKit.column(AcctKit.s(58), AcctKit.s(26));
        p.add(AcctKit.heading("Leaderboard", 32));
        p.add(AcctKit.gapV(6));
        p.add(AcctKit.sub("Ratings from Quick Match games between signed-in players", 480));
        p.add(AcctKit.gapV(14));
        // search by username or profile name; close matches count too (typos, missing letters)
        Field search = new Field("Search players", false).lead(AcctKit.Ico.SEARCH);
        p.add(full(search, search.getPreferredSize().height));
        p.add(AcctKit.gapV(10));

        ListColumn list = new ListColumn();
        JLabel loading = loadingLabel("Loading\u2026");
        list.add(new AcctKit.Skeleton(4));
        p.add(scrollList(list, LIST_H - AcctKit.s(40)));
        JPanel mine = AcctKit.clear(new BorderLayout());       // your own row, pinned under the list
        mine.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(mine);

        String myId = AccountSession.get() == null || AccountSession.get().profile() == null
                ? "" : AccountSession.get().profile().id();
        STATUS.clear();                                  // online status is looked up fresh each visit
        new SwingWorker<java.util.List<java.util.Map<String, Object>>, Void>() {
            @Override
            protected java.util.List<java.util.Map<String, Object>> doInBackground() throws Exception {
                // everyone (up to 1000) so search finds players outside the top 50 too
                return AccountApiClient.leaderboard(1000);
            }

            @Override
            protected void done() {
                if (!isCurrent(p)) return;
                list.removeAll();
                java.util.List<java.util.Map<String, Object>> all;
                try {
                    all = get();
                } catch (Exception e) {
                    loading.setText("Couldn't load the leaderboard. Check your internet connection.");
                    list.add(loading);
                    list.revalidate();
                    list.repaint();
                    return;
                }
                for (int i = 0; i < all.size(); i++) all.get(i).put("rank", i + 1);
                java.util.Map<String, Object> meRow = null;
                for (java.util.Map<String, Object> m : all) if (myId.equals(m.get("uid"))) meRow = m;
                final java.util.Map<String, Object> myRow = meRow;
                Runnable show = () -> {
                    String q = search.getText().trim();
                    java.util.List<java.util.Map<String, Object>> shown;
                    if (q.isEmpty()) {
                        shown = all.subList(0, Math.min(50, all.size()));
                    } else {
                        shown = PlayerSearch.find(all, q);
                    }
                    fillLeaderboard(list, shown, myId, all.isEmpty(), q);
                    // you, pinned at the bottom, when you're not in the list above
                    mine.removeAll();
                    if (myRow != null && q.isEmpty() && !shown.contains(myRow)) {
                        AcctKit.ListBox box = new AcctKit.ListBox();
                        box.add(leaderboardRow(myRow, true));
                        JLabel dots = new JLabel("\u00B7 \u00B7 \u00B7", SwingConstants.CENTER);
                        dots.setFont(AcctKit.ui(16, 700));
                        dots.setForeground(AcctKit.FAINT);
                        mine.add(dots, BorderLayout.NORTH);
                        mine.add(box, BorderLayout.CENTER);
                    }
                    mine.revalidate();
                    if (dialog != null && dialog.isShowing()) AcctKit.fit(dialog);
                };
                show.run();
                AcctKit.shimmerReveal(list, 0);                 // uncovered by the light, not each row on its own
                Timer debounce = new Timer(140, e -> show.run());
                debounce.setRepeats(false);
                search.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
                    @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { debounce.restart(); }
                    @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { debounce.restart(); }
                    @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { debounce.restart(); }
                });
            }
        }.execute();

        JComponent page = shell(cover("Leaderboard", myBanner(), false, () -> setPage(profilePage()), null), p, AcctKit.Ico.TROPHY);
        page.putClientProperty("kind", "leaderboard");
        return page;
    }

    /** The leaderboard rows for these players (their real rank shown, even when searching). */
    private void fillLeaderboard(JPanel list, java.util.List<java.util.Map<String, Object>> top, String myId,
                                 boolean nobody, String query) {
        list.removeAll();
        if (top.isEmpty()) {
            list.add(loadingLabel(nobody ? "No rated games yet. Be the first!" : "No players match \"" + query + "\"."));
        } else {
            AcctKit.ListBox box = new AcctKit.ListBox();
            for (java.util.Map<String, Object> m : top) box.add(leaderboardRow(m, myId.equals(m.get("uid"))));
            list.add(box);
        }
        list.revalidate();
        list.repaint();
    }

    /** One player on the leaderboard: rank (a medal for the top three), picture, name, games, rating. */
    private AcctKit.ListRow leaderboardRow(java.util.Map<String, Object> m, boolean me) {
        String name = String.valueOf(m.getOrDefault("name", "?"));
        String user = String.valueOf(m.getOrDefault("username", ""));
        Object puid = m.get("uid");
        String uid = puid instanceof String ? (String) puid : null;
        int rank = m.get("rank") instanceof Number ? ((Number) m.get("rank")).intValue() : 0;
        // their picture, with their online status (when they let it be seen)
        AcctKit.Pic pic = new AcctKit.Pic(null, name, AcctKit.s(40), 0).live(() -> pictureOf(uid))
                .liveDot(() -> statusOf(uid));
        if (uid != null) {
            lookUpPicture(uid, pic);
            lookUpStatus(uid, pic);
        }
        JPanel left = AcctKit.clear(new BorderLayout(AcctKit.s(12), 0));
        left.add(new RankMark(rank), BorderLayout.WEST);
        left.add(pic, BorderLayout.CENTER);
        Object games = m.get("games");
        AcctKit.ListRow r = new AcctKit.ListRow(left, name,
                "@" + user + " \u00B7 " + games + ("1".equals(String.valueOf(games)) ? " game" : " games"));
        if (uid != null) knownTitle(uid, m.get("rating"));
        titleTagFor(r, uid);
        flagFor(r, uid);
        if (me) {
            r.afterTitle(new AcctKit.Tag("You", AcctKit.Tag.Tone.GOLD));
            r.setFillNow(UiTheme.c(255, 251, 242));
            r.pulseOnce(new Color(233, 169, 58, 70));          // a soft gold glow once, saying "that's you"
        }
        Object rating = m.get("rating");
        JLabel elo = new JLabel(rating instanceof Number
                ? String.valueOf(AccountApiClient.displayRating(((Number) rating).doubleValue())) : "-");
        elo.setFont(AcctKit.display(18));
        elo.setForeground(AcctKit.INK);
        r.addRight(elo);
        if (!me && uid != null) {
            addLeaderboardMenu(r, uid, name, user);
            r.clickable(null);
            r.addMouseListener(new java.awt.event.MouseAdapter() { });
            attachAll(r, new java.awt.event.MouseAdapter() {
                @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                    if (!SwingUtilities.isLeftMouseButton(e)) return;
                    Point at = SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), r);
                    showLeaderboardMenu(r, at.x, at.y, uid, name, user);
                }
            });
        }
        return r;
    }

    /** The rank at the start of a leaderboard row: gold, silver and bronze squares for the top three. */
    private static final class RankMark extends JComponent {
        private final int rank;

        RankMark(int rank) {
            this.rank = rank;
            Dimension d = new Dimension(AcctKit.s(34), AcctKit.s(34));
            setPreferredSize(d);
            setMinimumSize(d);
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = AcctKit.quality(g0);
            String t = String.valueOf(rank);
            Color medal = rank == 1 ? UiTheme.c(242, 181, 68) : rank == 2 ? UiTheme.c(201, 206, 214)
                    : rank == 3 ? UiTheme.c(217, 146, 90) : null;
            if (medal != null) {
                g.setColor(medal);
                g.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), AcctKit.s(20), AcctKit.s(20)));
                g.setFont(AcctKit.display(18));
                g.setColor(Color.WHITE);
            } else {
                g.setFont(AcctKit.ui(t.length() > 3 ? 13 : 16, 600));
                g.setColor(AcctKit.MUTED);
            }
            FontMetrics fm = g.getFontMetrics();
            g.drawString(t, (getWidth() - fm.stringWidth(t)) / 2f,
                    getHeight() / 2f + (fm.getAscent() - fm.getDescent()) / 2f + (medal != null ? AcctKit.s(1) : 0));
            g.dispose();
        }
    }
    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private JComponent editPage() {
        Profile me = signedIn;
        JPanel p = AcctKit.column(AcctKit.s(14), AcctKit.s(30));
        AcctKit.Pic pic = new AcctKit.Pic(me.avatar, me.name, AcctKit.s(108), AcctKit.s(6));
        pic.editable(() -> pickAvatar(me, true));
        JPanel photoRow = AcctKit.clear(new FlowLayout(FlowLayout.LEFT, 0, 0));
        photoRow.setBorder(new EmptyBorder(AcctKit.s(8), AcctKit.s(140), 0, 0));
        AcctKit.KButton change = new AcctKit.KButton("Change photo", AcctKit.Look.SECONDARY, AcctKit.Ico.CAMERA, true);
        change.addActionListener(e -> pickAvatar(me, true));
        photoRow.add(change);
        p.add(AcctKit.row(photoRow, AcctKit.s(62)));
        p.add(AcctKit.gapV(10));

        Field name = new Field("Profile name", false);
        name.setText(me.name);
        checkNameBox(name);
        Counter count = new Counter(30);
        Runnable counted = () -> {
            String t = name.getText().replaceAll("\\s+", " ");
            count.set(t.codePointCount(0, t.length()));
        };
        counted.run();
        name.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { counted.run(); }
            @Override public void removeUpdate(DocumentEvent e) { counted.run(); }
            @Override public void changedUpdate(DocumentEvent e) { counted.run(); }
        });
        Field username = new Field("Username", false, "@");
        username.setText(me.username);
        // Usernames are unchangeable -- shown, but locked.
        username.setEditable(false);
        username.setFocusable(false);
        username.setForeground(AcctKit.MUTED);
        p.add(fieldBlock("Name", name, count));
        p.add(AcctKit.gapV(4));
        AcctKit.Note locked = new AcctKit.Note();
        locked.show(AcctKit.Note.Kind.MUTED, "Your username can't be changed");
        p.add(AcctKit.fieldBlock("Username", username, null, locked));
        p.add(AcctKit.gapV(22));

        AcctKit.KButton cancel = new AcctKit.KButton("Cancel", AcctKit.Look.SECONDARY);
        cancel.addActionListener(e -> {
            SoundManager.playExtraSound(SoundManager.BACK);
            setPage(profilePage());
        });
        Btn save = new Btn("Save", Btn.GREEN_STYLE);
        Runnable submit = () -> {
            if (save.isBusy() || save.isError()) return;
            if (name.getText().isBlank()) {
                save.setError("NAME IS EMPTY");
                return;
            }
            if (FieldCheck.problemNow(name) != null) {
                save.setError("NAME NOT ALLOWED");
                return;
            }
            String newName = name.getText().trim();
            AccountApiClient.Session session = AccountSession.get();
            save.runTask("SAVING", () -> new Object[] {API.updateProfileName(session.token(), newName)},
                    result -> {
                        AccountApiClient.Profile updated = (AccountApiClient.Profile) result[0];
                        AccountSession.updateProfile(updated);
                        signedIn = toProfile(updated, me.avatar);
                        setPage(profilePage());
                    });
        };
        save.addActionListener(e -> submit.run());
        name.addActionListener(e -> submit.run());
        clearErrorOnEdit(save, name);
        p.add(full(AcctKit.pair(cancel, save), AcctKit.s(52)));
        p.add(save.note());
        JComponent page = shell(cover("Edit profile", myBanner(), true, () -> setPage(profilePage()), null), p, pic);
        page.putClientProperty("kind", "edit");
        return page;
    }

    // =====================================================================
    // Profile picture: pick a file, crop it
    // =====================================================================
    private void pickAvatar(Profile me, boolean onEditPage) {
        SoundManager.playExtraSound("tap.wav");
        long locked = Sanctions.pictureLockedUntil();
        if (locked > 0) {
            // a picture was removed by a moderator: no new one until the lock ends
            BigPopup.info(dialog, BigPopup.Tone.PRIMARY, BigPopup.Icon.INFO, "Picture locked",
                    "A moderator removed your profile picture. You can add a new one from "
                            + Sanctions.endDate(locked) + ".", "OK");
            return;
        }
        Window fo = BigPopup.realOwner(dialog);      // the app window while Account is shown inside it
        FileDialog chooser = fo instanceof Frame ? new FileDialog((Frame) fo, "Choose a profile picture", FileDialog.LOAD)
                : new FileDialog((Dialog) fo, "Choose a profile picture", FileDialog.LOAD);
        chooser.setFilenameFilter((dir, name) -> isImageName(name));
        chooser.setVisible(true);
        if (chooser.getFile() == null) return;
        java.io.File file = new java.io.File(chooser.getDirectory(), chooser.getFile());
        java.awt.image.BufferedImage img = loadAnyImage(file);
        if (img == null) {
            showNotice(dialog, "Can't open that",
                    "That file couldn't be read as a picture. Try a PNG, JPG, GIF, BMP, WEBP or SVG.");
            return;
        }
        java.awt.image.BufferedImage cropped = AvatarCrop.open(dialog, img, myBanner());
        if (cropped == null) return;
        AccountApiClient.Session session = AccountSession.get();
        if (session == null) return;
        // Show it right away, then save it to the account in the background
        // (undone with a message if the upload fails).
        java.awt.image.BufferedImage previous = me.avatar;
        me.avatar = cropped;
        avatarChanged();
        // the banner takes the new picture's colour straight away
        setPage(onEditPage ? editPage() : profilePage());
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                API.uploadAvatar(session.token(), toPng(cropped));
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                } catch (Exception e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    me.avatar = previous;
                    avatarChanged();
                    if (dialog != null && dialog.isShowing()) {
                        setPage(profilePage());
                        showNotice(dialog, "Couldn't save picture", fullError(cause));
                    }
                }
            }
        }.execute();
    }

    // PNG bytes for upload; shrinks the picture if it would be over ~1.9 MB.
    private static byte[] toPng(java.awt.image.BufferedImage img) throws java.io.IOException {
        java.awt.image.BufferedImage current = img;
        for (int i = 0; i < 4; i++) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(current, "png", out);
            if (out.size() < 1_900_000) return out.toByteArray();
            int size = Math.max(64, current.getWidth() * 3 / 4);
            java.awt.image.BufferedImage smaller = new java.awt.image.BufferedImage(
                    size, size, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = smaller.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(current, 0, 0, size, size, null);
            g.dispose();
            current = smaller;
        }
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(current, "png", out);
        return out.toByteArray();
    }

    // Google sign-in for a brand new account: pick a username first.
    private JComponent googleUsernamePage(String state, AccountApiClient.OAuthPending pending) {
        JPanel p = AcctKit.column(AcctKit.s(14), AcctKit.s(30));
        String shownName = pending.profileName() != null ? pending.profileName() : pending.email();
        JPanel head = AcctKit.clear(new BorderLayout());
        head.setBorder(new EmptyBorder(0, AcctKit.s(120 + 20 - 32 + 32), 0, 0));
        Box who = Box.createVerticalBox();
        JLabel h = AcctKit.heading("Almost there", 30);
        who.add(h);
        head.add(who, BorderLayout.CENTER);
        p.add(AcctKit.row(head, AcctKit.s(56)));
        p.add(AcctKit.gapV(10));
        p.add(AcctKit.sub(pending.message() != null ? escape(pending.message())
                : "Pick a username for your new account"
                + (pending.email() == null ? "." : " (<b style='color:#595959'>" + escape(pending.email()) + "</b>)."), 480));
        p.add(AcctKit.gapV(14));
        Field name = new Field("What should we call you?", false);
        if (pending.profileName() != null) name.setText(pending.profileName());
        Field username = new Field("4-12 letters or numbers", false, "@");
        usernameOnly(username);
        checkNameBox(name);
        checkUsernameBox(username);
        p.add(fieldBlock("Name", name));
        p.add(AcctKit.gapV(4));
        p.add(fieldBlock("Username", username));
        p.add(AcctKit.gapV(4));
        p.add(AcctKit.row(new UsernameRules(username)));
        p.add(AcctKit.gapV(18));
        Btn go = new Btn("Create account", Btn.GREEN_STYLE);
        Runnable submit = () -> {
            if (go.isBusy() || go.isError()) return;
            if (name.getText().isBlank() || username.getText().isBlank()) {
                go.setError("FILL IN BOTH FIELDS");
                return;
            }
            if (!validUsername(username.getText().trim())) {
                go.setError(usernameError(username.getText()));
                return;
            }
            if (FieldCheck.problemNow(username) != null) {
                go.setError("USERNAME NOT ALLOWED");
                return;
            }
            if (FieldCheck.problemNow(name) != null) {
                go.setError("NAME NOT ALLOWED");
                return;
            }
            String u = username.getText().trim();
            String n = name.getText().trim();
            go.runTask("CREATING", () -> new Object[] {API.completeOAuthSignup(state, u, n)},
                    result -> {
                        adoptSession((AccountApiClient.Session) result[0], true, null);
                        setPage(profilePage());
                    });
        };
        go.addActionListener(e -> submit.run());
        username.addActionListener(e -> submit.run());
        clearErrorOnEdit(go, name, username);
        p.add(full(go, AcctKit.s(52)));
        p.add(go.note());
        AcctKit.Pic pic = new AcctKit.Pic(null, shownName, AcctKit.s(108), AcctKit.s(6));
        return shell(cover("Account", AcctKit.letterColor(shownName), true, null, null), p, pic);
    }

    /** The username rules, each ticked green once what's typed keeps it. */
    /**
     * "12 / 30": the number rolls (up when it grows, down when it shrinks); at the limit it
     * turns red and gives a little nudge.
     */
    private static final class Counter extends JComponent {
        private final int max;
        private int n = -1, old;
        private final AcctKit.Tween roll = new AcctKit.Tween(this), nudge = new AcctKit.Tween(this).ease(p -> p);

        Counter(int max) {
            this.max = max;
            setFont(AcctKit.ui(13, 500));
            FontMetrics fm = getFontMetrics(getFont());
            setPreferredSize(new Dimension(fm.stringWidth("888 / " + max), fm.getHeight()));
            roll.set(1f);
            nudge.set(1f);
        }

        void set(int v) {
            if (v == n) return;
            old = n < 0 ? v : n;
            boolean hitLimit = n >= 0 && n <= max && v > max;
            n = v;
            if (old != v) { roll.set(0f); roll.to(1f, 180); }
            if (hitLimit) { nudge.set(0f); nudge.to(1f, 380); }
            repaint();
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = AcctKit.quality(g0);
            g.setFont(getFont());
            FontMetrics fm = g.getFontMetrics();
            boolean over = n > max;
            Color ink = over ? AcctKit.RED : AcctKit.FAINT;
            float nv = nudge.value();
            float dx = nv < 1f ? (float) Math.sin(nv * Math.PI * 4) * (1f - nv) * AcctKit.s(4) : 0f;
            String tail = " / " + max;
            float right = getWidth() - fm.stringWidth(tail) + dx;
            float base = getHeight() / 2f + (fm.getAscent() - fm.getDescent()) / 2f;
            g.setColor(ink);
            g.drawString(tail, right, base);
            float r = roll.value();
            int dir = n >= old ? 1 : -1;
            String now = String.valueOf(Math.max(0, n)), before = String.valueOf(Math.max(0, old));
            g.clip(new Rectangle(0, 0, getWidth(), getHeight()));
            if (r < 1f) {
                g.setColor(AcctKit.alpha(ink, Math.round(255 * (1f - r))));
                g.drawString(before, right - fm.stringWidth(before), base - dir * r * getHeight() * 0.8f);
            }
            g.setColor(AcctKit.alpha(ink, Math.round(255 * Math.min(1f, r))));
            g.drawString(now, right - fm.stringWidth(now), base + dir * (1f - r) * getHeight() * 0.8f);
            g.dispose();
        }
    }

    /** One line of the username rules: its tick draws itself in (green) when the rule is met. */
    private static final class RuleLine extends JComponent {
        private final String text;
        private final boolean info;
        private final AcctKit.Tween done = new AcctKit.Tween(this);
        private boolean good;

        RuleLine(String text, boolean info) {
            this.text = text;
            this.info = info;
            setFont(AcctKit.ui(14, 400));
            FontMetrics fm = getFontMetrics(getFont());
            setPreferredSize(new Dimension(AcctKit.s(24) + fm.stringWidth(text), fm.getHeight() + AcctKit.s(2)));
        }

        void set(boolean g) {
            if (g == good) return;
            good = g;
            done.to(g ? 1f : 0f, g ? 320 : AcctKit.FAST);
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = AcctKit.quality(g0);
            float is = AcctKit.s(16), cy = getHeight() / 2f, t = done.value();
            if (info) {
                AcctKit.Ico.INFO.paint(g, 0, cy - is / 2f, is, AcctKit.FAINT, 2.4f);
            } else {
                AcctKit.Ico.CHECK.paint(g, 0, cy - is / 2f, is, AcctKit.FAINT, 2.4f);
                if (t > 0.01f) {
                    // the green tick drawing itself left to right
                    Graphics2D gc = (Graphics2D) g.create();
                    gc.clip(new Rectangle(0, 0, Math.round(is * Math.min(1f, t) + 1), getHeight()));
                    AcctKit.Ico.CHECK.paint(gc, 0, cy - is / 2f, is, AcctKit.GREEN_TEXT, 2.4f);
                    gc.dispose();
                }
            }
            g.setFont(getFont());
            g.setColor(AcctKit.mix(AcctKit.MUTED, AcctKit.SUB, info ? 0f : Math.min(1f, t)));
            FontMetrics fm = g.getFontMetrics();
            g.drawString(text, AcctKit.s(24), cy + (fm.getAscent() - fm.getDescent()) / 2f);
            g.dispose();
        }
    }

    private static final class UsernameRules extends JPanel {
        UsernameRules(Field username) {
            setOpaque(false);
            setLayout(new GridLayout(0, 1, 0, AcctKit.s(4)));
            setBorder(new EmptyBorder(AcctKit.s(12), AcctKit.s(14), AcctKit.s(12), AcctKit.s(14)));
            putClientProperty(PopupCentring.KEEP_ALIGNMENT, Boolean.TRUE);
            RuleLine[] rules = new RuleLine[4];
            String[] text = {"4 to 12 characters", "Starts with a letter", "Only a\u2013z, 0\u20139, - and _",
                    "Can't be changed later"};
            for (int i = 0; i < 4; i++) {
                rules[i] = new RuleLine(text[i], i == 3);
                add(rules[i]);
            }
            Runnable update = () -> {
                String t = username.getText();
                boolean[] ok = {t.length() >= 4 && t.length() <= 12, !t.isEmpty() && Character.isLetter(t.charAt(0)),
                        !t.isEmpty() && t.matches("[a-z0-9_-]+"), false};
                for (int i = 0; i < 4; i++) rules[i].set(ok[i]);
            };
            update.run();
            username.getDocument().addDocumentListener(new DocumentListener() {
                @Override public void insertUpdate(DocumentEvent e) { update.run(); }
                @Override public void removeUpdate(DocumentEvent e) { update.run(); }
                @Override public void changedUpdate(DocumentEvent e) { update.run(); }
            });
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = AcctKit.quality(g0);
            g.setColor(AcctKit.HOVER);
            g.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), AcctKit.s(24), AcctKit.s(24)));
            g.dispose();
        }
    }
    private static final String[] IMAGE_EXTENSIONS = {
            "png", "jpg", "jpeg", "jfif", "gif", "bmp", "wbmp", "webp", "svg", "svgz",
            "tif", "tiff", "ico", "icns", "psd", "tga", "pnm", "pbm", "pgm", "ppm", "pcx", "pict", "sgi", "iff"
    };

    private static boolean isImageName(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        for (String ext : IMAGE_EXTENSIONS) {
            if (lower.endsWith("." + ext)) return true;
        }
        for (String ext : javax.imageio.ImageIO.getReaderFileSuffixes()) {
            if (lower.endsWith("." + ext.toLowerCase(Locale.ROOT))) return true;
        }
        return false;
    }

    // Reads any picture Java's image readers can handle -- PNG, JPG, GIF and
    // BMP built in; WEBP, SVG, TIFF, ICO, PSD... through the TwelveMonkeys
    // reader plugins added to pom.xml. Vector images (SVG) are rendered
    // big (up to 1024px) so they stay sharp after cropping.
    static java.awt.image.BufferedImage loadAnyImage(java.io.File file) {
        try (javax.imageio.stream.ImageInputStream in = javax.imageio.ImageIO.createImageInputStream(file)) {
            if (in == null) return null;
            java.util.Iterator<javax.imageio.ImageReader> readers = javax.imageio.ImageIO.getImageReaders(in);
            while (readers.hasNext()) {
                javax.imageio.ImageReader reader = readers.next();
                try {
                    in.seek(0);
                    reader.setInput(in, true, true);
                    javax.imageio.ImageReadParam param = reader.getDefaultReadParam();
                    if (param.canSetSourceRenderSize()) {
                        int w = Math.max(1, reader.getWidth(0));
                        int h = Math.max(1, reader.getHeight(0));
                        float k = 1024f / Math.max(w, h);
                        param.setSourceRenderSize(new Dimension(Math.round(w * k), Math.round(h * k)));
                    }
                    java.awt.image.BufferedImage img = reader.read(0, param);
                    if (img != null) return img;
                } catch (Exception ignored) {
                    // try the next reader
                } finally {
                    reader.dispose();
                }
            }
        } catch (Exception ignored) {
        }
        try {
            return javax.imageio.ImageIO.read(file);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Delete account: what goes, and the password (or, for a Google account, the username)
     * to confirm. Deletes it from here, keeping any problem inside the panel. True once the
     * account is gone.
     */
    static boolean deleteAccountDialog(Window owner) {
        AccountApiClient.Session session = AccountSession.get();
        if (session == null || session.profile() == null) return false;
        AccountApiClient.Profile pr = session.profile();
        final boolean[] deleted = {false};
        BigPopup.InDialog d = AcctKit.dialog(owner, "Delete account", true);
        JPanel body = AcctKit.column(AcctKit.s(58), AcctKit.s(28));
        body.add(AcctKit.heading("Delete your account?", 32));
        body.add(AcctKit.gapV(6));
        body.add(AcctKit.sub("This can't be undone. You'll lose:", 430));
        body.add(AcctKit.gapV(4));
        int games = pr.wins() + pr.losses() + pr.draws();
        String[] lose = {
                "Your " + AccountApiClient.displayRating(pr.rating()) + " rating and " + games
                        + (games == 1 ? " game" : " games") + " of stats",
                "Your friends and blocked list",
                "Your achievements",
                "Your username @" + pr.username()};
        for (String t : lose) {
            JLabel l = new JLabel(t, AcctKit.Ico.X.icon(AcctKit.s(15), AcctKit.RED, 2.4f), SwingConstants.LEFT);
            l.setFont(AcctKit.ui(14, 400));
            l.setForeground(AcctKit.SUB);
            l.setIconTextGap(AcctKit.s(9));
            l.setBorder(new EmptyBorder(AcctKit.s(7), 0, 0, 0));
            l.setAlignmentX(Component.LEFT_ALIGNMENT);
            body.add(l);
        }
        body.add(AcctKit.gapV(18));
        Field password = new Field("Password", true).lead(AcctKit.Ico.LOCK);
        AcctKit.ProblemNote problem = new AcctKit.ProblemNote();
        password.putClientProperty(FieldCheck.HINT_LABEL, problem);
        body.add(AcctKit.fieldBlock("Type your password to confirm", password, null, problem));
        AcctKit.Note google = new AcctKit.Note();
        google.show(AcctKit.Note.Kind.MUTED, "Signed up with Google? Type your username instead.");
        body.add(google);
        body.add(AcctKit.gapV(20));
        AcctKit.KButton keep = new AcctKit.KButton("Keep my account", AcctKit.Look.SECONDARY);
        keep.addActionListener(e -> {
            SoundManager.playExtraSound(SoundManager.BACK);
            d.dispose();
        });
        AcctKit.KButton go = new AcctKit.KButton("Delete forever", AcctKit.Look.DANGER, AcctKit.Ico.TRASH, false);
        Runnable run = () -> {
            if (!go.isEnabled()) return;
            char[] typed = password.getPassword();
            if (typed.length == 0) {
                password.requestFocusInWindow();
                return;
            }
            go.setEnabled(false);
            go.setText("Checking\u2026");
            // the password first, then an email to confirm (a code; a link once today's emails are used up)
            new SwingWorker<Object[], Void>() {
                @Override protected Object[] doInBackground() {
                    try {
                        String email = API.checkDeleteConfirm(typed);
                        AccountApiClient.DeleteEmail how = API.sendDeleteConfirmation();
                        if (how == AccountApiClient.DeleteEmail.NONE) API.deleteNow();   // no email service in this build
                        return new Object[] {email, how};
                    } catch (AccountApiClient.ApiException e) {
                        return new Object[] {null, Friendly.of(e)};
                    } catch (Exception e) {
                        return new Object[] {null, Friendly.of(e)};
                    } finally {
                        java.util.Arrays.fill(typed, '\0');
                    }
                }
                @Override protected void done() {
                    Object[] r;
                    try { r = get(); } catch (Exception e) { r = new Object[] {null, "Something went wrong. Try again."}; }
                    if (r[0] == null) {
                        go.setEnabled(true);
                        go.setText("Delete forever");
                        problem.setText("Not deleted: " + r[1]);
                        password.repaint();
                        return;
                    }
                    String email = (String) r[0];
                    AccountApiClient.DeleteEmail how = (AccountApiClient.DeleteEmail) r[1];
                    if (how == AccountApiClient.DeleteEmail.NONE) {
                        deleted[0] = true;
                        d.dispose();
                    } else if (how == AccountApiClient.DeleteEmail.CODE) {
                        deleteCodeStep(d, email, deleted);
                    } else {
                        deleteLinkStep(d, email, deleted);
                    }
                }
            }.execute();
        };
        go.addActionListener(e -> run.run());
        password.addActionListener(e -> run.run());
        password.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { problem.setText(" "); }
            @Override public void removeUpdate(DocumentEvent e) { problem.setText(" "); }
            @Override public void changedUpdate(DocumentEvent e) { }
        });
        body.add(AcctKit.row(AcctKit.pair(keep, go), AcctKit.s(52)));
        AcctKit.Cover cover = new AcctKit.Cover("Delete account", AcctKit.BANNER_RED, COVER);
        cover.addRight(AcctKit.Ico.X, "Close", d::dispose);
        d.setContentPane(new AcctKit.Shell(AcctKit.s(520), cover, body,
                new AcctKit.Badge(AcctKit.Ico.TRASH, AcctKit.RED), AcctKit.s(20), AcctKit.s(48)));
        AcctKit.escCloses(d);
        AcctKit.fit(d);
        d.setLocationRelativeTo(owner);
        SwingUtilities.invokeLater(password::requestFocusInWindow);
        d.setVisible(true);
        return deleted[0];
    }

    /** The panel's second page: "Check your email" (both ways of confirming share it). */
    private static JPanel deleteStepBody(String heading, String subHtml) {
        JPanel body = AcctKit.column(AcctKit.s(58), AcctKit.s(28));
        body.add(AcctKit.heading(heading, 32));
        body.add(AcctKit.gapV(6));
        body.add(AcctKit.sub(subHtml, 430));
        body.add(AcctKit.gapV(20));
        return body;
    }

    private static void showDeleteStep(BigPopup.InDialog d, JPanel body, AcctKit.Ico badge) {
        AcctKit.Cover cover = new AcctKit.Cover("Delete account", AcctKit.BANNER_RED, COVER);
        cover.addRight(AcctKit.Ico.X, "Close", d::dispose);
        d.setContentPane(new AcctKit.Shell(AcctKit.s(520), cover, body,
                new AcctKit.Badge(badge, AcctKit.RED), AcctKit.s(20), AcctKit.s(48)));
        AcctKit.fit(d);
        d.getContentPane().revalidate();
        d.getContentPane().repaint();
    }

    /** "Check your email": the 6-digit code from the email, then Delete forever. */
    private static void deleteCodeStep(BigPopup.InDialog d, String email, boolean[] deleted) {
        JPanel body = deleteStepBody("Check your email",
                "Type the 6-digit code we sent to <b style='color:#595959'>" + escape(maskEmail(email))
                + "</b> to delete your account. It works for 10 minutes. Can't find it? Look in your spam folder.");
        CodeField code = new CodeField();
        AcctKit.ProblemNote problem = new AcctKit.ProblemNote();
        code.putClientProperty(FieldCheck.HINT_LABEL, problem);
        body.add(AcctKit.row(code));
        problem.setAlignmentX(Component.LEFT_ALIGNMENT);
        body.add(problem);
        body.add(AcctKit.gapV(12));

        AcctKit.KButton keep = new AcctKit.KButton("Keep my account", AcctKit.Look.SECONDARY);
        keep.addActionListener(e -> {
            SoundManager.playExtraSound(SoundManager.BACK);
            d.dispose();
        });
        AcctKit.KButton go = new AcctKit.KButton("Delete forever", AcctKit.Look.DANGER, AcctKit.Ico.TRASH, false);
        go.setEnabled(false);
        Runnable submit = () -> {
            String typed = code.getText().trim();
            if (!go.isEnabled() || typed.length() != 6) return;
            go.setEnabled(false);
            go.setText("Deleting\u2026");
            new SwingWorker<String, Void>() {
                @Override protected String doInBackground() {
                    try {
                        API.deleteWithCode(typed);
                        return null;
                    } catch (AccountApiClient.ApiException e) {
                        return Friendly.of(e);
                    } catch (Exception e) {
                        return Friendly.of(e);
                    }
                }
                @Override protected void done() {
                    String bad;
                    try { bad = get(); } catch (Exception e) { bad = "Something went wrong. Try again."; }
                    if (bad == null) {
                        deleted[0] = true;
                        d.dispose();
                        return;
                    }
                    go.setText("Delete forever");
                    go.setEnabled(code.getText().length() == 6);
                    problem.setText(bad);
                    code.shake();
                }
            }.execute();
        };
        // deleting is for good: the 6th digit doesn't send it by itself, Delete forever does
        code.getDocument().addDocumentListener(new DocumentListener() {
            private void changed() {
                go.setEnabled(code.getText().length() == 6 && !"Deleting\u2026".equals(go.getText()));
                problem.setText(" ");
            }
            @Override public void insertUpdate(DocumentEvent e) { changed(); }
            @Override public void removeUpdate(DocumentEvent e) { changed(); }
            @Override public void changedUpdate(DocumentEvent e) { }
        });
        go.addActionListener(e -> submit.run());
        code.addActionListener(e -> submit.run());
        body.add(AcctKit.row(AcctKit.pair(keep, go), AcctKit.s(52)));
        body.add(AcctKit.gapV(10));
        body.add(resendLink(d, problem::setText, false));
        showDeleteStep(d, body, AcctKit.Ico.MAIL);
        SwingUtilities.invokeLater(code::requestFocusInWindow);
    }

    /**
     * "Check your email" when today's emails were used up: Firebase sent a link. This waits
     * for the link to be clicked (asking every few seconds), then deletes the account.
     */
    private static void deleteLinkStep(BigPopup.InDialog d, String email, boolean[] deleted) {
        JPanel body = deleteStepBody("Check your email",
                "We sent a link to <b style='color:#595959'>" + escape(maskEmail(email))
                + "</b>. Click it to confirm, then come back here. The email's subject says \u201cSign in to\u201d"
                + " \u2014 that's the one. Can't find it? Look in your spam folder.");
        JLabel status = new JLabel("Waiting for you to click the link");
        status.setFont(AcctKit.ui(14, 600));
        status.setForeground(AcctKit.SUB);
        status.setIcon(AcctKit.Ico.MAIL.icon(AcctKit.s(16), AcctKit.SUB, 2f));
        status.setIconTextGap(AcctKit.s(8));
        status.setAlignmentX(Component.LEFT_ALIGNMENT);
        body.add(status);
        body.add(AcctKit.gapV(20));
        AcctKit.KButton keep = new AcctKit.KButton("Keep my account", AcctKit.Look.SECONDARY);
        boolean[] stop = {false};
        keep.addActionListener(e -> {
            SoundManager.playExtraSound(SoundManager.BACK);
            stop[0] = true;
            d.dispose();
        });
        body.add(AcctKit.row(keep, AcctKit.s(52)));
        body.add(AcctKit.gapV(10));
        body.add(resendLink(d, m -> {
            boolean ok = m.startsWith("A new");
            status.setText(ok ? "Waiting for you to click the link" : m);
            status.setForeground(ok ? AcctKit.SUB : AcctKit.RED_TEXT);
        }, true));
        showDeleteStep(d, body, AcctKit.Ico.MAIL);
        // the dots count up while it waits
        int[] dots = {0};
        Timer dotTimer = new Timer(450, e -> {
            if (!d.isDisplayable()) { ((Timer) e.getSource()).stop(); stop[0] = true; return; }
            if (status.getText().startsWith("Waiting")) {
                dots[0] = (dots[0] + 1) % 4;
                status.setText("Waiting for you to click the link" + ".".repeat(dots[0]));
            }
        });
        dotTimer.start();
        Thread poll = new Thread(() -> {
            long until = System.currentTimeMillis() + 30 * 60_000L;   // the link works for a while; stop asking after 30 min
            while (!stop[0] && System.currentTimeMillis() < until) {
                try {
                    Thread.sleep(3000);
                    if (stop[0] || !d.isDisplayable()) return;
                    if (API.deleteLinkClicked()) {
                        SwingUtilities.invokeLater(() -> {
                            status.setText("Confirmed. Deleting your account\u2026");
                            status.setForeground(AcctKit.RED_TEXT);
                        });
                        API.deleteNow();
                        SwingUtilities.invokeLater(() -> {
                            dotTimer.stop();
                            deleted[0] = true;
                            d.dispose();
                        });
                        return;
                    }
                } catch (InterruptedException ie) {
                    return;
                } catch (Exception ex) {
                    String m = Friendly.of(ex);
                    SwingUtilities.invokeLater(() -> {
                        status.setText("Not deleted: " + m);
                        status.setForeground(AcctKit.RED_TEXT);
                    });
                    return;
                }
            }
        }, "delete-link-wait");
        poll.setDaemon(true);
        poll.start();
    }

    /** "Send a new code" / "Send the link again", usable after a minute (a countdown until then). */
    private static JComponent resendLink(BigPopup.InDialog d, java.util.function.Consumer<String> say, boolean link) {
        String label = link ? "Send the link again" : "Send a new code";
        AcctKit.KButton resend = new AcctKit.KButton(label, AcctKit.Look.LINK);
        resend.setAlignmentX(Component.LEFT_ALIGNMENT);
        final long[] canAt = {System.currentTimeMillis() + 60_000L};
        Timer countdown = new Timer(250, null);
        Runnable tick = () -> {
            long left = canAt[0] - System.currentTimeMillis();
            if (left > 0) {
                long secs = (left + 999) / 1000;
                resend.setEnabled(false);
                resend.setText(String.format("%s in %d:%02d", label, secs / 60, secs % 60));
            } else {
                resend.setEnabled(true);
                resend.setText(label);
            }
        };
        countdown.addActionListener(e -> {
            if (!d.isDisplayable()) { countdown.stop(); return; }
            tick.run();
        });
        tick.run();
        countdown.start();
        resend.addActionListener(e -> {
            if (!resend.isEnabled()) return;
            resend.setEnabled(false);
            resend.setText("Sending\u2026");
            new SwingWorker<String, Void>() {
                @Override protected String doInBackground() {
                    try {
                        API.sendDeleteConfirmation();
                        return null;
                    } catch (Exception ex) {
                        return Friendly.of(ex, "Couldn't send it. Try again.");
                    }
                }
                @Override protected void done() {
                    String bad;
                    try { bad = get(); } catch (Exception ex) { bad = "Couldn't send it. Try again."; }
                    canAt[0] = System.currentTimeMillis() + 60_000L;
                    tick.run();
                    say.accept(bad != null ? bad : link ? "A new link is on its way." : "A new code is on its way.");
                }
            }.execute();
        });
        return resend;
    }

    // Small "Classic" message card with one GOT IT button.
    private static void showNotice(Window owner, String title, String text) {
        BigPopup.info(owner, BigPopup.toneFor(title), BigPopup.iconFor(title, false), title, text, "Got it");
    }

    // =====================================================================
    // Small building blocks
    // =====================================================================
    private JComponent tabs(boolean signInSelected) {
        AcctKit.Segments seg = new AcctKit.Segments();
        seg.tab("Log in", null, -1, signInSelected, () -> setPage(keptSignInPage()));
        seg.tab("Create account", null, -1, !signInSelected, () -> setPage(keptCreatePage()));
        return seg;
    }

    private static JComponent fieldBlock(String label, Field field) {
        return fieldBlock(label, field, null);
    }

    /** A label over the box (something on the label's right, if given), and the box's note line under it. */
    private static JComponent fieldBlock(String label, Field field, JComponent right) {
        AcctKit.ProblemNote note = new AcctKit.ProblemNote();
        field.putClientProperty(FieldCheck.HINT_LABEL, note);
        return AcctKit.fieldBlock(AcctKit.sentence(label), field, right, note);
    }

    private static JLabel sectionLabel(String text) {
        return AcctKit.section(text);
    }

    private static JComponent orDivider() {
        return AcctKit.orDivider();
    }

    private static JPanel column() {
        JPanel p = transparent();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setPreferredSize(null);
        return p;
    }

    // Fixed height, full content width, left-aligned in a BoxLayout column.
    private static <T extends JComponent> T full(T c, int h) {
        return AcctKit.row(c, h);
    }

    private static JPanel transparent() {
        JPanel p = new JPanel();
        p.setOpaque(false);
        return p;
    }

    private static JPanel transparent(LayoutManager layout) {
        JPanel p = new JPanel(layout);
        p.setOpaque(false);
        return p;
    }

    private static Graphics2D quality(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        return g;
    }

    private static Color blend(Color a, Color b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        return UiTheme.raw(
                Math.round(a.getRed() + (b.getRed() - a.getRed()) * t),
                Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t),
                Math.round(a.getAlpha() + (b.getAlpha() - a.getAlpha()) * t));
    }

    private static boolean validUsername(String u) {
        return AccountApiClient.usernameProblem(u) == null;   // same rule as the server
    }

    /** The button error for a username that isn't allowed (the box itself already keeps out the rest). */
    private static String usernameError(String u) {
        String t = u == null ? "" : u.trim();
        if (t.length() < 4) return "USERNAME TOO SHORT";
        if (!Character.isLetter(t.charAt(0))) return "MUST START WITH A LETTER";
        return "INVALID USERNAME";
    }

    /**
     * A username box: says why a name can't be used -- straight away for a swear word, a
     * reserved name or a wrong first character; when leaving the box for one that's too
     * short; and, after leaving, whether someone already has it.
     */
    private static void checkUsernameBox(Field f) {
        FieldCheck.attach(f, t -> {
            if (!Character.isLetter(t.charAt(0))) return "Must start with a letter";
            if (NameRules.inappropriateWord(t) != null) return "Swear or offensive word";
            if (NameRules.isReserved(t)) return "Reserved name";
            return null;
        }, t -> t.length() < 4 ? "At least 4 characters" : null, t -> {
            try {
                return FirebaseLink.getPublic("usernames/" + t.toLowerCase(Locale.ROOT)) != null ? "Already taken" : null;
            } catch (Exception e) {
                return null;                                  // can't tell now: the server checks on Create
            }
        });
    }

    /** A profile name box (the name shown to other players). */
    private static void checkNameBox(Field f) {
        FieldCheck.attach(f, t -> {
            String n = t.replaceAll("\\s+", " ");
            if (n.codePointCount(0, n.length()) > 30) return "30 characters at most";
            if (NameRules.profileNameProblem(n) != null && NameRules.inappropriateWord(n) != null) return "Swear or offensive word";
            if (NameRules.isReserved(n)) return "Reserved name";
            if (Sanctions.isResetName(n)) return "That name was reset by a moderator";
            String p = NameRules.profileNameProblem(n);
            if (p != null && p.contains("hidden")) return "No hidden characters";
            return null;
        }, t -> {
            String n = t.replaceAll("\\s+", " ");
            if (n.codePointCount(0, n.length()) < 2) return "At least 2 characters";
            if (!n.codePoints().anyMatch(Character::isLetterOrDigit)) return "Needs a letter or number";
            return null;
        });
    }

    /** "Not a valid email" for text that can't be an email address, else null. */
    private static String emailNote(String t) {
        return t.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]{2,}") ? null : "Not a valid email address";
    }

    /**
     * Makes a box only take what a username can have: whatever is typed or pasted turns
     * lowercase, anything but letters, numbers, - and _ is dropped (spaces too), and it
     * stops at 12 characters.
     */
    static void usernameOnly(JTextField f) {
        ((javax.swing.text.AbstractDocument) f.getDocument()).setDocumentFilter(new javax.swing.text.DocumentFilter() {
            private String clean(javax.swing.text.Document d, int len, String s) {
                String in = s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "");
                int room = 12 - (d.getLength() - len);
                return in.length() > room ? in.substring(0, Math.max(0, room)) : in;
            }
            @Override public void insertString(FilterBypass fb, int off, String s, javax.swing.text.AttributeSet a)
                    throws javax.swing.text.BadLocationException {
                super.insertString(fb, off, clean(fb.getDocument(), 0, s), a);
            }
            @Override public void replace(FilterBypass fb, int off, int len, String s, javax.swing.text.AttributeSet a)
                    throws javax.swing.text.BadLocationException {
                super.replace(fb, off, len, clean(fb.getDocument(), len, s), a);
            }
        });
    }

    private static void clearErrorOnEdit(Btn button, JTextField... fields) {
        DocumentListener l = new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { button.clearError(); }
            @Override public void removeUpdate(DocumentEvent e) { button.clearError(); }
            @Override public void changedUpdate(DocumentEvent e) { button.clearError(); }
        };
        for (JTextField f : fields) f.getDocument().addDocumentListener(l);
    }

    // Soft dark layer over the window behind the popup, fading in/out.
    static Runnable dimBehind(Window owner) {
        // popups no longer darken the screen behind them
        if (true) return () -> { };
        if (!(owner instanceof RootPaneContainer)) return () -> { };
        JLayeredPane layers = ((RootPaneContainer) owner).getLayeredPane();
        final float[] level = {0f};
        JComponent dim = new JComponent() {
            @Override
            protected void paintComponent(Graphics g) {
                g.setColor(UiTheme.c(0, 0, 0, Math.round(56 * level[0])));
                g.fillRect(0, 0, getWidth(), getHeight());
            }
        };
        dim.setBounds(0, 0, layers.getWidth(), layers.getHeight());
        layers.add(dim, JLayeredPane.MODAL_LAYER);
        final long[] start = {System.nanoTime()};
        final float[] from = {0f};
        final boolean[] closing = {false};
        final Timer[] timer = {null};
        timer[0] = AnimationTiming.createUiTimer(e -> {
            float t = AnimationTiming.progress(start[0], 180f);
            float target = closing[0] ? 0f : 1f;
            level[0] = from[0] + (target - from[0]) * (t * t * (3f - 2f * t));
            dim.repaint();
            if (t >= 1f) {
                timer[0].stop();
                if (closing[0]) {
                    layers.remove(dim);
                    layers.repaint();
                }
            }
        });
        timer[0].start();
        return () -> {
            closing[0] = true;
            from[0] = level[0];
            start[0] = System.nanoTime();
            timer[0].restart();
        };
    }

    // =====================================================================
    // Components
    // =====================================================================

    /** The "Classic" popup card. */
    private static final class Card extends JPanel {
        private java.awt.image.BufferedImage before, after;
        private int dir;
        private final AcctKit.Tween change = new AcctKit.Tween(this);

        Card() {
            setOpaque(false);                  // round corners: it draws its own (smooth) ones
            setBackground(UiTheme.c(Color.WHITE));
            setDoubleBuffered(true);
            change.set(1f);
        }

        /** Slides (dir +1 deeper, -1 back) or fades (0) from one page's picture to the next. */
        void play(java.awt.image.BufferedImage from, java.awt.image.BufferedImage to, int dir, Runnable done) {
            play(from, to, dir, AcctKit.SLOW, done);
        }

        void play(java.awt.image.BufferedImage from, java.awt.image.BufferedImage to, int dir, int ms, Runnable done) {
            before = from;
            after = to;
            this.dir = dir;
            change.set(0f);
            change.to(1f, ms, () -> {
                before = null;
                after = null;
                revalidate();
                repaint();
                if (done != null) done.run();
            });
        }

        boolean playing() { return before != null; }

        /** While the pictures play, the page under them isn't laid out (it's done once, at the end). */
        @Override public void doLayout() {
            if (before != null && after != null) return;
            super.doLayout();
        }

        // ── Log in <-> Create account ──
        private java.util.List<Strip> sb, sa;
        /** The old page's picture / badge, moved on its own (and where it was). */
        java.awt.image.BufferedImage oldOverlay;
        Rectangle oldOverlayAt;
        private static final int AUTH_MS = 520;

        /**
         * The banner stays; the badge flips over to its new icon; the heading rolls; the tab
         * pill stretches across (painted live); boxes both pages have glide to their new place
         * with their labels rolling; everything else folds away and the new rows unfold one
         * after another from the side being switched to.
         */
        void playAuth(java.awt.image.BufferedImage from, java.awt.image.BufferedImage to,
                      java.util.List<Strip> before, java.util.List<Strip> after, int dir, Runnable done) {
            sb = before;
            sa = after;
            change.ease(p -> p);
            play(from, to, dir, AUTH_MS, () -> {
                sb = null;
                sa = null;
                oldOverlay = null;
                oldOverlayAt = null;
                change.ease(AcctKit::easeOut);
                if (done != null) done.run();
            });
        }

        private static float clamp(float v) { return Math.max(0f, Math.min(1f, v)); }

        private static Strip get(java.util.List<Strip> l, int kind) {
            for (Strip s : l) if (s.kind == kind) return s;
            return null;
        }

        private static Strip keyed(java.util.List<Strip> l, String key) {
            if (key == null) return null;
            for (Strip s : l) if (key.equals(s.key)) return s;
            return null;
        }

        private static void blit(Graphics2D g, java.awt.image.BufferedImage img, Rectangle src, float dx, float dy, float alpha) {
            if (alpha <= 0.001f || src.width <= 0 || src.height <= 0) return;
            Graphics2D c = (Graphics2D) g.create();
            if (alpha < 1f) c.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
            int x0 = Math.max(0, src.x), y0 = Math.max(0, src.y);
            int x1 = Math.min(img.getWidth(), src.x + src.width), y1 = Math.min(img.getHeight(), src.y + src.height);
            if (x1 > x0 && y1 > y0) {
                c.drawImage(img, Math.round(x0 + dx), Math.round(y0 + dy), Math.round(x1 + dx), Math.round(y1 + dy), x0, y0, x1, y1, null);
            }
            c.dispose();
        }

        private void paintAuth(Graphics2D g) {
            float t = change.value();
            float ms = t * AUTH_MS;
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            fillUnder(g);
            // the banner (the same on both)
            Strip top = get(sa, Strip.TOP), topB = get(sb, Strip.TOP);
            if (top != null && topB != null && top.coverH > 0 && topB.coverH > 0 && top.coverH != topB.coverH) {
                // a taller or shorter banner: its bottom edge glides there (with a little bounce),
                // and the old picture / badge across it fades away
                int w = getWidth(), ca = top.coverH, cb = topB.coverH;
                float x = clamp(ms / 220f);
                blit(g, before, new Rectangle(0, cb, w, Math.max(0, topB.r.height - cb)), 0, 0, 1f - x);
                blit(g, after, new Rectangle(0, ca, w, Math.max(0, top.r.height - ca)), 0, 0, x);
                float p = AcctKit.easeOutBackBy(clamp(ms / 380f), 1.4f);
                int now = Math.max(1, Math.min(Math.max(ca, cb), Math.round(cb + (ca - cb) * p)));
                blit(g, after, new Rectangle(0, 0, w, Math.min(now, ca)), 0, 0, 1f);
                if (now > ca) blit(g, before, new Rectangle(0, ca, w, now - ca), 0, 0, 1f);

            } else if (top != null && topB != null && top.r.height == topB.r.height) {
                // the same banner: the new one simply comes in over the old
                blit(g, before, topB.r, 0, 0, 1f);
                blit(g, after, top.r, 0, 0, clamp(ms / 160f));
            } else {
                // a different one: the old one goes as the new one comes
                if (topB != null) blit(g, before, topB.r, 0, 0, 1f - clamp(ms / 220f));
                if (top != null) blit(g, after, top.r, 0, 0, clamp(ms / 220f));
            }
            // the heading: the old one rolls up and out, the new one rolls up into place
            Strip hb = get(sb, Strip.HEAD), ha = get(sa, Strip.HEAD);
            if (hb != null && ha != null) {
                float r = AcctKit.easeOutBack(clamp(ms / 380f));
                Graphics2D c = (Graphics2D) g.create();
                c.clip(new Rectangle(0, Math.min(hb.r.y, ha.r.y), getWidth(), Math.max(hb.r.height, ha.r.height)));
                blit(c, before, hb.r, 0, -r * AcctKit.s(36), clamp(1f - ms / 200f));
                blit(c, after, ha.r, 0, (1f - r) * AcctKit.s(36), clamp(ms / 220f));
                c.dispose();
            }
            // the tabs, live (their pill stretches over by itself) -- when both pages have them
            Strip tb = get(sa, Strip.TABS);
            boolean tabsBoth = tb != null && get(sb, Strip.TABS) != null;
            if (tabsBoth && tb.live != null) {
                if (!tb.live.getSize().equals(tb.r.getSize())) {      // (the page is squeezed to the old height meanwhile)
                    tb.live.setSize(tb.r.getSize());
                    tb.live.doLayout();
                }
                Graphics2D c = (Graphics2D) g.create();
                c.translate(tb.r.x, tb.r.y);
                // (printAll, not paint: paint() in the middle of Swing's own drawing goes through
                // the window's buffer at the tabs' real place and leaves a copy of the panel there)
                tb.live.printAll(c);
                c.dispose();
            }
            // rows: boxes both pages have glide; the rest fold away / unfold in turn
            int i = 0;
            for (Strip s : sb) {
                // (a heading or tabs only the old page has fold away with its rows)
                boolean lone = (s.kind == Strip.HEAD && ha == null) || (s.kind == Strip.TABS && !tabsBoth);
                if (!lone && (s.kind != Strip.BODY || keyed(sa, s.key) != null)) continue;
                float out = clamp(ms / 170f);
                blit(g, before, s.r, -dir * AcctKit.s(24) * AcctKit.easeOut(out), 0, 1f - out);
            }
            for (Strip s : sa) {
                // (and ones only the new page has unfold with its rows)
                boolean lone = (s.kind == Strip.HEAD && hb == null) || (s.kind == Strip.TABS && !tabsBoth);
                if (s.kind != Strip.BODY && !lone) continue;
                Strip old = lone ? null : keyed(sb, s.key);
                if (old != null) {
                    // glides from where it was; its label rolls to the new wording
                    float p = AcctKit.easeOutBack(clamp((ms - 40) / 420f));
                    float y = old.r.y + (s.r.y - old.r.y) * p;
                    Rectangle box = new Rectangle(0, s.r.y + s.labelH, getWidth(), s.r.height - s.labelH);
                    blit(g, after, box, 0, y - s.r.y, 1f);
                    Rectangle labA = new Rectangle(0, s.r.y, getWidth(), s.labelH);
                    Rectangle labB = new Rectangle(0, old.r.y, getWidth(), old.labelH);
                    float rl = clamp((ms - 60) / 260f);
                    Graphics2D c = (Graphics2D) g.create();
                    c.clip(new Rectangle(0, Math.round(y), getWidth(), Math.max(s.labelH, old.labelH)));
                    blit(c, before, labB, 0, y - old.r.y - rl * s.labelH, 1f - rl);
                    blit(c, after, labA, 0, y - s.r.y + (1f - AcctKit.easeOutBack(rl)) * s.labelH, rl);
                    c.dispose();
                    continue;
                }
                float start = 90 + i * 45;
                i++;
                float p = clamp((ms - start) / 360f);
                if (p <= 0f) continue;
                float slide = (1f - AcctKit.easeOutBack(p)) * dir * AcctKit.s(40);
                // unfolds from its top edge
                float k = 0.55f + 0.45f * AcctKit.easeOutBack(p);
                Graphics2D c = (Graphics2D) g.create();
                c.translate(0, s.r.y);
                c.scale(1, k);
                c.translate(0, -s.r.y);
                blit(c, after, s.r, slide, 0, clamp(p * 1.6f));
                c.dispose();
            }
            // the old page's picture / badge: a little puff, then it shrinks away and fades
            if (oldOverlay != null && oldOverlayAt != null) {
                float q = clamp(ms / 240f);
                if (q < 1f) {
                    Rectangle o = oldOverlayAt;
                    float k = q < 0.25f ? 1f + 0.06f * (q / 0.25f) : 1.06f - 0.5f * ((q - 0.25f) / 0.75f) * ((q - 0.25f) / 0.75f);
                    Graphics2D c = (Graphics2D) g.create();
                    c.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    c.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, 1f - q * q)));
                    c.translate(o.getCenterX(), o.getCenterY());
                    c.scale(k, k);
                    c.translate(-o.width / 2.0, -o.height / 2.0);
                    c.drawImage(oldOverlay, 0, 0, null);
                    c.dispose();
                }
            }
            // the badge's icon flips over to the new one
            Strip ba = get(sa, Strip.BADGE), bb = get(sb, Strip.BADGE);
            if (ba != null && bb != null) {
                float f = clamp(ms / 380f);
                boolean second = f >= 0.5f;
                Strip s = second ? ba : bb;
                java.awt.image.BufferedImage img = second ? after : before;
                float sx = Math.abs((float) Math.cos(Math.PI * f));
                if (second) sx = AcctKit.easeOutBack(clamp((f - 0.5f) * 2f));
                int pad = AcctKit.s(8), sz = AcctKit.s(80), in = AcctKit.s(14);
                Rectangle icon = new Rectangle(s.r.x + pad + in, s.r.y + pad + in, sz - in * 2, sz - in * 2);
                g.setColor(Color.WHITE);
                Rectangle under = new Rectangle(ba.r.x + pad + in, ba.r.y + pad + in, sz - in * 2, sz - in * 2);
                g.fill(under);
                if (sx > 0.02f) {
                    Graphics2D c = (Graphics2D) g.create();
                    float cx = icon.x + icon.width / 2f;
                    c.translate(cx, 0);
                    c.scale(sx, 1);
                    c.translate(-cx, 0);
                    blit(c, img, icon, ba.r.x - s.r.x, ba.r.y - s.r.y, 1f);
                    c.dispose();
                }
            }
        }

        @Override public void paint(Graphics g0) {
            if (before != null && after != null && sa != null && sb != null) {
                Graphics2D g = (Graphics2D) g0.create();
                paintAuth(g);
                g.dispose();
                return;
            }
            if (before == null || after == null) { super.paint(g0); return; }
            Graphics2D g = AcctKit.quality(g0);
            fillUnder(g);
            g.clip(new Rectangle(0, 0, getWidth(), getHeight()));
            float t = change.value(), shift = AcctKit.s(28);
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, 1f - t)));
            g.drawImage(before, Math.round(-dir * shift * t), 0, null);
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.min(1f, t)));
            g.drawImage(after, Math.round(dir * shift * (1f - t)), 0, null);
            g.dispose();
        }

        @Override
        protected void paintComponent(Graphics g0) {
            // (nothing: the page draws its own background and round corners)
        }

        /** White under the pages while they move, kept off the banner's round top corners. */
        private void fillUnder(Graphics2D g) {
            java.awt.geom.Area a = new java.awt.geom.Area(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), AcctKit.ARC, AcctKit.ARC));
            a.intersect(new java.awt.geom.Area(new Rectangle(0, AcctKit.ARC, getWidth(), getHeight())));
            g.setColor(Color.WHITE);
            g.fill(a);
        }
    }

    /** A picture of {@code c} as it is now. */
    private static java.awt.image.BufferedImage snapshot(JComponent c) {
        int w = Math.max(1, c.getWidth()), h = Math.max(1, c.getHeight());
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        c.paint(g);
        g.dispose();
        return img;
    }

    /** How deep a page is: the Account page and the sign-in pages 0; Friends, Leaderboard, Edit profile 1. */
    private static int depth(JComponent p) {
        if (p == null) return 0;
        Object k = p.getClientProperty("kind");
        return k == null || "profile".equals(k) ? 0 : 1;
    }

    private static class RoundPanel extends JPanel {
        private final Color fill;
        private final Color edge;
        private final int arc;

        RoundPanel(Color fill, Color edge, int arc) {
            this.fill = fill;
            this.edge = edge;
            this.arc = arc;
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            g.setColor(fill);
            g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, arc, arc);
            g.setColor(edge);
            g.setStroke(new BasicStroke(1.6f));
            g.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, arc, arc);
            g.dispose();
        }
    }

    /** Smooth 0..1 hover value with repaint. */
    private static final class Fader {
        private final JComponent owner;
        private float value;
        private float from;
        private boolean target;
        private long start;
        private Timer timer;

        Fader(JComponent owner) {
            this.owner = owner;
        }

        float value() {
            return value;
        }

        void set(boolean on) {
            target = on;
            from = value;
            start = System.nanoTime();
            if (timer == null) {
                timer = AnimationTiming.createUiTimer(e -> {
                    float t = AnimationTiming.progress(start, 180f);
                    value = from + ((target ? 1f : 0f) - from) * (t * t * (3f - 2f * t));
                    if (t >= 1f) {
                        value = target ? 1f : 0f;
                        timer.stop();
                    }
                    owner.repaint();
                });
            }
            timer.restart();
        }
    }

    /** Big rounded action button with hover fade, error and busy states. */
    private static final class Btn extends JButton {
        /** The main button: dark. */
        static final int GREEN_STYLE = 0;
        /** A white button with a thin edge. */
        static final int WHITE_STYLE = 1;
        static final int GREY_STYLE = 2;
        static final int RED_STYLE = 3;
        static final int GOLD_STYLE = 4;
        /** Just gold text (a link). */
        static final int LINK_STYLE = 5;
        /** Just grey text. */
        static final int LINK_MUTED_STYLE = 6;
        static final int RED_SOFT_STYLE = 7;

        private String label;
        private AcctKit.Ico icon;
        private final AcctKit.Tween press = new AcctKit.Tween(this);
        /** Runs when the button shows an error (e.g. a wrong code: the boxes shake). */
        Runnable onError;
        /**
         * Turning into the red warning: red floods out from where it was clicked while the
         * label rolls up and the warning rolls in; going back, the red shrinks into the middle.
         */
        private final AcctKit.Tween warn = new AcctKit.Tween(this);
        private float floodX = -1, floodY = -1;
        /** The red text being shown (kept while it drains away). */
        private String redText;
        private Timer warnTimer;
        {
            addMouseListener(new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) {
                    floodX = e.getX();
                    floodY = e.getY();
                    if (Btn.this.errorText != null && Btn.this.retryable) Btn.this.clearRed();   // a connection problem: just try again
                    else if (Btn.this.errorText != null) AcctKit.shake(Btn.this);   // still not right: another shake
                }
            });
            getModel().addChangeListener(e -> {
                boolean down = getModel().isPressed() && getModel().isArmed() && isEnabled() && !Btn.this.busy && Btn.this.errorText == null;
                if (down == (press.target() == 1f)) return;
                // squeezes in; let go and it springs back a little past its size, then settles
                press.ease(down ? AcctKit::easeOut : p -> AcctKit.easeOutBackBy(p, 3.2f));
                press.to(down ? 1f : 0f, down ? AcctKit.FAST : 300);
            });
        }

        /** An icon before the text. */
        Btn icon(AcctKit.Ico i) {
            icon = i;
            repaint();
            return this;
        }

        /** (links) The text starts at the left instead of the middle. */
        Btn alignLeft() {
            putClientProperty("alignLeft", Boolean.TRUE);
            return this;
        }

        void relabel(String l) {
            if (l.equals(label)) return;
            label = l;
            repaint();
        }

        @Override public void setEnabled(boolean b) {
            super.setEnabled(b);
            setCursor(b ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR) : Cursor.getDefaultCursor());
            if (!b) hover.set(false);
            repaint();
        }
        private int style;
        private final Fader hover = new Fader(this);

        void setStyle(int style) {
            this.style = style;
            repaint();
        }
        private String errorText;
        private boolean busy;
        private String busyText;
        private long busyStart;
        private Timer busyTimer;

        Btn(String label, int style) {
            this.label = label;
            this.style = style;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { if (!busy && errorText == null) hover.set(true); }
                @Override public void mouseExited(MouseEvent e) { hover.set(false); }
            });
        }

        boolean isError() {
            return errorText != null;
        }

        boolean isBusy() {
            return busy;
        }

        // Red "confirm" state that is still clickable (unlike an error).
        private String confirmText;
        private Timer confirmTimer;

        boolean isConfirming() {
            return confirmText != null;
        }

        void setConfirming(String text, int timeoutMs) {
            confirmText = text;
            redIn(text);
            if (confirmTimer != null) confirmTimer.stop();
            confirmTimer = new Timer(timeoutMs, e -> clearConfirming());
            confirmTimer.setRepeats(false);
            confirmTimer.start();
            repaint();
        }

        void clearConfirming() {
            if (confirmTimer != null) confirmTimer.stop();
            if (confirmText == null) return;
            confirmText = null;
            redOut();
            repaint();
        }

        void setError(String text) {
            if (onError != null) onError.run();
            errorText = text;
            hover.set(false);
            setCursor(Cursor.getDefaultCursor());
            redIn(text);
            AcctKit.later(150, () -> AcctKit.shake(this));
            // goes back by itself after a moment (unless a note under it explains more)
            if (warnTimer != null) warnTimer.stop();
            warnTimer = new Timer(2200, e -> {
                if (retryable) clearRed();                   // nothing to fix: it can be pressed again
                else if (note == null || !note.isVisible()) clearError();
            });
            warnTimer.setRepeats(false);
            warnTimer.start();
            repaint();
        }

        private void redIn(String text) {
            redText = text;
            if (floodX < 0 || !getMousePosition0()) { floodX = getWidth() / 2f; floodY = getHeight() / 2f; }
            warn.to(1f, 340);
        }

        private boolean getMousePosition0() {
            try { return getMousePosition() != null; } catch (Exception e) { return false; }
        }

        private void redOut() {
            floodX = getWidth() / 2f;           // shrinks back into the middle
            floodY = getHeight() / 2f;
            warn.to(0f, 280);
        }

        /** The last failure was the connection, not what was typed (it can simply be tried again). */
        private boolean retryable;

        /** Back to normal so it can be pressed again; the note under it stays to explain. */
        private void clearRed() {
            if (errorText == null) return;
            errorText = null;
            if (warnTimer != null) warnTimer.stop();
            redOut();
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            repaint();
        }

        void clearError() {
            if (errorText == null) return;
            errorText = null;
            if (warnTimer != null) warnTimer.stop();
            redOut();
            if (note != null && note.isVisible()) {
                note.setVisible(false);
                refit();
            }
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            repaint();
        }

        // Small message line shown under the button when a request fails.
        private JLabel note;

        JLabel note() {
            if (note == null) {
                note = new JLabel(" ");
                note.setFont(AcctKit.ui(13, 500));
                note.setForeground(AcctKit.RED);
                note.setAlignmentX(Component.LEFT_ALIGNMENT);
                note.setBorder(new EmptyBorder(AcctKit.s(8), AcctKit.s(2), 0, 0));
                note.setVisible(false);
            }
            return note;
        }

        private void showNote(String text) {
            JLabel n = note();
            // wraps onto more lines instead of widening the page (the popup keeps one size)
            String safe = text == null ? "" : text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
            n.setText("<html><div style='width:" + Math.round((CONTENT_W - AcctKit.s(20)) * 0.75f) + "px'>" + safe + "</div></html>");
            if (!n.isVisible()) {
                n.setVisible(true);
                refit();
            }
        }

        private void refit() {
            Window w = BigPopup.windowOf(this);    // the Account dialog (never the app window)
            if (w instanceof JDialog) AcctKit.fit((JDialog) w);
        }

        /**
         * Runs a server request off the UI thread with the busy dots showing.
         * Success -> onDone (on the UI thread). Failure -> the button turns red
         * with a short reason and the note line under it explains.
         */
        void runTask(String text, java.util.concurrent.Callable<Object[]> work,
                java.util.function.Consumer<Object[]> onDone) {
            SoundManager.playExtraSound("tap.wav");
            clearError();                                // a fresh try: the old warning and note go
            busy = true;
            busyText = text;
            busyStart = System.nanoTime();
            hover.set(false);
            setCursor(Cursor.getDefaultCursor());
            busyTimer = AnimationTiming.createUiTimer(e -> repaint());
            busyTimer.start();
            AcctKit.inputsBusy(this, true);              // the boxes beside it grey out meanwhile
            new SwingWorker<Object[], Void>() {
                @Override
                protected Object[] doInBackground() throws Exception {
                    return work.call();
                }

                @Override
                protected void done() {
                    busyTimer.stop();
                    busy = false;
                    AcctKit.inputsBusy(Btn.this, false);
                    setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                    repaint();
                    try {
                        Object[] result = get();
                        onDone.accept(result);
                    } catch (Exception e) {
                        Throwable cause = e instanceof java.util.concurrent.ExecutionException
                                && e.getCause() != null ? e.getCause() : e;
                        retryable = !(cause instanceof AccountApiClient.ApiException);
                        setError(shortError(cause));
                        showNote(fullError(cause));
                    }
                }
            }.execute();
        }

        /** Halfway between the button and its red warning (see {@link #warn}). */
        private void paintWarning(Graphics2D g, int w, int h, float hv, Font font, int arc, boolean link) {
            float t = Math.max(0f, Math.min(1f, warn.value()));
            AcctKit.Look normal;
            switch (style) {
                case GREEN_STYLE: normal = AcctKit.Look.PRIMARY; break;
                case RED_STYLE: normal = AcctKit.Look.DANGER; break;
                case GOLD_STYLE: normal = AcctKit.Look.GOLD; break;
                case LINK_STYLE: normal = AcctKit.Look.LINK; break;
                case LINK_MUTED_STYLE: normal = AcctKit.Look.LINK_MUTED; break;
                case RED_SOFT_STYLE: normal = AcctKit.Look.DANGER_SOFT; break;
                default: normal = AcctKit.Look.SECONDARY;
            }
            AcctKit.Look red = link ? AcctKit.Look.LINK : AcctKit.Look.DANGER;
            RoundRectangle2D shape = new RoundRectangle2D.Float(0, 0, w, h, arc, arc);
            // the button as it is, text and all, standing still
            AcctKit.paintButton(g, this, normal, 0f, false, true, AcctKit.sentence(label), icon, font, arc);
            // the red warning (its text too) is only seen inside the circle, which floods out
            // from the click and wraps the button -- or shrinks back into the middle
            float fx = floodX < 0 ? w / 2f : floodX, fy = floodY < 0 ? h / 2f : floodY;
            float far = (float) Math.max(Math.max(Math.hypot(fx, fy), Math.hypot(w - fx, fy)),
                    Math.max(Math.hypot(fx, h - fy), Math.hypot(w - fx, h - fy)));
            float r = far * t;
            if (r <= 0.5f) return;
            java.awt.geom.Area flood = new java.awt.geom.Area(shape);
            flood.intersect(new java.awt.geom.Area(new Ellipse2D.Float(fx - r, fy - r, r * 2, r * 2)));
            RenderingHints hints = g.getRenderingHints();
            warnClip.paint(g, flood, c -> {
                c.setRenderingHints(hints);
                c.setColor(Color.WHITE);              // (hides the label under it)
                c.fill(shape);
                AcctKit.paintButton(c, this, red, 0f, false, true, AcctKit.sentence(redText), null, font, arc, !link, true);
            });
        }

        /** Cuts the red warning to the circle with a smooth edge. */
        private final BigPopup.SoftClip warnClip = new BigPopup.SoftClip();
        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            int w = getWidth();
            int h = getHeight();
            float hv = hover.value();
            boolean pressed = getModel().isPressed() && getModel().isArmed() && !busy && errorText == null;
            AcctKit.Look look;
            if (errorText != null || (confirmText != null && !busy)) {
                look = style == LINK_STYLE || style == LINK_MUTED_STYLE ? AcctKit.Look.LINK : AcctKit.Look.DANGER;
            } else if (busy) {
                look = style == LINK_STYLE || style == LINK_MUTED_STYLE ? AcctKit.Look.LINK_MUTED : AcctKit.Look.SECONDARY;
            } else {
                switch (style) {
                    case GREEN_STYLE: look = AcctKit.Look.PRIMARY; break;
                    case RED_STYLE: look = AcctKit.Look.DANGER; break;
                    case GOLD_STYLE: look = AcctKit.Look.GOLD; break;
                    case LINK_STYLE: look = AcctKit.Look.LINK; break;
                    case LINK_MUTED_STYLE: look = AcctKit.Look.LINK_MUTED; break;
                    case RED_SOFT_STYLE: look = AcctKit.Look.DANGER_SOFT; break;
                    default: look = AcctKit.Look.SECONDARY;
                }
            }
            boolean link = style == LINK_STYLE || style == LINK_MUTED_STYLE;
            Font font = AcctKit.ui(link ? 14 : 16, 600);
            int arc = AcctKit.s(28);
            if (!link && isEnabled() && !busy && errorText == null) g.translate(0, -AcctKit.sf(1.2f) * hv * (1f - press.value()));
            if (!link) AcctKit.squeeze(g, this, 1f - 0.03f * press.value());
            if (busy) {
                // text + three dots lighting up one after another
                AcctKit.paintButton(g, this, look, 0f, false, true, "", null, font, arc);
                String bt = AcctKit.sentence(busyText);
                g.setFont(font);
                FontMetrics fm = g.getFontMetrics();
                int dot = AcctKit.s(5), gap = AcctKit.s(4), dotsW = dot * 3 + gap * 2;
                int x = link && getClientProperty("alignLeft") != null ? 0 : (w - (fm.stringWidth(bt) + AcctKit.s(8) + dotsW)) / 2;
                int y = h / 2 + (fm.getAscent() - fm.getDescent()) / 2;
                Color ink = link ? AcctKit.MUTED : AcctKit.INK;
                g.setColor(ink);
                g.drawString(bt, x, y);
                int dx = x + fm.stringWidth(bt) + AcctKit.s(8);
                float cycle = (AnimationTiming.elapsedMillis(busyStart) % 1200f) / 1200f;
                for (int i = 0; i < 3; i++) {
                    float phase = cycle - i / 3f;
                    if (phase < 0f) phase += 1f;
                    float pulse = phase < 0.4f ? (float) Math.sin(Math.PI * phase / 0.4f) : 0f;
                    g.setColor(AcctKit.alpha(ink, Math.round(95 + 160 * pulse)));
                    g.fillOval(dx + i * (dot + gap), y - dot - Math.round(AcctKit.s(4) * pulse), dot, dot);
                }
            } else if (warn.value() > 0.001f && redText != null) {
                paintWarning(g, w, h, hv, font, arc, link);
            } else {
                String text = errorText != null ? errorText : confirmText != null ? confirmText : label;
                AcctKit.paintButton(g, this, look, hv, pressed, isEnabled(), AcctKit.sentence(text),
                        errorText != null || confirmText != null ? null : icon, font, arc);
            }
            g.dispose();
        }
    }

    /** Tab chip: solid dark when selected, white with border otherwise. */
    private static final class Chip extends JButton {
        private final boolean selected;
        private final Fader hover = new Fader(this);

        Chip(String text, boolean selected) {
            super(text);
            this.selected = selected;
            setFont(MainMenu.variantDisplayFont(sf(24f)));
            setForeground(selected ? Color.WHITE : TEXT_DARK);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setCursor(selected ? Cursor.getDefaultCursor() : Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { if (!selected) hover.set(true); }
                @Override public void mouseExited(MouseEvent e) { hover.set(false); }
            });
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            int arc = s(14);
            if (selected) {
                g.setColor(TEXT_DARK);
                g.fillRoundRect(0, 0, getWidth(), getHeight(), arc, arc);
            } else {
                g.setColor(blend(UiTheme.c(Color.WHITE), HOVER_BG, hover.value()));
                g.fillRoundRect(0, 0, getWidth(), getHeight(), arc, arc);
                g.setColor(blend(CARD_BORDER, HOVER_BORDER, hover.value()));
                g.setStroke(new BasicStroke(1.2f));
                g.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, arc, arc);
            }
            g.dispose();
            super.paintComponent(g0);
        }
    }

    /** Text box with grey placeholder; secret = hides typed characters. */
    private static final class Field extends JPasswordField {
        private final String placeholder;
        // Password boxes get an eye button inside the right end that shows /
        // hides what's typed.
        private final boolean secret;
        private final char hiddenEcho;
        private boolean revealed;
        private boolean eyeHover;
        private static final int EYE_ZONE = AcctKit.s(46);
        /** Fixed text before what's typed (the "@" of a username), or null. */
        private final String prefix;
        /** An icon at the box's start, or null. */
        private AcctKit.Ico leadIcon;
        private static final int RING = AcctKit.s(3);
        private final AcctKit.Tween focusRing = new AcctKit.Tween(this), wrongRing = new AcctKit.Tween(this);
        private final AcctKit.Tween blink = new AcctKit.Tween(this).ease(p -> p);
        { blink.set(1f); }

        Field lead(AcctKit.Ico icon) {
            leadIcon = icon;
            fixInsets();
            return this;
        }

        private void fixInsets() {
            int prefixW = prefix == null ? 0 : getFontMetrics(getFont()).stringWidth(prefix) + AcctKit.s(2);
            int left = RING + AcctKit.s(14) + (leadIcon == null ? 0 : AcctKit.s(28)) + prefixW;
            setBorder(new EmptyBorder(RING, left, RING, RING + (secret ? EYE_ZONE : AcctKit.s(40))));
        }

        Field(String placeholder, boolean secret) {
            this(placeholder, secret, null);
        }

        Field(String placeholder, boolean secret, String prefix) {
            this.prefix = prefix;
            this.placeholder = placeholder;
            this.secret = secret;
            this.hiddenEcho = getEchoChar();
            if (!secret) setEchoChar((char) 0);
            setFont(AcctKit.ui(15, 400));
            setForeground(AcctKit.INK);
            setCaretColor(AcctKit.INK);
            setOpaque(false);
            fixInsets();
            setPreferredSize(new Dimension(AcctKit.s(200), AcctKit.s(50) + RING * 2));
            if (prefix != null) {
                // the prefix is drawn, not typed: a typed or pasted copy of it is dropped
                ((javax.swing.text.AbstractDocument) getDocument()).setDocumentFilter(new javax.swing.text.DocumentFilter() {
                    @Override public void insertString(FilterBypass fb, int off, String s, javax.swing.text.AttributeSet a)
                            throws javax.swing.text.BadLocationException {
                        super.insertString(fb, off, s == null ? null : s.replace(prefix, ""), a);
                    }
                    @Override public void replace(FilterBypass fb, int off, int len, String s, javax.swing.text.AttributeSet a)
                            throws javax.swing.text.BadLocationException {
                        super.replace(fb, off, len, s == null ? null : s.replace(prefix, ""), a);
                    }
                });
            }
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { repaint(); }
                @Override public void focusLost(FocusEvent e) { repaint(); }
            });
            if (secret) {
                MouseAdapter eye = new MouseAdapter() {
                    @Override
                    public void mousePressed(MouseEvent e) {
                        if (!inEye(e.getPoint())) return;
                        e.consume();
                        revealed = !revealed;
                        setEchoChar(revealed ? (char) 0 : hiddenEcho);
                        SoundManager.playExtraSound("tap.wav");
                        blink.set(0f);                       // the eye blinks shut and opens as the other one
                        blink.to(1f, 260);
                        repaint();
                    }

                    @Override
                    public void mouseMoved(MouseEvent e) {
                        boolean over = inEye(e.getPoint());
                        if (over != eyeHover) {
                            eyeHover = over;
                            setCursor(over ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
                                    : Cursor.getPredefinedCursor(Cursor.TEXT_CURSOR));
                            repaint();
                        }
                    }

                    @Override
                    public void mouseExited(MouseEvent e) {
                        if (eyeHover) {
                            eyeHover = false;
                            repaint();
                        }
                    }
                };
                addMouseListener(eye);
                addMouseMotionListener(eye);
            }
        }

        private boolean inEye(Point p) {
            return secret && p.x >= getWidth() - EYE_ZONE;
        }

        @Override
        public String getText() {
            return new String(getPassword());
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            boolean wrong = FieldCheck.shownProblem(this) != null;
            AcctKit.steerRings(focusRing, wrongRing, isFocusOwner() && isEditable(), wrong);
            AcctKit.paintBox(g, this, focusRing.value(), wrongRing.value(), !isEditable(), RING);
            if (leadIcon != null) {
                leadIcon.paint(g, RING + AcctKit.s(14), (getHeight() - AcctKit.s(18)) / 2f, AcctKit.s(18), AcctKit.MUTED, 1.8f);
            }
            // at the end: a lock (can't be changed), a red alert (can't be used), or a green
            // tick (filled in, and fine) -- not on password boxes, which have their eye there
            if (!secret) {
                float is = AcctKit.s(18), ix = getWidth() - RING - AcctKit.s(14) - is, iy = (getHeight() - is) / 2f;
                if (!isEditable()) AcctKit.Ico.LOCK.paint(g, ix, iy, is, AcctKit.MUTED, 1.9f);
                else if (wrong) AcctKit.Ico.ALERT.paint(g, ix, iy, is, AcctKit.RED, 2f);
                else if (getPassword().length > 0 && !isFocusOwner() && FieldCheck.problemNow(this) == null
                        && getClientProperty(FieldCheck.HINT_LABEL) != null && hasCheck()) {
                    AcctKit.Ico.CHECK.paint(g, ix, iy, is, AcctKit.GREEN_TEXT, 2.4f);
                }
            }
            g.dispose();
            super.paintComponent(g0);
            if (secret) paintEye(g0);
            if (prefix != null) {
                Graphics2D gp = quality(g0);
                gp.setFont(getFont());
                gp.setColor(AcctKit.MUTED);
                FontMetrics fm = gp.getFontMetrics();
                gp.drawString(prefix, getInsets().left - fm.stringWidth(prefix) - AcctKit.s(2),
                        (getHeight() + fm.getAscent() - fm.getDescent()) / 2);
                gp.dispose();
            }
            if (getPassword().length == 0) {
                Graphics2D gp = quality(g0);
                gp.setFont(getFont());
                gp.setColor(AcctKit.FAINT);
                FontMetrics fm = gp.getFontMetrics();
                gp.drawString(placeholder, getInsets().left,
                        (getHeight() + fm.getAscent() - fm.getDescent()) / 2);
                gp.dispose();
            }
        }

        /** Only boxes with a check on them earn the green tick. */
        private boolean hasCheck() {
            return getClientProperty("scaccomatto.fieldCheck") != null;
        }

        // Eye (click to show) / eye with a slash (click to hide again).
        private void paintEye(Graphics g0) {
            Graphics2D g = quality(g0);
            float is = AcctKit.s(19);
            float ex = getWidth() - RING - EYE_ZONE / 2f - is / 2f;
            float b = blink.value();
            boolean showNew = b >= 0.5f;
            AcctKit.Ico ico = (revealed == showNew) ? AcctKit.Ico.EYE_OFF : AcctKit.Ico.EYE;
            float open = b >= 1f ? 1f : Math.abs((float) Math.cos(Math.PI * b));
            float cy = getHeight() / 2f;
            g.translate(0, cy);
            g.scale(1, Math.max(0.08f, open));
            g.translate(0, -cy);
            ico.paint(g, ex, (getHeight() - is) / 2f, is, eyeHover ? AcctKit.INK : AcctKit.MUTED, 1.8f);
            g.dispose();
        }
    }

    /** "Remember me": a small switch and its label. */
    private static final class Toggle extends JComponent {
        private final String text;
        private boolean on;
        private float pos;
        private Timer slide;
        /** The knob springing across (overshoots a hair and settles), squishing on the way. */
        private final AcctKit.Tween knob = new AcctKit.Tween(() -> { pos = Toggle.this.knobValue(); repaint(); })
                .ease(p -> AcctKit.easeOutBackBy(p, 2.2f));

        private float knobValue() { return knob.value(); }

        boolean isOn() {
            return on;
        }

        Toggle(String text, boolean on) {
            this.text = text;
            this.on = on;
            pos = on ? 1f : 0f;
            setFont(AcctKit.ui(14, 500));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            FontMetrics fm = getFontMetrics(getFont());
            setPreferredSize(new Dimension(AcctKit.s(44) + AcctKit.s(10) + fm.stringWidth(text), AcctKit.s(26)));
            setMaximumSize(getPreferredSize());
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    Toggle.this.on = !Toggle.this.on;
                    SoundManager.playExtraSound("tap.wav");
                    knob.set(pos);
                    knob.to(Toggle.this.on ? 1f : 0f, 320);
                }
            });
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            int sw = AcctKit.s(40), sh = AcctKit.s(24);
            int y = (getHeight() - sh) / 2;
            g.setColor(AcctKit.mix(AcctKit.EDGE, AcctKit.GOLD, Math.max(0f, Math.min(1f, pos))));
            g.fill(new RoundRectangle2D.Float(0, y, sw, sh, sh, sh));
            int k = sh - AcctKit.s(6);
            float p = Math.max(0f, Math.min(1f, pos));
            float stretch = knob.running() ? 4f * p * (1f - p) * AcctKit.sf(7) : 0f;
            float x = AcctKit.s(3) + (sw - k - AcctKit.s(6)) * pos - stretch / 2f;
            x = Math.max(AcctKit.s(3) - 1, Math.min(sw - AcctKit.s(3) - k - stretch + 1, x));
            float kh = k - stretch * 0.25f;
            g.setColor(Color.WHITE);
            g.fill(new RoundRectangle2D.Float(x, y + AcctKit.s(3) + (k - kh) / 2f, k + stretch, kh, kh, kh));
            g.setFont(getFont());
            g.setColor(AcctKit.SUB);
            FontMetrics fm = g.getFontMetrics();
            g.drawString(text, sw + AcctKit.s(10), getHeight() / 2 + (fm.getAscent() - fm.getDescent()) / 2);
            g.dispose();
        }
    }

    /** Crop window with a round frame: drag to move, scroll or slide to zoom. */
    private static final class AvatarCrop {
        private static java.awt.image.BufferedImage result;

        static java.awt.image.BufferedImage open(Window owner, java.awt.image.BufferedImage img, Color banner) {
            result = null;
            BigPopup.InDialog d = AcctKit.dialog(owner, "Crop photo", true);   // drawn inside the app
            JPanel body = AcctKit.column(AcctKit.s(22), AcctKit.s(28));
            // a square picture frame like the game's "Crop picture", with a round window
            CropView view = new CropView(img, AcctKit.s(400));
            ZoomSlider slider = new ZoomSlider(view);
            view.onZoomChanged = slider::repaint;
            JPanel viewRow = AcctKit.clear(new FlowLayout(FlowLayout.CENTER, 0, 0));
            viewRow.add(view);
            body.add(AcctKit.row(viewRow, AcctKit.s(400)));
            body.add(AcctKit.gapV(18));
            body.add(AcctKit.row(slider, AcctKit.s(28)));
            body.add(AcctKit.gapV(8));
            JLabel hint = new JLabel("Drag to move \u00B7 Scroll or slide to zoom", SwingConstants.CENTER);
            hint.setFont(AcctKit.ui(13, 500));
            hint.setForeground(AcctKit.MUTED);
            body.add(AcctKit.row(hint, AcctKit.s(20)));
            body.add(AcctKit.gapV(20));
            AcctKit.KButton cancel = new AcctKit.KButton("Cancel", AcctKit.Look.SECONDARY);
            cancel.addActionListener(e -> {
                SoundManager.playExtraSound(SoundManager.BACK);
                d.dispose();
            });
            AcctKit.KButton save = new AcctKit.KButton("Use photo", AcctKit.Look.PRIMARY);
            save.addActionListener(e -> {
                SoundManager.playExtraSound("tap.wav");
                result = view.crop(512);
                d.dispose();
            });
            body.add(AcctKit.row(AcctKit.pair(cancel, save), AcctKit.s(52)));
            AcctKit.Cover cover = new AcctKit.Cover("Crop photo", banner, COVER);
            cover.addRight(AcctKit.Ico.X, "Close", d::dispose);
            d.setContentPane(new AcctKit.Shell(AcctKit.s(560), cover, body, null, 0, 0));
            AcctKit.escCloses(d);
            AcctKit.fit(d);
            d.setLocationRelativeTo(owner);
            d.setVisible(true);
            return result;
        }
    }

    private static final class CropView extends JComponent {
        private final java.awt.image.BufferedImage img;
        private final int size;
        private final int ring;       // crop circle diameter
        private float zoom = 1f;      // 1 = picture just covers the circle
        static final float MAX_ZOOM = 4f;
        private float cx;             // image point shown at the view centre
        private float cy;
        private Point dragFrom;
        Runnable onZoomChanged;

        CropView(java.awt.image.BufferedImage img, int size) {
            this.img = img;
            this.size = size;
            // the round window sits just inside the square frame
            this.ring = size - AcctKit.s(40);
            cx = img.getWidth() / 2f;
            cy = img.getHeight() / 2f;
            Dimension dim = new Dimension(size, size);
            setPreferredSize(dim);
            setMinimumSize(dim);
            setMaximumSize(dim);
            setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
            MouseAdapter m = new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) { dragFrom = e.getPoint(); }
                @Override public void mouseReleased(MouseEvent e) { dragFrom = null; }
                @Override public void mouseDragged(MouseEvent e) {
                    if (dragFrom == null) return;
                    float sc = scale();
                    cx -= (e.getX() - dragFrom.x) / sc;
                    cy -= (e.getY() - dragFrom.y) / sc;
                    dragFrom = e.getPoint();
                    clampCentre();
                    repaint();
                }
                @Override public void mouseWheelMoved(MouseWheelEvent e) {
                    setZoom(zoom * (float) Math.pow(1.12, -e.getPreciseWheelRotation()));
                }
            };
            addMouseListener(m);
            addMouseMotionListener(m);
            addMouseWheelListener(m);
        }

        // screen pixels per image pixel
        private float scale() {
            float cover = Math.max(ring / (float) img.getWidth(), ring / (float) img.getHeight());
            return cover * zoom;
        }

        float zoom() {
            return zoom;
        }

        void setZoom(float z) {
            zoom = Math.max(1f, Math.min(MAX_ZOOM, z));
            clampCentre();
            repaint();
            if (onZoomChanged != null) onZoomChanged.run();
        }

        // keep the circle fully covered by the picture
        private void clampCentre() {
            float half = ring / 2f / scale();
            cx = Math.max(half, Math.min(img.getWidth() - half, cx));
            cy = Math.max(half, Math.min(img.getHeight() - half, cy));
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            int w = getWidth();
            int h = getHeight();
            RoundRectangle2D frame = new RoundRectangle2D.Float(0, 0, w, h, AcctKit.s(24), AcctKit.s(24));
            g.setColor(new Color(36, 34, 44));
            g.fill(frame);
            Graphics2D gi = (Graphics2D) g.create();
            gi.clip(frame);
            float sc = scale();
            float dx = w / 2f - cx * sc;
            float dy = h / 2f - cy * sc;
            int iw = Math.round(img.getWidth() * sc), ih = Math.round(img.getHeight() * sc);
            // see-through pictures sit on white, the same as they're saved
            gi.setColor(Color.WHITE);
            gi.fillRect(Math.round(dx), Math.round(dy), iw, ih);
            gi.drawImage(img, Math.round(dx), Math.round(dy), iw, ih, null);
            // dim everything outside the round window
            java.awt.geom.Area outside = new java.awt.geom.Area(frame);
            float r0x = (w - ring) / 2f;
            float r0y = (h - ring) / 2f;
            Ellipse2D window = new Ellipse2D.Float(r0x, r0y, ring, ring);
            outside.subtract(new java.awt.geom.Area(window));
            gi.setColor(new Color(0, 0, 0, 150));
            gi.fill(outside);
            gi.setColor(Color.WHITE);
            gi.setStroke(new BasicStroke(AcctKit.sf(3f)));
            gi.draw(window);
            gi.dispose();
            g.dispose();
        }

        // The circle's contents as a square picture (shown clipped round).
        java.awt.image.BufferedImage crop(int outSize) {
            float sc = scale();
            float half = ring / 2f / sc;
            float sx = cx - half;
            float sy = cy - half;
            float sw = half * 2f;
            // flat (no see-through parts): a transparent picture used to show up black in games
            java.awt.image.BufferedImage out = new java.awt.image.BufferedImage(
                    outSize, outSize, java.awt.image.BufferedImage.TYPE_INT_RGB);
            Graphics2D g = out.createGraphics();
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, outSize, outSize);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(img, 0, 0, outSize, outSize,
                    Math.round(sx), Math.round(sy), Math.round(sx + sw), Math.round(sy + sw), null);
            g.dispose();
            return out;
        }
    }

    /** Zoom slider: a zoom-out icon, the track with a round knob, a zoom-in icon. */
    private static final class ZoomSlider extends JComponent {
        private final CropView view;

        ZoomSlider(CropView view) {
            this.view = view;
            setPreferredSize(new Dimension(AcctKit.s(440), AcctKit.s(28)));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            MouseAdapter m = new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) { drag(e.getX()); }
                @Override public void mouseDragged(MouseEvent e) { drag(e.getX()); }
            };
            addMouseListener(m);
            addMouseMotionListener(m);
        }

        private int trackX0() { return AcctKit.s(34); }
        private int trackX1() { return getWidth() - AcctKit.s(34); }

        private void drag(int x) {
            float t = (x - trackX0()) / (float) Math.max(1, trackX1() - trackX0());
            t = Math.max(0f, Math.min(1f, t));
            view.setZoom(1f + t * (CropView.MAX_ZOOM - 1f));
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            int cy = getHeight() / 2;
            int x0 = trackX0();
            int x1 = trackX1();
            float is = AcctKit.s(20);
            AcctKit.Ico.ZOOM_OUT.paint(g, 0, cy - is / 2f, is, AcctKit.MUTED, 1.9f);
            AcctKit.Ico.ZOOM_IN.paint(g, getWidth() - is, cy - is / 2f, is, AcctKit.MUTED, 1.9f);
            int th = AcctKit.s(6);
            g.setColor(AcctKit.LINE);
            g.fillRoundRect(x0, cy - th / 2, x1 - x0, th, th, th);
            float t = (view.zoom() - 1f) / (CropView.MAX_ZOOM - 1f);
            int kx = Math.round(x0 + (x1 - x0) * t);
            g.setColor(AcctKit.GOLD);
            g.fillRoundRect(x0, cy - th / 2, Math.max(th, kx - x0), th, th, th);
            int kd = AcctKit.s(22);
            g.setColor(new Color(0, 0, 0, 40));
            g.fillOval(kx - kd / 2, cy - kd / 2 + AcctKit.s(1), kd, kd);
            g.setColor(Color.WHITE);
            g.fillOval(kx - kd / 2, cy - kd / 2, kd, kd);
            g.setColor(AcctKit.EDGE);
            g.drawOval(kx - kd / 2, cy - kd / 2, kd, kd);
            g.dispose();
        }
    }

    /** Profile name that works as the Edit Profile button. */
    private static final class EditableName extends JComponent {
        private final String name;
        private final Fader hover = new Fader(this);

        EditableName(String name, Runnable onEdit) {
            this.name = name;
            setFont(AcctKit.display(30));
            FontMetrics fm = getFontMetrics(getFont());
            Dimension dim = new Dimension(fm.stringWidth(name) + s(48), fm.getAscent() + fm.getDescent() - AcctKit.s(8));
            setPreferredSize(dim);
            setMinimumSize(dim);
            setMaximumSize(dim);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText("Edit profile");
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover.set(true); }
                @Override public void mouseExited(MouseEvent e) { hover.set(false); }
                @Override public void mouseClicked(MouseEvent e) { onEdit.run(); }
            });
        }

        /** White on a dark banner, black on a light one (by how light the banner's colour is). */
        private Color inkOnBanner() {
            AcctKit.Shell sh = (AcctKit.Shell) SwingUtilities.getAncestorOfClass(AcctKit.Shell.class, this);
            if (sh == null) return AcctKit.INK;
            Color b = AcctKit.mix(sh.cover.base(), Color.WHITE, 0.15f);    // (the pattern's average)
            double light = 0.299 * b.getRed() + 0.587 * b.getGreen() + 0.114 * b.getBlue();
            return light > 165 ? AcctKit.INK : Color.WHITE;
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            g.setFont(getFont());
            FontMetrics fm = g.getFontMetrics();
            int baseline = fm.getAscent() - AcctKit.s(4);
            Color ink = inkOnBanner();
            g.setColor(ink);                         // (it sits on the banner)
            g.drawString(name, 0, baseline);
            float h = hover.value();
            if (h > 0.001f) {
                // pencil just right of the name, sliding in a touch as it fades
                int tw = fm.stringWidth(name);
                float px = tw + s(14) + (1f - h) * s(-6);
                float py = baseline - fm.getAscent() * 0.36f; // middle of the capital letters
                Graphics2D gp = (Graphics2D) g.create();
                gp.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, h));
                gp.translate(px + s(12), py);
                gp.scale(S * 1.05f, S * 1.05f);
                gp.rotate(Math.toRadians(-45));
                gp.setColor(ink);                         // same colour as the name
                gp.fill(new RoundRectangle2D.Float(-14, -5, 20, 10, 3, 3));
                java.awt.geom.Path2D.Float tip = new java.awt.geom.Path2D.Float();
                tip.moveTo(6, -5);
                tip.lineTo(15, 0);
                tip.lineTo(6, 5);
                tip.closePath();
                gp.fill(tip);
                gp.setColor(Color.WHITE.equals(ink) ? UiTheme.raw(0, 0, 0, 70) : UiTheme.raw(255, 255, 255, 140));
                gp.fillRect(-10, -5, 2, 10);
                gp.dispose();
                // soft underline under the name
                g.setColor(UiTheme.raw(GOLD.getRed(), GOLD.getGreen(), GOLD.getBlue(), Math.round(200 * h)));
                g.setStroke(new BasicStroke(2f * S, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                int uy = baseline + Math.round(fm.getDescent() * 0.5f);
                g.drawLine(0, uy, Math.round(tw * h), uy);
            }
            g.dispose();
        }
    }

    /** Dark pill: "ELO" small over the big rating. */
    private static final class EloBadge extends JComponent {
        private final int elo;

        EloBadge(int elo) {
            this.elo = elo;
            setPreferredSize(new Dimension(s(112), s(80)));
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            int w = getWidth();
            int h = getHeight();
            g.setColor(TEXT_DARK);
            g.fillRoundRect(0, 0, w, h, s(20), s(20));
            g.setFont(MainMenu.variantDisplayFont(sf(15f)));
            g.setColor(GOLD_LIGHT);
            FontMetrics small = g.getFontMetrics();
            g.drawString("ELO", (w - small.stringWidth("ELO")) / 2, s(24));
            g.setFont(MainMenu.variantDisplayFont(sf(32f)));
            g.setColor(Color.WHITE);
            FontMetrics big = g.getFontMetrics();
            String v = String.valueOf(elo);
            g.drawString(v, (w - big.stringWidth(v)) / 2, h - s(14));
            g.dispose();
        }
    }

    private static final class StatTile extends JComponent {
        private final String value;
        private final String label;
        private final Color valueColor;

        StatTile(String value, String label, Color valueColor) {
            this.value = value;
            this.label = label;
            this.valueColor = valueColor;
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            int w = getWidth();
            int h = getHeight();
            g.setColor(UiTheme.c(Color.WHITE));
            g.fillRoundRect(0, 0, w - 1, h - 1, s(20), s(20));
            g.setColor(CARD_BORDER);
            g.setStroke(new BasicStroke(1.3f));
            g.drawRoundRect(1, 1, w - 3, h - 3, s(20), s(20));
            // big number, label under it: the pair centred in the tile
            Font big = MainMenu.variantDisplayFont(sf(56f)), small = MainMenu.variantDisplayFont(sf(19f));
            FontMetrics fm = g.getFontMetrics(big), sm = g.getFontMetrics(small);
            int numH = fm.getAscent() - fm.getDescent() / 2, gapY = s(12), labH = sm.getAscent();
            int top = (h - (numH + gapY + labH)) / 2;
            g.setFont(big);
            g.setColor(valueColor == GREEN_EDGE ? winGreen() : valueColor == RED_EDGE ? lossRed() : valueColor);
            g.drawString(value, (w - fm.stringWidth(value)) / 2, top + numH);
            g.setFont(small);
            g.setColor(TEXT_MUTED);
            g.drawString(label, (w - sm.stringWidth(label)) / 2, top + numH + gapY + labH);
            g.dispose();
        }
    }

    /**
     * Win rate: the percentage, and a bar split into wins (green), draws (grey) and losses
     * (red), glossy, growing in from the left when the page opens.
     */
    private static final class WinRateBar extends JComponent {
        private final int wins, draws, losses;
        private float grow = 0f;               // 0..1, the bar sliding in
        private long born;
        private final Timer anim;
        private Font headFont, pctFont, noneFont;
        private float fontScale = -1f;

        /** The number on the right as it counts up (whole percent), and where it's headed. */
        private int shown, target;
        private boolean started;

        /**
         * {@code previous} is the bar this one replaces (the page is rebuilt when fresh stats
         * arrive): the count carries on from where that one was, instead of starting over.
         * {@code animate} false (or a finished previous) shows it full straight away.
         */
        WinRateBar(int wins, int draws, int losses, WinRateBar previous, boolean animate) {
            this.wins = wins;
            this.draws = draws;
            this.losses = losses;
            int games = wins + draws + losses;
            target = games == 0 ? 0 : Math.round(100f * wins / games);
            // the one before was still counting (or hadn't started yet): carry on from its number
            boolean carry = previous != null && (previous.anim.isRunning()
                    || (!previous.started && previous.shown != previous.target));
            if (previous != null) previous.anim.stop();
            if (carry) shown = Math.min(previous.shown, target);
            else if (animate && previous == null && target > 0) shown = 0;
            else shown = target;
            updateGrow();
            // one number at a time, every number from 1 up -- never skipping ahead
            anim = new Timer(12, e -> {
                if (shown < target) shown++;
                else if (shown > target) shown--;
                updateGrow();
                repaint();
                if (shown == target) ((Timer) e.getSource()).stop();
            });
            anim.setCoalesce(false);
            anim.setInitialDelay(carry && previous.started ? 0 : 160);
            // it counts once it's really on screen (the popup's own opening is a still picture)
            Runnable go = () -> {
                if (started || shown == target) return;
                started = true;
                anim.start();
            };
            addHierarchyListener(e -> {
                if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0 && isShowing()) go.run();
            });
        }

        private void updateGrow() {
            grow = target == 0 ? 1f : Math.max(0f, Math.min(1f, shown / (float) target));
        }

        private void fonts() {
            float k = sf(1f);
            if (k == fontScale && headFont != null) return;
            fontScale = k;
            headFont = MainMenu.variantDisplayFont(sf(21f));
            pctFont = MainMenu.variantDisplayFont(sf(26f));
            noneFont = UiFonts.subtext(sf(19f));
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            int games = wins + draws + losses;
            boolean none = games == 0;
            int percent = none ? 0 : Math.round(100f * wins / games);

            // the heading line: Win rate ............ 62%
            g.setFont(AcctKit.ui(14, 600));
            FontMetrics fm = g.getFontMetrics();
            int base = fm.getAscent();
            g.setColor(AcctKit.SUB);
            g.drawString("Win rate", 0, base);
            String right = none ? "No games yet" : shown + "%";
            g.setFont(none ? AcctKit.ui(14, 400) : AcctKit.ui(14, 700));
            g.setColor(none ? AcctKit.MUTED : AcctKit.INK);
            FontMetrics rm = g.getFontMetrics();
            g.drawString(right, w - rm.stringWidth(right), base);

            // the bar: wins, draws, losses, with a hair of white between them
            int barH = AcctKit.s(8);
            int barY = h - barH - AcctKit.s(2);
            java.awt.geom.RoundRectangle2D track = new java.awt.geom.RoundRectangle2D.Float(0, barY, w, barH, barH, barH);
            g.setColor(AcctKit.LINE);
            g.fill(track);
            if (!none) {
                Shape clip = g.getClip();
                g.clip(track);
                float shownW = w * grow;
                float x = 0;
                Color[] parts = {AcctKit.GREEN, AcctKit.DRAW, AcctKit.LOSS};
                int[] counts = {wins, draws, losses};
                for (int i = 0; i < 3; i++) {
                    if (counts[i] == 0) continue;
                    float pw = w * counts[i] / (float) games;
                    float visible = Math.min(pw, Math.max(0, shownW - x));
                    if (visible > 0) {
                        g.setColor(parts[i]);
                        g.fill(new java.awt.geom.Rectangle2D.Float(x, barY, visible, barH));
                    }
                    x += pw;
                    if (x < shownW && x < w - 1) {
                        g.setColor(Color.WHITE);
                        g.fill(new java.awt.geom.Rectangle2D.Float(x - AcctKit.sf(1), barY, AcctKit.sf(2), barH));
                    }
                }
                g.setClip(clip);
            }
            g.dispose();
        }
    }

    /** The app's close X (AnalysisTheme.CloseButton), in its light look, sized for this popup. */
    private static AnalysisTheme.CloseButton closeButton() {
        AnalysisTheme.CloseButton c = new AnalysisTheme.CloseButton(true, "Close", null);
        c.setPreferredSize(new Dimension(s(58), s(58)));
        return c;
    }
}
