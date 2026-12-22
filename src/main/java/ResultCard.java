import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;

/**
 * The game-over panel: a coloured header with who won and how, both players' pictures
 * (the winner's with a ring and a crown), then the new rating -- or, when the game
 * doesn't change anyone's rating, the score -- and two buttons side by side.
 * Green when you won (or on a two-player board), red when you lost, grey for a draw.
 */
final class ResultCard extends JPanel {

    /** How much bigger than the mockup it's drawn. */
    private static final float K = 1.25f;

    static int u(float v) { return Math.round(v * AcctKit.S * K); }
    private static Font display(float px) { return AcctKit.display(px * K); }
    private static Font ui(float px, int weight) { return AcctKit.ui(px * K, weight); }

    // the game screen's colours
    static final Color BG = new Color(35, 34, 40);
    static final Color BTN = new Color(46, 45, 53);
    static final Color BTN_EDGE = new Color(25, 24, 29);
    static final Color SUB = new Color(156, 154, 166);
    static final Color DIM = new Color(78, 76, 88);
    static final Color GREEN = new Color(92, 170, 68);
    static final Color GREEN_DEEP = new Color(62, 128, 44);
    static final Color RED = new Color(217, 83, 74);
    static final Color RED_DEEP = new Color(162, 52, 45);
    static final Color GREY = new Color(98, 96, 110);
    static final Color GREY_DEEP = new Color(66, 64, 76);
    static final Color UP = new Color(115, 209, 61);
    static final Color DOWN = new Color(240, 102, 90);

    private static final int W = 480, PAD = 40, HEAD = 124, AV = 100, GAP = 44;

    private final GameDialogs.Result r;
    private final Color head, headDeep;
    private final String title, sub;
    private final boolean rated;
    final Btn left, right;
    final XBtn close;

    // the rating line, once it's in
    private String rating = "Updating rating…", delta = "";
    private Color deltaColor = SUB;
    private boolean ratingIn;
    private final AcctKit.Tween ratingPop = new AcctKit.Tween(this).ease(AcctKit::easeOutBack);
    // the crown drops onto the winner's picture just after the panel lands
    private final AcctKit.Tween crown = new AcctKit.Tween(this).ease(p -> AcctKit.easeOutBackBy(p, 2.6f));
    /** Everything arriving after the panel lands: header, pictures, crown, score, buttons. */
    private final PopKit.Intro intro = new PopKit.Intro(this, 1900);
    private final java.util.Map<Component, float[]> timing = new java.util.HashMap<>();
    // the rating counting up from the old number to the new one
    private double ratingFrom, ratingTo;
    private float ratingAt = -1;
    private Timer ratingTicker;

    ResultCard(GameDialogs.Result r, String leftLabel, String rightLabel) {
        super(null);
        this.r = r;
        setOpaque(false);
        boolean draw = r.whiteWon == null;
        boolean lost = !draw && Boolean.FALSE.equals(r.youWon);
        head = draw ? GREY : lost ? RED : GREEN;
        headDeep = draw ? GREY_DEEP : lost ? RED_DEEP : GREEN_DEEP;
        String[] t = headline(r);
        title = t[0];
        sub = t[1];
        rated = r.rated;

        left = new Btn(leftLabel, BTN, BTN_EDGE, new Color(233, 232, 238));
        right = new Btn(rightLabel, GREEN, GREEN_DEEP, Color.WHITE);
        close = new XBtn();
        add(left);
        add(right);
        add(close);
        ratingPop.set(rated ? 1f : 0f);
        crown.set(0f);
        timing.put(left, new float[] {600, 300});
        timing.put(right, new float[] {660, 300});
        timing.put(close, new float[] {300, 260});

        int h = u(HEAD) + u(48) + u(AV) + u(22) + u(22) + u(38) + u(50) + u(42) + u(60) + u(40);
        setPreferredSize(new Dimension(u(W), h));
    }

