package app.quotewall;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;
import app.quotewall.android.Folder;
import app.quotewall.android.Output;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.bloodlang.ui.BloodView;

/** Carries out the commands of the Blood core (`Cmd` in core/app/state.blood, `Want` in native/ui/model.blood). */
final class Engine {
    static final String VERSION = "0.20.0";
    // Codes shared with native/android/main.blood.
    private static final int POST_EVENT = 1;
    private static final int POST_PICTURE = 2;
    private static final int POST_NO_PICTURE = 3;
    private static final int POST_PHONE = 4;
    private static final long MAX_SOURCE = 80_000_000;
    /** For an original that stands in for a missing thumbnail. */
    private static final long MAX_OTHER = 25_000_000;
    private static final long MAX_TEXT = 20_000_000;
    private static final int PREVIEW_SOURCE_SIDE = 1600;
    private static final int THUMB_SIDE = 480;
    private static final int DRAWING_SOURCE_SIDE = 800;
    /** The images of one folder that the core accepts. */
    private static final int MAX_FOLDER = 5000;
    /** Enough of a photo to hold its size and rotation. */
    private static final int HEAD = 128 * 1024;
    private static final Set<String> READABLE = new HashSet<>(Arrays.asList("image/jpeg", "image/png", "image/webp"));

    private static volatile Engine current;

    private final MainActivity app;
    private final BloodView view;
    private final Store store;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ScheduledExecutorService docs = Executors.newSingleThreadScheduledExecutor();
    private final ExecutorService net = Executors.newCachedThreadPool();
    private final ExecutorService painter = Executors.newSingleThreadExecutor();
    /** Two at a time, because image servers limit bursts. */
    private final ExecutorService pictures = Executors.newFixedThreadPool(2);
    private final ExecutorService jobs = Executors.newSingleThreadExecutor();
    private final ExecutorService folders = Executors.newSingleThreadExecutor();
    private final Map<String, Net.Stop> requests = new ConcurrentHashMap<>();
    private final AtomicReference<JSONObject> preview = new AtomicReference<>();
    /** Used on the `docs` thread only. */
    private Map<String, String> unsaved = new HashMap<>();
    private Future<?> flushing;

    Engine(MainActivity app, BloodView view) {
        this.app = app;
        this.view = view;
        store = new Store(app);
        Glyphs.assets = app.getAssets();
        current = this;
        docs.execute(store::trimCache);
    }

    /** Called by Blood on the view's thread with a JSON list of commands. */
    static void run(byte[] json) throws JSONException {
        Engine e = current;
        if (e == null) return;
        JSONArray list = new JSONArray(new String(json, StandardCharsets.UTF_8));
        Map<String, String> save = new HashMap<>();
        for (int i = 0; i < list.length(); i++) {
            // A command without values is only its name.
            JSONObject item = list.optJSONObject(i);
            String name = item == null ? list.getString(i) : item.keys().next();
            JSONObject c = item == null ? new JSONObject() : item.getJSONObject(name);
            if (name.equals("Save")) save.put(c.getString("key"), c.getString("value"));
            else e.take(name, c);
        }
        if (!save.isEmpty()) e.save(save);
    }

