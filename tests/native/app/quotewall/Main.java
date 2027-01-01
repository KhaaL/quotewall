package app.quotewall;

import app.quotewall.android.Folder;
import app.quotewall.android.Output;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileInputStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.security.KeyStore;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import org.bloodlang.ui.BloodView;
import org.bloodlang.ui.BloodView.Node;

/**
 * Runs the app's own Java engine and Blood code on a desktop Java VM. Presses go through the
 * screen reader tree. The view, the glyph painter and the gallery are stand-ins.
 * Arguments: library, work folder, samples folder, fonts folder, key store.
 */
public final class Main {
    private static BloodView view;
    private static Engine engine;
    private static MainActivity app;
    private static int passed;

    private static void check(String what, boolean ok) {
        if (!ok) {
            System.out.println("FAILED " + what);
            for (Node n : view.look()) System.out.println("  " + n);
            System.exit(1);
        }
        System.out.println("ok " + what);
        passed++;
    }

    private static Node find(String label) {
        for (Node n : view.look()) if (n.label.equals(label) || n.label.startsWith(label + ",")) return n;
        return null;
    }

    private static boolean shows(String text) {
        for (Node n : view.look()) if (n.label.contains(text) || n.value.contains(text)) return true;
        return false;
    }

    private static void press(String label) {
        until("shows " + label, () -> find(label) != null);
        view.press(find(label));
    }

    private static void write(String label, String text) {
        for (Node n : view.look()) if (n.role == 8 && n.label.equals(label)) { view.write(n, text); return; }
        check("field " + label, false);
    }

