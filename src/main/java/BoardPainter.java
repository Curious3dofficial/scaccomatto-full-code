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
 * Drawing the game board: squares, pieces, highlights, fog and overlays.
 */
abstract class BoardPainter extends BoardEffects {

    double renderScale() {
        return Math.max(0.01, Math.min(getWidth(), getHeight()) / (double) BOARD_SIZE);
    }

    void drawSelectedSquareGlow(Graphics2D g2, int x, int y) {
        long now = System.currentTimeMillis();
        float fade = Math.min(1f, (now - selectedGlowStartedAt) / 160f);
        fade = 1f - (float) Math.pow(1f - fade, 3);
        float pulse = 0.5f + 0.5f * (float) Math.sin(now * (2.0 * Math.PI / 1450.0));
        int centerAlpha = Math.round((78 + pulse * 18) * fade);
        int midAlpha = Math.round((35 + pulse * 10) * fade);
        float centerX = x + SQUARE_SIZE / 2f;
        float centerY = y + SQUARE_SIZE / 2f;
        float radius = SQUARE_SIZE * 0.72f;

        RadialGradientPaint glow = new RadialGradientPaint(
            centerX,
            centerY,
            radius,
            new float[] {0f, 0.48f, 1f},
            new Color[] {
                new Color(255, 252, 180, centerAlpha),
                new Color(255, 232, 92, midAlpha),
                new Color(255, 218, 45, 0)
            }
        );
        Paint oldPaint = g2.getPaint();
        g2.setPaint(glow);
        g2.fillRect(x, y, SQUARE_SIZE, SQUARE_SIZE);
        g2.setPaint(oldPaint);
    }

    void drawFireIcon(Graphics2D g2d, int x, int y, int size) {
        Graphics2D gf = (Graphics2D) g2d.create();
        gf.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        int outerW = size;
        int outerH = size + 4;
        int outerX = x;
        int outerY = y + 1;
        int[] ox = {outerX + outerW / 2, outerX + outerW - 1, outerX + outerW / 2, outerX + 1};
        int[] oy = {outerY, outerY + outerH / 2, outerY + outerH, outerY + outerH / 2};
        gf.setColor(new Color(214, 56, 25, 235));
        gf.fillPolygon(ox, oy, 4);

        int midW = Math.max(6, size - 4);
        int midH = Math.max(8, size);
        int midX = x + (size - midW) / 2;
        int midY = y + 3;
        int[] mx = {midX + midW / 2, midX + midW - 1, midX + midW / 2, midX + 1};
        int[] my = {midY, midY + midH / 2, midY + midH, midY + midH / 2};
        gf.setColor(new Color(245, 144, 29, 240));
        gf.fillPolygon(mx, my, 4);

        int inW = Math.max(4, size - 8);
        int inH = Math.max(6, size - 4);
        int inX = x + (size - inW) / 2;
        int inY = y + 6;
        int[] ix = {inX + inW / 2, inX + inW - 1, inX + inW / 2, inX + 1};
        int[] iy = {inY, inY + inH / 2, inY + inH, inY + inH / 2};
        gf.setColor(new Color(255, 225, 120, 245));
        gf.fillPolygon(ix, iy, 4);

        // Periodic glaze sweep over the icon (top-left -> bottom-right).
        Polygon outerDiamond = new Polygon(ox, oy, 4);
        Shape oldClip = gf.getClip();
        gf.setClip(outerDiamond);
        float phase = (System.currentTimeMillis() % 2900L) / 2900f;
        float sweep = x - size + phase * (size * 3.0f);
        float bandHalf = Math.max(2.0f, size * 0.18f);
        float cx = x + size * 0.5f;
        float cy = y + (size + 4) * 0.5f;
        gf.rotate(Math.toRadians(45), cx, cy);
        LinearGradientPaint glaze = new LinearGradientPaint(
            sweep - bandHalf, cy, sweep + bandHalf, cy,
            new float[]{0f, 0.5f, 1f},
            new Color[]{
                new Color(255, 255, 255, 0),
                new Color(255, 250, 220, 185),
                new Color(255, 255, 255, 0)
            }
        );
        gf.setPaint(glaze);
        gf.fillRect(x - size * 2, y - size * 2, size * 5, size * 5);
        gf.setClip(oldClip);

        gf.dispose();
    }

