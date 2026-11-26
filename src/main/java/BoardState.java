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
 * Everything the game board keeps track of: its fields, the small types it uses, and its
 * static helpers. The board's code is split by concern into a chain of classes:
 * BoardState <- BoardRules <- BoardEffects <- BoardPainter <- BoardInput <- Board.
 */
abstract class BoardState extends JPanel implements MouseListener, MouseMotionListener {
    
    // ===== Chess.com style arrows (square -> square) =====
boolean drawingArrow = false;
int arrowFromRow = -1, arrowFromCol = -1;
int arrowToRow = -1, arrowToCol = -1;

// ===== Red square highlights =====
static class MarkedSquare {
    int row, col;
    boolean green;
    MarkedSquare(int r, int c) {
        row = r;
        col = c;
    }
}

ArrayList<MarkedSquare> markedSquares = new ArrayList<>();


	    static class Arrow {
	    int fromRow, fromCol;
	    int toRow, toCol;
        boolean green;

	    Arrow(int fr, int fc, int tr, int tc, boolean green) {
	        fromRow = fr;
	        fromCol = fc;
	        toRow = tr;
	        toCol = tc;
            this.green = green;
	    }
	}

ArrayList<Arrow> arrows = new ArrayList<>();

    static class AtomicExplosionFx {
        int centerRow, centerCol;
        long startMs;
        long durationMs;
        AtomicExplosionFx(int row, int col, long now, long durationMs) {
            this.centerRow = row;
            this.centerCol = col;
            this.startMs = now;
            this.durationMs = durationMs;
        }
    }

    static class FireballImpactFx {
        int row, col;
        long startMs;
        long durationMs;
        Piece victimPiece;
        float releaseT;
        boolean shadowTopToBottom;
        boolean cloudOnly;
        /** Atomic: just the blast (flash, shake, cloud) -- no bomber or falling nuke before it. */
        boolean noPlane;
        float cloudScale = 1f;
        /** How big the flash of the blast is (Atomic's is bigger). */
        float flashScale = 1f;
        FireballImpactFx(int row, int col, long now, long durationMs, Piece victimPiece, boolean shadowTopToBottom) {
            this.row = row;
            this.col = col;
            this.startMs = now;
            this.durationMs = durationMs;
            this.victimPiece = victimPiece;
            this.releaseT = FIREBALL_DROP_START_T;
            this.shadowTopToBottom = shadowTopToBottom;
        }
    }

    static class BomberCaptureFx {
        Piece rook;
        int fromRow, fromCol;
        int toRow, toCol;
        long startMs;
        boolean rushing;
        float rushProgress;
    }

    static class ShieldVisualFx {
        Piece piece;
        int anchorRow, anchorCol;
        long startMs;
        long durationMs;
        boolean fadeIn;
        ShieldVisualFx(Piece piece, int row, int col, long now, long durationMs, boolean fadeIn) {
            this.piece = piece;
            this.anchorRow = row;
            this.anchorCol = col;
            this.startMs = now;
            this.durationMs = durationMs;
            this.fadeIn = fadeIn;
        }
    }

    static class FreezeVisualFx {
        Piece piece;
        int anchorRow, anchorCol;
        long startMs;
        long durationMs;
        boolean fadeIn;
        FreezeVisualFx(Piece piece, int row, int col, long now, long durationMs, boolean fadeIn) {
            this.piece = piece;
            this.anchorRow = row;
            this.anchorCol = col;
            this.startMs = now;
            this.durationMs = durationMs;
            this.fadeIn = fadeIn;
        }
    }

    static class FreezeBurstFx {
        Piece piece;
        int row, col;
        long startMs;

        FreezeBurstFx(Piece piece, int row, int col, long startMs) {
            this.piece = piece;
            this.row = row;
            this.col = col;
            this.startMs = startMs;
        }
    }

    static class SpellCastCardFx {
        String spellId;
        String spellName;
        int targetRow, targetCol;
        long startMs;
        BufferedImage art;

        SpellCastCardFx(String spellId, String spellName, int row, int col, long now, BufferedImage art) {
            this.spellId = spellId;
            this.spellName = spellName;
            this.targetRow = row;
            this.targetCol = col;
            this.startMs = now;
            this.art = art;
        }
    }

    static class PieceExplosionShard {
        int sx, sy, sw, sh;
        double vx, vy;
        double spin;
        double angleOffset;
        int[] px;
        int[] py;
        int pcount;
    }

    static class PieceExplosionFx {
        Piece piece;
        int row, col;
        long startMs;
        long shatterStartMs;
        long preDurationMs;
        long shatterDurationMs;
        boolean shatterStarted;
        BufferedImage pieceSprite;
        BufferedImage shatterSprite;
        long shakeSeed;
        String shatterSoundFile;
        ArrayList<PieceExplosionShard> shards = new ArrayList<>();
    }

    static class UrielResurrectionFx {
        Piece piece;
        int row, col;
        long startMs;
        long durationMs;
        UrielResurrectionFx(Piece piece, int row, int col, long now, long durationMs) {
            this.piece = piece;
            this.row = row;
            this.col = col;
            this.startMs = now;
            this.durationMs = durationMs;
        }
    }

    static class PendingFireballVictim {
        Piece piece;
        int row, col;
        PendingFireballVictim(Piece piece, int row, int col) {
            this.piece = piece;
            this.row = row;
            this.col = col;
        }
    }

    final ArrayList<AtomicExplosionFx> atomicExplosionFx = new ArrayList<>();
    final ArrayList<FireballImpactFx> fireballImpactFx = new ArrayList<>();
    final ArrayList<ShieldVisualFx> shieldVisualFx = new ArrayList<>();
    final ArrayList<FreezeVisualFx> freezeVisualFx = new ArrayList<>();
    final ArrayList<FreezeBurstFx> freezeBurstFx = new ArrayList<>();
    final ArrayList<PieceExplosionFx> pieceExplosionFx = new ArrayList<>();
    final ArrayList<UrielResurrectionFx> urielResurrectionFx = new ArrayList<>();
    final ArrayList<BufferedImage> explosionOverlayFrames = new ArrayList<>();
    boolean explosionOverlayFramesLoaded = false;
    double explosionOverlayMaxAspectRatio = 1.0;
    Timer atomicExplosionTimer;
    volatile SoundManager.SoundHandle spellChessCrashSoundHandle;
    final ArrayList<Timer> scheduledSpellSoundTimers = new ArrayList<>();
    static final int FREEZE_STREAM_BEATS = 5;
    static final long FREEZE_STREAM_MS = 1450L;
    static final long FREEZE_STREAM_PARTICLE_INTERVAL_MS = 52L;
    static final long FREEZE_STREAM_TRAVEL_MS = 420L;
    static final long FREEZE_CRYSTAL_GROW_MS = 620L;
    static final long FREEZE_BURST_MS =
            FREEZE_STREAM_MS + FREEZE_STREAM_TRAVEL_MS + FREEZE_CRYSTAL_GROW_MS;
    
    // Cache for fireball impact overlay to avoid per-frame allocations
    BufferedImage cachedImpactOverlay = null;
    BufferedImage cachedImpactBlurOverlay = null;
    int cachedOverlayWidth = -1, cachedOverlayHeight = -1;
    ConvolveOp cachedImpactBlurOp = null;
    
    // Cache for blurred explosion overlay frames
    final HashMap<Integer, BufferedImage> blurredExplosionFrameCache = new HashMap<>();
    static final float EXPLOSION_OVERLAY_BLUR_RADIUS = 5.0f;
    
