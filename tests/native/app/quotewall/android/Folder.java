package app.quotewall.android;
import android.content.Context;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
/** Reads a folder of this computer in place of one that Android hands over. */
public final class Folder {
    public static final class Item {
        public final String id, url, name, type;
        public final long changed;
        public Item(String id, String url, String name, String type, long changed) { this.id = id; this.url = url + "#" + changed; this.name = name; this.type = type; this.changed = changed; }
        public boolean folder() { return type.equals("vnd.android.document/directory"); }
    }
    /** `content://tree` is this folder. */
    public static File root;
    public static final List<String> OPENED = new java.util.concurrent.CopyOnWriteArrayList<>();
    public static volatile String dropped = "";
    public static void drop(Context app, String tree) { dropped = tree; }
    public static List<Item> list(Context app, String tree, String id) throws IOException {
        File[] files = new File(root, id).listFiles();
        if (files == null) throw new java.io.FileNotFoundException(tree);
        List<Item> out = new ArrayList<>();
        for (File f : files) {
            String n = f.getName();
            String at = id.isEmpty() ? n : id + "/" + n;
            String type = f.isDirectory() ? "vnd.android.document/directory" : n.endsWith(".jpg") ? "image/jpeg" : n.endsWith(".png") ? "image/png" : n.endsWith(".heic") ? "image/heic" : "text/plain";
            out.add(new Item(at, "content://tree/" + at, n, type, f.lastModified()));
        }
        return out;
    }
    public static InputStream open(Context app, String url) throws IOException {
        OPENED.add(url);
        return new FileInputStream(new File(root, url.substring("content://tree/".length(), url.lastIndexOf('#'))));
    }
}
