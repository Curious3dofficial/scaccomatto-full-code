import javax.imageio.ImageIO;
import javax.swing.JComponent;
import javax.swing.JRootPane;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsEnvironment;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.InputStream;

/**
 * The picture behind the menus.
 *
 * <p>It fades in on the title screen together with the buttons. Pressing Play blurs it,
 * and the blur finishes exactly as the "Board Room" title drops into place (a click that
 * hurries that entrance hurries the blur too). Play a Friend, Play a Bot and Online show
 * it blurred; Spectate has none. Back from the Board Room makes it sharp again.
 *
 * <p>The picture is packed in the game: {@code assets/background_light.png}. If it's
 * missing, the menus just show their plain colours.
 *
 * <p>There can also be a panorama ({@code assets/background_light_pano.png}): one wide
 * picture whose right edge runs straight on into its left edge. Then the picture very slowly
 * turns, round and round, like a 360-degree view. The turning only runs while a menu that
 * shows the picture is on screen. Without a panorama the still picture shows.
 */
final class MenuBackdrop {
    private MenuBackdrop() { }

    private static final String LIGHT = "/assets/background_light.png";
    private static final String LIGHT_PANO = "/assets/background_light_pano.png";

    /** How far each blur step shrinks the picture: sharp, then softer and softer. */
    private static final int[] LEVEL_SHRINK = {1, 6, 12, 24};

    /** Nominal time from pressing Play to the Board Room title landing (fade 480 + pause 1000 + drop 1850). */
    private static final int PLAY_TO_LANDED_MS = 480 + 1000 + 1850;
    /** The part of that before the title starts dropping. */
    private static final int PLAY_TO_DROP_MS = 480 + 1000;

    // sharp ... most blurred, all the same size, made when first needed
    private static volatile BufferedImage[] levels;
    /** Whether the picture is a panorama (it turns) or a still picture. */
    private static volatile boolean pano;
    private static volatile boolean tried;
    private static volatile boolean loading;

    private static JRootPane root;
    private static float appear;            // 0..1: the fade-in on the title screen
    private static boolean appeared;        // the title screen has faded it in once
    private static float blur;              // 0 = sharp .. 1 = fully blurred
    private static Timer blurTimer;

    // the Play -> Board Room blur: a first stretch on its own, then in step with the title's drop
    private static boolean rampPending;
    private static float rampFrom;

    // ── wiring ─────────────────────────────────────────────────────────────

    // ── the slow turn ──────────────────────────────────────────────────────

    /** How fast it turns, in pixels a second on a 1080-pixel-tall screen (one full turn: a few minutes). */
    private static final double DRIFT_PER_SEC = 20.0;
    private static final long DRIFT_START = System.nanoTime();
    /** The menus that showed the picture lately: they're repainted while it drifts. */
    private static final java.util.Map<JComponent, Boolean> SHOWN =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    private static Timer drift;

    /** How far along the strip it has drifted, for a strip {@code stripW} wide on a screen {@code h} tall. */
    private static int driftOffset(int stripW, int h) {
        double px = (clock() - DRIFT_START) / 1e9 * DRIFT_PER_SEC * (h / 1080.0);
        return (int) Math.floor(px % stripW);
    }

    // ── stopped while a panel's blur covers it ───────────────────────────
    // (nobody sees it turn under the blur, and redrawing it would redraw the blur and the
    // panel on top too; its clock stops as well, so it carries on from the same spot after)
    private static int holds;
    private static long heldAt, pausedNanos;

    /** A panel's blur now covers the screen (true) / is gone again (false). */
    static void hold(boolean on) {
        if (on) {
            if (holds++ == 0) heldAt = System.nanoTime();
        } else if (holds > 0 && --holds == 0) {
            pausedNanos += System.nanoTime() - heldAt;
        }
    }

    private static long clock() { return (holds > 0 ? heldAt : System.nanoTime()) - pausedNanos; }