    private void take(String name, JSONObject c) throws JSONException {
        switch (name) {
            case "Ready": docs.execute(this::boot); break;
            case "Http": http(c); break;
            case "Cancel": {
                Net.Stop stop = requests.remove(c.getString("id"));
                if (stop != null) net.execute(stop::stop);
                break;
            }
            case "Download": jobs.execute(() -> download(c)); break;
            case "DropImages": {
                JSONArray ids = c.getJSONArray("ids");
                docs.execute(() -> { for (int i = 0; i < ids.length(); i++) store.drop(ids.optString(i)); });
                break;
            }
            case "ClearCache": docs.execute(store::clearCache); break;
            case "Render":
                // Only the newest request waits.
                preview.set(c);
                painter.execute(this::paint);
                break;
            case "Export": jobs.execute(() -> export(c)); break;
            case "SaveText": jobs.execute(() -> saveText(c.optString("name"), c.optString("mime"), c.optString("text").getBytes(StandardCharsets.UTF_8))); break;
            case "Licenses": jobs.execute(this::licenses); break;
            case "Pick": main.post(() -> app.pick(c.optString("id"), c.optBoolean("image"))); break;
            case "PickFolder": main.post(app::pickFolder); break;
            case "ScanFolder": folders.execute(() -> scan(c)); break;
            case "DropFolder": folders.execute(() -> Folder.drop(app, c.optString("url"))); break;
            case "CopyText": {
                ClipData clip = ClipData.newPlainText("QuoteWall", c.getString("text"));
                main.post(() -> app.getSystemService(ClipboardManager.class).setPrimaryClip(clip));
                break;
            }
            case "Timer": main.postDelayed(() -> send(event("timer", c.optString("id"), "")), c.getLong("ms")); break;
            case "Picture": pictures.execute(() -> picture(c)); break;
            case "Drawing": pictures.execute(() -> drawing(c)); break;
            case "Link": main.post(() -> app.outside(Uri.parse(c.optString("url")))); break;
            case "Bars": main.post(() -> app.bars(c.optBoolean("dark"))); break;
            default: Log.w("QuoteWall", "Unknown command " + name);
        }
    }

    // ---- Answers ----

    static JSONObject event(String act, String id, String value) {
        JSONObject e = new JSONObject();
        put(e, "act", act);
        put(e, "id", id);
        put(e, "value", value);
        return e;
    }

    private static void put(JSONObject o, String key, Object value) {
        try {
            o.put(key, value);
        } catch (JSONException e) {
            throw new IllegalArgumentException(key, e);
        }
    }

    /** Adds the pairs `key, value, key, value` to an event. */
    static JSONObject with(JSONObject event, Object... pairs) {
        JSONArray fields = event.optJSONArray("fields");
        if (fields == null) put(event, "fields", fields = new JSONArray());
        for (int i = 0; i < pairs.length; i += 2) {
            JSONObject pair = new JSONObject();
            put(pair, "k", pairs[i]);
            put(pair, "v", String.valueOf(pairs[i + 1]));
            fields.put(pair);
        }
        return event;
    }

    private static JSONObject count(JSONObject event, long n) {
        put(event, "n", n);
        return event;
    }

    void send(JSONObject event) { view.postEvent(POST_EVENT, event.toString().getBytes(StandardCharsets.UTF_8)); }

    void phone() {
        JSONObject p = new JSONObject();
        put(p, "night", app.night());
        put(p, "density", app.density());
        view.postEvent(POST_PHONE, p.toString().getBytes(StandardCharsets.UTF_8));
    }

    /** The start of a picture message: key length, key, width, height. */
    static byte[] head(String key, int w, int h) {
        byte[] k = key.getBytes(StandardCharsets.UTF_8);
        return ByteBuffer.allocate(12 + k.length).order(ByteOrder.LITTLE_ENDIAN).putInt(k.length).put(k).putInt(w).putInt(h).array();
    }

    private static Failure cause(Throwable e) {
        if (e instanceof Failure) return (Failure) e;
        if (e instanceof FileNotFoundException) return new Failure("missing");
        Log.e("QuoteWall", "job", e);
        return new Failure(e instanceof OutOfMemoryError ? "memory" : "failed");
    }

    // ---- Documents ----

    private void boot() {
        phone();
        JSONObject e = event("boot", "", "");
        try {
            for (Map.Entry<String, String> d : store.read().entrySet()) with(e, d.getKey(), d.getValue());
        } catch (IOException x) {
            // Starting empty would overwrite the user's data with the next save.
            Log.e("QuoteWall", "read", x);
            main.post(() -> Toast.makeText(app, "QuoteWall could not read its data. Restart the phone and try again.", Toast.LENGTH_LONG).show());
            return;
        }
        for (String name : new String[] {"classics", "wallpapers"}) {
            ByteArrayOutputStream text = new ByteArrayOutputStream();
            try (InputStream in = app.asset(name + ".json")) {
                copy(in, text, MAX_TEXT, null);
            } catch (IOException | Failure x) {
                // The user's own data still opens.
                Log.e("QuoteWall", "included " + name, x);
                text.reset();
            }
            with(e, name, new String(text.toByteArray(), StandardCharsets.UTF_8));
        }
        int[] screen = app.screen();
        send(with(e, "share", true, "targets", Output.targets(app), "online", app.online(), "screen_w", screen[0], "screen_h", screen[1]));
    }