    /** The exploded king coming back: fading in (and settling from a touch smaller). */
    void drawFadingThreeCheckKing(Graphics g, Piece king, int x, int y) {
        float t = Math.min(1f, (System.currentTimeMillis() - threeCheckFadeStartMs) / (float) THREE_CHECK_KING_FADE_MS);
        float e = 1f - (1f - t) * (1f - t);
        if (e >= 0.999f) { king.draw(g, x, y); return; }
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, e)));
        float sc = 0.88f + 0.12f * e;
        g2.translate(x + SQUARE_SIZE / 2f, y + SQUARE_SIZE / 2f);
        g2.scale(sc, sc);
        king.draw(g2, -SQUARE_SIZE / 2, -SQUARE_SIZE / 2);
        g2.dispose();
    }

    void drawAtomicExplosionFx(Graphics2D g2d) {
        if (atomicExplosionFx.isEmpty()) return;
        if (explosionOverlayFrames.isEmpty()) return;
        long now = System.currentTimeMillis();
        Graphics2D ge = (Graphics2D) g2d.create();
        ge.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        for (AtomicExplosionFx fx : atomicExplosionFx) {
            long elapsedMs = now - fx.startMs;
            int frameIdx = (int) (elapsedMs / EXPLOSION_FRAME_MS);
            if (frameIdx < 0 || frameIdx >= explosionOverlayFrames.size()) continue;
            BufferedImage frame = explosionOverlayFrames.get(frameIdx);
            if (frame == null) continue;

            float tailFade = 1.0f;
            long baseFadeWindowMs = Math.min(EXPLOSION_FADE_TAIL_MS, fx.durationMs);
            long fadeWindowMs = Math.min(fx.durationMs, Math.round(baseFadeWindowMs * 1.55f));
            long fadeLeadMs = 900L; // Start fading a bit earlier, but keep a continuous fade to the full duration.
            long fadeStartMs = Math.max(0L, fx.durationMs - fadeWindowMs - fadeLeadMs);
            if (elapsedMs > fadeStartMs) {
                double fadeProgress = Math.max(0.0, Math.min(1.0, (elapsedMs - fadeStartMs) / (double) Math.max(1L, fx.durationMs - fadeStartMs)));
                tailFade = (float) Math.pow(1.0 - fadeProgress, 1.35);
            }
            int dc = boardFlipped ? (7 - fx.centerCol) : fx.centerCol;
            int dr = boardFlipped ? (7 - fx.centerRow) : fx.centerRow;
            int cx = dc * SQUARE_SIZE + SQUARE_SIZE / 2;
            int cy = dr * SQUARE_SIZE + SQUARE_SIZE / 2;
            int drawH = SQUARE_SIZE * ATOMIC_FX_TILE_SPAN;
            int drawW = getExplosionWidthForHeight(frame, drawH);
            int x = cx - drawW / 2;
            int y = cy - drawH / 2;
            ge.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, tailFade));
            
            // Apply blur to the overlay frame
            BufferedImage blurredFrame = applyBlurToFrame(frame, frameIdx);
            ge.drawImage(blurredFrame, x, y, drawW, drawH, null);
        }

        ge.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1.0f));
        ge.dispose();
    }

    void drawFireballImpactFx(Graphics2D g2d) {
        drawFireballImpactFx(g2d, 0, 0, SQUARE_SIZE * 8, SQUARE_SIZE * 8);
    }

    void drawFireballImpactFx(Graphics2D g2d, int boardOriginX, int boardOriginY, int boardW, int boardH) {
        if (fireballImpactFx.isEmpty()) return;
        ensureFireballMissileFrames();
        ensureFireballImpactFlashSprite();
        ensureFireballSmokeSprite();
        ensureBomberShadowSilhouetteSprite();
        long now = System.currentTimeMillis();
        Graphics2D ge = (Graphics2D) g2d.create();
        ge.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        for (FireballImpactFx fx : fireballImpactFx) {
            long elapsedMs = now - fx.startMs;
            if (fx.cloudOnly) {
                int dc = boardFlipped ? (7 - fx.col) : fx.col;
                int dr = boardFlipped ? (7 - fx.row) : fx.row;
                int cx = boardOriginX + dc * SQUARE_SIZE + SQUARE_SIZE / 2;
                int cy = boardOriginY + dr * SQUARE_SIZE + SQUARE_SIZE / 2;
                int span = SQUARE_SIZE * 3;
                Shape oldClip = ge.getClip();
                ge.clipRect(cx - span / 2, cy - span / 2, span, span);
                Graphics2D gc = (Graphics2D) ge.create();
                gc.translate(cx, cy);
                gc.scale(fx.cloudScale, fx.cloudScale);
                gc.translate(-cx, -cy);
                drawFireballSmokePlume(
                        gc,
                        fx,
                        boardOriginX,
                        boardOriginY,
                        0L,
                        Math.max(0L, elapsedMs));
                gc.dispose();
                ge.setClip(oldClip);
                continue;
            }
            float t = (float) (elapsedMs / (double) Math.max(1L, fx.durationMs));
            int dc = boardFlipped ? (7 - fx.col) : fx.col;
            int dr = boardFlipped ? (7 - fx.row) : fx.row;
            int squareX = boardOriginX + dc * SQUARE_SIZE;
            int squareY = boardOriginY + dr * SQUARE_SIZE;

            // Keep the target piece visible while waiting for delayed fireball start.
            if (elapsedMs < 0L) {
                if (fx.victimPiece != null) {
                    ge.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1.0f));
                    fx.victimPiece.draw(ge, squareX, squareY);
                }
                continue;
            }

            if (t > 1f) continue;

            float tailFade = 1.0f;
            long fadeWindowMs = Math.min(EXPLOSION_FADE_TAIL_MS, fx.durationMs);
            long fadeStartMs = fx.durationMs - fadeWindowMs;
            if (elapsedMs > fadeStartMs) {
                long remainingMs = fx.durationMs - elapsedMs;
                tailFade = (float) Math.max(0.0, Math.min(1.0, remainingMs / (double) fadeWindowMs));
            }

            int cx = squareX + SQUARE_SIZE / 2;
            int cy = squareY + SQUARE_SIZE / 2;
            float unit = SQUARE_SIZE * FIREBALL_OVERLAY_SCALE;
            float impactT = FIREBALL_IMPACT_T;
            float nukeImpactT = Math.max(0.05f, Math.min(impactT, impactT / Math.max(0.01f, FIREBALL_NUKE_TRAVEL_BOOST)));
            long impactMs = Math.round(fx.durationMs * nukeImpactT);

            if (fx.victimPiece != null) {
                // Keep victim fully visible until impact flash; then hide instantly.
                if (elapsedMs < impactMs) {
                    ge.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, tailFade));
                    fx.victimPiece.draw(ge, squareX, squareY);
                }
            }

            long shadowDurationMs = Math.max(
                1L,
                Math.round(FIREBALL_OVERLAY_DURATION_MS / Math.max(0.01f, FIREBALL_BASE_TRAVEL_SPEED_SCALE * FIREBALL_BOMBER_SPEED_MULT))
            );
            float shadowTimelineT = Math.max(0f, Math.min(1f, elapsedMs / (float) Math.max(1L, shadowDurationMs)));
            float shadowPlaneT = Math.max(0f, Math.min(1f, shadowTimelineT / Math.max(0.01f, impactT)));
            float offscreenApproach = SQUARE_SIZE * SPELL_CHESS_NUKE_APPROACH_START_BELOW_BOARD_SQ;
            float bomberStartY = fx.shadowTopToBottom ? -offscreenApproach : boardH + offscreenApproach;
            float bomberEndY = fx.shadowTopToBottom ? boardH + SQUARE_SIZE * 1.2f : -SQUARE_SIZE * 1.2f;
            float shadowY = bomberStartY + ((bomberEndY - bomberStartY) * shadowPlaneT);
            float planeX = cx;
            float missileTravelT = Math.max(0f, Math.min(1f, t / Math.max(0.01f, nukeImpactT)));

            long postImpactElapsedMs = Math.max(0L, elapsedMs - impactMs);
            long postImpactCloudElapsedMs = Math.max(0L, postImpactElapsedMs - FIREBALL_SMOKE_DELAY_MS);
            long vignetteEndMs = impactMs + getFireballSmokeTotalDurationMs();
            long effectEndMs = Math.max(Math.max(impactMs + FIREBALL_IMPACT_FLASH_DURATION_MS, shadowDurationMs), vignetteEndMs);
            if (elapsedMs > effectEndMs) {
                continue;
            }

            float shadowPulse = (float) Math.max(0.0, 1.0 - Math.abs(shadowPlaneT - 0.55f) * 1.6);
            float shadowFade = 1f;
            if (shadowTimelineT > 0.92f) {
                shadowFade = (float) Math.max(0.0, (1.0 - shadowTimelineT) / 0.08);
            }
            float approachReveal = Math.max(0f, Math.min(1f, missileTravelT / 0.16f));
            approachReveal = (float) (0.5 - 0.5 * Math.cos(Math.PI * approachReveal));
            float shadowAlpha = 0.70f * shadowPulse * shadowFade * tailFade * approachReveal;
            if (shadowAlpha > 0f && !fx.noPlane) {
                int shadowW = Math.max(8, Math.round(SQUARE_SIZE * (1.3f - 0.25f * shadowPlaneT)));
                int shadowH = Math.max(6, Math.round(SQUARE_SIZE * (0.44f - 0.08f * shadowPlaneT)));
                ge.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, Math.min(1f, shadowAlpha))));
                int sx = Math.round(planeX - shadowW / 2f);
                int sy = Math.round(shadowY - shadowH / 2f);
                if (bomberShadowSilhouetteSprite != null) {
                    int drawW = Math.max(1, Math.round(shadowW * 2.8f));
                    int drawH = Math.max(1, Math.round(shadowH * 2.8f));
                    Graphics2D gs = (Graphics2D) ge.create();
                    gs.translate(planeX, shadowY);
                    if (fx.shadowTopToBottom) {
                        gs.rotate(Math.PI);
                    }
                    gs.drawImage(bomberShadowSilhouetteSprite, Math.round(-drawW / 2f), Math.round(-drawH / 2f), drawW, drawH, null);
                    gs.dispose();
                } else {
                    ge.setColor(new Color(16, 16, 18, 210));
                    ge.fillOval(sx, sy, shadowW, shadowH);
                }
            }

            float missileX = planeX;
            float missileY = bomberStartY + ((cy - bomberStartY) * missileTravelT);
            double missileHeading = fx.shadowTopToBottom ? Math.PI / 2.0 : -Math.PI / 2.0;

            if (t <= nukeImpactT && !fx.noPlane) {
                Graphics2D gm = (Graphics2D) ge.create();
                gm.translate(missileX, missileY);
                // Sprite has nose-up source orientation, so +90deg aligns it with movement direction.
                gm.rotate(missileHeading + (Math.PI / 2.0));
                gm.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                gm.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                gm.setRenderingHint(RenderingHints.KEY_ALPHA_INTERPOLATION, RenderingHints.VALUE_ALPHA_INTERPOLATION_QUALITY);
                gm.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.97f * tailFade * approachReveal));
                BufferedImage missileFrame = null;
                if (!fireballMissileFrames.isEmpty()) {
                    float frameT = missileTravelT;
                    int frameIndex = Math.round(frameT * Math.max(0, fireballMissileFrames.size() - 1));
                    frameIndex = Math.max(0, Math.min(fireballMissileFrames.size() - 1, frameIndex));
                    missileFrame = fireballMissileFrames.get(frameIndex);
                } else if (fireballMissileSprite != null) {
                    missileFrame = fireballMissileSprite;
                }
                if (missileFrame != null) {
                    // Smooth non-linear shrink with softer acceleration near impact.
                    float shrinkT = missileTravelT;
                    float shrinkEase = (float) Math.pow(shrinkT, 1.45);
                    float sizeScale = 1.28f - (0.56f * shrinkEase); // 1.28 -> 0.72
                    float bodyH = Math.max(16f, SQUARE_SIZE * 0.52f) * 2.0f * sizeScale;
                    float spriteAspect = missileFrame.getWidth() / (float) Math.max(1, missileFrame.getHeight());
                    float bodyW = Math.max(10f, bodyH * spriteAspect);
                    float scaleX = bodyW / Math.max(1f, missileFrame.getWidth());
                    float scaleY = bodyH / Math.max(1f, missileFrame.getHeight());
                    gm.scale(scaleX, scaleY);
                    gm.drawImage(
                        missileFrame,
                        Math.round(-missileFrame.getWidth() * 0.5f),
                        Math.round(-missileFrame.getHeight() * 0.58f),
                        null
                    );
                } else {
                    // Fallback vector missile if sprite is unavailable.
                    float bodyW = Math.max(6f, SQUARE_SIZE * 0.135f);
                    float bodyH = Math.max(14f, SQUARE_SIZE * 0.41f);
                    gm.setColor(new Color(214, 218, 226, 240));
                    gm.fillRoundRect(Math.round(-bodyW * 0.5f), Math.round(-bodyH * 0.58f), Math.round(bodyW), Math.round(bodyH), Math.round(bodyW), Math.round(bodyW));
                    gm.setColor(new Color(116, 122, 132, 220));
                    gm.fillRoundRect(Math.round(-bodyW * 0.36f), Math.round(-bodyH * 0.10f), Math.round(bodyW * 0.72f), Math.round(bodyH * 0.22f), Math.round(bodyW * 0.4f), Math.round(bodyW * 0.4f));
                    gm.setColor(new Color(198, 22, 22, 235));
                    gm.fillRoundRect(Math.round(-bodyW * 0.30f), Math.round(-bodyH * 0.34f), Math.round(bodyW * 0.60f), Math.max(2, Math.round(bodyH * 0.12f)), 3, 3);
                    gm.fillRoundRect(Math.round(-bodyW * 0.30f), Math.round(bodyH * 0.20f), Math.round(bodyW * 0.60f), Math.max(2, Math.round(bodyH * 0.11f)), 3, 3);
                    gm.setColor(new Color(244, 244, 248, 248));
                    gm.fillOval(Math.round(-bodyW * 0.44f), Math.round(-bodyH * 0.78f), Math.round(bodyW * 0.88f), Math.max(4, Math.round(bodyW * 0.58f)));
                    Polygon tailFin = new Polygon();
                    tailFin.addPoint(0, Math.round(bodyH * 0.53f));
                    tailFin.addPoint(Math.round(-bodyW * 0.96f), Math.round(bodyH * 0.26f));
                    tailFin.addPoint(Math.round(bodyW * 0.96f), Math.round(bodyH * 0.26f));
                    gm.setColor(new Color(152, 158, 170, 222));
                    gm.fillPolygon(tailFin);
                }
                gm.dispose();
            }

            float vignetteEnvelope = getFireballVignetteEnvelope(elapsedMs, impactMs);
            if (elapsedMs >= impactMs) {
                float fadeAlpha;
                float shrink;
                float flashT = Math.max(0f, Math.min(1f, postImpactElapsedMs / (float) Math.max(1L, FIREBALL_IMPACT_FLASH_DURATION_MS)));
                fadeAlpha = FIREBALL_FLASH_START_ALPHA * (float) Math.pow(Math.max(0f, 1f - flashT), 1.0);
                shrink = FIREBALL_FLASH_START_SCALE * (float) Math.pow(Math.max(0f, 1f - flashT), 1.4);
                boolean hasFlash = fadeAlpha > 0f && shrink > 0f;
                boolean hasVignette = vignetteEnvelope > 0f;
                if (hasFlash || hasVignette) {
                    // Reuse cached impact overlay buffer
                    if (cachedImpactOverlay == null || cachedOverlayWidth != boardW || cachedOverlayHeight != boardH) {
                        cachedImpactOverlay = new BufferedImage(boardW, boardH, BufferedImage.TYPE_INT_ARGB);
                        cachedImpactBlurOverlay = new BufferedImage(boardW, boardH, BufferedImage.TYPE_INT_ARGB);
                        cachedOverlayWidth = boardW;
                        cachedOverlayHeight = boardH;
                    }
                    BufferedImage impactOverlay = cachedImpactOverlay;
                    Graphics2D go = impactOverlay.createGraphics();
                    go.setComposite(AlphaComposite.getInstance(AlphaComposite.CLEAR));
                    go.fillRect(0, 0, boardW, boardH);
                    go.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    go.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    go.setRenderingHint(RenderingHints.KEY_ALPHA_INTERPOLATION, RenderingHints.VALUE_ALPHA_INTERPOLATION_QUALITY);
                    if (hasVignette) {
                        go.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, Math.min(1f, tailFade))));
                        drawFireballDirectionalCornerVignette(go, boardW, boardH, fx.row < 4, vignetteEnvelope);
                    }

                    // Draw horizontal impact line first so the boom flash layers sit above it.
                    float lineAppearT = Math.max(0f, Math.min(1f, postImpactElapsedMs / (float) Math.max(1L, FIREBALL_IMPACT_FLASH_FADE_IN_MS)));
                    float lineFadeT = Math.max(0f, Math.min(1f, (postImpactElapsedMs - FIREBALL_LINE_FADE_START_MS) / (float) Math.max(1L, FIREBALL_LINE_FADE_DURATION_MS)));
                    float lineShapeT = Math.max(0f, Math.min(1f, postImpactElapsedMs / (float) Math.max(1L, FIREBALL_LINE_FADE_START_MS + FIREBALL_LINE_FADE_DURATION_MS)));
                    float lineStartScale = FIREBALL_FLASH_START_SCALE + (1f - FIREBALL_FLASH_START_SCALE) * lineAppearT;
                    float lineCoreThickness = (SQUARE_SIZE * FIREBALL_FLASH_LINE_MAX_THICKNESS_SQ) * lineStartScale * (float) Math.pow(Math.max(0f, 1f - lineShapeT), 0.9);
                    boolean hasLine = lineFadeT < 1f;
                    if (hasLine && lineCoreThickness > FIREBALL_FLASH_LINE_MIN_THICKNESS_PX) {
                        Graphics2D gl = (Graphics2D) go.create();
                        gl.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        float lineStartAlpha = FIREBALL_FLASH_START_ALPHA + (1f - FIREBALL_FLASH_START_ALPHA) * lineAppearT;
                        float lineAlpha = 0.96f * tailFade * lineStartAlpha;
                        lineAlpha *= (float) Math.pow(Math.max(0f, 1f - lineFadeT), 1.15);
                        float lineCloseT = 1f - (float) Math.pow(1f - lineFadeT, 1.75f);
                        Rectangle clip = gl.getClipBounds();
                        if (clip == null) {
                            clip = new Rectangle(0, 0, boardW, boardH);
                        }
                        float startX = clip.x;
                        float endX = clip.x + clip.width;
                        int x1 = Math.round(startX + (cx - startX) * lineCloseT);
                        int x2 = Math.round(endX - (endX - cx) * lineCloseT);
                        if (x2 <= x1) {
                            gl.dispose();
                            continue;
                        }

                        float redLineThickness = lineCoreThickness * 3.1f;
                        gl.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, lineAlpha * 0.16f));
                        gl.setColor(new Color(255, 64, 44, 255));
                        gl.setStroke(new BasicStroke(redLineThickness, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                        gl.drawLine(x1, cy, x2, cy);

                        float yellowLineThickness = lineCoreThickness * 2.1f;
                        gl.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, lineAlpha * 0.28f));
                        gl.setColor(new Color(255, 225, 118, 255));
                        gl.setStroke(new BasicStroke(yellowLineThickness, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                        gl.drawLine(x1, cy, x2, cy);

                        gl.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, lineAlpha));
                        gl.setColor(new Color(255, 255, 255, 255));
                        gl.setStroke(new BasicStroke(lineCoreThickness, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                        gl.drawLine(x1, cy, x2, cy);
                        gl.dispose();
                    }

                    if (hasFlash && fireballImpactFlashSprite != null) {
                        BufferedImage glowSprite = (fireballImpactFlashSoftSprite != null)
                            ? fireballImpactFlashSoftSprite
                            : fireballImpactFlashSprite;
                        BufferedImage whiteSprite = fireballImpactFlashSprite;
                        float baseH = Math.max(1f, unit * 8.6f * fx.flashScale);
                        float aspect = glowSprite.getWidth() / (float) Math.max(1, glowSprite.getHeight());
                        float drawH = Math.max(1f, baseH * shrink);
                        float drawW = Math.max(1f, drawH * aspect);
                        int glowW = Math.max(1, glowSprite.getWidth());
                        int glowH = Math.max(1, glowSprite.getHeight());
                        float baseScaleX = drawW / glowW;
                        float baseScaleY = drawH / glowH;

                        // Warm yellow same-shape glow around the white core.
                        for (int i = 0; i < FIREBALL_YELLOW_LAYER_SCALES.length; i++) {
                            float layerAlpha = Math.max(0f, Math.min(1f, fadeAlpha * FIREBALL_YELLOW_LAYER_ALPHAS[i]));
                            if (layerAlpha <= 0f) continue;
                            Graphics2D gs = (Graphics2D) go.create();
                            gs.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                            gs.setRenderingHint(RenderingHints.KEY_ALPHA_INTERPOLATION, RenderingHints.VALUE_ALPHA_INTERPOLATION_QUALITY);
                            gs.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, layerAlpha));
                            gs.translate(cx, cy);
                            gs.scale(baseScaleX * FIREBALL_YELLOW_LAYER_SCALES[i], baseScaleY * FIREBALL_YELLOW_LAYER_SCALES[i]);
                            gs.drawImage(glowSprite, FIREBALL_YELLOW_TINT, -glowW / 2, -glowH / 2);
                            gs.dispose();
                        }

                        // Red same-shape glow around the yellow glow.
                        for (int i = 0; i < FIREBALL_RED_LAYER_SCALES.length; i++) {
                            float layerAlpha = Math.max(0f, Math.min(1f, fadeAlpha * FIREBALL_RED_LAYER_ALPHAS[i]));
                            if (layerAlpha <= 0f) continue;
                            Graphics2D gs = (Graphics2D) go.create();
                            gs.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                            gs.setRenderingHint(RenderingHints.KEY_ALPHA_INTERPOLATION, RenderingHints.VALUE_ALPHA_INTERPOLATION_QUALITY);
                            gs.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, layerAlpha));
                            gs.translate(cx, cy);
                            gs.scale(baseScaleX * FIREBALL_RED_LAYER_SCALES[i], baseScaleY * FIREBALL_RED_LAYER_SCALES[i]);
                            gs.drawImage(glowSprite, FIREBALL_RED_TINT, -glowW / 2, -glowH / 2);
                            gs.dispose();
                        }

                        // Soft white feather around the core so transitions are blended.
                        Graphics2D gsSoftWhite = (Graphics2D) go.create();
                        gsSoftWhite.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                        gsSoftWhite.setRenderingHint(RenderingHints.KEY_ALPHA_INTERPOLATION, RenderingHints.VALUE_ALPHA_INTERPOLATION_QUALITY);
                        gsSoftWhite.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, Math.min(1f, fadeAlpha * 0.36f))));
                        gsSoftWhite.translate(cx, cy);
                        gsSoftWhite.scale(baseScaleX * 1.13f, baseScaleY * 1.13f);
                        gsSoftWhite.drawImage(glowSprite, -glowW / 2, -glowH / 2, null);
                        gsSoftWhite.dispose();

                        float coreW = Math.max(1f, drawW * FIREBALL_FLASH_WHITE_CORE_SCALE);
                        float coreH = Math.max(1f, drawH * FIREBALL_FLASH_WHITE_CORE_SCALE);
                        Graphics2D gCore = (Graphics2D) go.create();
                        gCore.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                        gCore.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                        gCore.setRenderingHint(RenderingHints.KEY_ALPHA_INTERPOLATION, RenderingHints.VALUE_ALPHA_INTERPOLATION_QUALITY);
                        gCore.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, Math.min(1f, fadeAlpha))));
                        gCore.translate(cx, cy);
                        gCore.scale(coreW / Math.max(1f, whiteSprite.getWidth()), coreH / Math.max(1f, whiteSprite.getHeight()));
                        gCore.drawImage(
                            whiteSprite,
                            Math.round(-whiteSprite.getWidth() / 2f),
                            Math.round(-whiteSprite.getHeight() / 2f),
                            null
                        );
                        gCore.dispose();
                    } else if (hasFlash) {
                        float r = Math.max(1f, unit * 3.52f * shrink * fx.flashScale);
                        go.setColor(new Color(255, 255, 255, 255));
                        go.fillOval(Math.round(cx - r), Math.round(cy - r), Math.round(r * 2f), Math.round(r * 2f));
                    }

                    go.dispose();
                    BufferedImage overlayToDraw = impactOverlay;
                    if (FIREBALL_USE_FULL_SCREEN_IMPACT_BLUR) {
                        overlayToDraw = blurImpactOverlay(impactOverlay);
                    }
                    ge.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1.0f));
                    ge.drawImage(overlayToDraw, 0, 0, null);
                }
                drawFireballLocalWhiteout(ge, cx, cy, postImpactElapsedMs);
            }
            if (postImpactElapsedMs >= FIREBALL_SMOKE_DELAY_MS) {
                if (fx.cloudScale != 1f) {
                    // a bigger (or smaller) cloud, grown from its own base on the square
                    Graphics2D gc = (Graphics2D) ge.create();
                    float baseY = squareY + SQUARE_SIZE * 0.58f;
                    gc.translate(cx, baseY);
                    gc.scale(fx.cloudScale, fx.cloudScale);
                    gc.translate(-cx, -baseY);
                    drawFireballSmokePlume(gc, fx, boardOriginX, boardOriginY, impactMs, postImpactCloudElapsedMs);
                    gc.dispose();
                } else {
                    drawFireballSmokePlume(ge, fx, boardOriginX, boardOriginY, impactMs, postImpactCloudElapsedMs);
                }
            }
            if (elapsedMs < impactMs && vignetteEnvelope > 0f) {
                Graphics2D gv = (Graphics2D) ge.create();
                gv.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, Math.min(1f, tailFade))));
                drawFireballDirectionalCornerVignette(gv, boardW, boardH, fx.row < 4, vignetteEnvelope);
                gv.dispose();
            }
        }

        ge.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1.0f));
        ge.dispose();
    }

    void drawFireballLocalWhiteout(Graphics2D source, int cx, int cy, long elapsedMs) {
        if (elapsedMs < 0L || elapsedMs > FIREBALL_LOCAL_FLASH_DURATION_MS) return;

        Graphics2D g = (Graphics2D) source.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        // First beat: a tiny, nearly solid impact spark.
        if (elapsedMs <= 55L) {
            float t = elapsedMs / 55f;
            float alpha = 1f - t;
            float radius = SQUARE_SIZE * (0.20f + 0.38f * t);
            g.setComposite(AlphaComposite.getInstance(
                AlphaComposite.SRC_OVER,
                Math.max(0f, Math.min(1f, alpha))
            ));
            g.setColor(Color.WHITE);
            g.fillOval(
                Math.round(cx - radius),
                Math.round(cy - radius),
                Math.round(radius * 2f),
                Math.round(radius * 2f)
            );
        }

        // Second beat: a hard white camera burn feathering across the nearby 3x3 area.
        if (elapsedMs >= 38L) {
            float t = Math.min(1f, (elapsedMs - 38L) / 142f);
            float easedExpansion = 1f - (float) Math.pow(1f - t, 3);
            float alpha = (float) Math.pow(1f - t, 0.72);
            float radius = SQUARE_SIZE * (0.52f + 1.18f * easedExpansion);
            int coreAlpha = Math.round(255f * alpha);
            int midAlpha = Math.round(238f * alpha);
            int edgeAlpha = Math.round(150f * alpha);

            g.setComposite(AlphaComposite.SrcOver);
            g.setPaint(new RadialGradientPaint(
                new Point(cx, cy),
                Math.max(1f, radius),
                new float[]{0f, 0.28f, 0.68f, 1f},
                new Color[]{
                    new Color(255, 255, 255, coreAlpha),
                    new Color(255, 255, 255, midAlpha),
                    new Color(255, 252, 232, edgeAlpha),
                    new Color(255, 245, 205, 0)
                }
            ));
            g.fillOval(
                Math.round(cx - radius),
                Math.round(cy - radius),
                Math.round(radius * 2f),
                Math.round(radius * 2f)
            );
        }
        g.dispose();
    }

    void drawFireballSmokePlume(
        Graphics2D ge,
        FireballImpactFx fx,
        int boardOriginX,
        int boardOriginY,
        long impactMs,
        long postImpactElapsedMs
    ) {
        if (fireballSmokeSprite == null || postImpactElapsedMs < 0L) return;
        if (postImpactElapsedMs > getFireballSmokeTotalDurationMs()) return;

        int dc = boardFlipped ? (7 - fx.col) : fx.col;
        int dr = boardFlipped ? (7 - fx.row) : fx.row;
        float cx = boardOriginX + dc * SQUARE_SIZE + SQUARE_SIZE * 0.5f;
        float baseY = boardOriginY + dr * SQUARE_SIZE + SQUARE_SIZE * 0.58f;

        float smokeT = Math.max(0f, Math.min(1f, postImpactElapsedMs / (float) Math.max(1L, FIREBALL_SMOKE_DURATION_MS)));
        float riseEase = (float) Math.pow(smokeT, 0.82);
        float alphaEnvelope;
        if (smokeT < FIREBALL_SMOKE_FADE_IN_WHITE_END_T) {
            alphaEnvelope = smokeT / FIREBALL_SMOKE_FADE_IN_WHITE_END_T; // fade in white
        } else if (smokeT > FIREBALL_SMOKE_FADE_START_T) {
            float tailT = (smokeT - FIREBALL_SMOKE_FADE_START_T) / Math.max(0.001f, 1f - FIREBALL_SMOKE_FADE_START_T);
            alphaEnvelope = (float) Math.pow(Math.max(0f, 1f - tailT), 1.45);
        } else {
            alphaEnvelope = 1.0f;
        }
        if (alphaEnvelope <= 0f) return;

        int iw = Math.max(1, fireballSmokeSprite.getWidth());
        int ih = Math.max(1, fireballSmokeSprite.getHeight());
        Graphics2D gs = (Graphics2D) ge.create();
        gs.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        gs.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        gs.setRenderingHint(RenderingHints.KEY_ALPHA_INTERPOLATION, RenderingHints.VALUE_ALPHA_INTERPOLATION_QUALITY);

        for (int i = 0; i < 1; i++) {
            float phase = Math.max(0f, Math.min(1f, smokeT * (1.03f + i * 0.08f)));
            float puffRise = FIREBALL_SMOKE_RISE_SQ * FIREBALL_CLOUD_MOTION_RATE_MULT * SQUARE_SIZE * (float) Math.pow(phase, 0.86);
            float puffScale = (FIREBALL_SMOKE_BASE_SCALE_SQ + (0.09f + 0.022f * i) * phase) * FIREBALL_CLOUD_SPRITE_SCALE_MULT;
            float puffAlpha = alphaEnvelope;
            if (puffAlpha <= 0.01f) continue;

            Graphics2D gp = (Graphics2D) gs.create();
            gp.translate(cx, baseY - puffRise - i * SQUARE_SIZE * 0.08f);
            gp.scale(puffScale, puffScale);

            int spriteX = -iw / 2;
            int spriteY = -ih / 2;
            // Bottom region: draw first so it stays under the main cloud layer.
            if (fireballSmallSmokeSprite != null) {
                Graphics2D gpBottom = (Graphics2D) gs.create();
                long smallSmokeMs = Math.max(0L, postImpactElapsedMs - FIREBALL_SMALL_SMOKE_DELAY_MS);
                float smallT = Math.max(0f, Math.min(1f, smallSmokeMs / (float) Math.max(1L, FIREBALL_SMALL_SMOKE_DURATION_MS)));
                float delayedFade = 1.0f;
                long fadeStartMs = Math.round(FIREBALL_SMALL_SMOKE_DURATION_MS * FIREBALL_SMALL_SMOKE_FADE_START_T);
                if (smallSmokeMs > fadeStartMs) {
                    long fadeSpanMs = Math.max(1L, FIREBALL_SMALL_SMOKE_DURATION_MS - fadeStartMs);
                    float fadeT = (smallSmokeMs - fadeStartMs) / (float) fadeSpanMs;
                    fadeT = Math.max(0f, Math.min(1f, fadeT));
                    // Smootherstep keeps both ends gentle so the cloud eases away without popping.
                    float smoothFadeT = fadeT * fadeT * fadeT * (fadeT * (fadeT * 6f - 15f) + 10f);
                    delayedFade = 1f - smoothFadeT;
                }
                float smallFadeInT = Math.max(0f, Math.min(1f, smallT / 0.24f));
                float smallFadeIn = (float) (0.5 - 0.5 * Math.cos(Math.PI * smallFadeInT));
                // Keep bottom cloud on its own fade timeline (not tied to main plume alpha).
                float bottomAlpha = delayedFade * smallFadeIn;
                if (postImpactElapsedMs >= FIREBALL_SMALL_SMOKE_DELAY_MS && bottomAlpha > 0.01f) {
                    int siw = Math.max(1, fireballSmallSmokeSprite.getWidth());
                    int sih = Math.max(1, fireballSmallSmokeSprite.getHeight());
                    // Tiny cloud: delayed appear, subtle fade-in, lower placement, and longer linger.
                    float growthT = (float) Math.pow(Math.max(0f, Math.min(1f, smallT)), 0.55f);
                    float smallScale = 0.231f * FIREBALL_CLOUD_SPRITE_SCALE_MULT * FIREBALL_BOTTOM_CLOUD_SCALE_MULT * (1.0f + 0.18f * growthT);
                    int drawW = Math.max(1, Math.round(siw * smallScale));
                    int drawH = Math.max(1, Math.round(sih * smallScale));
                    int centerX = Math.round(boardOriginX + dc * SQUARE_SIZE + SQUARE_SIZE * 0.5f);
                    int risePx = Math.round(SQUARE_SIZE * 0.08f * FIREBALL_CLOUD_MOTION_RATE_MULT * (float) Math.pow(Math.max(0f, Math.min(1f, smallT)), 0.9f));
                    int centerY = Math.round(boardOriginY + dr * SQUARE_SIZE + SQUARE_SIZE * 0.5f + SQUARE_SIZE * 0.06f) - risePx;
                    int smallX = centerX - (drawW / 2);
                    int smallY = centerY - (drawH / 2);
                    gpBottom.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, Math.min(1f, bottomAlpha))));
                    Graphics2D gSmall = (Graphics2D) gpBottom.create();
                    gSmall.translate(smallX, smallY);
                    gSmall.scale(drawW / (float) siw, drawH / (float) sih);
                    RescaleOp smallTint;
                    if (smallT < FIREBALL_SMALL_SMOKE_FADE_IN_WHITE_END_T) {
                        smallTint = FIREBALL_SMOKE_WHITE_TINT;
                    } else if (smallT < FIREBALL_SMALL_SMOKE_HOLD_WHITE_END_T) {
                        smallTint = FIREBALL_SMOKE_WHITE_TINT;
                    } else if (smallT < FIREBALL_SMALL_SMOKE_TO_WARM_END_T) {
                        float transT = (smallT - FIREBALL_SMALL_SMOKE_HOLD_WHITE_END_T) / (FIREBALL_SMALL_SMOKE_TO_WARM_END_T - FIREBALL_SMALL_SMOKE_HOLD_WHITE_END_T);
                        smallTint = interpolateTint("small-white-warm", FIREBALL_SMOKE_WHITE_TINT, FIREBALL_SMOKE_WARM_TINT, transT);
                    } else if (smallT < FIREBALL_SMALL_SMOKE_TO_GRAY_END_T) {
                        float transT = (smallT - FIREBALL_SMALL_SMOKE_TO_WARM_END_T) / (FIREBALL_SMALL_SMOKE_TO_GRAY_END_T - FIREBALL_SMALL_SMOKE_TO_WARM_END_T);
                        smallTint = interpolateTint("small-warm-gray", FIREBALL_SMOKE_WARM_TINT, FIREBALL_SMOKE_GRAY_TINT, transT);
                    } else {
                        smallTint = FIREBALL_SMOKE_GRAY_TINT;
                    }
                    gSmall.drawImage(fireballSmallSmokeSprite, smallTint, 0, 0);
                    gSmall.dispose();
                }
                gpBottom.dispose();
            }

            // Main plume: render full sprite over the small cloud.
            Graphics2D gpTop = (Graphics2D) gp.create();
            RescaleOp puffTint;
            if (smokeT < FIREBALL_SMOKE_FADE_IN_WHITE_END_T) {
                puffTint = FIREBALL_SMOKE_WHITE_TINT;
            } else if (smokeT < FIREBALL_SMOKE_HOLD_WHITE_END_T) {
                puffTint = FIREBALL_SMOKE_WHITE_TINT;
            } else if (smokeT < FIREBALL_SMOKE_TO_WARM_END_T) {
                float transT = (smokeT - FIREBALL_SMOKE_HOLD_WHITE_END_T) / (FIREBALL_SMOKE_TO_WARM_END_T - FIREBALL_SMOKE_HOLD_WHITE_END_T);
                puffTint = interpolateTint("main-white-warm", FIREBALL_SMOKE_WHITE_TINT, FIREBALL_SMOKE_WARM_TINT, transT);
            } else if (smokeT < FIREBALL_SMOKE_TO_GRAY_END_T) {
                float transT = (smokeT - FIREBALL_SMOKE_TO_WARM_END_T) / (FIREBALL_SMOKE_TO_GRAY_END_T - FIREBALL_SMOKE_TO_WARM_END_T);
                puffTint = interpolateTint("main-warm-gray", FIREBALL_SMOKE_WARM_TINT, FIREBALL_SMOKE_GRAY_TINT, transT);
            } else {
                puffTint = FIREBALL_SMOKE_GRAY_TINT;
            }
            float yellowAlpha = 0f;
            if (smokeT <= FIREBALL_SMOKE_HOLD_WHITE_END_T) {
                yellowAlpha = alphaEnvelope * 0.36f;
            } else if (smokeT < FIREBALL_SMOKE_TO_WARM_END_T) {
                float yellowFadeT = (smokeT - FIREBALL_SMOKE_HOLD_WHITE_END_T) / Math.max(0.001f, FIREBALL_SMOKE_TO_WARM_END_T - FIREBALL_SMOKE_HOLD_WHITE_END_T);
                yellowAlpha = alphaEnvelope * 0.36f * (1f - yellowFadeT);
            }
            if (yellowAlpha > 0f) {
                float yellowScale = FIREBALL_CLOUD_SPRITE_SCALE_MULT * FIREBALL_YELLOW_CLOUD_SCALE_MULT * (1.12f + 0.06f * Math.max(0f, 1f - Math.min(1f, smokeT / FIREBALL_SMOKE_HOLD_WHITE_END_T)));
                Graphics2D gy = (Graphics2D) gpTop.create();
                gy.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, Math.min(1f, yellowAlpha))));
                gy.scale(yellowScale, yellowScale);
                gy.drawImage(fireballSmokeSprite, FIREBALL_SMOKE_YELLOW_SILHOUETTE_TINT, spriteX, spriteY);
                gy.dispose();
            }
            gpTop.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, puffAlpha));
            gpTop.drawImage(fireballSmokeSprite, puffTint, spriteX, spriteY);
            gpTop.dispose();
            gp.dispose();
        }
        gs.dispose();
    }

    void drawFireballDirectionalCornerVignette(Graphics2D g, int w, int h, boolean victimInTopHalf, float intensity) {
        float a = Math.max(0f, Math.min(1f, intensity * FIREBALL_CORNER_VIGNETTE_MAX_ALPHA));
        if (a <= 0f || w <= 0 || h <= 0) return;

        int y = victimInTopHalf ? h : 0;
        float radius = Math.max(80f, Math.min(w, h) * 0.55f);
        float[] dist = new float[] {0f, 1f};
        Color[] colors = new Color[] {
            new Color(28, 18, 10, Math.round(255f * a)),
            new Color(28, 18, 10, 0)
        };

        Graphics2D gl = (Graphics2D) g.create();
        gl.setComposite(AlphaComposite.SrcOver);
        gl.setPaint(new RadialGradientPaint(new Point(0, y), radius, dist, colors));
        gl.fillRect(0, Math.max(0, y - Math.round(radius)), Math.round(radius), Math.round(radius) * 2);
        gl.setPaint(new RadialGradientPaint(new Point(w, y), radius, dist, colors));
        gl.fillRect(Math.max(0, w - Math.round(radius)), Math.max(0, y - Math.round(radius)), Math.round(radius), Math.round(radius) * 2);
        gl.dispose();
    }

    void drawPieceExplosionLighting(Graphics2D g2d) {
        if (pieceExplosionFx.isEmpty()) return;
        long now = System.currentTimeMillis();
        int maxDarkAlpha = 0;
        for (PieceExplosionFx fx : pieceExplosionFx) {
            maxDarkAlpha = Math.max(maxDarkAlpha, getPieceExplosionDarkAlpha(fx, now));
        }
        if (maxDarkAlpha > 0) {
            Graphics2D gd = (Graphics2D) g2d.create();
            gd.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1.0f));
            gd.setColor(new Color(0, 0, 0, Math.max(0, Math.min(210, maxDarkAlpha))));
            gd.fillRect(0, 0, BOARD_SIZE, BOARD_SIZE);
            gd.dispose();
        }
        for (PieceExplosionFx fx : pieceExplosionFx) {
            if (fx.shatterStarted) continue;
            double t = Math.max(0.0, Math.min(1.0, (now - fx.startMs) / (double) Math.max(1L, fx.preDurationMs)));
            int dc = boardFlipped ? (7 - fx.col) : fx.col;
            int dr = boardFlipped ? (7 - fx.row) : fx.row;
            int cx = dc * SQUARE_SIZE + SQUARE_SIZE / 2;
            int cy = dr * SQUARE_SIZE + SQUARE_SIZE / 2;

            Graphics2D gl = (Graphics2D) g2d.create();
            float[] dist = {0f, 0.3f, 1f};
            Color[] colors = {
                new Color(255, 245, 225, (int) Math.round(150 * t)),
                new Color(255, 200, 140, (int) Math.round(80 * t)),
                new Color(255, 180, 120, 0)
            };
            float radius = (float) (SQUARE_SIZE * (1.4 + 2.4 * t));
            gl.setPaint(new RadialGradientPaint(new Point(cx, cy), radius, dist, colors));
            gl.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) (0.9 * t)));
            gl.fillOval((int) (cx - radius), (int) (cy - radius), (int) (radius * 2), (int) (radius * 2));

            gl.dispose();
        }
    }

    void drawPieceExplosionFx(Graphics2D g2d) {
        if (pieceExplosionFx.isEmpty()) return;
        long now = System.currentTimeMillis();
        Graphics2D ge = (Graphics2D) g2d.create();
        ge.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        for (PieceExplosionFx fx : pieceExplosionFx) {
            if (!fx.shatterStarted) {
                drawPreExplosionPiece(ge, fx, now);
            } else {
                drawShatterOverlay(ge, fx, now);
            }
        }
        ge.dispose();
    }

    void drawThreeCheckAmbientRings(Graphics2D g2d) {
        if (!isThreeCheckMode()) return;
        if (!inputEnabled) return;
        if (hasThreeCheckWinner()) return;
        long now = System.currentTimeMillis();

        // White king has been checked by black's delivered checks.
        int[] whiteKingPos = findKingPosition(true);
        if (whiteKingPos != null) {
            int checksOnWhiteKing = Math.max(0, Math.min(2, blackChecksDelivered));
            if (whiteKingRingStage != checksOnWhiteKing) {
                whiteKingRingStage = checksOnWhiteKing;
                whiteKingRingPhaseStartMs = now; // immediate pulse on stage change
            }
            drawThreeCheckAmbientRingAt(g2d, whiteKingPos[0], whiteKingPos[1], checksOnWhiteKing, now, whiteKingRingPhaseStartMs);
        }

        // Black king has been checked by white's delivered checks.
        int[] blackKingPos = findKingPosition(false);
        if (blackKingPos != null) {
            int checksOnBlackKing = Math.max(0, Math.min(2, whiteChecksDelivered));
            if (blackKingRingStage != checksOnBlackKing) {
                blackKingRingStage = checksOnBlackKing;
                blackKingRingPhaseStartMs = now; // immediate pulse on stage change
            }
            drawThreeCheckAmbientRingAt(g2d, blackKingPos[0], blackKingPos[1], checksOnBlackKing, now, blackKingRingPhaseStartMs);
        }
    }

    void drawThreeCheckAmbientRingAt(Graphics2D g2d, int row, int col, int checks, long nowMs, long phaseStartMs) {
        long intervalMs;
        Color ringColor;
        switch (checks) {
            case 0:
                intervalMs = 5000L;
                ringColor = new Color(170, 255, 85); // subtle lime
                break;
            case 1:
                intervalMs = 3000L;
                ringColor = new Color(255, 186, 78); // yellow-orange
                break;
            default:
                intervalMs = 1000L;
                ringColor = new Color(255, 80, 80); // red
                break;
        }

        long pulseDurationMs = Math.max(500L, Math.min(1400L, (long) (intervalMs * 0.72)));
        long elapsedMs = Math.max(0L, nowMs - phaseStartMs);
        long phaseMs = (intervalMs > 0L) ? (elapsedMs % intervalMs) : 0L;
        if (phaseMs > pulseDurationMs) return;
        float phase = phaseMs / (float) pulseDurationMs; // 0..1
        if (checks == 1) {
            phase = Math.min(1.0f, phase * 1.15f); // orange ring expands a bit faster
        }

        int dc = boardFlipped ? (7 - col) : col;
        int dr = boardFlipped ? (7 - row) : row;
        int cx = dc * SQUARE_SIZE + SQUARE_SIZE / 2;
        int cy = dr * SQUARE_SIZE + SQUARE_SIZE / 2;

        float maxOuterRadius = SQUARE_SIZE * THREE_CHECK_RING_MAX_RADIUS_SQ;
        float minCenterRadius = SQUARE_SIZE * 0.26f;
        float bandThickness = (float) (10.0 - 3.0 * phase);
        float maxCenterRadius = Math.max(minCenterRadius, maxOuterRadius - bandThickness * 0.5f);
        float ringRadius = minCenterRadius + phase * (maxCenterRadius - minCenterRadius);
        float opacityBoost = (checks == 1) ? 1.14f : ((checks >= 2) ? 1.474f : 1.0f);
        float ringAlpha = (float) (0.72 * Math.pow(1.0 - phase, 0.95) * opacityBoost * 1.10);
        if (ringAlpha <= 0.004f) return;

        float innerRadius = Math.max(1.0f, ringRadius - bandThickness * 0.5f);
        float outerRadius = Math.max(innerRadius + 1.0f, ringRadius + bandThickness * 0.5f);
        outerRadius = Math.min(maxOuterRadius, outerRadius);
        float feather = Math.max(1.2f, bandThickness * 0.45f);
        float gradOuter = outerRadius + feather;

        float r1 = Math.max(0.001f, (innerRadius - feather) / gradOuter);
        float r2 = Math.max(r1 + 0.001f, Math.min(0.995f, innerRadius / gradOuter));
        float r3 = Math.max(r2 + 0.001f, Math.min(0.997f, outerRadius / gradOuter));
        float r4 = Math.max(r3 + 0.001f, Math.min(0.999f, (outerRadius + feather) / gradOuter));

        float[] stops = new float[] {0.0f, r1, r2, r3, r4, 1.0f};
        Color[] cols = new Color[] {
            withAlpha(ringColor, 0),
            withAlpha(ringColor, (int) Math.round(46 * ringAlpha)),
            withAlpha(ringColor, (int) Math.round(220 * ringAlpha)),
            withAlpha(ringColor, (int) Math.round(160 * ringAlpha)),
            withAlpha(ringColor, (int) Math.round(22 * ringAlpha)),
            withAlpha(ringColor, 0)
        };

        Graphics2D gr = (Graphics2D) g2d.create();
        // the gradient is clear in the middle and at the edge already, so the ring is just one
        // filled circle (cutting a ring-shaped clip out every frame was the slow part)
        gr.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1.0f));
        gr.setPaint(new RadialGradientPaint(new Point(cx, cy), gradOuter, stops, cols));
        int d = (int) Math.ceil(gradOuter * 2.0);
        int x = (int) Math.floor(cx - gradOuter);
        int y = (int) Math.floor(cy - gradOuter);
        gr.fillOval(x, y, d, d);
        gr.dispose();
    }

    void drawPreExplosionPiece(Graphics2D g2d, PieceExplosionFx fx, long nowMs) {
        if (fx.pieceSprite == null) return;
        int dc = boardFlipped ? (7 - fx.col) : fx.col;
        int dr = boardFlipped ? (7 - fx.row) : fx.row;
        int baseX = dc * SQUARE_SIZE;
        int baseY = dr * SQUARE_SIZE;

        double t = Math.max(0.0, Math.min(1.0, (nowMs - fx.startMs) / (double) Math.max(1L, fx.preDurationMs)));
        double scale = 1.0 + 0.28 * t;
        double shakeAmp = 0.35 + 2.0 * t;
        long tick = nowMs / 24L;
        double sx = ((hashToUnit(fx.shakeSeed, tick, 13) * 2.0) - 1.0) * shakeAmp;
        double sy = ((hashToUnit(fx.shakeSeed, tick, 29) * 2.0) - 1.0) * shakeAmp;

        BufferedImage tint = tintPieceToWhite(fx.pieceSprite, (float) t);
        Graphics2D gp = (Graphics2D) g2d.create();
        gp.translate(baseX + SQUARE_SIZE / 2.0 + sx, baseY + SQUARE_SIZE / 2.0 + sy);
        gp.scale(scale, scale);
        gp.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.96f));
        gp.drawImage(tint, -SQUARE_SIZE / 2, -SQUARE_SIZE / 2, SQUARE_SIZE, SQUARE_SIZE, null);
        gp.dispose();
    }

    void drawShatterOverlay(Graphics2D g2d, PieceExplosionFx fx, long nowMs) {
        BufferedImage shardSprite = (fx.shatterSprite != null) ? fx.shatterSprite : fx.pieceSprite;
        if (shardSprite == null || fx.shards.isEmpty()) return;
        double t = Math.max(0.0, Math.min(1.0, (nowMs - fx.shatterStartMs) / (double) Math.max(1L, fx.shatterDurationMs)));
        if (t >= 1.0) return;
        int dc = boardFlipped ? (7 - fx.col) : fx.col;
        int dr = boardFlipped ? (7 - fx.row) : fx.row;
        int baseX = dc * SQUARE_SIZE;
        int baseY = dr * SQUARE_SIZE;
        int cx = baseX + SQUARE_SIZE / 2;
        int cy = baseY + SQUARE_SIZE / 2;
        double gravity = 0.0;
        float alpha = (float) Math.max(0.0, Math.pow(1.0 - t, 1.02));

        // Shockwave band emitted at explosion start.
        double maxRadius = getMaxDistanceToBoardCorner(cx, cy);
        double ringPhase = Math.min(1.0, t * 3.4);
        float ringRadius = (float) (SQUARE_SIZE * 0.55 + ringPhase * maxRadius);
        float ringAlpha = (float) Math.max(0.0, 0.98 * Math.pow(1.0 - ringPhase, 1.35));
        // (the shockwave stays on the board: past the edge it would sweep across the whole screen)
        if (ringAlpha > 0.01f && !badgeOverlayPass) {
            float bandThickness = (float) (46.0 - 14.0 * ringPhase);
            Graphics2D gr = (Graphics2D) g2d.create();
            float innerRadius = Math.max(1.0f, ringRadius - bandThickness * 0.5f);
            float outerRadius = Math.max(innerRadius + 1.0f, ringRadius + bandThickness * 0.5f);
            float feather = Math.max(2.5f, bandThickness * 0.28f);
            float gradOuter = outerRadius + feather;
            float r1 = Math.max(0.001f, (innerRadius - feather) / gradOuter);
            float r2 = Math.max(r1 + 0.001f, Math.min(0.995f, innerRadius / gradOuter));
            float r3 = Math.max(r2 + 0.001f, Math.min(0.997f, outerRadius / gradOuter));
            float r4 = Math.max(r3 + 0.001f, Math.min(0.999f, (outerRadius + feather) / gradOuter));

            float[] stops = new float[] {0.0f, r1, r2, r3, r4, 1.0f};
            Color[] cols = new Color[] {
                new Color(255, 255, 255, 0),
                new Color(255, 255, 255, (int) Math.round(16 * ringAlpha)),
                new Color(255, 255, 255, (int) Math.round(210 * ringAlpha)),
                new Color(255, 255, 255, (int) Math.round(128 * ringAlpha)),
                new Color(255, 255, 255, (int) Math.round(10 * ringAlpha)),
                new Color(255, 255, 255, 0)
            };

            java.awt.geom.Ellipse2D.Float outerEllipse =
                new java.awt.geom.Ellipse2D.Float(cx - (outerRadius + feather), cy - (outerRadius + feather), (outerRadius + feather) * 2f, (outerRadius + feather) * 2f);
            java.awt.geom.Ellipse2D.Float innerEllipse =
                new java.awt.geom.Ellipse2D.Float(cx - Math.max(0f, innerRadius - feather), cy - Math.max(0f, innerRadius - feather),
                    Math.max(0f, innerRadius - feather) * 2f, Math.max(0f, innerRadius - feather) * 2f);
            java.awt.geom.Area annulus = new java.awt.geom.Area(outerEllipse);
            annulus.subtract(new java.awt.geom.Area(innerEllipse));

            Shape oldClip = gr.getClip();
            gr.setClip(annulus);
            gr.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1.0f));
            gr.setPaint(new RadialGradientPaint(new Point(cx, cy), gradOuter, stops, cols));
            int d = (int) Math.ceil(gradOuter * 2.0);
            int x = (int) Math.floor(cx - gradOuter);
            int y = (int) Math.floor(cy - gradOuter);
            gr.fillOval(x, y, d, d);
            gr.setClip(oldClip);
            gr.dispose();
        }

        for (PieceExplosionShard s : fx.shards) {
            double px = baseX + s.sx + s.vx * t;
            double py = baseY + s.sy + s.vy * t + gravity * t * t;
            double rot = s.angleOffset + s.spin * t;

            Graphics2D gs = (Graphics2D) g2d.create();
            gs.translate(px + s.sw / 2.0, py + s.sh / 2.0);
            gs.rotate(rot);
            gs.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
            int drawW = (int) Math.round(s.sw * 2.6);
            int drawH = (int) Math.round(s.sh * 2.6);
            Shape oldClip = gs.getClip();
            if (s.pcount >= 3 && s.px != null && s.py != null) {
                Polygon poly = new Polygon(s.px, s.py, s.pcount);
                gs.clip(poly);
            }
            gs.drawImage(
                shardSprite,
                -drawW / 2, -drawH / 2, drawW / 2, drawH / 2,
                s.sx, s.sy, s.sx + s.sw, s.sy + s.sh,
                null
            );
            gs.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.min(1.0f, alpha * 0.72f)));
            gs.setColor(new Color(255, 255, 255, 255));
            gs.fillRect(-drawW / 2, -drawH / 2, drawW, drawH);
            gs.setClip(oldClip);
            gs.dispose();
        }
    }

    void drawShieldOverlayAt(Graphics2D g2d, int row, int col, float alpha, long nowMs) {
        if (!inBounds(row, col) || alpha <= 0f) return;
        int dc = boardFlipped ? (7 - col) : col;
        int dr = boardFlipped ? (7 - row) : row;
        int x = dc * SQUARE_SIZE;
        int y = dr * SQUARE_SIZE;

        ensureShieldOverlayIcon();
        if (shieldOverlayIcon == null) return;
        float pulse = 1.0f;

        Graphics2D gs = (Graphics2D) g2d.create();
        gs.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        gs.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, alpha * pulse)));

        int iconSize = SQUARE_SIZE / 2;
        int ix = x + (SQUARE_SIZE - iconSize-1);
        int iy = y + (SQUARE_SIZE - iconSize-2);
        gs.drawImage(shieldOverlayIcon, ix, iy, iconSize, iconSize, null);

        gs.dispose();
    }

    void drawShieldVisualFx(Graphics2D g2d, boolean fogActive, boolean fogViewerIsWhite, boolean[][] visibilityMap) {
        long now = System.currentTimeMillis();

        java.util.IdentityHashMap<Piece, Float> fadeInAlpha = new java.util.IdentityHashMap<>();
        for (ShieldVisualFx fx : shieldVisualFx) {
            if (!fx.fadeIn) continue;
            if (fx.piece == null || fx.piece.getShieldedTurnsRemaining() <= 0) continue;
            double t = Math.max(0.0, Math.min(1.0, (now - fx.startMs) / (double) fx.durationMs));
            fadeInAlpha.put(fx.piece, (float) (SHIELD_BASE_ALPHA * t));
        }

        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                Piece p = board[r][c];
                if (p == null || p.getShieldedTurnsRemaining() <= 0) continue;
                if (fogActive && !isPieceVisibleAt(r, c, fogViewerIsWhite, visibilityMap)) continue;
                float alpha = fadeInAlpha.getOrDefault(p, SHIELD_BASE_ALPHA);
                drawShieldOverlayAt(g2d, r, c, alpha, now);
            }
        }

        for (ShieldVisualFx fx : shieldVisualFx) {
            if (fx.fadeIn) continue;
            double t = Math.max(0.0, Math.min(1.0, (now - fx.startMs) / (double) fx.durationMs));
            float alpha = (float) (SHIELD_BASE_ALPHA * (1.0 - t));
            if (alpha <= 0f) continue;
            int row = fx.anchorRow, col = fx.anchorCol;
            int[] pos = findPiecePosition(fx.piece);
            if (pos != null) {
                row = pos[0];
                col = pos[1];
                fx.anchorRow = row;
                fx.anchorCol = col;
            }
            if (fogActive && !isPieceVisibleAt(row, col, fogViewerIsWhite, visibilityMap)) continue;
            drawShieldOverlayAt(g2d, row, col, alpha, now);
        }
    }

    void drawFrozenPieceTintAt(Graphics2D g2d, Piece piece, int row, int col, float alpha) {
        if (piece == null || !inBounds(row, col) || alpha <= 0f) return;
        int dc = boardFlipped ? (7 - col) : col;
        int dr = boardFlipped ? (7 - row) : row;
        int x = dc * SQUARE_SIZE;
        int y = dr * SQUARE_SIZE;

        float tintStrength = Math.max(0f, Math.min(1f, alpha)) * 0.42f;
        if (tintStrength <= 0f) return;

        BufferedImage tinted = new BufferedImage(SQUARE_SIZE, SQUARE_SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D gt = tinted.createGraphics();
        gt.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        piece.draw(gt, 0, 0);
        gt.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_ATOP, tintStrength));
        gt.setColor(new Color(108, 178, 255));
        gt.fillRect(0, 0, SQUARE_SIZE, SQUARE_SIZE);
        gt.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_ATOP, Math.max(0f, tintStrength * 0.35f)));
        gt.setColor(new Color(222, 244, 255));
        gt.fillRect(0, 0, SQUARE_SIZE, SQUARE_SIZE);
        gt.dispose();

        g2d.drawImage(tinted, x, y, null);
    }

    void drawColdflakeMarkerAt(Graphics2D g2d, int row, int col, float alpha) {
        if (!inBounds(row, col) || alpha <= 0f) return;
        int dc = boardFlipped ? (7 - col) : col;
        int dr = boardFlipped ? (7 - row) : row;
        int x = dc * SQUARE_SIZE;
        int y = dr * SQUARE_SIZE;

        Graphics2D gf = (Graphics2D) g2d.create();
        gf.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        float a = Math.max(0f, Math.min(1f, alpha));
        int iconSize = 25;
        int ix = x + SQUARE_SIZE - iconSize - 3;
        int iy = y + SQUARE_SIZE - iconSize - 3;
        int cx = ix + iconSize / 2;
        int cy = iy + iconSize / 2;

        ensureFreezeSnowflakeIcon();
        if (freezeSnowflakeIcon != null) {
            gf.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, a));
            java.awt.geom.AffineTransform old = gf.getTransform();
            gf.rotate(Math.toRadians(30.0), cx, cy);
            gf.drawImage(freezeSnowflakeIcon, ix, iy, iconSize, iconSize, null);
            gf.setTransform(old);
        } else {
            gf.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, a));
            gf.setColor(new Color(232, 246, 255));
            gf.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            int r = 5;
            gf.drawLine(cx - r, cy, cx + r, cy);
            gf.drawLine(cx, cy - r, cx, cy + r);
            gf.drawLine(cx - 3, cy - 3, cx + 3, cy + 3);
            gf.drawLine(cx - 3, cy + 3, cx + 3, cy - 3);
        }

        gf.dispose();
    }

    void drawFreezeBurstFx(Graphics2D source, FreezeBurstFx fx, long now) {
        if (fx == null || !inBounds(fx.row, fx.col)) return;
        long elapsed = Math.max(0L, now - fx.startMs);
        float t = Math.max(0f, Math.min(1f, elapsed / (float) FREEZE_BURST_MS));
        int dc = boardFlipped ? 7 - fx.col : fx.col;
        int dr = boardFlipped ? 7 - fx.row : fx.row;
        float targetX = dc * SQUARE_SIZE + SQUARE_SIZE / 2f;
        float targetY = dr * SQUARE_SIZE + SQUARE_SIZE / 2f;
        float centerX = BOARD_SIZE / 2f;
        float centerY = BOARD_SIZE / 2f;

        Graphics2D g = (Graphics2D) source.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

        float streamFade = elapsed < FREEZE_STREAM_MS
                ? 1f : Math.max(0f, 1f - (elapsed - FREEZE_STREAM_MS) / (float) FREEZE_STREAM_TRAVEL_MS);
        if (streamFade > 0f) {
            java.awt.geom.Path2D.Float beam = new java.awt.geom.Path2D.Float();
            beam.moveTo(centerX, centerY);
            beam.quadTo((centerX + targetX) / 2f - 10f, (centerY + targetY) / 2f - 18f, targetX, targetY);
            float beat = 0.72f + 0.28f * (float) Math.sin(
                    elapsed / (double) FREEZE_STREAM_MS * FREEZE_STREAM_BEATS * Math.PI * 2.0);
            g.setStroke(new BasicStroke(13f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(new Color(70, 184, 255, Math.round(36 * streamFade * beat)));
            g.draw(beam);
            g.setStroke(new BasicStroke(3.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(new Color(220, 250, 255, Math.round(105 * streamFade * beat)));
            g.draw(beam);
        }

        int emittedParticles = (int) Math.min(
                FREEZE_STREAM_MS / FREEZE_STREAM_PARTICLE_INTERVAL_MS + 1,
                elapsed / FREEZE_STREAM_PARTICLE_INTERVAL_MS + 1);
        for (int i = 0; i < emittedParticles; i++) {
            long bornAt = i * FREEZE_STREAM_PARTICLE_INTERVAL_MS;
            long age = elapsed - bornAt;
            if (age < 0 || age > FREEZE_STREAM_TRAVEL_MS) continue;
            float localT = smootherStepValue(age / (float) FREEZE_STREAM_TRAVEL_MS);
            float beatPhase = bornAt / (float) FREEZE_STREAM_MS * FREEZE_STREAM_BEATS;
            float beatStrength = 0.78f + 0.22f * (float) Math.sin(beatPhase * Math.PI * 2.0);
            float bend = (float) Math.sin(i * 2.17) * 22f;
            float x = quadraticPoint(centerX, (centerX + targetX) / 2f + bend, targetX, localT);
            float y = quadraticPoint(centerY, (centerY + targetY) / 2f
                    + (float) Math.cos(i * 1.63) * 34f, targetY, localT);
            float orbit = (float) Math.sin(localT * Math.PI) * (7f + (i % 4) * 3f);
            x += (float) Math.cos(i * 1.37) * orbit;
            y += (float) Math.sin(i * 1.91) * orbit;
            float alpha = Math.min(1f, localT * 7f) * Math.min(1f, (1f - localT) * 8f);
            drawSnowflake(g, x, y, (5f + i % 4) * beatStrength, i * 0.48 + localT * 5.2,
                    new Color(220, 248, 255, Math.round(245 * alpha)));
        }

        long crystalStartMs = FREEZE_STREAM_MS + FREEZE_STREAM_TRAVEL_MS / 2L;
        float crystalT = Math.max(0f, Math.min(1f,
                (elapsed - crystalStartMs) / (float) FREEZE_CRYSTAL_GROW_MS));
        if (crystalT > 0f) {
            float grow = smootherStepValue(Math.min(1f, crystalT / 0.72f));
            float settle = crystalT < 0.82f ? 1f : 1f - smootherStepValue((crystalT - 0.82f) / 0.18f);
            float crystalAlpha = 0.78f * Math.max(0f, settle);
            int baseY = Math.round(targetY + SQUARE_SIZE * 0.42f);

            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, crystalAlpha));
            for (int i = 0; i < 9; i++) {
                float angle = (float) (-Math.PI * 0.82 + i * Math.PI * 0.205);
                float height = SQUARE_SIZE * (0.48f + (i % 3) * 0.15f) * grow;
                float width = SQUARE_SIZE * (0.10f + (i % 2) * 0.035f) * grow;
                float rootX = targetX + (i - 4) * SQUARE_SIZE * 0.105f;
                float tipX = rootX + (float) Math.cos(angle) * height * 0.28f;
                float tipY = baseY + (float) Math.sin(angle) * height;

                java.awt.geom.Path2D.Float crystal = new java.awt.geom.Path2D.Float();
                crystal.moveTo(rootX - width, baseY);
                crystal.lineTo(tipX, tipY);
                crystal.lineTo(rootX + width, baseY);
                crystal.closePath();
                g.setPaint(new GradientPaint(
                        rootX, baseY, new Color(70, 166, 255, 175),
                        tipX, tipY, new Color(232, 252, 255, 225)));
                g.fill(crystal);
                g.setColor(new Color(225, 250, 255, 220));
                g.setStroke(new BasicStroke(1.2f));
                g.draw(crystal);
            }
        }
        g.dispose();
    }

    void drawSnowflake(Graphics2D g, float x, float y, float radius, double rotation, Color color) {
        Graphics2D flake = (Graphics2D) g.create();
        flake.translate(x, y);
        flake.rotate(rotation);
        flake.setColor(color);
        flake.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int arm = 0; arm < 3; arm++) {
            flake.rotate(Math.PI / 3.0);
            flake.drawLine(Math.round(-radius), 0, Math.round(radius), 0);
            int branchX = Math.round(radius * 0.48f);
            int branchY = Math.max(2, Math.round(radius * 0.28f));
            flake.drawLine(branchX, 0, Math.round(radius * 0.78f), branchY);
            flake.drawLine(branchX, 0, Math.round(radius * 0.78f), -branchY);
        }
        flake.dispose();
    }

    void drawFreezeVisualFx(Graphics2D g2d, boolean fogActive, boolean fogViewerIsWhite, boolean[][] visibilityMap) {
        long now = System.currentTimeMillis();

        java.util.IdentityHashMap<Piece, Float> fadeInAlpha = new java.util.IdentityHashMap<>();
        for (FreezeVisualFx fx : freezeVisualFx) {
            if (!fx.fadeIn) continue;
            if (fx.piece == null || fx.piece.getFrozenTurnsRemaining() <= 0) continue;
            double t = Math.max(0.0, Math.min(1.0, (now - fx.startMs) / (double) fx.durationMs));
            fadeInAlpha.put(fx.piece, (float) (FREEZE_BASE_ALPHA * t));
        }
        for (FreezeBurstFx fx : freezeBurstFx) {
            if (fx.piece == null || fx.piece.getFrozenTurnsRemaining() <= 0) continue;
            float t = Math.max(0f, Math.min(1f, (now - fx.startMs) / (float) FREEZE_BURST_MS));
            fadeInAlpha.put(fx.piece,
                    FREEZE_BASE_ALPHA * smootherStepValue(Math.max(0f, (t - 0.72f) / 0.28f)));
        }

        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                Piece p = board[r][c];
                if (p == null || p.getFrozenTurnsRemaining() <= 0) continue;
                if (pendingFreezeVisualPieces.contains(p)) continue;
                if (fogActive && !isPieceVisibleAt(r, c, fogViewerIsWhite, visibilityMap)) continue;
                float alpha = fadeInAlpha.getOrDefault(p, FREEZE_BASE_ALPHA);
                drawFrozenPieceTintAt(g2d, p, r, c, alpha);
                drawColdflakeMarkerAt(g2d, r, c, alpha);
            }
        }

        for (FreezeBurstFx fx : freezeBurstFx) {
            if (fogActive && !isPieceVisibleAt(fx.row, fx.col, fogViewerIsWhite, visibilityMap)) continue;
            drawFreezeBurstFx(g2d, fx, now);
        }

        for (FreezeVisualFx fx : freezeVisualFx) {
            if (fx.fadeIn) continue;
            double t = Math.max(0.0, Math.min(1.0, (now - fx.startMs) / (double) fx.durationMs));
            float alpha = (float) (FREEZE_BASE_ALPHA * (1.0 - t));
            if (alpha <= 0f) continue;
            int row = fx.anchorRow, col = fx.anchorCol;
            int[] pos = findPiecePosition(fx.piece);
            if (pos != null) {
                row = pos[0];
                col = pos[1];
                fx.anchorRow = row;
                fx.anchorCol = col;
            }
            if (fogActive && !isPieceVisibleAt(row, col, fogViewerIsWhite, visibilityMap)) continue;
            Piece p = inBounds(row, col) ? board[row][col] : null;
            if (p == fx.piece) {
                drawFrozenPieceTintAt(g2d, p, row, col, alpha);
            }
            drawColdflakeMarkerAt(g2d, row, col, alpha);
        }
    }

    void drawEndermanPickupFx(Graphics2D source, long nowMs) {
        if (endermanPickupFxStartedAtMs < 0L
                || !inBounds(endermanPickupFxRow, endermanPickupFxCol)) {
            return;
        }
        long elapsedMs = nowMs - endermanPickupFxStartedAtMs;
        boolean popIn = elapsedMs >= ENDERMAN_PICKUP_FX_MS + ENDERMAN_POP_OUT_MS;
        int effectRow = popIn ? endermanPickupFxDestRow : endermanPickupFxRow;
        int effectCol = popIn ? endermanPickupFxDestCol : endermanPickupFxCol;
        if (!inBounds(effectRow, effectCol)) return;
        int displayRow = boardFlipped ? 7 - effectRow : effectRow;
        int displayCol = boardFlipped ? 7 - effectCol : effectCol;
        float cx = displayCol * SQUARE_SIZE + SQUARE_SIZE / 2f;
        float cy = displayRow * SQUARE_SIZE + SQUARE_SIZE / 2f;

        Graphics2D g = (Graphics2D) source.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        float pulse = 0f;
        float chargeProgress = Math.max(0f, Math.min(1f,
                elapsedMs / (float) ENDERMAN_PICKUP_FX_MS));
        float chargeStrength = chargeProgress * chargeProgress * (3f - 2f * chargeProgress);
        if (elapsedMs < ENDERMAN_PICKUP_FX_MS) {
            for (int wave = 0; wave < 4; wave++) {
                float waveT = ((elapsedMs + wave * 58L) % 230L) / 230f;
                float waveAlpha = 1f - waveT;
                float radius = SQUARE_SIZE * (0.32f + waveT * 0.72f);
                g.setStroke(new BasicStroke(
                        10f + 6f * waveAlpha,
                        BasicStroke.CAP_ROUND,
                        BasicStroke.JOIN_ROUND));
                g.setColor(new Color(151, 73, 235, Math.round(18f * waveAlpha)));
                g.drawOval(
                        Math.round(cx - radius),
                        Math.round(cy - radius),
                        Math.round(radius * 2f),
                        Math.round(radius * 2f));
                g.setStroke(new BasicStroke(
                        5f + 3f * waveAlpha,
                        BasicStroke.CAP_ROUND,
                        BasicStroke.JOIN_ROUND));
                g.setColor(new Color(188, 112, 255, Math.round(40f * waveAlpha)));
                g.drawOval(
                        Math.round(cx - radius),
                        Math.round(cy - radius),
                        Math.round(radius * 2f),
                        Math.round(radius * 2f));
                g.setStroke(new BasicStroke(
                        1.6f + 1.8f * waveAlpha,
                        BasicStroke.CAP_ROUND,
                        BasicStroke.JOIN_ROUND));
                g.setColor(new Color(230, 194, 255, Math.round(105f * waveAlpha)));
                g.drawOval(
                        Math.round(cx - radius),
                        Math.round(cy - radius),
                        Math.round(radius * 2f),
                        Math.round(radius * 2f));
            }
            pulse = 0.5f + 0.5f * (float) Math.sin(elapsedMs * Math.PI * 2.0 / 180.0);
        } else if (!popIn) {
            float popOutT = Math.max(0f, Math.min(1f,
                    (elapsedMs - ENDERMAN_PICKUP_FX_MS) / (float) ENDERMAN_POP_OUT_MS));
            pulse = 1f - popOutT;
        } else {
            float popInT = Math.max(0f, Math.min(1f,
                    (elapsedMs - ENDERMAN_PICKUP_FX_MS - ENDERMAN_POP_OUT_MS)
                            / (float) ENDERMAN_POP_IN_MS));
            pulse = (float) Math.sin(Math.PI * popInT);
            float ringRadius = SQUARE_SIZE * (0.20f + easeOutCubic(popInT) * 0.82f);
            float ringAlpha = 1f - popInT;
            g.setStroke(new BasicStroke(12f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(new Color(155, 71, 235, Math.round(30f * ringAlpha)));
            g.drawOval(
                    Math.round(cx - ringRadius),
                    Math.round(cy - ringRadius),
                    Math.round(ringRadius * 2f),
                    Math.round(ringRadius * 2f));
            g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(new Color(236, 211, 255, Math.round(190f * ringAlpha)));
            g.drawOval(
                    Math.round(cx - ringRadius),
                    Math.round(cy - ringRadius),
                    Math.round(ringRadius * 2f),
                    Math.round(ringRadius * 2f));
        }

        float glowRadius = SQUARE_SIZE * (0.40f + pulse * 0.55f);
        RadialGradientPaint glow = new RadialGradientPaint(
                new java.awt.geom.Point2D.Float(cx, cy),
                Math.max(1f, glowRadius),
                new float[]{0f, 0.42f, 1f},
                new Color[]{
                    new Color(255, 255, 255, Math.round(165f * pulse)),
                    new Color(189, 104, 255, Math.round(105f * pulse)),
                    new Color(92, 31, 170, 0)
                });
        g.setPaint(glow);
        g.fillOval(
                Math.round(cx - glowRadius),
                Math.round(cy - glowRadius),
                Math.round(glowRadius * 2f),
                Math.round(glowRadius * 2f));

        g.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int i = 0; i < 12; i++) {
            double angle = i * Math.PI * 2.0 / 12.0 + elapsedMs * 0.0036;
            float inner = SQUARE_SIZE * 0.34f;
            float outer = inner + SQUARE_SIZE * 0.32f * pulse;
            int x1 = Math.round(cx + (float) Math.cos(angle) * inner);
            int y1 = Math.round(cy + (float) Math.sin(angle) * inner);
            int x2 = Math.round(cx + (float) Math.cos(angle) * outer);
            int y2 = Math.round(cy + (float) Math.sin(angle) * outer);
            g.setStroke(new BasicStroke(10f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(new Color(137, 56, 220, Math.round(24f * pulse)));
            g.drawLine(x1, y1, x2, y2);
            g.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(new Color(188, 109, 255, Math.round(52f * pulse)));
            g.drawLine(x1, y1, x2, y2);
            g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(new Color(236, 211, 255, Math.round(190f * pulse)));
            g.drawLine(
                    x1, y1, x2, y2);
        }

        Piece piece = endermanTeleportFxPiece;
        if (piece != null) {
            float pieceScale;
            if (elapsedMs < ENDERMAN_PICKUP_FX_MS) {
                pieceScale = 1f + 0.18f * chargeStrength;
            } else if (!popIn) {
                float popOutT = Math.max(0f, Math.min(1f,
                        (elapsedMs - ENDERMAN_PICKUP_FX_MS) / (float) ENDERMAN_POP_OUT_MS));
                float easedPopOut = popOutT * popOutT * (3f - 2f * popOutT);
                pieceScale = 1.18f - easedPopOut * 1.12f;
            } else {
                float popInT = Math.max(0f, Math.min(1f,
                        (elapsedMs - ENDERMAN_PICKUP_FX_MS - ENDERMAN_POP_OUT_MS)
                                / (float) ENDERMAN_POP_IN_MS));
                if (popInT < 0.58f) {
                    float emergeT = easeOutCubic(popInT / 0.58f);
                    pieceScale = 0.06f + emergeT * 1.14f;
                } else {
                    float settleT = (popInT - 0.58f) / 0.42f;
                    float easedSettle = settleT * settleT * (3f - 2f * settleT);
                    pieceScale = 1.20f - easedSettle * 0.20f;
                }
            }
            Graphics2D gp = (Graphics2D) g.create();
            gp.translate(cx, cy);
            gp.scale(pieceScale, pieceScale);
            gp.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.96f));
            piece.draw(gp, -SQUARE_SIZE / 2, -SQUARE_SIZE / 2);
            gp.dispose();
        }
        g.dispose();
    }

    void drawEndermanPhaseOutline(
            Graphics2D source, Piece piece, int x, int y, int row, int col, long nowMs) {
        BufferedImage sprite = createPieceSprite(piece);
        if (sprite == null) return;
        long seed = Integer.toUnsignedLong(System.identityHashCode(piece))
                ^ ((row * 8L + col + 1L) * 0x9E3779B9L);
        seed ^= seed >>> 16;

        long sweepDurationMs = 1350L + Math.floorMod(seed, 650L);
        long pauseDurationMs = 250L + Math.floorMod(seed >>> 9, 750L);
        long cycleDurationMs = sweepDurationMs + pauseDurationMs;
        long phaseOffsetMs = Math.floorMod(seed >>> 18, cycleDurationMs);
        long cycleTimeMs = Math.floorMod(nowMs + phaseOffsetMs, cycleDurationMs);
        if (cycleTimeMs >= sweepDurationMs) {
            return;
        }

        float sweepT = cycleTimeMs / (float) sweepDurationMs;
        float bandCenterY = y + SQUARE_SIZE * (1.18f - sweepT * 1.36f);
        float bandHeight = SQUARE_SIZE * 0.32f;

        BufferedImage phaseLayer = new BufferedImage(
                SQUARE_SIZE, SQUARE_SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D layer = phaseLayer.createGraphics();
        layer.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        layer.drawImage(sprite, 0, 0, SQUARE_SIZE, SQUARE_SIZE, null);
        layer.setComposite(AlphaComposite.SrcIn);
        layer.setPaint(new LinearGradientPaint(
                0f,
                bandCenterY - y - bandHeight,
                0f,
                bandCenterY - y + bandHeight,
                new float[]{0f, 0.32f, 0.5f, 0.68f, 1f},
                new Color[]{
                    new Color(113, 44, 190, 0),
                    new Color(150, 76, 232, 70),
                    new Color(225, 188, 255, 205),
                    new Color(150, 76, 232, 70),
                    new Color(113, 44, 190, 0)
                }));
        layer.fillRect(0, 0, SQUARE_SIZE, SQUARE_SIZE);
        layer.dispose();

        Graphics2D g = (Graphics2D) source.create();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.86f));
        g.drawImage(phaseLayer, x, y, null);
        g.clip(new Rectangle(x, Math.round(bandCenterY - 2f), SQUARE_SIZE, 5)); // clip() intersects with the current clip (setClip replaced it and could draw outside a scrolled/clipped area)
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.58f));
        g.drawImage(sprite, x - 1, y, SQUARE_SIZE, SQUARE_SIZE, null);
        g.drawImage(sprite, x + 1, y, SQUARE_SIZE, SQUARE_SIZE, null);
        g.dispose();
    }

    void drawEndermanOverlayFadeOut(Graphics2D source, long nowMs) {
        if (endermanOverlayFadeStartedAtMs < 0L || endermanOverlayFadePiece == null) return;
        float t = Math.max(0f, Math.min(1f,
                (nowMs - endermanOverlayFadeStartedAtMs) / (float) ENDERMAN_OVERLAY_FADE_MS));
        float alpha = 1f - smoothStep(t);

        int row = endermanOverlayFadeRow;
        int col = endermanOverlayFadeCol;
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                if (board[r][c] == endermanOverlayFadePiece) {
                    row = r;
                    col = c;
                }
            }
        }

        if (inBounds(row, col)) {
            int displayRow = boardFlipped ? 7 - row : row;
            int displayCol = boardFlipped ? 7 - col : col;
            BufferedImage sprite = createPieceSprite(endermanOverlayFadePiece);
            if (sprite != null) {
                BufferedImage tint = new BufferedImage(
                        SQUARE_SIZE, SQUARE_SIZE, BufferedImage.TYPE_INT_ARGB);
                Graphics2D tg = tint.createGraphics();
                tg.drawImage(sprite, 0, 0, null);
                tg.setComposite(AlphaComposite.SrcIn);
                tg.setColor(new Color(155, 92, 221, 205));
                tg.fillRect(0, 0, SQUARE_SIZE, SQUARE_SIZE);
                tg.dispose();

                Graphics2D g = (Graphics2D) source.create();
                g.setComposite(AlphaComposite.getInstance(
                        AlphaComposite.SRC_OVER, alpha * 0.62f));
                g.drawImage(
                        tint,
                        displayCol * SQUARE_SIZE,
                        displayRow * SQUARE_SIZE,
                        null);
                g.dispose();
            }
        }

        if (t >= 1f) {
            endermanOverlayFadeStartedAtMs = -1L;
            endermanOverlayFadePiece = null;
            endermanOverlayFadeRow = -1;
            endermanOverlayFadeCol = -1;
        }
    }

    void drawEndermanPhasePoof(Graphics2D source, long nowMs) {
        if (endermanPhasePoofStartedAtMs < 0L || endermanPhasePoofPiece == null
                || !inBounds(endermanPhasePoofRow, endermanPhasePoofCol)) {
            return;
        }

        int durationMs = endermanPhasePoofReversing
                ? ENDERMAN_PHASE_UNPOOF_MS : ENDERMAN_PHASE_POOF_MS;
        float t = Math.max(0f, Math.min(1f,
                (nowMs - endermanPhasePoofStartedAtMs) / (float) durationMs));

        int displayRow = boardFlipped ? 7 - endermanPhasePoofRow : endermanPhasePoofRow;
        int displayCol = boardFlipped ? 7 - endermanPhasePoofCol : endermanPhasePoofCol;
        float cx = displayCol * SQUARE_SIZE + SQUARE_SIZE / 2f;
        float cy = displayRow * SQUARE_SIZE + SQUARE_SIZE / 2f;
        BufferedImage sprite = createPieceSprite(endermanPhasePoofPiece);

        Graphics2D g = (Graphics2D) source.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);

        if (endermanPhasePoofReversing) {
            drawEndermanCloudReturn(g, sprite, cx, cy, t);
        } else {
            drawEndermanThreeBurstPoof(g, sprite, cx, cy, t);
        }
        g.dispose();

        if (t >= 1f) {
            endermanPhasePoofStartedAtMs = -1L;
            endermanPhasePoofPiece = null;
            endermanPhasePoofRow = -1;
            endermanPhasePoofCol = -1;
            endermanPhasePoofReversing = false;
        }
    }

    void drawEndermanThreeBurstPoof(
            Graphics2D g, BufferedImage sprite, float cx, float cy, float t) {
        float elapsedMs = t * ENDERMAN_PHASE_POOF_MS;
        float pieceAlpha = elapsedMs < 850f
                ? 1f
                : 1f - smoothStep(Math.min(1f, (elapsedMs - 850f) / 650f)) * 0.70f;
        drawEndermanSprite(g, sprite, cx, cy, 1f, pieceAlpha);

        if (elapsedMs >= 600f && elapsedMs < 1100f) {
            float burstT = (elapsedMs - 600f) / 500f;
            if (burstT < 0.62f) {
                drawEndermanPurplePopLines(g, cx, cy, burstT / 0.62f, 0);
            } else {
                float cloudT = (burstT - 0.62f) / 0.38f;
                float growth = easeOutCubic(Math.min(1f, cloudT / 0.42f));
                drawEndermanSolidCloudShell(
                        g, cx, cy,
                        SQUARE_SIZE * (0.12f + growth * 0.48f),
                        1f);
            }
            return;
        }

        if (elapsedMs >= 1100f && elapsedMs < 1700f) {
            float holdT = (elapsedMs - 1100f) / 600f;
            float breathe = 0.5f + 0.5f
                    * (float) Math.sin(holdT * Math.PI * 3f);
            float preExpansion = smoothStep(Math.max(0f, (holdT - 0.72f) / 0.28f));
            float size = SQUARE_SIZE
                    * (0.60f + breathe * 0.035f + preExpansion * 0.18f);
            drawEndermanSolidCloudShell(
                    g, cx, cy,
                    size,
                    0.72f + breathe * 0.08f + preExpansion * 0.18f);
        }

        if (elapsedMs >= 1700f && elapsedMs < 2700f) {
            float burstT = (elapsedMs - 1700f) / 1000f;
            drawEndermanScatteringCloudArcs(g, cx, cy, burstT);
        }
    }

    void drawEndermanScatteringCloudArcs(
            Graphics2D g, float cx, float cy, float t) {
        float shellFade = 1f - smoothStep(Math.min(1f, t / 0.12f));
        if (shellFade > 0f) {
            drawEndermanSolidCloudShell(
                    g, cx, cy, SQUARE_SIZE * (0.78f + t * 0.08f), shellFade);
        }

        float dissolveT = Math.max(0f, Math.min(1f, (t - 0.42f) / 0.58f));
        int arcCount = 5;

        for (int arc = 0; arc < arcCount; arc++) {
            double direction = -Math.PI / 2.0 + arc * Math.PI * 2.0 / arcCount;
            float speed = 0.82f + arc * 0.08f;
            float arcProgress = easeOutCubic(Math.min(1f, t * speed / 0.68f));
            float travelDistance = SQUARE_SIZE * (0.46f + arc * 0.08f);
            float travel = SQUARE_SIZE * 0.18f + travelDistance * arcProgress;
            float fragmentCx = cx + (float) Math.cos(direction) * travel;
            float fragmentCy = cy + (float) Math.sin(direction) * travel;
            float width = SQUARE_SIZE * (0.54f + (arc % 2) * 0.08f);
            float height = SQUARE_SIZE * (0.34f + (arc % 3) * 0.035f);
            drawEndermanCloudFragment(
                    g, fragmentCx, fragmentCy,
                    direction + Math.PI / 2.0,
                    width, height,
                    dissolveT,
                    arc);
        }

        for (int i = 0; i < 5; i++) {
            double direction = -0.45 + i * Math.PI * 2.0 / 5.0;
            float speed = 0.76f + i * 0.09f;
            float progress = easeOutCubic(Math.min(1f, t * speed / 0.70f));
            float distance = SQUARE_SIZE * (0.34f + i * 0.065f) * progress;
            float radius = SQUARE_SIZE * (0.055f + (i % 3) * 0.012f);
            float residualDissolve = Math.max(0f, Math.min(1f,
                    (dissolveT - i * 0.07f) / 0.72f));
            float residualAlpha = 1f - smoothStep(residualDissolve);
            drawEndermanResidualBlob(
                    g,
                    cx + (float) Math.cos(direction) * distance,
                    cy + (float) Math.sin(direction) * distance,
                    radius,
                    residualAlpha);
        }
    }

    void drawEndermanSolidCloudShell(
            Graphics2D source, float cx, float cy, float diameter, float alpha) {
        if (diameter <= 0f || alpha <= 0f) return;
        java.awt.geom.Area shell = createEndermanCloudShellArea(cx, cy, diameter);
        Graphics2D g = (Graphics2D) source.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setComposite(AlphaComposite.getInstance(
                AlphaComposite.SRC_OVER, Math.max(0f, Math.min(1f, alpha))));

        java.awt.geom.Area underside = new java.awt.geom.Area(shell);
        underside.transform(java.awt.geom.AffineTransform.getTranslateInstance(
                0, diameter * 0.075f));
        g.setColor(new Color(79, 24, 139, 225));
        g.fill(underside);

        g.setColor(new Color(151, 66, 224, 245));
        g.fill(shell);

        Shape oldClip = g.getClip();
        g.clip(shell);
        g.setPaint(new LinearGradientPaint(
                cx,
                cy - diameter * 0.48f,
                cx,
                cy + diameter * 0.32f,
                new float[]{0f, 0.48f, 1f},
                new Color[]{
                    new Color(225, 186, 255, 205),
                    new Color(175, 94, 239, 95),
                    new Color(82, 25, 145, 125)
                }));
        g.fillRect(
                Math.round(cx - diameter),
                Math.round(cy - diameter),
                Math.round(diameter * 2f),
                Math.round(diameter * 2f));
        g.setClip(oldClip);
        g.dispose();
    }

    void drawEndermanCloudFragment(
            Graphics2D source, float cx, float cy, double rotation,
            float width, float height, float dissolveT, int variant) {
        if (dissolveT >= 1f) return;
        java.awt.geom.Path2D.Float path = new java.awt.geom.Path2D.Float();
        path.moveTo(-width * 0.52f, height * 0.02f);
        path.curveTo(
                -width * 0.58f, -height * 0.27f,
                -width * 0.34f, -height * 0.52f,
                -width * 0.08f, -height * 0.40f);
        path.curveTo(
                width * 0.16f, -height * 0.58f,
                width * 0.51f, -height * 0.31f,
                width * 0.52f, -height * 0.02f);
        path.curveTo(
                width * 0.38f, height * 0.03f,
                width * 0.25f, height * 0.26f,
                width * 0.03f, height * 0.22f);
        path.curveTo(
                -width * 0.18f, height * 0.29f,
                -width * 0.30f, height * 0.03f,
                -width * 0.52f, height * 0.02f);
        path.closePath();

        Graphics2D g = (Graphics2D) source.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.translate(cx, cy);
        g.rotate(rotation + (variant % 2 == 0 ? -0.08 : 0.08));

        int rows = 3;
        int columns = 4;
        float chunkWidth = width * 1.16f / columns;
        float chunkHeight = height * 1.08f / rows;
        for (int row = 0; row < rows; row++) {
            for (int column = 0; column < columns; column++) {
                float inwardOrder = (rows - 1 - row) / (float) (rows - 1);
                float jitter = ((column * 3 + row * 5 + variant * 7) % 5) * 0.025f;
                float chunkStart = inwardOrder * 0.48f + jitter;
                float chunkAlpha = 1f - smoothStep(
                        Math.max(0f, Math.min(1f, (dissolveT - chunkStart) / 0.34f)));
                if (chunkAlpha <= 0f) continue;

                float x = -width * 0.58f + column * chunkWidth;
                float y = -height * 0.54f + row * chunkHeight;
                float overlap = Math.max(1.5f, Math.min(width, height) * 0.025f);
                Graphics2D chunk = (Graphics2D) g.create();
                chunk.clip(new RoundRectangle2D.Float(
                        x - overlap,
                        y - overlap,
                        chunkWidth + overlap * 2f,
                        chunkHeight + overlap * 2f,
                        chunkHeight * 0.55f,
                        chunkHeight * 0.55f));
                chunk.setComposite(AlphaComposite.getInstance(
                        AlphaComposite.SRC_OVER, chunkAlpha));
                drawEndermanCloudFragmentShape(chunk, path, width, height);
                chunk.dispose();
            }
        }
        g.dispose();
    }

    void drawEndermanCloudFragmentShape(
            Graphics2D g, Shape path, float width, float height) {
        java.awt.geom.AffineTransform oldTransform = g.getTransform();
        g.translate(0, height * 0.09f);
        g.setColor(new Color(72, 20, 132, 225));
        g.fill(path);
        g.setTransform(oldTransform);

        g.setColor(new Color(145, 57, 218, 245));
        g.fill(path);
        Shape oldClip = g.getClip();
        g.clip(path);
        g.setPaint(new LinearGradientPaint(
                0f, -height * 0.52f,
                0f, height * 0.28f,
                new float[]{0f, 0.55f, 1f},
                new Color[]{
                    new Color(226, 190, 255, 205),
                    new Color(172, 88, 235, 85),
                    new Color(76, 22, 137, 115)
                }));
        g.fillRect(
                Math.round(-width),
                Math.round(-height),
                Math.round(width * 2f),
                Math.round(height * 2f));
        g.setClip(oldClip);
    }

    void drawEndermanResidualBlob(
            Graphics2D source, float cx, float cy, float radius, float alpha) {
        if (alpha <= 0f || radius <= 0f) return;
        Graphics2D g = (Graphics2D) source.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setComposite(AlphaComposite.getInstance(
                AlphaComposite.SRC_OVER, Math.max(0f, Math.min(1f, alpha))));
        g.setColor(new Color(72, 20, 132, 215));
        g.fillOval(
                Math.round(cx - radius),
                Math.round(cy - radius * 0.72f),
                Math.round(radius * 2f),
                Math.round(radius * 2f));
        g.setColor(new Color(178, 91, 240, 240));
        g.fillOval(
                Math.round(cx - radius),
                Math.round(cy - radius),
                Math.round(radius * 2f),
                Math.round(radius * 2f));
        g.dispose();
    }

    void drawEndermanPurplePopLines(
            Graphics2D g, float cx, float cy, float burstT, int burstIndex) {
        int lineCount = burstIndex == 0 ? 9 : 7;
        long seed = 0x4F1BBCDCL + burstIndex * 0x9E3779B9L;
        Graphics2D lines = (Graphics2D) g.create();
        lines.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        for (int layer = 0; layer < 2; layer++) {
            for (int i = 0; i < lineCount; i++) {
                long value = seed + i * 0x6A09E667L + layer * 0x3C6EF372L;
                float randomDelay = Math.floorMod(value >>> 8, 19L) / 100f;
                float startDelay = randomDelay + layer * 0.12f;
                float localT = (burstT - startDelay) / Math.max(0.01f, 1f - startDelay);
                if (localT < 0f || localT > 1f) continue;

                localT = Math.max(0f, Math.min(1f, localT));
                float alpha = 1f - smoothStep(Math.max(0f, (localT - 0.88f) / 0.12f));
                double angle = i * Math.PI * 2.0 / lineCount
                        + Math.floorMod(value >>> 21, 36L) / 100.0;
                float contraction = smoothStep(localT);
                float fullLength = SQUARE_SIZE
                        * (0.30f + (i % 4) * 0.045f)
                        * (layer == 0 ? 1f : 0.88f);
                float outerStartRadius = SQUARE_SIZE
                        * (0.54f + (i % 3) * 0.045f + layer * 0.16f);
                float movingStartRadius = outerStartRadius * (1f - contraction);
                float lineLength = fullLength * (1f - contraction * 0.80f);
                float lineWidth = SQUARE_SIZE
                        * (0.060f + (i % 2) * 0.011f)
                        * (layer == 0 ? 1f : 0.86f);

                lines.setComposite(AlphaComposite.getInstance(
                        AlphaComposite.SRC_OVER, Math.min(1f, alpha)));
                lines.setColor(layer == 0
                        ? (i % 3 == 0
                                ? new Color(234, 112, 255)
                                : new Color(184, 44, 224))
                        : (i % 3 == 0
                                ? new Color(216, 133, 255)
                                : new Color(151, 61, 216)));

                Graphics2D ray = (Graphics2D) lines.create();
                ray.translate(cx, cy);
                ray.rotate(angle);
                int stickX = Math.round(movingStartRadius);
                int stickY = Math.round(-lineWidth / 2f);
                int stickWidth = Math.max(1, Math.round(lineLength));
                int stickHeight = Math.max(2, Math.round(lineWidth));
                int stickArc = Math.round(lineWidth * 0.35f);
                Shape stick = new RoundRectangle2D.Float(
                        stickX, stickY, stickWidth, stickHeight, stickArc, stickArc);
                ray.fill(stick);

                Shape oldClip = ray.getClip();
                ray.clip(stick);
                ray.setComposite(AlphaComposite.getInstance(
                        AlphaComposite.SRC_OVER, Math.min(0.72f, alpha * 0.72f)));
                ray.setColor(layer == 0
                        ? new Color(228, 176, 255)
                        : new Color(195, 135, 245));
                float puffRadius = Math.max(2f, lineWidth * 0.54f);
                for (int puff = 0; puff < 5; puff++) {
                    float puffX = movingStartRadius
                            + lineLength * (0.12f + puff * 0.19f);
                    float puffY = ((puff + i + layer) % 3 - 1) * lineWidth * 0.16f;
                    ray.fillOval(
                            Math.round(puffX - puffRadius),
                            Math.round(puffY - puffRadius),
                            Math.round(puffRadius * 2f),
                            Math.round(puffRadius * 2f));
                }
                ray.setClip(oldClip);
                ray.setComposite(AlphaComposite.getInstance(
                        AlphaComposite.SRC_OVER, Math.min(0.55f, alpha * 0.55f)));
                ray.setColor(new Color(91, 27, 151));
                ray.drawRoundRect(
                        Math.round(movingStartRadius),
                        Math.round(-lineWidth / 2f),
                        Math.max(1, Math.round(lineLength)),
                        Math.max(2, Math.round(lineWidth)),
                        Math.round(lineWidth * 0.35f),
                        Math.round(lineWidth * 0.35f));
                ray.dispose();
            }
        }
        lines.dispose();
    }

    void drawEndermanCloudReturn(
            Graphics2D g, BufferedImage sprite, float cx, float cy, float t) {
        float p = smoothStep(t);
        drawEndermanSprite(g, sprite, cx, cy, 0.97f + p * 0.03f, 0.30f + p * 0.70f);
        if (t < 0.78f) {
            float cloudT = t / 0.78f;
            drawEndermanBillowyCloud(
                    g, cx, cy + SQUARE_SIZE * 0.08f,
                    SQUARE_SIZE * (0.72f - cloudT * 0.38f),
                    SQUARE_SIZE * (0.53f - cloudT * 0.24f),
                    (1f - smoothStep(cloudT)) * 0.58f,
                    3,
                    0.86f);
        }
    }

    void drawEndermanBillowyCloud(
            Graphics2D g, float cx, float cy, float width, float height,
            float alpha, int burstIndex, float saturation) {
        if (alpha <= 0f || width <= 0f || height <= 0f) return;
        int lobeCount = burstIndex == 2 ? 24 : 13;
        long seed = 0x6A09E667L + burstIndex * 0x9E3779B9L;

        drawEndermanCloudLobe(
                g, cx, cy, width * 0.47f, height * 0.47f,
                alpha * 0.84f, saturation, true);

        for (int i = 0; i < lobeCount; i++) {
            double angle = i * Math.PI * 2.0 / lobeCount
                    + ((seed >>> (i % 24)) & 7L) * 0.035;
            float edgeBias = 0.54f + (i % 4) * 0.075f;
            float px = cx + (float) Math.cos(angle) * width * edgeBias * 0.50f;
            float py = cy + (float) Math.sin(angle) * height * edgeBias * 0.50f;
            float radiusX = width * (0.15f + (i % 5) * 0.014f);
            float radiusY = height * (0.18f + (i % 4) * 0.018f);
            float lobeAlpha = alpha * (0.54f + (i % 3) * 0.10f);
            drawEndermanCloudLobe(
                    g, px, py, radiusX, radiusY,
                    lobeAlpha, saturation, false);
        }

        int innerCount = burstIndex == 2 ? 11 : 6;
        for (int i = 0; i < innerCount; i++) {
            double angle = i * 2.399963229728653;
            float distance = (i + 1f) / innerCount;
            float px = cx + (float) Math.cos(angle) * width * distance * 0.23f;
            float py = cy + (float) Math.sin(angle) * height * distance * 0.20f;
            drawEndermanCloudLobe(
                    g, px, py,
                    width * (0.18f + (i % 3) * 0.018f),
                    height * (0.20f + (i % 2) * 0.025f),
                    alpha * 0.58f, saturation * 1.08f, true);
        }
    }

    void drawEndermanCloudLobe(
            Graphics2D g, float cx, float cy, float radiusX, float radiusY,
            float alpha, float saturation, boolean hotCore) {
        int outerAlpha = Math.max(0, Math.min(255, Math.round(alpha * 118f)));
        int coreAlpha = Math.max(0, Math.min(255,
                Math.round(alpha * (hotCore ? 205f : 158f))));
        int magenta = Math.min(255, Math.round(174f * saturation));
        int blue = Math.min(255, Math.round(207f / Math.max(0.8f, saturation)));
        float gradientRadius = Math.max(1f, Math.max(radiusX, radiusY));

        Graphics2D lobe = (Graphics2D) g.create();
        lobe.translate(cx, cy);
        lobe.scale(radiusX / gradientRadius, radiusY / gradientRadius);
        lobe.setPaint(new RadialGradientPaint(
                new Point.Float(-gradientRadius * 0.12f, -gradientRadius * 0.13f),
                gradientRadius,
                new float[]{0f, 0.26f, 0.58f, 0.82f, 1f},
                new Color[]{
                    new Color(255, 102, magenta, coreAlpha),
                    new Color(244, 111, blue, Math.round(coreAlpha * 0.92f)),
                    new Color(247, 174, 221, outerAlpha),
                    new Color(255, 211, 235, Math.round(outerAlpha * 0.46f)),
                    new Color(255, 226, 241, 0)
                }));
        lobe.fillOval(
                Math.round(-gradientRadius),
                Math.round(-gradientRadius),
                Math.round(gradientRadius * 2f),
                Math.round(gradientRadius * 2f));
        lobe.dispose();
    }

    void drawEndermanSprite(
            Graphics2D g, BufferedImage sprite, float cx, float cy, float scale, float alpha) {
        if (sprite == null || alpha <= 0f) return;
        float size = SQUARE_SIZE * scale;
        g.setComposite(AlphaComposite.getInstance(
                AlphaComposite.SRC_OVER, Math.max(0f, Math.min(1f, alpha))));
        g.drawImage(sprite,
                Math.round(cx - size / 2f), Math.round(cy - size / 2f),
                Math.round(size), Math.round(size), null);
        g.setComposite(AlphaComposite.SrcOver);
    }

    void drawFogRipple(Graphics2D source, long nowMs) {
        if (!fogRippleActive
                || nowMs - fogRippleStartedAtMs < FOG_RIPPLE_CHARGE_MS) {
            return;
        }

        float radius = getFogRippleRadius(nowMs);
        Graphics2D g = (Graphics2D) source.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        float[] offsets = {-12f, -6f, 0f, 6f, 12f};
        float[] widths = {18f, 13f, 8f, 13f, 18f};
        int[] alphas = {7, 13, 28, 13, 7};
        for (int i = 0; i < offsets.length; i++) {
            float layerRadius = Math.max(1f, radius + offsets[i]);
            g.setStroke(new BasicStroke(widths[i], BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(new Color(255, 255, 255, alphas[i]));
            g.drawOval(
                    Math.round(BOARD_SIZE / 2f - layerRadius),
                    Math.round(BOARD_SIZE / 2f - layerRadius),
                    Math.round(layerRadius * 2f),
                    Math.round(layerRadius * 2f));
        }

        g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(255, 255, 255, 72));
        g.drawOval(
                Math.round(BOARD_SIZE / 2f - radius),
                Math.round(BOARD_SIZE / 2f - radius),
                Math.round(radius * 2f),
                Math.round(radius * 2f));
        g.dispose();
    }

    void drawFogDarknessEnvelope(Graphics2D source, long nowMs) {
        if (!fogRippleActive) return;
        long elapsedMs = nowMs - fogRippleStartedAtMs;
        float darkness;
        if (elapsedMs < FOG_RIPPLE_CHARGE_MS) {
            float chargeProgress = Math.max(0f, Math.min(1f,
                    elapsedMs / (float) FOG_RIPPLE_CHARGE_MS));
            darkness = chargeProgress * chargeProgress * (3f - 2f * chargeProgress);
        } else {
            float rippleProgress = Math.max(0f, Math.min(1f,
                    (elapsedMs - FOG_RIPPLE_CHARGE_MS) / (float) FOG_RIPPLE_DURATION_MS));
            float easedRipple = rippleProgress * rippleProgress * (3f - 2f * rippleProgress);
            darkness = 1f - easedRipple;
        }
        Graphics2D g = (Graphics2D) source.create();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, darkness * 0.35f));
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, BOARD_SIZE, BOARD_SIZE);
        g.dispose();
    }

    void drawSpellCastCardFx(Graphics2D source) {
        SpellCastCardFx fx = spellCastCardFx;
        if (fx == null) return;
        long elapsed = System.currentTimeMillis() - fx.startMs;
        if (elapsed < 0 || elapsed >= SPELL_CAST_CARD_TOTAL_MS) return;

        Graphics2D g = (Graphics2D) source.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        Color spellColor = getSpellCastColor(fx.spellId);
        int centerX = BOARD_SIZE / 2;
        int centerY = BOARD_SIZE / 2;
        int displayRow = boardFlipped ? 7 - fx.targetRow : fx.targetRow;
        int displayCol = boardFlipped ? 7 - fx.targetCol : fx.targetCol;
        int targetX = displayCol * SQUARE_SIZE + SQUARE_SIZE / 2;
        int targetY = displayRow * SQUARE_SIZE + SQUARE_SIZE / 2;

        float veilAlpha = elapsed < SPELL_CAST_CARD_FLIP_MS
                ? Math.min(0.32f, elapsed / 250f * 0.32f)
                : Math.max(0f, 0.32f * (1f - (elapsed - SPELL_CAST_CARD_FLIP_MS) / 500f));
        if (veilAlpha > 0f) {
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, veilAlpha));
            g.setColor(Color.BLACK);
            g.fillRect(0, 0, BOARD_SIZE, BOARD_SIZE);
        }

        if (elapsed < SPELL_CAST_CARD_FLIP_MS) {
            float t = Math.min(1f, elapsed / (float) SPELL_CAST_CARD_FLIP_MS);
            float arrive = easeOutCubic(Math.min(1f, t / 0.32f));
            float flip = Math.max(0f, (t - 0.18f) / 0.72f);
            boolean faceUp = flip >= 0.5f;
            float widthScale = Math.max(0.045f, Math.abs((float) Math.cos(Math.PI * flip)));
            float cardScale = 0.76f + 0.24f * arrive;
            int cardW = Math.round(150 * cardScale * widthScale);
            int cardH = Math.round(218 * cardScale);
            int cardX = centerX - cardW / 2;
            int cardY = Math.round(-cardH + (centerY - cardH / 2f + cardH) * arrive);

            float glow = 0.55f + 0.25f * (float) Math.sin(elapsed / 55.0);
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, glow)));
            g.setColor(new Color(spellColor.getRed(), spellColor.getGreen(), spellColor.getBlue(), 95));
            g.fillOval(centerX - 112, centerY - 148, 224, 296);

            g.setComposite(AlphaComposite.SrcOver);
            if (!faceUp) {
                g.setPaint(new GradientPaint(cardX, cardY, new Color(45, 29, 72),
                        cardX + cardW, cardY + cardH, new Color(13, 17, 38)));
                g.fillRoundRect(cardX, cardY, cardW, cardH, 22, 22);
                g.setColor(spellColor);
                g.setStroke(new BasicStroke(3f));
                g.drawRoundRect(cardX + 2, cardY + 2, Math.max(1, cardW - 5), cardH - 5, 20, 20);
                if (cardW > 20) {
                    g.drawOval(centerX - cardW / 4, cardY + cardH / 2 - cardW / 4, cardW / 2, cardW / 2);
                }
            } else {
                g.setPaint(new GradientPaint(cardX, cardY, spellColor.brighter(),
                        cardX, cardY + cardH, spellColor.darker().darker()));
                g.fillRoundRect(cardX, cardY, cardW, cardH, 22, 22);
                if (cardW > 12 && fx.art != null) {
                    Shape oldClip = g.getClip();
                    g.clip(new RoundRectangle2D.Float(cardX + 7, cardY + 8,
                            Math.max(1, cardW - 14), cardH - 49, 15, 15));
                    g.drawImage(fx.art, cardX + 7, cardY + 8, Math.max(1, cardW - 14), cardH - 49, null);
                    g.setClip(oldClip);
                }
                g.setColor(new Color(16, 12, 24, 225));
                g.fillRoundRect(cardX + 6, cardY + cardH - 39, Math.max(1, cardW - 12), 31, 10, 10);
                if (cardW > 42) {
                    g.setFont(UiFonts.inter(Font.BOLD, 15));
                    FontMetrics fm = g.getFontMetrics();
                    String name = fx.spellName == null ? "SPELL" : fx.spellName.toUpperCase();
                    g.setColor(Color.WHITE);
                    g.drawString(name, centerX - fm.stringWidth(name) / 2, cardY + cardH - 17);
                }
                g.setColor(new Color(255, 245, 205));
                g.setStroke(new BasicStroke(3f));
                g.drawRoundRect(cardX + 2, cardY + 2, Math.max(1, cardW - 5), cardH - 5, 20, 20);
            }
        } else {
            float pulseT = (elapsed - SPELL_CAST_CARD_FLIP_MS) / (float) SPELL_CAST_CARD_PULSE_MS;
            pulseT = Math.max(0f, Math.min(1f, pulseT));
            float eased = easeOutCubic(pulseT);
            int orbX = Math.round(centerX + (targetX - centerX) * eased);
            int orbY = Math.round(centerY + (targetY - centerY) * eased);

            if (pulseT < 1f) {
                g.setStroke(new BasicStroke(12f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.setColor(new Color(spellColor.getRed(), spellColor.getGreen(), spellColor.getBlue(), 48));
                g.drawLine(centerX, centerY, orbX, orbY);
                g.setStroke(new BasicStroke(3.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.setColor(new Color(255, 255, 255, 205));
                g.drawLine(centerX, centerY, orbX, orbY);
                int orbRadius = 10 + Math.round(4f * (float) Math.sin(pulseT * Math.PI * 6));
                g.setColor(new Color(spellColor.getRed(), spellColor.getGreen(), spellColor.getBlue(), 85));
                g.fillOval(orbX - orbRadius * 2, orbY - orbRadius * 2, orbRadius * 4, orbRadius * 4);
                g.setColor(Color.WHITE);
                g.fillOval(orbX - orbRadius / 2, orbY - orbRadius / 2, orbRadius, orbRadius);
            } else {
                float impactT = Math.min(1f,
                        (elapsed - SPELL_CAST_CARD_FLIP_MS - SPELL_CAST_CARD_PULSE_MS)
                                / (float) SPELL_CAST_CARD_IMPACT_MS);
                int radius = Math.round(SQUARE_SIZE * (0.18f + 0.75f * easeOutCubic(impactT)));
                int alpha = Math.max(0, Math.round(230 * (1f - impactT)));
                g.setStroke(new BasicStroke(5f * (1f - impactT) + 1f));
                g.setColor(new Color(spellColor.getRed(), spellColor.getGreen(), spellColor.getBlue(), alpha));
                g.drawOval(targetX - radius, targetY - radius, radius * 2, radius * 2);
                int flashRadius = Math.round(SQUARE_SIZE * (0.55f - 0.25f * impactT));
                g.setColor(new Color(255, 255, 255, Math.max(0, Math.round(150 * (1f - impactT)))));
                g.fillOval(targetX - flashRadius, targetY - flashRadius, flashRadius * 2, flashRadius * 2);
            }
        }
        g.dispose();
    }

    void drawPendingFireballVictims(Graphics2D source) {
        if (pendingFireballVictims.isEmpty()) return;
        Graphics2D g = (Graphics2D) source.create();
        for (PendingFireballVictim pending : pendingFireballVictims) {
            if (pending == null || pending.piece == null || !inBounds(pending.row, pending.col)) continue;
            int displayRow = boardFlipped ? 7 - pending.row : pending.row;
            int displayCol = boardFlipped ? 7 - pending.col : pending.col;
            pending.piece.draw(g, displayCol * SQUARE_SIZE, displayRow * SQUARE_SIZE);
        }
        g.dispose();
    }

    void drawFogSquare(Graphics2D g2, int pixelX, int pixelY, int boardRow, int boardCol, float fogAlpha) {
        if (fogAlpha <= 0.001f) return;
        ensureFogTexture();
        int texW = fogCloudTexture.getWidth();
        int texH = fogCloudTexture.getHeight();
        int maxSx = Math.max(1, texW - SQUARE_SIZE - 1);
        int maxSy = Math.max(1, texH - SQUARE_SIZE - 1);

        int sx = Math.floorMod((int) (fogPhaseX + boardCol * 63 + boardRow * 37), maxSx);
        int sy = Math.floorMod((int) (fogPhaseY + boardCol * 29 + boardRow * 61), maxSy);

        Graphics2D gf = (Graphics2D) g2.create();
        gf.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, Math.min(1f, fogAlpha))));

        gf.drawImage(fogCloudTexture,
            pixelX, pixelY, pixelX + SQUARE_SIZE, pixelY + SQUARE_SIZE,
            sx, sy, sx + SQUARE_SIZE, sy + SQUARE_SIZE, null);

        int pulse = (int) (18 * (0.5 + 0.5 * Math.sin((fogPhaseX + boardRow * 21 + boardCol * 17) * 0.04)));
        int alpha = (int) ((120 + pulse) * fogAlpha);
        gf.setColor(new Color(10, 12, 16, Math.max(0, Math.min(255, alpha))));
        gf.fillRect(pixelX, pixelY, SQUARE_SIZE, SQUARE_SIZE);
        gf.dispose();
    }

    /**
     * The duck being thrown to its new square: it flies up in an arc that bends a little to
     * one side, slow off the hand, fast in the middle, slowing into the landing; it leans
     * into the throw and rocks as it flies, stretches with the speed, lands with a squash,
     * hops once and settles. Its shadow stays on the board, shrinking while it's high.
     */
    void drawDuckThrow(Graphics g, float t) {
        final float S = SQUARE_SIZE;
        int fr = boardFlipped ? 7 - duckAnimFromRow : duckAnimFromRow, fc = boardFlipped ? 7 - duckAnimFromCol : duckAnimFromCol;
        int tr = boardFlipped ? 7 - duckAnimToRow : duckAnimToRow, tc = boardFlipped ? 7 - duckAnimToCol : duckAnimToCol;
        float fromX = fc * S, fromY = fr * S, toX = tc * S, toY = tr * S;
        float dx = toX - fromX, dy = toY - fromY;
        float len = (float) Math.max(1.0, Math.hypot(dx, dy));
        float dist = len / S;
        float dir = dx != 0 ? Math.signum(dx) : (dy >= 0 ? 1f : -1f);   // which way it leans
        final float flight = 0.80f;                // the rest is the landing hop

        float px, py, lift, tilt, sx = 1f, sy = 1f;
        if (t < flight) {
            float u = t / flight;
            // speeds up off the hand, slows as it comes down (not one steady speed)
            float e = u < 0.5f ? 2 * u * u : 1 - (float) Math.pow(-2 * u + 2, 2) / 2;
            px = fromX + dx * e;
            py = fromY + dy * e;
            // a gentle sideways curve, so the path isn't a straight line
            float bend = S * 0.24f * Math.min(1f, dist / 2f) * duckThrowBend * (float) Math.sin(Math.PI * e);
            px += -dy / len * bend;
            py += dx / len * bend;
            // up and over in an arc -- higher for longer throws
            lift = S * Math.min(1.5f, 0.5f + 0.13f * dist) * 4 * e * (1 - e);
            // leans into the throw, tips back as it comes down, with a little rocking on top
            tilt = dir * (float) Math.toRadians(26 * Math.sin(Math.PI * 2 * e) * (1 - 0.35f * e)
                    + 7 * Math.sin(e * 5 * Math.PI) * (1 - e));
            // stretched while it's fast
            float speed = (float) Math.sin(Math.PI * e);
            sx = 1f - 0.07f * speed;
            sy = 1f + 0.09f * speed;
        } else {
            float v = (t - flight) / (1 - flight);
            px = toX;
            py = toY;
            // one small hop after landing
            lift = S * 0.15f * (float) Math.sin(Math.PI * v) * (1 - 0.4f * v);
            // squashed as it hits, springing back
            float hit = Math.max(0f, 1 - v / 0.35f);
            sx = 1f + 0.20f * hit;
            sy = 1f - 0.17f * hit;
            tilt = dir * (float) Math.toRadians(-9 * Math.sin(Math.PI * v) * (1 - v));
        }

        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        // its shadow on the board
        float high = Math.min(1f, lift / (S * 1.5f));
        float shW = S * 0.62f * (1 - 0.45f * high), shH = S * 0.16f * (1 - 0.45f * high);
        g2.setColor(new Color(0, 0, 0, Math.round(70 * (1 - 0.6f * high))));
        g2.fill(new java.awt.geom.Ellipse2D.Float(px + S / 2 - shW / 2, py + S * 0.88f - shH / 2, shW, shH));
        // the duck, pivoting on its base
        g2.translate(px + S / 2, py + S * 0.92f - lift);
        g2.rotate(tilt);
        g2.scale(sx, sy);
        g2.drawImage(duckImage, Math.round(-S / 2), Math.round(-S * 0.92f), Math.round(S), Math.round(S), null);
        g2.dispose();
    }

    /**
     * Draws the duck popping in: it springs up from nothing with a squash-and-stretch wobble,
     * a little tilt that rocks back and forth, and a gold ring bursting out behind it.
     */
    void drawDuckPop(Graphics g, int x, int y) {
        float t = duckPopT();
        float s = duckPopScale();
        Graphics2D gp = (Graphics2D) g.create();
        gp.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        gp.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        float cx = x + SQUARE_SIZE / 2f, cy = y + SQUARE_SIZE / 2f;
        // the burst ring (behind the duck)
        if (t >= 0f && t < 0.55f) {
            float k = t / 0.55f;
            float r = SQUARE_SIZE * (0.25f + 0.55f * (1 - (1 - k) * (1 - k)));
            gp.setColor(new Color(255, 205, 70, Math.round(170 * (1 - k))));
            gp.setStroke(new BasicStroke(Math.max(1.5f, 6f * (1 - k))));
            gp.draw(new java.awt.geom.Ellipse2D.Float(cx - r, cy - r, 2 * r, 2 * r));
            // little sparkles flying out
            for (int i = 0; i < 6; i++) {
                double a = Math.toRadians(i * 60 + 15);
                float d = r * 1.08f, sp = 5f * (1 - k);
                float px = cx + (float) Math.cos(a) * d, py = cy + (float) Math.sin(a) * d;
                gp.fill(new java.awt.geom.Ellipse2D.Float(px - sp / 2, py - sp / 2, sp, sp));
            }
        }
        // squash and stretch: wide when it's small, tall as it shoots past full size
        float wob = t < 0f ? 0f : (float) (Math.exp(-6 * t) * Math.sin(t * 4.2 * Math.PI));
        float sx = Math.max(0f, s * (1 + 0.16f * wob)), sy = Math.max(0f, s * (1 - 0.16f * wob));
        double tilt = t < 0f ? 0 : Math.toRadians(14 * Math.exp(-5 * t) * Math.sin(t * 5 * Math.PI));
        // it pops from the bottom of the square, like springing up out of the board
        float baseY = y + SQUARE_SIZE * 0.92f;
        gp.translate(cx, baseY);
        gp.rotate(tilt);
        gp.scale(sx, sy);
        gp.drawImage(duckImage, Math.round(-SQUARE_SIZE / 2f), Math.round(-SQUARE_SIZE * 0.92f), SQUARE_SIZE, SQUARE_SIZE, null);
        gp.dispose();
    }

    void drawEndBadges(Graphics gIn) {
        if (!badgeOverlayPass) refreshBadgeOverlay();
        if (endBadge == null) return;
        long now = System.currentTimeMillis();
        // stepping through the moves: off the final position the badges fade away quickly;
        // back on it, the whole sequence plays again
        boolean atFinal = !viewingPast && currentStateIndex == boardStates.size() - 1;
        if (atFinal != endBadgeAtFinal) {
            endBadgeAtFinal = atFinal;
            if (atFinal) {
                endBadgeStartMs = now;
                kickEndBadgeTimer(END_BADGE_POP_MS + 60);
            } else {
                endBadgeFadeMs = now;
                kickEndBadgeTimer(END_BADGE_FADE_MS + 40);
            }
        }
        long el;
        float fade = 1f;
        if (atFinal) {
            if (animating) return;
            el = now - endBadgeStartMs;
        } else {
            fade = 1f - (now - endBadgeFadeMs) / END_BADGE_FADE_MS;
            if (fade <= 0f) return;
            el = Math.max(now - endBadgeStartMs, Math.round(END_BADGE_POP_MS));   // the small badges, fading
        }
        Graphics2D g0 = (Graphics2D) gIn.create();
        if (fade < 1f) g0.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, fade));
        // the sequence (like chess.com's): the square fills with the colour and a big symbol
        // with a label, holds, then it all shrinks into the small badge on the corner
        float in = Math.min(1f, el / END_BADGE_IN_MS);
        float out = el <= END_BADGE_IN_MS + END_BADGE_HOLD_MS ? 0f
                : Math.min(1f, (el - END_BADGE_IN_MS - END_BADGE_HOLD_MS) / END_BADGE_OUT_MS);
        float inE = 1f - (1f - in) * (1f - in);                           // ease-out
        float outE = out < 0.5f ? 2 * out * out : 1 - (float) Math.pow(-2 * out + 2, 2) / 2;   // ease-in-out
        for (int side = 0; side < 2; side++) {
            boolean white = side == 0;
            int[] sq = kingSquareForBadge(white);
            if (sq == null) continue;
            EndBadge kind;
            if (endBadge == EndBadge.DRAW) kind = EndBadge.DRAW;
            else if (endBadgeWhiteWon != null && endBadgeWhiteWon == white) kind = null;   // the winner
            else kind = endBadge;
            Color fill = kind == null ? new Color(98, 170, 64) : kind == EndBadge.DRAW ? new Color(122, 124, 138) : new Color(214, 76, 64);
            int dr = boardFlipped ? 7 - sq[0] : sq[0], dc = boardFlipped ? 7 - sq[1] : sq[1];
            float s = SQUARE_SIZE, x0 = dc * s, y0 = dr * s;
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            // 1. the square takes the colour (covering the king), and gives it back at the end
            float squareA = inE * (1f - Math.min(1f, out * 2.2f));
            if (squareA > 0.01f) {
                g.setColor(new Color(fill.getRed(), fill.getGreen(), fill.getBlue(), Math.round(255 * squareA)));
                g.fill(new java.awt.geom.Rectangle2D.Float(x0, y0, s, s));
            }

            // 2. the symbol: big in the middle of the square, then shrinking into the corner badge
            float in2 = -s * 0.012f, small = s * 0.40f;       // right in the corner
            float bigCx = x0 + s / 2, bigCy = y0 + s / 2, big = s * 0.78f;
            // just inside the square's top-right corner (kept on the board at the edges)
            // the same spot on every square: on the top row / right file it reaches past the
            // board, and the badge layer above the board shows that part (see BadgeOverlay)
            float endCx = x0 + s - s * 0.08f, endCy = y0 + s * 0.085f;   // a touch in from the corner
            float cx = bigCx + (endCx - bigCx) * outE, cy = bigCy + (endCy - bigCy) * outE;
            float d = big + (small - big) * outE;
            // a little spring as it first appears
            float pop = in >= 1f ? 1f : (float) (1 - Math.exp(-6 * in) * Math.cos(in * 3.0 * Math.PI));
            Graphics2D gb = (Graphics2D) g.create();
            gb.translate(cx, cy);
            gb.scale(pop, pop);
            // the round disc grows in under the symbol as it shrinks (none while it's big:
            // the coloured square is its background then)
            if (outE > 0.01f) {
                gb.setColor(new Color(0, 0, 0, Math.round(55 * outE)));
                gb.fill(new java.awt.geom.Ellipse2D.Float(-d / 2 + 0.5f, -d / 2 + 2f, d, d));
                gb.setColor(new Color(fill.getRed(), fill.getGreen(), fill.getBlue(), Math.round(255 * outE)));
                gb.fill(new java.awt.geom.Ellipse2D.Float(-d / 2, -d / 2, d, d));
            }
            drawBadgeGlyph(gb, kind, d);
            gb.dispose();

            // 3. the label pill on the square's top-right corner ("Resign", "Winner"...)
            float labelA = inE * (1f - Math.min(1f, outE * 1.8f));
            if (labelA > 0.01f) {
                String label = badgeLabel(kind);
                g.setFont(AnalysisTheme.display(s * 0.19f));
                FontMetrics fm = g.getFontMetrics();
                float ph = s * 0.27f, pw = fm.stringWidth(label) + ph * 0.9f;
                float px = x0 + s - pw * 0.42f, py = y0 - ph * 0.30f;
                px = Math.max(1, Math.min(BOARD_SIZE - pw - 1, px));
                py = Math.max(1, py);
                Graphics2D gl = (Graphics2D) g.create();
                gl.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.min(1f, labelA)));
                float lp = pop;                                   // springs in with the symbol
                gl.translate(px + pw / 2, py + ph / 2);
                gl.scale(lp, lp);
                gl.setColor(new Color(0, 0, 0, 50));
                gl.fill(new java.awt.geom.RoundRectangle2D.Float(-pw / 2, -ph / 2 + 1.5f, pw, ph, ph, ph));
                gl.setColor(Color.WHITE);
                gl.fill(new java.awt.geom.RoundRectangle2D.Float(-pw / 2, -ph / 2, pw, ph, ph, ph));
                gl.setColor(fill);
                gl.drawString(label, -fm.stringWidth(label) / 2f, (fm.getAscent() - fm.getDescent()) / 2f);
                gl.dispose();
            }
            g.dispose();
        }
        g0.dispose();
    }

    /** The white symbol inside a badge, centred on (0, 0); {@code kind} null = the winner's crown. */
    void drawBadgeGlyph(Graphics2D g, EndBadge kind, float d) {
        g.setColor(Color.WHITE);
        float u = d / 28f;                                         // drawn on a 28-unit badge
        g.setStroke(new BasicStroke(2.6f * u, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        java.awt.geom.Path2D.Float p = new java.awt.geom.Path2D.Float();
        if (kind == null) {                                        // crown
            p.moveTo(-8 * u, 5 * u); p.lineTo(-9 * u, -5 * u); p.lineTo(-4 * u, -1 * u); p.lineTo(0, -7 * u);
            p.lineTo(4 * u, -1 * u); p.lineTo(9 * u, -5 * u); p.lineTo(8 * u, 5 * u); p.closePath();
            g.fill(p);
            g.fill(new java.awt.geom.RoundRectangle2D.Float(-8 * u, 6 * u, 16 * u, 2.6f * u, 2 * u, 2 * u));
            return;
        }
        switch (kind) {
            case MATE: {                                           // #
                g.draw(new java.awt.geom.Line2D.Float(-2.5f * u, -7.5f * u, -4.5f * u, 7.5f * u));
                g.draw(new java.awt.geom.Line2D.Float(4.5f * u, -7.5f * u, 2.5f * u, 7.5f * u));
                g.draw(new java.awt.geom.Line2D.Float(-7.5f * u, -2.8f * u, 7.5f * u, -2.8f * u));
                g.draw(new java.awt.geom.Line2D.Float(-8 * u, 2.8f * u, 7 * u, 2.8f * u));
                break;
            }
            case RESIGN: {                                         // a flag on a pole
                g.draw(new java.awt.geom.Line2D.Float(-5 * u, -8 * u, -5 * u, 8.5f * u));
                p.moveTo(-5 * u, -8 * u); p.curveTo(-1 * u, -10 * u, 2 * u, -5 * u, 7 * u, -7 * u);
                p.lineTo(7 * u, 1 * u); p.curveTo(2 * u, 3 * u, -1 * u, -2 * u, -5 * u, 0); p.closePath();
                g.fill(p);
                break;
            }
            case TIME: {                                           // a clock
                g.draw(new java.awt.geom.Ellipse2D.Float(-8 * u, -8 * u, 16 * u, 16 * u));
                g.draw(new java.awt.geom.Line2D.Float(0, 0, 0, -5 * u));
                g.draw(new java.awt.geom.Line2D.Float(0, 0, 3.5f * u, 2.5f * u));
                break;
            }
            case ABANDON: {                                        // a door frame with an arrow leaving it
                p.moveTo(-1 * u, -8 * u); p.lineTo(-7.5f * u, -8 * u); p.lineTo(-7.5f * u, 8 * u); p.lineTo(-1 * u, 8 * u);
                g.draw(p);
                g.draw(new java.awt.geom.Line2D.Float(-3 * u, 0, 8 * u, 0));
                java.awt.geom.Path2D.Float a = new java.awt.geom.Path2D.Float();
                a.moveTo(4 * u, -4 * u); a.lineTo(8 * u, 0); a.lineTo(4 * u, 4 * u);
                g.draw(a);
                break;
            }
            case BLAST: {                                          // a burst
                int n = 8;
                for (int i = 0; i < n * 2; i++) {
                    double ang = Math.PI * i / n - Math.PI / 2;
                    float r = (i % 2 == 0 ? 9f : 4.2f) * u;
                    float x = (float) Math.cos(ang) * r, y = (float) Math.sin(ang) * r;
                    if (i == 0) p.moveTo(x, y); else p.lineTo(x, y);
                }
                p.closePath();
                g.fill(p);
                break;
            }
            case THREE_CHECK: {                                    // 3+
                g.setFont(AnalysisTheme.display(15 * u));
                FontMetrics fm = g.getFontMetrics();
                String s = "3+";
                g.drawString(s, -fm.stringWidth(s) / 2f, (fm.getAscent() - fm.getDescent()) / 2f);
                break;
            }
            case HILL: {                                           // a hill with a little flag
                p.moveTo(-9 * u, 7 * u); p.lineTo(0, -3 * u); p.lineTo(9 * u, 7 * u); p.closePath();
                g.fill(p);
                g.setStroke(new BasicStroke(1.8f * u, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(new java.awt.geom.Line2D.Float(0, -3 * u, 0, -9 * u));
                java.awt.geom.Path2D.Float f = new java.awt.geom.Path2D.Float();
                f.moveTo(0, -9 * u); f.lineTo(5 * u, -7.5f * u); f.lineTo(0, -6 * u); f.closePath();
                g.fill(f);
                break;
            }
            case DRAW: {                                           // ½
                g.setFont(AnalysisTheme.display(17 * u));
                FontMetrics fm = g.getFontMetrics();
                String s = "½";
                g.drawString(s, -fm.stringWidth(s) / 2f, (fm.getAscent() - fm.getDescent()) / 2f);
                break;
            }
            default: {                                             // CAPTURED / OTHER: an X
                g.draw(new java.awt.geom.Line2D.Float(-6 * u, -6 * u, 6 * u, 6 * u));
                g.draw(new java.awt.geom.Line2D.Float(6 * u, -6 * u, -6 * u, 6 * u));
            }
        }
    }

    /** Draws a piece, scaled about its square's middle while it pops in. */
    void drawPieceWithPopIn(Graphics g, Piece p, int x, int y) {
        if (popIns.isEmpty() || !popIns.containsKey(p)) { p.draw(g, x, y); return; }
        long now = System.nanoTime();
        float k = popInScale(p, now);
        if (k <= 0.001f) return;
        float t = Math.min(1f, (now - popIns.get(p)) / 1e6f / POP_IN_MS);
        Graphics2D gp = (Graphics2D) g.create();
        gp.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        gp.translate(x + SQUARE_SIZE / 2.0, y + SQUARE_SIZE / 2.0);
        gp.scale(k, k);
        gp.translate(-SQUARE_SIZE / 2.0, -SQUARE_SIZE / 2.0);
        gp.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.min(1f, t * 4f)));
        p.draw(gp, 0, 0);
        gp.dispose();
    }

    void drawUrielChooser(Graphics2D source) {
        if (!urielChooserActive) return;
        long now = System.currentTimeMillis();
        float rawProgress;
        if (urielChooserSelectedIndex < 0) {
            rawProgress = Math.min(
                1f,
                (now - urielChooserOpenedAtMs) / (float) URIEL_CHOOSER_TRANSITION_MS
            );
        } else {
            float exitProgress = Math.min(
                1f,
                (now - urielChooserSelectedAtMs) / (float) URIEL_CHOOSER_TRANSITION_MS
            );
            rawProgress = 1f - exitProgress;
        }
        float visualProgress = easeOutCubic(rawProgress);
        float visibility = visualProgress;

        Graphics2D g = (Graphics2D) source.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.76f * visibility));
        g.setColor(new Color(4, 5, 12));
        g.fillRect(0, 0, BOARD_SIZE, BOARD_SIZE);

        RadialGradientPaint glow = new RadialGradientPaint(
            new Point(BOARD_SIZE / 2, BOARD_SIZE / 2),
            BOARD_SIZE * 0.62f,
            new float[]{0f, 0.55f, 1f},
            new Color[]{
                new Color(126, 92, 24, Math.round(105 * visibility)),
                new Color(45, 31, 15, Math.round(38 * visibility)),
                new Color(0, 0, 0, 0)
            }
        );
        g.setPaint(glow);
        g.fillRect(0, 0, BOARD_SIZE, BOARD_SIZE);
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, visibility));

        g.setFont(new Font("Serif", Font.BOLD, 28));
        String title = "HALL OF THE FALLEN";
        FontMetrics titleMetrics = g.getFontMetrics();
        int titleX = (BOARD_SIZE - titleMetrics.stringWidth(title)) / 2;
        g.setColor(new Color(0, 0, 0, 170));
        g.drawString(title, titleX + 2, 54);
        g.setColor(new Color(255, 224, 139));
        g.drawString(title, titleX, 52);

        g.setFont(UiFonts.inter(Font.PLAIN, 13));
        String subtitle = "Choose a captured soul to return";
        FontMetrics subMetrics = g.getFontMetrics();
        g.setColor(new Color(230, 220, 195, 205));
        g.drawString(subtitle, (BOARD_SIZE - subMetrics.stringWidth(subtitle)) / 2, 75);

        double haloPhase = now / 620.0;
        for (int i = 0; i < urielChooserTypes.size(); i++) {
            Rectangle card = getUrielChooserCardBounds(i);
            boolean hovered = i == urielChooserHoverIndex && urielChooserSelectedIndex < 0;
            boolean selected = i == urielChooserSelectedIndex;
            float rise = hovered ? 9f : 0f;
            float transitionOffset = (1f - visualProgress) * (32f + (i % 3) * 8f);
            int drawY = Math.round(card.y - rise + transitionOffset);
            int cardW = card.width - 22;
            int cardH = card.height - 28;
            int duplicateCount = i < urielChooserCounts.size() ? urielChooserCounts.get(i) : 1;
            int visibleLayers = Math.min(4, Math.max(1, duplicateCount));

            Graphics2D cg = (Graphics2D) g.create();
            cg.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, visibility));
            int arc = 18;
            for (int layer = visibleLayers - 1; layer >= 0; layer--) {
                int layerX = card.x + layer * 6;
                int layerY = drawY - layer * 4;
                cg.setPaint(new GradientPaint(
                    layerX, layerY,
                    hovered || selected ? new Color(73, 59, 31, 235) : new Color(35, 35, 43, 220),
                    layerX, layerY + cardH,
                    hovered || selected ? new Color(31, 23, 13, 240) : new Color(15, 16, 23, 235)
                ));
                cg.fillRoundRect(layerX, layerY, cardW, cardH, arc, arc);
                cg.setColor(hovered || selected ? new Color(255, 222, 123) : new Color(128, 119, 100));
                cg.setStroke(new BasicStroke(layer == 0 && (hovered || selected) ? 2.4f : 1.2f));
                cg.drawRoundRect(layerX, layerY, cardW - 1, cardH - 1, arc, arc);
            }

            int cx = card.x + cardW / 2;
            int pedestalY = drawY + cardH - 23;
            cg.setColor(new Color(255, 206, 82, hovered || selected ? 145 : 65));
            cg.fillOval(cx - 27, pedestalY - 5, 54, 12);
            cg.setColor(new Color(255, 232, 154, hovered || selected ? 220 : 110));
            cg.drawOval(cx - 27, pedestalY - 5, 54, 12);

            if (hovered || selected) {
                cg.rotate(haloPhase, cx, drawY + 45);
                cg.setColor(new Color(255, 223, 120, selected ? 235 : 185));
                cg.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                cg.drawOval(cx - 31, drawY + 14, 62, 62);
                for (int ray = 0; ray < 8; ray++) {
                    double a = ray * Math.PI / 4.0;
                    int x1 = cx + (int) Math.round(Math.cos(a) * 34);
                    int y1 = drawY + 45 + (int) Math.round(Math.sin(a) * 34);
                    int x2 = cx + (int) Math.round(Math.cos(a) * 39);
                    int y2 = drawY + 45 + (int) Math.round(Math.sin(a) * 39);
                    cg.drawLine(x1, y1, x2, y2);
                }
                cg.rotate(-haloPhase, cx, drawY + 45);
            }

            Piece displayPiece = createPieceByType(urielChooserTypes.get(i), urielChooserSideWhite);
            if (displayPiece != null) {
                Graphics2D pg = (Graphics2D) cg.create();
                float pieceAlpha = hovered || selected ? 1f : 0.62f;
                pg.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, pieceAlpha));
                displayPiece.draw(pg, cx - SQUARE_SIZE / 2, drawY + 4);
                pg.dispose();
            }

            String label = urielChooserLabels.get(i);
            cg.setFont(UiFonts.inter(Font.BOLD, 13));
            FontMetrics lm = cg.getFontMetrics();
            cg.setColor(hovered || selected ? new Color(255, 238, 184) : new Color(205, 202, 194));
            cg.drawString(label, cx - lm.stringWidth(label) / 2, drawY + cardH + 20);
            cg.dispose();
        }

        if (urielChooserSelectedIndex < 0) {
            g.setFont(UiFonts.inter(Font.PLAIN, 12));
            String cancel = "Click Uriel again or press Esc to cancel";
            FontMetrics fm = g.getFontMetrics();
            g.setColor(new Color(210, 205, 194, 170));
            g.drawString(cancel, (BOARD_SIZE - fm.stringWidth(cancel)) / 2, BOARD_SIZE - 18);
        }
        g.dispose();
    }

    void drawUrielPlacementTargets(Graphics2D source, List<int[]> moves) {
        Graphics2D g = (Graphics2D) source.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        double phase = (System.currentTimeMillis() % 2600L) / 2600.0 * Math.PI * 2.0;
        float pulse = (float) (0.5 + 0.5 * Math.sin(phase * 2.0));

        for (int[] move : moves) {
            if (move == null || move.length < 4) continue;
            int row = move[2], col = move[3];
            int displayRow = boardFlipped ? 7 - row : row;
            int displayCol = boardFlipped ? 7 - col : col;
            int cx = displayCol * SQUARE_SIZE + SQUARE_SIZE / 2;
            int cy = displayRow * SQUARE_SIZE + SQUARE_SIZE / 2;
            int radius = Math.round(SQUARE_SIZE * (0.25f + pulse * 0.025f));

            g.setColor(new Color(255, 220, 105, 34 + Math.round(pulse * 30)));
            g.fillOval(cx - radius - 7, cy - radius - 7, (radius + 7) * 2, (radius + 7) * 2);
            g.rotate(phase, cx, cy);
            g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(new Color(255, 231, 142, 205));
            g.drawOval(cx - radius, cy - radius, radius * 2, radius * 2);
            for (int i = 0; i < 8; i++) {
                double a = i * Math.PI / 4.0;
                int x1 = cx + (int) Math.round(Math.cos(a) * (radius - 4));
                int y1 = cy + (int) Math.round(Math.sin(a) * (radius - 4));
                int x2 = cx + (int) Math.round(Math.cos(a) * (radius + 5));
                int y2 = cy + (int) Math.round(Math.sin(a) * (radius + 5));
                g.drawLine(x1, y1, x2, y2);
            }
            g.rotate(-phase, cx, cy);
        }
        g.dispose();
    }

    void drawUrielGhostPiece(Graphics2D source) {
        if (!pendingUrielPlacement || !inBounds(urielHoverRow, urielHoverCol)) return;
        Piece ghost = createPieceByType(pendingUrielPieceType, pendingUrielSideWhite);
        if (ghost == null) return;
        int displayRow = boardFlipped ? 7 - urielHoverRow : urielHoverRow;
        int displayCol = boardFlipped ? 7 - urielHoverCol : urielHoverCol;
        int x = displayCol * SQUARE_SIZE;
        int y = displayRow * SQUARE_SIZE;

        Graphics2D g = (Graphics2D) source.create();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.48f));
        ghost.draw(g, x, y);
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.85f));
        g.setColor(new Color(255, 240, 172));
        g.setStroke(new BasicStroke(2f));
        g.drawOval(x + 9, y + 9, SQUARE_SIZE - 18, SQUARE_SIZE - 18);
        g.dispose();
    }

    void drawUrielResurrectionFx(Graphics2D source) {
        long now = System.currentTimeMillis();
        for (UrielResurrectionFx fx : urielResurrectionFx) {
            float t = Math.max(0f, Math.min(1f, (now - fx.startMs) / (float) fx.durationMs));
            int displayRow = boardFlipped ? 7 - fx.row : fx.row;
            int displayCol = boardFlipped ? 7 - fx.col : fx.col;
            int x = displayCol * SQUARE_SIZE;
            int y = displayRow * SQUARE_SIZE;
            int cx = x + SQUARE_SIZE / 2;
            int cy = y + SQUARE_SIZE / 2;
            Graphics2D g = (Graphics2D) source.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            float flash = t < 0.22f ? t / 0.22f : Math.max(0f, 1f - (t - 0.22f) / 0.55f);
            if (flash > 0f) {
                g.setPaint(new GradientPaint(cx, 0, new Color(255, 255, 230, 0),
                    cx, cy, new Color(255, 235, 130, Math.round(190 * flash))));
                int beamW = Math.max(5, Math.round(SQUARE_SIZE * (0.10f + 0.20f * flash)));
                g.fillRoundRect(cx - beamW / 2, 0, beamW, cy + 8, beamW, beamW);
            }

            float sealT = Math.min(1f, t / 0.32f);
            float sealFade = t < 0.72f ? 1f : Math.max(0f, (1f - t) / 0.28f);
            int sealR = Math.round(SQUARE_SIZE * (0.16f + 0.42f * easeOutCubic(sealT)));
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.85f * sealFade));
            g.setColor(new Color(255, 210, 70));
            g.setStroke(new BasicStroke(3f));
            g.drawOval(cx - sealR, cy - Math.round(sealR * 0.36f), sealR * 2, Math.round(sealR * 0.72f));

            float wingT = Math.max(0f, Math.min(1f, (t - 0.14f) / 0.42f));
            int wingW = Math.round(SQUARE_SIZE * 0.82f * easeOutCubic(wingT));
            int wingH = Math.round(SQUARE_SIZE * 0.58f);
            g.setColor(new Color(255, 244, 190, Math.round(210 * sealFade)));
            g.setStroke(new BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.drawArc(cx - wingW, cy - wingH / 2, wingW, wingH, 205, 105);
            g.drawArc(cx, cy - wingH / 2, wingW, wingH, -130, 105);

            for (int i = 0; i < 18; i++) {
                double seed = i * 2.399963229728653;
                double angle = seed + t * Math.PI * 3.5;
                float orbit = SQUARE_SIZE * (0.17f + (i % 5) * 0.055f);
                float rise = t * SQUARE_SIZE * (0.35f + (i % 4) * 0.12f);
                int px = cx + Math.round((float) Math.cos(angle) * orbit);
                int py = cy + Math.round((float) Math.sin(angle) * orbit * 0.38f - rise + SQUARE_SIZE * 0.32f);
                float particleFade = Math.max(0f, 1f - t) * (0.55f + (i % 3) * 0.2f);
                int size = 2 + i % 4;
                g.setColor(new Color(255, 236, 145, Math.min(255, Math.round(255 * particleFade))));
                g.fillOval(px - size / 2, py - size / 2, size, size);
            }

            float reveal = Math.max(0f, Math.min(1f, (t - 0.25f) / 0.55f));
            reveal = 1f - (1f - reveal) * (1f - reveal);
            if (fx.piece != null && reveal > 0f) {
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, reveal));
                fx.piece.draw(g, x, y);
                float glow = Math.max(0f, 1f - Math.abs(t - 0.55f) / 0.35f);
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, glow * 0.42f));
                g.setColor(new Color(255, 255, 225));
                g.fillOval(x + 8, y + 8, SQUARE_SIZE - 16, SQUARE_SIZE - 16);
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, reveal));
                fx.piece.draw(g, x, y);
            }
            g.dispose();
        }
    }

    void paintHintArrow(Graphics g) {
        if (hintFade.prev != null) paintHintArrow(g, hintFade.prev, hintFade.ease(hintFade.prevA));
        if (hintFade.cur != null && !animating) paintHintArrow(g, hintFade.cur, hintFade.ease(hintFade.curA));
    }

    void paintHintArrow(Graphics g, int[] m, float fade) {
        if (fade <= 0.001f) return;
        int hintFr = m[0], hintFc = m[1], hintTr = m[2], hintTc = m[3];
        Graphics2D a = (Graphics2D) g.create();
        a.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        a.scale(renderScale(), renderScale());
        int fr = boardFlipped ? 7 - hintFr : hintFr, fc = boardFlipped ? 7 - hintFc : hintFc;
        int tr = boardFlipped ? 7 - hintTr : hintTr, tc = boardFlipped ? 7 - hintTc : hintTc;
        double sx = fc * SQUARE_SIZE + SQUARE_SIZE / 2.0, sy = fr * SQUARE_SIZE + SQUARE_SIZE / 2.0;
        double ex = tc * SQUARE_SIZE + SQUARE_SIZE / 2.0, ey = tr * SQUARE_SIZE + SQUARE_SIZE / 2.0;
        double shaft = SQUARE_SIZE * 0.20, headLen = SQUARE_SIZE * 0.42, headW = SQUARE_SIZE * 0.52;
        java.awt.geom.Path2D path = new java.awt.geom.Path2D.Double();
        boolean knight = Math.abs(hintFr - hintTr) * Math.abs(hintFc - hintTc) == 2;
        double cx = sx, cy = sy;               // corner for the L of a knight move
        if (knight) {
            if (Math.abs(ey - sy) > Math.abs(ex - sx)) { cx = sx; cy = ey; } else { cx = ex; cy = sy; }
        }
        // last segment direction (for the head)
        double lx = knight ? cx : sx, ly = knight ? cy : sy;
        double len = Math.hypot(ex - lx, ey - ly);
        if (len < 1) { a.dispose(); return; }
        double ux = (ex - lx) / len, uy = (ey - ly) / len;
        double bx = ex - ux * headLen, by = ey - uy * headLen;   // base of the head
        double startInset = SQUARE_SIZE * 0.18;
        double s0x = sx, s0y = sy;
        double fx = (knight ? cx : bx) - sx, fy = (knight ? cy : by) - sy;
        double flen = Math.hypot(fx, fy);
        if (flen > 0) { s0x = sx + fx / flen * startInset; s0y = sy + fy / flen * startInset; }
        path.moveTo(s0x, s0y);
        if (knight) path.lineTo(cx, cy);
        path.lineTo(bx, by);
        a.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.82f * fade));
        a.setColor(new Color(118, 186, 68));
        a.setStroke(new BasicStroke((float) shaft, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));
        a.draw(path);
        java.awt.geom.Path2D head = new java.awt.geom.Path2D.Double();
        double px = -uy, py = ux;
        head.moveTo(ex, ey);
        head.lineTo(bx + px * headW / 2, by + py * headW / 2);
        head.lineTo(bx - px * headW / 2, by - py * headW / 2);
        head.closePath();
        a.fill(head);
        a.dispose();
    }

    @Override
    public void paint(Graphics g) {
        super.paint(g);
        paintHintArrow(g);
        if (washAlpha > 0.001f) {
            Graphics2D wg = (Graphics2D) g.create();
            wg.setColor(new Color(255, 255, 255, Math.round(255 * washAlpha)));
            wg.fillRect(0, 0, getWidth(), getHeight());
            wg.dispose();
        }
    }

    @Override
    protected void paintComponent(Graphics g) {
        Piece.ensureCurrent();          // the pieces always match the set picked in Settings
        super.paintComponent(g);
        Graphics2D gRoot = (Graphics2D) g.create();
        gRoot.scale(renderScale(), renderScale());
        g = gRoot;
        int boardShakeX = 0;
        int boardShakeY = 0;
        if (!fireballImpactFx.isEmpty()) {
            Point shake = getFireballBoardShakeOffset(System.currentTimeMillis());
            boardShakeX = shake.x;
            boardShakeY = shake.y;
            if (boardShakeX != 0 || boardShakeY != 0) {
                gRoot.translate(boardShakeX, boardShakeY);
            }
        }

        boolean fogViewerIsWhite = fogRippleActive ? fogRippleViewerIsWhite : getFogViewerIsWhite();
        boolean fogRulesActive = fogRippleActive
                || fogOfWarLive()
                || isSpellFogActiveForViewer(fogViewerIsWhite);
        updateFogTransitionTarget(fogViewerIsWhite);
        boolean fogOverlayActive = fogVisualAlpha > 0.001f;
        boolean[][] visibilityMap = (fogRulesActive || fogOverlayActive) ? computeVisibilityMap(fogViewerIsWhite) : null;
        long fogFrameTimeMs = System.currentTimeMillis();
        boolean spellFogRippleActive = fogRippleActive;

        if (!fogRulesActive && !isDuckChessMode()) {
            refreshCheckStatusCached();
        }
        boolean showCheck = AppSettings.highlightCheck();     // Settings > Gameplay > Highlight check
        boolean whiteInCheck = showCheck && !fogRulesActive && !isDuckChessMode() && cachedWhiteInCheck;
        boolean blackInCheck = showCheck && !fogRulesActive && !isDuckChessMode() && cachedBlackInCheck;
        if (selectedPiece != null) {
            if (glowingSelectedRow != selectedRow || glowingSelectedCol != selectedCol) {
                glowingSelectedRow = selectedRow;
                glowingSelectedCol = selectedCol;
                selectedGlowStartedAt = System.currentTimeMillis();
            }
        } else {
            glowingSelectedRow = -1;
            glowingSelectedCol = -1;
        }

        // pieces are drawn where they'll stand after the queued premoves
        final Piece[][] shown = premoveView();
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                int displayRow = boardFlipped ? (7 - r) : r;
                int displayCol = boardFlipped ? (7 - c) : c;
                boolean fogRippleReached = !spellFogRippleActive
                        || hasFogRippleReachedSquare(displayRow, displayCol, fogFrameTimeMs);
                boolean squareFogRulesActive = fogRulesActive && fogRippleReached;
                Color baseSquareColor = ((displayRow + displayCol) % 2 == 0) ? lightSquare : darkSquare;
                if (isKingOfTheHillMode() && isCenterSquareForKingHill(r, c)) {
                    int rr = Math.min(255, (baseSquareColor.getRed() * 3 + 110) / 4);
                    int gg = Math.min(255, (baseSquareColor.getGreen() * 3 + 145) / 4);
                    int bb = Math.min(255, (baseSquareColor.getBlue() * 3 + 220) / 4);
                    baseSquareColor = new Color(rr, gg, bb);
                }

                boolean kingInCheckSquare =
                        board[r][c] instanceof King &&
                        !fogRulesActive &&
                        !endBadgesOnFinalPosition() &&      // game over: the badge says it, no red square
                        ((board[r][c].isWhite() && whiteInCheck) ||
                         (!board[r][c].isWhite() && blackInCheck));
                
                boolean isBlinkingKing = (r == blinkKingRow && c == blinkKingCol);
                boolean isCheckFlashKing = (r == checkFlashKingRow && c == checkFlashKingCol && checkFlashStep >= 0);
                boolean isTabFocusedPieceSquare = (selectedPiece == null && r == tabFocusedPieceRow && c == tabFocusedPieceCol);
                boolean isSelectedSquare = (selectedPiece != null && r == selectedRow && c == selectedCol);
                boolean isTargetingSourceSquare = (pendingSpellTargetingId != null && selectedPiece != null
                        && r == selectedRow && c == selectedCol);
                boolean isTabMoveSourceSquare = (pendingSpellTargetingId == null && selectedPiece != null
                        && tabPieceSelectionConfirmed && r == selectedRow && c == selectedCol);
                boolean isBomberPrimedSquare = isBomberPrimedForSquare(r, c, whiteTurn);
                boolean tabSelectedSpellTargetSquare = isTabSelectedSpellTargetSquare(r, c);

                Color targetSquareColor;
                boolean immediateSquareColor = isBlinkingKing || isCheckFlashKing;
                if (isBlinkingKing && blinkVisible) {
                    targetSquareColor = baseSquareColor;
                } else if (isCheckFlashKing) {
                    Color flashColor = getCheckFlashColor();
                    targetSquareColor = flashColor != null ? flashColor : baseSquareColor;
                } else if (kingInCheckSquare) {
                    targetSquareColor = CHECK_SQUARE_COLOR;
                } else if (isBomberPrimedSquare) {
                    targetSquareColor = new Color(236, 139, 39);
                } else if (isTargetingSourceSquare) {
                    targetSquareColor = TAB_FOCUSED_SQUARE;
                } else if (tabSelectedSpellTargetSquare) {
                    targetSquareColor = TAB_FOCUSED_SQUARE;
                } else if (isTabMoveSourceSquare) {
                    targetSquareColor = TAB_FOCUSED_SQUARE;
                } else if (isTabFocusedPieceSquare) {
                    targetSquareColor = TAB_FOCUSED_SQUARE;
                } else if (isSelectedSquare) {
                    targetSquareColor = SELECTED_SQUARE;
                } else {
                    targetSquareColor = baseSquareColor;
                }

                if (!fogRulesActive && AppSettings.lastMoveHighlight() && ((r == lastMoveFromRow && c == lastMoveFromCol)
                        || (r == lastMoveToRow && c == lastMoveToCol))) {
                    // the board's own colour, made vivid, laid over the square at exactly half
                    // strength (how chess.com does it): it belongs to the board, the square
                    // underneath still shows through, and a light square stays lighter than a dark one
                    Color lastMoveTint = new Color(lastMoveOverlay.getRed(), lastMoveOverlay.getGreen(),
                            lastMoveOverlay.getBlue(), 128);
                    targetSquareColor = overlayColor(targetSquareColor, lastMoveTint);
                }
                for (int i = 0; i < premoveQueue.size(); i++) {
                    Premove premove = premoveQueue.get(i);
                    if ((r == premove.fr && c == premove.fc)
                            || (r == premove.tr && c == premove.tc)) {
                        targetSquareColor = overlayColor(
                            targetSquareColor,
                            i == 0 ? PREMOVE_FIRST_COLOR : PREMOVE_CHAIN_COLOR
                        );
                    }
                }
                // (the analysis board rings its marked squares instead -- drawn with the arrows)
                if (!analysisMode) for (MarkedSquare marked : markedSquares) {
                    if (marked.row == r && marked.col == c) {
                        targetSquareColor = overlayColor(targetSquareColor, new Color(255, 0, 0, 120));
                        break;
                    }
                }

                g.setColor(animateSquareColor(r, c, targetSquareColor, immediateSquareColor));
                g.fillRect(displayCol * SQUARE_SIZE, displayRow * SQUARE_SIZE, SQUARE_SIZE, SQUARE_SIZE);
                if (isSelectedSquare) {
                    drawSelectedSquareGlow(
                        (Graphics2D) g,
                        displayCol * SQUARE_SIZE,
                        displayRow * SQUARE_SIZE
                    );
                }

                if (fogOverlayActive && fogRippleReached
                        && (visibilityMap == null || !visibilityMap[r][c])) {
                    drawFogSquare((Graphics2D) g, displayCol * SQUARE_SIZE, displayRow * SQUARE_SIZE, r, c, fogVisualAlpha);
                }

                boolean endermanSelectionPiece = isPendingEndermanPieceSquare(r, c);
                Piece sq = shown[r][c];
                if (sq != null &&
                    (!squareFogRulesActive || (sq.isWhite() == fogViewerIsWhite || (visibilityMap != null && visibilityMap[r][c]))) &&
                    sq != animPiece && 
                    sq != animRook && !(r == vibrateRow && c == vibrateCol) && 
                    (!dragging || sq != draggedPiece) &&
                    !isBomberCaptureSourcePiece(sq, r, c) &&
                    !isPieceInActivePreExplosionAt(r, c, sq) &&
                    !threeCheckKingHidden(sq) &&
                    !isPieceHandledByEndermanPop(sq, r, c, fogFrameTimeMs) &&
                    !isPieceHandledByEndermanPhasePoof(sq, r, c) &&
                    !isPieceInUrielReveal(sq, r, c)) {  // Don't draw pieces handled by an active effect.
                    
                    // Check if this is the rotating checkmated king
                    if (r == rotatingKingRow && c == rotatingKingCol && kingRotationAngle > 0) {
                        drawRotatedKing(g, sq, displayCol * SQUARE_SIZE, displayRow * SQUARE_SIZE, kingRotationAngle);
                    } else {
                        if (endermanPhaseActive && r == endermanPhaseRow && c == endermanPhaseCol) {
                            Graphics2D gp = (Graphics2D) g.create();
                            gp.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.30f));
                            sq.draw(gp, displayCol * SQUARE_SIZE, displayRow * SQUARE_SIZE);
                            gp.dispose();
                        } else {
                            if (sq == threeCheckFadeKing) {
                                drawFadingThreeCheckKing(g, sq, displayCol * SQUARE_SIZE, displayRow * SQUARE_SIZE);
                            } else {
                                drawPieceWithPopIn(g, sq, displayCol * SQUARE_SIZE, displayRow * SQUARE_SIZE);
                            }
                        }
                        if (endermanSelectionPiece) {
                            drawEndermanPhaseOutline(
                                    (Graphics2D) g,
                                    sq,
                                    displayCol * SQUARE_SIZE,
                                    displayRow * SQUARE_SIZE,
                                    r,
                                    c,
                                    fogFrameTimeMs);
                        }
                    }
                }
            }
        }

        drawBomberCaptureFx((Graphics2D) g);
        drawPendingFireballVictims((Graphics2D) g);

        if (isDuckChessMode() && duckRow >= 0 && duckCol >= 0) {
            ensureDuckImageLoaded();
            if (duckImage != null) {
                boolean animDuck = isDuckPlacementAnimating();
                if (animDuck) {
                    float t = (float) (System.currentTimeMillis() - duckAnimStartMs) / (float) duckAnimMs;
                    drawDuckThrow(g, Math.max(0f, Math.min(1f, t)));
                } else if (!duckDragging) {
                    int displayDuckRow = boardFlipped ? (7 - duckRow) : duckRow;
                    int displayDuckCol = boardFlipped ? (7 - duckCol) : duckCol;
                    int x = displayDuckCol * SQUARE_SIZE;
                    int y = displayDuckRow * SQUARE_SIZE;
                    if (pendingDuckPlacement && duckSelected) {
                        Graphics2D gd = (Graphics2D) g.create();
                        float pulse = (float) (0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 110.0));
                        gd.setColor(new Color(255, 215, 96, (int) (70 + pulse * 55)));
                        gd.fillRoundRect(x + 4, y + 4, SQUARE_SIZE - 8, SQUARE_SIZE - 8, 14, 14);
                        gd.dispose();
                    }
                    if (duckPopT() >= 0f) {
                        // the duck's first appearance: a playful springy pop
                        drawDuckPop(g, x, y);
                    } else {
                        g.drawImage(duckImage, x, y, SQUARE_SIZE, SQUARE_SIZE, null);
                    }
                }
            }
        }

        // Draw coordinates
        if (showCoordinates) {
            drawCoordinates(g);
        }
        
        if ((pendingSpellTargetingId != null || pendingEndermanPiecePick || endermanPhaseActive)
                && !pendingSpellHighlightSquares.isEmpty()) {
            Graphics2D gSpell = (Graphics2D) g.create();
            gSpell.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            for (int[] sq : pendingSpellHighlightSquares) {
                int r = sq[0], c = sq[1];
                if (!inBounds(r, c)) continue;
                int displayRow = boardFlipped ? (7 - r) : r;
                int displayCol = boardFlipped ? (7 - c) : c;
                int x = displayCol * SQUARE_SIZE;
                int y = displayRow * SQUARE_SIZE;
                if (isTabSelectedSpellTargetSquare(r, c)) continue;
                if (!pendingEndermanPiecePick) {
                    gSpell.setColor(new Color(145, 145, 145, 230));
                    gSpell.setStroke(new BasicStroke(3f));
                    gSpell.drawRoundRect(x + 5, y + 5, SQUARE_SIZE - 10, SQUARE_SIZE - 10, 12, 12);
                }
            }
            gSpell.dispose();
        }

        Graphics2D g2d = (Graphics2D) g;
        g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.5f));
        g2d.setColor(Color.DARK_GRAY);
        
        // Show legal move dots for selected piece, or for pending Uriel placement.
        ArrayList<int[]> movesToShow = new ArrayList<>();
        if (pendingSpellTargetingId != null) {
            for (int[] sq : pendingSpellHighlightSquares) {
                if (sq == null || sq.length < 2) continue;
                int row = sq[0], col = sq[1];
                if (!inBounds(row, col)) continue;
                movesToShow.add(new int[]{-1, -1, row, col});
            }
            movesToShow.addAll(possibleMoves);
        } else if (pendingDuckPlacement || pendingUrielPlacement || SpellManager.ZOGLIN.equals(pendingSpellTargetingId)) {
            movesToShow = possibleMoves;
        } else if (!fogRulesActive && showLegalMovesEnabled && selectedPiece != null) {
            movesToShow = possibleMoves;
        }
        final boolean premoveSelectionShown = isPremoveSelection();
        
        for (int[] move : movesToShow) {
            int toRow = move[2];
            int toCol = move[3];
            int displayRow = boardFlipped ? (7 - toRow) : toRow;
            int displayCol = boardFlipped ? (7 - toCol) : toCol;
            boolean captureMove = premoveSelectionShown
                    ? inBounds(move[2], move[3]) && shown[move[2]][move[3]] != null
                    : isCaptureIndicatorMove(move);
            boolean showFireIcon = shouldShowFireCaptureIcon(captureMove);
	            boolean tabSelectedSpellTarget = isTabSelectedSpellTargetSquare(toRow, toCol);
	            
	            if (captureMove) {
	                g2d.setStroke(new BasicStroke(4));
	                g2d.drawRoundRect(displayCol * SQUARE_SIZE + 4, displayRow * SQUARE_SIZE + 4,
	                                  SQUARE_SIZE - 8, SQUARE_SIZE - 8, 10, 10);
                if (showFireIcon) {
                    int iconSize = 14;
                    int iconX = displayCol * SQUARE_SIZE + SQUARE_SIZE - iconSize - 5;
                    int iconY = displayRow * SQUARE_SIZE + 3;
                    drawFireIcon(g2d, iconX, iconY, iconSize);
                }
            } else if (!tabSelectedSpellTarget && !pendingUrielPlacement) {
                int dotSize = 20;
                Color dotPrev = g2d.getColor();
                // Premove dots: a soft whitish grey so they read as "queued", not live.
                if (premoveSelectionShown) g2d.setColor(new Color(214, 214, 214));
                // a true circle: smoothed edges and exact (not rounded-off) position, so it
                // stays round at any board size
                Object aaWas = g2d.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
                Object scWas = g2d.getRenderingHint(RenderingHints.KEY_STROKE_CONTROL);
                g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2d.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
                float dotR = dotSize / 2f;
                g2d.fill(new java.awt.geom.Ellipse2D.Float(displayCol * SQUARE_SIZE + SQUARE_SIZE / 2f - dotR,
                        displayRow * SQUARE_SIZE + SQUARE_SIZE / 2f - dotR, dotSize, dotSize));
                if (aaWas != null) g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, aaWas);
                if (scWas != null) g2d.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, scWas);
                g2d.setColor(dotPrev);
            }
        }

        if (pendingUrielPlacement) {
            drawUrielPlacementTargets(g2d, movesToShow);
            drawUrielGhostPiece(g2d);
        }

        ArrayList<int[]> tabMoves = new ArrayList<>(movesToShow);
        tabMoves.sort(this::compareMovesForTabOrder);
        if (tabFocusedLegalMoveIndex >= tabMoves.size()) {
            tabFocusedLegalMoveIndex = tabMoves.isEmpty() ? -1 : 0;
        }
        if (tabFocusedLegalMoveIndex >= 0 && tabFocusedLegalMoveIndex < tabMoves.size()) {
            int[] focused = tabMoves.get(tabFocusedLegalMoveIndex);
            int toRow = focused[2];
            int toCol = focused[3];
            int displayRow = boardFlipped ? (7 - toRow) : toRow;
            int displayCol = boardFlipped ? (7 - toCol) : toCol;
            boolean captureMove = isCaptureIndicatorMove(focused);
            boolean pawnTarget = inBounds(toRow, toCol) && (board[toRow][toCol] instanceof Pawn);
            if (!isTabSelectedSpellTargetSquare(toRow, toCol)) {
                Graphics2D gFocus = (Graphics2D) g.create();
                gFocus.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1.0f));
                gFocus.setColor(new Color(0, 0, 0, 230));
                gFocus.setStroke(new BasicStroke(3f));
                if (captureMove) {
                    if (!pawnTarget) {
                        gFocus.drawRoundRect(displayCol * SQUARE_SIZE + 8, displayRow * SQUARE_SIZE + 8,
                            SQUARE_SIZE - 16, SQUARE_SIZE - 16, 8, 8);
                    }
                } else {
                    int dotSize = 20;
                    int cx = displayCol * SQUARE_SIZE + SQUARE_SIZE / 2;
                    int cy = displayRow * SQUARE_SIZE + SQUARE_SIZE / 2;
                    int ring = dotSize + 10;
                    gFocus.drawOval(cx - ring / 2, cy - ring / 2, ring, ring);
                }
                gFocus.dispose();
            }
        }


        g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1.0f));
        // the move-classification badge sits on top of the legal-move dots and capture rings
        drawReviewBadge(g2d);
        // the rings are drawn on a layer above the board so they can spill past its edge
        if (!ensureRingOverlay()) drawThreeCheckAmbientRings(g2d);
        drawPieceExplosionLighting(g2d);
        drawAtomicExplosionFx(g2d);
        if (fireballOverlayPanel == null || !fireballOverlayPanel.isShowing()) {
            drawFireballImpactFx(g2d);
        }
        drawFreezeVisualFx(g2d, fogRulesActive, fogViewerIsWhite, visibilityMap);
        drawShieldVisualFx(g2d, fogRulesActive, fogViewerIsWhite, visibilityMap);
        drawUrielResurrectionFx(g2d);
        drawPieceExplosionFx(g2d);
        drawFogDarknessEnvelope(g2d, fogFrameTimeMs);
        drawFogRipple(g2d, fogFrameTimeMs);
        drawEndermanPhasePoof(g2d, fogFrameTimeMs);
        drawEndermanPickupFx(g2d, fogFrameTimeMs);
        drawEndermanOverlayFadeOut(g2d, fogFrameTimeMs);

        if (vibratePiece != null && vibrateRow >= 0 && vibrateCol >= 0 &&
            (!fogRulesActive || vibratePiece.isWhite() == fogViewerIsWhite || (visibilityMap != null && visibilityMap[vibrateRow][vibrateCol]))) {
            int displayRow = boardFlipped ? (7 - vibrateRow) : vibrateRow;
            int displayCol = boardFlipped ? (7 - vibrateCol) : vibrateCol;
            vibratePiece.draw(g, displayCol * SQUARE_SIZE + vibrateOffsetX, displayRow * SQUARE_SIZE + vibrateOffsetY);
        }

        // Draw animated piece with enhanced visual effects
        if (animPiece != null && (!fogRulesActive || animPiece.isWhite() == fogViewerIsWhite)) {
            drawPieceAt(g, animPiece, animXf, animYf);
        }
        
        drawEndBadges(g);

        // Draw animated rook during castling
        if (animRook != null && (!fogRulesActive || animRook.isWhite() == fogViewerIsWhite)) {
            drawPieceAt(g, animRook, animRookXf, animRookYf);
        }
        
        if (dragging && draggedPiece != null && (!fogRulesActive || draggedPiece.isWhite() == fogViewerIsWhite)) {
            int pieceX = dragX - SQUARE_SIZE / 2;
            int pieceY = dragY - SQUARE_SIZE / 2;
            draggedPiece.draw(g, pieceX, pieceY);
        }

        if (pendingDuckPlacement && duckDragging && duckImage != null) {
            Graphics2D gd = (Graphics2D) g.create();
            gd.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.92f));
            gd.drawImage(duckImage, duckDragX - SQUARE_SIZE / 2, duckDragY - SQUARE_SIZE / 2, SQUARE_SIZE, SQUARE_SIZE, null);
            gd.dispose();
        }
        // ===== DRAW ARROWS LAST (on top of everything) =====
