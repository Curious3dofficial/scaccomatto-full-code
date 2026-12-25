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
import com.scaccomatto.logic.Chess960;
import com.scaccomatto.logic.ChessBot;
import com.scaccomatto.logic.ArgusEngine;
import com.scaccomatto.logic.OpeningDetector;
import com.scaccomatto.logic.UCIConverter;
import com.scaccomatto.logic.Repertoire;

/**
 * The game screen: the game's flow and what other screens call. The rest is in the
 * classes it builds on (ChessGameState <- ChessGameClock <- ChessGameSpells <- ChessGameOnline <- ChessGameResults <- ChessGameLayout <- ChessGame).
 */
public class ChessGame extends ChessGameLayout {

    void onFocusSettingChanged() {
        if (!onlineMode || AppSettings.focusMode() == focusShown) return;
        focusShown = AppSettings.focusMode();
        setupPlayerLabels();
        if (chatPanel != null) chatPanel.setOpponentName(opponentChatName());
        refreshPlayerRows();
        repaint();
    }

    String extractWinner(String message) {
        if (message == null) return "";
        String normalized = message.trim().toLowerCase();
        if (normalized.startsWith("white")) return "White";
        if (normalized.startsWith("black")) return "Black";
        return "";
    }

    String normalizeThreeCheckMessage(String message) {
        String winner = extractWinner(message);
        if (!winner.isEmpty()) {
            return winner + " wins by giving 3 checks.";
        }
        return message;
    }

    String normalizeKingHillMessage(String message) {
        String winner = extractWinner(message);
        if (!winner.isEmpty()) {
            return winner + " has won the race!";
        }
        return message;
    }

    /** You, in a game against a bot: the name you gave yourself there, else your account name. */
    String localHumanName() {
        return LocalPlayers.hasCustomName(playerIsWhite) ? LocalPlayers.name(playerIsWhite) : myName();
    }

    /** Offline games (a friend on this computer, or a bot) let you rename players and give them pictures. */
    boolean offlinePlayersEditable() {
        return !onlineMode && !spectateMode;
    }

    void recordWinner(boolean whiteWins) {
        boolean localPlayerWhite = onlineMode ? localIsWhite : playerIsWhite;
        recordRatingResult(whiteWins == localPlayerWhite ? "win" : "loss");
    }

    /** The two players' names as this game shows them: White, Black. */
    String[] playerNames() {
        if (spectateMode) {
            return new String[]{
                    spectateWhiteBot != null ? spectateWhiteBot.getName() : "White",
                    spectateBlackBot != null ? spectateBlackBot.getName() : "Black"};
        }
        if (isBotGame) {
            String bot = selectedBot != null ? selectedBot.getName() : "Bot";
            return playerIsWhite ? new String[]{localHumanName(), bot} : new String[]{bot, localHumanName()};
        }
        if (onlineMode) {
            String them = opponentNameOr("Opponent");
            return localIsWhite ? new String[]{onlineName(), them} : new String[]{them, onlineName()};
        }
        return new String[]{LocalPlayers.name(true), LocalPlayers.name(false)};
    }

    /** Who won, read from a result message; null = a draw / unknown. */
    Boolean winnerFromMessage(String title, String message) {
        String t = title == null ? "" : title.toLowerCase();
        String m = message == null ? "" : message.toLowerCase();
        if (t.equals("draw") || m.contains("draw")) return null;
        if (m.contains("white wins") || m.contains("white has won") || m.startsWith("white")) return Boolean.TRUE;
        if (m.contains("black wins") || m.contains("black has won") || m.startsWith("black")) return Boolean.FALSE;
        boolean me = onlineMode ? localIsWhite : playerIsWhite;
        if (m.contains("you win") || m.contains("you won")) return me;
        if (m.contains("you resigned") || m.contains("you lose") || m.contains("you lost")) return !me;
        return null;
    }
        public ChessGame(int initialTime, int increment, ChessBot bot) {
            this(initialTime, increment, bot, false);
        }

        public ChessGame(MainMenu host, int initialTime, int increment, ChessBot bot) {
            this(host, initialTime, increment, bot, bot, false);
        }

        public ChessGame(
                MainMenu host,
                int initialTime,
                int increment,
                ChessBot whiteBot,
                ChessBot blackBot,
                boolean spectate) {
            this.appHost = host;
            initializeBotGame(initialTime, increment, whiteBot, blackBot, spectate);
        }

        public ChessGame(int initialTime, int increment, ChessBot bot, boolean spectate) {
            this(initialTime, increment, bot, bot, spectate);
        }

        public ChessGame(int initialTime, int increment, ChessBot whiteBot, ChessBot blackBot, boolean spectate) {
            initializeBotGame(initialTime, increment, whiteBot, blackBot, spectate);
        }

        void initializeBotGame(
                int initialTime,
                int increment,
                ChessBot whiteBot,
                ChessBot blackBot,
                boolean spectate) {
            whiteMs = initialTime * 1000L;
            blackMs = initialTime * 1000L;
            this.incrementSeconds = increment;

            this.isBotGame = true;
            this.spectateMode = spectate;
            this.playerIsWhite = true;
            this.spectateWhiteBot = (whiteBot == null) ? ChessBot.CASUAL_CARL : whiteBot;
            this.spectateBlackBot = (blackBot == null) ? this.spectateWhiteBot : blackBot;
            this.selectedBot = this.spectateWhiteBot;

            if (this.selectedBot != null) {
                this.botDepth = this.selectedBot.getDepth();
                this.botSkillLevel = this.selectedBot.getSkillLevel();
            }

            uciMoves.setLength(0);
            uciMovesReliable = true;

            try {
                chessEngine = new ArgusEngine();
                chessEngine.setTargetElo(this.selectedBot != null
                        ? this.selectedBot.getElo()
                        : ChessBot.getDefaultBot().getElo());
            } catch (Exception e) {
                GameDialogs.info(dialogOwner(), "Engine Error", String.valueOf("The bot couldn't start. Close the game and open it again."));
            }

            initializeGame();
        }

        // Constructor with time control parameters
        public ChessGame(int initialTime, int increment) {
            this(initialTime, increment, "Classic");
        }

        public ChessGame(int initialTime, int increment, String variant) {
            this(null, initialTime, increment, variant);
        }

        public ChessGame(MainMenu host, int initialTime, int increment, String variant) {
            this.appHost = host;
            whiteMs = initialTime * 1000L;
            blackMs = initialTime * 1000L;
            this.incrementSeconds = increment;
            this.gameVariant = (variant == null || variant.trim().isEmpty()) ? "Classic" : variant;
            
            initializeGame();
        }

        // Online constructor
        public ChessGame(int initialTime, int increment, NetworkManager net, boolean localIsWhite) {
            this(initialTime, increment, net, localIsWhite, "Classic");
        }

        public ChessGame(int initialTime, int increment, NetworkManager net, boolean localIsWhite, String variant) {
            this(null, initialTime, increment, net, localIsWhite, variant);
        }

        public ChessGame(
                MainMenu host,
                int initialTime,
                int increment,
                NetworkManager net,
                boolean localIsWhite,
                String variant) {
            this.appHost = host;
            whiteMs = initialTime * 1000L;
            blackMs = initialTime * 1000L;
            this.incrementSeconds = increment;
            this.networkManager = net;
            this.onlineMode = (net != null);
            this.localIsWhite = localIsWhite;
            this.gameVariant = (variant == null || variant.trim().isEmpty()) ? "Classic" : variant;

            if (this.networkManager != null) {
                    // our rating and name, for the other side's rating change and review
                    try {
                        AccountApiClient.Session me = AccountSession.get();
                        Double myRating = me != null && me.profile() != null ? me.profile().rating() : null;
                        this.networkManager.sendPlayerInfo(myRating, onlineName());
                    } catch (Exception ignored) {
                    }
                    this.networkManager.setListener(new NetworkManager.Listener() {
                    @Override public void onConnected(boolean amWhite) {}
                    @Override public void onMoveReceived(int fr, int fc, int tr, int tc, String promo) {
                        SwingUtilities.invokeLater(() -> onRemoteMove(fr, fc, tr, tc, promo));
                    }
                    @Override public void onSpellCastReceived(String spellId, boolean casterWhite, SpellTarget target) {
                        SwingUtilities.invokeLater(() -> onRemoteSpellCast(spellId, casterWhite, target));
                    }
                    @Override public void onSpellPhaseReceived(String phaseId, boolean casterWhite, int row, int col) {
                        SwingUtilities.invokeLater(() -> onRemoteSpellPhase(phaseId, casterWhite, row, col));
                    }
                    @Override public void onGameResultReceived(String title, String message) {
                        SwingUtilities.invokeLater(() -> onRemoteGameResult(title, message));
                    }
                    @Override public void onError(String msg) {
                        SwingUtilities.invokeLater(() -> handleNetworkDisconnect(msg));
                    }
                    @Override public void onDrawOffered() { SwingUtilities.invokeLater(() -> onRemoteOfferDraw()); }
                    @Override public void onDrawAccepted() { SwingUtilities.invokeLater(() -> onRemoteDrawAccepted()); }
                    @Override public void onDrawDeclined() { SwingUtilities.invokeLater(() -> onRemoteDrawDeclined()); }
                    @Override public void onResign() { SwingUtilities.invokeLater(() -> onRemoteResign()); }
                    @Override public void onRematchOffered() { SwingUtilities.invokeLater(ChessGame.this::onRemoteRematchOffered); }
                    @Override public void onRematchAccepted() { SwingUtilities.invokeLater(ChessGame.this::onRemoteRematchAccepted); }
                    @Override public void onRematchDeclined() { SwingUtilities.invokeLater(ChessGame.this::onRemoteRematchDeclined); }
                    @Override public void onRematchStarted() { SwingUtilities.invokeLater(ChessGame.this::onRemoteRematchStarted); }
                    @Override public void onConnectionInterrupted() { SwingUtilities.invokeLater(ChessGame.this::onConnectionInterrupted); }
                    @Override public void onConnectionRestored() { SwingUtilities.invokeLater(ChessGame.this::onConnectionRestored); }
                    @Override public void onSyncReceived(String moves, int w, int b) {
                        SwingUtilities.invokeLater(() -> onRemoteSync(moves, w, b));
                    }
                    @Override public void onChatReceived(String text) {
                        SwingUtilities.invokeLater(() -> onRemoteChat(text));
                    }
                    @Override public void onPlayerInfo() {
                        SwingUtilities.invokeLater(() -> {
                            // not built yet: the board picks the names up itself when it is
                            if (bottomPlayerLabel == null || topPlayerLabel == null) return;
                            setupPlayerLabels();
                            refreshPlayerRows();
                        });
                    }
                    @Override public void onOpponentSanction(String kind, long durationMs) {
                        SwingUtilities.invokeLater(() -> onOpponentSanction(kind, durationMs));
                    }
                    @Override public void onVersionMismatch(String theirs) {
                        SwingUtilities.invokeLater(() -> onVersionMismatch(theirs));
                    }
                    @Override public void onOpponentTyping() {
                        SwingUtilities.invokeLater(() -> { if (chatPanel != null) chatPanel.opponentTyping(); });
                    }
                });
                // the other side's version may have arrived before this game was listening
                String theirVersion = this.networkManager.opponentVersion();
                if (theirVersion != null && !theirVersion.equals(AppVersion.CURRENT)) {
                    SwingUtilities.invokeLater(() -> onVersionMismatch(theirVersion));
                }
                Sanctions.onChange(sanctionWatcher);      // punished mid-game: said in the chat, both sides
                this.onlineInitialSeconds = initialTime;
                this.networkManager.setResumeEnabled(true);   // a dropped link is retried, not game over
            }
            // the time control picked in the online screen (building the board used to reset the
            // clocks to the default 10 minutes, whatever was chosen; a rematch did the same)
            if (net != null && initialTime > 0) {
                this.selectedPreset = new TimePreset(presetLabel(initialTime, increment), initialTime, increment);
            }

            initializeGame();
            // Update board with online flags
            if (board != null) {
                board.setOnlineMode(onlineMode, localIsWhite);
                board.setVariantMode(resolveVariantMode());
                board.setFogOfWarEnabled("Fog of War".equalsIgnoreCase(gameVariant));
                // If the local player is black, flip the board so their pieces are at bottom
                if (!localIsWhite) {
                    board.flipBoard();
                }
            }
            // Both players' real names and pictures. (This used to write plain "White" /
            // "Black" here, and if the other player's name had already arrived -- it often
            // does while the board is still opening -- nothing ever replaced them.)
            setupPlayerLabels();
            refreshPlayerRows();
            // your own picture may still be loading (signing in at start-up): redraw when it's in
            java.lang.ref.WeakReference<ChessGame> self = new java.lang.ref.WeakReference<>(this);
            AccountPopup.addAvatarListener(() -> {
                ChessGame g = self.get();
                if (g != null) SwingUtilities.invokeLater(g::refreshPlayerRows);
            });
        }
        
