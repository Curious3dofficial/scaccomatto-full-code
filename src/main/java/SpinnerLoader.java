import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.geom.Arc2D;
import java.io.File;
import java.util.HashMap;
import java.util.Map;

/**
 * Spinner Loader: a plain ivory full-window cover with one grey round spinner in the
 * middle. It fades in, spins for as long as it's needed, and fades back out.
 *
 * <p>Also used to restart the app (after a Storage & Data change): a fresh copy starts
 * underneath, opens straight on Settings behind the same cover, and only then does the
 * old copy close and the cover fade away -- so it reads as one short loading moment.
 */
final class SpinnerLoader extends JComponent {

    private static final Color IVORY = new Color(0xF1, 0xEC, 0xE1);
    private static final Color GREY = new Color(0x8E, 0x87, 0x7C);
    private static final int FADE_MS = 280;

    private float alpha;
    private final long born = System.nanoTime();
    private final Timer ticker;
    private Timer fader;

    private SpinnerLoader(float startAlpha) {
        this.alpha = startAlpha;
        setOpaque(false);
        // swallow the mouse so nothing underneath can be clicked while loading
        MouseAdapter block = new MouseAdapter() { };
        addMouseListener(block);
        addMouseMotionListener(block);
        addMouseWheelListener(block);
        // Only the spinner's own little square is redrawn each frame (not the whole
        // window), so it keeps a steady frame rate even on a big screen.
        ticker = AnimationTiming.createUiTimer(e -> {
            if (fader != null && fader.isRunning()) return;   // the fade is repainting everything already
            java.awt.Rectangle r = spinnerBounds();
            repaint(r.x, r.y, r.width, r.height);
        });
    }

    // ── showing and hiding ──────────────────────────────────────────────────

    /** Covers the whole window, fading in. */
    static SpinnerLoader show(JFrame frame) {
        return install(frame, 0f, null);
    }

    /** Same, but already fully covering (no fade in); {@code then} runs once it's up. */
    private static SpinnerLoader install(JFrame frame, float startAlpha, Runnable shown) {
        SpinnerLoader l = new SpinnerLoader(startAlpha);
        // It rides as the window's glass pane: that always covers the whole window,
        // from the very first frame, above everything else in it.
        l.previousGlass = frame.getGlassPane();
        l.frame = frame;
        frame.setGlassPane(l);
        l.setVisible(true);
        if (startAlpha >= 1f) {
            // nothing of the window may show before the cover does
            frame.setBackground(IVORY);
            frame.getRootPane().setBackground(IVORY);
        }
        l.ticker.start();
        if (startAlpha < 1f) l.fadeTo(1f, shown);
        else if (shown != null) SwingUtilities.invokeLater(shown);
        return l;
    }

    private java.awt.Component previousGlass;
    private JFrame frame;

    /** Fades out, then takes itself off the window. */
    void hide(Runnable after) {
        fadeTo(0f, () -> {
            ticker.stop();
            setVisible(false);
            if (frame != null && frame.getGlassPane() == this && previousGlass != null) {
                frame.setGlassPane(previousGlass);
                previousGlass.setVisible(false);
            }
            if (frame != null) frame.repaint();
            if (after != null) after.run();
        });
    }

    private void fadeTo(float target, Runnable done) {
        if (fader != null) fader.stop();
        float from = alpha;
        long start = System.nanoTime();
        fader = new Timer(15, e -> {
            float t = Math.min(1f, (System.nanoTime() - start) / 1e6f / FADE_MS);
            float eased = t * t * (3f - 2f * t);
            alpha = from + (target - from) * eased;
            repaint();
            if (t >= 1f) {
                ((Timer) e.getSource()).stop();
                if (done != null) done.run();
            }
        });
        fader.start();
    }

    // ── painting ────────────────────────────────────────────────────────────

    @Override
    protected void paintComponent(Graphics g0) {
        if (alpha <= 0f) return;
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setComposite(java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, Math.min(1f, alpha)));

