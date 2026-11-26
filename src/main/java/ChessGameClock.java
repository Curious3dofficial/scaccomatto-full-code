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
 * The game screen's clocks: time controls, increments, the ticking, running out of time.
 */
abstract class ChessGameClock extends ChessGameState {

    JLabel getWhiteClockLabel() {
    // the rows move when the board flips (updateUIForFlip); the bottom row is always White's
    return bottomClockLabel;}

    JLabel getBlackClockLabel() {
    return topClockLabel;}

    void handleTimeout(boolean whiteFlagged) {
        showFlaggedClock(whiteFlagged);
        boolean opponentIsWhite = !whiteFlagged;
        boolean opponentCanMate = board != null && board.hasSufficientMaterialToMate(opponentIsWhite);
        if (opponentCanMate) {
            endGameAndReturnToMenu(whiteFlagged ? "Time's up! Black wins!" : "Time's up! White wins!");
        } else {
            endGameAndReturnToMenu("Draw by timeout vs insufficient material.");
        }
    }

    /** A flag fell: that clock reads exactly 00:00 (drawn now, before the result window opens). */
    void showFlaggedClock(boolean white) {
        stopTimer();
        if (white) whiteMs = 0 * 1000L; else blackMs = 0 * 1000L;
        JLabel l = white ? getWhiteClockLabel() : getBlackClockLabel();
        if (l == null) return;
        l.setText(formatTime(0));
        l.setForeground(Color.RED);
        if (l.isShowing()) l.paintImmediately(0, 0, l.getWidth(), l.getHeight());
    }

    void styleClockLabel(JLabel label) {
        if (label == null) return;
        label.setOpaque(false);
        Dimension clockSize = new Dimension(156, 62);
        label.setMinimumSize(clockSize);
        label.setPreferredSize(clockSize);
        label.setMaximumSize(clockSize);
        label.setBorder(BorderFactory.createEmptyBorder(2, 16, 2, 16));
        label.setHorizontalAlignment(SwingConstants.CENTER);
        label.setVerticalAlignment(SwingConstants.CENTER);
    }

    JPanel createClockHost(JLabel clockLabel) {
        JPanel host = new JPanel(new GridBagLayout());
        host.setOpaque(false);
        host.setVisible(!isBotGame);           // games against a bot have no clock
        host.add(clockLabel);
        return host;
    }

        void maybePlayLowTimeAlert(boolean white, int secondsLeft) {
            if (secondsLeft != LOW_TIME_ALERT_SECONDS || !AppSettings.lowTimeAlerts()) return;
            if (white ? lowTimeAlertedWhite : lowTimeAlertedBlack) return;
            // only for a person at this screen: not the bot's clock, not the online opponent's
            if (spectateMode) return;
            if (isBotGame && white != playerIsWhite) return;
            if (onlineMode && white != localIsWhite) return;
            if (white) lowTimeAlertedWhite = true; else lowTimeAlertedBlack = true;
            SoundManager.playSound(SoundManager.SoundType.TEN_SECONDS);
        }

        void startTimer() {
            if (gameOver) return;
            if (isBotGame) return;             // no clock against a bot: take as long as you like
            // Both the bot/online setup path and switchTurn() can reach this. Without
            // stopping the previous one, two Timers tick in parallel and the clock loses
            // two seconds per second.
            if (timer != null) {
                timer.stop();
            }
            timerStarted = true;
            // ticks often, so the last ten seconds can count down in hundredths; the time
            // taken off is the real time since the last tick, so the clock stays exact
            clockTickNanos = System.nanoTime();
            timer = new Timer(CLOCK_TICK_MS, e -> {
                if (gameOver) {
                    ((Timer) e.getSource()).stop();
                    return;
                }
                long nowNs = System.nanoTime();
                long used = (nowNs - clockTickNanos) / 1_000_000L;
                if (used <= 0) return;
                clockTickNanos += used * 1_000_000L;
                boolean white = whitesTurn;
                long before = white ? whiteMs : blackMs;
                long after = com.scaccomatto.core.ChessClock.afterSpending(before, used);
                if (white) whiteMs = after; else blackMs = after;
                if (com.scaccomatto.core.ChessClock.crossed(before, after, LOW_TIME_ALERT_SECONDS * 1000L)) {
                    maybePlayLowTimeAlert(white, LOW_TIME_ALERT_SECONDS);
                }
                refreshClockLabel(white);
                if (after <= 0) handleTimeout(white);
            });
            timer.setCoalesce(true);
            timer.start();
        }
        
