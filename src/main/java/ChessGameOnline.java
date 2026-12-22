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
import com.scaccomatto.logic.UCIConverter;

/**
 * Playing online on the game screen: sending and receiving moves, syncing, chat, the
 * opponent leaving or coming back.
 */
abstract class ChessGameOnline extends ChessGameSpells {

    /** Ends an active online game as a resignation before leaving its screen. */
    void resignOnlineGameBeforeLeaving() {
        if (!onlineMode || gameOver || !gameStarted) return;
        setGameOverState();
        if (networkManager != null) networkManager.sendResign();
        String winner = localIsWhite ? "Black" : "White";
        recordTerminalResult("Resign", "You resigned. " + winner + " wins.");
    }

    /**
     * A rated game is under way (called on every move, ours and theirs): from the first one,
     * quitting counts as a loss -- see RatedGuard.
     */
    void noteRatedGame() {
        if (ratedCode != null || !onlineMode || spectateMode || gameOver || networkManager == null) return;
        if (!networkManager.isRated()) return;
        captureOpponentInfo();
        ratedCode = RatedGuard.started(networkManager, knownOpponentRating);
    }

    /**
     * The two players have different versions of the game: it can't be played (the two
     * might not understand each other). Ends here, unrated, and says who needs to update.
     */
    void onVersionMismatch(String theirs) {
        if (gameOver || spectateMode) return;
        setGameOverState();
        if (board != null) board.setInputEnabled(false);
        if (ratedCode != null) RatedGuard.settled(ratedCode);      // doesn't count for anyone
        ratedCode = null;
        NetworkManager n = networkManager;
        networkManager = null;
        if (n != null) n.close();
        boolean weAreOlder = AppVersion.isNewer(theirs);
        showGamePopup("Different versions", weAreOlder
                ? "Your opponent has Scaccomatto " + theirs + " and you have " + AppVersion.CURRENT
                        + ". Update to the new version to play them."
                : "Your opponent has an older version of Scaccomatto (" + theirs + "). They need to update "
                        + "before you can play each other.");
        returnToMenuWithCurtain();
    }

    void captureOpponentInfo() {
        if (networkManager == null) return;
        if (networkManager.getOpponentRating() != null) knownOpponentRating = networkManager.getOpponentRating();
        if (networkManager.getOpponentName() != null) knownOpponentName = networkManager.getOpponentName();
    }

    String opponentNameOr(String fallback) {
        captureOpponentInfo();
        if (AppSettings.focusMode()) return "Anonymous";      // Settings > Online play > Focus mode
        return knownOpponentName != null ? knownOpponentName : fallback;
    }

    Double opponentRatingForResult() {
        captureOpponentInfo();
        return knownOpponentRating;
    }

    void onOpponentLeftAfterGame() {
        if (opponentLeft) return;
        opponentLeft = true;
        String who = opponentChatName();
        rematchRequested = false;
        if (rematchPopup != null) {
            rematchPopup.dispose();
            rematchPopup = null;
        }
        if (networkManager != null) {
            networkManager.close();
            networkManager = null;
        }
        chatEvent(who + " left the game");
        if (opponentProfileWatch != null) opponentProfileWatch.stop();
        opponentProfileWatch = null;
        if (openResultWindow != null) openResultWindow.setOpponentLeft();
        updateReviewButton();                       // the Rematch button under the moves greys out
    }

    /** Greys / ungreys the buttons under the moves (Game Review, Rematch). */
    abstract void updateReviewButton();

    /**
     * A moderator renamed the opponent or took their picture mid-game: their new name and
     * picture (or letter) show straight away.
     */
    void watchOpponentProfile(String uid) {
        if (opponentProfileWatch != null) opponentProfileWatch.stop();
        boolean[] first = {true};
        opponentProfileWatch = FirebaseLink.listen("players/" + uid + "/pv", (path, data) -> {
            if (first[0]) { first[0] = false; return; }           // (what it is now: nothing changed)
            SwingUtilities.invokeLater(() -> opponentProfileChanged(uid));
        }, null);
    }

