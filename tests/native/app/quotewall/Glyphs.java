package app.quotewall;
import java.awt.*;
import java.awt.font.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Map;
/** The contract of the Android class on Java's own text drawing. */
final class Glyphs {
    static Object assets;
    static File fonts;
    private static final ThreadLocal<BufferedImage> MASK = new ThreadLocal<>();
    private static Font font(byte[] family, int weight, boolean italic, double size, double spacing) {
        try {
            File f = new File(fonts, new String(family, StandardCharsets.UTF_8).replace(" ", "") + (italic ? "-Italic" : "") + ".ttf");
            return Font.createFont(Font.TRUETYPE_FONT, f).deriveFont(Map.of(TextAttribute.SIZE, size, TextAttribute.TRACKING, spacing / size));
        } catch (Exception e) { throw new IllegalStateException(e); }
    }
    private static final FontRenderContext CONTEXT = new FontRenderContext(null, true, true);
    static double width(byte[] family, int weight, boolean italic, double size, double spacing, byte[] text) {
        String s = new String(text, StandardCharsets.UTF_8);
        return s.isEmpty() ? 0 : new TextLayout(s, font(family, weight, italic, size, spacing), CONTEXT).getAdvance();
    }
    static void begin(int w, int h) { MASK.set(new BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY)); }
    static void line(byte[] family, int weight, boolean italic, double size, double spacing, byte[] text, double x, double y, double stroke) {
        String s = new String(text, StandardCharsets.UTF_8);
        if (s.isEmpty()) return;
        Graphics2D g = MASK.get().createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        Shape shape = new TextLayout(s, font(family, weight, italic, size, spacing), CONTEXT).getOutline(java.awt.geom.AffineTransform.getTranslateInstance(x, y));
        if (stroke > 0) { g.setStroke(new BasicStroke((float) stroke, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND)); g.draw(shape); } else g.fill(shape);
    }
    static void take(ByteBuffer out) { out.put(((java.awt.image.DataBufferByte) MASK.get().getRaster().getDataBuffer()).getData()); }
}