    /** Big line and small line of the header. */
    static String[] headline(GameDialogs.Result r) {
        String how;
        switch (r.title == null ? "" : r.title) {
            case "Checkmate": how = "by checkmate"; break;
            case "Resignation": how = "by resignation"; break;
            case "Time Out": how = "on time"; break;
            case "Opponent Left": how = "opponent left"; break;
            case "Three Checks": how = "by three checks"; break;
            case "King of the Hill": how = "king reached the hill"; break;
            case "King Captured": how = "king captured"; break;
            case "King Blew Up": how = "king blew up"; break;
            default: how = r.title == null || r.title.equals("Game Over") ? "" : r.title.toLowerCase();
        }
        if (r.whiteWon == null) {
            String d = r.detail == null ? "" : r.detail;
            return new String[]{"Draw", d};
        }
        String big = r.detail == null || r.detail.isBlank()
                ? (r.whiteWon ? r.whiteName : r.blackName) + " won" : r.detail;
        if (!big.endsWith("!") && !Boolean.FALSE.equals(r.youWon)) big += "!";
        return new String[]{big, how};
    }

    /** (The crown now drops when the panel has landed: see paintComponent.) */
    void start() { }

    @Override protected void paintChildren(Graphics g) {
        if (intro.done()) super.paintChildren(g);
        else PopKit.paintStaged(this, g, intro, timing, super::paintChildren);
    }

    void setRating(double newRating, double change) {
        rating = String.valueOf(AccountApiClient.displayRating(newRating));
        delta = AccountApiClient.displayDelta(change);
        int d = AccountApiClient.displayRating(change);
        deltaColor = d > 0 ? UP : d < 0 ? DOWN : SUB;
        ratingIn = true;
        ratingFrom = newRating - change;
        ratingTo = newRating;
        ratingAt = intro.peek();
        ratingPop.set(0f);
        ratingPop.to(1f, 380);
        if (ratingTicker != null) ratingTicker.stop();
        ratingTicker = new Timer(15, e -> {
            repaint();
            if (ratingCount() >= 1f && deltaPop() >= 1f) ((Timer) e.getSource()).stop();
        });
        ratingTicker.start();
        repaint();
    }

    /** 0..1: how far the rating has counted up (it starts once the panel has landed). */
    private float ratingCount() {
        if (!intro.started()) return 0f;
        float begin = Math.max(560f, ratingAt + 120f);
        return PopKit.clamp((intro.peek() - begin) / 750f);
    }

    /** 0..1: the +8 popping in after the count. */
    private float deltaPop() {
        if (!intro.started()) return 0f;
        float begin = Math.max(560f, ratingAt + 120f) + 750f;
        return PopKit.clamp((intro.peek() - begin) / 300f);
    }

    void ratingUnavailable() {
        rating = "Rating couldn't be updated";
        delta = "";
        ratingIn = false;
        repaint();
    }

    @Override public void doLayout() {
        int w = getWidth(), bh = u(56), by = getHeight() - u(40) - u(60);
        int bw = (w - 2 * u(PAD) - u(16)) / 2;
        left.setBounds(u(PAD), by, bw, u(60));
        right.setBounds(u(PAD) + bw + u(16), by, bw, u(60));
        int xs = u(40);
        close.setBounds(w - xs - u(16), u(16), xs, xs);
    }

