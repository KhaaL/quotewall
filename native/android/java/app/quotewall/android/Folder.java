package app.quotewall.android;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/** Folders the user chose, read through Android's document providers. No storage permission is needed. */
public final class Folder {
    private Folder() {}

    /** A file or a folder. `url` ends in `#` and the time of its last change, so a changed file counts as another one. */
    public static final class Item {
        /** Names it within the chosen folder. */
        public final String id;
        public final String url;
        public final String name;
        public final String type;
        public final long changed;

        public Item(String id, String url, String name, String type, long changed) {
            this.id = id;
            this.url = url + "#" + changed;
            this.name = name;
            this.type = type;
            this.changed = changed;
        }

        public boolean folder() { return type.equals("vnd.android.document/directory"); }
    }

    /** Keeps the access after a restart. */
    public static void hold(Context app, Uri tree) { app.getContentResolver().takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION); }

    public static void drop(Context app, String tree) {
        try {
            app.getContentResolver().releasePersistableUriPermission(Uri.parse(tree), Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException e) {
            android.util.Log.w("QuoteWall", "The folder was not held");
        }
    }

    public static String name(Context app, Uri tree) {
        Uri folder = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
        try (Cursor c = app.getContentResolver().query(folder, new String[] {Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && c.getString(0) != null) return c.getString(0);
        } catch (RuntimeException e) {
            android.util.Log.w("QuoteWall", "No folder name");
        }
        return "";
    }

    /** What lies directly in the folder `id`, or in the chosen folder itself when `id` is empty. */
    public static List<Item> list(Context app, String folder, String id) throws IOException {
        Uri tree = Uri.parse(folder);
        Uri inside = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id.isEmpty() ? DocumentsContract.getTreeDocumentId(tree) : id);
        String[] columns = {Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_LAST_MODIFIED};
        List<Item> out = new ArrayList<>();
        try (Cursor c = app.getContentResolver().query(inside, columns, null, null, null)) {
            if (c == null) throw new FileNotFoundException(folder);
            while (c.moveToNext()) {
                if (c.getString(0) == null) continue;
                String name = c.getString(1) == null ? "" : c.getString(1);
                String type = c.getString(2) == null ? "" : c.getString(2);
                out.add(new Item(c.getString(0), DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)).toString(), name, type, c.getLong(3)));
            }
        } catch (SecurityException | IllegalArgumentException e) {
            // The access was taken back, or the folder is gone.
            throw new FileNotFoundException(e.getMessage());
        }
        return out;
    }

    public static InputStream open(Context app, String url) throws IOException {
        int mark = url.lastIndexOf('#');
        ContentResolver files = app.getContentResolver();
        try {
            InputStream in = files.openInputStream(Uri.parse(mark < 0 ? url : url.substring(0, mark)));
            if (in == null) throw new FileNotFoundException(url);
            return in;
        } catch (SecurityException | IllegalArgumentException e) {
            throw new FileNotFoundException(e.getMessage());
        }
    }
}