    /** Editor changes arrive on each slider step, so an event that saves only the editor waits briefly for the next one. */
    private void save(Map<String, String> values) {
        boolean soon = values.size() > 1 || !values.containsKey("editor");
        docs.execute(() -> {
            unsaved.putAll(values);
            if (flushing != null) flushing.cancel(false);
            if (soon) flush();
            else flushing = docs.schedule(this::flush, 200, TimeUnit.MILLISECONDS);
        });
    }

    /** Runs on the `docs` thread. Values of a failed attempt are written with the next one. */
    private void flush() {
        if (unsaved.isEmpty()) return;
        try {
            store.write(unsaved);
            unsaved = new HashMap<>();
        } catch (IOException e) {
            Log.e("QuoteWall", "save", e);
            send(event("save_err", "", store.free() < 1_000_000 ? "storage is full" : "Android refused"));
        }
    }

    /** Writes what is waiting before Android may end the app. */
    void pause() {
        try {
            docs.submit(this::flush).get(2, TimeUnit.SECONDS);
        } catch (Exception e) {
            Log.e("QuoteWall", "pause", e);
        }
    }

    void close() {
        if (current == this) current = null;
        main.removeCallbacksAndMessages(null);
        for (Net.Stop s : requests.values()) net.execute(s::stop);
        for (ExecutorService e : new ExecutorService[] {docs, net, painter, pictures, jobs, folders}) e.shutdown();
    }

    // ---- Network ----

    private void http(JSONObject c) throws JSONException {
        String id = c.getString("id");
        String url = c.getString("url");
        long delay = c.getLong("delay_ms");
        int timeout = c.getInt("timeout_ms");
        long max = c.getLong("max_bytes");
        Net.Stop stop = new Net.Stop();
        Net.Stop old = requests.put(id, stop);
        net.execute(() -> {
            if (old != null) old.stop();
            try {
                if (delay > 0) Thread.sleep(delay);
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                Net.fetch(url, max, timeout, "application/json", out, stop);
                if (!stop.stopped()) send(event("http_ok", id, new String(out.toByteArray(), StandardCharsets.UTF_8)));
            } catch (Exception | OutOfMemoryError e) {
                Failure f = cause(e);
                if (!stop.stopped()) send(with(count(event("http_err", id, f.code), f.status), "retry", f.retry));
            } finally {
                requests.remove(id, stop);
            }
        });
    }

    // ---- Images ----

    /** Tries the address of a picture, then its other address. The first failure is the one reported. */
    private void picture(JSONObject c) {
        String key = c.optString("key");
        String alt = c.optString("alt");
        Failure first;
        Failure second = null;
        try {
            picture(c, c.optString("url"), MAX_SOURCE, alt.isEmpty());
            return;
        } catch (Exception | OutOfMemoryError e) {
            first = cause(e);
        }
        if (!alt.isEmpty()) {
            try {
                picture(c, alt, MAX_OTHER, true);
                return;
            } catch (Exception | OutOfMemoryError e) {
                second = cause(e);
            }
        }
        String why = reason(first) + (second == null ? "" : ", " + Net.host(alt) + " " + reason(second));
        Log.w("QuoteWall", "picture " + c.optString("url") + ": " + why);
        view.postEvent(POST_NO_PICTURE, (key + "\n" + why).getBytes(StandardCharsets.UTF_8));
    }