        int w = getWidth(), h = getHeight();
        g.setColor(IVORY);
        g.fillRect(0, 0, w, h);

        Color ink = GREY;
        float d = diameter();
        float stroke = d * 0.10f;
        float x = (w - d) / 2f, y = (h - d) / 2f;
        g.setStroke(new BasicStroke(stroke, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

        // faint full ring underneath
        g.setColor(new Color(ink.getRed(), ink.getGreen(), ink.getBlue(), 45));
        g.draw(new Arc2D.Float(x, y, d, d, 0, 360, Arc2D.OPEN));

        // The moving arc. The whole thing turns at a steady speed; on top of that its
        // head runs ahead (arc grows) and then its tail catches up (arc shrinks), each
        // with a soft ease. Where one round ends the next begins at exactly the same
        // spot, so there's never a jump.
        double secs = (System.nanoTime() - born) / 1e9;
        final double ROUND = 1.5;          // seconds for one grow + shrink
        final double REACH = 270.0;        // how far the head runs ahead each round
        final double MIN = 18.0;           // shortest the arc ever gets
        long k = (long) Math.floor(secs / ROUND);
        double t = secs / ROUND - k;
        double head = REACH * ease(Math.min(1.0, t / 0.5));
        double tail = REACH * ease(Math.max(0.0, (t - 0.5) / 0.5));
        double turn = secs * 140.0 + k * REACH;          // steady spin + what earlier rounds advanced
        double from = turn + tail;
        double sweep = head - tail + MIN;
        g.setColor(ink);
        // Java angles run anticlockwise; negate to turn clockwise
        g.draw(new Arc2D.Float(x, y, d, d, (float) -(from % 360.0), (float) -sweep, Arc2D.OPEN));
        g.dispose();
    }

    private float diameter() {
        return Math.max(40f, Math.min(84f, Math.min(getWidth(), getHeight()) * 0.06f));
    }

    private java.awt.Rectangle spinnerBounds() {
        int d = Math.round(diameter() * 1.3f) + 4;
        return new java.awt.Rectangle((getWidth() - d) / 2, (getHeight() - d) / 2, d, d);
    }

    /** Smooth start, smooth stop. */
    private static double ease(double t) {
        return t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2;
    }

    // ── restarting ──────────────────────────────────────────────────────────

    /**
     * Starts the app again so a change to its files or settings is picked up everywhere:
     * the window is covered (or stays covered, if it already is), a fresh copy starts behind
     * the cover and opens on Settings > {@code section}, and then this one closes.
     * {@code onFail} runs (after the cover fades away) if the new copy couldn't start.
     */
    static void restart(JFrame frame, String section, Runnable onFail) {
        SpinnerLoader l = frame.getGlassPane() instanceof SpinnerLoader && frame.getGlassPane().isVisible()
                ? (SpinnerLoader) frame.getGlassPane() : install(frame, 0f, null);
        Runnable go = () -> {
            File handoff;
            Process child;
            try {
                handoff = File.createTempFile("scaccomatto-restart", ".ready");
                handoff.delete();
                Map<String, String> env = new HashMap<>();
                env.put(ENV_RESUME, "settings:" + section);
                env.put(ENV_HANDOFF, handoff.getAbsolutePath());
                child = startNewCopy(env);
            } catch (Exception e) {
                child = null;
                handoff = null;
            }
            if (child == null) {
                l.hide(onFail);
                return;
            }
            final File ready = handoff;
            final Process p = child;
            Thread waiter = new Thread(() -> {
                long deadline = System.currentTimeMillis() + 30_000;
                while (System.currentTimeMillis() < deadline) {
                    if (ready.exists()) break;
                    if (!p.isAlive()) {
                        SwingUtilities.invokeLater(() -> l.hide(onFail));
                        return;
                    }
                    try { Thread.sleep(50); } catch (InterruptedException ignored) { return; }
                }
                ready.delete();
                System.exit(0);
            }, "app-restart");
            waiter.setDaemon(true);
            waiter.start();
        };
        if (l.alpha >= 1f) go.run(); else l.fadeTo(1f, go);
    }

    /** The Settings section a restart asked to come back to ("storage"...), or null. */
    static String resumeSection() {
        String r = System.getenv(ENV_RESUME);
        if (r == null) return null;
        String[] parts = r.split(":");
        return parts.length >= 2 ? parts[1] : null;
    }

    private static final String ENV_RESUME = "SCACCOMATTO_RESUME";
    private static final String ENV_HANDOFF = "SCACCOMATTO_HANDOFF";

    /**
     * Called while the main window is being built. If this copy of the app was started
     * by {@link #restart}, it starts fully covered, opens {@code openSettings} behind the
     * cover, tells the old copy it can close, and then fades the cover away.
     */
    static void resumeAfterRestart(JFrame frame, Runnable openSettings) {
        String resume = System.getenv(ENV_RESUME);
        if (resume == null || !resume.startsWith("settings")) return;
        String handoff = System.getenv(ENV_HANDOFF);
        SpinnerLoader l = install(frame, 1f, null);
        Runnable go = () -> SwingUtilities.invokeLater(() -> {
            if (openSettings != null) openSettings.run();
            // give Settings a moment to draw under the cover, then hand over
            Timer settle = new Timer(350, e -> {
                if (handoff != null) {
                    try { new File(handoff).createNewFile(); } catch (Exception ignored) { }
                }
                Timer out = new Timer(400, e2 -> l.hide(null));
                out.setRepeats(false);
                out.start();
            });
            settle.setRepeats(false);
            settle.start();
        });
        if (frame.isShowing()) {
            go.run();
        } else {
            frame.addWindowListener(new WindowAdapter() {
                @Override public void windowOpened(WindowEvent e) {
                    frame.removeWindowListener(this);
                    go.run();
                }
            });
        }
    }

    /**
     * Starts a fresh copy of the app (same way this one was started) with these extra
     * environment values, and returns it -- or null if it can't work out how it was
     * started. This copy keeps running; the caller decides when to close it.
     */
    static Process startNewCopy(java.util.Map<String, String> env) {
        try {
            java.util.List<String> cmd = new java.util.ArrayList<>();
            String exe = ProcessHandle.current().info().command().orElse("");
            String name = new java.io.File(exe).getName().toLowerCase();
            boolean plainJava = name.equals("java") || name.equals("java.exe") || name.equals("javaw.exe") || exe.isEmpty();
            if (plainJava) {
                String main = System.getProperty("sun.java.command", "").trim();
                if (main.isEmpty()) return null;
                String bin = System.getProperty("java.home") + java.io.File.separator + "bin" + java.io.File.separator;
                boolean win = System.getProperty("os.name", "").toLowerCase().contains("win");
                cmd.add(bin + (win ? "javaw.exe" : "java"));
                try {
                    String toolOptions = System.getenv("JAVA_TOOL_OPTIONS");
                    for (String a : java.lang.management.ManagementFactory.getRuntimeMXBean().getInputArguments()) {
                        if (toolOptions != null && toolOptions.contains(a)) continue;   // the JVM adds these itself
                        cmd.add(a);
                    }
                } catch (Throwable ignored) {
                }
                cmd.add("-cp");
                cmd.add(System.getProperty("java.class.path", "."));
                String[] parts = main.split(" ");
                if (parts[0].toLowerCase().endsWith(".jar")) cmd.add("-jar");
                java.util.Collections.addAll(cmd, parts);
            } else {
                // a packaged launcher (Scaccomatto.exe / .app): it knows how to start itself
                cmd.add(exe);
                ProcessHandle.current().info().arguments().ifPresent(a -> java.util.Collections.addAll(cmd, a));
            }
            ProcessBuilder pb = new ProcessBuilder(cmd).inheritIO();
            if (env != null) pb.environment().putAll(env);
            return pb.start();
        } catch (Throwable e) {
            return null;
        }
    }
}
