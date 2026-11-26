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
import com.scaccomatto.logic.Review;

/**
 * The game board's effects and animations: explosions, confetti, check flashes, the
 * end-of-game badges, arrows, rings, piece animations and their timers.
 */
abstract class BoardEffects extends BoardRules {      // the running fade's length

    void animateLockWash(float target) {
        if (target == lockWashTarget) return;
        lockWashTarget = target;
        if (!isShowing()) {                 // not on screen yet: no point animating
            if (lockWashTimer != null) lockWashTimer.stop();
            lockWash = target;
            return;
        }
        lockWashFrom = lockWash;
        lockWashStart = System.nanoTime();
        lockWashDur = lockWashMs > 0 ? lockWashMs : LOCK_WASH_MS;
        if (lockWashTimer == null) {
            lockWashTimer = new Timer(12, e -> {
                double t = Math.min(1.0, (System.nanoTime() - lockWashStart) / 1_000_000.0 / Math.max(1, lockWashDur));
                double eased = (1.0 - Math.cos(Math.PI * t)) / 2.0;
                lockWash = (float) (lockWashFrom + (lockWashTarget - lockWashFrom) * eased);
                repaint();
                if (t >= 1.0) {
                    lockWash = lockWashTarget;
                    ((Timer) e.getSource()).stop();
                }
            });
            lockWashTimer.setCoalesce(true);
        }
        lockWashTimer.restart();
    }

    void ensureGlobalFxRepaintTimerRunning() {
        if (globalFxRepaintTimer == null) {
            globalFxRepaintTimer = new Timer(GLOBAL_FX_REPAINT_DELAY_MS, e -> {
                if (isShowing() && hasActiveVisualEffects()) repaint();
            });
        }
        if (!globalFxRepaintTimer.isRunning()) {
            globalFxRepaintTimer.start();
        }
    }

    boolean hasActiveVisualEffects() {
        return !atomicExplosionFx.isEmpty()
            || !fireballImpactFx.isEmpty()
            || !shieldVisualFx.isEmpty()
            || !freezeVisualFx.isEmpty()
            || !pieceExplosionFx.isEmpty()
            || endermanPickupFxStartedAtMs >= 0L
            || endermanPhasePoofStartedAtMs >= 0L
            || endermanOverlayFadeStartedAtMs >= 0L
            || pendingEndermanPiecePick
            || !particles.isEmpty()
            || animPiece != null
            || animRook != null
            || selectedPiece != null
            || dragging
            || duckDragging
            || isDuckPlacementAnimating()
            || (fogAnimationTimer != null && fogAnimationTimer.isRunning())
            || (checkFlashTimer != null && checkFlashTimer.isRunning())
            || (confettiTimer != null && confettiTimer.isRunning())
            || (poopSpawnTimer != null && poopSpawnTimer.isRunning())
            || (rebursterTimer != null && rebursterTimer.isRunning());
    }

    void ensureSquareColorTransitionTimer() {
        if (squareColorTransitionTimer == null) {
            squareColorTransitionTimer = new Timer(AnimationTiming.FRAME_DELAY_MS, e -> {
                repaint();
                if (!hasActiveSquareColorTransition()) {
                    ((Timer) e.getSource()).stop();
                }
            });
        }
        if (!squareColorTransitionTimer.isRunning()) {
            squareColorTransitionTimer.start();
        }
    }

    Color animateSquareColor(int row, int col, Color target, boolean immediate) {
        long now = System.currentTimeMillis();
        Color rendered = renderedSquareColors[row][col];
        Color oldTarget = squareColorTargets[row][col];

        if (rendered == null || immediate) {
            renderedSquareColors[row][col] = target;
            squareColorStarts[row][col] = target;
            squareColorTargets[row][col] = target;
            squareColorStartedAt[row][col] = now;
            return target;
        }

        if (oldTarget == null || !oldTarget.equals(target)) {
            Color quickStart = blendColor(rendered, target, 0.25f);
            squareColorStarts[row][col] = quickStart;
            squareColorTargets[row][col] = target;
            squareColorStartedAt[row][col] = now;
            renderedSquareColors[row][col] = quickStart;
            ensureSquareColorTransitionTimer();
            return quickStart;
        }

        float t = (now - squareColorStartedAt[row][col]) / (float) SQUARE_COLOR_TRANSITION_MS;
        if (t >= 1f) {
            renderedSquareColors[row][col] = target;
            return target;
        }
        float eased = 1f - (float) Math.pow(1f - Math.max(0f, t), 3);
        Color color = blendColor(squareColorStarts[row][col], target, eased);
        renderedSquareColors[row][col] = color;
        return color;
    }

    public void setNavigationAnimationMs(int ms) { navStepMs = Math.max(0, ms); }

    public boolean isAnimatingMove() { return animating; }

    public void setAnimationSpeed(String speed) {
        animationsEnabled = AppSettings.animateMoves();   // Settings > Board & pieces > Animate moves
        // a glide long enough to be seen as one smooth motion (it used to be 28-170 ms: just
        // 2-10 frames, which read as a jump)
        if ("Slow".equals(speed)) {
            moveAnimationSteps = 26;
            moveAnimationDelayMs = 10;      // 260 ms
        } else if ("Fast".equals(speed)) {
            moveAnimationSteps = 12;
            moveAnimationDelayMs = 10;      // 120 ms
        } else {
            moveAnimationSteps = 18;
            moveAnimationDelayMs = 10;      // 180 ms
        }
    }

    void updateThreeCheckRingTimer() {
        if (isThreeCheckMode() && inputEnabled && !hasThreeCheckWinner()) {
            startThreeCheckRingTimer();
        } else {
            stopThreeCheckRingTimer();
        }
    }

    void startThreeCheckRingTimer() {
        if (threeCheckRingTimer == null) {
            // each frame only the small squares round the two kings are redrawn (it used to
            // redraw the whole board, and the layer over it, every frame)
            threeCheckRingTimer = new Timer(THREE_CHECK_RING_TIMER_DELAY_MS, e -> repaintRingAreas());
            threeCheckRingTimer.setCoalesce(true);
        }
        if (!threeCheckRingTimer.isRunning()) {
            threeCheckRingTimer.start();
        }
    }

    void stopThreeCheckRingTimer() {
        if (threeCheckRingTimer != null) {
            threeCheckRingTimer.stop();
        }
        repaintRingAreas();                 // wipes the last ring away (nothing is drawn now)
        if (ringOverlay != null) ringOverlay.repaint();
    }

    /** Redraws just the ring areas (this frame's and last frame's, so nothing is left behind). */
    void repaintRingAreas() {
        java.util.List<Rectangle> now = ringAreasNow();
        java.util.List<Rectangle> all = new java.util.ArrayList<>(ringAreasLast);
        all.addAll(now);
        ringAreasLast.clear();
        ringAreasLast.addAll(now);
        if (all.isEmpty() || !isShowing()) return;
        double k = renderScale();
        boolean onLayer = ensureRingOverlay();
        if (onLayer) placeRingOverlay();
        Point o = onLayer ? SwingUtilities.convertPoint(this, 0, 0, ringOverlay) : new Point(0, 0);
        JComponent target = onLayer ? ringOverlay : this;
        for (Rectangle r : all) {
            int x = (int) Math.floor(r.x * k) + o.x - 2, y = (int) Math.floor(r.y * k) + o.y - 2;
            int w = (int) Math.ceil(r.width * k) + 4, h = (int) Math.ceil(r.height * k) + 4;
            target.repaint(x, y, w, h);
        }
    }

    /** Puts the ring layer in place when the board is in a window; false if it can't be (then rings draw on the board). */
    boolean ensureRingOverlay() {
        if (!isThreeCheckMode()) return false;
        JRootPane root = SwingUtilities.getRootPane(this);
        if (root == null || !isShowing()) return ringOverlay != null && ringOverlay.getParent() != null;
        JLayeredPane layers = root.getLayeredPane();
        if (ringOverlay == null) ringOverlay = new RingOverlay();
        if (ringOverlay.getParent() != layers) {
            if (ringOverlay.getParent() != null) ringOverlay.getParent().remove(ringOverlay);
            layers.add(ringOverlay, JLayeredPane.PALETTE_LAYER);
            placeRingOverlay();
        }
        return true;
    }

    /** The board's area plus room for a ring around an edge king. */
    void placeRingOverlay() {
        if (ringOverlay == null || ringOverlay.getParent() == null) return;
        Container layers = ringOverlay.getParent();
        if (!isShowing()) { ringOverlay.setVisible(false); return; }
        Rectangle r = SwingUtilities.convertRectangle(getParent(), getBounds(), layers);
        int margin = (int) Math.ceil(SQUARE_SIZE * renderScale() * (THREE_CHECK_RING_MAX_RADIUS_SQ + 0.3f));
        r.grow(margin, margin);
        r = r.intersection(new Rectangle(0, 0, layers.getWidth(), layers.getHeight()));
        if (!r.equals(ringOverlay.getBounds())) ringOverlay.setBounds(r);
        if (!ringOverlay.isVisible()) ringOverlay.setVisible(true);
    }

    void clearCheckFlashState() {
        checkFlashKingRow = -1;
        checkFlashKingCol = -1;
        checkFlashStep = -1;
        checkFlashPrimaryColor = null;
        checkFlashFinalColor = null;
    }

    void stopCheckFlashTimer() {
        if (checkFlashTimer != null) {
            checkFlashTimer.stop();
            checkFlashTimer = null;
        }
    }

    void startCheckFlashSequence(int kingRow, int kingCol, Color primary, Color fin) {
        stopCheckFlashTimer();
        checkFlashKingRow = kingRow;
        checkFlashKingCol = kingCol;
        checkFlashPrimaryColor = primary;
        checkFlashFinalColor = fin;
        checkFlashStep = 0; // primary -> off -> primary -> final
        repaint();

        checkFlashTimer = new Timer(160, null);
        checkFlashTimer.addActionListener(e -> {
            checkFlashStep++;
            if (checkFlashStep > 3) {
                stopCheckFlashTimer();
                clearCheckFlashState();
            }
            repaint();
        });
        checkFlashTimer.start();
    }

    Color getCheckFlashColor() {
        if (checkFlashStep == 0 || checkFlashStep == 2) return checkFlashPrimaryColor;
        if (checkFlashStep == 3) return checkFlashFinalColor;
        return null; // off-step
    }

    void startFogAnimation() {
        ensureFogTexture();
        if (fogAnimationTimer == null) {
            fogAnimationTimer = new Timer(AnimationTiming.FRAME_DELAY_MS, e -> {
                long nowNanos = System.nanoTime();
                double elapsedSeconds = fogLastFrameNanos == 0L
                        ? AnimationTiming.FRAME_DELAY_MS / 1000.0
                        : Math.min(0.05, (nowNanos - fogLastFrameNanos) / 1_000_000_000.0);
                fogLastFrameNanos = nowNanos;
                fogPhaseX += 20.0 * elapsedSeconds;
                fogPhaseY += 8.75 * elapsedSeconds;
                if (fogPhaseX > 100000) fogPhaseX = 0.0;
                if (fogPhaseY > 100000) fogPhaseY = 0.0;
                if (fogRippleActive
                        && System.currentTimeMillis() - fogRippleStartedAtMs
                                >= FOG_RIPPLE_CHARGE_MS + FOG_RIPPLE_DURATION_MS) {
                    fogRippleActive = false;
                }
                advanceFogTransition();
                repaint();
                if (!fogRippleActive && fogTargetAlpha <= 0.0f && fogVisualAlpha <= 0.001f) {
                    stopFogAnimation();
                }
            });
            fogAnimationTimer.setCoalesce(true);
            fogAnimationTimer.setInitialDelay(0);
        }
        if (!fogAnimationTimer.isRunning()) {
            fogLastFrameNanos = System.nanoTime();
            fogAnimationTimer.start();
        }
    }

    void stopFogAnimation() {
        if (fogAnimationTimer != null) {
            fogAnimationTimer.stop();
        }
        fogLastFrameNanos = 0L;
    }