    /** About 60 times a second: repaint whichever menu is showing the picture (nothing during a game). */
    private static void startDrift() {
        if (drift != null) return;
        final int[] tick = {0};
        drift = new Timer(16, e -> {
            if (holds > 0) return;                  // under a panel's blur: nothing to redraw
            tick[0]++;
            java.util.List<java.util.Map.Entry<JComponent, Boolean>> cs;
            synchronized (SHOWN) { cs = new java.util.ArrayList<>(SHOWN.entrySet()); }
            for (java.util.Map.Entry<JComponent, Boolean> en : cs) {
                JComponent c = en.getKey();
                if (c == null) continue;
                if (!c.isShowing()) { SHOWN.remove(c); continue; }
                // behind the blur the slow drift can't be told from 20 frames a second, and a
                // busy screen (the bot list...) then isn't redrawn whole 60 times a second
                boolean blurred = Boolean.TRUE.equals(en.getValue());
                if (!blurred || tick[0] % 3 == 0) c.repaint();
            }
        });
        drift.setCoalesce(true);
        drift.start();
    }

    /** The app window: what to repaint while the picture changes. Loads the picture. */
    static void attach(JRootPane rootPane) {
        root = rootPane;
        refresh();
        refreshStill();         // ready for Settings and Achievements
        startDrift();
    }

