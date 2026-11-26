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

/**
 * The game board's mouse and keyboard handling: clicking, dragging, premoves and moving
 * with Tab.
 */
abstract class BoardInput extends BoardPainter {

    int logicalMouseX(MouseEvent e) {
        return (int) Math.floor(e.getX() / renderScale());
    }

    int logicalMouseY(MouseEvent e) {
        return (int) Math.floor(e.getY() / renderScale());
    }

    int mouseCol(MouseEvent e) {
        return logicalMouseX(e) / SQUARE_SIZE;
    }

    int mouseRow(MouseEvent e) {
        return logicalMouseY(e) / SQUARE_SIZE;
    }

    void installLegalIndicatorTabNavigation() {
        InputMap im = getInputMap(JComponent.WHEN_FOCUSED);
        ActionMap am = getActionMap();
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_TAB, 0), "legalMoveTabNext");
        am.put("legalMoveTabNext", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                focusNextLegalIndicator(1);
            }
        });
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_TAB, InputEvent.SHIFT_DOWN_MASK), "legalMoveTabPrev");
        am.put("legalMoveTabPrev", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                focusNextLegalIndicator(-1);
            }
        });
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "legalMoveEnterActivate");
        am.put("legalMoveEnterActivate", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                activateTabFocusedLegalMove();
            }
        });
    }

    ArrayList<int[]> getTabNavigableLegalMoves() {
        ArrayList<int[]> moves = new ArrayList<>();
        if (!inputEnabled || animating) return moves;
        if (pendingSpellTargetingId != null) {
            for (int[] sq : pendingSpellHighlightSquares) {
                if (sq == null || sq.length < 2) continue;
                int row = sq[0], col = sq[1];
                if (!inBounds(row, col)) continue;
                moves.add(new int[]{-1, -1, row, col});
            }
            moves.addAll(possibleMoves);
        } else if (pendingDuckPlacement || pendingUrielPlacement) {
            moves.addAll(possibleMoves);
        } else if (showLegalMovesEnabled && selectedPiece != null) {
            moves.addAll(possibleMoves);
        }
        moves.sort(this::compareMovesForTabOrder);
        return moves;
    }

    void setTabSelectedSpellTargetFromMove(int[] move) {
        if (move == null || move.length < 4) {
            clearTabSelectedSpellTarget();
            return;
        }
        tabSelectedSpellTargetRow = move[2];
        tabSelectedSpellTargetCol = move[3];
    }

    void focusNextLegalIndicator(int step) {
        if (selectedPiece == null
                && !pendingDuckPlacement
                && !pendingUrielPlacement
                && pendingSpellTargetingId == null) {
            ArrayList<int[]> pieceSources = getTabNavigablePieceSources();
            if (pieceSources.isEmpty()) {
                tabFocusedPieceRow = -1;
                tabFocusedPieceCol = -1;
                tabFocusedLegalMoveIndex = -1;
                repaint();
                return;
            }
            int current = -1;
            for (int i = 0; i < pieceSources.size(); i++) {
                int[] s = pieceSources.get(i);
                if (s[0] == tabFocusedPieceRow && s[1] == tabFocusedPieceCol) {
                    current = i;
                    break;
                }
            }
            int next = (current < 0)
                    ? ((step < 0) ? pieceSources.size() - 1 : 0)
                    : Math.floorMod(current + step, pieceSources.size());
            int[] src = pieceSources.get(next);
            tabFocusedPieceRow = src[0];
            tabFocusedPieceCol = src[1];
            tabFocusedLegalMoveIndex = -1;
            repaint();
            return;
        }

        tabFocusedPieceRow = -1;
        tabFocusedPieceCol = -1;
        ArrayList<int[]> orderedMoves = getTabNavigableLegalMoves();
        if (orderedMoves.isEmpty()) {
            tabFocusedLegalMoveIndex = -1;
            clearTabSelectedSpellTarget();
            repaint();
            return;
        }
        if (tabFocusedLegalMoveIndex < 0 || tabFocusedLegalMoveIndex >= orderedMoves.size()) {
            tabFocusedLegalMoveIndex = (step < 0) ? (orderedMoves.size() - 1) : 0;
        } else {
            tabFocusedLegalMoveIndex = Math.floorMod(tabFocusedLegalMoveIndex + step, orderedMoves.size());
        }
        if (isDirectDestructiveSpell(pendingSpellTargetingId)) {
            setTabSelectedSpellTargetFromMove(orderedMoves.get(tabFocusedLegalMoveIndex));
        } else {
            clearTabSelectedSpellTarget();
        }
        repaint();
    }

    ArrayList<int[]> getTabNavigablePieceSources() {
        ArrayList<int[]> sources = new ArrayList<>();
        if (!inputEnabled || animating || !isLocalPlayerTurn()) return sources;

        ArrayList<int[]> legalMoves = getActiveLegalMoves(whiteTurn);
        for (int[] m : legalMoves) {
            boolean exists = false;
            for (int[] s : sources) {
                if (s[0] == m[0] && s[1] == m[1]) {
                    exists = true;
                    break;
                }
            }
            if (!exists) sources.add(new int[]{m[0], m[1]});
        }

        sources.sort((a, b) -> {
            int ar = boardFlipped ? (7 - a[0]) : a[0];
            int ac = boardFlipped ? (7 - a[1]) : a[1];
            int br = boardFlipped ? (7 - b[0]) : b[0];
            int bc = boardFlipped ? (7 - b[1]) : b[1];
            if (ar != br) return Integer.compare(ar, br);
            return Integer.compare(ac, bc);
        });
        return sources;
    }

    void activateTabFocusedLegalMove() {
        boolean targetingModeActive = pendingSpellTargetingId != null || pendingDuckPlacement || pendingUrielPlacement;
        if (targetingModeActive) {
            tabFocusedPieceRow = -1;
            tabFocusedPieceCol = -1;
        }
        if (!targetingModeActive && confirmTabFocusedPieceSelection()) {
            repaint();
            return;
        }
        ArrayList<int[]> orderedMoves = getTabNavigableLegalMoves();
        if (orderedMoves.isEmpty()) return;
        if (tabFocusedLegalMoveIndex < 0 || tabFocusedLegalMoveIndex >= orderedMoves.size()) return;
        int[] focused = orderedMoves.get(tabFocusedLegalMoveIndex);
        int fromRow = focused[0];
        int fromCol = focused[1];
        int toRow = focused[2];
        int toCol = focused[3];

        if (pendingSpellTargetingId != null) {
            tryResolvePendingSpellTargeting(toRow, toCol);
            return;
        }

        if (!inputEnabled || animating) return;
        Piece focusedPiece = board[fromRow][fromCol];
        if (focusedPiece == null) return;

        boolean moveLegal = false;
        for (int[] m : getActiveLegalMoves(whiteTurn)) {
            if (m[0] == fromRow && m[1] == fromCol && m[2] == toRow && m[3] == toCol) {
                moveLegal = true;
                break;
            }
        }
        if (!moveLegal) return;

        selectedRow = fromRow;
        selectedCol = fromCol;
        selectedPiece = focusedPiece;

        Piece movePiece = focusedPiece;
        if (endermanPhaseActive && whiteTurn == endermanPhaseSideWhite) {
            endermanConsumePending = true;
            endermanConsumeSideWhite = whiteTurn;
        }
        boolean bomberMove = movePiece instanceof Rook && isBomberPrimedForSquare(fromRow, fromCol, whiteTurn);
        if (bomberMove) {
            Piece dest = board[toRow][toCol];
            boolean capture = dest != null && dest.isWhite() != whiteTurn
                    && !(dest instanceof King)
                    && dest.getShieldedTurnsRemaining() <= 0;
            if (capture) {
                movePiece.setBombRookTurnsRemaining(Math.max(1, movePiece.getBombRookTurnsRemaining()));
                bomberConsumePending = true;
                bomberConsumeSideWhite = whiteTurn;
            } else {
                movePiece.setBombRookTurnsRemaining(0);
                bomberConsumePending = false;
                bomberConsumeSideWhite = false;
            }
            bomberPrimedRookRow = -1;
            bomberPrimedRookCol = -1;
            bomberPrimedSideWhite = false;
        } else if (bomberPrimedRookRow != -1) {
            clearBomberState(false);
        }
        boolean endermanTeleportMove = endermanPhaseActive && whiteTurn == endermanPhaseSideWhite;
        boolean animate = animationsEnabled && !endermanTeleportMove;
        tabPieceSelectionConfirmed = false;
        selectedPiece = null;
        possibleMoves.clear();
        tabFocusedLegalMoveIndex = -1;

        if (endermanTeleportMove) {
            queueEndermanTeleportAfterCard(fromRow, fromCol, toRow, toCol);
        } else if (animate) {
            executeAnimated(fromRow, fromCol, toRow, toCol);
        } else {
            executeInstant(fromRow, fromCol, toRow, toCol);
        }
    }

    /** A drop of the king on its castling square (g/c) means "castle" when that's not a normal king move. */
    int castleDropTarget(int fromRow, int fromCol, int toRow, int toCol) {
        if (!isChess960() || fromRow != toRow) return toCol;
        Piece k = board[fromRow][fromCol];
        if (!(k instanceof King) || (toCol != 6 && toCol != 2)) return toCol;
        boolean plain = false;
        java.util.List<int[]> castles = new java.util.ArrayList<>();
        for (int[] m : getActiveLegalMoves(whiteTurn)) {
            if (m[0] != fromRow || m[1] != fromCol) continue;
            if (m[2] == toRow && m[3] == toCol) plain = true;
            if (isCastle960(m[0], m[1], m[2], m[3])) castles.add(m);
        }
        if (plain) return toCol;
        for (int[] m : castles) {
            boolean kingside = m[3] > fromCol;
            if ((kingside ? 6 : 2) == toCol) return m[3];
        }
        return toCol;
    }
    
    // ── premoves ───────────────────────────────────────────────────────────
    //
    // While it is the opponent's turn (bot or online games) you can queue moves.
    // They show on the board as if already played (pieces sit on their new squares,
    // from/to squares tinted red) and you can keep chaining from that picture. When
    // the opponent's move has fully landed and the turn is yours, the first one is
    // played (if it is legal right then), otherwise the whole queue is dropped.
    // Right-click, or a click on an empty square / enemy piece, cancels them all.

    /** Drops every queued premove. */
    public void clearPremoves() {
        if (premoveQueue.isEmpty()) return;
        premoveQueue.clear();
        repaint();
    }

    void clearPremove() {
        clearPremoves();
    }

    boolean isPremoverPiece(Piece p) {
        return p != null && p.isWhite() == premoverWhite();
    }

    boolean isPremoverTurn() {
        return whiteTurn == premoverWhite();
    }

    /** True while the local player may queue premoves right now. */
    boolean isPremoveModeActive() {
        return premovingEnabled && inputEnabled && premoveGameSupported()
                && !premoveGameEnded() && !isPremoverTurn() && !viewingPast;
    }

    boolean isMovedByQueuedPremove(Piece p) {
        for (Premove pm : premoveQueue) if (pm.piece == p) return true;
        return false;
    }

    void addPremoveTarget(ArrayList<int[]> out, int r, int c, int tr, int tc) {
        if (!inBounds(tr, tc) || (tr == r && tc == c)) return;
        for (int[] m : out) if (m[2] == tr && m[3] == tc) return;
        out.add(new int[]{r, c, tr, tc});
    }

    boolean isPremoveSelection() {
        return selectedPiece != null && isPremoveModeActive() && isPremoverPiece(selectedPiece);
    }

    void dropSelection() {
        selectedPiece = null;
        possibleMoves.clear();
        dragging = false;
        draggedPiece = null;
        wasDragged = false;
        clickedSelectedOnPress = false;
        setCursor(Cursor.getDefaultCursor());
    }

    /** Selects a piece for premoving, from the premove picture of the board. */
    void selectForPremove(Piece[][] view, int r, int c) {
        selectedPiece = view[r][c];
        selectedRow = r;
        selectedCol = c;
        draggedPiece = selectedPiece;
        tabPieceSelectionConfirmed = false;
        dragX = pressX;
        dragY = pressY;
        possibleMoves.clear();
        possibleMoves.addAll(premoveTargets(view, r, c));
        repaint();
    }

    /** Adds a premove for the selected piece (asking for the promotion piece now, if needed). */
    void queuePremoveFromSelection(int toRow, int toCol) {
        Piece piece = selectedPiece;
        int fr = selectedRow, fc = selectedCol;
        boolean isTarget = false;
        for (int[] m : possibleMoves) {
            if (m[0] == fr && m[1] == fc && m[2] == toRow && m[3] == toCol) { isTarget = true; break; }
        }
        dropSelection();
        repaint();
        if (!isTarget || piece == null || premoveQueue.size() >= MAX_PREMOVES) return;

        String promo = null;
        Piece promoPiece = null;
        if (piece instanceof Pawn && toRow == (piece.isWhite() ? 0 : 7)) {
            promo = autoQueenEnabled ? "Q" : showPromotionPicker(piece.isWhite(), toRow, toCol);
            if (promo == null || promo.isEmpty()) promo = "Q";
            promoPiece = promotionPiece(promo, piece.isWhite());
            // the picker is a window: the game may have moved on while it was open
            if (!premovingEnabled || !inputEnabled || !premoveGameSupported() || premoveGameEnded()
                    || viewingPast || premoveView()[fr][fc] != piece) {
                repaint();
                return;
            }
        }
        if (premoveQueue.isEmpty()) premoveOwnerWhite = piece.isWhite();
        else if (piece.isWhite() != premoveOwnerWhite) return;      // never mix both sides' premoves
        premoveQueue.add(new Premove(fr, fc, toRow, toCol, piece, promo, promoPiece));
        events.publish(GameEvent.of(GameEvent.Kind.PREMOVE_QUEUED));
        repaint();
        // already our turn (the opponent moved while the picker was open): play it now
        if (isPremoverTurn()) schedulePremoveRun();
    }

    void schedulePremoveRun() {
        premoveRetryCount = 0;
        SwingUtilities.invokeLater(this::runQueuedPremove);
    }

    /**
     * Runs once the opponent's move has completely landed and the turn is ours:
     * plays the first queued premove if it is legal right now, else drops them all.
     */
    void runQueuedPremove() {
        if (premoveQueue.isEmpty()) {
            refreshSelectionAfterPositionChange();
            return;
        }
        if (!premovingEnabled || !inputEnabled || !premoveGameSupported() || premoveGameEnded()) {
            clearPremoves();
            refreshSelectionAfterPositionChange();
            return;
        }
        if (!isPremoverTurn()) {               // not ours (yet): leave the queue for later
            refreshSelectionAfterPositionChange();
            return;
        }
        if (animating || isDuckPlacementAnimating()) {
            if (++premoveRetryCount > 300) { clearPremoves(); refreshSelectionAfterPositionChange(); return; }
            Timer retry = new Timer(15, e -> runQueuedPremove());
            retry.setRepeats(false);
            retry.start();
            return;
        }
        if (viewingPast) snapToLatestPosition();

        Premove pm = premoveQueue.get(0);
        Piece onSquare = board[pm.fr][pm.fc];
        boolean ok = onSquare != null && pm.piece != null
                && onSquare.isWhite() == pm.piece.isWhite()
                && onSquare.getClass() == pm.piece.getClass()
                && isPremoverPiece(onSquare);
        if (ok) {
            ok = false;
            for (int[] m : getActiveLegalMoves(whiteTurn)) {
                if (m[0] == pm.fr && m[1] == pm.fc && m[2] == pm.tr && m[3] == pm.tc) { ok = true; break; }
            }
        }
        if (!ok) {
            clearPremoves();
            refreshSelectionAfterPositionChange();
            return;
        }
        premoveQueue.remove(0);
        if (gameController != null) gameController.chargePremove(whiteTurn);   // a premove costs 0.1s
        if (premoveGameEnded()) { clearPremoves(); refreshSelectionAfterPositionChange(); return; }   // that flagged them
        int before = committedMoveCount;
        premovePromotionSymbol = pm.promo;
        try {
            executeInstant(pm.fr, pm.fc, pm.tr, pm.tc);
        } finally {
            premovePromotionSymbol = null;
        }
        if (committedMoveCount == before) clearPremoves();   // it didn't go through after all
        refreshSelectionAfterPositionChange();
        repaint();
    }

    /** A fresh position (new game, takeback, loaded position): no premoves carried over. */
    void resetPremoveState() {
        premoveQueue.clear();
        premovesBlockedGameEnded = false;
        premovePromotionSymbol = null;
    }

    void selectUrielChooserPiece(int index) {
        if (!urielChooserActive || urielChooserSelectedIndex >= 0
                || index < 0 || index >= urielChooserTypes.size()) return;
        urielChooserSelectedIndex = index;
        urielChooserSelectedAtMs = System.currentTimeMillis();
        setCursor(Cursor.getDefaultCursor());
        repaint();
    }

    @Override
    public void mousePressed(MouseEvent e) {
        requestFocusInWindow();
        clickedSelectedOnPress = false;
        // any click on the board ends the Tab piece picker (the mouse takes over)
        if (tabFocusedPieceRow != -1 || tabFocusedPieceCol != -1 || tabFocusedLegalMoveIndex != -1
                || tabSelectedSpellTargetRow != -1 || tabSelectedSpellTargetCol != -1) {
            tabFocusedPieceRow = -1;
            tabFocusedPieceCol = -1;
            tabFocusedLegalMoveIndex = -1;
            clearTabSelectedSpellTarget();
            repaint();
        }

        if (urielChooserActive) {
            if (SwingUtilities.isRightMouseButton(e)) {
                clearUrielChooser();
                repaint();
                return;
            }
            if (SwingUtilities.isLeftMouseButton(e) && urielChooserSelectedIndex < 0) {
                selectUrielChooserPiece(findUrielChooserCardAt(logicalMouseX(e), logicalMouseY(e)));
            }
            return;
        }

        // === LEFT CLICK CLEARS ALL MARKS ===
        if (SwingUtilities.isLeftMouseButton(e)) {
            arrows.clear();
            markedSquares.clear();
            drawingArrow = false;
            repaint();
        }

        // === RIGHT CLICK with premoves pending (or a premove piece in hand): cancel them ===
        if (SwingUtilities.isRightMouseButton(e) && (!premoveQueue.isEmpty() || isPremoveSelection())) {
            clearPremoves();
            dropSelection();
            drawingArrow = false;
            repaint();
            return;
        }

        // === RIGHT CLICK: start arrow & mark square ===
        if (SwingUtilities.isRightMouseButton(e)) {
            int col = mouseCol(e);
            int row = mouseRow(e);

            if (row < 0 || row > 7 || col < 0 || col > 7) return;

            if (boardFlipped) {
                row = 7 - row;
                col = 7 - col;
            }

            drawingArrow = true;
            arrowFromRow = row;
            arrowFromCol = col;
            arrowToRow = row;
            arrowToCol = col;

            repaint();
            return; // IMPORTANT: stop chess logic
        }

        // While the opponent's move is gliding in you can already start a premove;
        // every other animation still blocks input as before.
        boolean opponentAnimating = animating && animPiece != null && bomberCaptureFx == null
                && isPremoveModeActive() && !isPremoverPiece(animPiece);
        if (animating && !opponentAnimating) return;
        if (!inputEnabled) return;
        if (viewingPast && analysisMode) {
            branchFromHere();   // analysis: playing from an earlier move starts a new line
        } else if (viewingPast) {
            animateToState(getLatestStateIndex());
            viewingPast = false;
            return;
        }
        if (pendingEndermanPiecePick) return;
        if (pendingBomberRookPick) return;
        if (pendingSpellTargetingId != null || pendingUrielPlacement) return;
        if (isDuckPlacementAnimating()) return;

        int col = mouseCol(e);
        int row = mouseRow(e);
        if (row < 0 || row > 7 || col < 0 || col > 7) return;
        if (boardFlipped) { row = 7 - row; col = 7 - col; }

        final int r = row, c = col;

        if (pendingDuckPlacement) {
            if (!duckPlacementIsMine()) return;      // online: the opponent is placing their duck
            pressX = logicalMouseX(e);
            pressY = logicalMouseY(e);
            duckPressedOnDuck = isDuckSquare(r, c);
            if (duckPressedOnDuck) {
                duckSelected = true;
                duckDragging = false;
                duckDragX = pressX;
                duckDragY = pressY;
                setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            } else {
                setCursor(Cursor.getDefaultCursor());
            }
            repaint();
            return;
        }

        clickedSelectedOnPress = (selectedPiece != null && selectedRow == r && selectedCol == c);

        // Record press origin for drag-threshold check
        pressX     = logicalMouseX(e);
        pressY     = logicalMouseY(e);
        wasDragged = false;
        dragging   = false;

        boolean isOwn = board[r][c] != null
                && board[r][c].isWhite() == whiteTurn
                && isLocalPlayerTurn()
                && isLocalPlayerPiece(board[r][c]);
        if (isOwn && endermanPhaseActive && whiteTurn == endermanPhaseSideWhite) {
            if (r == endermanPhaseRow && c == endermanPhaseCol) {
                isOwn = false;
            } else if (!isEndermanChangedSourceSquare(r, c)) {
                isOwn = false;
            }
        }
        // Premoves work on the "after my premoves" picture of the board.
        boolean premoveMode = isPremoveModeActive();
        Piece[][] premoveBoard = premoveMode ? premoveView() : board;
        boolean canPremoveFrom = premoveMode
                && premoveBoard[r][c] != null
                && isPremoverPiece(premoveBoard[r][c])
                && !(animating && r == animToRow && c == animToCol);   // about to be captured
        boolean holdingPremove = premoveMode && selectedPiece != null && isPremoverPiece(selectedPiece);
        if (holdingPremove && isPassAndPlay() && isOwn) {
            // two players: the side to move takes a piece -- the waiting side lets go of theirs
            dropSelection();
            holdingPremove = false;
        }

        // (two players: the side to move holding a piece and clicking an enemy piece is a capture)
        boolean holdingNormal = selectedPiece != null && !isPremoverPiece(selectedPiece);
        if (premoveMode && (!isPassAndPlay() || holdingPremove || (canPremoveFrom && !holdingNormal))) {
            if (selectedPiece == null) {
                if (canPremoveFrom) {
                    selectForPremove(premoveBoard, r, c);
                } else {
                    // a click on an empty square or an enemy piece cancels all premoves
                    clearPremoves();
                    dropSelection();
                    repaint();
                }
                return;
            }
            if (canPremoveFrom) {
                // another of your pieces: switch to it (dragging onto your own piece
                // is still a premove -- that is decided on release)
                selectForPremove(premoveBoard, r, c);
                return;
            }
            // empty or enemy square while holding a piece: the release decides
            draggedPiece = selectedPiece;
            dragX = pressX;
            dragY = pressY;
            return;
        }

        if (animating) return;     // only premoves may start while a piece is still moving
        canPremoveFrom = false;    // from here on it's an ordinary move by the side to move

        if (selectedPiece == null) {
            // --- nothing selected yet: select if own piece or start premove ---
            if (isOwn || canPremoveFrom) {
                selectedPiece = board[r][c];
                selectedRow   = r;
                selectedCol   = c;
                draggedPiece  = selectedPiece;
                tabPieceSelectionConfirmed = false;
                dragX = pressX;
                dragY = pressY;
                

                possibleMoves.clear();
                if (canPremoveFrom) {
                    possibleMoves.addAll(getPseudoMovesForPiece(r, c));
                } else {
                    for (int[] m : getActiveLegalMoves(whiteTurn))
                        if (m[0] == r && m[1] == c) possibleMoves.add(m);
                }
                repaint();
            }
            // In online/bot mode, don't allow selecting opponent pieces at all
            else if ((onlineMode || isBotGame) && board[r][c] != null) {
                // Clicked on opponent piece - do nothing
                return;
            }
            return;   // nothing more to do on first press
        }

        // --- something already selected ---
        // Chess960: with the king selected, its own castling rook is a move, not a new selection
        boolean castleOntoRook = false;
        if (isOwn && selectedPiece instanceof King && isCastle960(selectedRow, selectedCol, r, c)) {
            for (int[] m : possibleMoves) {
                if (m[0] == selectedRow && m[1] == selectedCol && m[2] == r && m[3] == c) { castleOntoRook = true; break; }
            }
        }
        if (castleOntoRook) {
            draggedPiece = selectedPiece;
            dragX = pressX;
            dragY = pressY;
            return;
        }
        if (isOwn || canPremoveFrom) {
            // pressed another own piece â†’ switch selection
            selectedPiece = board[r][c];
            selectedRow   = r;
            selectedCol   = c;
            draggedPiece  = selectedPiece;
            tabPieceSelectionConfirmed = false;
            dragX = pressX;
            dragY = pressY;
            

            possibleMoves.clear();
            if (canPremoveFrom) {
                possibleMoves.addAll(getPseudoMovesForPiece(r, c));
            } else {
                for (int[] m : getActiveLegalMoves(whiteTurn))
                    if (m[0] == r && m[1] == c) possibleMoves.add(m);
            }
            repaint();
            return;
        }
        
        // In online/bot mode, clicking opponent piece while piece selected should not grab it
        if ((onlineMode || isBotGame) && board[r][c] != null && 
            board[r][c].isWhite() != (isBotGame ? playerIsWhite : localIsWhite)) {
            // Attempting to grab opponent piece - treat as move attempt instead
            draggedPiece = selectedPiece;
            dragX = pressX;
            dragY = pressY;
            return;
        }

        // pressed on empty/enemy square while piece is selected â†’
        // keep draggedPiece ready (in case user drags instead of clicking).
        // Actual move attempt happens in mouseReleased.
        draggedPiece = selectedPiece;
        dragX = pressX;
        dragY = pressY;
    }

    @Override 
    public void mouseReleased(MouseEvent e) {
        if (urielChooserActive) return;

        // === RIGHT RELEASE: finalize arrow or toggle red square ===
        if (SwingUtilities.isRightMouseButton(e) && drawingArrow) {
            int col = mouseCol(e);
            int row = mouseRow(e);

            // Handle out of bounds
            if (row < 0 || row > 7 || col < 0 || col > 7) {
                drawingArrow = false;
                arrowFromRow = arrowFromCol = arrowToRow = arrowToCol = -1;
                repaint();
                return;
            }

            if (boardFlipped) {
                row = 7 - row;
                col = 7 - col;
            }

            // Check if this is a drag (different square) or just a click (same square)
            if (arrowFromRow == row && arrowFromCol == col) {
                // Just a click - toggle red square only
                boolean removed = false;
                for (int i = 0; i < markedSquares.size(); i++) {
                    MarkedSquare ms = markedSquares.get(i);
                    if (ms.row == row && ms.col == col) {
                        markedSquares.remove(i);
                        removed = true;
                        break;
                    }
                }
                if (!removed) {
                    MarkedSquare ms = new MarkedSquare(row, col);
                    ms.green = e.isControlDown();
                    markedSquares.add(ms);
                }
            } else {
                // This is a drag - toggle same arrow (same from/to)
                boolean greenArrow = e.isControlDown();
                boolean removed = false;
                for (int i = 0; i < arrows.size(); i++) {
                    Arrow a = arrows.get(i);
                    if (a.fromRow == arrowFromRow && a.fromCol == arrowFromCol
                            && a.toRow == row && a.toCol == col
                            && a.green == greenArrow) {
                        arrows.remove(i);
                        removed = true;
                        break;
                    }
                }
                if (!removed) {
                    arrows.add(new Arrow(
                        arrowFromRow,
                        arrowFromCol,
                        row,
                        col,
                        greenArrow
                    ));
                }
            }

            drawingArrow = false;
            arrowFromRow = arrowFromCol = arrowToRow = arrowToCol = -1;
            repaint();
            return;
        }
        if (SwingUtilities.isRightMouseButton(e)) return;

        if (!inputEnabled) {
            selectedPiece = null; dragging = false; draggedPiece = null;
            wasDragged = false; possibleMoves.clear(); repaint();
            return;
        }
        if (viewingPast && analysisMode) {
            branchFromHere();
        } else if (viewingPast) {
            animateToState(getLatestStateIndex());
            viewingPast = false;
            selectedPiece = null; dragging = false; draggedPiece = null;
            wasDragged = false; possibleMoves.clear(); repaint();
            return;
        }
        if (pendingEndermanPiecePick) {
            int col = mouseCol(e);
            int row = mouseRow(e);
            if (row < 0 || row > 7 || col < 0 || col > 7) {
                repaint();
                return;
            }
            if (boardFlipped) { row = 7 - row; col = 7 - col; }
            Piece p = board[row][col];
            if (p == null) {
                repaint();
                return;
            }
            boolean endermanCasterWhite = pendingEndermanSideWhite;
            activateEndermanPhase(endermanCasterWhite, row, col);
            if (gameController != null) {
                gameController.onLocalSpellPhase(SPELL_PHASE_ENDERMAN, endermanCasterWhite, row, col);
            }
            repaint();
            return;
        }
        if (pendingBomberRookPick) {
            int col = mouseCol(e);
            int row = mouseRow(e);
            if (row < 0 || row > 7 || col < 0 || col > 7) {
                clearBomberState(true);
                repaint();
                return;
            }
            if (boardFlipped) { row = 7 - row; col = 7 - col; }
            Piece p = board[row][col];
            boolean validRook = p instanceof Rook
                    && p.isWhite() == pendingBomberSideWhite
                    && p.isWhite() == whiteTurn
                    && p.getFrozenTurnsRemaining() <= 0
                    && p.getResurrectCooldownTurnsRemaining() <= 0;
            if (!validRook) {
                clearBomberState(true);
                repaint();
                return;
            }
            pendingBomberRookPick = false;
            bomberPrimedRookRow = row;
            bomberPrimedRookCol = col;
            bomberPrimedSideWhite = p.isWhite();
            if (gameController != null) {
                gameController.onLocalSpellPhase(SPELL_PHASE_BOMBER_PRIME, bomberPrimedSideWhite, row, col);
            }
            selectedPiece = p;
            selectedRow = row;
            selectedCol = col;
            draggedPiece = p;
            possibleMoves.clear();
            for (int[] m : getActiveLegalMoves(whiteTurn)) {
                if (m[0] == row && m[1] == col) possibleMoves.add(m);
            }
            if (gameController != null) {
                gameController.cancelPendingSpellSelection(bomberPrimedSideWhite, SpellManager.BOMBER);
            }
            repaint();
            return;
        }
        if (pendingSpellTargetingId != null) {
            int col = mouseCol(e);
            int row = mouseRow(e);
            if (row < 0 || row > 7 || col < 0 || col > 7) {
                repaint();
                return;
            }
            if (boardFlipped) { row = 7 - row; col = 7 - col; }
            if (tryResolvePendingSpellTargeting(row, col)) return;
        }
        if (pendingDuckPlacement) {
            if (!duckPlacementIsMine()) return;      // online: the opponent is placing their duck
            int col = mouseCol(e);
            int row = mouseRow(e);
            if (row < 0 || row > 7 || col < 0 || col > 7) {
                duckDragging = false;
                duckPressedOnDuck = false;
                wasDragged = false;
                setCursor(Cursor.getDefaultCursor());
                repaint();
                return;
            }
            if (boardFlipped) { row = 7 - row; col = 7 - col; }

            boolean isCurrentDuckSquare = isDuckSquare(row, col);
            if (duckPressedOnDuck && !wasDragged && isCurrentDuckSquare) {
                duckSelected = !duckSelected;
                duckDragging = false;
                duckPressedOnDuck = false;
                setCursor(Cursor.getDefaultCursor());
                repaint();
                return;
            }

            boolean shouldPlace = board[row][col] == null && !isCurrentDuckSquare;
            if (shouldPlace && (duckSelected || duckPressedOnDuck || !wasDragged)) {
                completeDuckPlacementAndEndTurn(row, col);
            } else {
                repaint();
            }
            duckDragging = false;
            duckPressedOnDuck = false;
            wasDragged = false;
            setCursor(Cursor.getDefaultCursor());
            return;
        }
        if (pendingUrielPlacement) {
            int col = mouseCol(e);
            int row = mouseRow(e);
            if (row < 0 || row > 7 || col < 0 || col > 7) {
                repaint();
                return;
            }
            if (boardFlipped) { row = 7 - row; col = 7 - col; }
            tryResolvePendingUrielPlacement(row, col);
            return;
        }
        if (selectedPiece == null) { dragging = false; draggedPiece = null; wasDragged = false; return; }

        // stop ghost
        dragging     = false;
        draggedPiece = null;

        int col = mouseCol(e);
        int row = mouseRow(e);

        // --- released outside the board ---
        if (row < 0 || row > 7 || col < 0 || col > 7) {
            if (wasDragged) {
                // drag that went off-board â†’ cancel move, deselect
                selectedPiece = null; possibleMoves.clear();
            }
            // pure click off-board while piece selected â†’ keep selection
            wasDragged = false;
            setCursor(Cursor.getDefaultCursor());
            repaint();
            return;
        }

        if (boardFlipped) { row = 7 - row; col = 7 - col; }

        // --- holding a piece while it's the opponent's turn: this is a premove ---
        if (isPremoveSelection()) {
            if (row == selectedRow && col == selectedCol) {
                if (!wasDragged && clickedSelectedOnPress) dropSelection();
                wasDragged = false;
                clickedSelectedOnPress = false;
                setCursor(Cursor.getDefaultCursor());
                repaint();
                return;
            }
            queuePremoveFromSelection(row, col);
            return;
        }
        // (a premove-picked piece whose turn has since come: only keep it if it's really there)
        if (selectedPiece != null && board[selectedRow][selectedCol] != selectedPiece) {
            dropSelection();
            repaint();
            return;
        }
        final int toRow = row, toCol = castleDropTarget(selectedRow, selectedCol, row, col);

        // --- released on the same square as the selected piece ---
        if (toRow == selectedRow && toCol == selectedCol) {
            if (!wasDragged) {
                // Keep first single-click selection; only toggle off if the press
                // started on the currently-selected square.
                if (clickedSelectedOnPress) {
                    selectedPiece = null;
                    possibleMoves.clear();
                }
            }
            // if it WAS dragged but landed back â†’ keep selection (no deselect)
            wasDragged = false;
            clickedSelectedOnPress = false;
            
            repaint();
            return;
        }

        // --- check legality ---
        boolean moveLegal = false;
        for (int[] m : getActiveLegalMoves(whiteTurn)) {
            if (m[0] == selectedRow && m[1] == selectedCol && m[2] == toRow && m[3] == toCol) {
                moveLegal = true; break;
            }
        }

        if (!moveLegal) {
            Piece illegalTarget = board[toRow][toCol];
            boolean triedShieldCapture = illegalTarget != null
                    && illegalTarget.isWhite() != whiteTurn
                    && illegalTarget.getShieldedTurnsRemaining() > 0;
            if (!triedShieldCapture && selectedPiece instanceof Pawn && board[toRow][toCol] == null
                    && Math.abs(toCol - selectedCol) == 1 && toRow - selectedRow == (whiteTurn ? -1 : 1)) {
                Piece epTarget = board[selectedRow][toCol];
                triedShieldCapture = epTarget != null
                        && epTarget.isWhite() != whiteTurn
                        && epTarget.getShieldedTurnsRemaining() > 0;
            }
            if (triedShieldCapture) {
                events.publish(GameEvent.of(GameEvent.Kind.CAPTURE_BLOCKED));
            }
            // illegal target: feedback
            if (!fogOfWarEnabled && !isDuckChessMode() && kingInCheck(board, whiteTurn)) {
                for (int r2 = 0; r2 < 8; r2++)
                    for (int c2 = 0; c2 < 8; c2++)
                        if (board[r2][c2] instanceof King && board[r2][c2].isWhite() == whiteTurn) {
                            blinkKingRow = r2; blinkKingCol = c2; blinkCount = 0;
                            blinkKingInCheck(); break;
                        }
            }
            vibrateRow = selectedRow;
            vibrateCol = selectedCol;
            vibratePiece = board[selectedRow][selectedCol];
            vibrateCount = 0;
            if (!triedShieldCapture) events.publish(GameEvent.of(GameEvent.Kind.ILLEGAL_MOVE));   // (the shield has its own sound)
            vibrateIllegalMove();
            selectedPiece = null; possibleMoves.clear();
            wasDragged = false;
            setCursor(Cursor.getDefaultCursor());
            repaint();
            return;
        }

        // Settings > Gameplay > Confirm moves (games against a bot or online)
        if ((isBotGame || onlineMode) && AppSettings.confirmMoves()) {
            dragging = false;
            draggedPiece = null;
            repaint();
            String move = (char) ('a' + selectedCol) + "" + (8 - selectedRow)
                    + " \u2192 " + (char) ('a' + toCol) + (8 - toRow);
            if (!GameDialogs.confirm(this, "Confirm move", "Play " + move + "?", "Play", "Cancel", false)) {
                selectedPiece = null;
                possibleMoves.clear();
                wasDragged = false;
                setCursor(Cursor.getDefaultCursor());
                repaint();
                return;
            }
        }

        // ====== LEGAL MOVE ======
        int fromRow = selectedRow, fromCol = selectedCol;
        Piece movePiece = board[fromRow][fromCol];
        if (endermanPhaseActive && whiteTurn == endermanPhaseSideWhite) {
            endermanConsumePending = true;
            endermanConsumeSideWhite = whiteTurn;
        }
        boolean bomberMove = movePiece instanceof Rook && isBomberPrimedForSquare(fromRow, fromCol, whiteTurn);
        if (bomberMove) {
            Piece dest = board[toRow][toCol];
            boolean capture = dest != null && dest.isWhite() != whiteTurn
                    && !(dest instanceof King)
                    && dest.getShieldedTurnsRemaining() <= 0;
            if (capture) {
                movePiece.setBombRookTurnsRemaining(Math.max(1, movePiece.getBombRookTurnsRemaining()));
                bomberConsumePending = true;
                bomberConsumeSideWhite = whiteTurn;
            } else {
                movePiece.setBombRookTurnsRemaining(0);
                bomberConsumePending = false;
                bomberConsumeSideWhite = false;
            }
            bomberPrimedRookRow = -1;
            bomberPrimedRookCol = -1;
            bomberPrimedSideWhite = false;
        } else if (bomberPrimedRookRow != -1) {
            clearBomberState(false);
        }
        boolean endermanTeleportMove = endermanPhaseActive && whiteTurn == endermanPhaseSideWhite;
        boolean draggedMove = wasDragged;
        boolean animate = animationsEnabled && !endermanTeleportMove && !draggedMove;
        wasDragged = false;
        selectedPiece = null;
        possibleMoves.clear();

        if (endermanTeleportMove) {
            queueEndermanTeleportAfterCard(fromRow, fromCol, toRow, toCol);
        } else if (animate) {
            executeAnimated(fromRow, fromCol, toRow, toCol);
        } else {
            executeInstant(fromRow, fromCol, toRow, toCol);
        }
    }

    @Override public void mouseClicked(MouseEvent e) {}
    @Override public void mouseEntered(MouseEvent e) {}
    @Override public void mouseExited(MouseEvent e) {
        if (urielChooserActive) {
            urielChooserHoverIndex = -1;
            setCursor(Cursor.getDefaultCursor());
            repaint();
            return;
        }
        urielHoverRow = -1;
        urielHoverCol = -1;
        setCursor(Cursor.getDefaultCursor());
        if (pendingUrielPlacement) repaint();
    }
    
    @Override
    public void mouseDragged(MouseEvent e) {
        if (urielChooserActive) return;

        // === RIGHT DRAG: update arrow target ===
        if (drawingArrow && SwingUtilities.isRightMouseButton(e)) {
            int col = mouseCol(e);
            int row = mouseRow(e);

            if (row >= 0 && row < 8 && col >= 0 && col < 8) {
                if (boardFlipped) {
                    row = 7 - row;
                    col = 7 - col;
                }
                arrowToRow = row;
                arrowToCol = col;
                repaint();
            }
            return;
        }

        if (pendingDuckPlacement && duckSelected && duckPressedOnDuck) {
            duckDragX = logicalMouseX(e);
            duckDragY = logicalMouseY(e);
            if (!wasDragged) {
                int dx = duckDragX - pressX, dy = duckDragY - pressY;
                if (dx * dx + dy * dy >= DRAG_THRESHOLD * DRAG_THRESHOLD) {
                    wasDragged = true;
                    duckDragging = true;
                    setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
                }
            }
            if (duckDragging) repaint();
            return;
        }

        if (SwingUtilities.isRightMouseButton(e)) return;
        if (!inputEnabled || draggedPiece == null) return;

        dragX = logicalMouseX(e);
        dragY = logicalMouseY(e);

        if (!wasDragged) {
            int dx = dragX - pressX, dy = dragY - pressY;
            if (dx * dx + dy * dy >= DRAG_THRESHOLD * DRAG_THRESHOLD) {
                wasDragged = true;
                dragging   = true;
                setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
            }
        }
        if (dragging) repaint();
    }
    
    @Override
    public void mouseMoved(MouseEvent e) {
        if (!inputEnabled) { setCursor(Cursor.getDefaultCursor()); return; }
        if (animating || dragging || isDuckPlacementAnimating()) return;

        if (urielChooserActive) {
            int hovered = urielChooserSelectedIndex < 0
                ? findUrielChooserCardAt(logicalMouseX(e), logicalMouseY(e))
                : -1;
            if (hovered != urielChooserHoverIndex) {
                urielChooserHoverIndex = hovered;
                repaint();
            }
            setCursor(hovered >= 0
                ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
                : Cursor.getDefaultCursor());
            return;
        }
        
        int col = mouseCol(e);
        int row = mouseRow(e);
        
        if (row < 0 || row > 7 || col < 0 || col > 7) {
            setCursor(Cursor.getDefaultCursor());
            return;
        }
        
        if (boardFlipped) {
            row = 7 - row;
            col = 7 - col;
        }

        if (pendingDuckPlacement) {
            if (duckPlacementIsMine() && (isDuckSquare(row, col) || board[row][col] == null)) {
                setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            } else {
                setCursor(Cursor.getDefaultCursor());
            }
            return;
        }

        if (pendingUrielPlacement) {
            boolean legal = board[row][col] == null && isUrielPlacementSquare(row, col);
            urielHoverRow = legal ? row : -1;
            urielHoverCol = legal ? col : -1;
            setCursor(legal ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR) : Cursor.getDefaultCursor());
            repaint();
            return;
        }
        
        Piece premovePiece = isPremoveModeActive() ? premoveView()[row][col] : null;
        if (board[row][col] != null && board[row][col].isWhite() == whiteTurn
            && (!onlineMode || whiteTurn == localIsWhite)
            && (!isBotGame || board[row][col].isWhite() == playerIsWhite)) {
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        } else if (premovePiece != null && isPremoverPiece(premovePiece)) {
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        } else {
            setCursor(Cursor.getDefaultCursor());
        }
    }
}
