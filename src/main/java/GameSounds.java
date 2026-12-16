import com.scaccomatto.core.GameEvent;

import java.util.function.Consumer;

/**
 * What the board's events sound like. The board only announces what happened
 * (GameEvent); this decides which sound goes with it, and when.
 */
final class GameSounds implements Consumer<GameEvent> {

    /** Atomic: the bang lands 0.3 s in, with the blast rather than the moment the piece arrives. */
    private static final int EXPLOSION_DELAY_MS = 300;
    /** Three-check: the fuse, then the king going up. */
    private static final String THIRD_CHECK_FUSE = "fuse.wav";
    private static final String THIRD_CHECK_KING = "king_shatter.wav";
    static final int THIRD_CHECK_EXPLOSION_DELAY_MS = 2250;   // the crash lands as the king shatters
    /** Checkmate: how long after the check sound the game-over sound comes. */
    private static final int CHECKMATE_END_DELAY_MS = 220;

    private SoundManager.SoundHandle checkmateSound;

    @Override
    public void accept(GameEvent e) {
        switch (e.kind) {
            case MOVE_PLAYED:
            case MOVE_SHOWN:
                SoundManager.playMoveSound(e.capture, e.castle, e.promotion, e.check);
                break;
            case PREMOVE_QUEUED:
                SoundManager.playPremove();                 // a quiet click (in the piece set's sound)
                break;
            case ILLEGAL_MOVE:
                SoundManager.playExtraSound("illegal_soft.wav");   // a soft "uh-uh"
                break;
            case CAPTURE_BLOCKED:
                SoundManager.playExtraSound("shield_block.wav");
                break;
            case EXPLOSION:
                later(EXPLOSION_DELAY_MS, () -> SoundManager.playExtraSound("explosion.wav"));
                break;
            case DUCK_APPEARED:
                SoundManager.playExtraSound("duck_pop.wav");
                break;
            case DUCK_LANDED:
                SoundManager.playExtraSound("duck_land.wav");
                break;
            case THIRD_CHECK:
                SoundManager.playExtraSound(THIRD_CHECK_FUSE);
                later(THIRD_CHECK_EXPLOSION_DELAY_MS, () -> SoundManager.playExtraSound(THIRD_CHECK_KING));
                break;
            case CHECKMATE:
                // the mating move has just made its check sound; the game-over sound
                // follows right behind it: "check -- game over"
                later(CHECKMATE_END_DELAY_MS, () -> SoundManager.playSound(SoundManager.SoundType.GAME_END));
                break;
            default:
                break;
        }
    }

    /** The checkmate sound that's playing (so the result window can stop it), or null; asks once. */
    SoundManager.SoundHandle takeCheckmateSound() {
        SoundManager.SoundHandle h = checkmateSound;
        checkmateSound = null;
        return h;
    }

    private static void later(int ms, Runnable r) {
        javax.swing.Timer t = new javax.swing.Timer(ms, ev -> r.run());
        t.setRepeats(false);
        t.start();
    }
}