Graphics2D g2 = (Graphics2D) g.create();
g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

if (analysisMode) {
    // analysis: right-click marks are rings around the square, in the arrows' colour
    g2.setStroke(new BasicStroke(Math.max(4f, SQUARE_SIZE * 0.075f)));
    for (MarkedSquare m : markedSquares) {
        int dr = boardFlipped ? 7 - m.row : m.row, dc = boardFlipped ? 7 - m.col : m.col;
        float inset = SQUARE_SIZE * 0.08f;
        g2.setColor(getArrowColor(m.green));
        g2.draw(new java.awt.geom.Ellipse2D.Float(dc * SQUARE_SIZE + inset, dr * SQUARE_SIZE + inset,
                SQUARE_SIZE - inset * 2, SQUARE_SIZE - inset * 2));
    }
}
// the best-move hint (under your own arrows), only on the live position
if (!viewingPast || analysisMode) {
    if (moveHintFade.prev != null) paintMoveHint(g2, moveHintFade.prev, moveHintFade.ease(moveHintFade.prevA));
    if (moveHintFade.cur != null && !animating) paintMoveHint(g2, moveHintFade.cur, moveHintFade.ease(moveHintFade.curA));
}
for (Arrow a : arrows) {
    drawArrow(g2, a.fromRow, a.fromCol, a.toRow, a.toCol, a.green);
}