    Timer threeCheckRingTimer;
    Timer globalFxRepaintTimer;
    long lastCheckEvalMs = 0L;
    boolean cachedWhiteInCheck = false;
    boolean cachedBlackInCheck = false;
    final Color[][] renderedSquareColors = new Color[8][8];
    final Color[][] squareColorStarts = new Color[8][8];
    final Color[][] squareColorTargets = new Color[8][8];
    final long[][] squareColorStartedAt = new long[8][8];
    Timer squareColorTransitionTimer;
    static final int SQUARE_COLOR_TRANSITION_MS = 140;
    int glowingSelectedRow = -1;
    int glowingSelectedCol = -1;
    long selectedGlowStartedAt = 0L;
    static final Color CHECK_SQUARE_COLOR = new Color(224, 58, 64);
    static final long CHECK_EVAL_THROTTLE_MS = 120L;
    Rectangle lastExplosionDirtyBounds = null;
    static final int FX_TIMER_DELAY_MS = AnimationTiming.FRAME_DELAY_MS;
    static final int GLOBAL_FX_REPAINT_DELAY_MS = AnimationTiming.FRAME_DELAY_MS;
    static final int THREE_CHECK_RING_TIMER_DELAY_MS = AnimationTiming.FRAME_DELAY_MS;
    static final long EXPLOSION_FRAME_MS = AnimationTiming.FRAME_DELAY_MS;
    static final int MAX_EXPLOSION_OVERLAY_FRAMES = 45;
    static final int MAX_EXPLOSION_FRAME_EDGE = 480;
    static final long EXPLOSION_FADE_TAIL_MS = 500L;
    static final int ATOMIC_FX_TILE_SPAN = 3;
    static final float FIREBALL_GLOBAL_SPEED_SCALE = 0.80f; // 0.8x overall nuke speed
    static final float FIREBALL_BASE_TRAVEL_SPEED_SCALE = 0.75f; // original pace baseline
    static final long FIREBALL_OVERLAY_DURATION_MS = 3200L;
    static final float FIREBALL_TRAVEL_SPEED_SCALE = FIREBALL_BASE_TRAVEL_SPEED_SCALE * FIREBALL_GLOBAL_SPEED_SCALE; // scales travel with global speed
    static final float FIREBALL_OVERLAY_SCALE = 0.577f; // ~1/3 area
    static final float FIREBALL_DROP_START_T = 0.35f;
    static final float FIREBALL_IMPACT_T = 0.62f;
    static final int FIREBALL_START_DELAY_MS = Math.max(1, Math.round(1000f / FIREBALL_GLOBAL_SPEED_SCALE));
    static final long FIREBALL_IMPACT_FLASH_FADE_IN_MS = 100L;
    static final long FIREBALL_IMPACT_FLASH_HOLD_MS = 0L;
    static final long FIREBALL_IMPACT_FLASH_OUT_MS = 400L;
    static final long FIREBALL_IMPACT_FLASH_DURATION_MS =
        FIREBALL_IMPACT_FLASH_FADE_IN_MS + FIREBALL_IMPACT_FLASH_HOLD_MS + FIREBALL_IMPACT_FLASH_OUT_MS;
    static final long FIREBALL_LOCAL_FLASH_DURATION_MS = 180L;
    static final long FIREBALL_LINE_FADE_START_MS = 1200L; // after flash core ends
    static final long FIREBALL_LINE_FADE_DURATION_MS = 550L; // faster CRT-style close
    static final long FIREBALL_FLASH_SHAKE_BRIEF_MS = 280L;
    static final float FIREBALL_FLASH_LINE_MAX_THICKNESS_SQ = 0.115f;
    static final float FIREBALL_FLASH_LINE_MIN_THICKNESS_PX = 0.22f;
    static final float FIREBALL_FLASH_START_SCALE = 0.60f;
    static final float FIREBALL_FLASH_START_ALPHA = 0.70f;
    static final float FIREBALL_CORNER_VIGNETTE_MAX_ALPHA = 0.62f;
    static final long FIREBALL_VIGNETTE_FADE_IN_MS = 500L;
    
    static final long FIREBALL_VIGNETTE_FADE_OUT_MS = 1500L;
    static final float[] FIREBALL_YELLOW_TINT_SCALES = new float[] {1.00f, 0.88f, 0.26f, 1.0f};
    static final float[] FIREBALL_YELLOW_TINT_OFFSETS = new float[] {10f, 8f, 0f, 0f};
    static final float[] FIREBALL_RED_TINT_SCALES = new float[] {1.00f, 0.30f, 0.22f, 1.0f};
    static final float[] FIREBALL_RED_TINT_OFFSETS = new float[] {4f, 0f, 0f, 0f};
    static final float[] FIREBALL_YELLOW_LAYER_SCALES = new float[] {1.18f, 1.30f, 1.46f};
    static final float[] FIREBALL_YELLOW_LAYER_ALPHAS = new float[] {0.34f, 0.24f, 0.15f};
    static final float[] FIREBALL_RED_LAYER_SCALES = new float[] {1.58f, 1.76f, 1.94f};
    static final float[] FIREBALL_RED_LAYER_ALPHAS = new float[] {0.20f, 0.13f, 0.08f};
    static final RescaleOp FIREBALL_YELLOW_TINT = new RescaleOp(
        FIREBALL_YELLOW_TINT_SCALES, FIREBALL_YELLOW_TINT_OFFSETS, null
    );
    static final RescaleOp FIREBALL_RED_TINT = new RescaleOp(
        FIREBALL_RED_TINT_SCALES, FIREBALL_RED_TINT_OFFSETS, null
    );
    static final RescaleOp FIREBALL_SMOKE_WHITE_TINT = new RescaleOp(
        new float[] {0.0f, 0.0f, 0.0f, 1.0f},
        new float[] {255f, 255f, 255f, 0f},
        null
    );
    static final RescaleOp FIREBALL_SMOKE_YELLOW_SILHOUETTE_TINT = new RescaleOp(
        new float[] {0.0f, 0.0f, 0.0f, 1.0f},
        new float[] {255f, 214f, 46f, 0f},
        null
    );
    static final RescaleOp FIREBALL_SMOKE_WARM_TINT = new RescaleOp(
        new float[] {1.06f, 0.92f, 0.78f, 1.0f},
        new float[] {14f, 6f, 0f, 0f},
        null
    );
    static final RescaleOp FIREBALL_SMOKE_GRAY_TINT = new RescaleOp(
        new float[] {0.62f, 0.62f, 0.62f, 1.0f},
        new float[] {6f, 6f, 6f, 0f},
        null
    );

    static final int SMOKE_TINT_CACHE_STEPS = 48;
    static final Map<String, RescaleOp> SMOKE_TINT_CACHE = new HashMap<>();

    static RescaleOp interpolateTint(String cachePrefix, RescaleOp a, RescaleOp b, float t) {
        int step = Math.max(0, Math.min(SMOKE_TINT_CACHE_STEPS, Math.round(t * SMOKE_TINT_CACHE_STEPS)));
        String key = cachePrefix + ":" + step;
        RescaleOp cached = SMOKE_TINT_CACHE.get(key);
        if (cached != null) return cached;

        RescaleOp created = createInterpolatedTint(a, b, step / (float) SMOKE_TINT_CACHE_STEPS);
        SMOKE_TINT_CACHE.put(key, created);
        return created;
    }

    static void warmSmokeTintCache() {
        for (int step = 0; step <= SMOKE_TINT_CACHE_STEPS; step++) {
            float t = step / (float) SMOKE_TINT_CACHE_STEPS;
            interpolateTint("small-white-warm", FIREBALL_SMOKE_WHITE_TINT, FIREBALL_SMOKE_WARM_TINT, t);
            interpolateTint("small-warm-gray", FIREBALL_SMOKE_WARM_TINT, FIREBALL_SMOKE_GRAY_TINT, t);
            interpolateTint("main-white-warm", FIREBALL_SMOKE_WHITE_TINT, FIREBALL_SMOKE_WARM_TINT, t);
            interpolateTint("main-warm-gray", FIREBALL_SMOKE_WARM_TINT, FIREBALL_SMOKE_GRAY_TINT, t);
        }
    }