    void advanceFogTransition() {
        if (Math.abs(fogVisualAlpha - fogTargetAlpha) < 0.001f) {
            fogVisualAlpha = fogTargetAlpha;
            return;
        }
        if (fogVisualAlpha < fogTargetAlpha) {
            fogVisualAlpha = Math.min(fogTargetAlpha, fogVisualAlpha + FOG_FADE_STEP);
        } else {
            fogVisualAlpha = Math.max(fogTargetAlpha, fogVisualAlpha - FOG_FADE_STEP);
        }
    }

    void updateFogTransitionTarget(boolean viewerIsWhite) {
        // Fog of War: once the game is over the fog fades away and both sides see everything
        boolean fogRulesActive = fogOfWarLive() || isSpellFogActiveForViewer(viewerIsWhite);
        fogTargetAlpha = fogRulesActive ? 1.0f : 0.0f;
        if (fogTargetAlpha > 0.0f || fogVisualAlpha > 0.001f) {
            startFogAnimation();
        } else {
            stopFogAnimation();
        }
    }

    long getTotalPieceExplosionDurationMs() {
        return PIECE_PRE_EXPLOSION_MS + PIECE_SHATTER_MS;
    }

    void startPieceExplosionFx(Piece piece, int row, int col) {
        startPieceExplosionFx(piece, row, col, DEFAULT_PIECE_EXPLOSION_SOUND);
    }

    void startPieceExplosionFx(Piece piece, int row, int col, String shatterSoundFile) {
        if (piece == null || !inBounds(row, col)) return;
        PieceExplosionFx fx = new PieceExplosionFx();
        fx.piece = piece;
        fx.row = row;
        fx.col = col;
        fx.startMs = System.currentTimeMillis();
        fx.preDurationMs = PIECE_PRE_EXPLOSION_MS;
        fx.shatterDurationMs = PIECE_SHATTER_MS;
        fx.shatterStartMs = fx.startMs + fx.preDurationMs;
        fx.shakeSeed = System.nanoTime() ^ (((long) row) << 16) ^ col;
        fx.shatterSoundFile = (shatterSoundFile == null) ? DEFAULT_PIECE_EXPLOSION_SOUND : shatterSoundFile.trim();
        fx.pieceSprite = createPieceSprite(piece);
        fx.shards = buildPieceShards(fx.pieceSprite);
        pieceExplosionFx.add(fx);
        ensureExplosionFxTimerRunning();
    }

    void playPieceExplosionSound(PieceExplosionFx fx) {
        SoundManager.SoundHandle handle = SoundManager.playExtraSound(fx.shatterSoundFile);
        if (handle == null && !DEFAULT_PIECE_EXPLOSION_SOUND.equals(fx.shatterSoundFile)) {
            SoundManager.playExtraSound(DEFAULT_PIECE_EXPLOSION_SOUND);
        }
    }

    public void prestartFireballPlaneSound() {
        fireballPlaneSoundPrestarted = true;
        playSpellChessSoundAsync(
                SPELL_CHESS_PLANE_SOUND,
                1.0f,
                SPELL_CHESS_SOUND_FADE_IN_MS);
    }

    void scheduleSpellChessNukeSound(int delayMs) {
        Timer timer = new Timer(Math.max(0, delayMs), e -> {
            scheduledSpellSoundTimers.remove((Timer) e.getSource());
            playSpellChessSoundAsync(SPELL_CHESS_NUKE_SOUND, 1.0f, 0);
            Timer stopCrashTimer = new Timer(SPELL_CHESS_CRASH_STOP_AFTER_NUKE_MS, stopEvent -> {
                scheduledSpellSoundTimers.remove((Timer) stopEvent.getSource());
                SoundManager.stopSound(spellChessCrashSoundHandle);
                spellChessCrashSoundHandle = null;
            });
            stopCrashTimer.setRepeats(false);
            scheduledSpellSoundTimers.add(stopCrashTimer);
            stopCrashTimer.start();
        });
        timer.setRepeats(false);
        scheduledSpellSoundTimers.add(timer);
        timer.start();
    }

    public void startFireballImpactFx(int row, int col) {
        startFireballImpactFx(row, col, null);
    }

    public void startFireballImpactFx(int row, int col, Piece victimPiece) {
        boolean casterWhite = (victimPiece != null) ? !victimPiece.isWhite() : whiteTurn;
        startFireballImpactFx(row, col, victimPiece, casterWhite);
    }

    public void startFireballImpactFx(int row, int col, Piece victimPiece, boolean casterWhite) {
        if (deferSpellVisualEffects) {
            PendingFireballVictim pending = new PendingFireballVictim(victimPiece, row, col);
            pendingFireballVictims.add(pending);
            deferSpellVisualEffect(() -> {
                pendingFireballVictims.remove(pending);
                startFireballImpactFx(row, col, victimPiece, casterWhite);
            });
            return;
        }
        if (!inBounds(row, col)) return;
        ensureFireballMissileFrames();
        ensureFireballImpactFlashSprite();
        ensureFireballSmokeSprite();
        ensureBomberShadowSilhouetteSprite();
        warmSmokeTintCache();

        boolean shadowTopToBottom = isSideDisplayedAtTop(casterWhite);
        long scaledFireballDurationMs = Math.max(
            1L,
            Math.round(FIREBALL_OVERLAY_DURATION_MS / Math.max(0.01f, FIREBALL_TRAVEL_SPEED_SCALE))
        );
        fireballImpactFx.add(new FireballImpactFx(
            row,
            col,
            System.currentTimeMillis() + FIREBALL_START_DELAY_MS + SPELL_CHESS_NUKE_VISUAL_DELAY_MS,
            scaledFireballDurationMs,
            victimPiece,
            shadowTopToBottom
        ));
        ensureExplosionFxTimerRunning();

        float nukeImpactT = Math.max(
            0.05f,
            Math.min(FIREBALL_IMPACT_T, FIREBALL_IMPACT_T / Math.max(0.01f, FIREBALL_NUKE_TRAVEL_BOOST))
        );
        int impactDelayMs = FIREBALL_START_DELAY_MS + Math.round(scaledFireballDurationMs * nukeImpactT);
        int cloudDelayMs = impactDelayMs + SPELL_CHESS_NUKE_VISUAL_DELAY_MS + (int) FIREBALL_SMOKE_DELAY_MS;
        if (fireballPlaneSoundPrestarted) {
            fireballPlaneSoundPrestarted = false;
        } else {
            scheduleSpellChessSound(
                    SPELL_CHESS_PLANE_SOUND,
                    SPELL_CHESS_PLANE_SOUND_DELAY_MS,
                    1.0f,
                    SPELL_CHESS_SOUND_FADE_IN_MS);
        }
        scheduleSpellChessCrashSound(SPELL_CHESS_CRASH_SOUND_DELAY_MS);
        scheduleSpellChessNukeSound(cloudDelayMs);
    }

    void startAtomicNukeFx(int row, int col) {
        if (!inBounds(row, col)) return;
        ensureFireballImpactFlashSprite();
        ensureFireballSmokeSprite();
        warmSmokeTintCache();
        long durationMs = Math.max(1L,
                Math.round(FIREBALL_OVERLAY_DURATION_MS / Math.max(0.01f, FIREBALL_TRAVEL_SPEED_SCALE)));
        float nukeImpactT = Math.max(0.05f,
                Math.min(FIREBALL_IMPACT_T, FIREBALL_IMPACT_T / Math.max(0.01f, FIREBALL_NUKE_TRAVEL_BOOST)));
        long impactMs = Math.round(durationMs * nukeImpactT);
        // started "impactMs ago", so the very first frame is the impact
        FireballImpactFx fx = new FireballImpactFx(row, col, System.currentTimeMillis() - impactMs,
                durationMs, null, false);
        fx.noPlane = true;
        fx.cloudScale = ATOMIC_CLOUD_SCALE;
        fx.flashScale = ATOMIC_FLASH_SCALE;
        fireballImpactFx.add(fx);
        ensureExplosionFxTimerRunning();
    }

    void startBomberCloudFx(int row, int col) {
        if (!inBounds(row, col)) return;
        ensureFireballSmokeSprite();
        warmSmokeTintCache();
        FireballImpactFx fx = new FireballImpactFx(
                row,
                col,
                System.currentTimeMillis(),
                1L,
                null,
                false);
        fx.cloudOnly = true;
        fx.cloudScale = 0.72f;
        fireballImpactFx.add(fx);
        ensureExplosionFxTimerRunning();
        playSpellChessSoundAsync(SPELL_CHESS_NUKE_SOUND, 0.75f, 0);
    }

    long getExplosionDurationMs() {
        // Compensate for 60 FPS frame rate by doubling duration to maintain animation speed
        return Math.max(EXPLOSION_FRAME_MS, (long) explosionOverlayFrames.size() * EXPLOSION_FRAME_MS * 2);
    }

