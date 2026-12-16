import javax.swing.*;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.geom.RoundRectangle2D;

/**
 * The game screen's popups, in the same dark look as Game Review: a rounded dark card
 * in its own small window, centred on the board.
 *
 * <ul>
 *   <li>{@link #info} -- a title, a message and OK.</li>
 *   <li>{@link #confirm} -- a question with two answers.</li>
 *   <li>{@link #result} -- the end of a game: how it ended, both players with the
 *       score between them, the rating change, and Game Review / New Game / Menu.</li>
 * </ul>
 */
final class GameDialogs {
    private GameDialogs() { }

    // ── shared window ────────────────────────────────────────────────────────

    private static final int ARC = 34;

    /** A dark rounded window around {@code card}, centred on {@code anchor}. Blocks until closed. */
    private static JDialog open(Component anchor, JComponent card, Runnable onEscape) {
        Window owner = anchor == null ? null
                : anchor instanceof Window ? (Window) anchor : SwingUtilities.getWindowAncestor(anchor);
        JDialog d = new JDialog(owner, "", Dialog.ModalityType.APPLICATION_MODAL);
        d.setUndecorated(true);
        tint(d, anchor);
        JPanel root = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = AnalysisTheme.smooth(g);
                g2.setPaint(new GradientPaint(0, 0, AnalysisTheme.CARD, 0, getHeight(), AnalysisTheme.BG_BOTTOM));
                g2.fillRect(0, 0, getWidth(), getHeight());
                g2.setColor(AnalysisTheme.CARD_BORDER);
                g2.setStroke(new BasicStroke(2f));
                g2.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, ARC, ARC);
                g2.dispose();
            }
        };
        root.setOpaque(true);
        card.setOpaque(false);
        root.add(card, BorderLayout.CENTER);
        d.getRootPane().registerKeyboardAction(e -> {
                    if (onEscape != null) onEscape.run();
                    d.dispose();
                },
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        d.setContentPane(root);
        d.pack();
        try {
            d.setShape(new RoundRectangle2D.Float(0, 0, d.getWidth(), d.getHeight(), ARC, ARC));
        } catch (Exception ignored) {
        }
        // centred on the whole window, not just the board
        d.setLocationRelativeTo(null);      // the middle of the whole screen
        return d;
    }

    private static AnalysisTheme.Button button(String text, AnalysisTheme.Kind kind, Runnable action) {
        AnalysisTheme.Button b = new AnalysisTheme.Button(text, kind, action);
        b.setFont(AnalysisTheme.display(25f));
        b.setPreferredSize(new Dimension(240, 60));
        return b;
    }

    /**
     * The popup takes the accent of the screen it belongs to (a game: its board colour),
     * so its buttons and highlights match the game instead of always being purple.
     */
    private static void tint(JDialog d, Component anchor) {
        if (anchor != null) d.getRootPane().putClientProperty(AnalysisTheme.ACCENT_KEY, AnalysisTheme.accent(anchor));
    }

    /** Centred text in the popup's accent colour (looked up as it paints). */
    private static JComponent centredAccent(String text, Font font) {
        JLabel l = new JLabel(text, SwingConstants.CENTER) {
            @Override public Color getForeground() { return AnalysisTheme.accent(this).text; }
        };
        l.setFont(font);
        l.setAlignmentX(Component.CENTER_ALIGNMENT);
        return l;
    }

    private static JComponent centred(String text, Font font, Color color) {
        JLabel l = new JLabel(text, SwingConstants.CENTER);
        l.setFont(font);
        l.setForeground(color);
        l.setAlignmentX(Component.CENTER_ALIGNMENT);
        return l;
    }

    /** Word-wrapped, centred text. */
    private static JComponent paragraph(String text, int width) {
        JLabel l = new JLabel("<html><div style='text-align:center; width:" + width + "px'>"
                + escape(text) + "</div></html>", SwingConstants.CENTER);
        l.setFont(AnalysisTheme.text(25f));
        l.setForeground(AnalysisTheme.TEXT_MUTED);
        l.setAlignmentX(Component.CENTER_ALIGNMENT);
        return l;
    }

    private static String escape(String s) {
        return (s == null ? "" : s).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    // ── info / confirm ───────────────────────────────────────────────────────

    static void info(Component anchor, String title, String message) {
        BigPopup.info(anchor, BigPopup.toneFor(title), BigPopup.iconFor(title, false), title, message, "Got it");
    }

    static boolean confirm(Component anchor, String title, String message, String yes, String no, boolean danger) {
        return BigPopup.confirm(anchor, danger ? BigPopup.Tone.DANGER : BigPopup.Tone.PRIMARY,
                BigPopup.iconFor(title, danger), title, message, yes, no);
    }

    /** Take back? -- the moves that go away as struck-through chips under the message. */
    static boolean confirmTakeback(Component anchor, java.util.List<String[]> plies) {
        JPanel chips = new JPanel(new FlowLayout(FlowLayout.CENTER, 14, 0));
        chips.setOpaque(false);
        int ci = 0;
        for (String[] p : plies) chips.add(new MoveChip(p[0], p[1], ci++));
        String msg = plies.size() > 1
                ? "These moves are undone and it's your turn again."
                : "This move is undone and it's your turn again.";
        return BigPopup.show(anchor, BigPopup.Tone.PRIMARY, BigPopup.Icon.UNDO, "Take back?", msg, chips,
                new String[] {"Keep playing", "Take back"}, 1, 0) == 1;
    }

    // ── the old popups, kept aside (everything now uses BigPopup) ────────────

    static void legacyInfo(Component anchor, String title, String message) {
        // a short note (Checkmate / White wins!) gets a compact square card
        if (message == null || message.length() <= 60) { squareInfo(anchor, title, message); return; }
        JPanel card = new JPanel(new BorderLayout(0, 38));
        card.setBorder(BorderFactory.createEmptyBorder(58, 72, 52, 72));
        JPanel head = new JPanel();
        head.setOpaque(false);
        head.setLayout(new BoxLayout(head, BoxLayout.Y_AXIS));
        head.add(centred(title.toUpperCase(), AnalysisTheme.display(46f), AnalysisTheme.TEXT_DARK));
        head.add(Box.createVerticalStrut(20));
        head.add(paragraph(message, 600));
        card.add(head, BorderLayout.CENTER);

        JDialog[] holder = new JDialog[1];
        AnalysisTheme.Button ok = button("GOT IT", AnalysisTheme.Kind.PRIMARY, () -> holder[0].dispose());
        JPanel south = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        south.setOpaque(false);
        ok.setPreferredSize(new Dimension(260, 60));
        south.add(ok);
        card.add(south, BorderLayout.SOUTH);

        holder[0] = open(anchor, card, null);
        holder[0].getRootPane().setDefaultButton(ok);
        holder[0].setVisible(true);
    }

    /** A square card: title, a short line, and the button, centred. */
    private static void squareInfo(Component anchor, String title, String message) {
        JPanel col = new JPanel();
        col.setOpaque(false);
        col.setLayout(new BoxLayout(col, BoxLayout.Y_AXIS));
        col.add(centred(title.toUpperCase(), AnalysisTheme.display(46f), AnalysisTheme.TEXT_DARK));
        col.add(Box.createVerticalStrut(18));
        if (message != null && !message.isEmpty()) {
            JLabel m = new JLabel("<html><div style='text-align:center; width:260px'>"
                    + escape(message) + "</div></html>", SwingConstants.CENTER);
            m.setFont(AnalysisTheme.text(25f));
            m.setForeground(AnalysisTheme.TEXT_MUTED);
            m.setAlignmentX(Component.CENTER_ALIGNMENT);
            col.add(m);
        }
        col.add(Box.createVerticalStrut(44));

        JDialog[] holder = new JDialog[1];
        AnalysisTheme.Button ok = new AnalysisTheme.Button("GOT IT", AnalysisTheme.Kind.PRIMARY, () -> holder[0].dispose());
        ok.setFont(AnalysisTheme.display(24f));
        Dimension bs = new Dimension(250, 62);
        ok.setPreferredSize(bs);
        ok.setMaximumSize(bs);
        ok.setAlignmentX(Component.CENTER_ALIGNMENT);
        col.add(ok);

        // everything sits in the middle of a square
        JPanel card = new JPanel(new GridBagLayout());
        card.setBorder(BorderFactory.createEmptyBorder(40, 40, 40, 40));
        card.add(col, new GridBagConstraints());
        Dimension p = card.getPreferredSize();
        int side = Math.max(360, Math.max(p.width, p.height));
        card.setPreferredSize(new Dimension(side, side));

        holder[0] = open(anchor, card, null);
        holder[0].getRootPane().setDefaultButton(ok);
        holder[0].setVisible(true);
    }

    static boolean legacyConfirm(Component anchor, String title, String message, String yes, String no, boolean danger) {
        JPanel card = new JPanel(new BorderLayout(0, 38));
        card.setBorder(BorderFactory.createEmptyBorder(58, 72, 52, 72));
        JPanel head = new JPanel();
        head.setOpaque(false);
        head.setLayout(new BoxLayout(head, BoxLayout.Y_AXIS));
        head.add(centred(title.toUpperCase(), AnalysisTheme.display(46f), AnalysisTheme.TEXT_DARK));
        head.add(Box.createVerticalStrut(20));
        head.add(paragraph(message, 600));
        card.add(head, BorderLayout.CENTER);

        boolean[] answer = {false};
        JDialog[] holder = new JDialog[1];
        JPanel south = new JPanel(new GridLayout(1, 2, 18, 0));
        south.setOpaque(false);
        south.add(button(no.toUpperCase(), AnalysisTheme.Kind.MUTED, () -> holder[0].dispose()));
        AnalysisTheme.Button yesBtn = button(yes.toUpperCase(),
                danger ? AnalysisTheme.Kind.DANGER : AnalysisTheme.Kind.PRIMARY,
                () -> { answer[0] = true; holder[0].dispose(); });
        south.add(yesBtn);
        card.add(south, BorderLayout.SOUTH);

        holder[0] = open(anchor, card, null);
        holder[0].getRootPane().setDefaultButton(yesBtn);
        holder[0].setVisible(true);
        return answer[0];
    }

    /** One undone move: who played it on top, the move in a struck-through pill. */
    private static final class MoveChip extends JComponent {
        private final String who, move;
        /** Arrives one after another; the strike line draws across after it lands. */
        private final float delay;
        private long start;
        private Timer tick;

        MoveChip(String who, String move, int index) {
            this.who = who == null ? "" : who.toUpperCase();
            this.move = move == null ? "" : move;
            this.delay = 160 + index * 110;
            setPreferredSize(new Dimension(Math.max(150, 40 + getFontMetrics(AnalysisTheme.display(26f)).stringWidth(this.move)), 96));
        }

        private float ms() {
            if (start == 0) {
                if (isPaintingForPrint() || !isShowing()) return 0f;
                start = System.nanoTime();
                tick = new Timer(15, e -> { repaint(); if (ms() > delay + 800) ((Timer) e.getSource()).stop(); });
                tick.start();
            }
            return (System.nanoTime() - start) / 1e6f;
        }

        @Override protected void paintComponent(Graphics g) {
            float t = ms() - delay;
            float p = Math.max(0f, Math.min(1f, t / 300f));
            if (p <= 0f) return;
            float strike = Math.max(0f, Math.min(1f, (t - 260f) / 260f));
            Graphics2D g2 = AnalysisTheme.smooth(g);
            if (p < 1f) {
                float c1 = 1.7f, c3 = c1 + 1f, q = p - 1f, e = 1f + c3 * q * q * q + c1 * q * q;
                float sc = 0.8f + 0.2f * e;
                g2.translate(getWidth() / 2f, getHeight() / 2f);
                g2.scale(sc, sc);
                g2.translate(-getWidth() / 2f, -getHeight() / 2f);
                g2.setComposite(AlphaComposite.SrcOver.derive(Math.min(1f, p * 1.6f)));
            }
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            // who
            g2.setFont(AnalysisTheme.display(17f));
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(AnalysisTheme.TEXT_MUTED);
            g2.drawString(who, (w - fm.stringWidth(who)) / 2, fm.getAscent());
            // pill
            int top = fm.getHeight() + 8, ph = h - top - 2;
            g2.setColor(AnalysisTheme.SOFT);
            g2.fillRoundRect(1, top, w - 2, ph, 22, 22);
            g2.setColor(AnalysisTheme.CARD_BORDER);
            g2.setStroke(new BasicStroke(1.6f));
            g2.drawRoundRect(1, top, w - 3, ph - 1, 22, 22);
            // move, struck through
            g2.setFont(AnalysisTheme.display(26f));
            fm = g2.getFontMetrics();
            int tw = fm.stringWidth(move);
            int tx = (w - tw) / 2, ty = top + (ph + fm.getAscent() - fm.getDescent()) / 2;
            g2.setColor(AnalysisTheme.TEXT_DARK);
            g2.drawString(move, tx, ty);
            g2.setColor(new Color(AnalysisTheme.RED.getRed(), AnalysisTheme.RED.getGreen(), AnalysisTheme.RED.getBlue(), 190));
            g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            int sy = ty - (fm.getAscent() - fm.getDescent()) / 2;
            if (strike > 0f) g2.drawLine(tx - 6, sy, Math.round(tx - 6 + (tw + 12) * strike), sy);
            g2.dispose();
        }
    }

    // ── game result ──────────────────────────────────────────────────────────

    /** What the player picked in the result window. */
    enum Choice { CLOSE, REVIEW, NEW_GAME, REMATCH, MENU }

    /** Everything the result window shows. */
    static final class Result {
        String title = "Game Over";      // "Checkmate", "Draw", "Resignation", "Time out"...
        String detail = "";              // "White wins", "by stalemate"...
        Boolean whiteWon;                // null = draw / no winner
        Boolean youWon;                  // from your side (null = draw, or nobody's side: two players on one screen)
        String whiteName = "White", blackName = "Black";
        java.awt.image.BufferedImage whiteAvatar, blackAvatar;   // pictures for the two sides (null = initial)
        boolean canReview;
        /** A finished game in a mode Game Review doesn't cover: the button shows, greyed out. */
        boolean reviewLocked;
        boolean canNewGame = true;
        String newGameLabel = "NEW GAME";
        boolean canRematch;
        Runnable onRematch;
        double whiteScore, blackScore;
        boolean rated;                   // show the rating line (filled in by setRating)
        Boolean localIsWhite;            // whose rating it is (null = local two-player)
    }

    /** The open result window, so the rating can arrive after it has opened. */
    static final class ResultWindow {
        private final RatingLine line;
        private final AnalysisTheme.Button rematchButton;
        private final JDialog dialog;
        private final Choice[] choice;
        // the popup version
        private final BigPopup.Handle handle;
        private final int rematchIdx;

        private ResultWindow(RatingLine line, AnalysisTheme.Button rematchButton,
                             JDialog dialog, Choice[] choice) {
            this.line = line;
            this.rematchButton = rematchButton;
            this.dialog = dialog;
            this.choice = choice;
            this.handle = null;
            this.rematchIdx = -1;
            this.card = null;
            this.hasRematch = false;
        }

        // the game-over card
        private final ResultCard card;
        private final boolean hasRematch;

        private ResultWindow(ResultCard card, JDialog dialog, Choice[] choice, boolean hasRematch) {
            this.line = null;
            this.rematchButton = null;
            this.dialog = dialog;
            this.choice = choice;
            this.handle = null;
            this.rematchIdx = -1;
            this.card = card;
            this.hasRematch = hasRematch;
        }

        private ResultWindow(RatingLine line, BigPopup.Handle handle, int rematchIdx) {
            this.line = line;
            this.rematchButton = null;
            this.dialog = null;
            this.choice = null;
            this.handle = handle;
            this.rematchIdx = rematchIdx;
            this.card = null;
            this.hasRematch = false;
        }

        void setRematchWaiting(boolean waiting) {
            if (card != null) {
                if (!hasRematch) return;
                SwingUtilities.invokeLater(() -> {
                    card.right.setText(waiting ? "Waiting\u2026" : "Rematch");
                    card.right.setOn(!waiting);
                });
                return;
            }
            if (handle != null) {
                if (rematchIdx < 0) return;
                handle.setLabel(rematchIdx, waiting ? "Waiting\u2026" : "Rematch");
                handle.setEnabled(rematchIdx, !waiting);
                return;
            }
            if (rematchButton == null) return;
            SwingUtilities.invokeLater(() -> {
                rematchButton.setText(waiting ? "WAITING…" : "REMATCH");
                rematchButton.setKind(waiting ? AnalysisTheme.Kind.WAITING : AnalysisTheme.Kind.SUCCESS);
                rematchButton.setEnabled(!waiting);
            });
        }

        /** The other player left the board: no rematch possible -- a red "Opponent left", not pressable. */
        void setOpponentLeft() {
            if (card != null) {
                if (!hasRematch) return;
                SwingUtilities.invokeLater(() -> {
                    card.right.setText("Opponent left");
                    card.right.setLook(ResultCard.RED, ResultCard.RED_DEEP, Color.WHITE);
                    card.right.setOn(false);
                });
                return;
            }
            if (handle != null) {
                if (rematchIdx >= 0) handle.setLocked(rematchIdx, "Opponent left", new Color(214, 76, 64));
                return;
            }
            if (rematchButton == null) return;
            SwingUtilities.invokeLater(() -> {
                rematchButton.setText("OPPONENT LEFT");
                rematchButton.setKind(AnalysisTheme.Kind.DANGER);
                rematchButton.setEnabled(false);
            });
        }

        void finishRematch() {
            if (card != null) {
                SwingUtilities.invokeLater(() -> {
                    if (dialog.isDisplayable()) {
                        choice[0] = Choice.REMATCH;
                        dialog.dispose();
                    }
                });
                return;
            }
            if (handle != null) {
                if (rematchIdx >= 0) handle.closeWith(rematchIdx);
                return;
            }
            SwingUtilities.invokeLater(() -> {
                if (dialog.isDisplayable()) {
                    choice[0] = Choice.REMATCH;
                    dialog.dispose();
                }
            });
        }

        void setRating(double newRating, double delta) {
            if (card != null) SwingUtilities.invokeLater(() -> card.setRating(newRating, delta));
            else SwingUtilities.invokeLater(() -> line.set(newRating, delta));
        }

        void ratingUnavailable() {
            if (card != null) SwingUtilities.invokeLater(card::ratingUnavailable);
            else SwingUtilities.invokeLater(line::unavailable);
        }
    }

    /** Small non-blocking rematch prompt docked to the bottom-right of the game window. */
    static JDialog rematchOfferPopup(Component anchor, Runnable accept, Runnable decline) {
        return rematchOfferPopup(anchor, "Your opponent", null, accept, decline);
    }

    /** How long the offer stays up before it quietly declines itself. */
    static final int REMATCH_SECONDS = 30;

    /**
     * The rematch offer: a small card in the bottom-right corner with the opponent's picture
     * sitting on its top edge inside a countdown ring, "Rematch?", and Decline / Accept.
     * The game behind keeps working. When the ring runs out it declines by itself.
     */
    static JDialog rematchOfferPopup(Component anchor, String name, java.awt.image.BufferedImage avatar,
                                     Runnable accept, Runnable decline) {
        Window owner = anchor == null ? null
                : anchor instanceof Window ? (Window) anchor : SwingUtilities.getWindowAncestor(anchor);
        BigPopup.InDialog dialog = new BigPopup.InDialog(owner, "", Dialog.ModalityType.MODELESS);
        dialog.floating = true;
        dialog.fullBleed = true;
        dialog.setUndecorated(true);
        // the result window blocks the game window while it's open -- and with it every
        // window the game owns, this one included, so Accept/Decline couldn't be clicked
        dialog.setModalExclusionType(Dialog.ModalExclusionType.APPLICATION_EXCLUDE);
        RematchCard card = new RematchCard(name, avatar);
        boolean[] answered = {false};
        Runnable no = () -> {
            if (answered[0]) return;
            answered[0] = true;
            card.stop();
            dialog.dispose();
            if (decline != null) decline.run();
        };
        card.left.onClick(no);
        card.right.onClick(() -> {
            if (answered[0]) return;
            answered[0] = true;
            card.stop();
            // the ring fills up gold, then it's off to the rematch
            card.fillRing(() -> {
                dialog.dispose();
                if (accept != null) accept.run();
            });
        });
        card.onTimeUp = no;
        dialog.setContentPane(card);
        dialog.pack();
        dialog.shadowTop = card.top();
        try {
            dialog.setShape(new RoundRectangle2D.Float(0, 0, dialog.getWidth(), dialog.getHeight(), card.arc(), card.arc()));
        } catch (Exception ignored) {
        }
        dialog.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosed(java.awt.event.WindowEvent e) { card.stop(); }
        });
        // Not "always on top": that floated it over every other app too. Owned by the game
        // window, it stays above the game and goes away with it (other app in front,
        // minimised); it's also hidden while the game window isn't the active one.
        Rectangle usable;
        if (owner != null && owner.isShowing()) {
            usable = owner.getBounds();
        } else {
            GraphicsConfiguration gc = owner == null ? null : owner.getGraphicsConfiguration();
            if (gc == null) gc = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice().getDefaultConfiguration();
            usable = gc.getBounds();
            Insets insets = Toolkit.getDefaultToolkit().getScreenInsets(gc);
            usable = new Rectangle(usable.x + insets.left, usable.y + insets.top,
                    usable.width - insets.left - insets.right, usable.height - insets.top - insets.bottom);
        }
        int x = usable.x + usable.width - dialog.getWidth() - 22;
        int y = usable.y + usable.height - dialog.getHeight() - 22;
        dialog.setLocation(x, y);
        dialog.setAutoRequestFocus(false);      // coming back into view mustn't take the keys
        // shown while this app is the one in front; hidden while another app is
        KeyboardFocusManager kfm = KeyboardFocusManager.getCurrentKeyboardFocusManager();
        java.beans.PropertyChangeListener follow = ev -> {
            if (!dialog.isDisplayable()) return;
            if (dialog.inside()) return;          // part of the game window: nothing to hide
            if (ev.getNewValue() != null) {
                if (!dialog.isVisible()) dialog.setVisible(true);
                return;
            }
            // null also passes by for a moment when focus moves between our own windows:
            // only hide if, a beat later, still nothing of ours is active (another app is)
            Timer check = new Timer(180, t -> {
                if (dialog.isDisplayable() && kfm.getActiveWindow() == null && dialog.isVisible()) dialog.setVisible(false);
            });
            check.setRepeats(false);
            check.start();
        };
        kfm.addPropertyChangeListener("activeWindow", follow);
        dialog.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosed(java.awt.event.WindowEvent e) {
                kfm.removePropertyChangeListener("activeWindow", follow);
            }
        });
        dialog.setVisible(true);
        return dialog;
    }

    /**
     * Shows the result and blocks until the player picks something.
     *
     * @param onOpen receives the window while it's open (for the rating to arrive later)
     */
    /**
     * The result, in the app's popup (16:9, inside the game): the title, who won, both
     * players and the score, the rating change, then three buttons side by side --
     * New game / Rematch, Game Review (in the middle), Menu. The X (or Esc) just closes it
     * to look at the board.
     */
    /** The popup's glow and the winner's ring: green when you won, red when you lost. */
    static BigPopup.Tone resultTone(Result r) {
        if (r == null || r.whiteWon == null) return BigPopup.Tone.PRIMARY;      // draw: as before
        if (r.youWon == null) return BigPopup.Tone.SUCCESS;                     // two players, one screen
        return r.youWon ? BigPopup.Tone.SUCCESS : BigPopup.Tone.DANGER;
    }

    static Choice result(Component anchor, Result r, java.util.function.Consumer<ResultWindow> onOpen) {
        if (!SwingUtilities.isEventDispatchThread()) {
            Choice[] out = {Choice.CLOSE};
            try {
                SwingUtilities.invokeAndWait(() -> out[0] = result(anchor, r, onOpen));
            } catch (Exception e) {
                return Choice.CLOSE;
            }
            return out[0];
        }
        Window owner = anchor == null ? null
                : anchor instanceof Window ? (Window) anchor : SwingUtilities.getWindowAncestor(anchor);
        BigPopup.InDialog d = AcctKit.dialog(owner, r.title, true);
        tint(d, anchor);
        // two buttons: Menu, and New game / Play again / Rematch (no Game Review here)
        Choice rightPick = r.canRematch ? Choice.REMATCH : r.canNewGame ? Choice.NEW_GAME : null;
        String rightLabel = rightPick == Choice.REMATCH ? "Rematch"
                : rightPick == Choice.NEW_GAME ? sentence(r.newGameLabel) : null;
        ResultCard card = new ResultCard(r, "Menu", rightLabel == null ? "Menu" : rightLabel);
        Choice[] choice = {Choice.CLOSE};
        Runnable shut = d::dispose;
        card.close.onClick(() -> { choice[0] = Choice.CLOSE; shut.run(); });
        card.left.onClick(() -> { choice[0] = Choice.MENU; shut.run(); });
        if (rightPick == null) {
            card.left.setVisible(false);              // just the one Menu button, full width
            card.right.onClick(() -> { choice[0] = Choice.MENU; shut.run(); });
        } else if (rightPick == Choice.REMATCH) {
            card.right.onClick(() -> {
                if (r.onRematch != null) r.onRematch.run();   // stays open while the opponent answers
                else { choice[0] = Choice.REMATCH; shut.run(); }
            });
        } else {
            card.right.onClick(() -> { choice[0] = Choice.NEW_GAME; shut.run(); });
        }
        AcctKit.escCloses(d);
        d.getRootPane().registerKeyboardAction(e -> card.right.click(),
                KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ENTER, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        d.setContentPane(card);
        AcctKit.fit(d);
        d.setLocationRelativeTo(owner);
        if (onOpen != null) onOpen.accept(new ResultWindow(card, d, choice, rightPick == Choice.REMATCH));
        card.start();
        d.setVisible(true);                            // modal: returns once closed
        return choice[0];
    }

    /** "NEW GAME" -> "New game". */
    private static String sentence(String s) {
        if (s == null || s.isBlank()) return "New game";
        String low = s.trim().toLowerCase(java.util.Locale.ROOT);
        return Character.toUpperCase(low.charAt(0)) + low.substring(1);
    }

    /** Both players with the score between them; the winner's picture gets a purple ring. */
    private static final class Players extends JComponent {
        private final Result r;

        Players(Result r) {
            this.r = r;
            setPreferredSize(new Dimension(720, 268));
            setMaximumSize(new Dimension(720, 268));
            putClientProperty(BigPopup.SCALES, Boolean.TRUE);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = AnalysisTheme.smooth(g);
            // drawn at 720 x 268 and scaled to the room it's given (the popup's size)
            float k = getHeight() / 268f;
            g2.scale(k, k);
            int w = Math.round(getWidth() / k);
            int av = 170, ay = 8;
            int lx = 50, rx = w - 50 - av;
            side(g2, lx, ay, av, true, r.whiteName, r.whiteAvatar, Boolean.TRUE.equals(r.whiteWon));
            side(g2, rx, ay, av, false, r.blackName, r.blackAvatar, Boolean.FALSE.equals(r.whiteWon));

            String score = formatScore(r.whiteScore) + " - " + formatScore(r.blackScore);
            g2.setFont(AnalysisTheme.display(56f));
            g2.setColor(AnalysisTheme.TEXT_DARK);
            AnalysisTheme.drawCentered(g2, score, w / 2, ay + 6 + av / 2);
            g2.dispose();
        }

        private String formatScore(double score) {
            if (Math.abs(score - Math.rint(score)) < 0.001) return String.valueOf((int) Math.rint(score));
            // a half point the chess way: ½, 1½, 2½ ...
            if (Math.abs(score * 2 - Math.rint(score * 2)) < 0.001) {
                int whole = (int) Math.floor(score);
                return (whole == 0 ? "" : String.valueOf(whole)) + "\u00BD";
            }
            return String.format(java.util.Locale.ROOT, "%.1f", score);
        }

        private void side(Graphics2D g2, int x, int y, int av, boolean white, String name,
                java.awt.image.BufferedImage avatar, boolean won) {
            if (won) {
                g2.setColor(resultTone(r).color);     // green if you won, red if you lost
                g2.setStroke(new BasicStroke(5f));
                float pad = 8;
                g2.draw(new RoundRectangle2D.Float(x - pad, y - pad + 6, av + 2 * pad, av + 2 * pad,
                        (av + 2 * pad) * 0.34f, (av + 2 * pad) * 0.34f));
            }
            AnalysisPlayers.paint(g2, x, y + 6, av, white, avatar, name);
            g2.setFont(AnalysisTheme.bold(26f));
            g2.setColor(won ? AnalysisTheme.TEXT_DARK : AnalysisTheme.TEXT_BODY);
            FontMetrics fm = g2.getFontMetrics();
            String shown = name;
            int max = 250;
            if (fm.stringWidth(shown) > max) {
                while (shown.length() > 1 && fm.stringWidth(shown + "…") > max) shown = shown.substring(0, shown.length() - 1);
                shown += "…";
            }
            g2.drawString(shown, x + av / 2 - fm.stringWidth(shown) / 2, y + av + 6 + 44);
        }
    }

    /** "Rating 1205  +5" -- whole numbers only; waits for the server if needed. */
    private static final class RatingLine extends JComponent {
        private String rating = "Updating rating…";
        private String delta = "";
        private Color deltaColor = AnalysisTheme.TEXT_MUTED;

        RatingLine() {
            setPreferredSize(new Dimension(680, 48));
            setMaximumSize(new Dimension(680, 48));
        }

        void set(double newRating, double change) {
            rating = "Rating " + AccountApiClient.displayRating(newRating);
            delta = AccountApiClient.displayDelta(change);
            int d = AccountApiClient.displayRating(change);
            deltaColor = d > 0 ? new Color(129, 182, 76) : d < 0 ? new Color(232, 96, 76) : AnalysisTheme.TEXT_MUTED;
            repaint();
        }

        void unavailable() {
            rating = "Rating couldn't be updated";
            delta = "";
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = AnalysisTheme.smooth(g);
            float k = getHeight() / 48f;                 // drawn 48 tall, scaled to fit
            g2.scale(k, k);
            Font a = AnalysisTheme.bold(28f), b = AnalysisTheme.display(32f);
            FontMetrics fa = g2.getFontMetrics(a), fb = g2.getFontMetrics(b);
            int gap = delta.isEmpty() ? 0 : 12;
            int total = fa.stringWidth(rating) + gap + (delta.isEmpty() ? 0 : fb.stringWidth(delta));
            int x = (Math.round(getWidth() / k) - total) / 2;
            int base = 24 + (fa.getAscent() - fa.getDescent()) / 2;
            g2.setFont(a);
            g2.setColor(AnalysisTheme.TEXT_BODY);
            g2.drawString(rating, x, base);
            if (!delta.isEmpty()) {
                g2.setFont(b);
                g2.setColor(deltaColor);
                g2.drawString(delta, x + fa.stringWidth(rating) + gap, base);
            }
            g2.dispose();
        }
    }

    /** The rematch offer's card (see {@link #rematchOfferPopup}). */
    static final class RematchCard extends JPanel {
        private static int u(float v) { return ResultCard.u(v); }
        private static final int W = 420, TOP = 36, RING = 72, AV = 56;
        private final String name;
        private final java.awt.image.BufferedImage avatar;
        final ResultCard.Btn left, right;
        Runnable onTimeUp;
        private final long start = System.nanoTime();
        private final Timer tick;
        private float left01 = 1f;
        private int secs = REMATCH_SECONDS;
        /** After it lands: the ring draws itself in, the picture pops, the words and buttons rise. */
        private final PopKit.Intro intro = new PopKit.Intro(this, 1200);
        private final java.util.Map<Component, float[]> timing = new java.util.HashMap<>();
        private final AcctKit.Tween fill = new AcctKit.Tween(this);

        RematchCard(String name, java.awt.image.BufferedImage avatar) {
            super(null);
            this.name = name == null || name.isBlank() ? "Your opponent" : name;
            this.avatar = avatar;
            setOpaque(false);
            left = new ResultCard.Btn("Decline", ResultCard.BTN, ResultCard.BTN_EDGE, new Color(233, 232, 238));
            right = new ResultCard.Btn("Accept", BigPopup.BOARD, BigPopup.BOARD_LEDGE, BigPopup.P_INK_DARK);
            add(left);
            add(right);
            timing.put(left, new float[] {240, 300});
            timing.put(right, new float[] {290, 300});
            fill.set(0f);
            setPreferredSize(new Dimension(u(W), u(TOP) + u(206)));
            tick = new Timer(40, e -> {
                float t = (System.nanoTime() - start) / 1e9f;
                left01 = Math.max(0f, 1f - t / REMATCH_SECONDS);
                int s = (int) Math.ceil(REMATCH_SECONDS - t);
                if (s != secs) secs = Math.max(0, s);
                repaint(0, 0, getWidth(), u(TOP) + u(150));
                if (left01 <= 0f) {
                    ((Timer) e.getSource()).stop();
                    if (onTimeUp != null) onTimeUp.run();
                }
            });
            tick.start();
        }

        private java.awt.image.BufferedImage scaledPic;

        private java.awt.image.BufferedImage scaled(int size) {
            if (scaledPic == null || scaledPic.getWidth() != size) {
                java.awt.image.BufferedImage out = new java.awt.image.BufferedImage(Math.max(1, size), Math.max(1, size), java.awt.image.BufferedImage.TYPE_INT_ARGB);
                Graphics2D sg = out.createGraphics();
                sg.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                sg.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                sg.drawImage(avatar, 0, 0, size, size, null);
                sg.dispose();
                scaledPic = out;
            }
            return scaledPic;
        }

        int top() { return u(TOP); }
        float arc() { return u(26) * 2f; }
        void stop() { tick.stop(); }

        /** Accepted: the ring fills up gold, then {@code done} runs. */
        void fillRing(Runnable done) { fill.to(1f, 260, done); }

        @Override protected void paintChildren(Graphics g) {
            if (intro.done()) super.paintChildren(g);
            else PopKit.paintStaged(this, g, intro, timing, super::paintChildren);
        }

        @Override public void doLayout() {
            int w = getWidth(), pad = u(24), gap = u(10);
            int bw = (w - 2 * pad - gap) / 2, by = getHeight() - u(22) - u(60);
            left.setBounds(pad, by, bw, u(60));
            right.setBounds(pad + bw + gap, by, bw, u(60));
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = AnalysisTheme.smooth(g0);
            int w = getWidth(), h = getHeight(), top = u(TOP);
            float arc = arc();
            g.setColor(ResultCard.BG);
            g.fill(new RoundRectangle2D.Float(0, top, w, h - top, arc, arc));
            g.setColor(new Color(255, 255, 255, 14));
            g.draw(new RoundRectangle2D.Float(0.5f, top + 0.5f, w - 1, h - top - 1, arc, arc));
            float ms = intro.ms();
            // the picture in its countdown ring, half above the card
            float rd = u(RING), cx = w / 2f, cy = top;
            float ringIn = PopKit.out(PopKit.clamp(ms / 420f));
            // the last 5 seconds: the ring turns red and gives a little pulse each second
            boolean hurry = secs <= 5 && left01 > 0f;
            float beat = hurry ? (float) Math.max(0, Math.sin(((System.nanoTime() - start) / 1e9f % 1f) * Math.PI)) : 0f;
            float pulse = 1f + 0.07f * beat;
            g.setColor(ResultCard.BG);
            g.fill(new java.awt.geom.Ellipse2D.Float(cx - rd / 2, cy - rd / 2, rd, rd));
            float sw = u(4), rr = (rd - sw - u(2)) * pulse;
            g.setStroke(new BasicStroke(sw, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(ResultCard.BTN);
            g.draw(new java.awt.geom.Arc2D.Float(cx - rr / 2, cy - rr / 2, rr, rr, 90, 360 * ringIn, java.awt.geom.Arc2D.OPEN));
            float fv = fill.value();
            float shown = Math.min(left01, ringIn) + (1f - Math.min(left01, ringIn)) * fv;
            g.setColor(hurry && fv <= 0f ? ResultCard.RED : BigPopup.BOARD);
            g.draw(new java.awt.geom.Arc2D.Float(cx - rr / 2, cy - rr / 2, rr, rr, 90, 360 * shown, java.awt.geom.Arc2D.OPEN));
            float ap = PopKit.clamp((ms - 60f) / 320f);
            if (ap <= 0f) { paintWords(g, w, top, ms); g.dispose(); return; }
            float as = 0.5f + 0.5f * PopKit.back(ap, 2f);
            g = (Graphics2D) g.create();
            g.translate(cx, cy);
            g.scale(as, as);
            g.translate(-cx, -cy);
            float ad = u(AV);
            java.awt.Shape circle = new java.awt.geom.Ellipse2D.Float(cx - ad / 2, cy - ad / 2, ad, ad);
            Graphics2D gp = (Graphics2D) g.create();
            if (avatar != null) {
                // filled with the picture (not clipped), so the round edge stays smooth
                gp.setColor(Color.WHITE);
                gp.fill(circle);
                gp.setPaint(new TexturePaint(scaled(Math.round(ad)), new java.awt.geom.Rectangle2D.Float(cx - ad / 2, cy - ad / 2, ad, ad)));
                gp.fill(circle);
            } else {
                gp.setPaint(new GradientPaint(0, cy - ad / 2, new Color(74, 72, 86), 0, cy + ad / 2, new Color(38, 37, 44)));
                gp.fill(circle);
                gp.setColor(Color.WHITE);
                gp.setFont(AcctKit.display(ad / AcctKit.S * 0.48f));
                FontMetrics fm = gp.getFontMetrics();
                String l = name.trim().substring(0, 1).toUpperCase();
                gp.drawString(l, cx - fm.stringWidth(l) / 2f, cy + (fm.getAscent() - fm.getDescent()) / 2f);
            }
            gp.dispose();
            g.dispose();
            paintWords((Graphics2D) g0.create(), w, top, ms);
        }

        /** "Rematch?" and the line under it, rising in after the picture. */
        private void paintWords(Graphics2D g, int w, int top, float ms) {
            float wp = PopKit.clamp((ms - 140f) / 300f);
            if (wp <= 0f) { g.dispose(); return; }
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.translate(0, (1f - PopKit.out(wp)) * u(10));
            g.setComposite(AlphaComposite.SrcOver.derive(PopKit.clamp(wp * 1.5f)));
            g.setColor(Color.WHITE);
            g.setFont(AcctKit.display(28 * 1.25f));
            FontMetrics ft = g.getFontMetrics();
            String t = "Rematch?";
            int ty = top + u(RING) / 2 + u(14) + ft.getAscent() - Math.round(ft.getDescent() * 0.5f);
            g.drawString(t, (w - ft.stringWidth(t)) / 2, ty);
            g.setFont(AcctKit.ui(15 * 1.25f, 500));
            g.setColor(ResultCard.SUB);
            FontMetrics fs = g.getFontMetrics();
            String sub = name + " wants another game \u00B7 " + secs + "s";
            String shown = sub;
            if (fs.stringWidth(shown) > w - u(40)) {
                String nm = name;
                while (nm.length() > 1 && fs.stringWidth(nm + "\u2026 wants another game \u00B7 " + secs + "s") > w - u(40)) nm = nm.substring(0, nm.length() - 1);
                shown = nm + "\u2026 wants another game \u00B7 " + secs + "s";
            }
            g.drawString(shown, (w - fs.stringWidth(shown)) / 2, ty + u(8) + fs.getAscent());
            g.dispose();
        }
    }
}