        // Bot constructor
        

        
        // Default constructor (for backward compatibility)
        public ChessGame() {
            this(600, 0); // Default: 10 minutes, no increment
        }

        VariantMode resolveVariantMode() {
            if ("Spell Chess".equalsIgnoreCase(gameVariant)) return VariantMode.SPELL_CHESS;
            if ("Atomic".equalsIgnoreCase(gameVariant) || "Atomic Chess".equalsIgnoreCase(gameVariant)) return VariantMode.ATOMIC;
            if ("Three-check".equalsIgnoreCase(gameVariant) || "Three check".equalsIgnoreCase(gameVariant)) return VariantMode.THREE_CHECK;
            if ("King of the Hill".equalsIgnoreCase(gameVariant) || "King of the hill".equalsIgnoreCase(gameVariant)) return VariantMode.KING_OF_THE_HILL;
            if ("Duck Chess".equalsIgnoreCase(gameVariant) || "Duck".equalsIgnoreCase(gameVariant)) return VariantMode.DUCK_CHESS;
            return VariantMode.NORMAL;
        }
        
        void initializeGame() {
            setTitle("Java Chess - Game");
            setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
            setResizable(true);
            
            // FIXED: Stop timer when window closes to prevent ghost dialogs
            addWindowListener(new java.awt.event.WindowAdapter() {
                @Override
                public void windowClosing(java.awt.event.WindowEvent e) {
                    showExitConfirmationDialog();
                }
            });
            installAltF4Hotkey();

            // Initialize opening detector
            openingDetector = new OpeningDetector();

            // Main panel
            JPanel mainPanel = new JPanel();
            mainPanel.setLayout(new BorderLayout());
            mainPanel.setBackground(AnalysisTheme.BG_TOP);
            mainPanel.setPreferredSize(new Dimension(BASE_LAYOUT_WIDTH, BASE_GAME_HEIGHT));
            
            // LEFT SIDE - Game area
            JPanel leftPanel = new JPanel();
            leftPanel.setLayout(new BorderLayout());
            leftPanel.setPreferredSize(new Dimension(BASE_LEFT_WIDTH, BASE_GAME_HEIGHT));
            leftPanel.setBackground(AnalysisTheme.BG_TOP);
            this.leftGamePanel = leftPanel;
            
            // Top panel for player info and clock (Player 2 - Black)
            topPanel = new PlayerInfoBarPanel();
            topPanel.setPreferredSize(new Dimension(BASE_LEFT_WIDTH, BASE_PLAYER_BAR_HEIGHT));
            topPanel.setLayout(new BorderLayout());
            topPanel.setBorder(BorderFactory.createEmptyBorder(8, 0, 8, 10));

            topPlayerLabel = new JLabel("Black");
            topPlayerLabel.setFont(AnalysisTheme.display(30f));
            topPlayerLabel.setForeground(new Color(236, 236, 236));
            topPlayerLabel.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));
            topPlayerLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
            topCapturedStrip = new CapturedMaterialStrip();
            topCapturedStrip.setBorder(BorderFactory.createEmptyBorder(0, 2, 0, 0));
            topCapturedStrip.setAlignmentX(Component.LEFT_ALIGNMENT);

            topClockLabel = new RoundedClockLabel(formatClock(blackMs));
            topClockLabel.setFont(AnalysisTheme.display(38f));
            topClockLabel.setForeground(new Color(250, 252, 255));
            topClockLabel.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 2));
            topClockLabel.setHorizontalAlignment(SwingConstants.RIGHT);
            styleClockLabel(topClockLabel);

            JPanel topLeftInfo = createPlayerCard(topPlayerLabel, topCapturedStrip);
            // the back arrow sits in the screen's top-left corner, like Analysis
            screenBackButton = new AnalysisTheme.IconButton(
                    AnalysisTheme.Glyph.BACK, true, "Back to menu", () -> {
                        if (showGameConfirm("Exit Game", "Leave this game?", "Yes", "No")) {
                            exitToMenuQuickly();
                        }
                    });
            screenBackButton.setIconImage(AnalysisTheme.BACK_ARROW, 0.5f);
            topPanel.add(topLeftInfo, BorderLayout.WEST);
            topPanel.add(createClockHost(topClockLabel), BorderLayout.EAST);
            
            // Board panel
            board = new Board(this);
            board.setBotMode(isBotGame, playerIsWhite);
            board.setVariantMode(resolveVariantMode());
            setUpChess960();
            board.setFogOfWarEnabled("Fog of War".equalsIgnoreCase(gameVariant));

            // In local games, we wait for the user to choose a time control and press Start Game
            // Bot games -- you against a bot, or two bots -- wait for Start Game just like a
            // local game (the board is washed pale and locked until then)
            if (!onlineMode && !isBotGame) {
                board.setInputEnabled(false);
            } else {
                gameStarted = !isBotGame;
                board.setInputEnabled(!isBotGame);
                if (shouldShowMoveHistory()) {
                    showMoveHistoryPanel();
                }
            }

            // Bottom panel for player info and clock (Player 1 - White)
            bottomPanel = new PlayerInfoBarPanel();
            bottomPanel.setPreferredSize(new Dimension(BASE_LEFT_WIDTH, BASE_PLAYER_BAR_HEIGHT));
            bottomPanel.setLayout(new BorderLayout());
            bottomPanel.setBorder(BorderFactory.createEmptyBorder(8, 0, 8, 10));

            bottomPlayerLabel = new JLabel("White");
            bottomPlayerLabel.setFont(AnalysisTheme.display(30f));
            bottomPlayerLabel.setForeground(new Color(236, 236, 236));
            bottomPlayerLabel.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));
            bottomPlayerLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
            bottomCapturedStrip = new CapturedMaterialStrip();
            bottomCapturedStrip.setBorder(BorderFactory.createEmptyBorder(0, 2, 0, 0));
            bottomCapturedStrip.setAlignmentX(Component.LEFT_ALIGNMENT);

            bottomClockLabel = new RoundedClockLabel(formatClock(whiteMs));
            bottomClockLabel.setFont(AnalysisTheme.display(38f));
            bottomClockLabel.setForeground(new Color(250, 252, 255));
            bottomClockLabel.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 2));
            bottomClockLabel.setHorizontalAlignment(SwingConstants.RIGHT);
            styleClockLabel(bottomClockLabel);

            JPanel bottomLeftInfo = createPlayerCard(bottomPlayerLabel, bottomCapturedStrip);
            LocalPlayers.removeListener(localPlayersListener);
            LocalPlayers.addListener(localPlayersListener);
            AppSettings.removeListener(focusSettingListener);
            AppSettings.addListener(focusSettingListener);
            if (offlinePlayersEditable()) {
                // against a bot your row shows the same name the result window and Review use
                bottomPlayerLabel.setText(isBotGame ? localHumanName() : LocalPlayers.name(true));
                if (!isBotGame) topPlayerLabel.setText(LocalPlayers.name(false));
            }

            bottomPanel.add(bottomLeftInfo, BorderLayout.WEST);
            bottomPanel.add(createClockHost(bottomClockLabel), BorderLayout.EAST);
            
            // Keep the game stack compact. BorderLayout.CENTER stretches on tall
            // Linux/HiDPI windows, which leaves a large empty board area.
            boardStackPanel = new JPanel();
            boardStackPanel.setOpaque(false);
            boardStackPanel.setLayout(new BoxLayout(boardStackPanel, BoxLayout.Y_AXIS));
            topPanel.setAlignmentX(Component.LEFT_ALIGNMENT);
            board.setAlignmentX(Component.LEFT_ALIGNMENT);
            bottomPanel.setAlignmentX(Component.LEFT_ALIGNMENT);
            boardStackPanel.add(topPanel);
            boardStackPanel.add(board);
            boardStackPanel.add(bottomPanel);

            // The lane used to hold an empty grey JPanel -- the column was drawn and sized,
            // but nothing was ever put in it.
            evaluationBar = new EvaluationBar();
            evaluationBar.setThemed(true);
            evaluationBar.setBackground(AnalysisTheme.BG_TOP);
            evalBarLanePanel = evaluationBar;
            evaluationBar.setVisible(shouldShowEvalBar());

            evalBarColumnPanel = new JPanel();
            evalBarColumnPanel.setOpaque(false);
            evalBarColumnPanel.setLayout(new BorderLayout());
            evalBarColumnPanel.add(evalBarLanePanel, BorderLayout.CENTER);

            leftContentPanel = new JPanel();
            leftContentPanel.setOpaque(false);
            leftContentPanel.setLayout(new BoxLayout(leftContentPanel, BoxLayout.X_AXIS));
            leftContentPanel.add(evalBarColumnPanel);
            leftContentPanel.add(boardStackPanel);

            // plain backdrop behind the board, the same as the Analysis board (no doodle pattern)
            BufferedImage doodleUnderlay = null;
            JPanel boardStackHost = new JPanel(new GridBagLayout()) {
                @Override
                protected void paintComponent(Graphics g) {
                    super.paintComponent(g);
                    if (doodleUnderlay == null) return;

                    int tileW = doodleUnderlay.getWidth();
                    int tileH = doodleUnderlay.getHeight();
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.5f));
                    for (int y = 0; y < getHeight(); y += tileH) {
                        for (int x = 0; x < getWidth(); x += tileW) {
                            g2.drawImage(doodleUnderlay, x, y, null);
                        }
                    }
                    g2.dispose();
                }
            };
            boardStackHost.setOpaque(false);
            GridBagConstraints boardStackGbc = new GridBagConstraints();
            boardStackGbc.gridx = 0;
            boardStackGbc.gridy = 0;
            boardStackGbc.anchor = GridBagConstraints.CENTER;
            boardStackGbc.weightx = 1.0;
            boardStackGbc.weighty = 1.0;
            boardStackHost.add(leftContentPanel, boardStackGbc);
            leftPanel.add(boardStackHost, BorderLayout.CENTER);
            
            // CENTER - Time control dropdown (Chess.com style) + Start button
    JPanel centerPanel = new JPanel();

    centerPanel.setBackground(new Color(58, 58, 58));
    centerPanel.setPreferredSize(new Dimension(BASE_CENTER_WIDTH, BASE_GAME_HEIGHT));
            centerPanel.setLayout(new GridBagLayout());
            centerPanel.setBorder(BorderFactory.createEmptyBorder(18, 13, 18, 13));
    this.centerColumnPanel = centerPanel;

    GridBagConstraints centerGbc = new GridBagConstraints();
    centerGbc.gridx = 0;
    centerGbc.anchor = GridBagConstraints.NORTH;
    centerGbc.insets = new Insets(20, 20, 10, 20); // Top margin increased for positioning at top

	    timeSelectBtn = createTimeSelectButton();
	    timeDetailsPanel = createTimeDetailsPanel();
	    timeDetailsExpandedHeight = timeDetailsPanel.getPreferredSize().height;
	    timeDetailsCurrentHeight = timeDetailsExpanded ? timeDetailsExpandedHeight : 0;
	    timeDetailsHostPanel = new JPanel(new BorderLayout());
	    timeDetailsHostPanel.setOpaque(false);
	    timeDetailsHostPanel.add(timeDetailsPanel, BorderLayout.NORTH);
	    timeDetailsHostPanel.setAlignmentX(Component.LEFT_ALIGNMENT);
	    timeDetailsHostPanel.setPreferredSize(new Dimension(TIME_CONTROL_WIDTH, timeDetailsCurrentHeight));
	    timeDetailsHostPanel.setMinimumSize(new Dimension(0, 0));
	    timeDetailsHostPanel.setMaximumSize(new Dimension(Integer.MAX_VALUE, timeDetailsExpandedHeight));
	    startGameBtn = createStartGameButton();
	    timeControlPanel = new JPanel();
	    timeControlPanel.setOpaque(false);
	    timeControlPanel.setLayout(new GridBagLayout());
	    timeControlPanel.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
	    timeControlPanel.setMinimumSize(new Dimension(
	        MIN_TIME_CONTROL_WIDTH,
	        COLLAPSED_TIME_CONTROL_HEIGHT
	    ));
	    timeControlPanel.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));

	    GridBagConstraints timeGbc = new GridBagConstraints();
	    timeGbc.gridx = 0;
	    timeGbc.weightx = 1.0;
	    timeGbc.fill = GridBagConstraints.HORIZONTAL;
	    timeGbc.anchor = GridBagConstraints.NORTH;
	    timeGbc.gridy = 0;
	    timeControlPanel.add(timeSelectBtn, timeGbc);
	    timeGbc.gridy = 1;
	    timeControlPanel.add(timeDetailsHostPanel, timeGbc);
	    timeGbc.gridy = 2;
	    timeGbc.insets = new Insets(14, 0, 0, 0);
	    timeControlPanel.add(startGameBtn, timeGbc);
	    // Starting is the primary action in the Analysis-style footer -- except in Spell Chess,
	    // which has no move list (and so no footer): there the button sits under the time control.
	    startGameBtn.setVisible("Spell Chess".equalsIgnoreCase(gameVariant) && !onlineMode && !isBotGame);
        updateTimeControlPanelSize();

    // For online games and bot games, we don't want local time-selection UI
	    if (onlineMode || isBotGame) {
	        timeSelectBtn.setEnabled(false);
	        if (timeDetailsPanel != null) timeDetailsPanel.setEnabled(false);
	        startGameBtn.setEnabled(false);
	        if (isBotGame) {
	            timeSelectBtn.setVisible(false);
	            if (timeDetailsHostPanel != null) timeDetailsHostPanel.setVisible(false);
	            startGameBtn.setVisible(false);
	        }
	    }

    centerGbc.gridy = 0;
    centerGbc.weightx = 1.0;
    centerGbc.fill = GridBagConstraints.HORIZONTAL;
    centerGbc.insets = new Insets(0, 6, 8, 6);

    boolean showTopTimeControls = !onlineMode;
    if (showTopTimeControls) {
        centerPanel.add(timeControlPanel, centerGbc);
    }

    settingsPanel = new SettingsPanel(board);
    settingsPanel.setEngineFeaturesAvailable(isClassicVariant());
    settingsPanel.setLegalMovesAvailable(!"Fog of War".equalsIgnoreCase(gameVariant));
    boolean duckGame = "Duck Chess".equalsIgnoreCase(gameVariant) || "Duck".equalsIgnoreCase(gameVariant);
    boolean spellGame = gameVariant != null && gameVariant.toLowerCase().contains("spell");
    settingsPanel.setPremovesAvailable(!duckGame && !spellGame,
            duckGame ? "Not in Duck Chess" : "Not in Spell Chess");
    // Bot settings / Online settings, after Analysis (same switches as the main Settings)
    settingsPanel.addGameModeSettings(isBotGame && !spectateMode, onlineMode && !spectateMode, this::applyChatMode);
    settingsPanel.setOnEvalBarChanged(this::updateEvaluationBar);   // eval bar and best move hint switches
    boolean spellChess = "Spell Chess".equalsIgnoreCase(gameVariant);
    int nextRow = showTopTimeControls ? 1 : 0;
    int fillerRow = nextRow;
    if (spellChess) {
        centerGbc.fill = GridBagConstraints.HORIZONTAL;
        centerGbc.weightx = 1.0;
        centerGbc.gridy = nextRow;
        centerGbc.insets = new Insets(6, 6, 10, 6);
        blackSpellPanel = createSpellPanel(false);
        centerPanel.add(blackSpellPanel, centerGbc);
        fillerRow = nextRow + 1;
    }

    // â”€â”€ Filler row absorbs spare space, pinning buttons to the bottom â”€â”€â”€â”€â”€
    centerGbc.gridy = fillerRow;
    centerGbc.weighty = 1.0;
    centerGbc.fill = GridBagConstraints.VERTICAL;
    centerSpellFiller = Box.createVerticalGlue();
    centerPanel.add(centerSpellFiller, centerGbc);
    centerGbc.weighty = 0;
    centerGbc.fill = GridBagConstraints.NONE;

    // â”€â”€ Bottom action buttons: Reset Board + Exit to Menu â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€
    JPanel bottomBtnPanel = new JPanel(new GridLayout(onlineMode ? 2 : 1, 1, 0, 10));
    bottomBtnPanel.setOpaque(false);

    AnalysisTheme.Button resetBtn = new AnalysisTheme.Button(
        "Reset Board", AnalysisTheme.Kind.MUTED, this::confirmResetBoard
    );
    this.resetBoardBtn = resetBtn;

    AnalysisTheme.Button exitMenuBtn = new AnalysisTheme.Button(
        "Exit to Menu", AnalysisTheme.Kind.SECONDARY, () -> {
        boolean confirm = showGameConfirm("Exit Game", "Leave this game?", "Yes", "No");
        if (confirm) {
            // Curtain closes over the game, the menu is switched to behind
            // it, then the curtain opens onto the menu.
            exitToMenuQuickly();
        }
    });
    this.exitToMenuBtn = exitMenuBtn;

    AnalysisTheme.Button drawBtn = new AnalysisTheme.Button("Offer Draw", AnalysisTheme.Kind.SUCCESS, this::onOfferDraw);
    drawBtn.setPreferredSize(new Dimension(360, 48));
    drawBtn.setMaximumSize(new Dimension(360, 48));

    AnalysisTheme.Button resignBtn = new AnalysisTheme.Button("Resign", AnalysisTheme.Kind.DANGER, this::onLocalResignRequest);
    resignBtn.setPreferredSize(new Dimension(360, 48));
    resignBtn.setMaximumSize(new Dimension(360, 48));

    if (!onlineMode) {
        // Reset and Exit side by side
        JPanel pair = new JPanel(new GridLayout(1, 2, 10, 0));
        pair.setOpaque(false);
        resetBtn.setPreferredSize(new Dimension(175, 48));
        exitMenuBtn.setPreferredSize(new Dimension(175, 48));
        pair.add(resetBtn);
        pair.add(exitMenuBtn);
        bottomBtnPanel.add(pair);
    } else {
        JPanel pair = new JPanel(new GridLayout(1, 2, 10, 0));
        pair.setOpaque(false);
        drawBtn.setPreferredSize(new Dimension(175, 48));
        resignBtn.setPreferredSize(new Dimension(175, 48));
        pair.add(drawBtn);
        pair.add(resignBtn);
        bottomBtnPanel.add(pair);
        bottomBtnPanel.add(exitMenuBtn);
    }

    if (spellChess) {
        centerGbc.gridy = fillerRow + 1;
        centerGbc.anchor = GridBagConstraints.SOUTH;
        centerGbc.fill = GridBagConstraints.HORIZONTAL;
        centerGbc.weightx = 1.0;
        centerGbc.insets = new Insets(6, 6, 8, 6);
        whiteSpellPanel = createSpellPanel(true);
        centerPanel.add(whiteSpellPanel, centerGbc);
        centerGbc.anchor = GridBagConstraints.NORTH;
        centerGbc.fill = GridBagConstraints.NONE;
        centerGbc.weightx = 0;
    }

    if (spellChess) {
        if (!onlineMode && !isBotGame) {
            applySpellChessPreStartLayout();
        } else {
            setSpellPanelsVisible(true);
        }
    }

            moveHistoryPanel = null;
            openingNamePanel = null;

            // One unified game sidebar, matching the newer Analysis layout. Settings
            // remain available from its header, while the game/move list fills the body.
            JPanel sidebarPanel = new JPanel(new BorderLayout(0, 0)) {
                @Override protected void paintComponent(Graphics g) {
                    Graphics2D g2 = AnalysisTheme.smooth(g);
                    AnalysisTheme.paintCard(g2, 4, 3, getWidth() - 9, getHeight() - 10, 26,
                            AnalysisTheme.CARD, AnalysisTheme.CARD_BORDER);
                    // the card's left edge is the resize handle: it lights up while it can be dragged
                    float t = sideEdge == null ? 0f : sideEdge.glow.value();
                    if (t > 0.01f) {
                        Color a = AnalysisTheme.accent(this).base;
                        g2.setColor(new Color(a.getRed(), a.getGreen(), a.getBlue(), Math.round(255 * t)));
                        g2.setStroke(new BasicStroke(sideEdge.dragging ? 3f : 2f));
                        g2.clipRect(0, 0, 4 + 13, getHeight());
                        g2.drawRoundRect(4, 3, getWidth() - 9, getHeight() - 10, 26, 26);
                    }
                    g2.dispose();
                }
            };
            sidebarPanel.setOpaque(false);
            sidebarPanel.setPreferredSize(new Dimension(BASE_CENTER_WIDTH, BASE_GAME_HEIGHT));
            sidebarPanel.setMinimumSize(new Dimension(MIN_CENTER_WIDTH + MIN_RIGHT_WIDTH + SPLIT_DIVIDER_WIDTH, 0));
            sidebarPanel.setBorder(BorderFactory.createEmptyBorder(5, 5, 11, 6));
            sidebarHeaderPanel = new JPanel(new BorderLayout()) {
                @Override protected void paintComponent(Graphics g) {
                    Graphics2D g2 = AnalysisTheme.smooth(g);
                    g2.setColor(AnalysisTheme.CARD_BORDER);
                    g2.fillRect(0, getHeight() - 1, getWidth(), 1);
                    g2.dispose();
                }
            };
            sidebarHeaderPanel.setOpaque(false);
            sidebarHeaderPanel.setBackground(AnalysisTheme.BG_TOP);
            sidebarHeaderPanel.setBorder(BorderFactory.createEmptyBorder(
                    AnalysisTheme.k(18), 20, AnalysisTheme.k(14), 10));
            sidebarTitleLabel = new JLabel("Game") {
                // a narrow side panel: the word shrinks to fit beside the buttons, like Analysis
                @Override protected void paintComponent(Graphics g) {
                    Font base = getFont();
                    FontMetrics fm = g.getFontMetrics(base);
                    String t = getText() == null ? "" : getText();
                    int w = getWidth() - getInsets().left - getInsets().right;
                    if (w > 0 && fm.stringWidth(t) > w) {
                        Graphics2D g2 = AnalysisTheme.smooth(g);
                        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                        g2.setFont(base.deriveFont(Math.max(12f, base.getSize2D() * w / (float) fm.stringWidth(t))));
                        g2.setColor(getForeground());
                        FontMetrics m = g2.getFontMetrics();
                        g2.drawString(t, getInsets().left, (getHeight() + m.getAscent() - m.getDescent()) / 2);
                        g2.dispose();
                        return;
                    }
                    super.paintComponent(g);
                }
                @Override public Dimension getMinimumSize() { return new Dimension(10, super.getMinimumSize().height); }
            };
            sidebarTitleLabel.setFont(AnalysisTheme.display(AnalysisTheme.k(40f)));
            sidebarTitleLabel.setForeground(AnalysisTheme.TEXT_DARK);
            JPanel sidebarTools = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
            sidebarTools.setOpaque(false);
            // the game panel (moves, chat...): one of two modes with Settings, like the
            // Analysis header -- the button for the panel that's showing is filled in
            AnalysisTheme.IconButton firstMoveButton = new AnalysisTheme.IconButton(
                    AnalysisTheme.Glyph.CHECKER, false, "Game", () -> showSidebarSettings(false));
            firstMoveButton.setPreferredSize(new Dimension(AnalysisTheme.k(64), AnalysisTheme.k(64)));
            firstMoveButton.setActive(true);
            this.sidebarGameButton = firstMoveButton;
            AnalysisTheme.IconButton flipButton = new AnalysisTheme.IconButton(
                    AnalysisTheme.Glyph.FLIP, false, "Flip board", () -> {
                        if (settingsPanel != null) settingsPanel.flipBoard();
                    });
            flipButton.setPreferredSize(new Dimension(AnalysisTheme.k(64), AnalysisTheme.k(64)));
            AnalysisTheme.IconButton sidebarSettingsButton = new AnalysisTheme.IconButton(
                    AnalysisTheme.Glyph.GEAR, false, "Settings",
                    () -> showSidebarSettings(!showingSidebarSettings));   // again: back to the game panel
            sidebarSettingsButton.setPreferredSize(new Dimension(AnalysisTheme.k(64), AnalysisTheme.k(64)));
            this.sidebarSettingsButton = sidebarSettingsButton;
            AnalysisTheme.IconButton gameActionsButton = new AnalysisTheme.IconButton(
                    AnalysisTheme.Glyph.FLAG, false, "Draw / resign", () -> showGameActionsMenu());
            gameActionsButton.setPreferredSize(new Dimension(AnalysisTheme.k(64), AnalysisTheme.k(64)));
            sidebarTools.add(firstMoveButton);
            if (isBotGame && !spectateMode) {
                AnalysisTheme.IconButton undo = new AnalysisTheme.IconButton(
                        AnalysisTheme.Glyph.UNDO, false, "Take back your last move", this::botTakeback);
                undo.setPreferredSize(new Dimension(AnalysisTheme.k(64), AnalysisTheme.k(64)));
                botTakebackButton = undo;
                sidebarTools.add(undo);
                refreshBotTakebackButton();
                AppSettings.removeListener(takebackSettingListener);
                AppSettings.addListener(takebackSettingListener);
            }
            sidebarTools.add(flipButton);
            sidebarTools.add(gameActionsButton);
            sidebarTools.add(sidebarSettingsButton);
            sidebarHeaderPanel.add(sidebarTitleLabel, BorderLayout.CENTER);
            sidebarHeaderPanel.add(sidebarTools, BorderLayout.EAST);
            sidebarPanel.add(sidebarHeaderPanel, BorderLayout.NORTH);

            sidebarCards = new CardLayout();
            JPanel sidebarBody = new JPanel(sidebarCards);
            sidebarBodyPanel = sidebarBody;
            sidebarBody.setOpaque(false);
            centerPanel.setBackground(AnalysisTheme.CARD);
            centerPanel.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
            settingsPanel.setBackground(AnalysisTheme.CARD);
            sidebarBody.add(centerPanel, "game");
            sidebarBody.add(settingsPanel, "settings");
            sidebarPanel.add(sidebarBody, BorderLayout.CENTER);
            this.gameSidebarPanel = sidebarPanel;
            // the same breathing room around the card as Analysis
            JPanel sidebarHost = new JPanel(new BorderLayout());
            sidebarHost.setOpaque(false);
            sidebarHost.setBorder(BorderFactory.createEmptyBorder(22, 0, 22, 22));
            sidebarHost.add(sidebarPanel, BorderLayout.CENTER);
            sideEdge = new SideEdge();
            sidebarHost.add(sideEdge, BorderLayout.WEST);
            centerPanel.setMinimumSize(new Dimension(MIN_CENTER_WIDTH + MIN_RIGHT_WIDTH, 0));

            // Bot/online games start right away, but the move list couldn't be added
            // earlier (the centre column didn't exist yet) -- add it now.
            if (shouldShowMoveHistory()) showMoveHistoryPanel();

            centerRightSplitPane = null;

            leftPanel.setMinimumSize(new Dimension(MIN_LEFT_WIDTH, 0));
            sidebarHost.setMinimumSize(new Dimension(
                MIN_CENTER_WIDTH + MIN_RIGHT_WIDTH + SPLIT_DIVIDER_WIDTH,
                0
            ));
            leftMainSplitPane = new JSplitPane(
                JSplitPane.HORIZONTAL_SPLIT,
                leftPanel,
                sidebarHost
            );
            leftMainSplitPane.setBorder(BorderFactory.createEmptyBorder());
            leftMainSplitPane.setContinuousLayout(true);
            leftMainSplitPane.setOneTouchExpandable(false);
            leftMainSplitPane.setDividerSize(0);      // no visible divider, like Analysis
            leftMainSplitPane.setResizeWeight(
                BASE_LEFT_WIDTH / (double) BASE_LAYOUT_WIDTH
            );
            leftMainSplitPane.setBackground(AnalysisTheme.BG_TOP);
            leftMainSplitPane.setUI(createSinglePixelDividerUI(
                evalBarLanePanel,
                sidebarHost,
                () -> getMaximumLeftDividerLocation(leftPanel)
            ));
            installLeftPanelScaling(leftPanel);

            // The outer divider sits on the original right edge of the board/player area.
            mainPanel.add(leftMainSplitPane, BorderLayout.CENTER);
            
            final AnalysisTheme.IconButton backForLayout = screenBackButton;
            JPanel windowPanel = new JPanel(new GridBagLayout()) {
                @Override
                public void doLayout() {
                    super.doLayout();
                    if (backForLayout != null) {
                        int s = AnalysisTheme.backButtonSize();
                        backForLayout.setBounds(AnalysisTheme.k(16), AnalysisTheme.k(14), s, s + 2);
                    }
                }

                @Override
                public boolean isOptimizedDrawingEnabled() { return false; }   // the arrow overlaps the layout

                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = AnalysisTheme.smooth(g);
                    AnalysisTheme.paintBackdrop(g2, getWidth(), getHeight());
                    g2.dispose();
                }
            };
            windowPanel.setBackground(AnalysisTheme.BG_TOP);
            // (no back arrow in the corner, like Analysis: Esc leaves, after asking)
            if (false && screenBackButton != null) {
                GridBagConstraints backGbc = new GridBagConstraints();   // same cell; placed by doLayout above
                backGbc.gridx = 0;
                backGbc.gridy = 0;
                backGbc.anchor = GridBagConstraints.NORTHWEST;
                windowPanel.add(screenBackButton, backGbc);
            }
            windowPanel.putClientProperty(
                    ProportionalUiScaler.SKIP_SUBTREE_PROPERTY,
                    Boolean.TRUE);
            GridBagConstraints windowGbc = new GridBagConstraints();
            windowGbc.gridx = 0;
            windowGbc.gridy = 0;
            windowGbc.weightx = 1.0;
            windowGbc.weighty = 1.0;
            windowGbc.anchor = GridBagConstraints.CENTER;
            windowPanel.add(mainPanel, windowGbc);
            embeddedHotkeyTarget = windowPanel;
            applyAccent();
            if (appHost == null) {
                setContentPane(windowPanel);
            }
            installFitToScreenLayout(
                windowPanel,
                mainPanel,
                leftPanel,
                centerPanel,
                sidebarHost,
                centerRightSplitPane,
                leftMainSplitPane
            );
            bindGameHotkeys();
            if (appHost != null) installAltF4Hotkey();
            syncBoardEnterHotkeyMode();
            // In online mode we start immediately; in bot mode we start immediately; in local mode we start after pressing Start Game.
            if ((onlineMode || isBotGame) && whiteMs > 0 && blackMs > 0) {
                startTimer();
            }
            if (appHost == null) {
                setUndecorated(true);
                pack();
                applyMinimumContentSize(BASE_GAME_WIDTH, BASE_GAME_HEIGHT);
                setExtendedState(JFrame.MAXIMIZED_BOTH);
                setResizable(false);
                setVisible(true);
            } else {
                // Esc asks before leaving, like the Exit to Menu button
                windowPanel.putClientProperty("scaccomatto.escape",
                        (Runnable) () -> {
                            if (showGameConfirm("Exit Game", "Leave this game?", "Yes", "No")) exitToMenuQuickly();
                        });
                appHost.showEmbeddedScreen(windowPanel, this::cleanupEmbeddedGame);
                appHost.finishGameLaunchOverlay(windowPanel);
            }
            SwingUtilities.invokeLater(() -> setLeftDividerToMaximum(leftPanel));
            setupPlayerLabels();
            refreshSpellUI();
            refreshCapturedMaterialUI();
            updateEvaluationBar();
            // bot games start once Start Game is pressed (startBotMatch)
	    }

        /**
         * Re-evaluate the position and move the bar.
         *
         * <p>Runs off the event thread, because this is a real search and doing it on the
         * EDT would freeze the board for as long as it took. Each request carries a serial
         * number: if you move again before the previous analysis finishes, the stale result
         * is discarded rather than yanking the bar back to the wrong position.
         *
         * <p>Only for standard chess. The variants change the rules the engine is built on,
         * so its evaluation of a duck-chess or three-check position would be confidently
         * wrong.
         */
        /** Argus only understands Classic chess: the engine features exist only there. */
        boolean isClassicVariant() {
            return gameVariant == null || "Classic".equalsIgnoreCase(gameVariant);
        }

        /**
         * Best move hint: only in Classic, never online, and only while it's a person's
         * turn (yours against the bot; whoever's turn it is in a two-player game).
         */
        boolean shouldShowBestMoveHint() {
            if (board == null || !AppSettings.bestMoveHint() || !isClassicVariant()) return false;
            if (onlineMode || spectateMode || gameOver || !gameStarted) return false;
            if (isBotGame && whitesTurn != playerIsWhite) return false;
            return true;
        }

        /** Bot games: undoes the bot's reply and your move, so it's your turn again in the position before your last move. */
        void botTakeback() {
            if (board == null || !isBotGame || spectateMode) return;
            if (!AppSettings.allowBotTakebacks()) {
                showGamePopup("Takebacks are off", "Turn on \"Allow takebacks\" in Settings to undo moves against a bot.");
                return;
            }
            // wait for the bot to answer first, so the undo always lands on your turn
            if (botMoveInProgress || isBotTurnToMove()) return;
            // nothing of yours to take back yet
            if (board.getLatestStateIndex() < 2) return;
            if (gameOver) return;
            if (showingSidebarSettings) showSidebarSettings(false);
            if (AppSettings.confirmBotTakebacks()
                    && !GameDialogs.confirmTakeback(dialogAnchor(), pliesToTakeBack())) {
                return;
            }
            // the bot may have been asked to move while the question was open
            if (botMoveInProgress || isBotTurnToMove() || gameOver) return;
            board.takebackMove();
            // the move list, opening name and material count go back with the board
            lastOpeningTitle = "";
            refreshOpeningTitle();
            syncThemedGameHistory();
            refreshCapturedMaterialUI();
        }

        /** The moves a takeback removes (your last move and the bot's reply), oldest first, as {who, "3. Bc4"}. */
        java.util.List<String[]> pliesToTakeBack() {
            java.util.List<String[]> out = new java.util.ArrayList<>();
            if (moveHistoryPanel == null) return out;
            java.util.List<String> w = moveHistoryPanel.getWhiteMoves(), b = moveHistoryPanel.getBlackMoves();
            int plies = w.size() + b.size();
            int take = Math.min(2, plies);
            String bot = selectedBot != null ? selectedBot.getName().split(" ")[0] : "Bot";
            for (int p = plies - take; p < plies; p++) {
                boolean white = p % 2 == 0;
                int num = p / 2 + 1;
                String san = white ? w.get(p / 2) : b.get(p / 2);
                String label = white ? num + ". " + san : num + "... " + san;
                boolean mine = white == playerIsWhite;
                out.add(new String[]{mine ? "You" : bot, label});
            }
            return out;
        }

        boolean isBotTurnToMove() {
            return whitesTurn != playerIsWhite;
        }

        void makeBotMove() {
        if (chessEngine == null || gameOver || !gameStarted) return;
        final int gen = botGeneration;
        if (!spectateMode && !isBotTurnToMove()) return;
        synchronized (this) {
            if (botMoveInProgress) return;
            botMoveInProgress = true;
        }

        new Thread(() -> {
            try {
                if (gameOver) return;
                if (!spectateMode && !isBotTurnToMove()) return;
                ChessBot activeBot = selectedBot;
                if (spectateMode) {
                    activeBot = whitesTurn ? spectateWhiteBot : spectateBlackBot;
                }
                int activeDepth = botDepth;
                if (activeBot != null) {
                    activeDepth = activeBot.getDepth();
                    chessEngine.setTargetElo(activeBot.getElo());
                }

                // Add minimum 1 second thinking time for more natural feel
                long startTime = System.currentTimeMillis();
                
                String bestMove;
                
                // No usable move list (first move, or after a takeback that couldn't rebuild
                // it): work from the position itself -- still at this bot's strength.
                if ((uciMoves.length() == 0 || !uciMovesReliable) && board != null) {
                    String fen = board.getCurrentFEN();
                    bestMove = chessEngine.getBestMoveFromFEN(fen, activeDepth);
                } else {
                    // Ask Argus using the UCI move list
                    bestMove = chessEngine.getBestMoveFromMoves(
                        uciMoves.toString().trim(),
                        activeDepth
                    );
                }

                if (bestMove == null || bestMove.equals("(none)")) return;

                // Convert UCI â†’ board coordinates
                int[] move = UCIConverter.toMove(bestMove);
                if (move == null) return;

                // Ensure at least 1 second has passed (more natural thinking time)
                // Settings > Computer opponent > move time: never quicker than that
                long minThink = Math.max(1000, AppSettings.botMoveTimeMs());
                long elapsed = System.currentTimeMillis() - startTime;
                if (elapsed < minThink) {
                    Thread.sleep(minThink - elapsed);
                }

                // Apply move on EDT
                // Note: The move will be added to uciMoves by onLocalMove() 
                // when commitMove() is called from applyBotMove()
                SwingUtilities.invokeLater(() -> {
                    if (gameOver || gen != botGeneration) return;     // the board was reset meanwhile
                    if (!spectateMode && !isBotTurnToMove()) return;
                    board.applyBotMove(
                        move[0], move[1], move[2], move[3]
                    );
                });

            } catch (Exception e) {
                CrashLog.record(Thread.currentThread(), e);
                SwingUtilities.invokeLater(() -> {
                    GameDialogs.info((java.awt.Component) null, "Engine Error", String.valueOf("The bot ran into a problem. Start a new game to keep playing."));
                });
            } finally {
                if (gen == botGeneration) botMoveInProgress = false;
            }
        }).start();
    }

        /** Whole seconds as clock text (see com.scaccomatto.core.ChessClock). */
        String formatTime(int totalSeconds) {
            return com.scaccomatto.core.ChessClock.formatSeconds(totalSeconds);
        }

        boolean isChess960Variant() {
            return gameVariant != null && gameVariant.replace(" ", "").equalsIgnoreCase("Chess960");
        }

        /** "Chess960 #412" (the shuffled position's number), or the variant's own name. */
        String variantTitle() {
            if (isChess960Variant() && board != null && board.isChess960()) {
                return "Chess960 #" + board.getChess960Position();
            }
            return (gameVariant == null || gameVariant.trim().isEmpty()) ? "Classic" : gameVariant.trim();
        }

        /**
         * Chess960: a fresh shuffled back rank. Local games pick one themselves; online
         * the host picks it and sends it, and the other side waits for it.
         */
        void setUpChess960() {
            if (board == null || !isChess960Variant()) return;
            if (onlineMode && networkManager != null && !networkManager.isHost()) {
                board.setChess960Position(Chess960.CLASSIC);     // shown until the host's position arrives
                networkManager.setOnChess960Position(() -> SwingUtilities.invokeLater(() -> {
                    if (board != null) {
                        board.setChess960Position(networkManager != null
                                ? networkManager.getChess960Position() : Chess960.CLASSIC);
                        resetOpeningTitleToVariant();
                        refreshCapturedMaterialUI();
                    }
                }));
                return;
            }
            int position = Chess960.randomPosition();
            board.setChess960Position(position);
            if (onlineMode && networkManager != null) networkManager.sendChess960Position(position);
        }

        void resetOpeningTitleToVariant() {
            lastOpeningTitle = "";
            if (!openingNamesEnabled) {
                if (moveHistoryPanel != null) moveHistoryPanel.setOpeningTitle("");
                if (themedGameHistoryPanel != null) themedGameHistoryPanel.setOpeningTitle("");
                return;
            }
            if (moveHistoryPanel != null) moveHistoryPanel.setOpeningTitle(variantTitle());
            if (themedGameHistoryPanel != null) themedGameHistoryPanel.setOpeningTitle(variantTitle());
        }

        public void setOpeningNamesEnabled(boolean enabled) {
            openingNamesEnabled = enabled;
            if (enabled) {
                refreshOpeningTitle();
            } else {
                if (moveHistoryPanel != null) moveHistoryPanel.setOpeningTitle("");
                if (themedGameHistoryPanel != null) themedGameHistoryPanel.setOpeningTitle("");
            }
        }

        /**
         * Buttons, switches and highlights on this game screen take the board's colour
         * (Analysis keeps its purple). Set on the screen's root and the side panels, which
         * can be lifted out of it for animations.
         */
        void applyAccent() {
            AnalysisTheme.Accent ac = AnalysisTheme.accentOf(timeUiTheme.accent);
            for (JComponent c : new JComponent[]{embeddedHotkeyTarget, settingsPanel, themedGameHistoryPanel, sidebarBodyPanel}) {
                if (c == null) continue;
                c.putClientProperty(AnalysisTheme.ACCENT_KEY, ac);
                c.repaint();
            }
        }

        void playGameExplorerMove(String uci) {
            if (!gameStarted || gameOver || board == null || uci == null || uci.length() < 4) return;
            try {
                int fromCol = uci.charAt(0) - 'a';
                int fromRow = 7 - (uci.charAt(1) - '1');
                int toCol = uci.charAt(2) - 'a';
                int toRow = 7 - (uci.charAt(3) - '1');
                String promotion = uci.length() > 4 ? String.valueOf(Character.toUpperCase(uci.charAt(4))) : null;
                board.applyMoveByCoordinates(fromRow, fromCol, toRow, toCol, promotion);
            } catch (RuntimeException ignored) { }
        }

        /** Rebuild the same move tree shown in Analysis from the game's saved positions. */
        public void onGameBoardStateSaved() {
            if (SwingUtilities.isEventDispatchThread()) syncThemedGameHistory();
            else SwingUtilities.invokeLater(this::syncThemedGameHistory);
        }

        /**
         * What {@code sideWhite} has taken, in the position the board is showing right now
         * (stepping back through the moves shows what had been taken by then). Worked out
         * from the pieces missing compared with the start: a pawn that promoted counts as
         * promoted, not taken. The +N is how far ahead in material {@code sideWhite} is on
         * the board shown.
         */
        CaptureSummary computeCaptureSummaryForSide(boolean sideWhite) {
            CaptureSummary s = new CaptureSummary();
            boolean taken = !sideWhite;                      // the other side's pieces
            s.capturedWhite = taken;
            int[] start = pieceCounts(board.startPosition(), taken);
            int[] now = pieceCounts(board.shownPosition(), taken);
            // pieces beyond the start (a second queen...) came from pawns promoting
            int promoted = 0;
            for (int t = 1; t <= 4; t++) promoted += Math.max(0, now[t] - start[t]);
            s.pawns = Math.max(0, start[0] - now[0] - promoted);
            s.knights = Math.max(0, start[1] - now[1]);
            s.bishops = Math.max(0, start[2] - now[2]);
            s.rooks = Math.max(0, start[3] - now[3]);
            s.queens = Math.max(0, start[4] - now[4]);
            s.zoglins = Math.max(0, start[6] - now[6]);
            s.advantage = materialValue(board.shownPosition(), sideWhite) - materialValue(board.shownPosition(), !sideWhite);
            return s;
        }

        /** How many of each piece {@code white} has on {@code position}: pawn, knight, bishop, rook, queen, king, zoglin. */
        static int[] pieceCounts(Piece[][] position, boolean white) {
            int[] n = new int[7];
            if (position == null) return n;
            for (Piece[] row : position) {
                for (Piece p : row) {
                    if (p == null || p.isWhite() != white || p instanceof Duck) continue;
                    if (p instanceof Zoglin) n[6]++;
                    else if (p instanceof Pawn) n[0]++;
                    else if (p instanceof Knight) n[1]++;
                    else if (p instanceof Bishop) n[2]++;
                    else if (p instanceof Rook) n[3]++;
                    else if (p instanceof Queen) n[4]++;
                    else if (p instanceof King) n[5]++;
                }
            }
            return n;
        }

        /** {@code white}'s material on {@code position} (pawn 1, knight and bishop 3, rook 5, queen 9, Zoglin 12). */
        static int materialValue(Piece[][] position, boolean white) {
            int[] n = pieceCounts(position, white);
            return n[0] + 3 * n[1] + 3 * n[2] + 5 * n[3] + 9 * n[4] + 12 * n[6];
        }

        int computeCapturedValue(List<CapturedPieceRecord> captured) {
            int total = 0;
            if (captured == null) return 0;
            for (CapturedPieceRecord rec : captured) {
                if (rec == null || rec.getPieceType() == null) continue;
                String type = rec.getPieceType();
                if ("Pawn".equalsIgnoreCase(type)) total += 1;
                else if ("Knight".equalsIgnoreCase(type)) total += 3;
                else if ("Bishop".equalsIgnoreCase(type)) total += 3;
                else if ("Rook".equalsIgnoreCase(type)) total += 5;
                else if ("Queen".equalsIgnoreCase(type)) total += 9;
                else if ("Zoglin".equalsIgnoreCase(type)) total += 12;
            }
            return total;
        }

        // Called by Board when local move completed
        public void onLocalMove(int fr, int fc, int tr, int tc, String promotion) {

        // Convert move to UCI
        String uci = UCIConverter.fromMove(fr, fc, tr, tc, promotion);

        if (uci != null) {
            if (uciMoves.length() > 0) uciMoves.append(" ");
            uciMoves.append(uci);
        }

        noteRatedGame();
        if (onlineMode && networkManager != null && !applyingRemoteNetworkEvent) {
            networkManager.sendMove(fr, fc, tr, tc, promotion == null ? "" : promotion);
            TurnReminder.cancel();                    // you've moved: no reminder needed
        }
    }

        void onConnectionInterrupted() {
            if (!onlineMode || gameOver || networkManager == null) return;
            if (!AppSettings.autoReconnect()) {
                // Settings > Online play: no waiting -- the game ends now
                networkManager.stopReconnecting();
                handleNetworkDisconnect("Connection lost.");
                return;
            }
            clockRanBeforeDrop = timer != null && timer.isRunning();
            if (timer != null) timer.stop();
            if (board != null) board.setInputEnabled(false);
            reconnectDeadlineMs = System.currentTimeMillis() + reconnectWaitSeconds() * 1000L;
            chatEvent("Connection lost, reconnecting…");
            showReconnectBanner();
            if (reconnectTicker != null) reconnectTicker.stop();
            reconnectTicker = new Timer(200, e -> {
                // this game was closed meanwhile. (The game usually shows inside the main
                // window, not in its own one, so ask the board: the game's own window is
                // never on screen then, which used to stop the countdown -- and the
                // reconnecting -- straight away.)
                boolean open = board != null ? board.isDisplayable() : isDisplayable();
                if (!open) {
                    ((Timer) e.getSource()).stop();
                    NetworkManager net = networkManager;
                    if (net != null) net.stopReconnecting();
                    return;
                }
                long left = reconnectDeadlineMs - System.currentTimeMillis();
                if (reconnectBanner != null) reconnectBanner.setSecondsLeft((int) Math.ceil(Math.max(0, left) / 1000.0));
                if (left <= 0) {
                    ((Timer) e.getSource()).stop();
                    reconnectTimedOut();
                }
            });
            reconnectTicker.start();
        }

        void onConnectionRestored() {
            if (reconnectTicker != null) reconnectTicker.stop();
            hideReconnectBanner();
            if (!onlineMode || gameOver || networkManager == null) return;
            chatEvent("Reconnected");
            networkManager.sendSync(uciMoves.toString(), (int) ((whiteMs + 999) / 1000), (int) ((blackMs + 999) / 1000));
            if (board != null) board.setInputEnabled(true);
            if (clockRanBeforeDrop && whiteMs > 0 && blackMs > 0) startTimer();
        }

        // Called by Board when the visible position index changes (during animated navigation)
        public void onPositionChanged(int idx) {
            refreshCapturedMaterialUI();          // what's been taken by the move shown
            if (moveHistoryPanel != null) {
                // Board state index (idx) corresponds to half-move index = idx - 1
                int half = idx - 1;
                moveHistoryPanel.setCurrentMoveIndexExternal(half);
            }
            if (themedGameHistoryPanel != null && themedGameTree != null
                    && idx >= 0 && idx < themedGameNodes.size()) {
                themedGameTree.goTo(themedGameNodes.get(idx));
                themedGameHistoryPanel.setNavState(idx > 0, idx < themedGameNodes.size() - 1,
                        themedGameNodes.size() > 1);
                themedGameHistoryPanel.refresh();
                updateReviewButton();
            }
            refreshOpeningTitle();
        }
        
        // Rebuild UCI move list from move history (used after takeback)
        public void rebuildUCIMoves() {
            // Rebuild the move list from the positions that are left, so the bot keeps
            // seeing the whole game (repetitions, its opening book). If the game didn't
            // start from the normal position, the bot works from the current position.
            uciMoves.setLength(0);
            uciMovesReliable = false;
            if (board == null) return;
            java.util.List<String> fens = board.getMoveHistoryFEN();
            if (fens.isEmpty() || !Repertoire.isStandardStart(fens.get(0))) return;
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i + 1 < fens.size(); i++) {
                String uci = Repertoire.uciBetween(fens.get(i), fens.get(i + 1));
                if (uci == null) return;
                if (sb.length() > 0) sb.append(' ');
                sb.append(uci);
            }
            uciMoves.append(sb);
            uciMovesReliable = true;
        }
        
        public OpeningDetector getOpeningDetector() {
            return openingDetector;
        }

        // Called when the user clicks Offer Draw
        public void onOfferDraw() {
            if (networkManager != null) {
                // Settings > Online play > Confirm before offering a draw
                if (AppSettings.confirmDraw()
                        && !showGameConfirm("Offer Draw", "Offer your opponent a draw?", "Offer", "Cancel")) return;
                networkManager.sendOfferDraw();
                chatEvent("You offered a draw");
                GameToast.show(dialogAnchor(), GameToast.Icon.DRAW_OFFER, "DRAW OFFERED",
                        "Waiting for " + ("Opponent".equals(opponentChatName()) ? "your opponent" : opponentChatName()) + " to answer", new Color(146, 104, 230));
            } else {
                boolean confirm = showGameConfirm("Offer Draw", "Offer draw to local opponent?", "Offer", "Cancel");
                if (confirm) {
                    // For local play, immediately accept â€” stop and close
                    setGameOverState();
                    recordRatingResult("draw");
                    showGamePopup("Draw", "Draw agreed.");
                    if (networkManager != null) networkManager.close();
                    returnToMenuWithCurtain();
                }
            }
        }

    /** Your picture in a game against a bot: the one you set for this side, else your account's. */
    java.awt.image.BufferedImage humanPicture(boolean white) {
        java.awt.image.BufferedImage p = LocalPlayers.avatar(white);
        if (p != null || LocalPlayers.hasCustomName(white)) return p;
        try { return AccountPopup.currentAvatar(); } catch (RuntimeException e) { return null; }
    }

    /**
     * The arrow keys step through the game's moves (the same as the buttons under the move
     * list): left / right one move, up to the start, down to the latest move. (They used to
     * do nothing outside the time-control picker, which had taken them.)
     */
    void navigateMovesByKey(int key) {
        if (board == null || !board.isShowing()) return;
        switch (key) {
            case java.awt.event.KeyEvent.VK_LEFT: board.stepBackAnimated(); break;
            case java.awt.event.KeyEvent.VK_RIGHT: board.stepForwardAnimated(); break;
            case java.awt.event.KeyEvent.VK_UP: board.animateToState(0); break;
            case java.awt.event.KeyEvent.VK_DOWN: board.animateToState(board.getLatestStateIndex()); break;
            default: break;
        }
    }

    String drawRandomCandidate(List<String> active, String usedSpell) {
        List<String> candidates = new ArrayList<>();
        for (String id : allSpellIds) {
            if (!active.contains(id) && !id.equals(usedSpell)) {
                candidates.add(id);
            }
        }
        if (candidates.isEmpty()) {
            for (String id : allSpellIds) {
                if (!active.contains(id)) candidates.add(id);
            }
        }
        if (candidates.isEmpty()) return usedSpell;
        StringBuilder key = new StringBuilder();
        if (usedSpell != null) key.append(usedSpell);
        key.append('|');
        for (String id : active) key.append(id).append(',');
        int idx = Math.floorMod(key.toString().hashCode(), candidates.size());
        return candidates.get(idx);
    }

    /** Full list (true) or the quick grid (false) under the time header. */
    void setTimeListExpanded(boolean full, boolean animate) {
        if (timeAllReveal == null || timeQuickReveal == null) return;
        if (full) {
            timeAllCap = measureTimeListRoom();
            pendingTimeListScroll = true;
        }
        if (animate) {
            timeAllReveal.setOpen(full);
            timeQuickReveal.setOpen(!full);
        } else {
            timeAllReveal.snap(full);
            timeQuickReveal.snap(!full);
        }
        if (timeMoreLink != null) {
            timeMoreLink.setText(full ? "Fewer Settings" : "More Settings");
            timeMoreLink.setFlipped(full);
        }
        syncExpandedTimeDetailsHeight();
    }

    /**
     * How tall the full list may be: the quick grid's space plus whatever the column
     * has spare right now (above everyone's minimum sizes), never less than a few rows.
     */
    int measureTimeListRoom() {
        int floor = AnalysisTheme.k(230);
        Container col = timeControlPanel == null ? null : timeControlPanel.getParent();
        if (col == null || col.getHeight() <= 0 || timeQuickReveal == null) return 0;
        // Below the time control sits the moves card; only its moves list can give
        // up height (keeping a sliver), everything else in it has to stay.
        int spare = 0;
        for (Component c : col.getComponents()) {
            if (c == timeControlPanel || !c.isVisible()) continue;
            JScrollPane list = firstVisibleScroll(c);
            if (list != null) spare += list.getViewport().getHeight() - AnalysisTheme.k(44);
        }
        int room = timeQuickReveal.getHeight() + Math.max(0, spare);
        return Math.max(floor, room);
    }

    /** Starts the full list scrolled so the current pick is in view. */
    void scrollTimeListToSelection() {
        if (timeAllScroll == null) return;
        timeAllScroll.validate();
        JComponent view = (JComponent) timeAllScroll.getViewport().getView();
        for (JButton b : timePresetButtons) {
            Object p = b.getClientProperty("preset");
            if (p instanceof TimePreset && isSamePreset(selectedPreset, (TimePreset) p) && b.getParent() != null) {
                Rectangle r = SwingUtilities.convertRectangle(b.getParent(), b.getBounds(), view);
                int cap = timeAllScroll.getViewport().getHeight();
                int y = Math.max(0, Math.min(view.getHeight() - cap, r.y + r.height / 2 - cap / 2));
                timeAllScroll.getVerticalScrollBar().setValue(y);
                return;
            }
        }
        timeAllScroll.getVerticalScrollBar().setValue(0);
    }

    void toggleTimeDetails() {
        if (gameStarted) return;

        if (timeDetailsAnimTimer != null && timeDetailsAnimTimer.isRunning()) {
            timeDetailsAnimTimer.stop();
        }
        timeDetailsExpanded = !timeDetailsExpanded;
        if (timeSelectBtn instanceof TimeControlPicker.Header) {
            ((TimeControlPicker.Header) timeSelectBtn).setExpanded(timeDetailsExpanded);
        }
        if (timeDetailsExpanded) updateTimeDetailsExpandedHeight();
        animateTimeDetailsHeight(timeDetailsExpanded ? timeDetailsExpandedHeight : 0);
        if (timeSelectBtn != null) timeSelectBtn.repaint();
    }

    /** A see-through picture of {@code c} (w x h), plus {@code extraBottom} empty pixels under it. */
    java.awt.image.BufferedImage pictureOf(JComponent c, int w, int h, int extraBottom) {
        GraphicsConfiguration gcfg = centerColumnPanel.getGraphicsConfiguration();
        java.awt.image.BufferedImage img = gcfg != null
                ? gcfg.createCompatibleImage(w, h + extraBottom, Transparency.TRANSLUCENT)
                : new java.awt.image.BufferedImage(w, h + extraBottom, java.awt.image.BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g = img.createGraphics();
        try {
            g.setClip(0, 0, w, h);
            c.paint(g);
        } finally {
            g.dispose();
        }
        return img;
    }

    void onStartGamePressed() {
        if (isBotGame) startBotMatch();
        else if (startGameBtn != null) startGameBtn.doClick();
    }

    /** A bot game (you against a bot, or two bots) only starts once Start Game is pressed. */
    void startBotMatch() {
        if (!isBotGame || gameStarted || gameOver) return;
        clearGameOverState();
        gameStarted = true;
        syncBoardEnterHotkeyMode();
        // the pale wash lifts; watching two bots, the board still takes no moves
        if (board != null) board.setInputEnabled(!spectateMode, false);
        updateEvaluationBar();
        syncThemedGameHistory();      // the footer turns into Reset / Game Review
        makeBotMove();                // the bot's move, if it's the bot's turn
    }

    void startLocalGame() {
        if (gameStarted) return;
        finishTimePanelGhost();     // a Reset unfold still running: settle it first
        clearGameOverState();
        gameStarted = true;
        syncBoardEnterHotkeyMode();

        if ("Spell Chess".equalsIgnoreCase(gameVariant) && !onlineMode && !isBotGame) {
            applySpellChessStartedLayout();
        }

        // Enable board interaction
        if (board != null) board.setInputEnabled(true);
        updateEvaluationBar();     // the best move hint for the first move

        if (shouldShowMoveHistory()) {
            resetOpeningTitleToVariant();
            showMoveHistoryPanel();
        }
        refreshSpellUI();
        
    }

    /** Online: each player's flag at the right end of their name (after the rating). Else none. */
    void applyFlags(String myCountry, String theirCountry) {
        JLabel mine = localIsWhite ? bottomPlayerLabel : topPlayerLabel;
        JLabel theirs = localIsWhite ? topPlayerLabel : bottomPlayerLabel;
        for (Object[] p : new Object[][] {{mine, myCountry}, {theirs, theirCountry}}) {
            JLabel l = (JLabel) p[0];
            if (l == null) continue;
            int h = Math.max(10, Math.round(l.getFont().getSize2D() * 0.78f));
            l.setIcon(p[1] == null ? null : CountryFlags.icon((String) p[1], h));
            l.setHorizontalTextPosition(SwingConstants.LEADING);     // text first, the flag after it
            l.setIconTextGap(Math.max(6, Math.round(h * 0.45f)));
        }
    }


    // â”€â”€ Called by Board popup Exit button and the in-game Exit button â”€â”€â”€â”€â”€
    public void exitToMenu() {
        resignOnlineGameBeforeLeaving();
        returnToApplicationMenu();
    }

    // Same as exitToMenu(), but behind the loading-screen curtain (closes
    // over the game, switches to the menu, opens onto it).
    public void exitToMenuWithCurtain() {
        if (appHost != null) appHost.playCurtainTransition(this::exitToMenu);
        else exitToMenu();
    }

    /** Leaving the board for the menu: always behind the loading screen. */
    void returnToMenuWithCurtain() {
        if (appHost != null) appHost.playCurtainTransition(this::returnToApplicationMenu);
        else returnToApplicationMenu();
    }

    /** New Game / Rematch: a fresh board is a fresh launch, so it gets the loading screen too. */
    /** Exit Game (confirmed): to the menu behind a loading screen whose bar fills at once. */
    void exitToMenuQuickly() {
        if (appHost != null) appHost.playCurtainTransition(this::exitToMenu, true);
        else exitToMenu();
    }

    /** Reset Board: the new board behind a loading screen whose bar fills at once. */
    void restartQuickly() {
        if (appHost != null) appHost.playCurtainTransition(this::resetBoard, true);
        else resetBoard();
    }

    void restartWithCurtain() {
        if (appHost != null) appHost.playCurtainTransition(this::resetBoard);
        else resetBoard();
    }

    void returnToApplicationMenu() {
        cleanupEmbeddedGame();
        if (appHost != null) {
            appHost.returnToMenuFromEmbeddedScreen();
        } else {
            dispose();
            SwingUtilities.invokeLater(() -> new MainMenu());
        }
    }

    void cleanupEmbeddedGame() {
        Sanctions.removeOnChange(sanctionWatcher);
        // stop following the players' countries
        if (myCountryWatch != null) { myCountryWatch.stop(); myCountryWatch = null; }
        if (opponentCountryWatch != null) { opponentCountryWatch.stop(); opponentCountryWatch = null; }
        myCountryFor = null;
        opponentCountryFor = null;
        TurnReminder.dispose();
        if (themedGameHistoryPanel != null) themedGameHistoryPanel.disableArrowKeys();
        LocalPlayers.removeListener(localPlayersListener);
        AppSettings.removeListener(takebackSettingListener);
        AppSettings.removeListener(focusSettingListener);
        stopTimer();
        cancelSpellResolutionLock();
        if (rematchPopup != null) {
            rematchPopup.dispose();
            rematchPopup = null;
        }
        if (clockOverlayFadeTimer != null) {
            clockOverlayFadeTimer.stop();
            clockOverlayFadeTimer = null;
        }
        if (timeDetailsAnimTimer != null) {
            timeDetailsAnimTimer.stop();
            timeDetailsAnimTimer = null;
        }
        if (networkManager != null) {
            networkManager.close();
            networkManager = null;
        }
        if (chessEngine != null) {
            try {
                chessEngine.close();
            } catch (Exception ignored) {
            }
            chessEngine = null;
        }
        if (analysisEngine != null) {
            try {
                analysisEngine.close();
            } catch (Exception ignored) {
            }
            analysisEngine = null;
        }
    }

    void exitApplication() {
        cleanupEmbeddedGame();
        if (appHost != null) {
            appHost.dispose();
        }
        dispose();
        System.exit(0);
    }

    public void resetBoard() {
        resignedHere = false;
        botGeneration++;
        stopTimer();
        SoundManager.stopAllSounds();
        clearGameOverState();
        matchScoreRecorded = false;
        rematchRequested = false;
        cancelAllSpellSelections();
        botMoveInProgress = false;
        uciMoves.setLength(0);
        uciMovesReliable = true;
        timerStarted = false;
        whitesTurn   = true;
        gameStarted  = false;
        syncBoardEnterHotkeyMode();

        // Restore original time from the selected preset
        whiteMs = selectedPreset.initialSeconds * 1000L;
        blackMs = selectedPreset.initialSeconds * 1000L;

        // Reset clock display
        topClockLabel.setForeground(Color.WHITE);
        bottomClockLabel.setForeground(Color.WHITE);
        topClockLabel.setText(formatClock(blackMs));
        bottomClockLabel.setText(formatClock(whiteMs));

        // Reset the board pieces and move history
        if (board != null) {
            if (isChess960Variant() && !onlineMode) {
                board.setChess960Position(Chess960.randomPosition());   // every new game is a new shuffle
            } else {
                board.resetToStartPosition();
            }
            if (!onlineMode && !isBotGame) board.setInputEnabled(false);
        }
        SoundManager.stopAllSounds();
        if ("Spell Chess".equalsIgnoreCase(gameVariant)) {
            resetSpellDeckForSide(true);
            resetSpellDeckForSide(false);
        }
        if (moveHistoryPanel != null) moveHistoryPanel.clearHistory();
        lastOpeningTitle = "";
        if (openingNamePanel != null) openingNamePanel.setOpeningName("");

        // Re-show time control panel for local games
        if (!onlineMode && !isBotGame && timeControlPanel != null) {
            if (timeDetailsAnimTimer != null && timeDetailsAnimTimer.isRunning()) {
                timeDetailsAnimTimer.stop();
            }
            timeDetailsExpanded = false;
            if (timeSelectBtn instanceof TimeControlPicker.Header) {
                ((TimeControlPicker.Header) timeSelectBtn).setExpanded(false);
            }
            setTimeListExpanded(false, false);
            applyTimeDetailsHeight(0);

            if (centerColumnPanel != null && timeControlPanel.getParent() == null) {
                expandTimeControlPanel();       // unfolds smoothly, then the real panel takes over
            }
            if (centerColumnPanel != null && themedGameHistoryPanel == null && centerSpellFiller != null
                    && centerSpellFiller.getParent() == null) {
                GridBagConstraints fillerGbc = new GridBagConstraints();
                fillerGbc.gridx = 0;
                fillerGbc.gridy = 1;
                fillerGbc.weighty = 1.0;
                fillerGbc.fill = GridBagConstraints.VERTICAL;
                centerColumnPanel.add(centerSpellFiller, fillerGbc);
            }
            timeControlPanel.setVisible(true);
            if (centerColumnPanel != null) { centerColumnPanel.revalidate(); centerColumnPanel.repaint(); }
            if (shouldShowMoveHistory()) showMoveHistoryPanel();
        }
        if ("Spell Chess".equalsIgnoreCase(gameVariant) && !onlineMode && !isBotGame) {
            applySpellChessPreStartLayout();
        }

        if (isBotGame) {
            // a bot game goes back to waiting for Start Game
            gameStarted = false;
            syncBoardEnterHotkeyMode();
            if (board != null) board.setInputEnabled(false);
            if (shouldShowMoveHistory()) showMoveHistoryPanel();
        } else if (onlineMode) {   // online games restart immediately
            gameStarted = true;
            syncBoardEnterHotkeyMode();
            if (board != null) board.setInputEnabled(true);
            if (whiteMs > 0 && blackMs > 0) startTimer();
            if (shouldShowMoveHistory()) {
                showMoveHistoryPanel();
            }
        }
        refreshSpellUI();
        // a rematch / new game on the same board: the names and pictures stay the players' own
        // (and ours goes over again, in case theirs missed it the first time)
        if (onlineMode && networkManager != null) {
            try {
                AccountApiClient.Session me = AccountSession.get();
                networkManager.sendPlayerInfo(me != null && me.profile() != null ? me.profile().rating() : null, onlineName());
            } catch (Exception ignored) {
            }
        }
        if (bottomPlayerLabel != null && topPlayerLabel != null) {
            setupPlayerLabels();
            refreshPlayerRows();
        }
        refreshCapturedMaterialUI();
        refreshOpeningTitle();
        syncThemedGameHistory();
    }

    boolean shouldShowMoveHistory() {
        return !"Spell Chess".equalsIgnoreCase(gameVariant);
    }

        // Called by Board whenever board orientation flips.
        public void onBoardFlipped() {
            updateUIForFlip();
        }

        // Update UI when board is flipped
        void updateUIForFlip() {
            whiteAtBottom = !whiteAtBottom;

            if (boardStackPanel != null && topPanel != null && bottomPanel != null && board != null) {
                boardStackPanel.removeAll();
                if (whiteAtBottom) {
                    boardStackPanel.add(topPanel);
                    boardStackPanel.add(board);
                    boardStackPanel.add(bottomPanel);
                } else {
                    boardStackPanel.add(bottomPanel);
                    boardStackPanel.add(board);
                    boardStackPanel.add(topPanel);
                }
                boardStackPanel.revalidate();
                boardStackPanel.repaint();
            }

            if (centerColumnPanel != null && blackSpellPanel != null && whiteSpellPanel != null) {
                centerColumnPanel.remove(blackSpellPanel);
                centerColumnPanel.remove(whiteSpellPanel);

                GridBagConstraints topSpell = new GridBagConstraints();
                topSpell.gridx = 0;
                topSpell.gridy = 1;
                topSpell.fill = GridBagConstraints.HORIZONTAL;
                topSpell.weightx = 1.0;
                topSpell.anchor = GridBagConstraints.NORTH;
                topSpell.insets = new Insets(6, 6, 10, 6);

                GridBagConstraints bottomSpell = new GridBagConstraints();
                bottomSpell.gridx = 0;
                bottomSpell.gridy = 3;
                bottomSpell.fill = GridBagConstraints.HORIZONTAL;
                bottomSpell.weightx = 1.0;
                bottomSpell.anchor = GridBagConstraints.SOUTH;
                bottomSpell.insets = new Insets(6, 6, 8, 6);

                if (whiteAtBottom) {
                    centerColumnPanel.add(blackSpellPanel, topSpell);
                    centerColumnPanel.add(whiteSpellPanel, bottomSpell);
                } else {
                    centerColumnPanel.add(whiteSpellPanel, topSpell);
                    centerColumnPanel.add(blackSpellPanel, bottomSpell);
                }
                centerColumnPanel.revalidate();
                centerColumnPanel.repaint();
            }

            // Refresh clock values immediately for the new orientation.
            JLabel whiteLabel = getWhiteClockLabel();
            JLabel blackLabel = getBlackClockLabel();
            if (whiteLabel != null) whiteLabel.setText(formatClock(whiteMs));
            if (blackLabel != null) blackLabel.setText(formatClock(blackMs));

            // Preserve warning coloring according to each side's actual remaining time.
            if (whiteLabel != null) {
                whiteLabel.setForeground(whiteMs <= 30_000L && whiteMs > 0 ? Color.RED : Color.WHITE);
            }
            if (blackLabel != null) {
                blackLabel.setForeground(blackMs <= 30_000L && blackMs > 0 ? Color.RED : Color.WHITE);
            }
        }
}
