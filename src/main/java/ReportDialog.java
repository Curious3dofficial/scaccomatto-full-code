import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;

/**
 * "Report NAME": pick what happened (grouped: behaviour, fair play, other), add a note if
 * you like, and send. The game's moves and chat go with it so the studio can check.
 * "Also block" is ticked to start with.
 */
final class ReportDialog {
    private ReportDialog() { }

    private static final Color INK = UiTheme.c(28, 22, 14);
    private static final Color MUTED = UiTheme.c(130, 117, 98);
    private static final Color EDGE = UiTheme.c(224, 210, 180);
    private static final Color GOLD = UiTheme.c(205, 150, 54);

    static void open(Window owner, PlayerCard.Info info) {
        int wait = Moderation.reportWaitMinutes(info.playerId);
        if (wait > 0) {                       // reported them less than 10 minutes ago
            PlayerCard.confirmOnly(owner, "Already reported", Moderation.cooldownMessage(info.name, wait));
            return;
        }
        BigPopup.InDialog d = AcctKit.dialog(owner, "Report", true);
        String name = info.anonymous ? "this player" : info.name;
        JPanel body = AcctKit.column(AcctKit.s(40), AcctKit.s(24));
        body.add(AcctKit.heading("Report " + name, 30));
        body.add(AcctKit.gapV(4));
        body.add(AcctKit.sub("What happened? Pick the closest one.", 440));
        body.add(AcctKit.gapV(2));

        // the reasons, grouped (behaviour, fair play, other): click one to choose it
        final String[] chosen = {null};
        AcctKit.KButton send = new AcctKit.KButton("Send report", AcctKit.Look.DANGER, AcctKit.Ico.SEND, false);
        send.setEnabled(false);
        java.util.List<AcctKit.ListRow> rows = new java.util.ArrayList<>();
        java.util.List<AcctKit.RadioMark> marks = new java.util.ArrayList<>();
        String lastGroup = null;
        JPanel reasons = new JPanel(new GridLayout(0, 2, AcctKit.s(6), AcctKit.s(4)));
        reasons.setOpaque(false);
        reasons.putClientProperty(PopupCentring.KEEP_ALIGNMENT, Boolean.TRUE);
        for (String[] r : Moderation.REASONS) {
            if (!r[0].equals(lastGroup)) {
                if (lastGroup != null) {
                    body.add(AcctKit.row(reasons));
                    reasons = new JPanel(new GridLayout(0, 2, AcctKit.s(6), AcctKit.s(4)));
                    reasons.setOpaque(false);
                    reasons.putClientProperty(PopupCentring.KEEP_ALIGNMENT, Boolean.TRUE);
                }
                JLabel g = AcctKit.section(r[0]);
                g.setBorder(new EmptyBorder(AcctKit.s(8), AcctKit.s(2), AcctKit.s(5), 0));
                body.add(g);
                lastGroup = r[0];
            }
            AcctKit.RadioMark mark = new AcctKit.RadioMark();
            AcctKit.ListRow row = new AcctKit.ListRow(mark, r[2], null) {
                @Override protected void paintComponent(Graphics g0) {
                    Graphics2D g = AcctKit.quality(g0);
                    float on = mark.amount.value();        // eases in and out with the dot
                    float hv = hoverValue();
                    RoundRectangle2D shape = new RoundRectangle2D.Float(AcctKit.sf(0.75f), AcctKit.sf(0.75f),
                            getWidth() - AcctKit.sf(1.5f), getHeight() - AcctKit.sf(1.5f), AcctKit.s(24), AcctKit.s(24));
                    g.setColor(AcctKit.mix(AcctKit.mix(Color.WHITE, AcctKit.HOVER, hv * (1f - on)), UiTheme.c(255, 251, 242), on));
                    g.fill(shape);
                    g.setColor(AcctKit.mix(AcctKit.LINE, AcctKit.GOLD, on));
                    g.setStroke(new BasicStroke(Math.max(1f, AcctKit.sf(1f + 0.5f * on))));
                    g.draw(shape);
                    g.dispose();
                }
            };
            row.title.setFont(AcctKit.ui(14, 500));
            row.title.setText(r[2]);
            row.setBorder(new EmptyBorder(AcctKit.s(8), AcctKit.s(12), AcctKit.s(8), AcctKit.s(10)));
            rows.add(row);
            marks.add(mark);
            row.clickable(() -> {
                SoundManager.playExtraSound("tap.wav");
                chosen[0] = r[1];
                for (AcctKit.RadioMark m : marks) m.setOn(m == mark);
                send.setEnabled(true);
            });
            reasons.add(row);
        }
        body.add(AcctKit.row(reasons));
        body.add(AcctKit.gapV(12));

        JTextArea note = new JTextArea(3, 30) {
            @Override protected void paintComponent(Graphics g0) {
                if (getText().isEmpty()) {
                    super.paintComponent(g0);
                    Graphics2D g = AcctKit.quality(g0);
                    g.setFont(getFont());
                    g.setColor(AcctKit.FAINT);
                    g.drawString("Add details that help us check it\u2026", getInsets().left,
                            getInsets().top + g.getFontMetrics().getAscent());
                    g.dispose();
                    return;
                }
                super.paintComponent(g0);
            }
        };
        note.setLineWrap(true);
        note.setWrapStyleWord(true);
        note.setOpaque(false);
        note.setFont(AcctKit.ui(14, 400));
        note.setForeground(AcctKit.INK);
        note.setCaretColor(AcctKit.INK);
        note.setBorder(new EmptyBorder(AcctKit.s(10), AcctKit.s(14), AcctKit.s(10), AcctKit.s(14)));
        note.setDocument(new javax.swing.text.PlainDocument() {
            @Override public void insertString(int offs, String str, javax.swing.text.AttributeSet a)
                    throws javax.swing.text.BadLocationException {
                if (str != null && getLength() + str.length() <= 500) super.insertString(offs, str, a);
            }
        });
        JScrollPane noteScroll = new JScrollPane(note) {
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = AcctKit.quality(g0);
                AcctKit.paintBox(g, this, note.isFocusOwner(), false, false, 0);
                g.dispose();
            }
        };
        noteScroll.setOpaque(false);
        noteScroll.getViewport().setOpaque(false);
        noteScroll.setBorder(null);
        note.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override public void focusGained(java.awt.event.FocusEvent e) { noteScroll.repaint(); }
            @Override public void focusLost(java.awt.event.FocusEvent e) { noteScroll.repaint(); }
        });
        noteScroll.setPreferredSize(new Dimension(AcctKit.s(300), AcctKit.s(54)));
        JLabel optional = new JLabel("optional");
        optional.setFont(AcctKit.ui(13, 500));
        optional.setForeground(AcctKit.FAINT);
        body.add(AcctKit.fieldBlock("Anything else?", noteScroll, optional, null));
        body.add(AcctKit.gapV(14));

        // also block them (on to start with)
        AcctKit.Switch block = new AcctKit.Switch(true);
        JPanel blockRow = AcctKit.clear(new BorderLayout(AcctKit.s(12), 0));
        Box bt = Box.createVerticalBox();
        JLabel b1 = new JLabel("Also block them");
        b1.setFont(AcctKit.ui(15, 600));
        b1.setForeground(AcctKit.INK);
        JLabel b2 = new JLabel("You won't see their chat or be matched with them again.");
        b2.setFont(AcctKit.ui(13, 400));
        b2.setForeground(AcctKit.MUTED);
        bt.add(b1);
        bt.add(b2);
        blockRow.add(bt, BorderLayout.CENTER);
        JPanel sw = AcctKit.clear(new GridBagLayout());
        sw.add(block);
        blockRow.add(sw, BorderLayout.EAST);
        body.add(AcctKit.row(blockRow));
        body.add(AcctKit.gapV(10));
        AcctKit.Note evidence = new AcctKit.Note();
        evidence.show(AcctKit.Note.Kind.MUTED, "The moves and chat from your latest game are sent with your report.");
        body.add(evidence);
        body.add(AcctKit.gapV(16));

        AcctKit.KButton cancel = new AcctKit.KButton("Cancel", AcctKit.Look.SECONDARY);
        cancel.addActionListener(e -> d.dispose());
        body.add(AcctKit.row(AcctKit.pair(cancel, send), AcctKit.s(52)));

        send.addActionListener(e -> {
            if (chosen[0] == null || !send.isEnabled()) return;
            send.setEnabled(false);
            send.setText("Sending\u2026");
            String reason = chosen[0];
            String text = note.getText();
            boolean alsoBlock = block.isOn();
            new SwingWorker<String, Void>() {
                @Override protected String doInBackground() {
                    try {
                        Moderation.report(info.playerId, info.name, reason, text, info.gameCode, info.variant,
                                info.moves == null ? null : info.moves.get(),
                                info.chat == null ? null : info.chat.get(), alsoBlock);
                        return null;
                    } catch (Moderation.CooldownException ex) {
                        return ex.getMessage();
                    } catch (Exception ex) {
                        return "The report couldn't be sent. Check your internet connection and try again.";
                    }
                }
                @Override protected void done() {
                    String problem;
                    try { problem = get(); } catch (Exception ex) { problem = "The report couldn't be sent."; }
                    if (problem == null) {
                        d.dispose();
                        PlayerCard.confirmOnly(owner, "Thanks for reporting",
                                "We'll look at the game and the chat. If they broke the rules, they lose access to online play."
                                        + (alsoBlock ? " You've also blocked them." : ""));
                    } else {
                        send.setText("Send report");
                        send.setEnabled(true);
                        evidence.show(AcctKit.Note.Kind.ERROR, problem);
                    }
                }
            }.execute();
        });

        AcctKit.Cover cover = new AcctKit.Cover("Report", AcctKit.BANNER_RED, AcctKit.s(84));
        cover.addRight(AcctKit.Ico.X, "Close", d::dispose);
        BufferedImage face = info.anonymous || info.picture == null ? null : info.picture.get();
        AcctKit.Pic pic = new AcctKit.Pic(face, info.anonymous ? "?" : info.name, AcctKit.s(72), AcctKit.s(4));
        d.setContentPane(new AcctKit.Shell(AcctKit.s(780), cover, body, pic, AcctKit.s(28), AcctKit.s(44)));
        AcctKit.escCloses(d);
        AcctKit.fit(d);
        d.setLocationRelativeTo(owner);
        d.setVisible(true);
    }

    private static Icon box(boolean on) {
        return new Icon() {
            @Override public int getIconWidth() { return 20; }
            @Override public int getIconHeight() { return 20; }
            @Override public void paintIcon(Component comp, Graphics g0, int x, int y) {
                Graphics2D g = (Graphics2D) g0.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                RoundRectangle2D r = new RoundRectangle2D.Float(x + 2, y + 2, 16, 16, 5, 5);
                if (on) {
                    g.setColor(INK);
                    g.fill(r);
                    g.setColor(UiTheme.c(255, 253, 248));
                    g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g.drawLine(x + 6, y + 10, x + 9, y + 13);
                    g.drawLine(x + 9, y + 13, x + 14, y + 7);
                } else {
                    g.setColor(MUTED);
                    g.setStroke(new BasicStroke(1.8f));
                    g.draw(r);
                }
                g.dispose();
            }
        };
    }

    private static Icon dot(boolean on) {
        return new Icon() {
            @Override public int getIconWidth() { return 20; }
            @Override public int getIconHeight() { return 20; }
            @Override public void paintIcon(Component comp, Graphics g0, int x, int y) {
                Graphics2D g = (Graphics2D) g0.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(on ? GOLD : MUTED);
                g.setStroke(new BasicStroke(1.8f));
                g.draw(new Ellipse2D.Float(x + 2, y + 2, 16, 16));
                if (on) g.fill(new Ellipse2D.Float(x + 6, y + 6, 8, 8));
                g.dispose();
            }
        };
    }
}