    static RescaleOp createInterpolatedTint(RescaleOp a, RescaleOp b, float t) {
        float[] scalesA = a.getScaleFactors(new float[4]);
        float[] offsetsA = a.getOffsets(new float[4]);
        float[] scalesB = b.getScaleFactors(new float[4]);
        float[] offsetsB = b.getOffsets(new float[4]);
        float[] scales = new float[4];
        float[] offsets = new float[4];
        for (int i = 0; i < 4; i++) {
            scales[i] = scalesA[i] + t * (scalesB[i] - scalesA[i]);
            offsets[i] = offsetsA[i] + t * (offsetsB[i] - offsetsA[i]);
        }
        return new RescaleOp(scales, offsets, null);
    }
    static final float FIREBALL_SHAKE_MAX_SQUARE_FACTOR = 0.08f;
    static final float FIREBALL_NUKE_TRAVEL_BOOST = 2.24f; // 2x faster than previous tweak.
    static final float FIREBALL_BOMBER_SPEED_MULT = 1.65f; // Tiny extra speed bump for bomber silhouette.
    static final float FIREBALL_FLASH_WHITE_CORE_SCALE = 1.02f; // Tiny reduction to white core size.
    static final boolean FIREBALL_USE_FULL_SCREEN_IMPACT_BLUR = false; // Full-screen blur is expensive and can cause visible frame stepping.
    static final long FIREBALL_SMOKE_DURATION_MS = 3200L;
    static final long FIREBALL_SMALL_SMOKE_DURATION_MS = 10600L; // +0.6s linger for bottom black cloud
    static final long FIREBALL_SMOKE_DELAY_MS = 100L;
    static final long FIREBALL_SMALL_SMOKE_DELAY_MS = 90L;
    static final float FIREBALL_SMOKE_FADE_IN_WHITE_END_T = 0.15625f; // 500ms / 3200ms
    static final float FIREBALL_SMOKE_HOLD_WHITE_END_T = 0.3125f; // 1000ms / 3200ms
    static final float FIREBALL_SMOKE_TO_WARM_END_T = 0.71875f; // 2300ms / 3200ms
    static final float FIREBALL_SMOKE_TO_GRAY_END_T = 1.03125f; // 3300ms / 3200ms
    static final float FIREBALL_SMOKE_FADE_START_T = 0.875f; // 2800ms / 3200ms
    static final float FIREBALL_SMALL_SMOKE_FADE_IN_WHITE_END_T = 0.05f; // 500ms / 10000ms
    static final float FIREBALL_SMALL_SMOKE_HOLD_WHITE_END_T = 0.10f; // 1000ms / 10000ms
    static final float FIREBALL_SMALL_SMOKE_TO_WARM_END_T = 0.23f; // 2300ms / 10000ms
    static final float FIREBALL_SMALL_SMOKE_TO_GRAY_END_T = 0.33f; // 3300ms / 10000ms
    static final float FIREBALL_SMALL_SMOKE_FADE_START_T = 0.22f; // start fading earlier so black cloud tails off sooner
    static final float FIREBALL_CLOUD_SPRITE_SCALE_MULT = 1.30f; // 130% cloud sprite size
    static final float FIREBALL_CLOUD_MOTION_RATE_MULT = 1.30f; // keep motion proportional to larger sprites
    static final float FIREBALL_YELLOW_CLOUD_SCALE_MULT = 0.80f; // 80% of current yellow cloud size
    static final float FIREBALL_BOTTOM_CLOUD_SCALE_MULT = 2.25f; // 150% of current bottom cloud size (1.50x previous 1.50x)
    static final float FIREBALL_SMOKE_RISE_SQ = 0.72f;
    static final float FIREBALL_SMOKE_BASE_SCALE_SQ = 0.28f;
    static final int MAX_NUKE_SERIES_FRAMES = 120;
    static final long SHIELD_FADE_MS = 200L;
    static final float SHIELD_BASE_ALPHA = 1.0f;
    static final long FREEZE_FADE_MS = 200L;
    static final float FREEZE_BASE_ALPHA = 1f;
    static final long PIECE_PRE_EXPLOSION_MS = 2300L;
    static final long PIECE_SHATTER_MS = 900L;
    static final long PIECE_POST_DARK_HOLD_MS = 1000L;
    static final long PIECE_POST_DARK_FADE_MS = 2200L;
    static final long URIEL_RESURRECTION_MS = 1250L;
    static final String URIEL_RESURRECTION_SOUND = "heaven.wav";
    static final int THREE_CHECK_RESULT_EXTRA_DELAY_MS = 260;
    static final String DEFAULT_PIECE_EXPLOSION_SOUND = "explosion.wav";
    static final String SPELL_CHESS_PLANE_SOUND = "plane.mp3";
    static final String SPELL_CHESS_CRASH_SOUND = "crash1_iQ0TDVZ9.mp3";
    static final String SPELL_CHESS_NUKE_SOUND = "nuked.mp3";
    static final int SPELL_CHESS_PLANE_SOUND_DELAY_MS = 1000;
    static final int SPELL_CHESS_CRASH_SOUND_DELAY_MS = 2000;
    static final int SPELL_CHESS_SOUND_FADE_IN_MS = 550;
    static final float SPELL_CHESS_CRASH_SOUND_VOLUME = 0.20f;
    static final int SPELL_CHESS_CRASH_STOP_AFTER_NUKE_MS = 100;
    static final int SPELL_CHESS_NUKE_VISUAL_DELAY_MS = 500;
    static final float SPELL_CHESS_NUKE_APPROACH_START_BELOW_BOARD_SQ = 3.4f;
    boolean fireballPlaneSoundPrestarted = false;
    static final float THREE_CHECK_RING_MAX_RADIUS_SQ = 1.5f;
    int spellSimulationDepth = 0;

    // Settings toggles
    boolean showCoordinates = true;
    boolean animationsEnabled = true;
    int moveAnimationSteps = 9;
    int moveAnimationDelayMs = 8;
    boolean autoQueenEnabled = false;
    boolean premovingEnabled = false;
    boolean autoFlipEnabled = false;
    boolean fogOfWarEnabled = false;
    BufferedImage fogCloudTexture;
    BufferedImage shieldOverlayIcon;
    BufferedImage freezeSnowflakeIcon;
    final ArrayList<BufferedImage> fireballMissileFrames = new ArrayList<>();
    boolean fireballMissileFramesLoaded = false;
    BufferedImage fireballMissileSprite;
    BufferedImage fireballImpactFlashSprite;
    BufferedImage fireballImpactFlashSoftSprite;
    BufferedImage fireballSmokeSprite;
    BufferedImage fireballSmallSmokeSprite;
    BufferedImage bomberShadowSilhouetteSprite;
    Timer fogAnimationTimer;
    double fogPhaseX = 0.0;
    double fogPhaseY = 0.0;
    long fogLastFrameNanos = 0L;
    float fogVisualAlpha = 0.0f;
    float fogTargetAlpha = 0.0f;
    static final float FOG_FADE_STEP = 0.08f;
    static final int FOG_RIPPLE_CHARGE_MS = 2000;
    static final int FOG_RIPPLE_DURATION_MS = 850;
    boolean fogRippleActive = false;
    long fogRippleStartedAtMs = 0L;
    boolean fogRippleViewerIsWhite = true;
    