    void ensureExplosionOverlayFramesLoaded() {
        if (explosionOverlayFramesLoaded) return;
        explosionOverlayFramesLoaded = true;
        explosionOverlayFrames.clear();
        explosionOverlayMaxAspectRatio = 1.0;

        String[] frameDirs = new String[] {
            "src/assets/extras/frames",
            "assets/extras/frames",
            "frames"
        };

        for (String dirPath : frameDirs) {
            try {
                File dir = new File(dirPath);
                if (!dir.exists() || !dir.isDirectory()) continue;
                File[] pngFiles = dir.listFiles(f -> f.isFile() && f.getName().toLowerCase().endsWith(".png"));
                if (pngFiles == null || pngFiles.length == 0) continue;
                Arrays.sort(pngFiles, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
                int targetCount = Math.min(MAX_EXPLOSION_OVERLAY_FRAMES, pngFiles.length);
                int step = Math.max(1, (int) Math.ceil(pngFiles.length / (double) targetCount));
                for (int i = 0; i < pngFiles.length && explosionOverlayFrames.size() < targetCount; i += step) {
                    File png = pngFiles[i];
                    BufferedImage img = ImageIO.read(png);
                    if (img != null) {
                        img = downscaleExplosionFrameIfNeeded(img);
                        explosionOverlayFrames.add(img);
                        if (img.getHeight() > 0) {
                            double aspect = img.getWidth() / (double) img.getHeight();
                            if (aspect > explosionOverlayMaxAspectRatio) {
                                explosionOverlayMaxAspectRatio = aspect;
                            }
                        }
                    }
                }
                if (!explosionOverlayFrames.isEmpty()) return;
            } catch (Exception ignored) {
            }
        }
    }

    BufferedImage downscaleExplosionFrameIfNeeded(BufferedImage src) {
        int w = src.getWidth();
        int h = src.getHeight();
        int maxEdge = Math.max(w, h);
        if (maxEdge <= MAX_EXPLOSION_FRAME_EDGE) return src;

        double scale = MAX_EXPLOSION_FRAME_EDGE / (double) maxEdge;
        int nw = Math.max(1, (int) Math.round(w * scale));
        int nh = Math.max(1, (int) Math.round(h * scale));
        BufferedImage resized = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = resized.createGraphics();
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g2.drawImage(src, 0, 0, nw, nh, null);
        g2.dispose();
        return resized;
    }

    void addShieldFx(Piece piece, int row, int col, boolean fadeIn) {
        shieldVisualFx.removeIf(fx -> fx.piece == piece);
        shieldVisualFx.add(new ShieldVisualFx(piece, row, col, System.currentTimeMillis(), SHIELD_FADE_MS, fadeIn));
        ensureExplosionFxTimerRunning();
    }

    void addFreezeFx(Piece piece, int row, int col, boolean fadeIn) {
        freezeVisualFx.removeIf(fx -> fx.piece == piece);
        freezeVisualFx.add(new FreezeVisualFx(piece, row, col, System.currentTimeMillis(), FREEZE_FADE_MS, fadeIn));
        ensureExplosionFxTimerRunning();
    }

    void ensureExplosionFxTimerRunning() {
        if (atomicExplosionTimer == null) {
            atomicExplosionTimer = new Timer(FX_TIMER_DELAY_MS, e -> {
                long t = System.currentTimeMillis();
                atomicExplosionFx.removeIf(fx -> t - fx.startMs > fx.durationMs);
                fireballImpactFx.removeIf(fx -> t - fx.startMs > getFireballImpactFxLifetimeMs(fx));
                if (!fireballImpactFx.isEmpty()) {
                    ensureFireballOverlayPanel();
                }
                // Clear cached overlay buffer when all effects are done
                if (fireballImpactFx.isEmpty()) {
                    cachedImpactOverlay = null;
                    cachedImpactBlurOverlay = null;
                    cachedImpactBlurOp = null;
                    cachedOverlayWidth = -1;
                    cachedOverlayHeight = -1;
                }
                shieldVisualFx.removeIf(fx -> t - fx.startMs > fx.durationMs);
                freezeVisualFx.removeIf(fx -> t - fx.startMs > fx.durationMs);
                freezeBurstFx.removeIf(fx -> t - fx.startMs > FREEZE_BURST_MS);
                urielResurrectionFx.removeIf(fx -> t - fx.startMs > fx.durationMs);
                for (PieceExplosionFx fx : pieceExplosionFx) {
                    if (!fx.shatterStarted && t - fx.startMs >= fx.preDurationMs) {
                        fx.shatterStarted = true;
                        fx.shatterStartMs = t;
                        fx.shatterSprite = createGlowingShatterSprite(fx.pieceSprite);
                        fx.shards = buildPieceShards(fx.shatterSprite != null ? fx.shatterSprite : fx.pieceSprite);
                        if (inBounds(fx.row, fx.col) && board[fx.row][fx.col] == fx.piece) {
                            board[fx.row][fx.col] = null;
                        }
                        if (!fx.shatterSoundFile.isEmpty()) {
                            playPieceExplosionSound(fx);
                        }
                    }
                }
                pieceExplosionFx.removeIf(fx -> {
                    if (!fx.shatterStarted) return false;
                    long totalMs = fx.shatterDurationMs + PIECE_POST_DARK_HOLD_MS + PIECE_POST_DARK_FADE_MS;
                    return t - fx.shatterStartMs > totalMs;
                });

                boolean boardRepaintNeeded = !atomicExplosionFx.isEmpty()
                        || !shieldVisualFx.isEmpty()
                        || !freezeVisualFx.isEmpty()
                        || !freezeBurstFx.isEmpty()
                        || !urielResurrectionFx.isEmpty()
                        || !pieceExplosionFx.isEmpty()
                        || hasActiveFireballBoardShake(t);
                Rectangle currentBounds = boardRepaintNeeded ? getCurrentExplosionBounds(false) : null;
                Rectangle dirty = unionRect(lastExplosionDirtyBounds, currentBounds);
                if (boardRepaintNeeded) {
                    if (dirty != null) {
                        repaint(dirty.x, dirty.y, dirty.width, dirty.height);
                    } else {
                        repaint();
                    }
                }
                if (fireballOverlayPanel != null) {
                    JLayeredPane layered = fireballOverlayLayer;
                    if (layered != null) {
                        fireballOverlayPanel.setBounds(0, 0, layered.getWidth(), layered.getHeight());
                    }
                    Point boardOrigin = SwingUtilities.convertPoint(this, new Point(0, 0), fireballOverlayPanel);
                    int boardPixels = Math.max(1, (int) Math.round(BOARD_SIZE * renderScale()));
                    fireballOverlayPanel.repaint(boardOrigin.x, boardOrigin.y, boardPixels, boardPixels);
                }
                lastExplosionDirtyBounds = currentBounds;
                // the layer over the board's edge shows the cloud past the border: it follows
                // every frame (and is wiped once the blast is over), even when the board
                // itself doesn't need redrawing
                refreshBadgeOverlay();

                if (atomicExplosionFx.isEmpty() && fireballImpactFx.isEmpty() && shieldVisualFx.isEmpty()
                        && freezeVisualFx.isEmpty() && freezeBurstFx.isEmpty()
                        && urielResurrectionFx.isEmpty() && pieceExplosionFx.isEmpty()) {
                    atomicExplosionTimer.stop();
                    lastExplosionDirtyBounds = null;
                    if (fireballOverlayPanel != null && fireballOverlayLayer != null) {
                        fireballOverlayLayer.remove(fireballOverlayPanel);
                        fireballOverlayPanel = null;
                        fireballOverlayLayer.revalidate();
                        fireballOverlayLayer.repaint();
                        fireballOverlayLayer = null;
                    }
                }
            });
            atomicExplosionTimer.setCoalesce(true);
        }
        if (!atomicExplosionTimer.isRunning()) {
            atomicExplosionTimer.start();
        }
    }

    long getFireballImpactFxLifetimeMs(FireballImpactFx fx) {
        if (fx.cloudOnly) return getFireballSmokeTotalDurationMs();
        long impactMs = Math.round(fx.durationMs * Math.max(0.05f, Math.min(FIREBALL_IMPACT_T, FIREBALL_IMPACT_T / Math.max(0.01f, FIREBALL_NUKE_TRAVEL_BOOST))));
        long shadowDurationMs = Math.max(
            1L,
            Math.round(FIREBALL_OVERLAY_DURATION_MS / Math.max(0.01f, FIREBALL_BASE_TRAVEL_SPEED_SCALE * FIREBALL_BOMBER_SPEED_MULT))
        );
        long vignetteEndMs = impactMs + getFireballSmokeTotalDurationMs();
        long flashEndMs = impactMs + FIREBALL_IMPACT_FLASH_DURATION_MS;
        return Math.max(Math.max(fx.durationMs, shadowDurationMs), Math.max(vignetteEndMs, flashEndMs));
    }

    long getFireballSmokeTotalDurationMs() {
        return Math.max(FIREBALL_SMOKE_DURATION_MS, FIREBALL_SMALL_SMOKE_DURATION_MS);
    }

    Rectangle getCurrentExplosionBounds(boolean includeFireball) {
        Rectangle out = null;
        for (AtomicExplosionFx fx : atomicExplosionFx) {
            out = unionRect(out, getAtomicFxBounds(fx));
        }
        if (includeFireball) {
            for (FireballImpactFx fx : fireballImpactFx) {
                out = unionRect(out, getFireballFxBounds(fx));
            }
        }
        for (ShieldVisualFx fx : shieldVisualFx) {
            out = unionRect(out, getShieldFxBounds(fx));
        }
        for (FreezeVisualFx fx : freezeVisualFx) {
            out = unionRect(out, getFreezeFxBounds(fx));
        }
        for (UrielResurrectionFx fx : urielResurrectionFx) {
            out = unionRect(out, new Rectangle(0, 0, BOARD_SIZE, BOARD_SIZE));
        }
        for (PieceExplosionFx fx : pieceExplosionFx) {
            out = unionRect(out, getPieceExplosionFxBounds(fx));
        }
        return out;
    }

    Rectangle getAtomicFxBounds(AtomicExplosionFx fx) {
        int dc = boardFlipped ? (7 - fx.centerCol) : fx.centerCol;
        int dr = boardFlipped ? (7 - fx.centerRow) : fx.centerRow;
        int cx = dc * SQUARE_SIZE + SQUARE_SIZE / 2;
        int cy = dr * SQUARE_SIZE + SQUARE_SIZE / 2;
        int drawH = SQUARE_SIZE * ATOMIC_FX_TILE_SPAN;
        int drawW = getExplosionMaxWidthForHeight(drawH);
        int x = cx - drawW / 2;
        int y = cy - drawH / 2;
        return new Rectangle(x, y, drawW, drawH);
    }

    Rectangle getFireballFxBounds(FireballImpactFx fx) {
        int boardW = SQUARE_SIZE * 8;
        int boardH = SQUARE_SIZE * 8;
        return new Rectangle(0, 0, boardW, boardH);
    }

    int getExplosionWidthForHeight(BufferedImage frame, int targetHeight) {
        if (targetHeight <= 0) return 1;
        if (frame == null || frame.getHeight() <= 0) return targetHeight;
        double aspect = frame.getWidth() / (double) frame.getHeight();
        return Math.max(1, (int) Math.round(targetHeight * aspect));
    }

    int getExplosionMaxWidthForHeight(int targetHeight) {
        if (targetHeight <= 0) return 1;
        return Math.max(1, (int) Math.round(targetHeight * explosionOverlayMaxAspectRatio));
    }

    Rectangle getShieldFxBounds(ShieldVisualFx fx) {
        int[] pos = findPiecePosition(fx.piece);
        int row = fx.anchorRow;
        int col = fx.anchorCol;
        if (pos != null) {
            row = pos[0];
            col = pos[1];
            fx.anchorRow = row;
            fx.anchorCol = col;
        }
        int dc = boardFlipped ? (7 - col) : col;
        int dr = boardFlipped ? (7 - row) : row;
        int x = dc * SQUARE_SIZE;
        int y = dr * SQUARE_SIZE;
        return new Rectangle(x - 8, y - 8, SQUARE_SIZE + 16, SQUARE_SIZE + 16);
    }

    Rectangle getFreezeFxBounds(FreezeVisualFx fx) {
        int[] pos = findPiecePosition(fx.piece);
        int row = fx.anchorRow;
        int col = fx.anchorCol;
        if (pos != null) {
            row = pos[0];
            col = pos[1];
            fx.anchorRow = row;
            fx.anchorCol = col;
        }
        int dc = boardFlipped ? (7 - col) : col;
        int dr = boardFlipped ? (7 - row) : row;
        int x = dc * SQUARE_SIZE;
        int y = dr * SQUARE_SIZE;
        return new Rectangle(x - 8, y - 8, SQUARE_SIZE + 16, SQUARE_SIZE + 16);
    }

    Rectangle getPieceExplosionFxBounds(PieceExplosionFx fx) {
        return new Rectangle(0, 0, BOARD_SIZE, BOARD_SIZE);
    }

    float getFireballVignetteEnvelope(long elapsedMs, long impactMs) {
        // Fade in with nuke approach, then fade out with the smoke/cloud tail.
        long fadeInStart = Math.max(0L, impactMs - FIREBALL_VIGNETTE_FADE_IN_MS);
        long fadeInEnd = impactMs;
        long fadeOutEnd = impactMs + FIREBALL_SMOKE_DURATION_MS;
        long fadeOutStart = Math.max(fadeInEnd, fadeOutEnd - FIREBALL_VIGNETTE_FADE_OUT_MS);

        if (elapsedMs < fadeInStart) return 0f;
        if (elapsedMs < fadeInEnd) {
            return Math.max(0f, Math.min(1f, (elapsedMs - fadeInStart) / (float) Math.max(1L, fadeInEnd - fadeInStart)));
        }
        if (elapsedMs < fadeOutStart) return 1f;
        if (elapsedMs <= fadeOutEnd) {
            float outT = (elapsedMs - fadeOutStart) / (float) Math.max(1L, fadeOutEnd - fadeOutStart);
            return Math.max(0f, Math.min(1f, 1f - outT));
        }
        return 0f;
    }

    Point getFireballBoardShakeOffset(long nowMs) {
        if ((!isSpellChessMode() && !isAtomicMode()) || fireballImpactFx.isEmpty()) return new Point(0, 0);

        float maxAmpPx = SQUARE_SIZE * FIREBALL_SHAKE_MAX_SQUARE_FACTOR;
        double shakeX = 0.0;
        double shakeY = 0.0;
        int active = 0;
        long tick = nowMs / 18L;

        for (FireballImpactFx fx : fireballImpactFx) {
            long elapsedMs = nowMs - fx.startMs;
            if (elapsedMs < 0L || fx.durationMs <= 0L) continue;

            float t = (float) (elapsedMs / (double) Math.max(1L, fx.durationMs));
            if (t <= 0f || t > 1f) continue;

            float nukeImpactT = Math.max(0.05f, Math.min(FIREBALL_IMPACT_T, FIREBALL_IMPACT_T / Math.max(0.01f, FIREBALL_NUKE_TRAVEL_BOOST)));
            long impactMs = Math.round(fx.durationMs * nukeImpactT);
            long sinceImpactMs = elapsedMs - impactMs;
            if (sinceImpactMs < 0L) continue; // no shake before flash trigger

            // Keep shake only for a brief burst after flash starts.
            long shakeWindowMs = Math.min(FIREBALL_FLASH_SHAKE_BRIEF_MS, FIREBALL_IMPACT_FLASH_DURATION_MS);
            if (sinceImpactMs > shakeWindowMs) continue;

            float flashT = Math.max(0f, Math.min(1f, sinceImpactMs / (float) Math.max(1L, shakeWindowMs)));
            // Fast hit with quick decay.
            float envelope = (float) Math.pow(Math.max(0f, 1f - flashT), 1.8);

            if (envelope <= 0f) continue;

            long seed = (((long) fx.row) << 32) ^ (((long) fx.col) << 24) ^ fx.startMs;
            double sx = ((hashToUnit(seed, tick, 41) * 2.0) - 1.0) * (maxAmpPx * envelope);
            double sy = ((hashToUnit(seed, tick, 73) * 2.0) - 1.0) * (maxAmpPx * envelope);
            shakeX += sx;
            shakeY += sy;
            active++;
        }

        if (active <= 0) return new Point(0, 0);

        double maxTotalAmp = maxAmpPx * Math.max(1.0, Math.sqrt(active));
        double mag = Math.hypot(shakeX, shakeY);
        if (mag > maxTotalAmp && mag > 0.0001) {
            double scale = maxTotalAmp / mag;
            shakeX *= scale;
            shakeY *= scale;
        }

        return new Point((int) Math.round(shakeX), (int) Math.round(shakeY));
    }

    boolean hasActiveFireballBoardShake(long nowMs) {
        if ((!isSpellChessMode() && !isAtomicMode()) || fireballImpactFx.isEmpty()) return false;
        for (FireballImpactFx fx : fireballImpactFx) {
            long elapsedMs = nowMs - fx.startMs;
            if (elapsedMs < 0L || fx.durationMs <= 0L) continue;
            float nukeImpactT = Math.max(0.05f, Math.min(FIREBALL_IMPACT_T, FIREBALL_IMPACT_T / Math.max(0.01f, FIREBALL_NUKE_TRAVEL_BOOST)));
            long impactMs = Math.round(fx.durationMs * nukeImpactT);
            long sinceImpactMs = elapsedMs - impactMs;
            if (sinceImpactMs >= 0L && sinceImpactMs <= Math.min(FIREBALL_FLASH_SHAKE_BRIEF_MS, FIREBALL_IMPACT_FLASH_DURATION_MS)) {
                return true;
            }
        }
        return false;
    }

    boolean isPieceInActivePreExplosionAt(int row, int col, Piece piece) {
        for (PieceExplosionFx fx : pieceExplosionFx) {
            if (fx.row == row && fx.col == col && fx.piece == piece && !fx.shatterStarted) {
                return true;
            }
        }
        return false;
    }

    int getPieceExplosionDarkAlpha(PieceExplosionFx fx, long nowMs) {
        if (!fx.shatterStarted) {
            double t = Math.max(0.0, Math.min(1.0, (nowMs - fx.startMs) / (double) Math.max(1L, fx.preDurationMs)));
            // Ease-in so board darkening ramps up more gradually.
            double eased = Math.pow(t, 1.35);
            return (int) Math.round(170 * eased);
        }
        long sinceShatterMs = nowMs - fx.shatterStartMs;
        if (sinceShatterMs <= PIECE_POST_DARK_HOLD_MS) {
            return 170;
        }
        long fadeMs = sinceShatterMs - PIECE_POST_DARK_HOLD_MS;
        if (fadeMs >= PIECE_POST_DARK_FADE_MS) {
            return 0;
        }
        double k = 1.0 - (fadeMs / (double) Math.max(1L, PIECE_POST_DARK_FADE_MS));
        return (int) Math.round(170 * Math.max(0.0, Math.min(1.0, k)));
    }

    BufferedImage createGlowingShatterSprite(BufferedImage baseSprite) {
        if (baseSprite == null) return null;
        BufferedImage white = new BufferedImage(baseSprite.getWidth(), baseSprite.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < baseSprite.getHeight(); y++) {
            for (int x = 0; x < baseSprite.getWidth(); x++) {
                int argb = baseSprite.getRGB(x, y);
                int a = (argb >>> 24) & 0xFF;
                if (a == 0) continue;
                // Force all visible piece pixels to pure white.
                white.setRGB(x, y, (255 << 24) | 0x00FFFFFF);
            }
        }
        BufferedImage out = new BufferedImage(baseSprite.getWidth(), baseSprite.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        // Strong bloom halo so shards look intensely bright.
        int[][] offsets = {
            {-12, 0}, {12, 0}, {0, -12}, {0, 12},
            {-10, -7}, {-10, 7}, {10, -7}, {10, 7},
            {-8, 0}, {8, 0}, {0, -8}, {0, 8},
            {-7, 0}, {7, 0}, {0, -7}, {0, 7},
            {-6, -4}, {-6, 4}, {6, -4}, {6, 4},
            {-3, 0}, {3, 0}, {0, -3}, {0, 3},
            {-3, -3}, {-3, 3}, {3, -3}, {3, 3},
            {-5, 0}, {5, 0}, {0, -5}, {0, 5}
        };
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.86f));
        for (int[] o : offsets) {
            g.drawImage(white, o[0], o[1], null);
        }

        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1.0f));
        g.drawImage(white, 0, 0, null);
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.82f));
        g.drawImage(white, 0, 0, null);
        g.dispose();
        return out;
    }

    ArrayList<PieceExplosionShard> buildPieceShards(BufferedImage sprite) {
        ArrayList<PieceExplosionShard> shards = new ArrayList<>();
        if (sprite == null) return shards;
        java.util.Random rnd = new java.util.Random(System.nanoTime());
        int cell = 12;
        int centerX = sprite.getWidth() / 2;
        int centerY = sprite.getHeight() / 2;
        for (int y = 0; y < sprite.getHeight(); y += cell) {
            for (int x = 0; x < sprite.getWidth(); x += cell) {
                int sw = Math.min(cell, sprite.getWidth() - x);
                int sh = Math.min(cell, sprite.getHeight() - y);
                int sample = sprite.getRGB(x + sw / 2, y + sh / 2);
                int alpha = (sample >>> 24) & 0xFF;
                if (alpha < 30) continue;

                double dx = (x + sw / 2.0) - centerX;
                double dy = (y + sh / 2.0) - centerY;
                double len = Math.max(6.0, Math.hypot(dx, dy));
                PieceExplosionShard s = new PieceExplosionShard();
                s.sx = x;
                s.sy = y;
                s.sw = sw;
                s.sh = sh;
                double launch = 150 + len * 3.5;
                s.vx = (dx / len) * launch;
                s.vy = (dy / len) * launch;
                s.spin = (dx >= 0 ? 1 : -1) * (0.8 + (len / 28.0));
                s.angleOffset = (dx + dy) * 0.02;
                buildRandomShardPolygon(s, rnd);
                shards.add(s);
            }
        }
        return shards;
    }

    void buildRandomShardPolygon(PieceExplosionShard s, java.util.Random rnd) {
        if (s == null) return;
        int maxW = Math.max(2, s.sw);
        int maxH = Math.max(2, s.sh);
        int points = 3 + rnd.nextInt(4); // 3..6
        int[] px = new int[points];
        int[] py = new int[points];
        double cx = maxW / 2.0;
        double cy = maxH / 2.0;
        for (int i = 0; i < points; i++) {
            double ang = (Math.PI * 2.0 * i / points) + (rnd.nextDouble() - 0.5) * 0.65;
            double rx = (maxW * (0.25 + rnd.nextDouble() * 0.35));
            double ry = (maxH * (0.25 + rnd.nextDouble() * 0.35));
            int vx = (int) Math.round(cx + Math.cos(ang) * rx);
            int vy = (int) Math.round(cy + Math.sin(ang) * ry);
            px[i] = Math.max(0, Math.min(maxW - 1, vx));
            py[i] = Math.max(0, Math.min(maxH - 1, vy));
        }
        s.px = px;
        s.py = py;
        s.pcount = points;
    }

    void ensureFireballMissileFrames() {
        if (fireballMissileFramesLoaded) return;
        fireballMissileFramesLoaded = true;
        fireballMissileFrames.clear();

        loadSequentialFireballMissileFramesFromResources("/assets/spellchesssprites/nuke_series/");

        if (fireballMissileFrames.isEmpty()) {
            String[] frameDirs = new String[] {
                "src/assets/spellchesssprites/nuke_series",
                "assets/spellchesssprites/nuke_series"
            };
            for (String dirPath : frameDirs) {
                loadSequentialFireballMissileFramesFromDirectory(dirPath);
                if (!fireballMissileFrames.isEmpty()) break;
            }
        }

        if (fireballMissileFrames.isEmpty()) {
            ensureFireballMissileSprite();
        }
    }

    void loadSequentialFireballMissileFramesFromResources(String baseResourceDir) {
        boolean foundAny = false;
        int missesAfterFirstHit = 0;
        for (int i = 1; i <= MAX_NUKE_SERIES_FRAMES; i++) {
            String name = String.format("%03d.png", i);
            String resourcePath = baseResourceDir + name;
            try {
                java.net.URL u = getClass().getResource(resourcePath);
                if (u == null) {
                    if (foundAny && ++missesAfterFirstHit >= 4) break;
                    continue;
                }
                BufferedImage img = ImageIO.read(u);
                if (img == null) continue;
                fireballMissileFrames.add(img);
                foundAny = true;
                missesAfterFirstHit = 0;
            } catch (Exception ignored) {
            }
        }
    }

    void loadSequentialFireballMissileFramesFromDirectory(String dirPath) {
        File dir = new File(dirPath);
        if (!dir.exists() || !dir.isDirectory()) return;
        for (int i = 1; i <= MAX_NUKE_SERIES_FRAMES; i++) {
            String name = String.format("%03d.png", i);
            File frame = new File(dir, name);
            if (!frame.exists()) {
                if (!fireballMissileFrames.isEmpty()) break;
                continue;
            }
            try {
                BufferedImage img = ImageIO.read(frame);
                if (img != null) fireballMissileFrames.add(img);
            } catch (Exception ignored) {
            }
        }
    }

    void ensureFireballMissileSprite() {
        if (fireballMissileSprite != null) return;
        String[] resourcePaths = new String[] {
            "/assets/spellchesssprites/nuke.png",
            "/assets/spellchesssprites/nuke_sprite.png",
            "/assets/spellchesssprites/nuke1.png"
        };
        for (String rp : resourcePaths) {
            try {
                java.net.URL u = getClass().getResource(rp);
                if (u == null) continue;
                fireballMissileSprite = ImageIO.read(u);
                if (fireballMissileSprite != null) return;
            } catch (Exception ignored) {
            }
        }
        String[] filePaths = new String[] {
            "src/assets/spellchesssprites/nuke.png",
            "src/assets/spellchesssprites/nuke_sprite.png",
            "src/assets/spellchesssprites/nuke1.png",
            "assets/spellchesssprites/nuke.png",
            "assets/spellchesssprites/nuke_sprite.png",
            "assets/spellchesssprites/nuke1.png"
        };
        for (String p : filePaths) {
            try {
                java.io.File f = new java.io.File(p);
                if (!f.exists()) continue;
                fireballMissileSprite = ImageIO.read(f);
                if (fireballMissileSprite != null) return;
            } catch (Exception ignored) {
            }
        }
    }

    void ensureFireballImpactFlashSprite() {
        if (fireballImpactFlashSprite != null) return;
        String[] resourcePaths = new String[] {
            "/assets/spellchesssprites/flashh.png"
        };
        for (String rp : resourcePaths) {
            try {
                java.net.URL u = getClass().getResource(rp);
                if (u == null) continue;
                fireballImpactFlashSprite = ImageIO.read(u);
                if (fireballImpactFlashSprite != null) {
                    fireballImpactFlashSoftSprite = createSoftenedFlashSprite(fireballImpactFlashSprite);
                    return;
                }
            } catch (Exception ignored) {
            }
        }
        String[] filePaths = new String[] {
            "src/assets/spellchesssprites/flashh.png",
            "assets/spellchesssprites/flashh.png"
        };
        for (String p : filePaths) {
            try {
                java.io.File f = new java.io.File(p);
                if (!f.exists()) continue;
                fireballImpactFlashSprite = ImageIO.read(f);
                if (fireballImpactFlashSprite != null) {
                    fireballImpactFlashSoftSprite = createSoftenedFlashSprite(fireballImpactFlashSprite);
                    return;
                }
            } catch (Exception ignored) {
            }
        }
    }

    void ensureFireballSmokeSprite() {
        if (fireballSmokeSprite != null && fireballSmallSmokeSprite != null) return;
        String[] resourcePaths = new String[] {
            "/assets/spellchesssprites/smoke.png",
            "/assets/spellchesssprites/small smoke.png"
        };
        for (String rp : resourcePaths) {
            try {
                java.net.URL u = getClass().getResource(rp);
                if (u == null) continue;
                BufferedImage img = ImageIO.read(u);
                if (img == null) continue;
                if (rp.endsWith("smoke.png") && !rp.contains("small")) {
                    fireballSmokeSprite = img;
                } else if (rp.endsWith("small smoke.png")) {
                    fireballSmallSmokeSprite = img;
                }
            } catch (Exception ignored) {
            }
        }
        String[] filePaths = new String[] {
            "src/assets/spellchesssprites/smoke.png",
            "src/assets/spellchesssprites/small smoke.png",
            "assets/spellchesssprites/smoke.png"
            ,"assets/spellchesssprites/small smoke.png"
        };
        for (String p : filePaths) {
            try {
                java.io.File f = new java.io.File(p);
                if (!f.exists()) continue;
                BufferedImage img = ImageIO.read(f);
                if (img == null) continue;
                String norm = p.replace('\\', '/').toLowerCase();
                if (norm.endsWith("/small smoke.png")) {
                    fireballSmallSmokeSprite = img;
                } else if (norm.endsWith("/smoke.png")) {
                    fireballSmokeSprite = img;
                }
            } catch (Exception ignored) {
            }
        }
    }

    BufferedImage createSoftenedFlashSprite(BufferedImage src) {
        if (src == null) return null;
        try {
            BufferedImage argb = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2 = argb.createGraphics();
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.drawImage(src, 0, 0, null);
            g2.dispose();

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
            ConvolveOp blur = new ConvolveOp(new Kernel(5, 5, g5), ConvolveOp.EDGE_NO_OP, null);

            BufferedImage pass1 = new BufferedImage(argb.getWidth(), argb.getHeight(), BufferedImage.TYPE_INT_ARGB);
            blur.filter(argb, pass1);
            BufferedImage pass2 = new BufferedImage(argb.getWidth(), argb.getHeight(), BufferedImage.TYPE_INT_ARGB);
            blur.filter(pass1, pass2);
            return pass2;
        } catch (Exception ignored) {
            return src;
        }
    }

    void beginDeferredSpellVisualEffects() {
        deferSpellVisualEffects = true;
        deferredSpellVisualEffects.clear();
    }

    void cancelDeferredSpellVisualEffects() {
        deferSpellVisualEffects = false;
        deferredSpellVisualEffects.clear();
        pendingFreezeVisualPieces.clear();
        pendingFireballVictims.clear();
        pendingUrielVisualPieces.clear();
    }

    public void releaseDeferredSpellVisualEffects() {
        deferSpellVisualEffects = false;
        ArrayList<Runnable> effects = new ArrayList<>(deferredSpellVisualEffects);
        deferredSpellVisualEffects.clear();
        for (Runnable effect : effects) {
            effect.run();
        }
        repaint();
    }

    void startEndermanOverlayFadeOut() {
        if (!endermanPhaseActive || !inBounds(endermanPhaseRow, endermanPhaseCol)) return;
        Piece piece = board[endermanPhaseRow][endermanPhaseCol];
        if (piece == null) return;
        endermanOverlayFadePiece = piece;
        endermanOverlayFadeRow = endermanPhaseRow;
        endermanOverlayFadeCol = endermanPhaseCol;
        endermanOverlayFadeStartedAtMs = System.currentTimeMillis();
        ensureGlobalFxRepaintTimerRunning();
    }

    boolean isPieceHandledByEndermanPop(Piece piece, int row, int col, long nowMs) {
        if (piece == null || piece != endermanTeleportFxPiece || endermanPickupFxStartedAtMs < 0L) {
            return false;
        }
        if (!endermanTeleportFxMoved) {
            return row == endermanPickupFxRow && col == endermanPickupFxCol;
        }
        return row == endermanPickupFxDestRow && col == endermanPickupFxDestCol;
    }

    boolean deferSpellVisualEffect(Runnable effect) {
        if (!deferSpellVisualEffects || effect == null) return false;
        deferredSpellVisualEffects.add(effect);
        return true;
    }

    float getFogRippleRadius(long nowMs) {
        long rippleElapsedMs = nowMs - fogRippleStartedAtMs - FOG_RIPPLE_CHARGE_MS;
        float progress = Math.max(0f, Math.min(1f,
                rippleElapsedMs / (float) FOG_RIPPLE_DURATION_MS));
        float eased = easeOutCubic(progress);
        float maxRadius = (float) Math.hypot(BOARD_SIZE / 2.0, BOARD_SIZE / 2.0) + SQUARE_SIZE;
        return maxRadius * eased;
    }

    boolean hasFogRippleReachedSquare(int displayRow, int displayCol, long nowMs) {
        if (!fogRippleActive) return true;
        float squareCenterX = displayCol * SQUARE_SIZE + SQUARE_SIZE / 2f;
        float squareCenterY = displayRow * SQUARE_SIZE + SQUARE_SIZE / 2f;
        float dx = squareCenterX - BOARD_SIZE / 2f;
        float dy = squareCenterY - BOARD_SIZE / 2f;
        return Math.hypot(dx, dy) <= getFogRippleRadius(nowMs);
    }

    void ensureFogTexture() {
        if (fogCloudTexture != null) return;

        final int size = 1024;
        fogCloudTexture = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        java.util.Random rnd = new java.util.Random(42L);
        int[][] noise = new int[size][size];

        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                noise[y][x] = rnd.nextInt(256);
            }
        }

        int radius = 5;
        long[][] integral = new long[size + 1][size + 1];
        for (int y = 0; y < size; y++) {
            long rowSum = 0L;
            for (int x = 0; x < size; x++) {
                rowSum += noise[y][x];
                integral[y + 1][x + 1] = integral[y][x + 1] + rowSum;
            }
        }

        for (int y = 0; y < size; y++) {
            int minY = Math.max(0, y - radius);
            int maxY = Math.min(size - 1, y + radius);
            for (int x = 0; x < size; x++) {
                int minX = Math.max(0, x - radius);
                int maxX = Math.min(size - 1, x + radius);
                long sum = integral[maxY + 1][maxX + 1]
                        - integral[minY][maxX + 1]
                        - integral[maxY + 1][minX]
                        + integral[minY][minX];
                int count = (maxX - minX + 1) * (maxY - minY + 1);
                int v = (int) (sum / count);
                int gray = Math.max(40, Math.min(185, v));
                int alpha = 115 + ((gray - 40) * 80 / 145);
                int rgb = (alpha << 24) | (gray << 16) | (gray << 8) | gray;
                fogCloudTexture.setRGB(x, y, rgb);
            }
        }
    }

    boolean isDuckPlacementAnimating() {
        if (!duckMoveAnimating) return false;
        long elapsed = System.currentTimeMillis() - duckAnimStartMs;
        if (elapsed >= duckAnimMs) {
            duckMoveAnimating = false;
            return false;
        }
        return true;
    }

    /** 0..1 through the duck's first pop, or -1 when it isn't popping. */
    float duckPopT() {
        if (duckPopStartMs == 0L) return -1f;
        float t = (System.currentTimeMillis() - duckPopStartMs) / DUCK_POP_MS;
        if (t >= 1f) { duckPopStartMs = 0L; return -1f; }
        return t;
    }

    /** The duck's size while it pops in for the first time (1 when it isn't). */
    float duckPopScale() {
        float t = duckPopT();
        if (t < 0f) return 1f;
        // springy: shoots up past full size, then wobbles in to rest
        return (float) (1 - Math.exp(-7.5 * t) * Math.cos(t * 3.3 * Math.PI));
    }

    void startDuckPop() {
        if (!animationsEnabled) return;
        duckPopStartMs = System.currentTimeMillis();
        Timer t = new Timer(AnimationTiming.FRAME_DELAY_MS, null);
        t.setCoalesce(true);
        t.addActionListener(ev -> {
            repaint();
            if (duckPopStartMs == 0L || System.currentTimeMillis() - duckPopStartMs > DUCK_POP_MS + 40) {
                ((Timer) ev.getSource()).stop();
                repaint();
            }
        });
        t.start();
    }

    public void setReviewBadgeClass(Review.MoveClass reviewClass) {
        this.reviewBadgeClass = reviewClass;
        repaint();
    }

    void loadReviewBadgeImages() {
        reviewBadgeImages.clear();
        for (Review.MoveClass cls : Review.MoveClass.values()) {
            String file = moveLogoFileFor(cls);
            if (file == null) continue;
            // shared, pre-shrunk copy: the 2000px originals were redrawn every frame
            BufferedImage img = AnalysisTheme.logo(cls, 128);
            if (img != null) reviewBadgeImages.put(cls, img);
        }
    }

    /**
     * When the game ends: a small round badge on the corner of each king's square -- the
     * winner gets a gold crown, the loser a red badge saying how (# checkmate, a flag for
     * resigning, a clock for time, a door for leaving...), and a draw puts a grey ½ on both.
     * {@code title}/{@code message} are the result's.
     */
    public void showEndBadges(Boolean whiteWon, String title, String message) {
        String t = title == null ? "" : title.toLowerCase(java.util.Locale.ROOT);
        String m = message == null ? "" : message.toLowerCase(java.util.Locale.ROOT);
        EndBadge b;
        if (whiteWon == null) b = EndBadge.DRAW;
        else if (m.contains("forfeit") || m.contains("disconnect") || m.contains("left the game") || t.contains("left")) b = EndBadge.ABANDON;
        else if (t.contains("checkmate")) b = EndBadge.MATE;
        else if (t.contains("resign")) b = EndBadge.RESIGN;
        else if (t.contains("time") || m.contains("time")) b = EndBadge.TIME;
        else if (t.contains("three")) b = EndBadge.THREE_CHECK;
        else if (t.contains("hill")) b = EndBadge.HILL;
        else if (t.contains("king")) b = isAtomicMode() ? EndBadge.BLAST : EndBadge.CAPTURED;
        else b = EndBadge.OTHER;
        endBadge = b;
        endBadgeWhiteWon = whiteWon;
        endBadgeStartMs = System.currentTimeMillis();
        endBadgeAtFinal = true;
        kickEndBadgeTimer(END_BADGE_POP_MS + 60);
        if (clearWashAfterBadges) {
            clearWashAfterBadges = false;
            // once the symbol has shrunk into its corner, the pale "locked" wash slowly clears
            final long startedAt = endBadgeStartMs;
            Timer washTimer = new Timer(Math.round(END_BADGE_POP_MS), e -> {
                if (endBadge == null || endBadgeStartMs != startedAt) return;   // new game meanwhile
                lockWashMs = WASH_CLEAR_AFTER_BADGE_MS;
                setInputEnabled(inputEnabled, false);
                lockWashMs = LOCK_WASH_MS;
            });
            washTimer.setRepeats(false);
            washTimer.start();
        }
        repaint();
    }

    /** The end-of-game badges are up and the final position is on the board. */
    boolean endBadgesOnFinalPosition() {
        return endBadge != null && !viewingPast && currentStateIndex == boardStates.size() - 1;
    }

    /** A new game (or a takeback): the badges go. */
    public void clearEndBadges() {
        atomicKingGoneAt[0] = null;
        atomicKingGoneAt[1] = null;
        if (endBadge == null) return;
        endBadge = null;
        endBadgeWhiteWon = null;
        repaint();
    }

    /** Where a king is (row, col) -- or, if it's gone (captured, blown up), where it last stood. */
    int[] kingSquareForBadge(boolean white) {
        int[] blown = atomicKingGoneAt[white ? 0 : 1];
        if (blown != null && isAtomicMode()) {
            boolean stillThere = false;
            for (int r = 0; r < 8 && !stillThere; r++)
                for (int c = 0; c < 8; c++)
                    if (board[r][c] instanceof King && board[r][c].isWhite() == white) { stillThere = true; break; }
            if (!stillThere) return blown.clone();
        }
        for (int r = 0; r < 8; r++)
            for (int c = 0; c < 8; c++)
                if (board[r][c] instanceof King && board[r][c].isWhite() == white) return new int[] {r, c};
        for (int i = boardStates.size() - 2; i >= 0 && i >= boardStates.size() - 3; i--) {
            Piece[][] st = boardStates.get(i);
            for (int r = 0; r < 8; r++)
                for (int c = 0; c < 8; c++)
                    if (st[r][c] instanceof King && st[r][c].isWhite() == white) return new int[] {r, c};
        }
        return null;
    }

    void kickEndBadgeTimer(float ms) {
        endBadgeTimerUntil = Math.max(endBadgeTimerUntil, System.currentTimeMillis() + Math.round(ms));
        if (endBadgeTimer != null && endBadgeTimer.isRunning()) return;     // one ticker, not one per call
        endBadgeTimer = new Timer(AnimationTiming.FRAME_DELAY_MS, null);
        endBadgeTimer.setCoalesce(true);
        endBadgeTimer.addActionListener(ev -> {
            // only the two king corners are redrawn each frame (not the whole board), and the
            // frame goes to the screen right away -- smooth, even on a slow computer
            java.util.List<Rectangle> rs = endBadgeDirtyAreas();
            if (!rs.isEmpty() && isShowing()) {
                for (Rectangle r : rs) paintImmediately(r);
                Toolkit.getDefaultToolkit().sync();
            } else {
                repaint();
            }
            if (endBadge == null || System.currentTimeMillis() > endBadgeTimerUntil) {
                ((Timer) ev.getSource()).stop();
                repaint();
            }
        });
        endBadgeTimer.start();
    }

    /** The part of the board the badges can touch (both kings' squares and a margin), in pixels. */
    java.util.List<Rectangle> endBadgeDirtyAreas() {
        java.util.List<Rectangle> out = new java.util.ArrayList<>();
        double sc = renderScale();
        for (int side = 0; side < 2; side++) {
            int[] sq = kingSquareForBadge(side == 0);
            if (sq == null) continue;
            int dr = boardFlipped ? 7 - sq[0] : sq[0], dc = boardFlipped ? 7 - sq[1] : sq[1];
            // the square, plus room for the label (up and to the right) and the badge's shadow
            double x = (dc - 0.6) * SQUARE_SIZE, y = (dr - 0.5) * SQUARE_SIZE;
            Rectangle r = new Rectangle((int) Math.floor(x * sc), (int) Math.floor(y * sc),
                    (int) Math.ceil(2.4 * SQUARE_SIZE * sc), (int) Math.ceil(2.0 * SQUARE_SIZE * sc));
            r = r.intersection(new Rectangle(0, 0, getWidth(), getHeight()));
            if (!r.isEmpty()) out.add(r);
        }
        return out;
    }

    /** How long until the squares have filled in (the result window opens after that). */
    public int endBadgeTakeoverMs() {
        return endBadge == null ? 0 : Math.round(END_BADGE_IN_MS + 120);
    }

    /** An end-of-game badge or a review badge (or one still fading out) is showing. */
    boolean anyBadge() {
        return endBadge != null || badgeCls != null
                || (badgeOldCls != null && System.currentTimeMillis() - badgeOldAt < BADGE_OUT_MS);
    }

    /** Puts the layer in place (when there's a badge) and redraws its strips around the board. */
    void refreshBadgeOverlay() {
        boolean has = anyBadge() || explosionFxActive();
        if (!has && !badgeOverlayHadBadge) return;
        badgeOverlayHadBadge = has;
        JRootPane root = SwingUtilities.getRootPane(this);
        if (root == null || !isShowing()) return;
        JLayeredPane layers = root.getLayeredPane();
        if (badgeOverlay == null) badgeOverlay = new BadgeOverlay();
        if (badgeOverlay.getParent() != layers) {
            if (badgeOverlay.getParent() != null) badgeOverlay.getParent().remove(badgeOverlay);
            layers.add(badgeOverlay, JLayeredPane.PALETTE_LAYER);
        }
        Rectangle b = SwingUtilities.convertRectangle(getParent(), getBounds(), layers);
        // room for a badge round the edge -- or, while something explodes, for its whole cloud
        double reach = explosionFxActive() ? 1.8 : 0.35;
        int m = (int) Math.ceil(SQUARE_SIZE * renderScale() * reach);
        Rectangle r = new Rectangle(b);
        r.grow(m, m);
        r = r.intersection(new Rectangle(0, 0, layers.getWidth(), layers.getHeight()));
        if (!r.equals(badgeOverlay.getBounds())) badgeOverlay.setBounds(r);
        // only the strips outside the board (redrawing over the board would redraw the board
        // too, which would come straight back here)
        int ox = b.x - r.x, oy = b.y - r.y;
        badgeOverlay.repaint(0, 0, r.width, Math.max(0, oy));                                // above
        badgeOverlay.repaint(ox + b.width, 0, Math.max(0, r.width - ox - b.width), r.height); // right
        badgeOverlay.repaint(0, 0, Math.max(0, ox), r.height);                               // left
        badgeOverlay.repaint(0, oy + b.height, r.width, Math.max(0, r.height - oy - b.height)); // below
    }

    /** An atomic explosion or a piece shattering is playing (they reach past the board). */
    boolean explosionFxActive() {
        return !atomicExplosionFx.isEmpty() || !pieceExplosionFx.isEmpty();
    }


    // Animate from currentStateIndex to targetIndex (inclusive)
    public void animateToState(int targetIndex) {
        animateToState(targetIndex, 1f);
    }

    public void animateToState(int targetIndex, float slowdown) {
        navSlowdown = Math.max(0.1f, slowdown);
        if (targetIndex < 0) targetIndex = 0;
        if (targetIndex >= boardStates.size()) targetIndex = boardStates.size() - 1;
        pendingHistoryTargetIndex = targetIndex;
        runPendingHistoryNavigation();
    }

    void animateStepForward(int finalIndex) {
        if (currentStateIndex >= finalIndex) return;
        int fromIdx = currentStateIndex;
        int toIdx = fromIdx + 1;
        animateTransition(fromIdx, toIdx, () -> animateStepForward(finalIndex));
    }

    void animateStepBackward(int finalIndex) {
        if (currentStateIndex <= finalIndex) return;
        int fromIdx = currentStateIndex;
        int toIdx = fromIdx - 1;
        animateTransition(fromIdx, toIdx, () -> animateStepBackward(finalIndex));
    }

    public void stepForwardAnimated() {
        animateToState(Math.min(getLatestStateIndex(), currentStateIndex + 1));
    }

    public void stepBackAnimated() {
        animateToState(Math.max(0, currentStateIndex - 1));
    }

    // Animate single transition between two adjacent saved states
    void animateTransition(int fromIdx, int toIdx, Runnable done) {
        if (fromIdx < 0 || fromIdx >= boardStates.size() || toIdx < 0 || toIdx >= boardStates.size()) {
            if (done != null) done.run();
            return;
        }

        Piece[][] fromState = boardStates.get(fromIdx);
        Piece[][] toState = boardStates.get(toIdx);

        // Find moving piece by reference: piece present in fromState at (r1,c1) and same ref at (r2,c2) in toState
        int sr = -1, sc = -1, tr = -1, tc = -1;
        Piece moving = null;

        for (int r = 0; r < 8 && moving == null; r++) {
            for (int c = 0; c < 8; c++) {
                Piece p = fromState[r][c];
                if (p == null) continue;
                // search for this reference in toState
                boolean found = false;
                for (int r2 = 0; r2 < 8 && !found; r2++) {
                    for (int c2 = 0; c2 < 8; c2++) {
                        if (toState[r2][c2] == p) {
                            sr = r; sc = c; tr = r2; tc = c2; moving = p; found = true; break;
                        }
                    }
                }
            }
        }

        // the move as it was played, when it's known (Atomic captures can't be found otherwise)
        int[] rec = toIdx == fromIdx + 1 && toIdx < stateMoves.size() ? stateMoves.get(toIdx)
                : fromIdx == toIdx + 1 && fromIdx < stateMoves.size() && stateMoves.get(fromIdx) != null
                        ? new int[] {stateMoves.get(fromIdx)[2], stateMoves.get(fromIdx)[3], stateMoves.get(fromIdx)[0], stateMoves.get(fromIdx)[1]}
                        : null;
        if (rec != null && fromState[rec[0]][rec[1]] != null) {
            sr = rec[0]; sc = rec[1]; tr = rec[2]; tc = rec[3];
            moving = fromState[sr][sc];
        }

        // Fallback: detect move by board-diff signature when references don't match
        // (promotion/copy-heavy variants can break reference continuity).
        if (moving == null || (sr == tr && sc == tc)) {
            int[] inferred = inferTransitionMove(fromState, toState);
            if (inferred != null) {
                sr = inferred[0];
                sc = inferred[1];
                tr = inferred[2];
                tc = inferred[3];
                moving = fromState[sr][sc];
            }
        }

        // If still unresolved, fallback to direct board copy without animation.
        // (stepping back out of an atomic explosion lands here: the piece that moved is gone)
        if (moving == null || (sr == tr && sc == tc)) {
            setPositionAtMove(toIdx);
            if (toIdx < fromIdx) popInReturningPieces(fromState, toState, null);
            // tell the move list (and the arrows) where the board is now -- it kept showing
            // the last move while the board was a move earlier
            viewingPast = (currentStateIndex != getLatestStateIndex());
            if (gameController != null) gameController.onPositionChanged(currentStateIndex);
            if (analysisMode && analysisGame != null) analysisGame.onPositionChanged();
            if (done != null) done.run();
            return;
        }

        final int fr = sr, fc = sc, trr = tr, tcc = tc;
        final Piece mv = moving;
        // stepping through the moves: the highlight follows, showing the move that led to
        // the position being shown (not the game's latest move)
        highlightMoveInto(toIdx);
        boolean isCastling = mv instanceof King && Math.abs(fc - tcc) == 2;
        final boolean forwardInHistory = toIdx > fromIdx;

        // Prepare animation variables
        animPiece = mv;
        animating = true;
        board[fr][fc] = null;
        // stepping back over a capture: the taken piece pops back onto its square as the
        // capturing piece slides away (instead of appearing from nowhere once it's gone)
        if (!forwardInHistory) popInReturningPieces(fromState, toState, mv);

        if (isCastling) {
            int rookCol = (tcc == 6) ? 7 : 0;
            animRook = fromState[trr][rookCol];
            // remove rook from from position during anim
            board[trr][rookCol] = null;
        }

        if (navStepMs > 0) {
            int remaining = pendingHistoryTargetIndex < 0 ? 1 : Math.abs(pendingHistoryTargetIndex - fromIdx);
            // Several moves in a row (rewinds, key-moment jumps): smooth, even steps.
            // Make each step in a sequence linger, with a long overall playback for large jumps.
            overrideAnimMs = remaining > 1 ? Math.max(600, Math.min(1600, 16000 / remaining)) : navStepMs;
            overrideAnimMs = Math.round(overrideAnimMs * navSlowdown);
        }
        animateMove(mv, fr, fc, trr, tcc, isCastling, () -> {
            overrideAnimMs = 0;
            // After animation, restore board to saved state
            Piece[][] stateToRestore = boardStates.get(toIdx);
            for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) board[r][c] = stateToRestore[r][c];
            currentStateIndex = toIdx;
            restoreTurnStateAt(toIdx);
            animating = false;
            animPiece = null;
            animRook = null;
            playHistoryNavigationSound(fromState, toState, fr, fc, trr, tcc, mv, isCastling, forwardInHistory);
            repaint();
            // Update viewingPast flag: true if we're not at latest
            viewingPast = (currentStateIndex != getLatestStateIndex());
            if (gameController != null) gameController.onPositionChanged(currentStateIndex);
            // The analysis screen has no gameController, so without this stepping back
            // and forth through the game left the engine analysing whatever position was
            // last played rather than the one on the board.
            if (analysisMode && analysisGame != null) analysisGame.onPositionChanged();
            if (done != null) done.run();
        }, true);  // Force animation for history navigation
    }

    public void setWashAlpha(float alpha) {
        float a = Math.max(0f, Math.min(1f, alpha));
        if (a == washAlpha) return;
        washAlpha = a;
        repaint();
    }

    /** Show the engine's top move as a green arrow; pass a negative row to clear it. */
    public void setHintArrow(int fromRow, int fromCol, int toRow, int toCol) {
        if (fromRow == hintFr && fromCol == hintFc && toRow == hintTr && toCol == hintTc) return;
        hintFade.show(fromRow < 0 ? null : new int[]{fromRow, fromCol, toRow, toCol});
        hintFr = fromRow; hintFc = fromCol; hintTr = toRow; hintTc = toCol;
    }

    public void clearHintArrow() { setHintArrow(-1, 0, 0, 0); }

    void blinkKingInCheck() {
        Timer blinkTimer = new Timer(150, null);
        blinkTimer.addActionListener(e -> {
            blinkVisible = !blinkVisible;
            blinkCount++;
            repaint();
            
            if (blinkCount >= 6) {
                blinkTimer.stop();
                blinkKingRow = -1;
                blinkKingCol = -1;
                blinkVisible = false;
                repaint();
            }
        });
        blinkTimer.start();
    }
    
    void rotateCheckmatedKing(int kingRow, int kingCol) {
        // the checkmated king no longer tips over: the end-of-game badges show the mate now
        if (true) return;
        rotatingKingRow = kingRow;
        rotatingKingCol = kingCol;
        kingRotating = true;
        kingRotationAngle = 0.0;
        
        final long durationMs = 500L;
        final long startedAtNanos = System.nanoTime();
        Timer rotateTimer = new Timer(AnimationTiming.FRAME_DELAY_MS, null);
        
        rotateTimer.addActionListener(e -> {
            double elapsedMs = (System.nanoTime() - startedAtNanos) / 1_000_000.0;
            double progress = Math.min(1.0, elapsedMs / durationMs);
            
            // Use ease-out for natural falling motion
            double t = 1 - Math.pow(1 - progress, 3);
            kingRotationAngle = t * 90.0; // Rotate from 0 to 90 degrees
            
            repaint();
            
            if (progress >= 1.0) {
                rotateTimer.stop();
                kingRotating = false;
                // Keep the king at 90 degrees permanently
                kingRotationAngle = 90.0;
            }
        });
        rotateTimer.start();
    }

    void vibrateIllegalMove() {
        final long startedAtNanos = System.nanoTime();
        final long durationMs = 300L;
        Timer vibrateTimer = new Timer(AnimationTiming.FRAME_DELAY_MS, null);
        vibrateTimer.addActionListener(e -> {
            long elapsedMs = (System.nanoTime() - startedAtNanos) / 1_000_000L;
            vibrateCount = Math.min(10, (int) (elapsedMs / 30L) + 1);
            
            if (vibrateCount % 2 == 0) {
                vibrateOffsetX = 5;
            } else {
                vibrateOffsetX = -5;
            }
            
            repaint();
            
            if (elapsedMs >= durationMs) {
                vibrateTimer.stop();
                vibrateRow = -1;
                vibrateCol = -1;
                vibratePiece = null;
                vibrateOffsetX = 0;
                vibrateOffsetY = 0;
                repaint();
            }
        });
        vibrateTimer.start();
    }

    void animateMove(Piece p, int sr, int sc, int tr, int tc, boolean isCastling, Runnable done) {
        animateMove(p, sr, sc, tr, tc, isCastling, done, false);
    }
    
    void animateMove(Piece p, int sr, int sc, int tr, int tc, boolean isCastling, Runnable done, boolean forceAnimate) {
        if (!animationsEnabled && !forceAnimate) {
            // Skip animation, just run the completion callback
            done.run();
            return;
        }
        
        // Store source and destination for visual effects
        animFromRow = sr;
        animFromCol = sc;
        animToRow = tr;
        animToCol = tc;
        
        // Keep history navigation quick; let user settings control live move speed.
        final int steps = forceAnimate ? 14 : moveAnimationSteps;      // stepping through moves: 140 ms
        final int delay = forceAnimate ? 10 : moveAnimationDelayMs;
        final long durationNanos = (overrideAnimMs > 0 && !forceAnimate)
                ? overrideAnimMs * 1_000_000L
                : Math.max(1L, (long) steps * delay) * 1_000_000L;
        
        final int displaySr = boardFlipped ? (7 - sr) : sr;
        final int displaySc = boardFlipped ? (7 - sc) : sc;
        final int displayTr = boardFlipped ? (7 - tr) : tr;
        final int displayTc = boardFlipped ? (7 - tc) : tc;
        
        int sx = displaySc * SQUARE_SIZE, sy = displaySr * SQUARE_SIZE;
        int ex = displayTc * SQUARE_SIZE, ey = displayTr * SQUARE_SIZE;
        
        int rookSx = 0, rookEx = 0;
        if (isCastling) {
            int rookCol = (tc == 6) ? 7 : 0;
            int newRookCol = (tc == 6) ? 5 : 3;
            
            int displayRookCol = boardFlipped ? (7 - rookCol) : rookCol;
            int displayNewRookCol = boardFlipped ? (7 - newRookCol) : newRookCol;
            
            rookSx = displayRookCol * SQUARE_SIZE;
            rookEx = displayNewRookCol * SQUARE_SIZE;
        }
        
        final int finalRookSx = rookSx;
        final int finalRookEx = rookEx;

        // Put the piece at its starting square right away. A repaint can come before the
        // first tick below, and until then animX/animY still held where the PREVIOUS move
        // ended -- so the moving piece flashed for a frame on that other square (e.g. your
        // queen showing up where the opponent's pawn had just landed).
        animProgress = 0.0;
        animX = sx;
        animY = sy;
        animXf = sx;
        animYf = sy;
        if (isCastling) {
            animRookX = finalRookSx;
            animRookY = displaySr * SQUARE_SIZE;
            animRookXf = animRookX;
            animRookYf = animRookY;
        }

        Timer timer = new Timer(AnimationTiming.FRAME_DELAY_MS, null);
        final long startedAtNanos = System.nanoTime();

        timer.addActionListener(e -> {
            double linearT = Math.min(
                    1.0,
                    (System.nanoTime() - startedAtNanos) / (double) durationNanos);
            
            // Apply easing function for smooth acceleration/deceleration
            double t = easeInOutCubic(linearT);
            
            // Store animation progress for visual effects
            animProgress = linearT;
            
            // where the piece was last frame (that spot is redrawn too)
            float oldX = animXf, oldY = animYf, oldRX = animRookXf, oldRY = animRookYf;
            // fractions of a pixel are kept: the piece glides instead of stepping pixel by pixel
            animXf = (float) (sx + t * (ex - sx));
            animYf = (float) (sy + t * (ey - sy));
            animX = Math.round(animXf);
            animY = Math.round(animYf);
            
            if (isCastling) {
                animRookXf = (float) (finalRookSx + t * (finalRookEx - finalRookSx));
                animRookYf = displaySr * SQUARE_SIZE;
                animRookX = Math.round(animRookXf);
                animRookY = Math.round(animRookYf);
            }
            
            // only the bits that change are redrawn (the piece's old and new spot, both
            // squares of the move), and the frame goes to the screen straight away
            paintMoveFrame(oldX, oldY, isCastling ? oldRX : Float.NaN, oldRY, displaySr, displaySc, displayTr, displayTc,
                    isCastling ? finalRookSx : -1, isCastling ? finalRookEx : -1);

            if (linearT >= 1.0) {
                timer.stop();
                animProgress = 0.0; // Reset progress
                animFromRow = animFromCol = animToRow = animToCol = -1; // Reset animation squares
                done.run();
            }
        });
        timer.start();
    }

    // â”€â”€â”€ animated (click-click) â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€
    void executeAnimated(int fromRow, int fromCol, int toRow, int toCol) {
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
        final boolean fEnPassant   = isEnPassant;
        final boolean fCastling    = isCastling;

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
                bomberConsumePending = false;
                bomberConsumeSideWhite = false;
                endermanConsumePending = false;
                endermanConsumeSideWhite = false;
                animating = false;
                animPiece = null;
                repaint();
                return;
            }
            if (!applyAtomicExplosionIfNeeded(movingPiece, capturedHolder[0], toRow, toCol)) {
                for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) board[r][c] = boardBeforeMove[r][c];
                if (spellSnapshot != null) restoreSpellSnapshot(spellSnapshot);
                bomberConsumePending = false;
                bomberConsumeSideWhite = false;
                endermanConsumePending = false;
                endermanConsumeSideWhite = false;
                animating = false;
                animPiece = null;
                repaint();
                return;
            }
            if (bombTriggered) capturedHolder[0] = null;

            String promotionSymbol = handlePromotion(movingPiece, fromRow, fromCol, toRow, toCol);

            animating = false;
            animPiece = null;

            commitMove(movingPiece, fromRow, fromCol, toRow, toCol, boardBeforeMove,
                       capturedHolder[0], fCastling, fEnPassant, promotionSymbol);
            repaint();
        });
    }

    // â”€â”€â”€ shared helpers â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

    boolean shouldAnimateBomberCapture(Piece movingPiece, int toRow, int toCol) {
        if (!isSpellChessMode() || !(movingPiece instanceof Rook)) return false;
        if (movingPiece.getBombRookTurnsRemaining() <= 0) return false;
        Piece target = inBounds(toRow, toCol) ? board[toRow][toCol] : null;
        return target != null && target.isWhite() != movingPiece.isWhite()
                && !(target instanceof King) && target.getShieldedTurnsRemaining() <= 0;
    }

    void startBomberCaptureAnimation(
            Piece rook,
            int fromRow,
            int fromCol,
            int toRow,
            int toCol) {
        if (bomberCaptureTimer != null) bomberCaptureTimer.stop();
        BomberCaptureFx fx = new BomberCaptureFx();
        fx.rook = rook;
        fx.fromRow = fromRow;
        fx.fromCol = fromCol;
        fx.toRow = toRow;
        fx.toCol = toCol;
        fx.startMs = System.currentTimeMillis();
        bomberCaptureFx = fx;
        animating = true;

        bomberCaptureTimer = new Timer(AnimationTiming.FRAME_DELAY_MS, e -> {
            long elapsed = System.currentTimeMillis() - fx.startMs;
            if (elapsed < BOMBER_CHARGE_MS) {
                repaint();
                return;
            }
            fx.rushing = true;
            fx.rushProgress = Math.min(1f,
                    (elapsed - BOMBER_CHARGE_MS) / (float) BOMBER_RUSH_MS);
            repaint();
            if (fx.rushProgress < 1f) return;

            ((Timer) e.getSource()).stop();
            bomberCaptureTimer = null;
            completingBomberCapture = true;
            bomberCaptureFx = null;
            animating = false;
            executeInstant(fromRow, fromCol, toRow, toCol);
            completingBomberCapture = false;
        });
        bomberCaptureTimer.setCoalesce(true);
        bomberCaptureTimer.start();
        repaint();
    }

    boolean applyBombExplosionIfNeeded(Piece movingPiece, Piece capturedPiece, int captureRow, int captureCol) {
        if (!isSpellChessMode()) return true;
        if (!(movingPiece instanceof Rook)) return true;
        if (capturedPiece == null) return true;
        if (movingPiece.getBombRookTurnsRemaining() <= 0) return true;

        addCapturedPieceToOwner(capturedPiece.isWhite(), capturedPiece);
        movingPiece.setBombRookTurnsRemaining(0);

        for (int r = captureRow - 1; r <= captureRow + 1; r++) {
            for (int c = captureCol - 1; c <= captureCol + 1; c++) {
                if (!inBounds(r, c)) continue;
                Piece p = board[r][c];
                if (p == null || p instanceof King) continue;
                addCapturedPieceToOwner(p.isWhite(), p);
                board[r][c] = null;
            }
        }
        boolean valid = !isKingInCheckFor(movingPiece.isWhite());
        if (valid) startBomberCloudFx(captureRow, captureCol);
        return valid;
    }

    boolean applyAtomicExplosionIfNeeded(Piece movingPiece, Piece capturedPiece, int captureRow, int captureCol) {
        if (!isAtomicMode()) return true;
        if (capturedPiece == null) return true;

        startAtomicNukeFx(captureRow, captureCol);     // the Spell Chess nuke's blast
        // the bang lands 0.3 s in, with the blast rather than the moment the piece arrives
        events.publish(GameEvent.of(GameEvent.Kind.EXPLOSION));
        applyAtomicExplosionAt(captureRow, captureCol);
        return true;      // even if it took your own king with it: that's a loss, not an illegal move
    }

    void applyAtomicExplosionAt(int centerRow, int centerCol) {
        for (int r = centerRow - 1; r <= centerRow + 1; r++) {
            for (int c = centerCol - 1; c <= centerCol + 1; c++) {
                if (!inBounds(r, c)) continue;
                Piece p = board[r][c];
                if (p == null) continue;

                boolean isCenter = (r == centerRow && c == centerCol);
                if (!AtomicRules.destroyedByBlast(p instanceof Pawn, isCenter)) continue;
                // a king going up: remember where it was blown up (its end-of-game badge goes
                // there -- the capture square, if the king itself made the capture)
                if (p instanceof King) atomicKingGoneAt[p.isWhite() ? 0 : 1] = new int[] {r, c};
                board[r][c] = null;
            }
        }
    }

    /**
     * The captured piece's exit animation (see CaptureFx), drawn above the board so a
     * piece taken on the top rank isn't cut off. Off when move animations are turned off,
     * and in Atomic, which has its own explosion.
     */
    void playCaptureFx(Piece captured, int row, int col) {
        playCaptureFx(captured, row, col, null, -1, -1);
    }

    /** {@code capturer} standing on (capRow, capCol) is drawn in front of the vanishing piece. */
    void playCaptureFx(Piece captured, int row, int col, Piece capturer, int capRow, int capCol) {
        if (!animationsEnabled || isAtomicMode() || captured == null || !inBounds(row, col)) return;
        try {
            int dr = boardFlipped ? 7 - row : row, dc = boardFlipped ? 7 - col : col;
            double scale = renderScale();
            int x0 = (int) Math.round(dc * SQUARE_SIZE * scale), y0 = (int) Math.round(dr * SQUARE_SIZE * scale);
            int side = (int) Math.round(SQUARE_SIZE * scale);
            boolean sameSquare = capturer != null && capRow == row && capCol == col;
            CaptureFx.play(this, captured, new Rectangle(x0, y0, side, side),
                    sameSquare ? capturer : null,
                    sameSquare ? () -> inBounds(capRow, capCol) && board[capRow][capCol] == capturer : null);
        } catch (Exception ignored) {
            // a missing animation must never get in the way of the move itself
        }
    }

