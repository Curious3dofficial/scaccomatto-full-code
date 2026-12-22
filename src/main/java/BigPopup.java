import javax.swing.*;
import java.awt.*;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;

/**
 * The app's one popup: a 16:9 card covering 70% of the screen, centred, the same on every
 * screen and every computer. Top to bottom: a round icon badge in the popup's colour, a big
 * title, the message (every line centred, and the whole message sitting exactly halfway
 * between the title and the buttons), then one to three wide buttons with their keys
 * (Esc / Enter) underneath.
 *
 * <p>Everything inside is sized from the card's width, so it looks the same at any screen size.
 * A popup with extra content (a list, a few chips...) puts it under the message, and a message
 * too long to fit scrolls.
 */
final class BigPopup {
    /** On a text box: don't put the cursor in it when the popup opens (you click it to type). */
    static final String NO_AUTO_FOCUS = "bigPopup.noAutoFocus";

    private BigPopup() { }

    /** The popup's colour: the badge, the glow and the main button. */
    enum Tone {
        DANGER(new Color(214, 76, 64)),
        PRIMARY(new Color(140, 96, 238)),
        SUCCESS(new Color(62, 166, 92)),
        NEUTRAL(new Color(108, 116, 140));

        final Color color;
        Tone(Color c) { color = c; }
    }

    /** The picture in the round badge. */
    enum Icon { RESET, EXIT, FLAG, DRAW, UNDO, CHECK, INFO, WARNING, QUESTION, TROPHY, NONE }

    // card colours (the game screens' dark look)
    private static final Color CARD_TOP = new Color(40, 39, 46);
    private static final Color CARD_BOTTOM = new Color(29, 28, 34);
    private static final Color CARD_EDGE = new Color(62, 60, 72);
    private static final Color TITLE = new Color(240, 238, 245);
    private static final Color TEXT = new Color(160, 156, 174);

    // the light look: over the app's own light screens (menus, Settings...) in light mode,
    // in the same ivory as the screen behind
    private static final Color L_CARD_TOP = new Color(255, 253, 248);
    private static final Color L_CARD_BOTTOM = new Color(246, 241, 231);
    private static final Color L_CARD_EDGE = new Color(224, 214, 196);
    private static final Color L_TITLE = new Color(28, 22, 14);
    private static final Color L_TEXT = new Color(122, 110, 94);

    // ── the redesigned popup (dark card, an icon tile in the board's colour on top) ──
    /** Size of the redesigned popup's parts: mockup px times this. */
    static final float PS = popScale();

    private static float popScale() {
        try {
            int h = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds().height;
            return Math.max(1f, Math.min(1.5f, h * 0.95f / 840f)) * 1.2f;
        } catch (Exception e) {
            return 1.4f;
        }
    }

    static float d(float v) { return v * PS; }

    /** The board's dark squares: the main colour of every popup now. */
    static final Color BOARD = new Color(226, 170, 22);
    static final Color BOARD_LEDGE = new Color(169, 126, 16);
    static final Color P_CARD = new Color(35, 34, 40);
    static final Color P_BTN = new Color(46, 45, 53);
    static final Color P_BTN_LEDGE = new Color(25, 24, 29);
    static final Color P_BTN_INK = new Color(233, 232, 238);
    static final Color P_RED = new Color(217, 83, 74);
    static final Color P_RED_LEDGE = new Color(162, 52, 45);
    static final Color P_TEXT = new Color(156, 154, 166);
    static final Color P_INK_DARK = new Color(31, 26, 20);
    // the light card: same layout, over the app's light screens (menus, Settings)
    static final Color PL_CARD = new Color(255, 255, 255);
    static final Color PL_EDGE = new Color(232, 226, 214);
    static final Color PL_TITLE = new Color(31, 26, 20);
    static final Color PL_TEXT = new Color(122, 110, 94);
    static final Color PL_BTN = new Color(243, 240, 233);
    static final Color PL_BTN_LEDGE = new Color(221, 214, 200);
    static final Color PL_BTN_INK = new Color(48, 40, 30);

    private static final Font INTER_SEMI = loadSemi();

    private static Font loadSemi() {
        try (java.io.InputStream in = BigPopup.class.getResourceAsStream("/assets/fonts/Inter-SemiBold.ttf")) {
            if (in != null) return Font.createFont(Font.TRUETYPE_FONT, in);
        } catch (Exception ignored) {
        }
        return null;
    }

    /** Inter SemiBold (the buttons' words). */
    static Font semi(float px) {
        return INTER_SEMI != null ? INTER_SEMI.deriveFont(px) : UiFonts.subtext(px).deriveFont(Font.BOLD);
    }

    /** The purple of the message / question popups (icon tile and main button). */
    static final Color PURPLE = new Color(84, 67, 120);
    static final Color PURPLE_LEDGE = new Color(56, 42, 85);

    /** The icon tile's and main button's colour: red for something risky, purple otherwise. */
    static Color accentFor(Tone t) { return t == Tone.DANGER ? P_RED : PURPLE; }

    static Color ledgeFor(Color fill) {
        if (fill.equals(P_RED)) return P_RED_LEDGE;
        if (fill.equals(BOARD)) return BOARD_LEDGE;
        if (fill.equals(PURPLE)) return PURPLE_LEDGE;
        return new Color(Math.round(fill.getRed() * 0.7f), Math.round(fill.getGreen() * 0.7f), Math.round(fill.getBlue() * 0.7f));
    }

    /** Dark words on a light colour (the gold), white on a dark one. */
    static Color inkOn(Color fill) {
        double light = 0.299 * fill.getRed() + 0.587 * fill.getGreen() + 0.114 * fill.getBlue();
        return light > 150 ? P_INK_DARK : Color.WHITE;
    }

    /** "GOT IT" -> "Got it" (labels written in capitals for the old look); "OK" stays. */
    static String sentence(String s) {
        if (s == null) return "";
        String t = s.trim();
        if (t.length() <= 2 || !t.equals(t.toUpperCase()) || t.equals(t.toLowerCase())) return t;
        String low = t.toLowerCase();
        return Character.toUpperCase(low.charAt(0)) + low.substring(1);
    }

    /** Whether the popup being made right now is the light one (read by its card's parts). */
    private static boolean pendingLight;

    /**
     * Light popups over the app's light screens; dark over the game and the analysis board.
     */
    private static boolean lightFor(Window owner) {
        try {
            if (owner instanceof MainMenu) return !((MainMenu) owner).gameOnScreen();
            return false;
        } catch (RuntimeException e) {
            return false;
        }
    }

    // ── simple uses ─────────────────────────────────────────────────────────

    /** One button (OK / Got it). Blocks until closed. */
    static void info(Component anchor, Tone tone, Icon icon, String title, String message, String ok) {
        show(anchor, tone, icon, title, message, null, new String[] {ok == null ? "GOT IT" : ok}, 0, 0);
    }

    /** Two buttons: true if the main one ({@code yes}) was pressed. Blocks until closed. */
    static boolean confirm(Component anchor, Tone tone, Icon icon, String title, String message, String yes, String no) {
        return show(anchor, tone, icon, title, message, null,
                new String[] {no == null ? "CANCEL" : no, yes == null ? "OK" : yes}, 1, 0) == 1;
    }

    /** Client property: an extra that draws itself to any size, so it's scaled with the popup (and shrunk to fit). */
    static final String SCALES = "bigpopup.scalesWithCard";

    /** True if this component sits in a light popup card (so an extra can match its colours). */
    static boolean isLightCard(Component c) {
        for (Component p = c; p != null; p = p.getParent()) if (p instanceof Card) return ((Card) p).light;
        return false;
    }

    /** Extras for one popup (the result window uses these). */
    static final class Options {
        /** An X in the top-right corner (does what Esc does). */
        boolean closeButton;
        /** Per button: its colour (null = grey, except the main one, which gets the popup's colour). */
        Color[] fills;
        /** Asked before a button closes the popup: true keeps it open (e.g. Rematch waits). */
        java.util.function.IntPredicate keepOpen;
        /** Per button: shows a small PAID tag (Scaccomatto Free). */
        boolean[] paid;
        /** Gets a handle to change the buttons while it's open. */
        java.util.function.Consumer<Handle> onOpen;
        /** Opens without the popup sound (the game-over window: the game already made its sound). */
        boolean silent;
        /** Always the light card (null: light over the light screens, dark over the game). */
        Boolean light;
        /** Opens fully at once, no grow/fade (e.g. already there when the loading curtains open). */
        boolean instant;
    }

    /** Changes an open popup's buttons, or closes it (any thread). */
    static final class Handle {
        private final Card card;
        private Handle(Card card) { this.card = card; }

        void setLabel(int i, String text) {
            SwingUtilities.invokeLater(() -> { if (i >= 0 && i < card.buttons.size()) card.buttons.get(i).setLabel(text); });
        }

        void setEnabled(int i, boolean on) {
            SwingUtilities.invokeLater(() -> { if (i >= 0 && i < card.buttons.size()) card.buttons.get(i).setEnabled(on); });
        }

        void setFill(int i, Color fill) {
            SwingUtilities.invokeLater(() -> { if (i >= 0 && i < card.buttons.size()) card.buttons.get(i).setFill(fill); });
        }

        /** Button {@code i} shows {@code text} in {@code fill}, full colour, but can't be pressed any more. */
        void setLocked(int i, String text, Color fill) {
            SwingUtilities.invokeLater(() -> {
                if (i < 0 || i >= card.buttons.size()) return;
                PopButton b = card.buttons.get(i);
                b.setEnabled(true);
                b.setLabel(text);
                b.setFill(fill);
                b.setLocked(true);
            });
        }

        /** Closes it as if button {@code i} had been chosen. */
        void closeWith(int i) {
            SwingUtilities.invokeLater(() -> card.finishWith(i));
        }
    }

    /** The options for the popup being made right now (read once by its card). */
    private static Options pendingOptions;

    /** {@link #show} with extras. */
    static int show(Component anchor, Tone tone, Icon icon, String title, String message, JComponent extra,
                    String[] labels, int primary, int cancel, Options options) {
        if (!SwingUtilities.isEventDispatchThread()) {
            int[] r = {cancel};
            try {
                SwingUtilities.invokeAndWait(() -> r[0] = show(anchor, tone, icon, title, message, extra, labels, primary, cancel, options));
            } catch (Exception ignored) {
            }
            return r[0];
        }
        pendingOptions = options;
        try {
            return show(anchor, tone, icon, title, message, extra, labels, primary, cancel);
        } finally {
            pendingOptions = null;
        }
    }

    /**
     * The general form. {@code labels} left to right; {@code primary} is the coloured one
     * (and Enter), {@code cancel} is what Esc picks (-1: Esc picks nothing and -1 comes back).
     * Returns the index pressed. Blocks.
     */
    static int show(Component anchor, Tone tone, Icon icon, String title, String message, JComponent extra,
                    String[] labels, int primary, int cancel) {
        if (!SwingUtilities.isEventDispatchThread()) {
            int[] r = {cancel};
            try {
                SwingUtilities.invokeAndWait(() -> r[0] = show(anchor, tone, icon, title, message, extra, labels, primary, cancel));
            } catch (Exception ignored) {
            }
            return r[0];
        }
        Window owner = realOwner(anchor == null ? null
                : anchor instanceof Window ? (Window) anchor : SwingUtilities.getWindowAncestor(anchor));
        if (owner == null) {
            for (Window w : Window.getWindows()) if (w.isShowing() && w instanceof Frame) { owner = w; break; }
        }
        Tone t = tone == null ? Tone.PRIMARY : tone;
        Icon i = icon == null ? Icon.NONE : icon;
        // light card over the light screens, dark over the game (unless the caller says)
        pendingLight = pendingOptions != null && pendingOptions.light != null ? pendingOptions.light : lightFor(owner);
        String ti = title == null ? "" : title, me = message == null ? "" : message;
        // part of the app's own window (drawn on its top layer); a separate window only when
        // there's no app window to draw in (e.g. before it has opened)
        if (owner instanceof JFrame && owner.isShowing() && !blockedByWindow(owner)) {
            return InWindow.show((JFrame) owner, t, i, ti, me, extra, labels, primary, cancel);
        }
        return showAsWindow(owner, t, i, ti, me, extra, labels, primary, cancel);
    }

    /**
     * Shows any panel inside the app window with the same open/close effect and shadow as the
     * popups (the Levi card, and the bigger panels). {@code closer[0]} gets the call that
     * closes it. Falls back to nothing shown (returns false) if there's no app window to use.
     */
    static boolean showPanel(Component anchor, JComponent panel, Dimension size, float arc,
                             boolean closeOnOutsideClick, Runnable[] closer) {
        Window owner = realOwner(anchor == null ? null
                : anchor instanceof Window ? (Window) anchor : SwingUtilities.getWindowAncestor(anchor));
        if (!(owner instanceof JFrame) || !owner.isShowing() || blockedByWindow(owner)) return false;
        InWindow.showPanel((JFrame) owner, panel, size, arc, closeOnOutsideClick, closer);
        return true;
    }

    /** A window-popup (like the result window) is up over the app: draw on top of that instead. */
    private static boolean blockedByWindow(Window frame) {
        for (Window w : frame.getOwnedWindows()) {
            // a popup drawn inside the window doesn't block: another one stacks on top of it
            // (it used to make the next popup -- e.g. a friend's challenge over the Account
            // panel -- open as a real, separate window)
            if (w instanceof InDialog && ((InDialog) w).inside()) continue;
            if (w.isShowing() && w instanceof Dialog && ((Dialog) w).isModal()) return true;
        }
        return false;
    }

    /** The card's size: 16:9, 70% of the screen, never bigger than the space it's shown in. */
    private static Dimension cardSize(Rectangle screen, int maxW, int maxH) {
        float w = Math.min(screen.width * 0.70f, screen.height * 0.70f * 16f / 9f);
        w = Math.min(w, Math.min(maxW * 0.96f, maxH * 0.96f * 16f / 9f));
        int cw = Math.max(320, Math.round(w));
        return new Dimension(cw, Math.round(cw * 9f / 16f));
    }