    /**
     * One queued premove. {@code piece} is the piece expected on the from-square when
     * it is played; {@code promo}/{@code promoPiece} are chosen when the premove is
     * made (so no picker ever pops up in the middle of the opponent's move).
     */
    static final class Premove {
        final int fr, fc, tr, tc;
        final Piece piece;
        final String promo;
        final Piece promoPiece;
        Premove(int fr, int fc, int tr, int tc, Piece piece, String promo, Piece promoPiece) {
            this.fr = fr; this.fc = fc; this.tr = tr; this.tc = tc;
            this.piece = piece; this.promo = promo; this.promoPiece = promoPiece;
        }
    }
    final ArrayList<Premove> premoveQueue = new ArrayList<>();
    static final int MAX_PREMOVES = 16;
    /** While a premove is being played: the promotion it asked for (handlePromotion reads it). */
    String premovePromotionSymbol;
    /** Counts every committed move, so a premove can tell whether it actually went through. */
    int committedMoveCount;
    /** Set once the game has ended; premoves stay off until a new game/position. */
    boolean premovesBlockedGameEnded;
    int premoveRetryCount;
    Piece[][] board = new Piece[8][8];
    Piece selectedPiece;
    int selectedRow, selectedCol;
    boolean whiteTurn = true;
    ChessGame gameController;
    
    // When false, user cannot interact with the board (useful before "Start Game")
    boolean inputEnabled = true;
    boolean showInputDisabledOverlay = true;
    /** How much of the light "board is locked" wash shows (0..1); eased, never snapped. */
    float lockWash = 0f;
    float lockWashFrom, lockWashTarget = -1f;
    long lockWashStart;
    Timer lockWashTimer;
    static final int LOCK_WASH_MS = 520;
    int lockWashMs = LOCK_WASH_MS;       // the next fade's length (some fades sync with other animations)
    int lockWashDur = LOCK_WASH_MS;

    final int SQUARE_SIZE = 70;
    final int BOARD_SIZE = SQUARE_SIZE * 8;

    // Animation
    Piece animPiece;
    int animX, animY;
    /** The gliding piece's exact spot (fractions of a pixel kept, for a smooth glide). */
    float animXf, animYf, animRookXf, animRookYf;
    boolean animating = false;
    double animProgress = 0.0; // Track animation progress (0.0 to 1.0)
    // Viewing past position (not at latest)
    boolean viewingPast = false;
    
    // Drag and drop
    boolean dragging = false;
    int dragX, dragY;
    Piece draggedPiece;

    // Click-vs-drag discrimination
    boolean wasDragged = false;
    int pressX, pressY;
    // True only when a press started on the already-selected square.
    // Used for click-to-deselect without breaking single-click selection.
    boolean clickedSelectedOnPress = false;
    static final int DRAG_THRESHOLD = 5;

    
    // Castling rook animation
    Piece animRook;
    int animRookX, animRookY;
    
    // Animation source/destination for visual effects
    int animFromRow = -1, animFromCol = -1;
    int animToRow = -1, animToCol = -1;
    
    // Illegal move vibration
    Piece vibratePiece;
    int vibrateRow = -1, vibrateCol = -1;
    int vibrateOffsetX = 0, vibrateOffsetY = 0;
    int vibrateCount = 0;
    
    // King check blinking
    int blinkKingRow = -1, blinkKingCol = -1;
    boolean blinkVisible = false;
    int blinkCount = 0;
    int checkFlashKingRow = -1, checkFlashKingCol = -1;
    int checkFlashStep = -1;
    Color checkFlashPrimaryColor = null;
    Color checkFlashFinalColor = null;
    Timer checkFlashTimer = null;
    
    // Checkmated king rotation
    int rotatingKingRow = -1, rotatingKingCol = -1;
    double kingRotationAngle = 0.0;
    boolean kingRotating = false;

    // Confetti / poop particle system
    static class Particle {
        double x, y, vx, vy, gravity;
        float alpha;
        Color color;
        int size;
        double angle, spin;
        boolean isCircle;
        boolean isPoop;
        Particle(double x, double y, double vx, double vy,
                 Color color, int size, double spin, boolean isCircle, boolean isPoop) {
            this.x = x; this.y = y; this.vx = vx; this.vy = vy;
            this.color = color; this.size = size;
            this.angle = 0; this.spin = spin;
            this.alpha = 1.0f;
            this.gravity = 0.18 + Math.random() * 0.12;
            this.isCircle = isCircle;
            this.isPoop = isPoop;
        }
    }
    final java.util.List<Particle> particles =
            java.util.Collections.synchronizedList(new ArrayList<>());
    Timer confettiTimer = null;
    Timer rebursterTimer = null;
    Timer poopSpawnTimer  = null;
    static final Color[] CONFETTI_COLORS = {
        new Color(255, 80,  80),  new Color(255, 200, 50),
        new Color(80,  200, 80),  new Color(80,  160, 255),
        new Color(220, 80,  220), new Color(255, 140, 0),
        new Color(0,   220, 220)
    };

    // Legal move indicators
    ArrayList<int[]> possibleMoves = new ArrayList<>();
    int tabFocusedLegalMoveIndex = -1;
    int tabFocusedPieceRow = -1;
    int tabFocusedPieceCol = -1;
    boolean tabPieceSelectionConfirmed = false;
    
    // Board flip
    boolean boardFlipped = false;
    // Online play flags
    boolean onlineMode = false;
    boolean localIsWhite = true;
    // Bot game flag
    boolean isBotGame = false;
    boolean playerIsWhite = true; // In bot games, player is always white
    // Analysis mode
    boolean analysisMode = false;
    AnalysisGame analysisGame = null;
    final Map<Review.MoveClass, BufferedImage> reviewBadgeImages = new java.util.EnumMap<>(Review.MoveClass.class);
    Review.MoveClass reviewBadgeClass = null;
    
