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

/**
 * The end of a game and the game screen's popups: results, resigning, draws, reviews.
 */
abstract class ChessGameResults extends ChessGameOnline {

        Frame dialogOwner() {
            return appHost != null ? appHost : this;
        }

    void showSidebarSettings(boolean showSettings) {
        if (sidebarCards == null || gameSidebarPanel == null) return;
        if (sidebarSettingsButton != null) sidebarSettingsButton.setActive(showSettings);
        if (sidebarGameButton != null) sidebarGameButton.setActive(!showSettings);
        finishSidebarFold();
        if (showSettings == showingSidebarSettings && sidebarFold == null) {
            sidebarTitleLabel.setText(showSettings ? "Settings" : "Game");
            return;
        }
        boolean animate = sidebarBodyPanel.isShowing() && sidebarBodyPanel.getWidth() > 0
                && sidebarBodyPanel.getHeight() > 0;
        // picture of what's showing now, put over the panel before anything changes
        java.awt.image.BufferedImage before = animate ? sidebarPicture() : null;
        SidebarFold fold = null;
        if (before != null) {
            fold = new SidebarFold(before);
            // the window the sidebar is really in (the game may be shown inside the main window)
            JRootPane root = SwingUtilities.getRootPane(sidebarBodyPanel);
            JLayeredPane layers = root != null ? root.getLayeredPane() : getLayeredPane();
            fold.setBounds(SwingUtilities.convertRectangle(sidebarBodyPanel.getParent(),
                    sidebarBodyPanel.getBounds(), layers));
            layers.add(fold, JLayeredPane.DRAG_LAYER);
        }
        showingSidebarSettings = showSettings;
        if (showSettings && settingsPanel != null) settingsPanel.scrollToTop();
        sidebarCards.show(sidebarBodyPanel, showSettings ? "settings" : "game");
        sidebarTitleLabel.setText(showSettings ? "Settings" : "Game");
        sidebarHeaderPanel.invalidate();
        gameSidebarPanel.validate();
        gameSidebarPanel.repaint();
        if (fold != null) {
            java.awt.image.BufferedImage after = sidebarPicture();
            if (after == null) { finishSidebarFold(); return; }
            // opening: settings unfold down over the game; closing: settings fold up, uncovering it
            if (showSettings) fold.start(before, after, true);
            else fold.start(after, before, false);
            sidebarFold = fold;
        }
    }

        void endGameAndReturnToMenu(String message) {
        stopTimer();
        // a flag fell: the game is over here too, like any other ending -- nothing more can be
        // played on the board, so its last position stays the game's last position (and the
        // badges are back on it when you step through the moves and return to the end)
        setGameOverState();
        if (board != null) board.setInputEnabled(false, false);
        recordTerminalResult("Game Over", message);
        sendGameResultIfNeeded("Game Over", message);

        // the result window offers Game Review / New Game / Menu
        showGamePopup("Game Over", message);
    }

    void showGamePopup(String title, String message) {
        // a game's ending gets the result window; everything else a small dark notice
        if (isTerminalResultTitle(title)) {
            showResultWindow(title, message);
            return;
        }
        GameDialogs.info(dialogAnchor(), title, message);
    }

    boolean isThreeCheckPopup(String title) {
        String normalized = title == null ? "" : title.trim().toLowerCase();
        return "three-check".equals(normalized) || "three check".equals(normalized);
    }

    boolean isKingCapturedPopup(String title) {
        String normalized = title == null ? "" : title.trim().toLowerCase();
        return "king captured".equals(normalized) || "king is captured".equals(normalized);
    }

    boolean isKingOfTheHillPopup(String title) {
        String normalized = title == null ? "" : title.trim().toLowerCase();
        return "king of the hill".equals(normalized);
    }

    void showResultStyledPopup(String badgeText, String popupTitle, String message) {
        showResultWindow(popupTitle, message);
    }

    void showThreeCheckPopup(String message) {
        showResultStyledPopup("VARIANT RESULT", "Three-check", normalizeThreeCheckMessage(message));
    }

    void showKingOfTheHillPopup(String message) {
        showResultStyledPopup("VARIANT RESULT", "King of the Hill", normalizeKingHillMessage(message));
    }

