import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;

/**
 * The redesigned panels' parts, in the game screen's dark look with the board's gold:
 * <ul>
 *   <li>{@link Frame} -- pickers and info panels: an icon tile on top, the title, a line
 *       under it, whatever the panel holds, and the buttons.</li>
 *   <li>{@link TabFrame} -- forms: the title in a purple tab sticking out of the card's top,
 *       the fields, and the buttons stacked full width.</li>
 *   <li>Small pieces: option tiles, text fields, a two-way switch, key caps, buttons.</li>
 * </ul>
 * Sizes are mockup px ({@link #u}), the same scale as the game-over panel.
 */
final class PopKit {
    private PopKit() { }

    static int u(float v) { return ResultCard.u(v); }
    static float uf(float v) { return v * AcctKit.S * 1.25f; }
    static Font display(float px) { return AcctKit.display(px * 1.25f); }
    static Font ui(float px, int weight) { return AcctKit.ui(px * 1.25f, weight); }

    static final Color BG = ResultCard.BG;
    static final Color FIELD = new Color(28, 27, 32);
    static final Color CHIP = new Color(46, 45, 53);
    static final Color CHIP_EDGE = new Color(25, 24, 29);
    static final Color LINE = new Color(52, 51, 59);
    static final Color SUB = ResultCard.SUB;
    static final Color INK = new Color(233, 232, 238);
    static final Color GOLD = BigPopup.BOARD;
    static final Color GOLD_DEEP = BigPopup.BOARD_LEDGE;
    static final Color DARK_INK = BigPopup.P_INK_DARK;
    static final Color PURPLE = new Color(84, 67, 120);
    static final Color PURPLE_DEEP = new Color(56, 42, 85);
    /** The purple as a thin line or ring on the dark card (the fill purple barely shows there). */
    static final Color PURPLE_LIGHT = new Color(140, 116, 196);
    static final Color RED = BigPopup.P_RED;
    static final Color RED_DEEP = BigPopup.P_RED_LEDGE;

    // the light look (a panel marked light(): everything inside it follows)
    static final String LIGHT = "popkit.light";
    static final Color L_BG = BigPopup.PL_CARD;
    static final Color L_EDGE = BigPopup.PL_EDGE;
    static final Color L_FIELD = new Color(246, 243, 237);
    static final Color L_LINE = new Color(230, 223, 210);
    static final Color L_CHIP = BigPopup.PL_BTN;
    static final Color L_CHIP_EDGE = BigPopup.PL_BTN_LEDGE;
    static final Color L_INK = BigPopup.PL_TITLE;
    static final Color L_SUB = BigPopup.PL_TEXT;

    /** Is {@code c} inside a panel drawn the light way? */
    static boolean lit(Component c) {
        for (; c != null; c = c.getParent()) {
            if (c instanceof JComponent && Boolean.TRUE.equals(((JComponent) c).getClientProperty(LIGHT))) return true;
        }
        return false;
    }
    static Color cBg(Component c) { return lit(c) ? L_BG : BG; }
    static Color cField(Component c) { return lit(c) ? L_FIELD : FIELD; }
    static Color cLine(Component c) { return lit(c) ? L_LINE : LINE; }
    static Color cChip(Component c) { return lit(c) ? L_CHIP : CHIP; }
    static Color cChipEdge(Component c) { return lit(c) ? L_CHIP_EDGE : CHIP_EDGE; }
    static Color cInk(Component c) { return lit(c) ? L_INK : Color.WHITE; }
    static Color cSub(Component c) { return lit(c) ? L_SUB : SUB; }

    // ── the window ───────────────────────────────────────────────────────────

