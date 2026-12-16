import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JLayeredPane;
import javax.swing.JRootPane;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.JTextComponent;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.HierarchyEvent;
import java.util.function.Function;

/**
 * Says, right at a text box, exactly why what's in it can't be used ("At least 4
 * characters", "Has a swear or offensive word"...). The player is never stuck in the box:
 * they can click away any time, and the note stays until it's fixed.
 *
 * <p>Two kinds of check:
 * <ul>
 *   <li><b>while typing</b> -- things that are wrong however the text ends (a bad word,
 *       a name that has to start with a letter); shown a moment after typing stops.</li>
 *   <li><b>on leaving</b> -- things that are only wrong if the player stops there ("At
 *       least 10 characters" would nag on every key otherwise); shown when the box loses
 *       focus, then kept up to date while they fix it.</li>
 * </ul>
 * An optional slow check (e.g. "Already taken", which asks the server) runs in the
 * background after leaving, once the others pass.
 *
 * <p>The note shows in a label the screen set aside for it (client property
 * {@link #HINT_LABEL} on the box), or else in a small red note just under the box.
 */
final class FieldCheck {
    private FieldCheck() { }

    /** A JLabel on the box's screen where its note should go (instead of the floating note). */
    static final String HINT_LABEL = "scaccomatto.fieldHint";
    private static final String STATE = "scaccomatto.fieldCheck";

    static final Color RED = new Color(206, 72, 62);

    private static final class State {
        Function<String, String> typing, leaving, slow;
        boolean left;
        String problem;
        Note note;
        Timer recheck;
        int slowRun;
    }

    static void attach(JTextComponent f, Function<String, String> whileTyping, Function<String, String> onLeaving) {
        attach(f, whileTyping, onLeaving, null);
    }

