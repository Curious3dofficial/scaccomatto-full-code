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
 * The game board's link to the rules (com.scaccomatto.core): legal moves, check, FEN,
 * castling rights, draws, what a player can see.
 */
abstract class BoardRules extends BoardState {

    public String getCurrentFEN() {
    return generateFEN();
    }

    public java.util.List<String> getMoveHistoryFEN() {
        return new java.util.ArrayList<>(moveHistoryFEN);
    }

    public java.util.List<String> getFensBeforeEachMove() {
        java.util.ArrayList<String> out = new java.util.ArrayList<>();
        if (moveHistoryFEN.size() <= 1) return out;
        for (int i = 0; i < moveHistoryFEN.size() - 1; i++) {
            out.add(moveHistoryFEN.get(i));
        }
        return out;
    }

    public java.util.List<String> getUciMoveHistoryFromStates() {
        java.util.ArrayList<String> moves = new java.util.ArrayList<>();
        if (boardStates.size() <= 1) return moves;
        for (int i = 0; i < boardStates.size() - 1; i++) {
            Piece[][] fromState = boardStates.get(i);
            Piece[][] toState = boardStates.get(i + 1);
            int[] rec = i + 1 < stateMoves.size() ? stateMoves.get(i + 1) : null;
            if (rec != null) {                  // the move as it was played (always right, Atomic too)
                String uci = toUciSquare(rec[1], rec[0]) + toUciSquare(rec[3], rec[2]);
                if (rec.length > 4 && rec[4] != 0) uci += (char) rec[4];
                moves.add(uci);
                continue;
            }
            int[] m = inferTransitionMove(fromState, toState);
            if (m == null) continue;
            int sr = m[0], sc = m[1], tr = m[2], tc = m[3];
            Piece moving = fromState[sr][sc];
            if (moving == null) continue;

            String uci = toUciSquare(sc, sr) + toUciSquare(tc, tr);
            if (moving instanceof Pawn && (tr == 0 || tr == 7)) {
                Piece promoted = toState[tr][tc];
                char promo = promotionSuffix(promoted);
                if (promo != 0) uci += promo;
            }
            moves.add(uci);
        }
        return moves;
    }

    String toUciSquare(int col, int row) {
        char file = (char) ('a' + col);
        char rank = (char) ('8' - row);
        return "" + file + rank;
    }
        public String generateFEN() {
        StringBuilder fen = new StringBuilder();
        
        // 1. Piece placement (from rank 8 to rank 1)
        for (int r = 0; r < 8; r++) {
            int emptyCount = 0;
            for (int c = 0; c < 8; c++) {
                if (board[r][c] == null) {
                    emptyCount++;
                } else {
                    if (emptyCount > 0) {
                        fen.append(emptyCount);
                        emptyCount = 0;   // the run has been written; start counting again
                    }
                    fen.append(getPieceFENChar(board[r][c]));
                }
            }
            if (emptyCount > 0) {
                fen.append(emptyCount);
            }
            if (r < 7) {
                fen.append('/');
            }
        }
        
        // 2. Active color
        fen.append(' ').append(whiteTurn ? 'w' : 'b');
        
        // 3. Castling availability
        fen.append(' ').append(getCastlingAvailability());
        
        // 4. En passant target square
        fen.append(' ').append(getEnPassantTargetSquare());
        
        // 5. Halfmove clock
        fen.append(' ').append(halfmoveClock);
        
        // 6. Fullmove number
        fen.append(' ').append(fullmoveNumber);
        
        return fen.toString();
    }

    char getPieceFENChar(Piece piece) {
        String className = piece.getClass().getSimpleName();
        char c = ' ';
        
        switch (className) {
            case "King": c = 'k'; break;
            case "Queen": c = 'q'; break;
            case "Rook": c = 'r'; break;
            case "Bishop": c = 'b'; break;
            case "Knight": c = 'n'; break;
            case "Pawn": c = 'p'; break;
            case "Zoglin": c = 'z'; break;
        }
        
        return piece.isWhite() ? Character.toUpperCase(c) : c;
    }

