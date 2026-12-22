import javax.swing.*;
import java.awt.*;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.event.HierarchyEvent;
import java.awt.geom.RoundRectangle2D;

/**
 * "You're banned from Join Game / You're muted": the panel that says what happened, why,
 * for how long (counting down), and where to appeal.
 *
 * <p>It shows once when a new punishment is found (the first time the game is opened, or
 * the moment it's given while playing); after that, as a reminder each time the
 * Multiplayer screen is opened while a ban or mute is still on; and when a banned player
 * taps the locked Join Game.
 */
final class SanctionPanel {
    private SanctionPanel() { }

    private static boolean showing;
    private static boolean renameAsked;

    /** The app window, if it's up. */
    static MainMenu appWindow() {
        for (java.awt.Frame f : java.awt.Frame.getFrames()) if (f instanceof MainMenu && f.isShowing()) return (MainMenu) f;
        return null;
    }

    /**
     * A new punishment since last time (or a name to change): say so, once. Not in the
     * middle of a game (the chat shows a mute there): it waits until the game is left.
     */
    static void showIfNew() {
        MainMenu anchor = appWindow();
        if (anchor == null || showing || anchor.gameOnScreen()) {
            Timer again = new Timer(4000, e -> showIfNew());
            again.setRepeats(false);
            if (Sanctions.unseen() != null || Sanctions.mustRename() && !renameAsked) again.start();
            return;
        }
        if (Sanctions.mustRename() && !renameAsked) {
            renameAsked = true;
            askForNewName(anchor);
        }
        Sanctions.Sanction s = Sanctions.unseen();
        if (s == null) return;
        Sanctions.markSeen(s);
        show(anchor, s);
    }

    /** Opening Multiplayer: a reminder of a ban or mute still on. */
    static void remind(Window anchor) {
        Sanctions.Sanction s = Sanctions.active(Offense.Kind.BAN);
        if (s == null) s = Sanctions.active(Offense.Kind.MUTE);
        if (s != null) show(anchor, s);
    }

    /** Tapped the locked Join Game. */
    static void showBan(Window anchor) {
        Sanctions.Sanction s = Sanctions.active(Offense.Kind.BAN);
        if (s != null) show(anchor, s);
    }