    /** A picture in a folder or in the app. The grid keeps a small copy in `small`, because reading a photo again takes long. */
    private void local(JSONObject c, String url, File small) throws Failure, IOException {
        Studio studio = Studio.here();
        String key = c.optString("key");
        File part = store.temp();
        try {
            if (small == null || !small.exists()) fetch(url, MAX_SOURCE, true, part);
            if (small != null && !small.exists()) {
                byte[] made = studio.thumb(part, THUMB_SIDE);
                Files.write(part.toPath(), made);
                Files.move(part.toPath(), small.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } else if (small != null) {
                small.setLastModified(System.currentTimeMillis());
            }
            view.postEvent(POST_PICTURE, studio.tile(key, small == null ? part : small, c.optInt("w"), c.optInt("h"), small != null));
        } finally {
            part.delete();
        }
    }

    /** An image inside the app. core/domain/wallpaper.blood makes these addresses. */
    private static boolean builtIn(String url) { return url.startsWith("app:wallpapers/"); }

    /** Copies an image from a server, from a folder of the phone or from the app into `to`. */
    private void fetch(String url, long max, boolean patient, File to) throws Failure, IOException {
        if (!builtIn(url) && !url.startsWith("content:")) {
            Net.image(url, max, patient, to);
            return;
        }
        try (InputStream in = builtIn(url) ? app.asset(url.substring("app:".length())) : Folder.open(app, url); OutputStream out = new FileOutputStream(to)) { copy(in, out, max, null); }
    }

    private static String reason(Failure e) { return e.status > 0 ? "error " + e.status : e.code; }

    private void picture(JSONObject c, String url, long max, boolean patient) throws Failure, IOException {
        String id = c.optString("id");
        boolean fill = c.optBoolean("fill");
        boolean offline = c.optBoolean("offline");
        File file = store.cached(url);
        if (!offline && (builtIn(url) || url.startsWith("content:"))) {
            local(c, url, fill ? file : null);
            return;
        }
        if (offline) {
            file = fill ? store.thumb(id) : store.image(id);
        } else if (file.exists()) {
            file.setLastModified(System.currentTimeMillis());
        } else {
            File part = store.temp();
            try {
                Net.image(url, max, patient, part);
                Files.move(part.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } finally {
                part.delete();
            }
        }
        byte[] pixels;
        try {
            pixels = Studio.here().tile(c.optString("key"), file, c.optInt("w"), c.optInt("h"), fill);
        } catch (Failure e) {
            // The next try should ask the server again.
            if (!offline) file.delete();
            throw e;
        }
        view.postEvent(POST_PICTURE, pixels);
    }

    /** Loads the image a composition names. Drops `key` from the studio's cache when the source changes. */
    private void source(Studio studio, JSONObject src, int side) throws Failure, IOException {
        String id = src.optString("id");
        String url = src.optString("url");
        String key = src + " " + side;
        if (studio.has(key)) return;
        if (id.isEmpty() && url.isEmpty()) {
            studio.load(key, null, side);
            return;
        }
        File stored = store.image(id);
        if (src.optBoolean("offline") && stored.exists()) {
            studio.load(key, stored, side);
            return;
        }
        if (url.isEmpty()) throw new Failure("missing");
        File part = store.temp();
        try {
            fetch(url, MAX_SOURCE, true, part);
            studio.load(key, part, side);
        } finally {
            part.delete();
        }
    }

    private void paint() {
        JSONObject c = preview.getAndSet(null);
        if (c == null) return;
        int seq = c.optInt("seq");
        try {
            Studio studio = Studio.here();
            int w = c.getInt("w");
            int h = c.getInt("h");
            source(studio, c.getJSONObject("src"), PREVIEW_SOURCE_SIDE);
            String report = studio.paint(c.getString("spec"), w, h);
            view.postEvent(POST_PICTURE, studio.pixels(head("preview", w, h)));
            send(count(event("rendered", "", report), seq));
        } catch (Exception | OutOfMemoryError e) {
            send(count(event("render_err", "", cause(e).code), seq));
        }
    }

    /** A saved composition, drawn small. */
    private void drawing(JSONObject c) {
        String key = c.optString("key");
        try {
            Studio studio = Studio.here();
            int w = c.getInt("w");
            int h = c.getInt("h");
            source(studio, c.getJSONObject("src"), DRAWING_SOURCE_SIDE);
            studio.paint(c.getString("spec"), w, h);
            view.postEvent(POST_PICTURE, studio.pixels(head(key, w, h)));
        } catch (Exception | OutOfMemoryError e) {
            view.postEvent(POST_NO_PICTURE, (key + "\n" + reason(cause(e))).getBytes(StandardCharsets.UTF_8));
        }
    }

    /** Checks an image and makes its thumbnail before anything is stored. */
    private JSONObject adopt(String id, File file) throws Failure {
        Studio studio = Studio.here();
        JSONObject probe = studio.probe(file);
        byte[] small = studio.thumb(file, THUMB_SIDE);
        try {
            store.put(id, file, small);
        } catch (IOException e) {
            throw new Failure("quota");
        }
        return probe;
    }

    private void download(JSONObject c) {
        String id = c.optString("id");
        File part = null;
        try {
            part = store.temp();
            fetch(c.getString("url"), c.getLong("max_bytes"), true, part);
            long size = part.length();
            JSONObject p = adopt(id, part);
            send(with(count(event("dl_ok", id, ""), size), "w", p.optInt("w"), "h", p.optInt("h"), "mime", p.optString("mime")));
        } catch (Exception | OutOfMemoryError e) {
            Failure f = cause(e);
            send(count(event("dl_err", id, f.code), f.status));
        } finally {
            if (part != null) part.delete();
        }
    }

    // ---- Folders ----

    private void scan(JSONObject c) {
        String id = c.optString("id");
        try {
            Map<String, String> known = new HashMap<>();
            JSONArray sizes = c.getJSONArray("known");
            for (int i = 0; i < sizes.length(); i++) known.put(sizes.getJSONObject(i).getString("k"), sizes.getJSONObject(i).getString("v"));
            List<Folder.Item> all = files(c.getString("url"));
            all.sort((a, b) -> a.changed == b.changed ? a.name.compareTo(b.name) : Long.compare(b.changed, a.changed));
            JSONArray images = new JSONArray();
            int left = 0;
            for (Folder.Item f : all) {
                if (current != this) return;
                if (!f.type.startsWith("image/")) continue;
                String size = !READABLE.contains(f.type) || images.length() >= MAX_FOLDER ? null : known.containsKey(f.url) ? known.get(f.url) : size(f.url);
                if (size == null) {
                    left++;
                    continue;
                }
                String[] s = size.split(" ");
                images.put(new JSONObject().put("url", f.url).put("name", f.name).put("w", Integer.parseInt(s[0])).put("h", Integer.parseInt(s[1])).put("mime", s[2]));
            }
            send(event("folder_ok", id, new JSONObject().put("images", images).put("left", left).toString()));
        } catch (Exception | OutOfMemoryError e) {
            send(event("folder_err", id, cause(e).code));
        }
    }

    /** Files of the chosen folder and of all folders inside it. Hidden ones, such as `.thumbnails` and `.trashed-1.jpg`, are left out. */
    private List<Folder.Item> files(String tree) throws IOException {
        List<Folder.Item> out = new ArrayList<>();
        ArrayDeque<String> open = new ArrayDeque<>();
        Set<String> seen = new HashSet<>();
        open.add("");
        while (!open.isEmpty() && current == this) {
            String id = open.remove();
            List<Folder.Item> inside;
            try {
                inside = Folder.list(app, tree, id);
            } catch (FileNotFoundException e) {
                // An inner folder can be deleted or locked while the others are fine.
                if (id.isEmpty()) throw e;
                continue;
            }
            for (Folder.Item f : inside) {
                if (f.name.startsWith(".")) continue;
                if (!f.folder()) out.add(f);
                else if (seen.add(f.id)) open.add(f.id);
            }
        }
        return out;
    }

    /** `width height mime` of an image in a folder, or null when Blood cannot read it. */
    private String size(String url) throws IOException {
        File part = store.temp();
        try {
            for (long max : new long[] {HEAD, MAX_SOURCE}) {
                try (InputStream in = Folder.open(app, url); OutputStream out = new FileOutputStream(part)) {
                    byte[] block = new byte[64 * 1024];
                    long size = 0;
                    for (int n; size < max && (n = in.read(block)) >= 0; size += n) out.write(block, 0, n);
                }
                try {
                    JSONObject p = Studio.here().probe(part);
                    return p.getInt("w") + " " + p.getInt("h") + " " + p.getString("mime");
                } catch (Failure | JSONException e) {
                    // The header can lie further into the file. The second round reads all of it.
                }
            }
            return null;
        } catch (FileNotFoundException e) {
            return null;
        } finally {
            part.delete();
        }
    }

    // ---- Files ----

    private void export(JSONObject c) {
        String name = c.optString("name");
        String to = c.optString("to");
        String credit = c.optString("credit");
        String format = c.optString("format");
        String type = "image/" + (format.equals("png") || format.equals("webp") ? format : "jpeg");
        File out = null;
        try {
            Studio studio = Studio.here();
            send(event("export_stage", "", "Loading image"));
            source(studio, c.getJSONObject("src"), 0);
            send(event("export_stage", "", "Drawing"));
            studio.paint(c.getString("spec"), 0, 0);
            send(event("export_stage", "", "Encoding"));
            byte[] image = studio.encode(format, c.getInt("quality"));
            out = store.temp();
            Files.write(out.toPath(), image);
            if (to.equals("share")) {
                hand("saving", out, f -> Output.share(app, f, name, type, credit));
            } else if (to.equals("file")) {
                hand("saving", out, f -> Output.store(app, f, name, type));
                if (!credit.isEmpty()) {
                    Files.write(out.toPath(), credit.getBytes(StandardCharsets.UTF_8));
                    hand("saving", out, f -> Output.store(app, f, name + ".credit.txt", "text/plain"));
                }
            } else {
                hand("wallpaper", out, f -> Output.wallpaper(app, f, to));
            }
            send(count(event("export_ok", name, to), image.length));
        } catch (Exception | OutOfMemoryError e) {
            send(event("export_err", "", cause(e).code));
        } finally {
            if (out != null) out.delete();
        }
    }

    private interface Delivery { void run(File file) throws Exception; }

    private static void hand(String failure, File file, Delivery job) throws Failure {
        try {
            job.run(file);
        } catch (Exception e) {
            Log.e("QuoteWall", failure, e);
            throw new Failure(failure);
        }
    }

    private void saveText(String name, String type, byte[] text) {
        File out = null;
        try {
            out = store.temp();
            Files.write(out.toPath(), text);
            Output.store(app, out, name, type);
            main.post(() -> Toast.makeText(app, "Saved in Download/QuoteWall", Toast.LENGTH_LONG).show());
        } catch (IOException | RuntimeException e) {
            Log.e("QuoteWall", "text", e);
            send(event("file_err", "", "saving"));
        } finally {
            if (out != null) out.delete();
        }
    }

    private void licenses() {
        ByteArrayOutputStream text = new ByteArrayOutputStream();
        try (InputStream in = app.asset("licenses.txt")) {
            copy(in, text, MAX_TEXT, null);
        } catch (IOException | Failure e) {
            throw new IllegalStateException(e);
        }
        saveText("quotewall-licenses.txt", "text/plain", text.toByteArray());
    }

    private static long copy(InputStream in, OutputStream out, long max, MessageDigest digest) throws IOException, Failure {
        byte[] part = new byte[64 * 1024];
        long size = 0;
        for (int n; (n = in.read(part)) >= 0; ) {
            size += n;
            if (size > max) throw new Failure("too_large");
            if (digest != null) digest.update(part, 0, n);
            out.write(part, 0, n);
        }
        return size;
    }

    /** The user chose a file in Android's picker. */
    void picked(String id, boolean image, Uri file, String name) {
        jobs.execute(() -> {
            File part = null;
            try (InputStream in = app.getContentResolver().openInputStream(file)) {
                if (in == null) throw new Failure("missing");
                if (!image) {
                    ByteArrayOutputStream text = new ByteArrayOutputStream();
                    copy(in, text, MAX_TEXT, null);
                    send(with(event("file_text", id, new String(text.toByteArray(), StandardCharsets.UTF_8)), "name", name));
                    return;
                }
                part = store.temp();
                MessageDigest digest = Store.sha256();
                long size;
                try (OutputStream out = new FileOutputStream(part)) { size = copy(in, out, MAX_SOURCE, digest); }
                String key = "local:" + Store.hex(digest.digest());
                JSONObject p = adopt(key, part);
                send(with(count(event("file_image", key, ""), size), "name", name, "w", p.optInt("w"), "h", p.optInt("h"), "mime", p.optString("mime")));
            } catch (Exception | OutOfMemoryError e) {
                send(event("file_err", "", cause(e).code));
            } finally {
                if (part != null) part.delete();
            }
        });
    }
}
