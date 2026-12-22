import javax.swing.*;
import javax.swing.plaf.basic.BasicSplitPaneDivider;
import javax.swing.plaf.basic.BasicSplitPaneUI;
import java.awt.*;
import java.awt.color.ColorSpace;
import java.awt.event.HierarchyEvent;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.ColorConvertOp;
import javax.imageio.ImageIO;
import java.io.File;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import com.scaccomatto.logic.ChessBot;
import com.scaccomatto.logic.ArgusEngine;
import com.scaccomatto.logic.OpeningDetector;
import com.scaccomatto.logic.VariationTree;

/**
 * Everything the game screen keeps track of: its fields, the small types it uses, and its
 * static helpers. The game screen's code is split by concern into a chain of classes:
 * ChessGameState <- ChessGameClock <- ChessGameSpells <- ChessGameOnline <- ChessGameResults
 * <- ChessGameLayout <- ChessGame.
 */
abstract class ChessGameState extends JFrame {
        MainMenu appHost;
        JComponent embeddedHotkeyTarget;
        static final int BASE_GAME_WIDTH = 1500;
        static final int BASE_GAME_HEIGHT = 800;
        static final int BASE_LEFT_WIDTH = 800;
        static final int BASE_CENTER_WIDTH = 700;
        static final int BASE_RIGHT_WIDTH = 0;
        static final int MIN_LEFT_WIDTH = 420;
        static final int MIN_CENTER_WIDTH = 520;
        static final int MIN_RIGHT_WIDTH = 0;
        static final int SPLIT_DIVIDER_WIDTH = 8;
        static final int BASE_LAYOUT_WIDTH = BASE_LEFT_WIDTH + BASE_CENTER_WIDTH + BASE_RIGHT_WIDTH;
        static final int BASE_PLAYER_BAR_HEIGHT = 72;
        static final int BOARD_SIDE_COMPARTMENT_WIDTH = 38;
        static final int TIME_CONTROL_WIDTH = 509;
        static final int TIME_SELECT_HEIGHT = 92;
        static final int TIME_START_HEIGHT = 100;
        static final int MIN_TIME_CONTROL_WIDTH = 250;
        static final int COLLAPSED_TIME_CONTROL_HEIGHT =
            TIME_SELECT_HEIGHT + 14 + TIME_START_HEIGHT + 12;
        static final int TIME_DETAILS_ANIMATION_MS = 150;
        
        JLabel topClockLabel;
        JLabel bottomClockLabel;
        JLabel topPlayerLabel;
        JLabel bottomPlayerLabel;
        CapturedMaterialStrip topCapturedStrip;
        CapturedMaterialStrip bottomCapturedStrip;
        JPanel topPanel;
        JPanel bottomPanel;
        JPanel leftGamePanel;
        JPanel boardStackPanel;
        JPanel leftContentPanel;
        JPanel evalBarColumnPanel;
        EvaluationBar evaluationBar;
        /**
         * A second engine, separate from the one the bot plays with. They share nothing:
         * ArgusEngine's methods are synchronized, so a single instance would make the
         * evaluation bar and the opponent queue behind each other, and the bot would
         * visibly stall while the bar caught up.
         */
        ArgusEngine analysisEngine;
        /** Bumped per request so a slow analysis of an old position cannot overwrite a new one. */
        volatile long evalRequestId = 0;
        static final int EVAL_BAR_DEPTH = 12;
        JPanel evalBarLanePanel;
    JPanel centerColumnPanel;
    JSplitPane centerRightSplitPane;
    JPanel gameSidebarPanel;
    AnalysisTheme.IconButton screenBackButton;
    /** The side panel's width picked by dragging its left edge (0 = automatic). */
    int sideWidthOverride;
    int lastSideWidth;
    Runnable refit;
    SideEdge sideEdge;

    /**
     * The strip just left of the side panel: drag it sideways to make the panel wider or
     * narrower (the board follows). Double-click goes back to the automatic width. The
     * panel's own left edge lights up while it can be dragged.
     */
    final class SideEdge extends JComponent {
        boolean hover, dragging;
        int startX, startWidth;
        final AnalysisTheme.Fader glow = new AnalysisTheme.Fader(() -> {
            if (gameSidebarPanel != null) gameSidebarPanel.repaint();
        }, 170f);