g2.dispose();

        // Draw confetti particles (non-poop) on the board
        if (!particles.isEmpty()) {
            Graphics2D gc = (Graphics2D) g.create();
            gc.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            synchronized (particles) {
                for (Particle p : particles) {
                    if (p.isPoop) continue; // poop is drawn on the glass pane overlay
                    java.awt.geom.AffineTransform at = gc.getTransform();
                    gc.translate(p.x, p.y);
                    gc.rotate(p.angle);
                    gc.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, p.alpha));
                    gc.setColor(p.color);
                    if (p.isCircle) {
                        gc.fillOval(-p.size / 2, -p.size / 2, p.size, p.size);
                    } else {
                        gc.fillRect(-p.size / 2, -p.size / 4, p.size, p.size / 2);
                    }
                    gc.setTransform(at);
                }
            }
            gc.dispose();
        }

        drawUrielChooser((Graphics2D) g);
        drawSpellCastCardFx((Graphics2D) g);

        if (lockWash > 0.002f) {
            Graphics2D lockOverlay = (Graphics2D) g.create();
            lockOverlay.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.12f * lockWash));
            lockOverlay.setColor(Color.WHITE);
            lockOverlay.fillRect(0, 0, BOARD_SIZE, BOARD_SIZE);
            lockOverlay.dispose();
        }

        if (boardShakeX != 0 || boardShakeY != 0) {
            gRoot.translate(-boardShakeX, -boardShakeY);
        }
        gRoot.dispose();
    }

    void drawReviewBadge(Graphics2D g2) {
        Review.MoveClass cls = (lastMoveToRow < 0 || lastMoveToCol < 0) ? null : reviewBadgeClass;
        int row = cls == null ? -1 : lastMoveToRow, col = cls == null ? -1 : lastMoveToCol;
        long now = System.currentTimeMillis();
        if (cls != badgeCls || row != badgeRow || col != badgeCol) {
            badgeOldCls = badgeCls; badgeOldRow = badgeRow; badgeOldCol = badgeCol; badgeOldAt = now;
            badgeCls = cls; badgeRow = row; badgeCol = col; badgeAt = now;
            if (badgeFadeTimer == null) {
                badgeFadeTimer = new Timer(AnimationTiming.FRAME_DELAY_MS, e -> {
                    long t = System.currentTimeMillis();
                    repaint();
                    if (t - badgeAt > BADGE_IN_MS && t - badgeOldAt > BADGE_OUT_MS) {
                        ((Timer) e.getSource()).stop();
                    }
                });
            }
            badgeFadeTimer.restart();
        }
        paintReviewBadges(g2, now);
    }

    /** Draws the review badge (and the one fading out), as they are now; changes nothing. */
    void paintReviewBadges(Graphics2D g2, long now) {
        float out = 1f - Math.min(1f, (now - badgeOldAt) / (float) BADGE_OUT_MS);
        if (badgeOldCls != null && out > 0f) paintBadge(g2, badgeOldCls, badgeOldRow, badgeOldCol, out, 1f);
        if (badgeCls != null) {
            float in = Math.min(1f, (now - badgeAt) / (float) BADGE_IN_MS);
            float ease = 1f - (1f - in) * (1f - in) * (1f - in);
            paintBadge(g2, badgeCls, badgeRow, badgeCol, ease, 0.7f + 0.3f * ease);
        }
    }

    void paintBadge(Graphics2D g2, Review.MoveClass cls, int row, int col, float alpha, float scale) {
        BufferedImage img = reviewBadgeImages.get(cls);
        if (img == null || alpha <= 0f) return;
        int displayRow = boardFlipped ? (7 - row) : row;
        int displayCol = boardFlipped ? (7 - col) : col;
        float s = SQUARE_SIZE;
        float squareX = displayCol * s;
        float squareY = displayRow * s;
        int badgeSize = Math.max(18, Math.round(s * 0.40f * scale));
        // the same spot as the end-of-game badges: a touch in from the square's top-right
        // corner. On the top row / right file it reaches past the board, and the badge
        // layer above the board shows that part (see BadgeOverlay).
        int centerX = Math.round(squareX + s - s * 0.08f);
        int centerY = Math.round(squareY + s * 0.085f);
        Graphics2D b = (Graphics2D) g2.create();
        b.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        b.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, Math.min(1f, alpha))));
        b.drawImage(img, centerX - badgeSize / 2, centerY - badgeSize / 2, badgeSize, badgeSize, null);
        b.dispose();
    }

    void drawCoordinates(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(UiFonts.inter(Font.BOLD, 12));
        // each label in the colour of the other kind of square (light on dark, dark on light),
        // like on a real board, so it reads well on every square and every board theme

        // Draw file letters (a-h)
        for (int c = 0; c < 8; c++) {
            int displayCol = boardFlipped ? (7 - c) : c;
            char file = (char) ('a' + c);
            g.setColor(((7 + displayCol) % 2 == 0) ? darkSquare : lightSquare);
            // Bottom right of each square
            g.drawString(String.valueOf(file),
                displayCol * SQUARE_SIZE + SQUARE_SIZE - 12,
                7 * SQUARE_SIZE + SQUARE_SIZE - 4);
        }

        // Draw rank numbers (1-8)
        for (int r = 0; r < 8; r++) {
            int displayRow = boardFlipped ? (7 - r) : r;
            int rank = 8 - r;
            g.setColor((displayRow % 2 == 0) ? darkSquare : lightSquare);
            // Top left of each square
            g.drawString(String.valueOf(rank),
                4,
                displayRow * SQUARE_SIZE + 14);
        }
        g.dispose();
    }
    
    void drawRotatedKing(Graphics g, Piece king, int x, int y, double angleDegrees) {
        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        
        // Calculate rotation point (center of the piece)
        int centerX = x + SQUARE_SIZE / 2;
        int centerY = y + SQUARE_SIZE / 2;
        
        // Rotate around the center
        g2d.rotate(Math.toRadians(angleDegrees), centerX, centerY);
        
        // Draw the king at its position
        king.draw(g2d, x, y);
        
        g2d.dispose();
    }
    
    /**
     * One frame of a move's glide, drawn right now: just the piece's old and new spots and
     * the two squares of the move (not the whole board), then pushed to the screen -- the
     * way a browser only moves the piece's own layer.
     */
    void paintMoveFrame(float oldX, float oldY, float oldRX, float oldRY,
                                int fromRow, int fromCol, int toRow, int toCol, int rookFromX, int rookToX) {
        if (!isShowing()) { repaint(); return; }
        double sc = renderScale();
        int pad = 3;
        java.util.List<Rectangle> areas = new java.util.ArrayList<>();
        // the piece: where it was and where it is now
        Rectangle piece = new Rectangle(Math.round(Math.min(oldX, animXf)), Math.round(Math.min(oldY, animYf)),
                Math.round(Math.abs(animXf - oldX)) + SQUARE_SIZE, Math.round(Math.abs(animYf - oldY)) + SQUARE_SIZE);
        areas.add(piece);
        areas.add(new Rectangle(fromCol * SQUARE_SIZE, fromRow * SQUARE_SIZE, SQUARE_SIZE, SQUARE_SIZE));
        areas.add(new Rectangle(toCol * SQUARE_SIZE, toRow * SQUARE_SIZE, SQUARE_SIZE, SQUARE_SIZE));
        if (!Float.isNaN(oldRX)) {
            areas.add(new Rectangle(Math.round(Math.min(oldRX, animRookXf)), Math.round(oldRY),
                    Math.round(Math.abs(animRookXf - oldRX)) + SQUARE_SIZE, SQUARE_SIZE));
            if (rookFromX >= 0) areas.add(new Rectangle(rookFromX, Math.round(oldRY), SQUARE_SIZE, SQUARE_SIZE));
            if (rookToX >= 0) areas.add(new Rectangle(rookToX, Math.round(oldRY), SQUARE_SIZE, SQUARE_SIZE));
        }
        Rectangle all = new Rectangle(0, 0, getWidth(), getHeight());
        for (Rectangle a : areas) {
            Rectangle d = new Rectangle((int) Math.floor(a.x * sc) - pad, (int) Math.floor(a.y * sc) - pad,
                    (int) Math.ceil(a.width * sc) + pad * 2, (int) Math.ceil(a.height * sc) + pad * 2).intersection(all);
            if (!d.isEmpty()) paintImmediately(d);
        }
        Toolkit.getDefaultToolkit().sync();
    }

    /** Draws a piece at an exact (fractional) spot, smoothly. */
    void drawPieceAt(Graphics g, Piece p, float x, float y) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g2.translate(x, y);
        p.draw(g2, 0, 0);
        g2.dispose();
    }

    void drawBomberCaptureFx(Graphics2D source) {
        BomberCaptureFx fx = bomberCaptureFx;
        if (fx == null || fx.rook == null) return;

        long elapsed = System.currentTimeMillis() - fx.startMs;
        float chargeT = Math.max(0f, Math.min(1f, elapsed / (float) BOMBER_CHARGE_MS));
        float glowT = chargeT * chargeT * (3f - 2f * chargeT);
        float moveT = fx.rushing ? fx.rushProgress : 0f;

        int sourceRow = boardFlipped ? 7 - fx.fromRow : fx.fromRow;
        int sourceCol = boardFlipped ? 7 - fx.fromCol : fx.fromCol;
        int targetRow = boardFlipped ? 7 - fx.toRow : fx.toRow;
        int targetCol = boardFlipped ? 7 - fx.toCol : fx.toCol;
        float x = (sourceCol + (targetCol - sourceCol) * moveT) * SQUARE_SIZE;
        float y = (sourceRow + (targetRow - sourceRow) * moveT) * SQUARE_SIZE;

        Graphics2D g = (Graphics2D) source.create();
        g.setComposite(AlphaComposite.SrcOver);
        g.setColor(new Color(0, 0, 0, Math.round(168f * glowT)));
        g.fillRect(0, 0, SQUARE_SIZE * 8, SQUARE_SIZE * 8);

        BufferedImage rookImage = new BufferedImage(
                SQUARE_SIZE, SQUARE_SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D pieceGraphics = rookImage.createGraphics();
        fx.rook.draw(pieceGraphics, 0, 0);
        pieceGraphics.dispose();

        RescaleOp whiteTint = new RescaleOp(
                new float[]{0f, 0f, 0f, 1f},
                new float[]{255f, 255f, 255f, 0f},
                null);
        float scale = 1f + (BOMBER_ROOK_MAX_SCALE - 1f) * glowT;
        int drawSize = Math.max(1, Math.round(SQUARE_SIZE * scale));
        int drawX = Math.round(x + (SQUARE_SIZE - drawSize) / 2f);
        int drawY = Math.round(y + (SQUARE_SIZE - drawSize) / 2f);

        if (glowT > 0.02f) {
            int halo = Math.max(4, Math.round(SQUARE_SIZE * (0.10f + 0.12f * glowT)));
            g.setColor(new Color(255, 255, 255, Math.round(105f * glowT)));
            g.fillOval(drawX - halo, drawY - halo, drawSize + halo * 2, drawSize + halo * 2);
        }
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        Graphics2D whiteRook = (Graphics2D) g.create();
        whiteRook.translate(x + SQUARE_SIZE / 2f, y + SQUARE_SIZE / 2f);
        whiteRook.scale(scale, scale);
        whiteRook.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, glowT));
        whiteRook.drawImage(
                rookImage,
                whiteTint,
                -SQUARE_SIZE / 2,
                -SQUARE_SIZE / 2);
        whiteRook.dispose();
        if (glowT < 1f) {
            Graphics2D normalRook = (Graphics2D) g.create();
            normalRook.translate(x + SQUARE_SIZE / 2f, y + SQUARE_SIZE / 2f);
            normalRook.scale(scale, scale);
            normalRook.setComposite(AlphaComposite.getInstance(
                    AlphaComposite.SRC_OVER, 1f - glowT));
            normalRook.drawImage(
                    rookImage,
                    -SQUARE_SIZE / 2,
                    -SQUARE_SIZE / 2,
                    null);
            normalRook.dispose();
        }
        g.dispose();
    }

