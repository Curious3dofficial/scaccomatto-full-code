import javax.swing.*;
import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.ConvolveOp;
import java.awt.image.Kernel;
import java.awt.image.RescaleOp;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.scaccomatto.core.AtomicRules;
import com.scaccomatto.core.ClassicRules;
import com.scaccomatto.core.CoreMove;
import com.scaccomatto.core.CorePiece;
import com.scaccomatto.core.DuckRules;
import com.scaccomatto.core.FogOfWarRules;
import com.scaccomatto.core.GameEvent;
import com.scaccomatto.core.GameEvents;
import com.scaccomatto.core.KingOfTheHillRules;
import com.scaccomatto.core.PieceType;
import com.scaccomatto.core.Position;
import com.scaccomatto.core.ThreeCheckRules;
import com.scaccomatto.logic.Chess960;
import com.scaccomatto.logic.Review;

/**
 * The game board on screen. This file has the game's flow -- playing moves (by hand, by a
 * bot, from the other player online), the duck, spells, takebacks, the end of a game -- and
 * what other screens call. The rest is in the classes it builds on:
 * BoardState (fields) <- BoardRules <- BoardEffects <- BoardPainter <- BoardInput <- Board.
 */
public class Board extends BoardInput {

    /**
     * The position on the board right now: while stepping back through the moves, the
     * position being shown, not the game's latest one.
     */
    public Piece[][] shownPosition() {
        if (currentStateIndex >= 0 && currentStateIndex < boardStates.size()) return boardStates.get(currentStateIndex);
        return board;
    }

    /** The position the game started from. */
    public Piece[][] startPosition() {
        return boardStates.isEmpty() ? board : boardStates.get(0);
    }

    /** The arrows and marked squares drawn right now, as an opaque snapshot (analysis keeps one per move). */
    public Object getDrawings() {
        java.util.List<Object> out = new java.util.ArrayList<>();
        for (Arrow a : arrows) out.add(new int[]{0, a.fromRow, a.fromCol, a.toRow, a.toCol, a.green ? 1 : 0});
        for (MarkedSquare m : markedSquares) out.add(new int[]{1, m.row, m.col, 0, 0, m.green ? 1 : 0});
        return out;
    }

    /** Put back drawings from {@link #getDrawings()}; null clears them. */
    @SuppressWarnings("unchecked")
    public void setDrawings(Object snapshot) {
        arrows.clear();
        markedSquares.clear();
        drawingArrow = false;
        if (snapshot instanceof java.util.List) {
            for (Object o : (java.util.List<Object>) snapshot) {
                int[] d = (int[]) o;
                if (d[0] == 0) arrows.add(new Arrow(d[1], d[2], d[3], d[4], d[5] == 1));
                else { MarkedSquare m = new MarkedSquare(d[1], d[2]); m.green = d[5] == 1; markedSquares.add(m); }
            }
        }
        repaint();
    }

    public boolean hasDrawings() { return !arrows.isEmpty() || !markedSquares.isEmpty(); }
    
    public Piece[][] getBoardArray() {
        return board;
    }

    char promotionSuffix(Piece p) {
        if (p instanceof Queen) return 'q';
        if (p instanceof Rook) return 'r';
        if (p instanceof Bishop) return 'b';
        if (p instanceof Knight) return 'n';
        return 0;
    }