    /** Fallback: its own window (only when the app window isn't there). */
    private static int showAsWindow(Window owner, Tone tone, Icon icon, String title, String message, JComponent extra,
                                    String[] labels, int primary, int cancel) {
        JDialog d = new JDialog(owner, "", Dialog.ModalityType.APPLICATION_MODAL);
        d.setUndecorated(true);
        int[] choice = {cancel};
        Card card = new Card(d::dispose, tone, icon, title, message, extra, labels, primary, cancel, choice);
        if (card.options != null && card.options.silent) d.getRootPane().putClientProperty(PopupSound.SILENT, Boolean.TRUE);
        Rectangle screen = owner != null && owner.getGraphicsConfiguration() != null
                ? owner.getGraphicsConfiguration().getBounds()
                : GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice().getDefaultConfiguration().getBounds();
        Dimension size = cardSize(screen, screen.width, screen.height);
        if (card.compact) {
            int cw = card.compactWidth(screen.width);
            size = new Dimension(cw, card.compactHeight(cw, Math.round(screen.height * 0.9f)));
        }
        card.setOpaque(true);
        card.setBackground(card.compact ? (card.light ? PL_CARD : P_CARD) : card.light ? L_CARD_BOTTOM : CARD_BOTTOM);
        card.setPreferredSize(size);
        d.setContentPane(card);
        d.pack();
        try {
            float arc = card.compact ? d(52) : 56 * size.width / 1344f;
            d.setShape(new RoundRectangle2D.Float(0, 0, size.width, size.height, arc, arc));
        } catch (Exception ignored) {
        }
        d.setLocation(screen.x + (screen.width - size.width) / 2, screen.y + (screen.height - size.height) / 2);
        d.getRootPane().registerKeyboardAction(e -> { choice[0] = cancel; d.dispose(); },
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        d.getRootPane().registerKeyboardAction(e -> card.press(primary),
                KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        d.setVisible(true);
        return choice[0];
    }

    // ── shown inside the app window, with Linux Mint's window effect ────────

    /**
     * The popup drawn on the app window's top layer, so it's part of the game (no separate
     * window). It opens and closes exactly like a window on Linux Mint (Cinnamon's default
     * "traditional" effect): opening grows from 94% to full size while fading in, closing
     * shrinks to 88% while fading out, both from the centre, 0.12 s, ease-out-quad. There's a
     * soft shadow under it and the screen behind isn't darkened. While it's open nothing
     * behind it can be clicked or typed into, and the caller waits for the answer.
     */
    private static final class InWindow extends JComponent {
        // closing is a bit longer and shrinks further than Mint's, so you can see it go
        // (at Mint's 0.12 s it just looked like the panel vanished)
        static final float OPEN_MS = 120f, CLOSE_MS = 220f;
        static final float OPEN_FROM = 0.94f, CLOSE_TO = 0.80f;
        private static final java.util.ArrayDeque<InWindow> OPEN = new java.util.ArrayDeque<>();
        /** Every one on screen (floating corner cards too): each new one goes on top of them all. */
        private static final List<InWindow> ALL = new ArrayList<>();

        /** A small card in a corner (challenge, rematch offer, player card): the game stays usable. */
        private boolean floating() { return host != null && host.dialog.floating; }

        /** A floating card only takes the mouse over itself; everything else goes to the game. */
        @Override
        public boolean contains(int x, int y) {
            if (floating()) return card.isVisible() && card.getBounds().contains(x, y);
            return super.contains(x, y);
        }

        private final JFrame frame;
        private final JComponent card;
        /** Enter (when it's fully open); null = Enter does nothing. */
        private Runnable onEnter;
        /** The card's corner roundness (for its shadow). */
        private float cornerArc = -1f;
        /** A fixed card size (other panels), or null for the 16:9 popup size. */
        private Dimension fixedSize;
        private final int[] choice;
        private final SecondaryLoop loop = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
        private java.awt.image.BufferedImage shot, shadow;
        /** While animating: the card with its shadow as one picture, and what's behind it. */
        private java.awt.image.BufferedImage combo, backdrop;
        private Rectangle backdropArea;
        private int shadowPad;
        private float scale = 1f, alpha = 1f, lift = 0f;
        private boolean animating, closing, finished;
        private Timer anim;
        private Component focusBefore;
        private KeyEventDispatcher keys;
        /** A whole dialog shown in here (see {@link InDialog}), or null for the popups. */
        private Host host;
        /** The app window's own key shortcuts, switched off while a dialog in here takes typing. */
        private final List<Object[]> parked = new ArrayList<>();
        private ComponentAdapter follow;
        /** The soft blur over everything behind (account panels), or null. */
        private Blur blur;
        /** In-place dialogs: distance from the window edges it's anchored to. */
        private Point place;
        private boolean placeRight, placeBottom;

        static int show(JFrame frame, Tone tone, Icon icon, String title, String message, JComponent extra,
                        String[] labels, int primary, int cancel) {
            int[] choice = {cancel};
            InWindow[] self = new InWindow[1];
            Card card = new Card(() -> self[0].close(), tone, icon, title, message, extra, labels, primary, cancel, choice);
            self[0] = new InWindow(frame, card, choice);
            self[0].onEnter = () -> card.press(primary);
            self[0].open(cancel, true);
            return choice[0];
        }

        /**
         * Any panel shown the same way (Mint's open/close effect, shadow, nothing behind it
         * reachable). {@code closer[0]} is filled with the call that closes it. Blocks.
         */
        static void showPanel(JFrame frame, JComponent panel, Dimension size, float arc, boolean closeOnOutsideClick,
                              Runnable[] closer) {
            InWindow[] self = new InWindow[1];
            self[0] = new InWindow(frame, panel, new int[] {-1});
            if (closeOnOutsideClick) {
                self[0].addMouseListener(new MouseAdapter() {
                    @Override public void mousePressed(MouseEvent e) { self[0].close(); }
                });
            }
            self[0].fixedSize = size;
            self[0].cornerArc = arc;
            if (closer != null && closer.length > 0) closer[0] = () -> self[0].close();
            self[0].open(-1, true);
        }

        private InWindow(JFrame frame, JComponent card, int[] choice) {
            this.frame = frame;
            this.card = card;
            this.choice = choice;
            setLayout(null);
            setOpaque(false);
            card.setOpaque(false);
            add(card);
            // everything behind the popup is out of reach while it's open
            MouseAdapter swallow = new MouseAdapter() { };
            addMouseListener(swallow);
            addMouseMotionListener(swallow);
            addMouseWheelListener(e -> { });
            setCursor(Cursor.getDefaultCursor());
            setFocusable(true);
        }

        private void open(int cancel, boolean block) {
            JLayeredPane layers = frame.getLayeredPane();
            if (host != null) {
                fixedSize = host.cardSize(frame, layers);
                cornerArc = host.dialog.inPlace || host.dialog.fullBleed ? host.shapeArc() : 56 * fixedSize.width / 1344f;
                if (!floating()) park(frame.getRootPane());
            }
            Rectangle screen = frame.getGraphicsConfiguration() != null
                    ? frame.getGraphicsConfiguration().getBounds() : new Rectangle(0, 0, layers.getWidth(), layers.getHeight());
            Dimension size = fixedSize != null ? fixedSize : cardSize(screen, layers.getWidth(), layers.getHeight());
            // a plain popup is only as tall as what's in it (no big empty band)
            // (and may grow past 16:9 when what's in it needs the room, up to most of the window)
            if (fixedSize == null && card instanceof Card && ((Card) card).compact) {
                // the redesigned popup: its own width, as tall as what's in it
                Card c = (Card) card;
                int cw = c.compactWidth(layers.getWidth());
                size = new Dimension(cw, c.compactHeight(cw, Math.round(layers.getHeight() * 0.92f)));
                cornerArc = d(52);
            } else if (fixedSize == null && card instanceof Card) {
                int roomH = Math.max(size.height, Math.round(layers.getHeight() * 0.92f));
                size = new Dimension(size.width, ((Card) card).fittedHeight(size.width, size.height, roomH));
            }
            card.setSize(size);
            setBounds(0, 0, layers.getWidth(), layers.getHeight());
            int layer = JLayeredPane.POPUP_LAYER.intValue() + 60 + ALL.size() * 2 + 1;
            // the blur: only over the screen itself, so only when no other panel is open --
            // a panel opening over another one leaves that one (and the blur under it) as they are
            if ((host != null && host.dialog.blurBehind && !floating() || compactCard()) && !anotherOpen()) {
                blur = new Blur(layers);                     // (made before this popup is in the picture)
                blur.covered = () -> animating ? animPane.getBounds() : card.isVisible() ? card.getBounds() : null;
                layers.add(blur, Integer.valueOf(layer - 1));
            }
            layers.add(this, Integer.valueOf(layer));
            ALL.add(this);
            centre();
            card.doLayout();
            card.validate();
            follow = new ComponentAdapter() {
                @Override public void componentResized(ComponentEvent e) {
                    setBounds(0, 0, layers.getWidth(), layers.getHeight());
                    centre();
                }
            };
            layers.addComponentListener(follow);
            focusBefore = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
            if (!floating()) OPEN.push(this);
            keys = floating() ? this::floatingKey : e -> handleKey(e, cancel);
            KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(keys);
            // the app window going away also ends the popup
            addHierarchyListener(e -> {
                if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0 && !isShowing() && !finished) {
                    finish();
                }
            });
            makeShadow();
            lastOpenNanos = System.nanoTime();
            boolean quiet = card instanceof Card && ((Card) card).options != null && ((Card) card).options.silent;
            if (!quiet && (host == null || !Boolean.TRUE.equals(host.root.getClientProperty(PopupSound.SILENT)))) {
                // the popup sound comes half a second after it opens (if it's still open then)
                Timer chime = new Timer(500, e -> { if (!closing && !finished) SoundManager.playExtraSound("popup.wav"); });
                chime.setRepeats(false);
                chime.start();
            }
            Runnable opened = () -> {
                scale = 1f;
                alpha = 1f;
                card.setVisible(true);
                if (floating()) {
                    if (host.dialog.isAutoRequestFocus()) host.focusFirst();   // (the rematch offer never takes the keys)
                } else if (host != null) {
                    host.focusFirst();
                } else {
                    requestFocusInWindow();
                }
                paintNow();
            };
            boolean instant = card instanceof Card && ((Card) card).options != null && ((Card) card).options.instant
                    || host != null && host.dialog.instantOpen;
            if (instant) {
                opened.run();                                       // there at once, no animation
            } else {
                // open: grow from 94% and fade in
                shot = snapshot();
                card.setVisible(false);
                startFrames();
                if (playful() && host != null && host.dialog.riseIn) {
                    // fades in while rising into place; the blur behind comes in exactly as fast
                    float from = Math.max(1f, getHeight() * 0.028f);
                    run(RISE_OPEN_MS, t -> {
                        float q = 1f - t, e = 1f - q * q * q;            // ease-out-cubic
                        scale = 1f;
                        alpha = e;
                        lift = from * (1f - e);
                        blurTo(e);
                    }, () -> {
                        lift = 0f;
                        endFrames();
                        blurTo(1f);
                        opened.run();
                        if (blur != null) blur.repaint();
                    });
                } else if (playful()) {
                    // the account panels: pop in from small, overshooting a touch and springing
                    // back (no long fade); the blur behind comes in in step with it
                    run(PLAY_OPEN_MS, t -> {
                        scale = 0.78f + 0.22f * backOut(t, 2.4f);
                        alpha = Math.min(1f, t / 0.28f);
                        blurTo(t * t * (3f - 2f * t));
                    }, () -> {
                        endFrames();
                        blurTo(1f);
                        opened.run();
                        if (blur != null) blur.repaint();
                    });
                } else run(OPEN_MS, t -> {
                    float e = 1f - (1f - t) * (1f - t);             // ease-out-quad
                    scale = OPEN_FROM + (1f - OPEN_FROM) * e;
                    alpha = e;
                }, () -> {
                    endFrames();
                    opened.run();
                });
            }
            if (block) loop.enter();                                // waits here, the app keeps running
        }

        /** Is some other panel open (not just finishing closing)? */
        private static boolean anotherOpen() {
            for (InWindow w : ALL) if (!w.closing && !w.finished) return true;
            return false;
        }

        /** A dialog in here changed size (packed again): the card follows. */
        void refit() {
            if (host == null || finished) return;
            JLayeredPane layers = frame.getLayeredPane();
            Dimension size = host.cardSize(frame, layers);
            Rectangle was = card.getBounds();
            if (!size.equals(card.getSize())) {
                fixedSize = size;
                cornerArc = host.dialog.inPlace || host.dialog.fullBleed ? host.shapeArc() : 56 * size.width / 1344f;
                card.setSize(size);
                centre();
                // the soft shadow is costly to make: while the card keeps changing size (growing
                // smoothly to a new page) the old one is stretched to fit, and it's made afresh
                // once the size settles
                if (!animating) {
                    if (shadow == null) makeShadow();
                    else {
                        if (reshadow == null) {
                            reshadow = new Timer(140, e -> { if (!finished && !animating) { makeShadow(); repaint(); } });
                            reshadow.setRepeats(false);
                        }
                        reshadow.restart();
                    }
                }
            }
            card.doLayout();
            card.validate();
            // only where the card was and is now (not the whole window)
            Rectangle r = was.union(card.getBounds());
            r.grow(shadowPad + 8, shadowPad + 8);
            repaint(r);
        }

        private Timer reshadow;

        /** Switches off the app window's shortcut keys (they'd fire while typing in the dialog). */
        private void park(Component c) {
            if (c == this) return;
            if (c instanceof JComponent) {
                JComponent jc = (JComponent) c;
                InputMap m = jc.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
                KeyStroke[] all = m == null ? null : m.allKeys();
                if (all != null && all.length > 0) {
                    parked.add(new Object[] {jc, m});
                    jc.setInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW, new ComponentInputMap(jc));
                }
            }
            if (c instanceof Container) for (Component k : ((Container) c).getComponents()) park(k);
        }

        private void unpark() {
            for (int i = parked.size() - 1; i >= 0; i--) {
                Object[] p = parked.get(i);
                try {
                    ((JComponent) p[0]).setInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW, (InputMap) p[1]);
                } catch (RuntimeException ignored) {
                }
            }
            parked.clear();
        }

        static final float PLAY_OPEN_MS = 340f, PLAY_CLOSE_MS = 230f;
        static final float RISE_OPEN_MS = 300f;

        /** The account panels open and close the playful way. */
        private boolean playful() {
            return host != null && host.dialog.fullBleed && !floating() || compactCard();
        }

        /** The redesigned message / question popup: pops in like the account panels, blur behind. */
        private boolean compactCard() { return card instanceof Card && ((Card) card).compact; }

        private static float backOut(float p, float c1) {
            float c3 = c1 + 1f, q = p - 1f;
            return 1f + c3 * q * q * q + c1 * q * q;
        }

        /** The blur behind, set in step with the card's own frames. */
        private void blurTo(float a) {
            if (blur == null) return;
            if (animating) blur.setAlphaQuiet(a);           // (the frames draw it)
            else { blur.setAlphaQuiet(a); blur.repaint(); }
        }