void drawArrow(Graphics2D g2, int fr, int fc, int tr, int tc, boolean green) {
    int fromX = squareCenterX(fr, fc);
    int fromY = squareCenterY(fr, fc);
    int toX   = squareCenterX(tr, tc);
    int toY   = squareCenterY(tr, tc);

    int dr = Math.abs(tr - fr);
    int dc = Math.abs(tc - fc);
    if (dr * dc == 2) {
        int bendRow = fr;
        int bendCol = fc;
        if (dr == 2) {
            bendRow = fr + Integer.signum(tr - fr) * 2;
        } else {
            bendCol = fc + Integer.signum(tc - fc) * 2;
        }
        int bendX = squareCenterX(bendRow, bendCol);
        int bendY = squareCenterY(bendRow, bendCol);
        drawKnightArrow(g2, fromX, fromY, bendX, bendY, toX, toY, green);
    } else {
        drawArrowLine(g2, fromX, fromY, toX, toY, green, Math.max(18, (int) (SQUARE_SIZE * 0.36)));
    }
}


void drawArrowLine(Graphics2D g2, int x1, int y1, int x2, int y2, boolean green, int tailInset) {
    int dx = x2 - x1;
    int dy = y2 - y1;
    double len = Math.hypot(dx, dy);
    if (len < 1.0) return;

    double ux = dx / len;
    double uy = dy / len;
    double px = -uy;
    double py = ux;

    int shaftThickness = Math.max(10, (int) (SQUARE_SIZE * 0.18));
    int headLength = Math.max(18, (int) (SQUARE_SIZE * 0.36));
    int headWidth = Math.max(20, (int) (SQUARE_SIZE * 0.40));

    int startX = (int) Math.round(x1 + ux * tailInset);
    int startY = (int) Math.round(y1 + uy * tailInset);

    int tipX = x2;
    int tipY = y2;
    int shaftEndX = (int) Math.round(tipX - ux * headLength);
    int shaftEndY = (int) Math.round(tipY - uy * headLength);

    Graphics2D g = (Graphics2D) g2.create();
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    g.setColor(getArrowColor(green));
    g.setStroke(new BasicStroke(shaftThickness, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
    g.drawLine(startX, startY, shaftEndX, shaftEndY);

    int leftX = (int) Math.round(shaftEndX + px * (headWidth * 0.5));
    int leftY = (int) Math.round(shaftEndY + py * (headWidth * 0.5));
    int rightX = (int) Math.round(shaftEndX - px * (headWidth * 0.5));
    int rightY = (int) Math.round(shaftEndY - py * (headWidth * 0.5));

    Polygon head = new Polygon();
    head.addPoint(tipX, tipY);
    head.addPoint(leftX, leftY);
    head.addPoint(rightX, rightY);
    g.fillPolygon(head);
    g.dispose();
}

void drawKnightArrow(Graphics2D g2, int fromX, int fromY, int bendX, int bendY, int toX, int toY, boolean green) {
    int d1x = bendX - fromX;
    int d1y = bendY - fromY;
    int d2x = toX - bendX;
    int d2y = toY - bendY;
    double len1 = Math.hypot(d1x, d1y);
    double len2 = Math.hypot(d2x, d2y);
    if (len1 < 1.0 || len2 < 1.0) return;

    double u1x = d1x / len1;
    double u1y = d1y / len1;
    double u2x = d2x / len2;
    double u2y = d2y / len2;
    double p2x = -u2y;
    double p2y = u2x;

    int tailInset = Math.max(18, (int) (SQUARE_SIZE * 0.36));
    int shaftThickness = Math.max(10, (int) (SQUARE_SIZE * 0.18));
    int headLength = Math.max(18, (int) (SQUARE_SIZE * 0.36));
    int headWidth = Math.max(20, (int) (SQUARE_SIZE * 0.40));

    int startX = (int) Math.round(fromX + u1x * tailInset);
    int startY = (int) Math.round(fromY + u1y * tailInset);
    int tipX = toX;
    int tipY = toY;
    int shaftEndX = (int) Math.round(tipX - u2x * headLength);
    int shaftEndY = (int) Math.round(tipY - u2y * headLength);

    Graphics2D g = (Graphics2D) g2.create();
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    g.setColor(getArrowColor(green));
    g.setStroke(new BasicStroke(shaftThickness, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));

    java.awt.geom.Path2D path = new java.awt.geom.Path2D.Double();
    path.moveTo(startX, startY);
    path.lineTo(bendX, bendY);
    path.lineTo(shaftEndX, shaftEndY);
    g.draw(path);

    int leftX = (int) Math.round(shaftEndX + p2x * (headWidth * 0.5));
    int leftY = (int) Math.round(shaftEndY + p2y * (headWidth * 0.5));
    int rightX = (int) Math.round(shaftEndX - p2x * (headWidth * 0.5));
    int rightY = (int) Math.round(shaftEndY - p2y * (headWidth * 0.5));

    Polygon head = new Polygon();
    head.addPoint(tipX, tipY);
    head.addPoint(leftX, leftY);
    head.addPoint(rightX, rightY);
    g.fillPolygon(head);
    g.dispose();
}

void paintMoveHint(Graphics2D g2, int[] m, float fade) {
    if (fade <= 0.001f) return;
    arrowColorOverride = new Color(HINT_ARROW_COLOR.getRed(), HINT_ARROW_COLOR.getGreen(),
            HINT_ARROW_COLOR.getBlue(), Math.round(HINT_ARROW_COLOR.getAlpha() * fade));
    try {
        drawArrow(g2, m[0], m[1], m[2], m[3], false);
    } finally {
        arrowColorOverride = null;
    }
}
}