        // Called by Board when a move is made
        public void switchTurn() {
            if (gameOver) return;
            settleClock();                  // the mover's clock stops at this exact moment
            whitesTurn = !whitesTurn;
            // a move you played on the board brings the game panel back from Settings
            if (showingSidebarSettings) {
                boolean whiteJustMoved = !whitesTurn;
                boolean yours = isBotGame ? !spectateMode && whiteJustMoved == playerIsWhite
                        : onlineMode ? whiteJustMoved == localIsWhite : true;
                if (yours) SwingUtilities.invokeLater(() -> showSidebarSettings(false));
            }
            
            if (!timerStarted && whiteMs > 0 && blackMs > 0) {
        timerStarted = true;
        startTimer();
    }
            
            // Add increment to the player who just moved
            if (!whitesTurn && incrementSeconds > 0) {
                // White just moved, add increment to white's time
                whiteMs += incrementSeconds * 1000L;
                JLabel whiteLabel = getWhiteClockLabel();
                whiteLabel.setText(formatClock(whiteMs));
            } else if (whitesTurn && incrementSeconds > 0) {
                // Black just moved, add increment to black's time
                blackMs += incrementSeconds * 1000L;
                JLabel blackLabel = getBlackClockLabel();
                blackLabel.setText(formatClock(blackMs));
            }
            if (isBotGame && (spectateMode || isBotTurnToMove())) {
                makeBotMove();
            }
            refreshSpellUI();
            refreshCapturedMaterialUI();
            refreshOpeningTitle();
            updateEvaluationBar();
        }

        /**
         * What a clock shows: under ten seconds it counts in hundredths ("09.87"); above
         * that, whole seconds, rounded up (so it goes 00:11, 00:10, 09.99...). With an
         * increment a clock can go back over ten seconds, and then shows whole seconds again.
         */
        /** Clock text, hundredths in the last ten seconds (see com.scaccomatto.core.ChessClock). */
        String formatClock(long ms) {
            return com.scaccomatto.core.ChessClock.format(ms);
        }

        /** Redraws one side's clock with its time now (and red under 30 seconds). */
        void refreshClockLabel(boolean white) {
            JLabel l = white ? getWhiteClockLabel() : getBlackClockLabel();
            if (l == null) return;
            long ms = white ? whiteMs : blackMs;
            String text = formatClock(ms);
            if (!text.equals(l.getText())) l.setText(text);
            boolean red = ms <= 30_000L && ms > 0;
            l.setForeground(red ? Color.RED : Color.WHITE);
            // a little "uh-oh" each time a clock turns red (again after an increment lifts it)
            boolean wasRed = white ? whiteClockRed : blackClockRed;
            if (red != wasRed) {
                if (white) whiteClockRed = red; else blackClockRed = red;
                if (red && clockSoundIsFor(white)) SoundManager.playExtraSound("clock_red.wav");
            }
        }

        /** Clock sounds are for a person at this screen: not the bot's clock, not the online opponent's. */
        boolean clockSoundIsFor(boolean white) {
            if (!AppSettings.lowTimeAlerts() || spectateMode) return false;
            if (isBotGame && white != playerIsWhite) return false;
            if (onlineMode && white != localIsWhite) return false;
            return true;
        }

        /** Takes the time since the last tick off the side to move, right now. */
        void settleClock() {
            if (timer == null || !timer.isRunning()) return;
            long used = (System.nanoTime() - clockTickNanos) / 1_000_000L;
            if (used <= 0) return;
            clockTickNanos += used * 1_000_000L;
            if (whitesTurn) whiteMs = Math.max(0L, whiteMs - used); else blackMs = Math.max(0L, blackMs - used);
        }

