import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Admins only (admins/UID = true in Firebase). Look a player up by username, pick what they
 * did from the list on the left, and the right side shows who they are, what they're under
 * right now, exactly what this punishment will be (worked out from the list and their
 * history), and everything in their history and reports -- each punishment with Undo.
 */
final class ModerationPanel {
    private ModerationPanel() { }

    static void open(Component anchor) {
        if (!Sanctions.isAdmin()) return;
        Body body = new Body();
        BigPopup.Options o = new BigPopup.Options();
        o.closeButton = true;
        o.light = Boolean.TRUE;                                // over the (white) account panel
        o.keepOpen = i -> {
            if (i == 1) { body.apply(); return true; }        // Punish: stays open to show the result
            return false;
        };
        BigPopup.show(anchor, BigPopup.Tone.PRIMARY, BigPopup.Icon.NONE, "Moderation", "", body,
                new String[] {"Close", "Punish"}, 1, 0, o);
    }

    // ── colours (the redesigned popups' light card, the board's gold) ───────

    private static final Color PANEL = new Color(255, 255, 255);
    private static final Color WELL = new Color(246, 243, 237);
    private static final Color EDGE = new Color(230, 223, 210);
    private static final Color INK = new Color(31, 26, 20);
    private static final Color MUTED = new Color(122, 110, 94);
    private static final Color FAINT = new Color(165, 155, 140);
    private static final Color GOLD = new Color(226, 170, 22);
    private static final Color GOLD_SOFT = new Color(250, 236, 196);
    private static final Color RED = new Color(217, 83, 74);
    private static final Color AMBER = new Color(222, 150, 50);
    private static final Color PURPLE = new Color(150, 120, 230);

    private static final String[][] GROUPS = {
        {"CHAT", "spam", "swearing", "links", "insults", "hate", "threats", "sexual"},
        {"FAIR PLAY", "cheating", "boosting", "sandbagging", "stalling", "bugs"},
        {"NAMES AND PICTURES", "name", "impersonation", "staff", "picture", "evasion"},
        {"REPORTS AND REQUESTS", "reports", "requests"},
    };

    private static Graphics2D smooth(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        return g;
    }

    private static JLabel label(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        return l;
    }

    private static JLabel heading(String text) {
        JLabel l = label(text, UiFonts.subtext(13f).deriveFont(Font.BOLD), MUTED);
        l.setBorder(new EmptyBorder(0, 2, 0, 0));
        return l;
    }