    private void opponentProfileChanged(String uid) {
        if (!onlineMode || !uid.equals(opponentPictureUid)) {
            if (opponentProfileWatch != null) opponentProfileWatch.stop();
            opponentProfileWatch = null;
            return;
        }
        opponentPicture = null;                  // asked again (gone now, if it was removed)
        opponentPictureAsked = false;
        opponentPictureTries = 0;
        refreshPlayerRows();
        Thread t = new Thread(() -> {
            Object n;
            try { n = FirebaseLink.get("players/" + uid + "/name"); } catch (Exception e) { return; }
            if (!(n instanceof String)) return;
            SwingUtilities.invokeLater(() -> {
                if (!uid.equals(opponentPictureUid)) return;
                knownOpponentName = (String) n;
                setupPlayerLabels();
                if (chatPanel != null) chatPanel.setOpponentName(opponentChatName());
                refreshPlayerRows();
            });
        }, "opponent-profile");
        t.setDaemon(true);
        t.start();
    }

    void requestOnlineRematch() {
        if (!onlineMode || networkManager == null || rematchRequested) return;
        rematchRequested = true;
        if (openResultWindow != null) openResultWindow.setRematchWaiting(true);
        networkManager.sendRematchOffer();
        chatEvent("You asked for a rematch");
    }

    void onRemoteRematchOffered() {
        if (!onlineMode || networkManager == null || !gameFinished) return;
        chatEvent(opponentChatName() + " wants a rematch");
        // If both players asked at nearly the same time, count that as mutual consent.
        if (rematchRequested) {
            networkManager.sendRematchAccept();
            if (networkManager.isHost()) startOnlineRematch();
            return;
        }
        if (rematchPopup != null && rematchPopup.isDisplayable()) return;
        // Settings > Notifications > Online game invitations: off = quietly decline
        if (!AppSettings.gameInvitations()) {
            networkManager.sendRematchDecline();
            return;
        }
        rematchPopup = GameDialogs.rematchOfferPopup(dialogAnchor(), opponentNameOr("Your opponent"), safeOpponentPicture(), () -> {
            if (networkManager == null) return;
            rematchRequested = true;
            if (openResultWindow != null) openResultWindow.setRematchWaiting(true);
            networkManager.sendRematchAccept();
            if (networkManager.isHost()) startOnlineRematch();
        }, () -> {
            if (networkManager != null) networkManager.sendRematchDecline();
        });
    }

    void onRemoteRematchAccepted() {
        if (!rematchRequested || networkManager == null) return;
        if (networkManager.isHost()) startOnlineRematch();
    }

    void onRemoteRematchDeclined() {
        if (!rematchRequested) return;
        chatEvent(opponentChatName() + " declined the rematch");
        rematchRequested = false;
        if (openResultWindow != null) openResultWindow.setRematchWaiting(false);
        updateReviewButton();                       // Rematch can be asked again
    }

    void startOnlineRematch() {
        if (!onlineMode || networkManager == null || !gameFinished) return;
        networkManager.sendRematchStart();
        completeOnlineRematch();
    }

    void onRemoteRematchStarted() {
        if (!onlineMode || !gameFinished) return;
        completeOnlineRematch();
    }

    void completeOnlineRematch() {
        chatEvent("Rematch started");
        if (rematchPopup != null) {
            rematchPopup.dispose();
            rematchPopup = null;
        }
        if (openResultWindow != null) {
            openResultWindow.finishRematch();
        } else {
            restartWithCurtain();
        }
    }

        String opponentChatName() {
            if (AppSettings.focusMode()) return "Anonymous";
            String n = networkManager == null ? null : networkManager.getOpponentName();
            // a player who isn't signed in introduces themselves as "You"
            return n == null || n.isBlank() || n.trim().equalsIgnoreCase("You") ? "Opponent" : n.trim();
        }

