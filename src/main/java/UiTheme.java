import java.awt.Color;

/**
 * Colour helpers for the menu side of the app (the cream screens: title, mode select,
 * bots, variants, online, settings, achievements, account, loading).
 */
final class UiTheme {
    private UiTheme() { }

    /**
     * A borderless pop-up whose content is a rounded card: cut the window itself to the
     * card's rounded shape so its square corners don't show behind it. Does nothing for
     * a card that isn't the whole content of a pop-up window.
     */
    static void roundWindowOf(javax.swing.JComponent card, float arc) {
        Runnable apply = () -> {
            java.awt.Window w = javax.swing.SwingUtilities.getWindowAncestor(card);
            if (!(w instanceof javax.swing.RootPaneContainer)) return;
            if (((javax.swing.RootPaneContainer) w).getContentPane() != card) return;
            boolean undecorated = (w instanceof java.awt.Dialog && ((java.awt.Dialog) w).isUndecorated())
                    || (w instanceof java.awt.Frame && ((java.awt.Frame) w).isUndecorated())
                    || w instanceof javax.swing.JWindow;
            if (!undecorated || w.getWidth() <= 0) return;
            try {
                w.setShape(new java.awt.geom.RoundRectangle2D.Float(0, 0, w.getWidth(), w.getHeight(), arc, arc));
            } catch (Exception ignored) {
            }
        };
        card.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent e) { apply.run(); }
            @Override public void componentShown(java.awt.event.ComponentEvent e) { apply.run(); }
        });
        card.addHierarchyListener(e -> apply.run());
    }

    static Color c(int r, int g, int b) { return new Color(r, g, b); }
    static Color c(int r, int g, int b, int a) { return new Color(r, g, b, a); }
    static Color c(int rgb) { return new Color(rgb); }
    static Color c(int rgba, boolean hasAlpha) { return new Color(rgba, hasAlpha); }
    static Color c(float r, float g, float b) { return new Color(r, g, b); }
    static Color c(float r, float g, float b, float a) { return new Color(r, g, b, a); }
    static Color c(Color col) { return col; }

    static Color raw(int r, int g, int b) { return new Color(r, g, b); }
    static Color raw(int r, int g, int b, int a) { return new Color(r, g, b, a); }
}