    /** A rounded panel: white or a soft well, with a thin edge. */
    private static JPanel box(Color fill, int arc) {
        JPanel p = new JPanel() {
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = smooth(g0);
                g.setColor(fill);
                g.fill(new RoundRectangle2D.Float(0, 0, getWidth() - 1, getHeight() - 1, arc, arc));
                g.setColor(EDGE);
                g.draw(new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 2, getHeight() - 2, arc, arc));
                g.dispose();
            }
        };
        p.setOpaque(false);
        return p;
    }

    /** A small rounded tag: "AUTO", "3 day ban", "Warning". */
    private static JComponent tag(String text, Color color, boolean filled) {
        JLabel l = new JLabel(text) {
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = smooth(g0);
                int h = getHeight();
                if (filled) {
                    g.setColor(color);
                    g.fill(new RoundRectangle2D.Float(0, 0, getWidth(), h, h, h));
                } else {
                    g.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), 30));
                    g.fill(new RoundRectangle2D.Float(0, 0, getWidth(), h, h, h));
                }
                g.dispose();
                super.paintComponent(g0);
            }
        };
        l.setFont(UiFonts.subtext(12.5f).deriveFont(Font.BOLD));
        l.setForeground(filled ? Color.WHITE : color);
        l.setBorder(new EmptyBorder(3, 10, 3, 10));
        return l;
    }

    /** A rounded button: filled (dark or a colour) or soft. */
    private static final class Pill extends JButton {
        private final Color fill, ink;
        private boolean hover;

        Pill(String text, Color fill, Color ink) {
            super(text);
            this.fill = fill;
            this.ink = ink;
            setFont(MainMenu.variantDisplayFont(16f));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
            });
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = smooth(g0);
            int h = getHeight();
            g.setColor(isEnabled() ? (hover ? fill.darker() : fill) : WELL);
            g.fill(new RoundRectangle2D.Float(0, 0, getWidth(), h, 14, 14));
            g.setFont(getFont());
            FontMetrics fm = g.getFontMetrics();
            g.setColor(isEnabled() ? ink : FAINT);
            String t = getText();
            g.drawString(t, (getWidth() - fm.stringWidth(t)) / 2, h / 2 + (fm.getAscent() - fm.getDescent()) / 2);
            g.dispose();
        }
    }

    /** A rounded text box (optionally with a fixed "@" in front). */
    private static final class Box2 extends JTextField {
        private final String prefix, placeholder;

        Box2(String prefix, String placeholder) {
            this.prefix = prefix;
            this.placeholder = placeholder;
            setOpaque(false);
            setFont(UiFonts.subtext(18f));
            setForeground(INK);
            setCaretColor(GOLD);
            int pw = prefix == null ? 0 : getFontMetrics(getFont()).stringWidth(prefix) + 4;
            setBorder(new EmptyBorder(8, 16 + pw, 8, 16));
            addFocusListener(new java.awt.event.FocusAdapter() {
                @Override public void focusGained(java.awt.event.FocusEvent e) { repaint(); }
                @Override public void focusLost(java.awt.event.FocusEvent e) { repaint(); }
            });
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = smooth(g0);
            g.setColor(WELL);
            g.fill(new RoundRectangle2D.Float(0, 0, getWidth() - 1, getHeight() - 1, 14, 14));
            g.setColor(isFocusOwner() ? GOLD : EDGE);
            g.setStroke(new BasicStroke(isFocusOwner() ? 1.8f : 1.2f));
            g.draw(new RoundRectangle2D.Float(1, 1, getWidth() - 3, getHeight() - 3, 14, 14));
            g.setFont(getFont());
            FontMetrics fm = g.getFontMetrics();
            int base = (getHeight() + fm.getAscent() - fm.getDescent()) / 2;
            if (prefix != null) { g.setColor(MUTED); g.drawString(prefix, 16, base); }
            if (getText().isEmpty() && placeholder != null) {
                g.setColor(FAINT);
                g.drawString(placeholder, getInsets().left, base);
            }
            g.dispose();
            super.paintComponent(g0);
        }
    }

    // ── the panel ───────────────────────────────────────────────────────────

    private static final class Body extends JPanel {
        private final Box2 who = new Box2("@", "username");
        private final Box2 note = new Box2(null, "Private note (only admins see it)");
        private final JPanel playerSlot = new JPanel(new BorderLayout());
        private final JPanel previewSlot = new JPanel(new BorderLayout());
        private final JPanel history = new JPanel();
        private final List<OffenseRow> rows = new ArrayList<>();
        private final JLabel message = label(" ", UiFonts.subtext(15f), MUTED);
        private Offense chosen = Offense.SPAM;
        /** The gold outline gliding from the last picked reason to the new one. */
        private OffenseRow glideFrom;
        private final AcctKit.Tween glide = new AcctKit.Tween(() -> { for (OffenseRow r : rows) r.repaint(); })
                .ease(p -> PopKit.back(p, 1.2f));
        private String uid, name, username;
        private double rating;
        private Map<String, Object> restrictions = Map.of();
        private List<Sanctions.Sanction> past = List.of();
        // every player (for the list and the loose search): {uid, name, username, rating}
        private final List<String[]> everyone = new ArrayList<>();
        private final JPanel results = new JPanel();
        private final JLabel resultsHead = heading("PLAYERS");
        private final CardLayout views = new CardLayout();
        private final JPanel viewHolder = new JPanel(views);
        private boolean showingList, quietText;

        Body() {
            super(new BorderLayout(26, 0));
            setOpaque(false);
            setPreferredSize(new Dimension(1180, 620));

            // ── left: what they did ──
            JPanel list = new JPanel();
            list.setOpaque(false);
            list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
            for (String[] group : GROUPS) {
                JLabel h = heading(group[0]);
                h.setAlignmentX(LEFT_ALIGNMENT);
                h.setBorder(new EmptyBorder(list.getComponentCount() == 0 ? 2 : 14, 4, 6, 0));
                list.add(h);
                for (int i = 1; i < group.length; i++) {
                    Offense o = Offense.byId(group[i]);
                    if (o == null) continue;
                    OffenseRow r = new OffenseRow(o);
                    rows.add(r);
                    list.add(r);
                    list.add(Box.createVerticalStrut(4));
                }
            }
            JPanel listHolder = new JPanel(new BorderLayout());
            listHolder.setOpaque(false);
            listHolder.add(list, BorderLayout.NORTH);
            JScrollPane ls = scroller(listHolder);
            JPanel left = new JPanel(new BorderLayout(0, 10));
            left.setOpaque(false);
            left.add(heading("WHAT DID THEY DO?"), BorderLayout.NORTH);
            JPanel well = box(WELL, 18);
            well.setLayout(new BorderLayout());
            well.setBorder(new EmptyBorder(8, 8, 8, 8));
            well.add(ls, BorderLayout.CENTER);
            left.add(well, BorderLayout.CENTER);
            left.setPreferredSize(new Dimension(390, 10));
            add(left, BorderLayout.WEST);

            // ── right: search, player, what it'll be, history ──
            JPanel right = new JPanel(new BorderLayout(0, 14));
            right.setOpaque(false);

            JPanel search = new JPanel(new BorderLayout(10, 0));
            search.setOpaque(false);
            who.setPreferredSize(new Dimension(300, 48));
            Pill look = new Pill("Look up", GOLD, new Color(31, 26, 20));
            look.setPreferredSize(new Dimension(130, 48));
            look.addActionListener(e -> pickBest());
            who.addActionListener(e -> pickBest());
            search.add(who, BorderLayout.CENTER);
            search.add(look, BorderLayout.EAST);

            playerSlot.setOpaque(false);
            previewSlot.setOpaque(false);
            right.add(search, BorderLayout.NORTH);
            JPanel top = new JPanel();
            top.setOpaque(false);
            top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
            for (JComponent c : new JComponent[] {playerSlot, previewSlot}) {
                c.setAlignmentX(LEFT_ALIGNMENT);
                top.add(c);
                top.add(Box.createVerticalStrut(12));
            }
            note.setPreferredSize(new Dimension(300, 44));
            note.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
            note.setAlignmentX(LEFT_ALIGNMENT);
            top.add(note);
            top.add(Box.createVerticalStrut(6));
            message.setAlignmentX(LEFT_ALIGNMENT);
            top.add(message);
            JPanel detail = new JPanel(new BorderLayout(0, 14));
            detail.setOpaque(false);
            detail.add(top, BorderLayout.NORTH);

            history.setOpaque(false);
            history.setLayout(new BoxLayout(history, BoxLayout.Y_AXIS));
            JPanel hh = new JPanel(new BorderLayout());
            hh.setOpaque(false);
            hh.add(history, BorderLayout.NORTH);
            JPanel histBox = new JPanel(new BorderLayout(0, 8));
            histBox.setOpaque(false);
            histBox.add(heading("HISTORY AND REPORTS"), BorderLayout.NORTH);
            histBox.add(scroller(hh), BorderLayout.CENTER);
            detail.add(histBox, BorderLayout.CENTER);

            // the players list: everyone, or the closest matches to what's typed
            results.setOpaque(false);
            results.setLayout(new BoxLayout(results, BoxLayout.Y_AXIS));
            JPanel rh = new JPanel(new BorderLayout());
            rh.setOpaque(false);
            rh.add(results, BorderLayout.NORTH);
            JPanel listView = new JPanel(new BorderLayout(0, 8));
            listView.setOpaque(false);
            listView.add(resultsHead, BorderLayout.NORTH);
            listView.add(scroller(rh), BorderLayout.CENTER);

            viewHolder.setOpaque(false);
            viewHolder.add(detail, "detail");
            viewHolder.add(listView, "list");
            right.add(viewHolder, BorderLayout.CENTER);
            add(right, BorderLayout.CENTER);

            // typing shows the list, filtered as you type; picking someone shows them
            who.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
                @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { if (!quietText) showList(); }
                @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { if (!quietText) showList(); }
                @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { }
            });
            who.addFocusListener(new java.awt.event.FocusAdapter() {
                @Override public void focusGained(java.awt.event.FocusEvent e) { if (uid == null) showList(); }
            });
            loadEveryone();

            showPlayer();
            select(Offense.SPAM);
            fillHistory(null, null);
        }

        // ── the players list and the loose search ──

        private void loadEveryone() {
            new SwingWorker<List<String[]>, Void>() {
                @Override protected List<String[]> doInBackground() throws Exception {
                    List<String[]> out = new ArrayList<>();
                    for (Map.Entry<String, Object> e : FirebaseLink.asMap(FirebaseLink.get("players")).entrySet()) {
                        Map<String, Object> p = FirebaseLink.asMap(e.getValue());
                        String u = FirebaseLink.str(p.get("username"));
                        if (u == null) continue;
                        String n = FirebaseLink.str(p.get("name"));
                        out.add(new String[] {e.getKey(), n == null ? u : n, u,
                                String.valueOf(Math.round(FirebaseLink.num(p.get("rating"), 200)))});
                    }
                    out.sort((a, b) -> a[1].compareToIgnoreCase(b[1]));
                    return out;
                }
                @Override protected void done() {
                    try {
                        everyone.clear();
                        everyone.addAll(get());
                        if (showingList || uid == null) showList();
                    } catch (Exception e) {
                        say("Couldn't load the players: " + FirebaseLink.friendlyError(e), RED);
                    }
                }
            }.execute();
        }

        /** Everyone (A to Z), or the players closest to what's typed, best first. */
        private List<String[]> matches(String typed) {
            String q = typed.trim().replaceFirst("^@", "").toLowerCase(Locale.ROOT);
            if (q.isEmpty()) return everyone;
            List<Object[]> scored = new ArrayList<>();
            for (String[] p : everyone) {
                int sc = Math.min(score(q, p[2].toLowerCase(Locale.ROOT)), score(q, p[1].toLowerCase(Locale.ROOT)) + 1);
                if (sc < 100) scored.add(new Object[] {sc, p});
            }
            scored.sort((a, b) -> Integer.compare((Integer) a[0], (Integer) b[0]));
            List<String[]> out = new ArrayList<>();
            for (Object[] o : scored) out.add((String[]) o[1]);
            return out;
        }

        /**
         * How well {@code q} matches {@code s} (lower is better, 100 = no match): the same, then
         * starts with it, then contains it, then nearly the same (a letter or two off --
         * "jesica" finds "jessica", "magnsu" finds "magnus"), then the letters in order.
         */
        private static int score(String q, String s) {
            if (s.equals(q)) return 0;
            if (s.startsWith(q)) return 1;
            if (s.contains(q)) return 2;
            int allowed = Math.max(1, q.length() / 3);
            int best = editDistance(q, s);
            // also against the start of the name, the same length as what's typed (a typo early on)
            for (int len = Math.max(1, q.length() - 1); len <= Math.min(s.length(), q.length() + 1); len++) {
                best = Math.min(best, editDistance(q, s.substring(0, len)));
            }
            if (best <= allowed) return 3 + best;
            int i = 0;                                        // letters in order: "jsc" -> "jessica"
            for (char c : s.toCharArray()) if (i < q.length() && c == q.charAt(i)) i++;
            if (i == q.length() && q.length() >= 3) return 10;
            return 100;
        }

        private static int editDistance(String a, String b) {
            int[] prev = new int[b.length() + 1], cur = new int[b.length() + 1];
            for (int j = 0; j <= b.length(); j++) prev[j] = j;
            for (int i = 1; i <= a.length(); i++) {
                cur[0] = i;
                for (int j = 1; j <= b.length(); j++) {
                    int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                    cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
                }
                int[] t = prev; prev = cur; cur = t;
            }
            return prev[b.length()];
        }

        private void showList() {
            showingList = true;
            List<String[]> found = matches(who.getText());
            String q = who.getText().trim();
            resultsHead.setText(q.isEmpty() ? "ALL PLAYERS  (" + everyone.size() + ")"
                    : found.isEmpty() ? "NO PLAYERS LIKE \"" + q.toUpperCase(Locale.ROOT) + "\""
                    : "CLOSEST MATCHES  (" + found.size() + ")");
            results.removeAll();
            int shown = 0;
            for (String[] p : found) {
                if (++shown > 60) break;                      // (a long list: type to narrow it)
                results.add(playerRow(p));
            }
            results.revalidate();
            results.repaint();
            views.show(viewHolder, "list");
        }

        /** Enter / Look up: the best match (if there is one). */
        private void pickBest() {
            List<String[]> found = matches(who.getText());
            if (!found.isEmpty()) open(found.get(0)[2]);
            else lookUp();
        }

        private void open(String username) {
            showingList = false;
            quietText = true;
            who.setText(username);
            quietText = false;
            views.show(viewHolder, "detail");
            lookUp();
        }

        private JComponent playerRow(String[] p) {
            JPanel card = new JPanel(new BorderLayout(14, 0)) {
                boolean hover;
                {
                    addMouseListener(new MouseAdapter() {
                        @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                        @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
                        @Override public void mouseClicked(MouseEvent e) { open(p[2]); }
                    });
                }
                @Override protected void paintComponent(Graphics g0) {
                    Graphics2D g = smooth(g0);
                    g.setColor(hover ? GOLD_SOFT : PANEL);
                    g.fill(new RoundRectangle2D.Float(0, 0, getWidth() - 1, getHeight() - 1, 14, 14));
                    g.setColor(hover ? GOLD : EDGE);
                    g.draw(new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 2, getHeight() - 2, 14, 14));
                    g.dispose();
                }
            };
            card.setOpaque(false);
            card.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            card.setBorder(new EmptyBorder(8, 12, 8, 16));
            card.add(ChallengeUi.avatar(p[1], 40), BorderLayout.WEST);
            JPanel words = new JPanel();
            words.setOpaque(false);
            words.setLayout(new BoxLayout(words, BoxLayout.Y_AXIS));
            words.add(label(p[1], UiFonts.subtext(16f).deriveFont(Font.BOLD), INK));
            words.add(label("@" + p[2], UiFonts.subtext(14f), MUTED));
            card.add(words, BorderLayout.CENTER);
            JLabel r = label(p[3], MainMenu.variantDisplayFont(18f), INK);
            card.add(r, BorderLayout.EAST);
            card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 60));
            card.setAlignmentX(LEFT_ALIGNMENT);
            JPanel wrap = new JPanel(new BorderLayout());
            wrap.setOpaque(false);
            wrap.setBorder(new EmptyBorder(0, 0, 6, 0));
            wrap.add(card);
            wrap.setMaximumSize(new Dimension(Integer.MAX_VALUE, 66));
            wrap.setAlignmentX(LEFT_ALIGNMENT);
            return wrap;
        }

        private static JScrollPane scroller(JComponent c) {
            JScrollPane sp = new JScrollPane(c);
            sp.setBorder(null);
            sp.setOpaque(false);
            sp.getViewport().setOpaque(false);
            sp.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
            sp.getVerticalScrollBar().setUnitIncrement(24);
            sp.getVerticalScrollBar().setOpaque(false);
            sp.getVerticalScrollBar().setPreferredSize(new Dimension(PopKit.u(10), 10));
            sp.getVerticalScrollBar().setUI(new PopKit.SlimBar());
            return sp;
        }

        // ── left list rows ──

        private final class OffenseRow extends JComponent {
            final Offense o;
            private boolean hover;
            /** Rows ripple in top to bottom when the panel opens. */
            private final PopKit.Intro intro = new PopKit.Intro(this, 2000);
            private final float delay;

            OffenseRow(Offense o) {
                this.o = o;
                this.delay = 60 + rows.size() * 28;
                setAlignmentX(LEFT_ALIGNMENT);
                setPreferredSize(new Dimension(360, 44));
                setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
                setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                setToolTipText(o.ladder());
                addMouseListener(new MouseAdapter() {
                    @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                    @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
                    @Override public void mouseClicked(MouseEvent e) { select(o); }
                });
            }

            @Override protected void paintComponent(Graphics g0) {
                float ap = PopKit.clamp((intro.ms() - delay) / 260f);
                if (ap <= 0f) return;
                Graphics2D g = smooth(g0);
                if (ap < 1f) {
                    g.translate((1f - PopKit.out(ap)) * -18f, 0);
                    g.setComposite(AlphaComposite.SrcOver.derive(PopKit.clamp(ap * 1.5f)));
                }
                boolean on = chosen == o;
                if (hover && !on) {
                    g.setColor(PANEL);
                    g.fill(new RoundRectangle2D.Float(0, 0, getWidth() - 1, getHeight() - 1, 12, 12));
                }
                // the picked one's gold outline, gliding over from the one picked before
                OffenseRow to = null;
                for (OffenseRow r : rows) if (r.o == chosen) to = r;
                if (to != null) {
                    Rectangle b = SwingUtilities.convertRectangle(to.getParent(), to.getBounds(), getParent());
                    Rectangle2D.Float box = new Rectangle2D.Float(b.x, b.y, b.width, b.height);
                    if (glideFrom != null && glideFrom != to && glide.value() < 1f) {
                        Rectangle a = SwingUtilities.convertRectangle(glideFrom.getParent(), glideFrom.getBounds(), getParent());
                        float t = glide.value();
                        box = new Rectangle2D.Float(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.width + (b.width - a.width) * t, a.height + (b.height - a.height) * t);
                    }
                    float x = box.x - getX(), y = box.y - getY();
                    if (y + box.height > 0 && y < getHeight()) {
                        g.setColor(GOLD_SOFT);
                        g.fill(new RoundRectangle2D.Float(x, y, box.width - 1, box.height - 1, 12, 12));
                        g.setColor(GOLD);
                        g.setStroke(new BasicStroke(1.6f));
                        g.draw(new RoundRectangle2D.Float(x + 0.8f, y + 0.8f, box.width - 2.6f, box.height - 2.6f, 12, 12));
                    }
                }
                // a dot for how serious it is
                Color dot = o.weight == Offense.Weight.SERIOUS ? RED : o.weight == Offense.Weight.MEDIUM ? AMBER : FAINT;
                g.setColor(dot);
                g.fill(new Ellipse2D.Float(14, getHeight() / 2f - 4, 8, 8));
                g.setFont(UiFonts.subtext(16f).deriveFont(on ? Font.BOLD : Font.PLAIN));
                FontMetrics fm = g.getFontMetrics();
                g.setColor(INK);
                String t = o.title;
                int max = getWidth() - 34 - (o.auto ? 64 : 14);
                while (fm.stringWidth(t) > max && t.length() > 4) t = t.substring(0, t.length() - 2);
                if (!t.equals(o.title)) t = t + "…";
                g.drawString(t, 32, (getHeight() + fm.getAscent() - fm.getDescent()) / 2);
                if (o.auto) {
                    g.setFont(UiFonts.subtext(11.5f).deriveFont(Font.BOLD));
                    FontMetrics tm = g.getFontMetrics();
                    int tw = tm.stringWidth("AUTO") + 14, th = 20, tx = getWidth() - tw - 10, ty = (getHeight() - th) / 2;
                    g.setColor(new Color(PURPLE.getRed(), PURPLE.getGreen(), PURPLE.getBlue(), 34));
                    g.fill(new RoundRectangle2D.Float(tx, ty, tw, th, th, th));
                    g.setColor(PURPLE);
                    g.drawString("AUTO", tx + 7, ty + (th + tm.getAscent() - tm.getDescent()) / 2);
                }
                g.dispose();
            }
        }

        private void select(Offense o) {
            glideFrom = null;
            for (OffenseRow r : rows) if (r.o == chosen) glideFrom = r;
            chosen = o;
            glide.set(0f);
            glide.to(1f, 240);
            for (OffenseRow r : rows) r.repaint();
            showPreview();
        }

        // ── right: the player ──

        private void showPlayer() {
            playerSlot.removeAll();
            JPanel card = box(PANEL, 18);
            card.setLayout(new BorderLayout(16, 0));
            card.setBorder(new EmptyBorder(14, 16, 14, 18));
            if (uid == null) {
                JLabel empty = label("Search for a player above, or pick one from the list.", UiFonts.subtext(16f), MUTED);
                card.add(empty, BorderLayout.CENTER);
                card.setPreferredSize(new Dimension(10, 76));
            } else {
                card.add(ChallengeUi.avatar(name, 56), BorderLayout.WEST);
                JPanel words = new JPanel();
                words.setOpaque(false);
                words.setLayout(new BoxLayout(words, BoxLayout.Y_AXIS));
                words.add(label(name, MainMenu.variantDisplayFont(22f), INK));
                words.add(label("@" + username + "  ·  " + Math.round(rating) + " rating", UiFonts.subtext(15f), MUTED));
                card.add(words, BorderLayout.CENTER);
                JPanel now = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
                now.setOpaque(false);
                long t = Sanctions.now();
                boolean any = false;
                String[][] fields = {{"chatUntil", "Muted"}, {"searchUntil", "Banned"}, {"reportsUntil", "No reports"},
                        {"requestsUntil", "No requests"}};
                for (String[] f : fields) {
                    long until = FirebaseLink.num(restrictions.get(f[0]), 0);
                    if (until > t) {
                        now.add(tag(f[1] + " · " + Sanctions.timeLeft(until), "Banned".equals(f[1]) ? RED : AMBER, false));
                        any = true;
                    }
                }
                if (!any) now.add(tag("No punishment now", UiTheme.c(104, 160, 58), false));
                JPanel side = new JPanel(new GridBagLayout());
                side.setOpaque(false);
                side.add(now);
                card.add(side, BorderLayout.EAST);
            }
            card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 90));
            playerSlot.add(card);
            playerSlot.setMaximumSize(new Dimension(Integer.MAX_VALUE, 90));
            playerSlot.revalidate();
            playerSlot.repaint();
        }

        // ── right: what this will be ──

        private void showPreview() {
            previewSlot.removeAll();
            JPanel card = box(GOLD_SOFT, 18);
            card.setLayout(new BorderLayout(0, 8));
            card.setBorder(new EmptyBorder(14, 18, 14, 18));
            JPanel head = new JPanel(new BorderLayout());
            head.setOpaque(false);
            head.add(heading(uid == null ? "THE STEPS FOR THIS" : "THIS WILL BE"), BorderLayout.WEST);
            card.add(head, BorderLayout.NORTH);
            int stepNo = -1;
            if (uid != null) {
                Offense.Step s = chosen.next(past, Sanctions.now());
                stepNo = chosen.stepNumber(past, Sanctions.now());
                JLabel big = label(s.describe(), MainMenu.variantDisplayFont(26f),
                        s.kind == Offense.Kind.WARNING ? INK : s.kind == Offense.Kind.BAN ? RED : AMBER);
                card.add(big, BorderLayout.CENTER);
            } else {
                card.add(label(chosen.title, MainMenu.variantDisplayFont(22f), INK), BorderLayout.CENTER);
            }
            // every step of the row, the one this would be highlighted
            JPanel steps = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
            steps.setOpaque(false);
            List<Offense.Step> all = chosen.steps();
            for (int i = 0; i < all.size(); i++) {
                if (i > 0) steps.add(label("→", UiFonts.subtext(14f), FAINT));
                boolean here = i + 1 == stepNo;
                steps.add(tag((i + 1) + ". " + all.get(i).describe(), here ? GOLD : MUTED, here));
            }
            card.add(steps, BorderLayout.SOUTH);
            card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 130));
            previewSlot.add(card);
            previewSlot.setMaximumSize(new Dimension(Integer.MAX_VALUE, 130));
            previewSlot.revalidate();
            previewSlot.repaint();
        }

        // ── right: history and reports ──

        private void fillHistory(Map<String, Object> reports, Map<String, Object> flag) {
            history.removeAll();
            if (flag != null && !flag.isEmpty()) {
                history.add(entry(tag("NAME CHECK", PURPLE, false), "Name looks like a famous player: "
                        + FirebaseLink.str(flag.get("looksLike")), null, null));
            }
            for (Sanctions.Sanction s : past) {
                String when = new java.text.SimpleDateFormat("d MMM yyyy, HH:mm").format(new java.util.Date(s.start));
                String what = s.kind == Offense.Kind.WARNING ? "Warning"
                        : s.kind.label + (s.until >= Sanctions.PERMANENT ? " · permanent" : " · until " + Sanctions.endDate(s.until));
                Color c = s.kind == Offense.Kind.BAN ? RED : s.kind == Offense.Kind.WARNING ? MUTED : AMBER;
                Pill undo = new Pill("Undo", WELL, INK);
                undo.setFont(MainMenu.variantDisplayFont(14f));
                undo.setPreferredSize(new Dimension(84, 34));
                undo.addActionListener(e -> undo(s));
                history.add(entry(tag(s.reason(), c, false), what,
                        when + "  ·  by " + s.by + (s.note == null ? "" : "  ·  \"" + s.note + "\""), undo));
            }
            if (reports != null) {
                for (Map.Entry<String, Object> e : reports.entrySet()) {
                    Map<String, Object> m = FirebaseLink.asMap(e.getValue());
                    String why = FirebaseLink.str(m.get("reason"));
                    String n = FirebaseLink.str(m.get("note"));
                    history.add(entry(tag("REPORT", UiTheme.c(64, 134, 201), false),
                            why == null ? "Report" : why.substring(0, 1).toUpperCase(Locale.ROOT) + why.substring(1),
                            (n == null ? "" : "\"" + n + "\"  ") + (m.get("chat") != null ? "· chat attached" : ""), null));
                }
            }
            if (history.getComponentCount() == 0) {
                JLabel none = label(uid == null ? "Nothing to show yet." : "No punishments or reports. A clean record.",
                        UiFonts.subtext(15f), MUTED);
                none.setBorder(new EmptyBorder(10, 4, 0, 0));
                history.add(none);
            }
            history.revalidate();
            history.repaint();
        }

        private JComponent entry(JComponent tag, String title, String sub, JComponent button) {
            JPanel card = box(PANEL, 14);
            card.setLayout(new BorderLayout(12, 0));
            card.setBorder(new EmptyBorder(10, 14, 10, 12));
            JPanel words = new JPanel();
            words.setOpaque(false);
            words.setLayout(new BoxLayout(words, BoxLayout.Y_AXIS));
            JPanel line = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
            line.setOpaque(false);
            line.add(tag);
            line.add(label(title, UiFonts.subtext(15f).deriveFont(Font.BOLD), INK));
            line.setAlignmentX(LEFT_ALIGNMENT);
            words.add(line);
            if (sub != null && !sub.isBlank()) {
                JLabel s = label(sub, UiFonts.subtext(13.5f), MUTED);
                s.setBorder(new EmptyBorder(4, 8, 0, 0));
                s.setAlignmentX(LEFT_ALIGNMENT);
                words.add(s);
            }
            card.add(words, BorderLayout.CENTER);
            if (button != null) {
                JPanel b = new JPanel(new GridBagLayout());
                b.setOpaque(false);
                b.add(button);
                card.add(b, BorderLayout.EAST);
            }
            card.setAlignmentX(LEFT_ALIGNMENT);
            card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height));
            JPanel wrap = new JPanel(new BorderLayout());
            wrap.setOpaque(false);
            wrap.setBorder(new EmptyBorder(0, 0, 8, 0));
            wrap.add(card);
            wrap.setAlignmentX(LEFT_ALIGNMENT);
            wrap.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height + 8));
            return wrap;
        }

        // ── doing things ──

        private void say(String text, Color c) {
            message.setText(text);
            message.setForeground(c);
        }

        private void lookUp() {
            String u = who.getText().trim().replaceFirst("^@", "").toLowerCase(Locale.ROOT);
            if (u.isEmpty()) return;
            say("Looking up @" + u + "…", MUTED);
            new SwingWorker<Object[], Void>() {
                @Override protected Object[] doInBackground() throws Exception {
                    Object id = FirebaseLink.get("usernames/" + u);
                    if (!(id instanceof String)) return null;
                    String id2 = (String) id;
                    return new Object[] {id2,
                            FirebaseLink.asMap(FirebaseLink.get("players/" + id2)),
                            Sanctions.history(id2),
                            FirebaseLink.asMap(FirebaseLink.get("reports/" + id2)),
                            FirebaseLink.asMap(FirebaseLink.get("nameFlags/" + id2)),
                            FirebaseLink.asMap(FirebaseLink.get("restrictions/" + id2))};
                }
                @SuppressWarnings("unchecked")
                @Override protected void done() {
                    try {
                        Object[] r = get();
                        if (r == null) {
                            uid = null;
                            past = List.of();
                            say("There's no player called @" + u + ".", RED);
                            showPlayer();
                            showPreview();
                            fillHistory(null, null);
                            return;
                        }
                        uid = (String) r[0];
                        showingList = false;
                        views.show(viewHolder, "detail");
                        Map<String, Object> p = (Map<String, Object>) r[1];
                        name = FirebaseLink.str(p.get("name"));
                        if (name == null) name = u;
                        username = FirebaseLink.str(p.get("username"));
                        if (username == null) username = u;
                        rating = FirebaseLink.num(p.get("rating"), 200);
                        past = (List<Sanctions.Sanction>) r[2];
                        restrictions = (Map<String, Object>) r[5];
                        say(" ", MUTED);
                        showPlayer();
                        showPreview();
                        fillHistory((Map<String, Object>) r[3], (Map<String, Object>) r[4]);
                    } catch (Exception e) {
                        say("Couldn't look up: " + FirebaseLink.friendlyError(e), RED);
                    }
                }
            }.execute();
        }

        void apply() {
            if (uid == null) { say("Look a player up first.", RED); return; }
            Offense o = chosen;
            String id = uid, n = note.getText().trim();
            say("Saving…", MUTED);
            new SwingWorker<Sanctions.Sanction, Void>() {
                @Override protected Sanctions.Sanction doInBackground() throws Exception {
                    return Sanctions.punish(id, o, n.isEmpty() ? null : n, "admin");
                }
                @Override protected void done() {
                    try {
                        Sanctions.Sanction s = get();
                        note.setText("");
                        lookUp();
                        SwingUtilities.invokeLater(() -> say("Done: " + name + " got "
                                + (s.kind == Offense.Kind.WARNING ? "a warning" : s.kind.label.toLowerCase(Locale.ROOT)
                                + " (" + Sanctions.timeLeft(s.until) + ")") + ".", UiTheme.c(84, 140, 40)));
                    } catch (Exception e) {
                        say("Couldn't save: " + FirebaseLink.friendlyError(e), RED);
                    }
                }
            }.execute();
        }

        private void undo(Sanctions.Sanction s) {
            String id = uid;
            new SwingWorker<Void, Void>() {
                @Override protected Void doInBackground() throws Exception { Sanctions.undo(id, s.id); return null; }
                @Override protected void done() {
                    try {
                        get();
                        lookUp();
                        SwingUtilities.invokeLater(() -> say("Taken back: " + s.reason() + ".", UiTheme.c(84, 140, 40)));
                    } catch (Exception e) {
                        say("Couldn't undo: " + FirebaseLink.friendlyError(e), RED);
                    }
                }
            }.execute();
        }
    }
}
