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

/**
 * Spell Chess on the game screen: the spell deck, elixir, casting (full version only).
 */
abstract class ChessGameSpells extends ChessGameClock {

        public void onLocalSpellCast(String spellId, boolean casterWhite, SpellTarget target) {
            if (onlineMode && networkManager != null && !applyingRemoteNetworkEvent) {
                networkManager.sendSpellCast(spellId, casterWhite, target);
            }
        }

        public void onLocalSpellPhase(String phaseId, boolean casterWhite, int row, int col) {
            if (onlineMode && networkManager != null && !applyingRemoteNetworkEvent) {
                networkManager.sendSpellPhase(phaseId, casterWhite, row, col);
            }
        }

        public void onRemoteSpellCast(String spellId, boolean casterWhite, SpellTarget target) {
            if (board != null) {
                applyingRemoteNetworkEvent = true;
                try {
                    board.applyRemoteSpellCast(spellId, casterWhite, target);
                } finally {
                    applyingRemoteNetworkEvent = false;
                }
            }
        }

        public void onRemoteSpellPhase(String phaseId, boolean casterWhite, int row, int col) {
            if (board != null) {
                applyingRemoteNetworkEvent = true;
                try {
                    board.applyRemoteSpellPhase(phaseId, casterWhite, row, col);
                } finally {
                    applyingRemoteNetworkEvent = false;
                }
            }
        }

    void ensureSpellDeckInitialized() {
        if (!allSpellIds.isEmpty()) return;
        for (Spell s : board.getSpellDefinitions()) {
            allSpellIds.add(s.getId());
            spellById.put(s.getId(), s);
        }
        resetSpellDeckForSide(true);
        resetSpellDeckForSide(false);
    }

    void resetSpellDeckForSide(boolean white) {
        List<String> active = white ? whiteActiveSpells : blackActiveSpells;
        active.clear();
        // Deterministic opening hand for both sides:
        // Enderman, Fireball, Uriel. First NEXT card: Fog.
        String[] opening = new String[] {
            SpellManager.ENDERMAN,
            SpellManager.FIREBALL,
            SpellManager.URIEL
        };
        for (String id : opening) {
            if (allSpellIds.contains(id) && !active.contains(id) && active.size() < PLAYABLE_SPELL_SLOTS) {
                active.add(id);
            }
        }
        // Fallback if any expected spell is unavailable.
        for (String id : allSpellIds) {
            if (active.size() >= PLAYABLE_SPELL_SLOTS) break;
            if (!active.contains(id)) active.add(id);
        }
        ensureHandSize(active);
        String next = SpellManager.FOG;
        if (next == null || !allSpellIds.contains(next) || active.contains(next)) {
            next = drawRandomCandidate(active, null);
        }
        if (white) whiteNextSpellId = next;
        else blackNextSpellId = next;
    }

    BufferedImage loadSpellArt(String spellId) {
        if (spellId == null) return null;
        BufferedImage cached = spellArtCache.get(spellId);
        if (cached != null) return cached;

        String base = spellId.toLowerCase();
        String[] candidates = new String[] {
            "/assets/spells/" + base + "_inside.png",
            "/assets/spells/" + base + ".png",
            "/assets/spells/" + base + "_inside.jpg",
            "/assets/spells/" + base + ".jpg"
        };

        BufferedImage img = null;
        for (String p : candidates) {
            try {
                URL u = ChessGame.class.getResource(p);
                if (u != null) {
                    img = ImageIO.read(u);
                    break;
                }
            } catch (Exception ignored) { }
        }

        if (img == null) {
            String[] fileCandidates = new String[] {
                "src/assets/spells/" + base + "_inside.png",
                "src/assets/spells/" + base + ".png",
                "assets/spells/" + base + "_inside.png",
                "assets/spells/" + base + ".png"
            };
            for (String fp : fileCandidates) {
                try {
                    File f = new File(fp);
                    if (f.exists()) {
                        img = ImageIO.read(f);
                        break;
                    }
                } catch (Exception ignored) { }
            }
        }

        // Only cache successful loads so newly added files appear without restarting.
        if (img != null) spellArtCache.put(spellId, img);
        return img;
    }

    BufferedImage loadSpellArtGray(String spellId) {
        if (spellId == null) return null;
        BufferedImage cached = spellArtGrayCache.get(spellId);
        if (cached != null) return cached;
        BufferedImage base = loadSpellArt(spellId);
        if (base == null) return null;
        try {
            BufferedImage gray = new BufferedImage(base.getWidth(), base.getHeight(), BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2 = gray.createGraphics();
            g2.drawImage(base, 0, 0, null);
            g2.dispose();
            ColorConvertOp op = new ColorConvertOp(ColorSpace.getInstance(ColorSpace.CS_GRAY), null);
            op.filter(gray, gray);
            spellArtGrayCache.put(spellId, gray);
            return gray;
        } catch (Exception ignored) {
            return base;
        }
    }

    JPanel createSpellPanel(boolean forWhite) {
        ensureSpellDeckInitialized();
        SpellDeckPanel panel = new SpellDeckPanel();
        panel.setLayout(null);
        panel.setBorder(BorderFactory.createEmptyBorder());
        panel.setPreferredSize(new Dimension(SPELL_PANEL_W, SPELL_PANEL_H));
        panel.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));

        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        String boardLabel = forWhite ? "White's Elixir Board" : "Black's Elixir Board";
        JLabel elixirLabel = new JLabel(boardLabel, SwingConstants.CENTER);
        elixirLabel.setFont(new Font("Arial", Font.BOLD, 16));
        elixirLabel.setForeground(Color.WHITE);
        top.add(elixirLabel, BorderLayout.CENTER);
        panel.add(top);

