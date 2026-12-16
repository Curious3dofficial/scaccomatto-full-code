import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;

/**
 * The dark "Edit player" window: name, picture (no picture = the name's first letter)
 * and, where the screen shows them, a title and Elo. Used by the Analysis board and by
 * offline games (vs a friend or a bot); each passes its own {@link Store}, so they keep
 * separate names and pictures.
 * (The full version's own copy, in the redesigned panels' look ({@link PopKit}); the free
 * version keeps the one in shared/.)
 */
final class PlayerEditor {
    private PlayerEditor() { }

    /** Where a screen keeps its two players. */
    interface Store {
        String name(boolean white);
        BufferedImage avatar(boolean white);
        default ChessTitle title(boolean white) { return ChessTitle.NONE; }
        default Integer elo(boolean white) { return null; }
        /** Whether the editor shows the Title / Elo row. */
        default boolean hasTitleAndElo() { return false; }
        void save(boolean white, String name, BufferedImage avatar, ChessTitle title, Integer elo);
    }

    private static int u(float v) { return PopKit.u(v); }

    /** Opens the editor for one side (blocks until it closes). */
    static void show(Component anchor, Store store, boolean white) {
        Window owner = anchor instanceof Window ? (Window) anchor : SwingUtilities.getWindowAncestor(anchor);
        BigPopup.InDialog d = PopKit.dialog(owner, "Edit player");
        final BufferedImage[] picked = { store.avatar(white) };

        PopKit.Field name = new PopKit.Field(store.name(white), true);
        JTextField nameField = name.text;

        // the picture: click it to change it
        java.awt.image.BufferedImage[] was = { null };
        JComponent preview = new JComponent() {
            final AnalysisTheme.Fader hv = new AnalysisTheme.Fader(this::repaint, 160f);
            // pops in first; a new picture fades in over the old one; the pencil wiggles on hover
            final PopKit.Intro intro = new PopKit.Intro(this, 900);
            final AcctKit.Tween change = new AcctKit.Tween(this);
            long hoverAt;
            {
                change.set(1f);
                putClientProperty("swap", change);
                setPreferredSize(new Dimension(u(124), u(124)));
                setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                setToolTipText("Change picture");
                addMouseListener(new java.awt.event.MouseAdapter() {
                    @Override public void mouseEntered(java.awt.event.MouseEvent e) {
                        hv.set(true);
                        hoverAt = System.nanoTime();
                        Timer t = new Timer(15, null);
                        t.addActionListener(ev -> { repaint(); if ((System.nanoTime() - hoverAt) / 1e6f > 600) t.stop(); });
                        t.start();
                    }
                    @Override public void mouseExited(java.awt.event.MouseEvent e) { hv.set(false); }
                });
            }
            @Override protected void paintComponent(Graphics g) {
                float ip = PopKit.clamp(intro.ms() / 380f);
                if (ip <= 0f) return;
                Graphics2D g2 = AnalysisTheme.smooth(g);
                int sz = Math.min(getWidth(), getHeight()) - 4;
                float ps = 0.6f + 0.4f * PopKit.back(ip, 2f);
                g2.translate(getWidth() / 2f, getHeight() / 2f);
                g2.scale(ps, ps);
                g2.translate(-getWidth() / 2f, -getHeight() / 2f);
                g2.setComposite(AlphaComposite.SrcOver.derive(PopKit.clamp(ip * 1.6f)));
                float cv = change.value();
                if (cv < 1f) {
                    // the old picture shrinks away under the new one fading in
                    Graphics2D go = (Graphics2D) g2.create();
                    float os = 1f - 0.25f * cv;
                    go.translate(getWidth() / 2f, getHeight() / 2f);
                    go.scale(os, os);
                    go.translate(-getWidth() / 2f, -getHeight() / 2f);
                    go.setComposite(AlphaComposite.SrcOver.derive(Math.max(0f, 1f - cv)));
                    AnalysisPlayers.paint(go, 2, 2, sz, white, was[0], nameField.getText());
                    go.dispose();
                    g2.setComposite(AlphaComposite.SrcOver.derive(PopKit.clamp(cv)));
                }
                AnalysisPlayers.paint(g2, 2, 2, sz, white, picked[0], nameField.getText());
                float t = hv.value();
                if (t > 0.01f) {
                    g2.setColor(new Color(0, 0, 0, Math.round(110 * t)));
                    g2.fill(new java.awt.geom.RoundRectangle2D.Float(2, 2, sz, sz, sz * 0.32f, sz * 0.32f));
                    g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, t));
                    float hm = (System.nanoTime() - hoverAt) / 1e6f;
                    float wig = hoverAt != 0 && hm < 600 ? (float) (Math.sin(hm / 45f) * Math.exp(-hm / 180f)) * 14f : 0f;
                    Graphics2D gp = (Graphics2D) g2.create();
                    gp.rotate(Math.toRadians(wig), 2 + sz / 2f, 2 + sz / 2f);
                    AnalysisPlayers.pencil(gp, 2 + sz / 2f, 2 + sz / 2f, sz * 0.34f, Color.WHITE);
                    gp.dispose();
                }
                g2.dispose();
            }
        };
        Runnable swapPicture = () -> {
            AcctKit.Tween ch = (AcctKit.Tween) preview.getClientProperty("swap");
            ch.set(0f);
            ch.to(1f, 360);
        };
        nameField.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { preview.repaint(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { preview.repaint(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { }
        });
        Runnable choose = () -> {
            Window fo = BigPopup.realOwner(d);    // the app window while the editor is shown inside it
            java.awt.FileDialog fd = fo instanceof Frame
                    ? new java.awt.FileDialog((Frame) fo, "Choose a picture", java.awt.FileDialog.LOAD)
                    : fo instanceof Dialog ? new java.awt.FileDialog((Dialog) fo, "Choose a picture", java.awt.FileDialog.LOAD)
                    : new java.awt.FileDialog(owner instanceof Frame ? (Frame) owner : null, "Choose a picture", java.awt.FileDialog.LOAD);
            fd.setVisible(true);
            if (fd.getFile() == null) return;
            BufferedImage img = Edition.loadAnyImage(new java.io.File(fd.getDirectory(), fd.getFile()));
            if (img != null) {
                // let them choose the part of the picture to keep (cancel = keep the old one)
                BufferedImage cropped = PhotoCrop.open(d, img);
                if (cropped != null) {
                    was[0] = picked[0];
                    picked[0] = cropped;
                    swapPicture.run();           // the new one fades in over the old
                }
            }
        };
        preview.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) { choose.run(); }
        });

        // right of the picture: name, then Change picture / Remove
        JPanel right = new JPanel();
        right.setOpaque(false);
        right.setLayout(new BoxLayout(right, BoxLayout.Y_AXIS));
        stackField(right, PopKit.label("Name", PopKit.Glyph.USER), name, u(52), false);
        JPanel picButtons = new JPanel(new GridLayout(1, 2, u(8), 0));
        picButtons.setOpaque(false);
        picButtons.add(PopKit.dark("Change picture", choose));
        picButtons.add(PopKit.dark("Remove", () -> {
            if (picked[0] == null) return;
            was[0] = picked[0];
            picked[0] = null;
            swapPicture.run();                   // shrinks away, the letter fades in
        }));
        picButtons.setAlignmentX(Component.LEFT_ALIGNMENT);
        picButtons.setPreferredSize(new Dimension(u(280), u(56)));
        picButtons.setMaximumSize(new Dimension(Integer.MAX_VALUE, u(56)));
        right.add(Box.createVerticalStrut(u(12)));
        right.add(picButtons);

        JPanel top = new JPanel(new BorderLayout(u(18), 0));
        top.setOpaque(false);
        JPanel pvWrap = new JPanel(new GridBagLayout());
        pvWrap.setOpaque(false);
        pvWrap.add(preview);
        top.add(pvWrap, BorderLayout.WEST);
        top.add(right, BorderLayout.CENTER);

        JPanel body = new JPanel();
        body.setOpaque(false);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        top.setAlignmentX(Component.LEFT_ALIGNMENT);
        body.add(top);

        // ── title + Elo ──
        final ChessTitle[] chosenTitle = { store.title(white) };
        Integer currentElo = store.elo(white);
        PopKit.Field elo = new PopKit.Field(currentElo == null ? "" : String.valueOf(currentElo), true);
        JTextField eloField = elo.text;
        ((javax.swing.text.AbstractDocument) eloField.getDocument()).setDocumentFilter(new javax.swing.text.DocumentFilter() {
            private String keep(String in) { return in == null ? "" : in.replaceAll("[^0-9]", ""); }
            @Override public void insertString(FilterBypass fb, int off, String str, javax.swing.text.AttributeSet a)
                    throws javax.swing.text.BadLocationException {
                String add = keep(str);
                if (fb.getDocument().getLength() + add.length() <= 4) super.insertString(fb, off, add, a);
            }
            @Override public void replace(FilterBypass fb, int off, int len, String str, javax.swing.text.AttributeSet a)
                    throws javax.swing.text.BadLocationException {
                String add = keep(str);
                if (fb.getDocument().getLength() - len + add.length() <= 4) super.replace(fb, off, len, add, a);
            }
        });
        FieldCheck.attach(eloField, null, t -> {
            int v;
            try { v = Integer.parseInt(t); } catch (NumberFormatException ex) { return "Numbers only"; }
            if (v <= 0) return "Leave it empty, or type a rating";
            if (v > 3500) return "3500 at most";
            return null;
        });
        java.util.function.Supplier<Integer> typedElo = () -> {
            String t = eloField.getText().trim();
            if (t.isEmpty()) return null;
            try { return Integer.parseInt(t); } catch (NumberFormatException ex) { return null; }
        };
        JLabel hint = new JLabel(" ");
        hint.setFont(PopKit.ui(13, 500));
        hint.setForeground(PopKit.SUB);
        hint.setAlignmentX(Component.LEFT_ALIGNMENT);

        // the title: a dark box that opens a list of titles
        PopKit.Choice titleButton = new PopKit.Choice("") {
            @Override void paintInside(Graphics2D g, int w, float by, float bh, Color ink) {
                ChessTitle t = chosenTitle[0];
                float x = PopKit.uf(14);
                if (t != ChessTitle.NONE) x += t.paint(g, Math.round(x), by + bh / 2f, PopKit.uf(22)) + PopKit.uf(8);
                g.setFont(PopKit.ui(15, 600));
                g.setColor(t == ChessTitle.NONE ? PopKit.SUB : Color.WHITE);
                FontMetrics fm = g.getFontMetrics();
                g.drawString(t == ChessTitle.NONE ? "None" : t.fullName, x, by + bh / 2f + (fm.getAscent() - fm.getDescent()) / 2f);
                g.setStroke(new BasicStroke(PopKit.uf(2.2f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.setColor(PopKit.SUB);
                float cx = w - PopKit.uf(20), cy = by + bh / 2f, c = PopKit.uf(5);
                // the arrow flips over while the list is open
                AcctKit.Tween flip = (AcctKit.Tween) getClientProperty("flip");
                float fv = flip == null ? 0f : flip.value();
                Graphics2D ga = (Graphics2D) g.create();
                ga.translate(cx, cy);
                ga.scale(1f, 1f - 2f * fv);
                ga.draw(new java.awt.geom.Line2D.Float(-c, -c / 2, 0, c / 2));
                ga.draw(new java.awt.geom.Line2D.Float(0, c / 2, c, -c / 2));
                ga.dispose();
            }
        };
        titleButton.setToolTipText("Select title");
        AcctKit.Tween arrowFlip = new AcctKit.Tween(titleButton);
        titleButton.putClientProperty("flip", arrowFlip);
        Runnable refreshHint = () -> {
            ChessTitle t = chosenTitle[0];
            hint.setText(t != ChessTitle.NONE ? t.fullName + ". Leave Elo empty to hide it." : "Leave Elo empty to hide it.");
            titleButton.repaint();
        };
        titleButton.onPick = () -> {
            JPopupMenu menu = new JPopupMenu();
            menu.setBorder(BorderFactory.createLineBorder(PopKit.LINE, 1));
            menu.setBackground(PopKit.BG);
            arrowFlip.to(1f, 220);
            menu.addPopupMenuListener(new javax.swing.event.PopupMenuListener() {
                @Override public void popupMenuWillBecomeVisible(javax.swing.event.PopupMenuEvent e) { }
                @Override public void popupMenuWillBecomeInvisible(javax.swing.event.PopupMenuEvent e) { arrowFlip.to(0f, 220); }
                @Override public void popupMenuCanceled(javax.swing.event.PopupMenuEvent e) { arrowFlip.to(0f, 220); }
            });
            int[] itemIndex = {0};
            for (ChessTitle t : ChessTitle.values()) {
                final int at = itemIndex[0]++;
                JComponent item = new JComponent() {
                    boolean hover;
                    // the list drops open: each line a beat after the one above
                    final PopKit.Intro intro = new PopKit.Intro(this, 900);
                    {
                        setPreferredSize(new Dimension(Math.max(titleButton.getWidth(), u(300)), u(40)));
                        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                        addMouseListener(new java.awt.event.MouseAdapter() {
                            @Override public void mouseEntered(java.awt.event.MouseEvent m) { hover = true; repaint(); }
                            @Override public void mouseExited(java.awt.event.MouseEvent m) { hover = false; repaint(); }
                            @Override public void mouseReleased(java.awt.event.MouseEvent m) {
                                SoundManager.playExtraSound("tap.wav");
                                chosenTitle[0] = t;
                                menu.setVisible(false);
                                refreshHint.run();
                            }
                        });
                    }
                    @Override protected void paintComponent(Graphics g) {
                        Graphics2D g2 = AnalysisTheme.smooth(g);
                        int w = getWidth(), h = getHeight();
                        float ip = PopKit.clamp((intro.ms() - at * 28f) / 220f);
                        g2.setColor(PopKit.BG);
                        g2.fillRect(0, 0, w, h);
                        if (ip <= 0f) { g2.dispose(); return; }
                        g2.translate(0, (1f - PopKit.out(ip)) * -PopKit.uf(8));
                        g2.setComposite(AlphaComposite.SrcOver.derive(PopKit.clamp(ip * 1.5f)));
                        g2.setColor(hover ? PopKit.CHIP : t == chosenTitle[0] ? new Color(226, 170, 22, 40) : PopKit.BG);
                        g2.fillRect(0, 0, w, h);
                        int x = u(12);
                        if (t != ChessTitle.NONE) t.paint(g2, x, h / 2f, PopKit.uf(20));
                        g2.setFont(PopKit.ui(14, 600));
                        g2.setColor(Color.WHITE);
                        FontMetrics fm = g2.getFontMetrics();
                        int base = h / 2 + (fm.getAscent() - fm.getDescent()) / 2;
                        g2.drawString(t == ChessTitle.NONE ? "None" : t.fullName, t == ChessTitle.NONE ? x : x + u(58), base);
                        if (t != ChessTitle.NONE) {
                            String r = t.minRating + "+";
                            g2.setColor(PopKit.SUB);
                            g2.drawString(r, w - u(14) - fm.stringWidth(r), base);
                        }
                        g2.dispose();
                    }
                };
                menu.add(item);
            }
            menu.show(titleButton, 0, titleButton.getHeight() + u(4));
        };
        eloField.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { refreshHint.run(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { refreshHint.run(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { }
        });
        if (store.hasTitleAndElo()) {
            JPanel titleCol = new JPanel();
            titleCol.setOpaque(false);
            titleCol.setLayout(new BoxLayout(titleCol, BoxLayout.Y_AXIS));
            stackField(titleCol, PopKit.label("Title", PopKit.Glyph.CROWN), titleButton, u(54), false);
            JPanel eloCol = new JPanel();
            eloCol.setOpaque(false);
            eloCol.setLayout(new BoxLayout(eloCol, BoxLayout.Y_AXIS));
            stackField(eloCol, PopKit.label("Elo", PopKit.Glyph.STAR), elo, u(54), false);
            JPanel row = new JPanel(new GridBagLayout());
            row.setOpaque(false);
            GridBagConstraints gc = new GridBagConstraints();
            gc.fill = GridBagConstraints.HORIZONTAL;
            gc.gridx = 0; gc.weightx = 0.62; gc.insets = new Insets(0, 0, 0, u(10));
            row.add(titleCol, gc);
            gc.gridx = 1; gc.weightx = 0.38; gc.insets = new Insets(0, 0, 0, 0);
            row.add(eloCol, gc);
            row.setAlignmentX(Component.LEFT_ALIGNMENT);
            body.add(Box.createVerticalStrut(u(16)));
            body.add(row);
            body.add(Box.createVerticalStrut(u(8)));
            body.add(hint);
        }
        refreshHint.run();

        Runnable save = () -> {
            Integer e = typedElo.get();
            if (e != null && e <= 0) e = null;
            store.save(white, nameField.getText(), picked[0], chosenTitle[0], e);
            d.dispose();
        };
        eloField.addActionListener(e -> save.run());
        nameField.addActionListener(e -> save.run());
        PopKit.TabFrame frame = new PopKit.TabFrame(u(520), PopKit.Glyph.PEN, "Edit player",
                "Click the picture to change it.", body,
                PopKit.stack(PopKit.purple("Save", save), PopKit.dark("Cancel", d::dispose)), d::dispose);
        SwingUtilities.invokeLater(() -> { nameField.requestFocusInWindow(); nameField.selectAll(); });
        PopKit.show(d, frame, owner);
    }

    /** A small label with the thing under it. */
    private static void stackField(JPanel col, JComponent label, JComponent field, int h, boolean gapFirst) {
        if (gapFirst) col.add(Box.createVerticalStrut(u(14)));
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        label.setMaximumSize(new Dimension(Integer.MAX_VALUE, u(22)));
        field.setAlignmentX(Component.LEFT_ALIGNMENT);
        field.setPreferredSize(new Dimension(u(200), h));
        field.setMaximumSize(new Dimension(Integer.MAX_VALUE, h));
        col.add(label);
        col.add(Box.createVerticalStrut(u(6)));
        col.add(field);
    }
}