    /** `EV_EDIT` as BloodEditor sends it. */
    private static void type(byte[] state, String text) {
        byte[] body = text.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] data = java.util.Arrays.copyOf(state, 16 + body.length);
        System.arraycopy(body, 0, data, 16, body.length);
        view.send(260, 0, body.length, body.length, data);
    }

    private static void until(String what, BooleanSupplier done) {
        long end = System.nanoTime() + 20_000_000_000L;
        while (!done.getAsBoolean()) {
            if (System.nanoTime() > end) check(what, false);
            try { Thread.sleep(20); } catch (InterruptedException e) { throw new IllegalStateException(e); }
        }
    }

    /** Average colors of a `POST_PICTURE` array over a grid of `n` by `n` cells. */
    private static double[] cells(byte[] data, int n) {
        java.nio.ByteBuffer d = java.nio.ByteBuffer.wrap(data).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        int at = 4 + d.getInt(0);
        int w = d.getInt(at), h = d.getInt(at + 4);
        double[] sum = new double[n * n * 3];
        int[] count = new int[n * n];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int cell = y * n / h * n + x * n / w;
            count[cell]++;
            for (int c = 0; c < 3; c++) sum[cell * 3 + c] += data[at + 8 + (y * w + x) * 4 + c] & 255;
        }
        for (int i = 0; i < sum.length; i++) sum[i] /= count[i / 3];
        return sum;
    }

    private static int wide(byte[] data) {
        java.nio.ByteBuffer d = java.nio.ByteBuffer.wrap(data).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        return d.getInt(4 + d.getInt(0));
    }

    /** Whether the top of a drawing is light and more red than blue, as in the sample "Paper waves". */
    private static boolean warm(byte[] data) {
        double[] top = cells(data, 4);
        return top[0] > 120 && top[0] > top[2] + 15;
    }

    private static double difference(double[] a, double[] b) {
        double sum = 0;
        for (int i = 0; i < a.length; i++) sum += Math.abs(a[i] - b[i]);
        return sum / a.length;
    }

    /** Exports the current composition and returns the file. */
    private static File export(String format, String size) {
        engine.send(Engine.event("size", "", size));
        engine.send(Engine.event("format", "", format));
        String shape = size;
        until("a preview of " + size, () -> {
            byte[] p = view.pictures.get("preview");
            java.nio.ByteBuffer d = java.nio.ByteBuffer.wrap(p).order(java.nio.ByteOrder.LITTLE_ENDIAN);
            String[] s = shape.split("x");
            return Math.abs(d.getInt(11) / (double) d.getInt(15) - Double.parseDouble(s[0]) / Double.parseDouble(s[1])) < 0.01;
        });
        settle();
        int before = Output.LOG.size();
        engine.send(Engine.event("export", "", "file"));
        until("the " + format + " file", () -> Output.LOG.stream().skip(before).anyMatch(l -> l.startsWith("store image/")));
        String line = Output.LOG.stream().skip(before).filter(l -> l.startsWith("store image/")).findFirst().get();
        check("the " + format + " export has its type", line.startsWith("store image/" + format + " "));
        until("the export dialog", () -> find("Done") != null);
        press("Done");
        return new File(Output.folder, line.split(" ", 3)[2]);
    }

    /** Waits until no newer preview arrives. */
    private static void settle() {
        for (int last = -1; last != view.posted.getOrDefault(2, 0); ) {
            last = view.posted.getOrDefault(2, 0);
            view.look();
            try { Thread.sleep(400); } catch (InterruptedException e) { throw new IllegalStateException(e); }
        }
    }

    /** Every font of the editor draws the quote, and no two drawings are the same. */
    private static void fonts() throws Exception {
        String core = Files.readString(new File("core/domain/composition.blood").toPath());
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("FontFamily \\{ name: \"([^\"]+)\"").matcher(core);
        java.util.Set<String> drawn = new java.util.HashSet<>();
        int n = 0;
        while (m.find()) {
            String name = m.group(1);
            byte[] before = view.pictures.get("preview");
            engine.send(Engine.event("style", "text.italic", "true"));
            engine.send(Engine.event("style", "text.family", name));
            // Lora is the font of a new wallpaper, so its drawing changes only by the italic.
            until("a preview in " + name, () -> view.pictures.get("preview") != before);
            settle();
            drawn.add(java.util.Arrays.toString(cells(view.pictures.get("preview"), 60)));
            save(new File(Output.folder.getParentFile(), "font-" + name + ".png"), view.pictures.get("preview"));
            n++;
        }
        check("each of the " + n + " fonts draws the quote in its own way", n == 13 && drawn.size() == n);
        engine.send(Engine.event("style", "text.italic", "false"));
        engine.send(Engine.event("style", "text.family", "Lora"));
        settle();
    }

    private static void save(File to, byte[] data) throws Exception {
        java.nio.ByteBuffer d = java.nio.ByteBuffer.wrap(data).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        int at = 4 + d.getInt(0), w = d.getInt(at), h = d.getInt(at + 4);
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < w * h; i++) image.setRGB(i % w, i / w, (data[at + 8 + i * 4] & 255) << 16 | (data[at + 9 + i * 4] & 255) << 8 | data[at + 10 + i * 4] & 255);
        ImageIO.write(image, "png", to);
    }

    private static void exports() throws Exception {
        for (String[] want : new String[][] {{"jpeg", "3840x2160"}, {"png", "1920x1080"}, {"webp", "1080x1920"}}) {
            File file = export(want[0], want[1]);
            org.json.JSONObject head = Studio.here().probe(file);
            check(want[0] + " has the chosen format and size", head.getString("mime").equals("image/" + want[0]) && want[1].equals(head.getInt("w") + "x" + head.getInt("h")));
            double off = difference(cells(view.pictures.get("preview"), 60), cells(Studio.here().tile("x", file, 480, 480, false), 60));
            check(want[0] + " looks like the preview, " + off, off < 3);
            String raw = new String(Files.readAllBytes(file.toPath()), java.nio.charset.StandardCharsets.ISO_8859_1);
            check(want[0] + " holds no metadata", !raw.contains("Exif") && !raw.contains("http://ns.adobe.com") && !raw.contains("GPS"));
        }
        engine.send(Engine.event("quote_none", "", ""));
        engine.send(Engine.event("gradient", "", ""));
        engine.send(Engine.event("gradient_use", "ocean", ""));
        for (String key : new String[] {"angle", "shade", "vignette"}) engine.send(Engine.event("style", key, "0"));
        BufferedImage fade = ImageIO.read(export("png", "1080x2400"));
        check("a ready-made gradient fills the export", near(fade.getRGB(20, 2), 0x0b2b40) && near(fade.getRGB(1060, 2397), 0x3f88a5));
        engine.send(Engine.event("style", "backdrop", "solid"));
        BufferedImage plain = ImageIO.read(export("png", "1080x1920"));
        java.util.Set<Integer> colors = new java.util.HashSet<>();
        for (int y = 0; y < plain.getHeight(); y++) for (int x = 0; x < plain.getWidth(); x++) colors.add(plain.getRGB(x, y));
        check("a plain background holds no guide lines, " + colors.size(), colors.size() <= 4);
    }

    /** The stored document `key`, or nothing. */
    private static String doc(String key) {
        try {
            return Files.readString(new File(app.getFilesDir(), "docs/" + key).toPath());
        } catch (java.io.IOException e) {
            return "";
        }
    }

    private static void folders(File work, File samples) throws Exception {
        File walls = new File(work, "walls");
        walls.mkdirs();
        String[] names = {"ridge-dawn.jpg", "dune-dusk.jpg", "night-hills.jpg"};
        for (int i = 0; i < names.length; i++) {
            Files.copy(new File(samples, "wallpapers/" + names[i]).toPath(), new File(walls, names[i]).toPath());
            if (!new File(walls, names[i]).setLastModified(1_700_000_000_000L + i * 60_000)) throw new IllegalStateException(names[i]);
        }
        Files.writeString(new File(walls, "broken.jpg").toPath(), "no picture");
        Files.writeString(new File(walls, "phone.heic").toPath(), "another format");
        Files.writeString(new File(walls, "notes.txt").toPath(), "text");
        File deep = new File(walls, "Beach/2024");
        File hidden = new File(walls, ".thumbnails");
        if (!deep.mkdirs() || !hidden.mkdirs()) throw new IllegalStateException("folders");
        Files.copy(new File(samples, "wallpapers/mist-forest.jpg").toPath(), new File(deep, "mist-forest.jpg").toPath());
        Files.copy(new File(samples, "wallpapers/mist-forest.jpg").toPath(), new File(hidden, "small.jpg").toPath());
        Folder.root = walls;
        engine.send(Engine.with(Engine.event("folder", "", "content://tree"), "name", "Holiday"));
        until("the folder is read", () -> shows("Holiday: 4 images. 2 pictures could not be used"));
        check("a folder becomes a source, without files the app cannot read", true);
        until("tiles of the folder", () -> find("night-hills") != null && find("ridge-dawn") != null);
        until("pictures of the folder", () -> view.pictures.keySet().stream().filter(k -> k.contains("content://tree/")).count() >= 3);
        check("pictures of the folder are drawn", true);
        check("a folder inside a folder is read, and a hidden one is not", find("mist-forest") != null && find("small") == null);
        until("the folder is stored", () -> doc("repos").contains("content://tree/dune-dusk.jpg#"));
        java.util.regex.Matcher found = java.util.regex.Pattern.compile("\"id\"\\s*:\\s*\"([^\"]+)\"[^{}]*\"content://tree\"").matcher(doc("repos"));
        check("the folder has an id", found.find());
        String id = found.group(1);

        // A second reading opens only what is new.
        Files.copy(new File(samples, "wallpapers/fjord-noon.jpg").toPath(), new File(walls, "fjord.jpg").toPath());
        Folder.OPENED.clear();
        engine.send(Engine.event("repo_refresh", id, ""));
        until("the new file", () -> shows("Holiday: 5 images"));
        check("known images are not measured again", Folder.OPENED.stream().noneMatch(u -> u.contains("ridge-dawn")) && Folder.OPENED.stream().anyMatch(u -> u.contains("fjord")));

        // The button in Create draws from the folder and from the folders inside it.
        engine.send(Engine.event("random_source", "wallpaper", "repo:" + id));
        engine.send(Engine.event("go", "create", ""));
        engine.send(Engine.event("tab", "pick", ""));
        java.util.regex.Pattern chosen = java.util.regex.Pattern.compile("content://tree/([^#\"]+)#");
        java.util.Set<String> drawn = new java.util.TreeSet<>();
        for (int i = 0; i < 60 && drawn.size() < 5; i++) {
            String before = doc("editor");
            press("Random wallpaper");
            until("another random image", () -> !doc("editor").equals(before));
            java.util.regex.Matcher m = chosen.matcher(doc("editor"));
            if (!m.find()) throw new IllegalStateException("The random image is not from the folder");
            drawn.add(m.group(1));
        }
        check("random images come from the folder and its subfolders, got " + drawn, drawn.size() == 5 && drawn.contains("Beach/2024/mist-forest.jpg"));
        engine.send(Engine.event("compose", "repo-" + id + ":content://tree/Beach/2024/mist-forest.jpg#" + new File(deep, "mist-forest.jpg").lastModified(), ""));
        BufferedImage inner = ImageIO.read(export("png", "1080x1920"));
        check("an image from a subfolder can be exported", inner.getWidth() == 1080);

        String url = "content://tree/ridge-dawn.jpg#1700000000000";
        String image = "repo-" + id + ":" + url;
        engine.send(Engine.event("compose", image, ""));
        until("the folder image in Create", () -> find("Export") != null && view.pictures.containsKey("preview"));
        BufferedImage out = ImageIO.read(export("png", "1080x1920"));
        check("a folder image can be exported", out.getWidth() == 1080 && out.getHeight() == 1920);
        engine.send(Engine.event("favorite", image, ""));
        Store store = new Store(app);
        until("the favorite is copied", () -> store.image(image).length() == new File(walls, "ridge-dawn.jpg").length());
        check("a favorite from a folder is copied", store.thumb(image).length() > 0);
        engine.send(Engine.event("go", "images", ""));
        engine.send(Engine.event("repo_remove", id, "confirmed"));
        until("the folder is let go", () -> Folder.dropped.equals("content://tree"));
        check("removing the folder ends the access and keeps files and favorite", new File(walls, "fjord.jpg").exists() && store.image(image).exists());
    }

    private static void addresses(HttpsServer server, String base, File samples) throws Exception {
        java.util.concurrent.atomic.AtomicInteger loads = new java.util.concurrent.atomic.AtomicInteger();
        byte[] body = Files.readAllBytes(new File(samples, "wallpapers/mist-forest.jpg").toPath());
        server.createContext("/web/", x -> {
            loads.incrementAndGet();
            boolean page = x.getRequestURI().getPath().endsWith(".html");
            byte[] said = page ? "<html>".getBytes() : body;
            x.sendResponseHeaders(200, said.length);
            x.getResponseBody().write(said);
            x.close();
        });
        engine.send(Engine.event("go", "images", ""));
        press("Add images");
        until("the dialog", () -> find("Add addresses") != null);
        write("Image addresses, one per line", base + "web/Misty%20wood.jpg\n" + base + "web/second.jpg");
        press("Add addresses");
        until("both are stored", () -> doc("library").contains("Misty wood") && doc("library").split("\"Offline\"", -1).length >= 3 && find("Misty wood") != null);
        check("web addresses become images", doc("library").contains("2400"));
        until("their tiles", () -> view.pictures.keySet().stream().filter(k -> k.contains("/web/")).count() >= 2);
        check("each address is downloaded once", loads.get() == 2);
        engine.send(Engine.with(Engine.event("web_add", "", ""), "urls", base + "web/page.html"));
        until("the page is refused", () -> doc("library").contains("does not lead to a JPEG, PNG or WebP image"));
        check("an address without an image is reported", true);
    }

    private static boolean near(int a, int b) {
        for (int i = 0; i < 24; i += 8) if (Math.abs((a >> i & 255) - (b >> i & 255)) > 6) return false;
        return true;
    }

    private static void start(File work) {
        app = new MainActivity(work);
        view = new BloodView();
        engine = new Engine(app, view);
        view.start(412, 892);
        until("the app starts", () -> find("Images") != null && !shows("Loading"));
    }

    public static void main(String[] args) throws Exception {
        // The engine's threads would keep a failed run alive.
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> { e.printStackTrace(); System.exit(1); });
        System.load(args[0]);
        File work = new File(args[1]);
        File samples = new File(args[2]);
        MainActivity.data = new File(samples.getParentFile(), "data");
        MainActivity.samples = samples;
        Glyphs.fonts = new File(args[3]);
        Output.folder = new File(work, "out");
        Output.folder.mkdirs();
        KeyStore keys = KeyStore.getInstance(new File(args[4]), "secret".toCharArray());
        KeyManagerFactory made = KeyManagerFactory.getInstance("PKIX");
        made.init(keys, "secret".toCharArray());
        SSLContext tls = SSLContext.getInstance("TLS");
        tls.init(made.getKeyManagers(), null, null);
        HttpsServer server = HttpsServer.create(new InetSocketAddress("localhost", 0), 0);
        server.setHttpsConfigurator(new HttpsConfigurator(tls));
        List<String> asked = new CopyOnWriteArrayList<>();
        server.createContext("/", x -> {
            asked.add(x.getRequestURI() + " " + new String(x.getRequestBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            File f = new File(samples, x.getRequestURI().getPath());
            byte[] body = f.isFile() ? Files.readAllBytes(f.toPath()) : new byte[0];
            x.sendResponseHeaders(f.isFile() ? 200 : 404, body.length == 0 ? -1 : body.length);
            if (body.length > 0) x.getResponseBody().write(body);
            x.close();
        });
        // One Mastodon account with two pages of one post each.
        server.createContext("/api/v1/accounts/", x -> {
            String at = x.getRequestURI().toString();
            String said = at.contains("lookup?acct=ann") ? "{\"id\":\"42\",\"display_name\":\"Ann Bell\"}"
                : !at.contains("/42/statuses") || at.contains("max_id=8") ? "[]"
                : "[{\"id\":\"" + (at.contains("max_id=9") ? "8" : "9") + "\",\"content\":\"<p>The sea is never still.</p>\",\"account\":{\"display_name\":\"Ann Bell\"}}]";
            byte[] body = said.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            x.sendResponseHeaders(200, body.length);
            x.getResponseBody().write(body);
            x.close();
        });
        server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
        server.start();
        String base = "https://localhost:" + server.getAddress().getPort() + "/";

        start(work);
        press("Settings");
        until("settings", () -> shows("Image sources"));
        press("Add an image list");
        until("the dialog", () -> find("Add source") != null);
        Node url = null;
        for (Node n : view.look()) if (n.role == 8 && url == null) url = n;
        check("the dialog has a field", url != null);
        view.write(url, base + "wallpapers.json");
        press("Add source");
        until("the source loads", () -> shows("QuoteWall samples"));
        check("a source is fetched, checked and counted", true);

        engine.send(Engine.event("quote_scope", "", "repo:classics"));
        press("Quotes");
        until("the classics", () -> shows("Classics (20)") && shows("Henry David Thoreau"));
        engine.send(Engine.event("source", "", "repo:wallpapers"));
        press("Images");
        until("the sample wallpapers", () -> view.pictures.keySet().stream().filter(k -> k.contains("repo-wallpapers:")).count() >= 2);
        engine.send(Engine.event("compose", "repo-wallpapers:paper-waves", ""));
        settle();
        until("a sample as the background", () -> view.pictures.get("preview") != null && warm(view.pictures.get("preview")));
        check("the app starts with 20 classics and 10 sample wallpapers", !doc("repos").contains("Thoreau") && !doc("repos").contains("app:wallpapers/"));
        engine.send(Engine.event("source", "", "all"));
        press("Settings");

        // The button lies below the visible part, which the tree leaves out.
        engine.send(Engine.event("schema", "", ""));
        until("the format", () -> shows("schemaVersion"));
        press("Save JSON Schema");
        File schema = new File(Output.folder, "quotes.schema.json");
        until("the schema is saved", () -> schema.length() > 0);
        check("the saved schema is the one in examples", Files.readString(schema.toPath()).equals(Files.readString(new File(samples, "quotes.schema.json").toPath())));
        press("Close");
        engine.send(Engine.with(Engine.event("file_text", "repo_file", Files.readString(new File(samples, "quotes.csv").toPath())), "name", "mine.csv"));
        File docs = new File(app.getFilesDir(), "docs/repos");
        until("the file is a source", () -> { try { return Files.readString(docs.toPath()).contains("file:mine.csv"); } catch (java.io.IOException e) { return false; } });
        check("a quote file becomes a source", true);
        engine.send(Engine.with(Engine.event("repo_add", "quotes", ""), "url", base + "@ann"));
        until("the posts arrive", () -> { try { String all = Files.readString(docs.toPath()); return all.contains("Ann Bell") && all.contains(":9\"") && all.contains(":8\""); } catch (java.io.IOException e) { return false; } });
        check("a Mastodon account becomes a source, page by page", true);

        java.util.regex.Matcher id = java.util.regex.Pattern.compile("\"id\"\\s*:\\s*\"([^\"]+)\"[^{}]*wallpapers\\.json").matcher(Files.readString(docs.toPath()));
        check("the wallpaper source is stored", id.find());
        press("Images");
        engine.send(Engine.event("source", "", "repo:" + id.group(1)));
        until("pictures arrive", () -> view.posted.getOrDefault(2, 0) >= 4);
        check("thumbnails reach the interface as pixels", view.posted.getOrDefault(3, 0) == 0);
        press("Ridges at dawn");
        until("details", () -> shows("CC0"));
        press("Make wallpaper");
        until("a preview", () -> shows("Random both"));
        engine.send(Engine.event("pick_quote", "", ""));
        until("the quotes to choose from", () -> find("New quote") != null);
        press("New quote");
        until("the quote dialog", () -> find("Save quote") != null || find("Save and use") != null);
        write("Text", "The tide keeps no diary.");
        for (Node n : view.look()) if (n.label.startsWith("Save")) { view.press(n); break; }
        until("the quote is chosen", () -> shows("The tide keeps no diary."));
        check("a typed quote joins the composition", true);

        press("Save");
        until("the wallpaper is saved", () -> find("Saved") != null && doc("saved").contains("The tide keeps no diary."));
        engine.send(Engine.event("saved", "", ""));
        until("a drawing of the saved wallpaper", () -> view.pictures.keySet().stream().anyMatch(k -> k.startsWith("s:")));
        String drawing = view.pictures.keySet().stream().filter(k -> k.startsWith("s:")).findFirst().get();
        settle();
        save(new File(Output.folder.getParentFile(), "saved.png"), view.pictures.get(drawing));
        double apart = difference(cells(view.pictures.get(drawing), 12), cells(view.pictures.get("preview"), 12));
        check("the drawing of a saved wallpaper looks like the preview, " + apart, apart < 4);
        press("Images");
        until("the images", () -> shows("Add images"));
        press("Create");

        press("Export");
        until("export", () -> find("Save to Pictures") != null);
        press("Save to Pictures");
        until("the image is stored", () -> Output.LOG.size() >= 2);
        File saved = Output.folder.listFiles((d, n) -> n.endsWith(".jpg") || n.endsWith(".jpeg"))[0];
        BufferedImage image = ImageIO.read(saved);
        check("export makes a JPEG of the screen's size", image.getWidth() == 1080 && image.getHeight() == 2400);
        press("Done");
        press("Set as wallpaper");
        until("the wallpaper dialog", () -> shows("Lock screen"));
        for (Node n : view.look()) if (n.label.startsWith("Lock screen")) { view.press(n); break; }
        until("the wallpaper is set", () -> Output.LOG.contains("wallpaper lock"));
        check("the wallpaper goes to the lock screen", true);

        settle();
        Node small = null;
        for (Node n : view.look()) if (n.label.startsWith("Preview: ")) small = n;
        check("the preview has a name for screen readers", small != null);
        view.tap(small);
        until("the full-screen preview", () -> find("Close the full-screen preview") != null);
        until("the sharper drawing", () -> wide(view.pictures.get("preview")) == 887);
        check("a tap shows the preview full screen", find("Export") == null);
        byte[] plain = view.pictures.get("preview");
        Node whole = find("Close the full-screen preview");
        view.pinch(whole.w / 2, 150, 1.5f);
        until("a quick drawing during the pinch", () -> wide(view.pictures.get("preview")) == 450);
        until("the sharp drawing after the pinch", () -> wide(view.pictures.get("preview")) == 887);
        check("a pinch on the image zooms it", difference(cells(plain, 60), cells(view.pictures.get("preview"), 60)) > 1);
        check("full screen offers Undo after a gesture", find("Undo") != null);
        press("Undo");
        until("the drawing from before the pinch", () -> java.util.Arrays.equals(plain, view.pictures.get("preview")));
        check("Undo takes the pinch back", true);
        press("Close the full-screen preview");
        until("the editor", () -> find("Export") != null);
        until("the smaller drawing", () -> wide(view.pictures.get("preview")) == 450);
        check("the next tap returns to the editor", find("Close the full-screen preview") == null);
        fonts();
        exports();
        check("the source never receives the quote", asked.size() > 5 && asked.stream().noneMatch(a -> a.contains("tide")));

        view.back();
        until("Back returns to Images", () -> find("Ridges at dawn") != null);
        check("Back leads to Images, where Android takes over", (view.flags & 32) == 0);
        press("Settings");
        check("Back stays with the app elsewhere", find("Settings") != null && (view.flags & 32) != 0);

        engine.pause();
        engine.close();
        view.shut();
        start(work);
        press("Quotes");
        until("the quote is back", () -> shows("The tide keeps no diary."));
        check("data survives a restart", true);

        // The keyboard: focus opens an editor, edits carry its id and revision, Done closes it.
        Node search = null;
        for (Node n : view.look()) if (n.role == 8) search = n;
        check("nothing is being edited yet", view.editing() == null);
        view.send(17, 2, (int) search.key, (int) (search.key >>> 32), null);
        view.look();
        byte[] state = view.editing();
        check("a focused field asks for the keyboard", state != null && (view.flags & 2) != 0);
        type(state, "nothing like it");
        until("typing filters", () -> !shows("The tide keeps no diary."));
        type(view.editing(), "tide");
        until("the quote matches again", () -> shows("The tide keeps no diary."));
        check("typing filters the quotes", true);
        view.send(261, 0, 0, 0, java.util.Arrays.copyOf(view.editing(), 16));
        view.look();
        check("the action key closes the keyboard", view.editing() == null && (view.flags & 2) == 0);

        Store store = new Store(app);
        File pending = new File(app.getFilesDir(), "pending");
        Files.writeString(pending.toPath(), "{\"probe\":\"after a crash\"}");
        check("a save cut off by a crash is completed", store.read().get("probe").equals("after a crash") && !pending.exists());
        store.write(Map.of("a/../b", "x"));
        check("document names cannot leave the folder", store.read().get("a/../b").equals("x"));
        try {
            Net.fetch(base + "wallpapers.json", 100, 5000, "*/*", new java.io.ByteArrayOutputStream(), new Net.Stop());
            check("a large answer is refused", false);
        } catch (Failure e) {
            check("a large answer is refused", e.code.equals("too_large"));
        }
        try {
            Net.fetch(base.replace("https", "http"), 100, 5000, "*/*", new java.io.ByteArrayOutputStream(), new Net.Stop());
            check("plain HTTP is refused", false);
        } catch (Failure e) {
            check("plain HTTP is refused", e.code.equals("network"));
        }
        // Some servers compare the wanted format with JSON first.
        server.createContext("/thumb", x -> {
            String accept = x.getRequestHeaders().getFirst("Accept");
            boolean fits = accept.contains("*/*") || accept.contains("application/json");
            x.sendResponseHeaders(fits ? 200 : 406, fits ? 1 : -1);
            if (fits) x.getResponseBody().write(1);
            x.close();
        });
        // A picture whose thumbnail fails comes from its second address. Without one, the reason is reported.
        int before = view.posted.getOrDefault(2, 0);
        Engine.run(new org.json.JSONArray().put(new org.json.JSONObject().put("Picture", new org.json.JSONObject().put("key", "t:x").put("url", base + "none.jpg").put("alt", base + "wallpapers/ridge-dawn-thumb.jpg").put("w", 30).put("h", 40).put("fill", true))).toString().getBytes());
        until("the second address", () -> view.posted.getOrDefault(2, 0) > before);
        int lost = view.posted.getOrDefault(3, 0);
        check("a failed thumbnail falls back to the original", lost == 0);
        Engine.run(new org.json.JSONArray().put(new org.json.JSONObject().put("Picture", new org.json.JSONObject().put("key", "t:y").put("url", base + "none.jpg").put("w", 30).put("h", 40))).toString().getBytes());
        until("the report", () -> view.posted.getOrDefault(3, 0) > lost);
        check("a missing picture is reported", true);

        byte[] ready = Files.readAllBytes(new File(samples, "wallpapers/ridge-dawn-thumb.jpg").toPath());
        java.util.concurrent.atomic.AtomicInteger open = new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.atomic.AtomicInteger most = new java.util.concurrent.atomic.AtomicInteger();
        server.createContext("/slow", y -> {
            most.accumulateAndGet(open.incrementAndGet(), Math::max);
            try { Thread.sleep(300); } catch (InterruptedException e) { throw new java.io.IOException(e); }
            open.decrementAndGet();
            y.sendResponseHeaders(200, ready.length);
            y.getResponseBody().write(ready);
            y.close();
        });
        int drawn = view.posted.getOrDefault(2, 0);
        org.json.JSONArray many = new org.json.JSONArray();
        for (int i = 0; i < 6; i++) many.put(new org.json.JSONObject().put("Picture", new org.json.JSONObject().put("key", "t:s" + i).put("url", base + "slow/" + i).put("w", 30).put("h", 40).put("fill", true)));
        Engine.run(many.toString().getBytes());
        until("six pictures", () -> view.posted.getOrDefault(2, 0) >= drawn + 6);
        check("two pictures load at a time", most.get() == 2);

        server.createContext("/agent", y -> {
            byte[] name = y.getRequestHeaders().getFirst("User-Agent").getBytes();
            y.sendResponseHeaders(200, name.length);
            y.getResponseBody().write(name);
            y.close();
        });
        java.io.ByteArrayOutputStream agent = new java.io.ByteArrayOutputStream();
        Net.fetch(base + "agent", 1000, 5000, "*/*", agent, new Net.Stop());
        check("requests carry the version and a contact address", agent.toString().equals("QuoteWall/" + Engine.VERSION + " (Android; https://github.com/KhaaL/quotewall)"));

        // A server can name the wait in its 429 answer. Asking earlier fails again.
        java.util.List<Long> visits = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        server.createContext("/busy", y -> {
            visits.add(System.nanoTime());
            boolean late = visits.size() > 1;
            if (!late) y.getResponseHeaders().add("Retry-After", "3");
            y.sendResponseHeaders(late ? 200 : 429, late ? 1 : -1);
            if (late) y.getResponseBody().write(1);
            y.close();
        });
        java.util.concurrent.atomic.AtomicInteger blocked = new java.util.concurrent.atomic.AtomicInteger();
        server.createContext("/blocked", y -> {
            blocked.incrementAndGet();
            y.getResponseHeaders().add("Retry-After", "600");
            y.sendResponseHeaders(429, -1);
            y.close();
        });
        File busy = new File(work, "busy");
        try {
            Net.image(base + "busy", 10, false, busy);
        } catch (Failure e) {
            check("a picture with a second address does not wait", e.status == 429 && e.retry == 3);
        }
        try {
            Net.image(base + "wallpapers/ridge-dawn-thumb.jpg", 1_000_000, false, busy);
            check("the wait holds for the whole server", false);
        } catch (Failure e) {
            check("the wait holds for the whole server", e.status == 429);
        }
        Net.image(base + "busy", 10, busy);
        check("the wait a server asks for is kept", visits.size() == 2 && visits.get(1) - visits.get(0) >= 2_900_000_000L);
        try {
            Net.image(base + "blocked", 10, busy);
            check("a wait of 10 minutes is reported at once", false);
        } catch (Failure e) {
            check("a wait of 10 minutes is reported at once", e.retry == 600 && blocked.get() == 1);
        }

        File shot = new File(work, "thumb");
        Net.image(base + "thumb", 10, shot);
        check("a picture request passes a strict format check", shot.length() == 1);
        folders(work, samples);
        addresses(server, base, samples);
        System.out.println(passed + " checks passed");
        System.exit(0);
    }
}