    // Show legal moves toggle
    boolean showLegalMovesEnabled = true;
    VariantMode variantMode = VariantMode.NORMAL;
    int duckRow = -1;
    int duckCol = -1;
    boolean pendingDuckPlacement = false;
    boolean pendingDuckPlacementSideWhite = false;
    BufferedImage duckImage;
    boolean duckSelected = false;
    boolean duckDragging = false;
    int duckDragX = -1;
    int duckDragY = -1;
    boolean duckPressedOnDuck = false;
    boolean duckMoveAnimating = false;
    int duckAnimFromRow = -1;
    int duckAnimFromCol = -1;
    int duckAnimToRow = -1;
    int duckAnimToCol = -1;
    long duckAnimStartMs = 0L;
    static final long DUCK_MOVE_ANIM_MS = 180L;
    long duckAnimMs = DUCK_MOVE_ANIM_MS;
    int whiteChecksDelivered = 0;
    int blackChecksDelivered = 0;
    long whiteKingRingPhaseStartMs = 0L;
    long blackKingRingPhaseStartMs = 0L;
    int whiteKingRingStage = -1;
    int blackKingRingStage = -1;
    final PlayerState whiteState = new PlayerState();
    final PlayerState blackState = new PlayerState();
    final SpellManager spellManager = new SpellManager();
    boolean deferSpellVisualEffects = false;
    final ArrayList<Runnable> deferredSpellVisualEffects = new ArrayList<>();
    final java.util.Set<Piece> pendingFreezeVisualPieces =
            java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    final ArrayList<PendingFireballVictim> pendingFireballVictims = new ArrayList<>();
    final java.util.Set<Piece> pendingUrielVisualPieces =
            java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    boolean spellShieldBreaksOnMove = true;
    boolean refundLastSpellElixir = false;
    boolean preserveLastSpellCard = false;
    public static final String SPELL_TARGETING_PENDING = "__SPELL_TARGETING_PENDING__";
    public static final String SPELL_PHASE_BOMBER_PRIME = "BOMBER_PRIME";
    public static final String SPELL_PHASE_ENDERMAN = "ENDERMAN_PHASE";
    String pendingSpellTargetingId = null;
    boolean pendingSpellTargetingSideWhite = false;
    final ArrayList<SpellTarget> pendingSpellLegalTargets = new ArrayList<>();
    final ArrayList<int[]> pendingSpellHighlightSquares = new ArrayList<>();
    SpellCastCardFx spellCastCardFx;
    Timer spellCastCardTimer;
    final Map<String, BufferedImage> spellCastCardArtCache = new HashMap<>();
    static final long SPELL_CAST_CARD_FLIP_MS = 520L;
    static final long SPELL_CAST_CARD_PULSE_MS = 430L;
    static final long SPELL_CAST_CARD_IMPACT_MS = 270L;
    static final long SPELL_CAST_CARD_TOTAL_MS =
            SPELL_CAST_CARD_FLIP_MS + SPELL_CAST_CARD_PULSE_MS + SPELL_CAST_CARD_IMPACT_MS;
    int tabSelectedSpellTargetRow = -1;
    int tabSelectedSpellTargetCol = -1;
    boolean pendingUrielPlacement = false;
    boolean pendingUrielSideWhite = false;
    String pendingUrielPieceType = null;
    int urielHoverRow = -1;
    int urielHoverCol = -1;
    boolean urielChooserActive = false;
    boolean urielChooserSideWhite = false;
    final ArrayList<String> urielChooserLabels = new ArrayList<>();
    final ArrayList<String> urielChooserTypes = new ArrayList<>();
    final ArrayList<Integer> urielChooserCounts = new ArrayList<>();
    int urielChooserHoverIndex = -1;
    int urielChooserSelectedIndex = -1;
    long urielChooserOpenedAtMs = 0L;
    long urielChooserSelectedAtMs = 0L;
    Timer urielChooserTimer;
    static final long URIEL_CHOOSER_TRANSITION_MS = 600L;
    static final long URIEL_CHOOSER_HANDOFF_DELAY_MS = 16L;
    boolean pendingBomberRookPick = false;
    boolean pendingBomberSideWhite = false;
    int bomberPrimedRookRow = -1;
    int bomberPrimedRookCol = -1;
    boolean bomberPrimedSideWhite = false;
    boolean bomberConsumePending = false;
    boolean bomberConsumeSideWhite = false;
    static final int BOMBER_COST = 8;
    static final long BOMBER_CHARGE_MS = 4000L;
    static final long BOMBER_RUSH_MS = 170L;
    static final float BOMBER_ROOK_MAX_SCALE = 1.16f;
    BomberCaptureFx bomberCaptureFx;
    Timer bomberCaptureTimer;
    boolean completingBomberCapture = false;
    boolean pendingEndermanPiecePick = false;
    boolean pendingEndermanSideWhite = false;
    boolean endermanPhaseActive = false;
    boolean endermanPhaseSideWhite = false;
    int endermanPhaseRow = -1;
    int endermanPhaseCol = -1;
    boolean endermanConsumePending = false;
    boolean endermanConsumeSideWhite = false;
    int endermanCardTargetRow = -1;
    int endermanCardTargetCol = -1;
    int pendingEndermanTeleportFromRow = -1;
    int pendingEndermanTeleportFromCol = -1;
    int pendingEndermanTeleportToRow = -1;
    int pendingEndermanTeleportToCol = -1;
    boolean completingEndermanTeleport = false;
    static final int ENDERMAN_PICKUP_FX_MS = 1200;
    static final int ENDERMAN_POP_OUT_MS = 145;
    static final int ENDERMAN_POP_IN_MS = 290;
    static final int ENDERMAN_SOUND_EARLY_MS = 300;
    long endermanPickupFxStartedAtMs = -1L;
    int endermanPickupFxRow = -1;
    int endermanPickupFxCol = -1;
    int endermanPickupFxDestRow = -1;
    int endermanPickupFxDestCol = -1;
    Timer endermanPickupFxTimer;
    Piece endermanTeleportFxPiece;
    boolean endermanTeleportFxMoved;
    boolean endermanTeleportSoundPlayed;
    final ArrayList<int[]> endermanChangedSources = new ArrayList<>();
    static final int ENDERMAN_PHASE_POOF_MS = 2700;
    static final int ENDERMAN_PHASE_UNPOOF_MS = 520;
    long endermanPhasePoofStartedAtMs = -1L;
    Piece endermanPhasePoofPiece;
    int endermanPhasePoofRow = -1;
    int endermanPhasePoofCol = -1;
    boolean endermanPhasePoofReversing = false;
    static final int ENDERMAN_OVERLAY_FADE_MS = 180;
    long endermanOverlayFadeStartedAtMs = -1L;
    Piece endermanOverlayFadePiece;
    int endermanOverlayFadeRow = -1;
    int endermanOverlayFadeCol = -1;
    static final int ENDERMAN_COST = 5;

    ArrayList<String> moveHistoryFEN = new ArrayList<>();
    ArrayList<Piece[][]> boardStates = new ArrayList<>();
    /**
     * The move that led to each saved position ({from row, from col, to row, to col,
     * promotion letter or 0}), or null where it isn't known (the start, a Chess960 castle...).
     * Needed because a move can't always be worked out by comparing two positions: in
     * Atomic a capture blows up both pieces, so the piece that moved isn't anywhere after.
     */
    final ArrayList<int[]> stateMoves = new ArrayList<>();
    /** The move being made right now, for the next saved position. */
    int[] pendingMove;
    ArrayList<int[]> threeCheckStates = new ArrayList<>();
    Map<String, Integer> positionCounts = new HashMap<>();
    int halfmoveClock = 0;
    int fullmoveNumber = 1;
    // Index of the current state when navigating through history
    int currentStateIndex = 0;
    // Latest requested target index for history navigation; consumed step-by-step.
    int pendingHistoryTargetIndex = -1;
    
    // Last move highlighting
    int lastMoveFromRow = -1;
    int lastMoveFromCol = -1;
    int lastMoveToRow = -1;
    int lastMoveToCol = -1;
    
    // Color scheme
    Color lightSquare = new Color(222, 230, 242);
    Color darkSquare = new Color(82, 121, 169);
    final Color SELECTED_SQUARE = new Color(246, 246, 130);
    final Color TAB_FOCUSED_SQUARE = new Color(176, 255, 106);
    final Color PREMOVE_FIRST_COLOR = new Color(244, 110, 110, 120);
    final Color PREMOVE_CHAIN_COLOR = new Color(190, 38, 42, 145);

    /** What happens in the game, announced for the sounds (GameSounds) and anyone else listening. */
    final GameEvents events = new GameEvents();
    final GameSounds sounds = new GameSounds();
    { events.listen(sounds); }

    static Color blendColor(Color from, Color to, float amount) {
        float t = Math.max(0f, Math.min(1f, amount));
        int red = Math.round(from.getRed() + (to.getRed() - from.getRed()) * t);
        int green = Math.round(from.getGreen() + (to.getGreen() - from.getGreen()) * t);
        int blue = Math.round(from.getBlue() + (to.getBlue() - from.getBlue()) * t);
        return new Color(red, green, blue);
    }

    static Color overlayColor(Color base, Color overlay) {
        float alpha = overlay.getAlpha() / 255f;
        return blendColor(base, new Color(overlay.getRed(), overlay.getGreen(), overlay.getBlue()), alpha);
    }

    /** How long the board takes to change colour when a new theme is picked. */
    static final int THEME_FADE_MS = 320;
    javax.swing.Timer themeFade;

    /** The last move's highlight colour for this board (laid over the squares at 50%). */
    Color lastMoveOverlay = themeHighlight(null);

