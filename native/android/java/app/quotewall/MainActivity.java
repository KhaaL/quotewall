package app.quotewall;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Point;
import android.graphics.Rect;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.View;
import android.view.WindowInsetsController;
import app.quotewall.android.Folder;
import org.bloodlang.ui.BloodView;

/** Holds the view that Blood draws into, and what Android offers to activities only. */
public final class MainActivity extends Activity {
    private static final int PICK_TEXT = 1;
    private static final int PICK_IMAGE = 2;
    private static final int PICK_FOLDER = 3;

    static { System.loadLibrary("app"); }

    private Engine engine;
    private BloodView view;
    private String asked = "";
    private ConnectivityManager.NetworkCallback watcher;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) asked = state.getString("asked", "");
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        // Blood draws behind the system bars and keeps its content clear of them.
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
        view = new BloodView(this);
        engine = new Engine(this, view);
        setContentView(view);
        bars(night());
        watcher = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(Network network) { engine.send(Engine.event("net", "", "true")); }

            @Override
            public void onLost(Network network) { engine.send(Engine.event("net", "", "false")); }
        };
        getSystemService(ConnectivityManager.class).registerDefaultNetworkCallback(watcher);
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("asked", asked);
    }

    @Override
    protected void onStop() {
        engine.pause();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        getSystemService(ConnectivityManager.class).unregisterNetworkCallback(watcher);
        engine.close();
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        engine.phone();
    }

    boolean night() { return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES; }

    float density() { return getResources().getDisplayMetrics().density; }

    boolean online() {
        ConnectivityManager net = getSystemService(ConnectivityManager.class);
        NetworkCapabilities now = net.getNetworkCapabilities(net.getActiveNetwork());
        return now != null && now.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
    }

    /** The whole screen in pixels, bars included, in portrait order. */
    int[] screen() {
        int w;
        int h;
        if (Build.VERSION.SDK_INT >= 30) {
            Rect r = getWindowManager().getMaximumWindowMetrics().getBounds();
            w = r.width();
            h = r.height();
        } else {
            Point p = new Point();
            getWindowManager().getDefaultDisplay().getRealSize(p);
            w = p.x;
            h = p.y;
        }
        return new int[] {Math.min(w, h), Math.max(w, h)};
    }

    /** Dark icons on light pages and light icons on dark ones. */
    void bars(boolean dark) {
        view.setBackgroundColor(Color.TRANSPARENT);
        getWindow().getDecorView().setBackgroundColor(Color.parseColor(dark ? "#101514" : "#f2f4f3"));
        view.setDarkStatusBarIcons(!dark);
        if (Build.VERSION.SDK_INT >= 30) {
            int light = WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) c.setSystemBarsAppearance(dark ? 0 : light, light);
        } else {
            View frame = getWindow().getDecorView();
            int flag = View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            frame.setSystemUiVisibility(dark ? frame.getSystemUiVisibility() & ~flag : frame.getSystemUiVisibility() | flag);
        }
    }

    void outside(Uri url) {
        if (!"https".equals(url.getScheme())) return;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, url).addCategory(Intent.CATEGORY_BROWSABLE));
        } catch (ActivityNotFoundException e) {
            android.util.Log.w("QuoteWall", "No browser");
        }
    }

    /** Android has no type for some of the text formats, so only images are filtered. */
    void pick(String id, boolean image) {
        asked = id;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(image ? "image/*" : "*/*");
        try {
            startActivityForResult(intent, image ? PICK_IMAGE : PICK_TEXT);
        } catch (ActivityNotFoundException e) {
            engine.send(Engine.event("file_err", "", "failed"));
        }
    }

    /** A file inside the APK. */
    java.io.InputStream asset(String name) throws java.io.IOException { return getAssets().open(name); }

    void pickFolder() {
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION), PICK_FOLDER);
        } catch (ActivityNotFoundException e) {
            engine.send(Engine.event("file_err", "", "failed"));
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        if (request == PICK_FOLDER) {
            Uri tree = data.getData();
            try {
                Folder.hold(this, tree);
                engine.send(Engine.with(Engine.event("folder", "", tree.toString()), "name", Folder.name(this, tree)));
            } catch (SecurityException e) {
                android.util.Log.e("QuoteWall", "folder", e);
                engine.send(Engine.event("file_err", "", "failed"));
            }
            return;
        }
        engine.picked(asked, request == PICK_IMAGE, data.getData(), nameOf(data.getData()));
    }

    private String nameOf(Uri file) {
        try (Cursor c = getContentResolver().query(file, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && c.getString(0) != null) return c.getString(0);
        } catch (RuntimeException e) {
            android.util.Log.w("QuoteWall", "No file name");
        }
        return "file";
    }
}
