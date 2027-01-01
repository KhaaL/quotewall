package app.quotewall.android;

import android.app.Activity;
import android.app.WallpaperManager;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.MediaStore;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;

/** Where finished files go. */
public final class Output {
    private Output() {}

    /** The screens this device lets the app change. Empty when it allows none. */
    public static String targets(Context app) {
        WallpaperManager manager = WallpaperManager.getInstance(app);
        return manager.isWallpaperSupported() && manager.isSetWallpaperAllowed() ? "home,lock,both" : "";
    }

    /** Images go to Pictures/QuoteWall, other files to Download/QuoteWall. Neither needs a permission. */
    public static Uri store(Context app, File file, String name, String type) throws IOException {
        boolean image = type.startsWith("image/");
        Uri table = image
                ? MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                : MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        ContentValues row = new ContentValues();
        row.put(MediaStore.MediaColumns.DISPLAY_NAME, name.replaceAll("[/\\\\\\p{Cntrl}]", "_"));
        row.put(MediaStore.MediaColumns.MIME_TYPE, type);
        row.put(MediaStore.MediaColumns.RELATIVE_PATH, (image ? "Pictures" : "Download") + "/QuoteWall");
        row.put(MediaStore.MediaColumns.IS_PENDING, 1);
        ContentResolver files = app.getContentResolver();
        Uri uri = files.insert(table, row);
        if (uri == null) throw new IOException("no entry");
        try (OutputStream out = files.openOutputStream(uri)) {
            if (out == null) throw new IOException("no stream");
            Files.copy(file.toPath(), out);
        } catch (IOException e) {
            files.delete(uri, null, null);
            throw e;
        }
        row.clear();
        row.put(MediaStore.MediaColumns.IS_PENDING, 0);
        files.update(uri, row, null, null);
        return uri;
    }

    /** Stores the image, then opens the share sheet with it. The credit goes along as text. */
    public static void share(Activity app, File file, String name, String type, String credit) throws IOException {
        Uri uri = store(app, file, name, type);
        Intent send = new Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(ClipData.newRawUri(null, uri));
        if (!credit.isEmpty()) send.putExtra(Intent.EXTRA_TEXT, credit);
        app.startActivity(Intent.createChooser(send, null));
    }

    /** Crops nothing itself: the system centers an image that has another shape than the screen. */
    public static void wallpaper(Context app, File file, String target) throws IOException {
        int which;
        if (target.equals("home")) which = WallpaperManager.FLAG_SYSTEM;
        else if (target.equals("lock")) which = WallpaperManager.FLAG_LOCK;
        else if (target.equals("both")) which = WallpaperManager.FLAG_SYSTEM | WallpaperManager.FLAG_LOCK;
        else throw new IOException("target " + target);
        try (InputStream in = new FileInputStream(file)) {
            if (WallpaperManager.getInstance(app).setStream(in, null, false, which) == 0) throw new IOException("refused");
        }
    }
}