    /**
     * Each board's highlight: its own colour family at full strength (all the grey taken
     * out), leaning warm, so it's clearly part of the board yet the eye finds it at once.
     * A board that's already yellow gets orange (yellow on yellow wouldn't show).
     */
    static Color themeHighlight(String theme) {
        switch (theme == null ? "" : theme) {
            case "Green":  return new Color(243, 255, 0);     // lime
            case "Gray":   return new Color(255, 214, 40);    // gold (a grey board has no colour of its own)
            case "Purple": return new Color(186, 92, 255);    // bright violet
            case "Red":    return new Color(255, 146, 34);    // warm orange
            case "Orange": return new Color(255, 196, 0);     // amber
            case "Yellow": return new Color(255, 122, 0);     // orange
            case "Pink":   return new Color(255, 64, 170);    // hot magenta
            default:       return new Color(34, 147, 255);    // sky blue (the blue board)
        }
    }

    static Color[] themeSquares(String theme) {
        switch (theme == null ? "" : theme) {
            case "Green":  return new Color[]{new Color(238, 238, 210), new Color(118, 150, 86)};
            case "Gray":   return new Color[]{new Color(216, 220, 222), new Color(120, 130, 138)};
            case "Purple": return new Color[]{new Color(226, 216, 238), new Color(121, 86, 156)};
            case "Red":    return new Color[]{new Color(238, 218, 214), new Color(166, 76, 72)};
            case "Orange": return new Color[]{new Color(236, 206, 158), new Color(171, 111, 57)};
            case "Yellow": return new Color[]{new Color(255, 246, 153), new Color(226, 170, 22)};
            case "Pink":   return new Color[]{new Color(242, 218, 231), new Color(181, 91, 139)};
            default:       return new Color[]{new Color(222, 230, 242), new Color(82, 121, 169)};
        }
    }
    
    // History navigation speed (Analysis): one step takes navStepMs; a multi-step
    // jump runs each step faster so a long jump never drags. 0 = use the move speed.
    int navStepMs = 0;
    int overrideAnimMs = 0;

    // ── Chess960 ─────────────────────────────────────────────────────────────
    // The back rank comes from Chess960.backRank(position). Castling follows the
    // Fischer rules: the king always ends on g (O-O) or c (O-O-O) and the rook beside
    // it on f or d, whatever squares they started on. Every square either piece crosses
    // must be empty (apart from the two of them), and the king may not be in check,
    // cross an attacked square or end in check. To castle you put the king on its own
    // rook (or on the g/c square when that isn't an ordinary king move).

    int chess960Position = -1;          // -1 = normal chess
    int castleRookColQueenside = 0;     // the castling rooks' starting files
    int castleRookColKingside = 7;

    static Piece[][] copyOf(Piece[][] b) {
        Piece[][] t = new Piece[8][8];
        for (int r = 0; r < 8; r++) t[r] = b[r].clone();
        return t;
    }

    /** Where the rings were drawn last time (board coordinates): cleared on the next frame. */
    final java.util.List<Rectangle> ringAreasLast = new java.util.ArrayList<>();

    // ── three-check rings, on a layer above the board ─────────────────────────
    // A ring around a king on the edge reaches past the board; drawn on the board itself
    // it got cut off at the border. This see-through layer is a little bigger than the
    // board and sits just above it, so the whole ring shows. Clicks go straight through.
    JComponent ringOverlay;

    final class RingOverlay extends JComponent {
        RingOverlay() { setOpaque(false); }
        @Override public boolean contains(int x, int y) { return false; }   // never takes the mouse
        @Override protected void paintComponent(Graphics g) {
            if (!((Board) BoardState.this).isShowing() || !isThreeCheckMode()) return;
            Point origin = SwingUtilities.convertPoint(((Board) BoardState.this), 0, 0, this);
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.translate(origin.x, origin.y);
            g2.scale(renderScale(), renderScale());
            drawThreeCheckAmbientRings(g2);
            g2.dispose();
        }
    }

    /** In a two-player game: the side whose premoves are queued (only meaningful while some are). */
    boolean premoveOwnerWhite;

    static Piece promotionPiece(String symbol, boolean white) {
        if ("R".equals(symbol)) return new Rook(white);
        if ("B".equals(symbol)) return new Bishop(white);
        if ("N".equals(symbol)) return new Knight(white);
        return new Queen(white);
    }

    /** Three-check: the king that blew up (hidden, then fading back in), or null. */
    Piece threeCheckFadeKing;
    /** When it started fading back in (0 = still hidden). */
    long threeCheckFadeStartMs;
    static final int THREE_CHECK_KING_FADE_MS = 450;

    /**
     * Atomic: a capture blows up with the Spell Chess nuke's blast -- the flash, the shake
     * and the mushroom cloud -- starting right at the moment of impact (no bomber, no
     * falling nuke).
     */
    /** Atomic's mushroom cloud: 1.5x the size it was (which was 1.5x the area of Spell Chess's). */
    static final float ATOMIC_CLOUD_SCALE = (float) Math.sqrt(1.5) * 1.5f;
    /** Atomic's blast flash: 1.5x the Spell Chess nuke's. */
    static final float ATOMIC_FLASH_SCALE = 1.5f;

    static float quadraticPoint(float start, float control, float end, float t) {
        float inverse = 1f - t;
        return inverse * inverse * start + 2f * inverse * t * control + t * t * end;
    }

    static float smootherStepValue(float t) {
        t = Math.max(0f, Math.min(1f, t));
        return t * t * t * (t * (t * 6f - 15f) + 10f);
    }