        ElixirBar elixirBar = new ElixirBar();
        elixirBar.setPreferredSize(new Dimension(SPELL_BAR_W, SPELL_BAR_H));
        panel.add(elixirBar);

        JPanel cards = new JPanel();
        cards.setLayout(null);
        cards.setOpaque(false);
        cards.setBorder(BorderFactory.createEmptyBorder(4, 2, 0, 2));
        cards.setPreferredSize(new Dimension(SPELL_CARDS_W, SPELL_CARDS_H));
        cards.setMinimumSize(new Dimension(SPELL_CARDS_W, SPELL_CARDS_H));
        cards.setMaximumSize(new Dimension(SPELL_CARDS_W, SPELL_CARDS_H));
        List<SpellCardButton> cardButtons = forWhite ? whiteCardButtons : blackCardButtons;
        cardButtons.clear();
        for (int i = 0; i < TOTAL_SPELL_SLOTS; i++) {
            SpellCardButton b = new SpellCardButton();
            b.setSpellData(null, null, i == NEXT_SLOT_INDEX);
            b.setFocusable(false);
            final int idx = i;
            if (i != NEXT_SLOT_INDEX) {
                b.addActionListener(e -> onSpellCardClicked(forWhite, idx));
            } else {
                b.setEnabled(false);
            }
            if (i == NEXT_SLOT_INDEX) {
                b.setPreferredSize(new Dimension(SPELL_NEXT_W, SPELL_NEXT_H));
                b.setMinimumSize(new Dimension(SPELL_NEXT_W, SPELL_NEXT_H));
                b.setMaximumSize(new Dimension(SPELL_NEXT_W, SPELL_NEXT_H));
            }
            b.setBounds(getSpellSlotBounds(i));
            cards.add(b);
            cardButtons.add(b);
        }
        panel.configure(top, elixirLabel, cards, elixirBar, cardButtons);
        if (forWhite) whiteNextCardPreview = null;
        else blackNextCardPreview = null;
        panel.add(cards);

        if (forWhite) {
            whiteSpellElixirLabel = elixirLabel;
            whiteElixirBar = elixirBar;
            whiteSpellPanel = panel;
        } else {
            blackSpellElixirLabel = elixirLabel;
            blackElixirBar = elixirBar;
            blackSpellPanel = panel;
        }

