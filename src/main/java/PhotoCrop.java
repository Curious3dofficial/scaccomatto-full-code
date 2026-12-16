import javax.swing.*;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;

/**
 * "Crop picture" for a player's avatar (two players on one board): the chosen picture in
 * a square with a rounded-square frame -- drag to move it, scroll or slide to zoom -- then Save.
 * Same idea as the account's Crop photo, in the redesigned panels' look ({@link PopKit}).
 * (The full version's own copy: the free version keeps the one in shared/.)
 */
final class PhotoCrop {
    private PhotoCrop() { }

    private static BufferedImage result;

    /** Blocks until closed. The cropped square picture, or null if cancelled. */
    static BufferedImage open(Window owner, BufferedImage img) {
        result = null;
        if (img == null) return null;
        BigPopup.InDialog d = PopKit.dialog(owner, "Crop picture");
        CropView view = new CropView(img, PopKit.u(330));
        ZoomSlider slider = new ZoomSlider(view);
        view.onZoomChanged = slider::repaint;
        JPanel middle = new JPanel();
        middle.setOpaque(false);
        middle.setLayout(new BoxLayout(middle, BoxLayout.Y_AXIS));
        view.setAlignmentX(Component.CENTER_ALIGNMENT);
        middle.add(view);
        middle.add(Box.createVerticalStrut(PopKit.u(14)));
        slider.setAlignmentX(Component.CENTER_ALIGNMENT);
        middle.add(slider);
        Runnable save = () -> {
            result = view.crop(512);
            d.dispose();
        };
        d.getRootPane().registerKeyboardAction(e -> save.run(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        PopKit.TabFrame frame = new PopKit.TabFrame(PopKit.u(440), PopKit.Glyph.CROP, "Crop picture",
                "Drag to move it. Scroll or slide to zoom.", middle,
                PopKit.stack(PopKit.purple("Save", save), PopKit.dark("Cancel", d::dispose)), d::dispose);
        PopKit.show(d, frame, owner);
        return result;
    }

    /** The picture behind a rounded-square frame: drag to move, scroll to zoom. */
    private static final class CropView extends JComponent {
        private final BufferedImage img;
        private final int ring;       // crop circle diameter
        private float zoom = 1f;      // 1 = the picture just covers the circle
        static final float MAX_ZOOM = 4f;
        private float cx;             // the picture's point shown at the middle
        private float cy;
        private Point dragFrom;
        Runnable onZoomChanged;

        CropView(BufferedImage img, int size) {
            this.img = img;
            this.ring = size - 40;
            cx = img.getWidth() / 2f;
            cy = img.getHeight() / 2f;
            Dimension dim = new Dimension(size, size);
            setPreferredSize(dim);
            setMinimumSize(dim);
            setMaximumSize(dim);
            setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
            MouseAdapter m = new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) { dragFrom = e.getPoint(); }
                @Override public void mouseReleased(MouseEvent e) { dragFrom = null; }
                @Override public void mouseDragged(MouseEvent e) {
                    if (dragFrom == null) return;
                    float sc = scale();
                    cx -= (e.getX() - dragFrom.x) / sc;
                    cy -= (e.getY() - dragFrom.y) / sc;
                    dragFrom = e.getPoint();
                    clampCentre();
                    repaint();
                }
                @Override public void mouseWheelMoved(MouseWheelEvent e) {
                    setZoom(zoom * (float) Math.pow(1.12, -e.getPreciseWheelRotation()));
                }
            };
            addMouseListener(m);
            addMouseMotionListener(m);
            addMouseWheelListener(m);
        }

        /** Screen pixels per picture pixel. */
        private float scale() {
            float cover = Math.max(ring / (float) img.getWidth(), ring / (float) img.getHeight());
            return cover * zoom;
        }

        float zoom() { return zoom; }

        void setZoom(float z) {
            zoom = Math.max(1f, Math.min(MAX_ZOOM, z));
            clampCentre();
            repaint();
            if (onZoomChanged != null) onZoomChanged.run();
        }

        /** Keeps the circle fully covered by the picture. */
        private void clampCentre() {
            float half = ring / 2f / scale();
            cx = Math.max(half, Math.min(img.getWidth() - half, cx));
            cy = Math.max(half, Math.min(img.getHeight() - half, cy));
        }

        /** After the panel lands: the picture fades in, then its frame draws itself on. */
        private final PopKit.Intro intro = new PopKit.Intro(this, 1000);

        @Override
        protected void paintComponent(Graphics g0) {
            float ms = intro.ms();
            Graphics2D g = AnalysisTheme.smooth(g0);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            int w = getWidth();
            int h = getHeight();
            RoundRectangle2D frame = new RoundRectangle2D.Float(0, 0, w, h, 24, 24);
            float picIn = PopKit.clamp((ms - 40f) / 380f), frameIn = PopKit.out(PopKit.clamp((ms - 260f) / 420f));
            g.setColor(AnalysisTheme.SOFT);
            g.fill(frame);
            Graphics2D gi = (Graphics2D) g.create();
            gi.clip(frame);
            float sc = scale();
            float dx = w / 2f - cx * sc;
            float dy = h / 2f - cy * sc;
            gi.setComposite(AlphaComposite.SrcOver.derive(picIn));
            gi.setColor(Color.WHITE);    // see-through pictures sit on white, the same as they're saved
            gi.fillRect(Math.round(dx), Math.round(dy),
                    Math.round(img.getWidth() * sc), Math.round(img.getHeight() * sc));
            gi.drawImage(img, Math.round(dx), Math.round(dy),
                    Math.round(img.getWidth() * sc), Math.round(img.getHeight() * sc), null);
            // darken everything outside the circle
            java.awt.geom.Area outside = new java.awt.geom.Area(frame);
            float r0x = (w - ring) / 2f;
            float r0y = (h - ring) / 2f;
            // a rounded square, the same shape as the player pictures on the board
            float arc = ring * 0.22f;
            RoundRectangle2D window = new RoundRectangle2D.Float(r0x, r0y, ring, ring, arc, arc);
            outside.subtract(new java.awt.geom.Area(window));
            gi.setColor(new Color(0, 0, 0, 150));
            gi.fill(outside);
            if (frameIn > 0f) {
                // the frame draws itself on, around from the top
                gi.setComposite(AlphaComposite.SrcOver);
                gi.setColor(Color.WHITE);
                gi.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                java.awt.geom.PathIterator it = window.getPathIterator(null, 0.5);
                java.util.List<float[]> pts = new java.util.ArrayList<>();
                float[] c = new float[6];
                while (!it.isDone()) {
                    int type = it.currentSegment(c);
                    if (type != java.awt.geom.PathIterator.SEG_CLOSE) pts.add(new float[] {c[0], c[1]});
                    it.next();
                }
                if (!pts.isEmpty()) pts.add(pts.get(0));
                double total = 0;
                for (int i = 1; i < pts.size(); i++) total += Math.hypot(pts.get(i)[0] - pts.get(i - 1)[0], pts.get(i)[1] - pts.get(i - 1)[1]);
                double want = total * frameIn, done = 0;
                java.awt.geom.Path2D path = new java.awt.geom.Path2D.Float();
                path.moveTo(pts.get(0)[0], pts.get(0)[1]);
                for (int i = 1; i < pts.size() && done < want; i++) {
                    float[] a = pts.get(i - 1), b = pts.get(i);
                    double seg = Math.hypot(b[0] - a[0], b[1] - a[1]);
                    if (done + seg <= want) path.lineTo(b[0], b[1]);
                    else {
                        double f = (want - done) / seg;
                        path.lineTo(a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f);
                    }
                    done += seg;
                }
                gi.draw(path);
            }
            gi.dispose();
            g.dispose();
        }

        /** What's inside the circle, as a square picture (shown clipped round). */
        BufferedImage crop(int outSize) {
            float sc = scale();
            float half = ring / 2f / sc;
            float sx = cx - half;
            float sy = cy - half;
            float sw = half * 2f;
            // flat (no see-through parts): a transparent picture used to show up black on the board
            BufferedImage out = new BufferedImage(outSize, outSize, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = out.createGraphics();
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, outSize, outSize);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(img, 0, 0, outSize, outSize,
                    Math.round(sx), Math.round(sy), Math.round(sx + sw), Math.round(sy + sw), null);
            g.dispose();
            return out;
        }
    }