    /** The pieces of {@code b} as rules-core pieces (anything that isn't a chess piece left out). */
    static CorePiece[][] corePieces(Piece[][] b) {
        CorePiece[][] squares = new CorePiece[8][8];
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                Piece p = b[r][c];
                PieceType t = p instanceof Pawn ? PieceType.PAWN
                        : p instanceof Knight ? PieceType.KNIGHT
                        : p instanceof Bishop ? PieceType.BISHOP
                        : p instanceof Rook ? PieceType.ROOK
                        : p instanceof Queen ? PieceType.QUEEN
                        : p instanceof King ? PieceType.KING : null;
                if (t != null) squares[r][c] = CorePiece.of(t, p.isWhite());
            }
        }
        return squares;
    }

    static final int[] NO_CASTLING = {-1, -1, -1, -1};

    /** Online: the duck message's id (sent on the same channel as spell steps). */
    static final String DUCK_PHASE = "DUCK";
    /** Online: where the opponent put the duck, if that arrived before their move finished showing. */
    int[] queuedRemoteDuck;

    /** The landing sound is already timed by the throw animation. */
    boolean duckLandSoundDone;

    /** Which way this throw's path bends (+1 / -1, picked at random each time). */
    float duckThrowBend = 1f;

    /** When the duck first came onto the board (0 = not popping). */
    long duckPopStartMs;
    static final float DUCK_POP_MS = 620f;
    
    // ── custom start position (analysis "set up a position") ──────────────────
    String customStartFen;

    // ── end-of-game badges on the kings (like chess.com) ────────────────────

    /** Why the game ended, as shown on the losing king's badge. */
    enum EndBadge { MATE, RESIGN, TIME, ABANDON, BLAST, CAPTURED, THREE_CHECK, HILL, OTHER, DRAW }

    /** The losing king's badge (null = none showing). */
    EndBadge endBadge;
    /** Who won (null = a draw: both kings get the ½). */
    Boolean endBadgeWhiteWon;
    long endBadgeStartMs;

    /** Three-check: clear the pale wash after the badge lands (not straight away). */
    boolean clearWashAfterBadges;
    static final int WASH_CLEAR_AFTER_BADGE_MS = 1100;

    static final float END_BADGE_IN_MS = 200f, END_BADGE_HOLD_MS = 1100f, END_BADGE_OUT_MS = 260f;
    static final float END_BADGE_POP_MS = END_BADGE_IN_MS + END_BADGE_HOLD_MS + END_BADGE_OUT_MS;

    /**
     * Atomic: a move that blows up a king ends with "*" (and never a check sign). Looks at
     * the position after the move ({@code fenAfter}): a side with no king left lost it.
     */
    static String markKingBlownUp(String san, String fenAfter, boolean atomic) {
        if (!atomic || san == null || fenAfter == null) return san;
        String placement = fenAfter.split(" ")[0];
        if (placement.indexOf('K') >= 0 && placement.indexOf('k') >= 0) return san;
        return san.replaceAll("[+#*]+$", "") + "*";
    }

    /** Atomic: where each king (white, black) was blown up this game, or null. */
    final int[][] atomicKingGoneAt = new int[2][];

    /** Whether the badges were last drawn on the final position (they fade off the others). */
    boolean endBadgeAtFinal = true;
    long endBadgeFadeMs;
    static final float END_BADGE_FADE_MS = 130f;

    /** Keeps the board redrawing for {@code ms} (an animation of the badges is playing). */
    Timer endBadgeTimer;
    long endBadgeTimerUntil;

    // ── the badge layer above the board ──────────────────────────────────────
    // A king's badge sits on its square's top-right corner, half over the square above. On
    // the top row (or the right file) there's no square there: drawn on the board alone it
    // would be cut off at the border. This see-through layer, a little bigger than the board
    // and just above it, draws the part past the border. Clicks go straight through.
    JComponent badgeOverlay;
    boolean badgeOverlayPass, badgeOverlayHadBadge;

    final class BadgeOverlay extends JComponent {
        BadgeOverlay() { setOpaque(false); }
        @Override public boolean contains(int x, int y) { return false; }
        @Override protected void paintComponent(Graphics g) {
            if (!((Board) BoardState.this).isShowing() || (!anyBadge() && !explosionFxActive())) return;
            Point origin = SwingUtilities.convertPoint(((Board) BoardState.this), 0, 0, this);
            Graphics2D g2 = (Graphics2D) g.create();
            // only outside the board: inside it, the board itself draws the badge
            java.awt.geom.Area outside = new java.awt.geom.Area(new Rectangle(0, 0, getWidth(), getHeight()));
            outside.subtract(new java.awt.geom.Area(new Rectangle(origin.x, origin.y, ((Board) BoardState.this).getWidth(), ((Board) BoardState.this).getHeight())));
            g2.clip(outside);
            g2.translate(origin.x, origin.y);
            g2.scale(renderScale(), renderScale());
            badgeOverlayPass = true;
            try {
                // an atomic explosion's cloud and a shattering piece spill past the board too
                drawAtomicExplosionFx(g2);
                drawPieceExplosionFx(g2);
                paintReviewBadges(g2, System.currentTimeMillis());
                drawEndBadges(g2);
            } finally {
                badgeOverlayPass = false;
                g2.dispose();
            }
        }
    }

    /** The word on the pill while the big symbol shows. */
    static String badgeLabel(EndBadge kind) {
        if (kind == null) return "Winner";
        switch (kind) {
            case MATE: return "Checkmate";
            case RESIGN: return "Resign";
            case TIME: return "Timeout";
            case ABANDON: return "Abandon";
            case BLAST: return "Exploded";
            case CAPTURED: return "Captured";
            case THREE_CHECK: return "3 checks";
            case HILL: return "Hill";
            case DRAW: return "Draw";
            default: return "Lost";
        }
    }

    static Piece backRankPiece(char letter, boolean white) {
        switch (letter) {
            case 'R': return new Rook(white);
            case 'N': return new Knight(white);
            case 'B': return new Bishop(white);
            case 'Q': return new Queen(white);
            default:  return new King(white);
        }
    }

    public static class SpellSnapshot {
        Piece[][] boardCopy;
        PlayerState whiteCopy;
        PlayerState blackCopy;
        boolean whiteTurnCopy;
        int halfmoveClockCopy;
        int fullmoveNumberCopy;
        boolean boardFlippedCopy;
        boolean refundLastSpellElixirCopy;
        boolean preserveLastSpellCardCopy;
    }

    /** Multi-step navigation slowed down {@code slowdown} times (2 = twice as slow), for this trip only. */
    float navSlowdown = 1f;

    // ── pieces popping back in (un-captured while stepping back through the moves) ──
    static final float POP_IN_MS = 300f;
    final java.util.IdentityHashMap<Piece, Long> popIns = new java.util.IdentityHashMap<>();
    Timer popInTimer;

    // ── analysis "you've left the real game" wash ────────────────────────────
    // A soft white layer over the whole board (pieces included). Painted from here,
    // inside Board's own paint, so it can never fall out of step with piece
    // animations the way a separate overlay component could.
    float washAlpha = 0f;

    // ── engine hint arrow (Analysis) ─────────────────────────────────────────
    int hintFr = -1, hintFc, hintTr, hintTc;

    /**
     * Fades a suggestion arrow in and out: a new arrow fades in while the one it replaces
     * fades out, and a cleared arrow fades away instead of vanishing. While pieces are
     * moving the incoming arrow waits (at nothing) and fades in once they've landed.
     */
    final class ArrowFade {
        static final float IN_MS = 220f, OUT_MS = 170f;
        int[] cur, prev;
        float curA, prevA;
        long last;
        javax.swing.Timer timer;

        void show(int[] move) {
            if (cur != null && curA > 0.02f) { prev = cur; prevA = curA; }
            else if (move == null && cur == null) return;
            cur = move;
            curA = 0f;
            start();
        }

        void start() {
            last = System.nanoTime();
            if (timer == null) {
                timer = AnimationTiming.createUiTimer(e -> tick());
            }
            if (!timer.isRunning()) timer.start();
            repaint();
        }

        void tick() {
            long now = System.nanoTime();
            float dt = (now - last) / 1_000_000f;
            last = now;
            boolean busy = false;
            if (prev != null) {
                prevA = Math.max(0f, prevA - dt / OUT_MS);
                if (prevA <= 0f) prev = null; else busy = true;
            }
            if (cur != null && curA < 1f) {
                if (!animating) curA = Math.min(1f, curA + dt / IN_MS);
                busy = true;
            }
            repaint();
            if (!busy) timer.stop();
        }

        /** Smoothstep, so the fade eases at both ends. */
        float ease(float t) { return t * t * (3f - 2f * t); }
    }
    final ArrowFade hintFade = new ArrowFade();

    // The badge cross-fades (with a small pop) whenever it changes square or class:
    // the old one fades out while the new one fades in.
    static final long BADGE_IN_MS = 160, BADGE_OUT_MS = 120;
    Review.MoveClass badgeCls = null, badgeOldCls = null;
    int badgeRow = -1, badgeCol = -1, badgeOldRow = -1, badgeOldCol = -1;
    long badgeAt = 0, badgeOldAt = 0;
    Timer badgeFadeTimer;

    /** Atomic: how long the blast plays before the result window opens. */
    static final int ATOMIC_RESULT_DELAY_MS = 1500;

/** While set, arrows are drawn in this colour (the best-move hint's blue). */
Color arrowColorOverride;
/** Settings > Best move hint: Argus's suggested move {fr, fc, tr, tc}, or null. */
int[] hintMove;
static final Color HINT_ARROW_COLOR = new Color(76, 150, 235, 175);