        startSpellUiAnimation();
        refreshSpellUI();
        return panel;
    }

    void onSpellCardClicked(boolean forWhite, int cardIndex) {
        if (spellCardTransitionAnimating || spellResolutionLocked) return;
        List<String> active = forWhite ? whiteActiveSpells : blackActiveSpells;
        List<SpellCardButton> buttons = forWhite ? whiteCardButtons : blackCardButtons;
        if (cardIndex == NEXT_SLOT_INDEX) return;
        if (cardIndex < 0 || cardIndex >= active.size()) return;
        if (hasPendingSpellConfirmation()
                && !isPendingSpellCard(forWhite, cardIndex)) return;
        int selectedIndex = forWhite ? whiteSelectedCardIndex : blackSelectedCardIndex;

        if (selectedIndex != cardIndex) {
            setSelectedSpellCard(forWhite, cardIndex);
            return;
        }

        String spellId = active.get(cardIndex);
        SpellCardButton selectedButton = cardIndex < buttons.size() ? buttons.get(cardIndex) : null;
        if (selectedButton != null) selectedButton.setGlazeActive(true);
        String error = board.castSpellInteractiveForSide(spellId, forWhite);
        if (Board.SPELL_TARGETING_PENDING.equals(error)) {
            if (forWhite) {
                whitePendingTargetCardIndex = cardIndex;
                whitePendingTargetSpellId = spellId;
            } else {
                blackPendingTargetCardIndex = cardIndex;
                blackPendingTargetSpellId = spellId;
            }
            refreshSpellUI();
            board.repaint();
            KeyboardFocusManager.getCurrentKeyboardFocusManager().clearFocusOwner();
            board.requestFocus();
            board.requestFocusInWindow();
            board.grabFocus();
            SwingUtilities.invokeLater(board::requestFocusInWindow);
            return;
        }
        if (error != null) {
            if (selectedButton != null) selectedButton.setGlazeActive(false);
            if (forWhite) {
                whitePendingTargetCardIndex = -1;
                whitePendingTargetSpellId = null;
            } else {
                blackPendingTargetCardIndex = -1;
                blackPendingTargetSpellId = null;
            }
            if (!"Cancelled.".equals(error)) {
                GameDialogs.info(dialogOwner(), "Spell", String.valueOf(error));
            }
            refreshSpellUI();
            return;
        }

        beginSpellResolutionLock(spellId);
        startSpellTravelAnimation(selectedButton);
        if (forWhite) {
            whitePendingTargetCardIndex = -1;
            whitePendingTargetSpellId = null;
        } else {
            blackPendingTargetCardIndex = -1;
            blackPendingTargetSpellId = null;
        }
        animateAndApplySpellCardRotation(forWhite, spellId, cardIndex, true);
        clearSelectedSpellCards();
    }

    boolean hasPendingSpellConfirmation() {
        return whitePendingTargetCardIndex >= 0 || blackPendingTargetCardIndex >= 0;
    }

    boolean isPendingSpellCard(boolean white, int cardIndex) {
        return white
            ? whitePendingTargetCardIndex == cardIndex
            : blackPendingTargetCardIndex == cardIndex;
    }

    void beginSpellResolutionLock(String spellId) {
        if (spellResolutionLocked) return;
        spellResolutionLocked = true;
        spellResolutionWaitsForFireballTimer = SpellManager.FIREBALL.equals(spellId);
        spellResolutionHoldMs = SpellManager.FREEZE.equals(spellId)
                ? SPELL_RESOLUTION_HOLD_MS + FREEZE_TRAVEL_HOLD_MS - SPELL_TRAVEL_HOLD_MS
                : SPELL_RESOLUTION_HOLD_MS;
        resumeClockAfterSpellResolution = timer != null && timer.isRunning();
        if (timer != null) {
            timer.stop();
            timer = null;
        }
        if (spellResolutionReleaseTimer != null) {
            spellResolutionReleaseTimer.stop();
            spellResolutionReleaseTimer = null;
        }
        if (board != null) board.setInputEnabled(false, false);
        animateClockPauseOverlay(1f, CLOCK_OVERLAY_FADE_MS, null);
        refreshSpellUI();
        if (spellResolutionWaitsForFireballTimer) {
            spellResolutionReleaseTimer = new Timer(FIREBALL_ANIMATION_LOCK_MS, e -> {
                ((Timer) e.getSource()).stop();
                spellResolutionReleaseTimer = null;
                spellResolutionWaitsForFireballTimer = false;
                finishSpellResolutionAfterCardAnimation();
            });
            spellResolutionReleaseTimer.setRepeats(false);
            spellResolutionReleaseTimer.start();
        }
    }

    void finishSpellResolutionAfterCardAnimation() {
        if (!spellResolutionLocked) return;
        if (spellResolutionWaitsForFireballTimer) return;
        if (spellResolutionReleaseTimer != null) spellResolutionReleaseTimer.stop();

        int fadeDelay = Math.max(0, spellResolutionHoldMs - CLOCK_OVERLAY_FADE_MS);
        spellResolutionReleaseTimer = new Timer(fadeDelay, e -> {
            ((Timer) e.getSource()).stop();
            animateClockPauseOverlay(0f, CLOCK_OVERLAY_FADE_MS, this::releaseSpellResolutionLock);
        });
        spellResolutionReleaseTimer.setRepeats(false);
        spellResolutionReleaseTimer.start();
    }

    void releaseSpellResolutionLock() {
        spellResolutionReleaseTimer = null;
        spellResolutionLocked = false;
        spellResolutionWaitsForFireballTimer = false;
        spellResolutionHoldMs = SPELL_RESOLUTION_HOLD_MS;
        if (board != null && gameStarted && !spectateMode && !gameOver) {
            board.setInputEnabled(true);
        }
        if (resumeClockAfterSpellResolution && !gameOver
                && whiteMs > 0 && blackMs > 0) {
            timerStarted = true;
            startTimer();
        }
        resumeClockAfterSpellResolution = false;
        refreshSpellUI();
    }

    void cancelSpellResolutionLock() {
        stopSpellTravelAnimation();
        if (spellResolutionReleaseTimer != null) {
            spellResolutionReleaseTimer.stop();
            spellResolutionReleaseTimer = null;
        }
        if (clockOverlayFadeTimer != null) {
            clockOverlayFadeTimer.stop();
            clockOverlayFadeTimer = null;
        }
        spellResolutionLocked = false;
        spellResolutionWaitsForFireballTimer = false;
        spellResolutionHoldMs = SPELL_RESOLUTION_HOLD_MS;
        resumeClockAfterSpellResolution = false;
        clockPauseOverlayAlpha = 0f;
        setClockPauseOverlayAlpha(0f);
    }

    void applySpellCardRotation(boolean forWhite, String spellId, int cardIndex, boolean preserveCard, boolean pulse) {
        List<String> active = forWhite ? whiteActiveSpells : blackActiveSpells;
        List<SpellCardButton> buttons = forWhite ? whiteCardButtons : blackCardButtons;
        if (cardIndex < 0 || cardIndex >= active.size()) return;
        if (!preserveCard) {
            String replacement = forWhite ? whiteNextSpellId : blackNextSpellId;
            if (replacement == null || active.contains(replacement)) {
                replacement = drawRandomCandidate(active, spellId);
            }
            active.remove(cardIndex);
            active.add(replacement);
            String next = drawRandomCandidate(active, null);
            if (forWhite) whiteNextSpellId = next;
            else blackNextSpellId = next;
        }
        if (pulse && (PLAYABLE_SPELL_SLOTS - 1) < buttons.size()) {
            buttons.get(PLAYABLE_SPELL_SLOTS - 1).pulsePop();
        }
    }

    Rectangle getSpellSlotBounds(int slotIndex) {
        return getSpellSlotBounds(slotIndex, 1.0);
    }

    Rectangle getSpellSlotBounds(int slotIndex, double scale) {
        int x = SPELL_CARDS_START_X + slotIndex * (SPELL_CARD_W + SPELL_CARD_GAP);
        int y = SPELL_CARD_Y;
        int w = SPELL_CARD_W;
        int h = SPELL_CARD_H;
        if (slotIndex == NEXT_SLOT_INDEX) {
            w = SPELL_NEXT_W;
            h = SPELL_NEXT_H;
            x += (SPELL_CARD_W - SPELL_NEXT_W) / 2;
            y += (SPELL_CARD_H - SPELL_NEXT_H) / 2;
        }
        return new Rectangle(
                spellScaled(x, scale),
                spellScaled(y, scale),
                spellScaled(w, scale),
                spellScaled(h, scale));
    }

    double getSpellPanelScale(boolean forWhite) {
        JPanel panel = forWhite ? whiteSpellPanel : blackSpellPanel;
        return panel instanceof SpellDeckPanel
                ? ((SpellDeckPanel) panel).getUiScale()
                : 1.0;
    }

    void animateAndApplySpellCardRotation(boolean forWhite, String spellId, int usedIndex, boolean pulse) {
        List<String> active = forWhite ? whiteActiveSpells : blackActiveSpells;
        List<SpellCardButton> buttons = forWhite ? whiteCardButtons : blackCardButtons;
        boolean preserveCard = board.consumeSpellCardPreserveRequest();
        if (usedIndex < 0 || usedIndex >= active.size()) {
            applySpellCardRotation(forWhite, spellId, usedIndex, preserveCard, pulse);
            refreshSpellUI();
            board.repaint();
            finishSpellResolutionAfterCardAnimation();
            return;
        }
        if (spellCardTransitionAnimating || usedIndex >= PLAYABLE_SPELL_SLOTS || buttons.size() <= NEXT_SLOT_INDEX) {
            applySpellCardRotation(forWhite, spellId, usedIndex, preserveCard, pulse);
            refreshSpellUI();
            board.repaint();
            finishSpellResolutionAfterCardAnimation();
            return;
        }

        if (preserveCard) {
            applySpellCardRotation(forWhite, spellId, usedIndex, true, pulse);
            refreshSpellUI();
            board.repaint();
            finishSpellResolutionAfterCardAnimation();
            return;
        }

        spellCardTransitionAnimating = true;
        SpellCardButton used = buttons.get(usedIndex);
        used.setVisible(false);

        List<SpellCardButton> movers = new ArrayList<>();
        List<Rectangle> from = new ArrayList<>();
        List<Rectangle> to = new ArrayList<>();
        double panelScale = getSpellPanelScale(forWhite);
        for (int i = usedIndex + 1; i < PLAYABLE_SPELL_SLOTS; i++) {
            SpellCardButton b = buttons.get(i);
            movers.add(b);
            from.add(b.getBounds());
            to.add(getSpellSlotBounds(i - 1, panelScale));
        }
        SpellCardButton nextBtn = buttons.get(NEXT_SLOT_INDEX);
        movers.add(nextBtn);
        from.add(nextBtn.getBounds());
        to.add(getSpellSlotBounds(PLAYABLE_SPELL_SLOTS - 1, panelScale));

        final long startNanos = System.nanoTime();
        final int durationMs = SPELL_CARD_TRANSITION_MS;
        Timer t = new Timer(AnimationTiming.FRAME_DELAY_MS, null);
        t.addActionListener(e -> {
            float elapsedMs = (System.nanoTime() - startNanos) / 1_000_000f;
            float p = Math.min(1f, elapsedMs / durationMs);
            float eased = 1f - (float) Math.pow(1f - p, 3.0);
            for (int i = 0; i < movers.size(); i++) {
                Rectangle a = from.get(i), b = to.get(i);
                int x = Math.round(a.x + (b.x - a.x) * eased);
                int y = Math.round(a.y + (b.y - a.y) * eased);
                int w = Math.round(a.width + (b.width - a.width) * eased);
                int h = Math.round(a.height + (b.height - a.height) * eased);
                movers.get(i).setBounds(x, y, w, h);
            }
            if (p >= 1f) {
                t.stop();
                double finalScale = getSpellPanelScale(forWhite);
                for (int i = 0; i < buttons.size(); i++) {
                    buttons.get(i).setBounds(getSpellSlotBounds(i, finalScale));
                }
                used.setVisible(true);
                applySpellCardRotation(forWhite, spellId, usedIndex, false, pulse);
                spellCardTransitionAnimating = false;
                refreshSpellUI();
                board.repaint();
                finishSpellResolutionAfterCardAnimation();
            } else {
                board.repaint();
            }
        });
        t.setCoalesce(true);
        t.setInitialDelay(0);
        t.start();
    }

    public void onBoardSpellCastResolved(String spellId, boolean forWhite) {
        if (!"Spell Chess".equalsIgnoreCase(gameVariant)) return;
        beginSpellResolutionLock(spellId);
        List<String> active = forWhite ? whiteActiveSpells : blackActiveSpells;
        List<SpellCardButton> buttons = forWhite ? whiteCardButtons : blackCardButtons;
        int selectedIndex = forWhite ? whitePendingTargetCardIndex : blackPendingTargetCardIndex;
        String pendingSpellId = forWhite ? whitePendingTargetSpellId : blackPendingTargetSpellId;
        if (selectedIndex < 0 || selectedIndex >= active.size() || pendingSpellId == null || !spellId.equals(pendingSpellId)) {
            selectedIndex = forWhite ? whiteSelectedCardIndex : blackSelectedCardIndex;
            if (selectedIndex < 0 || selectedIndex >= active.size() || !spellId.equals(active.get(selectedIndex))) {
                selectedIndex = -1;
                for (int i = 0; i < active.size(); i++) {
                    if (spellId.equals(active.get(i))) {
                        selectedIndex = i;
                        break;
                    }
                }
                if (selectedIndex < 0) {
                    if (forWhite) {
                        whitePendingTargetCardIndex = -1;
                        whitePendingTargetSpellId = null;
                    } else {
                        blackPendingTargetCardIndex = -1;
                        blackPendingTargetSpellId = null;
                    }
                    refreshSpellUI();
                    board.repaint();
                    finishSpellResolutionAfterCardAnimation();
                    return;
                }
            }
        }
        SpellCardButton resolvedButton = selectedIndex >= 0 && selectedIndex < buttons.size()
                ? buttons.get(selectedIndex) : null;
        startSpellTravelAnimation(resolvedButton);
        animateAndApplySpellCardRotation(forWhite, spellId, selectedIndex, true);
        if (forWhite) {
            whitePendingTargetCardIndex = -1;
            whitePendingTargetSpellId = null;
        } else {
            blackPendingTargetCardIndex = -1;
            blackPendingTargetSpellId = null;
        }
        clearSelectedSpellCards();
    }

    void startSpellTravelAnimation(SpellCardButton card) {
        if (card == null || board == null || !card.isShowing() || !board.isShowing()) {
            if (board != null) board.releaseDeferredSpellVisualEffects();
            return;
        }
        JLayeredPane layered = appHost != null ? appHost.getLayeredPane() : getLayeredPane();
        if (layered == null || layered.getWidth() <= 0 || layered.getHeight() <= 0) {
            board.releaseDeferredSpellVisualEffects();
            return;
        }

        stopSpellTravelAnimation();
        BufferedImage snapshot = new BufferedImage(
                Math.max(1, card.getWidth()), Math.max(1, card.getHeight()), BufferedImage.TYPE_INT_ARGB);
        Graphics2D snapshotGraphics = snapshot.createGraphics();
        snapshotGraphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        card.paint(snapshotGraphics);
        snapshotGraphics.dispose();

        Point start = SwingUtilities.convertPoint(
                card, card.getWidth() / 2, card.getHeight() / 2, layered);
        Point center = SwingUtilities.convertPoint(
                board, board.getWidth() / 2, board.getHeight() / 2, layered);
        Point boardTopLeft = SwingUtilities.convertPoint(board, 0, 0, layered);
        boolean cardStartsBelowBoard = start.y > center.y;
        Point exit = cardStartsBelowBoard
                ? new Point(boardTopLeft.x + 24, boardTopLeft.y + 24)
                : new Point(boardTopLeft.x + 24, boardTopLeft.y + board.getHeight() - 24);
        long startedAtNanos = System.nanoTime();
        boolean freezeAtCenter = SpellManager.FREEZE.equals(card.spellId);
        boolean fogRipple = SpellManager.FOG.equals(card.spellId);
        boolean fireballCard = SpellManager.FIREBALL.equals(card.spellId);
        boolean endermanCard = SpellManager.ENDERMAN.equals(card.spellId);
        Point endermanBoardTarget = endermanCard ? board.getEndermanCardTargetPoint() : null;
        Point endermanTarget = endermanBoardTarget == null
                ? center
                : SwingUtilities.convertPoint(
                        board, endermanBoardTarget.x, endermanBoardTarget.y, layered);
        boolean releaseAtCenter = freezeAtCenter || fogRipple;
        boolean fixedAtCenter = releaseAtCenter || endermanCard;
        boolean[] spellVisualsReleased = {false};
        boolean[] fireballPlaneStarted = {false};
        boolean[] endermanTeleportCompleted = {false};
        boolean[] endermanWhooshPlayed = {false};
        int travelHoldMs = freezeAtCenter
                ? FREEZE_TRAVEL_HOLD_MS
                : fogRipple ? FOG_RIPPLE_HOLD_MS
                : endermanCard ? ENDERMAN_TRAVEL_HOLD_MS
                : SPELL_TRAVEL_HOLD_MS;
        int travelOutMs = fogRipple
                ? FOG_CARD_SHRINK_MS
                : endermanCard ? ENDERMAN_ABSORB_MS
                : SPELL_TRAVEL_OUT_MS;
        int travelTotalMs = SPELL_TRAVEL_IN_MS + travelHoldMs + travelOutMs;
        int repaintPadding = Math.round(Math.max(snapshot.getWidth(), snapshot.getHeight()) * 1.3f) + 32;
        int minAnimationX = Math.min(
                Math.min(Math.min(start.x, center.x - 165), exit.x), endermanTarget.x) - repaintPadding;
        int minAnimationY = Math.min(
                Math.min(Math.min(start.y, center.y - 150), exit.y), endermanTarget.y) - repaintPadding;
        int maxAnimationX = Math.max(
                Math.max(Math.max(start.x, center.x + 20), exit.x), endermanTarget.x) + repaintPadding;
        int maxAnimationY = Math.max(
                Math.max(Math.max(start.y, center.y + 150), exit.y), endermanTarget.y) + repaintPadding;
        Rectangle animationRepaintBounds = new Rectangle(
                Math.max(0, minAnimationX),
                Math.max(0, minAnimationY),
                Math.min(layered.getWidth(), maxAnimationX) - Math.max(0, minAnimationX),
                Math.min(layered.getHeight(), maxAnimationY) - Math.max(0, minAnimationY));

        spellTravelOverlay = new JComponent() {
            @Override
            public boolean contains(int x, int y) {
                return false;
            }

            @Override
            protected void paintComponent(Graphics graphics) {
                float elapsed = (System.nanoTime() - startedAtNanos) / 1_000_000f;
                if (elapsed < 0 || elapsed >= travelTotalMs) return;

                float x;
                float y;
                float scale;
                float horizontalFlip = 1f;
                float alpha = 1f;
                float fogCharge = 0f;
                if (elapsed < SPELL_TRAVEL_IN_MS) {
                    float t = elapsed / SPELL_TRAVEL_IN_MS;
                    float eased = smootherStep(t);
                    float approachControlY = cardStartsBelowBoard
                            ? center.y + 115f : center.y - 115f;
                    x = quadraticCurve(start.x, center.x - 125f, center.x, eased);
                    y = quadraticCurve(start.y, approachControlY, center.y, eased);
                    float waveEnvelope = (float) Math.sin(Math.PI * t);
                    float wave = (float) Math.sin(t * Math.PI * 2.0) * 17f * waveEnvelope;
                    x += wave;
                    y += wave * (cardStartsBelowBoard ? -0.42f : 0.42f);
                    scale = 1f + 1.05f * smootherStep(t);
                    float entranceFlipT = smootherStep(Math.min(1f, t / 0.88f));
                    horizontalFlip = (float) Math.cos(entranceFlipT * Math.PI * 2.0);
                } else if (elapsed < SPELL_TRAVEL_IN_MS + travelHoldMs) {
                    float t = (elapsed - SPELL_TRAVEL_IN_MS) / travelHoldMs;
                    x = center.x;
                    y = fixedAtCenter
                            ? center.y
                            : center.y + (float) Math.sin(t * Math.PI * 2.0) * 4f;
                    scale = 2.05f + (float) Math.sin(t * Math.PI) * 0.05f;
                    if (fogRipple) {
                        float centerElapsed = elapsed - SPELL_TRAVEL_IN_MS;
                        float chargeT = Math.min(1f, centerElapsed / FOG_CHARGE_MS);
                        fogCharge = smootherStep(chargeT);
                        float growthDurationMs = FOG_CHARGE_MS - FOG_GROWTH_HOLD_BEFORE_RIPPLE_MS;
                        float growthT = Math.min(1f, centerElapsed / growthDurationMs);
                        float growthStrength = smootherStep(growthT);
                        scale += growthStrength * 0.28f;
                        if (centerElapsed < FOG_CHARGE_MS) {
                            float shakeRadius = 0.20f + growthStrength * 1.85f;
                            float shakeSpeed = 0.16f + growthStrength * 0.22f;
                            x += (float) Math.sin(centerElapsed * shakeSpeed) * shakeRadius;
                            y += (float) Math.sin(
                                    centerElapsed * (shakeSpeed * 1.37f) + 0.8f)
                                    * shakeRadius * 0.78f;
                        }
                    }
                    if (freezeAtCenter) {
                        float firingWindow = Math.min(1f, t / 0.66f);
                        float shotPhase = firingWindow * 5f;
                        float withinShot = shotPhase - (float) Math.floor(shotPhase);
                        float shotEnvelope = 0f;
                        if (firingWindow < 1f) {
                            if (withinShot < 0.16f) {
                                shotEnvelope = smootherStep(withinShot / 0.16f);
                            } else if (withinShot < 0.42f) {
                                shotEnvelope = 1f - smootherStep((withinShot - 0.16f) / 0.26f);
                            }
                        }
                        scale += shotEnvelope * 0.24f;
                    }
                } else {
                    float t = (elapsed - SPELL_TRAVEL_IN_MS - travelHoldMs)
                            / travelOutMs;
                    if (fogRipple) {
                        x = center.x;
                        y = center.y;
                        fogCharge = 1f;
                        scale = 2.33f + (0.02f - 2.33f) * smootherStep(t);
                        alpha = 1f - smootherStep(Math.max(0f, (t - 0.35f) / 0.65f));
                    } else if (endermanCard) {
                        float eased = smootherStep(t);
                        float dx = endermanTarget.x - center.x;
                        float dy = endermanTarget.y - center.y;
                        float length = Math.max(1f, (float) Math.hypot(dx, dy));
                        float bend = Math.min(95f, length * 0.24f);
                        float controlX = (center.x + endermanTarget.x) * 0.5f - dy / length * bend;
                        float controlY = (center.y + endermanTarget.y) * 0.5f + dx / length * bend;
                        x = quadraticCurve(center.x, controlX, endermanTarget.x, eased);
                        y = quadraticCurve(center.y, controlY, endermanTarget.y, eased);
                        float waveEnvelope = (float) Math.sin(Math.PI * t);
                        x += (float) Math.sin(t * Math.PI * 3.0) * 7f * waveEnvelope;
                        y += (float) Math.cos(t * Math.PI * 3.0) * 5f * waveEnvelope;
                        float shrinkT = smootherStep(Math.max(0f, (t - 0.12f) / 0.88f));
                        scale = 2.05f + (0.08f - 2.05f) * shrinkT;
                        if (t > 0.82f) {
                            alpha = 1f - smootherStep((t - 0.82f) / 0.18f);
                        }
                    } else {
                        float eased = smootherStep(t);
                        float exitControlY = cardStartsBelowBoard
                                ? center.y - 150f : center.y + 150f;
                        x = quadraticCurve(center.x, center.x - 165f, exit.x, eased);
                        y = quadraticCurve(center.y, exitControlY, exit.y, eased);
                        float waveEnvelope = (float) Math.sin(Math.PI * t);
                        float wave = (float) Math.sin(t * Math.PI * 2.0) * 19f * waveEnvelope;
                        x += wave * 0.55f;
                        y += wave * (cardStartsBelowBoard ? -1f : 1f);
                        scale = 2.05f + (0.16f - 2.05f) * smootherStep(t);
                        horizontalFlip = (float) Math.cos(smootherStep(t) * Math.PI * 2.0);
                        if (t > 0.72f) alpha = 1f - smootherStep((t - 0.72f) / 0.28f);
                    }
                }

                Graphics2D g2 = (Graphics2D) graphics.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_SPEED);
                g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                if (endermanCard && elapsed >= SPELL_TRAVEL_IN_MS + travelHoldMs) {
                    float absorbT = Math.max(0f, Math.min(1f,
                            (elapsed - SPELL_TRAVEL_IN_MS - travelHoldMs) / travelOutMs));
                    drawEndermanAbsorptionFx(g2, endermanTarget.x, endermanTarget.y, absorbT);
                }
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
                g2.translate(x, y);
                g2.scale(scale * horizontalFlip, scale);

                int w = snapshot.getWidth();
                int h = snapshot.getHeight();
                g2.setColor(new Color(0, 0, 0, 90));
                g2.fillRoundRect(-w / 2 + 6, -h / 2 + 9, w, h, 18, 18);
                g2.drawImage(snapshot, -w / 2, -h / 2, null);
                if (fogCharge > 0f) {
                    g2.setComposite(AlphaComposite.getInstance(
                            AlphaComposite.SRC_ATOP, Math.min(0.88f, fogCharge * 0.88f)));
                    g2.setColor(Color.WHITE);
                    g2.fillRoundRect(-w / 2, -h / 2, w, h, 18, 18);
                }
                g2.dispose();
            }
        };
        spellTravelOverlay.setOpaque(false);
        spellTravelOverlay.setBounds(0, 0, layered.getWidth(), layered.getHeight());
        layered.add(spellTravelOverlay, JLayeredPane.DRAG_LAYER);
        layered.moveToFront(spellTravelOverlay);

        spellTravelTimer = new Timer(SPELL_TRAVEL_FRAME_MS, e -> {
            float elapsed = (System.nanoTime() - startedAtNanos) / 1_000_000f;
            if (spellTravelOverlay != null) {
                if (spellTravelOverlay.getWidth() != layered.getWidth()
                        || spellTravelOverlay.getHeight() != layered.getHeight()) {
                    spellTravelOverlay.setBounds(0, 0, layered.getWidth(), layered.getHeight());
                }
                spellTravelOverlay.repaint(
                        animationRepaintBounds.x,
                        animationRepaintBounds.y,
                        animationRepaintBounds.width,
                        animationRepaintBounds.height);
            }
            if (releaseAtCenter && !spellVisualsReleased[0] && elapsed >= SPELL_TRAVEL_IN_MS) {
                spellVisualsReleased[0] = true;
                board.releaseDeferredSpellVisualEffects();
            }
            if (fireballCard && !fireballPlaneStarted[0] && elapsed >= travelTotalMs - 500f) {
                fireballPlaneStarted[0] = true;
                board.prestartFireballPlaneSound();
            }
            if (endermanCard && !endermanWhooshPlayed[0] && elapsed >= travelTotalMs - 600f) {
                endermanWhooshPlayed[0] = true;
                board.playEndermanAbsorbWhoosh();
            }
            if (elapsed >= travelTotalMs) {
                stopSpellTravelAnimation();
                if (endermanCard && !endermanTeleportCompleted[0]) {
                    endermanTeleportCompleted[0] = true;
                    board.completePendingEndermanTeleport();
                }
                if (!spellVisualsReleased[0]) {
                    spellVisualsReleased[0] = true;
                    board.releaseDeferredSpellVisualEffects();
                }
            }
        });
        spellTravelTimer.setCoalesce(true);
        spellTravelTimer.setInitialDelay(0);
        spellTravelTimer.start();
    }

    void stopSpellTravelAnimation() {
        if (spellTravelTimer != null) {
            spellTravelTimer.stop();
            spellTravelTimer = null;
        }
        if (spellTravelOverlay != null) {
            Container parent = spellTravelOverlay.getParent();
            if (parent != null) {
                parent.remove(spellTravelOverlay);
                parent.revalidate();
                parent.repaint();
            }
            spellTravelOverlay = null;
        }
    }

    public void cancelPendingSpellSelection(boolean forWhite, String spellId) {
        List<String> active = forWhite ? whiteActiveSpells : blackActiveSpells;
        int selectedIndex = forWhite ? whiteSelectedCardIndex : blackSelectedCardIndex;
        if (selectedIndex >= 0 && selectedIndex < active.size() && spellId.equals(active.get(selectedIndex))) {
            clearSelectedSpellCards();
        }
        if (forWhite) {
            if (spellId.equals(whitePendingTargetSpellId)) {
                whitePendingTargetCardIndex = -1;
                whitePendingTargetSpellId = null;
            }
        } else {
            if (spellId.equals(blackPendingTargetSpellId)) {
                blackPendingTargetCardIndex = -1;
                blackPendingTargetSpellId = null;
            }
        }
        refreshSpellUI();
        board.repaint();
    }

    public void cancelAllSpellSelections() {
        whitePendingTargetCardIndex = -1;
        blackPendingTargetCardIndex = -1;
        whitePendingTargetSpellId = null;
        blackPendingTargetSpellId = null;
        clearSelectedSpellCards();
        refreshSpellUI();
        if (board != null) board.repaint();
    }

    void selectSpellCardByHotkey(int cardIndex) {
        if (board == null || cardIndex < 0 || cardIndex >= PLAYABLE_SPELL_SLOTS) return;
        if (!"Spell Chess".equalsIgnoreCase(gameVariant)) return;
        boolean forWhite = board.isWhiteTurn();
        List<SpellCardButton> buttons = forWhite ? whiteCardButtons : blackCardButtons;
        if (cardIndex >= buttons.size()) return;
        SpellCardButton btn = buttons.get(cardIndex);
        if (btn == null || !btn.isEnabled()) return;
        onSpellCardClicked(forWhite, cardIndex);
    }

    boolean confirmSelectedSpellByHotkey() {
        if (board == null) return false;
        if (!"Spell Chess".equalsIgnoreCase(gameVariant)) return false;
        boolean forWhite = board.isWhiteTurn();
        int selectedIndex = forWhite ? whiteSelectedCardIndex : blackSelectedCardIndex;
        if (selectedIndex < 0 || selectedIndex >= PLAYABLE_SPELL_SLOTS) return false;
        List<SpellCardButton> buttons = forWhite ? whiteCardButtons : blackCardButtons;
        if (selectedIndex >= buttons.size()) return false;
        SpellCardButton btn = buttons.get(selectedIndex);
        if (btn == null || !btn.isEnabled()) return false;
        onSpellCardClicked(forWhite, selectedIndex);
        return true;
    }

    void setSelectedSpellCard(boolean white, int cardIndex) {
        List<SpellCardButton> buttons = white ? whiteCardButtons : blackCardButtons;
        for (int i = 0; i < buttons.size(); i++) {
            buttons.get(i).setSelectedVisual(i == cardIndex);
        }
        if (white) {
            whiteSelectedCardIndex = cardIndex;
            blackSelectedCardIndex = -1;
            for (SpellCardButton b : blackCardButtons) b.setSelectedVisual(false);
        } else {
            blackSelectedCardIndex = cardIndex;
            whiteSelectedCardIndex = -1;
            for (SpellCardButton b : whiteCardButtons) b.setSelectedVisual(false);
        }
    }

    void clearSelectedSpellCards() {
        whiteSelectedCardIndex = -1;
        blackSelectedCardIndex = -1;
        for (SpellCardButton b : whiteCardButtons) b.setSelectedVisual(false);
        for (SpellCardButton b : blackCardButtons) b.setSelectedVisual(false);
    }

    void startSpellUiAnimation() {
        if (spellAnimTimer != null && spellAnimTimer.isRunning()) return;
        final long animationStartedAtNanos = System.nanoTime();
        final float startingPhase = spellAnimPhase;
        spellAnimTimer = new Timer(AnimationTiming.FRAME_DELAY_MS, e -> {
            double elapsedMs = (System.nanoTime() - animationStartedAtNanos) / 1_000_000.0;
            spellAnimPhase = (float) ((startingPhase + elapsedMs * (0.02 / 40.0)) % 1.0);
            if (whiteElixirBar != null) whiteElixirBar.repaint();
            if (blackElixirBar != null) blackElixirBar.repaint();
        });
        spellAnimTimer.start();
    }

    void refreshSpellUI() {
        if (board == null) return;
        if (!"Spell Chess".equalsIgnoreCase(gameVariant)) return;
        if (board.isWhiteTurn() && blackSelectedCardIndex != -1) clearSelectedSpellCards();
        if (!board.isWhiteTurn() && whiteSelectedCardIndex != -1) clearSelectedSpellCards();

        int whiteElixir = board.getElixirForSide(true);
        int blackElixir = board.getElixirForSide(false);
        if (whiteSpellElixirLabel != null) whiteSpellElixirLabel.setText("White's Elixir Board");
        if (blackSpellElixirLabel != null) blackSpellElixirLabel.setText("Black's Elixir Board");
        if (whiteElixirBar != null) whiteElixirBar.setValue(whiteElixir);
        if (blackElixirBar != null) blackElixirBar.setValue(blackElixir);

        syncSideCards(true, board.isWhiteTurn());
        syncSideCards(false, !board.isWhiteTurn());
    }

    void setSpellPanelsVisible(boolean visible) {
        if (whiteSpellPanel != null) whiteSpellPanel.setVisible(visible);
        if (blackSpellPanel != null) blackSpellPanel.setVisible(visible);
    }

    void applySpellChessPreStartLayout() {
        if (!"Spell Chess".equalsIgnoreCase(gameVariant) || onlineMode || isBotGame) return;
        if (timeControlPanel != null) timeControlPanel.setVisible(true);
        if (startGameBtn != null) startGameBtn.setVisible(true);   // no move-list footer to start from
        setSpellPanelsVisible(false);
        if (centerColumnPanel != null) {
            centerColumnPanel.revalidate();
            centerColumnPanel.repaint();
        }
    }

    void applySpellChessStartedLayout() {
        if (!"Spell Chess".equalsIgnoreCase(gameVariant) || onlineMode || isBotGame) return;
        if (centerColumnPanel != null && timeControlPanel != null && timeControlPanel.getParent() == centerColumnPanel) {
            centerColumnPanel.remove(timeControlPanel);
        }
        if (timeControlPanel != null) timeControlPanel.setVisible(false);
        setSpellPanelsVisible(true);
        if (centerColumnPanel != null) {
            centerColumnPanel.revalidate();
            centerColumnPanel.repaint();
        }
    }
}
