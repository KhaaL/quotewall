package app.quotewall;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.StandardOpenOption;
import org.json.JSONException;
import org.json.JSONObject;

/** One drawing session in Blood. Every thread has its own. */
final class Studio {
    private static final int TRAPPED = 5;
    private static final String[] LOAD_ERRORS = {"", "unsupported", "malformed", "too_large", "failed", "memory"};
    private static final ThreadLocal<Studio> HERE = ThreadLocal.withInitial(Studio::new);

    private long handle = open();
    private String loaded = "";

    static Studio here() { return HERE.get(); }

    static ByteBuffer map(File file) throws Failure {
        try (FileChannel in = FileChannel.open(file.toPath(), StandardOpenOption.READ)) {
            return in.map(FileChannel.MapMode.READ_ONLY, 0, in.size());
        } catch (IOException e) {
            throw new Failure("missing");
        }
    }

    /** `key` names the image and its size, so a repeated preview skips the decoder. Null clears the image. */
    void load(String key, File image, int side) throws Failure {
        if (key.equals(loaded)) return;
        loaded = "";
        check(load(handle, image == null ? null : map(image), side));
        loaded = key;
    }

    boolean has(String key) { return key.equals(loaded); }

    /** Draws a composition and returns the core's report. */
    String paint(String spec, int w, int h) throws Failure {
        int code = paint(handle, spec.getBytes(StandardCharsets.UTF_8), w, h);
        if (code == 6) throw new Failure("font");
        if (code != 0) {
            if (code == TRAPPED) reset();
            throw new Failure(code == 3 ? "too_large" : code == TRAPPED ? "memory" : "failed");
        }
        return new String(need(report(handle)), StandardCharsets.UTF_8);
    }

    /** The last render as RGBA behind `head`. */
    byte[] pixels(byte[] head) throws Failure { return need(pixels(handle, head)); }

    byte[] encode(String format, int quality) throws Failure {
        loaded = "";
        return need(encode(handle, format.equals("png") ? 1 : format.equals("webp") ? 2 : 0, quality));
    }

    byte[] thumb(File image, int side) throws Failure {
        byte[] out = thumb(handle, map(image), side);
        if (out == null) {
            reset();
            throw new Failure("malformed");
        }
        return out;
    }

    /** Reads an image header: mime, w and h. */
    JSONObject probe(File image) throws Failure {
        try {
            JSONObject p = new JSONObject(new String(need(probe(handle, map(image))), StandardCharsets.UTF_8));
            if (!p.optBoolean("ok")) throw new Failure(p.optString("error", "malformed"));
            return p;
        } catch (JSONException e) {
            throw new Failure("failed");
        }
    }

    /** RGBA of an image scaled to a box, in the layout of `POST_PICTURE`. */
    byte[] tile(String key, File image, int w, int h, boolean fill) throws Failure {
        long size = tile(handle, map(image), w, h, fill);
        if (size == 0) {
            reset();
            throw new Failure("malformed");
        }
        int tw = (int) (size >>> 32);
        int th = (int) size;
        return need(read(handle, (long) tw * th * 4, Engine.head(key, tw, th)));
    }

    private void check(int code) throws Failure {
        if (code == 0) return;
        if (code == TRAPPED) reset();
        throw new Failure(LOAD_ERRORS[code]);
    }

    private byte[] need(byte[] data) throws Failure {
        if (data != null) return data;
        reset();
        throw new Failure("memory");
    }

    /** A session that failed inside Blood cannot be used again. */
    private void reset() {
        close(handle);
        handle = open();
        loaded = "";
    }

    private static native long open();
    private static native void close(long h);
    private static native int load(long h, ByteBuffer image, int side);
    private static native int paint(long h, byte[] spec, int w, int high);
    private static native byte[] pixels(long h, byte[] head);
    private static native byte[] report(long h);
    private static native byte[] encode(long h, int format, int quality);
    private static native byte[] thumb(long h, ByteBuffer image, int side);
    private static native long tile(long h, ByteBuffer image, int w, int high, boolean fill);
    private static native byte[] read(long h, long len, byte[] head);
    private static native byte[] probe(long h, ByteBuffer image);
}