    /** A modal panel drawn inside the app: pops in, the screen behind blurs. */
    static BigPopup.InDialog dialog(Window owner, String title) {
        BigPopup.InDialog d = AcctKit.dialog(owner, title, true);
        d.getRootPane().registerKeyboardAction(e -> d.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        return d;
    }

    /** Puts {@code frame} in the dialog, sizes it, centres it on {@code owner} and shows it (blocks). */
    static void show(BigPopup.InDialog d, JComponent frame, Window owner) {
        d.setContentPane(frame);
        d.pack();
        float arc = uf(26) * 2;
        if (frame instanceof TabFrame) d.shadowTop = ((TabFrame) frame).tabRise();
        try {
            d.setShape(new RoundRectangle2D.Float(0, 0, d.getWidth(), d.getHeight(), arc, arc));
        } catch (Exception ignored) {
        }
        d.setLocationRelativeTo(owner);
        d.setVisible(true);
    }

    // ── motion ───────────────────────────────────────────────────────────────

    /**
     * A clock that starts the first time its panel is really drawn on screen -- not in the
     * picture taken for the opening pop -- so things inside arrive just after it lands.
     */
    static final class Intro {
        private final JComponent owner;
        private final int length;
        private long start;
        private Timer timer;

        Intro(JComponent owner, int lengthMs) {
            this.owner = owner;
            this.length = lengthMs;
        }

        /** Milliseconds since it started; starts it on the first real paint. */
        float ms() {
            if (start == 0) {
                if (owner.isPaintingForPrint() || !owner.isShowing()) return 0f;
                start = System.nanoTime();
                timer = new Timer(15, e -> {
                    owner.repaint();
                    if (peek() > length) ((Timer) e.getSource()).stop();
                });
                timer.setCoalesce(true);
                timer.start();
            }
            return peek();
        }

        /** Milliseconds since it started, without starting it. */
        float peek() { return start == 0 ? 0f : (System.nanoTime() - start) / 1e6f; }

        boolean started() { return start != 0; }

        boolean done() { return start != 0 && peek() > length; }

        /** 0..1 progress of a part that starts {@code delay} ms in and takes {@code dur} ms. */
        float p(float delay, float dur) { return clamp((peek() - delay) / dur); }
    }

    static float clamp(float v) { return Math.max(0f, Math.min(1f, v)); }

    static float out(float p) { float q = 1f - p; return 1f - q * q * q; }

    static float back(float p, float c1) {
        float c3 = c1 + 1f, q = p - 1f;
        return 1f + c3 * q * q * q + c1 * q * q;
    }

    /**
     * Draws a panel's parts each at its own point of arriving (body, then buttons): parts
     * listed in {@code timing} as {delay, duration}; anything else is drawn as usual.
     * Each part is drawn by Swing's own child painting (clipped to that part, shifted and
     * faded) -- never by calling a child's paint directly, which drew a ghost copy of the
     * whole panel into parts that redraw themselves.
     */
    static void paintStaged(JComponent parent, Graphics g, Intro intro, java.util.Map<Component, float[]> timing,
                            java.util.function.Consumer<Graphics> superPaint) {
        Component[] kids = parent.getComponents();
        java.awt.geom.Area rest = new java.awt.geom.Area(new Rectangle(0, 0, parent.getWidth(), parent.getHeight()));
        for (Component c : kids) {
            float[] t = timing.get(c);
            if (t == null || !c.isVisible()) continue;
            rest.subtract(new java.awt.geom.Area(c.getBounds()));
            float p = intro.p(t[0], t[1]);
            if (p <= 0f) continue;
            float rise = (1f - out(p)) * uf(14);
            Graphics2D cg = (Graphics2D) g.create();
            cg.clip(new Rectangle(c.getX(), c.getY() - u(20), c.getWidth(), c.getHeight() + u(40)));
            cg.translate(0, rise);
            cg.clip(c.getBounds());
            if (p < 1f) cg.setComposite(AlphaComposite.SrcOver.derive(clamp(p * 1.4f)));
            superPaint.accept(cg);
            cg.dispose();
        }
        // everything that isn't arriving (the X...)
        Graphics2D cg = (Graphics2D) g.create();
        cg.clip(rest);
        superPaint.accept(cg);
        cg.dispose();
    }

    /** A body that runs its own arrival (its tiles come in one by one): the panel leaves it alone. */
    static final String OWN_INTRO = "popkit.ownIntro";

    // ── icons drawn for the tiles and tabs ───────────────────────────────────

    enum Glyph { CLOCK, KEY, WIFI, LIST, BAN, BOARD, STAR, PEN, USER, CROP, SHARE, CROWN, SWORDS, NONE }

    static void glyph(Graphics2D g0, Glyph gl, float cx, float cy, float size, Color ink) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.translate(cx - size / 2f, cy - size / 2f);
        float k = size / 24f;
        g.scale(k, k);
        g.setColor(ink);
        g.setStroke(new BasicStroke(2.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        switch (gl) {
            case CLOCK:
                g.draw(new Ellipse2D.Float(3, 3, 18, 18));
                g.draw(new Line2D.Float(12, 7, 12, 12));
                g.draw(new Line2D.Float(12, 12, 15.5f, 14));
                break;
            case KEY:
                g.draw(new RoundRectangle2D.Float(2.5f, 6, 19, 12, 6, 6));
                for (float x : new float[] {6.5f, 10, 14, 17.5f}) g.draw(new Line2D.Float(x, 10, x + 0.01f, 10));
                g.draw(new Line2D.Float(8, 14, 16, 14));
                break;
            case WIFI: {
                g.draw(new Arc2D.Float(3, 5, 18, 18, 35, 110, Arc2D.OPEN));
                g.draw(new Arc2D.Float(6.5f, 9.5f, 11, 11, 35, 110, Arc2D.OPEN));
                g.fill(new Ellipse2D.Float(10.6f, 16.3f, 2.8f, 2.8f));
                break;
            }
            case LIST:
                g.draw(new Line2D.Float(5, 7, 19, 7));
                g.draw(new Line2D.Float(5, 12, 15, 12));
                g.draw(new Line2D.Float(5, 17, 11, 17));
                break;
            case BAN:
                g.draw(new Ellipse2D.Float(3.5f, 3.5f, 17, 17));
                g.draw(new Line2D.Float(6.5f, 6.5f, 17.5f, 17.5f));
                break;
            case BOARD:
                g.draw(new RoundRectangle2D.Float(4, 4, 16, 16, 3, 3));
                g.fill(new Rectangle2D.Float(4, 4, 8, 8));
                g.fill(new Rectangle2D.Float(12, 12, 8, 8));
                break;
            case STAR: {
                Path2D p = new Path2D.Float();
                for (int i = 0; i < 10; i++) {
                    double a = Math.toRadians(-90 + i * 36);
                    float r = i % 2 == 0 ? 9f : 4f;
                    float x = 12 + (float) Math.cos(a) * r, y = 12.6f + (float) Math.sin(a) * r;
                    if (i == 0) p.moveTo(x, y); else p.lineTo(x, y);
                }
                p.closePath();
                g.draw(p);
                break;
            }
            case PEN:
                g.draw(new Line2D.Float(5, 19, 6, 15));
                g.draw(new Line2D.Float(6, 15, 16, 5));
                g.draw(new Line2D.Float(16, 5, 19, 8));
                g.draw(new Line2D.Float(19, 8, 9, 18));
                g.draw(new Line2D.Float(9, 18, 5, 19));
                break;
            case USER:
                g.draw(new Ellipse2D.Float(8, 3.5f, 8, 8));
                g.draw(new Arc2D.Float(4, 13.5f, 16, 14, 0, 180, Arc2D.OPEN));
                break;
            case CROP:
                g.draw(new Line2D.Float(7, 3, 7, 17));
                g.draw(new Line2D.Float(7, 17, 21, 17));
                g.draw(new Line2D.Float(3, 7, 17, 7));
                g.draw(new Line2D.Float(17, 7, 17, 21));
                break;
            case SHARE:
                g.draw(new Line2D.Float(12, 3.5f, 12, 14));
                g.draw(new Line2D.Float(8, 7.5f, 12, 3.5f));
                g.draw(new Line2D.Float(16, 7.5f, 12, 3.5f));
                g.draw(new Line2D.Float(5, 12, 5, 20));
                g.draw(new Line2D.Float(5, 20, 19, 20));
                g.draw(new Line2D.Float(19, 20, 19, 12));
                break;
            case CROWN: {
                Path2D p = new Path2D.Float();
                p.moveTo(4, 17); p.lineTo(3, 8); p.lineTo(8, 12); p.lineTo(12, 6);
                p.lineTo(16, 12); p.lineTo(21, 8); p.lineTo(20, 17); p.closePath();
                g.draw(p);
                g.draw(new Line2D.Float(4.5f, 20, 19.5f, 20));
                break;
            }
            case SWORDS:
                g.draw(new Line2D.Float(5, 3, 14.5f, 12.5f));
                g.draw(new Line2D.Float(19, 3, 9.5f, 12.5f));
                g.draw(new Line2D.Float(12, 16, 16, 12));
                g.draw(new Line2D.Float(8, 12, 12, 16));
                g.draw(new Line2D.Float(14.5f, 14.5f, 19, 19));
                g.draw(new Line2D.Float(9.5f, 14.5f, 5, 19));
                break;
            default:
                break;
        }
        g.dispose();
    }

    /** The gold tile with its ledge, an icon (or a character, like ½) in it. */
    static void tile(Graphics2D g, float x, float y, float size, Glyph gl, String chr, Color fill, Color ledge) {
        float a = size * 0.6f;
        g.setColor(ledge);
        g.fill(new RoundRectangle2D.Float(x, y + uf(4), size, size, a, a));
        g.setColor(fill);
        g.fill(new RoundRectangle2D.Float(x, y, size, size, a, a));
        Color ink = BigPopup.inkOn(fill);
        if (chr != null) {
            g.setFont(AcctKit.display(size / AcctKit.S * 0.5f));
            g.setColor(ink);
            FontMetrics fm = g.getFontMetrics();
            g.drawString(chr, x + (size - fm.stringWidth(chr)) / 2f, y + size / 2f + (fm.getAscent() - fm.getDescent()) / 2f);
        } else if (gl != null && gl != Glyph.NONE) {
            glyph(g, gl, x + size / 2f, y + size / 2f, size * 0.46f, ink);
        }
    }

    // ── design 2: icon tile, title, line, body, buttons ──────────────────────

    /** Pickers and info panels. */
    static final class Frame extends JPanel {
        private final Glyph glyph;
        private final String chr;
        private final String title;
        private final JComponent body;
        private final JComponent buttons;
        private final ResultCard.XBtn x;
        private final java.util.List<String> subLines = new java.util.ArrayList<>();
        private final String sub;
        private final int width;

        Frame(int width, Glyph glyph, String chr, String title, String sub, JComponent body, JComponent buttons, Runnable onClose) {
            super(null);
            this.width = width;
            this.glyph = glyph;
            this.chr = chr;
            this.title = title;
            this.sub = sub == null ? "" : sub;
            this.body = body;
            this.buttons = buttons;
            setOpaque(false);
            if (body != null) add(body);
            if (buttons != null) add(buttons);
            if (onClose != null) {
                x = new XDark();
                x.onClick(onClose);
                add(x);
            } else {
                x = null;
            }
            wrapSub();
            if (body != null && !Boolean.TRUE.equals(body.getClientProperty(OWN_INTRO))) timing.put(body, new float[] {40, 280});
            if (buttons != null) timing.put(buttons, new float[] {110, 280});
        }

        final Intro intro = new Intro(this, 900);
        private final java.util.Map<Component, float[]> timing = new java.util.HashMap<>();
        private long clashAt;
        private Color accent = GOLD, accentDeep = GOLD_DEEP;

        /** Draws it (and everything in it) the light way: white card, dark words. */
        Frame light() { putClientProperty(LIGHT, Boolean.TRUE); return this; }

        /** The icon tile in purple instead of gold. */
        Frame purple() { accent = PURPLE; accentDeep = PURPLE_DEEP; repaint(); return this; }

        /** The icon tile gives a big shake (the swords clashing: a challenge going out). */
        void clash() {
            clashAt = System.nanoTime();
            Timer t = new Timer(15, null);
            t.addActionListener(e -> { repaint(); if ((System.nanoTime() - clashAt) / 1e6f > 500) t.stop(); });
            t.start();
        }

        @Override protected void paintChildren(Graphics g) {
            if (intro.done()) super.paintChildren(g);
            else paintStaged(this, g, intro, timing, super::paintChildren);
        }

        private int pad() { return u(34); }
        private boolean hasTile() { return glyph != null || chr != null; }

        private void wrapSub() {
            subLines.clear();
            if (sub.isEmpty()) return;
            FontMetrics fm = getFontMetrics(ui(16, 500));
            int room = width - 2 * pad();
            for (String para : sub.split("\n")) {
                StringBuilder cur = new StringBuilder();
                for (String w : para.trim().split("\\s+")) {
                    String next = cur.length() == 0 ? w : cur + " " + w;
                    if (fm.stringWidth(next) > room && cur.length() > 0) {
                        subLines.add(cur.toString());
                        cur = new StringBuilder(w);
                    } else {
                        cur = new StringBuilder(next);
                    }
                }
                subLines.add(cur.toString());
            }
        }

        private int headH() {
            int y = u(38);
            if (hasTile()) y += u(64) + u(20);
            y += getFontMetrics(display(32)).getAscent();
            if (!subLines.isEmpty()) y += u(10) + subLines.size() * Math.round(getFontMetrics(ui(16, 500)).getHeight() * 1.15f);
            return y;
        }

        @Override public Dimension getPreferredSize() {
            int h = headH();
            if (body != null) h += u(22) + body.getPreferredSize().height;
            if (buttons != null) h += u(28) + buttons.getPreferredSize().height;
            h += u(32);
            return new Dimension(width, h);
        }

        @Override public void doLayout() {
            int w = getWidth(), pad = pad();
            int y = headH();
            int bh = buttons == null ? 0 : buttons.getPreferredSize().height;
            int by = getHeight() - u(32) - bh;
            if (buttons != null) buttons.setBounds(pad, by, w - 2 * pad, bh);
            if (body != null) {
                int top = y + u(22);
                int bottom = buttons == null ? getHeight() - u(32) : by - u(28);
                body.setBounds(pad, top, w - 2 * pad, Math.max(0, bottom - top));
            }
            if (x != null) x.setBounds(w - u(40) - u(14), u(14), u(40), u(40));
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = AcctKit.quality(g0);
            int w = getWidth(), h = getHeight();
            float arc = uf(26) * 2;
            boolean light = lit(this);
            g.setColor(light ? L_BG : BG);
            g.fill(new RoundRectangle2D.Float(0, 0, w, h, arc, arc));
            g.setColor(light ? L_EDGE : new Color(255, 255, 255, 14));
            g.draw(new RoundRectangle2D.Float(0.5f, 0.5f, w - 1, h - 1, arc, arc));
            float y = u(38);
            float ms = intro.ms();
            if (hasTile()) {
                // the tile drops in with a bounce, then wobbles once and settles
                float ts = uf(64);
                float p = clamp(ms / 360f);
                if (p > 0f) {
                    Graphics2D gt = (Graphics2D) g.create();
                    float s = 0.55f + 0.45f * back(p, 2.2f);
                    float drop = (1f - out(p)) * -uf(26);
                    float wob = ms > 300 ? (float) (Math.sin((ms - 300) / 55f) * Math.exp(-(ms - 300) / 160f)) * 9f : 0f;
                    if (clashAt != 0) {
                        float c = (System.nanoTime() - clashAt) / 1e6f;
                        wob += (float) (Math.sin(c / 30f) * Math.exp(-c / 140f)) * 22f;
                        float pop = (float) Math.max(0, Math.sin(Math.min(1f, c / 220f) * Math.PI)) * 0.18f;
                        s += pop;
                    }
                    gt.translate(w / 2f, y + ts / 2f + drop);
                    gt.rotate(Math.toRadians(wob));
                    gt.scale(s, s);
                    gt.setComposite(AlphaComposite.SrcOver.derive(clamp(p * 2f)));
                    tile(gt, -ts / 2f, -ts / 2f, ts, glyph, chr, accent, accentDeep);
                    gt.dispose();
                }
                y += ts + u(20);
            }
            g.setFont(display(32));
            g.setColor(light ? L_INK : Color.WHITE);
            FontMetrics fm = g.getFontMetrics();
            y += fm.getAscent();
            g.drawString(title, (w - fm.stringWidth(title)) / 2f, y - fm.getDescent() * 0.3f);
            if (!subLines.isEmpty()) {
                g.setFont(ui(16, 500));
                g.setColor(light ? L_SUB : SUB);
                FontMetrics fs = g.getFontMetrics();
                float lh = Math.round(fs.getHeight() * 1.15f);
                y += u(10);
                for (String l : subLines) {
                    g.drawString(l, (w - fs.stringWidth(l)) / 2f, y + fs.getAscent());
                    y += lh;
                }
            }
            g.dispose();
        }
    }

    /** The X in a dark card's corner. */
    static final class XDark extends ResultCard.XBtn {
        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = AcctKit.quality(g0);
            int w = getWidth(), h = getHeight();
            g.translate(w / 2f, h / 2f);
            float sq = 1f - 0.18f * pressValue();
            g.scale(sq, sq);
            g.rotate(Math.toRadians(90 * spinValue()));
            float c = uf(7f);
            g.setColor(cSub(this));
            g.setStroke(new BasicStroke(uf(2.6f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new Line2D.Float(-c, -c, c, c));
            g.draw(new Line2D.Float(c, -c, -c, c));
            g.dispose();
        }
    }

    // ── design 5: the purple tab (forms) ─────────────────────────────────────

    static final class TabFrame extends JPanel {
        private final Glyph glyph;
        private final String title, sub;
        private final JComponent body, buttons;
        private final XDark x;
        private final int width;
        private final java.util.List<String> subLines = new java.util.ArrayList<>();

        TabFrame(int width, Glyph glyph, String title, String sub, JComponent body, JComponent buttons, Runnable onClose) {
            super(null);
            this.width = width;
            this.glyph = glyph;
            this.title = title;
            this.sub = sub == null ? "" : sub;
            this.body = body;
            this.buttons = buttons;
            setOpaque(false);
            if (body != null) add(body);
            if (buttons != null) add(buttons);
            if (onClose != null) {
                x = new XDark();
                x.onClick(onClose);
                add(x);
            } else {
                x = null;
            }
            FontMetrics fm = getFontMetrics(ui(17, 500));
            int room = width - 2 * u(30) - u(40);
            StringBuilder cur = new StringBuilder();
            for (String w : this.sub.trim().split("\\s+")) {
                if (w.isEmpty()) continue;
                String next = cur.length() == 0 ? w : cur + " " + w;
                if (fm.stringWidth(next) > room && cur.length() > 0) {
                    subLines.add(cur.toString());
                    cur = new StringBuilder(w);
                } else {
                    cur = new StringBuilder(next);
                }
            }
            if (cur.length() > 0) subLines.add(cur.toString());
            if (body != null && !Boolean.TRUE.equals(body.getClientProperty(OWN_INTRO))) timing.put(body, new float[] {50, 280});
            if (buttons != null) timing.put(buttons, new float[] {120, 280});
        }

        final Intro intro = new Intro(this, 900);
        private final java.util.Map<Component, float[]> timing = new java.util.HashMap<>();

        @Override protected void paintChildren(Graphics g) {
            if (intro.done()) super.paintChildren(g);
            else paintStaged(this, g, intro, timing, super::paintChildren);
        }

        /** Draws it (and everything in it) the light way: white card, dark words. */
        TabFrame light() { putClientProperty(LIGHT, Boolean.TRUE); return this; }

        /** How far the tab sticks up above the card. */
        int tabRise() { return u(22); }

        private int headH() {
            int y = tabRise() + u(46);
            if (!subLines.isEmpty()) y += subLines.size() * Math.round(getFontMetrics(ui(17, 500)).getHeight() * 1.15f);
            return y;
        }

        @Override public Dimension getPreferredSize() {
            int h = headH();
            if (body != null) h += u(18) + body.getPreferredSize().height;
            if (buttons != null) h += u(26) + buttons.getPreferredSize().height;
            h += u(30);
            return new Dimension(width, h);
        }

        @Override public void doLayout() {
            int w = getWidth(), pad = u(30);
            int bh = buttons == null ? 0 : buttons.getPreferredSize().height;
            int by = getHeight() - u(30) - bh;
            if (buttons != null) buttons.setBounds(pad, by, w - 2 * pad, bh);
            if (body != null) {
                int top = headH() + u(18);
                int bottom = buttons == null ? getHeight() - u(30) : by - u(26);
                body.setBounds(pad, top, w - 2 * pad, Math.max(0, bottom - top));
            }
            if (x != null) x.setBounds(w - u(40) - u(14), tabRise() + u(14), u(40), u(40));
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = AcctKit.quality(g0);
            int w = getWidth(), h = getHeight(), top = tabRise();
            float arc = uf(26) * 2;
            boolean light = lit(this);
            g.setColor(light ? L_BG : BG);
            g.fill(new RoundRectangle2D.Float(0, top, w, h - top, arc, arc));
            g.setColor(light ? L_EDGE : new Color(255, 255, 255, 14));
            g.draw(new RoundRectangle2D.Float(0.5f, top + 0.5f, w - 1, h - top - 1, arc, arc));
            // the tab: slides down into place with a little bounce
            float tp = clamp(intro.ms() / 340f);
            Font tf = display(22);
            FontMetrics fm = g.getFontMetrics(tf);
            float ic = uf(20), padX = uf(18), gap = uf(10);
            float tw = padX * 2 + ic + gap + fm.stringWidth(title), th = uf(44);
            float tx = uf(28), ty = (1f - back(tp, 1.8f)) * -uf(30), ta = uf(14) * 2;
            Graphics2D g0t = g;
            g = (Graphics2D) g.create();
            g.clip(new Rectangle(0, 0, w, Math.round(top + th + uf(6))));
            g.setComposite(AlphaComposite.SrcOver.derive(clamp(tp * 2f)));
            g.setColor(PURPLE_DEEP);
            g.fill(new RoundRectangle2D.Float(tx, ty + uf(4), tw, th, ta, ta));
            g.setColor(PURPLE);
            g.fill(new RoundRectangle2D.Float(tx, ty, tw, th, ta, ta));
            glyph(g, glyph, tx + padX + ic / 2f, ty + th / 2f, ic, Color.WHITE);
            g.setFont(tf);
            g.setColor(Color.WHITE);
            g.drawString(title, tx + padX + ic + gap, ty + th / 2f + (fm.getAscent() - fm.getDescent()) / 2f);
            g.dispose();
            g = g0t;
            // the line under it
            if (!subLines.isEmpty()) {
                g.setFont(ui(17, 500));
                g.setColor(light ? L_SUB : SUB);
                FontMetrics fs = g.getFontMetrics();
                float lh = Math.round(fs.getHeight() * 1.15f);
                float y = top + u(46);
                for (String l : subLines) {
                    g.drawString(l, u(30), y + fs.getAscent() - fs.getDescent() / 2f);
                    y += lh;
                }
            }
            g.dispose();
        }
    }

    // ── buttons ──────────────────────────────────────────────────────────────

    static ResultCard.Btn gold(String text, Runnable r) { return btn(text, GOLD, GOLD_DEEP, DARK_INK, r); }
    static ResultCard.Btn purple(String text, Runnable r) { return btn(text, PURPLE, PURPLE_DEEP, Color.WHITE, r); }
    static ResultCard.Btn dark(String text, Runnable r) { return btn(text, CHIP, CHIP_EDGE, INK, r); }
    static ResultCard.Btn soft(String text, Runnable r) { return btn(text, L_CHIP, L_CHIP_EDGE, BigPopup.PL_BTN_INK, r); }
    static ResultCard.Btn red(String text, Runnable r) { return btn(text, RED, RED_DEEP, Color.WHITE, r); }

    static ResultCard.Btn btn(String text, Color fill, Color ledge, Color ink, Runnable r) {
        ResultCard.Btn b = new ResultCard.Btn(text, fill, ledge, ink);
        if (r != null) b.onClick(() -> {
            SoundManager.playExtraSound("tap.wav");
            r.run();
        });
        b.setPreferredSize(new Dimension(u(140), u(58)));
        return b;
    }

    /** Buttons side by side, equal widths. */
    static JComponent row(JComponent... bs) {
        JPanel p = new JPanel(new GridLayout(1, bs.length, u(12), 0));
        p.setOpaque(false);
        for (JComponent b : bs) p.add(b);
        p.setPreferredSize(new Dimension(u(300), u(58)));
        return p;
    }

    /** Buttons stacked, full width (the first on top). */
    static JComponent stack(JComponent... bs) {
        JPanel p = new JPanel(new GridLayout(bs.length, 1, 0, u(10)));
        p.setOpaque(false);
        for (JComponent b : bs) p.add(b);
        p.setPreferredSize(new Dimension(u(300), bs.length * u(58) + (bs.length - 1) * u(10)));
        return p;
    }

    // ── small pieces ─────────────────────────────────────────────────────────

    /** A small grey label over a group ("Bullet", "IP address"), optionally with an icon. */
    static JComponent label(String text, Glyph icon) {
        JComponent c = new JComponent() {
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = AcctKit.quality(g0);
                g.setFont(ui(13, 600));
                Color sub = cSub(this);   // (light panels too)
                g.setColor(sub);
                FontMetrics fm = g.getFontMetrics();
                float x = 0;
                if (icon != null) {
                    glyph(g, icon, uf(7), getHeight() / 2f, uf(14), sub);
                    x = uf(20);
                }
                g.drawString(text, x, getHeight() / 2f + (fm.getAscent() - fm.getDescent()) / 2f);
                g.dispose();
            }
        };
        c.setPreferredSize(new Dimension(u(100), u(22)));
        return c;
    }

    /**
     * Tiles that share one gold highlight: picking another glides the gold across to it
     * (between rows too), and the new one gives a little pop.
     */
    static final class ChoiceGroup {
        final java.util.List<Choice> tiles = new java.util.ArrayList<>();
        private Choice from, to;
        private final AcctKit.Tween glide = new AcctKit.Tween(() -> { for (Choice c : tiles) c.repaint(); })
                .ease(p -> back(p, 1.2f));

        void add(Choice c) {
            tiles.add(c);
            c.group = this;
            if (c.picked) to = c;
        }

        /** Moves the gold to {@code c} (sliding there from the one picked before). */
        void pick(Choice c) {
            from = to != null && to != c && to.isShowing() ? to : null;
            to = c;
            for (Choice t : tiles) t.picked = t == c;
            glide.set(from == null ? 1f : 0f);
            if (from != null) glide.to(1f, 260);
            c.pop();
            for (Choice t : tiles) t.repaint();
        }

        /** Puts the gold on {@code c} straight away (no glide). */
        void quiet(Choice c) {
            from = null;
            to = c;
            glide.set(1f);
            for (Choice t : tiles) if (t != c) { t.picked = false; t.repaint(); }
        }

        /** Where the gold is now, in {@code c}'s own coordinates (null: not over it). */
        Rectangle2D goldIn(Choice c) {
            if (to == null) return null;
            if (from == null || glide.value() >= 1f) return to == c ? new Rectangle2D.Float(0, 0, c.getWidth(), c.getHeight()) : null;
            Container root = SwingUtilities.getAncestorOfClass(JDialog.class, c);
            if (root == null) root = c.getParent();
            Rectangle a = SwingUtilities.convertRectangle(from.getParent(), from.getBounds(), root);
            Rectangle b = SwingUtilities.convertRectangle(to.getParent(), to.getBounds(), root);
            float t = glide.value();
            float x = a.x + (b.x - a.x) * t, y = a.y + (b.y - a.y) * t;
            float w = a.width + (b.width - a.width) * t, h = a.height + (b.height - a.height) * t;
            Point me = SwingUtilities.convertPoint(c.getParent(), c.getLocation(), root);
            Rectangle2D r = new Rectangle2D.Float(x - me.x, y - me.y, w, h);
            Rectangle2D mine = new Rectangle2D.Float(0, 0, c.getWidth(), c.getHeight());
            return r.intersects(mine) ? r : null;
        }
    }

    /** A choice tile: dark, or gold when it's the picked one; lifts on hover, pops in. */
    static class Choice extends JComponent {
        String text;
        String sub;
        boolean picked;
        private boolean hover, down;
        Runnable onPick;
        ChoiceGroup group;
        private final AcctKit.Tween lift = new AcctKit.Tween(this).ease(AcctKit::easeOutBack);
        private final AcctKit.Tween popT = new AcctKit.Tween(this);
        private final AcctKit.Tween flash = new AcctKit.Tween(this);
        private float fontPx = 17;
        /** When it arrives, after its panel lands (ms), and from which side (px). */
        float appearDelay = -1, fromX, fromY = 10;
        private final Intro intro = new Intro(this, 2400);

        Choice(String text) {
            this.text = text;
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; lift.to(1f, 240); }
                @Override public void mouseExited(MouseEvent e) { hover = false; down = false; lift.to(0f, 200); }
                @Override public void mousePressed(MouseEvent e) { down = true; repaint(); }
                @Override public void mouseReleased(MouseEvent e) {
                    boolean go = down && contains(e.getPoint()) && isEnabled();
                    down = false;
                    repaint();
                    if (go && onPick != null) {
                        SoundManager.playExtraSound("tap.wav");
                        onPick.run();
                    }
                }
            });
            setPreferredSize(new Dimension(u(110), u(56)));
        }