    @Override protected void paintComponent(Graphics g0) {
        Graphics2D g = AcctKit.quality(g0);
        int w = getWidth(), h = getHeight();
        float arc = AcctKit.ARC;
        Shape card = new RoundRectangle2D.Float(0, 0, w, h, arc, arc);
        g.setColor(BG);
        g.fill(card);
        float ms = intro.ms();
        // the header colour sweeps down from the top
        float hp = PopKit.out(PopKit.clamp(ms / 340f));
        if (hp > 0f) {
            Area top = new Area(card);
            top.intersect(new Area(new Rectangle(0, 0, w, Math.round(u(HEAD) * hp))));
            g.setColor(head);
            g.fill(top);                       // filled, not clipped: the corners stay smooth
        }

        // title + how, fading in as the header arrives
        Graphics2D gAll = g;
        g = (Graphics2D) g.create();
        g.setComposite(AlphaComposite.SrcOver.derive(PopKit.clamp((ms - 120f) / 240f)));
        g.translate(0, (1f - PopKit.out(PopKit.clamp((ms - 120f) / 300f))) * -u(8));
        g.setColor(Color.WHITE);
        Font tf = fit(g, title, display(34), w - 2 * u(56));
        g.setFont(tf);
        FontMetrics fm = g.getFontMetrics();
        int ty = u(34) + fm.getAscent() - Math.round(fm.getDescent() * 0.6f);
        g.drawString(title, (w - fm.stringWidth(title)) / 2, ty);
        if (!sub.isEmpty()) {
            g.setFont(ui(15, 600));
            g.setColor(new Color(255, 255, 255, 200));
            FontMetrics fs = g.getFontMetrics();
            g.drawString(sub, (w - fs.stringWidth(sub)) / 2, ty + u(8) + fs.getAscent());
        }
        g.dispose();
        g = gAll;

        // the crown drops once the pictures are in; a ring pulses out from the winner
        if (ms > 520 && crown.target() < 1f) crown.to(1f, 420);

        // the two players
        int ay = u(HEAD) + u(48);
        int midW = rated ? u(84) : u(24);
        int lx = w / 2 - midW / 2 - u(GAP) - u(AV);
        int rx = w / 2 + midW / 2 + u(GAP);
        // the pictures slide in from their sides and meet in the middle
        float sp = PopKit.clamp((ms - 120f) / 420f);
        float se = PopKit.back(sp, 1.6f);
        if (sp > 0f) {
            Graphics2D gl = (Graphics2D) g.create();
            gl.translate((1f - se) * -u(80), 0);
            gl.setComposite(AlphaComposite.SrcOver.derive(PopKit.clamp(sp * 1.6f)));
            side(gl, lx, ay, true, r.whiteName, r.whiteAvatar, Boolean.TRUE.equals(r.whiteWon));
            gl.dispose();
            Graphics2D gr = (Graphics2D) g.create();
            gr.translate((1f - se) * u(80), 0);
            gr.setComposite(AlphaComposite.SrcOver.derive(PopKit.clamp(sp * 1.6f)));
            side(gr, rx, ay, false, r.blackName, r.blackAvatar, Boolean.FALSE.equals(r.whiteWon));
            gr.dispose();
        }
        // a ring pulsing out once from the winner's picture
        float rp = PopKit.clamp((ms - 760f) / 620f);
        if (rp > 0f && rp < 1f && r.whiteWon != null) {
            int wx = Boolean.TRUE.equals(r.whiteWon) ? lx : rx;
            float grow = u(30) * PopKit.out(rp), sz = u(AV) + 2 * grow;
            g.setColor(new Color(head.getRed(), head.getGreen(), head.getBlue(), Math.round(170 * (1f - rp))));
            g.setStroke(new BasicStroke(u(3)));
            g.draw(new RoundRectangle2D.Float(wx - grow, ay - grow, sz, sz, sz * 0.34f, sz * 0.34f));
        }
        if (rated && sp > 0f) {
            g.setFont(ui(17, 600));
            g.setColor(new Color(SUB.getRed(), SUB.getGreen(), SUB.getBlue(), Math.round(255 * PopKit.clamp(sp * 1.6f))));
            String s = score(r.whiteScore) + " – " + score(r.blackScore);
            FontMetrics f2 = g.getFontMetrics();
            g.drawString(s, (w - f2.stringWidth(s)) / 2, ay + u(AV) / 2 + (f2.getAscent() - f2.getDescent()) / 2);
        }

        // the rating, or the score when nobody's rating changes
        int lineMid = ay + u(AV) + u(22) + u(22) + u(38) + u(25);
        if (rated) {
            float ra = PopKit.clamp((ms - 380f) / 260f);
            if (ra > 0f) {
                Graphics2D gr = (Graphics2D) g.create();
                gr.setComposite(AlphaComposite.SrcOver.derive(ra));
                paintRating(gr, w, lineMid);
                gr.dispose();
            }
        } else paintScore(g, w, lineMid);
        g.dispose();
    }