    void showKingCapturedPopup(String message) {
        showResultStyledPopup("GAME RESULT", "King Captured", message);
    }

    public void showInGameInfoPopup(String title, String message) {
        if (isTerminalResultTitle(title)) {
            gameFinished = true;
            updateReviewButton();
            setGameOverState();
            recordTerminalResult(title, message);
            sendGameResultIfNeeded(title, message);
        }
        if (isThreeCheckPopup(title)) {
            showThreeCheckPopup(message);
        } else if (isKingOfTheHillPopup(title)) {
            showKingOfTheHillPopup(message);
        } else if (isKingCapturedPopup(title)) {
            showKingCapturedPopup(message);
        } else {
            showGamePopup(title, message);
        }
        // (the result window's own buttons decide what happens next; its X just closes it,
        // so you can look at the board, chat or ask for a rematch)
    }

    void sendGameResultIfNeeded(String title, String message) {
        if (!onlineMode || networkManager == null || applyingRemoteNetworkEvent) return;
        networkManager.sendGameResult(title, message);
    }

    boolean isTerminalResultTitle(String title) {
        String normalized = title == null ? "" : title.trim().toLowerCase();
        return "draw".equals(normalized)
            || "king captured".equals(normalized)
            || "king is captured".equals(normalized)
            || "king of the hill".equals(normalized)
            || "three-check".equals(normalized)
            || "three check".equals(normalized)
            || "resign".equals(normalized)
            || "checkmate".equals(normalized)
            || "game over".equals(normalized);
    }

    public void recordBoardWin(boolean whiteWins) {
        gameFinished = true;
        updateReviewButton();
        reportAchievements(whiteWins, true);
        recordWinner(whiteWins);
        sendGameResultIfNeeded(
                "Checkmate",
                whiteWins ? "White wins!" : "Black wins!");
    }

    void recordTerminalResult(String title, String message) {
        gameFinished = true;
        updateReviewButton();
        String normalizedTitle = title == null ? "" : title.trim().toLowerCase();
        String normalizedMessage = message == null ? "" : message.trim().toLowerCase();
        if ("draw".equals(normalizedTitle) || normalizedMessage.contains("draw")) {
            reportAchievements(null, false);
            recordRatingResult("draw");
            return;
        }
        Boolean whiteWon = winnerFromMessage(title, message);
        if (whiteWon != null) {
            reportAchievements(whiteWon, false);
            recordWinner(whiteWon);
        }
    }

    /** A finished game with moves on the board: Game Review can open it. */
    public boolean canReviewGame() {
        return gameFinished && board != null && !board.getUciMoveHistoryFromStates().isEmpty() && reviewVariantAllowed();
    }

    /** Game Review only knows classic chess: in every other mode its buttons stay greyed out. */
    boolean reviewVariantAllowed() {
        String v = gameVariant == null ? "Classic" : gameVariant.trim();
        if (!"Classic".equalsIgnoreCase(v)) return false;
        return board == null || (!board.isSpellChessMode() && !board.isAtomicMode() && !board.isThreeCheckMode()
                && !board.isKingOfTheHillMode() && !board.isDuckChessMode() && !board.isChess960()
                && !board.isFogOfWarEnabled());
    }

