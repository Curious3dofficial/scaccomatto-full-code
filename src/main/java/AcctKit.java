import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.*;
import java.awt.font.TextAttribute;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The look shared by every account panel (Account, sign-in, Friends, Leaderboard, player
 * card, Report, punishment notices...): a chessboard banner across the top in the player's
 * own colour, white card, list rows with icon tiles, rounded fields, the dark Elo badge.
 *
 * <p>Sizes are written as on the design mockups and scaled with {@link #s}.
 */
final class AcctKit {
    private AcctKit() { }

    // ── size ────────────────────────────────────────────────────────────────

    /** Same scale as the Account popup always had (fits the screen's height). */
    static final float S = computeScale();

    private static float computeScale() {
        try {
            int screenH = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds().height;
            // smaller than 1 too: on Windows with display scaling (125%, 150%) the usable height is
            // only ~820 points, and the panels drawn at full size ran off the top and bottom
            return Math.max(0.7f, Math.min(1.5f, screenH * 0.95f / 840f));
        } catch (Exception e) {
            return 1.2f;
        }
    }

    static int s(float v) { return Math.round(v * S); }

    /**
     * A width for an HTML label's {@code <div style='width:...'>}: Swing's HTML counts those
     * as points (drawn a third bigger), so this hands back the number that comes out as
     * {@code px} mockup px on screen.
     */
    static int htmlW(float px) { return Math.round(px * S * 0.75f); }
    static float sf(float v) { return v * S; }

    // ── motion ──────────────────────────────────────────────────────────────

    /** How long things take: small reactions (hover, press), changes inside a panel, whole panels. */
    static final int FAST = 100, MID = 200, SLOW = 300;

    /** Quick, then settling softly. */
    static float easeOut(float p) {
        float q = 1f - p;
        return 1f - q * q * q;
    }

    /** Overshoots a touch, then settles (a small bounce). */
    static float easeOutBack(float p) {
        float c1 = 1.70158f, c3 = c1 + 1f, q = p - 1f;
        return 1f + c3 * q * q * q + c1 * q * q;
    }

    /**
     * A number gliding from where it is to where it's sent, calling back on every frame
     * (usually a repaint). One timer per tween, only running while it moves.
     */
    static final class Tween {
        private final Runnable frame;
        private float value, from, to;
        private long start;
        private int ms;
        private Timer timer;
        private java.util.function.Function<Float, Float> ease = AcctKit::easeOut;
        private Runnable done;

        Tween(Component c) { this(c::repaint); }

        Tween(Runnable frame) { this.frame = frame; }

        Tween ease(java.util.function.Function<Float, Float> e) { ease = e; return this; }

        float value() { return value; }

        float target() { return to; }

        boolean running() { return timer != null && timer.isRunning(); }

        /** Jumps straight there. */
        void set(float v) {
            if (timer != null) timer.stop();
            value = from = to = v;
        }

        void to(float target, int durationMs) { to(target, durationMs, null); }

        void to(float target, int durationMs, Runnable whenDone) {
            if (target == to && (running() || value == target)) return;
            from = value;
            to = target;
            ms = Math.max(1, durationMs);
            done = whenDone;
            start = System.nanoTime();
            if (timer == null) {
                timer = new Timer(15, e -> step());
                timer.setCoalesce(true);
            }
            timer.restart();
        }

        private void step() {
            float p = Math.min(1f, (System.nanoTime() - start) / 1e6f / ms);
            value = from + (to - from) * ease.apply(p);
            if (p >= 1f) {
                value = to;
                timer.stop();
            }
            frame.run();
            if (p >= 1f && done != null) {
                Runnable d = done;
                done = null;
                d.run();
            }
        }
    }

    /** Runs {@code r} once, {@code ms} from now, on the UI thread. */
    static void later(int ms, Runnable r) {
        Timer t = new Timer(ms, e -> r.run());
        t.setRepeats(false);
        t.start();
    }

    /** Hover and press tweens for a button: hover fades in 0.1 s, a press squeezes it a touch. */
    static final class Feel {
        final Tween hover, press;
        Feel(AbstractButton b) {
            hover = new Tween(b);
            press = new Tween(b);
            b.addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { if (b.isEnabled()) hover.to(1f, FAST); }
                @Override public void mouseExited(MouseEvent e) { hover.to(0f, FAST); }
            });
            b.getModel().addChangeListener(e -> {
                boolean down = b.getModel().isPressed() && b.getModel().isArmed() && b.isEnabled();
                if (down == (press.target() == 1f)) return;
                // squeezes in quickly; let go and it springs back past its size and settles
                press.ease(down ? AcctKit::easeOut : p -> AcctKit.easeOutBackBy(p, 3.2f));
                press.to(down ? 1f : 0f, down ? FAST : 300);
            });
        }
    }

    /** Ease-out with an overshoot of strength {@code c1} (1.7 is the usual, bigger springs more). */
    static float easeOutBackBy(float p, float c1) {
        float c3 = c1 + 1f, q = p - 1f;
        return 1f + c3 * q * q * q + c1 * q * q;
    }

    /** Scales what's painted after this by {@code k} round the component's middle. */
    static void squeeze(Graphics2D g, JComponent c, float k) {
        if (k == 1f) return;
        float cx = c.getWidth() / 2f, cy = c.getHeight() / 2f;
        g.translate(cx, cy);
        g.scale(k, k);
        g.translate(-cx, -cy);
    }

    // ── colours ─────────────────────────────────────────────────────────────

    static final Color INK = UiTheme.c(31, 31, 31);
    static final Color SUB = UiTheme.c(89, 89, 89);
    static final Color MUTED = UiTheme.c(140, 140, 140);
    static final Color FAINT = UiTheme.c(191, 191, 191);
    static final Color LINE = UiTheme.c(240, 240, 240);
    static final Color EDGE = UiTheme.c(229, 229, 229);
    static final Color FILL = UiTheme.c(245, 245, 245);
    static final Color HOVER = UiTheme.c(250, 250, 250);
    static final Color DARK = UiTheme.c(31, 26, 20);
    static final Color DARK_HOVER = UiTheme.c(56, 48, 38);
    static final Color GOLD = UiTheme.c(233, 169, 58);
    static final Color GOLD_DEEP = UiTheme.c(194, 122, 18);
    static final Color GOLD_TEXT = UiTheme.c(242, 181, 68);
    static final Color RED = UiTheme.c(229, 72, 77);
    static final Color RED_SOFT = UiTheme.c(255, 241, 240);
    static final Color RED_EDGE = UiTheme.c(255, 204, 199);
    static final Color RED_TEXT = UiTheme.c(207, 19, 34);
    static final Color GREEN_TEXT = UiTheme.c(56, 158, 13);
    static final Color GREEN = UiTheme.c(82, 196, 26);
    static final Color LOSS = UiTheme.c(255, 77, 79);
    static final Color DRAW = UiTheme.c(217, 217, 217);
    static final Color ONLINE = UiTheme.c(82, 196, 26);
    static final Color PLAYING = UiTheme.c(250, 173, 20);
    static final Color OFFLINE = UiTheme.c(191, 191, 191);

    /** The banner's colour when there's no picture to take one from. */
    static final Color BANNER_GOLD = GOLD;
    /** Notices, Report and Delete account: always red, so they look serious. */
    static final Color BANNER_RED = UiTheme.c(217, 83, 74);

    // ── fonts ───────────────────────────────────────────────────────────────

    private static final Map<String, Font> FONTS = new HashMap<>();

    /**
     * Inter's heavier weights as their own files (the app's Inter.ttf is a variable font, and
     * Java only ever draws its regular weight -- asking for semibold gave regular).
     */
    private static final Font INTER_500 = loadInter("Inter-Medium.ttf");
    private static final Font INTER_600 = loadInter("Inter-SemiBold.ttf");
    private static final Font INTER_700 = loadInter("Inter-Bold.ttf");

    private static Font loadInter(String file) {
        try (java.io.InputStream in = AcctKit.class.getResourceAsStream("/assets/fonts/" + file)) {
            if (in != null) return Font.createFont(Font.TRUETYPE_FONT, in);
        } catch (Exception ignored) {
        }
        try {
            java.io.File f = new java.io.File("src/assets/fonts/" + file);
            if (f.isFile()) return Font.createFont(Font.TRUETYPE_FONT, f);
        } catch (Exception ignored) {
        }
        return null;
    }

    /** Inter at {@code px} (mockup px), weight 400 / 500 / 600 / 700. */
    static Font ui(float px, int weight) {
        String key = px + "/" + weight;
        Font f = FONTS.get(key);
        if (f == null) {
            Font file = weight >= 700 ? INTER_700 : weight >= 600 ? INTER_600 : weight >= 500 ? INTER_500 : null;
            if (file != null) {
                f = file.deriveFont(sf(px));
            } else {
                Map<TextAttribute, Object> a = new HashMap<>();
                a.put(TextAttribute.SIZE, sf(px));
                a.put(TextAttribute.WEIGHT, weight >= 700 ? TextAttribute.WEIGHT_BOLD
                        : weight >= 600 ? TextAttribute.WEIGHT_SEMIBOLD
                        : weight >= 500 ? TextAttribute.WEIGHT_MEDIUM : TextAttribute.WEIGHT_REGULAR);
                f = UiFonts.uiRegular(12f).deriveFont(a);
            }
            FONTS.put(key, f);
        }
        return f;
    }

    /** The round display font (Baloo) at {@code px} mockup px. */
    static Font display(float px) {
        // made once per size (a new font each time is slow to draw and to measure)
        float size = Math.round(sf(px) * 2f) / 2f;
        return DISPLAY.computeIfAbsent(size, MainMenu::variantDisplayFont);
    }

    private static final Map<Float, Font> DISPLAY = new HashMap<>();

    static Graphics2D quality(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        return g;
    }

    static Color mix(Color a, Color b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        return new Color(Math.round(a.getRed() + (b.getRed() - a.getRed()) * t),
                Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t),
                Math.round(a.getAlpha() + (b.getAlpha() - a.getAlpha()) * t));
    }

    static Color alpha(Color c, int a) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, Math.min(255, a)));
    }

    /** "WRONG LOGIN OR PASSWORD" -> "Wrong login or password" (words with digits or @ kept as typed). */
    static String sentence(String t) {
        if (t == null || t.isEmpty()) return t;
        if (!t.equals(t.toUpperCase(Locale.ROOT))) return t;            // already mixed case
        StringBuilder b = new StringBuilder();
        String[] words = t.split(" ");
        for (int i = 0; i < words.length; i++) {
            String w = words[i];
            if (i > 0) b.append(' ');
            if (w.contains("@") || w.matches(".*\\d.*")) { b.append(w.toLowerCase(Locale.ROOT)); continue; }
            String lw = w.toLowerCase(Locale.ROOT);
            b.append(i == 0 && !lw.isEmpty() ? Character.toUpperCase(lw.charAt(0)) + lw.substring(1) : lw);
        }
        return b.toString();
    }

    static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    // ── icons ───────────────────────────────────────────────────────────────

    /** Line icons drawn on a 24-unit grid (stroke icons, like the mockups). */
    enum Ico {
        X, USER, USERS, USER_PLUS, TROPHY, SHIELD, SIGN_OUT, CAMERA, CHEVRON, BACK, MAIL, LOCK, EYE, EYE_OFF,
        CHECK, ALERT, INFO, SWORDS, DOTS, BAN, FLAG, SEARCH, MUTE, CLOCK, TRASH, REFRESH, EDIT, SEND,
        ZOOM_IN, ZOOM_OUT, PAUSE, CALENDAR, GOOGLE;

        void paint(Graphics2D g0, float x, float y, float size, Color color, float stroke) {
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.translate(x, y);
            float k = size / 24f;
            g.scale(k, k);
            g.setColor(color);
            g.setStroke(new BasicStroke(stroke, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            Path2D.Float p = new Path2D.Float();
            switch (this) {
                case X: line(g, 6, 6, 18, 18); line(g, 18, 6, 6, 18); break;
                case USER:
                    g.draw(new Ellipse2D.Float(8, 4, 8, 8));
                    p.moveTo(4.5f, 20.5f); p.curveTo(5.3f, 16.5f, 8.3f, 14.5f, 12, 14.5f);
                    p.curveTo(15.7f, 14.5f, 18.7f, 16.5f, 19.5f, 20.5f); g.draw(p); break;
                case USERS:
                    g.draw(new Ellipse2D.Float(5.5f, 4.5f, 7, 7));
                    p.moveTo(2.5f, 20); p.curveTo(3.1f, 16.4f, 5.8f, 14.5f, 9, 14.5f);
                    p.curveTo(12.2f, 14.5f, 14.9f, 16.4f, 15.5f, 20);
                    p.moveTo(16, 4.8f); p.quadTo(19.6f, 8, 16, 11.2f);
                    p.moveTo(18.5f, 14.8f); p.quadTo(20.8f, 16.2f, 21, 20); g.draw(p); break;
                case USER_PLUS:
                    g.draw(new Ellipse2D.Float(6, 4, 8, 8));
                    p.moveTo(3, 20.5f); p.curveTo(3.8f, 16.5f, 6.5f, 14.5f, 10, 14.5f);
                    p.curveTo(11.6f, 14.5f, 13, 14.9f, 14.2f, 15.7f); g.draw(p);
                    line(g, 18, 14, 18, 20); line(g, 15, 17, 21, 17); break;
                case TROPHY:
                    p.moveTo(8, 4); p.lineTo(16, 4); p.lineTo(16, 9);
                    p.append(new Arc2D.Float(8, 5, 8, 8, 0, -180, Arc2D.OPEN), true);
                    p.closePath();
                    p.moveTo(8, 6); p.lineTo(4.5f, 6); p.lineTo(4.5f, 7.5f); p.quadTo(4.5f, 11, 8, 11);
                    p.moveTo(16, 6); p.lineTo(19.5f, 6); p.lineTo(19.5f, 7.5f); p.quadTo(19.5f, 11, 16, 11);
                    p.moveTo(12, 13); p.lineTo(12, 17);
                    p.moveTo(8.5f, 20); p.lineTo(15.5f, 20); g.draw(p);
                    g.draw(new Rectangle2D.Float(10, 17, 4, 3)); break;
                case SHIELD:
                    p.moveTo(12, 3); p.lineTo(19.5f, 6); p.lineTo(19.5f, 11.5f);
                    p.curveTo(19.5f, 16.1f, 16.4f, 19.7f, 12, 21); p.curveTo(7.6f, 19.7f, 4.5f, 16.1f, 4.5f, 11.5f);
                    p.lineTo(4.5f, 6); p.closePath();
                    p.moveTo(9, 12); p.lineTo(11, 14); p.lineTo(15, 10); g.draw(p); break;
                case SIGN_OUT:
                    p.moveTo(14, 4); p.lineTo(18.5f, 4); p.quadTo(20, 4, 20, 5.5f); p.lineTo(20, 18.5f);
                    p.quadTo(20, 20, 18.5f, 20); p.lineTo(14, 20);
                    p.moveTo(10, 8); p.lineTo(6, 12); p.lineTo(10, 16);
                    p.moveTo(6, 12); p.lineTo(16, 12); g.draw(p); break;
                case CAMERA:
                    p.moveTo(4, 8.5f); p.quadTo(4, 7, 5.5f, 7); p.lineTo(7.5f, 7); p.lineTo(9, 5); p.lineTo(15, 5);
                    p.lineTo(16.5f, 7); p.lineTo(18.5f, 7); p.quadTo(20, 7, 20, 8.5f); p.lineTo(20, 17.5f);
                    p.quadTo(20, 19, 18.5f, 19); p.lineTo(5.5f, 19); p.quadTo(4, 19, 4, 17.5f); p.closePath();
                    g.draw(p); g.draw(new Ellipse2D.Float(8.8f, 9.8f, 6.4f, 6.4f)); break;
                case CHEVRON: p.moveTo(9, 6); p.lineTo(15, 12); p.lineTo(9, 18); g.draw(p); break;
                case BACK: p.moveTo(15, 6); p.lineTo(9, 12); p.lineTo(15, 18); g.draw(p); break;
                case MAIL:
                    g.draw(new RoundRectangle2D.Float(3.5f, 5.5f, 17, 13, 4, 4));
                    p.moveTo(4, 7); p.lineTo(12, 13); p.lineTo(20, 7); g.draw(p); break;
                case LOCK:
                    g.draw(new RoundRectangle2D.Float(5, 10.5f, 14, 10, 4, 4));
                    p.moveTo(8, 10.5f); p.lineTo(8, 8);
                    p.append(new Arc2D.Float(8, 4, 8, 8, 180, -180, Arc2D.OPEN), true);
                    p.lineTo(16, 10.5f); g.draw(p); break;
                case EYE: case EYE_OFF:
                    p.moveTo(2.5f, 12); p.quadTo(12, 1.5f, 21.5f, 12); p.quadTo(12, 22.5f, 2.5f, 12); p.closePath();
                    g.draw(p); g.draw(new Ellipse2D.Float(9, 9, 6, 6));
                    if (this == EYE_OFF) line(g, 4, 20, 20, 4); break;
                case CHECK: p.moveTo(5, 12.5f); p.lineTo(9.5f, 17); p.lineTo(19, 7.5f); g.draw(p); break;
                case ALERT:
                    g.draw(new Ellipse2D.Float(3, 3, 18, 18)); line(g, 12, 7.5f, 12, 13);
                    g.fill(new Ellipse2D.Float(10.9f, 15.4f, 2.2f, 2.2f)); break;
                case INFO:
                    g.draw(new Ellipse2D.Float(3, 3, 18, 18)); line(g, 12, 11, 12, 16.5f);
                    g.fill(new Ellipse2D.Float(10.9f, 6.4f, 2.2f, 2.2f)); break;
                case SWORDS:
                    line(g, 5, 5, 17, 17); line(g, 19, 5, 7, 17);
                    line(g, 14.5f, 17.5f, 17.5f, 14.5f); line(g, 6.5f, 14.5f, 9.5f, 17.5f);
                    line(g, 17, 17, 19.5f, 19.5f); line(g, 7, 17, 4.5f, 19.5f); break;
                case DOTS:
                    g.fill(new Ellipse2D.Float(4.2f, 10.7f, 2.6f, 2.6f));
                    g.fill(new Ellipse2D.Float(10.7f, 10.7f, 2.6f, 2.6f));
                    g.fill(new Ellipse2D.Float(17.2f, 10.7f, 2.6f, 2.6f)); break;
                case BAN: g.draw(new Ellipse2D.Float(3, 3, 18, 18)); line(g, 5.6f, 5.6f, 18.4f, 18.4f); break;
                case FLAG:
                    p.moveTo(5, 21); p.lineTo(5, 4); p.moveTo(5, 4.5f); p.lineTo(16, 4.5f); p.lineTo(14, 8.5f);
                    p.lineTo(16, 12.5f); p.lineTo(5, 12.5f); g.draw(p); break;
                case SEARCH: g.draw(new Ellipse2D.Float(4.5f, 4.5f, 13, 13)); line(g, 16, 16, 20.5f, 20.5f); break;
                case ZOOM_IN: case ZOOM_OUT:
                    g.draw(new Ellipse2D.Float(4.5f, 4.5f, 13, 13)); line(g, 16, 16, 20.5f, 20.5f);
                    line(g, 8.5f, 11, 13.5f, 11); if (this == ZOOM_IN) line(g, 11, 8.5f, 11, 13.5f); break;
                case MUTE:
                    p.moveTo(4, 9.5f); p.lineTo(7.5f, 9.5f); p.lineTo(12, 5.5f); p.lineTo(12, 18.5f);
                    p.lineTo(7.5f, 14.5f); p.lineTo(4, 14.5f); p.closePath(); g.draw(p);
                    line(g, 16, 9.5f, 21, 14.5f); line(g, 21, 9.5f, 16, 14.5f); break;
                case CLOCK:
                    g.draw(new Ellipse2D.Float(3, 3, 18, 18)); p.moveTo(12, 7); p.lineTo(12, 12); p.lineTo(15.5f, 14);
                    g.draw(p); break;
                case PAUSE: g.draw(new Ellipse2D.Float(3, 3, 18, 18)); line(g, 10, 9, 10, 15); line(g, 14, 9, 14, 15); break;
                case CALENDAR:
                    g.draw(new RoundRectangle2D.Float(4, 5.5f, 16, 14.5f, 4, 4)); line(g, 4, 10, 20, 10);
                    line(g, 8.5f, 3.5f, 8.5f, 7.5f); line(g, 15.5f, 3.5f, 15.5f, 7.5f); break;
                case TRASH:
                    line(g, 4.5f, 6.5f, 19.5f, 6.5f);
                    p.moveTo(9.5f, 6.5f); p.lineTo(9.5f, 4.5f); p.lineTo(14.5f, 4.5f); p.lineTo(14.5f, 6.5f);
                    p.moveTo(6.5f, 6.5f); p.lineTo(7.5f, 20); p.lineTo(16.5f, 20); p.lineTo(17.5f, 6.5f); g.draw(p);
                    line(g, 10, 10.5f, 10, 16.5f); line(g, 14, 10.5f, 14, 16.5f); break;
                case REFRESH: {
                    // a circle with a gap at the top right, going round clockwise, and an
                    // arrowhead at its end pointing the way it turns
                    float r = 7.5f, start = 70f, sweep = 300f;
                    g.draw(new Arc2D.Float(12 - r, 12 - r, r * 2, r * 2, start, -sweep, Arc2D.OPEN));
                    double end = Math.toRadians(start - sweep);
                    float tx = (float) (12 + r * Math.cos(end)), ty = (float) (12 - r * Math.sin(end));
                    double dx = Math.sin(end), dy = Math.cos(end);          // clockwise, on screen
                    double back = Math.atan2(-dy, -dx), spread = Math.toRadians(38), len = 4.6;
                    p.moveTo(tx + len * Math.cos(back + spread), ty + len * Math.sin(back + spread));
                    p.lineTo(tx, ty);
                    p.lineTo(tx + len * Math.cos(back - spread), ty + len * Math.sin(back - spread));
                    g.draw(p);
                    break;
                }
                case EDIT:
                    p.moveTo(4, 20); p.lineTo(8, 20); p.lineTo(19, 9); p.lineTo(15, 5); p.lineTo(4, 16); p.closePath();
                    p.moveTo(13.5f, 6.5f); p.lineTo(17.5f, 10.5f); g.draw(p); break;
                case SEND:
                    p.moveTo(21, 3); p.lineTo(10, 14); p.moveTo(21, 3); p.lineTo(14, 21); p.lineTo(10, 14);
                    p.lineTo(3, 10); p.closePath(); g.draw(p); break;
                case GOOGLE: {
                    g.setFont(ui(17, 700).deriveFont(17f));
                    FontMetrics fm = g.getFontMetrics();
                    g.drawString("G", 12 - fm.stringWidth("G") / 2f, 12 + (fm.getAscent() - fm.getDescent()) / 2f);
                    break;
                }
                default: break;
            }
            g.dispose();
        }

        private static void line(Graphics2D g, float x1, float y1, float x2, float y2) {
            g.draw(new Line2D.Float(x1, y1, x2, y2));
        }

        /** As a Swing icon. */
        Icon icon(int size, Color color, float stroke) {
            Ico me = this;
            return new Icon() {
                @Override public int getIconWidth() { return size; }
                @Override public int getIconHeight() { return size; }
                @Override public void paintIcon(Component c, Graphics g, int x, int y) {
                    me.paint((Graphics2D) g, x, y, size, color, stroke);
                }
            };
        }
    }

    // ── the banner colour, from a player's picture ──────────────────────────

    private static final Map<Object, Color> BANNER_CACHE = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /**
     * The banner colour for a player: the most-used colour family in their picture (greys,
     * near-whites and near-blacks left out), tuned so white text on it reads well. A player
     * with no picture gets their letter avatar's colour. A picture with no real colour in it
     * falls back to gold.
     */
    static Color bannerColor(BufferedImage picture, String name) {
        if (picture == null) return letterColor(name);
        Color cached = BANNER_CACHE.get(picture);
        if (cached != null) return cached;
        Color c = dominant(picture);
        c = c == null ? BANNER_GOLD : tune(c);
        BANNER_CACHE.put(picture, c);
        return c;
    }

    /** The main colour of a picture, or null if it's all greys. */
    static Color dominant(BufferedImage img) {
        int n = 40;
        BufferedImage small = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = small.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(img, 0, 0, n, n, null);
        g.dispose();
        int buckets = 24;
        double[] weight = new double[buckets];
        double[][] sum = new double[buckets][3];
        int counted = 0;
        float[] hsb = new float[3];
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                int argb = small.getRGB(x, y);
                if ((argb >>> 24) < 128) continue;
                int r = (argb >> 16) & 255, gr = (argb >> 8) & 255, b = argb & 255;
                Color.RGBtoHSB(r, gr, b, hsb);
                counted++;
                if (hsb[1] < 0.18f || hsb[2] < 0.16f || (hsb[2] > 0.95f && hsb[1] < 0.25f)) continue;
                int k = Math.min(buckets - 1, (int) (hsb[0] * buckets));
                double w = 0.35 + hsb[1];                 // stronger colours count a bit more
                weight[k] += w;
                sum[k][0] += r * w; sum[k][1] += gr * w; sum[k][2] += b * w;
            }
        }
        // a family is the bucket and its two neighbours (hues near a bucket edge stay together)
        int best = -1;
        double bestW = 0;
        for (int k = 0; k < buckets; k++) {
            double w = weight[k] + 0.5 * (weight[(k + 1) % buckets] + weight[(k + buckets - 1) % buckets]);
            if (w > bestW) { bestW = w; best = k; }
        }
        // too little colour in it (a black-and-white photo): no colour
        if (best < 0 || counted == 0 || weight[best] < counted * 0.04) return null;
        double r = 0, gg = 0, b = 0, w = 0;
        for (int d = -1; d <= 1; d++) {
            int k = (best + d + buckets) % buckets;
            r += sum[k][0]; gg += sum[k][1]; b += sum[k][2]; w += weight[k];
        }
        return new Color((int) Math.round(r / w), (int) Math.round(gg / w), (int) Math.round(b / w));
    }

    /** Never too pale, too dark or too dull for white text on it. */
    static Color tune(Color c) {
        float[] hsb = Color.RGBtoHSB(c.getRed(), c.getGreen(), c.getBlue(), null);
        float sat = Math.max(0.45f, Math.min(0.85f, hsb[1]));
        float bri = Math.max(0.55f, Math.min(0.88f, hsb[2]));
        return Color.getHSBColor(hsb[0], sat, bri);
    }

    private static final Color[] LETTER_COLORS = {
            UiTheme.c(233, 169, 58), UiTheme.c(91, 155, 213), UiTheme.c(94, 170, 102), UiTheme.c(226, 107, 131),
            UiTheme.c(140, 120, 220), UiTheme.c(229, 125, 64), UiTheme.c(64, 166, 170), UiTheme.c(196, 92, 160)};

    /** A letter avatar's colour: always the same for the same name. */
    static Color letterColor(String name) {
        if (name == null || name.isBlank()) return LETTER_COLORS[0];
        int h = 0;
        for (char ch : name.trim().toLowerCase(Locale.ROOT).toCharArray()) h = h * 31 + ch;
        return LETTER_COLORS[Math.floorMod(h, LETTER_COLORS.length)];
    }

    // ── the dialog every panel sits in ─────────────────────────────────────

    /** An in-window dialog whose card is exactly the panel (the banner runs to its edges). */
    static BigPopup.InDialog dialog(Window owner, String title, boolean modal) {
        BigPopup.InDialog d = new BigPopup.InDialog(owner, title,
                modal ? Dialog.ModalityType.APPLICATION_MODAL : Dialog.ModalityType.MODELESS);
        d.setUndecorated(true);
        d.fullBleed = true;
        d.blurBehind = true;          // the window behind goes softly out of focus
        return d;
    }

    /**
     * The panels' corner roundness. Everything that reaches a corner (the page, its banner)
     * draws its own smooth rounded corner, so nothing ever shows a square or stepped one --
     * not even when only part of it is drawn again (a button under the mouse).
     */
    static final int ARC = s(48);

    /** Fits the dialog to what's in it, round corners, staying centred where it was. */
    static void fit(JDialog d) {
        boolean shown = d.isShowing();
        Point centre = shown ? new Point(d.getX() + d.getWidth() / 2, d.getY() + d.getHeight() / 2) : null;
        d.pack();
        try {
            d.setShape(new RoundRectangle2D.Float(0, 0, d.getWidth(), d.getHeight(), ARC, ARC));
        } catch (Exception ignored) {
        }
        if (centre != null) d.setLocation(centre.x - d.getWidth() / 2, centre.y - d.getHeight() / 2);
    }

    static void escCloses(JDialog d) {
        d.getRootPane().registerKeyboardAction(e -> d.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
    }

    // ── a page: banner + body (+ a badge or picture overlapping the two) ───

    /**
     * One panel: the banner on top, the body under it, and optionally something sitting
     * across the banner's bottom edge (a badge or the player's picture).
     */
    static final class Shell extends JPanel {
        final Cover cover;
        final JComponent body;
        private final JComponent overlay;
        private final int overlayX, overlayRise, width;
        /** The badge or picture dropping into place (a small bounce). */
        private final Tween drop = new Tween(() -> { doLayout(); repaint(); }).ease(AcctKit::easeOutBack);
        private boolean dropped;

        /**
         * {@code overlayRise}: how far up into the banner the overlay reaches (from the
         * banner's bottom edge).
         */
        Shell(int width, Cover cover, JComponent body, JComponent overlay, int overlayX, int overlayRise) {
            super(null);
            this.width = width;
            this.cover = cover;
            this.body = body;
            this.overlay = overlay;
            if (overlay instanceof Badge) {
                // the badge lines up with the page's text (32 in), and sits low enough to keep
                // clear of the back button: 26 into the banner instead of 40, the body moved
                // down to match
                this.overlayX = s(32) - Badge.PAD;
                this.overlayRise = s(26) + Badge.PAD;
                if (body.getBorder() instanceof EmptyBorder) {
                    Insets in = ((EmptyBorder) body.getBorder()).getBorderInsets();
                    body.setBorder(new EmptyBorder(in.top + s(14), in.left, in.bottom, in.right));
                }
            } else {
                this.overlayX = overlayX;
                this.overlayRise = overlayRise;
            }
            setOpaque(false);                            // (its corners are round: what's behind shows there)
            setBackground(UiTheme.c(Color.WHITE));
            if (overlay != null) add(overlay);           // first = drawn on top
            add(cover);
            add(body);
            drop.set(1f);
            if (overlay != null) {
                drop.set(0f);
            }
            addHierarchyListener(e -> {
                if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0 && isShowing()
                        && getClientProperty("waitToDrop") == null) {
                    later(220, this::reveal);                // after the panel's own opening
                }
            });
        }

        /** The finishing touches once it's on screen: the badge / picture drops in, the banner colour blends. */
        void reveal() {
            cover.startBlend();
            if (overlay == null) return;
            if (!overlay.isVisible()) {
                overlay.setVisible(true);
                if (dropped) { dropped = false; drop.set(0f); doLayout(); }   // (a page shown again drops it in again)
            }
            if (dropped) return;
            dropped = true;
            drop.to(1f, 420);
        }

        /**
         * The picture / badge overlaps the banner and the page under it. Swing otherwise
         * assumes nothing overlaps and lets a part of the page redraw itself straight over the
         * picture -- slicing it -- so this says that things here do overlap.
         */
        @Override public boolean isOptimizedDrawingEnabled() { return overlay == null; }

        /** The badge or picture across the banner's edge, or null. */
        JComponent overlay() { return overlay; }

        @Override public Dimension getPreferredSize() {
            body.setSize(width, Short.MAX_VALUE);
            return new Dimension(width, cover.height + body.getPreferredSize().height - overlap());
        }

        /** How far the page reaches up over the banner's bottom (0: it starts below it). */
        private java.util.function.IntSupplier overlap;

        /**
         * Lets the top of the page sit over the banner's bottom by {@code px} (worked out when
         * laid out): the page is drawn above the banner there.
         */
        void overlapBanner(java.util.function.IntSupplier px) {
            overlap = px;
            setComponentZOrder(body, overlay != null ? 1 : 0);   // over the banner, under the picture
            revalidate();
        }

        private int overlap() { return overlap == null ? 0 : Math.max(0, overlap.getAsInt()); }

        @Override public Dimension getMinimumSize() { return getPreferredSize(); }

        @Override public void doLayout() {
            cover.setBounds(0, 0, getWidth(), cover.height);
            int ov = overlap();
            body.setBounds(0, cover.height - ov, getWidth(), getHeight() - cover.height + ov);
            if (overlay != null) {
                Dimension o = overlay.getPreferredSize();
                int fall = Math.round((1f - drop.value()) * s(14));
                overlay.setBounds(overlayX, cover.height - overlayRise - fall, o.width, o.height);
            }
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            g.setColor(getBackground());
            // only under the body: under the banner's round corners it would show as a pale rim
            java.awt.geom.Area a = new java.awt.geom.Area(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), ARC, ARC));
            a.intersect(new java.awt.geom.Area(new Rectangle(0, cover.height, getWidth(), getHeight())));
            g.fill(a);
            g.dispose();
        }
    }

    /** A body column with the usual side margins. */
    static JPanel column(int top, int bottom) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(new EmptyBorder(top, s(32), bottom, s(32)));
        p.putClientProperty(PopupCentring.KEEP_ALIGNMENT, Boolean.TRUE);
        return p;
    }

    /** Left-aligned, as wide as the column, its own height. */
    static <T extends JComponent> T row(T c) {
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        Dimension p = c.getPreferredSize();
        c.setMaximumSize(new Dimension(Integer.MAX_VALUE, p.height));
        return c;
    }

    /** Left-aligned, as wide as the column, {@code h} tall. */
    static <T extends JComponent> T row(T c, int h) {
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        c.setPreferredSize(new Dimension(s(10), h));
        c.setMinimumSize(new Dimension(0, h));
        c.setMaximumSize(new Dimension(Integer.MAX_VALUE, h));
        return c;
    }

    static Component gapV(int px) { return Box.createVerticalStrut(s(px)); }

    static JPanel clear(LayoutManager lm) {
        JPanel p = new JPanel(lm);
        p.setOpaque(false);
        p.putClientProperty(PopupCentring.KEEP_ALIGNMENT, Boolean.TRUE);
        return p;
    }

    // ── banner ──────────────────────────────────────────────────────────────

    /** The chessboard banner: title top-left, round glass buttons top-right (and a back one). */
    static final class Cover extends JPanel {
        final int height;
        private Color base;
        private final String title;
        private final JPanel right = clear(new FlowLayout(FlowLayout.RIGHT, s(8), 0));
        private final JPanel left = clear(new FlowLayout(FlowLayout.LEFT, s(10), 0));
        private final JLabel titleLabel;
        private BufferedImage cache;
        private Color cacheBase;

        Cover(String title, Color base, int height) {
            super(null);
            this.title = title;
            this.base = base == null ? BANNER_GOLD : base;
            this.height = height;
            setOpaque(false);                            // its top corners are round
            titleLabel = new JLabel(title == null ? "" : spaced(title.toUpperCase(Locale.ROOT)));
            titleLabel.setFont(ui(14, 600));
            titleLabel.setForeground(Color.WHITE);
            // (no title on the banner: the page says what it is underneath)
            add(left);
            add(right);
        }

        /** Letter-spaced, like the mockups' small caps titles. */
        private static String spaced(String t) {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < t.length(); i++) {
                b.append(t.charAt(i));
                if (i < t.length() - 1) b.append(' ');
            }
            return b.toString();
        }

        void setBase(Color c) {
            base = c == null ? BANNER_GOLD : c;
            cache = null;
            repaint();
        }

        private Color blendFrom;
        private final Tween blend = new Tween(() -> { cache = null; repaint(); });

        /** The banner was {@code old} a moment ago (a new picture): its colour blends over. */
        void blendFrom(Color old) {
            if (old == null || old.equals(base)) return;
            blendFrom = old;
            blend.set(0f);
        }

        void startBlend() {
            if (blendFrom != null && blend.value() < 1f && !blend.running()) blend.to(1f, 400);
        }

        /** The colour showing now (mid-blend, if it's blending). */
        Color base() {
            return blendFrom == null || blend.value() >= 1f ? base : mix(blendFrom, base, blend.value());
        }

        /** A round glass button at the top right (added right to left). */
        Glass addRight(Ico icon, String tip, Runnable action) {
            Glass b = new Glass(icon, tip, action);
            right.add(b, 0);
            return b;
        }

        /** The back button, left of the title. */
        Glass addBack(Runnable action) {
            Glass b = new Glass(Ico.BACK, "Back", action);
            left.add(b, 0);
            return b;
        }

        /** A small glass pill next to the title (developer tools). */
        void addLeft(JComponent c) {
            left.add(c);
        }

        @Override public Dimension getPreferredSize() { return new Dimension(s(100), height); }

        @Override public void doLayout() {
            Dimension r = right.getPreferredSize();
            right.setBounds(getWidth() - r.width - s(18) + s(8), s(18), r.width, r.height);
            Dimension l = left.getPreferredSize();
            boolean hasBack = left.getComponentCount() > 0 && left.getComponent(0) instanceof Glass;
            int lx = hasBack ? s(18) - s(10) : s(28) - s(10);
            int ly = hasBack ? s(18) : s(22) - (l.height - titleLabel.getPreferredSize().height) / 2;
            left.setBounds(lx, ly, Math.min(l.width, getWidth() - r.width - s(40)), l.height);
        }

        @Override protected void paintComponent(Graphics g0) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            Color now = base();
            if (cache == null || cache.getWidth() != w || cache.getHeight() != h || !now.equals(cacheBase)) {
                cache = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
                Graphics2D g = cache.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Color a = now, b = mix(now, Color.WHITE, 0.30f);
                int sq = s(28);              // the same squares on every banner (as the Account page's)
                for (int y = 0, row = 0; y < h; y += sq, row++) {
                    for (int x = 0, col = 0; x < w; x += sq, col++) {
                        g.setColor(((row + col) & 1) == 0 ? a : b);
                        g.fillRect(x, y, sq, sq);
                    }
                }
                Color deep = mix(now, Color.BLACK, 0.28f);
                g.setPaint(new LinearGradientPaint(0, 0, w * 0.7f, 0, new float[] {0f, 1f},
                        new Color[] {alpha(deep, 150), alpha(deep, 0)}));
                g.fillRect(0, 0, w, h);
                g.setPaint(new GradientPaint(0, h * 0.3f, new Color(0, 0, 0, 0), 0, h, new Color(0, 0, 0, 40)));
                g.fillRect(0, 0, w, h);
                g.dispose();
                cacheBase = now;
            }
            // the banner with its top corners rounded, edges smoothed (filled, not cut out)
            Graphics2D g = quality(g0);
            java.awt.geom.Area shape = new java.awt.geom.Area(new RoundRectangle2D.Float(0, 0, w, h + ARC, ARC, ARC));
            shape.intersect(new java.awt.geom.Area(new Rectangle(0, 0, w, h)));
            g.setPaint(new TexturePaint(cache, new Rectangle(0, 0, w, h)));
            g.fill(shape);
            g.dispose();
        }
    }

    /**
     * The round button on a banner (close, refresh, back): dark glass in a deep shade of the
     * banner's own colour, a soft shadow under it, and a bold white icon edged in black --
     * so it stands out on any banner and any pattern.
     */
    static final class Glass extends JButton {
        private final Ico icon;
        private final Feel feel;
        /** Refresh: one spin, fast then slowing to a stop. */
        private final Tween spin = new Tween(this);

        Glass(Ico icon, String tip, Runnable action) {
            this.icon = icon;
            setToolTipText(tip);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            Dimension d = new Dimension(s(46), s(46));     // the 40 px circle, room to grow and for its shadow
            setPreferredSize(d);
            setMinimumSize(d);
            setMaximumSize(d);
            feel = new Feel(this);
            if (action != null) addActionListener(e -> {
                SoundManager.playExtraSound(icon == Ico.BACK || icon == Ico.X ? SoundManager.BACK : "tap.wav");
                if (icon == Ico.REFRESH) { spin.set(0f); spin.to(1f, 900); }
                action.run();
            });
        }

        /** The colour of the banner it sits on (gold if it isn't on one). */
        private Color banner() {
            Cover c = (Cover) SwingUtilities.getAncestorOfClass(Cover.class, this);
            return c == null ? BANNER_GOLD : c.base();
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            float h = feel.hover.value(), p = feel.press.value();
            squeeze(g, this, (1f + 0.06f * h) * (1f - 0.06f * p));
            float d = s(40), x = (getWidth() - d) / 2f, y = (getHeight() - d) / 2f - sf(1);
            // soft shadow: a few faint rings, a little low (deeper on hover)
            for (int i = 4; i >= 1; i--) {
                float grow = sf(i * 0.9f);
                g.setColor(new Color(0, 0, 0, Math.round(13 + 6 * h)));
                g.fill(new Ellipse2D.Float(x - grow, y - grow + sf(2 + h), d + grow * 2, d + grow * 2));
            }
            // dark glass: the banner's colour, deep, mostly solid
            Color deep = mix(banner(), Color.BLACK, 0.55f + 0.1f * h);
            g.setColor(alpha(deep, Math.round(190 + 30 * h + 15 * p)));
            g.fill(new Ellipse2D.Float(x, y, d, d));
            g.setColor(new Color(255, 255, 255, Math.round(60 + 35 * h)));
            g.setStroke(new BasicStroke(Math.max(1f, sf(1f))));
            g.draw(new Ellipse2D.Float(x + 0.5f, y + 0.5f, d - 1, d - 1));
            // the icon: bold, white, edged in black
            float is = d * 0.52f, ix = x + (d - is) / 2f, iy = y + (d - is) / 2f;
            // close turns a quarter under the mouse; back nudges left; refresh spins when pressed
            float turn = icon == Ico.X ? 90f * easeOutBackBy(h, 1.4f) : icon == Ico.REFRESH ? 360f * spin.value() : 0f;
            if (icon == Ico.BACK) ix -= sf(3f) * h;
            if (turn != 0f) g.rotate(Math.toRadians(turn), ix + is / 2f, iy + is / 2f);
            icon.paint(g, ix, iy, is, new Color(0, 0, 0, 200), 4.6f);
            icon.paint(g, ix, iy, is, Color.WHITE, 2.6f);
            g.dispose();
        }
    }

    /** A small glass pill with text, for the banner (the developer TEST / DEV switches). */
    static final class GlassPill extends JButton {
        private boolean on;

        GlassPill(String text, boolean on) {
            super(text);
            this.on = on;
            setFont(ui(12, 700));
            setForeground(Color.WHITE);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(new EmptyBorder(0, s(10), 0, s(10)));
            setPreferredSize(new Dimension(getFontMetrics(getFont()).stringWidth(text) + s(24), s(26)));
        }

        void setOn(boolean on) { this.on = on; repaint(); }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            g.setColor(on ? new Color(82, 196, 26, 220) : new Color(255, 255, 255, 70));
            g.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), getHeight(), getHeight()));
            g.dispose();
            super.paintComponent(g0);
        }
    }

    /** The white rounded square with an icon, sitting across the banner's bottom edge. */
    static final class Badge extends JComponent {
        /** The room round the white square (for its shadow). */
        static final int PAD = s(8);

        private final Ico icon;
        private final Color color;
        private final Tween wiggle = new Tween(this).ease(p -> p);
        private boolean wiggles;

        Badge(Ico icon, Color color) {
            this.icon = icon;
            this.color = color;
            Dimension d = new Dimension(s(80) + s(16), s(80) + s(16));
            setPreferredSize(d);
            setOpaque(false);
        }

        /** The icon gives one small wiggle a moment after the panel opens (notices). */
        Badge wiggleOnce() {
            if (!wiggles) {
                wiggles = true;
                addHierarchyListener(e -> {
                    if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0 && isShowing()
                            && wiggle.value() == 0f) {
                        later(450, () -> wiggle.to(1f, 650));
                    }
                });
            }
            return this;
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            int pad = s(8), sz = s(80), r = s(44);
            for (int i = 4; i >= 1; i--) {                  // a soft shadow under it
                g.setColor(new Color(0, 0, 0, 7));
                g.fill(new RoundRectangle2D.Float(pad - i * 0.6f, pad + s(6) - i * 0.6f + i, sz + i * 1.2f, sz + i * 1.2f, r, r));
            }
            g.setColor(Color.WHITE);
            g.fill(new RoundRectangle2D.Float(pad, pad, sz, sz, r, r));
            float is = s(36);
            float t = wiggle.value();
            if (t > 0f && t < 1f) {                         // a damped back-and-forth
                double angle = Math.toRadians(14) * Math.sin(t * Math.PI * 4) * (1 - t);
                g.rotate(angle, pad + sz / 2f, pad + sz / 2f);
            }
            icon.paint(g, pad + (sz - is) / 2f, pad + (sz - is) / 2f, is, color, 1.8f);
            g.dispose();
        }
    }

    // ── text ────────────────────────────────────────────────────────────────

    /** The big title of a page (Baloo). */
    static JLabel heading(String text, float px) {
        JLabel l = new JLabel(text);
        l.setFont(display(px));
        l.setForeground(INK);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    /** Grey text under a heading, wrapping at {@code widthPx} (mockup px). */
    static JLabel sub(String html, int widthPx) {
        JLabel l = new JLabel("<html><div style='width:" + htmlW(widthPx) + "px'>" + html + "</div></html>");
        l.setFont(ui(15, 400));
        l.setForeground(MUTED);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    /** "ONLINE · 2": a small grey caps label over a list. */
    static JLabel section(String text) {
        JLabel l = new JLabel(text.toUpperCase(Locale.ROOT));
        l.setFont(ui(12, 700));
        l.setForeground(MUTED);
        l.setBorder(new EmptyBorder(s(20), 0, s(10), 0));
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    /** A note under a field: red with an alert icon, green with a tick, or grey with an info icon. */
    static final class Note extends JLabel {
        enum Kind { ERROR, OK, MUTED }

        Note() {
            super(" ");
            setFont(ui(13, 500));
            setAlignmentX(Component.LEFT_ALIGNMENT);
            setBorder(new EmptyBorder(s(6), 0, 0, 0));
            setIconTextGap(s(6));
        }

        private final Tween in = new Tween(this);
        { in.set(1f); }

        void show(Kind kind, String text) {
            if (text == null || text.isBlank()) { clear(); return; }
            boolean fresh = getIcon() == null || !text.equals(getText());
            Color c = kind == Kind.ERROR ? RED : kind == Kind.OK ? GREEN_TEXT : MUTED;
            setForeground(c);
            setIcon((kind == Kind.ERROR ? Ico.ALERT : kind == Kind.OK ? Ico.CHECK : Ico.INFO).icon(s(15), c, 2f));
            setText(text);
            setVisible(true);
            if (fresh && isShowing()) { in.set(0f); in.to(1f, MID); }
        }

        @Override protected void paintComponent(Graphics g) {
            fadeSlide(g, in.value(), gg -> super.paintComponent(gg));
        }

        void clear() {
            setIcon(null);
            setText(" ");
        }
    }

    /** A soft box with an icon and some text (info, warning, problem, good news). */
    static final class Callout extends JPanel {
        enum Kind { INFO, WARN, RED, GOOD }

        Callout(Kind kind, Ico icon, String html, int widthPx) {
            super(new BorderLayout(s(12), 0));
            setOpaque(false);
            putClientProperty(PopupCentring.KEEP_ALIGNMENT, Boolean.TRUE);
            setBorder(new EmptyBorder(s(14), s(16), s(14), s(16)));
            this.kind = kind;
            Color ink = ink(kind);
            JLabel ic = new JLabel(icon.icon(s(18), ink, 1.9f));
            ic.setVerticalAlignment(SwingConstants.TOP);
            ic.setBorder(new EmptyBorder(s(1), 0, 0, 0));
            add(ic, BorderLayout.WEST);
            text = new JLabel();
            text.setFont(ui(14, 400));
            text.setForeground(ink);
            this.widthPx = widthPx;
            setText(html);
            add(text, BorderLayout.CENTER);
            setAlignmentX(Component.LEFT_ALIGNMENT);
        }

        private final Kind kind;
        private final JLabel text;
        private final int widthPx;

        void setText(String html) {
            text.setText("<html><div style='width:" + htmlW(widthPx) + "px'>" + html + "</div></html>");
            revalidate();
        }

        @Override public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }

        /** As tall as the text needs at the width it actually gets (it wraps to fit). */
        @Override public Dimension getPreferredSize() {
            Dimension d = super.getPreferredSize();
            int w = getWidth();
            if (w > 0) {
                Insets in = getInsets();
                int textW = w - in.left - in.right - s(18) - s(12);
                javax.swing.text.View v = (javax.swing.text.View) text.getClientProperty(javax.swing.plaf.basic.BasicHTML.propertyKey);
                if (v != null && textW > 0) {
                    v.setSize(textW, 0);
                    int h = (int) Math.ceil(v.getPreferredSpan(javax.swing.text.View.Y_AXIS));
                    d.height = Math.max(d.height, h + in.top + in.bottom);
                }
            }
            return d;
        }

        private static Color ink(Kind k) {
            switch (k) {
                case WARN: return UiTheme.c(135, 77, 0);
                case RED: return UiTheme.c(168, 7, 26);
                case GOOD: return UiTheme.c(35, 120, 4);
                default: return SUB;
            }
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            Color fill, edge;
            switch (kind) {
                case WARN: fill = UiTheme.c(255, 247, 230); edge = UiTheme.c(255, 231, 186); break;
                case RED: fill = RED_SOFT; edge = RED_EDGE; break;
                case GOOD: fill = UiTheme.c(246, 255, 237); edge = UiTheme.c(217, 247, 190); break;
                default: fill = HOVER; edge = LINE;
            }
            RoundRectangle2D r = new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1, getHeight() - 1, s(28), s(28));
            g.setColor(fill);
            g.fill(r);
            g.setColor(edge);
            g.draw(r);
            g.dispose();
        }
    }

    // ── buttons ─────────────────────────────────────────────────────────────

    /** The button look used everywhere here. */
    enum Look { PRIMARY, GOLD, SECONDARY, DANGER, DANGER_SOFT, LINK, LINK_MUTED, GHOST }

    /** Paints a button in one of the looks (shared by {@link KButton} and the Account popup's own button). */
    static void paintButton(Graphics2D g, JComponent c, Look look, float hover, boolean pressed, boolean enabled,
                            String text, Ico icon, Font font, int arc) {
        paintButton(g, c, look, hover, pressed, enabled, text, icon, font, arc, true, true);
    }

    /** The same, just its background ({@code back}) and/or just its text and icon ({@code front}). */
    static void paintButton(Graphics2D g, JComponent c, Look look, float hover, boolean pressed, boolean enabled,
                            String text, Ico icon, Font font, int arc, boolean back, boolean front) {
        int w = c.getWidth(), h = c.getHeight();
        RoundRectangle2D shape = new RoundRectangle2D.Float(0, 0, w, h, arc, arc);
        Color fill = null, edge = null, ink;
        if (!enabled) {
            boolean text0 = look == Look.LINK || look == Look.LINK_MUTED || look == Look.GHOST;
            fill = text0 ? null : FILL;
            ink = FAINT;
        } else switch (look) {
            case PRIMARY: fill = pressed ? Color.BLACK : mix(DARK, DARK_HOVER, hover); ink = Color.WHITE; break;
            case GOLD: fill = pressed ? GOLD_DEEP : mix(GOLD, mix(GOLD, Color.WHITE, 0.15f), hover); ink = DARK; break;
            case DANGER: fill = pressed ? RED.darker() : mix(RED, mix(RED, Color.WHITE, 0.12f), hover); ink = Color.WHITE; break;
            case DANGER_SOFT: fill = pressed ? RED_EDGE : mix(RED_SOFT, mix(RED_SOFT, RED_EDGE, 0.6f), hover); ink = RED; break;
            case SECONDARY: fill = pressed ? FILL : mix(Color.WHITE, HOVER, hover); edge = mix(EDGE, FAINT, hover * 0.6f); ink = INK; break;
            case LINK: ink = mix(GOLD_DEEP, GOLD_DEEP.darker(), hover); break;
            case LINK_MUTED: ink = mix(MUTED, INK, hover); break;
            default: fill = hover > 0.01f ? alpha(FILL, Math.round(255 * hover)) : null; ink = mix(MUTED, INK, hover);
        }
        if (fill != null && back) {
            g.setColor(fill);
            g.fill(shape);
        }
        if (edge != null && back) {
            g.setColor(edge);
            g.setStroke(new BasicStroke(Math.max(1f, sf(1f))));
            g.draw(new RoundRectangle2D.Float(0.5f, 0.5f, w - 1, h - 1, arc, arc));
        }
        if (!front) return;
        g.setFont(font);
        FontMetrics fm = g.getFontMetrics();
        int is = icon == null ? 0 : Math.round(font.getSize2D() * 1.12f);
        int gap = icon == null || text == null || text.isEmpty() ? 0 : s(8);
        String t = text == null ? "" : text;
        Font f = font;
        while (fm.stringWidth(t) + is + gap > w - s(16) && f.getSize2D() > 10f) {
            f = f.deriveFont(f.getSize2D() - 1f);
            g.setFont(f);
            fm = g.getFontMetrics();
        }
        boolean link = look == Look.LINK || look == Look.LINK_MUTED;
        int total = fm.stringWidth(t) + is + gap;
        int x = link && c.getClientProperty("alignLeft") != null ? 0 : (w - total) / 2;
        int base = h / 2 + (fm.getAscent() - fm.getDescent()) / 2;
        if (icon != null) icon.paint(g, x, (h - is) / 2f, is, ink, 2f);
        g.setColor(ink);
        g.drawString(t, x + is + gap, base);
        if (link && enabled && hover > 0.01f) {      // an underline drawing in from the left
            int tx = x + is + gap;
            g.fillRect(tx, base + s(3), Math.round(fm.stringWidth(t) * hover), Math.max(1, s(1.2f)));
        }
    }

    /** A button in one of the {@link Look}s, with an optional icon. */
    static class KButton extends JButton {
        Look look;
        Ico icon;
        private final Feel feel;
        private final boolean small;

        KButton(String text, Look look, Ico icon, boolean small) {
            super(text);
            this.look = look;
            this.icon = icon;
            this.small = small;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setFont(ui(small ? 14 : 16, 600));
            int h = small ? s(38) : s(52);
            FontMetrics fm = getFontMetrics(getFont());
            int w = fm.stringWidth(text == null ? "" : text) + (icon == null ? 0 : s(26)) + s(small ? 28 : 40);
            setPreferredSize(new Dimension(w, h));
            feel = new Feel(this);
        }

        KButton(String text, Look look) { this(text, look, null, false); }

        // "Checking..." on a switched-off button: the text boxes beside it grey out meanwhile
        private boolean checking;
        { addPropertyChangeListener(e -> {
            if (!"text".equals(e.getPropertyName()) && !"enabled".equals(e.getPropertyName())) return;
            String t = getText() == null ? "" : getText().trim();
            boolean now = !isEnabled() && (t.endsWith("\u2026") || t.endsWith("..."));
            if (now != checking) {
                checking = now;
                inputsBusy(this, now);
            }
        }); }

        void setLook(Look l) { look = l; repaint(); }

        @Override public void setEnabled(boolean b) {
            super.setEnabled(b);
            setCursor(b ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR) : Cursor.getDefaultCursor());
            if (!b && feel != null) feel.hover.to(0f, FAST);
            repaint();
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            boolean link = look == Look.LINK || look == Look.LINK_MUTED;
            if (!link && isEnabled()) g.translate(0, -sf(1.2f) * feel.hover.value() * (1f - feel.press.value()));   // lifts a touch under the mouse
            if (!link) squeeze(g, this, 1f - 0.03f * feel.press.value());
            paintButton(g, this, look, feel.hover.value(), getModel().isPressed() && getModel().isArmed(),
                    isEnabled(), getText(), icon, getFont(), small ? s(20) : s(28));
            g.dispose();
        }
    }

    /** The square ⋯ (or other icon) button at the end of a row. */
    static final class IconButton extends JButton {
        private final Ico icon;
        private final Feel feel;

        IconButton(Ico icon, String tip) {
            this.icon = icon;
            setToolTipText(tip);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            Dimension d = new Dimension(s(38), s(38));
            setPreferredSize(d);
            setMinimumSize(d);
            setMaximumSize(d);
            feel = new Feel(this);
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            squeeze(g, this, 1f - 0.04f * feel.press.value());
            int w = getWidth(), h = getHeight();
            RoundRectangle2D r = new RoundRectangle2D.Float(0.5f, 0.5f, w - 1, h - 1, s(20), s(20));
            g.setColor(mix(Color.WHITE, FILL, feel.hover.value()));
            g.fill(r);
            g.setColor(mix(EDGE, FAINT, feel.hover.value() * 0.5f));
            g.draw(r);
            float is = s(18);
            icon.paint(g, (w - is) / 2f, (h - is) / 2f, is, isEnabled() ? mix(SUB, INK, feel.hover.value()) : FAINT, 2f);
            g.dispose();
        }
    }

    // ── tabs ────────────────────────────────────────────────────────────────

    /** The grey track with a white pill on the chosen tab. */
    static final class Segments extends JPanel {
        /** Which tab each set of tabs had chosen last time (so the pill can slide from there). */
        private static final Map<String, Integer> LAST = new HashMap<>();
        /** When each set of tabs last switched: a tab only switches again a second later. */
        private static final Map<String, Long> SWITCHED = new HashMap<>();
        private static final long COOLDOWN_MS = 1000;

        /** True (and starts the second's wait) if these tabs may switch now. */
        private boolean maySwitch() {
            long now = System.currentTimeMillis();
            Long at = SWITCHED.get(key());
            if (at != null && now - at < COOLDOWN_MS) return false;
            SWITCHED.put(key(), now);
            return true;
        }
        private final Tween slide = new Tween(this);
        /** The pill's back edge: it lags behind and snaps after, so the pill stretches like jelly. */
        private final Tween trail = new Tween(this).ease(AcctKit::easeOutBack);
        private boolean started;

        Segments() {
            super(new GridLayout(1, 0, s(4), 0));
            setOpaque(false);
            setBorder(new EmptyBorder(s(4), s(4), s(4), s(4)));
            putClientProperty(PopupCentring.KEEP_ALIGNMENT, Boolean.TRUE);
            setAlignmentX(Component.LEFT_ALIGNMENT);
            addHierarchyListener(e -> {
                if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) == 0 || !isShowing() || started) return;
                started = true;
                int sel = selected();
                Integer before = LAST.put(key(), sel);
                if (before != null && before != sel && before < getComponentCount()) {
                    slide.set(before);
                    trail.set(before);
                    later(30, () -> slide.to(sel, 220));
                    later(110, () -> trail.to(sel, 420));
                } else {
                    slide.set(sel);
                    trail.set(sel);
                }
            });
        }

        private String key() {
            StringBuilder b = new StringBuilder();
            for (Component c : getComponents()) b.append(((Seg) c).text).append('|');
            return b.toString();
        }

        private int selected() {
            for (int i = 0; i < getComponentCount(); i++) if (((Seg) getComponent(i)).on) return i;
            return 0;
        }

        /** Adds a tab; {@code count} &lt; 0 shows no count. */
        Segments tab(String text, Ico icon, int count, boolean on, Runnable action) {
            add(new Seg(text, icon, count, on, action));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, s(48)));
            setPreferredSize(new Dimension(s(200), s(48)));
            if (on) { slide.set(getComponentCount() - 1); trail.set(getComponentCount() - 1); }
            return this;
        }

        /** Changes the count on tab {@code i} (once it's known). */
        void setCount(int i, int count) {
            if (i < 0 || i >= getComponentCount()) return;
            Seg t = (Seg) getComponent(i);
            if (t.count == count) return;
            boolean wasShown = t.count >= 0;
            t.count = count;
            if (wasShown || count >= 0) { t.pop.set(0f); t.pop.to(1f, 420); }      // the number pops when it changes
            t.repaint();
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            g.setColor(FILL);
            g.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), s(28), s(28)));
            // the white pill, where the chosen tab is (or on its way there)
            int n = getComponentCount();
            if (n > 0) {
                // front edge from the quick slide, back edge from the springy trail
                float[] p1 = pillAt(slide.value()), p2 = pillAt(trail.value());
                float left = Math.min(p1[0], p2[0]), right = Math.max(p1[0] + p1[1], p2[0] + p2[1]);
                Rectangle ra = getComponent(0).getBounds();
                float x = left, w = right - left;
                float stretch = Math.max(0f, w / Math.max(1f, p1[1]) - 1f);      // squashes a little as it stretches
                float sq = Math.min(0.12f, stretch * 0.12f) * ra.height;
                ra = new Rectangle(ra.x, Math.round(ra.y + sq / 2f), ra.width, Math.round(ra.height - sq));
                for (int i = 2; i >= 1; i--) {
                    g.setColor(new Color(0, 0, 0, 8));
                    g.fill(new RoundRectangle2D.Float(x - i * 0.5f, ra.y + i * 0.8f, w + i, ra.height, s(20), s(20)));
                }
                g.setColor(Color.WHITE);
                g.fill(new RoundRectangle2D.Float(x, ra.y, w, ra.height, s(20), s(20)));
            }
            g.dispose();
        }

        /** Where the pill sits (x, width) at a point between tabs (1.5 = halfway from the 2nd to the 3rd). */
        private float[] pillAt(float v0) {
            int n = getComponentCount();
            float v = Math.max(-0.15f, Math.min(n - 1 + 0.15f, v0));
            int a = Math.max(0, Math.min(n - 1, (int) Math.floor(v))), b = Math.min(n - 1, a + 1);
            float f = v - a;
            Rectangle ra = getComponent(a).getBounds(), rb = getComponent(b).getBounds();
            float step = n > 1 ? getComponent(Math.min(1, n - 1)).getX() - getComponent(0).getX() : 0;
            if (a == b) return new float[] {ra.x + step * f, ra.width};      // overshooting past the last tab
            return new float[] {ra.x + (rb.x - ra.x) * f, ra.width + (rb.width - ra.width) * f};
        }

        private static final class Seg extends JComponent {
            final String text;
            final Ico icon;
            int count;
            final boolean on;
            final Tween hover = new Tween(this);
            final Tween pop = new Tween(this).ease(p -> p);
            { pop.set(1f); }

            Seg(String text, Ico icon, int count, boolean on, Runnable action) {
                this.text = text;
                this.icon = icon;
                this.count = count;
                this.on = on;
                if (!on) setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                addMouseListener(new MouseAdapter() {
                    @Override public void mouseEntered(MouseEvent e) { hover.to(1f, FAST); }
                    @Override public void mouseExited(MouseEvent e) { hover.to(0f, FAST); }
                    @Override public void mouseClicked(MouseEvent e) {
                        if (on || action == null || !SwingUtilities.isLeftMouseButton(e)) return;
                        Container p = getParent();
                        if (p instanceof Segments && !((Segments) p).maySwitch()) return;   // 1 s between switches
                        SoundManager.playExtraSound("tap.wav");
                        action.run();
                    }
                });
            }

            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = quality(g0);
                int w = getWidth(), h = getHeight();
                if (!on && hover.value() > 0.01f) {           // a hint of the pill under the mouse
                    g.setColor(new Color(255, 255, 255, Math.round(110 * hover.value())));
                    g.fill(new RoundRectangle2D.Float(0, 0, w, h, s(20), s(20)));
                }
                Color ink = on ? INK : mix(MUTED, SUB, hover.value());
                Font f = ui(15, 600);
                g.setFont(f);
                FontMetrics fm = g.getFontMetrics();
                String c = count >= 0 ? String.valueOf(count) : null;
                Font cf = ui(12, 700);
                FontMetrics cm = g.getFontMetrics(cf);
                int pillW = c == null ? 0 : Math.max(s(20), cm.stringWidth(c) + s(12));
                int is = icon == null ? 0 : s(17);
                int gap = s(7);
                int total = (is > 0 ? is + gap : 0) + fm.stringWidth(text) + (pillW > 0 ? gap + pillW : 0);
                int x = (w - total) / 2;
                if (icon != null) { icon.paint(g, x, (h - is) / 2f, is, ink, 2f); x += is + gap; }
                g.setColor(ink);
                g.drawString(text, x, h / 2 + (fm.getAscent() - fm.getDescent()) / 2);
                x += fm.stringWidth(text) + gap;
                if (c != null) {
                    int ph = s(20);
                    float pv = pop.value();
                    if (pv < 1f) {
                        float sc = 1f + 0.35f * (float) Math.sin(pv * Math.PI) * (1f - pv);
                        float pcx = x + pillW / 2f, pcy = h / 2f;
                        g.translate(pcx, pcy);
                        g.scale(sc, sc);
                        g.translate(-pcx, -pcy);
                    }
                    g.setColor(on ? GOLD : EDGE);
                    g.fill(new RoundRectangle2D.Float(x, (h - ph) / 2f, pillW, ph, ph, ph));
                    g.setFont(cf);
                    g.setColor(on ? Color.WHITE : MUTED);
                    g.drawString(c, x + (pillW - cm.stringWidth(c)) / 2f, h / 2f + (cm.getAscent() - cm.getDescent()) / 2f);
                }
                g.dispose();
            }
        }
    }

    // ── lists ───────────────────────────────────────────────────────────────

    /** The rounded box rows sit in, with thin lines between them. */
    static final class ListBox extends JPanel {
        ListBox() {
            setOpaque(false);
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            putClientProperty(PopupCentring.KEEP_ALIGNMENT, Boolean.TRUE);
            setAlignmentX(Component.LEFT_ALIGNMENT);
        }

        ListBox add(ListRow r) {
            r.divider = getComponentCount() > 0;
            super.add(r);
            setMaximumSize(new Dimension(Integer.MAX_VALUE, getPreferredSize().height));
            return this;
        }

        /** The rows fade in from a little below, one after another (the first ten; the rest just appear). */
        ListBox animateIn() {
            int i = 0;
            for (Component c : getComponents()) {
                if (!(c instanceof ListRow)) continue;
                ListRow r = (ListRow) c;
                if (i < 10) {
                    r.appear.set(0f);
                    int delay = 40 * i;
                    later(Math.max(1, delay), () -> r.appear.to(1f, SLOW));
                }
                i++;
            }
            return this;
        }

        @Override protected void paintChildren(Graphics g0) {
            Graphics2D g = quality(g0);
            g.clip(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), s(32), s(32)));
            super.paintChildren(g);
            g.dispose();
        }

        @Override protected void paintBorder(Graphics g0) {
            Graphics2D g = quality(g0);
            g.setColor(LINE);
            g.setStroke(new BasicStroke(Math.max(1f, sf(1f))));
            g.draw(new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1, getHeight() - 1, s(32), s(32)));
            g.dispose();
        }
    }

    /**
     * One row: something on the left (an icon tile or a picture), a title with a line under
     * it, and things on the right (buttons, a number, a chevron).
     */
    static class ListRow extends JPanel {
        boolean divider;
        private boolean hoverOn;
        final Tween hover = new Tween(this);
        private Color fill;
        private final Tween fillAmt = new Tween(this);
        /** 0 = not there yet (fading in), 1 = in place. */
        final Tween appear = new Tween(this);
        { appear.set(1f); }
        final JLabel title, detail;
        final JPanel titleLine, right;

        ListRow(JComponent left, String titleText, String detailText) {
            super(new BorderLayout(s(14), 0));
            setOpaque(false);
            putClientProperty(PopupCentring.KEEP_ALIGNMENT, Boolean.TRUE);
            setBorder(new EmptyBorder(s(12), s(16), s(12), s(16)));
            setAlignmentX(Component.LEFT_ALIGNMENT);
            if (left != null) {
                JPanel lw = clear(new GridBagLayout());
                lw.add(left);
                add(lw, BorderLayout.WEST);
            }
            title = new RollLabel(titleText);
            title.setFont(ui(16, 600));
            title.setForeground(INK);
            detail = new JLabel(detailText == null ? "" : detailText);
            detail.setFont(ui(14, 400));
            detail.setForeground(MUTED);
            titleLine = clear(new FlowLayout(FlowLayout.LEFT, 0, 0));
            titleLine.add(title);
            Box text = Box.createVerticalBox();
            titleLine.setAlignmentX(Component.LEFT_ALIGNMENT);
            detail.setAlignmentX(Component.LEFT_ALIGNMENT);
            text.add(titleLine);
            if (detailText != null) {
                text.add(Box.createVerticalStrut(s(2)));
                text.add(detail);
            }
            JPanel tw = clear(new GridBagLayout());
            GridBagConstraints c = new GridBagConstraints();
            c.anchor = GridBagConstraints.WEST;
            c.weightx = 1;
            c.fill = GridBagConstraints.HORIZONTAL;
            tw.add(text, c);
            add(tw, BorderLayout.CENTER);
            right = clear(new FlowLayout(FlowLayout.RIGHT, s(8), 0));
            JPanel rw = clear(new GridBagLayout());
            rw.add(right);
            add(rw, BorderLayout.EAST);
        }

        /** Something after the title on its line (a tag, a flag). */
        ListRow afterTitle(JComponent c) {
            titleLine.add(Box.createHorizontalStrut(s(8)));
            titleLine.add(c);
            return this;
        }

        ListRow addRight(JComponent c) {
            right.add(c);
            return this;
        }

        /** The whole row can be clicked (it lights up under the mouse). */
        ListRow clickable(Runnable action) {
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            MouseAdapter m = new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) {
                    if (!hoverOn) { hoverOn = true; hover.to(1f, FAST); }
                }
                @Override public void mouseExited(MouseEvent e) {
                    Point p = SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), ListRow.this);
                    if (!contains(p)) { hoverOn = false; hover.to(0f, FAST); }
                }
                @Override public void mouseClicked(MouseEvent e) {
                    if (SwingUtilities.isLeftMouseButton(e) && action != null) action.run();
                }
            };
            attach(this, m);
            return this;
        }

        /** A colour wash over the row that fades in (null fades it out). */
        void setFill(Color c) {
            sweep = false;
            if (c != null) fill = c;
            fillAmt.to(c == null ? 0f : 1f, MID);
        }

        private boolean sweep;

        /** The same, but the colour sweeps across from the left with a springy stop (and back out). */
        void sweepFill(Color c) {
            sweep = true;
            if (c != null) fill = c;
            fillAmt.ease(c == null ? AcctKit::easeOut : p -> easeOutBackBy(p, 1.6f));
            fillAmt.to(c == null ? 0f : 1f, c == null ? 260 : 380);
        }

        /** The same, at once (a row that starts out filled). */
        void setFillNow(Color c) {
            fill = c;
            fillAmt.set(c == null ? 0f : 1f);
            repaint();
        }

        /** How lit up it is under the mouse (0..1), for what's in it (the chevron, the icon tile). */
        float hoverValue() { return hover.value(); }

        /** Leaving the list: slides out sideways (dir -1 left, +1 right) and fades, then its space closes. */
        private final Tween exit = new Tween(this), close = new Tween(() -> { revalidate(); repaint(); });
        private int exitDir;
        /** A short pulse of colour (your own row on the leaderboard says hello). */
        private final Tween pulse = new Tween(this).ease(p -> p);
        private Color pulseColor;
        private boolean pulseSet;

        void leave(int dir, Runnable then) {
            exitDir = dir;
            exit.ease(p -> p * p);                       // pulls away, picking up speed
            exit.to(1f, 260, () -> close.to(1f, 220, then));
        }

        /** Shrinks away where it is (after turning green, an accepted request). */
        void closeUp(Runnable then) {
            close.to(1f, 260, then);
        }

        /** One soft glow of {@code c} over the row, in and out. */
        void pulseOnce(Color c) {
            pulseColor = c;
            if (!pulseSet) { pulseSet = true; pulse.set(1f); }
            later(450, () -> { pulse.set(0f); pulse.to(1f, 1100); });
        }

        @Override public Dimension getPreferredSize() {
            Dimension d = super.getPreferredSize();
            float c = close == null ? 0f : close.value();
            return c <= 0f ? d : new Dimension(d.width, Math.round(d.height * (1f - c)));
        }

        @Override public void paint(Graphics g) {
            float e = exit == null ? 0f : exit.value();
            float c = close == null ? 0f : close.value();
            if (e <= 0f && c <= 0f) {
                fadeSlideUp(g, appear.value(), gg -> super.paint(gg));
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            g2.translate(exitDir * e * getWidth() * 0.4f, 0);
            g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, (1f - e) * (1f - c))));
            super.paint(g2);
            g2.dispose();
        }

        private static void attach(Component c, MouseListener m) {
            if (c instanceof AbstractButton) return;
            c.addMouseListener(m);
            if (c instanceof Container) for (Component k : ((Container) c).getComponents()) attach(k, m);
        }

        @Override public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            float h = hover.value(), f = fillAmt.value();
            if (h > 0.01f) {
                g.setColor(alpha(HOVER, Math.round(255 * h)));
                g.fillRect(0, 0, getWidth(), getHeight());
            }
            if (fill != null && f > 0.01f) {
                if (sweep) {
                    g.setColor(fill);
                    g.fillRect(0, 0, Math.round(getWidth() * Math.min(1.02f, f)), getHeight());
                } else {
                    g.setColor(alpha(fill, Math.round(fill.getAlpha() * Math.min(1f, f))));
                    g.fillRect(0, 0, getWidth(), getHeight());
                }
            }
            if (pulseColor != null && pulse.value() < 1f) {
                float pv = (float) Math.sin(pulse.value() * Math.PI);
                g.setColor(alpha(pulseColor, Math.round(pulseColor.getAlpha() * pv)));
                g.fillRect(0, 0, getWidth(), getHeight());
            }
            if (divider) {
                g.setColor(LINE);
                g.fillRect(0, 0, getWidth(), Math.max(1, s(1)));
            }
            g.dispose();
        }
    }

    /**
     * A label whose text can roll: the old words slide up and out while the new ones come up
     * from below, with a springy stop ({@link #roll}). Plain {@code setText} just changes it.
     */
    static final class RollLabel extends JLabel {
        private String old;
        private final Tween t = new Tween(this).ease(p -> easeOutBackBy(p, 1.8f));
        { t.set(1f); }

        RollLabel(String text) { super(text); }

        void roll(String text) {
            if (text.equals(getText())) return;
            old = getText();
            setText(text);
            t.set(0f);
            t.to(1f, 340);
        }

        @Override protected void paintComponent(Graphics g0) {
            float v = t.value();
            if (v >= 1f || old == null) { super.paintComponent(g0); return; }
            Graphics2D g = quality(g0);
            g.setFont(getFont());
            FontMetrics fm = g.getFontMetrics();
            int h = getHeight();
            float base = h / 2f + (fm.getAscent() - fm.getDescent()) / 2f;
            Insets in = getInsets();
            Color c = getForeground();
            g.clip(new Rectangle(0, 0, getWidth(), h));
            g.setColor(alpha(c, Math.round(c.getAlpha() * Math.max(0f, 1f - v * 1.4f))));
            g.drawString(old, in.left, base - v * h);
            g.setColor(c);
            g.drawString(getText(), in.left, base + (1f - v) * h);
            g.dispose();
        }

        @Override public Dimension getPreferredSize() {
            Dimension d = super.getPreferredSize();
            if (old != null && t.value() < 1f) {       // wide enough for either while rolling
                d.width = Math.max(d.width, getFontMetrics(getFont()).stringWidth(old) + getInsets().left + getInsets().right);
            }
            return d;
        }
    }

    /** The coloured rounded square with an icon at the start of a row. */
    static final class IconTile extends JComponent {
        private final Ico icon;
        private final Color bg, fg;

        IconTile(Ico icon, Color bg, Color fg) {
            this.icon = icon;
            this.bg = bg;
            this.fg = fg;
            Dimension d = new Dimension(s(40), s(40));
            setPreferredSize(d);
            setMinimumSize(d);
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            ListRow r = (ListRow) SwingUtilities.getAncestorOfClass(ListRow.class, this);
            float h = r == null ? 0f : r.hoverValue();
            g.setColor(mix(bg, fg, 0.14f * h));
            g.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), s(24), s(24)));
            float is = s(20);
            icon.paint(g, (getWidth() - is) / 2f, (getHeight() - is) / 2f, is, fg, 2f);
            g.dispose();
        }
    }

    static IconTile tileBlue(Ico i) { return new IconTile(i, UiTheme.c(230, 244, 255), UiTheme.c(22, 119, 255)); }
    static IconTile tileOrange(Ico i) { return new IconTile(i, UiTheme.c(255, 247, 230), UiTheme.c(212, 107, 8)); }
    static IconTile tilePurple(Ico i) { return new IconTile(i, UiTheme.c(249, 240, 255), UiTheme.c(114, 46, 209)); }
    static IconTile tileRed(Ico i) { return new IconTile(i, RED_SOFT, RED); }
    static IconTile tileGreen(Ico i) { return new IconTile(i, UiTheme.c(246, 255, 237), GREEN_TEXT); }
    static IconTile tileGrey(Ico i) { return new IconTile(i, HOVER, MUTED); }

    /** A small caps tag (ADMIN, YOU, a reason). */
    static final class Tag extends JComponent {
        enum Tone { GOLD, GREY, GREEN, RED }

        private final String text;
        private final Tone tone;
        private final boolean big;

        Tag(String text, Tone tone) { this(text, tone, false); }

        Tag(String text, Tone tone, boolean big) {
            this.text = text.toUpperCase(Locale.ROOT);
            this.tone = tone;
            this.big = big;
            FontMetrics fm = getFontMetrics(font());
            Dimension d = new Dimension(fm.stringWidth(this.text) + s(big ? 20 : 12) + s(1), s(big ? 24 : 18));
            setPreferredSize(d);
            setMinimumSize(d);
            setMaximumSize(d);
        }

        private Font font() { return ui(big ? 12 : 10, 700); }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            Color ink, fill, edge;
            switch (tone) {
                case GREY: ink = MUTED; fill = HOVER; edge = EDGE; break;
                case GREEN: ink = GREEN_TEXT; fill = UiTheme.c(246, 255, 237); edge = UiTheme.c(183, 235, 143); break;
                case RED: ink = RED_TEXT; fill = RED_SOFT; edge = UiTheme.c(255, 163, 158); break;
                default: ink = UiTheme.c(212, 136, 6); fill = UiTheme.c(255, 251, 230); edge = UiTheme.c(255, 229, 143);
            }
            RoundRectangle2D r = new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1, getHeight() - 1, s(8), s(8));
            g.setColor(fill);
            g.fill(r);
            g.setColor(edge);
            g.draw(r);
            g.setFont(font());
            FontMetrics fm = g.getFontMetrics();
            g.setColor(ink);
            g.drawString(text, (getWidth() - fm.stringWidth(text)) / 2f + 0.5f,
                    getHeight() / 2f + (fm.getAscent() - fm.getDescent()) / 2f);
            g.dispose();
        }
    }

    /** The rating badge: a cream chip with a small gold crown tile, the number and "RATING" under it. */
    static final class EloBadge extends JComponent {
        private String value;
        private final boolean big;

        EloBadge(String value, boolean big) {
            this.value = value;
            this.big = big;
            setOpaque(false);
            resize();
            countOnce();
        }

        void setValue(String v) { value = v; resize(); repaint(); }

        /** On its first showing this run the number counts up from 0 (each later time it's just there). */
        private final Tween count = new Tween(this);

        private void countOnce() {
            count.set(1f);
            if (!COUNTED.contains("elo" + big)) {
                COUNTED.add("elo" + big);
                count.set(0f);
                addHierarchyListener(e -> {
                    if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0 && isShowing()
                            && count.value() == 0f) later(250, () -> count.to(1f, 900));
                });
            }
        }

        private static final Color CREAM = new Color(251, 243, 220), CREAM_EDGE = new Color(237, 217, 160);
        private static final Color TILE = new Color(226, 170, 22), TILE_LEDGE = new Color(169, 126, 16);
        private static final Color LABEL = new Color(169, 138, 58);
        private static final String WORD = "RATING";

        private int padL() { return s(big ? 11 : 8); }
        private int padR() { return s(big ? 18 : 13); }
        private int tile() { return s(big ? 40 : 30); }
        private int gapX() { return s(big ? 12 : 9); }
        private Font numberFont() { return display(big ? 30 : 21); }
        private Font wordFont() { return ui(big ? 10 : 8, 700); }
        private float tracking() { return big ? sf(1.6f) : sf(1.2f); }

        private float wordWidth(FontMetrics fm) {
            return fm.stringWidth(WORD) + tracking() * (WORD.length() - 1);
        }

        private void resize() {
            FontMetrics nm = getFontMetrics(numberFont()), wm = getFontMetrics(wordFont());
            int text = Math.max(nm.stringWidth(value), Math.round(wordWidth(wm)));
            int w = padL() + tile() + gapX() + text + padR();
            Dimension d = new Dimension(w, s(big ? 64 : 50));
            setPreferredSize(d);
            setMinimumSize(d);
            setMaximumSize(d);
            revalidate();
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            int w = getWidth(), h = getHeight();
            float bw = sf(big ? 2f : 1.6f), arc = h * 0.62f;
            // the cream chip with its soft gold edge
            RoundRectangle2D.Float chip = new RoundRectangle2D.Float(bw / 2f, bw / 2f, w - bw, h - bw, arc, arc);
            g.setColor(CREAM);
            g.fill(chip);
            g.setColor(CREAM_EDGE);
            g.setStroke(new BasicStroke(bw));
            g.draw(chip);
            // the gold crown tile, with a ledge under it like the app's buttons
            float t = tile(), tx = padL(), ledge = s(big ? 3 : 2), ty = (h - t - ledge) / 2f, ta = t * 0.64f;
            g.setColor(TILE_LEDGE);
            g.fill(new RoundRectangle2D.Float(tx, ty + ledge, t, t, ta, ta));
            g.setColor(TILE);
            g.fill(new RoundRectangle2D.Float(tx, ty, t, t, ta, ta));
            paintCrown(g, tx + t / 2f, ty + t / 2f, t * 0.56f);
            // the number over a quiet "RATING"
            Font nf = numberFont(), wf = wordFont();
            FontMetrics nm = g.getFontMetrics(nf), wm = g.getFontMetrics(wf);
            float x = tx + t + gapX();
            float block = nm.getAscent() * 0.78f + s(big ? 4 : 3) + wm.getAscent();
            float top = (h - block) / 2f;
            g.setFont(nf);
            g.setColor(DARK);
            g.drawString(counting(value, count.value()), x, top + nm.getAscent() * 0.78f);
            g.setFont(wf);
            g.setColor(LABEL);
            float lx = x, ly = top + nm.getAscent() * 0.78f + s(big ? 4 : 3) + wm.getAscent();
            for (int i = 0; i < WORD.length(); i++) {
                String ch = WORD.substring(i, i + 1);
                g.drawString(ch, lx, ly);
                lx += wm.stringWidth(ch) + tracking();
            }
            g.dispose();
        }

        /** A small white crown, {@code size} wide, centred on (cx, cy). */
        private static void paintCrown(Graphics2D g, float cx, float cy, float size) {
            float k = size / 28f;
            Graphics2D c = (Graphics2D) g.create();
            c.translate(cx - 14 * k, cy - 12.5f * k);
            c.scale(k, k);
            java.awt.geom.Path2D.Float p = new java.awt.geom.Path2D.Float();
            p.moveTo(2, 6); p.lineTo(8, 12); p.lineTo(14, 2); p.lineTo(20, 12); p.lineTo(26, 6);
            p.lineTo(23, 19); p.lineTo(5, 19); p.closePath();
            c.setColor(Color.WHITE);
            c.fill(p);
            c.fill(new RoundRectangle2D.Float(5, 20.5f, 18, 3.5f, 3.5f, 3.5f));
            c.dispose();
        }
    }

    /** Numbers that have already counted up this run (they only do it the first time). */
    static final java.util.Set<String> COUNTED = new java.util.HashSet<>();

    /** A number part of the way through counting up to {@code v} (anything not a number is shown as is). */
    static String counting(String v, float t) {
        if (t >= 1f || v == null) return v;
        String digits = v.replace(",", "");
        if (!digits.matches("\\d{1,9}")) return v;
        long n = Long.parseLong(digits);
        long now = Math.round(n * Math.min(1f, Math.max(0f, t)));
        return v.contains(",") ? String.format(Locale.ROOT, "%,d", now) : String.valueOf(now);
    }

    /** Four numbers in one bordered strip (games, wins, losses, draws). */
    static final class StatStrip extends JComponent {
        private final String[] values, labels;
        private final Color[] colors;

        private final Tween[] counts;

        StatStrip(String[] values, String[] labels, Color[] colors) {
            this.values = values;
            this.labels = labels;
            this.colors = colors;
            counts = new Tween[values.length];
            boolean first = COUNTED.add("stats");
            for (int i = 0; i < counts.length; i++) {
                counts[i] = new Tween(this).ease(AcctKit::easeOut);
                counts[i].set(first ? 0f : 1f);
            }
            if (first) {
                addHierarchyListener(e -> {
                    if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) == 0 || !isShowing()) return;
                    for (int i = 0; i < counts.length; i++) {
                        int k = i;
                        if (counts[k].value() == 0f) later(250 + 70 * k, () -> counts[k].to(1f, 800));
                    }
                });
            }
            setAlignmentX(Component.LEFT_ALIGNMENT);
            setPreferredSize(new Dimension(s(300), s(78)));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, s(78)));
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            int w = getWidth(), h = getHeight(), n = values.length;
            g.setColor(LINE);
            g.setStroke(new BasicStroke(Math.max(1f, sf(1f))));
            g.draw(new RoundRectangle2D.Float(0.5f, 0.5f, w - 1, h - 1, s(32), s(32)));
            Font vf = display(30), lf = ui(11, 600);
            FontMetrics vm = g.getFontMetrics(vf), lm = g.getFontMetrics(lf);
            for (int i = 0; i < n; i++) {
                int x0 = Math.round(w * i / (float) n), x1 = Math.round(w * (i + 1) / (float) n);
                if (i > 0) { g.setColor(LINE); g.fillRect(x0, 0, Math.max(1, s(1)), h); }
                int cx = (x0 + x1) / 2;
                int numH = vm.getAscent() - vm.getDescent();
                int top = (h - (numH + s(6) + lm.getAscent())) / 2;
                g.setFont(vf);
                g.setColor(colors[i]);
                String v = counting(values[i], counts[i].value());
                g.drawString(v, cx - vm.stringWidth(v) / 2f, top + numH);
                g.setFont(lf);
                g.setColor(MUTED);
                String l = labels[i].toUpperCase(Locale.ROOT);
                g.drawString(l, cx - lm.stringWidth(l) / 2f, top + numH + s(6) + lm.getAscent());
            }
            g.dispose();
        }
    }

    // ── text boxes ──────────────────────────────────────────────────────────

    /**
     * Paints a text box's outline the mockup way: white, a hairline edge, gold with a soft
     * ring while typing in it, red with a soft ring when what's in it can't be used. The
     * ring needs {@code ring} px of room round the box (the box is drawn inset by it).
     */
    static void paintBox(Graphics2D g, JComponent c, boolean focus, boolean wrong, boolean locked, int ring) {
        paintBox(g, c, focus ? 1f : 0f, wrong ? 1f : 0f, locked, ring);
    }

    /** The same, with the gold (focus) and red (wrong) looks faded in by {@code focus} / {@code wrong} (0..1). */
    static void paintBox(Graphics2D g, JComponent c, float focus, float wrong, boolean locked, int ring) {
        int w = c.getWidth(), h = c.getHeight();
        RoundRectangle2D box = new RoundRectangle2D.Float(ring, ring, w - ring * 2f, h - ring * 2f, s(24), s(24));
        focus *= 1f - dimOf(c);                          // a greyed-out box loses its gold glow
        float glowAmt = Math.max(focus, wrong);
        if (glowAmt > 0.01f) {
            Color glow = wrong >= focus ? new Color(255, 77, 79, Math.round(26 * Math.min(1f, wrong))) : new Color(233, 169, 58, Math.round(46 * Math.min(1f, focus)));
            g.setColor(glow);
            // the glow grows out from the box's edge
            float in = ring * (1f - Math.min(1f, glowAmt));
            g.fill(new RoundRectangle2D.Float(in, in, w - in * 2, h - in * 2, s(24) + (ring - in) * 2, s(24) + (ring - in) * 2));
        }
        float dim = dimOf(c);
        g.setColor(mix(locked ? HOVER : Color.WHITE, new Color(240, 237, 232), dim));
        g.fill(box);
        Color edge = mix(EDGE, UiTheme.c(224, 160, 48), focus);
        edge = mix(edge, UiTheme.c(255, 120, 117), wrong);
        g.setColor(edge);
        g.setStroke(new BasicStroke(Math.max(1f, sf(1f + 0.5f * glowAmt))));
        g.draw(new RoundRectangle2D.Float(ring + 0.5f, ring + 0.5f, w - ring * 2f - 1, h - ring * 2f - 1, s(24), s(24)));
    }

    // ── text boxes grey out while a button is checking ─────────────────────

    /** Client property: how greyed out a text box is (0..1, a Float), for its painter. */
    static final String DIM = "acctkit.dim";
    private static final String DIM_FG = "acctkit.dimFg";
    private static final String DIM_TIMER = "acctkit.dimTimer";
    private static final String DIM_FOCUS = "acctkit.dimFocus";
    /** The grey a busy box's words fade to. */
    private static final Color DIM_INK = new Color(170, 162, 150);

    /**
     * A button next to these boxes is checking something ("Checking...", "Saving..."): every
     * text box in its window fades to grey and can't be typed in ({@code on}), and fades back
     * when it's done. Boxes that were already switched off are left as they are.
     */
    static void inputsBusy(Component near, boolean on) {
        JRootPane root = near == null ? null : SwingUtilities.getRootPane(near);
        if (root == null) return;
        java.util.List<javax.swing.text.JTextComponent> boxes = new java.util.ArrayList<>();
        collectBoxes(root.getContentPane(), boxes);
        for (javax.swing.text.JTextComponent t : boxes) {
            boolean dimmed = t.getClientProperty(DIM_FG) != null;
            if (on && !dimmed && t.isEnabled()) {
                Color fg = t.getForeground();
                t.putClientProperty(DIM_FG, fg);
                t.putClientProperty(DIM_FOCUS, t.isFocusOwner() ? Boolean.TRUE : null);
                t.setDisabledTextColor(fg);
                t.setEnabled(false);
                fadeDim(t, 1f);
            } else if (!on && dimmed) {
                t.setEnabled(true);                      // can type again at once; the grey fades out
                if (Boolean.TRUE.equals(t.getClientProperty(DIM_FOCUS))) t.requestFocusInWindow();
                t.putClientProperty(DIM_FOCUS, null);
                fadeDim(t, 0f);
            }
        }
    }

    private static void collectBoxes(Component c, java.util.List<javax.swing.text.JTextComponent> out) {
        if (c instanceof javax.swing.text.JTextComponent) {
            if (((javax.swing.text.JTextComponent) c).isEditable()) out.add((javax.swing.text.JTextComponent) c);
            return;
        }
        if (c instanceof Container) for (Component k : ((Container) c).getComponents()) collectBoxes(k, out);
    }

    private static void fadeDim(javax.swing.text.JTextComponent t, float to) {
        Object old = t.getClientProperty(DIM_TIMER);
        if (old instanceof Timer) ((Timer) old).stop();
        float from = t.getClientProperty(DIM) instanceof Float ? (Float) t.getClientProperty(DIM) : 0f;
        Color fg = (Color) t.getClientProperty(DIM_FG);
        long start = System.nanoTime();
        int ms = 220;
        Timer timer = new Timer(15, null);
        timer.addActionListener(e -> {
            float p = Math.min(1f, (System.nanoTime() - start) / 1e6f / ms);
            float v = from + (to - from) * easeOut(p);
            t.putClientProperty(DIM, v);
            if (fg != null) {
                Color ink = mix(fg, DIM_INK, v);
                if (t.isEnabled()) t.setForeground(ink); else t.setDisabledTextColor(ink);
            }
            Component box = t.getParent() instanceof JComponent && !(t.getParent() instanceof JViewport)
                    && Boolean.TRUE.equals(((JComponent) t.getParent()).getClientProperty(DIM_PARENT)) ? t.getParent() : t;
            box.repaint();
            if (p >= 1f) {
                timer.stop();
                if (to == 0f) {
                    if (fg != null) t.setForeground(fg);
                    t.putClientProperty(DIM_FG, null);
                    t.putClientProperty(DIM, null);
                }
            }
        });
        timer.setCoalesce(true);
        t.putClientProperty(DIM_TIMER, timer);
        timer.start();
    }

    /** Client property on a panel that draws the box around its text box (so it repaints too). */
    static final String DIM_PARENT = "acctkit.dimParent";

    /** How greyed out {@code c} is right now (0 = not at all). */
    static float dimOf(Component c) {
        Object v = c instanceof JComponent ? ((JComponent) c).getClientProperty(DIM) : null;
        return v instanceof Float ? (Float) v : 0f;
    }

    /** Keeps a box's focus and wrong tweens heading for what it is now (call while painting). */
    static void steerRings(Tween focus, Tween wrong, boolean isFocus, boolean isWrong) {
        float f = isFocus ? 1f : 0f, w = isWrong ? 1f : 0f;
        if (focus.target() != f) focus.to(f, MID);
        if (wrong.target() != w) wrong.to(w, MID);
    }

    /** A plain text box in the same look (an optional icon at its start). */
    static class KField extends JPasswordField {
        final String placeholder;
        final Ico lead;
        final boolean secret;
        static final int RING = s(3);

        KField(String placeholder, Ico lead, boolean secret) {
            this.placeholder = placeholder;
            this.lead = lead;
            this.secret = secret;
            if (!secret) setEchoChar((char) 0);
            setOpaque(false);
            setFont(ui(15, 400));
            setForeground(INK);
            setCaretColor(INK);
            int left = RING + s(14) + (lead == null ? 0 : s(28));
            setBorder(new EmptyBorder(RING, left, RING, RING + s(14)));
            setPreferredSize(new Dimension(s(300), s(50) + RING * 2));
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { repaint(); }
                @Override public void focusLost(FocusEvent e) { repaint(); }
            });
        }

        @Override public String getText() { return new String(getPassword()); }

        private final Tween focusRing = new Tween(this), wrongRing = new Tween(this);

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            steerRings(focusRing, wrongRing, isFocusOwner(), FieldCheck.shownProblem(this) != null);
            paintBox(g, this, focusRing.value(), wrongRing.value(), !isEditable(), RING);
            if (lead != null) lead.paint(g, RING + s(14), (getHeight() - s(18)) / 2f, s(18), MUTED, 1.8f);
            g.dispose();
            super.paintComponent(g0);
            if (getPassword().length == 0 && placeholder != null) {
                Graphics2D gp = quality(g0);
                gp.setFont(getFont());
                gp.setColor(FAINT);
                FontMetrics fm = gp.getFontMetrics();
                gp.drawString(placeholder, getInsets().left, (getHeight() + fm.getAscent() - fm.getDescent()) / 2);
                gp.dispose();
            }
        }
    }

    /** A label over a text box (with an optional thing on the right of it), and a note line under it. */
    static JPanel fieldBlock(String label, JComponent box, JComponent rightOfLabel, JLabel note) {
        JPanel block = new JPanel();
        block.setOpaque(false);
        block.setLayout(new BoxLayout(block, BoxLayout.Y_AXIS));
        block.putClientProperty(PopupCentring.KEEP_ALIGNMENT, Boolean.TRUE);
        block.setAlignmentX(Component.LEFT_ALIGNMENT);
        JPanel head = clear(new BorderLayout(s(10), 0));
        head.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel l = new JLabel(label);
        l.setFont(ui(13, 600));
        l.setForeground(SUB);
        head.add(l, BorderLayout.WEST);
        if (rightOfLabel != null) head.add(rightOfLabel, BorderLayout.EAST);
        head.setBorder(new EmptyBorder(0, s(2), s(4), s(2)));
        head.setMaximumSize(new Dimension(Integer.MAX_VALUE, head.getPreferredSize().height));
        block.add(head);
        box.setAlignmentX(Component.LEFT_ALIGNMENT);
        int h = box.getPreferredSize().height;
        box.setMaximumSize(new Dimension(Integer.MAX_VALUE, h));
        box.setMinimumSize(new Dimension(0, h));
        block.add(box);
        if (note instanceof ProblemNote) ((ProblemNote) note).owner = box;
        if (note != null) {
            note.setAlignmentX(Component.LEFT_ALIGNMENT);
            note.setBorder(new EmptyBorder(s(2), s(4), 0, 0));
            block.add(note);
        }
        block.setMaximumSize(new Dimension(Integer.MAX_VALUE, block.getPreferredSize().height));
        return block;
    }

    /**
     * The line under a box for what's wrong with it: red with an alert icon when there's
     * something to say, an empty line otherwise (so nothing jumps). Works as FieldCheck's
     * note label.
     */
    static class ProblemNote extends JLabel {
        /** The box this note is about: it gets a little shake when a problem turns up. */
        JComponent owner;
        /** What's drawn (stays on screen while it fades out), and the line it's rolling away from. */
        private String shown, old;
        private final Tween in = new Tween(this), out = new Tween(this), roll = new Tween(this), pop = new Tween(this);

        ProblemNote() {
            super(" ");
            setFont(ui(13, 500));
            setForeground(RED);
            setIconTextGap(s(6));
            in.set(1f);
            roll.set(1f);
            pop.set(1f);
            pop.ease(AcctKit::easeOutBack);
        }

        @Override public void setText(String t) {
            boolean empty = t == null || t.isBlank();
            String before = shown;
            super.setText(empty ? " " : t);
            if (pop == null) return;                     // (called by JLabel's own constructor)
            setForeground(RED);
            setIcon(empty ? null : Ico.ALERT.icon(s(14), RED, 2f));   // (keeps its size right)
            if (empty) {
                if (before != null && isShowing()) {     // fades and drops away
                    out.set(0f);
                    out.to(1f, 160, () -> { shown = null; repaint(); });
                } else {
                    shown = null;
                }
                return;
            }
            if (t.equals(before) && out.value() >= 1f && shown != null) return;
            boolean wasEmpty = before == null || out.running();
            out.set(0f);
            shown = t;
            if (!isShowing()) return;
            if (wasEmpty) {
                // comes in from just above, the "!" popping
                in.set(0f);
                in.to(1f, MID);
                pop.set(0f);
                pop.to(1f, 320);
                // turned up after leaving the box (or pressing the button): the box shakes once
                if (owner != null && !owner.isFocusOwner()) shake(owner);
            } else {
                old = before;                            // a new problem rolls in over the old one
                roll.set(0f);
                roll.to(1f, MID);
            }
        }

        @Override protected void paintComponent(Graphics g0) {
            if (shown == null) return;
            Graphics2D g = quality(g0);
            float leave = out.value();
            float a = in.value() * (1f - leave);
            if (a <= 0f) { g.dispose(); return; }
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.min(1f, a)));
            g.translate(0, -(1f - in.value()) * s(4) + leave * s(5));
            Insets ins = getInsets();
            float is = s(14);
            float cy = getHeight() / 2f;
            float p = pop.value();
            Graphics2D gi = (Graphics2D) g.create();
            gi.translate(ins.left + is / 2f, cy);
            gi.scale(0.5f + 0.5f * p, 0.5f + 0.5f * p);
            Ico.ALERT.paint(gi, -is / 2f, -is / 2f, is, RED, 2f);
            gi.dispose();
            g.setFont(getFont());
            g.setColor(RED);
            FontMetrics fm = g.getFontMetrics();
            float tx = ins.left + is + getIconTextGap();
            float base = cy + (fm.getAscent() - fm.getDescent()) / 2f;
            float r = roll.value();
            g.clip(new Rectangle(0, 0, getWidth(), getHeight()));
            if (r < 1f && old != null) {
                Graphics2D go = (Graphics2D) g.create();
                go.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, Math.min(1f, a * (1f - r)))));
                go.drawString(old, tx, base - r * getHeight() * 0.8f);
                go.dispose();
                g.drawString(shown, tx, base + (1f - r) * getHeight() * 0.8f);
            } else {
                g.drawString(shown, tx, base);
            }
            g.dispose();
        }
    }

    /**
     * A quick side-to-side shake (a wrong answer): about a third of a second, dying away.
     * Leaves it exactly where its layout had it.
     */
    static void shake(Component c) {
        if (c == null || !c.isShowing() || Boolean.TRUE.equals(SHAKING.get(c))) return;
        SHAKING.put(c, Boolean.TRUE);
        Point home = c.getLocation();
        long start = System.nanoTime();
        Timer t = new Timer(15, null);
        t.addActionListener(e -> {
            float p = Math.min(1f, (System.nanoTime() - start) / 1e6f / 360f);
            int dx = Math.round((float) Math.sin(p * Math.PI * 6) * s(6) * (1f - p) * (1f - p));
            c.setLocation(home.x + dx, c.getY());
            if (p >= 1f) {
                t.stop();
                SHAKING.remove(c);
                c.setLocation(home.x, c.getY());
                if (c.getParent() != null) c.getParent().revalidate();
            }
        });
        t.start();
    }

    private static final java.util.Map<Component, Boolean> SHAKING = new java.util.WeakHashMap<>();
    /** Paints with {@code a} opacity, rising into place from 8 px below. */
    static void fadeSlideUp(Graphics g, float a, java.util.function.Consumer<Graphics> paint) {
        if (a >= 1f) { paint.accept(g); return; }
        if (a <= 0f) return;
        Graphics2D g2 = (Graphics2D) g.create();
        g2.translate(0, (1f - a) * s(8));
        g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, a));
        paint.accept(g2);
        g2.dispose();
    }

    /** The chevron at the end of a row: slides 3 px right while the row is under the mouse. */
    static final class Chevron extends JComponent {
        Chevron() {
            Dimension d = new Dimension(s(24), s(24));
            setPreferredSize(d);
            setMinimumSize(d);
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            ListRow r = (ListRow) SwingUtilities.getAncestorOfClass(ListRow.class, this);
            float h = r == null ? 0f : r.hoverValue();
            float is = s(18);
            Ico.CHEVRON.paint(g, (getWidth() - is) / 2f + s(3) * h - s(2), (getHeight() - is) / 2f, is, mix(FAINT, SUB, h), 2f);
            g.dispose();
        }
    }

    /** Paints with {@code a} opacity, nudged up by what's left of 4 px. */
    static void fadeSlide(Graphics g, float a, java.util.function.Consumer<Graphics> paint) {
        if (a >= 1f) { paint.accept(g); return; }
        Graphics2D g2 = (Graphics2D) g.create();
        g2.translate(0, -(1f - a) * s(4));
        g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, a)));
        paint.accept(g2);
        g2.dispose();
    }

    // ── switches ────────────────────────────────────────────────────────────

    /** An on/off switch. */
    static final class Switch extends JComponent {
        private boolean on;
        private float pos;
        private Timer slide;
        private Runnable onChange;

        Switch(boolean on) {
            this.on = on;
            pos = on ? 1f : 0f;
            Dimension d = new Dimension(s(44), s(26));
            setPreferredSize(d);
            setMinimumSize(d);
            setMaximumSize(d);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseClicked(MouseEvent e) { toggle(); }
            });
        }

        boolean isOn() { return on; }

        void onChange(Runnable r) { onChange = r; }

        /** Where the knob is, springing to the other side (overshoots a hair and settles). */
        private final Tween knob = new Tween(this).ease(p -> AcctKit.easeOutBackBy(p, 2.2f));

        void toggle() {
            on = !on;
            SoundManager.playExtraSound("tap.wav");
            knob.set(pos);
            knob.to(on ? 1f : 0f, 320);
            if (onChange != null) onChange.run();
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            int w = getWidth(), h = getHeight();
            if (knob.running() || knob.value() != pos && knob.target() == (on ? 1f : 0f)) pos = knob.value();
            float p = Math.max(0f, Math.min(1f, pos));
            g.setColor(mix(EDGE, GOLD, p));
            g.fill(new RoundRectangle2D.Float(0, 0, w, h, h, h));
            int k = h - s(6);
            // the knob stretches while it travels (squished most in the middle)
            float stretch = knob.running() ? 4f * p * (1f - p) * sf(7) : 0f;
            float x = s(3) + (w - k - s(6)) * pos - stretch / 2f;
            x = Math.max(s(3) - sf(1), Math.min(w - s(3) - k - stretch + sf(1), x));
            float kh = k - stretch * 0.25f, ky = s(3) + (k - kh) / 2f;
            g.setColor(new Color(0, 0, 0, 40));
            g.fill(new RoundRectangle2D.Float(x, ky + sf(1), k + stretch, kh, kh, kh));
            g.setColor(Color.WHITE);
            g.fill(new RoundRectangle2D.Float(x, ky, k + stretch, kh, kh, kh));
            g.dispose();
        }
    }

    /** The round radio mark (gold ring when chosen). */
    static final class RadioMark extends JComponent {
        boolean on;
        final Tween amount = new Tween(() -> {
            repaint();
            Container r = SwingUtilities.getAncestorOfClass(ListRow.class, this);
            if (r != null) r.repaint();             // the row's gold ring follows the dot
        });

        RadioMark() {
            Dimension d = new Dimension(s(20), s(20));
            setPreferredSize(d);
            setMinimumSize(d);
        }

        void setOn(boolean b) {
            if (on == b) return;
            on = b;
            amount.to(b ? 1f : 0f, MID);
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            float d = Math.min(getWidth(), getHeight()) - sf(1), t = amount.value();
            g.setColor(mix(UiTheme.c(217, 217, 217), GOLD, t));
            if (t > 0.01f) {
                g.fill(new Ellipse2D.Float(0.5f, 0.5f, d, d));
                g.setColor(Color.WHITE);
                float in = d * (1f - 0.6f * t);              // the white middle shrinks to a dot
                g.fill(new Ellipse2D.Float(0.5f + (d - in) / 2f, 0.5f + (d - in) / 2f, in, in));
            } else {
                g.setStroke(new BasicStroke(sf(2f)));
                g.draw(new Ellipse2D.Float(sf(1.5f), sf(1.5f), d - sf(2.5f), d - sf(2.5f)));
            }
            g.dispose();
        }
    }

    // ── pictures ────────────────────────────────────────────────────────────

    /**
     * A player's round picture (or their letter on their colour), with an optional white
     * ring, a status dot, and a camera badge when it can be changed.
     */
    static final class Pic extends JComponent {
        private BufferedImage picture;
        private String name;
        private final int size, ring;
        Color dot;
        private boolean camera;
        private final Tween hover = new Tween(this);
        private java.util.function.Supplier<BufferedImage> live;
        /** The photo fading in over the letter when it arrives. */
        private final Tween photoIn = new Tween(this);
        private boolean hadPhoto;
        /** The photo squared and sized for its circle, made once (not every frame). */
        private BufferedImage photoSquare, photoFrom;

        private BufferedImage roundPhoto(BufferedImage p, int sx, int sy, int side) {
            int px = Math.max(1, Math.round(size * 2f));
            if (photoSquare != null && photoFrom == p && photoSquare.getWidth() == px) return photoSquare;
            BufferedImage sq = new BufferedImage(px, px, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = sq.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(p, 0, 0, px, px, sx, sy, sx + side, sy + side, null);
            g.dispose();
            photoSquare = sq;
            photoFrom = p;
            return sq;
        }
        private final Tween pulse = new Tween(this).ease(p -> p);
        private boolean pulses;
        /** The camera hover: long enough to be seen as a smooth grow, not a jump. */
        private static final int HOVER_MS = 170;

        Pic(BufferedImage picture, String name, int size, int ring) {
            this.picture = picture;
            this.name = name;
            this.size = size;
            this.ring = ring;
            Dimension d = new Dimension(size + ring * 2, size + ring * 2);
            setPreferredSize(d);
            setMinimumSize(d);
            setMaximumSize(d);
            setOpaque(false);
            // a photo this name hasn't been shown with yet fades in over the letter (it isn't
            // just suddenly there); one already seen stays put
            hadPhoto = picture != null && SEEN_PHOTO.contains(name);
            photoIn.set(hadPhoto ? 1f : 0f);
            pulse.set(1f);
        }

        /** Names whose photo has been on screen (so a page built again doesn't fade it in again). */
        private static final java.util.Set<String> SEEN_PHOTO = java.util.Collections.synchronizedSet(new java.util.HashSet<>());

        /** The status dot gives one soft pulse when it first shows (online friends). */
        Pic pulseOnce() {
            if (!pulses) {
                pulses = true;
                pulse.set(0f);
                addHierarchyListener(e -> {
                    if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0 && isShowing()
                            && pulse.value() == 0f && !pulse.running()) {
                        later(500, () -> pulse.to(1f, 900));
                    }
                });
            }
            return this;
        }

        /** The picture is looked up each time it's drawn (it arrives later). */
        Pic live(java.util.function.Supplier<BufferedImage> s) { live = s; return this; }

        private java.util.function.Supplier<Color> liveDot;

        /** The status dot is looked up each time it's drawn (null = no dot). */
        Pic liveDot(java.util.function.Supplier<Color> s) { liveDot = s; return this; }

        void setPicture(BufferedImage p) { picture = p; repaint(); }

        /** Shows the camera badge and makes it clickable. */
        Pic editable(Runnable action) {
            camera = true;
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText("Change picture");
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover.to(1f, HOVER_MS); }
                @Override public void mouseExited(MouseEvent e) { hover.to(0f, HOVER_MS); }
                @Override public void mouseClicked(MouseEvent e) {
                    if (SwingUtilities.isLeftMouseButton(e) && action != null) action.run();
                }
            });
            return this;
        }

        BufferedImage picture() {
            if (live != null) {
                BufferedImage p = live.get();
                if (p != null) return p;
            }
            return picture;
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            float x = ring, y = ring;
            if (ring > 0) {
                for (int i = 3; i >= 1; i--) {
                    g.setColor(new Color(0, 0, 0, 9));
                    g.fill(new Ellipse2D.Float(-i * 0.5f, s(3) - i * 0.5f + i, size + ring * 2 + i, size + ring * 2 + i));
                }
                g.setColor(Color.WHITE);
                g.fill(new Ellipse2D.Float(0, 0, size + ring * 2, size + ring * 2));
            }
            Ellipse2D.Float circle = new Ellipse2D.Float(x, y, size, size);
            BufferedImage p = picture();
            if (p != null && !hadPhoto) {                // it just arrived: fade it in over the letter
                hadPhoto = true;
                if (name != null) SEEN_PHOTO.add(name);
                photoIn.set(0f);
                photoIn.to(1f, SLOW);
            }
            float pa = p == null ? 0f : photoIn.value();
            if (pa < 1f) {
                Color c = letterColor(name);
                g.setPaint(new GradientPaint(0, y, mix(c, Color.WHITE, 0.18f), 0, y + size, mix(c, Color.BLACK, 0.12f)));
                g.fill(circle);
                String letter = name == null || name.isBlank() ? "?" : name.trim().substring(0, 1).toUpperCase(Locale.ROOT);
                g.setFont(MainMenu.variantDisplayFont(size * 0.52f));
                FontMetrics fm = g.getFontMetrics();
                g.setColor(Color.WHITE);
                g.drawString(letter, x + (size - fm.stringWidth(letter)) / 2f,
                        y + size / 2f + (fm.getAscent() - fm.getDescent()) / 2f + size * 0.04f);
            }
            if (p != null && pa > 0f) {
                Graphics2D gp = (Graphics2D) g.create();
                if (pa < 1f) gp.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, pa));
                int side = Math.min(p.getWidth(), p.getHeight());
                int sx = (p.getWidth() - side) / 2, sy = (p.getHeight() - side) / 2;
                // the photo fills the circle as a pattern: a smooth round edge, cheap to draw
                gp.setColor(Color.WHITE);
                gp.fill(circle);
                gp.setPaint(new TexturePaint(roundPhoto(p, sx, sy, side), new Rectangle2D.Float(x, y, size, size)));
                gp.fill(circle);
                gp.dispose();
            }
            float hv = hover.value();
            if (camera && hv > 0.01f) {
                g.setColor(new Color(0, 0, 0, Math.round(60 * hv)));
                g.fill(circle);
            }
            Color dot = liveDot != null ? liveDot.get() : this.dot;
            if (dot != null) {
                float d = Math.max(s(11), size * 0.28f), r = Math.max(s(2.5f), d * 0.2f);
                float dx = x + size - d * 0.9f, dy = y + size - d * 0.9f;
                float pt = pulse.value();
                if (pt > 0f && pt < 1f) {                  // one soft ring spreading out from the dot
                    float grow = d * 1.3f * pt;
                    g.setColor(alpha(dot, Math.round(130 * (1f - pt))));
                    g.fill(new Ellipse2D.Float(dx - grow, dy - grow, d + grow * 2, d + grow * 2));
                }
                g.setColor(Color.WHITE);
                g.fill(new Ellipse2D.Float(dx - r, dy - r, d + 2 * r, d + 2 * r));
                g.setColor(dot);
                g.fill(new Ellipse2D.Float(dx, dy, d, d));
            }
            if (camera) {
                // the badge grows from its own middle, and never past the picture's edges
                // (part of it was cut off while it grew, which looked like a stutter)
                float b0 = Math.max(s(30), size * 0.27f), border = s(3), b = b0 * (1f + 0.1f * hv);
                float room = b0 * 1.1f / 2f + border + 1f;
                float cx = Math.min(x + size - b0 * 0.82f + b0 / 2f, getWidth() - room);
                float cy = Math.min(y + size - b0 * 0.9f + b0 / 2f, getHeight() - room);
                float bx = cx - b / 2f, by = cy - b / 2f;
                g.setColor(Color.WHITE);
                g.fill(new Ellipse2D.Float(bx - border, by - border, b + border * 2, b + border * 2));
                g.setColor(mix(INK, Color.BLACK, hv));
                g.fill(new Ellipse2D.Float(bx, by, b, b));
                float is = b * 0.5f;
                Ico.CAMERA.paint(g, bx + (b - is) / 2f, by + (b - is) / 2f, is, Color.WHITE, 2.2f);
            }
            g.dispose();
        }
    }

    /** A country's flag, small, with a hairline edge (nothing for no country). */
    static JComponent flag(String code) {
        BufferedImage img = code == null ? null : CountryFlags.flag(code);
        if (img == null) {
            JComponent none = new JComponent() { };
            none.setPreferredSize(new Dimension(0, 0));
            return none;
        }
        JComponent c = new JComponent() {
            final Tween in = new Tween(this);
            { in.set(0f); later(30, () -> in.to(1f, MID)); }
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = quality(g0);
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                if (in.value() < 1f) g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, in.value()));
                int w = getWidth(), h = getHeight();
                Shape clip = new RoundRectangle2D.Float(0, 0, w, h, s(5), s(5));
                g.clip(clip);
                g.drawImage(img, 0, 0, w, h, null);
                g.setClip(null);
                g.setColor(new Color(0, 0, 0, 30));
                g.draw(new RoundRectangle2D.Float(0.5f, 0.5f, w - 1, h - 1, s(5), s(5)));
                g.dispose();
            }
        };
        c.setToolTipText(CountryFlags.name(code));
        Dimension d = new Dimension(s(22), s(15));
        c.setPreferredSize(d);
        c.setMinimumSize(d);
        c.setMaximumSize(d);
        return c;
    }

    /**
     * Grey stand-in rows while a list loads, with a soft light sweeping across them (the
     * only thing here that keeps moving, and only until the list arrives).
     */
    static final class Skeleton extends JComponent {
        /** One sweep of the light across the placeholders. */
        static final float SWEEP_MS = 1000f;
        private final int rows;
        private Timer tick;
        private final long born = System.nanoTime();

        Skeleton(int rows) {
            this.rows = rows;
            setAlignmentX(Component.LEFT_ALIGNMENT);
            int h = rows * s(68) + s(10);
            setPreferredSize(new Dimension(s(300), h));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, h));
            addHierarchyListener(e -> {
                if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) == 0) return;
                if (isShowing()) {
                    if (tick == null) tick = new Timer(30, ev -> repaint());
                    tick.start();
                } else if (tick != null) {
                    tick.stop();
                }
            });
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            int w = getWidth();
            int top = s(10);
            RoundRectangle2D box = new RoundRectangle2D.Float(0.5f, top + 0.5f, w - 1, rows * s(68) - 1, s(32), s(32));
            g.setColor(LINE);
            g.draw(box);
            Area shapes = new Area();
            for (int i = 0; i < rows; i++) {
                int y = top + i * s(68);
                shapes.add(new Area(new Ellipse2D.Float(s(16), y + s(12), s(44), s(44))));
                shapes.add(new Area(new RoundRectangle2D.Float(s(74), y + s(18), w * 0.32f, s(12), s(12), s(12))));
                shapes.add(new Area(new RoundRectangle2D.Float(s(74), y + s(38), w * 0.2f, s(10), s(10), s(10))));
                shapes.add(new Area(new RoundRectangle2D.Float(w - s(110), y + s(23), s(90), s(22), s(20), s(20))));
                if (i > 0) { g.setColor(LINE); g.fillRect(0, y, w, Math.max(1, s(1))); }
            }
            g.setColor(UiTheme.c(240, 240, 240));
            g.fill(shapes);
            // the light sweeping across, once a second
            float t = ((System.nanoTime() - born) / 1e6f % SWEEP_MS) / SWEEP_MS;
            float cx = -w * 0.3f + t * w * 1.6f, band = w * 0.25f;
            g.setPaint(new LinearGradientPaint(cx - band, 0, cx + band, 0, new float[] {0f, 0.5f, 1f},
                    new Color[] {new Color(255, 255, 255, 0), new Color(255, 255, 255, 170), new Color(255, 255, 255, 0)}));
            g.fill(shapes);
            g.dispose();
        }
    }

    // ── shimmer reveal: what loaded is uncovered by the same light as the skeleton ──

    private static final String REVEAL_AT = "acctkit.revealAt", REVEAL_TOP = "acctkit.revealTop";
    static final int REVEAL_MS = 520;

    /**
     * The skeleton in {@code c} has just been replaced by what loaded: it's uncovered left to
     * right behind a band of light, like the skeleton's own sweep (from {@code top} down;
     * anything above was already showing).
     */
    static void shimmerReveal(JComponent c, int top) {
        c.putClientProperty(REVEAL_AT, Boolean.TRUE);    // its clock starts when it's first drawn
        c.putClientProperty(REVEAL_TOP, top);
        Timer t = new Timer(15, null);
        t.addActionListener(e -> {
            // drawn now and pushed to the screen (on Linux plain repaints can be held back
            // and shown all at once, so the sweep was never seen)
            if (c.isShowing()) {
                c.paintImmediately(0, 0, c.getWidth(), c.getHeight());
                Toolkit.getDefaultToolkit().sync();
            } else {
                c.repaint();
            }
            if (revealProgress(c) >= 1f) {
                t.stop();
                c.putClientProperty(REVEAL_AT, null);
                c.repaint();
            }
        });
        t.setCoalesce(true);
        t.start();
    }

    private static float revealProgress(JComponent c) {
        Object at = c.getClientProperty(REVEAL_AT);
        if (Boolean.TRUE.equals(at)) return 0f;          // not drawn yet
        if (!(at instanceof Long)) return 1f;
        return Math.min(1f, (System.nanoTime() - (Long) at) / 1e6f / REVEAL_MS);
    }

    /** Paints {@code c}'s children through the reveal (call from its paintChildren). */
    static void paintRevealed(JComponent c, Graphics g0, java.util.function.Consumer<Graphics> children) {
        if (Boolean.TRUE.equals(c.getClientProperty(REVEAL_AT))) c.putClientProperty(REVEAL_AT, System.nanoTime());
        float p = revealProgress(c);
        if (p >= 1f) { children.accept(g0); return; }
        int w = c.getWidth(), h = 0;
        for (Component k : c.getComponents()) if (k.isVisible()) h = Math.max(h, k.getY() + k.getHeight());
        int top = c.getClientProperty(REVEAL_TOP) instanceof Integer ? (Integer) c.getClientProperty(REVEAL_TOP) : 0;
        float band = Math.max(s(60), w * 0.18f);
        float edge = -band + (w + band * 2) * easeOut(p);
        // above the reveal: as it was; below: only what the light has passed
        Graphics2D g = (Graphics2D) g0.create();
        Area shown = new Area(new Rectangle(0, 0, w, top));
        shown.add(new Area(new Rectangle(0, top, Math.max(0, Math.round(edge - band * 0.35f)), h - top)));
        g.clip(shown);
        children.accept(g);
        g.dispose();
        // the light itself, sweeping over the part being uncovered
        Graphics2D gl = (Graphics2D) g0.create();
        gl.clip(new Rectangle(0, top, w, h - top));
        gl.setPaint(new LinearGradientPaint(edge - band, 0, edge + band * 0.2f, 0, new float[] {0f, 0.75f, 1f},
                new Color[] {new Color(236, 232, 224, 0), new Color(236, 232, 224, 200), new Color(236, 232, 224, 0)}));
        gl.fillRect(Math.round(edge - band), top, Math.round(band * 1.2f) + 1, h - top);
        gl.dispose();
    }

    /** "2 minutes ago", "yesterday", "3 days ago"... */
    static String ago(long then, long now) {
        long d = Math.max(0, now - then);
        long min = d / 60_000L;
        if (min < 1) return "just now";
        if (min < 60) return min + (min == 1 ? " minute ago" : " minutes ago");
        long h = min / 60;
        if (h < 24) return h + (h == 1 ? "h ago" : "h ago");
        long days = h / 24;
        if (days == 1) return "yesterday";
        if (days < 7) return days + " days ago";
        if (days < 14) return "last week";
        if (days < 60) return (days / 7) + " weeks ago";
        return (days / 30) + " months ago";
    }

    /** "Mar 2026" for a time in ms. */
    static String monthYear(long ms) {
        java.time.LocalDate d = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalDate();
        return d.getMonth().getDisplayName(java.time.format.TextStyle.SHORT, Locale.ENGLISH) + " " + d.getYear();
    }

    /** "or" between two lines. */
    static JComponent orDivider() {
        JComponent c = new JComponent() {
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = quality(g0);
                g.setFont(ui(13, 500));
                FontMetrics fm = g.getFontMetrics();
                String t = "or";
                int tw = fm.stringWidth(t), cy = getHeight() / 2, mid = getWidth() / 2;
                g.setColor(LINE);
                g.fillRect(0, cy, mid - tw / 2 - s(12), Math.max(1, s(1)));
                g.fillRect(mid + tw / 2 + s(12), cy, getWidth(), Math.max(1, s(1)));
                g.setColor(FAINT);
                g.drawString(t, mid - tw / 2, cy + (fm.getAscent() - fm.getDescent()) / 2);
                g.dispose();
            }
        };
        return row(c, s(20));
    }

    /** Two (or more) things side by side, the same width. */
    static JPanel pair(JComponent... items) {
        JPanel p = clear(new GridLayout(1, items.length, s(12), 0));
        for (JComponent c : items) p.add(c);
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        return p;
    }

    // ── a small note in the bottom-right corner ───────────────────────────

    /**
     * "Friend request sent" and the like: a little card that pops in at the bottom right
     * (over everything, even an open panel), stays three seconds and drops away. Nothing to
     * click; clicking it sends it off early. Same look as the "Game scheduled" note.
     */
    static void toast(Component anchor, String title, String line, Color dot) {
        SwingUtilities.invokeLater(() -> {
            Window w = anchor instanceof Window ? (Window) anchor : SwingUtilities.getWindowAncestor(anchor);
            Window real = BigPopup.realOwner(w);
            JRootPane root = real instanceof RootPaneContainer ? ((RootPaneContainer) real).getRootPane() : null;
            if (root == null) return;
            new Toast(root, title, line, dot).open();
        });
    }

    static final class Toast extends JComponent {
        private static final int W = 400, H = 86, PAD = 20, MARGIN = 26;
        private static Toast showing;
        private final JRootPane root;
        private final String title, line;
        private final Color dot;
        /** 0 = in place, 1 = below the window's edge. */
        private float out = 1f;
        private float scale = 0.9f;
        private Timer anim, hold;
        private final ComponentAdapter follow = new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent e) { place(); }
        };

        Toast(JRootPane root, String title, String line, Color dot) {
            this.root = root;
            this.title = title;
            this.line = line;
            this.dot = dot == null ? ChallengeUi.GREEN : dot;
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseClicked(MouseEvent e) { close(); }
            });
        }

        void open() {
            if (showing != null) showing.close();
            showing = this;
            JLayeredPane lp = root.getLayeredPane();
            lp.add(this, Integer.valueOf(JLayeredPane.DRAG_LAYER + 85));
            lp.addComponentListener(follow);
            place();
            SoundManager.playExtraSound("popup.wav");
            // springs up past its place and settles (a playful bounce)
            move(0f, 1f, 520, AcctKit::easeOutBack, null);
            hold = new Timer(3000, e -> close());
            hold.setRepeats(false);
            hold.start();
        }

        void close() {
            if (hold != null) hold.stop();
            if (showing == this) showing = null;
            // a little hop up, then it falls away with gravity
            move(1f, 0.92f, 380, p -> {
                float hop = 0.18f;
                return p < hop ? -0.08f * (float) Math.sin(Math.PI * p / hop) : (float) Math.pow((p - hop) / (1f - hop), 2.2);
            }, () -> {
                JLayeredPane lp = root.getLayeredPane();
                lp.removeComponentListener(follow);
                lp.remove(this);
                lp.repaint();
            });
        }

        private void move(float outTo, float scaleTo, int ms, java.util.function.Function<Float, Float> ease, Runnable done) {
            if (anim != null) anim.stop();
            float o0 = out, s0 = scale;
            long start = System.nanoTime();
            anim = new Timer(15, null);
            anim.setCoalesce(true);
            anim.addActionListener(e -> {
                float p = Math.min(1f, (System.nanoTime() - start) / 1e6f / ms);
                float k = ease.apply(p);
                out = o0 + (outTo - o0) * k;
                scale = s0 + (scaleTo - s0) * k;
                place();
                repaint();
                if (p >= 1f) {
                    anim.stop();
                    if (done != null) done.run();
                }
            });
            anim.start();
        }

        private void place() {
            Container lp = getParent();
            if (lp == null) return;
            int above = ChallengeUi.ScheduleToast.occupiedHeight();
            int y = lp.getHeight() - H - MARGIN - above + Math.round(out * (H + MARGIN + above + 30));
            setBounds(lp.getWidth() - W - MARGIN, y, W, H + 8);
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = quality(g0);
            int w = getWidth(), h = H;
            g.translate(w / 2f, h / 2f);
            g.scale(scale, scale);
            g.translate(-w / 2f, -h / 2f);
            for (int i = 0; i < 5; i++) {                       // soft shadow
                g.setColor(new Color(0, 0, 0, 14 - i * 2));
                g.fill(new RoundRectangle2D.Float(-i + 2, 4 - i, w - 4 + i * 2, h - 6 + i * 2, 26 + i * 2, 26 + i * 2));
            }
            g.setColor(ChallengeUi.CARD);
            g.fill(new RoundRectangle2D.Float(0, 0, w - 1, h - 1, 24, 24));
            g.setColor(ChallengeUi.EDGE);
            g.draw(new RoundRectangle2D.Float(0.5f, 0.5f, w - 2, h - 2, 24, 24));
            g.setColor(dot);
            g.fill(new Ellipse2D.Float(PAD, PAD + 7, 10, 10));
            g.setFont(MainMenu.variantDisplayFont(19f));
            g.setColor(ChallengeUi.INK);
            g.drawString(title, PAD + 18, PAD + 17);
            if (line != null) {
                g.setFont(UiFonts.subtext(15f));
                FontMetrics fm = g.getFontMetrics();
                String s = line;
                while (s.length() > 1 && fm.stringWidth(s) > w - PAD * 2) s = s.substring(0, s.length() - 2) + "\u2026";
                g.setColor(ChallengeUi.MUTED);
                g.drawString(s, PAD, PAD + 17 + 27);
            }
            g.dispose();
        }
    }
}
