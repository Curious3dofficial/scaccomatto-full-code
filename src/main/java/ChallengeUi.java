import javax.swing.*;
import java.util.concurrent.ThreadLocalRandom;
import java.awt.*;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;

/**
 * The look of friend challenges: the card a challenged player gets (top right), the
 * "Challenging Miguel" card the challenger waits on, and the "game scheduled" toast in the
 * bottom right corner. Only drawing and layout -- what the buttons do is up to the caller
 * (FriendsUi, OnlinePanel, ScheduledGame).
 */
final class ChallengeUi {
    private ChallengeUi() { }

    static final Color CARD = UiTheme.c(255, 253, 248);
    static final Color EDGE = UiTheme.c(224, 210, 180);
    static final Color INK = UiTheme.c(28, 22, 14);
    static final Color MUTED = UiTheme.c(130, 117, 98);
    static final Color CHIP = UiTheme.c(244, 238, 226);
    static final Color CHIP_INK = UiTheme.c(92, 78, 58);
    static final Color RED = UiTheme.c(206, 72, 62);
    static final Color GREEN = UiTheme.c(104, 160, 58);

    // ── small pieces ────────────────────────────────────────────────────────

    /** A round picture: the first letter of the name on a soft circle. */
    static JComponent avatar(String name, int size) {
        String letter = name == null || name.isBlank() ? "?" : name.trim().substring(0, 1).toUpperCase();
        JComponent c = new JComponent() {
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = quality(g0);
                int d = Math.min(getWidth(), getHeight());
                g.setColor(UiTheme.c(236, 228, 212));
                g.fill(new Ellipse2D.Float(0, 0, d - 1, d - 1));
                g.setColor(EDGE);
                g.setStroke(new BasicStroke(1.4f));
                g.draw(new Ellipse2D.Float(0.7f, 0.7f, d - 2.4f, d - 2.4f));
                g.setFont(MainMenu.variantDisplayFont(d * 0.46f));
                FontMetrics fm = g.getFontMetrics();
                g.setColor(INK);
                g.drawString(letter, (d - fm.stringWidth(letter)) / 2f, d / 2f + (fm.getAscent() - fm.getDescent()) / 2f);
                g.dispose();
            }
        };
        Dimension s = new Dimension(size, size);
        c.setPreferredSize(s);
        c.setMinimumSize(s);
        c.setMaximumSize(s);
        return c;
    }

    /** A small rounded label: "Classic", "10 min". */
    static JComponent chip(String text) {
        JLabel l = new JLabel(text) {
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = quality(g0);
                g.setColor(CHIP);
                g.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), getHeight(), getHeight()));
                g.dispose();
                super.paintComponent(g0);
            }
        };
        l.setFont(UiFonts.subtext(15f).deriveFont(Font.BOLD));
        l.setForeground(CHIP_INK);
        l.setBorder(BorderFactory.createEmptyBorder(5, 14, 5, 14));
        return l;
    }

    /** "Classic" and "10 min" side by side. */
    static JPanel chips(String variant, String timeLabel, int align) {
        JPanel row = new JPanel(new FlowLayout(align, 8, 0));
        row.setOpaque(false);
        row.add(chip(variant));
        if (timeLabel != null && !timeLabel.isBlank()) row.add(chip(niceTime(timeLabel)));
        return row;
    }

    /** "10 MIN" -> "10 min", "3 | 2" stays. */
    static String niceTime(String label) {
        return label == null ? "" : label.replace("MIN", "min").replace("SEC", "sec").replace("DAYS", "days").replace("DAY", "day");
    }

    /** The card behind both challenge cards: cream, rounded, a thin warm edge. */
    static JPanel card() {
        JPanel p = new JPanel() {
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = quality(g0);
                g.setColor(CARD);
                g.fill(new RoundRectangle2D.Float(0, 0, getWidth() - 1, getHeight() - 1, 26, 26));
                g.setColor(EDGE);
                g.draw(new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 2, getHeight() - 2, 26, 26));
                g.dispose();
            }
        };
        p.setOpaque(false);
        return p;
    }

    private static Graphics2D quality(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        return g;
    }

    private static JLabel text(String s, Font f, Color c) {
        JLabel l = new JLabel(s);
        l.setFont(f);
        l.setForeground(c);
        return l;
    }

    // ── the card a challenged player gets (top right) ──────────────────────

    /**
     * Picture and name, "challenges you", the variant and clock, then the buttons (Decline,
     * and Schedule when {@code canSchedule}, then Accept). The buttons come back in
     * {@code out}: [decline, schedule or null, accept, the button row].
     */
    /** A long name cut to fit ("Supercalifragil…"). */
    static String shortName(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }

    /**
     * {@code inGame}: Decline and Schedule (no Accept -- joining would mean walking out of
     * the game in progress); otherwise Decline and Accept. {@code canSchedule} false while
     * another game is already scheduled (then only Decline, in a game).
     */
    static JPanel incoming(String fromName, String variant, String timeLabel, boolean inGame, boolean canSchedule, Object[] out) {
        JPanel p = card();
        p.setLayout(new BorderLayout(0, 16));
        p.setBorder(BorderFactory.createEmptyBorder(20, 22, 20, 22));

        JPanel head = new JPanel(new BorderLayout(14, 0));
        head.setOpaque(false);
        head.add(avatar(fromName, 52), BorderLayout.WEST);
        JPanel words = new JPanel();
        words.setOpaque(false);
        words.setLayout(new BoxLayout(words, BoxLayout.Y_AXIS));
        JLabel name = text(shortName(fromName, 18), MainMenu.variantDisplayFont(22f), INK);
        JLabel sub = text("challenges you", UiFonts.subtext(15f), MUTED);
        words.add(Box.createVerticalGlue());
        words.add(name);
        words.add(Box.createVerticalStrut(2));
        words.add(sub);
        words.add(Box.createVerticalGlue());
        head.add(words, BorderLayout.CENTER);
        JPanel top = new JPanel(new BorderLayout(0, 12));
        top.setOpaque(false);
        top.add(head, BorderLayout.NORTH);
        JPanel ch = chips(variant, timeLabel, FlowLayout.LEFT);
        ch.setBorder(BorderFactory.createEmptyBorder(0, 58, 0, 0));      // under the name
        top.add(ch, BorderLayout.CENTER);
        p.add(top, BorderLayout.CENTER);

        PlayerCard.CardButton decline = new PlayerCard.CardButton("Decline", false);
        PlayerCard.CardButton schedule = inGame && canSchedule ? new PlayerCard.CardButton("Schedule", true) : null;
        PlayerCard.CardButton accept = inGame ? null : new PlayerCard.CardButton("Accept", true);
        int n = 1 + (schedule != null ? 1 : 0) + (accept != null ? 1 : 0);
        JPanel row = new JPanel(new GridLayout(1, n, 8, 0));
        row.setOpaque(false);
        for (PlayerCard.CardButton b : new PlayerCard.CardButton[] {decline, schedule, accept}) {
            if (b == null) continue;
            b.setFont(MainMenu.variantDisplayFont(16f));
            b.setPreferredSize(new Dimension(110, 46));
            row.add(b);
        }
        if (schedule != null) schedule.setToolTipText("Play it right after the game you're in");
        p.add(row, BorderLayout.SOUTH);
        p.setPreferredSize(new Dimension(400, p.getPreferredSize().height));
        out[0] = decline;
        out[1] = schedule;
        out[2] = accept;
        out[3] = row;
        return p;
    }

    // ── the card the challenger waits on ───────────────────────────────────

    /** "Challenging Miguel": picture, name, variant and clock, what's happening, the buttons. */
    static final class WaitCard extends JPanel {
        private final String friendName;
        private final JLabel status = new JLabel();
        private final JPanel buttons = new JPanel(new GridLayout(1, 1, 10, 0));
        private final Timer dots;
        private boolean waiting = true;
        private final TimerRing ring;
        /** "1:47 left" in a small pill under the status line. */
        private final JComponent clock = new JComponent() {
            { Dimension d = new Dimension(120, 30); setPreferredSize(d); setMaximumSize(d); setMinimumSize(d); }
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = quality(g0);
                long left = ring.left();
                boolean late = left <= 15_000;
                int w = getWidth(), h = getHeight();
                float pop = ring.tickPop();                     // the pill gives a tiny bump each second near the end
                g.translate(w / 2f, h / 2f);
                g.scale(1f + 0.06f * pop, 1f + 0.06f * pop);
                g.translate(-w / 2f, -h / 2f);
                g.setColor(late ? UiTheme.c(253, 232, 229) : UiTheme.c(243, 236, 222));
                g.fill(new RoundRectangle2D.Float(0, 0, w - 1, h - 1, h, h));
                long secs = (left + 999) / 1000;
                String t = (secs / 60) + ":" + String.format("%02d", secs % 60) + " left";
                g.setFont(UiFonts.subtext(15f).deriveFont(Font.BOLD));
                FontMetrics fm = g.getFontMetrics();
                g.setColor(late ? RED : CHIP_INK);
                g.drawString(t, (w - fm.stringWidth(t)) / 2f, h / 2f + (fm.getAscent() - fm.getDescent()) / 2f);
                g.dispose();
            }
        };
        private String base;
        final PlayerCard.CardButton cancel = new PlayerCard.CardButton("Cancel", false);
        final PlayerCard.CardButton spectate = new PlayerCard.CardButton("Spectate", false);
        final PlayerCard.CardButton back = new PlayerCard.CardButton("Back", true);

        WaitCard(String friendName, String variant, String timeLabel) {
            this.friendName = friendName;
            setOpaque(false);
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setBorder(BorderFactory.createEmptyBorder(30, 36, 28, 36));

            // their picture inside the 2-minute ring, which runs down as the time does
            ring = new TimerRing(avatar(friendName, 76), Friends.CHALLENGE_MAX_AGE_MS);
            ring.setAlignmentX(CENTER_ALIGNMENT);
            add(ring);
            add(Box.createVerticalStrut(14));
            JLabel kicker = text("CHALLENGING", UiFonts.subtext(14f).deriveFont(Font.BOLD), MUTED);
            kicker.setAlignmentX(CENTER_ALIGNMENT);
            add(kicker);
            add(Box.createVerticalStrut(2));
            JLabel name = text(shortName(friendName, 16), MainMenu.variantDisplayFont(32f), INK);
            name.setAlignmentX(CENTER_ALIGNMENT);
            add(name);
            add(Box.createVerticalStrut(12));
            JPanel ch = chips(variant, timeLabel, FlowLayout.CENTER);
            ch.setAlignmentX(CENTER_ALIGNMENT);
            ch.setMaximumSize(new Dimension(Integer.MAX_VALUE, ch.getPreferredSize().height));
            add(ch);
            add(Box.createVerticalStrut(20));
            status.setFont(UiFonts.subtext(16f));
            status.setForeground(MUTED);
            status.setHorizontalAlignment(SwingConstants.CENTER);
            status.setAlignmentX(CENTER_ALIGNMENT);
            add(status);
            add(Box.createVerticalStrut(10));
            clock.setAlignmentX(CENTER_ALIGNMENT);
            add(clock);
            add(Box.createVerticalStrut(18));

            buttons.setOpaque(false);
            buttons.setAlignmentX(CENTER_ALIGNMENT);
            for (PlayerCard.CardButton b : new PlayerCard.CardButton[] {cancel, spectate, back}) {
                b.setFont(MainMenu.variantDisplayFont(17f));
                b.setPreferredSize(new Dimension(150, 50));
            }
            spectate.setEnabled(false);
            spectate.setToolTipText("Coming soon");
            buttons.add(cancel);
            buttons.setMaximumSize(new Dimension(Integer.MAX_VALUE, 50));
            add(buttons);

            base = "Waiting for " + shortName(friendName, 16) + " to accept";
            ring.onTick = clock::repaint;
            dots = new Timer(450, e -> {
                if (!waiting) return;
                int n = (int) ((System.currentTimeMillis() / 450) % 4);
                status.setText(base + ".".repeat(n) + " ".repeat(3 - n));
            });
            dots.start();
            status.setText(base + "   ");
            setPreferredSize(new Dimension(520, getPreferredSize().height));
            addHierarchyListener(e -> { if (!isDisplayable()) { dots.stop(); ring.stop(); } });
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            g.setColor(CARD);
            g.fill(new RoundRectangle2D.Float(0, 0, getWidth() - 1, getHeight() - 1, 28, 28));
            g.setColor(EDGE);
            g.draw(new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 2, getHeight() - 2, 28, 28));
            g.dispose();
        }

        /** They chose Schedule: no Cancel any more, just Back (Spectate comes later). */
        void showScheduled() {
            waiting = false;
            ring.stop();
            clock.setVisible(false);
            status.setForeground(INK);
            status.setText("<html><div style='text-align:center'>This game has been scheduled.<br>"
                    + "<span style='color:" + hex(MUTED) + "'>You can close this screen.</span></div></html>");
            buttons.removeAll();
            buttons.setLayout(new GridLayout(1, 1));
            buttons.add(back);
            revalidate();
            repaint();
        }

        /** It's off (they cancelled, declined or left): only Back. */
        void showOff(String why) {
            waiting = false;
            ring.stop();
            clock.setVisible(false);
            status.setForeground(RED);
            // (two lines when it's long, centred)
            status.setText("<html><div style='text-align:center;width:330px'>"
                    + why.replace("&", "&amp;").replace("<", "&lt;") + "</div></html>");
            buttons.removeAll();
            buttons.setLayout(new GridLayout(1, 1));
            buttons.add(back);
            revalidate();
            repaint();
        }
    }

    /**
     * A picture with a ring round it that runs down over {@code totalMs}: gold, turning red
     * for the last 15 seconds, when it also gives a small bounce every second.
     */
    static final class TimerRing extends JComponent {
        private final long start = System.currentTimeMillis(), total;
        private final Timer timer;
        private float shown = 1f;          // the ring's length on screen (eases after the real value)
        private long lastSecond = -1, popAt;
        Runnable onTick;

        TimerRing(JComponent pic, long totalMs) {
            total = totalMs;
            setLayout(null);
            setOpaque(false);
            add(pic);
            Dimension p = pic.getPreferredSize();
            int pad = 10;
            Dimension d = new Dimension(p.width + pad * 2, p.height + pad * 2);
            setPreferredSize(d);
            setMinimumSize(d);
            setMaximumSize(d);
            pic.setBounds(pad, pad, p.width, p.height);
            timer = new Timer(15, e -> {
                float real = left() / (float) total;
                shown += (real - shown) * 0.25f;
                long sec = (left() + 999) / 1000;
                if (sec != lastSecond) {
                    lastSecond = sec;
                    if (left() <= 15_000 && left() > 0) popAt = System.nanoTime();
                }
                repaint();
                if (onTick != null) onTick.run();
            });
            timer.setCoalesce(true);
            timer.start();
        }

        long left() { return Math.max(0, total - (System.currentTimeMillis() - start)); }

        void stop() { timer.stop(); }

        /** 1 just after a second ticks over near the end, settling back to 0 with a bounce. */
        float tickPop() {
            if (popAt == 0) return 0f;
            float t = (System.nanoTime() - popAt) / 1e6f / 420f;
            if (t >= 1f) return 0f;
            return (float) (Math.sin(t * Math.PI * 2.2) * Math.pow(1 - t, 2));
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            int w = getWidth(), h = getHeight();
            float pop = tickPop();
            g.translate(w / 2f, h / 2f);
            g.scale(1f + 0.05f * pop, 1f + 0.05f * pop);
            g.translate(-w / 2f, -h / 2f);
            float sw = 5f, in = sw / 2f + 1f;
            java.awt.geom.Ellipse2D.Float r = new java.awt.geom.Ellipse2D.Float(in, in, w - in * 2, h - in * 2);
            g.setStroke(new BasicStroke(sw, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(UiTheme.c(236, 228, 212));
            g.draw(r);
            boolean late = left() <= 15_000;
            g.setColor(late ? RED : UiTheme.c(230, 160, 40));
            float sweep = 360f * Math.max(0f, Math.min(1f, shown));
            if (sweep > 0.5f) g.draw(new java.awt.geom.Arc2D.Float(r.x, r.y, r.width, r.height, 90f, sweep, java.awt.geom.Arc2D.OPEN));
            g.dispose();
        }

        @Override protected void paintChildren(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            float pop = tickPop();
            int w = getWidth(), h = getHeight();
            g.translate(w / 2f, h / 2f);
            g.scale(1f + 0.05f * pop, 1f + 0.05f * pop);
            g.translate(-w / 2f, -h / 2f);
            super.paintChildren(g);
            g.dispose();
        }
    }

    /** They said no: short, friendly, a good sport about it (one of a few, picked at random). */
    static String declinedLine(String name) {
        String n = shortName(name, 16);
        String[] lines = {
                n + " declined your match request. No hard feelings, maybe next time!",
                n + " declined your match request. The pieces will keep!",
                n + " declined your match request. Rain check on that game!"};
        return lines[ThreadLocalRandom.current().nextInt(lines.length)];
    }

    /** The two minutes ran out before they joined. */
    static String timedOutLine(String name) {
        String n = shortName(name, 16);
        String[] lines = {
                n + " didn't join in time. The clock beat us both!",
                n + " didn't join in time. Must be busy, try again later!",
                n + " didn't join in time. The board will be here when they are!"};
        return lines[ThreadLocalRandom.current().nextInt(lines.length)];
    }

    static String hex(Color c) {
        return String.format("#%02x%02x%02x", c.getRed(), c.getGreen(), c.getBlue());
    }

    // ── the "game scheduled" toast ─────────────────────────────────────────

    /**
     * Bottom right of the window: "Game scheduled · with Miguel · Classic · 10 min", a line
     * of what it means, and Cancel. Slides in from the right; stays until the game starts or
     * it's cancelled. If the other player cancels, Cancel turns into a red "Cancelled" and
     * the toast leaves 10 seconds later.
     */
    static final class ScheduleToast extends JComponent {
        private static final int W = 460, PAD = 20, MARGIN = 26;
        private final JRootPane root;
        private final String title, line1, line2;
        private final PlayerCard.CardButton cancel = new PlayerCard.CardButton("Cancel", false);
        private float slide = 1f;                 // 0 = in place, 1 = off to the right
        /** The one on screen (the other bottom-right notes sit above it), or null. */
        private static ScheduleToast showing;

        /** How much of the bottom-right corner it takes (so other notes move up), or 0. */
        static int occupiedHeight() {
            ScheduleToast t = showing;
            if (t == null || t.getParent() == null) return 0;
            return Math.round((t.visibleHeight() + 14) * (1f - t.slide));
        }

        /** How much of it sticks up from the bottom (all of it, or just its head once tucked down). */
        private int visibleHeight() {
            return Math.round(height() - drop * (height() - HEAD) + lift * PEEK);
        }

        // ── tucking down ──
        // 5 seconds after it comes in it drops down with a bounce, leaving its head (the title)
        // showing. Hover the head and it rises a little; click it and it pops back up -- from
        // then on it stays where you put it, and a click on it sends it back down.
        private static final int HEAD = 46, PEEK = 22;
        /** 0 = all the way up, 1 = tucked down to its head. */
        private float drop;
        /** 0..1: the mouse is over it (more of it rises into view). */
        private float lift;
        private boolean yours;          // clicked at least once: no more dropping by itself
        private Timer dropAnim, liftAnim, autoDrop;
        private Timer anim;
        private final ComponentAdapter follow = new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent e) { place(); }
        };

        ScheduleToast(JRootPane root, String otherName, String variant, String timeLabel, String note, Runnable onCancel) {
            this.root = root;
            this.title = "Game scheduled";
            this.line1 = "With " + otherName + " · " + variant + " · " + niceTime(timeLabel);
            this.line2 = note;
            setOpaque(false);
            setLayout(null);
            cancel.setFont(MainMenu.variantDisplayFont(16f));
            cancel.addActionListener(e -> { if (onCancel != null) onCancel.run(); });
            add(cancel);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new java.awt.event.MouseAdapter() {
                @Override public void mouseEntered(java.awt.event.MouseEvent e) { liftTo(1f); }
                @Override public void mouseExited(java.awt.event.MouseEvent e) {
                    if (!contains(e.getPoint())) liftTo(0f);
                }
                @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                    if (!SwingUtilities.isLeftMouseButton(e)) return;
                    yours = true;
                    if (autoDrop != null) autoDrop.stop();
                    SoundManager.playExtraSound("tap.wav");
                    if (drop > 0.5f) popUp(); else tuckDown();
                }
            });
        }

        /** Falls with gravity and bounces on the bottom edge, its head left showing. */
        private void tuckDown() {
            animateDrop(1f, 720, ScheduleToast::bounceOut);
        }

        /** Springs back up, overshooting a touch before it settles. */
        private void popUp() {
            animateDrop(0f, 520, p -> {
                float c1 = 2.1f, c3 = c1 + 1f, q = p - 1f;
                return 1f + c3 * q * q * q + c1 * q * q;
            });
        }

        private void animateDrop(float target, int ms, java.util.function.Function<Float, Float> ease) {
            if (dropAnim != null) dropAnim.stop();
            float from = drop;
            long start = System.nanoTime();
            dropAnim = new Timer(15, null);
            dropAnim.setCoalesce(true);
            dropAnim.addActionListener(e -> {
                float t = Math.min(1f, (System.nanoTime() - start) / 1e6f / ms);
                drop = from + (target - from) * ease.apply(t);
                place();
                repaint();
                if (t >= 1f) dropAnim.stop();
            });
            dropAnim.start();
        }

        private void liftTo(float target) {
            if (liftAnim != null) liftAnim.stop();
            float from = lift;
            long start = System.nanoTime();
            liftAnim = new Timer(15, null);
            liftAnim.setCoalesce(true);
            liftAnim.addActionListener(e -> {
                float t = Math.min(1f, (System.nanoTime() - start) / 1e6f / 260f);
                // up with a springy overshoot, down softly
                float k = target > from
                        ? 1f + 2.70158f * (t - 1f) * (t - 1f) * (t - 1f) + 1.70158f * (t - 1f) * (t - 1f)
                        : 1f - (1f - t) * (1f - t);
                lift = from + (target - from) * k;
                place();
                repaint();
                if (t >= 1f) liftAnim.stop();
            });
            liftAnim.start();
        }

        /** Gravity in, then a few smaller bounces (the classic bounce curve). */
        static float bounceOut(float p) {
            float n1 = 7.5625f, d1 = 2.75f;
            if (p < 1f / d1) return n1 * p * p;
            if (p < 2f / d1) { p -= 1.5f / d1; return n1 * p * p + 0.75f; }
            if (p < 2.5f / d1) { p -= 2.25f / d1; return n1 * p * p + 0.9375f; }
            p -= 2.625f / d1;
            return n1 * p * p + 0.984375f;
        }

        private int height() { return line2 == null ? 118 : 140; }

        void open() {
            JLayeredPane lp = root.getLayeredPane();
            lp.add(this, Integer.valueOf(JLayeredPane.DRAG_LAYER + 80));
            lp.addComponentListener(follow);
            showing = this;
            slideTo(0f, () -> {
                autoDrop = new Timer(5000, e -> { if (!yours && getParent() != null) tuckDown(); });
                autoDrop.setRepeats(false);
                autoDrop.start();
            });
        }

        /** Slides off to the right and goes. */
        void close() {
            if (autoDrop != null) autoDrop.stop();
            slideTo(1f, () -> {
                JLayeredPane lp = root.getLayeredPane();
                lp.removeComponentListener(follow);
                lp.remove(this);
                lp.repaint();
                if (showing == this) showing = null;
            });
        }

        /** The other player cancelled: a red "Cancelled", then gone after 10 seconds. */
        void showCancelled() {
            cancel.setText("Cancelled");
            for (java.awt.event.ActionListener l : cancel.getActionListeners()) cancel.removeActionListener(l);
            cancel.setFill(RED);
            cancel.setCursor(Cursor.getDefaultCursor());
            cancel.repaint();
            Timer later = new Timer(10_000, e -> close());
            later.setRepeats(false);
            later.start();
        }

        private void place() {
            Container lp = getParent();
            if (lp == null) return;
            int h = height();
            int x = lp.getWidth() - W - MARGIN + Math.round(slide * (W + MARGIN + 20));
            // tucked down: only its head shows above the bottom edge (a little more under the mouse)
            int y = lp.getHeight() - h - MARGIN + Math.round(drop * (h - HEAD + MARGIN)) - Math.round(lift * PEEK * drop);
            setBounds(x, y, W, h);
            int bw = 120, bh = 44;
            cancel.setBounds(W - PAD - bw, h - PAD - bh, bw, bh);
        }

        private void slideTo(float target, Runnable done) {
            if (anim != null) anim.stop();
            float from = slide;
            long start = System.nanoTime();
            anim = new Timer(15, e -> {
                float t = Math.min(1f, (System.nanoTime() - start) / 1e6f / 320f);
                float eased = target < from ? 1f - (float) Math.pow(1f - t, 3) : t * t;
                slide = from + (target - from) * eased;
                place();
                repaint();
                if (t >= 1f) { ((Timer) e.getSource()).stop(); if (done != null) done.run(); }
            });
            anim.start();
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            int w = getWidth(), h = getHeight();
            for (int i = 0; i < 5; i++) {                       // soft shadow
                g.setColor(new Color(0, 0, 0, 14 - i * 2));
                g.fill(new RoundRectangle2D.Float(-i + 2, 4 - i, w - 4 + i * 2, h - 6 + i * 2, 26 + i * 2, 26 + i * 2));
            }
            g.setColor(CARD);
            g.fill(new RoundRectangle2D.Float(0, 0, w - 1, h - 1, 24, 24));
            g.setColor(EDGE);
            g.draw(new RoundRectangle2D.Float(0.5f, 0.5f, w - 2, h - 2, 24, 24));
            // a small green calendar dot on the left of the title
            g.setColor(GREEN);
            g.fill(new Ellipse2D.Float(PAD, PAD + 7, 10, 10));
            g.setFont(MainMenu.variantDisplayFont(19f));
            g.setColor(INK);
            g.drawString(title, PAD + 18, PAD + 17);
            g.setFont(UiFonts.subtext(15f));
            FontMetrics fm = g.getFontMetrics();
            g.setColor(INK);
            int y = PAD + 17 + 26;
            int textW = w - PAD * 2 - (line2 == null ? 130 : 0);
            g.drawString(fit(line1, fm, line2 == null ? textW : w - PAD * 2), PAD, y);
            if (line2 != null) {
                g.setColor(MUTED);
                g.drawString(fit(line2, fm, w - PAD * 2 - 130), PAD, y + 24);
            }
            g.dispose();
        }

        private static String fit(String s, FontMetrics fm, int max) {
            if (fm.stringWidth(s) <= max) return s;
            while (s.length() > 1 && fm.stringWidth(s + "…") > max) s = s.substring(0, s.length() - 1);
            return s + "…";
        }
    }
}