        /**
         * A premove played itself: like chess.com, it still costs a tenth of a second
         * on the clock of the side that made it.
         */
        public void chargePremove(boolean white) {
            if (gameOver || !timerStarted || timer == null || !timer.isRunning()) return;
            long cost = com.scaccomatto.core.ChessClock.PREMOVE_COST_MS;
            if (white) whiteMs = Math.max(0L, whiteMs - cost); else blackMs = Math.max(0L, blackMs - cost);
            refreshClockLabel(white);
            if ((white ? whiteMs : blackMs) <= 0) handleTimeout(white);
        }
        
        public void stopTimer() {
            if (timer != null) {
                timer.stop();
                timer = null;
            }
            timerStarted = false;
            cancelSpellResolutionLock();
        }

    void animateClockPauseOverlay(float target, int durationMs, Runnable done) {
        if (clockOverlayFadeTimer != null) clockOverlayFadeTimer.stop();
        float startAlpha = clockPauseOverlayAlpha;
        long startedAtNanos = System.nanoTime();
        clockOverlayFadeTimer = AnimationTiming.createUiTimer(null);
        clockOverlayFadeTimer.addActionListener(e -> {
            float t = AnimationTiming.progress(startedAtNanos, durationMs);
            float eased = t * t * (3f - 2f * t);
            clockPauseOverlayAlpha = startAlpha + (target - startAlpha) * eased;
            setClockPauseOverlayAlpha(clockPauseOverlayAlpha);
            if (t >= 1f) {
                clockOverlayFadeTimer.stop();
                clockOverlayFadeTimer = null;
                clockPauseOverlayAlpha = target;
                setClockPauseOverlayAlpha(target);
                if (done != null) done.run();
            }
        });
        clockOverlayFadeTimer.start();
    }

    void setClockPauseOverlayAlpha(float alpha) {
        if (topClockLabel instanceof RoundedClockLabel) {
            ((RoundedClockLabel) topClockLabel).setPauseOverlayAlpha(alpha);
        }
        if (bottomClockLabel instanceof RoundedClockLabel) {
            ((RoundedClockLabel) bottomClockLabel).setPauseOverlayAlpha(alpha);
        }
    }

    boolean isTimeControlHotkeyScreenActive() {
        return !gameStarted
            && !onlineMode
            && !isBotGame
            && startGameBtn != null
            && startGameBtn.isVisible()
            && startGameBtn.isEnabled();
    }

    void selectTimePresetByHotkey(int presetIndex) {
        if (!isTimeControlHotkeyScreenActive()) return;
        if (timePresetButtons == null || presetIndex < 0 || presetIndex >= timePresetButtons.size()) return;
        JButton btn = timePresetButtons.get(presetIndex);
        if (btn == null || !btn.isEnabled() || !btn.isVisible()) return;
        Object presetObj = btn.getClientProperty("preset");
        if (!(presetObj instanceof TimePreset)) return;
        selectPreset((TimePreset) presetObj);
        btn.requestFocusInWindow();
    }

    int getSelectedPresetIndex() {
        if (timePresetButtons == null || timePresetButtons.isEmpty() || selectedPreset == null) return -1;
        for (int i = 0; i < timePresetButtons.size(); i++) {
            Object p = timePresetButtons.get(i).getClientProperty("preset");
            if (!(p instanceof TimePreset)) continue;
            TimePreset tp = (TimePreset) p;
            if (tp.initialSeconds == selectedPreset.initialSeconds
                && tp.incrementSeconds == selectedPreset.incrementSeconds
                && tp.display.equals(selectedPreset.display)) {
                return i;
            }
        }
        return -1;
    }