    /** Makes the blur steps, if they aren't made yet (in the background). */
    static void refresh() {
        if (loading || tried) return;
        loading = true;
        Thread t = new Thread(() -> {
            BufferedImage[] made = null;
            boolean isPano = false;
            try {
                BufferedImage src = read(LIGHT_PANO);
                if (src != null) {
                    isPano = true;
                } else {
                    src = read(LIGHT);
                }
                if (src != null) made = build(src, targetSize(), isPano);
            } catch (Throwable ignored) {
                // a missing or broken picture just means the plain background
                isPano = false;
            } finally {
                levels = made;
                pano = isPano;
                tried = true;
                loading = false;
                SwingUtilities.invokeLater(MenuBackdrop::repaintAll);
            }
        }, "menu-backdrop");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY + 1);
        t.start();
    }

    // ── the still picture, for full-screen pages (Settings, Achievements) ─────

    /** The still picture, softly blurred, made when first needed. Never turns. */
    private static volatile BufferedImage still;
    private static volatile boolean stillTried, stillLoading;

    private static void refreshStill() {
        if (stillLoading || stillTried) return;
        stillLoading = true;
        Thread t = new Thread(() -> {
            BufferedImage made = null;
            try {
                BufferedImage src = read(LIGHT);
                if (src != null) {
                    Dimension size = targetSize();
                    BufferedImage base = cover(src, Math.max(1, size.width), Math.max(1, size.height));
                    made = toScreenFormat(blurred(base, LEVEL_SHRINK[LEVEL_SHRINK.length - 1]));
                }
            } catch (Throwable ignored) {
                // no picture: the page keeps its plain colours
            } finally {
                still = made;
                stillTried = true;
                stillLoading = false;
                SwingUtilities.invokeLater(MenuBackdrop::repaintAll);
            }
        }, "menu-backdrop-still");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY + 1);
        t.start();
    }

    /** Draws the still picture (blurred, not turning) behind a full-screen page like Settings. */
    static void paintStill(JComponent c, Graphics g) {
        BufferedImage img = still;
        if (img == null) {
            if (!stillTried) refreshStill();
            return;
        }
        if (c.getWidth() <= 0) return;
        JRootPane r = root != null ? root : SwingUtilities.getRootPane(c);
        int x = 0, y = 0, w = c.getWidth(), h = c.getHeight();
        if (r != null && r.getWidth() > 0 && SwingUtilities.isDescendingFrom(c, r)) {
            Point p = SwingUtilities.convertPoint(c, 0, 0, r);
            x = -p.x;
            y = -p.y;
            w = r.getWidth();
            h = r.getHeight();
        }
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            if (img.getWidth() == w && img.getHeight() == h) g2.drawImage(img, x, y, null);
            else g2.drawImage(img, x, y, w, h, null);
        } finally {
            g2.dispose();
        }
    }

    private static BufferedImage read(String path) {
        try (InputStream in = MenuBackdrop.class.getResourceAsStream(path)) {
            return in == null ? null : ImageIO.read(in);
        } catch (Exception e) {
            return null;
        }
    }

    private static Dimension targetSize() {
        JRootPane r = root;
        if (r != null && r.getWidth() > 0 && r.getHeight() > 0) return r.getSize();
        try {
            Rectangle b = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice()
                    .getDefaultConfiguration().getBounds();
            return new Dimension(Math.max(1, b.width), Math.max(1, b.height));
        } catch (Throwable e) {
            return new Dimension(1920, 1080);
        }
    }

    // ── the title screen's fade-in ─────────────────────────────────────────

    /** The title screen's buttons are fading in for the first time: the picture comes with them. */
    static void introFade(float alpha) {
        if (appeared) return;
        appear = Math.max(0f, Math.min(1f, alpha));
        if (appear >= 1f) appeared = true;
    }

    /** The title screen is up (again): the picture is there and sharp, unless Play is blurring it. */
    static void titleShown() {
        refresh();
        if (rampPending || (blurTimer != null && blurTimer.isRunning())) return;
        blur = 0f;
    }

    // ── Play -> Board Room ─────────────────────────────────────────────────

    /** Play was pressed: start blurring. {@link #boardRoomDrop} finishes it in step with the title. */
    static void playPressed() {
        stopBlurTimer();
        rampPending = true;
        rampFrom = blur;
        final float start = blur;
        final long t0 = System.nanoTime();
        blurTimer = new Timer(8, null);
        blurTimer.setCoalesce(true);
        blurTimer.addActionListener(e -> {
            float ms = (System.nanoTime() - t0) / 1_000_000f;
            float u = Math.min(PLAY_TO_DROP_MS, ms) / PLAY_TO_LANDED_MS;    // stops where the drop takes over
            blur = start + (1f - start) * SmoothFade.inOut(u);
            rampFrom = blur;
            repaintAll();
            if (ms >= PLAY_TO_DROP_MS) ((Timer) e.getSource()).stop();
        });
        blurTimer.start();
    }

    /**
     * The Board Room title is dropping in, {@code t} of the way (0..1). While the Play blur
     * is going, the rest of it is spread over the drop, so it's done the moment the title
     * lands. Returns true if the whole screen needs repainting (the blur changed).
     */
    static boolean boardRoomDrop(double t) {
        if (!rampPending) return false;
        stopBlurTimer();
        double base = PLAY_TO_DROP_MS / (double) PLAY_TO_LANDED_MS;
        double u = base + (1.0 - base) * Math.max(0.0, Math.min(1.0, t));
        // in step with the timed stretch before (the same curve), however far that got
        float fromCurve = SmoothFade.inOut(base);
        float curve = SmoothFade.inOut(u);
        float k = fromCurve >= 1f ? 1f : (curve - fromCurve) / (1f - fromCurve);
        blur = rampFrom + (1f - rampFrom) * k;
        if (t >= 1.0) {
            blur = 1f;
            rampPending = false;
        }
        return true;
    }

    /** The Board Room is up without coming from Play (back from a game or a picker): blurred. */
    static void boardRoomShown() {
        refresh();
        if (rampPending) return;
        stopBlurTimer();
        blur = 1f;
    }

    /** Back from the Board Room to the title: sharpen again over {@code ms}. */
    static void backToTitle(int ms) {
        stopBlurTimer();
        rampPending = false;
        final float start = blur;
        final long t0 = System.nanoTime();
        blurTimer = new Timer(8, null);
        blurTimer.setCoalesce(true);
        blurTimer.addActionListener(e -> {
            float u = Math.min(1f, (System.nanoTime() - t0) / 1_000_000f / Math.max(1, ms));
            blur = start * (1f - SmoothFade.inOut(u));
            repaintAll();
            if (u >= 1f) ((Timer) e.getSource()).stop();
        });
        blurTimer.start();
    }

    private static void stopBlurTimer() {
        if (blurTimer != null) blurTimer.stop();
        blurTimer = null;
    }

    private static void repaintAll() {
        if (root != null) root.repaint();
    }

    // ── painting ───────────────────────────────────────────────────────────

    /** Draws the picture behind {@code c} (lined up with the window), at the current blur. */
    static void paint(JComponent c, Graphics g) {
        paint(c, g, blur);
    }

    /** Draws it at a given blur (0 sharp .. 1 fully blurred), lined up with the window. */
    static void paintAt(JComponent c, Graphics g, float amount) {
        paint(c, g, amount);
    }

    /** Draws it fully blurred (Play a Friend, Play a Bot, Online). */
    static void paintBlurred(JComponent c, Graphics g) {
        paint(c, g, 1f);
    }

    // ── "everything but the picture" (for a popup's live blur) ──────────────
    // While masking, the picture isn't drawn: where it would be, the drawing is cleared to
    // see-through instead, so a snapshot then holds only the menu's own buttons and text.
    private static volatile boolean masking;
    private static int maskHits;

    static void beginMask() { masking = true; maskHits = 0; }

    /** How many times the picture would have been drawn (0: there's no picture behind). */
    static int endMask() { masking = false; return maskHits; }

    private static void paint(JComponent c, Graphics g, float amount) {
        BufferedImage[] lv = levels;
        if (lv == null && !tried) refresh();
        float a = appeared ? 1f : appear;
        if (masking) {
            if (lv != null && a > 0.5f && c.getWidth() > 0) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setComposite(AlphaComposite.Clear);
                g2.fillRect(0, 0, c.getWidth(), c.getHeight());
                g2.dispose();
                maskHits++;
            }
            return;
        }
        if (lv == null || a <= 0f || c.getWidth() <= 0) return;
        JRootPane r = root != null ? root : SwingUtilities.getRootPane(c);
        int x = 0, y = 0, w = c.getWidth(), h = c.getHeight();
        if (r != null && r.getWidth() > 0 && SwingUtilities.isDescendingFrom(c, r)) {
            Point p = SwingUtilities.convertPoint(c, 0, 0, r);
            x = -p.x;
            y = -p.y;
            w = r.getWidth();
            h = r.getHeight();
        }
        int stripW, off;
        if (pano) {
            SHOWN.put(c, amount >= 0.98f);    // keeps turning while this menu shows (value: blurred)
            // the strip at this window's height (it was made at the screen's height, so normally 1:1)
            stripW = Math.max(1, (int) Math.round(lv[0].getWidth() * (h / (double) lv[0].getHeight())));
            off = driftOffset(stripW, h);
        } else {
            stripW = w;                       // a still picture, the size of the window
            off = 0;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            float f = Math.max(0f, Math.min(1f, amount)) * (lv.length - 1);
            int i = Math.min(lv.length - 1, (int) Math.floor(f));
            float frac = f - i;
            draw(g2, lv[i], x - off, y, stripW, h, w, a);
            if (frac > 0.002f && i + 1 < lv.length) draw(g2, lv[i + 1], x - off, y, stripW, h, w, a * frac);
        } finally {
            g2.dispose();
        }
    }

    /**
     * Draws the strip starting at {@code x}, and its next turn right after it: the strip is
     * at least two windows wide and has drifted less than one strip, so that covers the window.
     */
    private static void draw(Graphics2D g, BufferedImage img, int x, int y, int stripW, int h, int winW, float alpha) {
        Composite old = g.getComposite();
        if (alpha < 1f) g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
        for (int k = 0; k < 2; k++) {
            int sx = x + k * stripW;
            if (img.getWidth() == stripW && img.getHeight() == h) g.drawImage(img, sx, y, null);
            else g.drawImage(img, sx, y, stripW, h, null);
        }
        g.setComposite(old);
    }

    // ── making the blur steps ──────────────────────────────────────────────

    private static BufferedImage[] build(BufferedImage src, Dimension size, boolean pano) {
        int w = Math.max(1, size.width), h = Math.max(1, size.height);
        BufferedImage[] out = new BufferedImage[LEVEL_SHRINK.length];
        if (!pano) {
            BufferedImage base = cover(src, w, h);
            out[0] = toScreenFormat(base);
            for (int i = 1; i < LEVEL_SHRINK.length; i++) out[i] = toScreenFormat(blurred(base, LEVEL_SHRINK[i]));
            return out;
        }
        // a panorama: its full width at the screen's height (never narrower than the screen)
        int pw = Math.max(w, (int) Math.round(src.getWidth() * (h / (double) src.getHeight())));
        BufferedImage base = scale(src, pw, h);
        out[0] = toScreenFormat(base);
        for (int i = 1; i < LEVEL_SHRINK.length; i++) out[i] = toScreenFormat(blurredAround(base, LEVEL_SHRINK[i]));
        return out;
    }

    /**
     * The blur for a panorama: the far edges are blurred as the neighbours they are (the
     * strip is padded with its own other end first), so the blurred strip still joins up.
     */
    private static BufferedImage blurredAround(BufferedImage base, int shrink) {
        int w = base.getWidth(), h = base.getHeight();
        int pad = Math.min(w, shrink * 16);
        BufferedImage wide = new BufferedImage(w + 2 * pad, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = wide.createGraphics();
        g.drawImage(base, pad, 0, null);
        g.drawImage(base, pad - w, 0, null);           // its right end, before the start
        g.drawImage(base, pad + w, 0, null);           // its left end, after the end
        g.dispose();
        BufferedImage b = blurred(wide, shrink);
        return b.getSubimage(pad, 0, w, h);
    }

    /** The picture scaled to fill w x h, cropped in the middle (like a desktop wallpaper). */
    private static BufferedImage cover(BufferedImage src, int w, int h) {
        double s = Math.max(w / (double) src.getWidth(), h / (double) src.getHeight());
        int sw = (int) Math.ceil(src.getWidth() * s), sh = (int) Math.ceil(src.getHeight() * s);
        BufferedImage img = src;
        // halve in steps first so a big picture shrinks smoothly
        while (img.getWidth() / 2 >= sw && img.getHeight() / 2 >= sh) img = scale(img, img.getWidth() / 2, img.getHeight() / 2);
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setColor(new Color(0xF8, 0xF6, 0xF1));
        g.fillRect(0, 0, w, h);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(img, (w - sw) / 2, (h - sh) / 2, sw, sh, null);
        g.dispose();
        return out;
    }

    /** Shrink (in halves), soften, then grow back (in doubles): a smooth, even blur. */
    private static BufferedImage blurred(BufferedImage base, int shrink) {
        int w = base.getWidth(), h = base.getHeight();
        int tw = Math.max(2, w / shrink), th = Math.max(2, h / shrink);
        BufferedImage img = base;
        while (img.getWidth() / 2 >= tw && img.getHeight() / 2 >= th) img = scale(img, img.getWidth() / 2, img.getHeight() / 2);
        img = scale(img, tw, th);
        img = gaussian(img);
        while (img.getWidth() * 2 <= w && img.getHeight() * 2 <= h) img = scale(img, img.getWidth() * 2, img.getHeight() * 2);
        return scale(img, w, h);
    }

    private static BufferedImage scale(BufferedImage img, int w, int h) {
        BufferedImage out = new BufferedImage(Math.max(1, w), Math.max(1, h), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(img, 0, 0, out.getWidth(), out.getHeight(), null);
        g.dispose();
        return out;
    }

    /** A small soft blur (edges held at their own colour). */
    private static BufferedImage gaussian(BufferedImage img) {
        int w = img.getWidth(), h = img.getHeight();
        int[] px = img.getRGB(0, 0, w, h, null, 0, w);
        float[] k = {1f, 4f, 6f, 4f, 1f};
        int[] tmp = new int[px.length];
        pass(px, tmp, w, h, k, true);
        pass(tmp, px, w, h, k, false);
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        out.setRGB(0, 0, w, h, px, 0, w);
        return out;
    }

    private static void pass(int[] in, int[] out, int w, int h, float[] k, boolean horizontal) {
        int r = k.length / 2;
        float sum = 0f;
        for (float v : k) sum += v;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                float rr = 0, gg = 0, bb = 0;
                for (int i = -r; i <= r; i++) {
                    int sx = horizontal ? Math.max(0, Math.min(w - 1, x + i)) : x;
                    int sy = horizontal ? y : Math.max(0, Math.min(h - 1, y + i));
                    int p = in[sy * w + sx];
                    float kv = k[i + r];
                    rr += ((p >> 16) & 255) * kv;
                    gg += ((p >> 8) & 255) * kv;
                    bb += (p & 255) * kv;
                }
                out[y * w + x] = 0xFF000000 | (Math.round(rr / sum) << 16) | (Math.round(gg / sum) << 8) | Math.round(bb / sum);
            }
        }
    }

    /** In the screen's own pixel format, so drawing it every frame is quick. */
    private static BufferedImage toScreenFormat(BufferedImage img) {
        try {
            GraphicsConfiguration gc = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice()
                    .getDefaultConfiguration();
            BufferedImage out = gc.createCompatibleImage(img.getWidth(), img.getHeight());
            Graphics2D g = out.createGraphics();
            g.drawImage(img, 0, 0, null);
            g.dispose();
            return out;
        } catch (Throwable e) {
            return img;
        }
    }
}
