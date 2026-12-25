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
import com.scaccomatto.logic.EngineAnalysis;
import com.scaccomatto.logic.ChessBot;
import com.scaccomatto.logic.ArgusEngine;
import com.scaccomatto.logic.VariationTree;
import com.scaccomatto.logic.UCIConverter;

/**
 * Building and laying out the game screen: panels, player bars, buttons, sizes and scaling.
 */
abstract class ChessGameLayout extends ChessGameResults {

    void refreshBotTakebackButton() {
        if (botTakebackButton == null) return;
        boolean show = AppSettings.allowBotTakebacks();
        if (botTakebackButton.isVisible() != show) {
            botTakebackButton.setVisible(show);
            Container parent = botTakebackButton.getParent();
            if (parent != null) { parent.revalidate(); parent.repaint(); }
        }
    }

    void finishSidebarFold() {
        SidebarFold f = sidebarFold;
        sidebarFold = null;
        if (f != null) f.finish();
    }

    /** What the sidebar's body looks like right now, as a picture. */
    java.awt.image.BufferedImage sidebarPicture() {
        int w = sidebarBodyPanel.getWidth(), h = sidebarBodyPanel.getHeight();
        if (w <= 0 || h <= 0) return null;
        GraphicsConfiguration gc = sidebarBodyPanel.getGraphicsConfiguration();
        java.awt.image.BufferedImage img = gc != null ? gc.createCompatibleImage(w, h, Transparency.TRANSLUCENT)
                : new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g = img.createGraphics();
        try {
            // the card under the body (the sidebar's own background) first, so the picture is complete
            Point at = SwingUtilities.convertPoint(sidebarBodyPanel, 0, 0, gameSidebarPanel);
            g.translate(-at.x, -at.y);
            g.setClip(at.x, at.y, w, h);
            gameSidebarPanel.paint(g);
        } finally {
            g.dispose();
        }
        return img;
    }

    /** The Reset button's label -- none at all in online games (you can't reset someone else's board). */
    String resetLabel() {
        return onlineMode || spectateMode ? null : "Reset";
    }

    JPanel createPlayerCard(JLabel nameLabel, CapturedMaterialStrip capturedStrip) {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        row.setOpaque(false);

        boolean bottomRow = nameLabel == bottomPlayerLabel;
        boolean offline = offlinePlayersEditable();
        // Each row keeps its colour -- the bottom row is White's -- and the two rows swap
        // places on screen when the board flips (online too, where Black plays flipped).
        java.util.function.BooleanSupplier whiteSide = () -> bottomRow;
        // vs a bot only your own row (the bottom one) is yours to edit
        boolean editable = offline && (!isBotGame || bottomRow);
        PlayerAvatarCard avatar = new PlayerAvatarCard(nameLabel, whiteSide, () -> {
            // a bot's row shows the bot's own portrait
            if (spectateMode) {
                ChessBot bot = bottomRow
                        ? (spectateWhiteBot != null ? spectateWhiteBot : selectedBot)
                        : (spectateBlackBot != null ? spectateBlackBot : selectedBot);
                return botPortrait(bot);
            }
            if (isBotGame) return bottomRow ? humanPicture(true) : botPortrait(selectedBot);
            if (onlineMode) {
                // online: your own account picture, and your opponent's once it's loaded
                return bottomRow == localIsWhite ? AccountPopup.currentAvatar() : opponentPicture();
            }
            return offline ? LocalPlayers.avatar(whiteSide.getAsBoolean()) : null;
        });
        row.add(avatar);

        JPanel textStack = new JPanel();
        textStack.setOpaque(false);
        textStack.setLayout(new BoxLayout(textStack, BoxLayout.Y_AXIS));
        // the title tag (GM, IM...) sits just left of the name; the flag at its right end
        TitleTagLabel tag = new TitleTagLabel(Math.max(14, Math.round(nameLabel.getFont().getSize2D() * 0.82f)), 8);
        if (bottomRow) bottomTitleTag = tag; else topTitleTag = tag;
        Box nameLine = Box.createHorizontalBox();
        tag.setAlignmentY(0.5f);
        nameLabel.setAlignmentY(0.5f);
        nameLine.add(tag);
        nameLine.add(nameLabel);
        nameLine.setAlignmentX(nameLabel.getAlignmentX());
        textStack.add(nameLine);
        textStack.add(capturedStrip);
        row.add(textStack);

        // online: your opponent's name or picture opens their player card
        if (onlineMode && !spectateMode && bottomRow != localIsWhite) {
            java.awt.event.MouseAdapter openCard = new java.awt.event.MouseAdapter() {
                @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                    if (!SwingUtilities.isLeftMouseButton(e)) return;
                    PlayerCard.show(row, opponentCardInfo());
                }
            };
            for (JComponent c : new JComponent[]{avatar, nameLabel}) {
                c.addMouseListener(openCard);
                c.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                c.setToolTipText("Player card");
            }
        }