final ArrowFade moveHintFade = new ArrowFade();

    // Poop overlay panel â€” installed on the JFrame glass pane so it paints above dialogs
    javax.swing.JPanel poopOverlayPanel = null;
    // Fireball overlay panel on layered pane so impact flash can render above top bars.
    javax.swing.JPanel fireballOverlayPanel = null;
    JLayeredPane fireballOverlayLayer = null;

    // ── what the higher layers do (declared here so every layer can use it) ──
    abstract void activateEndermanPhase(boolean sideWhite, int row, int col);
    abstract void addCapturedPieceToOwner(boolean ownerWhite, Piece capturedPiece);
    abstract void addVisionForPiece(boolean[][] visible, Piece p, int row, int col);
    abstract boolean anyBadge();
    abstract BufferedImage applyBlurToFrame(BufferedImage frame, int frameIndex);
    abstract boolean applyMoveProgrammatically(int fromRow, int fromCol, int toRow, int toCol, String promotionPiece);
    abstract void beginDeferredSpellVisualEffects();
    abstract BufferedImage blurImpactOverlay(BufferedImage src);
    abstract void branchFromHere();
    abstract void cancelDeferredSpellVisualEffects();
    abstract void clearBomberState(boolean notifyUi);
    abstract void clearTabSelectedSpellTarget();
    abstract void clearUrielChooser();
    abstract SpellTarget cloneSpellTarget(SpellTarget src);
    abstract void commitMove(Piece movingPiece, int fromRow, int fromCol, int toRow, int toCol, Piece[][] boardBeforeMove, Piece capturedPiece, boolean isCastling, boolean isEnPassant, String promotionSymbol);
    abstract boolean confirmTabFocusedPieceSelection();
    abstract java.awt.geom.Area createEndermanCloudShellArea( float cx, float cy, float diameter);
    abstract Piece createPieceByType(String pieceType, boolean white);
    abstract BufferedImage createPieceSprite(Piece piece);
    abstract SpellSnapshot createSpellSnapshot();
    abstract void drawAtomicExplosionFx(Graphics2D g2d);
    abstract void drawEndBadges(Graphics gIn);
    abstract void drawFireballImpactFx(Graphics2D g2d);
    abstract void drawFireballImpactFx(Graphics2D g2d, int boardOriginX, int boardOriginY, int boardW, int boardH);
    abstract void drawPieceExplosionFx(Graphics2D g2d);
    abstract void drawThreeCheckAmbientRings(Graphics2D g2d);
    abstract double easeInOutCubic(double t);
    abstract float easeOutCubic(float t);
    abstract void ensureBomberShadowSilhouetteSprite();
    abstract void ensureDuckImageLoaded();
    abstract void ensureFreezeSnowflakeIcon();
    abstract void ensureShieldOverlayIcon();
    abstract void executeInstant(int fromRow, int fromCol, int toRow, int toCol);
    abstract int[] findPiecePosition(Piece target);
    abstract int findUrielChooserCardAt(int x, int y);
    abstract boolean fogOfWarLive();
    abstract boolean getFogViewerIsWhite();
    abstract int getLatestStateIndex();
    abstract double getMaxDistanceToBoardCorner(int cx, int cy);
    abstract Color getSpellCastColor(String spellId);
    abstract Rectangle getUrielChooserCardBounds(int index);
    abstract String handlePromotion(Piece movingPiece, int fromRow, int fromCol, int toRow, int toCol);
    abstract boolean hasActiveSquareColorTransition();
    abstract boolean hasAdjacentCapturingPawn(int row, int col, boolean capturerIsWhite);
    abstract double hashToUnit(long seed, long tick, int salt);
    abstract void highlightMoveInto(int idx);
    abstract int[] inferTransitionMove(Piece[][] fromState, Piece[][] toState);
    abstract boolean isBomberCaptureSourcePiece(Piece piece, int row, int col);
    abstract boolean isBomberPrimedForSquare(int row, int col, boolean sideWhite);
    abstract boolean isCaptureIndicatorMove(int[] move);
    abstract boolean isDirectDestructiveSpell(String spellId);
    abstract boolean isDuckPlacementAnimating();
    abstract boolean isEndermanChangedSourceSquare(int row, int col);
    abstract boolean isKingInCheckFor(boolean white);
    abstract boolean isLocalPlayerPiece(Piece p);
    abstract boolean isLocalPlayerTurn();
    abstract boolean isPassAndPlay();
    abstract boolean isPendingEndermanPieceSquare(int row, int col);
    abstract boolean isPieceHandledByEndermanPhasePoof(Piece piece, int row, int col);
    abstract boolean isPieceInUrielReveal(Piece piece, int row, int col);
    abstract boolean isPremoveSelection();
    abstract boolean isSideDisplayedAtTop(boolean sideWhite);
    abstract boolean isSpellFogActiveForViewer(boolean viewerIsWhite);
    abstract boolean isTabSelectedSpellTargetSquare(int row, int col);
    abstract boolean isThreeCheckMode();
    abstract void maybeBreakShieldOnMove(Piece movingPiece);
    abstract String moveLogoFileFor(Review.MoveClass cls);
    abstract void paintMoveFrame(float oldX, float oldY, float oldRX, float oldRY, int fromRow, int fromCol, int toRow, int toCol, int rookFromX, int rookToX);
    abstract void paintReviewBadges(Graphics2D g2, long now);
    abstract void playHistoryNavigationSound(Piece[][] fromState, Piece[][] toState, int fr, int fc, int tr, int tc, Piece moving, boolean isCastling, boolean forwardInHistory);
    abstract void playSpellChessSoundAsync(String fileName, float volume, int fadeInMs);
    abstract void popInReturningPieces(Piece[][] fromState, Piece[][] toState, Piece except);
    abstract float popInScale(Piece p, long now);
    abstract boolean premoveGameEnded();
    abstract boolean premoveGameSupported();
    abstract ArrayList<int[]> premoveTargets(Piece[][] v, int r, int c);
    abstract Piece[][] premoveView();
    abstract boolean premoverWhite();
    abstract void processSpellTurnStart(boolean sideWhite);
    abstract char promotionSuffix(Piece p);
    abstract void queueEndermanTeleportAfterCard(int fromRow, int fromCol, int toRow, int toCol);
    abstract void refreshCheckStatusCached();
    abstract void refreshSelectionAfterPositionChange();
    abstract double renderScale();
    abstract void restoreSpellSnapshot(SpellSnapshot snapshot);
    abstract void restoreTurnStateAt(int index);
    abstract java.util.List<Rectangle> ringAreasNow();
    abstract void runPendingHistoryNavigation();
    abstract void saveBoardState();
    abstract void scheduleSpellChessCrashSound(int delayMs);
    abstract void scheduleSpellChessSound(String fileName, int delayMs);
    abstract void scheduleSpellChessSound(String fileName, int delayMs, float volume, int fadeInMs);
    abstract void setInputEnabled(boolean enabled);
    abstract void setInputEnabled(boolean enabled, boolean showDisabledOverlay);
    abstract void setPositionAtMove(int moveIndex);
    abstract boolean shouldShowFireCaptureIcon(boolean captureMove);
    abstract String showPromotionPicker(boolean whitePiece, int promotionRow, int promotionCol);
    abstract float smoothStep(float t);
    abstract void snapToLatestPosition();
    abstract int squareCenterX(int row, int col);
    abstract int squareCenterY(int row, int col);
    abstract void startDuckPop();
    abstract boolean threeCheckKingHidden(Piece p);
    abstract BufferedImage tintPieceToWhite(BufferedImage src, float amount);
    abstract String toSquare(int row, int col);
    abstract boolean tryResolvePendingSpellTargeting(int row, int col);
    abstract Rectangle unionRect(Rectangle a, Rectangle b);
    abstract Color withAlpha(Color c, int alpha);
    abstract boolean explosionFxActive();
    abstract int compareMovesForTabOrder(int[] a, int[] b);
}