    void navigateTimePresetGrid(int rowDelta, int colDelta) {
        if (gameStarted) return;
        if ((rowDelta == 0 && colDelta == 0) || timePresetButtons == null || timePresetButtons.isEmpty()) return;

        final int cols = 3;
        final int count = timePresetButtons.size();

        int currentIndex = getSelectedPresetIndex();
        if (currentIndex < 0) currentIndex = 0;

        int row = currentIndex / cols;
        int col = currentIndex % cols;

        int nextRow = row + rowDelta;
        int nextCol = col + colDelta;

        int maxRow = (count - 1) / cols;
        if (nextRow < 0) nextRow = 0;
        if (nextRow > maxRow) nextRow = maxRow;
        if (nextCol < 0) nextCol = 0;
        if (nextCol >= cols) nextCol = cols - 1;

        int nextIndex = nextRow * cols + nextCol;
        if (nextIndex >= count) {
            nextIndex = count - 1;
        }

        JButton nextBtn = timePresetButtons.get(nextIndex);
        if (nextBtn != null && nextBtn.isEnabled()) {
            nextBtn.doClick();
        }
    }

    JPanel createPresetSection(String title, TimePreset[] presets, int iconKind) {
        JPanel section = new JPanel();
        section.setOpaque(false);
        section.setLayout(new BoxLayout(section, BoxLayout.Y_AXIS));
        section.setAlignmentX(Component.LEFT_ALIGNMENT);
        section.setBorder(BorderFactory.createEmptyBorder(AnalysisTheme.k(4), 0, AnalysisTheme.k(12), 0));
        section.add(TimeControlPicker.heading(iconKind, title));
        section.add(Box.createVerticalStrut(AnalysisTheme.k(9)));

        int gap = AnalysisTheme.k(10);
        int chipH = AnalysisTheme.k(64);
        int rows = (presets.length + 2) / 3;
        JPanel grid = new JPanel(new GridLayout(rows, 3, gap, gap));
        grid.setOpaque(false);
        grid.setAlignmentX(Component.LEFT_ALIGNMENT);
        grid.setPreferredSize(new Dimension(TIME_CONTROL_WIDTH, rows * chipH + (rows - 1) * gap));
        grid.setMaximumSize(new Dimension(Integer.MAX_VALUE, rows * chipH + (rows - 1) * gap));
        for (int i = 0; i < rows * 3; i++) {
            if (i < presets.length) {
                grid.add(createPresetButton(presets[i]));
            } else {
                JPanel filler = new JPanel();
                filler.setOpaque(false);
                grid.add(filler);
            }
        }
        section.add(grid);
        return section;
    }

    JButton createPresetButton(TimePreset preset) {
        TimeControlPicker.Chip btn = new TimeControlPicker.Chip(
                compactPresetLabel(preset).toUpperCase(), () -> isSamePreset(selectedPreset, preset));
        btn.putClientProperty("preset", preset);
        btn.addActionListener(e -> selectPreset(preset));
        timePresetButtons.add(btn);
        return btn;
    }

    String compactPresetLabel(TimePreset preset) {
        int idx = preset.display.lastIndexOf(" (");
        return idx > 0 ? preset.display.substring(0, idx) : preset.display;
    }

    void updatePresetButtonStyles() {
        for (JButton b : timePresetButtons) {
            if (b instanceof TimeControlPicker.Chip) ((TimeControlPicker.Chip) b).refresh(true);
            else b.repaint();
        }
        for (JButton b : quickPresetButtons) {
            if (b instanceof TimeControlPicker.Chip) ((TimeControlPicker.Chip) b).refresh(true);
        }
    }

    void updateTimeControlPanelSize() {
        if (timeControlPanel == null) return;
        int selectHeight = timeSelectBtn == null ? 0 : timeSelectBtn.getPreferredSize().height;
        int detailsHeight = timeDetailsHostPanel == null
                ? 0
                : timeDetailsHostPanel.getPreferredSize().height;
        int startHeight = startGameBtn == null || !startGameBtn.isVisible()
                ? 0 : startGameBtn.getPreferredSize().height;
        Insets insets = timeControlPanel.getInsets();
        int requiredHeight = selectHeight + detailsHeight + 14 + startHeight
                + insets.top + insets.bottom;
        int preferredWidth = Math.max(
                MIN_TIME_CONTROL_WIDTH,
                timeSelectBtn == null ? TIME_CONTROL_WIDTH
                        : timeSelectBtn.getPreferredSize().width);
        timeControlPanel.setPreferredSize(new Dimension(preferredWidth, requiredHeight));
        timeControlPanel.setMinimumSize(new Dimension(MIN_TIME_CONTROL_WIDTH, requiredHeight));
    }