    private void paintScore(Graphics2D g, int w, int mid) {
        // counts up from 0 - 0 to the result, once the pictures are in
        float cp = PopKit.out(PopKit.clamp((intro.peek() - 500f) / 620f));
        if (!intro.started()) cp = 0f;
        String a = score(Math.round(r.whiteScore * cp * 2) / 2.0), b = score(Math.round(r.blackScore * cp * 2) / 2.0), dash = " – ";
        float sa = PopKit.clamp((intro.peek() - 380f) / 260f);
        if (sa <= 0f) return;
        g = (Graphics2D) g.create();
        g.setComposite(AlphaComposite.SrcOver.derive(sa));
        g.setFont(display(48));
        FontMetrics fm = g.getFontMetrics();
        int total = fm.stringWidth(a + dash + b);
        int x = (w - total) / 2, y = mid + (fm.getAscent() - fm.getDescent()) / 2;
        boolean wWon = Boolean.TRUE.equals(r.whiteWon), bWon = Boolean.FALSE.equals(r.whiteWon);
        g.setColor(bWon ? SUB : Color.WHITE);
        g.drawString(a, x, y);
        g.setColor(DIM);
        g.drawString(dash, x + fm.stringWidth(a), y);
        g.setColor(wWon ? SUB : Color.WHITE);
        g.drawString(b, x + fm.stringWidth(a + dash), y);
        g.dispose();
    }

    private void paintRating(Graphics2D g, int w, int mid) {
        if (!ratingIn) {
            g.setFont(ui(17, 600));
            g.setColor(SUB);
            FontMetrics fm = g.getFontMetrics();
            g.drawString(rating, (w - fm.stringWidth(rating)) / 2, mid + (fm.getAscent() - fm.getDescent()) / 2);
            return;
        }
        Font a = display(46), b = ui(17, 700);
        FontMetrics fa = g.getFontMetrics(a), fb = g.getFontMetrics(b);
        int gap = delta.isEmpty() ? 0 : u(6);
        int total = fa.stringWidth(rating) + gap + (delta.isEmpty() ? 0 : fb.stringWidth(delta));
        // the number counts up from the old rating to the new one, then the +8 pops in
        float rc = PopKit.out(ratingCount());
        String rating = String.valueOf(AccountApiClient.displayRating(ratingFrom + (ratingTo - ratingFrom) * rc));
        float dp = deltaPop();
        float p = Math.max(ratingPop.value(), PopKit.clamp((intro.peek() - 400f) / 300f) > 0 ? 1f : 0f);
        Graphics2D g2 = (Graphics2D) g.create();
        g2.translate(w / 2f, mid);
        g2.scale(0.6f + 0.4f * p, 0.6f + 0.4f * p);
        g2.setComposite(AlphaComposite.SrcOver.derive(Math.max(0f, Math.min(1f, p * 1.6f))));
        int x = -total / 2, y = (fa.getAscent() - fa.getDescent()) / 2;
        g2.setFont(a);
        g2.setColor(Color.WHITE);
        g2.drawString(rating, x, y);
        if (!delta.isEmpty() && dp > 0f) {
            g2.setFont(b);
            g2.setColor(new Color(deltaColor.getRed(), deltaColor.getGreen(), deltaColor.getBlue(), Math.round(255 * PopKit.clamp(dp * 1.5f))));
            Graphics2D gd = (Graphics2D) g2.create();
            float dx = x + fa.stringWidth(this.rating) + gap, ds = 0.6f + 0.4f * PopKit.back(dp, 2.4f);
            gd.translate(dx, y - fb.getAscent() / 2f);
            gd.scale(ds, ds);
            gd.drawString(delta, 0, fb.getAscent() / 2f);
            gd.dispose();
        }
        g2.dispose();
    }

    private void side(Graphics2D g, int x, int y, boolean white, String name, BufferedImage avatar, boolean won) {
        int av = u(AV);
        if (won) {
            float pad = u(4), ring = u(4);
            g.setColor(head);
            g.setStroke(new BasicStroke(ring));
            float s = av + 2 * pad - ring;
            g.draw(new RoundRectangle2D.Float(x - pad + ring / 2, y - pad + ring / 2, s, s, s * 0.34f, s * 0.34f));
        }
        Graphics2D gp = (Graphics2D) g.create();
        if (!won && r.whiteWon != null) gp.setComposite(AlphaComposite.SrcOver.derive(0.78f));
        AnalysisPlayers.paint(gp, x, y, av, white, avatar, name);
        gp.dispose();
        if (won) crownBadge(g, x + av - u(26) + u(10), y + av - u(26) + u(10));

        g.setFont(ui(16, 600));
        g.setColor(won || r.whiteWon == null ? Color.WHITE : SUB);
        FontMetrics fm = g.getFontMetrics();
        String shown = name == null ? "" : name;
        int max = av + u(60);
        if (fm.stringWidth(shown) > max) {
            while (shown.length() > 1 && fm.stringWidth(shown + "…") > max) shown = shown.substring(0, shown.length() - 1);
            shown += "…";
        }
        g.drawString(shown, x + av / 2 - fm.stringWidth(shown) / 2, y + av + u(22) + fm.getAscent());
    }

