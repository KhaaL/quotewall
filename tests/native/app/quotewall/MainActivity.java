package app.quotewall;
import java.io.File;
/** The parts of the real activity that `Engine` uses. */
final class MainActivity extends android.content.ContextWrapper {
    private final File root;
    MainActivity(File root) { super(null); this.root = root; }
    private File at(String name) { File f = new File(root, name); f.mkdirs(); return f; }
    @Override public File getFilesDir() { return at("files"); }
    @Override public File getCacheDir() { return at("cache"); }
    @Override public android.content.res.AssetManager getAssets() { return null; }
    /** The folders `data` and `examples` of the repository. */
    static File data, samples;
    java.io.InputStream asset(String name) throws java.io.IOException {
        // A slow phone: the interface is up well before its data.
        if (name.equals("classics.json")) try { Thread.sleep(500); } catch (InterruptedException e) { throw new java.io.IOException(e); }
        return new java.io.FileInputStream(new File(name.startsWith("wallpapers") ? samples : data, name)); }
    boolean night() { return true; }
    float density() { return 2; }
    boolean online() { return true; }
    int[] screen() { return new int[] {1080, 2400}; }
    void outside(android.net.Uri url) {}
    void bars(boolean dark) {}
    void pick(String id, boolean image) {}
    void pickFolder() {}
}