Color getArrowColor(boolean green) {
    if (arrowColorOverride != null) return arrowColorOverride;
    return green ? new Color(124, 201, 92, 185) : new Color(244, 188, 52, 185);
}

    // Confetti: continuous party poppers from both bottom corners
    void startConfetti() {
        stopConfetti();
        int w = getWidth(), h = getHeight();
        spawnBurst(0, h, -1);
        spawnBurst(w, h, 1);
        // Re-burst every 1100ms â€” runs forever until stopConfetti()
        rebursterTimer = new Timer(1100, ev -> {
            spawnBurst(0, getHeight(), -1);
            spawnBurst(getWidth(), getHeight(), 1);
        });
        rebursterTimer.start();
        // Physics loop
        confettiTimer = new Timer(AnimationTiming.FRAME_DELAY_MS, ev -> {
            int bh = getHeight();
            double dt = AnimationTiming.FRAME_SCALE_FROM_16_MS;
            synchronized (particles) {
                for (Particle p : particles) {
                    p.x += p.vx * dt;
                    p.y += p.vy * dt;
                    p.vy += p.gravity * dt;
                    p.vx *= Math.pow(0.99, dt);
                    p.angle += p.spin * dt;
                }
                particles.removeIf(pp -> pp.y > bh + 60);
            }
            repaint();
        });
        confettiTimer.start();
    }

    void spawnBurst(int ox, int oy, int side) {
        java.util.Random rnd = new java.util.Random();
        for (int i = 0; i < 70; i++) {
            Color c = CONFETTI_COLORS[rnd.nextInt(CONFETTI_COLORS.length)];
            double base  = (side < 0) ? Math.toRadians(-115) : Math.toRadians(-155);
            double angle = base + rnd.nextDouble() * Math.toRadians(80);
            double speed = 4.5 + rnd.nextDouble() * 8.5;
            int size = 6 + rnd.nextInt(8);
            Particle p = new Particle(ox, oy,
                Math.cos(angle) * speed, Math.sin(angle) * speed,
                c, size, (rnd.nextDouble() - 0.5) * 0.25, rnd.nextBoolean(), false);
            p.alpha = 1.0f;
            particles.add(p);
        }
    }

    JLayeredPane getVisibleFireballOverlayLayer() {
        JRootPane visibleRoot = SwingUtilities.getRootPane(this);
        if (visibleRoot != null && visibleRoot.isShowing()) {
            return visibleRoot.getLayeredPane();
        }
        if (gameController != null && gameController.isShowing()) {
            return gameController.getLayeredPane();
        }
        return null;
    }

    void ensureFireballOverlayPanel() {
        if (fireballOverlayPanel != null && fireballOverlayPanel.isShowing()) return;
        if (fireballOverlayPanel != null && fireballOverlayLayer != null) {
            fireballOverlayLayer.remove(fireballOverlayPanel);
            fireballOverlayPanel = null;
            fireballOverlayLayer = null;
        }

        JLayeredPane layered = getVisibleFireballOverlayLayer();
        if (layered == null) return;
        fireballOverlayLayer = layered;
        fireballOverlayPanel = new javax.swing.JPanel(null) {
            @Override public boolean isOpaque() { return false; }
            @Override public boolean contains(int x, int y) { return false; }
            @Override protected void paintComponent(Graphics g) {
                if (fireballImpactFx.isEmpty()) return;
                Graphics2D gc = (Graphics2D) g.create();
                gc.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                java.awt.Point boardOrigin = javax.swing.SwingUtilities.convertPoint(
                    ((Board) BoardEffects.this), new java.awt.Point(0, 0), this);
                gc.translate(boardOrigin.x, boardOrigin.y);
                gc.scale(renderScale(), renderScale());
                drawFireballImpactFx(gc, 0, 0, BOARD_SIZE, BOARD_SIZE);
                gc.dispose();
            }
        };
        fireballOverlayPanel.setOpaque(false);
        fireballOverlayPanel.setBounds(0, 0, layered.getWidth(), layered.getHeight());
        layered.add(fireballOverlayPanel, JLayeredPane.DRAG_LAYER);
        layered.moveToFront(fireballOverlayPanel);
        layered.revalidate();
        layered.repaint();
    }

    // Poop rain: continuous falling from random x positions when white loses
    void startPoopRain() {
        stopConfetti();

        // Install a transparent overlay on the root pane glass pane of the parent frame
        // so poop renders above the JDialog popup
        if (gameController != null) {
            poopOverlayPanel = new javax.swing.JPanel(null) {
                @Override public boolean isOpaque() { return false; }
                @Override protected void paintComponent(Graphics g) {
                    Graphics2D gc = (Graphics2D) g.create();
                    gc.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    // Translate from frame coords to board coords
                    java.awt.Point boardOrigin = javax.swing.SwingUtilities.convertPoint(
                        ((Board) BoardEffects.this), new java.awt.Point(0, 0), this);
                    synchronized (particles) {
                        for (Particle p : particles) {
                            if (!p.isPoop) continue;
                            java.awt.geom.AffineTransform at = gc.getTransform();
                            gc.translate(boardOrigin.x + p.x, boardOrigin.y + p.y);
                            gc.rotate(p.angle);
                            gc.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, p.alpha));
                            gc.setFont(new Font("Segoe UI Emoji", Font.PLAIN, p.size));
                            gc.setColor(new Color(101, 55, 0));
                            gc.drawString(new String(Character.toChars(0x1F4A9)), -p.size / 2, p.size / 2);
                            gc.setTransform(at);
                        }
                    }
                    gc.dispose();
                }
            };
            poopOverlayPanel.setOpaque(false);
            javax.swing.JRootPane root = gameController.getRootPane();
            root.setGlassPane(poopOverlayPanel);
            poopOverlayPanel.setVisible(true);
        }

        int w = getWidth();
        spawnPoopWave(w);
        // Spawn a new wave of droppings every 380ms continuously
        poopSpawnTimer = new Timer(380, ev -> spawnPoopWave(getWidth()));
        poopSpawnTimer.start();
        // Physics loop â€” repaint the overlay panel each frame
        confettiTimer = new Timer(AnimationTiming.FRAME_DELAY_MS, ev -> {
            int bh = getHeight();
            double dt = AnimationTiming.FRAME_SCALE_FROM_16_MS;
            synchronized (particles) {
                for (Particle p : particles) {
                    if (!p.isPoop) continue;
                    p.x += p.vx * dt;
                    p.y += p.vy * dt;
                    p.vy += p.gravity * 0.5 * dt;
                    p.angle += p.spin * dt;
                }
                particles.removeIf(pp -> pp.isPoop && pp.y > bh + 60);
            }
            if (poopOverlayPanel != null) poopOverlayPanel.repaint();
        });
        confettiTimer.start();
    }

    void spawnPoopWave(int w) {
        java.util.Random rnd = new java.util.Random();
        int count = 5 + rnd.nextInt(4);
        for (int i = 0; i < count; i++) {
            double x  = 10 + rnd.nextDouble() * (w - 20);
            double vx = (rnd.nextDouble() - 0.5) * 1.2;
            double vy = 1.5 + rnd.nextDouble() * 2.5;
            int size = 28 + rnd.nextInt(18);
            Particle p = new Particle(x, -size, vx, vy,
                new Color(101, 55, 0), size, (rnd.nextDouble() - 0.5) * 0.08, false, true);
            p.gravity = 0.05 + rnd.nextDouble() * 0.05;
            p.alpha   = 1.0f;
            particles.add(p);
        }
    }

    void stopConfetti() {
        if (confettiTimer  != null) { confettiTimer.stop();   confettiTimer  = null; }
        if (rebursterTimer != null) { rebursterTimer.stop();  rebursterTimer = null; }
        if (poopSpawnTimer != null) { poopSpawnTimer.stop();  poopSpawnTimer = null; }
        particles.clear();
        // Remove the poop glass pane overlay if present
        if (poopOverlayPanel != null) {
            poopOverlayPanel.setVisible(false);
            if (gameController != null) {
                javax.swing.JPanel blank = new javax.swing.JPanel();
                blank.setOpaque(false);
                gameController.getRootPane().setGlassPane(blank);
            }
            poopOverlayPanel = null;
        }
        repaint();
    }


    // â”€â”€â”€ Custom checkmate popup with image â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€
    void showCheckmatePopup(boolean whiteWins, SoundManager.SoundHandle soundHandle) {
        // the game's own result window (centred on the board); sound and confetti stop when it closes
        Runnable stop = () -> {
            SoundManager.stopSound(soundHandle);
            stopConfetti();
        };
        if (gameController != null) {
            gameController.showCheckmateResult(whiteWins, stop);
        } else {
            GameDialogs.info(this, "Checkmate", whiteWins ? "White wins!" : "Black wins!");
            stop.run();
        }
    }
}