        /** Online games get a Chat tab (unless Settings has chat off). */
        void setupOnlineChat() {
            if (!onlineMode || spectateMode || networkManager == null || themedGameHistoryPanel == null) return;
            ChatPanel.Mode mode = AppSettings.chatMode();
            NetworkManager net = networkManager;
            chatPanel = new ChatPanel(net.chatLog, false, mode);
            chatPanel.setOpponentName(opponentChatName());
            chatPanel.setSender(net::sendChat);
            chatPanel.setTypingSender(net::sendTyping);
            chatPanel.setFocusAfterEscape(board);
            chatPanel.setOnIncoming(e -> onChatIncoming(e.text));
            // Off: the chat is kept (so turning it back on mid-game brings it back) but has no tab
            if (mode != ChatPanel.Mode.OFF) themedGameHistoryPanel.setChat(chatPanel);
            if (net.chatLog.entries().isEmpty()) chatEvent("Game started · you play " + (localIsWhite ? "White" : "Black"));
        }

        /** Settings changed the chat mode: show / hide the tab and switch what can be sent. */
        void applyChatMode() {
            if (chatPanel == null || themedGameHistoryPanel == null) return;
            ChatPanel.Mode mode = AppSettings.chatMode();
            chatPanel.setMode(mode);
            themedGameHistoryPanel.setChat(mode == ChatPanel.Mode.OFF ? null : chatPanel);
        }

        void onRemoteChat(String text) {
            if (chatPanel == null) return;
            // muted from their player card, or someone you've blocked: their chat isn't shown
            if (networkManager != null && networkManager.isChatMuted()) return;
            chatPanel.setOpponentName(opponentChatName());
            chatPanel.receive(text);
        }

        /** A shown message arrived: a soft pop, and a bubble over the board if the chat isn't on screen. */
        void onChatIncoming(String text) {
            SoundManager.playExtraSound("chat.wav");
            if (themedGameHistoryPanel != null && themedGameHistoryPanel.isChatShown()) return;
            if (board == null || !board.isShowing()) return;
            JRootPane root = SwingUtilities.getRootPane(board);
            if (root == null) return;
            JLayeredPane layer = root.getLayeredPane();
            Rectangle area = SwingUtilities.convertRectangle(board.getParent(), board.getBounds(), layer);
            chatToast.putClientProperty(AnalysisTheme.ACCENT_KEY, AnalysisTheme.accentOf(timeUiTheme.accent));
            chatToast.show(layer, area, opponentChatName(), text, () -> {
                if (showingSidebarSettings) showSidebarSettings(false);
                if (themedGameHistoryPanel != null) themedGameHistoryPanel.showChatTab();
            });
        }

        /** A game event in the chat ("Draw offered"). */
        void chatEvent(String text) {
            if (chatPanel != null) chatPanel.event(text);
        }

        // ── punishments given during the game show in the chat, on both sides ──
        private final java.util.Set<String> sanctionsAnnounced = new java.util.HashSet<>();
        private final long sanctionsSince = System.currentTimeMillis() - 5000;
        final Runnable sanctionWatcher = this::announceNewSanctions;

        /** A punishment of ours arrived during this game: "You've been muted for 1 hour" here, and the same to them. */
        void announceNewSanctions() {
            if (!onlineMode || spectateMode) return;
            for (Sanctions.Sanction s : Sanctions.myHistory()) {
                if (s.start < sanctionsSince || !sanctionsAnnounced.add(s.id)) continue;
                long dur = s.kind == Offense.Kind.WARNING ? 0 : s.until >= Sanctions.PERMANENT ? -1 : s.until - s.start;
                String line = Sanctions.chatLine(s.kind, dur < 0 ? Sanctions.PERMANENT : dur);
                if (line == null) continue;
                chatEvent("You " + line.replaceFirst("^has been", "have been"));
                if (networkManager != null) networkManager.sendSanctionNotice(s.kind.name(), dur);
            }
        }