    /** Zoom slider: "-" track with a round knob "+". */
    private static final class ZoomSlider extends JComponent {
        private final CropView view;

        ZoomSlider(CropView view) {
            this.view = view;
            Dimension dim = new Dimension(PopKit.u(330), PopKit.u(30));
            setPreferredSize(dim);
            setMaximumSize(dim);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            MouseAdapter m = new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) { drag(e.getX()); knob.to(1f, 120); }
                @Override public void mouseDragged(MouseEvent e) { drag(e.getX()); }
                @Override public void mouseReleased(MouseEvent e) { knob.to(0f, 380); }   // springs back with a wobble
            };
            addMouseListener(m);
            addMouseMotionListener(m);
        }

        /** The knob grows while held, and springs back with a little wobble on release. */
        private final AcctKit.Tween knob = new AcctKit.Tween(this).ease(p -> PopKit.back(p, 3f));

        private int trackX0() { return 34; }
        private int trackX1() { return getWidth() - 34; }

        private void drag(int x) {
            float t = (x - trackX0()) / (float) Math.max(1, trackX1() - trackX0());
            t = Math.max(0f, Math.min(1f, t));
            view.setZoom(1f + t * (CropView.MAX_ZOOM - 1f));
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = AnalysisTheme.smooth(g0);
            int cy = getHeight() / 2;
            int x0 = trackX0();
            int x1 = trackX1();
            g.setColor(AnalysisTheme.TEXT_MUTED);
            g.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            int m = 7;
            g.drawLine(6, cy, 6 + 2 * m, cy);                                     // minus
            g.drawLine(getWidth() - 6 - 2 * m, cy, getWidth() - 6, cy);           // plus
            g.drawLine(getWidth() - 6 - m, cy - m, getWidth() - 6 - m, cy + m);
            int th = 8;
            g.setColor(AnalysisTheme.CARD_BORDER);
            g.fillRoundRect(x0, cy - th / 2, x1 - x0, th, th, th);
            float t = (view.zoom() - 1f) / (CropView.MAX_ZOOM - 1f);
            int kx = Math.round(x0 + (x1 - x0) * t);
            g.setColor(AnalysisTheme.GOLD);
            g.fillRoundRect(x0, cy - th / 2, Math.max(th, kx - x0), th, th, th);
            int kd = Math.round(24 * (1f + 0.25f * knob.value()));
            g.setColor(Color.WHITE);
            g.fillOval(kx - kd / 2, cy - kd / 2, kd, kd);
            g.setColor(AnalysisTheme.GOLD);
            g.setStroke(new BasicStroke(2.4f));
            g.drawOval(kx - kd / 2, cy - kd / 2, kd, kd);
            g.dispose();
        }
    }
}