    /** The panel for one punishment. Blocks until closed. */
    static void show(Component anchor, Sanctions.Sanction s) {
        if (showing || s == null) return;
        showing = true;
        try {
            String title, message;
            AcctKit.Ico icon;
            switch (s.kind) {
                case BAN:
                    title = "Banned from Join Game";
                    message = "You can't search for games right now. Private games and challenging your friends still work.";
                    icon = AcctKit.Ico.BAN;
                    break;
                case MUTE:
                    title = "You're muted";
                    message = "You can't chat or send friend requests right now. You can still play, and challenge your friends.";
                    icon = AcctKit.Ico.MUTE;
                    break;
                case NO_REPORTS:
                    title = "Reports paused";
                    message = "You can't report players right now.";
                    icon = AcctKit.Ico.PAUSE;
                    break;
                case NO_REQUESTS:
                    title = "Friend requests paused";
                    message = "You can't send friend requests or challenges right now.";
                    icon = AcctKit.Ico.PAUSE;
                    break;
                default:
                    title = "This is a warning";
                    message = "Nothing changes for now, but doing it again can lead to a mute or a ban.";
                    icon = AcctKit.Ico.ALERT;
            }
            if (s.rename) message += " Your profile name was reset: pick a new one in your account.";
            if (s.resetRating) message += " Your rating was reset to 200.";
            if (s.removePicture) message += " Your profile picture was removed.";
            boolean warning = s.kind == Offense.Kind.WARNING;
            Window owner = anchor instanceof Window ? (Window) anchor : SwingUtilities.getWindowAncestor(anchor);
            BigPopup.InDialog d = AcctKit.dialog(owner, title, true);
            JPanel body = AcctKit.column(AcctKit.s(58), AcctKit.s(28));
            body.add(AcctKit.heading(title, 32));
            body.add(AcctKit.gapV(6));
            body.add(AcctKit.sub(message, 430));
            body.add(AcctKit.gapV(16));

            // the reason, and which step of that rule's ladder this was
            JPanel tags = AcctKit.clear(new FlowLayout(FlowLayout.LEFT, AcctKit.s(10), 0));
            tags.add(new AcctKit.Tag(s.reason(), warning ? AcctKit.Tag.Tone.GOLD : AcctKit.Tag.Tone.RED, true));
            String step = stepText(s);
            if (step != null) {
                JLabel st = new JLabel(step);
                st.setFont(AcctKit.ui(13, 400));
                st.setForeground(AcctKit.MUTED);
                tags.add(st);
            }
            ((FlowLayout) tags.getLayout()).setHgap(AcctKit.s(10));
            tags.setBorder(new javax.swing.border.EmptyBorder(0, -AcctKit.s(10), 0, 0));
            body.add(AcctKit.row(tags));
            body.add(AcctKit.gapV(16));

            if (warning) {
                body.add(new AcctKit.Callout(AcctKit.Callout.Kind.WARN, AcctKit.Ico.INFO,
                        "Please keep to the chat rules. Warnings and punishments count for a while, "
                                + "then drop off your history.", 430));
            } else {
                body.add(new TimeLeft(s));
            }
            body.add(AcctKit.gapV(10));
            Offense o = s.offenseOrNull();
            if (warning) {
                body.add(detail("Given", Sanctions.endDate(s.start)));
                body.add(detail("Clears from history", o == null || o.weight == Offense.Weight.SERIOUS
                        ? "Stays on your history" : Sanctions.endDate(s.start + o.weight.countsFor).replaceAll(", \\d\\d:\\d\\d$", "")));
            } else {
                body.add(detail("Started", Sanctions.endDate(s.start)));
                body.add(detail("Ends", Sanctions.endDate(s.until)));
            }
            body.add(AcctKit.gapV(18));

            AcctKit.KButton appeal = new AcctKit.KButton("Appeal", AcctKit.Look.SECONDARY);
            appeal.setEnabled(false);                             // appeals open in a later update
            appeal.setToolTipText("Appeals open in a future update");
            AcctKit.KButton ok = new AcctKit.KButton(warning ? "Got it" : "OK", AcctKit.Look.PRIMARY);
            ok.addActionListener(e -> d.dispose());
            body.add(AcctKit.row(AcctKit.pair(appeal, ok), AcctKit.s(52)));

            AcctKit.Cover cover = new AcctKit.Cover("Notice", warning ? AcctKit.BANNER_GOLD : AcctKit.BANNER_RED, AcctKit.s(96));
            cover.addRight(AcctKit.Ico.X, "Close", d::dispose);
            d.setContentPane(new AcctKit.Shell(AcctKit.s(520), cover, body,
                    new AcctKit.Badge(icon, warning ? AcctKit.GOLD_DEEP : AcctKit.RED).wiggleOnce(), AcctKit.s(20), AcctKit.s(48)));
            AcctKit.escCloses(d);
            d.getRootPane().setDefaultButton(ok);
            AcctKit.fit(d);
            d.setLocationRelativeTo(owner);
            d.setVisible(true);
        } finally {
            showing = false;
        }
    }

    /** "Step 2 of 4": where this punishment sits on its rule's ladder (null if it can't be told). */
    static String stepText(Sanctions.Sanction s) {
        Offense o = s.offenseOrNull();
        if (o == null) return null;
        int steps = o.steps().size();
        int n = 0;
        for (Sanctions.Sanction p : Sanctions.myHistory()) {
            if (!o.id.equals(p.offenseId) || p.start > s.start) continue;
            if (o.weight == Offense.Weight.SERIOUS || s.start - p.start <= o.weight.countsFor) n++;
        }
        n = Math.max(1, Math.min(steps, n));
        return "Step " + n + " of " + steps;
    }