        SideEdge() {
            setOpaque(false);
            setPreferredSize(new Dimension(AnalysisTheme.k(22), 10));
            setCursor(Cursor.getPredefinedCursor(Cursor.E_RESIZE_CURSOR));
            java.awt.event.MouseAdapter m = new java.awt.event.MouseAdapter() {
                @Override public void mouseEntered(java.awt.event.MouseEvent e) { hover = true; glow.set(true); }
                @Override public void mouseExited(java.awt.event.MouseEvent e) { hover = false; if (!dragging) glow.set(false); }
                @Override public void mousePressed(java.awt.event.MouseEvent e) {
                    if (!SwingUtilities.isLeftMouseButton(e)) return;
                    dragging = true;
                    startX = e.getXOnScreen();
                    startWidth = lastSideWidth > 0 ? lastSideWidth : getParent().getWidth();
                    glow.set(true);
                    if (gameSidebarPanel != null) gameSidebarPanel.repaint();
                }
                @Override public void mouseDragged(java.awt.event.MouseEvent e) {
                    if (!dragging || refit == null) return;
                    sideWidthOverride = Math.max(1, startWidth - (e.getXOnScreen() - startX));
                    refit.run();
                    sideWidthOverride = lastSideWidth;   // what it was held to
                }
                @Override public void mouseReleased(java.awt.event.MouseEvent e) {
                    if (!dragging) return;
                    dragging = false;
                    if (!hover) glow.set(false);
                    if (gameSidebarPanel != null) gameSidebarPanel.repaint();
                    if (sideWidthOverride > 0) AppSettings.setInteger("gameSideWidth", sideWidthOverride);
                }
                @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                    if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e) && refit != null) {
                        sideWidthOverride = 0;
                        AppSettings.setInteger("gameSideWidth", 0);
                        refit.run();
                    }
                }
            };
            addMouseListener(m);
            addMouseMotionListener(m);
        }
    }
    JPanel sidebarHeaderPanel;
    JLabel sidebarTitleLabel;
    CardLayout sidebarCards;
    JPanel sidebarBodyPanel;
    boolean showingSidebarSettings;

    /** The gear: filled in the board colour while Settings is showing. */
    AnalysisTheme.IconButton sidebarSettingsButton, sidebarGameButton;
    /** Bot games: undo back to your last move. Shown only while "Allow takebacks" is on. */
    AnalysisTheme.IconButton botTakebackButton;
    final Runnable takebackSettingListener = () -> SwingUtilities.invokeLater(this::refreshBotTakebackButton);

    /**
     * Focus mode switched on or off during a game (the board's settings panel): the
     * opponent's name, rating, title, flag and picture change straight away.
     */
    boolean focusShown = AppSettings.focusMode();
    final Runnable focusSettingListener = () -> SwingUtilities.invokeLater(this::onFocusSettingChanged);

    SidebarFold sidebarFold;

    /**
     * The settings panel unfolding down from the header (or folding back up into it),
     * over the game panel: two ready-made pictures, the top one shown down to a
     * moving edge with a soft shadow under it -- quick copies only, so it stays smooth.
     */
    final class SidebarFold extends JComponent {
        java.awt.image.BufferedImage under, over;
        boolean opening;
        float t;                 // 0 = folded away, 1 = fully down
        Timer timer;

        SidebarFold(java.awt.image.BufferedImage still) {
            under = still;
            over = null;
            t = 0f;
            setOpaque(false);
            addMouseListener(new java.awt.event.MouseAdapter() { });   // no clicks through mid-fold
        }

        void start(java.awt.image.BufferedImage under, java.awt.image.BufferedImage over, boolean opening) {
            this.under = under;
            this.over = over;
            this.opening = opening;
            t = opening ? 0f : 1f;
            long t0 = System.nanoTime();
            final int ms = 340;
            timer = new Timer(8, e -> {
                double p = Math.min(1.0, (System.nanoTime() - t0) / 1_000_000.0 / ms);
                float eased = SmoothFade.inOut(p);
                t = opening ? eased : 1f - eased;
                paintImmediately(0, 0, getWidth(), getHeight());
                Toolkit.getDefaultToolkit().sync();
                if (p >= 1.0) finishSidebarFold();
            });
            timer.setCoalesce(true);
            timer.start();
            paintImmediately(0, 0, getWidth(), getHeight());
        }

        void finish() {
            if (timer != null) timer.stop();
            Container p = getParent();
            if (p != null) {
                p.remove(this);
                p.repaint(getX(), getY(), getWidth(), getHeight());
            }
        }

        @Override protected void paintComponent(Graphics g) {
            if (under != null) g.drawImage(under, 0, 0, null);
            if (over == null) return;
            int w = getWidth(), h = getHeight();
            int edge = Math.round(h * t);
            if (edge <= 0) return;
            Graphics2D g2 = (Graphics2D) g.create();
            // unfolds from the header down: the content stays put (drifting just slightly), revealed
            // by the edge as the panel opens up -- and hidden the same way as it folds back
            int shift = Math.round(-(1f - t) * h * 0.12f);
            g2.clipRect(0, 0, w, edge);
            g2.drawImage(over, 0, shift, null);
            g2.dispose();
            // soft shadow just under the moving edge
            if (edge < h) {
                Graphics2D gs = (Graphics2D) g.create();
                int sh = 18;
                gs.setPaint(new GradientPaint(0, edge, new Color(0, 0, 0, 90), 0, edge + sh, new Color(0, 0, 0, 0)));
                gs.fillRect(0, edge, w, sh);
                gs.dispose();
            }
        }
    }
    JSplitPane leftMainSplitPane;
    final Map<Component, ResponsiveControlMetrics> responsiveControlMetrics = new IdentityHashMap<>();
    final Map<Component, Font> leftPanelBaseFonts = new IdentityHashMap<>();
        Component centerSpellFiller;
        Board board;
        SettingsPanel settingsPanel;
        MoveHistoryPanel moveHistoryPanel;
        AnalysisHistoryPanel themedGameHistoryPanel;
        VariationTree themedGameTree;
        final java.util.List<VariationTree.Node> themedGameNodes = new ArrayList<>();
        NetworkManager networkManager;
        boolean onlineMode = false;
        boolean localIsWhite = true;
        ArgusEngine chessEngine;
        int botDepth = 12;
        ChessBot selectedBot = null;
        ChessBot spectateWhiteBot = null;
        ChessBot spectateBlackBot = null;
        int botSkillLevel = 20;
        StringBuilder uciMoves = new StringBuilder();
        boolean whiteAtBottom = true; // perspective
        boolean isBotGame = false;
        boolean spectateMode = false;
        boolean playerIsWhite = true;
        volatile boolean botMoveInProgress = false;
        /** Goes up on every reset, so a bot move still being thought about is thrown away. */
        volatile int botGeneration = 0;
        String gameVariant = "Classic";
        String lastOpeningTitle = "";
        boolean openingNamesEnabled = true;
        
        // NEW: Opening detection
        OpeningDetector openingDetector;
        OpeningNamePanel openingNamePanel;
        
        // Timer settings (in seconds)
        /** Time left on each clock, in milliseconds. */
        long whiteMs;
        long blackMs;
        int incrementSeconds; // Time added per move
        Timer timer;
        boolean whitesTurn = true;
        boolean timerStarted = false;
        volatile boolean gameOver = false;
        volatile boolean ratingResultRecorded = false;
        final AccountApiClient accountApi = new AccountApiClient();
        boolean applyingRemoteNetworkEvent = false;


    // In-game time control UI (replaces the separate time selection window)
    JButton timeSelectBtn;
    JButton startGameBtn;
    JButton resetBoardBtn;
    JButton gameReviewBtn;
    JButton exitToMenuBtn;
    boolean gameStarted = false;
    boolean exitDialogOpen = false;
    boolean timeDetailsExpanded = false;
    JPanel timeControlPanel;
    JPanel timeDetailsPanel;
    JPanel timeDetailsHostPanel;
    final List<JButton> timePresetButtons = new ArrayList<>();
    final List<JButton> quickPresetButtons = new ArrayList<>();
    TimeControlPicker.Reveal timeQuickReveal;
    TimeControlPicker.Reveal timeAllReveal;
    TimeControlPicker.TextLink timeMoreLink;
    JScrollPane timeAllScroll;
    int timeAllCap;
    boolean pendingTimeListScroll;
    Timer timeDetailsAnimTimer;
    TimeUiTheme timeUiTheme = TimeUiTheme.forName("Purple");
    int timeDetailsCurrentHeight = 0;
    int timeDetailsExpandedHeight = 350;
    JPanel whiteSpellPanel;
    JPanel blackSpellPanel;
    JLabel whiteSpellElixirLabel;
    JLabel blackSpellElixirLabel;
    ElixirBar whiteElixirBar;
    ElixirBar blackElixirBar;
    final List<String> whiteActiveSpells = new ArrayList<>();
    final List<String> blackActiveSpells = new ArrayList<>();
    final List<SpellCardButton> whiteCardButtons = new ArrayList<>();
    final List<SpellCardButton> blackCardButtons = new ArrayList<>();
    SpellCardButton whiteNextCardPreview;
    SpellCardButton blackNextCardPreview;
    String whiteNextSpellId;
    String blackNextSpellId;
    int whiteSelectedCardIndex = -1;
    int blackSelectedCardIndex = -1;
    int whitePendingTargetCardIndex = -1;
    int blackPendingTargetCardIndex = -1;
    String whitePendingTargetSpellId = null;
    String blackPendingTargetSpellId = null;
    final List<String> allSpellIds = new ArrayList<>();
    final Map<String, Spell> spellById = new HashMap<>();
    final Map<String, BufferedImage> spellArtCache = new HashMap<>();
    final Map<String, BufferedImage> spellArtGrayCache = new HashMap<>();
    Timer spellAnimTimer;
    float spellAnimPhase = 0f;
    static final int PLAYABLE_SPELL_SLOTS = 3;
    static final int TOTAL_SPELL_SLOTS = 4;
    static final int NEXT_SLOT_INDEX = TOTAL_SPELL_SLOTS - 1;
    static final int SPELL_CARD_W = 88;
    static final int SPELL_CARD_H = 132;
    static final int SPELL_CARD_GAP = 6;
    static final int SPELL_CARDS_START_X = 5;
    static final int SPELL_CARD_Y = 2;
    static final int SPELL_NEXT_W = 72;
    static final int SPELL_NEXT_H = 108;
    static final int SPELL_PANEL_W = 500;
    static final int SPELL_PANEL_H = 250;
    static final int SPELL_CARDS_W = 474;
    static final int SPELL_CARDS_H = 146;
    static final int SPELL_BAR_W = 460;
    static final int SPELL_BAR_H = 56;
    boolean spellCardTransitionAnimating = false;
    boolean spellResolutionLocked = false;
    boolean spellResolutionWaitsForFireballTimer = false;
    int spellResolutionHoldMs = SPELL_RESOLUTION_HOLD_MS;
    boolean resumeClockAfterSpellResolution = false;
    Timer spellResolutionReleaseTimer;
    JComponent spellTravelOverlay;
    Timer spellTravelTimer;
    Timer clockOverlayFadeTimer;
    float clockPauseOverlayAlpha = 0f;
    static final int SPELL_CARD_TRANSITION_MS = 220;
    static final int SPELL_RESOLUTION_HOLD_MS = 2550;
    static final int CLOCK_OVERLAY_FADE_MS = 220;
    static final int SPELL_TRAVEL_IN_MS = 750;
    static final int SPELL_TRAVEL_HOLD_MS = 1000;
    static final int FREEZE_TRAVEL_HOLD_MS = 2400;
    static final int ENDERMAN_TRAVEL_HOLD_MS = 1000;
    static final int ENDERMAN_ABSORB_MS = 850;
    static final int SPELL_TRAVEL_OUT_MS = 800;
    static final int FOG_CHARGE_MS = 2000;
    static final int FOG_GROWTH_HOLD_BEFORE_RIPPLE_MS = 200;
    static final int FOG_RIPPLE_HOLD_MS = FOG_CHARGE_MS;
    static final int FOG_CARD_SHRINK_MS = 320;
    static final int SPELL_TRAVEL_TOTAL_MS =
            SPELL_TRAVEL_IN_MS + SPELL_TRAVEL_HOLD_MS + SPELL_TRAVEL_OUT_MS;
    static final int SPELL_TRAVEL_FRAME_MS = AnimationTiming.FRAME_DELAY_MS;
    static final int FIREBALL_ANIMATION_LOCK_MS = 6000 + SPELL_TRAVEL_TOTAL_MS;

    static class TimePreset {
        final String display;
        final int initialSeconds;
        final int incrementSeconds;
        TimePreset(String display, int initialSeconds, int incrementSeconds) {
            this.display = display;
            this.initialSeconds = initialSeconds;
            this.incrementSeconds = incrementSeconds;
        }
    }

    static class ResponsiveControlMetrics {
        final Font font;
        final Dimension preferredSize;
        final Dimension minimumSize;
        final Dimension maximumSize;

        ResponsiveControlMetrics(Component component) {
            font = component.getFont();
            preferredSize = copyDimension(component.getPreferredSize());
            minimumSize = copyDimension(component.getMinimumSize());
            maximumSize = copyDimension(component.getMaximumSize());
        }

        static Dimension copyDimension(Dimension source) {
            return source == null ? null : new Dimension(source);
        }
    }

    static class TimeUiTheme {
        final Color accent;
        final Color startTop;
        final Color startBottom;
        final Color startHoverTop;
        final Color startHoverBottom;
        final Color border;
        final Color borderDark;
        final Color textShadow;

        TimeUiTheme(Color accent) {
            this.accent = accent;
            this.startTop = mix(accent, Color.WHITE, 0.12f);
            this.startBottom = mix(accent, Color.BLACK, 0.22f);
            this.startHoverTop = mix(accent, Color.WHITE, 0.23f);
            this.startHoverBottom = mix(accent, Color.BLACK, 0.12f);
            this.border = mix(accent, Color.WHITE, 0.46f);
            this.borderDark = mix(accent, Color.BLACK, 0.42f);
            this.textShadow = mix(accent, Color.BLACK, 0.62f);
        }

        static TimeUiTheme forName(String name) {
            if ("Green".equals(name)) return new TimeUiTheme(new Color(139, 206, 96));
            if ("Gray".equals(name)) return new TimeUiTheme(new Color(154, 166, 174));
            if ("Purple".equals(name)) return new TimeUiTheme(new Color(146, 104, 210));
            if ("Red".equals(name)) return new TimeUiTheme(new Color(214, 88, 88));
            if ("Orange".equals(name)) return new TimeUiTheme(new Color(214, 135, 61));
            if ("Yellow".equals(name)) return new TimeUiTheme(new Color(235, 181, 28));
            if ("Pink".equals(name)) return new TimeUiTheme(new Color(220, 105, 165));
            return new TimeUiTheme(new Color(98, 165, 225));
        }

        static Color mix(Color a, Color b, float amountOfB) {
            float t = Math.max(0f, Math.min(1f, amountOfB));
            int r = Math.round(a.getRed() + (b.getRed() - a.getRed()) * t);
            int g = Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t);
            int bl = Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t);
            return new Color(r, g, bl);
        }
    }

    // Settings > Gameplay > Default time control
    TimePreset selectedPreset = defaultPreset();

    /** "5 days", "1 hr", "3 min", "3 | 2" -- a name for a time control. */
    static String presetLabel(int seconds, int increment) {
        if (seconds % 86_400 == 0) return (seconds / 86_400) + (seconds == 86_400 ? " day" : " days");
        if (seconds % 3600 == 0) return (seconds / 3600) + " hr";
        if (increment > 0 && seconds % 60 == 0) return (seconds / 60) + " | " + increment;
        if (seconds % 60 == 0) return (seconds / 60) + " min";
        return seconds + " sec";
    }

    static TimePreset defaultPreset() {
        String label = AppSettings.defaultTimeControl();
        int[] t = AppSettings.parseTime(label);
        return new TimePreset(label, t[0], t[1]);
    }

    boolean achievementsReported = false;
    /** The game has a result (mate, draw, resign...) -- it can be reviewed now. */
    boolean gameFinished = false;
    /** Review was picked in a result popup: the game is leaving for Game Review. */
    boolean reviewRequested = false;

    // Remembered from the connection, which is closed by the time a result is recorded.
    Double knownOpponentRating;
    /** A rated game in progress: its code (see RatedGuard), set on the first move; else null. */
    String ratedCode;
    String knownOpponentName;

    final Runnable localPlayersListener = () -> SwingUtilities.invokeLater(() -> {
        if (bottomPlayerLabel == null || topPlayerLabel == null || !offlinePlayersEditable()) return;
        setupPlayerLabels();
        if (topPanel != null) topPanel.repaint();
        if (bottomPanel != null) bottomPanel.repaint();
    });

    static String myName() {
        try {
            AccountApiClient.Session session = AccountSession.get();
            if (session != null && session.profile() != null) {
                String n = session.profile().profileName();
                if (n == null || n.isBlank()) n = session.profile().username();
                if (n != null && !n.isBlank()) return n.trim();
            }
        } catch (Exception ignored) {
        }
        return "You";
    }

    /** Your name in an online game: your account name, or your guest name (like "Guest482913") when signed out. */
    static String onlineName() {
        AccountApiClient.Session session = AccountSession.get();
        return session != null && session.profile() != null ? myName() : AppSettings.guestName();
    }

    // ── the end-of-game window ───────────────────────────────────────────────

    boolean resultWindowOpen = false;
    GameDialogs.ResultWindow openResultWindow;
    double onlineMatchWhiteScore;
    double onlineMatchBlackScore;
    boolean matchScoreRecorded;
    boolean rematchRequested;
    JDialog rematchPopup;
    AccountApiClient.RatingUpdate lastRatingUpdate;
    boolean lastRatingFailed;

    /** Waits {@code ms} here while everything else keeps running (animations, clicks). */
    static void waitWhileAppRuns(int ms) {
        if (ms <= 0 || !SwingUtilities.isEventDispatchThread()) return;
        SecondaryLoop loop = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
        Timer t = new Timer(ms, e -> loop.exit());
        t.setRepeats(false);
        t.start();
        loop.enter();
    }

    /** The other player is gone (left the board after the game): no rematch. */
    boolean opponentLeft;

        Dimension lastFitSize;
        Dimension lastLeftScaleSize;

        /** Runs a sizing step right before the real layout, in the same pass. */
        final class SyncedLayout implements LayoutManager2 {
            final LayoutManager inner;
            final Runnable before;
            SyncedLayout(LayoutManager inner, Runnable before) { this.inner = inner; this.before = before; }
            @Override public void layoutContainer(Container c) { before.run(); inner.layoutContainer(c); }
            @Override public void addLayoutComponent(String n, Component c) { inner.addLayoutComponent(n, c); }
            @Override public void removeLayoutComponent(Component c) { inner.removeLayoutComponent(c); }
            @Override public Dimension preferredLayoutSize(Container c) { return inner.preferredLayoutSize(c); }
            @Override public Dimension minimumLayoutSize(Container c) { return inner.minimumLayoutSize(c); }
            @Override public void addLayoutComponent(Component c, Object k) {
                if (inner instanceof LayoutManager2) ((LayoutManager2) inner).addLayoutComponent(c, k);
                else inner.addLayoutComponent(k instanceof String ? (String) k : null, c);
            }
            @Override public Dimension maximumLayoutSize(Container c) {
                return inner instanceof LayoutManager2 ? ((LayoutManager2) inner).maximumLayoutSize(c)
                        : new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE);
            }
            @Override public float getLayoutAlignmentX(Container c) {
                return inner instanceof LayoutManager2 ? ((LayoutManager2) inner).getLayoutAlignmentX(c) : 0.5f;
            }
            @Override public float getLayoutAlignmentY(Container c) {
                return inner instanceof LayoutManager2 ? ((LayoutManager2) inner).getLayoutAlignmentY(c) : 0.5f;
            }
            @Override public void invalidateLayout(Container c) {
                if (inner instanceof LayoutManager2) ((LayoutManager2) inner).invalidateLayout(c);
            }
        }
        
        // Settings > Low time alerts: one warning when a player's clock reaches 10 seconds
        static final int LOW_TIME_ALERT_SECONDS = 10;
        boolean lowTimeAlertedWhite, lowTimeAlertedBlack;

        boolean analysisEngineFailed;






        
        // Format seconds into MM:SS
        static final int CLOCK_TICK_MS = 20;
        long clockTickNanos;

        boolean whiteClockRed, blackClockRed;

        // ── online chat ──────────────────────────────────────────────────────────
        ChatPanel chatPanel;
        final ChatPanel.Toast chatToast = new ChatPanel.Toast();

        static class CaptureSummary {
            int pawns;
            int knights;
            int bishops;
            int rooks;
            int queens;
            int zoglins;
            int advantage;
            /** The colour of the pieces taken (the other side's). */
            boolean capturedWhite;
        }

        // ── a dropped connection mid-game ──────────────────────────────────────
        //
        // The game pauses (clocks stop, board locked) and a banner counts down while
        // the connection is retried. The wait is 10% of the game's starting time (at
        // least 10 seconds; 60 seconds for untimed games). If it comes back, both sides
        // swap their move lists and clocks so nothing sent during the drop is lost. If
        // it doesn't, the player still here wins.

        int onlineInitialSeconds;
        boolean clockRanBeforeDrop;
        long reconnectDeadlineMs;
        ReconnectBanner reconnectBanner;
        Timer reconnectTicker;

        /** "Connection lost -- reconnecting... 0:42", over the board. */
        static final class ReconnectBanner extends JComponent {
            int secondsLeft;
            final Timer spin;
            float angle;

            ReconnectBanner() {
                setOpaque(false);
                setPreferredSize(new Dimension(AnalysisTheme.k(460), AnalysisTheme.k(150)));
                spin = new Timer(16, e -> { angle += 0.12f; repaint(); });
                spin.start();
                addMouseListener(new java.awt.event.MouseAdapter() { });   // the board behind stays untouchable
            }

            void setSecondsLeft(int s) {
                if (s != secondsLeft) { secondsLeft = s; repaint(); }
            }

            @Override public void removeNotify() {
                super.removeNotify();
                spin.stop();
            }

            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = AnalysisTheme.smooth(g);
                int w = getWidth(), h = getHeight();
                float arc = AnalysisTheme.k(26);
                g2.setColor(new Color(0, 0, 0, 90));
                g2.fill(new java.awt.geom.RoundRectangle2D.Float(3, 6, w - 6, h - 8, arc, arc));
                g2.setColor(new Color(36, 34, 44, 245));
                g2.fill(new java.awt.geom.RoundRectangle2D.Float(0, 0, w - 1, h - 6, arc, arc));
                g2.setColor(AnalysisTheme.alpha(AnalysisTheme.accent(this).base, 160));
                g2.setStroke(new BasicStroke(1.5f));
                g2.draw(new java.awt.geom.RoundRectangle2D.Float(0.75f, 0.75f, w - 2.5f, h - 7.5f, arc, arc));
                // spinner
                int sd = AnalysisTheme.k(38), sx = AnalysisTheme.k(30), sy = (h - 6 - sd) / 2;
                g2.setStroke(new BasicStroke(AnalysisTheme.k(4), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.setColor(new Color(255, 255, 255, 40));
                g2.drawOval(sx, sy, sd, sd);
                g2.setColor(AnalysisTheme.accent(this).text);
                g2.drawArc(sx, sy, sd, sd, (int) Math.toDegrees(-angle), 100);
                int tx = sx + sd + AnalysisTheme.k(22);
                g2.setColor(Color.WHITE);
                g2.setFont(AnalysisTheme.display(AnalysisTheme.k(26f)));
                g2.drawString("Connection lost", tx, (h - 6) / 2 - AnalysisTheme.k(6));
                g2.setFont(AnalysisTheme.medium(AnalysisTheme.k(18f)));
                g2.setColor(new Color(205, 200, 220));
                int m = Math.max(0, secondsLeft);
                g2.drawString("Reconnecting\u2026  " + (m / 60) + ":" + String.format("%02d", m % 60),
                        tx, (h - 6) / 2 + AnalysisTheme.k(24));
                g2.dispose();
            }
        }

        /** False after a takeback that couldn't rebuild the move list: the bot then works from the position. */
        boolean uciMovesReliable = true;

    class SpellDeckPanel extends JPanel {
        JPanel titlePanel;
        JLabel titleLabel;
        JPanel cardsPanel;
        ElixirBar elixirBar;
        List<SpellCardButton> cardButtons;
        double uiScale = 1.0;
        int lastLayoutWidth = -1;
        int responsiveWidth = SPELL_PANEL_W;

        SpellDeckPanel() {
            setOpaque(false);
            addComponentListener(new java.awt.event.ComponentAdapter() {
                @Override
                public void componentResized(java.awt.event.ComponentEvent e) {
                    int width = getWidth();
                    if (width <= 0 || width == lastLayoutWidth) return;
                    lastLayoutWidth = width;
                    Container parent = getParent();
                    if (parent != null) {
                        SwingUtilities.invokeLater(() -> {
                            parent.revalidate();
                            parent.repaint();
                        });
                    }
                }
            });
        }

        void configure(
                JPanel titlePanel,
                JLabel titleLabel,
                JPanel cardsPanel,
                ElixirBar elixirBar,
                List<SpellCardButton> cardButtons) {
            this.titlePanel = titlePanel;
            this.titleLabel = titleLabel;
            this.cardsPanel = cardsPanel;
            this.elixirBar = elixirBar;
            this.cardButtons = cardButtons;
        }

        double getUiScale() {
            return uiScale;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(responsiveWidth, Math.max(1,
                    (int) Math.round(responsiveWidth * SPELL_PANEL_H
                            / (double) SPELL_PANEL_W)));
        }

        @Override
        public Dimension getMinimumSize() {
            return getPreferredSize();
        }

        @Override
        public void doLayout() {
            uiScale = Math.max(0.01, getWidth() / (double) SPELL_PANEL_W);
            if (titleLabel != null) {
                titleLabel.setFont(new Font(
                        "Arial", Font.BOLD, Math.max(8, spellScaled(16, uiScale))));
            }
            if (titlePanel != null) {
                titlePanel.setBounds(
                        spellScaled(8, uiScale),
                        spellScaled(7, uiScale),
                        spellScaled(484, uiScale),
                        spellScaled(25, uiScale));
            }
            if (elixirBar != null) {
                Dimension barSize = new Dimension(
                        spellScaled(SPELL_BAR_W, uiScale),
                        spellScaled(SPELL_BAR_H, uiScale));
                elixirBar.setPreferredSize(barSize);
                elixirBar.setMinimumSize(barSize);
                elixirBar.setMaximumSize(barSize);
                elixirBar.setBounds(
                        spellScaled(20, uiScale),
                        spellScaled(186, uiScale),
                        barSize.width,
                        barSize.height);
            }
            if (cardsPanel != null) {
                Dimension cardsSize = new Dimension(
                        spellScaled(SPELL_CARDS_W, uiScale),
                        spellScaled(SPELL_CARDS_H, uiScale));
                cardsPanel.setPreferredSize(cardsSize);
                cardsPanel.setMinimumSize(cardsSize);
                cardsPanel.setMaximumSize(cardsSize);
                cardsPanel.setBounds(
                        spellScaled(13, uiScale),
                        spellScaled(36, uiScale),
                        cardsSize.width,
                        cardsSize.height);
            }
            if (cardButtons != null && !spellCardTransitionAnimating) {
                for (int i = 0; i < cardButtons.size(); i++) {
                    cardButtons.get(i).setBounds(getSpellSlotBounds(i, uiScale));
                }
            }
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            double sx = getWidth() / (double) SPELL_PANEL_W;
            double sy = getHeight() / (double) SPELL_PANEL_H;
            g2.scale(sx, sy);
            GradientPaint gp = new GradientPaint(0, 0, new Color(17, 92, 168), 0, SPELL_PANEL_H, new Color(10, 45, 114));
            g2.setPaint(gp);
            g2.fillRoundRect(0, 0, SPELL_PANEL_W, SPELL_PANEL_H, 14, 14);
            g2.setColor(new Color(115, 181, 248));
            g2.drawRoundRect(1, 1, SPELL_PANEL_W - 3, SPELL_PANEL_H - 3, 14, 14);
            g2.setColor(new Color(4, 23, 63, 145));
            g2.fillRoundRect(8, 8, SPELL_PANEL_W - 16, SPELL_PANEL_H - 16, 10, 10);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    static class PlayerInfoBarPanel extends JPanel {
        PlayerInfoBarPanel() {
            setOpaque(false);
        }
        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            // transparent, like the Analysis player rows -- the backdrop shows through
            g2.dispose();
            super.paintComponent(g);
        }
    }

    static class RoundedClockLabel extends JLabel {
        float pauseOverlayAlpha = 0f;

        RoundedClockLabel(String text) {
            super(text);
            setOpaque(false);
        }

        void setPauseOverlayAlpha(float alpha) {
            pauseOverlayAlpha = Math.max(0f, Math.min(1f, alpha));
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            int arc = 18;
            arc = Math.max(12, h / 3);
            g2.setColor(AnalysisTheme.CARD);
            g2.fillRoundRect(0, 0, w - 1, h - 1, arc, arc);
            g2.setColor(AnalysisTheme.CARD_BORDER);
            g2.setStroke(new BasicStroke(1.5f));
            g2.drawRoundRect(0, 0, w - 1, h - 1, arc, arc);

            String text = getText();
            if (text != null && !text.isEmpty()) {
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g2.setFont(getFont());
                FontMetrics fm = g2.getFontMetrics();
                int tx = (w - fm.stringWidth(text)) / 2;
                int ty = (h - fm.getHeight()) / 2 + fm.getAscent();
                g2.setColor(getForeground());
                g2.drawString(text, tx, ty);
            }
            if (pauseOverlayAlpha > 0f) {
                int alpha = Math.round(178f * pauseOverlayAlpha);
                g2.setPaint(new GradientPaint(
                    0, 0, new Color(155, 158, 164, alpha),
                    0, h, new Color(92, 96, 104, alpha)
                ));
                g2.fillRoundRect(0, 0, w, h, arc, arc);
                g2.setColor(new Color(225, 227, 232, Math.round(90f * pauseOverlayAlpha)));
                g2.drawRoundRect(1, 1, w - 3, h - 3, arc - 2, arc - 2);
            }
            g2.dispose();
        }
    }

    // ── bot portraits, for the player rows (loaded once each) ──
    static final java.util.Map<ChessBot, java.awt.image.BufferedImage> BOT_PORTRAITS = new java.util.HashMap<>();

    volatile java.awt.image.BufferedImage opponentPicture;
    /** Whose picture that is (a new opponent, e.g. in another game, needs their own). */
    volatile String opponentPictureUid;
    /** Watches the opponent's profile version: a moderator's rename or picture removal shows at once. */
    FirebaseLink.Listening opponentProfileWatch;
    volatile boolean opponentPictureAsked;
    int opponentPictureTries;

    static java.awt.image.BufferedImage botPortrait(ChessBot bot) {
        if (bot == null) return null;
        if (BOT_PORTRAITS.containsKey(bot)) return BOT_PORTRAITS.get(bot);
        String base = bot == ChessBot.BOBBY_BEGINNER ? "bobby"
                : bot == ChessBot.CASUAL_CARL ? "Carl"
                : bot == ChessBot.TACTICAL_TOM ? "Tom"
                : bot == ChessBot.STRATEGIC_SARAH ? "Sarah" : "levi";
        java.awt.image.BufferedImage img = null;
        for (String ext : new String[]{".png", ".jpg", ".jpeg"}) {
            try {
                java.net.URL url = ChessGame.class.getResource("/assets/avatars/" + base + ext);
                if (url == null) continue;
                java.awt.image.BufferedImage full = javax.imageio.ImageIO.read(url);
                if (full == null) continue;
                // shrink once to tile size (the tile is about 70 px; 2x for sharp screens)
                int side = 160;
                img = new java.awt.image.BufferedImage(side, side, java.awt.image.BufferedImage.TYPE_INT_ARGB);
                Graphics2D g = img.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                int s = Math.min(full.getWidth(), full.getHeight());
                g.drawImage(full, 0, 0, side, side, (full.getWidth() - s) / 2, (full.getHeight() - s) / 2,
                        (full.getWidth() + s) / 2, (full.getHeight() + s) / 2, null);
                g.dispose();
                break;
            } catch (Exception ignored) {
            }
        }
        BOT_PORTRAITS.put(bot, img);
        return img;
    }

    static class PlayerAvatarCard extends JComponent {
        final JLabel nameLabel;
        final java.util.function.BooleanSupplier whiteSide;
        final java.util.function.Supplier<java.awt.image.BufferedImage> picture;
        float hover;
        boolean hoverTarget;
        Timer hoverTimer;

        PlayerAvatarCard(JLabel nameLabel, java.util.function.BooleanSupplier whiteSide,
                java.util.function.Supplier<java.awt.image.BufferedImage> picture) {
            this.nameLabel = nameLabel;
            this.whiteSide = whiteSide;
            this.picture = picture;
            setOpaque(false);
            setPreferredSize(new Dimension(72, 72));
            setMinimumSize(new Dimension(72, 72));
            setMaximumSize(new Dimension(72, 72));
            // the letter comes from the name: a new name (focus mode on/off...) redraws it whole
            if (nameLabel != null) nameLabel.addPropertyChangeListener("text", e -> repaint());
        }

        /** What was drawn last (picture, name, colour): if it changed, the whole tile is redrawn. */
        private Object lastPicture;
        private String lastName;
        private Boolean lastWhite;

        /** Fades the "edit" pencil in or out over the picture. */
        void setHover(boolean on) {
            hoverTarget = on;
            if (hoverTimer == null) {
                hoverTimer = AnimationTiming.createUiTimer(e -> {
                    float step = AnimationTiming.FRAME_DELAY_MS / 150f;
                    hover = Math.max(0f, Math.min(1f, hover + (hoverTarget ? step : -step)));
                    if (hover <= 0f || hover >= 1f) hoverTimer.stop();
                    repaint();
                });
            }
            hoverTimer.restart();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            int w = getWidth();
            int h = getHeight();
            // the same rounded tile as the Analysis board's players: picture, or the letter
            int sz = Math.min(w, h) - 2;
            int y = (h - sz) / 2;
            boolean white = whiteSide == null || whiteSide.getAsBoolean();
            String name = nameLabel == null ? "?" : nameLabel.getText();
            java.awt.image.BufferedImage img = picture == null ? null : picture.get();
            // only part of it being redrawn (the board next to it, say) while what it shows has
            // changed would leave half the old tile and half the new one: redraw all of it
            boolean changed = img != lastPicture || !java.util.Objects.equals(name, lastName)
                    || !Boolean.valueOf(white).equals(lastWhite);
            lastPicture = img;
            lastName = name;
            lastWhite = white;
            Rectangle clip = g.getClipBounds();
            if (changed && clip != null && !clip.contains(0, 0, w, h)) repaint();
            AnalysisPlayers.paint(g2, 1, y, sz, white, img, name);
            float t = hover * hover * (3f - 2f * hover);
            if (t > 0.01f) {
                g2.setColor(new Color(0, 0, 0, Math.round(120 * t)));
                g2.fill(new java.awt.geom.RoundRectangle2D.Float(1, y, sz, sz, sz * 0.32f, sz * 0.32f));
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, t));
                AnalysisPlayers.pencil(g2, 1 + sz / 2f, y + sz / 2f, sz * 0.36f, Color.WHITE);
            }
            g2.dispose();
        }
    }

    static class CapturedMaterialStrip extends JComponent {
        CaptureSummary summary = new CaptureSummary();
        Font pieceFont = new Font("Segoe UI Symbol", Font.PLAIN, 21);
        Font advFont = AnalysisTheme.display(19f);         // Baloo 2, like the rest of the game
        double visualScale = 1.0;

        CapturedMaterialStrip() {
            setOpaque(false);
            setPreferredSize(new Dimension(280, 26));
            setMinimumSize(new Dimension(160, 24));
            setMaximumSize(new Dimension(340, 28));
            setAlignmentX(Component.LEFT_ALIGNMENT);
        }

        void setSummary(CaptureSummary s) {
            if (s == null) s = new CaptureSummary();
            summary = s;
            repaint();
        }

        void setVisualScale(double scale) {
            visualScale = Math.max(0.01, scale);
            pieceFont = new Font("Segoe UI Symbol", Font.PLAIN, Math.max(8, (int) Math.round(21 * visualScale)));
            advFont = AnalysisTheme.display(Math.max(8, (int) Math.round(19 * visualScale)));
            setPreferredSize(new Dimension(
                Math.max(1, (int) Math.round(280 * visualScale)),
                Math.max(1, (int) Math.round(26 * visualScale))
            ));
            setMinimumSize(new Dimension(
                Math.max(1, (int) Math.round(160 * visualScale)),
                Math.max(1, (int) Math.round(24 * visualScale))
            ));
            setMaximumSize(new Dimension(
                Math.max(1, (int) Math.round(340 * visualScale)),
                Math.max(1, (int) Math.round(28 * visualScale))
            ));
            revalidate();
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g2.setColor(new Color(150, 150, 150));
            g2.setFont(pieceFont);

            int x = 0;
            int baseline = Math.max(1, (int) Math.round(20 * visualScale));
            // the taken pieces in the current piece set (piece indexes as in the piece classes)
            x = drawGroup(g2, 5, summary.pawns, x);
            x = drawGroup(g2, 4, summary.knights, x);
            x = drawGroup(g2, 3, summary.bishops, x);
            x = drawGroup(g2, 2, summary.rooks, x);
            x = drawGroup(g2, 1, summary.queens, x);
            x = drawGroup(g2, 1, summary.zoglins, x);         // a Zoglin: the queen's picture

            if (summary.advantage > 0) {
                g2.setFont(advFont);
                g2.setColor(new Color(230, 230, 230));
                g2.drawString("+" + summary.advantage, x + Math.max(2, (int) Math.round(10 * visualScale)), baseline);
            }
            g2.dispose();
        }

        /** {@code count} copies of a piece's picture, overlapping a little; returns where the next group starts. */
        int drawGroup(Graphics2D g2, int pieceIndex, int count, int xStart) {
            if (count <= 0) return xStart;
            // the bottom of the strip can be hidden under the board below it, so the pieces
            // stand on the same line as the "+1" next to them (which always shows) and never
            // reach lower than that
            int baseline = Math.max(1, (int) Math.round(20 * visualScale));
            int size = Math.max(8, (int) Math.round(22 * visualScale));
            int top = Math.max(0, baseline - size + Math.max(1, size / 12));   // (the picture has a little room under the piece)
            int step = Math.max(1, size * 11 / 20);               // each one overlaps the last
            java.awt.image.BufferedImage img = Piece.image(summary.capturedWhite, pieceIndex);
            int x = xStart;
            for (int i = 0; i < count; i++) {
                if (img != null) {
                    g2.drawImage(img, x, top, size, size, null);
                } else {                                       // the set didn't load: a plain disc
                    g2.fillOval(x + size / 4, top + size / 4, size / 2, size / 2);
                }
                x += step;
            }
            return x + (size - step) + Math.max(2, (int) Math.round(5 * visualScale));
        }
    }

    class ElixirBar extends JComponent {
        int value;
        void setValue(int v) {
            value = Math.max(0, Math.min(10, v));
            repaint();
        }
        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.scale(
                    getWidth() / (double) SPELL_BAR_W,
                    getHeight() / (double) SPELL_BAR_H);
            int w = SPELL_BAR_W, h = SPELL_BAR_H;
            int badgeW = 104;
            int badgeH = 28;
            int barH = h - badgeH + 4;
            int barY = 0;
            int badgeX = (w - badgeW) / 2;
            int badgeY = h - badgeH;

            // Outer blue shell
            g2.setPaint(new GradientPaint(0, 0, new Color(45, 108, 216), 0, barH, new Color(24, 67, 160)));
            g2.fillRoundRect(0, barY, w, barH, 20, 20);
            g2.setColor(new Color(166, 213, 255));
            g2.drawRoundRect(1, barY + 1, w - 3, barH - 3, 20, 20);

            // Inner track
            int pad = 8;
            int trackX = pad;
            int trackY = barY + 7;
            int trackW = w - pad * 2;
            int trackH = barH - 14;
            g2.setPaint(new GradientPaint(0, trackY, new Color(18, 52, 126), 0, trackY + trackH, new Color(9, 34, 94)));
            g2.fillRoundRect(trackX, trackY, trackW, trackH, 14, 14);
            g2.setColor(new Color(120, 178, 255, 170));
            g2.drawRoundRect(trackX, trackY, trackW - 1, trackH - 1, 14, 14);

            // 10 segmented elixir cells
            int segGap = 3;
            int segW = (trackW - segGap * 11) / 10;
            int segH = trackH - 6;
            int segY = trackY + 3;
            for (int i = 0; i < 10; i++) {
                int segX = trackX + segGap + i * (segW + segGap);
                boolean filled = i < value;
                if (filled) {
                    g2.setPaint(new GradientPaint(segX, segY, new Color(203, 126, 255), segX, segY + segH, new Color(126, 45, 217)));
                    g2.fillRoundRect(segX, segY, segW, segH, 8, 8);
                    int shimmer = (int) ((spellAnimPhase % 1.0f) * Math.max(1, segW));
                    g2.setColor(new Color(255, 255, 255, 55));
                    g2.fillRect(segX + shimmer, segY + 1, Math.min(5, segW), segH - 2);
                } else {
                    g2.setPaint(new GradientPaint(segX, segY, new Color(36, 66, 138), segX, segY + segH, new Color(20, 50, 118)));
                    g2.fillRoundRect(segX, segY, segW, segH, 8, 8);
                }
                g2.setColor(new Color(14, 29, 77, 160));
                g2.drawRoundRect(segX, segY, segW - 1, segH - 1, 8, 8);
            }

            // Bottom value badge
            g2.setPaint(new GradientPaint(0, badgeY, new Color(45, 108, 216), 0, badgeY + badgeH, new Color(24, 67, 160)));
            g2.fillRoundRect(badgeX, badgeY, badgeW, badgeH, 14, 14);
            g2.setColor(new Color(166, 213, 255));
            g2.drawRoundRect(badgeX, badgeY, badgeW - 1, badgeH - 1, 14, 14);
            g2.setFont(new Font("Arial", Font.BOLD, 20));
            g2.setColor(Color.WHITE);
            String txt = value + " / 10";
            FontMetrics fm = g2.getFontMetrics();
            int tx = badgeX + (badgeW - fm.stringWidth(txt)) / 2;
            int ty = badgeY + ((badgeH - fm.getHeight()) / 2) + fm.getAscent();
            g2.drawString(txt, tx, ty);
            g2.dispose();
        }
    }

    class SpellCardButton extends JButton {
        float visualLift = 0f;
        float targetLift = 0f;
        boolean selectedVisual = false;
        long selectedSinceMs = 0L;
        boolean glazeActive = false;
        long glazeStartedAtMs = 0L;
        Timer liftTimer;
        Timer fxTimer;
        boolean previewOnly = false;
        String spellId;
        String spellName = "";
        int spellCost = 0;
        BufferedImage artImage;
        BufferedImage artGrayImage;
        SpellCardButton() {
            setFont(new Font("Arial", Font.BOLD, 12));
            setFocusPainted(false);
            setForeground(Color.WHITE);
            setContentAreaFilled(false);
            setBorder(BorderFactory.createEmptyBorder());
            setCursor(new Cursor(Cursor.HAND_CURSOR));
            setPreferredSize(new Dimension(90, 135));
            setMinimumSize(new Dimension(90, 135));
            setMaximumSize(new Dimension(90, 135));
            setHorizontalTextPosition(SwingConstants.CENTER);
            setVerticalTextPosition(SwingConstants.CENTER);
            liftTimer = AnimationTiming.createUiTimer(e -> {
                float diff = targetLift - visualLift;
                if (Math.abs(diff) < 0.4f) {
                    visualLift = targetLift;
                    SpellCardButton.this.liftTimer.stop();
                } else {
                    double frameAdjustedEase = 1.0 - Math.pow(
                            1.0 - 0.35,
                            AnimationTiming.FRAME_SCALE_FROM_16_MS);
                    visualLift += diff * (float) frameAdjustedEase;
                }
                repaint();
            });
            fxTimer = AnimationTiming.createUiTimer(e -> {
                if (isShowing()) repaint();
            });
            addHierarchyListener(event -> {
                if ((event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) == 0) return;
                if (isShowing()) {
                    fxTimer.start();
                } else {
                    fxTimer.stop();
                    liftTimer.stop();
                }
            });
            addMouseListener(new java.awt.event.MouseAdapter() {
                @Override public void mousePressed(java.awt.event.MouseEvent e) {
                    if (!previewOnly && !selectedVisual) setLift(-4f);
                }
                @Override public void mouseReleased(java.awt.event.MouseEvent e) {
                    if (!previewOnly && !selectedVisual) setLift(0f);
                }
                @Override public void mouseExited(java.awt.event.MouseEvent e) {
                    if (!previewOnly && !selectedVisual) setLift(0f);
                }
            });
        }
        void setSpellData(String spellId, Spell spell, boolean previewOnly) {
            this.spellId = spellId;
            this.previewOnly = previewOnly;
            if (spell != null) {
                this.spellName = spell.getName();
                this.spellCost = spell.getCost();
                // Keep art visible for both active cards and NEXT preview.
                this.artImage = loadSpellArt(spellId);
                this.artGrayImage = loadSpellArtGray(spellId);
            } else {
                this.spellName = "";
                this.spellCost = 0;
                this.artImage = null;
                this.artGrayImage = null;
            }
            if (previewOnly) {
                setCursor(Cursor.getDefaultCursor());
            } else {
                setCursor(new Cursor(Cursor.HAND_CURSOR));
            }
            repaint();
        }
        void setLift(float lift) {
            targetLift = lift;
            if (!liftTimer.isRunning()) liftTimer.start();
        }
        void pulsePop() {
            setLift(-8f);
            Timer t = new Timer(120, e -> setLift(0f));
            t.setRepeats(false);
            t.start();
        }
        void setSelectedVisual(boolean selected) {
            boolean wasSelected = this.selectedVisual;
            this.selectedVisual = selected;
            if (previewOnly) selected = false;
            if (selected) {
                if (!wasSelected) selectedSinceMs = System.currentTimeMillis();
                setLift(-8f);
            } else {
                selectedSinceMs = 0L;
                glazeActive = false;
                glazeStartedAtMs = 0L;
                setLift(0f);
            }
        }
        void setGlazeActive(boolean active) {
            if (previewOnly) active = false;
            if (active && !glazeActive) glazeStartedAtMs = System.currentTimeMillis();
            if (!active) glazeStartedAtMs = 0L;
            glazeActive = active;
            repaint();
        }
        Color[] getSpellColors() {
            if (spellId == null) return new Color[]{new Color(56, 88, 148), new Color(26, 56, 116)};
            switch (spellId) {
                case SpellManager.FIREBALL: return new Color[]{new Color(255, 120, 38), new Color(172, 48, 13)};   // Molten red-orange
                case SpellManager.FREEZE: return new Color[]{new Color(94, 230, 255), new Color(22, 124, 230)};    // Electric ice blue
                case SpellManager.SHIELD: return new Color[]{new Color(67, 220, 125), new Color(24, 137, 76)};     // Emerald green
                case SpellManager.ENDERMAN: return new Color[]{new Color(157, 100, 255), new Color(81, 32, 172)};  // Void purple
                case SpellManager.URIEL: return new Color[]{new Color(255, 217, 96), new Color(207, 141, 24)};     // Radiant gold
                case SpellManager.FOG: return new Color[]{new Color(103, 214, 199), new Color(36, 126, 132)};      // Storm teal
                case SpellManager.BOMBER: return new Color[]{new Color(120, 236, 82), new Color(48, 154, 42)};     // Creeper green
                case SpellManager.ZOGLIN: return new Color[]{new Color(227, 72, 82), new Color(134, 20, 30)};      // Blood red
                default: return new Color[]{new Color(56, 88, 148), new Color(26, 56, 116)};
            }
        }
        Color[] getBorderTheme() {
            if (spellId == null) return new Color[]{new Color(160, 96, 38), new Color(72, 22, 10), new Color(255, 185, 74)};
            switch (spellId) {
                case SpellManager.FIREBALL: return new Color[]{new Color(255, 146, 44), new Color(130, 34, 10), new Color(255, 194, 78)}; // Orange
                case SpellManager.FREEZE: return new Color[]{new Color(97, 183, 255), new Color(22, 68, 150), new Color(160, 220, 255)}; // Blue
                case SpellManager.SHIELD: return new Color[]{new Color(74, 213, 118), new Color(17, 102, 56), new Color(150, 241, 183)}; // Emerald Green
                case SpellManager.ENDERMAN: return new Color[]{new Color(169, 106, 255), new Color(66, 26, 138), new Color(212, 166, 255)}; // Purple
                case SpellManager.URIEL: return new Color[]{new Color(255, 214, 95), new Color(136, 84, 14), new Color(255, 234, 160)}; // Gold
                case SpellManager.FOG: return new Color[]{new Color(87, 206, 190), new Color(18, 102, 111), new Color(164, 235, 226)}; // Storm Teal
                case SpellManager.BOMBER: return new Color[]{new Color(119, 227, 85), new Color(32, 110, 24), new Color(188, 255, 166)}; // Creeper Green
                case SpellManager.ZOGLIN: return new Color[]{new Color(228, 70, 80), new Color(108, 16, 24), new Color(255, 160, 170)}; // Blood red
                default: return new Color[]{new Color(160, 96, 38), new Color(72, 22, 10), new Color(255, 185, 74)};
            }
        }
        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            int designW = previewOnly ? SPELL_NEXT_W : SPELL_CARD_W;
            int designH = previewOnly ? SPELL_NEXT_H : SPELL_CARD_H;
            g2.scale(
                    getWidth() / (double) designW,
                    getHeight() / (double) designH);
            long nowMs = System.currentTimeMillis();
            boolean selectedCard = selectedVisual && !previewOnly;
            float selectedFloat = selectedCard
                ? 1.1f * (float) Math.sin((nowMs - selectedSinceMs) * (2.0 * Math.PI / 2100.0))
                : 0f;
            g2.translate(0, visualLift + selectedFloat);
            int w = designW;
            int h = designH;
            Color[] borderTheme = getBorderTheme();
            float pulse = 0.5f + 0.5f * (float) Math.sin(nowMs * (2.0 * Math.PI / 1800.0));
            boolean disabledCard = !isEnabled() && !previewOnly;

            // Fireball-style molten outer frame for all cards
            if (disabledCard) {
                int gTop = Math.round(120 + 22 * pulse);
                int gBot = Math.round(72 + 16 * pulse);
                g2.setPaint(new GradientPaint(0, 0, new Color(gTop, gTop, gTop), 0, h, new Color(gBot, gBot, gBot)));
            } else {
                g2.setPaint(new GradientPaint(0, 0, borderTheme[0], 0, h, borderTheme[1]));
            }
            g2.fillRoundRect(0, 0, w, h, 18, 18);
            if (disabledCard) {
                int edge = Math.round(132 + 26 * pulse);
                g2.setColor(new Color(edge, edge, edge, 235));
            } else {
                g2.setColor(selectedVisual ? new Color(255, 231, 132) : new Color(30, 18, 22));
            }
            g2.setStroke(new BasicStroke(selectedVisual ? 3.2f : 2.2f));
            g2.drawRoundRect(1, 1, w - 3, h - 3, 18, 18);

            // Inner dark border line
            if (disabledCard) {
                int inner = Math.round(94 + 20 * pulse);
                g2.setColor(new Color(inner, inner, inner, 210));
            } else {
                g2.setColor(new Color(borderTheme[2].getRed(), borderTheme[2].getGreen(), borderTheme[2].getBlue(), 190));
            }
            g2.setStroke(new BasicStroke(1.2f));
            g2.drawRoundRect(4, 4, w - 9, h - 9, 14, 14);

            // Art area placeholder
            int artPad = 8;
            int artX = artPad, artY = 8, artW = w - artPad * 2, artH = h - 40;
            Color[] spellColors = getSpellColors();
            if (!isEnabled() && !previewOnly) {
                spellColors = new Color[]{new Color(114, 126, 145), new Color(79, 90, 108)};
            }
            Shape oldClip = g2.getClip();
            g2.clip(new java.awt.geom.RoundRectangle2D.Float(artX, artY, artW, artH, 10, 10)); // clip() intersects with the current clip (setClip replaced it and could draw outside a scrolled/clipped area)
            if (artImage != null) {
                BufferedImage imgToDraw = (!isEnabled() && !previewOnly && artGrayImage != null) ? artGrayImage : artImage;
                drawImageCover(g2, imgToDraw, artX, artY, artW, artH);
                if (!isEnabled() && !previewOnly) {
                    g2.setColor(new Color(30, 30, 30, 70));
                    g2.fillRect(artX, artY, artW, artH);
                }
            } else {
                g2.setPaint(new GradientPaint(artX, artY, spellColors[0], artX, artY + artH, spellColors[1]));
                g2.fillRoundRect(artX, artY, artW, artH, 10, 10);
                g2.setColor(new Color(255, 255, 255, 42));
                g2.fillOval(artX + 6, artY + 4, artW - 12, artH / 2);
            }
            g2.setClip(oldClip);
            g2.setColor(new Color(19, 30, 53, 130));
            g2.drawRoundRect(artX, artY, artW - 1, artH - 1, 10, 10);

            // Title ribbon
            int ribbonH = 24;
            int ribbonY = h - ribbonH - 12; // slight overlap into art area
            g2.setPaint(new GradientPaint(0, ribbonY, new Color(180, 86, 255), 0, ribbonY + ribbonH, new Color(88, 34, 176)));
            if (previewOnly) {
                g2.setPaint(new GradientPaint(0, ribbonY, new Color(96, 122, 169), 0, ribbonY + ribbonH, new Color(66, 88, 128)));
            }
            g2.fillRoundRect(8, ribbonY, w - 16, ribbonH, 10, 10);
            g2.setColor(new Color(214, 158, 255));
            g2.drawRoundRect(8, ribbonY, w - 17, ribbonH - 1, 10, 10);

            // Name text
            g2.setColor((!isEnabled() && !previewOnly) ? new Color(205, 205, 205) : Color.WHITE);
            int baseSize = previewOnly ? 13 : 14;
            Font nameFont = new Font("Arial", Font.BOLD, baseSize);
            g2.setFont(nameFont);
            String nm = (spellName == null || spellName.isEmpty()) ? "Spell" : spellName;
            int maxW = w - 22;
            FontMetrics fm = g2.getFontMetrics();
            while (fm.stringWidth(nm) > maxW && baseSize > 10) {
                baseSize--;
                nameFont = new Font("Arial", Font.BOLD, baseSize);
                g2.setFont(nameFont);
                fm = g2.getFontMetrics();
            }
            while (fm.stringWidth(nm) > maxW && nm.length() > 3) nm = nm.substring(0, nm.length() - 1);
            int nx = (w - fm.stringWidth(nm)) / 2;
            g2.drawString(nm, nx, ribbonY + 17);

            // Cost gem (top-left)
            if (!previewOnly) {
                int gemR = 16;
                g2.setPaint(new GradientPaint(0, 0, new Color(181, 99, 255), 0, gemR * 2, new Color(117, 45, 209)));
                g2.fillOval(-3, -3, gemR * 2, gemR * 2);
                g2.setColor(new Color(71, 27, 131));
                g2.drawOval(-3, -3, gemR * 2 - 1, gemR * 2 - 1);

                g2.setColor((!isEnabled() && !previewOnly) ? new Color(218, 218, 218) : Color.WHITE);
                g2.setFont(new Font("Arial", Font.BOLD, 16));
                String costTxt = String.valueOf(spellCost);
                FontMetrics cfm = g2.getFontMetrics();
                g2.drawString(costTxt, 13 - cfm.stringWidth(costTxt) / 2, 18);
            }

            if (previewOnly) {
                g2.setColor(Color.WHITE);
                g2.setFont(new Font("Arial", Font.BOLD, 13));
                String nextTxt = "NEXT";
                FontMetrics nfm = g2.getFontMetrics();
                int nx2 = (w - nfm.stringWidth(nextTxt)) / 2;
                // subtle shadow + centered label
                g2.setColor(new Color(14, 31, 72, 210));
                g2.drawString(nextTxt, nx2 + 1, 15);
                g2.setColor(new Color(235, 244, 255));
                g2.drawString(nextTxt, nx2, 14);
            }

            long glazeCycleElapsedMs = glazeActive ? (nowMs - glazeStartedAtMs) % 10000L : 0L;
            if (selectedCard && glazeActive && isEnabled() && glazeCycleElapsedMs < 1400L) {
                Shape cardClip = new java.awt.geom.RoundRectangle2D.Float(1, 1, w - 2, h - 2, 18, 18);
                Shape previousClip = g2.getClip();
                g2.clip(cardClip);

                float glazePhase = glazeCycleElapsedMs / 1400f;
                float diagonalLength = w + h;
                float center = -42f + glazePhase * (diagonalLength + 84f);
                float halfBand = 18f;
                float s1 = center - halfBand;
                float s2 = center + halfBand;
                float reach = Math.max(w, h) + 60f;

                java.awt.geom.Path2D.Float band = new java.awt.geom.Path2D.Float();
                band.moveTo(s1 + reach, -reach);
                band.lineTo(s2 + reach, -reach);
                band.lineTo(s2 - reach, reach);
                band.lineTo(s1 - reach, reach);
                band.closePath();

                g2.setPaint(new LinearGradientPaint(
                    s1 / 2f, s1 / 2f,
                    s2 / 2f, s2 / 2f,
                    new float[]{0f, 0.48f, 0.52f, 1f},
                    new Color[]{
                        new Color(255, 255, 255, 0),
                        new Color(borderTheme[2].getRed(), borderTheme[2].getGreen(), borderTheme[2].getBlue(), 100),
                        new Color(255, 255, 255, 145),
                        new Color(255, 255, 255, 0)
                    }
                ));
                g2.fill(band);
                g2.setClip(previousClip);
            }
            g2.dispose();
        }

        void drawImageCover(
                Graphics2D graphics,
                BufferedImage image,
                int x,
                int y,
                int width,
                int height) {
            double scale = Math.max(
                    width / (double) image.getWidth(),
                    height / (double) image.getHeight());
            int drawWidth = Math.max(1, (int) Math.ceil(image.getWidth() * scale));
            int drawHeight = Math.max(1, (int) Math.ceil(image.getHeight() * scale));
            int drawX = x + (width - drawWidth) / 2;
            int drawY = y + (height - drawHeight) / 2;
            Object previousInterpolation = graphics.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
            graphics.setRenderingHint(
                    RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.drawImage(image, drawX, drawY, drawWidth, drawHeight, null);
            if (previousInterpolation != null) {
                graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, previousInterpolation);
            }
        }
    }

    static int spellScaled(int value, double scale) {
        return Math.max(1, (int) Math.round(value * scale));
    }

    static void drawEndermanAbsorptionFx(
            Graphics2D source, float targetX, float targetY, float progress) {
        if (progress < 0.52f) return;
        float impactT = Math.max(0f, Math.min(1f, (progress - 0.52f) / 0.48f));
        float pulse = (float) Math.sin(Math.PI * impactT);
        Graphics2D g = (Graphics2D) source.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        float outerRadius = 18f + pulse * 54f;
        g.setStroke(new BasicStroke(3f + pulse * 5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(174, 91, 255, Math.round(150f * pulse)));
        g.drawOval(
                Math.round(targetX - outerRadius),
                Math.round(targetY - outerRadius),
                Math.round(outerRadius * 2f),
                Math.round(outerRadius * 2f));

        for (int i = 0; i < 18; i++) {
            double angle = i * Math.PI * 2.0 / 18.0 + impactT * 1.8;
            float distance = (1f - impactT) * (32f + (i % 5) * 7f);
            int size = 3 + i % 4;
            int px = Math.round(targetX + (float) Math.cos(angle) * distance);
            int py = Math.round(targetY + (float) Math.sin(angle) * distance);
            g.setColor(new Color(
                    135 + (i % 3) * 24,
                    52,
                    225 + (i % 2) * 25,
                    Math.round(205f * pulse)));
            g.fillRect(px - size / 2, py - size / 2, size, size);
        }
        g.dispose();
    }

    static float quadraticCurve(float start, float control, float end, float t) {
        float inverse = 1f - t;
        return inverse * inverse * start + 2f * inverse * t * control + t * t * end;
    }

    static float smootherStep(float t) {
        t = Math.max(0f, Math.min(1f, t));
        return t * t * t * (t * (t * 6f - 15f) + 10f);
    }

    static JScrollPane firstVisibleScroll(Component c) {
        if (c instanceof JScrollPane && c.isShowing()) return (JScrollPane) c;
        if (c instanceof Container) {
            for (Component k : ((Container) c).getComponents()) {
                JScrollPane found = firstVisibleScroll(k);
                if (found != null) return found;
            }
        }
        return null;
    }

    /** A vertical list that always fills the scroll pane's width. */
    static final class TrackWidthPanel extends JPanel implements Scrollable {
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return AnalysisTheme.k(24); }
        @Override public int getScrollableBlockIncrement(Rectangle r, int o, int d) { return r.height; }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }

    static boolean isSamePreset(TimePreset a, TimePreset b) {
        return a != null && b != null && a.initialSeconds == b.initialSeconds
            && a.incrementSeconds == b.incrementSeconds;
    }

    // ── time control fold / unfold (Start Game / Reset) ─────────────────────

    TimePanelGhost timePanelGhost;
    static final int TIME_PANEL_FOLD_MS = 420;

    static void layoutTree(Component c) {
        if (c instanceof Container) {
            Container k = (Container) c;
            k.doLayout();
            for (Component child : k.getComponents()) layoutTree(child);
        }
    }

    /**
     * Stands in for the time control while it folds away or unfolds: a picture of it
     * whose height eases between full and zero (the moves list below follows it) while
     * it fades and drifts slightly upward -- one smooth motion, no layout jumps.
     */
    final class TimePanelGhost extends JComponent {
        final java.awt.image.BufferedImage pic;
        final boolean expanding;
        final Runnable onDone;
        float f;          // 0 = folded away, 1 = fully open
        Timer timer;
        boolean finished;

        TimePanelGhost(java.awt.image.BufferedImage pic, boolean expanding, Runnable onDone) {
            this.pic = pic;
            this.expanding = expanding;
            this.onDone = onDone;
            this.f = expanding ? 0f : 1f;
            setOpaque(false);
        }

        @Override public Dimension getPreferredSize() {
            return new Dimension(10, Math.round(pic.getHeight() * f));
        }
        @Override public Dimension getMinimumSize() { return getPreferredSize(); }

        void start() {
            long t0 = System.nanoTime();
            timer = new Timer(8, null);
            timer.setCoalesce(true);
            timer.addActionListener(e -> {
                double t = Math.min(1.0, (System.nanoTime() - t0) / 1_000_000.0 / TIME_PANEL_FOLD_MS);
                float eased = SmoothFade.inOut(t);
                f = expanding ? eased : 1f - eased;
                Container parent = getParent();
                if (parent != null) {
                    parent.invalidate();
                    parent.validate();
                    if (parent instanceof JComponent) SmoothFade.paintNow((JComponent) parent);
                }
                if (t >= 1.0) finishNow();
            });
            timer.start();
        }

        void finishNow() {
            if (finished) return;
            finished = true;
            if (timer != null) timer.stop();
            Container parent = getParent();
            if (parent != null) parent.remove(this);
            if (timePanelGhost == this) timePanelGhost = null;
            onDone.run();
            if (parent != null) {
                parent.revalidate();
                parent.repaint();
            }
        }

        @Override protected void paintComponent(Graphics g) {
            if (f <= 0.001f) return;
            Graphics2D g2 = (Graphics2D) g.create();
            g2.clipRect(0, 0, getWidth(), getHeight());
            // fade a touch faster than the fold, so it's gone before the edge reaches it
            float alpha = Math.max(0f, Math.min(1f, (f - 0.15f) / 0.85f));
            g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
            int drift = Math.round((1f - f) * pic.getHeight() * 0.18f);
            int x = Math.max(0, (getWidth() - pic.getWidth()) / 2);
            g2.drawImage(pic, x, -drift, null);
            g2.dispose();
        }
    }


    /** The title tags beside the two names (online: earned by rating). */
    TitleTagLabel bottomTitleTag, topTitleTag;

    /** The opponent's country (online), once looked up from their account. */
    String opponentCountry;
    String opponentCountryFor;
    /** Your own country, from your account (followed live, like your opponent's). */
    String myCountry;
    String myCountryFor;
    FirebaseLink.Listening myCountryWatch, opponentCountryWatch;

    /** This game ended with you resigning: the loading screens after it are quick. */
    boolean resignedHere;

    // ── what the higher layers do (declared here so every layer can use it) ──
    abstract void applyAccent();
    abstract void applyFlags(String myCountry, String theirCountry);
    abstract void botTakeback();
    abstract void cancelSpellResolutionLock();
    abstract void cleanupEmbeddedGame();
    abstract CaptureSummary computeCaptureSummaryForSide(boolean sideWhite);
    abstract Component dialogAnchor();
    abstract Frame dialogOwner();
    abstract String drawRandomCandidate(List<String> active, String usedSpell);
    abstract void endGameAndReturnToMenu(String message);
    abstract void ensureHandSize(List<String> active);
    abstract void exitApplication();
    abstract void exitToMenu();
    abstract void exitToMenuQuickly();
    abstract void exitToMenuWithCurtain();
    abstract void finishSidebarFold();
    abstract void finishTimePanelGhost();
    abstract String formatTime(int totalSeconds);
    abstract Rectangle getSpellSlotBounds(int slotIndex);
    abstract Rectangle getSpellSlotBounds(int slotIndex, double scale);
    abstract java.awt.image.BufferedImage humanPicture(boolean white);
    abstract boolean isBotTurnToMove();
    abstract boolean isChess960Variant();
    abstract boolean isClassicVariant();
    abstract BufferedImage loadSpellArt(String spellId);
    abstract BufferedImage loadSpellArtGray(String spellId);
    abstract String localHumanName();
    abstract void makeBotMove();
    abstract void navigateMovesByKey(int key);
    abstract String normalizeKingHillMessage(String message);
    abstract String normalizeThreeCheckMessage(String message);
    abstract boolean offlinePlayersEditable();
    abstract void onFocusSettingChanged();
    abstract void onOfferDraw();
    abstract void onStartGamePressed();
    abstract java.awt.image.BufferedImage pictureOf(JComponent c, int w, int h, int extraBottom);
    abstract void playGameExplorerMove(String uci);
    abstract String[] playerNames();
    abstract void recordTerminalResult(String title, String message);
    abstract void recordWinner(boolean whiteWins);
    abstract void refreshBotTakebackButton();
    abstract void refreshCapturedMaterialUI();
    abstract void refreshOpeningTitle();
    abstract void refreshPlayerRows();
    abstract void refreshSpellUI();
    abstract void resetBoard();
    abstract String resetLabel();
    abstract VariantMode resolveVariantMode();
    abstract void restartQuickly();
    abstract void restartWithCurtain();
    abstract void returnToMenuWithCurtain();
    abstract void scrollTimeListToSelection();
    abstract void setGameOverState();
    abstract void setTimeListExpanded(boolean full, boolean animate);
    abstract void setupPlayerLabels();
    abstract boolean shouldShowBestMoveHint();
    abstract boolean showGameConfirm(String title, String message, String yesText, String noText);
    abstract void showGamePopup(String title, String message);
    abstract void showInGameInfoPopup(String title, String message);
    abstract void showSidebarSettings(boolean showSettings);
    abstract java.awt.image.BufferedImage sidebarPicture();
    abstract void startBotMatch();
    abstract void startLocalGame();
    abstract void syncSideCards(boolean white, boolean canInteract);
    abstract void syncThemedGameHistory();
    abstract GridBagConstraints timeControlPanelGbc();
    abstract GridBagConstraints timePanelGhostGbc();
    abstract void toggleTimeDetails();
    abstract void updateEvaluationBar();
    abstract String variantTitle();
    abstract Boolean winnerFromMessage(String title, String message);
}
