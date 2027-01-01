package app.quotewall;

import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Text for the wallpaper itself. Blood 0.0.25 shapes no fonts, so Android measures the lines and
 * draws them into an 8-bit mask. `bridge.c` calls the static methods on a studio's thread.
 */
final class Glyphs {
    private static final Map<String, Typeface> FACES = new ConcurrentHashMap<>();
    private static final ThreadLocal<Glyphs> HERE = ThreadLocal.withInitial(Glyphs::new);
    static AssetManager assets;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG | Paint.LINEAR_TEXT_FLAG);
    private Bitmap mask;
    private Canvas canvas;

    private Glyphs() {
        paint.setHinting(Paint.HINTING_OFF);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    /** Each file holds its weights on one axis, except Special Elite, which has one weight. Blood asks only for what a file holds. */
    private static Typeface face(String family, int weight, boolean italic) {
        String key = family + weight + italic;
        Typeface known = FACES.get(key);
        if (known != null) return known;
        String path = "fonts/" + family.replace(" ", "") + (italic ? "-Italic" : "") + ".ttf";
        Typeface.Builder file = new Typeface.Builder(assets, path).setWeight(weight).setItalic(italic);
        if (!family.equals("Special Elite")) file.setFontVariationSettings("'wght' " + weight);
        Typeface made = file.build();
        if (made == null) throw new IllegalStateException(path);
        FACES.put(key, made);
        return made;
    }

    private void font(byte[] family, int weight, boolean italic, double size, double spacing) {
        paint.setTypeface(face(new String(family, StandardCharsets.UTF_8), weight, italic));
        paint.setTextSize((float) size);
        // Android counts letter spacing in units of the text size.
        paint.setLetterSpacing(size > 0 ? (float) (spacing / size) : 0);
    }

    static double width(byte[] family, int weight, boolean italic, double size, double spacing, byte[] text) {
        Glyphs g = HERE.get();
        g.font(family, weight, italic, size, spacing);
        return g.paint.measureText(new String(text, StandardCharsets.UTF_8));
    }

    static void begin(int w, int h) {
        Glyphs g = HERE.get();
        if (g.mask != null && g.mask.getWidth() == w && g.mask.getHeight() == h) {
            g.mask.eraseColor(0);
            return;
        }
        if (g.mask != null) g.mask.recycle();
        g.mask = null;
        g.mask = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8);
        g.canvas = new Canvas(g.mask);
    }

    static void line(byte[] family, int weight, boolean italic, double size, double spacing, byte[] text, double x, double y, double stroke) {
        Glyphs g = HERE.get();
        g.font(family, weight, italic, size, spacing);
        g.paint.setStyle(stroke > 0 ? Paint.Style.STROKE : Paint.Style.FILL);
        g.paint.setStrokeWidth((float) stroke);
        g.canvas.drawText(new String(text, StandardCharsets.UTF_8), (float) x, (float) y, g.paint);
    }

    static void take(ByteBuffer out) {
        Bitmap mask = HERE.get().mask;
        int w = mask.getWidth();
        if (mask.getRowBytes() == w && out.remaining() >= mask.getByteCount()) {
            mask.copyPixelsToBuffer(out);
            return;
        }
        ByteBuffer rows = ByteBuffer.allocate(mask.getByteCount());
        mask.copyPixelsToBuffer(rows);
        for (int y = 0; y < mask.getHeight() && out.remaining() >= w; y++) out.put(rows.array(), y * mask.getRowBytes(), w);
    }
}