        /** The other player was punished during the game: "Jessicahh has been muted for 1 hour". */
        void onOpponentSanction(String kind, long durationMs) {
            Offense.Kind k;
            try { k = Offense.Kind.valueOf(kind); } catch (Exception e) { return; }
            String line = Sanctions.chatLine(k, durationMs < 0 ? Sanctions.PERMANENT : durationMs);
            if (line != null) chatEvent(opponentNameOr("Your opponent") + " " + line);
        }
        
        
        
        
        
        
        
        

        public boolean isOnlineMode() {
            return onlineMode;
        }


        // Called by NetworkManager listener when remote move arrives
        public void onRemoteMove(int fr, int fc, int tr, int tc, String promotion) {
            noteRatedGame();
            if (board != null) {
                applyingRemoteNetworkEvent = true;
                try {
                    board.applyRemoteMove(fr, fc, tr, tc, promotion == null ? "" : promotion);
                } finally {
                    applyingRemoteNetworkEvent = false;
                }
            }
            // a long game: a nudge if you're not looking (Settings > Notifications > Turn reminders)
            if (onlineMode && !gameOver && !spectateMode) {
                // the game shows inside the main window when it has one; else in its own
                JFrame w = appHost != null && appHost.isShowing() ? appHost : this;
                TurnReminder.yourMove(w, onlineInitialSeconds, opponentNameOr("your opponent"));
            }
        }

        public void onRemoteGameResult(String title, String message) {
            if (gameOver) return;
            // the other side's clock ran out there: ours may still be a second behind
            String m = message == null ? "" : message.toLowerCase();
            if (m.contains("time's up") || m.contains("timeout") || m.contains("time out")) {
                if (m.contains("black wins")) showFlaggedClock(true);
                else if (m.contains("white wins")) showFlaggedClock(false);
            }
            applyingRemoteNetworkEvent = true;
            try {
                showInGameInfoPopup(title, message);
            } finally {
                applyingRemoteNetworkEvent = false;
            }
        }

        int reconnectWaitSeconds() {
            if (onlineInitialSeconds <= 0) return 60;
            return Math.max(10, Math.round(onlineInitialSeconds * 0.10f));
        }

        void reconnectTimedOut() {
            hideReconnectBanner();
            if (!onlineMode || gameOver) return;
            NetworkManager net = networkManager;
            if (net != null) net.stopReconnecting();
            handleNetworkDisconnect("Opponent disconnected.");      // the one still here wins
        }

        /**
         * After a reconnect: the other side's moves and clocks. If they have a move we
         * never received (sent just as the link dropped), it's played here now; their
         * own clock is taken from them (they're the one who knows how long they used).
         */
        void onRemoteSync(String theirMoves, int theirWhite, int theirBlack) {
            if (!onlineMode || gameOver || board == null) return;
            String[] mine = uciMoves.toString().trim().isEmpty() ? new String[0] : uciMoves.toString().trim().split("\\s+");
            String[] theirs = theirMoves == null || theirMoves.trim().isEmpty() ? new String[0] : theirMoves.trim().split("\\s+");
            int common = Math.min(mine.length, theirs.length);
            for (int i = 0; i < common; i++) {
                if (!mine[i].equals(theirs[i])) {
                    handleNetworkDisconnect("The two games got out of step after reconnecting.");
                    return;
                }
            }
            for (int i = mine.length; i < theirs.length; i++) {
                int[] m = UCIConverter.toMove(theirs[i]);
                if (m == null) continue;
                String promo = theirs[i].length() == 5 ? theirs[i].substring(4).toUpperCase() : "";
                onRemoteMove(m[0], m[1], m[2], m[3], promo);
            }
            if (localIsWhite) {
                blackMs = theirBlack * 1000L;
                getBlackClockLabel().setText(formatClock(blackMs));
            } else {
                whiteMs = theirWhite * 1000L;
                getWhiteClockLabel().setText(formatClock(whiteMs));
            }
        }