        if (editable) {
            Color normal = nameLabel.getForeground();
            java.awt.event.MouseAdapter edit = new java.awt.event.MouseAdapter() {
                @Override public void mouseEntered(java.awt.event.MouseEvent e) {
                    avatar.setHover(true);
                    nameLabel.setForeground(Color.WHITE);
                }
                @Override public void mouseExited(java.awt.event.MouseEvent e) {
                    avatar.setHover(false);
                    nameLabel.setForeground(normal);
                }
                @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                    if (!SwingUtilities.isLeftMouseButton(e)) return;
                    SoundManager.playExtraSound("tap.wav");
                    avatar.setHover(false);
                    nameLabel.setForeground(normal);
                    PlayerEditor.show(row, LocalPlayers.STORE, whiteSide.getAsBoolean());
                }
            };
            for (JComponent c : new JComponent[]{avatar, nameLabel}) {
                c.addMouseListener(edit);
                c.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                c.setToolTipText("Edit name and picture");
            }
        }
        return row;
    }
	    
        void installAltF4Hotkey() {
            JComponent target = appHost == null ? getRootPane() : embeddedHotkeyTarget;
            if (target == null) return;
            InputMap im = target.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
            ActionMap am = target.getActionMap();
            im.put(KeyStroke.getKeyStroke(
                java.awt.event.KeyEvent.VK_F4,
                java.awt.event.InputEvent.ALT_DOWN_MASK
            ), "altF4CloseGame");
            // "/" jumps into the chat box (like the search shortcut on many sites)
            im.put(KeyStroke.getKeyStroke('/'), "focusChat");
            am.put("focusChat", new AbstractAction() {
                @Override
                public void actionPerformed(java.awt.event.ActionEvent e) {
                    if (chatPanel == null || themedGameHistoryPanel == null || !chatPanel.canType()) return;
                    if (showingSidebarSettings) showSidebarSettings(false);
                    themedGameHistoryPanel.showChatTab();
                    SwingUtilities.invokeLater(chatPanel::focusInput);
                }
            });
            am.put("altF4CloseGame", new AbstractAction() {
                @Override
                public void actionPerformed(java.awt.event.ActionEvent e) {
                    exitApplication();
                }
            });
        }
	    
	    
	        void installFitToScreenLayout(
            JPanel viewport,
            JPanel mainPanel,
            JPanel leftPanel,
            JPanel centerPanel,
            JPanel rightPanel,
            JSplitPane centerRightSplitPane,
            JSplitPane leftMainSplitPane
        ) {
            // Size everything inside the same layout pass that resizes the window, so Swing
            // never paints a frame with the old sizes in the new space (that was the shake).
            viewport.setLayout(new SyncedLayout(viewport.getLayout(), () -> {
                Dimension now = viewport.getSize();
                if (now.width <= 0 || now.height <= 0 || now.equals(lastFitSize)) return;
                lastFitSize = now;
                applyFitToScreenScale(viewport, mainPanel, leftPanel, centerPanel, rightPanel,
                        centerRightSplitPane, leftMainSplitPane);
            }));
            SwingUtilities.invokeLater(() -> applyFitToScreenScale(
                viewport,
                mainPanel,
                leftPanel,
                centerPanel,
                rightPanel,
                centerRightSplitPane,
                leftMainSplitPane
            ));
        }

        void applyFitToScreenScale(
            JPanel viewport,
            JPanel mainPanel,
            JPanel leftPanel,
            JPanel centerPanel,
            JPanel rightPanel,
            JSplitPane centerRightSplitPane,
            JSplitPane leftMainSplitPane
        ) {
            int availableW = Math.max(1, viewport.getWidth());
            int availableH = Math.max(1, viewport.getHeight());
            int pad = Math.max(14, Math.min(32, Math.round(availableH * 0.03f)));
            int playerBar = Math.max(52, Math.min(96, Math.round(availableH * 0.086f)));
            int evalWidth = Math.max(32, Math.min(52, Math.round(availableH * 0.044f)));
            int evalGap = Math.max(10, Math.min(16, Math.round(availableH * 0.014f)));
            int boardFromHeight = availableH - 2 * pad - 2 * playerBar;
            int leftNeeded = boardFromHeight + evalWidth + evalGap + 2 * pad + 40;
            int sidebarWidth = Math.max(400, Math.min(860, availableW - leftNeeded));
            // dragged by the card's left edge: keep that width while the board still fits
            int chosen = sideWidthOverride > 0 ? sideWidthOverride : AppSettings.integer("gameSideWidth", 0);
            if (chosen > 0) {
                int maxSide = Math.max(400, availableW - (evalWidth + evalGap + 2 * pad + 300));
                int minSide = 400;
                if (sidebarHeaderPanel != null && sidebarTitleLabel != null) {
                    // the header's buttons must fit; the title shrinks (to ~60%)
                    int titleFull = sidebarTitleLabel.getPreferredSize().width;
                    Font tf = sidebarTitleLabel.getFont();
                    int titleFloor = sidebarTitleLabel.getFontMetrics(tf.deriveFont(tf.getSize2D() * 0.6f))
                            .stringWidth(sidebarTitleLabel.getText()) + 4;
                    int need = sidebarHeaderPanel.getPreferredSize().width - titleFull + Math.min(titleFull, titleFloor);
                    Insets hi = rightPanel.getInsets();
                    minSide = Math.max(minSide, need + hi.left + hi.right + 11 + AnalysisTheme.k(22));
                }
                sidebarWidth = Math.max(minSide, Math.min(Math.max(minSide, maxSide), chosen));
            }
            lastSideWidth = sidebarWidth;
            refit = () -> applyFitToScreenScale(viewport, mainPanel, leftPanel, centerPanel, rightPanel,
                    centerRightSplitPane, leftMainSplitPane);
            int leftWidth = Math.max(1, availableW - sidebarWidth - leftMainSplitPane.getDividerSize());

            setFixedSize(mainPanel, availableW, availableH);
            setFixedSize(leftMainSplitPane, availableW, availableH);
            setFlexibleSplitChildSize(leftPanel, Math.min(420, leftWidth), availableH);
            setFlexibleSplitChildSize(rightPanel, Math.min(400, sidebarWidth), availableH);
            if (centerPanel != null) setFlexibleSplitChildSize(centerPanel, 0, availableH);
            rightPanel.setPreferredSize(new Dimension(sidebarWidth, availableH));
            leftMainSplitPane.setDividerLocation(leftWidth);
            lastFitSize = viewport.getSize();
            applyLeftPanelScale(leftPanel, leftWidth, availableH);
            viewport.revalidate();
            viewport.repaint();
        }

        BasicSplitPaneUI createSinglePixelDividerUI(
            Component leftPanel,
            Component rightPanel,
            java.util.function.IntSupplier maximumLocation
        ) {
            return new BasicSplitPaneUI() {
                int clampDividerLocation(int location) {
                    if (splitPane == null) return location;
                    int minimum = splitPane.getMinimumDividerLocation();
                    int maximum = splitPane.getMaximumDividerLocation();
                    if (maximumLocation != null) {
                        int customMaximum = maximumLocation.getAsInt();
                        if (customMaximum > 0) maximum = Math.min(maximum, customMaximum);
                    }
                    return Math.max(minimum, Math.min(maximum, location));
                }

                @Override
                protected void dragDividerTo(int location) {
                    super.dragDividerTo(clampDividerLocation(location));
                }

                @Override
                protected void finishDraggingTo(int location) {
                    super.finishDraggingTo(clampDividerLocation(location));
                }

                @Override
                public BasicSplitPaneDivider createDefaultDivider() {
                    return new BasicSplitPaneDivider(this) {
                        {
                            setBorder(BorderFactory.createEmptyBorder());
                            setCursor(Cursor.getPredefinedCursor(Cursor.E_RESIZE_CURSOR));
                        }

                        @Override
                        public void paint(Graphics g) {
                            int midX = getWidth() / 2;
                            g.setColor(leftPanel.getBackground());
                            g.fillRect(0, 0, midX, getHeight());
                            g.setColor(rightPanel.getBackground());
                            g.fillRect(midX + 1, 0, getWidth() - midX - 1, getHeight());
                            g.setColor(new Color(80, 80, 80));
                            g.drawLine(midX, 0, midX, getHeight());
                        }
                    };
                }
            };
        }

        void installLeftPanelScaling(JPanel leftPanel) {
            captureLeftPanelFonts(leftPanel);
            // sized from inside its own layout pass (old listeners ran a frame late, with
            // the previous width, which made the board jump back and forth while resizing)
            leftPanel.setLayout(new SyncedLayout(leftPanel.getLayout(), () -> applyLeftPanelScale(leftPanel)));
        }

        int getMaximumLeftPanelWidth(JPanel leftPanel) {
            if (leftPanel == null || leftPanel.getHeight() <= 0) return 0;
            return (int) Math.floor(
                leftPanel.getHeight() * (BASE_LEFT_WIDTH / (double) BASE_GAME_HEIGHT)
            );
        }

        int getMaximumLeftDividerLocation(JPanel leftPanel) {
            if (leftMainSplitPane == null) return getMaximumLeftPanelWidth(leftPanel);
            int aspectMaximum = getMaximumLeftPanelWidth(leftPanel);
            int reservedRightWidth = centerRightSplitPane == null
                ? MIN_CENTER_WIDTH + SPLIT_DIVIDER_WIDTH + MIN_RIGHT_WIDTH
                : centerRightSplitPane.getMinimumSize().width;
            int spaceMaximum = leftMainSplitPane.getWidth()
                - leftMainSplitPane.getDividerSize()
                - reservedRightWidth;
            if (aspectMaximum <= 0) return spaceMaximum;
            return Math.max(leftMainSplitPane.getMinimumDividerLocation(), Math.min(aspectMaximum, spaceMaximum));
        }

        void setLeftDividerToMaximum(JPanel leftPanel) {
            int maximumLeftWidth = getMaximumLeftDividerLocation(leftPanel);
            if (maximumLeftWidth > 0 && leftMainSplitPane != null) {
                leftMainSplitPane.setDividerLocation(maximumLeftWidth);
                applyLeftPanelScale(leftPanel);
            }
        }

        void captureLeftPanelFonts(Component component) {
            if (component == null) return;
            if (component.getFont() != null) {
                leftPanelBaseFonts.putIfAbsent(component, component.getFont());
            }
            if (component instanceof Container) {
                for (Component child : ((Container) component).getComponents()) {
                    captureLeftPanelFonts(child);
                }
            }
        }

        void applyLeftPanelScale(JPanel leftPanel) {
            applyLeftPanelScale(leftPanel, leftPanel.getWidth(), leftPanel.getHeight());
        }

        void applyLeftPanelScale(JPanel leftPanel, int panelWidth, int panelHeight) {
            if (panelWidth <= 0 || panelHeight <= 0) return;
            Dimension key = new Dimension(panelWidth, panelHeight);
            if (key.equals(lastLeftScaleSize)) return;   // nothing changed: skip (keeps layout passes cheap)
            lastLeftScaleSize = key;

            int pad = Math.max(14, Math.min(32, Math.round(panelHeight * 0.03f)));
            int nominalBar = Math.max(52, Math.min(96, Math.round(panelHeight * 0.086f)));
            int evalWidth = Math.max(32, Math.min(52, Math.round(panelHeight * 0.044f)));
            int evalGap = Math.max(10, Math.min(16, Math.round(panelHeight * 0.014f)));
            int fromHeight = panelHeight - 2 * pad - 2 * nominalBar;
            int fromWidth = panelWidth - 2 * pad - evalWidth - evalGap;
            int boardPixels = Math.max(160, Math.min(fromHeight, fromWidth));
            // the player rows keep in proportion to the board (smaller board, smaller rows)
            int barHeight = Math.max(34, Math.min(110, Math.round(boardPixels * 0.112f)));
            int contentHeight = boardPixels + 2 * barHeight;
            double scale = boardPixels / (double) Math.max(1, BASE_LEFT_WIDTH - BOARD_SIDE_COMPARTMENT_WIDTH);

            if (board != null) board.setDisplaySize(boardPixels);
            setFixedSize(topPanel, boardPixels, barHeight);
            setFixedSize(bottomPanel, boardPixels, barHeight);
            setFixedSize(boardStackPanel, boardPixels, contentHeight);
            evalBarColumnPanel.setBorder(BorderFactory.createEmptyBorder(barHeight, 0, barHeight, evalGap));
            setFixedSize(evalBarLanePanel, evalWidth, contentHeight);
            setFixedSize(evalBarColumnPanel, evalWidth + evalGap, contentHeight);
            setFixedSize(leftContentPanel, boardPixels + evalWidth + evalGap, contentHeight);

            scaleLeftPanelComponents(leftPanel, scale);
            topPanel.setBorder(BorderFactory.createEmptyBorder(
                scaled(8, scale), 0, scaled(8, scale), scaled(10, scale)
            ));
            bottomPanel.setBorder(BorderFactory.createEmptyBorder(
                scaled(8, scale), 0, scaled(8, scale), scaled(10, scale)
            ));

            for (JComponent c : new JComponent[]{topPanel, bottomPanel, boardStackPanel,
                    evalBarLanePanel, evalBarColumnPanel, leftContentPanel}) {
                if (c != null) c.invalidate();
            }
            leftPanel.revalidate();
            leftPanel.repaint();
        }

        void scaleLeftPanelComponents(Component component, double scale) {
            Font baseFont = leftPanelBaseFonts.get(component);
            if (baseFont != null) {
                component.setFont(baseFont.deriveFont(
                    Math.max(8f, (float) (baseFont.getSize2D() * scale))
                ));
            }

            if (component instanceof PlayerAvatarCard) {
                setFixedSize((JComponent) component, scaled(72, scale), scaled(72, scale));
            } else if (component instanceof RoundedClockLabel) {
                setFixedSize((JComponent) component, scaled(156, scale), scaled(62, scale));
                ((JComponent) component).setBorder(BorderFactory.createEmptyBorder(
                    scaled(2, scale), scaled(16, scale),
                    scaled(2, scale), scaled(16, scale)
                ));
            } else if (component instanceof CapturedMaterialStrip) {
                ((CapturedMaterialStrip) component).setVisualScale(scale);
            }

            if (component instanceof Container) {
                for (Component child : ((Container) component).getComponents()) {
                    scaleLeftPanelComponents(child, scale);
                }
            }
        }

        int scaled(int value, double scale) {
            return Math.max(1, (int) Math.round(value * scale));
        }

        void setFixedSize(JComponent component, int width, int height) {
            if (component == null) return;
            Dimension d = new Dimension(width, height);
            component.setPreferredSize(d);
            component.setMinimumSize(d);
            component.setMaximumSize(d);
        }

        void setFlexibleSplitChildSize(JComponent component, int minimumWidth, int height) {
            if (component == null) return;
            component.setMinimumSize(new Dimension(minimumWidth, height));
            component.setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
        }

        void captureResponsiveControlMetrics(Component component) {
            if (component == null || responsiveControlMetrics.containsKey(component)) return;
            responsiveControlMetrics.put(component, new ResponsiveControlMetrics(component));
            if (component instanceof Container) {
                for (Component child : ((Container) component).getComponents()) {
                    captureResponsiveControlMetrics(child);
                }
            }
        }

        void scaleResponsiveControls(Component component, double scale) {
            captureResponsiveControlMetrics(component);
            ResponsiveControlMetrics metrics = responsiveControlMetrics.get(component);
            if (metrics == null) return;

            boolean dropdown = component instanceof JComboBox<?>;
            boolean responsiveDropdown = dropdown
                && settingsPanel != null
                && settingsPanel.isDividerResponsiveDropdown(component);
            if (dropdown && !responsiveDropdown) {
                return;
            }

            if (metrics.font != null) {
                component.setFont(metrics.font.deriveFont(
                    Math.max(8f, (float) (metrics.font.getSize2D() * scale))
                ));
            }
            if (component instanceof AbstractButton || responsiveDropdown) {
                component.setPreferredSize(scaleResponsiveDimension(metrics.preferredSize, scale, false));
                component.setMinimumSize(scaleResponsiveDimension(metrics.minimumSize, scale, false));
                component.setMaximumSize(scaleResponsiveDimension(metrics.maximumSize, scale, true));
            } else if (component instanceof JComponent
                    && Boolean.TRUE.equals(((JComponent) component).getClientProperty("responsivePresetIcon"))) {
                component.setPreferredSize(scaleResponsiveDimension(metrics.preferredSize, scale, false));
                component.setMinimumSize(scaleResponsiveDimension(metrics.minimumSize, scale, false));
                component.setMaximumSize(scaleResponsiveDimension(metrics.maximumSize, scale, false));
            }

            if (component instanceof Container) {
                for (Component child : ((Container) component).getComponents()) {
                    scaleResponsiveControls(child, scale);
                }
            }
        }

        Dimension scaleResponsiveDimension(
            Dimension source,
            double scale,
            boolean preserveUnbounded
        ) {
            if (source == null) return null;
            int width = preserveUnbounded && source.width >= Integer.MAX_VALUE / 4
                    ? Integer.MAX_VALUE
                    : Math.max(0, (int) Math.round(source.width * scale));
            int height = preserveUnbounded && source.height >= Integer.MAX_VALUE / 4
                    ? Integer.MAX_VALUE
                    : Math.max(0, (int) Math.round(source.height * scale));
            return new Dimension(width, height);
        }

        void applyMinimumContentSize(int contentWidth, int contentHeight) {
            Insets insets = getInsets();
            int frameWidth = contentWidth + insets.left + insets.right;
            int frameHeight = contentHeight + insets.top + insets.bottom;
            setMinimumSize(new Dimension(frameWidth, frameHeight));
        }

        /**
         * The bar shows only when it's switched on, the game is Classic and Argus is
         * actually running -- otherwise it's hidden, never left sitting at 0.0.
         */
        boolean shouldShowEvalBar() {
            return AppSettings.evalBarInGames() && isClassicVariant() && !analysisEngineFailed;
        }

        void updateEvaluationBar() {
            if (evaluationBar == null || board == null) return;
            // Settings > Computer opponent > Show evaluation during games (same switch as the in-game Eval Bar)
            boolean showBar = shouldShowEvalBar();
            board.clearHintMove();                 // any old hint belongs to the old position
            boolean wantHint = shouldShowBestMoveHint();
            if ((showBar || wantHint) && analysisEngine == null && !analysisEngineFailed) {
                try {
                    analysisEngine = new ArgusEngine();
                } catch (Throwable e) {
                    analysisEngineFailed = true;   // no bar is better than a broken one
                }
            }
            if (analysisEngineFailed) { showBar = false; wantHint = false; }
            if (evaluationBar.isShownTarget() != showBar) {
                // pops in (grows past full size and settles) / pops back out
                if (showBar) evaluationBar.popIn(); else evaluationBar.popOut();
                Container lane = evaluationBar.getParent();
                if (lane != null) { lane.revalidate(); lane.repaint(); }
            }
            if (!showBar && !wantHint) {
                ++evalRequestId;                   // drop any analysis still running
                return;
            }

            final String fen = board.getCurrentFEN();
            final long requestId = ++evalRequestId;
            final ArgusEngine engine = analysisEngine;
            final boolean barWanted = showBar, hintWanted = wantHint;

            Thread worker = new Thread(() -> {
                try {
                    EngineAnalysis analysis = engine.analyzePosition(fen, EVAL_BAR_DEPTH);
                    if (requestId != evalRequestId) return;
                    // Settings > Best move hint: Argus's choice as an arrow on the board
                    if (hintWanted && analysis.bestMove != null) {
                        final int[] best = UCIConverter.toMove(analysis.bestMove);
                        if (best != null) {
                            SwingUtilities.invokeLater(() -> {
                                if (requestId != evalRequestId || board == null) return;
                                if (!shouldShowBestMoveHint() || !fen.equals(board.getCurrentFEN())) return;
                                board.setHintMove(best);
                            });
                        }
                    }
                    if (!barWanted) return;

                    // Engines score from the mover's side; a bar is always drawn from
                    // White's. Without this flip it lurches from one end to the other
                    // every single ply.
                    boolean blackToMove = fen.contains(" b ");
                    final int whiteScore = blackToMove ? -analysis.evaluation : analysis.evaluation;
                    final boolean mate = analysis.isMate;
                    final int mateIn = analysis.mateIn;

                    SwingUtilities.invokeLater(() -> {
                        if (requestId != evalRequestId || evaluationBar == null) return;
                        if (mate) {
                            evaluationBar.setMate(mateIn, whiteScore > 0);
                        } else {
                            evaluationBar.setEvaluation(whiteScore);
                        }
                    });
                } catch (Throwable ignored) {
                    // The bar is a convenience; it must never take the game down with it.
                }
            }, "argus-evalbar");
            worker.setDaemon(true);
            worker.start();
        }

        void refreshOpeningTitle() {
            if (openingDetector == null || board == null) return;
            if (!openingNamesEnabled) {
                if (moveHistoryPanel != null) moveHistoryPanel.setOpeningTitle("");
                if (themedGameHistoryPanel != null) themedGameHistoryPanel.setOpeningTitle("");
                return;
            }
            // Chess960: the classical opening names don't apply. Fog of War: naming the
            // opening would give away the moves you aren't meant to see.
            if (isChess960Variant() || "Fog of War".equalsIgnoreCase(gameVariant)) {
                if (moveHistoryPanel != null) moveHistoryPanel.setOpeningTitle(variantTitle());
                if (themedGameHistoryPanel != null) themedGameHistoryPanel.setOpeningTitle(variantTitle());
                return;
            }
            String name = openingDetector.getOpeningName(board.getCurrentFEN());
            if (name.isEmpty()) {
                // Walk history backward to find the most recent known opening.
                java.util.List<String> history = board.getMoveHistoryFEN();
                for (int i = history.size() - 1; i >= 0; i--) {
                    String candidate = openingDetector.getOpeningName(history.get(i));
                    if (!candidate.isEmpty()) {
                        name = candidate;
                        break;
                    }
                }
            }
            if (!name.isEmpty()) {
                lastOpeningTitle = name;
            }
            String variantTitle = variantTitle();
            String title = lastOpeningTitle.isEmpty() ? variantTitle : lastOpeningTitle;
            if (moveHistoryPanel != null) moveHistoryPanel.setOpeningTitle(title);
            if (themedGameHistoryPanel != null) themedGameHistoryPanel.setOpeningTitle(title);
        }

        public void setUiTheme(String themeName) {
            timeUiTheme = TimeUiTheme.forName(themeName);
            applyAccent();
            if (startGameBtn != null) startGameBtn.repaint();
            if (timeSelectBtn != null) timeSelectBtn.repaint();
            if (timeDetailsPanel != null) timeDetailsPanel.repaint();
            updatePresetButtonStyles();
        }

        void syncThemedGameHistory() {
            if (board == null || themedGameHistoryPanel == null) return;
            java.util.List<String> fens = board.getMoveHistoryFEN();
            java.util.List<String> before = board.getFensBeforeEachMove();
            java.util.List<String> moves = board.getUciMoveHistoryFromStates();
            String startFen = fens.isEmpty() ? board.generateFEN() : fens.get(0);
            themedGameTree = new VariationTree(startFen);
            themedGameNodes.clear();
            themedGameNodes.add(themedGameTree.root());
            int count = Math.min(moves.size(), before.size());
            for (int i = 0; i < count; i++) {
                String fenAfter = i + 1 < fens.size() ? fens.get(i + 1) : board.generateFEN();
                // castling first: in Chess960 the king may move one square and look like a plain king move
                String san = MoveMarks.castling(before.get(i), fenAfter);
                if (san == null) san = AnalysisGame.uciToSan(before.get(i), moves.get(i));
                if (san == null || san.isBlank()) san = moves.get(i);
                san = Board.markKingBlownUp(san, fenAfter, board.isAtomicMode());
                themedGameNodes.add(themedGameTree.play(san, fenAfter));
            }
            int current = Math.max(0, Math.min(board.getCurrentStateIndex(), themedGameNodes.size() - 1));
            themedGameTree.goTo(themedGameNodes.get(current));
            themedGameHistoryPanel.setTree(themedGameTree);
            themedGameHistoryPanel.setOpeningTitle(openingNamesEnabled
                    ? (lastOpeningTitle.isEmpty() ? variantTitle() : lastOpeningTitle) : "");
            themedGameHistoryPanel.setReviewLocked(!reviewVariantAllowed());
            themedGameHistoryPanel.setNavState(current > 0, current < themedGameNodes.size() - 1,
                    themedGameNodes.size() > 1);
            if (!gameStarted) {
                themedGameHistoryPanel.setFooterActions("Exit to Menu", () -> {
                            if (showGameConfirm("Exit Game", "Leave this game?", "Yes", "No")) {
                                exitToMenuQuickly();
                            }
                        },
                        "Start Game", this::onStartGamePressed, true, true);
            } else {
                setPlayedFooter(canReviewGame());
            }
            themedGameHistoryPanel.refresh();
        }

        void refreshCapturedMaterialUI() {
            if (board == null || topCapturedStrip == null || bottomCapturedStrip == null) return;
            topCapturedStrip.setSummary(computeCaptureSummaryForSide(false));
            bottomCapturedStrip.setSummary(computeCaptureSummaryForSide(true));
            // Settings > Board & pieces > Show captured pieces
            boolean show = AppSettings.showCaptured();
            if (topCapturedStrip.isVisible() != show) {
                topCapturedStrip.setVisible(show);
                bottomCapturedStrip.setVisible(show);
            }
        }
        
        public MoveHistoryPanel getMoveHistoryPanel() {
            return moveHistoryPanel;
        }
        
        public OpeningNamePanel getOpeningNamePanel() {
            return openingNamePanel;
        }

    void ensureHandSize(List<String> active) {
        while (active.size() < PLAYABLE_SPELL_SLOTS) {
            String candidate = drawRandomCandidate(active, null);
            if (candidate == null) break;
            if (!active.contains(candidate)) {
                active.add(candidate);
            } else {
                break;
            }
        }
        while (active.size() > PLAYABLE_SPELL_SLOTS) {
            active.remove(active.size() - 1);
        }
    }

    void bindGameHotkeys() {
        if (board == null) return;
        JComponent hotkeyTarget = appHost == null ? getRootPane() : embeddedHotkeyTarget;
        if (hotkeyTarget == null) hotkeyTarget = board;
        InputMap im = hotkeyTarget.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
        ActionMap am = hotkeyTarget.getActionMap();
        im.put(KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_1, 0), "spellCard1Hotkey");
        am.put("spellCard1Hotkey", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (isTimeControlHotkeyScreenActive()) {
                    selectTimePresetByHotkey(0);
                    return;
                }
                selectSpellCardByHotkey(0);
            }
        });
        im.put(KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_2, 0), "spellCard2Hotkey");
        am.put("spellCard2Hotkey", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (isTimeControlHotkeyScreenActive()) {
                    selectTimePresetByHotkey(1);
                    return;
                }
                selectSpellCardByHotkey(1);
            }
        });
        im.put(KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_3, 0), "spellCard3Hotkey");
        am.put("spellCard3Hotkey", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (isTimeControlHotkeyScreenActive()) {
                    selectTimePresetByHotkey(2);
                    return;
                }
                selectSpellCardByHotkey(2);
            }
        });
        im.put(KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_4, 0), "timePreset4Hotkey");
        am.put("timePreset4Hotkey", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (isTimeControlHotkeyScreenActive()) selectTimePresetByHotkey(3);
            }
        });
        im.put(KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_5, 0), "timePreset5Hotkey");
        am.put("timePreset5Hotkey", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (isTimeControlHotkeyScreenActive()) selectTimePresetByHotkey(4);
            }
        });
        im.put(KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_6, 0), "timePreset6Hotkey");
        am.put("timePreset6Hotkey", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (isTimeControlHotkeyScreenActive()) selectTimePresetByHotkey(5);
            }
        });
        im.put(KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_7, 0), "timePreset7Hotkey");
        am.put("timePreset7Hotkey", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (isTimeControlHotkeyScreenActive()) selectTimePresetByHotkey(6);
            }
        });
        im.put(KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_8, 0), "timePreset8Hotkey");
        am.put("timePreset8Hotkey", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (isTimeControlHotkeyScreenActive()) selectTimePresetByHotkey(7);
            }
        });
        im.put(KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_9, 0), "timePreset9Hotkey");
        am.put("timePreset9Hotkey", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (isTimeControlHotkeyScreenActive()) selectTimePresetByHotkey(8);
            }
        });
        im.put(KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_UP, 0), "presetGridUpHotkey");
        am.put("presetGridUpHotkey", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (isTimeControlHotkeyScreenActive()) navigateTimePresetGrid(-1, 0);
                else navigateMovesByKey(java.awt.event.KeyEvent.VK_UP);
            }
        });
        im.put(KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_DOWN, 0), "presetGridDownHotkey");
        am.put("presetGridDownHotkey", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (isTimeControlHotkeyScreenActive()) navigateTimePresetGrid(1, 0);
                else navigateMovesByKey(java.awt.event.KeyEvent.VK_DOWN);
            }
        });
        im.put(KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_LEFT, 0), "presetGridLeftHotkey");
        am.put("presetGridLeftHotkey", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (isTimeControlHotkeyScreenActive()) navigateTimePresetGrid(0, -1);
                else navigateMovesByKey(java.awt.event.KeyEvent.VK_LEFT);
            }
        });
        im.put(KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_RIGHT, 0), "presetGridRightHotkey");
        am.put("presetGridRightHotkey", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (isTimeControlHotkeyScreenActive()) navigateTimePresetGrid(0, 1);
                else navigateMovesByKey(java.awt.event.KeyEvent.VK_RIGHT);
            }
        });
        im.put(KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ENTER, 0), "startGameHotkey");
        am.put("startGameHotkey", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (isBotGame && !gameStarted) { startBotMatch(); return; }
                if (confirmSelectedSpellByHotkey()) return;
                if (startGameBtn != null && startGameBtn.isVisible() && startGameBtn.isEnabled()) {
                    startGameBtn.doClick();
                }
            }
        });
        im.put(KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_R, java.awt.event.InputEvent.CTRL_DOWN_MASK), "resetBoardHotkey");
        am.put("resetBoardHotkey", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (resetBoardBtn != null && resetBoardBtn.isVisible() && resetBoardBtn.isEnabled()) {
                    resetBoardBtn.doClick();
                }
            }
        });
        im.put(KeyStroke.getKeyStroke(
            java.awt.event.KeyEvent.VK_A,
            java.awt.event.InputEvent.CTRL_DOWN_MASK | java.awt.event.InputEvent.SHIFT_DOWN_MASK
        ), "toggleAnimationsHotkey");
        am.put("toggleAnimationsHotkey", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (settingsPanel != null) settingsPanel.toggleAnimations();
            }
        });
        im.put(KeyStroke.getKeyStroke(
            java.awt.event.KeyEvent.VK_F,
            java.awt.event.InputEvent.CTRL_DOWN_MASK | java.awt.event.InputEvent.SHIFT_DOWN_MASK
        ), "toggleAutoFlipHotkey");
        am.put("toggleAutoFlipHotkey", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (settingsPanel != null) settingsPanel.toggleAutoFlip();
            }
        });
        // Ctrl+F: jump into the settings search (only while the settings panel is open)
        im.put(KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_F, java.awt.event.InputEvent.CTRL_DOWN_MASK), "searchSettingsHotkey");
        am.put("searchSettingsHotkey", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (settingsPanel != null) settingsPanel.focusSearch();
            }
        });
        im.put(KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_C, java.awt.event.InputEvent.CTRL_DOWN_MASK), "toggleCoordinatesHotkey");
        am.put("toggleCoordinatesHotkey", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (settingsPanel != null) settingsPanel.toggleShowCoordinates();
            }
        });
        im.put(KeyStroke.getKeyStroke(
            java.awt.event.KeyEvent.VK_DOWN,
            java.awt.event.InputEvent.SHIFT_DOWN_MASK
        ), "expandSettingsDropdownHotkey");
        am.put("expandSettingsDropdownHotkey", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                showSidebarSettings(true);       // Shift+Down: open settings
            }
        });
        im.put(KeyStroke.getKeyStroke(
            java.awt.event.KeyEvent.VK_UP,
            java.awt.event.InputEvent.SHIFT_DOWN_MASK
        ), "collapseSettingsDropdownHotkey");
        am.put("collapseSettingsDropdownHotkey", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                showSidebarSettings(false);      // Shift+Up: back to the game
            }
        });
        im.put(KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0), "cancelCardConfirmHotkey");
        am.put("cancelCardConfirmHotkey", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (board != null && board.cancelKeyboardTabSelection()) return;
                if ("Spell Chess".equalsIgnoreCase(gameVariant)) {
                    // a spell being aimed or picked: Esc cancels that first
                    boolean busy = board != null && board.cancelActiveSpellInteraction();
                    busy |= whitePendingTargetCardIndex != -1 || blackPendingTargetCardIndex != -1
                            || whitePendingTargetSpellId != null || blackPendingTargetSpellId != null;
                    cancelAllSpellSelections();
                    if (busy) return;
                }
                // otherwise: "Exit to main menu?", the same as the Exit to Menu button
                Object leave = embeddedHotkeyTarget == null ? null
                        : embeddedHotkeyTarget.getClientProperty("scaccomatto.escape");
                if (leave instanceof Runnable) ((Runnable) leave).run();
                else if (exitToMenuBtn != null && exitToMenuBtn.isEnabled()) exitToMenuBtn.doClick();
            }
        });
        im.put(KeyStroke.getKeyStroke(
            java.awt.event.KeyEvent.VK_ESCAPE,
            java.awt.event.InputEvent.SHIFT_DOWN_MASK
        ), "exitToMenuHotkey");
        am.put("exitToMenuHotkey", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (exitToMenuBtn != null && exitToMenuBtn.isVisible() && exitToMenuBtn.isEnabled()) {
                    exitToMenuBtn.doClick();
                }
            }
        });
    }

    void syncBoardEnterHotkeyMode() {
        if (board == null) return;
        InputMap boardMap = board.getInputMap(JComponent.WHEN_FOCUSED);
        ActionMap boardActions = board.getActionMap();
        if (boardMap == null || boardActions == null) return;

        boardActions.put("preGameStartHotkeyForward", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (!gameStarted && !onlineMode && !isBotGame
                        && startGameBtn != null && startGameBtn.isVisible() && startGameBtn.isEnabled()) {
                    startGameBtn.doClick();
                }
            }
        });

        if (!gameStarted && !onlineMode && !isBotGame) {
            boardMap.put(KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ENTER, 0), "preGameStartHotkeyForward");
        } else {
            boardMap.put(KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ENTER, 0), "legalMoveEnterActivate");
        }
    }

    void syncSideCards(boolean white, boolean canInteract) {
        List<String> active = white ? whiteActiveSpells : blackActiveSpells;
        ensureHandSize(active);
        List<SpellCardButton> buttons = white ? whiteCardButtons : blackCardButtons;
        int selected = white ? whiteSelectedCardIndex : blackSelectedCardIndex;
        if (spellCardTransitionAnimating) return;
        for (int i = 0; i < buttons.size(); i++) {
            SpellCardButton b = buttons.get(i);
            if (i == NEXT_SLOT_INDEX) {
                String nextId = white ? whiteNextSpellId : blackNextSpellId;
                if (nextId == null || active.contains(nextId)) {
                    nextId = drawRandomCandidate(active, null);
                    if (white) whiteNextSpellId = nextId;
                    else blackNextSpellId = nextId;
                }
                b.setSpellData(nextId, spellById.get(nextId), true);
                b.setEnabled(false);
                b.setSelectedVisual(false);
                continue;
            }
            if (i >= active.size()) {
                b.setSpellData(null, null, false);
                b.setEnabled(false);
                b.setSelectedVisual(false);
                continue;
            }
            String spellId = active.get(i);
            b.setSpellData(spellId, spellById.get(spellId), false);
            boolean pendingConfirmation = hasPendingSpellConfirmation();
            boolean pendingCard = isPendingSpellCard(white, i);
            boolean enabled = pendingConfirmation
                ? pendingCard
                : canInteract && board.canSideCastAny(spellId, white);
            b.setEnabled(enabled);
            b.setSelectedVisual(pendingCard || (enabled && i == selected));
        }

    }

    JButton createTimeSelectButton() {
        TimeControlPicker.Header btn = new TimeControlPicker.Header(selectedPreset.display, this::toggleTimeDetails);
        btn.setPreferredSize(new Dimension(TIME_CONTROL_WIDTH, AnalysisTheme.k(76)));
        btn.setMinimumSize(new Dimension(0, AnalysisTheme.k(76)));
        btn.setMaximumSize(new Dimension(Integer.MAX_VALUE, AnalysisTheme.k(76)));
        btn.setAlignmentX(Component.LEFT_ALIGNMENT);
        applyTimeControl(selectedPreset.initialSeconds, selectedPreset.incrementSeconds);
        return btn;
    }

    JButton createStartGameButton() {
        JButton btn = new JButton("Start Game") {
            boolean hover;
            {
                setFocusPainted(false);
                setBorderPainted(false);
                setContentAreaFilled(false);
                setOpaque(false);
                setCursor(new Cursor(Cursor.HAND_CURSOR));
                setFont(UiFonts.inter(Font.BOLD, 34));
                setForeground(Color.WHITE);
                addMouseListener(new java.awt.event.MouseAdapter() {
                    @Override
                    public void mouseEntered(java.awt.event.MouseEvent evt) {
                        if (isEnabled()) {
                            hover = true;
                            repaint();
                        }
                    }
                    @Override
                    public void mouseExited(java.awt.event.MouseEvent evt) {
                        hover = false;
                        repaint();
                    }
                });
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

                int w = getWidth();
                int h = getHeight();
                int arc = 31;
                Color top = hover ? timeUiTheme.startHoverTop : timeUiTheme.startTop;
                Color bottom = hover ? timeUiTheme.startHoverBottom : timeUiTheme.startBottom;

                g2.setPaint(new GradientPaint(0, 0, top, 0, h, bottom));
                g2.fillRoundRect(0, 0, w, h, arc, arc);

                g2.setColor(timeUiTheme.border);
                g2.drawRoundRect(0, 0, w - 1, h - 1, arc, arc);
                g2.setColor(timeUiTheme.borderDark);
                g2.drawRoundRect(1, 1, w - 3, h - 3, arc - 2, arc - 2);

                g2.setFont(getFont());
                FontMetrics fm = g2.getFontMetrics();
                int tx = (w - fm.stringWidth(getText())) / 2;
                int ty = (h - fm.getHeight()) / 2 + fm.getAscent();
                g2.setColor(new Color(timeUiTheme.textShadow.getRed(), timeUiTheme.textShadow.getGreen(), timeUiTheme.textShadow.getBlue(), 170));
                g2.drawString(getText(), tx + 1, ty + 2);
                g2.setColor(Color.WHITE);
                g2.drawString(getText(), tx, ty);
                g2.dispose();
            }
        };
        btn.setPreferredSize(new Dimension(TIME_CONTROL_WIDTH, TIME_START_HEIGHT));
        btn.setMinimumSize(new Dimension(0, TIME_START_HEIGHT));
        btn.setMaximumSize(new Dimension(Integer.MAX_VALUE, TIME_START_HEIGHT));
        btn.setAlignmentX(Component.LEFT_ALIGNMENT);
        btn.addActionListener(e -> startLocalGame());
        return btn;
    }

    // Under the header: a 2x2 grid of quick picks and a "More Settings" link that swaps
    // the grid for the full Bullet / Blitz / Rapid list (and back), sliding and fading.
    JPanel createTimeDetailsPanel() {
        JPanel panel = new JPanel();
        panel.setOpaque(false);
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setMinimumSize(new Dimension(0, 0));
        panel.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.setBorder(BorderFactory.createEmptyBorder(AnalysisTheme.k(12), AnalysisTheme.k(2), AnalysisTheme.k(4), AnalysisTheme.k(2)));

        TimePreset[] quick = {
            new TimePreset("3 | 2 (Blitz)", 180, 2),
            new TimePreset("5 min (Blitz)", 300, 0),
            new TimePreset("10 min (Rapid)", 600, 0),
            new TimePreset("15 | 10 (Rapid)", 900, 10),
        };
        int gap = AnalysisTheme.k(12);
        int quickH = AnalysisTheme.k(72);
        JPanel quickGrid = new JPanel(new GridLayout(2, 2, gap, gap));
        quickGrid.setOpaque(false);
        quickGrid.setAlignmentX(Component.LEFT_ALIGNMENT);
        quickGrid.setPreferredSize(new Dimension(TIME_CONTROL_WIDTH, quickH * 2 + gap));
        quickGrid.setMaximumSize(new Dimension(Integer.MAX_VALUE, quickH * 2 + gap));
        for (TimePreset preset : quick) {
            JButton chip = createPresetButton(preset);
            chip.setFont(AnalysisTheme.display(AnalysisTheme.k(27f)));
            quickPresetButtons.add(chip);
            timePresetButtons.remove(chip);
            quickGrid.add(chip);
        }

        JPanel all = new TrackWidthPanel();
        all.setOpaque(false);
        all.setLayout(new BoxLayout(all, BoxLayout.Y_AXIS));
        all.setAlignmentX(Component.LEFT_ALIGNMENT);
        all.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, AnalysisTheme.k(12)));
        all.add(createPresetSection("Bullet", new TimePreset[] {
            new TimePreset("1 min (Bullet)", 60, 0),
            new TimePreset("1 | 1 (Bullet)", 60, 1),
            new TimePreset("2 | 1 (Bullet)", 120, 1),
            new TimePreset("30 sec (Bullet)", 30, 0),
            new TimePreset("20 sec | 1 (Bullet)", 20, 1),
        }, TimeControlPicker.BULLET));
        all.add(createPresetSection("Blitz", new TimePreset[] {
            new TimePreset("3 min (Blitz)", 180, 0),
            new TimePreset("3 | 2 (Blitz)", 180, 2),
            new TimePreset("5 min (Blitz)", 300, 0),
            new TimePreset("5 | 3 (Blitz)", 300, 3),
        }, TimeControlPicker.BLITZ));
        all.add(createPresetSection("Rapid", new TimePreset[] {
            new TimePreset("10 min (Rapid)", 600, 0),
            new TimePreset("10 | 5 (Rapid)", 600, 5),
            new TimePreset("15 | 10 (Rapid)", 900, 10),
            new TimePreset("20 min (Rapid)", 1200, 0),
            new TimePreset("30 min (Rapid)", 1800, 0),
            new TimePreset("60 min (Rapid)", 3600, 0),
        }, TimeControlPicker.RAPID));

        Runnable follow = () -> {
            syncExpandedTimeDetailsHeight();
            if (pendingTimeListScroll && timeAllScroll != null
                    && timeAllScroll.getViewport().getHeight() > 0
                    && timeAllScroll.getViewport().getHeight() <= Math.max(1, timeAllCap)) {
                pendingTimeListScroll = false;
                scrollTimeListToSelection();
            }
        };
        TimeControlPicker.Reveal quickReveal = new TimeControlPicker.Reveal(quickGrid, true, follow);
        // The full list scrolls inside whatever room the column has, so it never
        // pushes the rest of the panel out of shape.
        JScrollPane allScroll = AnalysisTheme.scroll(all, null);
        JPanel allBox = new JPanel(new BorderLayout()) {
            @Override public Dimension getPreferredSize() {
                int h = all.getPreferredSize().height;
                if (timeAllCap > 0) h = Math.min(h, timeAllCap);
                return new Dimension(TIME_CONTROL_WIDTH, h);
            }
        };
        allBox.setOpaque(false);
        allBox.add(allScroll, BorderLayout.CENTER);
        timeAllScroll = allScroll;
        TimeControlPicker.Reveal allReveal = new TimeControlPicker.Reveal(allBox, false, follow);
        timeQuickReveal = quickReveal;
        timeAllReveal = allReveal;
        panel.add(quickReveal);
        panel.add(allReveal);
        panel.add(Box.createVerticalStrut(AnalysisTheme.k(6)));

        TimeControlPicker.TextLink more = new TimeControlPicker.TextLink("More Settings");
        timeMoreLink = more;
        more.setAlignmentX(Component.LEFT_ALIGNMENT);
        more.setMaximumSize(new Dimension(Integer.MAX_VALUE, more.getPreferredSize().height));
        more.addActionListener(e -> {
            SoundManager.playExtraSound("tap.wav");
            setTimeListExpanded(!allReveal.isOpen(), true);
        });
        panel.add(more);

        updatePresetButtonStyles();
        return panel;
    }

    void animateTimeDetailsHeight(int targetHeight) {
        int startHeight = timeDetailsCurrentHeight;
        int target = Math.max(0, Math.min(timeDetailsExpandedHeight, targetHeight));
        if (startHeight == target) {
            applyTimeDetailsHeight(target);
            return;
        }

        float distanceRatio = Math.abs(target - startHeight)
                / (float) Math.max(1, timeDetailsExpandedHeight);
        int durationMs = Math.max(120, Math.round(TIME_DETAILS_ANIMATION_MS * distanceRatio));
        long startedAtNanos = System.nanoTime();

        timeDetailsAnimTimer = AnimationTiming.createUiTimer(null);
        timeDetailsAnimTimer.addActionListener(e -> {
            float progress = AnimationTiming.progress(startedAtNanos, durationMs);
            float eased = progress * progress * (3f - 2f * progress);
            int height = Math.round(startHeight + (target - startHeight) * eased);
            applyTimeDetailsHeight(height);

            if (progress >= 1f) {
                ((Timer) e.getSource()).stop();
                timeDetailsAnimTimer = null;
                applyTimeDetailsHeight(target);
            }
        });
        timeDetailsAnimTimer.start();
    }

    void syncExpandedTimeDetailsHeight() {
        int preferredHeight = updateTimeDetailsExpandedHeight();
        if (timeDetailsExpanded
                && (timeDetailsAnimTimer == null || !timeDetailsAnimTimer.isRunning())
                && timeDetailsCurrentHeight != preferredHeight) {
            applyTimeDetailsHeight(preferredHeight);
        }
    }

    int updateTimeDetailsExpandedHeight() {
        if (timeDetailsPanel == null) return Math.max(1, timeDetailsExpandedHeight);
        int preferredHeight = Math.max(1, timeDetailsPanel.getPreferredSize().height);
        timeDetailsExpandedHeight = preferredHeight;
        if (timeDetailsHostPanel != null) {
            timeDetailsHostPanel.setMaximumSize(new Dimension(Integer.MAX_VALUE, preferredHeight));
        }
        return preferredHeight;
    }

    void applyTimeDetailsHeight(int h) {
        if (timeDetailsHostPanel == null) return;
        int clamped = Math.max(0, Math.min(timeDetailsExpandedHeight, h));
        timeDetailsCurrentHeight = clamped;
        timeDetailsHostPanel.setMinimumSize(new Dimension(0, clamped));
        timeDetailsHostPanel.setPreferredSize(new Dimension(TIME_CONTROL_WIDTH, clamped));
        timeDetailsHostPanel.setMaximumSize(new Dimension(Integer.MAX_VALUE, clamped));
        updateTimeControlPanelSize();
        timeDetailsHostPanel.revalidate();
        if (timeControlPanel != null) {
            timeControlPanel.revalidate();
            timeControlPanel.repaint();
        }
        Container p = timeControlPanel == null ? null : timeControlPanel.getParent();
        if (p != null) {
            p.revalidate();
            p.repaint();
        }
        if (timeSelectBtn != null) {
            timeSelectBtn.repaint();
        }
    }

    GridBagConstraints timeControlPanelGbc() {
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.anchor = GridBagConstraints.NORTH;
        gbc.weightx = 1.0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.insets = new Insets(0, 6, 8, 6);
        return gbc;
    }

    GridBagConstraints timePanelGhostGbc() {
        GridBagConstraints gbc = timeControlPanelGbc();
        gbc.insets = new Insets(0, 6, 0, 6);      // the ghost's picture carries the 8px gap itself
        return gbc;
    }

    void finishTimePanelGhost() {
        if (timePanelGhost != null) timePanelGhost.finishNow();
    }

    void setupPlayerLabels() {
    if (bottomPlayerLabel != null) bottomPlayerLabel.setIcon(null);
    if (topPlayerLabel != null) topPlayerLabel.setIcon(null);
    if (bottomTitleTag != null) bottomTitleTag.setTitle(ChessTitle.NONE);
    if (topTitleTag != null) topTitleTag.setTitle(ChessTitle.NONE);
    if (isBotGame && selectedBot != null) {
        if (spectateMode) {
            ChessBot whiteBot = (spectateWhiteBot == null) ? selectedBot : spectateWhiteBot;
            ChessBot blackBot = (spectateBlackBot == null) ? selectedBot : spectateBlackBot;
            bottomPlayerLabel.setText(whiteBot.getName() + " (ELO " + whiteBot.getElo() + ")");
            topPlayerLabel.setText(blackBot.getName() + " (ELO " + blackBot.getElo() + ")");
        } else {
            topPlayerLabel.setText(
                selectedBot.getName() + " (ELO " + selectedBot.getElo() + ")"
            );
            bottomPlayerLabel.setText(localHumanName());
        }
        return;
    }

    // Offline: the names given on this computer (White / Black until renamed)
    if (!onlineMode) {
        bottomPlayerLabel.setText(LocalPlayers.name(true));
        topPlayerLabel.setText(LocalPlayers.name(false));
        refreshCapturedMaterialUI();
        return;
    }

    // Online: both players' names, with the rating for anyone signed in. The bottom row
    // is White's (the rows trade places on screen when the board flips).
    String me = onlineName();
    AccountApiClient.Session session = AccountSession.get();
    if (session != null && session.profile() != null) {
        me += " (" + AccountApiClient.displayRating(session.profile().rating()) + ")";
    }
    // never a bare "White" / "Black": until their name arrives they're just "Opponent"
    String them = opponentNameOr("Opponent");
    if (AppSettings.focusMode()) {
        them += " (???)";                             // focus mode: no rating to think about
    } else if (knownOpponentRating != null) {
        them += " (" + AccountApiClient.displayRating(knownOpponentRating) + ")";
    }
    bottomPlayerLabel.setText(localIsWhite ? me : them);
    topPlayerLabel.setText(localIsWhite ? them : me);
    // title tags, from each player's rating (focus mode hides your opponent's)
    Double myRating = session != null && session.profile() != null ? (double) session.profile().rating() : null;
    Double theirRating = AppSettings.focusMode() ? null : knownOpponentRating;
    TitleTagLabel myTag = localIsWhite ? bottomTitleTag : topTitleTag;
    TitleTagLabel theirTag = localIsWhite ? topTitleTag : bottomTitleTag;
    if (myTag != null) myTag.setRating(myRating);
    if (theirTag != null) theirTag.setRating(theirRating);
    // flags: both from the players' accounts, followed live (a change shows straight away);
    // what was last seen shows at once meanwhile, so the flags don't blink or swap
    if (AppSettings.showFlags() && !spectateMode) {
        String myUid = null;
        try { if (FirebaseLink.signedInToAccount()) myUid = FirebaseLink.uid(); } catch (Exception ignored) { }
        if (!java.util.Objects.equals(myUid, myCountryFor)) {
            if (myCountryWatch != null) myCountryWatch.stop();
            myCountryWatch = null;
            myCountryFor = myUid;
            myCountry = myUid == null ? null : CountryFlags.lastKnown(myUid);
            if (myUid != null) {
                final String id = myUid;
                myCountryWatch = CountryFlags.watch(id, c -> SwingUtilities.invokeLater(() -> {
                    if (!id.equals(myCountryFor) || java.util.Objects.equals(c, myCountry)) return;
                    myCountry = c;
                    setupPlayerLabels();
                }));
            }
        }
        String uid = networkManager == null ? null : networkManager.opponentUid();
        if (!java.util.Objects.equals(uid, opponentCountryFor)) {
            if (opponentCountryWatch != null) opponentCountryWatch.stop();
            opponentCountryWatch = null;
            opponentCountryFor = uid;
            opponentCountry = uid == null ? null : CountryFlags.lastKnown(uid);
            if (uid != null) {
                final String id = uid;
                opponentCountryWatch = CountryFlags.watch(id, c -> SwingUtilities.invokeLater(() -> {
                    if (!id.equals(opponentCountryFor) || java.util.Objects.equals(c, opponentCountry)) return;
                    opponentCountry = c;
                    setupPlayerLabels();
                }));
            }
        }
        applyFlags(myCountry, AppSettings.focusMode() ? null : opponentCountry);
    }
    refreshCapturedMaterialUI();
}

    /** Redraws both player rows (names, pictures) -- e.g. once the other player's picture arrives. */
    void refreshPlayerRows() {
        if (topPanel != null) { topPanel.revalidate(); topPanel.repaint(); }
        if (bottomPanel != null) { bottomPanel.revalidate(); bottomPanel.repaint(); }
    }
}
