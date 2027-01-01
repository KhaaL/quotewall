package app.quotewall.android;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
/** Records deliveries in place of Android's gallery, share sheet and wallpaper service. */
public final class Output {
    public static File folder;
    public static final List<String> LOG = new CopyOnWriteArrayList<>();
    public static String targets(android.content.Context app) { return "home,lock,both"; }
    private static void keep(File file, String name, String entry) throws IOException {
        Files.copy(file.toPath(), new File(folder, name).toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        LOG.add(entry);
    }
    public static void store(android.content.Context app, File file, String name, String type) throws IOException { keep(file, name, "store " + type + " " + name); }
    public static void share(android.content.Context app, File file, String name, String type, String credit) throws IOException { keep(file, name, "share " + type + " " + name + " | " + credit); }
    public static void wallpaper(android.content.Context app, File file, String target) throws IOException { keep(file, "wallpaper", "wallpaper " + target); }
}