    /** A "label .... value" line with a hairline above it. */
    private static JComponent detail(String label, String value) {
        JPanel r = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics g) {
                g.setColor(AcctKit.LINE);
                g.fillRect(0, 0, getWidth(), Math.max(1, AcctKit.s(1)));
            }
        };
        r.setOpaque(false);
        r.putClientProperty(PopupCentring.KEEP_ALIGNMENT, Boolean.TRUE);
        r.setBorder(new javax.swing.border.EmptyBorder(AcctKit.s(9), 0, AcctKit.s(9), 0));
        JLabel l = new JLabel(label);
        l.setFont(AcctKit.ui(14, 400));
        l.setForeground(AcctKit.MUTED);
        JLabel v = new JLabel(value);
        v.setFont(AcctKit.ui(14, 600));
        v.setForeground(AcctKit.INK);
        r.add(l, BorderLayout.WEST);
        r.add(v, BorderLayout.EAST);
        return AcctKit.row(r);
    }

    /**
     * The time left, counting down: one big "0:58:12" under a day, days / hours / minutes /
     * seconds tiles for longer, "Permanent" for a punishment that doesn't end.
     */
    /**
     * Redraws {@code c} exactly when the countdown's second changes. (A plain one-second timer
     * drifts against the clock, so now and then two seconds passed between redraws and the
     * count jumped by two.)
     */
    private static Timer secondTicker(Sanctions.Sanction s, JComponent c) {
        long[] shown = {-1};
        Timer t = new Timer(50, ev -> {
            long sec = Math.max(0, s.until - System.currentTimeMillis()) / 1000;
            if (sec != shown[0]) {
                shown[0] = sec;
                c.repaint();
            }
        });
        t.setCoalesce(true);
        return t;
    }

    private static final class TimeLeft extends JComponent {
        private final Sanctions.Sanction s;
        private Timer tick;

        /** Digits that change roll up: the old one slides out the top, the new one in from below. */
        private final String[] now = new String[4], before = new String[4];
        private final AcctKit.Tween roll = new AcctKit.Tween(this).ease(AcctKit::easeOutBack);

        private void note(int slot, String v) {
            if (now[slot] == null) {
                now[slot] = v;
            } else if (!v.equals(now[slot])) {
                before[slot] = now[slot];
                now[slot] = v;
                roll.set(0f);
                roll.to(1f, 380);
            }
        }

        /** Draws v at (x, base), each changed character rolling in from below. */
        private void rolled(Graphics2D g, int slot, String v, float x, float base, float lineH) {
            String old = before[slot];
            float t = roll.value();
            FontMetrics fm = g.getFontMetrics();
            float cx = x;
            for (int i = 0; i < v.length(); i++) {
                String ch = v.substring(i, i + 1);
                boolean changed = t < 1f && old != null && old.length() == v.length() && old.charAt(i) != v.charAt(i);
                if (changed) {
                    Graphics2D gc = (Graphics2D) g.create();
                    float up = lineH * t;
                    Color ink = gc.getColor();
                    float fade = Math.max(0f, Math.min(1f, 1f - t));
                    gc.setColor(new Color(ink.getRed(), ink.getGreen(), ink.getBlue(), Math.round(ink.getAlpha() * fade)));
                    gc.drawString(old.substring(i, i + 1), cx, base - up);
                    gc.setColor(ink);
                    gc.drawString(ch, cx, base + lineH - up);
                    gc.dispose();
                } else {
                    g.drawString(ch, cx, base);
                }
                cx += fm.stringWidth(ch);
            }
        }

        TimeLeft(Sanctions.Sanction s) {
            this.s = s;
            setAlignmentX(Component.LEFT_ALIGNMENT);
            int h = AcctKit.s(s.until >= Sanctions.PERMANENT || s.until - System.currentTimeMillis() < Offense.DAY ? 86 : 72);
            setPreferredSize(new Dimension(AcctKit.s(300), h));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, h));
            addHierarchyListener(e -> {
                if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) == 0) return;
                if (isShowing() && s.until < Sanctions.PERMANENT) {
                    if (tick == null) tick = secondTicker(s, this);
                    tick.start();
                } else if (tick != null) {
                    tick.stop();
                }
            });
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = AcctKit.quality(g0);
            int w = getWidth(), h = getHeight();
            Color tint = AcctKit.RED_SOFT, ink = AcctKit.RED_TEXT;
            long left = Math.max(0, s.until - System.currentTimeMillis());
            if (s.until >= Sanctions.PERMANENT || left < Offense.DAY) {
                g.setColor(tint);
                g.fill(new RoundRectangle2D.Float(0, 0, w, h, AcctKit.s(32), AcctKit.s(32)));
                g.setFont(AcctKit.ui(11, 700));
                FontMetrics lm = g.getFontMetrics();
                String l = "T I M E   L E F T";
                g.setColor(ink);
                g.drawString(l, (w - lm.stringWidth(l)) / 2f, AcctKit.s(24));
                String v = s.until >= Sanctions.PERMANENT ? "Permanent" : String.format("%d:%02d:%02d",
                        left / Offense.HOUR, (left % Offense.HOUR) / Offense.MIN, (left % Offense.MIN) / 1000);
                g.setFont(AcctKit.display(40));
                FontMetrics vm = g.getFontMetrics();
                g.setColor(AcctKit.INK);
                note(0, v);
                Graphics2D gv = (Graphics2D) g.create();
                gv.clip(new Rectangle(0, AcctKit.s(30), w, h - AcctKit.s(30) - AcctKit.s(4)));
                rolled(gv, 0, v, (w - vm.stringWidth(v)) / 2f, h - AcctKit.s(14), vm.getAscent());
                gv.dispose();
            } else {
                long[] parts = {left / Offense.DAY, (left % Offense.DAY) / Offense.HOUR,
                        (left % Offense.HOUR) / Offense.MIN, (left % Offense.MIN) / 1000};
                String[] names = {"DAYS", "HOURS", "MINS", "SECS"};
                int gap = AcctKit.s(8), cw = (w - gap * 3) / 4;
                for (int i = 0; i < 4; i++) {
                    int x = i * (cw + gap);
                    g.setColor(tint);
                    g.fill(new RoundRectangle2D.Float(x, 0, cw, h, AcctKit.s(28), AcctKit.s(28)));
                    String v = i == 0 ? String.valueOf(parts[0]) : String.format("%02d", parts[i]);
                    g.setFont(AcctKit.display(30));
                    FontMetrics vm = g.getFontMetrics();
                    g.setColor(AcctKit.INK);
                    note(i, v);
                    Graphics2D gv = (Graphics2D) g.create();
                    gv.clip(new Rectangle(x, AcctKit.s(6), cw, AcctKit.s(42)));
                    rolled(gv, i, v, x + (cw - vm.stringWidth(v)) / 2f, AcctKit.s(40), vm.getAscent());
                    gv.dispose();
                    g.setFont(AcctKit.ui(11, 600));
                    FontMetrics lm = g.getFontMetrics();
                    g.setColor(ink);
                    g.drawString(names[i], x + (cw - lm.stringWidth(names[i])) / 2f, h - AcctKit.s(12));
                }
            }
            g.dispose();
        }
    }

    /** The name was reset for breaking the rules: pick a new one before going on. */
    private static void askForNewName(Window anchor) {
        AccountApiClient.Session session = AccountSession.get();
        if (session == null) return;
        String old = session.profile() == null ? null : session.profile().profileName();
        BigPopup.InDialog d = AcctKit.dialog(anchor, "Pick a new name", true);
        JPanel body = AcctKit.column(AcctKit.s(58), AcctKit.s(28));
        body.add(AcctKit.heading("Pick a new name", 32));
        body.add(AcctKit.gapV(6));
        body.add(AcctKit.sub((old == null || old.isBlank() ? "Your profile name"
                : "Your name <b style='color:#595959'>\"" + AcctKit.esc(old) + "\"</b>")
                + " broke the rules, so it was reset. Choose the name other players will see.", 430));
        body.add(AcctKit.gapV(18));
        AcctKit.KField box = new AcctKit.KField("Your new name", null, false);
        FieldCheck.attach(box, t -> {
            if (NameRules.inappropriateWord(t) != null) return "Swear or offensive word";
            if (NameRules.isReserved(t)) return "Reserved name";
            if (Sanctions.isResetName(t)) return "That's the name that was reset";
            return null;
        }, t -> NameRules.profileNameProblem(t) == null ? null : "2-30 characters, with a letter or number");
        AcctKit.ProblemNote problem = new AcctKit.ProblemNote();
        box.putClientProperty(FieldCheck.HINT_LABEL, problem);
        body.add(AcctKit.fieldBlock("New name", box, null, problem));
        body.add(AcctKit.gapV(6));
        AcctKit.Note keep = new AcctKit.Note();
        String username = session.profile() == null ? null : session.profile().username();
        keep.show(AcctKit.Note.Kind.MUTED, username == null ? "Your username stays the same."
                : "Your username @" + username + " stays the same.");
        body.add(keep);
        body.add(AcctKit.gapV(18));
        AcctKit.KButton save = new AcctKit.KButton("Save name", AcctKit.Look.PRIMARY);
        Runnable go = () -> {
            String n = box.getText().trim();
            if (NameRules.profileNameProblem(n) != null || FieldCheck.problemNow(box) != null) {
                FieldCheck.problemNow(box);
                return;
            }
            save.setEnabled(false);
            save.setText("Saving\u2026");
            new SwingWorker<String, Void>() {
                @Override protected String doInBackground() {
                    try {
                        AccountSession.updateProfile(new AccountApiClient().updateProfileName(session.token(), n));
                        Sanctions.renamed();
                        return null;
                    } catch (Exception e) {
                        return Friendly.of(e, "Couldn't save it. Try again.");
                    }
                }
                @Override protected void done() {
                    String bad;
                    try { bad = get(); } catch (Exception e) { bad = "Couldn't save it. Try again."; }
                    if (bad == null) { d.dispose(); return; }
                    save.setEnabled(true);
                    save.setText("Save name");
                    problem.setText(bad);
                }
            }.execute();
        };
        save.addActionListener(e -> go.run());
        box.addActionListener(e -> go.run());
        body.add(AcctKit.row(save, AcctKit.s(52)));
        AcctKit.Cover cover = new AcctKit.Cover("Account", AccountPopup.myBannerColor(), AcctKit.s(96));
        d.setContentPane(new AcctKit.Shell(AcctKit.s(520), cover, body,
                new AcctKit.Badge(AcctKit.Ico.EDIT, AcctKit.GOLD_DEEP), AcctKit.s(20), AcctKit.s(48)));
        AcctKit.fit(d);
        d.setLocationRelativeTo(anchor);
        SwingUtilities.invokeLater(box::requestFocusInWindow);
        d.setVisible(true);
    }

    /** The box under the message: reason, time left (counting down), end date, appeal. */
    private static final class Details extends JComponent {
        private final Sanctions.Sanction s;
        private Timer tick;

        Details(Sanctions.Sanction s) {
            this.s = s;
            setOpaque(false);
            putClientProperty(BigPopup.SCALES, Boolean.TRUE);
            // the countdown ticks while it's on screen
            addHierarchyListener(e -> {
                if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) == 0) return;
                if (isShowing() && s.kind != Offense.Kind.WARNING && s.until < Sanctions.PERMANENT) {
                    if (tick == null) tick = secondTicker(s, this);
                    tick.start();
                } else if (tick != null) {
                    tick.stop();
                }
            });
        }

        @Override
        public Dimension getPreferredSize() {
            int rows = s.kind == Offense.Kind.WARNING ? 1 : 3;
            return new Dimension(980, 70 + rows * 66 + 74);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            boolean light = BigPopup.isLightCard(this);
            float u = getWidth() / 980f;
            Color box = light ? new Color(0, 0, 0, 14) : new Color(255, 255, 255, 14);
            Color edge = light ? new Color(0, 0, 0, 28) : new Color(255, 255, 255, 26);
            Color label = light ? new Color(128, 118, 104) : new Color(150, 146, 164);
            Color value = light ? new Color(40, 32, 24) : new Color(240, 238, 245);
            Color red = new Color(214, 78, 66);

            int rows = s.kind == Offense.Kind.WARNING ? 1 : 3;
            float rowH = 66 * u, pad = 34 * u;
            float boxH = pad * 2 + rowH * rows - 6 * u;
            RoundRectangle2D.Float r = new RoundRectangle2D.Float(1, 1, getWidth() - 2, boxH, 34 * u, 34 * u);
            g.setColor(box);
            g.fill(r);
            g.setColor(edge);
            g.setStroke(new BasicStroke(Math.max(1f, 2 * u)));
            g.draw(r);

            Font lf = UiFonts.subtext(30 * u);
            Font vf = MainMenu.variantDisplayFont(34 * u);
            String[][] lines = s.kind == Offense.Kind.WARNING
                    ? new String[][] {{"Reason", s.reason()}}
                    : new String[][] {
                        {"Reason", s.reason()},
                        {"Time left", Sanctions.timeLeft(s.until)},
                        {"Ends", Sanctions.endDate(s.until)}};
            float y = pad;
            for (int i = 0; i < lines.length; i++) {
                if (i > 0) {                                    // a thin line between rows
                    g.setColor(edge);
                    g.fillRect(Math.round(pad), Math.round(y - 4 * u), Math.round(getWidth() - pad * 2), Math.max(1, Math.round(2 * u)));
                }
                g.setFont(lf);
                FontMetrics lm = g.getFontMetrics();
                int base = Math.round(y + (rowH - 6 * u) / 2f + lm.getAscent() / 2f - 3 * u);
                g.setColor(label);
                g.drawString(lines[i][0], Math.round(pad), base);
                g.setFont(vf);
                FontMetrics vm = g.getFontMetrics();
                String v = fit(lines[i][1], vm, Math.round(getWidth() - pad * 2 - lm.stringWidth(lines[i][0]) - 30 * u));
                g.setColor(i == 1 ? red : value);
                g.drawString(v, Math.round(getWidth() - pad - vm.stringWidth(v)), base);
                y += rowH;
            }

            // appeal line under the box
            g.setFont(UiFonts.subtext(28 * u));
            FontMetrics am = g.getFontMetrics();
            String a1 = "Appeals open in a future update. ";
            String a2 = "";
            int aw = am.stringWidth(a1) + am.stringWidth(a2);
            int ax = (getWidth() - aw) / 2, ay = Math.round(boxH + 46 * u);
            g.setColor(label);
            g.drawString(a1, ax, ay);
            g.setColor(light ? new Color(92, 62, 190) : new Color(196, 170, 255));
            g.drawString(a2, ax + am.stringWidth(a1), ay);
            g.dispose();
        }

        private static String fit(String s, FontMetrics fm, int w) {
            if (fm.stringWidth(s) <= w) return s;
            String t = s;
            while (t.length() > 1 && fm.stringWidth(t + "…") > w) t = t.substring(0, t.length() - 1);
            return t + "…";
        }
    }

    /** Opens the panel on the UI thread, never twice at once. */
    static void showLater(Component anchor, Sanctions.Sanction s) {
        SwingUtilities.invokeLater(() -> show(anchor, s));
    }
}