        void showReconnectBanner() {
            if (reconnectBanner != null) return;
            JRootPane root = board != null ? SwingUtilities.getRootPane(board) : null;
            JLayeredPane layers = root != null ? root.getLayeredPane() : getLayeredPane();
            reconnectBanner = new ReconnectBanner();
            reconnectBanner.setSecondsLeft(reconnectWaitSeconds());
            Dimension d = reconnectBanner.getPreferredSize();
            Rectangle area = board != null && board.isShowing()
                    ? SwingUtilities.convertRectangle(board.getParent(), board.getBounds(), layers)
                    : new Rectangle(0, 0, layers.getWidth(), layers.getHeight());
            reconnectBanner.setBounds(area.x + (area.width - d.width) / 2, area.y + (area.height - d.height) / 2,
                    d.width, d.height);
            layers.add(reconnectBanner, JLayeredPane.POPUP_LAYER);
            layers.repaint();
        }

        void hideReconnectBanner() {
            if (reconnectTicker != null) reconnectTicker.stop();
            if (reconnectBanner == null) return;
            Container p = reconnectBanner.getParent();
            if (p != null) {
                p.remove(reconnectBanner);
                p.repaint();
            }
            reconnectBanner = null;
        }

        void handleNetworkDisconnect(String message) {
            if (!onlineMode) return;
            // the game was already over: they just left the board (or lost the connection),
            // so there's nobody to rematch any more
            if (gameOver || gameFinished) {
                onOpponentLeftAfterGame();
                return;
            }
            setGameOverState();
            botMoveInProgress = false;
            if (board != null) board.setInputEnabled(false);
            if (networkManager != null) {
                networkManager.close();
                networkManager = null;
            }
            String detail = (message == null || message.isBlank())
                    ? "Opponent disconnected."
                    : message;
            boolean opponentDisconnected = detail.toLowerCase().contains("opponent disconnected")
                    || detail.toLowerCase().contains("forfeit")
                    || detail.toLowerCase().contains("disconnected.");
            if (opponentDisconnected) {
                recordTerminalResult("Resign", "Opponent disconnected. You win by forfeit.");
                showGamePopup("Your opponent disconnected. You win by forfeit", "Your opponent has disconnected from the game. You win by forfeit.");
                returnToMenuWithCurtain();
                return;
            }
            boolean returnToMenu = showGameConfirm(
                    "Connection Lost",
                    detail + "\n\nReturn to the multiplayer menu?",
                    "Return",
                    "Stay");
            if (returnToMenu) {
                returnToMenuWithCurtain();
            }
        }

        // Network callbacks
        public void onRemoteResign() {
            setGameOverState();
            recordTerminalResult("Resign", "Opponent resigned. You win!");
            showGamePopup("Resign", "Opponent resigned. You win!");
        }

        public void onRemoteOfferDraw() {
            chatEvent(opponentChatName() + " offered a draw");
            boolean accept = showGameConfirm("Draw Offer", "Opponent offers a draw. Accept?", "Accept", "Decline");
            if (accept) {
                if (networkManager != null) networkManager.sendDrawResponse(true);
                setGameOverState();
                recordTerminalResult("Draw", "Draw agreed.");
                showGamePopup("Draw", "Draw agreed.");
            } else {
                if (networkManager != null) networkManager.sendDrawResponse(false);
                chatEvent("You declined the draw");
            }
        }

        public void onRemoteDrawAccepted() {
            setGameOverState();
            recordTerminalResult("Draw", "Opponent accepted the draw.");
            showGamePopup("Draw", "Opponent accepted the draw.");
        }

        public void onRemoteDrawDeclined() {
            chatEvent(opponentChatName() + " declined the draw");
            GameToast.show(dialogAnchor(), GameToast.Icon.DECLINED, "DRAW DECLINED",
                    ("Opponent".equals(opponentChatName()) ? "Your opponent" : opponentChatName()) + " wants to keep playing", new Color(214, 84, 96));
        }