    void selectPreset(TimePreset preset) {
        if (gameStarted) return; // don't allow changing mid-game for now
        selectedPreset = preset;

        if (timeSelectBtn != null) {
            timeSelectBtn.setText(selectedPreset.display);
            timeSelectBtn.repaint();
        }
        updatePresetButtonStyles();

        applyTimeControl(selectedPreset.initialSeconds, selectedPreset.incrementSeconds);
    }

    void applyTimeControl(int initialSeconds, int increment) {
        stopTimer();

        whiteMs = initialSeconds * 1000L;
        blackMs = initialSeconds * 1000L;
        this.incrementSeconds = increment;
        this.whitesTurn = true;

        // Reset clock label colors/text
        topClockLabel.setForeground(Color.WHITE);
        bottomClockLabel.setForeground(Color.WHITE);
        topClockLabel.setText(formatClock(blackMs));
        bottomClockLabel.setText(formatClock(whiteMs));
        fitClocksTo(initialSeconds);
    }

    /** Hour- and day-long games show longer times ("1:05:09", "4d 23h"): the clocks get wider. */
    void fitClocksTo(int initialSeconds) {
        int w = initialSeconds >= 3600 ? 196 : 156;
        for (JLabel l : new JLabel[] {topClockLabel, bottomClockLabel}) {
            if (l == null || l.getPreferredSize().width == w) continue;
            Dimension d = new Dimension(w, 62);
            l.setMinimumSize(d);
            l.setPreferredSize(d);
            l.setMaximumSize(d);
            if (l.getParent() != null) { l.getParent().revalidate(); l.getParent().repaint(); }
        }
    }

    /** Start Game: the time control folds up (shrinks and fades) and the moves list rises into its place. */
    void collapseTimeControlPanel() {
        finishTimePanelGhost();
        if (centerColumnPanel == null || timeControlPanel == null) return;
        int w = timeControlPanel.getWidth(), h = timeControlPanel.getHeight();
        if (!timeControlPanel.isShowing() || w <= 0 || h <= 0) {
            centerColumnPanel.remove(timeControlPanel);
            return;
        }
        java.awt.image.BufferedImage pic = pictureOf(timeControlPanel, w, h, 8);
        centerColumnPanel.remove(timeControlPanel);
        TimePanelGhost ghost = new TimePanelGhost(pic, false, () -> { });
        timePanelGhost = ghost;
        centerColumnPanel.add(ghost, timePanelGhostGbc());
        centerColumnPanel.revalidate();
        ghost.start();
    }

    /** Reset: the time control unfolds again (grows and fades in), then the real one takes over. */
    void expandTimeControlPanel() {
        finishTimePanelGhost();
        if (centerColumnPanel == null || timeControlPanel == null) return;
        int colW = centerColumnPanel.getWidth();
        if (!centerColumnPanel.isShowing() || colW <= 20) {
            centerColumnPanel.add(timeControlPanel, timeControlPanelGbc());
            return;
        }
        int w = Math.max(1, colW - 12);
        timeControlPanel.setVisible(true);
        Dimension pref = timeControlPanel.getPreferredSize();
        int h = Math.max(1, pref.height);
        timeControlPanel.setSize(w, h);
        layoutTree(timeControlPanel);
        java.awt.image.BufferedImage pic = pictureOf(timeControlPanel, w, h, 8);
        TimePanelGhost ghost = new TimePanelGhost(pic, true, () -> {
            if (timeControlPanel.getParent() == null && !gameStarted) {
                centerColumnPanel.add(timeControlPanel, timeControlPanelGbc());
            }
        });
        timePanelGhost = ghost;
        centerColumnPanel.add(ghost, timePanelGhostGbc());
        centerColumnPanel.revalidate();
        ghost.start();
    }
}