    static void attach(JTextComponent f, Function<String, String> whileTyping, Function<String, String> onLeaving,
                       Function<String, String> slowOnLeaving) {
        State s = new State();
        s.typing = whileTyping;
        s.leaving = onLeaving;
        s.slow = slowOnLeaving;
        f.putClientProperty(STATE, s);
        s.recheck = new Timer(220, e -> refresh(f));
        s.recheck.setRepeats(false);
        f.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { s.recheck.restart(); }
            @Override public void removeUpdate(DocumentEvent e) { s.recheck.restart(); }
            @Override public void changedUpdate(DocumentEvent e) { }
        });
        f.addFocusListener(new FocusAdapter() {
            @Override public void focusLost(FocusEvent e) {
                s.left = true;
                refresh(f);
                runSlow(f, s);
            }
        });
        // the floating note goes when the box does (popup closed, page changed)
        f.addHierarchyListener(e -> {
            if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && !f.isShowing() && s.note != null) {
                s.note.remove();
                s.note = null;
            }
        });
        f.addComponentListener(new ComponentAdapter() {
            @Override public void componentMoved(ComponentEvent e) { if (s.note != null) s.note.place(); }
            @Override public void componentResized(ComponentEvent e) { if (s.note != null) s.note.place(); }
        });
    }

    /** What's wrong with this box right now (also running its on-leaving check), or null. */
    static String problemNow(JTextComponent f) {
        State s = state(f);
        if (s == null) return null;
        s.left = true;
        // asked for (a button was pressed): checked in full, even with the box still in use
        String t = text(f);
        String p = s.typing == null || t.isEmpty() ? null : s.typing.apply(t);
        if (p == null && !t.isEmpty() && s.leaving != null) p = s.leaving.apply(t);
        show(f, s, p);
        return s.problem;
    }

    /** The note currently shown for this box, or null. */
    static String shownProblem(JTextComponent f) {
        State s = state(f);
        return s == null ? null : s.problem;
    }

    private static State state(JTextComponent f) {
        Object o = f.getClientProperty(STATE);
        return o instanceof State ? (State) o : null;
    }

    private static String text(JTextComponent f) {
        String t = f instanceof javax.swing.JPasswordField
                ? new String(((javax.swing.JPasswordField) f).getPassword()) : f.getText();
        return t == null ? "" : t.trim();
    }

    private static void refresh(JTextComponent f) {
        State s = state(f);
        if (s == null) return;
        String t = text(f);
        String p = s.typing == null || t.isEmpty() ? null : s.typing.apply(t);
        if (p == null && s.left && !t.isEmpty() && s.leaving != null) p = s.leaving.apply(t);
        // Nothing new is pointed out while they're still typing in the box -- only once they
        // leave it. A note that's already up stays as it is until it's fixed (then it goes).
        if (f.isFocusOwner() && p != null) p = s.problem;
        show(f, s, p);
    }

    private static void runSlow(JTextComponent f, State s) {
        String t = text(f);
        if (s.slow == null || s.problem != null || t.isEmpty()) return;
        int run = ++s.slowRun;
        Thread th = new Thread(() -> {
            String p;
            try { p = s.slow.apply(t); } catch (Exception e) { p = null; }
            String found = p;
            SwingUtilities.invokeLater(() -> {
                // still the same text, and nothing else wrong meanwhile
                if (found != null && run == s.slowRun && text(f).equals(t) && s.problem == null) show(f, s, found);
            });
        }, "field-check");
        th.setDaemon(true);
        th.start();
    }

    private static void show(JTextComponent f, State s, String p) {
        if (p != null && p.isBlank()) p = null;
        boolean same = p == null ? s.problem == null : p.equals(s.problem);
        s.problem = p;
        Object hint = f.getClientProperty(HINT_LABEL);
        if (hint instanceof JLabel) {
            JLabel l = (JLabel) hint;
            l.setText(p == null ? " " : p);
            l.setToolTipText(p);
        } else if (p == null) {
            if (s.note != null) { s.note.remove(); s.note = null; }
        } else if (f.isShowing()) {
            if (s.note == null) s.note = new Note(f);
            s.note.setText(p);
        }
        if (!same) f.repaint();          // (boxes that draw their own outline turn it red)
    }

    /** What's wrong with a FEN (a chess position written as text), in a few words, or null if it reads fine. */
    static String fenProblem(String fen) {
        String[] parts = fen.trim().split("\\s+");
        String[] ranks = parts[0].split("/");
        if (ranks.length != 8) return "A FEN needs 8 rows, split by /";
        int white = 0, black = 0;
        for (int r = 0; r < 8; r++) {
            int squares = 0;
            for (char c : ranks[r].toCharArray()) {
                if (c >= '1' && c <= '8') squares += c - '0';
                else if ("pnbrqkPNBRQK".indexOf(c) >= 0) {
                    squares++;
                    if (c == 'K') white++;
                    if (c == 'k') black++;
                    if ((c == 'p' || c == 'P') && (r == 0 || r == 7)) return "Pawns can't be on the first or last row";
                } else return "'" + c + "' isn't a piece";
            }
            if (squares != 8) return "Row " + (8 - r) + " has " + squares + " squares, not 8";
        }
        if (white != 1 || black != 1) return "Each side needs exactly one king";
        if (parts.length > 1 && !parts[1].matches("[wb]")) return "The side to move is w or b";
        if (parts.length > 2 && !parts[2].matches("-|[KQkqA-Ha-h]{1,4}")) return "The castling part looks wrong";
        return null;
    }

    /** The small red note under a box. */
    private static final class Note extends JComponent {
        private final JTextComponent field;
        private String text = "";
        private JLayeredPane layers;

        Note(JTextComponent field) {
            this.field = field;
            setOpaque(false);
            JRootPane root = SwingUtilities.getRootPane(field);
            if (root != null) {
                layers = root.getLayeredPane();
                layers.add(this, Integer.valueOf(JLayeredPane.POPUP_LAYER.intValue() + 5));
            }
        }

        void setText(String t) {
            text = t;
            place();
            repaint();
        }

        void place() {
            if (layers == null || !field.isShowing()) return;
            Font font = field.getFont().deriveFont(Font.PLAIN, Math.max(12f, field.getFont().getSize2D() * 0.72f));
            setFont(font);
            FontMetrics fm = getFontMetrics(font);
            int padX = fm.getHeight() / 2, padY = fm.getHeight() / 5;
            int w = Math.min(fm.stringWidth(text) + padX * 2, Math.max(40, field.getWidth() - 16));
            int h = Math.min(fm.getHeight() + padY * 2, Math.max(12, field.getHeight() - 8));
            // inside the box, at its right end
            Point at = SwingUtilities.convertPoint(field, field.getWidth() - w - 8, (field.getHeight() - h) / 2, layers);
            setBounds(at.x, at.y, w, h);
        }

        void remove() {
            if (layers != null) {
                layers.remove(this);
                layers.repaint(getBounds());
            }
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int h = getHeight();
            g.setColor(RED);
            g.fillRoundRect(0, 0, getWidth(), h, h, h);
            g.setColor(Color.WHITE);
            FontMetrics fm = g.getFontMetrics(getFont());
            g.setFont(getFont());
            g.drawString(text, fm.getHeight() / 2, (h - fm.getHeight()) / 2 + fm.getAscent());
            g.dispose();
        }
    }
}
