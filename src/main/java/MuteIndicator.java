import javax.swing.*;
import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;

/**
 * The mute / unmute indicator (M, and M + Up / Down for the volume), in the style of the
 * sound toggle on the Skineva site (SoundHud: from Uiverse.io by catraco, MIT): a soft dark
 * disc in the middle of the window that rises a little as it fades in, with the speaker
 * popping in -- grows past its size with a small twist, then settles -- and after 1.3 s
 * it sinks and fades away. Near the top of the window, a matching dark pill with the volume ("100%"), whose
 * number pops the same way when it changes.
 *
 * Shown on whichever window has focus (see Main.java's "M" key), on the very top layer of
 * that window's JLayeredPane.
 */
final class MuteIndicator {
    private MuteIndicator() {}

    // the site's timings (CSS transitions and the "fill" keyframes)
    private static final int SHOW_MS = 200, HIDE_MS = 300, HOLD_MS = 1300, POP_MS = 500;

    private static final Color DISC = new Color(8, 10, 9, 140);          // rgba(8, 10, 9, 0.55)
    private static final Color ICON = Color.WHITE;                     // icons, number and %

    /** Show the indicator over the given window. */
    public static void show(Window window, boolean muted) {
        show(window, muted, 100);
    }

    private static Hud current;
    /** Far above every layer the app uses (the highest elsewhere is DRAG_LAYER + 100). */
    private static final Integer TOP_LAYER = Integer.valueOf(1_000_000);

    /** The indicator with the master volume in the pill (0% when muted). */
    public static void show(Window window, boolean muted, int volumePercent) {
        if (window == null || !window.isShowing() || !(window instanceof RootPaneContainer)) return;
        JLayeredPane layered = ((RootPaneContainer) window).getLayeredPane();
        if (layered == null) return;
        int pct = Math.max(0, Math.min(100, volumePercent));

        // pressed again while it's up (or going): that one changes and stays up longer
        if (current != null && current.getParent() == layered) {
            layered.moveToFront(current);
            current.update(muted, pct);
            return;
        }
        Hud hud = new Hud(muted, pct, layered.getHeight());
        current = hud;
        hud.setBounds(0, 0, layered.getWidth(), layered.getHeight());
        layered.add(hud, TOP_LAYER);
        layered.moveToFront(hud);
        hud.start(() -> {
            if (current == hud) current = null;
            Rectangle r = hud.area();
            layered.remove(hud);
            layered.repaint(r.x, r.y, r.width, r.height);
        });
    }

    private static final class Hud extends JComponent {
        private boolean muted;
        private int percent;
        private final float k;                  // size: the site's px, scaled to the window
        private long shownAt, hideAt, iconPopAt, numberPopAt;
        private Timer timer;

        Hud(boolean muted, int percent, int windowH) {
            this.muted = muted;
            this.percent = percent;
            this.k = Math.max(0.8f, Math.min(1.5f, windowH / 900f));
            setOpaque(false);
            setFocusable(false);
        }

        private int disc() { return Math.round(104 * k); }
        private int pillW() { return Math.round(96 * k); }
        private int pillH() { return Math.round(40 * k); }
                private int rise() { return Math.round(8 * k); }

        /** Where it draws (the pill at the top, the disc in the middle, with room for the rise). */
        Rectangle area() {
            int w = getWidth(), h = getHeight();
            int d = disc(), pw = pillW() + 8, ph = pillH();
            int pillTop = Math.round(h * 0.072f) - ph / 2;
            int discTop = (h - d) / 2;
            Rectangle r = new Rectangle((w - pw) / 2, pillTop - 4, pw, ph + rise() + 8);
            return r.union(new Rectangle((w - d - 8) / 2, discTop - 4, d + 8, d + rise() + 8));
        }

        void update(boolean nowMuted, int pct) {
            long now = System.nanoTime();
            if (nowMuted != muted) iconPopAt = now;          // the icon pops in again when it changes
            if (pct != percent || nowMuted != muted) numberPopAt = now;
            muted = nowMuted;
            percent = pct;
            // coming back if it was already going
            long shownFor = now - shownAt;
            if (now > hideAt) shownAt = now - Math.min(shownFor, ms(SHOW_MS));
            hideAt = now + ms(HOLD_MS);
        }

        void start(Runnable done) {
            long now = System.nanoTime();
            shownAt = now;
            iconPopAt = now;
            numberPopAt = now;
            hideAt = now + ms(HOLD_MS);
            timer = new Timer(15, e -> {
                long t = System.nanoTime();
                if (t > hideAt + ms(HIDE_MS)) {
                    timer.stop();
                    done.run();
                    return;
                }
                Rectangle r = area();
                if (isShowing()) {
                    // drawn now and pushed to the screen (Linux can hold plain repaints back)
                    paintImmediately(r);
                    Toolkit.getDefaultToolkit().sync();
                } else {
                    repaint(r);
                }
            });
            timer.setCoalesce(true);
            timer.start();
        }