    void saveBoardState() {
        // Deep copy the current board state
        Piece[][] stateCopy = new Piece[8][8];
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                stateCopy[r][c] = board[r][c]; // Note: This is a shallow copy
                // For full functionality, you'd need deep copy of pieces
            }
        }
        boardStates.add(stateCopy);
        stateMoves.add(pendingMove);
        pendingMove = null;
        threeCheckStates.add(new int[] { whiteChecksDelivered, blackChecksDelivered });
        moveHistoryFEN.add(generateFEN());
        currentStateIndex = boardStates.size() - 1;
        // New saved state means we're at latest position
        viewingPast = false;
        if (gameController != null) gameController.onGameBoardStateSaved();
        }
            public void setPositionAtMove(int moveIndex) {
        if (moveIndex < 0 || moveIndex >= boardStates.size()) 
            return;
        clearPremoves();
        
        currentStateIndex = moveIndex;
        restoreTurnStateAt(moveIndex);
        if (gameController != null) gameController.refreshCapturedMaterialUI();   // what's taken by this move
        
        // the highlight shows the move that led to the position on screen
        highlightMoveInto(moveIndex);
        
        // Restore the board state at the given move index
        Piece[][] stateToRestore = boardStates.get(moveIndex);
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                board[r][c] = stateToRestore[r][c];
            }
        }
        if (moveIndex < threeCheckStates.size()) {
            int[] counts = threeCheckStates.get(moveIndex);
            whiteChecksDelivered = counts[0];
            blackChecksDelivered = counts[1];
        } else {
            whiteChecksDelivered = 0;
            blackChecksDelivered = 0;
        }
        
        // Update turn based on move index (even = white's turn, odd = black's turn)
        whiteTurn = (moveIndex % 2 == 0);
        
        repaint();
    }

    public void setInputEnabled(boolean enabled) {
        setInputEnabled(enabled, true);
    }

    public void setInputEnabled(boolean enabled, boolean showDisabledOverlay) {
        this.inputEnabled = enabled;
        this.showInputDisabledOverlay = showDisabledOverlay;
        animateLockWash(!enabled && showDisabledOverlay ? 1f : 0f);
        if (!enabled) {
            premoveQueue.clear();
            selectedPiece = null;
            dragging = false;
            draggedPiece = null;
            duckDragging = false;
            duckSelected = false;
            duckPressedOnDuck = false;
            possibleMoves.clear();
        }
        updateThreeCheckRingTimer();
        repaint();
    }

    /** The board's events: listen here to hear about moves, checks, explosions, mates... */
    public GameEvents events() {
        return events;
    }

    public Board(ChessGame controller) {
        this.gameController = controller;
        setPreferredSize(new Dimension(BOARD_SIZE, BOARD_SIZE));
        setMinimumSize(new Dimension(BOARD_SIZE, BOARD_SIZE));
        setMaximumSize(new Dimension(BOARD_SIZE, BOARD_SIZE));
        setOpaque(true);
        setBackground(new Color(48, 46, 43));
        setFocusable(true);
        setFocusTraversalKeysEnabled(false);
        addMouseListener(this);
        addMouseMotionListener(this);
        installLegalIndicatorTabNavigation();
        setupPieces();
        resetSpellState();
        resetThreeCheckState();
        resetDuckState();
        boardStates.clear();
        stateMoves.clear();
        pendingMove = null;
        threeCheckStates.clear();
        moveHistoryFEN.clear();
        positionCounts.clear();
        halfmoveClock = 0;
        fullmoveNumber = 1;
        loadReviewBadgeImages();
        saveBoardState();
        recordCurrentPosition();
        ensureGlobalFxRepaintTimerRunning();
    }

    public Color getLightSquareColor() { return lightSquare; }
    public Color getDarkSquareColor() { return darkSquare; }

    public void setDisplaySize(int boardPixels) {
        int size = Math.max(1, boardPixels);
        Dimension d = new Dimension(size, size);
        if (isPreferredSizeSet() && d.equals(getPreferredSize())) return;
        setPreferredSize(d);
        setMinimumSize(d);
        setMaximumSize(d);
        revalidate();
        repaint();
    }

    void refreshCheckStatusCached() {
        if (fogOfWarEnabled || isDuckChessMode()) return;
        long now = System.currentTimeMillis();
        if (now - lastCheckEvalMs < CHECK_EVAL_THROTTLE_MS) return;
        boolean whiteInCheck = kingInCheck(board, true);
        boolean blackInCheck = kingInCheck(board, false);
        boolean checkStarted = (!cachedWhiteInCheck && whiteInCheck)
                || (!cachedBlackInCheck && blackInCheck);
        cachedWhiteInCheck = whiteInCheck;
        cachedBlackInCheck = blackInCheck;
        if (checkStarted) ensureSquareColorTransitionTimer();
        lastCheckEvalMs = now;
    }

    boolean hasActiveSquareColorTransition() {
        long now = System.currentTimeMillis();
        for (int row = 0; row < 8; row++) {
            for (int col = 0; col < 8; col++) {
                Color start = squareColorStarts[row][col];
                Color target = squareColorTargets[row][col];
                if (start != null && target != null && !start.equals(target)
                        && now - squareColorStartedAt[row][col] < SQUARE_COLOR_TRANSITION_MS) {
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public void addNotify() {
        super.addNotify();
        ensureGlobalFxRepaintTimerRunning();
    }

    boolean isDirectDestructiveSpell(String spellId) {
        return SpellManager.FIREBALL.equals(spellId)
                || SpellManager.FREEZE.equals(spellId);
    }

    boolean isTabSelectedSpellTargetSquare(int row, int col) {
        return tabSelectedSpellTargetRow == row && tabSelectedSpellTargetCol == col;
    }

    void clearTabSelectedSpellTarget() {
        tabSelectedSpellTargetRow = -1;
        tabSelectedSpellTargetCol = -1;
    }

    int compareMovesForTabOrder(int[] a, int[] b) {
        int ar = boardFlipped ? (7 - a[2]) : a[2];
        int ac = boardFlipped ? (7 - a[3]) : a[3];
        int br = boardFlipped ? (7 - b[2]) : b[2];
        int bc = boardFlipped ? (7 - b[3]) : b[3];
        if (ar != br) return Integer.compare(ar, br);
        if (ac != bc) return Integer.compare(ac, bc);

        // If multiple pieces can move to the same square, prefer the visually-left source piece first.
        int aFromDisplayCol = boardFlipped ? (7 - a[1]) : a[1];
        int bFromDisplayCol = boardFlipped ? (7 - b[1]) : b[1];
        if (aFromDisplayCol != bFromDisplayCol) return Integer.compare(aFromDisplayCol, bFromDisplayCol);

        int aFromDisplayRow = boardFlipped ? (7 - a[0]) : a[0];
        int bFromDisplayRow = boardFlipped ? (7 - b[0]) : b[0];
        if (aFromDisplayRow != bFromDisplayRow) return Integer.compare(aFromDisplayRow, bFromDisplayRow);
        return 0;
    }

    boolean confirmTabFocusedPieceSelection() {
        if (selectedPiece != null) return false;
        if (tabFocusedPieceRow < 0 || tabFocusedPieceCol < 0) return false;
        if (!inputEnabled || animating || !isLocalPlayerTurn()) return false;
        Piece p = board[tabFocusedPieceRow][tabFocusedPieceCol];
        if (p == null || p.isWhite() != whiteTurn) return false;

        selectedPiece = p;
        selectedRow = tabFocusedPieceRow;
        selectedCol = tabFocusedPieceCol;
        draggedPiece = p;
        tabPieceSelectionConfirmed = true;
        possibleMoves.clear();
        for (int[] m : getActiveLegalMoves(whiteTurn)) {
            if (m[0] == selectedRow && m[1] == selectedCol) possibleMoves.add(m);
        }
        tabFocusedPieceRow = -1;
        tabFocusedPieceCol = -1;
        tabFocusedLegalMoveIndex = -1;
        return !possibleMoves.isEmpty();
    }

    void resetSpellState() {
        if (bomberCaptureTimer != null) {
            bomberCaptureTimer.stop();
            bomberCaptureTimer = null;
        }
        bomberCaptureFx = null;
        completingBomberCapture = false;
        cancelDeferredSpellVisualEffects();
        freezeBurstFx.clear();
        freezeVisualFx.clear();
        if (spellCastCardTimer != null) {
            spellCastCardTimer.stop();
            spellCastCardTimer = null;
        }
        spellCastCardFx = null;
        whiteState.copyFrom(new PlayerState());
        blackState.copyFrom(new PlayerState());
        clearUrielChooser();
        clearPendingSpellTargeting();
        clearPendingUrielPlacement();
        clearBomberState(false);
        clearEndermanState(false);
        endermanPhasePoofStartedAtMs = -1L;
        endermanPhasePoofPiece = null;
        endermanPhasePoofRow = -1;
        endermanPhasePoofCol = -1;
        endermanPhasePoofReversing = false;
        endermanOverlayFadeStartedAtMs = -1L;
        endermanOverlayFadePiece = null;
        endermanOverlayFadeRow = -1;
        endermanOverlayFadeCol = -1;
    }

    @Override
    public void removeNotify() {
        if (badgeOverlay != null && badgeOverlay.getParent() != null) {
            Container lp = badgeOverlay.getParent();
            lp.remove(badgeOverlay);
            lp.repaint();
        }
        if (ringOverlay != null && ringOverlay.getParent() != null) {
            Container lp = ringOverlay.getParent();
            lp.remove(ringOverlay);
            lp.repaint();
        }
        stopFogAnimation();
        if (squareColorTransitionTimer != null) {
            squareColorTransitionTimer.stop();
        }
        if (atomicExplosionTimer != null) {
            atomicExplosionTimer.stop();
        }
        if (globalFxRepaintTimer != null) {
            globalFxRepaintTimer.stop();
        }
        if (urielChooserTimer != null) {
            urielChooserTimer.stop();
            urielChooserTimer = null;
        }
        if (spellCastCardTimer != null) {
            spellCastCardTimer.stop();
            spellCastCardTimer = null;
        }
        spellCastCardFx = null;
        stopThreeCheckRingTimer();
        stopCheckFlashTimer();
        super.removeNotify();
    }
    
    // Settings methods
    public void setShowCoordinates(boolean show) {
        this.showCoordinates = show;
        repaint();
    }

    public void setBoardTheme(String theme) {
        lastMoveOverlay = themeHighlight(theme);
        Color[] to = themeSquares(theme);
        if (gameController != null) gameController.setUiTheme(theme);
        fadeSquaresTo(to[0], to[1]);
    }

    /** The squares blend smoothly into their new colours (straight away if the board isn't on screen). */
    void fadeSquaresTo(Color light, Color dark) {
        if (themeFade != null) themeFade.stop();
        themeFade = null;
        if (!isShowing() || (light.equals(lightSquare) && dark.equals(darkSquare))) {
            lightSquare = light;
            darkSquare = dark;
            repaint();
            return;
        }
        Color fromLight = lightSquare, fromDark = darkSquare;
        long start = System.nanoTime();
        javax.swing.Timer t = AnimationTiming.createUiTimer(null);
        t.addActionListener(e -> {
            float p = AnimationTiming.progress(start, THEME_FADE_MS);
            float k = (float) (0.5 - 0.5 * Math.cos(Math.PI * p));
            lightSquare = TimeControlPicker.mix(fromLight, light, k);
            darkSquare = TimeControlPicker.mix(fromDark, dark, k);
            repaint();
            if (p >= 1f) {
                t.stop();
                if (themeFade == t) themeFade = null;
            }
        });
        themeFade = t;
        t.start();
    }

    public void setAutoQueenEnabled(boolean enabled) {
        this.autoQueenEnabled = enabled;
    }

    public void setOpeningNamesEnabled(boolean enabled) {
        if (gameController != null) {
            gameController.setOpeningNamesEnabled(enabled);
        }
    }
    
    public void setPremovingEnabled(boolean enabled) {
        if (!enabled && isPremoveSelection()) dropSelection();
        this.premovingEnabled = enabled;
        if (!enabled) {
            clearPremove();
        }
    }

    public void setAutoFlipEnabled(boolean enabled) {
        this.autoFlipEnabled = enabled;
    }

    public void setFogOfWarEnabled(boolean enabled) {
        this.fogOfWarEnabled = enabled;
        updateFogTransitionTarget(getFogViewerIsWhite());
        repaint();
    }

    public boolean isFogOfWarEnabled() {
        return fogOfWarEnabled;
    }

    public void setVariantMode(VariantMode mode) {
        this.variantMode = (mode == null) ? VariantMode.NORMAL : mode;
        resetSpellState();
        resetThreeCheckState();
        resetDuckState();
        updateThreeCheckRingTimer();
        repaint();
    }
    public int getChess960Position() { return chess960Position; }

    /** Switch this board to Chess960 position {@code n} (0-959), or back to normal chess (-1). */
    public void setChess960Position(int n) {
        clearEndBadges();
        chess960Position = (n >= 0 && n < 960) ? n : -1;
        resetToStartPosition();
    }

    void resetDuckState() {
        duckPopStartMs = 0L;
        duckRow = -1;
        duckCol = -1;
        pendingDuckPlacement = false;
        pendingDuckPlacementSideWhite = false;
        duckSelected = false;
        duckDragging = false;
        duckDragX = -1;
        duckDragY = -1;
        duckPressedOnDuck = false;
        duckMoveAnimating = false;
        duckAnimFromRow = -1;
        duckAnimFromCol = -1;
        duckAnimToRow = -1;
        duckAnimToCol = -1;
        duckAnimStartMs = 0L;
    }

    void ensureDuckImageLoaded() {
        if (duckImage != null) return;
        try {
            // the see-through duck (the menu's duck.png has a white square behind it)
            java.net.URL url = getClass().getResource("/assets/pieces/duck.png");
            if (url == null) url = getClass().getResource("/assets/multiplayer/duck.png");
            if (url != null) {
                duckImage = ImageIO.read(url);
            }
        } catch (Exception ignored) {
        }
        if (duckImage != null) return;
        String[] paths = {
            "src/main/assets/pieces/duck.png",
            "src/assets/multiplayer/duck.png",
            "assets/multiplayer/duck.png"
        };
        for (String p : paths) {
            try {
                File f = new File(p);
                if (!f.exists()) continue;
                duckImage = ImageIO.read(f);
                if (duckImage != null) break;
            } catch (Exception ignored) {
            }
        }
    }

    /** The square round each king that its ring can reach (board coordinates). */
    java.util.List<Rectangle> ringAreasNow() {
        java.util.List<Rectangle> out = new java.util.ArrayList<>();
        if (!isThreeCheckMode()) return out;
        int reach = (int) Math.ceil(SQUARE_SIZE * THREE_CHECK_RING_MAX_RADIUS_SQ) + 16;
        for (boolean white : new boolean[]{true, false}) {
            int[] k = findKingPosition(white);
            if (k == null) continue;
            int dc = boardFlipped ? (7 - k[1]) : k[1];
            int dr = boardFlipped ? (7 - k[0]) : k[0];
            int cx = dc * SQUARE_SIZE + SQUARE_SIZE / 2, cy = dr * SQUARE_SIZE + SQUARE_SIZE / 2;
            out.add(new Rectangle(cx - reach, cy - reach, reach * 2, reach * 2));
        }
        return out;
    }

    void resetThreeCheckState() {
        whiteChecksDelivered = 0;
        blackChecksDelivered = 0;
        long now = System.currentTimeMillis();
        whiteKingRingPhaseStartMs = now;
        blackKingRingPhaseStartMs = now;
        whiteKingRingStage = 0;
        blackKingRingStage = 0;
        clearCheckFlashState();
        updateThreeCheckRingTimer();
    }

    /** Games where premoves exist at all: real games (bot, online or two players), plain-turn variants. */
    boolean premoveGameSupported() {
        return gameController != null && !analysisMode
                && !isSpellChessMode() && !isDuckChessMode();
    }

    /** Two players sharing this board: whoever is waiting may premove. */
    boolean isPassAndPlay() {
        return !onlineMode && !isBotGame;
    }

    /** The side that premoves: you (bot/online), or in a two-player game the side waiting for its turn. */
    boolean premoverWhite() {
        if (isBotGame) return playerIsWhite;
        if (onlineMode) return localIsWhite;
        return premoveQueue.isEmpty() ? !whiteTurn : premoveOwnerWhite;
    }

    /** Fog of War is on and the game is still going (the fog lifts when it ends). */
    boolean fogOfWarLive() {
        return fogOfWarEnabled && !premoveGameEnded();
    }

    boolean premoveGameEnded() {
        return premovesBlockedGameEnded || (gameController != null && gameController.isGameOver());
    }

    /**
     * The position as it will look once every queued premove is played -- what the
     * board shows, and what new premoves are made from. The board itself when none.
     */
    Piece[][] premoveView() {
        if (premoveQueue.isEmpty() || viewingPast) return board;
        Piece[][] v = copyOf(board);
        for (Premove pm : premoveQueue) {
            Piece p = v[pm.fr][pm.fc];
            if (p == null || !isPremoverPiece(p)) break;   // the chain is broken from here on
            if (p instanceof King && pm.fr == pm.tr && Math.abs(pm.tc - pm.fc) == 2) {
                int rookFrom = pm.tc > pm.fc ? 7 : 0, rookTo = pm.tc > pm.fc ? 5 : 3;
                Piece rook = v[pm.fr][rookFrom];
                if (rook instanceof Rook && rook.isWhite() == p.isWhite()) {
                    v[pm.fr][rookFrom] = null;
                    v[pm.fr][rookTo] = rook;
                }
            }
            v[pm.fr][pm.fc] = null;
            v[pm.tr][pm.tc] = pm.promoPiece != null ? pm.promoPiece : p;
        }
        return v;
    }

    /**
     * Where a piece may be premoved: everywhere it could go once the opponent has
     * moved, so other pieces never block (the opponent may move or trade them away),
     * pawns may always premove a capture, and a square holding your own piece is
     * allowed too (that's a recapture, if the opponent takes there first).
     */
    ArrayList<int[]> premoveTargets(Piece[][] v, int r, int c) {
        ArrayList<int[]> out = new ArrayList<>();
        Piece p = v[r][c];
        if (p == null) return out;
        boolean white = p.isWhite();
        if (p instanceof Pawn) {
            int dir = white ? -1 : 1;
            addPremoveTarget(out, r, c, r + dir, c);
            if (r == (white ? 6 : 1)) addPremoveTarget(out, r, c, r + 2 * dir, c);
            addPremoveTarget(out, r, c, r + dir, c - 1);
            addPremoveTarget(out, r, c, r + dir, c + 1);
        } else if (p instanceof Knight) {
            int[][] jumps = {{1, 2}, {2, 1}, {-1, 2}, {-2, 1}, {1, -2}, {2, -1}, {-1, -2}, {-2, -1}};
            for (int[] j : jumps) addPremoveTarget(out, r, c, r + j[0], c + j[1]);
        } else if (p instanceof King) {
            for (int dr = -1; dr <= 1; dr++)
                for (int dc = -1; dc <= 1; dc++)
                    if (dr != 0 || dc != 0) addPremoveTarget(out, r, c, r + dr, c + dc);
            int home = white ? 7 : 0;
            if (!isChess960() && r == home && c == 4 && !((King) p).hasMoved() && !isMovedByQueuedPremove(p)) {
                for (int side = 0; side < 2; side++) {
                    int rookCol = side == 0 ? 7 : 0;
                    Piece rook = v[home][rookCol];
                    if (rook instanceof Rook && rook.isWhite() == white && !((Rook) rook).hasMoved()
                            && !isMovedByQueuedPremove(rook)) {
                        addPremoveTarget(out, r, c, home, side == 0 ? 6 : 2);
                    }
                }
            }
        } else if (p instanceof Rook || p instanceof Bishop || p instanceof Queen) {
            boolean straight = !(p instanceof Bishop), diagonal = !(p instanceof Rook);
            int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
            for (int i = 0; i < dirs.length; i++) {
                if (i < 4 ? !straight : !diagonal) continue;
                for (int k = 1; k < 8; k++) {
                    int tr = r + dirs[i][0] * k, tc = c + dirs[i][1] * k;
                    if (!inBounds(tr, tc)) break;
                    addPremoveTarget(out, r, c, tr, tc);
                }
            }
        } else {
            out.addAll(getPseudoMovesForPieceOnBoard(r, c, v));
        }
        return out;
    }

    /** Keeps a piece you are holding/selected valid after the position changed under it. */
    void refreshSelectionAfterPositionChange() {
        if (selectedPiece == null) return;
        if (!inBounds(selectedRow, selectedCol)) { dropSelection(); repaint(); return; }
        if (isPremoveModeActive() && isPremoverPiece(selectedPiece)) {
            Piece[][] v = premoveView();
            if (v[selectedRow][selectedCol] == selectedPiece) {
                possibleMoves.clear();
                possibleMoves.addAll(premoveTargets(v, selectedRow, selectedCol));
            } else {
                dropSelection();
            }
        } else if (inputEnabled && isLocalPlayerTurn() && !premoveGameEnded()) {
            if (board[selectedRow][selectedCol] == selectedPiece && selectedPiece.isWhite() == whiteTurn) {
                possibleMoves.clear();
                for (int[] m : getActiveLegalMoves(whiteTurn))
                    if (m[0] == selectedRow && m[1] == selectedCol) possibleMoves.add(m);
            } else {
                dropSelection();
            }
        } else {
            dropSelection();
        }
        repaint();
    }

    /** Puts the live (latest) position back on the board straight away, no animation. */
    void snapToLatestPosition() {
        pendingHistoryTargetIndex = -1;
        int latest = getLatestStateIndex();
        if (latest < 0 || latest >= boardStates.size()) return;
        if (!viewingPast && currentStateIndex == latest) return;
        Piece[][] s = boardStates.get(latest);
        for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) board[r][c] = s[r][c];
        currentStateIndex = latest;
        restoreTurnStateAt(latest);
        if (latest < threeCheckStates.size()) {
            int[] counts = threeCheckStates.get(latest);
            whiteChecksDelivered = counts[0];
            blackChecksDelivered = counts[1];
        }
        viewingPast = false;
        if (gameController != null) gameController.onPositionChanged(latest);
        repaint();
    }

    /** Called after every committed move: ends premoves with the game, or plays the next one. */
    void afterMoveCommitted() {
        if (!premoveGameSupported()) return;
        boolean ended = !inputEnabled || premoveGameEnded()
                || getActiveLegalMoves(whiteTurn).isEmpty() || getAutomaticDrawReason() != null;
        if (ended) {
            premovesBlockedGameEnded = true;
            clearPremoves();
            if (selectedPiece != null) { dropSelection(); repaint(); }
            return;
        }
        schedulePremoveRun();      // plays a premove if it's now the premover's turn; else just tidies the selection
    }

    boolean isLocalPlayerTurn() {
        if (isBotGame) return whiteTurn == playerIsWhite;
        if (onlineMode) return whiteTurn == localIsWhite;
        return true;
    }

    boolean isLocalPlayerPiece(Piece p) {
        if (p == null) return false;
        if (isBotGame) return p.isWhite() == playerIsWhite;
        if (onlineMode) return p.isWhite() == localIsWhite;
        return p.isWhite() == whiteTurn;
    }


    /** Whose eyes the fog is seen through (the player, or in a two-player game the side to move). */
    public boolean isFogViewerWhite() { return getFogViewerIsWhite(); }

    boolean getFogViewerIsWhite() {
        if (isBotGame) return playerIsWhite;
        if (onlineMode) return localIsWhite;
        return whiteTurn;
    }

    boolean isSpellFogActiveForViewer(boolean viewerIsWhite) {
        if (!isSpellChessMode()) return false;
        return getPlayerState(viewerIsWhite).getFogTurnsRemaining() > 0;
    }

    void addVisionForPiece(boolean[][] visible, Piece p, int row, int col) {
        if (p instanceof Pawn) {
            int dir = p.isWhite() ? -1 : 1;
            int oneRow = row + dir;
            if (inBounds(oneRow, col) && board[oneRow][col] == null) {
                visible[oneRow][col] = true;
                int startRow = p.isWhite() ? 6 : 1;
                int twoRow = row + 2 * dir;
                if (row == startRow && inBounds(twoRow, col) && board[twoRow][col] == null) {
                    visible[twoRow][col] = true;
                }
            }
            if (inBounds(oneRow, col - 1)) visible[oneRow][col - 1] = true;
            if (inBounds(oneRow, col + 1)) visible[oneRow][col + 1] = true;
            return;
        }

        if (p instanceof Knight) {
            int[][] deltas = {
                {-2, -1}, {-2, 1}, {-1, -2}, {-1, 2},
                {1, -2}, {1, 2}, {2, -1}, {2, 1}
            };
            for (int[] d : deltas) {
                int nr = row + d[0], nc = col + d[1];
                if (inBounds(nr, nc)) visible[nr][nc] = true;
            }
            return;
        }

        if (p instanceof King) {
            for (int dr = -1; dr <= 1; dr++) {
                for (int dc = -1; dc <= 1; dc++) {
                    if (dr == 0 && dc == 0) continue;
                    int nr = row + dr, nc = col + dc;
                    if (inBounds(nr, nc)) visible[nr][nc] = true;
                }
            }
            return;
        }

        if (p instanceof Bishop || p instanceof Rook || p instanceof Queen) {
            if (p instanceof Bishop || p instanceof Queen) {
                addRayVision(visible, row, col, -1, -1);
                addRayVision(visible, row, col, -1, 1);
                addRayVision(visible, row, col, 1, -1);
                addRayVision(visible, row, col, 1, 1);
            }
            if (p instanceof Rook || p instanceof Queen) {
                addRayVision(visible, row, col, -1, 0);
                addRayVision(visible, row, col, 1, 0);
                addRayVision(visible, row, col, 0, -1);
                addRayVision(visible, row, col, 0, 1);
            }
        }
    }

    void addRayVision(boolean[][] visible, int row, int col, int dr, int dc) {
        int r = row + dr, c = col + dc;
        while (inBounds(r, c)) {
            visible[r][c] = true;
            if (board[r][c] != null) break;
            r += dr;
            c += dc;
        }
    }

    int[] findPiecePosition(Piece target) {
        if (target == null) return null;
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                if (board[r][c] == target) return new int[]{r, c};
            }
        }
        return null;
    }

    boolean isCaptureIndicatorMove(int[] move) {
        if (move == null || move.length < 4) return false;
        int fromRow = move[0], fromCol = move[1], toRow = move[2], toCol = move[3];
        if (!inBounds(toRow, toCol)) return false;
        if (board[toRow][toCol] != null) return true;
        if (fromRow < 0 || fromCol < 0 || fromRow > 7 || fromCol > 7) return false;
        Piece mover = board[fromRow][fromCol];
        if (!(mover instanceof Pawn)) return false;
        return fromCol != toCol;
    }

    boolean shouldShowFireCaptureIcon(boolean captureMove) {
        if (!captureMove) return false;
        if (isAtomicMode()) return true;
        if (isSpellChessMode()) {
            if (SpellManager.FIREBALL.equals(pendingSpellTargetingId)) return true;
            if (selectedPiece instanceof Rook
                    && selectedPiece.isWhite() == whiteTurn
                    && selectedPiece.getBombRookTurnsRemaining() > 0) return true;
        }
        return false;
    }

    boolean threeCheckKingHidden(Piece p) {
        return p != null && p == threeCheckFadeKing && threeCheckFadeStartMs == 0L;
    }

    void scheduleSpellChessSound(String fileName, int delayMs) {
        scheduleSpellChessSound(fileName, delayMs, 1.0f, 0);
    }

    void scheduleSpellChessSound(String fileName, int delayMs, float volume, int fadeInMs) {
        Timer timer = new Timer(Math.max(0, delayMs), e -> {
            scheduledSpellSoundTimers.remove((Timer) e.getSource());
            playSpellChessSoundAsync(fileName, volume, fadeInMs);
        });
        timer.setRepeats(false);
        scheduledSpellSoundTimers.add(timer);
        timer.start();
    }

    void playSpellChessSoundAsync(String fileName, float volume, int fadeInMs) {
        Thread t = new Thread(
            () -> SoundManager.playSpellChessSound(fileName, volume, fadeInMs),
            "spell-chess-sound-" + fileName
        );
        t.setDaemon(true);
        t.start();
    }

    void scheduleSpellChessCrashSound(int delayMs) {
        Timer timer = new Timer(Math.max(0, delayMs), e -> {
            scheduledSpellSoundTimers.remove((Timer) e.getSource());
            SoundManager.stopSound(spellChessCrashSoundHandle);
            Thread t = new Thread(
                () -> spellChessCrashSoundHandle = SoundManager.playSpellChessSound(
                    SPELL_CHESS_CRASH_SOUND,
                    SPELL_CHESS_CRASH_SOUND_VOLUME,
                    SPELL_CHESS_SOUND_FADE_IN_MS
                ),
                "spell-chess-sound-" + SPELL_CHESS_CRASH_SOUND
            );
            t.setDaemon(true);
            t.start();
        });
        timer.setRepeats(false);
        scheduledSpellSoundTimers.add(timer);
        timer.start();
    }

    void cancelScheduledSpellSounds() {
        for (Timer timer : new ArrayList<>(scheduledSpellSoundTimers)) {
            timer.stop();
        }
        scheduledSpellSoundTimers.clear();
        SoundManager.stopSound(spellChessCrashSoundHandle);
        spellChessCrashSoundHandle = null;
    }

    BufferedImage applyBlurToFrame(BufferedImage frame, int frameIndex) {
        // Check cache first
        if (blurredExplosionFrameCache.containsKey(frameIndex)) {
            return blurredExplosionFrameCache.get(frameIndex);
        }
        
        // Create blur kernel
        int radius = Math.round(EXPLOSION_OVERLAY_BLUR_RADIUS);
        int size = 2 * radius + 1;
        float[] blurKernel = new float[size * size];
        float blurValue = 1.0f / (size * size);
        for (int i = 0; i < blurKernel.length; i++) {
            blurKernel[i] = blurValue;
        }
        
        // Apply blur
        Kernel kernel = new Kernel(size, size, blurKernel);
        ConvolveOp blurOp = new ConvolveOp(kernel, ConvolveOp.EDGE_NO_OP, null);
        BufferedImage blurredFrame = new BufferedImage(frame.getWidth(), frame.getHeight(), BufferedImage.TYPE_INT_ARGB);
        blurOp.filter(frame, blurredFrame);
        
        // Cache the result
        blurredExplosionFrameCache.put(frameIndex, blurredFrame);
        return blurredFrame;
    }

    public void beginSpellSimulation() {
        spellSimulationDepth++;
    }

    public void endSpellSimulation() {
        if (spellSimulationDepth > 0) spellSimulationDepth--;
    }

    public boolean isSpellSimulationActive() {
        return spellSimulationDepth > 0;
    }

    public void onShieldApplied(Piece piece, int row, int col) {
        if (deferSpellVisualEffect(() -> onShieldApplied(piece, row, col))) return;
        if (piece == null || !inBounds(row, col)) return;
        SoundManager.playExtraSound("shield_on.wav");
        addShieldFx(piece, row, col, true);
    }

    public void onFreezeApplied(Piece piece, int row, int col) {
        if (deferSpellVisualEffects) {
            pendingFreezeVisualPieces.add(piece);
            deferSpellVisualEffect(() -> {
                pendingFreezeVisualPieces.remove(piece);
                onFreezeApplied(piece, row, col);
            });
            return;
        }
        if (piece == null || !inBounds(row, col)) return;
        freezeVisualFx.removeIf(fx -> fx.piece == piece);
        freezeBurstFx.removeIf(fx -> fx.piece == piece);
        freezeBurstFx.add(new FreezeBurstFx(piece, row, col, System.currentTimeMillis()));
        ensureExplosionFxTimerRunning();
    }

    void onShieldRemoved(Piece piece, int row, int col) {
        if (piece == null || !inBounds(row, col)) return;
        addShieldFx(piece, row, col, false);
    }

    void onFreezeRemoved(Piece piece, int row, int col) {
        if (piece == null || !inBounds(row, col)) return;
        addFreezeFx(piece, row, col, false);
    }

    Rectangle unionRect(Rectangle a, Rectangle b) {
        if (a == null) return (b == null) ? null : new Rectangle(b);
        if (b == null) return new Rectangle(a);
        return a.union(b);
    }

    BufferedImage blurImpactOverlay(BufferedImage src) {
        if (src == null) return null;
        try {
            if (cachedImpactBlurOp == null) {
                float[] g5 = new float[] {
                    1f, 4f, 6f, 4f, 1f,
                    4f, 16f, 24f, 16f, 4f,
                    6f, 24f, 36f, 24f, 6f,
                    4f, 16f, 24f, 16f, 4f,
                    1f, 4f, 6f, 4f, 1f
                };
                float sum = 0f;
                for (float v : g5) sum += v;
                for (int i = 0; i < g5.length; i++) g5[i] /= sum;
                cachedImpactBlurOp = new ConvolveOp(new Kernel(5, 5, g5), ConvolveOp.EDGE_NO_OP, null);
            }
            if (cachedImpactBlurOverlay == null
                || cachedImpactBlurOverlay.getWidth() != src.getWidth()
                || cachedImpactBlurOverlay.getHeight() != src.getHeight()) {
                cachedImpactBlurOverlay = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
            }
            cachedImpactBlurOp.filter(src, cachedImpactBlurOverlay);
            return cachedImpactBlurOverlay;
        } catch (Exception ignored) {
            return src;
        }
    }

    Color withAlpha(Color c, int alpha) {
        int a = Math.max(0, Math.min(255, alpha));
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), a);
    }

    double getMaxDistanceToBoardCorner(int cx, int cy) {
        double d1 = Math.hypot(cx, cy);
        double d2 = Math.hypot(BOARD_SIZE - cx, cy);
        double d3 = Math.hypot(cx, BOARD_SIZE - cy);
        double d4 = Math.hypot(BOARD_SIZE - cx, BOARD_SIZE - cy);
        return Math.max(Math.max(d1, d2), Math.max(d3, d4));
    }

    BufferedImage createPieceSprite(Piece piece) {
        if (piece == null) return null;
        BufferedImage img = new BufferedImage(SQUARE_SIZE, SQUARE_SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        piece.draw(g, 0, 0);
        g.dispose();
        return img;
    }

    BufferedImage tintPieceToWhite(BufferedImage src, float amount) {
        if (src == null) return null;
        float a = Math.max(0f, Math.min(1f, amount));
        BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < src.getHeight(); y++) {
            for (int x = 0; x < src.getWidth(); x++) {
                int argb = src.getRGB(x, y);
                int alpha = (argb >>> 24) & 0xFF;
                if (alpha == 0) {
                    out.setRGB(x, y, argb);
                    continue;
                }
                int r = (argb >>> 16) & 0xFF;
                int g = (argb >>> 8) & 0xFF;
                int b = argb & 0xFF;
                int nr = (int) Math.round(r + (255 - r) * a);
                int ng = (int) Math.round(g + (255 - g) * a);
                int nb = (int) Math.round(b + (255 - b) * a);
                out.setRGB(x, y, (alpha << 24) | (nr << 16) | (ng << 8) | nb);
            }
        }
        return out;
    }

    double hashToUnit(long seed, long tick, int salt) {
        long v = seed ^ (tick * 1103515245L) ^ (salt * 12345L);
        v ^= (v << 13);
        v ^= (v >>> 7);
        v ^= (v << 17);
        long positive = v & 0x7fffffffffffffffL;
        return (positive % 10000L) / 10000.0;
    }

    void ensureShieldOverlayIcon() {
        if (shieldOverlayIcon != null) return;
        try {
            java.net.URL u = getClass().getResource("/assets/extras/shield.png");
            if (u != null) {
                shieldOverlayIcon = ImageIO.read(u);
                return;
            }
        } catch (Exception ignored) {
        }
        String[] paths = new String[] {
            "src/assets/extras/shield.png",
            "assets/extras/shield.png"
        };
        for (String p : paths) {
            try {
                java.io.File f = new java.io.File(p);
                if (!f.exists()) continue;
                shieldOverlayIcon = ImageIO.read(f);
                if (shieldOverlayIcon != null) return;
            } catch (Exception ignored) {
            }
        }
    }

    void ensureFreezeSnowflakeIcon() {
        if (freezeSnowflakeIcon != null) return;
        try {
            java.net.URL u = getClass().getResource("/assets/spells/snowflake.png");
            if (u != null) {
                freezeSnowflakeIcon = ImageIO.read(u);
                return;
            }
        } catch (Exception ignored) {
        }
        String[] paths = new String[] {
            "src/assets/spells/snowflake.png",
            "assets/spells/snowflake.png"
        };
        for (String p : paths) {
            try {
                java.io.File f = new java.io.File(p);
                if (!f.exists()) continue;
                freezeSnowflakeIcon = ImageIO.read(f);
                if (freezeSnowflakeIcon != null) return;
            } catch (Exception ignored) {
            }
        }
    }

    void ensureBomberShadowSilhouetteSprite() {
        if (bomberShadowSilhouetteSprite != null) return;
        String[] resourcePaths = new String[] {
            "/assets/spellchesssprites/bomber_sillhouette.png"
        };
        for (String rp : resourcePaths) {
            try {
                java.net.URL u = getClass().getResource(rp);
                if (u == null) continue;
                bomberShadowSilhouetteSprite = ImageIO.read(u);
                if (bomberShadowSilhouetteSprite != null) return;
            } catch (Exception ignored) {
            }
        }
        String[] filePaths = new String[] {
            "src/assets/spellchesssprites/bomber_sillhouette.png",
            "assets/spellchesssprites/bomber_sillhouette.png"
        };
        for (String p : filePaths) {
            try {
                java.io.File f = new java.io.File(p);
                if (!f.exists()) continue;
                bomberShadowSilhouetteSprite = ImageIO.read(f);
                if (bomberShadowSilhouetteSprite != null) return;
            } catch (Exception ignored) {
            }
        }
    }

    public boolean inBoundsForSpell(int r, int c) {
        return inBounds(r, c);
    }

    public Piece getPieceAt(int r, int c) {
        if (!inBounds(r, c)) return null;
        return board[r][c];
    }

    public void setPieceAt(int r, int c, Piece p) {
        if (!inBounds(r, c)) return;
        board[r][c] = p;
    }

    public boolean isWhiteTurn() {
        return whiteTurn;
    }

    boolean isSideDisplayedAtTop(boolean sideWhite) {
        return sideWhite == boardFlipped;
    }

    public boolean isKingInCheckFor(boolean white) {
        return kingInCheck(board, white);
    }

    public void addCapturedPieceToOwner(boolean ownerWhite, Piece capturedPiece) {
        getPlayerState(ownerWhite).addCapturedPiece(capturedPiece);
    }

    public Piece createPieceByType(String pieceType, boolean white) {
        if (pieceType == null) return null;
        switch (pieceType.toLowerCase()) {
            case "queen": return new Queen(white);
            case "rook": return new Rook(white);
            case "bishop": return new Bishop(white);
            case "knight": return new Knight(white);
            case "pawn": return new Pawn(white);
            case "zoglin": return new Zoglin(white);
            default: return null;
        }
    }

    public int getElixirForSide(boolean white) {
        return getPlayerState(white).getElixir();
    }

    public List<Spell> getSpellDefinitions() {
        return spellManager.getAllSpells();
    }

    public boolean canSideCastAny(String spellId, boolean sideWhite) {
        if (animating) return false;
        if (sideWhite != whiteTurn) return false;
        if (pendingEndermanPiecePick || endermanPhaseActive) return false;
        if (pendingBomberRookPick || bomberPrimedRookRow != -1) return false;
        if (pendingSpellTargetingId != null) return false;
        if (pendingUrielPlacement) return false;
        if (SpellManager.ENDERMAN.equals(spellId)) {
            if (getPlayerState(sideWhite).getElixir() < ENDERMAN_COST) return false;
            for (int r = 0; r < 8; r++) {
                for (int c = 0; c < 8; c++) {
                    Piece p = board[r][c];
                    if (p == null) continue;
                    board[r][c] = null;
                    try {
                        if (!getActiveLegalMoves(sideWhite).isEmpty()) return true;
                    } finally {
                        board[r][c] = p;
                    }
                }
            }
            return false;
        }
        return spellManager.canCastAny(this, spellId, sideWhite);
    }

    String toSquareName(int row, int col) {
        char file = (char) ('a' + col);
        int rank = 8 - row;
        return "" + file + rank;
    }

    /**
     * "Which one?" for a spell with several targets: one button per target on the big popup
     * (inside the game window). Null = cancelled. (The old system list box is gone.)
     */
    String pickSpellTarget(String spellId, String[] options) {
        String title = "Cast " + spellId;
        if (options.length <= 3) {
            int i = BigPopup.show(this, BigPopup.Tone.PRIMARY, BigPopup.Icon.QUESTION, title,
                    "Choose a target", null, options, 0, -1);
            return i < 0 ? null : options[i];
        }
        String[] chosen = {null};
        BigPopup.Handle[] handle = {null};
        JPanel grid = new JPanel(new GridLayout(0, 2, 14, 12));
        grid.setOpaque(false);
        for (String o : options) {
            AnalysisTheme.Button b = new AnalysisTheme.Button(o, AnalysisTheme.Kind.MUTED, () -> {
                chosen[0] = o;
                if (handle[0] != null) handle[0].closeWith(0);
            });
            b.setFont(AnalysisTheme.display(20f));
            b.setPreferredSize(new Dimension(300, 54));
            grid.add(b);
        }
        BigPopup.Options opts = new BigPopup.Options();
        opts.onOpen = h -> handle[0] = h;
        int i = BigPopup.show(this, BigPopup.Tone.PRIMARY, BigPopup.Icon.QUESTION, title,
                "Choose a target", grid, new String[] {"Cancel"}, -1, -1, opts);
        return i < 0 ? null : chosen[0];
    }

    String describeTarget(String spellId, SpellTarget t) {
        if (SpellManager.ENDERMAN.equals(spellId)) {
            return toSquareName(t.sourceRow, t.sourceCol) + " -> " + toSquareName(t.destRow, t.destCol);
        }
        if (SpellManager.BOMBER.equals(spellId)) {
            return toSquareName(t.sourceRow, t.sourceCol) + " -> " + toSquareName(t.destRow, t.destCol);
        }
        if (SpellManager.URIEL.equals(spellId)) {
            return t.resurrectPieceType + " @ " + toSquareName(t.destRow, t.destCol);
        }
        if (SpellManager.FOG.equals(spellId)) {
            return "Apply fog to opponent";
        }
        if (t.targetRow != null && t.targetCol != null) {
            Piece p = getPieceAt(t.targetRow, t.targetCol);
            String type = (p == null) ? "Square" : p.getClass().getSimpleName();
            return type + " @ " + toSquareName(t.targetRow, t.targetCol);
        }
        return "Target";
    }

    public void requestSpellElixirRefund() {
        refundLastSpellElixir = true;
    }

    public boolean consumeSpellElixirRefundRequest() {
        boolean v = refundLastSpellElixir;
        refundLastSpellElixir = false;
        return v;
    }

    public void requestSpellCardPreserve() {
        preserveLastSpellCard = true;
    }

    public boolean consumeSpellCardPreserveRequest() {
        boolean v = preserveLastSpellCard;
        preserveLastSpellCard = false;
        return v;
    }

    public Point getEndermanCardTargetPoint() {
        if (!inBounds(endermanCardTargetRow, endermanCardTargetCol)) return null;
        int displayRow = boardFlipped ? 7 - endermanCardTargetRow : endermanCardTargetRow;
        int displayCol = boardFlipped ? 7 - endermanCardTargetCol : endermanCardTargetCol;
        double scale = renderScale();
        Point target = new Point(
                (int) Math.round((displayCol * SQUARE_SIZE + SQUARE_SIZE / 2.0) * scale),
                (int) Math.round((displayRow * SQUARE_SIZE + SQUARE_SIZE / 2.0) * scale));
        endermanCardTargetRow = -1;
        endermanCardTargetCol = -1;
        return target;
    }

    void queueEndermanTeleportAfterCard(int fromRow, int fromCol, int toRow, int toCol) {
        pendingEndermanTeleportFromRow = fromRow;
        pendingEndermanTeleportFromCol = fromCol;
        pendingEndermanTeleportToRow = toRow;
        pendingEndermanTeleportToCol = toCol;
        endermanCardTargetRow = fromRow;
        endermanCardTargetCol = fromCol;
        endermanConsumePending = true;
        endermanConsumeSideWhite = whiteTurn;
        animating = true;
        selectedPiece = null;
        draggedPiece = null;
        dragging = false;
        possibleMoves.clear();
        pendingSpellHighlightSquares.clear();
        endermanChangedSources.clear();
        if (gameController != null) {
            gameController.onBoardSpellCastResolved(SpellManager.ENDERMAN, endermanConsumeSideWhite);
        }
        repaint();
    }

    public void completePendingEndermanTeleport() {
        if (!inBounds(pendingEndermanTeleportFromRow, pendingEndermanTeleportFromCol)
                || !inBounds(pendingEndermanTeleportToRow, pendingEndermanTeleportToCol)) {
            animating = false;
            return;
        }
        endermanPickupFxRow = pendingEndermanTeleportFromRow;
        endermanPickupFxCol = pendingEndermanTeleportFromCol;
        endermanPickupFxDestRow = pendingEndermanTeleportToRow;
        endermanPickupFxDestCol = pendingEndermanTeleportToCol;
        endermanTeleportFxPiece = board[endermanPickupFxRow][endermanPickupFxCol];
        endermanTeleportFxMoved = false;
        endermanTeleportSoundPlayed = false;
        endermanPickupFxStartedAtMs = System.currentTimeMillis();
        if (endermanPickupFxTimer != null) endermanPickupFxTimer.stop();
        endermanPickupFxTimer = new Timer(AnimationTiming.FRAME_DELAY_MS, e -> {
            long elapsed = System.currentTimeMillis() - endermanPickupFxStartedAtMs;
            repaint();
            long moveAtMs = ENDERMAN_PICKUP_FX_MS + ENDERMAN_POP_OUT_MS;
            if (!endermanTeleportSoundPlayed
                    && elapsed >= moveAtMs - ENDERMAN_SOUND_EARLY_MS) {
                endermanTeleportSoundPlayed = true;
                SoundManager.playExtraSound("teleport.wav");
            }
            if (!endermanTeleportFxMoved
                    && elapsed >= moveAtMs) {
                endermanTeleportFxMoved = true;
                performPendingEndermanTeleport();
                animating = true;
            }
            if (elapsed >= ENDERMAN_PICKUP_FX_MS + ENDERMAN_POP_OUT_MS + ENDERMAN_POP_IN_MS) {
                ((Timer) e.getSource()).stop();
                endermanPickupFxTimer = null;
                endermanPickupFxStartedAtMs = -1L;
                endermanPickupFxRow = -1;
                endermanPickupFxCol = -1;
                endermanPickupFxDestRow = -1;
                endermanPickupFxDestCol = -1;
                endermanTeleportFxPiece = null;
                endermanTeleportFxMoved = false;
                endermanTeleportSoundPlayed = false;
                animating = false;
                repaint();
            }
        });
        endermanPickupFxTimer.setCoalesce(true);
        endermanPickupFxTimer.setInitialDelay(0);
        endermanPickupFxTimer.start();
    }

    public void playEndermanAbsorbWhoosh() {
        playSpellChessSoundAsync("whoosh-wind.mp3", 0.60f, 0);
    }

    void performPendingEndermanTeleport() {
        int fromRow = pendingEndermanTeleportFromRow;
        int fromCol = pendingEndermanTeleportFromCol;
        int toRow = pendingEndermanTeleportToRow;
        int toCol = pendingEndermanTeleportToCol;
        pendingEndermanTeleportFromRow = -1;
        pendingEndermanTeleportFromCol = -1;
        pendingEndermanTeleportToRow = -1;
        pendingEndermanTeleportToCol = -1;
        completingEndermanTeleport = true;
        animating = false;
        try {
            executeInstant(fromRow, fromCol, toRow, toCol);
        } finally {
            completingEndermanTeleport = false;
        }
    }

    boolean isPendingEndermanPieceSquare(int row, int col) {
        if (!pendingEndermanPiecePick) return false;
        for (int[] square : pendingSpellHighlightSquares) {
            if (square != null && square.length >= 2
                    && square[0] == row && square[1] == col) {
                return true;
            }
        }
        return false;
    }

    void startEndermanPhasePoof(Piece piece, int row, int col, boolean reversing) {
        if (piece == null || !inBounds(row, col)) return;
        endermanPhasePoofPiece = piece;
        endermanPhasePoofRow = row;
        endermanPhasePoofCol = col;
        endermanPhasePoofReversing = reversing;
        endermanPhasePoofStartedAtMs = System.currentTimeMillis();
        ensureGlobalFxRepaintTimerRunning();
    }

    void startEndermanPhaseUnpoof() {
        if (!endermanPhaseActive || !inBounds(endermanPhaseRow, endermanPhaseCol)) return;
        Piece piece = board[endermanPhaseRow][endermanPhaseCol];
        startEndermanPhasePoof(piece, endermanPhaseRow, endermanPhaseCol, true);
    }

    boolean isPieceHandledByEndermanPhasePoof(Piece piece, int row, int col) {
        if (piece == null) return false;
        return endermanPhasePoofStartedAtMs >= 0L
                && piece == endermanPhasePoofPiece
                && row == endermanPhasePoofRow
                && col == endermanPhasePoofCol;
    }

    java.awt.geom.Area createEndermanCloudShellArea(
            float cx, float cy, float diameter) {
        float radius = diameter / 2f;
        java.awt.geom.Area shell = new java.awt.geom.Area(
                new java.awt.geom.Ellipse2D.Float(
                        cx - radius * 0.78f,
                        cy - radius * 0.72f,
                        radius * 1.56f,
                        radius * 1.44f));
        int lobes = 11;
        for (int i = 0; i < lobes; i++) {
            double angle = -Math.PI / 2.0 + i * Math.PI * 2.0 / lobes;
            float distance = radius * (0.68f + (i % 3) * 0.035f);
            float lobeRadius = radius * (0.29f + (i % 4) * 0.025f);
            float x = cx + (float) Math.cos(angle) * distance;
            float y = cy + (float) Math.sin(angle) * distance;
            shell.add(new java.awt.geom.Area(
                    new java.awt.geom.Ellipse2D.Float(
                            x - lobeRadius,
                            y - lobeRadius,
                            lobeRadius * 2f,
                            lobeRadius * 2f)));
        }
        return shell;
    }

    float smoothStep(float t) {
        t = Math.max(0f, Math.min(1f, t));
        return t * t * (3f - 2f * t);
    }

    public void applyFogSpell(boolean casterWhite) {
        if (isSpellSimulationActive()) {
            getPlayerState(!casterWhite).setFogTurnsRemaining(4);
            return;
        }
        if (deferSpellVisualEffect(() -> applyFogSpell(casterWhite))) return;
        getPlayerState(!casterWhite).setFogTurnsRemaining(4);
        fogVisualAlpha = 1.0f;
        fogTargetAlpha = 1.0f;
        fogRippleActive = true;
        fogRippleStartedAtMs = System.currentTimeMillis();
        fogRippleViewerIsWhite = !casterWhite;
        startFogAnimation();
        repaint();
    }

    public String castSpellInteractiveForSide(String spellId, boolean sideWhite) {
        if (!isSpellChessMode()) return "Spell Chess mode is not active.";
        if (animating) return "Finish the current move animation first.";
        if (sideWhite != whiteTurn) return "It is not this side's turn.";
        if (pendingSpellTargetingId != null) {
            if (pendingSpellTargetingSideWhite == sideWhite && pendingSpellTargetingId.equals(spellId)) {
                clearPendingSpellTargeting();
                repaint();
                return "Cancelled.";
            }
            return "Finish current spell targeting on the board first.";
        }
        if (pendingEndermanPiecePick || endermanPhaseActive) {
            if (SpellManager.ENDERMAN.equals(spellId) && sideWhite == (pendingEndermanPiecePick ? pendingEndermanSideWhite : endermanPhaseSideWhite)) {
                startEndermanPhaseUnpoof();
                clearEndermanState(true);
                selectedPiece = null;
                draggedPiece = null;
                dragging = false;
                possibleMoves.clear();
                repaint();
                return "Cancelled.";
            }
            return "Finish Enderman selection/move first.";
        }
        if (pendingBomberRookPick || bomberPrimedRookRow != -1) {
            if (SpellManager.BOMBER.equals(spellId) && sideWhite == (pendingBomberRookPick ? pendingBomberSideWhite : bomberPrimedSideWhite)) {
                clearBomberState(true);
                selectedPiece = null;
                draggedPiece = null;
                dragging = false;
                possibleMoves.clear();
                repaint();
                return "Cancelled.";
            }
            return "Finish Bomber selection/move first.";
        }
        if (urielChooserActive || pendingUrielPlacement) {
            boolean urielSide = urielChooserActive ? urielChooserSideWhite : pendingUrielSideWhite;
            if (SpellManager.URIEL.equals(spellId) && sideWhite == urielSide) {
                clearUrielChooser();
                clearPendingUrielPlacement();
                repaint();
                return "Cancelled.";
            }
            return "Finish Uriel selection and placement first.";
        }

        if (SpellManager.URIEL.equals(spellId)) {
            List<SpellTarget> legalTargets = spellManager.getLegalTargets(this, spellId, sideWhite);
            if (legalTargets.isEmpty()) return "No legal targets for this spell.";

            java.util.Set<String> legalTypes = new java.util.HashSet<>();
            for (SpellTarget t : legalTargets) {
                if (t.resurrectPieceType != null) legalTypes.add(t.resurrectPieceType.toLowerCase());
            }

            List<CapturedPieceRecord> captured = getPlayerState(sideWhite).getCapturedPieces();
            java.util.Map<String, Integer> totals = new java.util.HashMap<>();
            for (CapturedPieceRecord rec : captured) {
                String type = rec.getPieceType();
                if (type == null) continue;
                String key = type.toLowerCase();
                if ("king".equals(key) || !legalTypes.contains(key)) continue;
                totals.put(key, totals.getOrDefault(key, 0) + 1);
            }
            if (totals.isEmpty()) return "No captured pieces available for Uriel.";

            List<String> labels = new ArrayList<>();
            List<String> types = new ArrayList<>();
            List<Integer> counts = new ArrayList<>();
            String[] displayOrder = {"Pawn", "Knight", "Bishop", "Rook", "Queen", "Zoglin"};
            for (String type : displayOrder) {
                Integer count = totals.get(type.toLowerCase());
                if (count == null || count <= 0) continue;
                labels.add(type);
                types.add(type);
                counts.add(count);
            }

            beginUrielChooser(sideWhite, labels, types, counts);
            return SPELL_TARGETING_PENDING;
        }

        if (SpellManager.FIREBALL.equals(spellId)
                || SpellManager.FREEZE.equals(spellId)
                || SpellManager.SHIELD.equals(spellId)
                || SpellManager.ZOGLIN.equals(spellId)) {
            List<SpellTarget> legalTargets = spellManager.getLegalTargets(this, spellId, sideWhite);
            if (legalTargets.isEmpty()) return "No legal targets for this spell.";
            beginSpellTargeting(spellId, sideWhite, legalTargets);
            return SPELL_TARGETING_PENDING;
        }
        if (SpellManager.BOMBER.equals(spellId)) {
            List<SpellTarget> legalTargets = spellManager.getLegalTargets(this, spellId, sideWhite);
            if (legalTargets.isEmpty()) return "No legal targets for this spell.";
            pendingBomberRookPick = true;
            pendingBomberSideWhite = sideWhite;
            selectedPiece = null;
            draggedPiece = null;
            dragging = false;
            possibleMoves.clear();
            repaint();
            return SPELL_TARGETING_PENDING;
        }
        if (SpellManager.ENDERMAN.equals(spellId)) {
            if (getPlayerState(sideWhite).getElixir() < ENDERMAN_COST) return "Not enough elixir.";
            beginEndermanPiecePick(sideWhite);
            repaint();
            return SPELL_TARGETING_PENDING;
        }

        List<SpellTarget> legalTargets = spellManager.getLegalTargets(this, spellId, sideWhite);
        if (legalTargets.isEmpty()) return "No legal targets for this spell.";

        SpellTarget chosen;
        if (legalTargets.size() == 1) {
            chosen = legalTargets.get(0);
        } else {
            String[] options = new String[legalTargets.size()];
            for (int i = 0; i < legalTargets.size(); i++) {
                options[i] = describeTarget(spellId, legalTargets.get(i));
            }
            String pick = pickSpellTarget(spellId, options);
            if (pick == null) return "Cancelled.";
            int idx = -1;
            for (int i = 0; i < options.length; i++) {
                if (options[i].equals(pick)) { idx = i; break; }
            }
            if (idx < 0) return "Invalid selection.";
            chosen = legalTargets.get(idx);
        }

        beginDeferredSpellVisualEffects();
        String result = spellManager.castSpell(this, spellId, sideWhite, chosen);
        if (result == null) {
            if (gameController != null) {
                gameController.onLocalSpellCast(spellId, sideWhite, cloneSpellTarget(chosen));
            }
        } else {
            cancelDeferredSpellVisualEffects();
        }
        return result;
    }

    SpellTarget cloneSpellTarget(SpellTarget src) {
        SpellTarget out = new SpellTarget();
        if (src == null) return out;
        out.sourceRow = src.sourceRow;
        out.sourceCol = src.sourceCol;
        out.targetRow = src.targetRow;
        out.targetCol = src.targetCol;
        out.destRow = src.destRow;
        out.destCol = src.destCol;
        out.resurrectPieceType = src.resurrectPieceType;
        return out;
    }

    void beginSpellTargeting(String spellId, boolean sideWhite, List<SpellTarget> legalTargets) {
        pendingSpellTargetingId = spellId;
        pendingSpellTargetingSideWhite = sideWhite;
        pendingSpellLegalTargets.clear();
        pendingSpellHighlightSquares.clear();
        clearTabSelectedSpellTarget();
        possibleMoves.clear();
        if (legalTargets != null) pendingSpellLegalTargets.addAll(legalTargets);

        for (SpellTarget t : pendingSpellLegalTargets) {
            if (t == null) continue;
            int row = -1, col = -1;
            if (t.targetRow != null && t.targetCol != null) {
                row = t.targetRow;
                col = t.targetCol;
            } else if (t.destRow != null && t.destCol != null) {
                row = t.destRow;
                col = t.destCol;
            }
            if (!inBounds(row, col)) continue;

            if (SpellManager.ZOGLIN.equals(spellId)) {
                possibleMoves.add(new int[]{-1, -1, row, col});
            } else {
                pendingSpellHighlightSquares.add(new int[]{row, col});
            }
        }

        selectedPiece = null;
        dragging = false;
        draggedPiece = null;
        tabFocusedPieceRow = -1;
        tabFocusedPieceCol = -1;
        tabFocusedLegalMoveIndex = -1;
        tabPieceSelectionConfirmed = false;
        KeyboardFocusManager.getCurrentKeyboardFocusManager().clearFocusOwner();
        requestFocus();
        requestFocusInWindow();
        grabFocus();
        SwingUtilities.invokeLater(this::requestFocusInWindow);
        repaint();
    }

    void clearPendingSpellTargeting() {
        pendingSpellTargetingId = null;
        pendingSpellLegalTargets.clear();
        pendingSpellHighlightSquares.clear();
        clearTabSelectedSpellTarget();
        possibleMoves.clear();
    }

    void clearBomberState(boolean notifyUi) {
        boolean side = pendingBomberRookPick ? pendingBomberSideWhite : bomberPrimedSideWhite;
        pendingBomberRookPick = false;
        pendingBomberSideWhite = false;
        bomberPrimedRookRow = -1;
        bomberPrimedRookCol = -1;
        bomberPrimedSideWhite = false;
        bomberConsumePending = false;
        bomberConsumeSideWhite = false;
        if (notifyUi && gameController != null) {
            gameController.cancelPendingSpellSelection(side, SpellManager.BOMBER);
        }
    }

    public boolean cancelActiveSpellInteraction() {
        if (!isSpellChessMode()) return false;
        boolean hadAny = false;
        if (urielChooserActive) {
            hadAny = true;
            clearUrielChooser();
        }
        if (pendingSpellTargetingId != null) {
            hadAny = true;
            clearPendingSpellTargeting();
        }
        if (pendingUrielPlacement) {
            hadAny = true;
            clearPendingUrielPlacement();
        }
        if (pendingBomberRookPick || bomberPrimedRookRow != -1) {
            hadAny = true;
            clearBomberState(false);
        }
        if (pendingEndermanPiecePick || endermanPhaseActive) {
            hadAny = true;
            startEndermanPhaseUnpoof();
            clearEndermanState(false);
        }
        if (hadAny) {
            selectedPiece = null;
            draggedPiece = null;
            dragging = false;
            possibleMoves.clear();
            repaint();
        }
        return hadAny;
    }

    public boolean cancelKeyboardTabSelection() {
        boolean changed = false;
        if (tabFocusedPieceRow != -1 || tabFocusedPieceCol != -1) {
            tabFocusedPieceRow = -1;
            tabFocusedPieceCol = -1;
            changed = true;
        }
        if (tabFocusedLegalMoveIndex != -1) {
            tabFocusedLegalMoveIndex = -1;
            changed = true;
        }
        if (tabSelectedSpellTargetRow != -1 || tabSelectedSpellTargetCol != -1) {
            clearTabSelectedSpellTarget();
            changed = true;
        }
        if (selectedPiece != null) {
            selectedPiece = null;
            draggedPiece = null;
            dragging = false;
            possibleMoves.clear();
            changed = true;
        }
        tabPieceSelectionConfirmed = false;
        if (changed) repaint();
        return changed;
    }

    boolean isBomberPrimedForSquare(int row, int col, boolean sideWhite) {
        return bomberPrimedRookRow == row && bomberPrimedRookCol == col && bomberPrimedSideWhite == sideWhite;
    }

    void beginEndermanPiecePick(boolean sideWhite) {
        pendingEndermanPiecePick = true;
        pendingEndermanSideWhite = sideWhite;
        pendingSpellHighlightSquares.clear();
        possibleMoves.clear();
        endermanChangedSources.clear();
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                if (board[r][c] != null) pendingSpellHighlightSquares.add(new int[]{r, c});
            }
        }
        selectedPiece = null;
        draggedPiece = null;
        dragging = false;
    }

    void activateEndermanPhase(boolean sideWhite, int row, int col) {
        Piece phasedPiece = inBounds(row, col) ? board[row][col] : null;
        endermanPhaseActive = true;
        endermanPhaseSideWhite = sideWhite;
        endermanPhaseRow = row;
        endermanPhaseCol = col;
        pendingEndermanPiecePick = false;
        pendingEndermanSideWhite = false;
        startEndermanPhasePoof(phasedPiece, row, col, false);

        endermanChangedSources.clear();
        pendingSpellHighlightSquares.clear();
        possibleMoves.clear();
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                Piece p = board[r][c];
                if (p == null || p.isWhite() != sideWhite) continue;
                if (r == endermanPhaseRow && c == endermanPhaseCol) continue;
                boolean attackedGhostPiece = p.getFrozenTurnsRemaining() <= 0
                        && p.getResurrectCooldownTurnsRemaining() <= 0
                        && canPieceReachEndermanGhostSquare(
                                p, r, c, endermanPhaseRow, endermanPhaseCol);
                if (attackedGhostPiece) {
                    endermanChangedSources.add(new int[]{r, c});
                    pendingSpellHighlightSquares.add(new int[]{r, c});
                }
            }
        }
        selectedPiece = null;
        draggedPiece = null;
        dragging = false;
    }

    boolean canPieceReachEndermanGhostSquare(
            Piece piece, int fromRow, int fromCol, int ghostRow, int ghostCol) {
        if (piece.isValidMove(fromRow, fromCol, ghostRow, ghostCol, board)) {
            return true;
        }

        Piece[][] ghostlessBoard = new Piece[8][8];
        for (int r = 0; r < 8; r++) {
            System.arraycopy(board[r], 0, ghostlessBoard[r], 0, 8);
        }
        ghostlessBoard[ghostRow][ghostCol] = null;
        return piece.isValidMove(fromRow, fromCol, ghostRow, ghostCol, ghostlessBoard);
    }

    boolean isEndermanChangedSourceSquare(int row, int col) {
        for (int[] s : endermanChangedSources) {
            if (s[0] == row && s[1] == col) return true;
        }
        return false;
    }

    void clearEndermanState(boolean notifyUi) {
        boolean side = pendingEndermanPiecePick ? pendingEndermanSideWhite : endermanPhaseSideWhite;
        startEndermanOverlayFadeOut();
        pendingEndermanPiecePick = false;
        pendingEndermanSideWhite = false;
        endermanPhaseActive = false;
        endermanPhaseSideWhite = false;
        endermanPhaseRow = -1;
        endermanPhaseCol = -1;
        endermanConsumePending = false;
        endermanConsumeSideWhite = false;
        endermanChangedSources.clear();
        pendingSpellHighlightSquares.clear();
        if (notifyUi && gameController != null) {
            gameController.cancelPendingSpellSelection(side, SpellManager.ENDERMAN);
        }
    }

    boolean tryResolvePendingSpellTargeting(int row, int col) {
        if (pendingSpellTargetingId == null) return false;
        if (!inBounds(row, col)) return true;
        if (whiteTurn != pendingSpellTargetingSideWhite) {
            clearPendingSpellTargeting();
            return true;
        }

        SpellTarget chosen = null;
        for (SpellTarget t : pendingSpellLegalTargets) {
            if (t == null) continue;
            Integer tr = t.targetRow;
            Integer tc = t.targetCol;
            Integer dr = t.destRow;
            Integer dc = t.destCol;
            if (tr != null && tc != null && tr == row && tc == col) {
                chosen = t;
                break;
            }
            if (dr != null && dc != null && dr == row && dc == col) {
                chosen = t;
                break;
            }
        }
        if (chosen == null) return true;

        String spellId = pendingSpellTargetingId;
        boolean sideWhite = pendingSpellTargetingSideWhite;
        beginDeferredSpellVisualEffects();
        String result = spellManager.castSpell(this, spellId, sideWhite, chosen);
        if (result == null) {
            if (gameController != null) {
                gameController.onLocalSpellCast(spellId, sideWhite, cloneSpellTarget(chosen));
            }
            clearPendingSpellTargeting();
            if (gameController != null) {
                gameController.onBoardSpellCastResolved(spellId, sideWhite);
            }
        } else {
            cancelDeferredSpellVisualEffects();
            if (!"Cancelled.".equals(result)) {
                GameDialogs.info(this, "Spell", String.valueOf(result));
            }
        }
        repaint();
        return true;
    }

    Color getSpellCastColor(String spellId) {
        if (SpellManager.FIREBALL.equals(spellId)) return new Color(255, 105, 35);
        if (SpellManager.FREEZE.equals(spellId)) return new Color(82, 210, 255);
        if (SpellManager.SHIELD.equals(spellId)) return new Color(67, 224, 126);
        if (SpellManager.ENDERMAN.equals(spellId)) return new Color(174, 102, 255);
        if (SpellManager.URIEL.equals(spellId)) return new Color(255, 218, 92);
        if (SpellManager.FOG.equals(spellId)) return new Color(89, 207, 192);
        if (SpellManager.BOMBER.equals(spellId)) return new Color(119, 231, 82);
        if (SpellManager.ZOGLIN.equals(spellId)) return new Color(235, 72, 82);
        return new Color(122, 176, 255);
    }

    void beginUrielChooser(
        boolean sideWhite,
        List<String> labels,
        List<String> types,
        List<Integer> counts
    ) {
        clearUrielChooser();
        urielChooserActive = true;
        urielChooserSideWhite = sideWhite;
        urielChooserLabels.addAll(labels);
        urielChooserTypes.addAll(types);
        urielChooserCounts.addAll(counts);
        urielChooserOpenedAtMs = System.currentTimeMillis();
        selectedPiece = null;
        draggedPiece = null;
        dragging = false;
        possibleMoves.clear();
        setCursor(Cursor.getDefaultCursor());

        urielChooserTimer = new Timer(AnimationTiming.FRAME_DELAY_MS, e -> {
            if (!urielChooserActive) {
                ((Timer) e.getSource()).stop();
                return;
            }
            if (urielChooserSelectedIndex >= 0
                    && System.currentTimeMillis() - urielChooserSelectedAtMs
                        >= URIEL_CHOOSER_TRANSITION_MS + URIEL_CHOOSER_HANDOFF_DELAY_MS) {
                int selected = urielChooserSelectedIndex;
                String type = selected < urielChooserTypes.size() ? urielChooserTypes.get(selected) : null;
                boolean side = urielChooserSideWhite;
                clearUrielChooser();
                if (type != null) beginUrielPlacement(side, type);
            }
            repaint();
        });
        urielChooserTimer.setCoalesce(true);
        urielChooserTimer.start();
        repaint();
    }

    void clearUrielChooser() {
        urielChooserActive = false;
        urielChooserLabels.clear();
        urielChooserTypes.clear();
        urielChooserCounts.clear();
        urielChooserHoverIndex = -1;
        urielChooserSelectedIndex = -1;
        urielChooserOpenedAtMs = 0L;
        urielChooserSelectedAtMs = 0L;
        if (urielChooserTimer != null) {
            urielChooserTimer.stop();
            urielChooserTimer = null;
        }
    }

    Rectangle getUrielChooserCardBounds(int index) {
        int count = urielChooserTypes.size();
        if (index < 0 || index >= count) return new Rectangle();
        int cardW = 76;
        int cardH = 112;
        int slotW = Math.min(92, (BOARD_SIZE - 24) / Math.max(1, count));
        int totalW = count * slotW;
        int startX = (BOARD_SIZE - totalW) / 2;
        float normalized = count <= 1 ? 0f : (index - (count - 1) / 2f) / ((count - 1) / 2f);
        int downwardCurve = Math.round(24f * (1f - normalized * normalized));
        int x = startX + index * slotW + Math.max(0, (slotW - cardW) / 2 - 4);
        int y = 210 + downwardCurve;
        return new Rectangle(x, y, cardW + 22, cardH + 28);
    }

    int findUrielChooserCardAt(int x, int y) {
        for (int i = 0; i < urielChooserTypes.size(); i++) {
            Rectangle bounds = getUrielChooserCardBounds(i);
            if (bounds.contains(x, y)) return i;
        }
        return -1;
    }

    public void onUrielResurrected(Piece piece, int row, int col) {
        if (piece == null || !inBounds(row, col) || !animationsEnabled || isSpellSimulationActive()) return;
        if (deferSpellVisualEffects) {
            pendingUrielVisualPieces.add(piece);
            deferSpellVisualEffect(() -> {
                pendingUrielVisualPieces.remove(piece);
                onUrielResurrected(piece, row, col);
            });
            return;
        }
        urielResurrectionFx.add(new UrielResurrectionFx(
            piece, row, col, System.currentTimeMillis(), URIEL_RESURRECTION_MS
        ));
        playSpellChessSoundAsync(URIEL_RESURRECTION_SOUND, 0.82f, 120);
        ensureExplosionFxTimerRunning();
    }

    boolean isPieceInUrielReveal(Piece piece, int row, int col) {
        if (pendingUrielVisualPieces.contains(piece)) return true;
        for (UrielResurrectionFx fx : urielResurrectionFx) {
            if (fx.piece == piece && fx.row == row && fx.col == col) return true;
        }
        return false;
    }

    public void setOnlineMode(boolean onlineMode, boolean localIsWhite) {
        this.onlineMode = onlineMode;
        this.localIsWhite = localIsWhite;
    }
    
    public void setBotMode(boolean isBotGame, boolean playerIsWhite) {
        this.isBotGame = isBotGame;
        this.playerIsWhite = playerIsWhite;
    }
    
    public void setAnalysisMode(boolean analysisMode) {
        this.analysisMode = analysisMode;
    }
    
    public void setAnalysisGame(AnalysisGame game) {
        this.analysisGame = game;
    }

    /**
     * Analysis only: you went back to an earlier move and want to play something
     * else from there. Drop the moves after it from this board's own (linear) history
     * so the position on screen becomes the latest one, instead of snapping forward to
     * the end of the old line. The analysis screen's tree keeps the old line as a
     * variation -- only this board's scratch history is trimmed.
     */
    void branchFromHere() {
        int keep = currentStateIndex + 1;
        while (boardStates.size() > keep) boardStates.remove(boardStates.size() - 1);
        while (stateMoves.size() > keep) stateMoves.remove(stateMoves.size() - 1);
        while (threeCheckStates.size() > keep) threeCheckStates.remove(threeCheckStates.size() - 1);
        while (moveHistoryFEN.size() > keep) moveHistoryFEN.remove(moveHistoryFEN.size() - 1);
        viewingPast = false;
    }

    /** 'P','N','B','R','Q','K' for the piece on the last move's destination square, or 0. */
    public char lastMovedPieceLetter() {
        if (lastMoveToRow < 0 || lastMoveToCol < 0) return 0;
        Piece p = board[lastMoveToRow][lastMoveToCol];
        if (p instanceof Pawn) return 'P';
        if (p instanceof Knight) return 'N';
        if (p instanceof Bishop) return 'B';
        if (p instanceof Rook) return 'R';
        if (p instanceof Queen) return 'Q';
        if (p instanceof King) return 'K';
        return 0;
    }

    /** Point the last-move highlight (and the review badge) at a move; -1 clears it. */
    public void setLastMoveSquares(int fromRow, int fromCol, int toRow, int toCol) {
        if (lastMoveFromRow == fromRow && lastMoveFromCol == fromCol
                && lastMoveToRow == toRow && lastMoveToCol == toCol) return;
        lastMoveFromRow = fromRow;
        lastMoveFromCol = fromCol;
        lastMoveToRow = toRow;
        lastMoveToCol = toCol;
        repaint();
    }

    String moveLogoFileFor(Review.MoveClass cls) {
        if (cls == null) return null;
        return switch (cls) {
            case BOOK -> "booklogo.png";
            case FORCED -> "forcedlogo.png";
            case BRILLIANT -> "brilliantlogo.png";
            case GREAT -> "greatlogo.png";
            case BEST -> "bestlogo.png";
            case EXCELLENT -> "excellentlogo.png";
            case GOOD -> "excellentlogo.png";
            case INACCURACY -> "inaccuracylogo.png";
            case MISTAKE -> "mistakelogo.png";
            case BLUNDER -> "blunderlogo.png";
            case MISS -> "misslogo.png";
        };
    }

    /** Lay out {@code fen} on the (already cleared and set up) board. */
    void applyCustomStart(String fen) {
        String[] parts = fen.trim().split("\\s+");
        for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) board[r][c] = null;
        String[] rows = parts[0].split("/");
        for (int r = 0; r < 8 && r < rows.length; r++) {
            int c = 0;
            for (char ch : rows[r].toCharArray()) {
                if (Character.isDigit(ch)) { c += ch - '0'; continue; }
                if (c > 7) break;
                boolean white = Character.isUpperCase(ch);
                Piece p;
                switch (Character.toLowerCase(ch)) {
                    case 'k': p = new King(white); break;
                    case 'q': p = new Queen(white); break;
                    case 'r': p = new Rook(white); break;
                    case 'b': p = new Bishop(white); break;
                    case 'n': p = new Knight(white); break;
                    default: p = new Pawn(white); break;
                }
                board[r][c++] = p;
            }
        }
        whiteTurn = parts.length < 2 || !"b".equals(parts[1]);
        String castling = parts.length > 2 ? parts[2] : "-";
        // castling rights live in the kings' and rooks' "has moved" flags
        markMovedUnless(7, 4, 7, 7, castling.contains("K"));
        markMovedUnless(7, 4, 7, 0, castling.contains("Q"));
        markMovedUnless(0, 4, 0, 7, castling.contains("k"));
        markMovedUnless(0, 4, 0, 0, castling.contains("q"));
        boolean wk = castling.contains("K") || castling.contains("Q"), bk = castling.contains("k") || castling.contains("q");
        for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) {
            if (board[r][c] instanceof King) {
                King k = (King) board[r][c];
                if (k.isWhite() ? !wk : !bk) k.setMoved(true);
            }
        }
        try { halfmoveClock = parts.length > 4 ? Integer.parseInt(parts[4]) : 0; } catch (Exception e) { halfmoveClock = 0; }
        try { fullmoveNumber = parts.length > 5 ? Integer.parseInt(parts[5]) : 1; } catch (Exception e) { fullmoveNumber = 1; }
    }

    void markMovedUnless(int kr, int kc, int rr, int rc, boolean right) {
        Piece rook = board[rr][rc];
        if (!right && rook instanceof Rook) ((Rook) rook).setMoved(true);
    }

    public void resetToStartPosition() {
        threeCheckFadeKing = null;
        cancelScheduledSpellSounds();
        clearEndBadges();
        resetPremoveState();
        dropSelection();
        if (hintMove != null) { hintMove = null; moveHintFade.show(null); }
        // Clear board
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                board[r][c] = null;
            }
        }
        
        // Reset to starting position (or the analysis board's set-up position)
        setupPieces();
        resetSpellState();
        resetThreeCheckState();
        resetDuckState();
        whiteTurn = true;
        halfmoveClock = 0;
        fullmoveNumber = 1;
        if (customStartFen != null) applyCustomStart(customStartFen);
        lastMoveFromRow = -1;
        lastMoveFromCol = -1;
        lastMoveToRow = -1;
        lastMoveToCol = -1;
        
        // Clear history
        boardStates.clear();
        stateMoves.clear();
        pendingMove = null;
        threeCheckStates.clear();
        moveHistoryFEN.clear();
        positionCounts.clear();
        saveBoardState();
        recordCurrentPosition();
        
        // Clear move history panel if it exists
        if (analysisGame != null && analysisGame.getMoveHistoryPanel() != null) {
            analysisGame.getMoveHistoryPanel().clearHistory();
        }
        
        repaint();
    }

    public int getCurrentStateIndex() {
        return currentStateIndex;
    }

    void setupPieces() {
        // Reset king rotation state when setting up a new game
        rotatingKingRow = -1;
        rotatingKingCol = -1;
        kingRotationAngle = 0.0;
        kingRotating = false;
        
        for (int i = 0; i < 8; i++) {
            board[1][i] = new Pawn(false);
            board[6][i] = new Pawn(true);
        }

        if (isChess960()) {
            char[] rank = Chess960.backRank(chess960Position);
            boolean seenKing = false;
            for (int c = 0; c < 8; c++) {
                board[0][c] = backRankPiece(rank[c], false);
                board[7][c] = backRankPiece(rank[c], true);
                if (rank[c] == 'K') seenKing = true;
                if (rank[c] == 'R') {
                    if (seenKing) castleRookColKingside = c; else castleRookColQueenside = c;
                }
            }
            return;
        }
        castleRookColQueenside = 0;
        castleRookColKingside = 7;

        board[0][0] = new Rook(false);
        board[0][7] = new Rook(false);
        board[7][0] = new Rook(true);
        board[7][7] = new Rook(true);

        board[0][1] = new Knight(false);
        board[0][6] = new Knight(false);
        board[7][1] = new Knight(true);
        board[7][6] = new Knight(true);

        board[0][2] = new Bishop(false);
        board[0][5] = new Bishop(false);
        board[7][2] = new Bishop(true);
        board[7][5] = new Bishop(true);

        board[0][3] = new Queen(false);
        board[7][3] = new Queen(true);

        board[0][4] = new King(false);
        board[7][4] = new King(true);
    }

    public SpellSnapshot createSpellSnapshot() {
        SpellSnapshot s = new SpellSnapshot();
        s.boardCopy = deepCopyBoard();
        s.whiteCopy = whiteState.copy();
        s.blackCopy = blackState.copy();
        s.whiteTurnCopy = whiteTurn;
        s.halfmoveClockCopy = halfmoveClock;
        s.fullmoveNumberCopy = fullmoveNumber;
        s.boardFlippedCopy = boardFlipped;
        s.refundLastSpellElixirCopy = refundLastSpellElixir;
        s.preserveLastSpellCardCopy = preserveLastSpellCard;
        return s;
    }

    public void restoreSpellSnapshot(SpellSnapshot snapshot) {
        if (snapshot == null) return;
        this.board = snapshot.boardCopy;
        this.whiteState.copyFrom(snapshot.whiteCopy);
        this.blackState.copyFrom(snapshot.blackCopy);
        this.whiteTurn = snapshot.whiteTurnCopy;
        this.halfmoveClock = snapshot.halfmoveClockCopy;
        this.fullmoveNumber = snapshot.fullmoveNumberCopy;
        this.boardFlipped = snapshot.boardFlippedCopy;
        this.refundLastSpellElixir = snapshot.refundLastSpellElixirCopy;
        this.preserveLastSpellCard = snapshot.preserveLastSpellCardCopy;
    }

    Piece[][] deepCopyBoard() {
        Piece[][] copy = new Piece[8][8];
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                copy[r][c] = (board[r][c] == null) ? null : board[r][c].copy();
            }
        }
        return copy;
    }

    void processSpellTurnStart(boolean sideWhite) {
        if (!isSpellChessMode()) return;

        getPlayerState(sideWhite).gainElixirAtTurnStart();
        getPlayerState(sideWhite).decrementFogTurns();

        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                Piece p = board[r][c];
                if (p == null || p.isWhite() != sideWhite) continue;
                if (p.getFrozenTurnsRemaining() > 0) {
                    int next = p.getFrozenTurnsRemaining() - 1;
                    p.setFrozenTurnsRemaining(next);
                    if (next == 0) onFreezeRemoved(p, r, c);
                }
                if (p.getShieldedTurnsRemaining() > 0) {
                    int next = p.getShieldedTurnsRemaining() - 1;
                    p.setShieldedTurnsRemaining(next);
                    if (next == 0) onShieldRemoved(p, r, c);
                }
                if (p.getBombRookTurnsRemaining() > 0) p.setBombRookTurnsRemaining(p.getBombRookTurnsRemaining() - 1);
                if (p.getResurrectCooldownTurnsRemaining() > 0) p.setResurrectCooldownTurnsRemaining(p.getResurrectCooldownTurnsRemaining() - 1);
            }
        }
    }
    
    public void flipBoard() {
        boardFlipped = !boardFlipped;
        if (gameController != null) {
            gameController.onBoardFlipped();
        }
        repaint();
    }

    /** Whether the board is currently shown flipped (Black at the bottom). Read-only, for
     *  anything outside this class that wants to render a position the same way the user
     *  is currently viewing it -- e.g. the Game Review window's own board panel. */
    public boolean isBoardFlipped() {
        return boardFlipped;
    }

    public int getLatestStateIndex() {
        return Math.max(0, boardStates.size() - 1);
    }

    void runPendingHistoryNavigation() {
        if (animating) return;
        if (pendingHistoryTargetIndex < 0) return;

        int latest = getLatestStateIndex();
        int targetIndex = Math.max(0, Math.min(latest, pendingHistoryTargetIndex));

        // If target is not the latest, mark viewingPast so we disable moves
        viewingPast = (targetIndex != latest);
        if (targetIndex == currentStateIndex) {
            pendingHistoryTargetIndex = -1;
            return;
        }

        if (targetIndex > currentStateIndex) {
            animateTransition(currentStateIndex, currentStateIndex + 1, this::runPendingHistoryNavigation);
        } else {
            animateTransition(currentStateIndex, currentStateIndex - 1, this::runPendingHistoryNavigation);
        }
    }

    // Take back the last move(s) - permanently removes from history
    // For bot games: takes back 2 moves (player's move + bot's response)
    // For analysis: takes back 1 move
    public void takebackMove() {
        clearEndBadges();
        if (boardStates.size() <= 1) return; // Can't take back from starting position
        resetPremoveState();
        dropSelection();
        if (hintMove != null) { hintMove = null; moveHintFade.show(null); }
        
        int movesToRemove = 1;
        
        // In bot games, take back 2 moves (player + bot) to return to player's turn
        if (isBotGame && boardStates.size() > 2) {
            movesToRemove = 2;
        }
        
        // Remove the last move(s) from history
        for (int i = 0; i < movesToRemove && boardStates.size() > 1; i++) {
            boardStates.remove(boardStates.size() - 1);
            if (stateMoves.size() > boardStates.size()) stateMoves.remove(stateMoves.size() - 1);
            if (moveHistoryFEN.size() > 0) {
                moveHistoryFEN.remove(moveHistoryFEN.size() - 1);
            }
        }
        
        // Also remove from move history panel
        if (gameController != null && gameController.getMoveHistoryPanel() != null) {
            for (int i = 0; i < movesToRemove; i++) {
                gameController.getMoveHistoryPanel().removeLastMove();
            }
        } else if (analysisMode && analysisGame != null && analysisGame.getMoveHistoryPanel() != null) {
            for (int i = 0; i < movesToRemove; i++) {
                analysisGame.getMoveHistoryPanel().removeLastMove();
            }
        }
        
        // Restore to the new latest state
        currentStateIndex = boardStates.size() - 1;
        Piece[][] stateToRestore = boardStates.get(currentStateIndex);
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                board[r][c] = stateToRestore[r][c];
            }
        }
        
        // Update turn
        whiteTurn = (currentStateIndex % 2 == 0);
        // whose turn it is and the en-passant right come from the saved position itself
        restoreTurnStateAt(currentStateIndex);
        viewingPast = false;
        syncMoveClocksFromHistory();
        rebuildPositionCountsFromHistory();
        
        // Clear last move highlight
        lastMoveFromRow = -1;
        lastMoveFromCol = -1;
        lastMoveToRow = -1;
        lastMoveToCol = -1;
        
        // Update UCI moves for bot games
        if (isBotGame && gameController != null) {
            gameController.rebuildUCIMoves();
        }
        if (analysisMode && analysisGame != null) analysisGame.onPositionChanged();

        repaint();
    }
    
    public boolean isBotGame() {
        return isBotGame;
    }

    /** Every piece that's in {@code toState} but nowhere in {@code fromState} goes back on and pops in. */
    void popInReturningPieces(Piece[][] fromState, Piece[][] toState, Piece except) {
        java.util.Set<Piece> before = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (Piece[] row : fromState) for (Piece p : row) if (p != null) before.add(p);
        long now = System.nanoTime();
        boolean any = false;
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                Piece p = toState[r][c];
                if (p == null || p == except || before.contains(p)) continue;
                if (board[r][c] == null) board[r][c] = p;
                popIns.put(p, now);
                any = true;
            }
        }
        if (!any) return;
        if (popInTimer == null) {
            popInTimer = new Timer(AnimationTiming.FRAME_DELAY_MS, e -> {
                long t = System.nanoTime();
                popIns.values().removeIf(t0 -> (t - t0) / 1e6f > POP_IN_MS);
                repaint();
                if (popIns.isEmpty()) ((Timer) e.getSource()).stop();
            });
            popInTimer.setCoalesce(true);
        }
        if (!popInTimer.isRunning()) popInTimer.start();
    }

    /** A piece's size while it pops in: 0 to full with a little overshoot, then settles. */
    float popInScale(Piece p, long now) {
        Long t0 = popIns.get(p);
        if (t0 == null) return 1f;
        float t = Math.min(1f, (now - t0) / 1e6f / POP_IN_MS);
        if (t >= 1f) return 1f;
        double c1 = 1.9, c3 = c1 + 1, u = t - 1;                 // ease-out with a bounce past full size
        return (float) Math.max(0, 1 + c3 * u * u * u + c1 * u * u);
    }

    void playHistoryNavigationSound(Piece[][] fromState, Piece[][] toState,
                                            int fr, int fc, int tr, int tc,
                                            Piece moving, boolean isCastling,
                                            boolean forwardInHistory) {
        if (moving == null) {
            events.publish(GameEvent.moveShown(false, false, false, false));
            return;
        }

        Piece[][] beforeState = forwardInHistory ? fromState : toState;
        Piece[][] afterState = forwardInHistory ? toState : fromState;

        int srcRow = forwardInHistory ? fr : tr;
        int srcCol = forwardInHistory ? fc : tc;
        int dstRow = forwardInHistory ? tr : fr;
        int dstCol = forwardInHistory ? tc : fc;
        Piece movedPiece = beforeState[srcRow][srcCol];
        if (movedPiece == null) movedPiece = moving;

        boolean isCapture = false;
        Piece destBefore = beforeState[dstRow][dstCol];
        if (destBefore != null && destBefore.isWhite() != movedPiece.isWhite()) {
            isCapture = true;
        } else if (movedPiece instanceof Pawn && srcCol != dstCol && destBefore == null) {
            // En passant: destination was empty but enemy pawn disappears from adjacent file.
            Piece epBefore = beforeState[srcRow][dstCol];
            Piece epAfter = afterState[srcRow][dstCol];
            if (epBefore instanceof Pawn && epAfter == null && epBefore.isWhite() != movedPiece.isWhite()) {
                isCapture = true;
            }
        }

        boolean isPromotion = movedPiece instanceof Pawn && !(afterState[dstRow][dstCol] instanceof Pawn);
        boolean check = false;
        try {
            check = kingInCheck(afterState, !movedPiece.isWhite());
        } catch (Exception ignored) {
            check = false;
        }

        events.publish(GameEvent.moveShown(isCapture, isCastling, isPromotion, check));
    }

    /** Highlights the move that led to state {@code idx} (none for the starting position). */
    void highlightMoveInto(int idx) {
        int[] m = null;
        if (idx > 0 && idx < boardStates.size()) {
            try {
                int[] rec = idx < stateMoves.size() ? stateMoves.get(idx) : null;
                m = rec != null ? new int[] {rec[0], rec[1], rec[2], rec[3]}
                        : inferTransitionMove(boardStates.get(idx - 1), boardStates.get(idx));
            } catch (RuntimeException ignored) {
            }
        }
        if (m == null) {
            lastMoveFromRow = lastMoveFromCol = lastMoveToRow = lastMoveToCol = -1;
            repaint();
        } else {
            lastMoveFromRow = -2;                 // (forces the repaint below)
            setLastMoveSquares(m[0], m[1], m[2], m[3]);
        }
    }

    int[] inferTransitionMove(Piece[][] fromState, Piece[][] toState) {
        java.util.ArrayList<int[]> sources = new java.util.ArrayList<>();
        java.util.ArrayList<int[]> targets = new java.util.ArrayList<>();

        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                Piece a = fromState[r][c];
                Piece b = toState[r][c];
                if (piecesEquivalent(a, b)) continue;
                if (a != null) sources.add(new int[] { r, c });
                if (b != null) targets.add(new int[] { r, c });
            }
        }

        // Prefer king move when castling changed multiple squares.
        for (int[] s : sources) {
            Piece sp = fromState[s[0]][s[1]];
            if (!(sp instanceof King)) continue;
            for (int[] t : targets) {
                Piece tp = toState[t[0]][t[1]];
                if (tp instanceof King && piecesEquivalent(sp, tp)) {
                    return new int[] { s[0], s[1], t[0], t[1] };
                }
            }
        }

        // Typical move/capture path.
        if (sources.size() == 1 && targets.size() == 1) {
            int[] s = sources.get(0);
            int[] t = targets.get(0);
            return new int[] { s[0], s[1], t[0], t[1] };
        }

        // Promotion (also with a capture): a pawn leaves, a new piece of its colour lands on
        // the last rank -- the types differ, so the pairing below would never match them.
        for (int[] s : sources) {
            Piece sp = fromState[s[0]][s[1]];
            if (!(sp instanceof Pawn)) continue;
            for (int[] t : targets) {
                Piece tp = toState[t[0]][t[1]];
                if (tp == null || tp instanceof Pawn || tp.isWhite() != sp.isWhite()) continue;
                if ((t[0] == 0 || t[0] == 7) && Math.abs(t[0] - s[0]) == 1 && Math.abs(t[1] - s[1]) <= 1) {
                    return new int[] { s[0], s[1], t[0], t[1] };
                }
            }
        }

        // Relaxed fallback: choose first compatible pair by color/type.
        for (int[] s : sources) {
            Piece sp = fromState[s[0]][s[1]];
            if (sp == null) continue;
            for (int[] t : targets) {
                Piece tp = toState[t[0]][t[1]];
                if (tp == null) continue;
                if (piecesEquivalent(sp, tp)) {
                    return new int[] { s[0], s[1], t[0], t[1] };
                }
            }
        }
        return null;
    }

    boolean piecesEquivalent(Piece a, Piece b) {
        if (a == b) return true;
        if (a == null || b == null) return false;
        return a.isWhite() == b.isWhite() && a.getClass() == b.getClass();
    }

    float easeOutCubic(float t) {
        float inv = 1f - Math.max(0f, Math.min(1f, t));
        return 1f - inv * inv * inv;
    }

    // Easing function for smooth animation (ease-in-out cubic)
    double easeInOutCubic(double t) {
        if (t < 0.5) {
            return 4 * t * t * t;
        } else {
            double f = (2 * t) - 2;
            return 0.5 * f * f * f + 1;
        }
    }
    
    // Easing function for bouncy effect (ease-out-back)
    double easeOutBack(double t) {
        double c1 = 1.70158;
        double c3 = c1 + 1;
        return 1 + c3 * Math.pow(t - 1, 3) + c1 * Math.pow(t - 1, 2);
    }
    
    // â”€â”€â”€ instant (drag-drop) â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€
    void executeInstant(int fromRow, int fromCol, int toRow, int toCol) {
        if (isCastle960(fromRow, fromCol, toRow, toCol)) { executeCastle960(fromRow, fromCol, toCol); return; }
        Piece movingPiece = board[fromRow][fromCol];
        if (!completingBomberCapture
                && shouldAnimateBomberCapture(movingPiece, toRow, toCol)) {
            startBomberCaptureAnimation(movingPiece, fromRow, fromCol, toRow, toCol);
            return;
        }
        SpellSnapshot spellSnapshot = isSpellChessMode() ? createSpellSnapshot() : null;

        Piece[][] boardBeforeMove = new Piece[8][8];
        for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) boardBeforeMove[r][c] = board[r][c];

        Piece capturedPiece = board[toRow][toCol];

        // en passant
        boolean isEnPassant = false;
        if (movingPiece instanceof Pawn && board[toRow][toCol] == null && Math.abs(toCol - fromCol) == 1) {
            capturedPiece = board[fromRow][toCol];
            board[fromRow][toCol] = null;
            isEnPassant = true;
        }

        // castling â€“ move rook instantly
        boolean isCastling = movingPiece instanceof King && Math.abs(toCol - fromCol) == 2;
        if (isCastling) {
            int rookCol = (toCol == 6) ? 7 : 0;
            int newRookCol = (toCol == 6) ? 5 : 3;
            board[fromRow][newRookCol] = board[fromRow][rookCol];
            board[fromRow][rookCol] = null;
            if (board[fromRow][newRookCol] instanceof Rook)
                ((Rook) board[fromRow][newRookCol]).setMoved(true);
        }

        board[fromRow][fromCol] = null;
        board[toRow][toCol]     = movingPiece;

        if (movingPiece instanceof King) ((King) movingPiece).setMoved(true);
        if (movingPiece instanceof Rook) ((Rook) movingPiece).setMoved(true);
        maybeBreakShieldOnMove(movingPiece);

        boolean bombTriggered = isSpellChessMode() && movingPiece instanceof Rook
                && capturedPiece != null && movingPiece.getBombRookTurnsRemaining() > 0;
        if (!applyBombExplosionIfNeeded(movingPiece, capturedPiece, toRow, toCol)) {
            for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) board[r][c] = boardBeforeMove[r][c];
            if (spellSnapshot != null) restoreSpellSnapshot(spellSnapshot);
            bomberConsumePending = false;
            bomberConsumeSideWhite = false;
            endermanConsumePending = false;
            endermanConsumeSideWhite = false;
            setCursor(Cursor.getDefaultCursor());
            repaint();
            return;
        }
        if (!applyAtomicExplosionIfNeeded(movingPiece, capturedPiece, toRow, toCol)) {
            for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) board[r][c] = boardBeforeMove[r][c];
            if (spellSnapshot != null) restoreSpellSnapshot(spellSnapshot);
            bomberConsumePending = false;
            bomberConsumeSideWhite = false;
            endermanConsumePending = false;
            endermanConsumeSideWhite = false;
            setCursor(Cursor.getDefaultCursor());
            repaint();
            return;
        }
        if (bombTriggered) capturedPiece = null;

        String promotionSymbol = handlePromotion(movingPiece, fromRow, fromCol, toRow, toCol);

        commitMove(movingPiece, fromRow, fromCol, toRow, toCol, boardBeforeMove,
                   capturedPiece, isCastling, isEnPassant, promotionSymbol);

        setCursor(Cursor.getDefaultCursor());
        repaint();
    }

    boolean isBomberCaptureSourcePiece(Piece piece, int row, int col) {
        BomberCaptureFx fx = bomberCaptureFx;
        return fx != null && fx.rook == piece && fx.fromRow == row && fx.fromCol == col;
    }

    void maybeBreakShieldOnMove(Piece movingPiece) {
        if (!isSpellChessMode()) return;
        if (!spellShieldBreaksOnMove) return;
        if (movingPiece != null && movingPiece.getShieldedTurnsRemaining() > 0) {
            int[] pos = findPiecePosition(movingPiece);
            if (pos != null) onShieldRemoved(movingPiece, pos[0], pos[1]);
            movingPiece.setShieldedTurnsRemaining(0);
        }
    }

    /** Handles pawn promotion dialog; returns the symbol string (or ""). */
    /**
     * Atomic: a pawn that promotes by capturing goes up in its own blast, so there's no
     * new piece to put down. (The board used to put the queen back after the blast.)
     */
    boolean promotingPawnBlownUp(int row, int col) {
        return isAtomicMode() && board[row][col] == null;
    }

    /** Puts the promoted piece on (row, col), unless the pawn was blown up (see above). */
    void placePromotion(int row, int col, Piece promoted) {
        if (!promotingPawnBlownUp(row, col)) board[row][col] = promoted;
    }

    String handlePromotion(Piece movingPiece, int fromRow, int fromCol, int toRow, int toCol) {
        if (!(movingPiece instanceof Pawn)) return "";
        ((Pawn) movingPiece).onMove(fromRow, fromCol, toRow, toCol);
        if ((movingPiece.isWhite() && toRow == 0) || (!movingPiece.isWhite() && toRow == 7)) {
            if (premovePromotionSymbol != null) {          // a premove: chosen when it was queued
                String sym = premovePromotionSymbol;
                premovePromotionSymbol = null;
                Piece promoted = promotionPiece(sym, movingPiece.isWhite());
                placePromotion(toRow, toCol, promoted);
                return promoted instanceof Queen ? "Q" : sym;
            }
            if (autoQueenEnabled || promotingPawnBlownUp(toRow, toCol)) {   // (blown up: nothing to pick)
                placePromotion(toRow, toCol, new Queen(movingPiece.isWhite()));
                return "Q";
            }
            String symbol = showPromotionPicker(movingPiece.isWhite(), toRow, toCol);
            if (symbol == null || symbol.isEmpty()) symbol = "Q";
            switch (symbol) {
                case "R": placePromotion(toRow, toCol, new Rook(movingPiece.isWhite()));   return "R";
                case "B": placePromotion(toRow, toCol, new Bishop(movingPiece.isWhite())); return "B";
                case "N": placePromotion(toRow, toCol, new Knight(movingPiece.isWhite())); return "N";
                default:  placePromotion(toRow, toCol, new Queen(movingPiece.isWhite()));  return "Q";
            }
        }
        return "";
    }

    String showPromotionPicker(boolean whitePiece, int promotionRow, int promotionCol) {
        final String[] picked = { "Q" };
        Window owner = SwingUtilities.getWindowAncestor(this);
        JDialog dialog = new BigPopup.InDialog(owner, "Pawn Promotion", Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setUndecorated(true);
        dialog.getRootPane().putClientProperty(PopupSound.SILENT, Boolean.TRUE);   // part of the move, not a popup
        // the dark card with the four pieces stacked, the queen over the square
        ((BigPopup.InDialog) dialog).fullBleed = true;
        // quick: the column unrolls from the square (no big pop), the pieces a beat apart
        ((BigPopup.InDialog) dialog).instantOpen = true;
        ((BigPopup.InDialog) dialog).noShadow = true;
        int[] padRef = {0};
        boolean[] downRef = {true};
        JPanel holder = new JPanel(new GridLayout(4, 1, 0, 0)) {
            final PopKit.Intro intro = new PopKit.Intro(this, 700);

            /** How much of the column is unrolled (from the square's end). */
            private java.awt.Shape reveal() {
                float p = PopKit.out(PopKit.clamp(intro.peek() / 170f));
                int h = Math.round(getHeight() * p);
                return downRef[0] ? new Rectangle(0, 0, getWidth(), h) : new Rectangle(0, getHeight() - h, getWidth(), h);
            }

            @Override protected void paintComponent(Graphics g0) {
                intro.ms();
                Graphics2D g2 = (Graphics2D) g0.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.clip(reveal());
                float a = padRef[0] * 4f;
                g2.setColor(new Color(35, 34, 40));
                g2.fill(new java.awt.geom.RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), a, a));
                g2.setColor(new Color(255, 255, 255, 22));
                g2.draw(new java.awt.geom.RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1, getHeight() - 1, a, a));
                g2.dispose();
            }

            @Override protected void paintChildren(Graphics g0) {
                Graphics2D g2 = (Graphics2D) g0.create();
                g2.clip(reveal());
                Component[] kids = getComponents();
                Object chosen = getClientProperty("chosen");
                for (int i = 0; i < kids.length; i++) {
                    Component c = kids[i];
                    int order = downRef[0] ? i : kids.length - 1 - i;
                    float p = PopKit.clamp((intro.peek() - order * 30f) / 150f);
                    if (p <= 0f) continue;
                    Graphics2D cg = (Graphics2D) g2.create();
                    cg.clip(c.getBounds());
                    float sc = 0.8f + 0.2f * PopKit.back(p, 2f);
                    float mx = c.getX() + c.getWidth() / 2f, my = c.getY() + c.getHeight() / 2f;
                    cg.translate(mx, my);
                    cg.scale(sc, sc);
                    cg.translate(-mx, -my);
                    float alpha = PopKit.clamp(p * 1.6f) * (chosen != null && chosen != c ? 0.35f : 1f);
                    if (alpha < 1f) cg.setComposite(AlphaComposite.SrcOver.derive(alpha));
                    super.paintChildren(cg);              // (Swing's own child painting, clipped to this one)
                    cg.dispose();
                }
                g2.dispose();
            }
        };
        holder.setOpaque(false);
        int displayRow = boardFlipped ? (7 - promotionRow) : promotionRow;
        int displayCol = boardFlipped ? (7 - promotionCol) : promotionCol;
        // the board is drawn scaled to fit its space: the picker matches the real squares
        double scale = renderScale();
        int tile = Math.max(40, (int) Math.round(SQUARE_SIZE * scale));
        int squareX = (int) Math.round(displayCol * SQUARE_SIZE * scale);
        int squareY = (int) Math.round(displayRow * SQUARE_SIZE * scale);
        Point screenPoint = getLocationOnScreen();
        int pad = Math.max(4, Math.round(tile * 0.09f)), gap = Math.max(3, Math.round(tile * 0.06f));
        padRef[0] = pad;
        ((GridLayout) holder.getLayout()).setVgap(gap);
        holder.setBorder(BorderFactory.createEmptyBorder(pad, pad, pad, pad));
        int panelHeight = tile * 4 + 2 * pad + 3 * gap;
        Rectangle screenBounds = getGraphicsConfiguration().getBounds();
        Insets insets = Toolkit.getDefaultToolkit().getScreenInsets(getGraphicsConfiguration());
        int screenTop = screenBounds.y + insets.top;
        int screenBottom = screenBounds.y + screenBounds.height - insets.bottom;
        int squareScreenY = screenPoint.y + squareY;
        boolean openDown = (squareScreenY + panelHeight <= screenBottom);
        downRef[0] = openDown;

        if (openDown) {
            holder.add(createPromotionOptionButton(new Queen(whitePiece), "Q", dialog, picked, tile));
            holder.add(createPromotionOptionButton(new Knight(whitePiece), "N", dialog, picked, tile));
            holder.add(createPromotionOptionButton(new Rook(whitePiece), "R", dialog, picked, tile));
            holder.add(createPromotionOptionButton(new Bishop(whitePiece), "B", dialog, picked, tile));
        } else {
            // Flip upward so the queen still overlaps the promotion square.
            holder.add(createPromotionOptionButton(new Bishop(whitePiece), "B", dialog, picked, tile));
            holder.add(createPromotionOptionButton(new Rook(whitePiece), "R", dialog, picked, tile));
            holder.add(createPromotionOptionButton(new Knight(whitePiece), "N", dialog, picked, tile));
            holder.add(createPromotionOptionButton(new Queen(whitePiece), "Q", dialog, picked, tile));
        }

        dialog.setContentPane(holder);
        dialog.pack();
        dialog.setResizable(false);
        try {
            dialog.setShape(new java.awt.geom.RoundRectangle2D.Float(0, 0, dialog.getWidth(), dialog.getHeight(), pad * 4f, pad * 4f));
        } catch (Exception ignored) {
        }

        dialog.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "promotionEscape");
        dialog.getRootPane().getActionMap().put("promotionEscape", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                dialog.dispose();
            }
        });

        int dialogX = screenPoint.x + squareX - pad;
        int dialogY = openDown ? squareScreenY - pad : (squareScreenY + tile + pad - dialog.getHeight());
        if (dialogY < screenTop) dialogY = screenTop;
        if (dialogY + dialog.getHeight() > screenBottom) dialogY = Math.max(screenTop, screenBottom - dialog.getHeight());
        dialog.setLocation(dialogX, dialogY);
        // drawn inside the game window, right over the square (not a separate window)
        ((BigPopup.InDialog) dialog).inPlace = true;
        dialog.setVisible(true);
        return picked[0];
    }

    JButton createPromotionOptionButton(Piece piece, String symbol, JDialog dialog, String[] picked, int tileSize) {
        JButton btn = new JButton() {
            boolean hover;
            {
                setPreferredSize(new Dimension(tileSize, tileSize));
                setMinimumSize(new Dimension(tileSize, tileSize));
                setMaximumSize(new Dimension(tileSize, tileSize));
                setFocusPainted(false);
                setBorderPainted(false);
                setContentAreaFilled(false);
                setOpaque(true);
                setBackground(new Color(244, 244, 244));
                setCursor(new Cursor(Cursor.HAND_CURSOR));
                addMouseListener(new MouseAdapter() {
                    @Override
                    public void mouseEntered(MouseEvent e) {
                        hover = true;
                        repaint();
                    }
                    @Override
                    public void mouseExited(MouseEvent e) {
                        hover = false;
                        repaint();
                    }
                });
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                // a rounded dark tile; the one under the mouse lights up in the board's gold
                float a = getWidth() * 0.36f;
                java.awt.geom.RoundRectangle2D r = new java.awt.geom.RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), a, a);
                g2.setColor(hover ? new Color(60, 58, 70) : new Color(46, 45, 53));
                g2.fill(r);
                if (hover) {
                    float sw = Math.max(2f, getWidth() * 0.04f);
                    g2.setColor(new Color(226, 170, 22));
                    g2.setStroke(new BasicStroke(sw));
                    g2.draw(new java.awt.geom.RoundRectangle2D.Float(sw / 2, sw / 2, getWidth() - sw, getHeight() - sw, a, a));
                }

                if (getParent() instanceof JComponent && ((JComponent) getParent()).getClientProperty("chosen") == this) {
                    g2.setColor(new Color(226, 170, 22));
                    g2.fill(r);
                }
                Graphics2D gp = (Graphics2D) g2.create();
                if (hover) gp.translate(0, -Math.max(2, getHeight() * 0.04));     // the piece lifts a touch
                int target = Math.min(getWidth(), getHeight()) - 16;
                double scale = Math.max(0.55, target / 70.0);
                int px = (int) ((getWidth() - (70 * scale)) / 2.0);
                int py = (int) ((getHeight() - (70 * scale)) / 2.0);
                gp.translate(px, py);
                gp.scale(scale, scale);
                piece.draw(gp, 0, 0);
                gp.dispose();

                g2.dispose();
            }
        };
        btn.setOpaque(false);
        btn.addActionListener(e -> {
            picked[0] = symbol;
            // that tile flashes gold, the others fade, then the column goes
            if (btn.getParent() instanceof JComponent) {
                ((JComponent) btn.getParent()).putClientProperty("chosen", btn);
                btn.getParent().repaint();
            }
            Timer t = new Timer(120, ev -> dialog.dispose());
            t.setRepeats(false);
            t.start();
        });
        return btn;
    }

    /** Everything that happens after the piece is on the board: notation, turn, save, endgame. */
    void commitMove(Piece movingPiece, int fromRow, int fromCol, int toRow, int toCol,
                            Piece[][] boardBeforeMove, Piece capturedPiece,
                            boolean isCastling, boolean isEnPassant, String promotionSymbol) {
        committedMoveCount++;
        if (hintMove != null) { hintMove = null; moveHintFade.show(null); }   // the hint was for the position before this move
        commitMoveInner(movingPiece, fromRow, fromCol, toRow, toCol, boardBeforeMove,
                capturedPiece, isCastling, isEnPassant, promotionSymbol);
        afterMoveCommitted();
    }

    void commitMoveInner(Piece movingPiece, int fromRow, int fromCol, int toRow, int toCol,
                            Piece[][] boardBeforeMove, Piece capturedPiece,
                            boolean isCastling, boolean isEnPassant, String promotionSymbol) {
        // remembered with the position this move leads to (see stateMoves)
        char promo = promotionSymbol == null || promotionSymbol.isEmpty() ? 0
                : Character.toLowerCase(promotionSymbol.charAt(0));
        pendingMove = new int[] {fromRow, fromCol, toRow, toCol, promo};
        if (gameController != null && gameController.getMoveHistoryPanel() != null) {
            String notation = MoveNotation.getMoveNotation(
                    movingPiece, fromRow, fromCol, toRow, toCol,
                    boardBeforeMove, capturedPiece != null, isCastling, isEnPassant);
            if (!promotionSymbol.isEmpty())
                notation = MoveNotation.addPromotion(notation, promotionSymbol);
            notation = markKingBlownUp(notation, generateFEN(), isAtomicMode());
            gameController.getMoveHistoryPanel().addMove(notation, whiteTurn);
        } else if (analysisMode && analysisGame != null) {
            // The analysis screen keeps a variation tree rather than a flat list, so it
            // takes the notation and decides for itself whether this move continues a
            // line or starts a new branch.
            String notation = MoveNotation.getMoveNotation(
                    movingPiece, fromRow, fromCol, toRow, toCol,
                    boardBeforeMove, capturedPiece != null, isCastling, isEnPassant);
            if (!promotionSymbol.isEmpty())
                notation = MoveNotation.addPromotion(notation, promotionSymbol);
            analysisGame.onMovePlayed(notation);
        }

        // online send
        if (gameController != null)
            gameController.onLocalMove(fromRow, fromCol, toRow, toCol, promotionSymbol);

        // special moves by a human player in a real game count towards achievements
        if (gameController != null && !analysisMode && (!isBotGame || movingPiece.isWhite() == playerIsWhite)) {
            try {
                Achievements.onSpecialMove(gameController.isOnlineMode(), isEnPassant,
                        isCastling && toCol < fromCol, promotionSymbol);
            } catch (Exception ignored) { }
        }

        if (capturedPiece != null) {
            addCapturedPieceToOwner(capturedPiece.isWhite(), capturedPiece);
            // the taken piece floats up and fades away (en passant: from the pawn's own square)
            playCaptureFx(capturedPiece, isEnPassant ? fromRow : toRow, toCol, board[toRow][toCol], toRow, toCol);   // (the promoted piece, after a promotion)
        }

        if (isSpellChessMode() && movingPiece instanceof Zoglin) {
            movingPiece.incrementZoglinMoveCount();
            if (movingPiece.getZoglinMoveCount() >= 4 && board[toRow][toCol] == movingPiece) {
                board[toRow][toCol] = null;
            }
        }

        if (isSpellChessMode() && bomberConsumePending && movingPiece instanceof Rook
                && movingPiece.isWhite() == bomberConsumeSideWhite) {
            PlayerState caster = getPlayerState(bomberConsumeSideWhite);
            caster.setElixir(caster.getElixir() - BOMBER_COST);
            if (gameController != null) {
                gameController.onBoardSpellCastResolved(SpellManager.BOMBER, bomberConsumeSideWhite);
            }
            bomberConsumePending = false;
            bomberConsumeSideWhite = false;
        }
        if (isSpellChessMode() && endermanConsumePending && movingPiece.isWhite() == endermanConsumeSideWhite) {
            PlayerState caster = getPlayerState(endermanConsumeSideWhite);
            caster.setElixir(caster.getElixir() - ENDERMAN_COST);
            if (!completingEndermanTeleport && gameController != null) {
                gameController.onBoardSpellCastResolved(SpellManager.ENDERMAN, endermanConsumeSideWhite);
            }
            endermanConsumePending = false;
            endermanConsumeSideWhite = false;
        }
        if (endermanPhaseActive || pendingEndermanPiecePick) {
            clearEndermanState(false);
        }

        // clear en-passant flags
        for (int r = 0; r < 8; r++)
            for (int c = 0; c < 8; c++)
                if (board[r][c] instanceof Pawn && board[r][c].isWhite() != whiteTurn)
                    ((Pawn) board[r][c]).clearJustMovedTwo();
        // ...and mark a pawn that just went two squares, whoever moved it. Your own moves
        // already did this on the way in, but the bot's and an online opponent's arrive
        // through other doors -- without this, their two-square pushes could never be
        // taken en passant.
        if (movingPiece instanceof Pawn) {
            ((Pawn) movingPiece).onMove(fromRow, fromCol, toRow, toCol);
        }

        lastMoveFromRow = fromRow; lastMoveFromCol = fromCol;
        lastMoveToRow   = toRow;   lastMoveToCol   = toCol;

        if (isAtomicMode()) {
            King whiteKing = findKing(true);
            King blackKing = findKing(false);
            if (whiteKing == null || blackKing == null) {
                if (gameController != null) gameController.stopTimer();
                saveBoardState();
                recordCurrentPosition();
                setInputEnabled(false);

                // your own king went up in your own explosion: you lose (even if theirs went too)
                boolean moverWhite = movingPiece.isWhite();
                boolean moverKingGone = moverWhite ? whiteKing == null : blackKing == null;
                String msg;
                if (moverKingGone) {
                    String mover = moverWhite ? "White" : "Black";
                    String winner = moverWhite ? "Black" : "White";
                    msg = winner + " wins: " + mover + " blew up their own king.";
                } else {
                    String winner = (whiteKing != null) ? "White" : "Black";
                    msg = winner + " wins by atomic explosion.";
                }
                // the result shows 1.5 s later, so the blast can be seen first
                final String result = msg;
                Timer later = new Timer(ATOMIC_RESULT_DELAY_MS, ev -> {
                    if (!isShowing()) return;            // left the game meanwhile
                    if (gameController != null) {
                        gameController.showInGameInfoPopup("King Captured", result);
                    } else {
                        GameDialogs.info(Board.this, "Game over", result);
                    }
                });
                later.setRepeats(false);
                later.start();
                return;
            }
        }

        if ((fogOfWarEnabled || isSpellChessMode() || isDuckChessMode()) && capturedPiece instanceof King) {
            if (gameController != null) gameController.stopTimer();
            saveBoardState();
            recordCurrentPosition();
            setInputEnabled(false);
            String winner = movingPiece.isWhite() ? "White" : "Black";
            if (gameController != null) {
                gameController.showInGameInfoPopup("King Captured", winner + " wins by capturing the king.");
            } else {
                GameDialogs.info(Board.this, "Game over", String.valueOf(winner + " wins by capturing the king."));
            }
            return;
        }

        if (isKingOfTheHillMode()) {
            int[] whiteKingPos = findKingPosition(true);
            int[] blackKingPos = findKingPosition(false);
            boolean whiteInCenter = whiteKingPos != null && isCenterSquareForKingHill(whiteKingPos[0], whiteKingPos[1]);
            boolean blackInCenter = blackKingPos != null && isCenterSquareForKingHill(blackKingPos[0], blackKingPos[1]);
            if (whiteInCenter || blackInCenter) {
                if (gameController != null) gameController.stopTimer();
                saveBoardState();
                recordCurrentPosition();
                setInputEnabled(false);

                if (whiteInCenter && blackInCenter) {
                    if (gameController != null) {
                        gameController.showInGameInfoPopup("King of the Hill", "Both kings reached the hill. Draw.");
                    } else {
                        GameDialogs.info(Board.this, "Game over", String.valueOf("Both kings reached the hill. Draw."));
                    }
                    return;
                }

                String winner = whiteInCenter ? "White" : "Black";
                String msg = winner + " has won the race!";
                if (gameController != null) {
                    gameController.showInGameInfoPopup("King of the Hill", msg);
                } else {
                    GameDialogs.info(Board.this, "Game over", String.valueOf(msg));
                }
                return;
            }
        }

        boolean isPawnMove = movingPiece instanceof Pawn;
        if (isPawnMove || capturedPiece != null) {
            halfmoveClock = 0;
        } else {
            halfmoveClock++;
        }
        if (!whiteTurn) {
            fullmoveNumber++;
        }

        if (isDuckChessMode()) {
            if (!completingEndermanTeleport) {
                events.publish(GameEvent.move(capturedPiece != null, isCastling, !promotionSymbol.isEmpty(), false));
            }
            beginDuckPlacementPhase();
            return;
        }

        whiteTurn = !whiteTurn;
        processSpellTurnStart(whiteTurn);
        if (autoFlipEnabled) {
            boardFlipped = !boardFlipped;
        }
        saveBoardState();
        recordCurrentPosition();
        boolean givesCheck = !fogOfWarEnabled && kingInCheck(board, whiteTurn);
        cachedWhiteInCheck = givesCheck && whiteTurn;
        cachedBlackInCheck = givesCheck && !whiteTurn;
        lastCheckEvalMs = System.currentTimeMillis();
        if (!completingEndermanTeleport) {
            events.publish(GameEvent.move(capturedPiece != null, isCastling, !promotionSymbol.isEmpty(), givesCheck));
        }
        if (isThreeCheckMode() && givesCheck) {
            boolean checkingSideWhite = !whiteTurn;
            if (checkingSideWhite) {
                whiteChecksDelivered++;
            } else {
                blackChecksDelivered++;
            }
            int checksDelivered = checkingSideWhite ? whiteChecksDelivered : blackChecksDelivered;
            int[] checkedKingPos = findKingPosition(whiteTurn);
            if (checkedKingPos != null) {
                Color orange = new Color(255, 166, 58);
                Color red = new Color(232, 66, 66);
                if (checksDelivered == 1) {
                    startCheckFlashSequence(checkedKingPos[0], checkedKingPos[1], orange, red);
                } else if (checksDelivered == 2) {
                    startCheckFlashSequence(checkedKingPos[0], checkedKingPos[1], red, red);
                }
            }
            if (checksDelivered >= ThreeCheckRules.LIMIT) {
                stopThreeCheckRingTimer();
                if (gameController != null) gameController.stopTimer();
                setInputEnabled(false);
                if (gameController != null && gameController.getMoveHistoryPanel() != null) {
                    gameController.getMoveHistoryPanel().updateLastMove("#");
                }
                int[] explodedKingPos = findKingPosition(whiteTurn);
                Piece explodedKing = null;
                if (explodedKingPos != null) {
                    explodedKing = board[explodedKingPos[0]][explodedKingPos[1]];
                    if (explodedKing != null) {
                        events.publish(GameEvent.of(GameEvent.Kind.THIRD_CHECK));     // fuse, then the crash
                        startPieceExplosionFx(explodedKing, explodedKingPos[0], explodedKingPos[1], "");
                    }
                }
                String winner = checkingSideWhite ? "White" : "Black";
                String message = winner + " wins by giving 3 checks.";
                Runnable showResult = () -> {
                    if (gameController != null) {
                        gameController.showInGameInfoPopup("Three-check", message);
                    } else {
                        GameDialogs.info(Board.this, "Game over", String.valueOf(message));
                    }
                    repaint();
                };
                if (explodedKing != null) {
                    // the king stays out of sight while it blows up, fades back in once the
                    // explosion is over, and the end-of-game badges play at that same moment
                    threeCheckFadeKing = explodedKing;
                    threeCheckFadeStartMs = 0L;
                    clearWashAfterBadges = true;      // the pale wash goes once the 3+ badge has landed
                    final Piece fadeKing = explodedKing;
                    final int kingRow = explodedKingPos[0], kingCol = explodedKingPos[1];
                    Timer delay = new Timer((int) getTotalPieceExplosionDurationMs() + THREE_CHECK_RESULT_EXTRA_DELAY_MS, ev -> {
                        ((Timer) ev.getSource()).stop();
                        // the shatter takes the piece off the board: put the king back to fade in
                        if (inBounds(kingRow, kingCol) && board[kingRow][kingCol] == null) {
                            board[kingRow][kingCol] = fadeKing;
                        }
                        threeCheckFadeStartMs = System.currentTimeMillis();
                        Timer fade = new Timer(AnimationTiming.FRAME_DELAY_MS, null);
                        fade.setCoalesce(true);
                        fade.addActionListener(fe -> {
                            repaint();
                            if (threeCheckFadeKing == null
                                    || System.currentTimeMillis() - threeCheckFadeStartMs > THREE_CHECK_KING_FADE_MS + 40) {
                                ((Timer) fe.getSource()).stop();
                            }
                        });
                        fade.start();
                        // the red square and 3+ come in together with the king (same moment)
                        showResult.run();
                    });
                    delay.setRepeats(false);
                    delay.start();
                } else {
                    showResult.run();
                }
                return;
            }
        }
        // opening name (always refresh; unknown openings should not remain "Start Position")
        if (gameController != null && gameController.getOpeningDetector() != null &&
                gameController.getOpeningNamePanel() != null) {
            String name = gameController.getOpeningDetector().getOpeningName(generateFEN());
            gameController.getOpeningNamePanel().setOpeningName(name);
        }

        if (analysisMode && analysisGame != null) analysisGame.onPositionChanged();

        // endgame
        // NOTE: the turn is handed over at the END of this method, once the endgame
        // checks below have run. There used to be a second switchTurn() call here as
        // well, which flipped the turn twice per move: the clock stayed on whoever
        // moved first, and a bot opponent kept concluding it was not its turn and
        // silently doing nothing.
        ArrayList<int[]> nextMoves = getActiveLegalMoves(whiteTurn);
        if (nextMoves.isEmpty()) {
            if (gameController != null) gameController.stopTimer();
            if (kingInCheck(board, whiteTurn)) {
                if (gameController != null && gameController.getMoveHistoryPanel() != null)
                    gameController.getMoveHistoryPanel().updateLastMove("#");
                
                // Find and rotate the checkmated king
                for (int r = 0; r < 8; r++) {
                    for (int c = 0; c < 8; c++) {
                        if (board[r][c] instanceof King && board[r][c].isWhite() == whiteTurn) {
                            rotateCheckmatedKing(r, c);
                            break;
                        }
                    }
                }

                // Play the checkmate celebration sound

                
                // Show the custom image popup after a short delay (let the king rotate first)
                boolean whiteWins = !whiteTurn;
                if (gameController != null) {
                    gameController.recordBoardWin(whiteWins);
                }

                // Play case-based sound and keep handle to stop it
                // (not in analysis or a review: there the mate is just another position)
                if (!analysisMode) events.publish(GameEvent.checkmate(whiteWins));
                SoundManager.SoundHandle checkmateSound = sounds.takeCheckmateSound();

                // Start celebration animation
                if (whiteWins) {
                    startConfetti();
                } else {
                    startPoopRain();
                }

                // Show popup after short delay so king rotation plays first
                Timer popupDelay = new Timer(600, ev -> showCheckmatePopup(whiteWins, checkmateSound));
                popupDelay.setRepeats(false);
                popupDelay.start();
            } else {
                if (gameController != null) {
                    gameController.showInGameInfoPopup("Draw", "Stalemate! Game is a draw.");
                } else {
                    GameDialogs.info(Board.this, "Game over", String.valueOf("Stalemate! Game is a draw."));
                }
            }
            return;
        } else if (!fogOfWarEnabled && kingInCheck(board, whiteTurn)) {
            if (gameController != null && gameController.getMoveHistoryPanel() != null)
                gameController.getMoveHistoryPanel().updateLastMove("+");
        }

        if (!nextMoves.isEmpty()) {
            String drawReason = getAutomaticDrawReason();
            if (drawReason != null) {
                if (gameController != null) gameController.stopTimer();
                if (gameController != null) {
                    gameController.showInGameInfoPopup("Draw", drawReason);
                } else {
                    GameDialogs.info(Board.this, "Game over", String.valueOf(drawReason));
                }
                return;
            }
        }
        if (gameController != null) gameController.switchTurn();
    }

    public void finishSpellCastTurn() {
        halfmoveClock++;
        if (!whiteTurn) fullmoveNumber++;

        whiteTurn = !whiteTurn;
        processSpellTurnStart(whiteTurn);
        if (autoFlipEnabled) boardFlipped = !boardFlipped;

        saveBoardState();
        recordCurrentPosition();

        if (analysisMode && analysisGame != null) analysisGame.onPositionChanged();

        ArrayList<int[]> nextMoves = getActiveLegalMoves(whiteTurn);
        if (nextMoves.isEmpty()) {
            if (gameController != null) gameController.stopTimer();
            if (kingInCheck(board, whiteTurn)) {
                if (gameController != null && gameController.getMoveHistoryPanel() != null)
                    gameController.getMoveHistoryPanel().updateLastMove("#");
            } else {
                if (gameController != null) {
                    gameController.showInGameInfoPopup("Draw", "Stalemate! Game is a draw.");
                } else {
                    GameDialogs.info(Board.this, "Game over", String.valueOf("Stalemate! Game is a draw."));
                }
            }
            repaint();
            return;
        }
        if (gameController != null) gameController.switchTurn();
        repaint();
    }

    // Apply a move from the bot (no user input needed)
    public void applyBotMove(int fromRow, int fromCol, int toRow, int toCol) {
        applyBotMove(fromRow, fromCol, toRow, toCol, 0);
    }

    void applyBotMove(int fromRow, int fromCol, int toRow, int toCol, int attempt) {
        if (fromRow < 0 || fromRow > 7 || fromCol < 0 || fromCol > 7) return;
        if (toRow < 0 || toRow > 7 || toCol < 0 || toCol > 7) return;
        // Something is still moving on the board (e.g. you were stepping through the
        // game's history): wait for it instead of losing the bot's move.
        if (animating || isDuckPlacementAnimating()) {
            if (attempt < 400) {
                pendingHistoryTargetIndex = -1;
                Timer retry = new Timer(15, e -> applyBotMove(fromRow, fromCol, toRow, toCol, attempt + 1));
                retry.setRepeats(false);
                retry.start();
            }
            return;
        }
        if (viewingPast) snapToLatestPosition();   // the move is played on the live position
        
        Piece movingPiece = board[fromRow][fromCol];
        SpellSnapshot spellSnapshot = isSpellChessMode() ? createSpellSnapshot() : null;
        if (movingPiece == null || movingPiece.isWhite() != whiteTurn) return;
        
        // Verify it's a legal move
        ArrayList<int[]> legalMoves = getActiveLegalMoves(whiteTurn);
        
        boolean moveLegal = false;
        for (int[] m : legalMoves) {
            if (m[0] == fromRow && m[1] == fromCol && m[2] == toRow && m[3] == toCol) {
                moveLegal = true;
                break;
            }
        }
        
        if (!moveLegal) return;
        if (isCastle960(fromRow, fromCol, toRow, toCol)) { executeCastle960(fromRow, fromCol, toCol); return; }
        
        // Save board state before move for notation
        Piece[][] boardBeforeMove = new Piece[8][8];
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                boardBeforeMove[r][c] = board[r][c];
            }
        }
        
        Piece capturedPiece = board[toRow][toCol];
        
        // Handle en passant
        boolean isEnPassant = false;
        if (movingPiece instanceof Pawn && board[toRow][toCol] == null && 
            Math.abs(toCol - fromCol) == 1) {
            capturedPiece = board[fromRow][toCol];
            board[fromRow][toCol] = null;
            isEnPassant = true;
        }
        
        boolean isCastling = movingPiece instanceof King && Math.abs(toCol - fromCol) == 2;
        
        animPiece = movingPiece;
        animating = true;
        board[fromRow][fromCol] = null;
        
        if (isCastling) {
            int rookCol = (toCol == 6) ? 7 : 0;
            animRook = board[fromRow][rookCol];
            board[fromRow][rookCol] = null;
        }
        
        final Piece[] capturedHolder = new Piece[]{capturedPiece};
        final boolean fEnPassant = isEnPassant;
        final boolean fCastling = isCastling;
        
        animateMove(movingPiece, fromRow, fromCol, toRow, toCol, isCastling, () -> {
            board[toRow][toCol] = movingPiece;
            
            if (fCastling) {
                int newRookCol = (toCol == 6) ? 5 : 3;
                board[fromRow][newRookCol] = animRook;
                ((Rook) animRook).setMoved(true);
                animRook = null;
            }
            
            if (movingPiece instanceof King) ((King) movingPiece).setMoved(true);
            if (movingPiece instanceof Rook) ((Rook) movingPiece).setMoved(true);
            maybeBreakShieldOnMove(movingPiece);

            boolean bombTriggered = isSpellChessMode() && movingPiece instanceof Rook
                    && capturedHolder[0] != null && movingPiece.getBombRookTurnsRemaining() > 0;
            if (!applyBombExplosionIfNeeded(movingPiece, capturedHolder[0], toRow, toCol)) {
                for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) board[r][c] = boardBeforeMove[r][c];
                if (spellSnapshot != null) restoreSpellSnapshot(spellSnapshot);
                animating = false;
                animPiece = null;
                repaint();
                return;
            }
            if (!applyAtomicExplosionIfNeeded(movingPiece, capturedHolder[0], toRow, toCol)) {
                for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) board[r][c] = boardBeforeMove[r][c];
                if (spellSnapshot != null) restoreSpellSnapshot(spellSnapshot);
                animating = false;
                animPiece = null;
                repaint();
                return;
            }
            if (bombTriggered) capturedHolder[0] = null;
            
            String promotionSymbol = "";
            if (movingPiece instanceof Pawn && (toRow == 0 || toRow == 7)) {
                placePromotion(toRow, toCol, new Queen(movingPiece.isWhite()));
                promotionSymbol = "Q";
            }
            
            animating = false;
            animPiece = null;
            
            commitMove(movingPiece, fromRow, fromCol, toRow, toCol, boardBeforeMove,
                       capturedHolder[0], fCastling, fEnPassant, promotionSymbol);
            repaint();
        });
    }
    
    // Apply a move from the online opponent (no user input needed)
    public void applyOnlineMove(int fromRow, int fromCol, int toRow, int toCol, String promotionPiece) {
        applyOnlineMove(fromRow, fromCol, toRow, toCol, promotionPiece, 0);
    }

    void applyOnlineMove(int fromRow, int fromCol, int toRow, int toCol, String promotionPiece, int attempt) {
        if (fromRow < 0 || fromRow > 7 || fromCol < 0 || fromCol > 7) return;
        if (toRow < 0 || toRow > 7 || toCol < 0 || toCol > 7) return;
        if (animating || isDuckPlacementAnimating()) {
            if (attempt < 400) {
                pendingHistoryTargetIndex = -1;
                Timer retry = new Timer(15, e -> applyOnlineMove(fromRow, fromCol, toRow, toCol, promotionPiece, attempt + 1));
                retry.setRepeats(false);
                retry.start();
            }
            return;
        }
        if (viewingPast && !analysisMode) snapToLatestPosition();
        
        Piece movingPiece = board[fromRow][fromCol];
        SpellSnapshot spellSnapshot = isSpellChessMode() ? createSpellSnapshot() : null;
        if (movingPiece == null || movingPiece.isWhite() != whiteTurn) return;
        
        // Verify it's a legal move
        ArrayList<int[]> legalMoves = getActiveLegalMoves(whiteTurn);
        
        boolean moveLegal = false;
        for (int[] m : legalMoves) {
            if (m[0] == fromRow && m[1] == fromCol && m[2] == toRow && m[3] == toCol) {
                moveLegal = true;
                break;
            }
        }
        
        if (!moveLegal) return;
        if (isCastle960(fromRow, fromCol, toRow, toCol)) { executeCastle960(fromRow, fromCol, toCol); return; }
        
        // Save board state before move for notation
        Piece[][] boardBeforeMove = new Piece[8][8];
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                boardBeforeMove[r][c] = board[r][c];
            }
        }
        
        Piece capturedPiece = board[toRow][toCol];
        
        // Handle en passant
        boolean isEnPassant = false;
        if (movingPiece instanceof Pawn && board[toRow][toCol] == null && 
            Math.abs(toCol - fromCol) == 1) {
            capturedPiece = board[fromRow][toCol];
            board[fromRow][toCol] = null;
            isEnPassant = true;
        }
        
        boolean isCastling = movingPiece instanceof King && Math.abs(toCol - fromCol) == 2;
        
        animPiece = movingPiece;
        animating = true;
        board[fromRow][fromCol] = null;
        
        if (isCastling) {
            int rookCol = (toCol == 6) ? 7 : 0;
            animRook = board[fromRow][rookCol];
            board[fromRow][rookCol] = null;
        }
        
        final Piece[] capturedHolder = new Piece[]{capturedPiece};
        final boolean fEnPassant = isEnPassant;
        final boolean fCastling = isCastling;
        
        animateMove(movingPiece, fromRow, fromCol, toRow, toCol, isCastling, () -> {
            board[toRow][toCol] = movingPiece;
            
            if (fCastling) {
                int newRookCol = (toCol == 6) ? 5 : 3;
                board[fromRow][newRookCol] = animRook;
                ((Rook) animRook).setMoved(true);
                animRook = null;
            }
            
            if (movingPiece instanceof King) ((King) movingPiece).setMoved(true);
            if (movingPiece instanceof Rook) ((Rook) movingPiece).setMoved(true);
            maybeBreakShieldOnMove(movingPiece);

            boolean bombTriggered = isSpellChessMode() && movingPiece instanceof Rook
                    && capturedHolder[0] != null && movingPiece.getBombRookTurnsRemaining() > 0;
            if (!applyBombExplosionIfNeeded(movingPiece, capturedHolder[0], toRow, toCol)) {
                for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) board[r][c] = boardBeforeMove[r][c];
                if (spellSnapshot != null) restoreSpellSnapshot(spellSnapshot);
                animating = false;
                animPiece = null;
                repaint();
                return;
            }
            if (!applyAtomicExplosionIfNeeded(movingPiece, capturedHolder[0], toRow, toCol)) {
                for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) board[r][c] = boardBeforeMove[r][c];
                if (spellSnapshot != null) restoreSpellSnapshot(spellSnapshot);
                animating = false;
                animPiece = null;
                repaint();
                return;
            }
            if (bombTriggered) capturedHolder[0] = null;
            
            String promotionSymbol = "";
            if (movingPiece instanceof Pawn && (toRow == 0 || toRow == 7)) {
                if (promotionPiece != null && !promotionPiece.isEmpty()) {
                    switch (promotionPiece.toUpperCase()) {
                        case "Q": placePromotion(toRow, toCol, new Queen(movingPiece.isWhite()));  promotionSymbol = "Q"; break;
                        case "R": placePromotion(toRow, toCol, new Rook(movingPiece.isWhite()));   promotionSymbol = "R"; break;
                        case "B": placePromotion(toRow, toCol, new Bishop(movingPiece.isWhite())); promotionSymbol = "B"; break;
                        case "N": placePromotion(toRow, toCol, new Knight(movingPiece.isWhite())); promotionSymbol = "N"; break;
                        default:  placePromotion(toRow, toCol, new Queen(movingPiece.isWhite()));  promotionSymbol = "Q"; break;
                    }
                } else {
                    placePromotion(toRow, toCol, new Queen(movingPiece.isWhite()));
                    promotionSymbol = "Q";
                }
            }
            
            animating = false;
            animPiece = null;
            
            commitMove(movingPiece, fromRow, fromCol, toRow, toCol, boardBeforeMove,
                       capturedHolder[0], fCastling, fEnPassant, promotionSymbol);
            repaint();
        });
    }
    
    // Alias for compatibility
    public void applyRemoteMove(int fromRow, int fromCol, int toRow, int toCol, String promotionPiece) {
        applyOnlineMove(fromRow, fromCol, toRow, toCol, promotionPiece);
    }

    public void applyRemoteSpellCast(String spellId, boolean casterWhite, SpellTarget target) {
        if (!isSpellChessMode() || spellId == null) return;
        if (animating || whiteTurn != casterWhite) return;
        beginDeferredSpellVisualEffects();
        String result = spellManager.castSpell(this, spellId, casterWhite, target);
        if (result == null) {
            if (gameController != null) {
                gameController.onBoardSpellCastResolved(spellId, casterWhite);
            }
            repaint();
        } else {
            cancelDeferredSpellVisualEffects();
        }
    }

    public void applyRemoteSpellPhase(String phaseId, boolean casterWhite, int row, int col) {
        if (DUCK_PHASE.equals(phaseId)) {
            applyRemoteDuckPlacement(casterWhite, row, col);
            return;
        }
        if (!isSpellChessMode() || phaseId == null) return;
        if (animating || whiteTurn != casterWhite || !inBounds(row, col)) return;
        if (SPELL_PHASE_BOMBER_PRIME.equals(phaseId)) {
            Piece p = board[row][col];
            if (!(p instanceof Rook) || p.isWhite() != casterWhite) return;
            pendingBomberRookPick = false;
            pendingBomberSideWhite = false;
            bomberPrimedRookRow = row;
            bomberPrimedRookCol = col;
            bomberPrimedSideWhite = casterWhite;
            return;
        }
        if (SPELL_PHASE_ENDERMAN.equals(phaseId)) {
            Piece p = board[row][col];
            if (p == null) return;
            activateEndermanPhase(casterWhite, row, col);
            repaint();
        }
    }
    
    /**
     * Applies a move given directly as from/to coordinates rather than algebraic
     * notation -- the same synchronous, non-animated commit {@link #applyMoveFromNotation}
     * uses under the hood, just skipping SAN parsing for a caller that already has UCI-style
     * coordinates on hand (e.g. replaying a reviewed game's UCI move list onto a board).
     * Goes through the exact same legality check and commit path, so a caller in analysis
     * mode gets the same SAN recording, tree notification and turn switch a hand-played or
     * notation-driven move would.
     *
     * @param promotionPiece "Q"/"R"/"B"/"N" (case-insensitive), or null for a non-promoting move
     */
    public boolean applyMoveByCoordinates(int fromRow, int fromCol, int toRow, int toCol, String promotionPiece) {
        return applyMoveProgrammatically(fromRow, fromCol, toRow, toCol, promotionPiece);
    }

    public boolean applyMoveFromNotation(String notation) {

    String promotionPiece = null;

    // Handle promotion (e.g. e8=Q)
    if (notation.contains("=")) {
        String[] parts = notation.split("=");
        notation = parts[0];
        promotionPiece = parts[1];
    }

    // Handle castling
    if (notation.equals("O-O")) {
        return applyCastling(true);
    }
    if (notation.equals("O-O-O")) {
        return applyCastling(false);
    }

    int[] move = parseNotation(notation);
    if (move == null) {
        return false;
    }

    int fromRow = move[0];
    int fromCol = move[1];
    int toRow   = move[2];
    int toCol   = move[3];

    return applyMoveProgrammatically(
        fromRow, fromCol, toRow, toCol, promotionPiece
    );
}


    
    int[] parseNotation(String notation) {
        ArrayList<int[]> legalMoves = getActiveLegalMoves(whiteTurn);
        
        // Remove capture indicator 'x'
        notation = notation.replace("x", "");
        
        // Get destination square (last 2 characters)
        if (notation.length() < 2) return null;
        String destSquare = notation.substring(notation.length() - 2);
        int toCol = destSquare.charAt(0) - 'a';
        int toRow = 8 - (destSquare.charAt(1) - '0');
        
        if (toRow < 0 || toRow > 7 || toCol < 0 || toCol > 7) return null;
        
        // Determine piece type
        char firstChar = notation.charAt(0);
        boolean isPawn = Character.isLowerCase(firstChar);
        String pieceType = isPawn ? "Pawn" : "";
        
        if (!isPawn) {
            switch (firstChar) {
                case 'K': pieceType = "King"; break;
                case 'Q': pieceType = "Queen"; break;
                case 'R': pieceType = "Rook"; break;
                case 'B': pieceType = "Bishop"; break;
                case 'N': pieceType = "Knight"; break;
                default: return null;
            }
        }
        
        // Find all candidate moves
        ArrayList<int[]> candidates = new ArrayList<>();
        for (int[] move : legalMoves) {
            if (move[2] != toRow || move[3] != toCol) continue;
            
            Piece piece = board[move[0]][move[1]];
            if (piece == null) continue;
            
            String className = piece.getClass().getSimpleName();
            if (!className.equals(pieceType)) continue;
            
            candidates.add(move);
        }
        
        if (candidates.isEmpty()) return null;
        if (candidates.size() == 1) return candidates.get(0);
        
        // Disambiguate using file or rank
        if (notation.length() > 2) {
            char disambiguator = notation.charAt(isPawn ? 0 : 1);
            
            if (disambiguator >= 'a' && disambiguator <= 'h') {
                // File disambiguation
                int expectedCol = disambiguator - 'a';
                for (int[] move : candidates) {
                    if (move[1] == expectedCol) return move;
                }
            } else if (disambiguator >= '1' && disambiguator <= '8') {
                // Rank disambiguation
                int expectedRow = 8 - (disambiguator - '0');
                for (int[] move : candidates) {
                    if (move[0] == expectedRow) return move;
                }
            }
        }
        
        // If still ambiguous, try rank disambiguation
        if (notation.length() > 3 && !isPawn) {
            char rankChar = notation.charAt(2);
            if (rankChar >= '1' && rankChar <= '8') {
                int expectedRow = 8 - (rankChar - '0');
                for (int[] move : candidates) {
                    if (move[0] == expectedRow) return move;
                }
            }
        }
        
        if (candidates.size() == 1) {
            return candidates.get(0);
        }
        
        return null; // ambiguous or no match
    }
    
    boolean applyMoveProgrammatically(int fromRow, int fromCol, int toRow, int toCol, String promotionPiece) {
        Piece movingPiece = board[fromRow][fromCol];
        if (movingPiece == null) return false;
        SpellSnapshot spellSnapshot = isSpellChessMode() ? createSpellSnapshot() : null;
        
        // Verify legality
        ArrayList<int[]> legalMoves = getActiveLegalMoves(whiteTurn);
        
        boolean isLegal = false;
        for (int[] move : legalMoves) {
            if (move[0] == fromRow && move[1] == fromCol && 
                move[2] == toRow && move[3] == toCol) {
                isLegal = true;
                break;
            }
        }
        
        if (!isLegal) return false;
        if (isCastle960(fromRow, fromCol, toRow, toCol)) { executeCastle960(fromRow, fromCol, toCol); return true; }
        
        // Save board state for notation
        Piece[][] boardBeforeMove = new Piece[8][8];
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                boardBeforeMove[r][c] = board[r][c];
            }
        }
        
        Piece capturedPiece = board[toRow][toCol];
        
        // Handle en passant
        boolean isEnPassant = false;
        if (movingPiece instanceof Pawn && board[toRow][toCol] == null && 
            Math.abs(toCol - fromCol) == 1) {
            capturedPiece = board[fromRow][toCol];
            board[fromRow][toCol] = null;
            isEnPassant = true;
        }
        
        // Handle castling
        boolean isCastling = movingPiece instanceof King && Math.abs(toCol - fromCol) == 2;
        if (isCastling) {
            int rookCol = (toCol == 6) ? 7 : 0;
            int newRookCol = (toCol == 6) ? 5 : 3;
            board[fromRow][newRookCol] = board[fromRow][rookCol];
            board[fromRow][rookCol] = null;
            if (board[fromRow][newRookCol] instanceof Rook) {
                ((Rook) board[fromRow][newRookCol]).setMoved(true);
            }
        }
        
        // Move the piece
        board[fromRow][fromCol] = null;
        board[toRow][toCol] = movingPiece;
        
        // Update piece state
        if (movingPiece instanceof King) ((King) movingPiece).setMoved(true);
        if (movingPiece instanceof Rook) ((Rook) movingPiece).setMoved(true);
        if (movingPiece instanceof Pawn) {
            ((Pawn) movingPiece).onMove(fromRow, fromCol, toRow, toCol);
        }
        maybeBreakShieldOnMove(movingPiece);

        boolean bombTriggered = isSpellChessMode() && movingPiece instanceof Rook
                && capturedPiece != null && movingPiece.getBombRookTurnsRemaining() > 0;
        if (!applyBombExplosionIfNeeded(movingPiece, capturedPiece, toRow, toCol)) {
            for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) board[r][c] = boardBeforeMove[r][c];
            if (spellSnapshot != null) restoreSpellSnapshot(spellSnapshot);
            return false;
        }
        if (!applyAtomicExplosionIfNeeded(movingPiece, capturedPiece, toRow, toCol)) {
            for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) board[r][c] = boardBeforeMove[r][c];
            if (spellSnapshot != null) restoreSpellSnapshot(spellSnapshot);
            return false;
        }
        if (bombTriggered) capturedPiece = null;
        
        // Handle promotion
        String promotionSymbol = "";
        if (movingPiece instanceof Pawn && (toRow == 0 || toRow == 7)) {
            if (promotionPiece != null && !promotionPiece.isEmpty()) {
                switch (promotionPiece.toUpperCase()) {
                    case "Q": placePromotion(toRow, toCol, new Queen(movingPiece.isWhite()));  promotionSymbol = "Q"; break;
                    case "R": placePromotion(toRow, toCol, new Rook(movingPiece.isWhite()));   promotionSymbol = "R"; break;
                    case "B": placePromotion(toRow, toCol, new Bishop(movingPiece.isWhite())); promotionSymbol = "B"; break;
                    case "N": placePromotion(toRow, toCol, new Knight(movingPiece.isWhite())); promotionSymbol = "N"; break;
                    default:  placePromotion(toRow, toCol, new Queen(movingPiece.isWhite()));  promotionSymbol = "Q"; break;
                }
            } else {
                placePromotion(toRow, toCol, new Queen(movingPiece.isWhite()));
                promotionSymbol = "Q";
            }
        }
        
        // Commit the move (notation, turn switch, etc.)
        commitMoveProgrammatically(movingPiece, fromRow, fromCol, toRow, toCol, 
                                   boardBeforeMove, capturedPiece, isCastling, 
                                   isEnPassant, promotionSymbol);
        
        return true;
    }
    
    void commitMoveProgrammatically(Piece movingPiece, int fromRow, int fromCol, 
                                           int toRow, int toCol, Piece[][] boardBeforeMove,
                                           Piece capturedPiece, boolean isCastling, 
                                           boolean isEnPassant, String promotionSymbol) {
        // Same as above: the analysis screen records the move into its tree.
        if (analysisMode && analysisGame != null) {
            String notation = MoveNotation.getMoveNotation(
                    movingPiece, fromRow, fromCol, toRow, toCol,
                    boardBeforeMove, capturedPiece != null, isCastling, isEnPassant);
            if (!promotionSymbol.isEmpty()) {
                notation = MoveNotation.addPromotion(notation, promotionSymbol);
            }
            analysisGame.onMovePlayed(notation);
        }
        
        // Clear en-passant flags for opponent pawns
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                if (board[r][c] instanceof Pawn && board[r][c].isWhite() != whiteTurn) {
                    ((Pawn) board[r][c]).clearJustMovedTwo();
                }
            }
        }
        
        // Update last move highlighting
        lastMoveFromRow = fromRow;
        lastMoveFromCol = fromCol;
        lastMoveToRow = toRow;
        lastMoveToCol = toCol;

        if (capturedPiece != null) {
            addCapturedPieceToOwner(capturedPiece.isWhite(), capturedPiece);
        }
        if (isSpellChessMode() && movingPiece instanceof Zoglin) {
            movingPiece.incrementZoglinMoveCount();
            if (movingPiece.getZoglinMoveCount() >= 4 && board[toRow][toCol] == movingPiece) {
                board[toRow][toCol] = null;
            }
        }

        boolean isPawnMove = movingPiece instanceof Pawn;
        if (isPawnMove || capturedPiece != null) {
            halfmoveClock = 0;
        } else {
            halfmoveClock++;
        }
        if (!whiteTurn) {
            fullmoveNumber++;
        }
        
        // Switch turn
        whiteTurn = !whiteTurn;
        processSpellTurnStart(whiteTurn);
        if (autoFlipEnabled) {
            boardFlipped = !boardFlipped;
        }
        saveBoardState();
        recordCurrentPosition();
        
        // Same notification a hand-played move sends. This used to write the opening
        // name straight into OpeningNamePanel -- a component the analysis screen builds
        // but never puts on screen -- so a position reached by loading a PGN showed a
        // blank opening title and left the engine analysing the position before it.
        if (analysisMode && analysisGame != null) {
            analysisGame.onPositionChanged();
        }

        repaint();
    }

    boolean hasAdjacentCapturingPawn(int row, int col, boolean capturerIsWhite) {
        int left = col - 1;
        int right = col + 1;
        if (left >= 0 && board[row][left] instanceof Pawn && board[row][left].isWhite() == capturerIsWhite) return true;
        if (right < 8 && board[row][right] instanceof Pawn && board[row][right].isWhite() == capturerIsWhite) return true;
        return false;
    }

    String toSquare(int row, int col) {
        char file = (char) ('a' + col);
        int rank = 8 - row;
        return "" + file + rank;
    }

    void rebuildPositionCountsFromHistory() {
        positionCounts.clear();
        for (String fen : moveHistoryFEN) {
            String key = fenToPositionKey(fen);
            positionCounts.put(key, positionCounts.getOrDefault(key, 0) + 1);
        }
        if (positionCounts.isEmpty()) {
            recordCurrentPosition();
        }
    }

    /**
     * Put the side to move and the move clocks back to what they were at a saved position.
     *
     * <p>Navigating the game restored the pieces but left {@code whiteTurn} and the
     * clocks wherever the last move had put them. The board looked right and reported a
     * FEN that said the wrong side was to play -- so stepping back to the start of a game
     * had the engine analysing Black's reply to a move that was no longer on the board.
     *
     * <p>Each saved position has its FEN recorded alongside it, which is the authority
     * here -- including the en-passant square, which has to be rebuilt because the flag
     * behind it lives on the piece objects the saved states share. Without that, browsing
     * back and returning to the live position would quietly lose the right to capture en
     * passant.
     */
    void restoreTurnStateAt(int index) {
        if (index < 0 || index >= moveHistoryFEN.size()) return;
        String[] parts = moveHistoryFEN.get(index).split(" ");
        if (parts.length >= 2) {
            whiteTurn = "w".equals(parts[1]);
        }
        if (parts.length >= 6) {
            try { halfmoveClock = Integer.parseInt(parts[4]); }
            catch (NumberFormatException e) { halfmoveClock = 0; }
            try { fullmoveNumber = Integer.parseInt(parts[5]); }
            catch (NumberFormatException e) { fullmoveNumber = 1; }
        }

        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                if (board[r][c] instanceof Pawn) {
                    ((Pawn) board[r][c]).clearJustMovedTwo();
                }
            }
        }
        // "e3" means a white pawn stands on e4 having just come from e2; the pawn to mark
        // is the one on the square the capture would pass through, one rank further on.
        if (parts.length >= 4 && !"-".equals(parts[3]) && parts[3].length() == 2) {
            int col = parts[3].charAt(0) - 'a';
            int targetRank = parts[3].charAt(1) - '1';
            int pawnRank = targetRank == 2 ? 3 : (targetRank == 5 ? 4 : -1);
            if (col >= 0 && col < 8 && pawnRank >= 0) {
                int row = 7 - pawnRank;
                if (board[row][col] instanceof Pawn) {
                    ((Pawn) board[row][col]).setJustMovedTwo();
                }
            }
        }
    }

    void syncMoveClocksFromHistory() {
        if (moveHistoryFEN.isEmpty()) {
            halfmoveClock = 0;
            fullmoveNumber = 1;
            return;
        }
        String fen = moveHistoryFEN.get(moveHistoryFEN.size() - 1);
        String[] parts = fen.split(" ");
        if (parts.length >= 6) {
            try { halfmoveClock = Integer.parseInt(parts[4]); }
            catch (NumberFormatException e) { halfmoveClock = 0; }
            try { fullmoveNumber = Integer.parseInt(parts[5]); }
            catch (NumberFormatException e) { fullmoveNumber = 1; }
        } else {
            halfmoveClock = 0;
            fullmoveNumber = 1;
        }
    }

public void setHintMove(int[] move) {
    int[] next = move == null || move.length < 4 ? null : move.clone();
    if (java.util.Arrays.equals(next, hintMove)) return;
    hintMove = next;
    moveHintFade.show(next);
}

public void clearHintMove() {
    if (hintMove == null) return;
    hintMove = null;
    moveHintFade.show(null);
}
int squareCenterX(int row, int col) {
    int displayCol = boardFlipped ? (7 - col) : col;
    return displayCol * SQUARE_SIZE + SQUARE_SIZE / 2;
}

int squareCenterY(int row, int col) {
    int displayRow = boardFlipped ? (7 - row) : row;
    return displayRow * SQUARE_SIZE + SQUARE_SIZE / 2;
}

    void applyRoundedDialogShape(JDialog dialog, int arc) {
        try {
            dialog.setShape(new RoundRectangle2D.Double(0, 0, dialog.getWidth(), dialog.getHeight(), arc, arc));
        } catch (UnsupportedOperationException ignored) {
            // Keep painted rounded card if shaped windows are unsupported.
        }
    }
}