        /** Closes with the shrink-and-fade, then hands the answer back. */
        void close() {
            if (closing || finished) return;
            closing = true;
            if (anim != null) anim.stop();
            if (animating) endFrames();              // closed while still opening: carry on from here
            makeShadow();
            shot = snapshot();
            card.setVisible(false);
            startFrames();
            float fromScale = scale, fromAlpha = alpha;
            if (playful() && host != null && host.dialog.riseIn) {
                // the opening played backwards: fades out sinking back down, the blur clearing
                // exactly as fast
                float fromBlur = blur == null ? 0f : blur.alpha, fromLift = lift;
                float to = Math.max(1f, getHeight() * 0.028f);
                run(RISE_OPEN_MS, t -> {
                    float e = t * t * t;                             // ease-in-cubic (open's ease-out, reversed)
                    scale = 1f;
                    alpha = fromAlpha * (1f - e);
                    lift = fromLift + (to - fromLift) * e;
                    blurTo(fromBlur * (1f - e));
                }, this::finish);
                return;
            }
            if (playful()) {
                // a little puff up first, then it zips away small (picking up speed); the blur
                // clears in step
                float fromBlur = blur == null ? 0f : blur.alpha;
                run(PLAY_CLOSE_MS, t -> {
                    if (t < 0.22f) {
                        float p = t / 0.22f;
                        scale = fromScale + 0.04f * (float) Math.sin(p * Math.PI / 2);
                    } else {
                        float p = (t - 0.22f) / 0.78f;
                        scale = (fromScale + 0.04f) + (0.6f - fromScale - 0.04f) * p * p;
                    }
                    alpha = fromAlpha * (1f - (float) Math.pow(Math.max(0f, (t - 0.25f) / 0.75f), 1.4));
                    blurTo(fromBlur * (1f - t));
                }, this::finish);
                return;
            }
            run(CLOSE_MS, t -> {
                float e = 1f - (1f - t) * (1f - t);                 // ease-out-quad: shrinks right away
                scale = fromScale + (CLOSE_TO - fromScale) * e;
                // the fade lags behind the shrink a little, so it's seen getting smaller first
                alpha = fromAlpha * (1f - (float) Math.pow(t, 1.6));
            }, this::finish);
        }

        private void finish() {
            if (finished) return;
            finished = true;
            if (anim != null) anim.stop();
            KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(keys);
            OPEN.remove(this);
            ALL.remove(this);
            Container p = getParent();
            if (p != null) {
                Rectangle r = getBounds();
                p.remove(this);
                p.repaint(r.x, r.y, r.width, r.height);
            }
            if (follow != null) frame.getLayeredPane().removeComponentListener(follow);
            if (blur != null) {
                if (blur.alpha > 0.01f) blur.fade(false);            // (closed some other way: it clears now)
                else blur.gone();
            }
            unpark();
            boolean hadKeys = false;
            Component f = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
            if (f != null && SwingUtilities.isDescendingFrom(f, this)) hadKeys = true;
            if (host != null) host.done();
            // give the keys back -- a floating card that never took them leaves them alone
            if ((!floating() || hadKeys) && focusBefore != null && focusBefore.isShowing()) focusBefore.requestFocusInWindow();
            loop.exit();
        }

        /**
         * Keys while a floating card has them (it was clicked or opened with them): its own
         * shortcuts (Esc to close...) come first; nothing else is held back from the game.
         */
        private boolean floatingKey(KeyEvent e) {
            if (finished || e.getID() != KeyEvent.KEY_PRESSED) return false;
            Component src = e.getComponent();
            if (src == null || !SwingUtilities.isDescendingFrom(src, card)) return false;
            KeyStroke ks = KeyStroke.getKeyStrokeForEvent(e);
            InputMap im = host.root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
            Object name = im == null ? null : im.get(ks);
            javax.swing.Action a = name == null ? null : host.root.getActionMap().get(name);
            if (a == null || !a.isEnabled()) return false;
            a.actionPerformed(new java.awt.event.ActionEvent(host.root, java.awt.event.ActionEvent.ACTION_PERFORMED, null));
            return true;
        }

        private boolean handleKey(KeyEvent e, int cancel) {
            if (OPEN.peek() != this || finished) return false;
            Window w = SwingUtilities.getWindowAncestor(this);
            Component src = e.getComponent();
            Window srcWin = src instanceof Window ? (Window) src : src == null ? null : SwingUtilities.getWindowAncestor(src);
            if (srcWin != w) return false;                         // another window's keys are its own
            if (host != null) {
                // Esc closes a panel in here (Import PGN and the rest): its own Esc binding
                // never fires once it's drawn inside the app window. Not the promotion picker,
                // which sits in place and needs an answer.
                if (e.getID() == KeyEvent.KEY_PRESSED && e.getKeyCode() == KeyEvent.VK_ESCAPE
                        && !closing && !host.dialog.inPlace) {
                    SoundManager.playExtraSound(SoundManager.BACK);
                    host.dialog.dispose();
                    return true;
                }
                // a dialog in here: its own keys (Enter, typing) work as they always did
                if (src != null && SwingUtilities.isDescendingFrom(src, card)) return false;
                if (e.getID() == KeyEvent.KEY_PRESSED && !closing && !animating) host.focusFirst();
                return true;
            }
            if (e.getID() == KeyEvent.KEY_PRESSED && !closing) {
                if (e.getKeyCode() == KeyEvent.VK_ESCAPE) {             // even while it's still opening
                    choice[0] = cancel;
                    close();
                    return true;
                }
                if (e.getKeyCode() == KeyEvent.VK_ENTER && !animating && onEnter != null) {
                    onEnter.run();
                    return true;
                }
            }
            // typing into something inside the popup is fine; everything else stops here
            return !(src != null && SwingUtilities.isDescendingFrom(src, card));
        }

        /**
         * Before the animation: the card and its shadow merged into one picture, and a picture
         * of the window behind. Each frame is then just two quick draws, so the 0.12 s plays
         * at full speed even on a slow computer.
         */
        private void startFrames() {
            int w = card.getWidth() + shadowPad * 2, h = card.getHeight() + shadowPad * 2;
            GraphicsConfiguration gc = getGraphicsConfiguration();
            combo = gc != null ? gc.createCompatibleImage(w, h, Transparency.TRANSLUCENT)
                    : new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = combo.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setComposite(AlphaComposite.Src);
            if (shadow != null) g.drawImage(shadow, 0, 0, null);
            g.setComposite(AlphaComposite.SrcOver);
            if (shot != null) g.drawImage(shot, shadowPad, shadowPad, null);
            g.dispose();
            // the part of the window behind that the animation covers (this popup left out), drawn once
            JLayeredPane layers = frame.getLayeredPane();
            if (playful() && blur != null && blur.sharp != null) {
                // the whole window each frame: the sharp picture, the blur coming (or going) in
                // step, and the card -- so the three never drift apart
                backdropArea = new Rectangle(0, 0, layers.getWidth(), layers.getHeight());
                backdrop = blur.sharp;
                animating = true;
                animPane.setBounds(backdropArea);
                add(animPane, 0);
                return;
            }
            Rectangle area = card.getBounds();
            area.grow(shadowPad + 4, shadowPad + 4);
            area = area.intersection(new Rectangle(0, 0, layers.getWidth(), layers.getHeight()));
            backdropArea = area;
            int lw = Math.max(1, area.width), lh = Math.max(1, area.height);
            backdrop = gc != null ? gc.createCompatibleImage(lw, lh, Transparency.OPAQUE)
                    : new java.awt.image.BufferedImage(lw, lh, java.awt.image.BufferedImage.TYPE_INT_RGB);
            Graphics2D b = backdrop.createGraphics();
            b.setColor(frame.getContentPane().getBackground() != null ? frame.getContentPane().getBackground() : Color.BLACK);
            b.fillRect(0, 0, lw, lh);
            b.translate(-area.x, -area.y);
            b.clipRect(area.x, area.y, area.width, area.height);
            // everything in the window under this popup, bottom layer first (this popup and any
            // popup above it left out)
            Component[] kids = layers.getComponents();
            for (int i = kids.length - 1; i >= 0; i--) {
                Component c = kids[i];
                if (c == this || c == blur || !c.isVisible() || c.getWidth() <= 0 || c.getHeight() <= 0) continue;
                if (c instanceof InWindow && layers.getLayer(c) >= layers.getLayer(this)) continue;
                Graphics2D cg = (Graphics2D) b.create(c.getX(), c.getY(), c.getWidth(), c.getHeight());
                try {
                    c.printAll(cg);
                } catch (RuntimeException ex) {
                    System.err.println("Popup backdrop: " + ex);
                } finally {
                    cg.dispose();
                }
            }
            b.dispose();
            animating = true;
            // while it moves, one solid pane over just the animated area draws every frame
            // (so nothing underneath has to be redrawn each frame); this layer stays full size
            // and keeps catching clicks everywhere else
            animPane.setBounds(area);
            add(animPane, 0);
        }

        private void endFrames() {
            animating = false;
            remove(animPane);
            combo = null;
            backdrop = null;
            shot = null;
        }

        private void centre() {
            if (host != null && host.dialog.inPlace) {
                if (place == null) {
                    // where the dialog was put on the screen; remembered as a distance from the
                    // nearest window edges, so a corner card stays in its corner if the window
                    // is resized
                    Point p = host.dialog.getLocation();
                    Rectangle v = host.visible();
                    p.translate(v.x, v.y);
                    SwingUtilities.convertPointFromScreen(p, frame.getLayeredPane());
                    int w = Math.max(1, getWidth()), h = Math.max(1, getHeight());
                    placeRight = p.x + card.getWidth() / 2 > w / 2;
                    placeBottom = p.y + card.getHeight() / 2 > h / 2;
                    place = new Point(placeRight ? w - p.x - card.getWidth() : p.x,
                            placeBottom ? h - p.y - card.getHeight() : p.y);
                }
                int x = placeRight ? getWidth() - place.x - card.getWidth() : place.x;
                int y = placeBottom ? getHeight() - place.y - card.getHeight() : place.y;
                x = Math.max(0, Math.min(getWidth() - card.getWidth(), x));
                y = Math.max(0, Math.min(getHeight() - card.getHeight(), y));
                card.setLocation(x, y);
                return;
            }
            card.setLocation((getWidth() - card.getWidth()) / 2, (getHeight() - card.getHeight()) / 2);
        }

        private interface Step { void at(float t); }

        private void run(float ms, Step step, Runnable done) {
            if (anim != null) anim.stop();
            step.at(0f);
            paintNow();
            long start = System.nanoTime();         // after the first frame is up: the full 0.12 s plays
            anim = new Timer(6, null);
            anim.setCoalesce(true);
            anim.addActionListener(e -> {
                float t = Math.min(1f, (System.nanoTime() - start) / 1_000_000f / ms);
                step.at(t);
                paintNow();
                if (t >= 1f) {
                    ((Timer) e.getSource()).stop();
                    done.run();
                }
            });
            anim.start();
        }

        /** This frame now (just the card and its shadow), not whenever Swing gets to it. */
        private void paintNow() {
            if (animating && animPane.getParent() == this) {
                if (animPane.isShowing()) {
                    animPane.paintImmediately(0, 0, animPane.getWidth(), animPane.getHeight());
                    // push the frame to the screen now: on Linux the frames can otherwise be
                    // held back and shown all at once, so the animation is never seen
                    Toolkit.getDefaultToolkit().sync();
                } else {
                    animPane.repaint();
                }
                return;
            }
            Rectangle r = card.getBounds();
            r.grow(shadowPad + 4, shadowPad + 4);
            if (isShowing()) paintImmediately(r);
            else repaint(r);
        }