        private static long ms(int v) { return v * 1_000_000L; }

        /** CSS "ease" -- cubic-bezier(0.25, 0.1, 0.25, 1) -- solved for x = p. */
        private static float ease(float p) {
            if (p <= 0f) return 0f;
            if (p >= 1f) return 1f;
            double t = p;
            for (int n = 0; n < 8; n++) {
                double x = bez(t, 0.25, 0.25) - p, dx = dbez(t, 0.25, 0.25);
                if (Math.abs(dx) < 1e-6) break;
                t = Math.max(0, Math.min(1, t - x / dx));
            }
            return (float) bez(t, 0.1, 1.0);
        }
        private static double bez(double t, double a, double b) {
            double u = 1 - t;
            return 3 * u * u * t * a + 3 * u * t * t * b + t * t * t;
        }
        private static double dbez(double t, double a, double b) {
            double u = 1 - t;
            return 3 * u * u * a + 6 * u * t * (b - a) + 3 * t * t * (1 - b);
        }

        /** How much it's showing (0..1): fading in, held, or fading out. */
        private float shown(long now) {
            if (now >= hideAt) return 1f - ease(Math.min(1f, (now - hideAt) / (float) ms(HIDE_MS)));
            return ease(Math.min(1f, (now - shownAt) / (float) ms(SHOW_MS)));
        }

        /** The site's "fill" pop: from nothing, past its size with a -10 deg twist, then settled. */
        private static float[] pop(long now, long at) {
            float p = Math.min(1f, Math.max(0f, (now - at) / (float) ms(POP_MS)));
            float scale, rot, alpha;
            if (p < 0.5f) {
                float q = ease(p / 0.5f);
                scale = 1.2f * q;
                rot = -10f * q;
                alpha = q;
            } else {
                float q = ease((p - 0.5f) / 0.5f);
                scale = 1.2f - 0.2f * q;
                rot = -10f + 10f * q;
                alpha = 1f;
            }
            return new float[] {scale, rot, alpha};
        }

        @Override protected void paintComponent(Graphics g0) {
            long now = System.nanoTime();
            float a = Math.max(0f, Math.min(1f, shown(now)));
            if (a <= 0f) return;
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, a));
            g.translate(0, (1f - a) * rise());                // rises in, sinks out

            int w = getWidth(), h = getHeight();
            int d = disc();
            float cx = w / 2f, top = (h - d) / 2f;