    /** What the opponent's player card shows (and reports send). */
    PlayerCard.Info opponentCardInfo() {
        captureOpponentInfo();
        PlayerCard.Info i = new PlayerCard.Info();
        NetworkManager net = networkManager;
        i.net = net;
        i.playerId = net == null ? null : net.opponentPlayerId();
        i.accountId = net == null ? null : net.opponentUid();
        i.name = knownOpponentName != null ? knownOpponentName : "Opponent";
        i.rating = knownOpponentRating;
        if (AppSettings.focusMode()) {                // focus mode: nothing about who they are
            i.name = "Anonymous";
            i.rating = null;
            i.anonymous = true;
        }
        i.picture = this::opponentPicture;
        i.connected = () -> net != null && net.isConnectedNow();
        i.gameOver = () -> gameOver;
        i.gameCode = net == null ? null : net.onlineCode();
        i.variant = gameVariant;
        i.moves = () -> board == null ? java.util.List.of() : board.getUciMoveHistoryFromStates();
        i.chat = () -> net == null ? java.util.List.of() : net.chatLog.entries();
        i.leaveGame = this::exitToMenu;
        return i;
    }

    /**
     * An online opponent's account picture: fetched in the background, null until then (or
     * if they have none). If asking fails (slow or dropped connection) it keeps trying,
     * a little less often each time, instead of giving up after a few seconds.
     */
    /** The opponent's picture, or null (the initial is drawn instead). */
    java.awt.image.BufferedImage safeOpponentPicture() {
        try {
            return opponentPicture();
        } catch (RuntimeException e) {
            return null;
        }
    }

    java.awt.image.BufferedImage opponentPicture() {
        if (AppSettings.focusMode() && !spectateMode) return null;   // focus mode: just the "A" of Anonymous
        String current = networkManager == null ? null : networkManager.opponentUid();
        // the same account on both sides (testing with two copies open): it's my own picture
        try {
            if (current != null && FirebaseLink.signedInToAccount() && current.equals(FirebaseLink.uid())) {
                java.awt.image.BufferedImage mine = AccountPopup.currentAvatar();
                if (mine != null) return mine;
            }
        } catch (Exception ignored) { }
        if (current != null && !current.equals(opponentPictureUid)) {
            // someone else (or the first time): forget the old picture and ask afresh
            opponentPictureUid = current;
            opponentPicture = null;
            opponentPictureAsked = false;
            opponentPictureTries = 0;
            watchOpponentProfile(current);
        }
        if (!opponentPictureAsked && current != null) {
            opponentPictureAsked = true;
            final String uid = current;
            opponentPictureTries++;
            Thread t = new Thread(() -> {
                byte[] bytes;
                try {
                    bytes = AccountApiClient.avatarOrThrow(uid);
                } catch (Exception failed) {
                    System.err.println("Opponent picture: try " + opponentPictureTries + " failed: " + failed);
                    if (opponentPictureTries < 12) {
                        int wait = Math.min(15000, 2000 * opponentPictureTries);
                        SwingUtilities.invokeLater(() -> {
                            Timer again = new Timer(wait, e -> {
                                if (uid.equals(opponentPictureUid)) { opponentPictureAsked = false; refreshPlayerRows(); }
                            });
                            again.setRepeats(false);
                            again.start();
                        });
                    }
                    return;
                }
                if (bytes == null || !uid.equals(opponentPictureUid)) return;    // no picture (their letter shows)
                try {
                    opponentPicture = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(bytes));
                } catch (Exception bad) {
                    System.err.println("Opponent picture: couldn't read it: " + bad);
                }
                SwingUtilities.invokeLater(() -> {
                    if (topPanel != null) topPanel.repaint();
                    if (bottomPanel != null) bottomPanel.repaint();
                });
            }, "opponent-picture");
            t.setDaemon(true);
            t.start();
        }
        return opponentPicture;
    }
}