    /** The little crown on the winner's picture: drops in with a bounce. */
    private void crownBadge(Graphics2D g0, int cx0, int cy0) {
        float p = crown.value();
        if (p <= 0.001f) return;
        int sz = u(36);
        float cx = cx0 + sz / 2f, cy = cy0 + sz / 2f;
        Graphics2D g = (Graphics2D) g0.create();
        g.translate(cx, cy);
        g.scale(p, p);
        g.rotate(Math.toRadians(-14 * (1 - Math.min(1f, p))));
        float half = sz / 2f, arc = u(11) * 2;
        g.setColor(BG);
        g.fill(new RoundRectangle2D.Float(-half - u(3), -half - u(3), sz + u(6), sz + u(6), arc + u(6), arc + u(6)));
        g.setColor(head);
        g.fill(new RoundRectangle2D.Float(-half, -half, sz, sz, arc, arc));
        // the crown itself
        float c = u(9);
        Path2D path = new Path2D.Float();
        path.moveTo(-c, c * 0.55f);
        path.lineTo(-c * 1.08f, -c * 0.5f);
        path.lineTo(-c * 0.45f, -c * 0.05f);
        path.lineTo(0, -c * 0.8f);
        path.lineTo(c * 0.45f, -c * 0.05f);
        path.lineTo(c * 1.08f, -c * 0.5f);
        path.lineTo(c, c * 0.55f);
        path.closePath();
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(u(2.2f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(path);
        g.draw(new Line2D.Float(-c * 0.9f, c * 0.95f, c * 0.9f, c * 0.95f));
        g.dispose();
    }

    private static Font fit(Graphics2D g, String s, Font f, int max) {
        while (g.getFontMetrics(f).stringWidth(s) > max && f.getSize2D() > 12) f = f.deriveFont(f.getSize2D() - 1f);
        return f;
    }

    static String score(double score) {
        if (Math.abs(score - Math.rint(score)) < 0.001) return String.valueOf((int) Math.rint(score));
        if (Math.abs(score * 2 - Math.rint(score * 2)) < 0.001) {
            int whole = (int) Math.floor(score);
            return (whole == 0 ? "" : String.valueOf(whole)) + "½";
        }
        return String.format(java.util.Locale.ROOT, "%.1f", score);
    }

    // ── the buttons ──────────────────────────────────────────────────────────

    /** A chunky button with a ledge under it: lifts on hover, squashes down when pressed. */
    static final class Btn extends JComponent {
        private String text, oldText = "";
        private Color fill, ledge, ink;
        private boolean enabled = true, hover, down, pending;
        private Runnable action;
        private final AcctKit.Tween lift = new AcctKit.Tween(this).ease(AcctKit::easeOutBack);
        private final AcctKit.Tween press = new AcctKit.Tween(this);
        /** A light sweeping across after a click. */
        private final AcctKit.Tween shine = new AcctKit.Tween(this);
        /** The old words rolling up and out as new ones roll in. */
        private final AcctKit.Tween roll = new AcctKit.Tween(this);
        /** A tick popping over the words ("done"). */
        private final AcctKit.Tween tick = new AcctKit.Tween(this);
        // busy: a soft shimmer running across and dots counting up ("Waiting...")
        private Timer busy;
        private String busyBase;
        private int dots;
        private long busyStart;

        Btn(String text, Color fill, Color ledge, Color ink) {
            this.text = text;
            this.fill = fill;
            this.ledge = ledge;
            this.ink = ink;
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            roll.set(1f);
            MouseAdapter m = new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; if (enabled) lift.to(1f, 260); }
                @Override public void mouseExited(MouseEvent e) { hover = false; down = false; lift.to(0f, 220); press.to(0f, 160); }
                @Override public void mousePressed(MouseEvent e) {
                    if (!enabled || !SwingUtilities.isLeftMouseButton(e)) return;
                    down = true;
                    press.to(1f, 70);
                }
                @Override public void mouseReleased(MouseEvent e) {
                    if (!down) return;
                    down = false;
                    press.to(0f, 260);
                    if (enabled && contains(e.getPoint())) click();
                }
            };
            addMouseListener(m);
        }

        void onClick(Runnable r) { action = r; }

        /** New words: the old ones roll up and out, the new ones roll in from below. */
        void setText(String t) {
            if (t == null || t.equals(text)) return;
            if (busy != null && !t.startsWith(busyBase == null ? "\u0000" : busyBase)) stopBusy();
            oldText = text;
            text = t;
            if (isShowing()) { roll.set(0f); roll.to(1f, 280); } else roll.set(1f);
            repaint();
        }

        void setLook(Color fill, Color ledge, Color ink) {
            this.fill = fill;
            this.ledge = ledge;
            this.ink = ink;
            repaint();
        }

        void setOn(boolean on) {
            enabled = on;
            setCursor(Cursor.getPredefinedCursor(on ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
            if (!on) lift.to(0f, 160);
            repaint();
        }

        /** Pressed (by the mouse, Enter...): a light sweeps across, then it does its thing. */
        void click() {
            if (!enabled || action == null || pending) return;
            pending = true;
            shine.set(0f);
            shine.to(1f, 380);
            Timer t = new Timer(90, e -> {
                pending = false;
                action.run();
            });
            t.setRepeats(false);
            t.start();
        }

        /** "Waiting" with a shimmer running across and its dots counting up, until new words come. */
        void busy(String base) {
            stopBusy();
            busyBase = base;
            dots = 0;
            busyStart = System.nanoTime();
            setText(base);
            AcctKit.inputsBusy(this, true);              // the boxes beside it grey out meanwhile
            busy = new Timer(30, e -> {
                int d = (int) ((System.nanoTime() - busyStart) / 380_000_000L) % 4;
                if (d != dots) {
                    dots = d;
                    text = busyBase + ".".repeat(d);
                }
                repaint();
            });
            busy.start();
        }

        void stopBusy() {
            if (busy != null) AcctKit.inputsBusy(this, false);
            if (busy != null) busy.stop();
            busy = null;
            busyBase = null;
            repaint();
        }

        /** A tick pops over the words, then {@code after} runs (Load went fine). */
        void flashCheck(Runnable after) {
            tick.set(0f);
            tick.to(1f, 360, after);
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = AcctKit.quality(g0);
            int w = getWidth(), h = getHeight();
            float ledgeH = u(4), top = u(2);
            float y = top + ledgeH * press.value() - u(2) * lift.value();
            float bh = h - top - ledgeH;
            float arc = u(16) * 2;
            boolean light = PopKit.lit(this);
            Color back = light ? PopKit.L_BG : BG;
            Color f = enabled ? fill : mix(fill, back, 0.45f);
            g.setColor(enabled ? ledge : mix(ledge, back, 0.45f));
            g.fill(new RoundRectangle2D.Float(0, top + ledgeH, w, bh, arc, arc));
            boolean pale = f.getRed() + f.getGreen() + f.getBlue() > 600;
            g.setColor(hover && enabled ? mix(f, pale ? Color.BLACK : Color.WHITE, pale ? 0.035f : 0.08f) : f);
            RoundRectangle2D body = new RoundRectangle2D.Float(0, y, w, bh, arc, arc);
            g.fill(body);
            // a light sweeping across: after a click, or over and over while busy
            float sp = shine.value();
            if (busy != null) sp = ((System.nanoTime() - busyStart) / 1e6f % 1300f) / 1300f;
            if (sp > 0f && sp < 1f) {
                Graphics2D gs = (Graphics2D) g.create();
                gs.clip(body);
                float bw = Math.max(u(40), w * 0.28f), x = -bw + (w + 2 * bw) * sp;
                gs.setPaint(new GradientPaint(x - bw / 2f, 0, new Color(255, 255, 255, 0), x, 0,
                        new Color(255, 255, 255, busy != null ? 46 : 90), true));
                gs.fill(new Rectangle2D.Float(x - bw / 2f, y, bw, bh));
                gs.dispose();
            }
            g.setFont(ui(17, 600));
            Color inkNow = enabled || busy != null ? ink : mix(ink, back, 0.4f);
            FontMetrics fm = g.getFontMetrics();
            float base = y + bh / 2f + (fm.getAscent() - fm.getDescent()) / 2f;
            float tk = tick.value();
            Graphics2D gt = (Graphics2D) g.create();
            gt.clip(body);
            float r = roll.value();
            float shift = bh * 0.7f;
            float textAlpha = tk > 0f && tk < 1f ? 1f - (float) Math.sin(tk * Math.PI) : 1f;
            if (r < 1f) {
                float e = AcctKit.easeOutBack(r);
                gt.setColor(withAlpha(inkNow, (1f - r) * textAlpha));
                gt.drawString(oldText, (w - fm.stringWidth(oldText)) / 2f, base - e * shift);
                gt.setColor(withAlpha(inkNow, Math.min(1f, r * 1.4f) * textAlpha));
                gt.drawString(text, (w - fm.stringWidth(text)) / 2f, base + (1f - e) * shift);
            } else {
                gt.setColor(withAlpha(inkNow, textAlpha));
                // while busy the dots grow without moving the words
                String shown = text;
                float tw = busyBase != null ? fm.stringWidth(busyBase + "...") : fm.stringWidth(shown);
                gt.drawString(shown, (w - tw) / 2f, base);
            }
            gt.dispose();
            if (tk > 0f && tk < 1f) {
                float s = (float) Math.sin(tk * Math.PI);
                float c = bh * 0.22f * (0.6f + 0.4f * s);
                Graphics2D gk = (Graphics2D) g.create();
                gk.translate(w / 2f, y + bh / 2f);
                gk.setColor(withAlpha(ink, s));
                gk.setStroke(new BasicStroke(u(3f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                Path2D path = new Path2D.Float();
                path.moveTo(-c, 0);
                path.lineTo(-c * 0.25f, c * 0.7f);
                path.lineTo(c, -c * 0.6f);
                gk.draw(path);
                gk.dispose();
            }
            g.dispose();
        }

        private static Color withAlpha(Color c, float a) {
            return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.round(255 * Math.max(0f, Math.min(1f, a))));
        }
    }

    /** The X in the header's corner: spins a quarter turn on hover. */
    static class XBtn extends JComponent {
        private Runnable action;
        private final AcctKit.Tween spin = new AcctKit.Tween(this).ease(AcctKit::easeOutBack);
        private final AcctKit.Tween bg = new AcctKit.Tween(this);

        XBtn() {
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText("Close and look at the board");
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { spin.to(1f, 320); bg.to(1f, 160); }
                @Override public void mouseExited(MouseEvent e) { spin.to(0f, 260); bg.to(0f, 160); pressT.to(0f, 160); }
                @Override public void mousePressed(MouseEvent e) { pressT.to(1f, 70); }
                @Override public void mouseReleased(MouseEvent e) { pressT.to(0f, 220); }
                @Override public void mouseClicked(MouseEvent e) { if (action != null) action.run(); }
            });
        }

        private final AcctKit.Tween pressT = new AcctKit.Tween(this).ease(AcctKit::easeOutBack);

        void onClick(Runnable r) { action = r; }

        float spinValue() { return spin.value(); }

        /** How far it's squashed by a press (0..1). */
        float pressValue() { return pressT.value(); }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = AcctKit.quality(g0);
            int w = getWidth(), h = getHeight();
            g.setColor(new Color(0, 0, 0, Math.round(40 * bg.value())));
            g.fill(new Ellipse2D.Float(0, 0, w, h));
            g.translate(w / 2f, h / 2f);
            float sq = 1f - 0.18f * pressT.value();
            g.scale(sq, sq);
            g.rotate(Math.toRadians(90 * spin.value()));
            float c = u(7.5f);
            g.setColor(Color.WHITE);
            g.setStroke(new BasicStroke(u(2.8f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new Line2D.Float(-c, -c, c, c));
            g.draw(new Line2D.Float(c, -c, -c, c));
            g.dispose();
        }
    }

    static Color mix(Color a, Color b, float t) {
        return new Color(Math.round(a.getRed() + (b.getRed() - a.getRed()) * t),
                Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }
}
