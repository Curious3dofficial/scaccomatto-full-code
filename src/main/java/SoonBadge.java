import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;

/**
 * The one "SOON" tag used everywhere something isn't built yet: a gold pill with white
 * capitals and a ring in the colour of whatever it sits on, so it looks cut into its
 * corner.
 */
final class SoonBadge {
    private SoonBadge() { }

    static final Color GOLD = new Color(214, 160, 52);
    static final String TEXT = "SOON";
    /** The same tag on what's in the full version of Scaccomatto. */
    static final String PAID = "PAID";

    /** Width of a tag of this height. */
    static float width(Graphics2D g, float h) {
        return width(g, h, TEXT);
    }

    static float width(Graphics2D g, float h, String text) {
        FontMetrics fm = g.getFontMetrics(font(h));
        return fm.stringWidth(text) + h * 0.9f;
    }

    private static Font font(float h) {
        return MainMenu.variantDisplayFont(Math.max(9f, h * 0.55f));
    }

    /**
     * Draws the tag centred on (cx, cy).
     * @param ring the colour behind the tag (its outline), or null for none
     */
    static void paintCentred(Graphics2D g0, float cx, float cy, float h, Color ring) {
        paintCentred(g0, cx, cy, h, ring, TEXT);
    }

    /** As above, with other words on it (PAID). */
    static void paintCentred(Graphics2D g0, float cx, float cy, float h, Color ring, String text) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        Font f = font(h);
        g.setFont(f);
        FontMetrics fm = g.getFontMetrics();
        float w = fm.stringWidth(text) + h * 0.9f;
        RoundRectangle2D.Float pill = new RoundRectangle2D.Float(cx - w / 2f, cy - h / 2f, w, h, h, h);
        g.setColor(GOLD);
        g.fill(pill);
        if (ring != null) {
            g.setStroke(new BasicStroke(Math.max(1.5f, h * 0.09f)));
            g.setColor(ring);
            g.draw(pill);
        }
        g.setColor(Color.WHITE);
        g.drawString(text, cx - fm.stringWidth(text) / 2f, cy + (fm.getAscent() - fm.getDescent()) / 2f);
        g.dispose();
    }

    /** Draws the tag with its left edge at x, centred on cy (for a tag after a line of text); returns its width. */
    static int paintAfter(Graphics2D g, float x, float cy, float h, Color ring) {
        return paintAfter(g, x, cy, h, ring, TEXT);
    }

    static int paintAfter(Graphics2D g, float x, float cy, float h, Color ring, String text) {
        float w = width(g, h, text);
        paintCentred(g, x + w / 2f, cy, h, ring, text);
        return Math.round(w);
    }
}
