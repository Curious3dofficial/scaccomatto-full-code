import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.font.TextAttribute;
import java.io.File;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

public final class UiFonts {
    private static final Font CINZEL = loadFont("/assets/fonts/Cinzel.ttf", "src/assets/fonts/Cinzel.ttf", "Serif");
    private static final Font INTER = loadFont("/assets/fonts/Inter.ttf", "src/assets/fonts/Inter.ttf", "SansSerif");
    private static final Font BALOO = loadFont("/assets/fonts/Baloo2-ExtraBold.ttf", "src/assets/fonts/Baloo2-ExtraBold.ttf", "SansSerif");

    private UiFonts() {
    }

    public static Font title(float size) {
        return derive(CINZEL, size, TextAttribute.WEIGHT_BOLD);
    }

    public static Font subtext(float size) {
        return derive(INTER, size, TextAttribute.WEIGHT_MEDIUM);
    }

    public static Font uiRegular(float size) {
        return derive(INTER, size, TextAttribute.WEIGHT_REGULAR);
    }

    /**
     * The game's own text font (Inter, shipped with the game) in place of a font the
     * computer may or may not have, such as Arial or Segoe UI: the same on every computer.
     */
    public static Font inter(int style, float size) {
        return derive(INTER, size, (style & Font.BOLD) != 0 ? TextAttribute.WEIGHT_BOLD : TextAttribute.WEIGHT_REGULAR);
    }

    /** The game's round display font (Baloo, shipped with the game), for headings and big buttons. */
    public static Font baloo(int style, float size) {
        return BALOO.deriveFont(size);
    }

    private static Font derive(Font base, float size, Float weight) {
        Map<TextAttribute, Object> attributes = new HashMap<>();
        attributes.put(TextAttribute.SIZE, size);
        attributes.put(TextAttribute.WEIGHT, weight);
        return base.deriveFont(attributes);
    }

    private static Font loadFont(String resourcePath, String filePath, String fallback) {
        try (InputStream stream = UiFonts.class.getResourceAsStream(resourcePath)) {
            if (stream != null) {
                return register(Font.createFont(Font.TRUETYPE_FONT, stream));
            }
        } catch (Exception ignored) {
        }

        try {
            File file = new File(filePath);
            if (file.isFile()) {
                return register(Font.createFont(Font.TRUETYPE_FONT, file));
            }
        } catch (Exception ignored) {
        }
        return new Font(fallback, Font.PLAIN, 12);
    }

    private static Font register(Font font) {
        GraphicsEnvironment.getLocalGraphicsEnvironment().registerFont(font);
        return font;
    }
}