            // the disc and the speaker
            g.setColor(DISC);
            g.fill(new java.awt.geom.Ellipse2D.Float(cx - d / 2f, top, d, d));
            float[] ip = pop(now, iconPopAt);
            Graphics2D gi = (Graphics2D) g.create();
            gi.translate(cx, top + d / 2f);
            gi.rotate(Math.toRadians(ip[1]));
            gi.scale(ip[0], ip[0]);
            gi.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, a * ip[2]));
            paintSpeaker(gi, 52 * k, muted || percent == 0);
            gi.dispose();

            // the volume pill at the top of the window, in the same dark, white number
            float pw = pillW(), ph = pillH(), py = Math.round(h * 0.072f) - ph / 2f;   // at the top, as before
            g.setColor(DISC);
            g.fill(new RoundRectangle2D.Float(cx - pw / 2f, py, pw, ph, ph, ph));
            String text = (muted ? 0 : percent) + "%";
            float[] np = pop(now, numberPopAt);
            // the number's pop is gentler than the icon's (no twist, starts from 60%)
            float ns = 0.6f + 0.4f * np[0];
            Graphics2D gn = (Graphics2D) g.create();
            gn.translate(cx, py + ph / 2f);
            gn.scale(ns, ns);
            gn.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, a * np[2]));
            gn.setFont(UiFonts.uiRegular(17 * k).deriveFont(Font.BOLD));
            gn.setColor(ICON);
            FontMetrics fm = gn.getFontMetrics();
            gn.drawString(text, -fm.stringWidth(text) / 2f, (fm.getAscent() - fm.getDescent()) / 2f);
            gn.dispose();
            g.dispose();
        }

        // the site's two icons (Font Awesome "volume-xmark" / "volume-low", via the Uiverse
        // element), drawn from the same paths, {@code size} tall, centred on (0, 0)
        private static final Shape MUTE = SvgPath.parse(
                "M301.1 34.8C312.6 40 320 51.4 320 64V448c0 12.6-7.4 24-18.9 29.2s-25 3.1-34.4-5.3L131.8 352H64c-35.3 0-64-28.7-64-64V224c0-35.3 28.7-64 64-64h67.8L266.7 40.1c9.4-8.4 22.9-10.4 34.4-5.3zM425 167l55 55 55-55c9.4-9.4 24.6-9.4 33.9 0s9.4 24.6 0 33.9l-55 55 55 55c9.4 9.4 9.4 24.6 0 33.9s-24.6 9.4-33.9 0l-55-55-55 55c-9.4 9.4-24.6 9.4-33.9 0s-9.4-24.6 0-33.9l55-55-55-55c-9.4-9.4-9.4-24.6 0-33.9s24.6-9.4 33.9 0z");
        private static final Shape VOICE = SvgPath.parse(
                "M301.1 34.8C312.6 40 320 51.4 320 64V448c0 12.6-7.4 24-18.9 29.2s-25 3.1-34.4-5.3L131.8 352H64c-35.3 0-64-28.7-64-64V224c0-35.3 28.7-64 64-64h67.8L266.7 40.1c9.4-8.4 22.9-10.4 34.4-5.3zM412.6 181.5C434.1 199.1 448 225.9 448 256s-13.9 56.9-35.4 74.5c-10.3 8.4-25.4 6.8-33.8-3.5s-6.8-25.4 3.5-33.8C393.1 284.4 400 271 400 256s-6.9-28.4-17.7-37.3c-10.3-8.4-11.8-23.5-3.5-33.8s23.5-11.8 33.8-3.5z");

        private static void paintSpeaker(Graphics2D g, float size, boolean muted) {
            Shape s = muted ? MUTE : VOICE;
            float vbW = muted ? 576 : 448, vbH = 512;
            // the icon is 1em tall (its viewBox height), as wide as its own box
            float sc = size / vbH;
            AffineTransform t = new AffineTransform();
            t.scale(sc, sc);
            t.translate(-vbW / 2f, -vbH / 2f);
            g.setColor(ICON);
            g.fill(t.createTransformedShape(s));
        }
    }

    /** Reads an SVG path ("M x y C ... z") into a shape: the commands these icons use. */
    static final class SvgPath {
        private final String s;
        private int i;

        private SvgPath(String s) { this.s = s; }

        static Shape parse(String d) {
            return new SvgPath(d).read();
        }

        private Shape read() {
            Path2D.Float p = new Path2D.Float(Path2D.WIND_NON_ZERO);
            char cmd = 0;
            float x = 0, y = 0, sx = 0, sy = 0, cx2 = 0, cy2 = 0;
            boolean lastCurve = false;
            while (true) {
                skip();
                if (i >= s.length()) break;
                char c = s.charAt(i);
                if (Character.isLetter(c)) { cmd = c; i++; }
                boolean rel = Character.isLowerCase(cmd);
                switch (Character.toUpperCase(cmd)) {
                    case 'M': {
                        float nx = num(), ny = num();
                        if (rel) { nx += x; ny += y; }
                        p.moveTo(nx, ny);
                        x = sx = nx; y = sy = ny;
                        cmd = rel ? 'l' : 'L';                  // more pairs after M are lines
                        lastCurve = false;
                        break;
                    }
                    case 'L': {
                        float nx = num(), ny = num();
                        if (rel) { nx += x; ny += y; }
                        p.lineTo(nx, ny); x = nx; y = ny; lastCurve = false;
                        break;
                    }
                    case 'H': { float nx = num(); if (rel) nx += x; p.lineTo(nx, y); x = nx; lastCurve = false; break; }
                    case 'V': { float ny = num(); if (rel) ny += y; p.lineTo(x, ny); y = ny; lastCurve = false; break; }
                    case 'C': {
                        float x1 = num(), y1 = num(), x2 = num(), y2 = num(), nx = num(), ny = num();
                        if (rel) { x1 += x; y1 += y; x2 += x; y2 += y; nx += x; ny += y; }
                        p.curveTo(x1, y1, x2, y2, nx, ny);
                        cx2 = x2; cy2 = y2; x = nx; y = ny; lastCurve = true;
                        break;
                    }
                    case 'S': {
                        float x2 = num(), y2 = num(), nx = num(), ny = num();
                        if (rel) { x2 += x; y2 += y; nx += x; ny += y; }
                        float x1 = lastCurve ? 2 * x - cx2 : x, y1 = lastCurve ? 2 * y - cy2 : y;
                        p.curveTo(x1, y1, x2, y2, nx, ny);
                        cx2 = x2; cy2 = y2; x = nx; y = ny; lastCurve = true;
                        break;
                    }
                    case 'Z': {
                        p.closePath(); x = sx; y = sy; lastCurve = false;
                        break;
                    }
                    default:
                        return p;                                   // something these icons don't use
                }
            }
            return p;
        }

        private void skip() {
            while (i < s.length() && (s.charAt(i) == ' ' || s.charAt(i) == ',')) i++;
        }

        private float num() {
            skip();
            int start = i;
            if (i < s.length() && (s.charAt(i) == '-' || s.charAt(i) == '+')) i++;
            boolean dot = false;
            while (i < s.length()) {
                char c = s.charAt(i);
                if (Character.isDigit(c)) { i++; continue; }
                if (c == '.' && !dot) { dot = true; i++; continue; }
                break;
            }
            return Float.parseFloat(s.substring(start, i));
        }
    }
}
