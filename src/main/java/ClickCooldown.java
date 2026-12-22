import javax.swing.AbstractButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JScrollBar;
import javax.swing.JSpinner;
import javax.swing.SwingUtilities;
import java.awt.AWTEvent;
import java.awt.Component;
import java.awt.Container;
import java.awt.EventQueue;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.MouseEvent;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Every button in the app takes one click per half second: a second click on the same
 * button within 0.5 s is ignored (no double-sent challenges, no popup opened twice).
 *
 * <p>It sits in front of the app's event queue, so it covers every kind of button at once:
 * Swing's own and the game's hand-drawn ones. Only the clicked button waits -- another
 * button can be clicked straight away. Buttons that already keep their own cooldown (the
 * settings switches) are left alone, and so is anything that isn't a button (the board,
 * text boxes, scroll bars, lists).
 */
final class ClickCooldown extends EventQueue {
    private ClickCooldown() { }

    static final long GAP_MS = 500;

    /** Client property: this button keeps its own cooldown (leave it alone). */
    static final String OWN = "clickCooldown.own";

    /** The hand-drawn buttons (components that aren't Swing buttons but click like one). */
    private static final Set<String> DRAWN = Set.of(
            "BackButton", "Btn", "XBtn", "Chip", "Choice", "DepthTile", "EmojiButton", "IconTile",
            "PaletteTile", "Pill", "PillButton", "PopButton", "ResetButton", "TierTile");

    /** Buttons with a cooldown of their own already. */
    private static final Set<String> OWN_CLASSES = Set.of("Toggle");

    private static boolean installed;

    static void install() {
        if (installed) return;
        installed = true;
        Toolkit.getDefaultToolkit().getSystemEventQueue().push(new ClickCooldown());
    }

    /** When each button last took a click. */
    private final Map<Component, Long> last = new WeakHashMap<>();
    /** A press was ignored: its release and click are ignored too. */
    private boolean swallowing;

    @Override protected void dispatchEvent(AWTEvent event) {
        if (event instanceof MouseEvent) {
            MouseEvent e = (MouseEvent) event;
            int id = e.getID();
            if (id == MouseEvent.MOUSE_PRESSED) {
                swallowing = false;
                Component button = buttonAt(e);
                if (button != null) {
                    long now = System.currentTimeMillis();
                    Long was = last.get(button);
                    if (was != null && now - was < GAP_MS) {
                        swallowing = true;           // too soon after the last click on it
                        return;
                    }
                    last.put(button, now);
                }
            } else if (swallowing && (id == MouseEvent.MOUSE_RELEASED || id == MouseEvent.MOUSE_CLICKED
                    || id == MouseEvent.MOUSE_DRAGGED)) {
                if (id == MouseEvent.MOUSE_CLICKED) swallowing = false;
                return;
            }
        }
        super.dispatchEvent(event);
    }

    /** The button under the mouse (or holding the part under it), or null. */
    private static Component buttonAt(MouseEvent e) {
        if (e.getButton() != MouseEvent.BUTTON1) return null;
        Object src = e.getSource();
        if (!(src instanceof Component)) return null;
        Component c = (Component) src;
        if (c instanceof Container) {
            Component deep = SwingUtilities.getDeepestComponentAt(c, e.getX(), e.getY());
            if (deep != null) c = deep;
        }
        for (; c != null && !(c instanceof Window); c = c.getParent()) {
            if (isButton(c)) return c.isEnabled() ? c : null;
        }
        return null;
    }

    private static boolean isButton(Component c) {
        String name = c.getClass().getSimpleName();
        if (OWN_CLASSES.contains(name)) return false;
        if (c instanceof JComponent && Boolean.TRUE.equals(((JComponent) c).getClientProperty(OWN))) return false;
        if (c instanceof AbstractButton) {
            // the little arrows of scroll bars, drop-downs and number boxes aren't app buttons
            Container p = c.getParent();
            return !(p instanceof JScrollBar || p instanceof JComboBox || p instanceof JSpinner);
        }
        return DRAWN.contains(name);
    }
}
