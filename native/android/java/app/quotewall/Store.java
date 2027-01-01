package app.quotewall;

import android.content.Context;
import android.net.Uri;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Iterator;
import java.util.Map;
import java.util.TreeMap;
import org.json.JSONException;
import org.json.JSONObject;

/** Files in the app's private folder: the core's documents, offline images and cached thumbnails. */
final class Store {
    private static final long CACHE_LIMIT = 80_000_000;
    private final File docs;
    private final File images;
    private final File thumbs;
    private final File temp;
    private final File root;

    Store(Context app) {
        root = app.getFilesDir();
        docs = folder(new File(root, "docs"));
        images = folder(new File(root, "images"));
        thumbs = folder(new File(app.getCacheDir(), "thumbs"));
        temp = folder(new File(app.getCacheDir(), "jobs"));
        // Parts left behind when the app was closed during a job.
        for (File f : list(temp)) f.delete();
    }

    private static File folder(File f) {
        f.mkdirs();
        return f;
    }

    private static File[] list(File folder) {
        File[] all = folder.listFiles();
        return all == null ? new File[0] : all;
    }

    // ---- Documents ----

    /**
     * Stores all of `values` or none. They first go into one file. A crash after that point is
     * repaired by the next `read`, a crash before it leaves the old documents.
     */
    synchronized void write(Map<String, String> values) throws IOException {
        replace(new File(root, "pending"), new JSONObject(values).toString());
        settle();
    }

    synchronized Map<String, String> read() throws IOException {
        settle();
        Map<String, String> out = new TreeMap<>();
        for (File f : list(docs)) if (!f.getName().endsWith(".new")) out.put(Uri.decode(f.getName()), text(f));
        return out;
    }

    private void settle() throws IOException {
        File pending = new File(root, "pending");
        if (!pending.exists()) return;
        try {
            JSONObject values = new JSONObject(text(pending));
            for (Iterator<String> keys = values.keys(); keys.hasNext(); ) {
                String key = keys.next();
                replace(new File(docs, Uri.encode(key)), values.getString(key));
            }
        } catch (JSONException e) {
            throw new IOException(e);
        }
        Files.deleteIfExists(pending.toPath());
    }

    private static String text(File f) throws IOException { return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); }

    private static void replace(File file, String text) throws IOException {
        File fresh = new File(file.getPath() + ".new");
        try (FileOutputStream out = new FileOutputStream(fresh)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        }
        Files.move(fresh.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    // ---- Images ----

    static String hex(byte[] data) {
        StringBuilder out = new StringBuilder();
        for (byte b : data) out.append(String.format("%02x", b & 255));
        return out.toString();
    }

    static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String name(String id) { return hex(sha256().digest(id.getBytes(StandardCharsets.UTF_8))); }

    File image(String id) { return new File(images, name(id)); }
    File thumb(String id) { return new File(images, name(id) + ".thumb"); }
    File cached(String url) { return new File(thumbs, name(url)); }

    File temp() throws IOException { return File.createTempFile("job-", null, temp); }

    /** Takes over the file `from`. */
    void put(String id, File from, byte[] small) throws IOException {
        Files.write(thumb(id).toPath(), small);
        Files.move(from.toPath(), image(id).toPath(), StandardCopyOption.REPLACE_EXISTING);
    }

    void drop(String id) {
        image(id).delete();
        thumb(id).delete();
    }

    void clearCache() { for (File f : list(thumbs)) f.delete(); }

    /** Deletes the thumbnails that were used least recently until the rest fits. */
    void trimCache() {
        File[] all = list(thumbs);
        long size = 0;
        for (File f : all) size += f.length();
        if (size <= CACHE_LIMIT) return;
        Arrays.sort(all, Comparator.comparingLong(File::lastModified));
        for (File f : all) {
            if (size <= CACHE_LIMIT * 3 / 4) return;
            size -= f.length();
            f.delete();
        }
    }

    long free() { return root.getUsableSpace(); }
}