        Choice font(float px) { fontPx = px; return this; }

        /** Arrives {@code delayMs} after its panel lands, sliding in from (dx, dy). */
        Choice appear(float delayMs, float dx, float dy) {
            appearDelay = delayMs;
            fromX = dx;
            fromY = dy;
            return this;
        }

        void setPicked(boolean on) {
            picked = on;
            if (group != null && on) group.quiet(this);
            repaint();
        }

        /** Makes it the picked one, the gold gliding over from the last one (if in a group). */
        void pickNow() {
            if (group != null) group.pick(this);
            else { picked = true; pop(); }
        }

        void pop() { popT.set(0f); popT.to(1f, 300); }

        /** A quick bright flash (sending a challenge from it). */
        void flashOnce() { flash.set(0f); flash.to(1f, 420); }

        @Override public void setEnabled(boolean on) {
            super.setEnabled(on);
            setCursor(Cursor.getPredefinedCursor(on ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
            repaint();
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = AcctKit.quality(g0);
            int w = getWidth(), h = getHeight();
            // arriving: pops in from a little off, after its delay
            if (appearDelay >= 0) {
                float ms = intro.ms();
                float p = clamp((ms - appearDelay) / 300f);
                if (p <= 0f) { g.dispose(); return; }
                if (p < 1f) {
                    float e = back(p, 1.7f);
                    g.translate((1f - e) * fromX, (1f - e) * fromY);
                    float sc = 0.86f + 0.14f * e;
                    g.translate(w / 2f, h / 2f);
                    g.scale(sc, sc);
                    g.translate(-w / 2f, -h / 2f);
                    g.setComposite(AlphaComposite.SrcOver.derive(clamp(p * 1.8f)));
                }
            }
            // the pick pop: 1 -> 1.04 -> 1
            float pp = popT.value();
            if (pp > 0f && pp < 1f) {
                float sc = 1f + 0.05f * (float) Math.sin(pp * Math.PI);
                g.translate(w / 2f, h / 2f);
                g.scale(sc, sc);
                g.translate(-w / 2f, -h / 2f);
            }
            if (!isEnabled()) g.setComposite(AlphaComposite.SrcOver.derive(0.45f));
            float ledge = uf(4), top = uf(2);
            float press = down ? ledge : 0f, lf = uf(2) * lift.value();
            float bh = h - top - ledge, by = top + press - lf, a = uf(14) * 2;
            RoundRectangle2D ledgeShape = new RoundRectangle2D.Float(0, top + ledge, w, bh, a, a);
            RoundRectangle2D body = new RoundRectangle2D.Float(0, by, w, bh, a, a);
            // where the gold is: all of it (picked), none, or the part sliding past
            Rectangle2D gold = group != null ? group.goldIn(this) : picked ? new Rectangle2D.Float(0, 0, w, h) : null;
            float cover = gold == null ? 0f : (float) (gold.createIntersection(new Rectangle2D.Float(0, 0, w, h)).getWidth()
                    * gold.createIntersection(new Rectangle2D.Float(0, 0, w, h)).getHeight() / Math.max(1f, w * h));
            boolean light = lit(this);
            Color chip = light ? L_CHIP : CHIP;
            g.setColor(light ? L_CHIP_EDGE : CHIP_EDGE);
            g.fill(ledgeShape);
            g.setColor(hover && cover < 0.5f ? ResultCard.mix(chip, light ? Color.BLACK : Color.WHITE, light ? 0.035f : 0.06f) : chip);
            g.fill(body);
            if (gold != null) {
                Graphics2D gg = (Graphics2D) g.create();
                gg.clip(new Rectangle2D.Double(gold.getX(), gold.getY(), gold.getWidth(), gold.getHeight()));
                gg.setColor(GOLD_DEEP);
                gg.fill(ledgeShape);
                gg.setColor(GOLD);
                gg.fill(body);
                gg.dispose();
            }
            float fl = flash.value();
            if (fl > 0f && fl < 1f) {
                g.setColor(new Color(255, 255, 255, Math.round(150 * (float) Math.sin(fl * Math.PI))));
                g.fill(body);
            }
            boolean inkDark = cover >= 0.5f;
            paintInside(g, w, by, bh, inkDark ? DARK_INK : light ? L_INK : Color.WHITE);
            g.dispose();
        }

        /** The words on it (a tile with a picture draws its own). */
        void paintInside(Graphics2D g, int w, float by, float bh, Color ink) {
            g.setFont(ui(fontPx, 700));
            FontMetrics fm = g.getFontMetrics();
            g.setColor(ink);
            if (sub == null || sub.isEmpty()) {
                g.drawString(text, (w - fm.stringWidth(text)) / 2f, by + bh / 2f + (fm.getAscent() - fm.getDescent()) / 2f);
            } else {
                Font sf = ui(12.5f, 500);
                FontMetrics fs = g.getFontMetrics(sf);
                float total = fm.getAscent() + uf(3) + fs.getAscent();
                float y = by + (bh - total) / 2f + fm.getAscent();
                g.drawString(text, (w - fm.stringWidth(text)) / 2f, y);
                g.setFont(sf);
                g.setColor(ink == DARK_INK ? new Color(31, 26, 20, 170) : cSub(this));
                g.drawString(sub, (w - fs.stringWidth(sub)) / 2f, y + uf(3) + fs.getAscent());
            }
        }
    }

    /** A dark rounded field around a text box; a gold ring grows in while you type, red (and a shake) on a mistake. */
    static final class Field extends JPanel {
        final JTextField text;
        private final AcctKit.Tween focus = new AcctKit.Tween(this);
        private boolean error;

        Field(String value, boolean editable) {
            super(new BorderLayout());
            setOpaque(false);
            setBorder(new EmptyBorder(0, u(16), 0, u(16)));
            text = new JTextField(value);
            text.setOpaque(false);
            text.setBorder(null);
            text.setEditable(editable);
            text.setFont(ui(16, 600));
            text.setForeground(Color.WHITE);
            text.setCaretColor(GOLD);
            text.setSelectionColor(new Color(226, 170, 22, 90));
            text.setSelectedTextColor(Color.WHITE);
            text.addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { focus.to(1f, 160); }
                @Override public void focusLost(FocusEvent e) { focus.to(0f, 200); }
            });
            text.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
                @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { setError(false); }
                @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { setError(false); }
                @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { }
            });
            add(text);
            setPreferredSize(new Dimension(u(300), u(52)));
            putClientProperty(AcctKit.DIM_PARENT, Boolean.TRUE);     // greys with its box while checking
        }

        @Override public void addNotify() {
            super.addNotify();
            if (lit(this)) {
                text.setForeground(L_INK);
                text.setSelectedTextColor(L_INK);
            }
        }

        /** Red ring (and a shake when it turns on). */
        void setError(boolean on) {
            if (on == error) return;
            error = on;
            if (on) AcctKit.shake(this);
            repaint();
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = AcctKit.quality(g0);
            float a = uf(14) * 2;
            float dim = AcctKit.dimOf(text);
            Color fill = cField(this);
            g.setColor(ResultCard.mix(fill, lit(this) ? new Color(236, 232, 225) : new Color(40, 39, 45), dim));
            g.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), a, a));
            g.setColor(cLine(this));
            g.draw(new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1, getHeight() - 1, a, a));
            float f = (error ? 1f : focus.value()) * (1f - dim);
            if (f > 0.01f) {
                // the ring grows out from the edge
                float sw = uf(2) * f, i = sw / 2f;
                g.setColor(error ? RED : new Color(GOLD.getRed(), GOLD.getGreen(), GOLD.getBlue(), Math.round(255 * Math.min(1f, f * 1.3f))));
                g.setStroke(new BasicStroke(Math.max(1f, sw)));
                g.draw(new RoundRectangle2D.Float(i, i, getWidth() - 2 * i, getHeight() - 2 * i, a, a));
            }
            g.dispose();
        }
    }

    /**
     * A line of words that slides down and fades in when it gets something to say (an error,
     * "No game found"), and goes again when it's emptied.
     */
    static final class Note extends JComponent {
        private String text = "";
        private Color color;
        private final AcctKit.Tween show = new AcctKit.Tween(this::changed);

        Note(Color color) {
            this.color = color;
            setOpaque(false);
            show.set(0f);
        }

        private void changed() {
            Window w = SwingUtilities.getWindowAncestor(this);
            revalidate();
            if (w != null && !(w instanceof JFrame)) w.pack();
            repaint();
        }

        void say(String t) { say(t, color); }

        void say(String t, Color c) {
            boolean on = t != null && !t.isBlank();
            if (on) { text = t; color = c; }
            show.to(on ? 1f : 0f, on ? 260 : 180);
            repaint();
        }

        boolean showing() { return show.target() > 0f; }

        @Override public Dimension getPreferredSize() {
            return new Dimension(u(200), Math.round(uf(26) * out(show.value())));
        }

        @Override protected void paintComponent(Graphics g0) {
            float v = show.value();
            if (v <= 0.01f || text.isEmpty()) return;
            Graphics2D g = AcctKit.quality(g0);
            g.setFont(ui(14, 600));
            FontMetrics fm = g.getFontMetrics();
            g.setComposite(AlphaComposite.SrcOver.derive(clamp(v)));
            g.setColor(color);
            float y = uf(6) + fm.getAscent() - (1f - out(v)) * uf(8);
            g.drawString(text, 0, y);
            g.dispose();
        }
    }

    /** Two (or more) choices in a dark well, the picked one raised. */
    static final class Segments extends JComponent {
        private final String[] items;
        int picked;
        java.util.function.IntConsumer onPick;
        private final AcctKit.Tween slide = new AcctKit.Tween(this).ease(AcctKit::easeOutBack);

        Segments(int picked, String... items) {
            this.items = items;
            this.picked = picked;
            slide.set(picked);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) {
                    int i = Math.max(0, Math.min(items.length - 1, e.getX() * items.length / Math.max(1, getWidth())));
                    if (i == Segments.this.picked) return;
                    SoundManager.playExtraSound("tap.wav");
                    pick(i);
                    if (onPick != null) onPick.accept(i);
                }
            });
            setPreferredSize(new Dimension(u(300), u(52)));
        }

        void pick(int i) {
            picked = i;
            slide.to(i, 320);
            repaint();
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = AcctKit.quality(g0);
            int w = getWidth(), h = getHeight();
            float a = uf(14) * 2, p = uf(5);
            boolean light = lit(this);
            g.setColor(light ? L_FIELD : FIELD);
            g.fill(new RoundRectangle2D.Float(0, 0, w, h, a, a));
            g.setColor(light ? L_LINE : LINE);
            g.draw(new RoundRectangle2D.Float(0.5f, 0.5f, w - 1, h - 1, a, a));
            float cw = (w - 2 * p) / items.length;
            float x = p + cw * slide.value();
            RoundRectangle2D.Float knob = new RoundRectangle2D.Float(x, p, cw, h - 2 * p, a * 0.7f, a * 0.7f);
            g.setColor(light ? Color.WHITE : CHIP);
            g.fill(knob);
            if (light) {
                g.setColor(L_LINE);
                g.draw(knob);
            }
            g.setFont(ui(15, 600));
            FontMetrics fm = g.getFontMetrics();
            for (int i = 0; i < items.length; i++) {
                g.setColor(i == picked ? (light ? L_INK : Color.WHITE) : (light ? L_SUB : SUB));
                float cx = p + cw * i + cw / 2f;
                g.drawString(items[i], cx - fm.stringWidth(items[i]) / 2f, h / 2f + (fm.getAscent() - fm.getDescent()) / 2f);
            }
            g.dispose();
        }
    }

    /** A label that wraps to the width it's given (and says how tall that makes it). */
    static final class Wrap extends JPanel {
        private final JLabel label;
        private final String raw;

        Wrap(JLabel label) {
            super(new BorderLayout());
            this.label = label;
            this.raw = label.getText();
            setOpaque(false);
            setAlignmentX(0f);
            add(label);
            setBorder(new EmptyBorder(u(10), u(2), 0, 0));
        }

        @Override public void setBounds(int x, int y, int w, int h) {
            label.setText("<html><div style='width:" + Math.round(Math.max(40, w - u(4)) * 0.75f) + "px'>" + raw + "</div></html>");
            super.setBounds(x, y, w, h);
        }

        @Override public Dimension getPreferredSize() {
            int w = getWidth() > 0 ? getWidth() : u(440);
            label.setText("<html><div style='width:" + Math.round(Math.max(40, w - u(4)) * 0.75f) + "px'>" + raw + "</div></html>");
            Dimension d = super.getPreferredSize();
            return new Dimension(w, d.height);
        }

        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
    }

    /** A rounded dark well holding rows (lists, shortcuts). */
    static JPanel well(JComponent inside) {
        JPanel p = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = AcctKit.quality(g0);
                float a = uf(18) * 2;
                g.setColor(cField(this));
                g.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), a, a));
                g.setColor(cLine(this));
                g.draw(new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1, getHeight() - 1, a, a));
                g.dispose();
            }
        };
        p.setOpaque(false);
        p.setBorder(new EmptyBorder(u(4), u(16), u(4), u(16)));
        p.add(inside);
        return p;
    }

    /** One row in a well: words on the left, something on the right, a line between rows. */
    static JComponent wellRow(String words, JComponent right, boolean first) {
        return new Row(words, right, first);
    }

    /** A row of a well: ripples in after its delay; can slide out and close the gap. */
    static final class Row extends JPanel {
        private final boolean first;
        float appearDelay = -1;
        private final Intro intro = new Intro(this, 2000);
        private final AcctKit.Tween leave = new AcctKit.Tween(this::leaving);
        private int fullH = -1;

        Row(String words, JComponent right, boolean first) {
            super(new BorderLayout(u(12), 0));
            this.first = first;
            setOpaque(false);
            setBorder(new EmptyBorder(u(10), u(2), u(10), u(2)));
            JLabel l = new JLabel(words) {
                @Override public void addNotify() {
                    super.addNotify();
                    // white words on the dark well, dark on the light one (a grey note stays grey)
                    if (lit(this) && Color.WHITE.equals(getForeground())) setForeground(L_INK);
                    else if (lit(this) && SUB.equals(getForeground())) setForeground(L_SUB);
                }
            };
            l.setFont(ui(15, 500));
            l.setForeground(Color.WHITE);
            add(l, BorderLayout.CENTER);
            if (right != null) add(right, BorderLayout.EAST);
            setAlignmentX(0f);
            if (right instanceof KeyCaps) {
                // hovering the row presses its key caps down, as if typed
                addMouseListener(new MouseAdapter() {
                    @Override public void mouseEntered(MouseEvent e) { ((KeyCaps) right).press(true); }
                    @Override public void mouseExited(MouseEvent e) { ((KeyCaps) right).press(false); }
                });
            }
        }

        Row appear(float delayMs) { appearDelay = delayMs; return this; }

        /** Slides out to the right, then the rows below move up to close the gap. */
        void leave(Runnable done) {
            fullH = getHeight();
            leave.to(1f, 420, () -> {
                Container p = getParent();
                if (p != null) {
                    p.remove(this);
                    p.revalidate();
                    p.repaint();
                }
                if (done != null) done.run();
            });
        }

        private void leaving() {
            float v = leave.value();
            if (v > 0.45f && fullH > 0) {
                int h = Math.round(fullH * (1f - out((v - 0.45f) / 0.55f)));
                setPreferredSize(new Dimension(getWidth(), h));
                setMaximumSize(new Dimension(Integer.MAX_VALUE, h));
                revalidate();
            }
            repaint();
        }

        @Override public void paint(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            float lv = leave.value();
            if (lv > 0f) {
                float p = out(Math.min(1f, lv / 0.45f));
                g.translate(p * getWidth() * 0.6f, 0);
                g.setComposite(AlphaComposite.SrcOver.derive(clamp(1f - p)));
            } else if (appearDelay >= 0) {
                float p = clamp((intro.ms() - appearDelay) / 280f);
                if (p <= 0f) { g.dispose(); return; }
                if (p < 1f) {
                    g.translate(0, (1f - out(p)) * uf(10));
                    g.setComposite(AlphaComposite.SrcOver.derive(clamp(p * 1.5f)));
                }
            }
            super.paint(g);
            g.dispose();
        }

        @Override protected void paintComponent(Graphics g0) {
            if (first) return;
            Graphics2D g = (Graphics2D) g0.create();
            g.setColor(cLine(this));
            g.fillRect(0, 0, getWidth(), 1);
            g.dispose();
        }
    }

    /** Key caps side by side ("Ctrl" "R"). */
    static JComponent keys(String... caps) { return new KeyCaps(caps); }

    static final class KeyCaps extends JComponent {
        private final String[] caps;
        private final AcctKit.Tween down = new AcctKit.Tween(this);

        KeyCaps(String... caps) {
            this.caps = caps;
            setOpaque(false);
        }

        /** Pressed down (one after another, like a shortcut being typed) or let go. */
        void press(boolean on) { down.to(on ? 1f : 0f, on ? 160 : 220); }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = AcctKit.quality(g0);
            g.setFont(ui(13, 700));
            FontMetrics fm = g.getFontMetrics();
            float x = 0, h = uf(32), y = (getHeight() - h - uf(3)) / 2f;
            float d = down.value();
            for (int i = 0; i < caps.length; i++) {
                String k = caps[i];
                // each key a beat after the one before it
                float di = clamp(d * caps.length - i * 0.6f);
                float push = uf(3) * out(di);
                float w = Math.max(uf(34), fm.stringWidth(k) + uf(18));
                g.setColor(new Color(0, 0, 0, 90));
                g.fill(new RoundRectangle2D.Float(x, y + uf(3), w, h, uf(18), uf(18)));
                g.setColor(ResultCard.mix(CHIP, GOLD, 0.25f * di));
                g.fill(new RoundRectangle2D.Float(x, y + push, w, h, uf(18), uf(18)));
                g.setColor(Color.WHITE);
                g.drawString(k, x + (w - fm.stringWidth(k)) / 2f, y + push + h / 2f + (fm.getAscent() - fm.getDescent()) / 2f);
                x += w + uf(6);
            }
            g.dispose();
        }

        @Override public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(ui(13, 700));
            float w = 0;
            for (String k : caps) w += Math.max(uf(34), fm.stringWidth(k) + uf(18)) + uf(6);
            return new Dimension(Math.round(w), u(36));
        }
    }

    /**
     * Two pages side by side; switching slides the new one in from the side it's on
     * (Host / Join).
     */
    static final class Pages extends JPanel {
        private final JComponent[] pages;
        private int shown;
        private final AcctKit.Tween slide = new AcctKit.Tween(() -> { doLayout(); repaint(); }).ease(p -> back(p, 1.1f));

        Pages(JComponent... pages) {
            super(null);
            this.pages = pages;
            setOpaque(false);
            for (JComponent p : pages) add(p);
        }

        void show(int i) {
            if (i == shown) return;
            shown = i;
            slide.to(i, 340);
        }

        @Override public Dimension getPreferredSize() {
            int w = 0, h = 0;
            for (JComponent p : pages) {
                Dimension d = p.getPreferredSize();
                w = Math.max(w, d.width);
                h = Math.max(h, d.height);
            }
            return new Dimension(w, h);
        }

        @Override public void doLayout() {
            int w = getWidth(), h = getHeight(), gap = u(30);
            float at = slide.value();
            for (int i = 0; i < pages.length; i++) {
                int x = Math.round((i - at) * (w + gap));
                pages[i].setBounds(x, 0, w, h);
                pages[i].setVisible(x > -w - gap && x < w + gap);
            }
        }

        @Override protected void paintChildren(Graphics g) {
            Graphics2D c = (Graphics2D) g.create();
            c.clip(new Rectangle(0, 0, getWidth(), getHeight()));
            super.paintChildren(c);
            c.dispose();
        }
    }

    /**
     * A game code, one box per letter; a new code flips in letter by letter, like a departure board.
     */
    static final class FlipCode extends JComponent {
        private String text, old = "";
        private final AcctKit.Tween flip = new AcctKit.Tween(this);

        FlipCode(String code) {
            this.text = code;
            setOpaque(false);
            flip.set(1f);
            setPreferredSize(new Dimension(u(220), u(52)));
        }

        String getText() { return text; }

        void setText(String t) {
            old = text;
            text = t;
            flip.set(0f);
            flip.to(1f, 520);
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = AcctKit.quality(g0);
            int w = getWidth(), h = getHeight();
            boolean light = lit(this);
            // one box per letter, all the same width, filling the row
            int n = Math.max(1, text.length());
            float gap = uf(8);
            float bw = (w - 1 - gap * (n - 1)) / n;
            float a = Math.min(uf(12), bw / 3f) * 2;
            g.setFont(ui(18, 700));
            FontMetrics fm = g.getFontMetrics();
            float mid = h / 2f;
            float v = flip.value();
            for (int i = 0; i < n; i++) {
                float bx = 0.5f + i * (bw + gap);
                g.setColor(light ? L_FIELD : FIELD);
                g.fill(new RoundRectangle2D.Float(bx, 0.5f, bw, h - 1, a, a));
                g.setColor(light ? L_LINE : LINE);
                g.draw(new RoundRectangle2D.Float(bx, 0.5f, bw, h - 1, a, a));
                if (i >= text.length()) continue;
                String ch = String.valueOf(text.charAt(i));
                String was = i < old.length() ? String.valueOf(old.charAt(i)) : " ";
                // each letter turns over a moment after the one before it
                float p = clamp(v * (1f + n * 0.18f) - i * 0.18f);
                String show = p < 0.5f ? was : ch;
                float sy = Math.abs(1f - 2f * p);
                Graphics2D gc = (Graphics2D) g.create();
                gc.translate(bx + bw / 2f, mid);
                gc.scale(1f, Math.max(0.05f, sy));
                gc.setColor(light ? L_INK : Color.WHITE);
                gc.drawString(show, -fm.stringWidth(show) / 2f, (fm.getAscent() - fm.getDescent()) / 2f);
                gc.dispose();
            }
            g.dispose();
        }
    }

    /** A see-through scroller with the slim dark bar. */
    static JScrollPane scroller(JComponent view, int maxH) {
        JScrollPane s = new JScrollPane(view, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER) {
            @Override public Dimension getPreferredSize() {
                if (isPreferredSizeSet()) return super.getPreferredSize();
                Dimension d = view.getPreferredSize();
                return new Dimension(d.width, Math.min(maxH, d.height + 2));
            }
        };
        s.setBorder(null);
        s.setOpaque(false);
        s.getViewport().setOpaque(false);
        s.getVerticalScrollBar().setUnitIncrement(u(24));
        s.getVerticalScrollBar().setOpaque(false);
        s.getVerticalScrollBar().setPreferredSize(new Dimension(u(10), 10));
        s.getVerticalScrollBar().setUI(new SlimBar());
        return s;
    }

    /** A slim rounded thumb, no arrows. */
    static final class SlimBar extends javax.swing.plaf.basic.BasicScrollBarUI {
        private static JButton none() {
            JButton b = new JButton();
            b.setPreferredSize(new Dimension(0, 0));
            b.setMinimumSize(new Dimension(0, 0));
            b.setMaximumSize(new Dimension(0, 0));
            return b;
        }
        @Override protected JButton createDecreaseButton(int o) { return none(); }
        @Override protected JButton createIncreaseButton(int o) { return none(); }
        @Override protected void paintTrack(Graphics g, JComponent c, Rectangle r) { }
        @Override protected void paintThumb(Graphics g0, JComponent c, Rectangle r) {
            if (r.isEmpty()) return;
            Graphics2D g = AcctKit.quality(g0);
            float w = uf(5);
            g.setColor(lit(c) ? new Color(31, 26, 20, 46) : new Color(255, 255, 255, 50));
            g.fill(new RoundRectangle2D.Float(r.x + (r.width - w) / 2f, r.y + 2, w, r.height - 4, w, w));
            g.dispose();
        }
    }
}