    /** The Review button is grey until the game has a result. */
    void updateReviewButton() {
        boolean on = canReviewGame();
        if (gameReviewBtn != null) {
            gameReviewBtn.setEnabled(on);
            gameReviewBtn.setCursor(Cursor.getPredefinedCursor(on ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
            gameReviewBtn.setToolTipText(on ? "Open this game in Game Review"
                    : !reviewVariantAllowed() ? "Game Review is for classic chess" : "Finish the game to review it");
            gameReviewBtn.repaint();
        }
        if (themedGameHistoryPanel != null && gameStarted) setPlayedFooter(on);
    }

    /**
     * The buttons under the moves once a game is going: Reset (or, once an online game is
     * over, Rematch) on the left, Game Review on the right.
     */
    void setPlayedFooter(boolean reviewOn) {
        if (themedGameHistoryPanel == null) return;
        if (onlineMode && !spectateMode && gameFinished) {
            themedGameHistoryPanel.setFooterActions("Rematch", this::rematchFromPanel,
                    "Game Review", this::onReviewButton, networkManager != null && !rematchRequested, reviewOn);
        } else {
            themedGameHistoryPanel.setFooterActions(resetLabel(), this::confirmResetBoard,
                    "Game Review", this::onReviewButton, true, reviewOn);
        }
    }

    /** Rematch under the moves: the same offer as the game-over card's, then the button greys out. */
    void rematchFromPanel() {
        requestOnlineRematch();
        updateReviewButton();
    }

    void onReviewButton() {
        if (!reviewVariantAllowed()) {
            showGamePopup("Review", "Game Review works on classic chess games. This one is a different mode.");
        } else if (!gameFinished) {
            showGamePopup("Review", "Finish the game first -- then Review opens it straight in Game Review.");
        } else if (board == null || board.getUciMoveHistoryFromStates().isEmpty()) {
            showGamePopup("Review", "There are no moves to review in this game.");
        } else {
            reviewFinishedGame();
        }
    }

    /** Opens this finished game on the Analysis screen and starts Game Review on it. */
    public void reviewFinishedGame() {
        if (!canReviewGame() || reviewRequested) return;
        reviewRequested = true;
        java.util.List<String> moves = new java.util.ArrayList<>(board.getUciMoveHistoryFromStates());
        String white, black;
        boolean flipped;
        if (spectateMode) {
            white = spectateWhiteBot != null ? spectateWhiteBot.getName() : "White";
            black = spectateBlackBot != null ? spectateBlackBot.getName() : "Black";
            flipped = false;
        } else if (isBotGame) {
            String bot = selectedBot != null ? selectedBot.getName() : "Bot";
            white = playerIsWhite ? localHumanName() : bot;
            black = playerIsWhite ? bot : localHumanName();
            flipped = !playerIsWhite;
        } else if (onlineMode) {
            String them = opponentNameOr("Opponent");
            white = localIsWhite ? onlineName() : them;
            black = localIsWhite ? them : onlineName();
            flipped = !localIsWhite;
        } else {
            white = LocalPlayers.name(true);
            black = LocalPlayers.name(false);
            flipped = board.isBoardFlipped();
        }
        MainMenu host = appHost;
        String startFen = board.getMoveHistoryFEN().isEmpty() ? null : board.getMoveHistoryFEN().get(0);
        int chess960Position = board.isChess960() ? board.getChess960Position() : -1;
        String variant = gameVariant;
        // an online game's chat goes along, to be kept with the review (only if anyone spoke)
        List<ChatLog.Entry> chat = onlineMode && networkManager != null && networkManager.chatLog.hasMessages()
                ? networkManager.chatLog.entries() : null;
        // the players go over just as the board showed them: names, pictures and ratings
        AnalysisGame.GamePlayers players = new AnalysisGame.GamePlayers(white, black,
                resultAvatar(true), resultAvatar(false), shownElo(true), shownElo(false));
        Runnable go = () -> AnalysisGame.reviewFinishedGame(
                host, moves, players, flipped, variant, chess960Position, startFen, chat);
        if (host != null) {
            host.playCurtainTransition(go);
        } else {
            dispose();
            go.run();
        }
    }

    /** The other player's rating, for the rating change (online games only). */
    /** The rating shown next to a side's name in this game (a bot's Elo, an account's rating), or null. */
    Integer shownElo(boolean white) {
        try {
            if (spectateMode) {
                ChessBot bot = white ? (spectateWhiteBot != null ? spectateWhiteBot : selectedBot)
                        : (spectateBlackBot != null ? spectateBlackBot : selectedBot);
                return bot == null ? null : bot.getElo();
            }
            if (isBotGame) return white != playerIsWhite && selectedBot != null ? selectedBot.getElo() : null;
            if (onlineMode) {
                if (white == localIsWhite) {
                    AccountApiClient.Session s = AccountSession.get();
                    return s != null && s.profile() != null ? AccountApiClient.displayRating(s.profile().rating()) : null;
                }
                Double r = opponentRatingForResult();
                return r == null ? null : AccountApiClient.displayRating(r);
            }
        } catch (RuntimeException ignored) {
        }
        return null;
    }

    /**
     * Tell the achievements what just happened -- once per game. {@code whiteWins} null
     * is a draw; {@code checkmate} adds which piece delivered the mate.
     */
    void reportAchievements(Boolean whiteWins, boolean checkmate) {
        if (achievementsReported || spectateMode) return;
        achievementsReported = true;
        try {
            Boolean humanWon = null;
            if (isBotGame || onlineMode) {
                boolean humanWhite = onlineMode ? localIsWhite : playerIsWhite;
                humanWon = whiteWins != null && whiteWins == humanWhite;
            }
            int plies = board == null ? 0 : Math.max(0, board.getMoveHistoryFEN().size() - 1);
            char matePiece = checkmate && board != null ? board.lastMovedPieceLetter() : 0;
            // a local game's mate counts for whoever won; a bot/online one only if it was you
            if (humanWon != null && !humanWon) matePiece = 0;
            if (onlineMode && board != null) Achievements.recordOnlineGame(board.getUciMoveHistoryFromStates());
            // your record against this opponent, for their player card ("1 / 0 / 2 vs you")
            if (onlineMode && networkManager != null) {
                Moderation.recordGame(networkManager.opponentPlayerId(), whiteWins == null ? null : humanWon);
            }
            Achievements.onGameFinished(humanWon, whiteWins != null,
                    isBotGame && selectedBot != null ? selectedBot.getName() : null,
                    onlineMode, gameVariant, (plies + 1) / 2, matePiece);
        } catch (Exception ignored) {
        }
    }

    void recordRatingResult(String result) {
        if (ratingResultRecorded || result == null || result.isBlank()) return;
        // the real result replaces the "loss if you quit" note
        if (ratedCode != null && !spectateMode) {
            RatedGuard.result(ratedCode, result);
            if (networkManager == null) {
                // the link's already gone (e.g. the opponent left): send it on its own
                ratingResultRecorded = true;
                RatedGuard.sendLeftovers();
                return;
            }
        }
        // rating only moves in Quick Match games over the internet between two accounts --
        // never against bots, and never in a game with a code
        if (spectateMode || !onlineMode || isBotGame) return;
        if (networkManager == null || !networkManager.isRated()) return;
        AccountApiClient.Session session = AccountSession.get();
        if (session == null) return;
        final NetworkManager ratedGame = networkManager;
        ratingResultRecorded = true;
        final Double opponentRating = opponentRatingForResult();

        SwingWorker<AccountApiClient.RatingUpdate, Void> worker = new SwingWorker<>() {
            @Override
            protected AccountApiClient.RatingUpdate doInBackground() throws Exception {
                Exception lastFailure = null;
                for (int attempt = 0; attempt < 3; attempt++) {
                    try {
                        return accountApi.recordOnlineResult(result, ratedGame, opponentRating);
                    } catch (Exception failure) {
                        lastFailure = failure;
                        if (attempt < 2) Thread.sleep(1000L * (attempt + 1));
                    }
                }
                throw lastFailure;
            }

            @Override
            protected void done() {
                try {
                    AccountApiClient.RatingUpdate update = get();
                    if (ratedCode != null) RatedGuard.settled(ratedCode);   // counted: no note left
                    AccountSession.updateProfile(update.profile());
                    lastRatingUpdate = update;
                    if (openResultWindow != null) openResultWindow.setRating(update.newRating(), update.ratingDelta());
                } catch (Exception exception) {
                    ratingResultRecorded = false;
                    lastRatingFailed = true;
                    if (openResultWindow != null) openResultWindow.ratingUnavailable();
                    System.err.println("Could not update ELO: " + exception.getMessage());
                }
            }
        };
        worker.execute();
    }

    boolean showGameConfirm(String title, String message, String yesText, String noText) {
        String t = title == null ? "" : title.toLowerCase();
        boolean danger = t.contains("resign") || t.contains("exit") || t.contains("reset");
        return GameDialogs.confirm(dialogAnchor(), title, message == null ? "" : message.replace("\n\n", " "),
                yesText, noText, danger);
    }

    /** Popups sit over the middle of the board. */
    Component dialogAnchor() {
        return board != null && board.isShowing() ? board : dialogOwner();
    }

    /** Checkmate on the board: the result window (Board stops its sound/confetti after). */
    public void showCheckmateResult(boolean whiteWins, Runnable afterClose) {
        showResultWindow("Checkmate", whiteWins ? "White wins!" : "Black wins!");
        if (afterClose != null) afterClose.run();
    }

    void showResultWindow(String title, String message) {
        if (resultWindowOpen) return;
        resultWindowOpen = true;
        try {
            String t = title == null ? "" : title.trim().toLowerCase();
            String m = message == null ? "" : message.trim();
            String ml = m.toLowerCase();
            // the game-over sound, as the game ends (checkmate already played it right after
            // the mating move; Three-check and an Atomic king going up have their own bang)
            if (!t.contains("checkmate") && !t.contains("three")
                    && !(t.contains("king") && !t.contains("hill") && board != null && board.isAtomicMode())) {
                SoundManager.playSound(SoundManager.SoundType.GAME_END);
            }
            GameDialogs.Result r = new GameDialogs.Result();
            r.whiteWon = winnerFromMessage(title, message);
            if (onlineMode && !spectateMode && !matchScoreRecorded) {
                if (r.whiteWon == null) {
                    onlineMatchWhiteScore += 0.5;
                    onlineMatchBlackScore += 0.5;
                } else if (r.whiteWon) {
                    onlineMatchWhiteScore += 1.0;
                } else {
                    onlineMatchBlackScore += 1.0;
                }
                matchScoreRecorded = true;
            }
            r.whiteScore = onlineMode && !spectateMode ? onlineMatchWhiteScore
                    : r.whiteWon == null ? 0.5 : r.whiteWon ? 1.0 : 0.0;
            r.blackScore = onlineMode && !spectateMode ? onlineMatchBlackScore
                    : r.whiteWon == null ? 0.5 : r.whiteWon ? 0.0 : 1.0;
            if (t.contains("checkmate")) r.title = "Checkmate";
            else if (t.contains("resign")) r.title = "Resignation";
            else if (ml.contains("time")) r.title = "Time Out";
            else if (t.equals("draw") || r.whiteWon == null) r.title = "Draw";
            else if (t.contains("three")) r.title = "Three Checks";
            else if (t.contains("hill")) r.title = "King of the Hill";
            // atomic chess: the king isn't taken, it goes up with the explosion
            else if (t.contains("king")) r.title = board != null && board.isAtomicMode() ? "King Blew Up" : "King Captured";
            else if (ml.contains("forfeit") || ml.contains("disconnect")) r.title = "Opponent Left";
            else r.title = "Game Over";

            // the little badges on the kings (crown, #, flag, clock, ½ ...)
            if (board != null) {
                board.showEndBadges(r.whiteWon, r.title, m);
                // the squares fill in first (opening the window at that same moment made it
                // stutter); the window then opens while the badges hold, about 0.3 s in
                waitWhileAppRuns(board.endBadgeTakeoverMs());
                if (!board.isShowing()) return;           // left the game meanwhile
            }
            String[] names = playerNames();
            r.whiteName = names[0];
            r.blackName = names[1];
            r.whiteAvatar = resultAvatar(true);
            r.blackAvatar = resultAvatar(false);
            if (r.whiteWon != null) {
                String winner = r.whiteWon ? r.whiteName : r.blackName;
                boolean meWon = (isBotGame || onlineMode) && !spectateMode
                        && r.whiteWon == (onlineMode ? localIsWhite : playerIsWhite);
                // always the winner's name, never just "White" / "Black"
                r.detail = meWon ? "You won!" : winner + " won";
                if ((isBotGame || onlineMode) && !spectateMode) r.youWon = meWon;
            } else {
                r.detail = ml.contains("stalemate") ? "by stalemate"
                        : ml.contains("repetition") ? "by repetition"
                        : ml.contains("insufficient") ? "insufficient material"
                        : ml.contains("50") || ml.contains("fifty") ? "50-move rule"
                        : ml.contains("agree") || ml.contains("accepted") ? "by agreement"
                        : ml.contains("both kings") ? m
                        : "";
            }
            if (onlineMode) {
                // the chat's line about the result, with names: "test3 won by resignation"
                String how = r.title.equals("Checkmate") ? " by checkmate"
                        : r.title.equals("Resignation") ? " by resignation"
                        : r.title.equals("Time Out") ? " on time"
                        : r.title.equals("Opponent Left") ? " (opponent left)" : "";
                String line;
                if (r.whiteWon == null) {
                    line = r.detail == null || r.detail.isEmpty() ? "Draw" : "Draw · " + r.detail;
                } else {
                    boolean meWon = r.whiteWon == localIsWhite;
                    String who = meWon ? "You" : opponentChatName();
                    line = (meWon ? "You won" : who + " won") + how;
                }
                chatEvent(line);
            }
            r.canReview = canReviewGame();
            r.reviewLocked = !r.canReview && !reviewVariantAllowed()
                    && board != null && !board.getUciMoveHistoryFromStates().isEmpty();
            r.canNewGame = !onlineMode;
            r.newGameLabel = isBotGame ? "PLAY AGAIN" : "NEW GAME";
            r.canRematch = onlineMode && !spectateMode && (networkManager != null || opponentLeft);
            r.onRematch = this::requestOnlineRematch;
            r.rated = !spectateMode && onlineMode && !isBotGame && AccountSession.get() != null
                    && networkManager != null && networkManager.isRated();

            GameDialogs.Choice choice = GameDialogs.result(dialogAnchor(), r, w -> {
                openResultWindow = w;
                if (opponentLeft) w.setOpponentLeft();
                if (lastRatingUpdate != null) {
                    w.setRating(lastRatingUpdate.newRating(), lastRatingUpdate.ratingDelta());
                } else if (lastRatingFailed) {
                    w.ratingUnavailable();
                }
            });
            openResultWindow = null;
            switch (choice) {
                case REVIEW: reviewFinishedGame(); break;
                // after you resigned, the loading screen's bar fills at once
                case NEW_GAME: if (resignedHere) restartQuickly(); else restartWithCurtain(); break;
                case REMATCH: restartWithCurtain(); break;
                case MENU: exitToMenuWithCurtain(); break;
                default: break;
            }
        } finally {
            resultWindowOpen = false;
        }
    }

    void applyRoundedDialogShape(JDialog dialog, int arc) {
        try {
            dialog.setShape(new RoundRectangle2D.Double(0, 0, dialog.getWidth(), dialog.getHeight(), arc, arc));
        } catch (UnsupportedOperationException ignored) {
            // Fall back to painted rounded panel on platforms without shaped-window support.
        }
    }

        void showMoveHistoryPanel() {
            if (centerColumnPanel == null || board == null) return;
            if (moveHistoryPanel == null) {
                moveHistoryPanel = new MoveHistoryPanel();
                moveHistoryPanel.setBoardReference(board);
                moveHistoryPanel.setGameController(((ChessGame) this));
                moveHistoryPanel.setReviewAction(this::onReviewButton);
            }
            if (themedGameHistoryPanel == null) {
                themedGameHistoryPanel = new AnalysisHistoryPanel(false);
                themedGameHistoryPanel.setThreeCheck(resolveVariantMode() == VariantMode.THREE_CHECK);
                if ("Fog of War".equalsIgnoreCase(gameVariant)) {
                    // the other side's moves stay hidden until the game is over
                    themedGameHistoryPanel.setFogged(node -> board != null && !isGameOver()
                            && node.isWhiteMove() != board.isFogViewerWhite());
                }
                setupOnlineChat();
                themedGameHistoryPanel.setOnSelect(node -> {
                    if (themedGameTree == null || board == null || node == null) return;
                    themedGameTree.goTo(node);
                    board.animateToState(themedGameTree.pathTo(node).size());
                });
                themedGameHistoryPanel.setOnStart(() -> { if (board != null) board.animateToState(0); });
                themedGameHistoryPanel.setOnBack(() -> { if (board != null) board.stepBackAnimated(); });
                // the arrow keys press the four buttons under the moves (not before a
                // two-player game starts: there they move around the time-control picker)
                themedGameHistoryPanel.enableArrowKeys(() -> !isTimeControlHotkeyScreenActive());
                themedGameHistoryPanel.setOnForward(() -> { if (board != null) board.stepForwardAnimated(); });
                themedGameHistoryPanel.setOnEnd(() -> {
                    if (board != null) board.animateToState(board.getLatestStateIndex());
                });
                themedGameHistoryPanel.setOnTakeBack(() -> {
                    if (board == null) return;
                    if (isBotGame) { botTakeback(); return; }
                    // Settings > Computer opponent > Allow takebacks
                    if (isBotGame && !AppSettings.allowBotTakebacks()) {
                        showGamePopup("Takebacks are off", "Turn on \"Allow takebacks\" in Settings to undo moves against a bot.");
                        return;
                    }
                    board.takebackMove();
                });
                themedGameHistoryPanel.setOnReset(this::confirmResetBoard);
                themedGameHistoryPanel.setOnReview(this::onReviewButton);
                themedGameHistoryPanel.setReviewLocked(!reviewVariantAllowed());
                themedGameHistoryPanel.setOnCopy(() -> {
                    if (moveHistoryPanel == null || moveHistoryPanel.getMoveCount() == 0) return;
                    try {
                        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(
                                new java.awt.datatransfer.StringSelection(moveHistoryPanel.getPGN()), null);
                    } catch (Exception ignored) { }
                });
                themedGameHistoryPanel.setOnExplorerMove(this::playGameExplorerMove);
            }
            // bot vs bot has no time to pick, so its time panel goes even before Start
            if ((gameStarted || isBotGame) && timeControlPanel != null && timeControlPanel.getParent() == centerColumnPanel) {
                collapseTimeControlPanel();     // folds away smoothly, then removes itself
            }
            if (centerSpellFiller != null && centerSpellFiller.getParent() == centerColumnPanel) {
                centerColumnPanel.remove(centerSpellFiller);
            }
            if (themedGameHistoryPanel.getParent() != centerColumnPanel) {
            GridBagConstraints gbc = new GridBagConstraints();
            gbc.gridx = 0;
            gbc.gridy = 1;     // row 0 is the time control (or nothing, which takes no space)
            gbc.anchor = GridBagConstraints.NORTH;
            gbc.fill = GridBagConstraints.BOTH;
            gbc.weightx = 1.0;
            gbc.weighty = 1.0;
            gbc.insets = new Insets(0, 0, 0, 0);
            centerColumnPanel.add(themedGameHistoryPanel, gbc);
            }
            centerColumnPanel.revalidate();
            centerColumnPanel.repaint();
            refreshOpeningTitle();
            syncThemedGameHistory();
        }

        void showGameActionsMenu() {
            // a dark menu in the screen's own style: Offer Draw / Resign / Exit to Menu
            JPopupMenu menu = new JPopupMenu();
            menu.setBorder(BorderFactory.createLineBorder(AnalysisTheme.CARD_BORDER, 1));
            menu.setBackground(AnalysisTheme.CARD);
            Object[][] items = {
                    {"Offer Draw", (Runnable) this::onOfferDraw, AnalysisTheme.TEXT_DARK},
                    {"Resign", (Runnable) this::onLocalResignRequest, new Color(240, 112, 92)},
                    {"Exit to Menu", (Runnable) () -> {
                        if (showGameConfirm("Exit Game", "Exit to main menu?", "Yes", "No")) exitToMenuQuickly();
                    }, AnalysisTheme.TEXT_DARK},
            };
            // greyed out once the game is over in any way (mate, draw, time, resignation...)
            boolean canAct = gameStarted && !isGameOver();
            for (Object[] it : items) {
                String label = (String) it[0];
                Runnable action = (Runnable) it[1];
                Color ink = (Color) it[2];
                boolean enabled = canAct || "Exit to Menu".equals(label);
                JComponent row = new JComponent() {
                    boolean hover;
                    {
                        setPreferredSize(new Dimension(AnalysisTheme.k(240), AnalysisTheme.k(50)));
                        setCursor(Cursor.getPredefinedCursor(enabled ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
                        addMouseListener(new java.awt.event.MouseAdapter() {
                            @Override public void mouseEntered(java.awt.event.MouseEvent e) { hover = true; repaint(); }
                            @Override public void mouseExited(java.awt.event.MouseEvent e) { hover = false; repaint(); }
                            @Override public void mouseReleased(java.awt.event.MouseEvent e) {
                                if (!enabled) return;
                                SoundManager.playExtraSound("tap.wav");
                                menu.setVisible(false);
                                action.run();
                            }
                        });
                    }
                    @Override protected void paintComponent(Graphics g) {
                        Graphics2D g2 = AnalysisTheme.smooth(g);
                        g2.setColor(hover && enabled ? AnalysisTheme.HOVER_BG : AnalysisTheme.CARD);
                        g2.fillRect(0, 0, getWidth(), getHeight());
                        g2.setFont(AnalysisTheme.display(AnalysisTheme.k(21f)));
                        g2.setColor(enabled ? ink : AnalysisTheme.TEXT_FAINT);
                        FontMetrics fm = g2.getFontMetrics();
                        g2.drawString(label, AnalysisTheme.k(18), getHeight() / 2 + (fm.getAscent() - fm.getDescent()) / 2);
                        g2.dispose();
                    }
                };
                menu.add(row);
            }
            if (gameSidebarPanel != null) {
                menu.show(gameSidebarPanel, Math.max(0, gameSidebarPanel.getWidth() - AnalysisTheme.k(250)), AnalysisTheme.k(84));
            }
        }

        /** True once this game has ended in any way (mate, draw, flag, resignation, disconnect). */
        public boolean isGameOver() {
            return gameOver || gameFinished;
        }

        void setGameOverState() {
            gameOver = true;
            TurnReminder.dispose();
            if (board != null) board.clearHintMove();
            if (networkManager != null) networkManager.setResumeEnabled(false);
            hideReconnectBanner();
            stopTimer();
        }

        void clearGameOverState() {
            gameOver = false;
            lowTimeAlertedWhite = false;
            lowTimeAlertedBlack = false;
            if (onlineMode && networkManager != null) networkManager.setResumeEnabled(true);
            ratingResultRecorded = false;
            achievementsReported = false;
            gameFinished = false;
            reviewRequested = false;
            lastRatingUpdate = null;
            lastRatingFailed = false;
            updateReviewButton();
        }
        

        public void onLocalResignRequest() {
            // Settings > Online play > Confirm before resigning (online games only skip it)
            boolean confirm = (onlineMode && !AppSettings.confirmResign())
                    || showGameConfirm("Resign", "Are you sure you want to resign?", "Resign", "Cancel");
            if (confirm) {
                onLocalResign();
            }
        }

        // Called when local player resigns via UI
        public void onLocalResign() {
            resignedHere = true;
            setGameOverState();
            botMoveInProgress = false;
            if (networkManager != null) {
                networkManager.sendResign();
            }
            String winner = localIsWhite ? "Black" : "White";
            recordTerminalResult("Resign", "You resigned. " + winner + " wins.");
            // Keep the connection alive for the rematch negotiation. It closes
            // when a player leaves the game screen.
            showGamePopup("Resign", "You resigned. " + winner + " wins.");
        }

    /** The picture shown for one side in the result window -- the same one its player card shows. */
    java.awt.image.BufferedImage resultAvatar(boolean white) {
        try {
            if (spectateMode) {
                ChessBot bot = white
                        ? (spectateWhiteBot != null ? spectateWhiteBot : selectedBot)
                        : (spectateBlackBot != null ? spectateBlackBot : selectedBot);
                return botPortrait(bot);
            }
            if (isBotGame) return white == playerIsWhite ? humanPicture(white) : botPortrait(selectedBot);
            if (onlineMode) return white == localIsWhite ? AccountPopup.currentAvatar() : opponentPicture();
            return offlinePlayersEditable() ? LocalPlayers.avatar(white) : null;
        } catch (RuntimeException e) {
            return null;                // no picture: the initial is drawn instead
        }
    }

    void showExitConfirmationDialog() {
        resignOnlineGameBeforeLeaving();
        cleanupEmbeddedGame();
        if (appHost != null) {
            appHost.returnToMenuFromEmbeddedScreen();
        } else {
            dispose();
            System.exit(0);
        }
    }

    // â”€â”€ Reset the board to starting position and restart the game â”€â”€â”€â”€â”€â”€â”€â”€â”€
    /** Reset asks first when there's a game going -- it throws the whole game away. */
    void confirmResetBoard() {
        boolean inProgress = board != null && !board.getUciMoveHistoryFromStates().isEmpty() && !gameFinished;
        if (inProgress && !showGameConfirm("Reset Board",
                "This ends the current game and sets up a new one.", "Reset", "Cancel")) {
            return;
        }
        // a game was played on this board: the new one starts behind the loading screen
        boolean played = board != null && !board.getUciMoveHistoryFromStates().isEmpty();
        if (played) restartQuickly();
        else resetBoard();
    }
}
