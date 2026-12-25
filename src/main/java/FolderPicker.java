import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Picking a folder inside the game, in a panel like the others (Java's own folder window
 * opened outside the game, grey and unthemed). Click a folder to go into it, "Up" to go
 * back out; "Use this folder" picks the one you're in.
 */
final class FolderPicker {
    private FolderPicker() { }

    /** Shows the picker over {@code owner} starting in {@code start}; the folder picked, or null. */
    static File pick(Window owner, File start, String title, String sub) {
        BigPopup.InDialog d = PopKit.dialog(owner, title);
        File[] at = { startAt(start) };
        File[] chosen = { null };

        JLabel where = new JLabel();
        where.setFont(PopKit.ui(13, 600));
        where.setForeground(PopKit.L_SUB);

        JPanel list = new JPanel();
        list.setOpaque(false);
        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        JScrollPane scroll = PopKit.scroller(list, PopKit.u(330));
        scroll.setPreferredSize(new Dimension(PopKit.u(560), PopKit.u(330)));

        Runnable[] show = new Runnable[1];
        show[0] = () -> {
            list.removeAll();
            File here = at[0];
            where.setText(here == null ? "This computer" : NameRules.plain(tail(here.getAbsolutePath(), 64)));
            if (here != null) {
                File up = here.getParentFile();
                list.add(new Row("Up one folder", true, () -> { at[0] = up; show[0].run(); }));
            }
            for (File f : foldersIn(here)) {
                String name = here == null ? f.getPath() : f.getName();
                list.add(new Row(name, false, () -> { at[0] = f; show[0].run(); }));
            }
            if (list.getComponentCount() == (here == null ? 0 : 1)) list.add(new Empty());
            list.add(Box.createVerticalGlue());
            list.revalidate();
            list.repaint();
            SwingUtilities.invokeLater(() -> scroll.getVerticalScrollBar().setValue(0));
        };
        show[0].run();

        JPanel body = new JPanel(new BorderLayout(0, PopKit.u(10)));
        body.setOpaque(false);
        body.add(where, BorderLayout.NORTH);
        body.add(scroll, BorderLayout.CENTER);

        ResultCard.Btn use = PopKit.gold("Use this folder", () -> {
            if (at[0] == null) return;            // pick a drive first
            chosen[0] = at[0];
            d.dispose();
        });
        PopKit.Frame frame = new PopKit.Frame(PopKit.u(640), PopKit.Glyph.LIST, null, title, sub, body,
                PopKit.row(PopKit.soft("Cancel", d::dispose), use), d::dispose).light();
        PopKit.show(d, frame, owner);
        return chosen[0];
    }

    /** A long path shown by its end (the folder you're in), not its start. */
    private static String tail(String path, int max) {
        return path.length() <= max ? path : "\u2026" + path.substring(path.length() - max + 1);
    }

    private static File startAt(File start) {
        File f = start;
        while (f != null && !f.isDirectory()) f = f.getParentFile();
        return f != null ? f : new File(System.getProperty("user.home"));
    }

    /** The folders inside {@code dir} (the drives, for null), hidden ones left out, A to Z. */
    private static List<File> foldersIn(File dir) {
        File[] all = dir == null ? File.listRoots() : dir.listFiles(f -> f.isDirectory() && !f.isHidden()
                && !f.getName().startsWith("."));
        List<File> out = new ArrayList<>(all == null ? List.of() : Arrays.asList(all));
        out.sort(Comparator.comparing(f -> f.getName().toLowerCase(Locale.ROOT)));
        return out;
    }

    /** One folder in the list (or "Up one folder"): a rounded row that lights up under the mouse. */
    private static final class Row extends JComponent {
        private final String text;
        private final boolean up;
        private boolean hover;

        Row(String text, boolean up, Runnable open) {
            this.text = text;
            this.up = up;
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setAlignmentX(Component.LEFT_ALIGNMENT);
            int h = PopKit.u(46);
            setPreferredSize(new Dimension(PopKit.u(540), h));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, h));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
                @Override public void mouseClicked(MouseEvent e) {
                    if (!SwingUtilities.isLeftMouseButton(e)) return;
                    SoundManager.playExtraSound("tap.wav");
                    SwingUtilities.invokeLater(open);
                }
            });
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = AcctKit.quality(g0);
            int w = getWidth(), h = getHeight();
            float pad = PopKit.uf(3), a = PopKit.uf(12) * 2;
            g.setColor(hover ? PopKit.L_CHIP : PopKit.L_FIELD);
            g.fill(new RoundRectangle2D.Float(0, pad, w - 1, h - 2 * pad, a, a));
            g.setColor(PopKit.L_LINE);
            g.draw(new RoundRectangle2D.Float(0.5f, pad + 0.5f, w - 2, h - 2 * pad - 1, a, a));
            // a little folder (or an arrow for "up")
            float ix = PopKit.uf(16), iy = h / 2f, s = PopKit.uf(18);
            g.setColor(up ? PopKit.L_SUB : new Color(214, 160, 46));
            if (up) {
                g.setStroke(new BasicStroke(PopKit.uf(2.2f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.drawLine(Math.round(ix + s / 2), Math.round(iy + s / 2.6f), Math.round(ix + s / 2), Math.round(iy - s / 2.6f));
                g.drawLine(Math.round(ix + s / 2), Math.round(iy - s / 2.6f), Math.round(ix + s / 2 - s / 3), Math.round(iy - s / 2.6f + s / 3));
                g.drawLine(Math.round(ix + s / 2), Math.round(iy - s / 2.6f), Math.round(ix + s / 2 + s / 3), Math.round(iy - s / 2.6f + s / 3));
            } else {
                g.fill(new RoundRectangle2D.Float(ix, iy - s * 0.42f, s * 0.5f, s * 0.3f, s * 0.12f, s * 0.12f));
                g.fill(new RoundRectangle2D.Float(ix, iy - s * 0.3f, s, s * 0.7f, s * 0.18f, s * 0.18f));
            }
            g.setFont(PopKit.ui(15, up ? 600 : 500));
            g.setColor(up ? PopKit.L_SUB : PopKit.L_INK);
            FontMetrics fm = g.getFontMetrics();
            float tx = ix + s + PopKit.uf(12), room = w - tx - PopKit.uf(12);
            String t = text;
            while (t.length() > 1 && fm.stringWidth(t) > room) t = t.substring(0, t.length() - 2) + "\u2026";
            g.drawString(t, tx, iy + (fm.getAscent() - fm.getDescent()) / 2f);
            g.dispose();
        }
    }

    /** "No folders in here" (you can still use this one). */
    private static final class Empty extends JComponent {
        Empty() {
            setAlignmentX(Component.LEFT_ALIGNMENT);
            setPreferredSize(new Dimension(PopKit.u(540), PopKit.u(46)));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, PopKit.u(46)));
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = AcctKit.quality(g0);
            g.setFont(PopKit.ui(14, 500));
            g.setColor(PopKit.L_SUB);
            FontMetrics fm = g.getFontMetrics();
            g.drawString("No folders in here", PopKit.uf(16), getHeight() / 2f + (fm.getAscent() - fm.getDescent()) / 2f);
            g.dispose();
        }
    }
}
