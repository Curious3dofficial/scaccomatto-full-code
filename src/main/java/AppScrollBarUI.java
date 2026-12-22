import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JScrollBar;
import javax.swing.UIManager;
import javax.swing.plaf.ComponentUI;
import javax.swing.plaf.basic.BasicScrollBarUI;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;

/**
 * The app's scroll bar for every scroll area that doesn't draw its own: no arrows, no track,
 * just a slim rounded thumb -- dark over a light screen, light over a dark one. It covers the
 * ones that only show up later (a list that grows long, a note that's typed long) and Swing's
 * own windows (the file picker) too.
 */
public final class AppScrollBarUI extends BasicScrollBarUI {
    private static final int THICK = 10;

    /** Every scroll bar from here on gets this look unless it's given another. */
    static void install() {
        UIManager.put("ScrollBarUI", AppScrollBarUI.class.getName());
        UIManager.put("ScrollBar.width", THICK);
    }

    public static ComponentUI createUI(JComponent c) {
        return new AppScrollBarUI();
    }

    @Override public void installUI(JComponent c) {
        super.installUI(c);
        c.setOpaque(false);
    }

    @Override protected void configureScrollBarColors() { }

    private static JButton none() {
        JButton b = new JButton();
        Dimension z = new Dimension(0, 0);
        b.setPreferredSize(z);
        b.setMinimumSize(z);
        b.setMaximumSize(z);
        b.setFocusable(false);
        return b;
    }

    @Override protected JButton createDecreaseButton(int o) { return none(); }
    @Override protected JButton createIncreaseButton(int o) { return none(); }

    @Override public Dimension getPreferredSize(JComponent c) {
        boolean vertical = ((JScrollBar) c).getOrientation() == JScrollBar.VERTICAL;
        return vertical ? new Dimension(THICK, 48) : new Dimension(48, THICK);
    }

    @Override protected void paintTrack(Graphics g, JComponent c, Rectangle r) { }

    @Override protected void paintThumb(Graphics g0, JComponent c, Rectangle r) {
        if (r.isEmpty() || !c.isEnabled()) return;
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        boolean dark = behindIsDark(c);
        int a = isDragging ? 120 : isThumbRollover() ? 95 : 70;
        g.setColor(dark ? new Color(255, 255, 255, a) : new Color(31, 26, 20, a));
        boolean vertical = ((JScrollBar) c).getOrientation() == JScrollBar.VERTICAL;
        float w = 5f;
        RoundRectangle2D.Float thumb = vertical
                ? new RoundRectangle2D.Float(r.x + (r.width - w) / 2f, r.y + 2, w, Math.max(w, r.height - 4), w, w)
                : new RoundRectangle2D.Float(r.x + 2, r.y + (r.height - w) / 2f, Math.max(w, r.width - 4), w, w, w);
        g.fill(thumb);
        g.dispose();
    }

    /** Whether the screen behind the bar is dark (the first solid thing under it). */
    private static boolean behindIsDark(Component c) {
        // (what's really behind the bar: the scroll area itself if it's solid, else further up)
        for (Component p = c.getParent(); p != null; p = p.getParent()) {
            if (p.isOpaque() && p.getBackground() != null) {
                Color b = p.getBackground();
                return 0.299 * b.getRed() + 0.587 * b.getGreen() + 0.114 * b.getBlue() < 128;
            }
        }
        return false;
    }
}