        /** Draws the animation frames: what's behind, then the card and its shadow, grown/faded. */
        private final JComponent animPane = new JComponent() {
            { setOpaque(true); }
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0.create();
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                if (blur != null && blur.live()) {
                    // over the turning picture: everything live, the picture blurring in step
                    // (no still snapshot of it, so it never jumps)
                    Graphics2D lg = (Graphics2D) g.create();
                    lg.translate(-getX(), -getY());
                    blur.paintLiveFrame(lg);
                    lg.dispose();
                } else {
                    if (backdrop != null) g.drawImage(backdrop, 0, 0, null);
                    if (blur != null) blur.paintPart(g, getBounds());      // the blur, as far as it's in now
                }
                if (combo != null) {
                    Rectangle c = card.getBounds();
                    float cx = c.x + c.width / 2f - getX(), cy = c.y + c.height / 2f - getY();
                    g.translate(cx, cy + lift);
                    g.scale(scale, scale);
                    g.translate(-cx, -cy);
                    if (alpha < 1f) g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, alpha)));
                    g.drawImage(combo, c.x - getX() - shadowPad, c.y - getY() - shadowPad, null);
                }
                g.dispose();
            }
        };

        /** The card as one picture, for the animation (so it moves as a single smooth piece). */
        private java.awt.image.BufferedImage snapshot() {
            GraphicsConfiguration gc = getGraphicsConfiguration();
            int w = Math.max(1, card.getWidth()), h = Math.max(1, card.getHeight());
            java.awt.image.BufferedImage img = gc != null ? gc.createCompatibleImage(w, h, Transparency.TRANSLUCENT)
                    : new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = img.createGraphics();
            boolean was = card.isVisible();
            card.setVisible(true);
            card.printAll(g);
            card.setVisible(was);
            g.dispose();
            return img;
        }

        private static java.awt.image.BufferedImage cachedShadow;
        private static int cachedShadowW, cachedShadowH;
        private static float cachedShadowArc;

        /**
         * A soft shadow under the card (like a window's): the card's shape, blurred, a little
         * below it. Made small and blurred, then stretched when drawn -- cheap, and smooth.
         * Kept for the next popup of the same size.
         */
        private void makeShadow() {
            if (host != null && host.dialog.noShadow) {
                shadow = null;
                return;
            }
            // a small thing kept in place gets the same soft shadow as a full-size popup
            float u = host != null && host.dialog.inPlace
                    ? Math.max(0.6f, frame.getLayeredPane().getWidth() * 0.7f / 1344f) : card.getWidth() / 1344f;
            shadowPad = Math.round(60 * u);
            int w = card.getWidth() + shadowPad * 2, h = card.getHeight() + shadowPad * 2;
            if (cachedShadow != null && cachedShadowW == w && cachedShadowH == h && cachedShadowArc == cornerArc) {
                shadow = cachedShadow;
                return;
            }
            int k = 4;                                              // work at a quarter size
            int sw = Math.max(1, w / k), sh = Math.max(1, h / k);
            java.awt.image.BufferedImage small = new java.awt.image.BufferedImage(sw, sh, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = small.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new Color(0, 0, 0, 96));
            float arc = (cornerArc >= 0 ? cornerArc : 56 * u) / k;
            int top = host != null ? host.dialog.shadowTop : 0;
            g.fill(new RoundRectangle2D.Float(shadowPad / (float) k, (shadowPad + top + 12 * u) / k,
                    card.getWidth() / (float) k, (card.getHeight() - top) / (float) k, arc, arc));
            g.dispose();
            // blur radius in the small picture: wide enough to be soft, small enough that it
            // fades to nothing well inside the picture's edges
            int r = Math.max(2, Math.round(3.4f * u));
            for (int pass = 0; pass < 3; pass++) small = boxBlur(small, r);
            // stretched to full size once, so each popup just copies it
            GraphicsConfiguration gc = getGraphicsConfiguration();
            java.awt.image.BufferedImage full = gc != null ? gc.createCompatibleImage(w, h, Transparency.TRANSLUCENT)
                    : new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            Graphics2D fg = full.createGraphics();
            fg.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            fg.drawImage(small, 0, 0, w, h, null);
            fg.dispose();
            shadow = full;
            cachedShadow = full;
            cachedShadowW = w;
            cachedShadowH = h;
            cachedShadowArc = cornerArc;
        }

        private static java.awt.image.BufferedImage boxBlur(java.awt.image.BufferedImage src, int r) {
            int w = src.getWidth(), h = src.getHeight();
            int[] in = src.getRGB(0, 0, w, h, null, 0, w), tmp = new int[w * h], out = new int[w * h];
            int n = r * 2 + 1;
            for (int y = 0; y < h; y++) {                          // across (only the alpha matters)
                int sum = 0;
                for (int x = -r; x <= r; x++) sum += in[y * w + Math.max(0, Math.min(w - 1, x))] >>> 24;
                for (int x = 0; x < w; x++) {
                    tmp[y * w + x] = (sum / n) << 24;
                    sum += (in[y * w + Math.min(w - 1, x + r + 1)] >>> 24) - (in[y * w + Math.max(0, x - r)] >>> 24);
                }
            }
            for (int x = 0; x < w; x++) {                          // and down
                int sum = 0;
                for (int y = -r; y <= r; y++) sum += tmp[Math.max(0, Math.min(h - 1, y)) * w + x] >>> 24;
                for (int y = 0; y < h; y++) {
                    out[y * w + x] = (sum / n) << 24;
                    sum += (tmp[Math.min(h - 1, y + r + 1) * w + x] >>> 24) - (tmp[Math.max(0, y - r) * w + x] >>> 24);
                }
            }
            java.awt.image.BufferedImage dst = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            dst.setRGB(0, 0, w, h, out, 0, w);
            return dst;
        }

        @Override
        protected void paintComponent(Graphics g0) {
            if (finished) return;
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            Rectangle c = card.getBounds();
            float cx = c.x + c.width / 2f, cy = c.y + c.height / 2f;
            if (animating) {                          // the anim pane draws everything then
                g.dispose();
                return;
            }
            g.translate(cx, cy + lift);
            g.scale(scale, scale);
            g.translate(-cx, -cy);
            if (alpha < 1f) g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, alpha)));
            if (shadow != null) {             // (stretched while the card is changing size)
                int sw = c.width + shadowPad * 2, sh = c.height + shadowPad * 2;
                if (shadow.getWidth() == sw && shadow.getHeight() == sh) g.drawImage(shadow, c.x - shadowPad, c.y - shadowPad, null);
                else g.drawImage(shadow, c.x - shadowPad, c.y - shadowPad, sw, sh, null);
            }
            if (animating && shot != null) g.drawImage(shot, c.x, c.y, null);
            g.dispose();
        }
    }

    /**
     * Draws one popup off-screen soon after the app starts, so the fonts, pictures and code it
     * needs are all ready and the first real popup opens as quickly as every later one.
     */
    static void warmUp() {
        SwingUtilities.invokeLater(() -> {
            try {
                Card c = new Card(() -> { }, Tone.PRIMARY, Icon.RESET, "Reset board",
                        "This ends the current game and sets up a new one.", null,
                        new String[] {"Cancel", "Reset"}, 1, 0, new int[] {0});
                c.setSize(1344, 756);
                c.doLayout();
                java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(
                        1344, 756, java.awt.image.BufferedImage.TYPE_INT_ARGB);
                Graphics2D g = img.createGraphics();
                c.printAll(g);
                g.dispose();
            } catch (RuntimeException ignored) {
            }
        });
    }

    /** A one-button note's colour from its title: problems red, good news green, the rest purple. */
    static Tone toneFor(String title) {
        Icon i = iconFor(title, false);
        if (i == Icon.WARNING) return Tone.DANGER;
        if (i == Icon.CHECK) return Tone.SUCCESS;
        return Tone.PRIMARY;
    }

    /** Picks a badge from a popup's title, for the many places that only give a title. */
    static Icon iconFor(String title, boolean danger) {
        String t = title == null ? "" : title.toLowerCase();
        if (t.contains("reset")) return Icon.RESET;
        if (t.contains("exit") || t.contains("leav") || t.contains("quit") || t.contains("sign out")) return Icon.EXIT;
        if (t.contains("resign")) return Icon.FLAG;
        if (t.contains("draw")) return Icon.DRAW;
        if (t.contains("take back") || t.contains("takeback") || t.contains("undo")) return Icon.UNDO;
        if (t.contains("checkmate") || t.contains("game over") || t.contains("win")) return Icon.TROPHY;
        if (t.contains("error") || t.contains("couldn't") || t.contains("can't") || t.contains("failed")
                || t.contains("lost") || t.contains("unavailable") || t.contains("off")) return Icon.WARNING;
        if (t.contains("success") || t.contains("thanks") || t.contains("copied")) return Icon.CHECK;
        if (t.endsWith("?")) return danger ? Icon.WARNING : Icon.QUESTION;
        return danger ? Icon.WARNING : Icon.INFO;
    }

    // ── the card ────────────────────────────────────────────────────────────

    private static final class Card extends JPanel {
        private final Runnable closer;
        private final Tone tone;
        private final Icon icon;
        private final String title;
        private final MessageText text;
        private final JScrollPane scroll;
        private final JComponent extra;
        private final List<PopButton> buttons = new ArrayList<>();
        private final int primary, cancel;
        private final int[] choice;
        private final Options options;
        private final JComponent closeX;
        /** The light look (see {@link #lightFor}). */
        final boolean light = pendingLight;
        /** The redesigned popup (everything but a scaling extra, like the old result window). */
        final boolean compact;

        Card(Runnable closer, Tone tone, Icon icon, String title, String message, JComponent extra,
             String[] labels, int primary, int cancel, int[] choice) {
            super(null);
            this.options = pendingOptions;
            pendingOptions = null;
            this.closer = closer;
            this.tone = tone;
            this.icon = icon;
            this.title = title;
            this.extra = extra;
            this.compact = !(extra != null && Boolean.TRUE.equals(extra.getClientProperty(SCALES)));
            this.primary = primary;
            this.cancel = cancel;
            this.choice = choice;
            setOpaque(false);
            text = new MessageText(message);
            scroll = new JScrollPane(text, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                    ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
            scroll.setBorder(null);
            scroll.setOpaque(false);
            scroll.getViewport().setOpaque(false);
            scroll.getVerticalScrollBar().setUnitIncrement(24);
            scroll.getVerticalScrollBar().setOpaque(false);
            scroll.getVerticalScrollBar().setPreferredSize(new Dimension(12, 10));
            scroll.getVerticalScrollBar().setUI(new ThinBar(light));
            add(scroll);
            if (extra != null) add(extra);
            for (int i = 0; i < labels.length; i++) {
                final int idx = i;
                Color fill = options != null && options.fills != null && i < options.fills.length && options.fills[i] != null
                        ? options.fills[i] : (i == primary ? accentFor(tone) : null);
                PopButton b = new PopButton(labels[i], fill, () -> press(idx));
                b.paid = options != null && options.paid != null && i < options.paid.length && options.paid[i];
                buttons.add(b);
                add(b);
            }
            if (options != null && options.closeButton) {
                closeX = new AnalysisTheme.CloseButton(light, "Close", () -> finishWith(cancel));
                add(closeX);
            } else {
                closeX = null;
            }
            if (options != null && options.onOpen != null) options.onOpen.accept(new Handle(this));
        }

        private boolean closingSoon;

        void press(int idx) {
            if (closingSoon) return;
            if (idx >= 0 && idx < buttons.size() && buttons.get(idx).locked) return;   // (Enter on a locked one)
            String label = idx >= 0 && idx < buttons.size() ? buttons.get(idx).label : "";
            SoundManager.playExtraSound(SoundManager.clickFor(label));          // Cancel sounds like Back
            if (options != null && options.keepOpen != null && options.keepOpen.test(idx)) return;
            choice[0] = idx;
            // the click sound gets going first: starting the close animation in the same
            // instant (it redraws the whole window) made the click stutter into what
            // sounded like two clicks
            closingSoon = true;
            if (idx >= 0 && idx < buttons.size()) buttons.get(idx).shine();
            Timer later = new Timer(110, e -> closer.run());
            later.setRepeats(false);
            later.start();
        }

        /** Closes with this answer (no click sound: whatever asked for it already made one). */
        void finishWith(int idx) {
            choice[0] = idx;
            closer.run();
        }

        private float u() { return getWidth() / 1344f; }

        /**
         * How tall the card needs to be at width {@code w}: title, message (and extra) and
         * buttons with comfortable gaps -- never taller than {@code maxH}. The result window
         * (players' pictures) keeps its full size.
         */
        int fittedHeight(int w, int maxH, int roomH) {
            if (compact) return compactHeight(w, roomH);
            setSize(w, maxH);
            if (hero()) return maxH;
            float u = u();
            int textW = Math.round(w * 0.78f);
            text.layoutFor(textW, MESSAGE_SIZE * u);
            float textH = text.hasText() ? text.contentHeight() : 0;
            Dimension ep = extra == null ? new Dimension(0, 0) : extra.getPreferredSize();
            float between = extra != null && text.hasText() ? 26 * u : 0;
            float gap = 58 * u;
            badgeScale = 1f;
            float need = titleBottom() + gap + textH + between + ep.height + gap + 84 * u + buttonH();
            return Math.min(roomH, Math.max(Math.round(w * 0.32f), Math.round(need)));
        }

        private static final float MESSAGE_SIZE = 40;

        // where things go (all from the card's width)
        /** 1 = full badge; smaller when the content needs the room (0 = no badge). */
        private float badgeScale = 1f;

        private float badgeD() { return icon == Icon.NONE ? 0 : 150 * u() * badgeScale; }
        private float badgeY() { return 92 * u() * Math.max(0.55f, badgeScale); }
        /** The result window (players' pictures): title and line under it a bit bigger and higher. */
        private boolean hero() { return extra != null && Boolean.TRUE.equals(extra.getClientProperty(SCALES)); }
        private float titleSize() { return (hero() ? 96 : 84) * u(); }
        private float titleBaseline() {
            if (hero() && (icon == Icon.NONE || badgeScale <= 0f)) return 168 * u();
            return icon == Icon.NONE || badgeScale <= 0f ? 190 * u() : badgeY() + badgeD() + 118 * u();
        }
        private float buttonH() { return 112 * u(); }
        private float buttonsTop() { return getHeight() - 84 * u() - buttonH(); }

        private Font titleFont() {
            Font f = MainMenu.variantDisplayFont(titleSize());
            FontMetrics fm = getFontMetrics(f);
            float max = getWidth() * 0.86f;
            if (fm.stringWidth(title.toUpperCase()) > max) {
                f = f.deriveFont(f.getSize2D() * max / fm.stringWidth(title.toUpperCase()));
            }
            return f;
        }

        private float titleBottom() {
            Font f = titleFont();
            Rectangle2D b = f.createGlyphVector(getFontMetrics(f).getFontRenderContext(),
                    title.isEmpty() ? "A" : title.toUpperCase()).getVisualBounds();
            return titleBaseline() + (float) (b.getY() + b.getHeight());
        }

        @Override
        public void doLayout() {
            if (compact) { compactLayout(); return; }
            float u = u();
            int w = getWidth();
            // buttons
            int n = buttons.size();
            float gap = 32 * u;
            float bw = n <= 2 ? 470 * u : (w * 0.90f - gap * (n - 1)) / n;
            float total = bw * n + gap * (n - 1);
            float x = (w - total) / 2f;
            int by = Math.round(buttonsTop());
            if (closeX != null) {
                int d = Math.round(64 * u), m = Math.round(28 * u);
                closeX.setBounds(w - m - d, m, d, d);
            }
            for (PopButton b : buttons) {
                b.setFont(MainMenu.variantDisplayFont(44 * u));
                b.setBounds(Math.round(x), by, Math.round(bw), Math.round(buttonH()));
                x += bw + gap;
            }
            // message (+ extra): the block sits halfway between the title and the buttons
            int textW = Math.round(w * 0.78f);
            text.layoutFor(textW, (hero() ? 40 : MESSAGE_SIZE) * u);
            boolean scales = extra != null && Boolean.TRUE.equals(extra.getClientProperty(SCALES));
            Dimension ep = extra == null ? new Dimension(0, 0) : extra.getPreferredSize();
            float es = scales ? u : 1f;
            int extraH = Math.round(ep.height * es);
            int extraW = Math.min(textW, Math.round(ep.width * es));
            float between = extra != null && text.hasText() ? (scales ? 12 : 26) * u : 0;
            // a scaling extra (the players' pictures) gets the room the side margins would take
            float padTop = (scales ? 20 : 34) * u, padBottom = (scales ? 14 : 34) * u;
            float textH = text.hasText() ? text.contentHeight() : 0;
            if (scales && ep.height > 0) {
                // it shrinks to fit rather than pushing the words out of sight
                float room = buttonsTop() - padBottom - (titleBottom() + padTop) - textH - between;
                if (extraH > room) {
                    es = Math.max(0.35f * u, room / ep.height);
                    extraH = Math.round(ep.height * es);
                    extraW = Math.min(textW, Math.round(ep.width * es));
                }
            }
            // not enough room: the badge gets smaller (or goes) before anything has to scroll
            badgeScale = 1f;
            for (float s : new float[] {1f, 0.7f, 0.45f, 0f}) {
                badgeScale = s;
                if (buttonsTop() - padBottom - (titleBottom() + padTop) >= textH + between + extraH) break;
            }
            float top = titleBottom() + padTop, bottom = buttonsTop() - padBottom;
            float avail = Math.max(10, bottom - top);
            if (textH + between + extraH > avail) {
                // a bit smaller first; still too long: it scrolls
                text.layoutFor(textW, 32 * u);
                textH = text.contentHeight();
            }
            float textBox = Math.min(textH, Math.max(0, avail - between - extraH));
            // the visible middle of the block (top of the first line's letters to the bottom
            // of the last line, or of the extra) lands exactly halfway between title and buttons
            float gapMid = (titleBottom() + buttonsTop()) / 2f;
            float y0;
            if (textBox < textH) {
                y0 = top;                                   // too long: it scrolls from the top
            } else {
                float vTop = text.hasText() ? text.visualTop() : 0;
                float vBottom = extra != null ? textBox + between + extraH : text.visualBottom();
                y0 = gapMid - (vTop + vBottom) / 2f;
            }
            scroll.setBounds((w - textW) / 2, Math.round(y0), textW, Math.round(textBox));
            text.setPreferredSize(new Dimension(textW, Math.round(textH)));
            scroll.setVisible(text.hasText());
            if (extra != null) {
                extra.setBounds((w - extraW) / 2, Math.round(y0 + textBox + between), extraW, extraH);
                extra.invalidate();
                extra.validate();
            }
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            if (compact) { compactPaint(g); g.dispose(); return; }
            int w = getWidth(), h = getHeight();
            float u = u();
            float arc = 56 * u;
            RoundRectangle2D card = new RoundRectangle2D.Float(0, 0, w, h, arc, arc);
            if (isOpaque()) {                    // as its own window: the corners are cut by the window shape
                g.setColor(light ? L_CARD_BOTTOM : CARD_BOTTOM);
                g.fillRect(0, 0, w, h);
            }
            g.setPaint(new GradientPaint(0, 0, light ? L_CARD_TOP : CARD_TOP, 0, h, light ? L_CARD_BOTTOM : CARD_BOTTOM));
            g.fill(card);
            // (no coloured glow behind the top any more: plain card)
            Color c = tone.color;
            g.setStroke(new BasicStroke(2f * u));
            g.setColor(light ? L_CARD_EDGE : CARD_EDGE);
            g.draw(new RoundRectangle2D.Float(u, u, w - 2 * u, h - 2 * u, arc, arc));

            float mid = w / 2f;
            if (icon != Icon.NONE && badgeScale > 0f) {
                float bd = badgeD(), by = badgeY();
                g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 40));
                g.fill(new Ellipse2D.Float(mid - bd / 2 - 14 * u, by - 14 * u, bd + 28 * u, bd + 28 * u));
                g.setColor(c);
                g.fill(new Ellipse2D.Float(mid - bd / 2, by, bd, bd));
                drawIcon(g, icon, mid, by + bd / 2, bd, u);
            }
            if (!title.isEmpty()) {
                g.setFont(titleFont());
                g.setColor(light ? L_TITLE : TITLE);
                String t = title.toUpperCase();
                FontMetrics fm = g.getFontMetrics();
                g.drawString(t, mid - fm.stringWidth(t) / 2f, titleBaseline());
            }
            // (Enter and Esc still work -- they're just not written under the buttons)
            g.dispose();
        }

        // ── the redesigned card ──────────────────────────────────────────────

        // after the card lands: the icon tile drops in (and wobbles; a red one shakes),
        // then the words and buttons rise in a few steps
        private long introStart;
        private javax.swing.Timer introTimer;

        private float introMs() {
            if (introStart == 0) {
                if (isPaintingForPrint() || !isShowing()) return 0f;
                introStart = System.nanoTime();
                introTimer = new javax.swing.Timer(15, e -> {
                    repaint();
                    if (introPeek() > 1100) ((javax.swing.Timer) e.getSource()).stop();
                });
                introTimer.setCoalesce(true);
                introTimer.start();
            }
            return introPeek();
        }

        private float introPeek() { return introStart == 0 ? 0f : (System.nanoTime() - introStart) / 1e6f; }

        private static float clamp01(float v) { return Math.max(0f, Math.min(1f, v)); }

        private static float outCubic(float p) { float q = 1f - p; return 1f - q * q * q; }

        private static float backOut2(float p, float c1) {
            float c3 = c1 + 1f, q = p - 1f;
            return 1f + c3 * q * q * q + c1 * q * q;
        }

        @Override
        protected void paintChildren(Graphics g) {
            if (!compact || (introStart != 0 && introPeek() > 700)) { super.paintChildren(g); return; }
            // each part drawn by Swing's own child painting, clipped to it, shifted and faded
            // (calling a child's paint directly drew a ghost copy of the card into it)
            for (Component c : getComponents()) {
                if (!c.isVisible() || c.getWidth() <= 0 || c.getHeight() <= 0) continue;
                float delay = c == closeX ? 200 : c instanceof PopButton ? 120 + 30 * buttons.indexOf(c) : c == extra ? 80 : 40;
                float p = clamp01((introPeek() - delay) / 280f);
                if (p <= 0f) continue;
                Graphics2D cg = (Graphics2D) g.create();
                cg.clip(new Rectangle(c.getX(), c.getY() - Math.round(d(20)), c.getWidth(), c.getHeight() + Math.round(d(40))));
                cg.translate(0, Math.round((1f - outCubic(p)) * d(14)));
                cg.clip(c.getBounds());
                if (p < 1f) cg.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, clamp01(p * 1.4f)));
                super.paintChildren(cg);
                cg.dispose();
            }
        }

        private int pad() { return Math.round(d(34)); }

        /** As wide as the mockup, or wider when what's in it needs the room. */
        int compactWidth(int maxW) {
            int w = Math.round(d(460));
            if (extra != null) w = Math.max(w, extra.getPreferredSize().width + 2 * pad());
            return Math.max(Math.round(d(300)), Math.min(w, Math.round(maxW * 0.94f)));
        }

        private final List<String> titleLines = new ArrayList<>();

        private Font cTitleFont() { return MainMenu.variantDisplayFont(d(32)); }

        private float cTitleLineH() { return getFontMetrics(cTitleFont()).getAscent() * 1.12f; }

        private float tileSize() { return icon == Icon.NONE ? 0 : d(64); }

        /** The title, wrapped into lines that fit (room left for the X when there's no tile). */
        private float layoutTitle(int w) {
            titleLines.clear();
            if (title.isEmpty()) return 0;
            FontMetrics fm = getFontMetrics(cTitleFont());
            int room = w - 2 * pad() - (closeX != null && icon == Icon.NONE ? Math.round(d(60)) : 0);
            StringBuilder cur = new StringBuilder();
            for (String word : title.trim().split("\\s+")) {
                String next = cur.length() == 0 ? word : cur + " " + word;
                if (fm.stringWidth(next) > room && cur.length() > 0) {
                    titleLines.add(cur.toString());
                    cur = new StringBuilder(word);
                } else {
                    cur = new StringBuilder(next);
                }
            }
            titleLines.add(cur.toString());
            return titleLines.size() * cTitleLineH();
        }

        private float topPad() { return d(icon == Icon.NONE ? 34 : 38); }

        private float buttonsH() { return d(58); }      // the button and its ledge

        int compactHeight(int w, int roomH) {
            setSize(w, roomH);
            float y = topPad();
            if (icon != Icon.NONE) y += tileSize() + d(20);
            y += layoutTitle(w);
            text.layoutFor(w - 2 * pad(), d(16));
            if (text.hasText()) y += d(10) + text.contentHeight();
            if (extra != null) y += d(22) + extra.getPreferredSize().height;
            y += d(28) + buttonsH() + d(30);
            return Math.min(roomH, (int) Math.ceil(y) + 2);      // (a hair spare: the message never scrolls by rounding)
        }

        private void compactLayout() {
            int w = getWidth(), h = getHeight(), pad = pad();
            if (closeX != null) {
                int dd = Math.round(d(38)), m = Math.round(d(14));
                closeX.setBounds(w - m - dd, m, dd, dd);
            }
            int n = buttons.size();
            float gap = d(12);
            float bw = (w - 2 * pad - gap * (n - 1)) / Math.max(1, n);
            int by = Math.round(h - d(30) - buttonsH());
            float x = pad;
            for (PopButton b : buttons) {
                b.setFont(semi(d(16)));
                b.setBounds(Math.round(x), by, Math.round(bw), Math.round(buttonsH()));
                x += bw + gap;
            }
            float y = topPad();
            if (icon != Icon.NONE) y += tileSize() + d(20);
            y += layoutTitle(w);
            int textW = w - 2 * pad;
            text.layoutFor(textW, d(16));
            float textH = text.hasText() ? text.contentHeight() : 0;
            Dimension ep = extra == null ? new Dimension(0, 0) : extra.getPreferredSize();
            float extraBlock = extra == null ? 0 : d(22) + ep.height;
            float room = by - d(28) - (y + (text.hasText() ? d(10) : 0));
            float textBox = Math.max(0, Math.min(textH, room - extraBlock));
            if (text.hasText()) y += d(10);
            scroll.setBounds(pad, Math.round(y), textW, Math.round(textBox));
            text.setPreferredSize(new Dimension(textW, Math.round(textH)));
            scroll.setVisible(text.hasText());
            y += textBox;
            if (extra != null) {
                int ew = Math.min(w - 2 * pad, ep.width);
                int eh = Math.max(0, Math.min(ep.height, Math.round(by - d(28) - y - d(22))));
                extra.setBounds((w - ew) / 2, Math.round(y + d(22)), ew, eh);
                extra.invalidate();
                extra.validate();
            }
        }

        private void compactPaint(Graphics2D g) {
            int w = getWidth(), h = getHeight();
            float arc = d(52);
            Color cardColor = light ? PL_CARD : P_CARD;
            if (isOpaque()) {
                g.setColor(cardColor);
                g.fillRect(0, 0, w, h);
            }
            g.setColor(cardColor);
            g.fill(new RoundRectangle2D.Float(0, 0, w, h, arc, arc));
            g.setColor(light ? PL_EDGE : new Color(255, 255, 255, 14));
            g.setStroke(new BasicStroke(Math.max(1f, d(1))));
            g.draw(new RoundRectangle2D.Float(0.5f, 0.5f, w - 1, h - 1, arc, arc));
            float mid = w / 2f, y = topPad();
            float ms = introMs();
            if (icon != Icon.NONE) {
                float ts = tileSize(), ta = ts * 0.6f;
                Color acc = accentFor(tone);
                float p = clamp01(ms / 360f);
                if (p > 0f) {
                    Graphics2D gt = (Graphics2D) g.create();
                    float sc = 0.55f + 0.45f * backOut2(p, 2.2f);
                    float drop = (1f - outCubic(p)) * -d(26);
                    // once landed: a wobble -- or, for something risky (red), a small shake
                    float t = ms - 320f;
                    float settle = t > 0 ? (float) Math.exp(-t / 150f) : 0f;
                    float wob = t > 0 && tone != Tone.DANGER ? (float) Math.sin(t / 55f) * settle * 9f : 0f;
                    float shake = t > 0 && tone == Tone.DANGER ? (float) Math.sin(t / 28f) * settle * d(5) : 0f;
                    gt.translate(mid + shake, y + ts / 2f + drop);
                    gt.rotate(Math.toRadians(wob));
                    gt.scale(sc, sc);
                    gt.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, clamp01(p * 2f)));
                    gt.setColor(ledgeFor(acc));
                    gt.fill(new RoundRectangle2D.Float(-ts / 2, -ts / 2 + d(4), ts, ts, ta, ta));
                    gt.setColor(acc);
                    gt.fill(new RoundRectangle2D.Float(-ts / 2, -ts / 2, ts, ts, ta, ta));
                    float id = ts * 0.9f;
                    drawIcon(gt, icon, 0, 0, id, id / 150f, inkOn(acc));
                    gt.dispose();
                }
                y += ts + d(20);
            }
            if (!titleLines.isEmpty()) {
                g.setFont(cTitleFont());
                g.setColor(light ? PL_TITLE : Color.WHITE);
                FontMetrics fm = g.getFontMetrics();
                float lh = cTitleLineH();
                float base = y + fm.getAscent() * 0.92f;
                for (String l : titleLines) {
                    g.drawString(l, mid - fm.stringWidth(l) / 2f, base);
                    base += lh;
                }
            }
        }
    }

    /** A slim rounded scrollbar thumb, no arrows, for a long message. */
    private static final class ThinBar extends javax.swing.plaf.basic.BasicScrollBarUI {
        private final boolean light;
        ThinBar(boolean light) { this.light = light; }
        @Override protected JButton createDecreaseButton(int o) { return none(); }
        @Override protected JButton createIncreaseButton(int o) { return none(); }
        private static JButton none() {
            JButton b = new JButton();
            b.setPreferredSize(new Dimension(0, 0));
            b.setMinimumSize(new Dimension(0, 0));
            b.setMaximumSize(new Dimension(0, 0));
            return b;
        }
        @Override protected void paintTrack(Graphics g, JComponent c, Rectangle r) { }
        @Override protected void paintThumb(Graphics g0, JComponent c, Rectangle r) {
            if (r.isEmpty()) return;
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            boolean on = isDragging || isThumbRollover();
            g.setColor(light ? (on ? new Color(180, 168, 148) : new Color(210, 200, 182))
                    : (on ? new Color(120, 116, 136) : new Color(84, 81, 96)));
            g.fillRoundRect(r.x + 3, r.y + 2, r.width - 6, r.height - 4, r.width - 6, r.width - 6);
            g.dispose();
        }
    }

    /** The message: wrapped to the width, every line centred. */
    private static final class MessageText extends JComponent {
        private final String message;
        private final boolean light = pendingLight;
        private final List<String> lines = new ArrayList<>();
        private Font font;
        private float lineH;

        MessageText(String message) {
            // simple HTML some callers pass (<b>, <br>) becomes plain text
            String m = message.replaceAll("(?i)<br\\s*/?>", "\n").replaceAll("<[^>]+>", "")
                    .replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">");
            this.message = m.trim();
            setOpaque(false);
        }

        boolean hasText() { return !message.isEmpty(); }

        void layoutFor(int width, float size) {
            font = UiFonts.subtext(size);
            FontMetrics fm = getFontMetrics(font);
            lineH = fm.getHeight() * 1.18f;
            lines.clear();
            for (String para : message.split("\n", -1)) {
                if (para.isBlank()) { lines.add(""); continue; }
                StringBuilder cur = new StringBuilder();
                for (String word : para.trim().split("\\s+")) {
                    String next = cur.length() == 0 ? word : cur + " " + word;
                    if (fm.stringWidth(next) > width && cur.length() > 0) {
                        lines.add(cur.toString());
                        cur = new StringBuilder(word);
                    } else {
                        cur = new StringBuilder(next);
                    }
                }
                lines.add(cur.toString());
            }
            // no blank lines at either end
            while (!lines.isEmpty() && lines.get(0).isEmpty()) lines.remove(0);
            while (!lines.isEmpty() && lines.get(lines.size() - 1).isEmpty()) lines.remove(lines.size() - 1);
        }

        float contentHeight() { return lines.size() * lineH; }

        private float firstBaseline() {
            FontMetrics fm = getFontMetrics(font);
            return (lineH - fm.getHeight()) / 2f + fm.getAscent();
        }

        /** Where the first line's capital letters start (from this text's top). */
        float visualTop() {
            if (font == null || lines.isEmpty()) return 0;
            Rectangle2D cap = font.createGlyphVector(getFontMetrics(font).getFontRenderContext(), "H").getVisualBounds();
            return firstBaseline() + (float) cap.getY();
        }

        /** The last line's baseline (the bottom of its letters, leaving out tails like g, y). */
        float visualBottom() {
            if (font == null || lines.isEmpty()) return 0;
            return firstBaseline() + (lines.size() - 1) * lineH;
        }

        @Override
        protected void paintComponent(Graphics g0) {
            if (font == null) return;
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setFont(font);
            g.setColor(light ? PL_TEXT : P_TEXT);
            FontMetrics fm = g.getFontMetrics();
            float y = firstBaseline();
            for (String l : lines) {
                g.drawString(l, (getWidth() - fm.stringWidth(l)) / 2f, y);
                y += lineH;
            }
            g.dispose();
        }
    }

    /** A wide rounded button: coloured for the main action, grey otherwise. */
    private static final class PopButton extends JComponent {
        private String label;
        private Color fill;           // null = the grey one
        private boolean hover, down;
        /** 0..1, eases toward hover so the colour change fades instead of snapping. */
        private float hoverT;
        private javax.swing.Timer hoverTimer;
        boolean paid;

        private void setHover(boolean on) {
            hover = on;
            if (hoverTimer == null) {
                final long[] last = {0};
                hoverTimer = new javax.swing.Timer(15, e -> {
                    long now = System.nanoTime();
                    float dt = last[0] == 0 ? 15f : Math.min(50f, (now - last[0]) / 1e6f);
                    last[0] = now;
                    float target = hover && isEnabled() && !locked ? 1f : 0f;
                    float step = dt / (target > hoverT ? 130f : 200f);     // in ~0.13 s, out ~0.2 s
                    hoverT = target > hoverT ? Math.min(target, hoverT + step) : Math.max(target, hoverT - step);
                    repaint();
                    if (hoverT == target) { ((javax.swing.Timer) e.getSource()).stop(); last[0] = 0; }
                });
            }
            if (!hoverTimer.isRunning()) hoverTimer.start();
        }
        private final boolean light = pendingLight;
        /** Shown in full colour but can't be pressed (e.g. "Opponent left"). */
        private boolean locked;

        void setLocked(boolean on) {
            locked = on;
            setHover(false);
            down = false;
            setCursor(Cursor.getPredefinedCursor(on || !isEnabled() ? Cursor.DEFAULT_CURSOR : Cursor.HAND_CURSOR));
            repaint();
        }

        void setLabel(String text) { label = sentence(text); repaint(); }

        // a light sweeping across after a click
        private long shineStart;
        private javax.swing.Timer shineTimer;

        void shine() {
            shineStart = System.nanoTime();
            if (shineTimer != null) shineTimer.stop();
            shineTimer = new javax.swing.Timer(15, e -> {
                repaint();
                if ((System.nanoTime() - shineStart) / 1e6f > 400f) ((javax.swing.Timer) e.getSource()).stop();
            });
            shineTimer.start();
        }
        void setFill(Color c) { fill = c != null && c.equals(Tone.PRIMARY.color) ? PURPLE : c; repaint(); }

        @Override public void setEnabled(boolean on) {
            super.setEnabled(on);
            setCursor(Cursor.getPredefinedCursor(on ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
            repaint();
        }

        PopButton(String label, Color fill, Runnable action) {
            this.label = sentence(label);
            this.fill = fill != null && fill.equals(Tone.PRIMARY.color) ? PURPLE : fill;
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { if (!locked) setHover(true); }
                @Override public void mouseExited(MouseEvent e) { setHover(false); down = false; repaint(); }
                @Override public void mousePressed(MouseEvent e) { if (!locked) { down = true; repaint(); } }
                @Override public void mouseReleased(MouseEvent e) {
                    boolean inside = contains(e.getPoint());
                    down = false;
                    repaint();
                    if (inside && isEnabled() && !locked && SwingUtilities.isLeftMouseButton(e)) action.run();
                }
            });
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            // a chunky button on a ledge: lifts a touch on hover, squashes down when pressed
            float ledge = Math.max(2f, h * 0.07f), top = Math.max(1f, h * 0.03f);
            float e = hoverT * hoverT * (3 - 2 * hoverT);
            boolean live = isEnabled() && !locked;
            float press = down && live ? ledge : 0f, lift = live ? e * top : 0f;
            float bh = h - top - ledge, by = top + press - lift;
            float arc = bh * 0.56f;
            if (!isEnabled()) g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.5f));
            Color f = fill != null ? fill : light ? PL_BTN : P_BTN;
            Color l = fill != null ? ledgeFor(fill) : light ? PL_BTN_LEDGE : P_BTN_LEDGE;
            g.setColor(l);
            g.fill(new RoundRectangle2D.Float(0, top + ledge, w, bh, arc, arc));
            g.setColor(fill == null && light ? mix(f, PL_BTN_LEDGE, 0.45f * e) : mix(f, Color.WHITE, 0.08f * e));
            RoundRectangle2D bodyShape = new RoundRectangle2D.Float(0, by, w, bh, arc, arc);
            g.fill(bodyShape);
            float sp = shineStart == 0 ? 1f : Math.min(1f, (System.nanoTime() - shineStart) / 1e6f / 380f);
            if (sp < 1f) {
                Graphics2D gs = (Graphics2D) g.create();
                gs.clip(bodyShape);
                float sw = Math.max(h, w * 0.28f), x = -sw + (w + 2 * sw) * sp;
                gs.setPaint(new GradientPaint(x - sw / 2f, 0, new Color(255, 255, 255, 0), x, 0, new Color(255, 255, 255, 90), true));
                gs.fill(new Rectangle2D.Float(x - sw / 2f, by, sw, bh));
                gs.dispose();
            }
            // a longer label gets a smaller font to fit, rather than being cut off
            Font font = getFont();
            FontMetrics fm = g.getFontMetrics(font);
            float room = w * 0.86f;
            if (fm.stringWidth(label) > room) {
                font = font.deriveFont(Math.max(font.getSize2D() * 0.6f, font.getSize2D() * room / fm.stringWidth(label)));
                fm = g.getFontMetrics(font);
            }
            g.setFont(font);
            g.setColor(fill != null ? inkOn(fill) : light ? PL_BTN_INK : P_BTN_INK);
            String t = label;
            while (t.length() > 1 && fm.stringWidth(t) > w * 0.94f) t = t.substring(0, t.length() - 1);
            g.drawString(t, (w - fm.stringWidth(t)) / 2f, by + bh / 2f + (fm.getAscent() - fm.getDescent()) / 2f);
            if (paid) {
                // a small deep-purple PAID tag in the top-right corner
                Font tf = getFont().deriveFont(getFont().getSize2D() * 0.42f);
                g.setFont(tf);
                FontMetrics tm = g.getFontMetrics();
                String tag = "FULL";
                float th = h * 0.30f, tw = tm.stringWidth(tag) + th * 0.9f;
                float tx = w - tw - h * 0.10f, ty = h * 0.10f;
                g.setColor(new Color(74, 38, 140));
                g.fill(new RoundRectangle2D.Float(tx, ty, tw, th, th, th));
                g.setColor(Color.WHITE);
                g.drawString(tag, tx + (tw - tm.stringWidth(tag)) / 2f, ty + th / 2f + (tm.getAscent() - tm.getDescent()) / 2f);
            }
            g.dispose();
        }

        private static Color lighten(Color c, float t) {
            return new Color(c.getRed() + Math.round((255 - c.getRed()) * t),
                    c.getGreen() + Math.round((255 - c.getGreen()) * t), c.getBlue() + Math.round((255 - c.getBlue()) * t));
        }

        private static Color darken(Color c, float t) {
            return new Color(Math.round(c.getRed() * (1 - t)), Math.round(c.getGreen() * (1 - t)), Math.round(c.getBlue() * (1 - t)));
        }

        private static Color mix(Color a, Color b, float t) {
            return new Color(Math.round(a.getRed() + (b.getRed() - a.getRed()) * t),
                    Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                    Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t));
        }
    }

    // ── badge pictures ──────────────────────────────────────────────────────

    private static void drawIcon(Graphics2D g0, Icon icon, float cx, float cy, float d, float u) {
        drawIcon(g0, icon, cx, cy, d, u, Color.WHITE);
    }

    private static void drawIcon(Graphics2D g0, Icon icon, float cx, float cy, float d, float u, Color ink) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setColor(ink);
        float sw = 10 * u;
        g.setStroke(new BasicStroke(sw, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        float r = d * 0.24f;
        switch (icon) {
            case RESET: {
                // a clockwise circle open at the top right; the arrow at its top end points on round
                g.draw(new Arc2D.Float(cx - r, cy - r, 2 * r, 2 * r, 10, -300, Arc2D.OPEN));
                arrowHead(g, cx, cy, r, 70, false, 24 * u);
                break;
            }
            case UNDO: {
                // its mirror image: anticlockwise, open at the top left
                g.draw(new Arc2D.Float(cx - r, cy - r, 2 * r, 2 * r, 170, 300, Arc2D.OPEN));
                arrowHead(g, cx, cy, r, 110, true, 24 * u);
                break;
            }
            case EXIT: {
                // a door frame with an arrow leaving it
                float s = d * 0.26f;
                Path2D door = new Path2D.Float();
                door.moveTo(cx + s * 0.1f, cy - s);
                door.lineTo(cx - s, cy - s);
                door.lineTo(cx - s, cy + s);
                door.lineTo(cx + s * 0.1f, cy + s);
                g.draw(door);
                g.draw(new java.awt.geom.Line2D.Float(cx - s * 0.3f, cy, cx + s * 1.05f, cy));
                g.draw(new java.awt.geom.Line2D.Float(cx + s * 0.6f, cy - s * 0.45f, cx + s * 1.05f, cy));
                g.draw(new java.awt.geom.Line2D.Float(cx + s * 0.6f, cy + s * 0.45f, cx + s * 1.05f, cy));
                break;
            }
            case FLAG: {
                float s = d * 0.27f;
                g.draw(new java.awt.geom.Line2D.Float(cx - s * 0.7f, cy - s, cx - s * 0.7f, cy + s * 1.05f));
                Path2D flag = new Path2D.Float();
                flag.moveTo(cx - s * 0.7f, cy - s);
                flag.lineTo(cx + s * 0.85f, cy - s * 0.55f);
                flag.lineTo(cx - s * 0.7f, cy - s * 0.05f);
                flag.closePath();
                g.fill(flag);
                g.draw(flag);
                break;
            }
            case CHECK: {
                float s = d * 0.24f;
                Path2D p = new Path2D.Float();
                p.moveTo(cx - s, cy + s * 0.05f);
                p.lineTo(cx - s * 0.25f, cy + s * 0.75f);
                p.lineTo(cx + s * 1.05f, cy - s * 0.7f);
                g.draw(p);
                break;
            }
            case DRAW: text(g, "½", cx, cy, d * 0.52f); break;
            case INFO: text(g, "i", cx, cy, d * 0.55f); break;
            case QUESTION: text(g, "?", cx, cy, d * 0.55f); break;
            case WARNING: text(g, "!", cx, cy, d * 0.58f); break;
            case TROPHY: {
                float s = d * 0.22f;
                Path2D cup = new Path2D.Float();
                cup.moveTo(cx - s, cy - s);
                cup.lineTo(cx + s, cy - s);
                cup.curveTo(cx + s, cy + s * 0.5f, cx + s * 0.3f, cy + s * 0.55f, cx, cy + s * 0.55f);
                cup.curveTo(cx - s * 0.3f, cy + s * 0.55f, cx - s, cy + s * 0.5f, cx - s, cy - s);
                cup.closePath();
                g.fill(cup);
                g.draw(new java.awt.geom.Line2D.Float(cx, cy + s * 0.55f, cx, cy + s * 1.05f));
                g.draw(new java.awt.geom.Line2D.Float(cx - s * 0.55f, cy + s * 1.15f, cx + s * 0.55f, cy + s * 1.15f));
                g.draw(new Arc2D.Float(cx - s * 1.55f, cy - s * 0.95f, s * 1.1f, s * 0.9f, 90, 180, Arc2D.OPEN));
                g.draw(new Arc2D.Float(cx + s * 0.45f, cy - s * 0.95f, s * 1.1f, s * 0.9f, 90, -180, Arc2D.OPEN));
                break;
            }
            default: break;
        }
        g.dispose();
    }

    private static void arrowHead(Graphics2D g, float cx, float cy, float r, double angleDeg, boolean anticlockwise, float hd) {
        double a = Math.toRadians(angleDeg);
        float ex = cx + (float) (r * Math.cos(a)), ey = cy - (float) (r * Math.sin(a));
        double dir = anticlockwise ? a + Math.PI / 2 : a - Math.PI / 2;
        float tx = (float) Math.cos(dir), ty = (float) -Math.sin(dir);
        float nx = (float) Math.cos(a), ny = (float) -Math.sin(a);
        Path2D tip = new Path2D.Float();
        tip.moveTo(ex + tx * hd, ey + ty * hd);
        tip.lineTo(ex + nx * hd * 0.8f, ey + ny * hd * 0.8f);
        tip.lineTo(ex - nx * hd * 0.8f, ey - ny * hd * 0.8f);
        tip.closePath();
        g.fill(tip);
    }

    private static void text(Graphics2D g, String s, float cx, float cy, float size) {
        g.setFont(MainMenu.variantDisplayFont(size));
        FontMetrics fm = g.getFontMetrics();
        Rectangle2D b = g.getFont().createGlyphVector(g.getFontRenderContext(), s).getVisualBounds();
        g.drawString(s, (float) (cx - b.getX() - b.getWidth() / 2), (float) (cy - b.getY() - b.getHeight() / 2));
    }

    // ── whole dialogs, shown inside the app window ─────────────────────────

    /** Closes every popup that's waiting for an answer inside the app window (as if Esc). */
    static void closeAllModal() {
        for (InWindow w : new ArrayList<>(InWindow.OPEN)) w.close();
    }

    /** A popup that needs an answer is open inside the app window. */
    static boolean modalOpen() {
        return !InWindow.OPEN.isEmpty();
    }

    /** When a popup last opened inside the app window (0 = never). */
    private static volatile long lastOpenNanos;

    /**
     * Whether a popup opened inside the app window at or after {@code nanos} -- the click
     * that opened it then stays quiet (the popup plays its own sound), just like for windows.
     */
    static boolean openedSince(long nanos) {
        long t = lastOpenNanos;
        return t != 0 && t - nanos >= 0;
    }

    /** The app window behind {@code w}: a dialog shown inside it counts as that window. */
    static Window realOwner(Window w) {
        if (w instanceof InDialog && ((InDialog) w).inWin != null) return ((InDialog) w).inWin.frame;
        return w;
    }

    /**
     * The window {@code c} is in -- for something inside a dialog shown in the app window,
     * that dialog (so packing it resizes the dialog, never the app window).
     */
    static Window windowOf(Component c) {
        Host h = c == null ? null : (Host) SwingUtilities.getAncestorOfClass(Host.class, c);
        if (h != null) return h.dialog;
        return c == null ? null : SwingUtilities.getWindowAncestor(c);
    }

    /**
     * A dialog that, when shown, isn't a window of its own: it's drawn inside the app window
     * on a 16:9 card (70% of the screen, bigger only if what's in it needs more room), with
     * the same open/close effect and shadow as the popups. Everything else works as for any
     * JDialog -- set it up, setVisible(true) waits until it closes (unless it's modeless),
     * dispose() closes it. With no app window to draw in, it's an ordinary window.
     */
    static class InDialog extends JDialog {
        private InWindow inWin;
        private Host host;
        private boolean disposeAfter;
        /** Stays its own size, where it was put (e.g. the promotion picker over its square). */
        boolean inPlace;
        /**
         * A small card in a corner (incoming challenge, rematch offer, player card): stays its
         * own size where it was put, and the game behind it keeps working (clicks, keys).
         */
        boolean floating;
        /**
         * Its own outline is the card's: no frame round it, its corners are the card's corners
         * (a banner across its top runs right to the edges). Still centred, and Esc still closes it.
         */
        boolean fullBleed;
        /** Everything behind it goes softly blurred while it's open (the account panels). */
        boolean blurBehind;
        /** Opens by fading in while rising a little (the account panel), the blur coming in with it. */
        boolean riseIn;
        /** The top this many px is see-through (something pokes up out of the card): no shadow there. */
        int shadowTop;
        /** There at once (it runs its own little opening, like the promotion column). */
        boolean instantOpen;
        /** No soft shadow under it. */
        boolean noShadow;

        InDialog(Window owner, String title, Dialog.ModalityType modality) {
            super(realOwner(owner), title, modality);
        }

        InDialog(Window owner, boolean modal) {
            this(owner, "", modal ? Dialog.ModalityType.APPLICATION_MODAL : Dialog.ModalityType.MODELESS);
        }

        /** Shown inside the app window right now. */
        boolean inside() { return inWin != null; }

        private JFrame appFrame() {
            Window o = realOwner(getOwner());
            if (o instanceof JFrame && o.isShowing() && !blockedByWindow(o)) return (JFrame) o;
            return null;
        }

        @Override
        public void setVisible(boolean b) {
            if (!b) {
                if (inWin != null) inWin.close();
                else super.setVisible(false);
                return;
            }
            if (inWin != null) return;
            if (!SwingUtilities.isEventDispatchThread()) {
                // shown from a background thread: show it from the UI thread instead, so it's
                // drawn inside the window (never a separate real window)
                if (getModalityType() == Dialog.ModalityType.MODELESS) {
                    SwingUtilities.invokeLater(() -> setVisible(true));
                } else {
                    try { SwingUtilities.invokeAndWait(() -> setVisible(true)); } catch (Exception ignored) { }
                }
                return;
            }
            JFrame f = appFrame();
            if (f == null) {
                super.setVisible(true);
                return;
            }
            if (getWidth() <= 0 || getHeight() <= 0) super.pack();
            if (floating) inPlace = true;
            disposeAfter = false;
            host = new Host(this);
            inWin = new InWindow(f, host, new int[] {-1});
            inWin.host = host;
            inWin.open(-1, getModalityType() != Dialog.ModalityType.MODELESS);
        }

        @Override public boolean isVisible() { return inWin != null || super.isVisible(); }
        @Override public boolean isShowing() { return inWin != null || super.isShowing(); }
        @Override public boolean isDisplayable() { return inWin != null || super.isDisplayable(); }

        @Override
        public void dispose() {
            if (inWin != null) {
                disposeAfter = true;
                inWin.close();
            } else {
                super.dispose();
            }
        }

        @Override
        public void pack() {
            if (inWin == null) { super.pack(); return; }
            Dimension d = getRootPane().getPreferredSize();
            setSize(d.width, d.height);
        }

        @Override
        public void setSize(int w, int h) {
            super.setSize(w, h);
            if (inWin != null) inWin.refit();
        }

        @Override
        public void setBounds(int x, int y, int w, int h) {
            super.setBounds(x, y, w, h);
            if (inWin != null) inWin.refit();
        }

        /** The shape as given (getShape() hands back a copy that's no longer a rounded rectangle). */
        Shape givenShape;

        @Override
        public void setShape(Shape shape) {
            givenShape = shape;
            super.setShape(shape);
            if (inWin != null) inWin.refit();
        }

        @Override public void toFront() { if (inWin == null) super.toFront(); }

        /** Closed: the dialog gets its insides back (it can be shown again), or goes for good. */
        private void ended() {
            setRootPane(getRootPane());
            inWin = null;
            host = null;
            if (disposeAfter) {
                disposeAfter = false;
                super.dispose();
            }
        }
    }

    /**
     * A softly blurred picture of the whole window behind a popup. Taken once when the popup
     * opens (small, blurred, then stretched back up: cheap and smooth), it fades in after the
     * popup has opened and fades away after it's gone.
     */
    static final class Blur extends JComponent {
        private static final int SHRINK = 4, RADIUS = 3, PASSES = 3;
        private volatile java.awt.image.BufferedImage picture;
        private float alpha;
        private Timer timer;

        /** Where the popup's card is (it covers that part, so fading doesn't redraw it every frame). */
        java.util.function.Supplier<Rectangle> covered;

        Blur(JLayeredPane layers) {
            setOpaque(false);
            setBounds(0, 0, layers.getWidth(), layers.getHeight());
            // one still picture of the screen (no panels), blurred once; the menu's turning
            // picture stops under it and carries on from the same spot when it's gone
            MenuBackdrop.hold(true);
            sharp = sharpShot(layers);
            uiSharp = null;
            // the blurring itself happens off to the side (it's pure picture work), so the
            // popup starts moving at once; the blur fades in as soon as it's ready
            java.awt.image.BufferedImage from = sharp, uiFrom = null;
            int fw = Math.max(1, layers.getWidth()), fh = Math.max(1, layers.getHeight());
            GraphicsConfiguration gc = layers.getGraphicsConfiguration();
            Thread t = new Thread(() -> {
                java.awt.image.BufferedImage done = fullSize(take(from), fw, fh, gc);
                java.awt.image.BufferedImage uiDone = uiFrom == null ? null : blurSeeThrough(uiFrom, fw, fh, gc);
                SwingUtilities.invokeLater(() -> {
                    if (sharp == null) return;                // already gone
                    picture = done;
                    uiBlur = uiDone;
                    repaint();
                });
            }, "popup-blur");
            t.setDaemon(true);
            t.start();
            this.layers = layers;
            layers.addComponentListener(follow);
        }

        private final JLayeredPane layers;
        private final ComponentAdapter follow = new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent e) {
                setBounds(0, 0, layers.getWidth(), layers.getHeight());
            }
        };

        /** Fades in (true) or out and away (false). */
        void fade(boolean in) {
            if (timer != null) timer.stop();
            float from = alpha, to = in ? 1f : 0f;
            int ms = in ? 300 : 220;
            long start = System.nanoTime();
            timer = new Timer(15, null);
            timer.setCoalesce(true);
            timer.addActionListener(e -> {
                float t = Math.min(1f, (System.nanoTime() - start) / 1e6f / ms);
                float k = in ? 1f - (1f - t) * (1f - t) * (1f - t) : t * t;     // eases in softly, leaves gently
                alpha = from + (to - from) * k;
                repaintAround();
                if (t >= 1f) {
                    timer.stop();
                    repaint();
                    if (!in) {
                        release();
                        layers.removeComponentListener(follow);
                        Container p = getParent();
                        if (p != null) {
                            p.remove(this);
                            p.repaint();
                        }
                        picture = null;
                    }
                }
            });
            timer.start();
        }

        /** Redraws all of it but the card in the middle (the card covers that). */
        private void repaintAround() {
            Rectangle c = covered == null ? null : covered.get();
            if (c == null || c.isEmpty()) { repaint(); return; }
            int w = getWidth(), h = getHeight();
            c = c.intersection(new Rectangle(0, 0, w, h));
            c.grow(-Math.min(c.width / 4, 40), -Math.min(c.height / 4, 40));     // (its round corners and edge show a little)
            repaint(0, 0, w, Math.max(0, c.y));
            repaint(0, c.y + c.height, w, Math.max(0, h - c.y - c.height));
            repaint(0, c.y, Math.max(0, c.x), c.height);
            repaint(c.x + c.width, c.y, Math.max(0, w - c.x - c.width), c.height);
        }

        /** The small blurred picture stretched to the window's size once, so each frame is a plain copy. */
        private static java.awt.image.BufferedImage fullSize(java.awt.image.BufferedImage small, int w, int h,
                                                             GraphicsConfiguration gc) {
            java.awt.image.BufferedImage big = gc != null ? gc.createCompatibleImage(w, h, Transparency.OPAQUE)
                    : new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
            Graphics2D g = big.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(small, 0, 0, w, h, null);
            g.dispose();
            return big;
        }

        float alpha() { return alpha; }

        /** Set from the popup's own frames (so the two move together). */
        void setAlpha(float a) {
            if (timer != null) timer.stop();
            a = Math.max(0f, Math.min(1f, a));
            if (a == alpha) return;
            alpha = a;
            repaintAround();
        }

        private boolean released;

        /** The menu's picture may turn again. */
        private void release() {
            if (released) return;
            released = true;
            MenuBackdrop.hold(false);
        }

        /** Taken away at once. */
        void gone() {
            if (timer != null) timer.stop();
            release();
            layers.removeComponentListener(follow);
            Container p = getParent();
            if (p != null) {
                Rectangle r = getBounds();
                p.remove(this);
                p.repaint(r.x, r.y, r.width, r.height);
            }
            picture = null;
            sharp = null;
            uiBlur = null;
            uiSharp = null;
        }

        /** While the popup's frames are drawing it: just the strength, no redrawing of its own. */
        void setAlphaQuiet(float a) {
            if (timer != null) timer.stop();
            alpha = Math.max(0f, Math.min(1f, a));
        }

        /** Its part {@code area} (layer coordinates), drawn at its present strength at (0, 0). */
        void paintPart(Graphics2D g, Rectangle area) {
            if ((picture == null && !live()) || alpha <= 0.001f) return;
            Graphics2D c = (Graphics2D) g.create();
            if (alpha < 1f) c.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
            c.translate(-area.x, -area.y);
            paintBlur(c);
            c.dispose();
        }

        /** The menu's own buttons and text, blurred, see-through where the picture shows (or null). */
        private volatile java.awt.image.BufferedImage uiBlur;
        /** The same, sharp (as the menu is now), for the frames while it blurs in or out. */
        private java.awt.image.BufferedImage uiSharp;

        /** Over the menu's turning picture (it stays live underneath). */
        boolean live() { return uiSharp != null; }

        /**
         * A whole frame while the popup opens or closes: the turning picture at the blur
         * reached so far, and the menu's own things going from sharp to blurred with it.
         */
        void paintLiveFrame(Graphics2D g) {
            float a = alpha;
            MenuBackdrop.paintAt(this, g, a);
            java.awt.image.BufferedImage ub = uiBlur;
            if (ub == null || ub.getWidth() != getWidth()) {
                g.drawImage(uiSharp, 0, 0, null);
                return;
            }
            Graphics2D c = (Graphics2D) g.create();
            if (a < 1f) {
                c.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1f - a));
                c.drawImage(uiSharp, 0, 0, null);
            }
            if (a > 0f) {
                c.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, a));
                c.drawImage(ub, 0, 0, null);
            }
            c.dispose();
        }

        /** The blur itself: live over the turning picture, or the still blurred copy. */
        private void paintBlur(Graphics2D g) {
            if (live()) {
                java.awt.image.BufferedImage ui = uiBlur != null && uiBlur.getWidth() == getWidth() ? uiBlur : uiSharp;
                MenuBackdrop.paintBlurred(this, g);          // the picture, blurred, still turning
                g.drawImage(ui, 0, 0, null);
                return;
            }
            if (picture == null) return;
            if (picture.getWidth() == getWidth() && picture.getHeight() == getHeight()) {
                g.drawImage(picture, 0, 0, null);
            } else {                                     // (the window was resized meanwhile)
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(picture, 0, 0, getWidth(), getHeight(), null);
            }
        }

        /** Everything in the window drawn see-through where the menu picture would be. */
        private static java.awt.image.BufferedImage uiShot(JLayeredPane layers) {
            int w = Math.max(1, layers.getWidth()), h = Math.max(1, layers.getHeight());
            java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB_PRE);
            Graphics2D g = img.createGraphics();
            Component[] kids = layers.getComponents();
            for (int i = kids.length - 1; i >= 0; i--) {
                Component c = kids[i];
                if (!c.isVisible() || c.getWidth() <= 0 || c.getHeight() <= 0) continue;
                Graphics2D cg = (Graphics2D) g.create(c.getX(), c.getY(), c.getWidth(), c.getHeight());
                try {
                    c.printAll(cg);
                } finally {
                    cg.dispose();
                }
            }
            g.dispose();
            return img;
        }

        /** A see-through picture made small, blurred (its see-through-ness too) and full size again. */
        private static java.awt.image.BufferedImage blurSeeThrough(java.awt.image.BufferedImage src, int fw, int fh,
                                                                    GraphicsConfiguration gc) {
            int w = Math.max(1, src.getWidth() / SHRINK), h = Math.max(1, src.getHeight() / SHRINK);
            java.awt.image.BufferedImage small = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB_PRE);
            Graphics2D g = small.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(src, 0, 0, w, h, null);
            g.dispose();
            int[] px = ((java.awt.image.DataBufferInt) small.getRaster().getDataBuffer()).getData();
            int[] tmp = new int[px.length];
            for (int p = 0; p < PASSES; p++) {
                boxBlur4(px, tmp, w, h, true);
                boxBlur4(tmp, px, w, h, false);
            }
            java.awt.image.BufferedImage big = gc != null ? gc.createCompatibleImage(fw, fh, Transparency.TRANSLUCENT)
                    : new java.awt.image.BufferedImage(fw, fh, java.awt.image.BufferedImage.TYPE_INT_ARGB_PRE);
            Graphics2D b = big.createGraphics();
            b.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            b.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            b.drawImage(small, 0, 0, fw, fh, null);
            b.dispose();
            return big;
        }

        /** The box blur, with the see-through part blurred too (premultiplied pixels). */
        private static void boxBlur4(int[] in, int[] out, int w, int h, boolean across) {
            int n = across ? w : h, lines = across ? h : w, span = RADIUS * 2 + 1;
            for (int l = 0; l < lines; l++) {
                int a = 0, r = 0, gr = 0, b = 0;
                for (int i = -RADIUS; i <= RADIUS; i++) {
                    int c = in[idx(Math.max(0, Math.min(n - 1, i)), l, w, across)];
                    a += c >>> 24; r += (c >> 16) & 255; gr += (c >> 8) & 255; b += c & 255;
                }
                for (int i = 0; i < n; i++) {
                    out[idx(i, l, w, across)] = ((a / span) << 24) | ((r / span) << 16) | ((gr / span) << 8) | (b / span);
                    int add = in[idx(Math.min(n - 1, i + RADIUS + 1), l, w, across)];
                    int sub = in[idx(Math.max(0, i - RADIUS), l, w, across)];
                    a += (add >>> 24) - (sub >>> 24);
                    r += ((add >> 16) & 255) - ((sub >> 16) & 255);
                    gr += ((add >> 8) & 255) - ((sub >> 8) & 255);
                    b += (add & 255) - (sub & 255);
                }
            }
        }

        @Override public boolean contains(int x, int y) { return false; }    // never takes the mouse

        @Override protected void paintComponent(Graphics g0) {
            if ((picture == null && !live()) || alpha <= 0.001f) return;
            Graphics2D g = (Graphics2D) g0.create();
            if (alpha < 1f) g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
            paintBlur(g);
            g.dispose();
        }

        /**
         * The window as it is, sharp and full size (taken once): what the popup's opening and
         * closing frames are drawn over, with the blur faded in on top in step with the card.
         */
        java.awt.image.BufferedImage sharp;

        private static java.awt.image.BufferedImage sharpShot(JLayeredPane layers) {
            int w = Math.max(1, layers.getWidth()), h = Math.max(1, layers.getHeight());
            GraphicsConfiguration gc = layers.getGraphicsConfiguration();
            java.awt.image.BufferedImage img = gc != null ? gc.createCompatibleImage(w, h, Transparency.OPAQUE)
                    : new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            Component[] kids = layers.getComponents();
            for (int i = kids.length - 1; i >= 0; i--) {          // bottom layer first
                Component c = kids[i];
                if (!c.isVisible() || c.getWidth() <= 0 || c.getHeight() <= 0) continue;
                if (c instanceof InWindow || c instanceof Blur) continue;     // the screen only, no panels
                Graphics2D cg = (Graphics2D) g.create(c.getX(), c.getY(), c.getWidth(), c.getHeight());
                try {
                    c.printAll(cg);
                } catch (RuntimeException ex) {
                    System.err.println("Popup blur: " + ex);
                } finally {
                    cg.dispose();
                }
            }
            g.dispose();
            return img;
        }

        /** The sharp picture made small and blurred. */
        private static java.awt.image.BufferedImage take(java.awt.image.BufferedImage sharp) {
            int w = Math.max(1, sharp.getWidth() / SHRINK), h = Math.max(1, sharp.getHeight() / SHRINK);
            java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(sharp, 0, 0, w, h, null);
            g.dispose();
            int[] px = img.getRGB(0, 0, w, h, null, 0, w);
            int[] tmp = new int[px.length];
            for (int p = 0; p < PASSES; p++) {      // three box blurs: close to a gaussian
                boxBlur(px, tmp, w, h, true);
                boxBlur(tmp, px, w, h, false);
            }
            img.setRGB(0, 0, w, h, px, 0, w);
            return img;
        }

        private static void boxBlur(int[] in, int[] out, int w, int h, boolean across) {
            int n = across ? w : h, lines = across ? h : w, span = RADIUS * 2 + 1;
            for (int l = 0; l < lines; l++) {
                int r = 0, gr = 0, b = 0;
                for (int i = -RADIUS; i <= RADIUS; i++) {
                    int c = in[idx(Math.max(0, Math.min(n - 1, i)), l, w, across)];
                    r += (c >> 16) & 255; gr += (c >> 8) & 255; b += c & 255;
                }
                for (int i = 0; i < n; i++) {
                    out[idx(i, l, w, across)] = 0xFF000000 | ((r / span) << 16) | ((gr / span) << 8) | (b / span);
                    int add = in[idx(Math.min(n - 1, i + RADIUS + 1), l, w, across)];
                    int sub = in[idx(Math.max(0, i - RADIUS), l, w, across)];
                    r += ((add >> 16) & 255) - ((sub >> 16) & 255);
                    gr += ((add >> 8) & 255) - ((sub >> 8) & 255);
                    b += (add & 255) - (sub & 255);
                }
            }
        }

        private static int idx(int i, int line, int w, boolean across) {
            return across ? line * w + i : i * w + line;
        }
    }

    /**
     * Draws something cut to a shape with smooth (anti-aliased) edges. A plain clip cuts on
     * whole pixels, which leaves stair-step corners; this draws into a picture first and
     * fades the pixels on the edge instead. Keeps its picture between paints.
     */
    static final class SoftClip {
        private java.awt.image.BufferedImage buf;

        void paint(Graphics2D g, Shape shape, java.util.function.Consumer<Graphics2D> painter) {
            Rectangle b = shape.getBounds();
            Rectangle dirty = g.getClipBounds();
            if (dirty != null) b = b.intersection(dirty);
            if (b.isEmpty()) return;
            java.awt.geom.AffineTransform t = g.getTransform();
            double sx = Math.max(0.01, Math.abs(t.getScaleX())), sy = Math.max(0.01, Math.abs(t.getScaleY()));
            int w = (int) Math.ceil(b.width * sx) + 1, h = (int) Math.ceil(b.height * sy) + 1;
            if (buf == null || buf.getWidth() < w || buf.getHeight() < h) {
                buf = new java.awt.image.BufferedImage(Math.max(w, buf == null ? 0 : buf.getWidth()),
                        Math.max(h, buf == null ? 0 : buf.getHeight()), java.awt.image.BufferedImage.TYPE_INT_ARGB_PRE);
            }
            Graphics2D bg = buf.createGraphics();
            bg.setComposite(AlphaComposite.Clear);
            bg.fillRect(0, 0, w, h);
            bg.setComposite(AlphaComposite.SrcOver);
            bg.scale(sx, sy);
            bg.translate(-b.x, -b.y);
            bg.setClip(b);
            painter.accept(bg);
            // fade out everything outside the shape, edge pixels by how much they're outside
            java.awt.geom.Area outside = new java.awt.geom.Area(new Rectangle(b.x - 2, b.y - 2, b.width + 4, b.height + 4));
            outside.subtract(new java.awt.geom.Area(shape));
            bg.setClip(null);
            bg.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            bg.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            bg.setComposite(AlphaComposite.DstOut);
            bg.setColor(Color.BLACK);
            bg.fill(outside);
            bg.dispose();
            Graphics2D out = (Graphics2D) g.create();
            out.translate(b.x, b.y);
            out.scale(1 / sx, 1 / sy);
            out.drawImage(buf, 0, 0, w, h, 0, 0, w, h, null);
            out.dispose();
        }
    }

    /**
     * The 16:9 card a dialog's insides sit on. The card is the dialog's own colour (picked up
     * from its edges), so its insides sit on it seamlessly; the dialog's own outline and
     * corners are left off -- the card has those.
     */
    private static final class Host extends JComponent {
        private final SoftClip soft = new SoftClip();
        final InDialog dialog;
        final JRootPane root;
        private final Color bg, edge;
        private final boolean rootOpaque, contentOpaque;
        private final Container content;

        Host(InDialog dialog) {
            this.dialog = dialog;
            this.root = dialog.getRootPane();
            setLayout(null);
            setOpaque(false);
            setFocusable(true);
            bg = sampleBackground();
            boolean dark = (bg.getRed() * 299 + bg.getGreen() * 587 + bg.getBlue() * 114) / 1000 < 128;
            edge = mix(bg, dark ? Color.WHITE : Color.BLACK, dark ? 0.12f : 0.14f);
            content = root.getContentPane();
            rootOpaque = root.isOpaque();
            contentOpaque = content instanceof JComponent && ((JComponent) content).isOpaque();
            // see-through, so whatever repaints in there is always drawn through this card's
            // clip (the dialog's square corners and outline never come back)
            root.setOpaque(false);
            if (content instanceof JComponent) ((JComponent) content).setOpaque(false);
            add(root);
        }

        /** The part of the dialog that shows (its window shape), in the dialog's own coordinates. */
        Rectangle visible() {
            Rectangle all = new Rectangle(0, 0, Math.max(1, dialog.getWidth()), Math.max(1, dialog.getHeight()));
            Shape s = dialog.getShape();
            Rectangle r = s == null ? all : s.getBounds().intersection(all);
            return r.isEmpty() ? all : r;
        }

        float shapeArc() {
            Shape s = dialog.givenShape;
            if (s instanceof RoundRectangle2D) return (float) ((RoundRectangle2D) s).getArcWidth();
            return 0f;
        }

        Dimension cardSize(JFrame frame, JLayeredPane layers) {
            Rectangle screen = frame.getGraphicsConfiguration() != null
                    ? frame.getGraphicsConfiguration().getBounds() : new Rectangle(0, 0, layers.getWidth(), layers.getHeight());
            Rectangle v = visible();
            if (dialog.inPlace || dialog.fullBleed) return new Dimension(v.width, v.height);
            // the card hugs the panel (it has its own margins): no big empty frame round it
            int pad = 6;
            int w = Math.min(v.width + pad * 2, Math.round(layers.getWidth() * 0.98f));
            int h = Math.min(v.height + pad * 2, Math.round(layers.getHeight() * 0.98f));
            return new Dimension(w, h);
        }

        @Override
        public void doLayout() {
            Rectangle v = visible();
            int x = (getWidth() - v.width) / 2 - v.x, y = (getHeight() - v.height) / 2 - v.y;
            root.setBounds(x, y, dialog.getWidth(), dialog.getHeight());
            root.validate();
        }

        /** Where the dialog's insides show: inside its outline, corners rounded. */
        private Shape clip() {
            Rectangle v = visible();
            if (dialog.inPlace || dialog.fullBleed) {     // all of it, cut to its own shape
                float a = shapeArc();
                return new RoundRectangle2D.Float(root.getX() + v.x, root.getY() + v.y, v.width, v.height, a, a);
            }
            // a little inside its outline, and rounder than its own corners, so not a hair of
            // the outline's curve is left in the corners
            int t = 5;
            float arc = Math.max(28f, shapeArc() * 1.6f);
            return new RoundRectangle2D.Float(root.getX() + v.x + t, root.getY() + v.y + t,
                    v.width - 2 * t, v.height - 2 * t, arc, arc);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            if (dialog.fullBleed) {          // its page draws its own background, round corners and all
                g.dispose();                 // (a second one under it would show as a pale rim)
                return;
            }
            if (dialog.inPlace) {
                // its own size: just its background, in its own shape (a window used to give it
                // that; drawn in the game window it would otherwise be see-through)
                g.setColor(bg);
                g.fill(clip());
                g.dispose();
                return;
            }
            float u = getWidth() / 1344f, arc = 56 * u;
            g.setColor(bg);
            g.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), arc, arc));
            g.setStroke(new BasicStroke(2f * u));
            g.setColor(edge);
            g.draw(new RoundRectangle2D.Float(u, u, getWidth() - 2 * u, getHeight() - 2 * u, arc, arc));
            g.dispose();
        }

        @Override
        protected void paintChildren(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (dialog.fullBleed) {
                // what's inside draws its own smooth rounded corners (a cut here would leave
                // pixel steps); just keep it within its own box
                g.clip(clip().getBounds());
                super.paintChildren(g);
            } else if (dialog.inPlace) {
                g.clip(clip());
                super.paintChildren(g);
            } else {
                g.clip(clip());
                super.paintChildren(g);
            }
            g.dispose();
        }

        /** Keys go to the first box to type in, or else to the dialog as a whole. */
        void focusFirst() {
            Component f = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
            if (f != null && SwingUtilities.isDescendingFrom(f, this)) return;
            javax.swing.text.JTextComponent t = firstField(root.getContentPane());
            if (t != null && t.requestFocusInWindow()) return;
            requestFocusInWindow();
        }

        private static javax.swing.text.JTextComponent firstField(Component c) {
            if (c instanceof javax.swing.text.JTextComponent && c.isShowing() && c.isEnabled()
                    && ((javax.swing.text.JTextComponent) c).isEditable()
                    && ((JComponent) c).getClientProperty(NO_AUTO_FOCUS) == null) return (javax.swing.text.JTextComponent) c;
            if (c instanceof Container) {
                for (Component k : ((Container) c).getComponents()) {
                    javax.swing.text.JTextComponent t = firstField(k);
                    if (t != null) return t;
                }
            }
            return null;
        }

        /** Closed: everything goes back the way the dialog had it. */
        void done() {
            remove(root);
            root.setOpaque(rootOpaque);
            if (content instanceof JComponent) ((JComponent) content).setOpaque(contentOpaque);
            dialog.ended();
        }

        /** The dialog's background colour: what's most common just inside its edges. */
        private Color sampleBackground() {
            Color fallback = AnalysisTheme.CARD;
            try {
                int w = dialog.getWidth(), h = dialog.getHeight();
                if (w <= 0 || h <= 0) return fallback;
                root.setSize(w, h);
                root.validate();
                java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
                Graphics2D g = img.createGraphics();
                root.printAll(g);
                g.dispose();
                Rectangle v = visible();
                int in = 9;
                int[][] pts = {
                        {v.x + v.width / 4, v.y + in}, {v.x + v.width / 2, v.y + in}, {v.x + v.width * 3 / 4, v.y + in},
                        {v.x + in, v.y + v.height / 2}, {v.x + v.width - 1 - in, v.y + v.height / 2},
                        {v.x + v.width / 4, v.y + v.height - 1 - in}, {v.x + v.width / 2, v.y + v.height - 1 - in},
                        {v.x + v.width * 3 / 4, v.y + v.height - 1 - in},
                        {v.x + in + 14, v.y + in + 14}, {v.x + v.width - 1 - in - 14, v.y + in + 14}};
                java.util.Map<Integer, Integer> count = new java.util.HashMap<>();
                int best = 0;
                Integer bestRgb = null;
                for (int[] p : pts) {
                    int x = Math.max(0, Math.min(w - 1, p[0])), y = Math.max(0, Math.min(h - 1, p[1]));
                    int argb = img.getRGB(x, y);
                    if ((argb >>> 24) < 200) continue;
                    int n = count.merge(argb & 0xFFFFFF, 1, Integer::sum);
                    if (n > best) { best = n; bestRgb = argb & 0xFFFFFF; }
                }
                return bestRgb == null ? fallback : new Color(bestRgb);
            } catch (RuntimeException e) {
                return fallback;
            }
        }

        private static Color mix(Color a, Color b, float t) {
            return new Color(Math.round(a.getRed() + (b.getRed() - a.getRed()) * t),
                    Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                    Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t));
        }
    }
}