    King findKing(boolean white) {
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                if (board[r][c] instanceof King && board[r][c].isWhite() == white) {
                    return (King) board[r][c];
                }
            }
        }
        return null;
    }

    int[] findKingPosition(boolean white) {
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                if (board[r][c] instanceof King && board[r][c].isWhite() == white) {
                    return new int[] { r, c };
                }
            }
        }
        return null;
    }

    public boolean isSpellChessMode() {
        return variantMode == VariantMode.SPELL_CHESS;
    }

    public boolean isAtomicMode() {
        return variantMode == VariantMode.ATOMIC;
    }

    public boolean isThreeCheckMode() {
        return variantMode == VariantMode.THREE_CHECK;
    }

    public boolean isKingOfTheHillMode() {
        return variantMode == VariantMode.KING_OF_THE_HILL;
    }

    public boolean isDuckChessMode() {
        return variantMode == VariantMode.DUCK_CHESS;
    }

    public boolean isChess960() { return chess960Position >= 0; }

    /** A Chess960 castle, written as the king moving onto its own castling rook. */
    boolean isCastle960(int fromRow, int fromCol, int toRow, int toCol) {
        if (!isChess960() || fromRow != toRow) return false;
        Piece k = board[fromRow][fromCol];
        Piece r = board[toRow][toCol];
        return k instanceof King && r instanceof Rook && k.isWhite() == r.isWhite();
    }

    /**
     * Plays a Chess960 castle: king to g/c, rook to f/d, done safely even when the
     * squares overlap (e.g. king f1 + rook g1 becomes king g1 + rook f1).
     */
    void executeCastle960(int row, int kingCol, int rookCol) {
        Piece king = board[row][kingCol];
        Piece rook = board[row][rookCol];
        Piece[][] boardBeforeMove = copyOf(board);
        boolean kingside = rookCol > kingCol;
        board[row][kingCol] = null;
        board[row][rookCol] = null;
        board[row][kingside ? 6 : 2] = king;
        board[row][kingside ? 5 : 3] = rook;
        ((King) king).setMoved(true);
        ((Rook) rook).setMoved(true);
        selectedPiece = null;
        possibleMoves.clear();
        commitMove(king, row, kingCol, row, rookCol, boardBeforeMove, null, true, false, "");
        setCursor(Cursor.getDefaultCursor());
        repaint();
    }

    boolean isCenterSquareForKingHill(int row, int col) {
        return KingOfTheHillRules.onHill(row, col);
    }

    boolean hasThreeCheckWinner() {
        return whiteChecksDelivered >= ThreeCheckRules.LIMIT || blackChecksDelivered >= ThreeCheckRules.LIMIT;
    }

    boolean[][] computeVisibilityMap(boolean viewerIsWhite) {
        // Fog of War's vision comes from the rules core; Spell Chess's fog spell (with its
        // own pieces) still works it out below
        if (usesClassicRules()) return FogOfWarRules.visibility(corePosition(whiteTurn), viewerIsWhite);
        boolean[][] visible = new boolean[8][8];
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                Piece p = board[r][c];
                if (p == null || p.isWhite() != viewerIsWhite) continue;
                visible[r][c] = true;
                addVisionForPiece(visible, p, r, c);
            }
        }
        return visible;
    }

    boolean inBounds(int r, int c) {
        return r >= 0 && r < 8 && c >= 0 && c < 8;
    }

    public PlayerState getPlayerState(boolean white) {
        return white ? whiteState : blackState;
    }

    public boolean canPlayerSeeSquare(boolean viewerWhite, int row, int col) {
        if (!inBounds(row, col)) return false;
        if (!isSpellFogActiveForViewer(viewerWhite)) return true;
        boolean[][] visibilityMap = computeVisibilityMap(viewerWhite);
        return visibilityMap[row][col];
    }

    void beginUrielPlacement(boolean sideWhite, String pieceType) {
        pendingUrielPlacement = true;
        pendingUrielSideWhite = sideWhite;
        pendingUrielPieceType = pieceType;
        urielHoverRow = -1;
        urielHoverCol = -1;
        selectedPiece = null;
        dragging = false;
        draggedPiece = null;
        refreshPendingUrielPlacementMoves();
        repaint();
    }

    void clearPendingUrielPlacement() {
        pendingUrielPlacement = false;
        pendingUrielPieceType = null;
        urielHoverRow = -1;
        urielHoverCol = -1;
        possibleMoves.clear();
    }

    void refreshPendingUrielPlacementMoves() {
        possibleMoves.clear();
        if (!pendingUrielPlacement || pendingUrielPieceType == null) return;
        List<SpellTarget> legalTargets = spellManager.getLegalTargets(((Board) this), SpellManager.URIEL, pendingUrielSideWhite);
        for (SpellTarget t : legalTargets) {
            if (t == null || t.destRow == null || t.destCol == null || t.resurrectPieceType == null) continue;
            if (!pendingUrielPieceType.equalsIgnoreCase(t.resurrectPieceType)) continue;
            possibleMoves.add(new int[]{-1, -1, t.destRow, t.destCol});
        }
    }

    void tryResolvePendingUrielPlacement(int row, int col) {
        if (!pendingUrielPlacement || !inBounds(row, col)) return;
        if (whiteTurn != pendingUrielSideWhite) {
            clearPendingUrielPlacement();
            return;
        }
        if (board[row][col] != null) return;

        SpellTarget target = new SpellTarget();
        target.resurrectPieceType = pendingUrielPieceType;
        target.destRow = row;
        target.destCol = col;
        beginDeferredSpellVisualEffects();
        String result = spellManager.castSpell(((Board) this), SpellManager.URIEL, pendingUrielSideWhite, target);
        if (result == null) {
            if (gameController != null) {
                gameController.onLocalSpellCast(SpellManager.URIEL, pendingUrielSideWhite, cloneSpellTarget(target));
            }
            clearPendingUrielPlacement();
            if (gameController != null) {
                gameController.onBoardSpellCastResolved(SpellManager.URIEL, pendingUrielSideWhite);
            }
        } else {
            cancelDeferredSpellVisualEffects();
            if (!"Cancelled.".equals(result)) {
                GameDialogs.info(this, "Spell", String.valueOf(result));
                refreshPendingUrielPlacementMoves();
            }
        }
        repaint();
    }

    boolean isPieceVisibleAt(int r, int c, boolean viewerIsWhite, boolean[][] visibilityMap) {
        Piece p = board[r][c];
        if (p == null) return false;
        if (p.isWhite() == viewerIsWhite) return true;
        return visibilityMap != null && visibilityMap[r][c];
    }

    boolean isDuckSquare(int row, int col) {
        return duckRow == row && duckCol == col;
    }

    Piece[][] boardWithDuckBlocker(Piece[][] src) {
        if (!isDuckChessMode() || duckRow < 0 || duckCol < 0) return src;
        Piece[][] copy = new Piece[8][8];
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                copy[r][c] = src[r][c];
            }
        }
        copy[duckRow][duckCol] = new Duck();
        return copy;
    }

    ArrayList<int[]> getPseudoMovesForPiece(int r, int c) {
        return getPseudoMovesForPieceOnBoard(r, c, boardWithDuckBlocker(board));
    }

    ArrayList<int[]> getPseudoMovesForPieceOnBoard(int r, int c, Piece[][] boardRef) {
        ArrayList<int[]> moves = new ArrayList<>();
        Piece p = boardRef[r][c];
        if (p == null) return moves;
        for (int tr = 0; tr < 8; tr++) {
            for (int tc = 0; tc < 8; tc++) {
                if (p.isValidMove(r, c, tr, tc, boardRef)) {
                    moves.add(new int[]{r, c, tr, tc});
                }
            }
        }
        return moves;
    }

    ArrayList<int[]> getActiveLegalMoves(boolean sideWhite) {
        if (usesClassicRules()) return classicLegalMoves(sideWhite);
        return getActiveLegalMovesRaw(sideWhite);           // Spell Chess
    }

    // ── the rules core (com.scaccomatto.core) ────────────────────────────────
    // Every mode but Spell Chess takes its legal moves from the rules core (ClassicRules and
    // the variants built on it: Three-check, King of the Hill, Atomic, Duck chess and Fog of
    // War). Spell Chess still uses the older move code further down.

    /** True when the legal moves come from the rules core (see above). */
    boolean usesClassicRules() {
        return !isSpellChessMode();
    }

    /** The rules core's rules for this game's mode. */
    ClassicRules coreRules() {
        if (fogOfWarEnabled) return FogOfWarRules.INSTANCE;
        if (isAtomicMode()) return AtomicRules.INSTANCE;
        if (isDuckChessMode()) return DuckRules.INSTANCE;
        if (isThreeCheckMode()) return ThreeCheckRules.INSTANCE;
        if (isKingOfTheHillMode()) return KingOfTheHillRules.INSTANCE;
        return ClassicRules.INSTANCE;
    }

    /**
     * Legal moves for {@code sideWhite} from the rules core, written the way this board
     * writes them: {fromRow, fromCol, toRow, toCol}, a promotion once (not once per piece),
     * castling as the king's two-square move -- or, in Chess960, the king onto its rook.
     */
    ArrayList<int[]> classicLegalMoves(boolean sideWhite) {
        ArrayList<int[]> out = new ArrayList<>();
        java.util.HashSet<Integer> seen = new java.util.HashSet<>();
        Position pos = corePosition(sideWhite);
        // Duck chess: only the piece move here; the duck's square is picked afterwards
        List<CoreMove> moves = isDuckChessMode() ? DuckRules.INSTANCE.pieceMoves(pos) : coreRules().legalMoves(pos);
        for (CoreMove m : moves) {
            int toCol = m.castle && isChess960() ? m.rookFromCol : m.toCol;
            int key = ((m.fromRow * 8 + m.fromCol) * 8 + m.toRow) * 8 + toCol;
            if (seen.add(key)) out.add(new int[] {m.fromRow, m.fromCol, m.toRow, toCol});
        }
        return out;
    }

    /**
     * This board as a rules-core position with {@code sideWhite} to move. Castling rights
     * come from the kings' and rooks' "has moved" flags (Chess960: the set-up's own
     * castling rooks), en passant from the pawn that just went two squares.
     */
    Position corePosition(boolean sideWhite) {
        CorePiece[][] squares = corePieces(board);
        int[] kingCol = {-1, -1};
        for (int c = 0; c < 8; c++) {
            if (squares[7][c] == CorePiece.of(PieceType.KING, true)) kingCol[0] = c;
            if (squares[0][c] == CorePiece.of(PieceType.KING, false)) kingCol[1] = c;
        }
        int[] rooks = {-1, -1, -1, -1};
        for (int side = 0; side < 2; side++) {
            boolean white = side == 0;
            int row = white ? 7 : 0, k = kingCol[side];
            if (k < 0 || ((King) board[row][k]).hasMoved()) continue;
            for (int s = 0; s < 2; s++) {
                boolean kingside = s == 0;
                int col = isChess960() ? (kingside ? castleRookColKingside : castleRookColQueenside) : (kingside ? 7 : 0);
                Piece rook = board[row][col];
                if (!(rook instanceof Rook) || rook.isWhite() != white || ((Rook) rook).hasMoved()) continue;
                if (kingside ? col <= k : col >= k) continue;
                rooks[side * 2 + s] = col;
            }
        }
        int epCol = -1;
        if (sideWhite == whiteTurn) {
            int row = sideWhite ? 3 : 4;            // the other side's pawn that just went two squares
            for (int c = 0; c < 8; c++) {
                Piece p = board[row][c];
                if (p instanceof Pawn && p.isWhite() != sideWhite && ((Pawn) p).justMovedTwo()) epCol = c;
            }
        }
        Position pos = Position.of(squares, sideWhite, rooks, epCol, halfmoveClock, fullmoveNumber);
        return isDuckChessMode() && duckRow >= 0 ? pos.withDuck(duckRow, duckCol) : pos;
    }

    /**
     * Spell Chess: {@code board} for the Spell Chess rules (com.scaccomatto.core.spell), with
     * {@code sideWhite} to move -- the pieces with their spell effects, and the piece an
     * Enderman teleport has lifted off (if it's that side's teleport).
     */
    com.scaccomatto.core.spell.SpellBoard spellBoard(Piece[][] board, boolean sideWhite) {
        com.scaccomatto.core.spell.SpellPiece[][] sq = new com.scaccomatto.core.spell.SpellPiece[8][8];
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                Piece p = board[r][c];
                if (p == null || p instanceof Duck) continue;
                PieceType t = p instanceof Zoglin ? null
                        : p instanceof Pawn ? PieceType.PAWN
                        : p instanceof Knight ? PieceType.KNIGHT
                        : p instanceof Bishop ? PieceType.BISHOP
                        : p instanceof Rook ? PieceType.ROOK
                        : p instanceof Queen ? PieceType.QUEEN
                        : PieceType.KING;
                boolean moved = p instanceof King ? ((King) p).hasMoved() : p instanceof Rook && ((Rook) p).hasMoved();
                sq[r][c] = new com.scaccomatto.core.spell.SpellPiece(t, p.isWhite(), p.getFrozenTurnsRemaining(),
                        p.getShieldedTurnsRemaining(), p.getBombRookTurnsRemaining(),
                        p.getResurrectCooldownTurnsRemaining(), moved, p instanceof Pawn && ((Pawn) p).justMovedTwo());
            }
        }
        boolean lift = endermanPhaseActive && sideWhite == endermanPhaseSideWhite && inBounds(endermanPhaseRow, endermanPhaseCol);
        return new com.scaccomatto.core.spell.SpellBoard(sq, sideWhite, lift ? endermanPhaseRow : -1, lift ? endermanPhaseCol : -1);
    }

    /**
     * Is {@code white}'s king attacked on {@code b}? The single place the board asks this.
     * The rules core answers for the plain chess modes; the others (Atomic, Duck, Fog of
     * War, Spell Chess) keep the older check code until they get their own rules.
     */
    boolean kingInCheck(Piece[][] b, boolean white) {
        if (!usesClassicRules()) return com.scaccomatto.core.spell.SpellRules.inCheck(spellBoard(b, white), white);
        return ClassicRules.INSTANCE.inCheck(Position.of(corePieces(b), white, NO_CASTLING, -1, 0, 1), white);
    }

    /** Spell Chess, the one mode the classic rules core doesn't cover: its own rules (SpellRules). */
    ArrayList<int[]> getActiveLegalMovesRaw(boolean sideWhite) {
        return new ArrayList<>(com.scaccomatto.core.spell.SpellRules.legalMoves(spellBoard(board, sideWhite)));
    }

    /** Where the duck may go now (the rules core's Duck chess rules): written as {-1, -1, row, col}. */
    ArrayList<int[]> getDuckPlacementMoves() {
        ArrayList<int[]> moves = new ArrayList<>();
        for (int[] sq : DuckRules.INSTANCE.duckSquares(corePosition(whiteTurn))) {
            moves.add(new int[] { -1, -1, sq[0], sq[1] });
        }
        return moves;
    }

    /** Whether the duck waiting to be placed is this player's to place (online: only the mover's). */
    boolean duckPlacementIsMine() {
        return !onlineMode || pendingDuckPlacementSideWhite == localIsWhite;
    }

    /** Online: the opponent placed the duck after their move. */
    void applyRemoteDuckPlacement(boolean moverWhite, int row, int col) {
        if (!isDuckChessMode() || !inBounds(row, col)) return;
        if (pendingDuckPlacement && pendingDuckPlacementSideWhite == moverWhite && !duckPlacementIsMine()
                && !duckMoveAnimating) {
            queuedRemoteDuck = null;
            completeDuckPlacementAndEndTurn(row, col);
        } else {
            queuedRemoteDuck = new int[] {moverWhite ? 1 : 0, row, col};   // their move is still being shown
        }
    }

    void beginDuckPlacementPhase() {
        pendingDuckPlacement = true;
        pendingDuckPlacementSideWhite = whiteTurn;
        selectedPiece = null;
        draggedPiece = null;
        dragging = false;
        wasDragged = false;
        duckSelected = false;
        duckDragging = false;
        duckPressedOnDuck = false;
        duckMoveAnimating = false;
        possibleMoves.clear();
        if (duckPlacementIsMine()) {
            possibleMoves.addAll(getDuckPlacementMoves());
        } else if (queuedRemoteDuck != null) {
            // the opponent's duck already arrived: put it down now
            int[] q = queuedRemoteDuck;
            SwingUtilities.invokeLater(() -> applyRemoteDuckPlacement(q[0] == 1, q[1], q[2]));
        }
        repaint();
    }

    void completeDuckPlacementAndEndTurn(int row, int col) {
        if (board[row][col] != null || isDuckSquare(row, col)) return;
        int fromRow = duckRow;
        int fromCol = duckCol;
        duckSelected = false;
        duckDragging = false;
        duckPressedOnDuck = false;

        if (fromRow >= 0 && fromCol >= 0 && animationsEnabled) {
            // thrown, not slid: a longer throw takes a little longer; the opponent's is a bit slower
            double squares = Math.hypot(row - fromRow, col - fromCol);
            long throwMs = Math.min(480L, Math.round(240 + 35 * squares));
            duckAnimMs = duckPlacementIsMine() ? throwMs : Math.round(throwMs * 1.25);
            duckThrowBend = Math.random() < 0.5 ? -1f : 1f;
            duckMoveAnimating = true;
            duckAnimFromRow = fromRow;
            duckAnimFromCol = fromCol;
            duckAnimToRow = row;
            duckAnimToCol = col;
            duckAnimStartMs = System.currentTimeMillis();
            // a soft rubber thud, the moment it touches down (before its small hop)
            Timer land = new Timer(Math.round(duckAnimMs * 0.80f), ev -> events.publish(GameEvent.of(GameEvent.Kind.DUCK_LANDED)));
            land.setRepeats(false);
            land.start();
            duckLandSoundDone = true;

            Timer timer = new Timer(AnimationTiming.FRAME_DELAY_MS, null);
            timer.addActionListener(ev -> {
                if (!isDuckPlacementAnimating()) {
                    ((Timer) ev.getSource()).stop();
                    finalizeDuckPlacementAndEndTurn(row, col);
                } else {
                    repaint();
                }
            });
            timer.start();
            repaint();
            return;
        }
        finalizeDuckPlacementAndEndTurn(row, col);
    }

    void finalizeDuckPlacementAndEndTurn(int row, int col) {
        if (duckRow < 0 || duckCol < 0) {
            startDuckPop();                                   // its very first appearance
            events.publish(GameEvent.of(GameEvent.Kind.DUCK_APPEARED));
        } else if (!duckLandSoundDone) {
            events.publish(GameEvent.of(GameEvent.Kind.DUCK_LANDED));     // moved without the throw animation
        }
        duckLandSoundDone = false;
        // online: tell the other side where our duck went (theirs came to us the same way)
        if (onlineMode && gameController != null && duckPlacementIsMine()) {
            gameController.onLocalSpellPhase(DUCK_PHASE, pendingDuckPlacementSideWhite, row, col);
        }
        duckRow = row;
        duckCol = col;
        duckMoveAnimating = false;
        pendingDuckPlacement = false;
        pendingDuckPlacementSideWhite = false;
        possibleMoves.clear();

        whiteTurn = !whiteTurn;
        processSpellTurnStart(whiteTurn);
        if (autoFlipEnabled) {
            boardFlipped = !boardFlipped;
        }

        saveBoardState();
        recordCurrentPosition();

        if (analysisMode && analysisGame != null) analysisGame.onPositionChanged();

        String drawReason = getAutomaticDrawReason();
        if (drawReason != null) {
            if (gameController != null) gameController.stopTimer();
            setInputEnabled(false);
            if (gameController != null) {
                gameController.showInGameInfoPopup("Draw", drawReason);
            } else {
                GameDialogs.info(((Board) BoardRules.this), "Game over", String.valueOf(drawReason));
            }
        } else if (gameController != null) {
            // the turn really ends here (after the duck lands), so this is when the clocks
            // swap -- the piece move alone returns early and never told the game
            gameController.switchTurn();
        }
        repaint();
    }
    
    public void setShowLegalMoves(boolean show) {
        this.showLegalMovesEnabled = show;
        repaint();
    }

    /** Analysis only: start every game/replay from this FEN instead of the normal setup; null restores it. */
    public void setCustomStartFen(String fen) { customStartFen = fen; }

    public String getCustomStartFen() { return customStartFen; }
    
    public boolean isAnalysisMode() {
        return analysisMode;
    }

    boolean isUrielPlacementSquare(int row, int col) {
        for (int[] move : possibleMoves) {
            if (move != null && move.length >= 4 && move[2] == row && move[3] == col) return true;
        }
        return false;
    }
    
    
    boolean applyCastling(boolean kingside) {
        int row = whiteTurn ? 7 : 0;
        int kingCol = 4;
        int rookCol = kingside ? 7 : 0;
        int newKingCol = kingside ? 6 : 2;
        int newRookCol = kingside ? 5 : 3;
        
        Piece king = board[row][kingCol];
        Piece rook = board[row][rookCol];
        
        if (!(king instanceof King) || !(rook instanceof Rook)) return false;
        if (king.isWhite() != whiteTurn) return false;
        
        // Verify this is a legal move
        ArrayList<int[]> legalMoves = getActiveLegalMoves(whiteTurn);
        
        boolean isLegal = false;
        for (int[] move : legalMoves) {
            if (move[0] == row && move[1] == kingCol && 
                move[2] == row && move[3] == newKingCol) {
                isLegal = true;
                break;
            }
        }
        
        if (!isLegal) return false;
        
        return applyMoveProgrammatically(row, kingCol, row, newKingCol, null);
    }

    public boolean hasSufficientMaterialToMate(boolean whiteSide) {
        if (usesClassicRules()) return ClassicRules.INSTANCE.canMate(corePosition(whiteTurn), whiteSide);
        int bishops = 0;
        int knights = 0;
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                Piece p = board[r][c];
                if (p == null || p.isWhite() != whiteSide) continue;
                if (p instanceof King) continue;
                if (p instanceof Pawn || p instanceof Rook || p instanceof Queen) return true;
                if (p instanceof Bishop) bishops++;
                else if (p instanceof Knight) knights++;
            }
        }
        if (bishops >= 2) return true;
        if (bishops >= 1 && knights >= 1) return true;
        return false;
    }

    boolean isInsufficientMaterialDraw() {
        return !hasSufficientMaterialToMate(true) && !hasSufficientMaterialToMate(false);
    }

    String getAutomaticDrawReason() {
        if (isInsufficientMaterialDraw()) {
            return "Draw by insufficient material.";
        }
        int repetitionCount = positionCounts.getOrDefault(getPositionKey(), 0);
        if (repetitionCount >= 5) {
            return "Draw by fivefold repetition.";
        }
        if (repetitionCount >= 3) {
            return "Draw by threefold repetition.";
        }
        if (halfmoveClock >= 150) {
            return "Draw by 75-move rule.";
        }
        if (halfmoveClock >= 100) {
            return "Draw by 50-move rule.";
        }
        return null;
    }

    String getCastlingAvailability() {
        StringBuilder castling = new StringBuilder();
        King whiteKing = findKing(true);
        King blackKing = findKing(false);

        // (the rook must be that side's own: a pawn that promotes to a rook in the corner
        // doesn't give the other side castling rights)
        if (whiteKing != null && !whiteKing.hasMoved()) {
            Piece kingsideRook = board[7][castleRookColKingside];
            Piece queensideRook = board[7][castleRookColQueenside];
            if (kingsideRook instanceof Rook && kingsideRook.isWhite() && !((Rook) kingsideRook).hasMoved()) castling.append('K');
            if (queensideRook instanceof Rook && queensideRook.isWhite() && !((Rook) queensideRook).hasMoved()) castling.append('Q');
        }
        if (blackKing != null && !blackKing.hasMoved()) {
            Piece kingsideRook = board[0][castleRookColKingside];
            Piece queensideRook = board[0][castleRookColQueenside];
            if (kingsideRook instanceof Rook && !kingsideRook.isWhite() && !((Rook) kingsideRook).hasMoved()) castling.append('k');
            if (queensideRook instanceof Rook && !queensideRook.isWhite() && !((Rook) queensideRook).hasMoved()) castling.append('q');
        }
        return castling.length() > 0 ? castling.toString() : "-";
    }

    String getEnPassantTargetSquare() {
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                Piece p = board[r][c];
                if (!(p instanceof Pawn)) continue;
                Pawn pawn = (Pawn) p;
                if (!pawn.justMovedTwo()) continue;
                if (pawn.isWhite() == whiteTurn) continue;
                if (!hasAdjacentCapturingPawn(r, c, whiteTurn)) continue;
                int targetRow = pawn.isWhite() ? r + 1 : r - 1;
                if (targetRow < 0 || targetRow > 7) continue;
                return toSquare(targetRow, c);
            }
        }
        return "-";
    }

    String getPositionKey() {
        return getPiecePlacementOnly() + " " + (whiteTurn ? "w" : "b") + " " +
                getCastlingAvailability() + " " + getEnPassantTargetSquare();
    }

    String getPiecePlacementOnly() {
        StringBuilder fen = new StringBuilder();
        for (int r = 0; r < 8; r++) {
            int emptyCount = 0;
            for (int c = 0; c < 8; c++) {
                if (board[r][c] == null) {
                    emptyCount++;
                } else {
                    if (emptyCount > 0) fen.append(emptyCount);
                    emptyCount = 0;
                    fen.append(getPieceFENChar(board[r][c]));
                }
            }
            if (emptyCount > 0) fen.append(emptyCount);
            if (r < 7) fen.append('/');
        }
        return fen.toString();
    }

    void recordCurrentPosition() {
        String key = getPositionKey();
        positionCounts.put(key, positionCounts.getOrDefault(key, 0) + 1);
    }

    String fenToPositionKey(String fen) {
        if (fen == null || fen.isEmpty()) return getPositionKey();
        String[] parts = fen.split(" ");
        if (parts.length < 4) return fen;
        return parts[0] + " " + parts[1] + " " + parts[2] + " " + parts[3];
    }
}
