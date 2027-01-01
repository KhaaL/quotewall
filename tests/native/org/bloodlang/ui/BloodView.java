package org.bloodlang.ui;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
/** Drives the Blood exports as the real view does, on one thread, without a surface. */
public final class BloodView {
    public static final class Node { public long key; public int role, flags; public float x, y, w, h; public String label, value; public String toString() { return role + ":" + label + "=" + value; } }
    public final Map<Integer, Integer> posted = new ConcurrentHashMap<>();
    /** The newest pixels of each picture, in the layout of `POST_PICTURE`. */
    public final Map<String, byte[]> pictures = new ConcurrentHashMap<>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private long handle;
    private long clock = 1_000_000_000L;
    public volatile int flags;

    /** As when the view is attached and gets its surface. */
    public void start(int w, int h) {
        handle = call(() -> open());
        if (handle == 0) throw new IllegalStateException("open");
        byte[] edges = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN).putInt(0).putInt(32 * 16).putInt(0).putInt(0).putInt(0).putInt(0).putInt(0).putInt(20 * 16).array();
        send(263, 0, 1, 0, null);
        send(2, 0, w * 16, h * 16, null);
        send(257, 0, 0, 0, edges);
    }
    private <T> T call(Callable<T> job) { try { return worker.submit(job).get(60, TimeUnit.SECONDS); } catch (Exception e) { throw new IllegalStateException(e); } }
    public void send(int kind, int mods, int a, int b, byte[] data) { call(() -> { dispatch(kind, mods, a, b, data); return 0; }); }
    private void dispatch(int kind, int mods, int a, int b, byte[] data) {
        flags = event(handle, kind, mods, a, b, clock += 8_000_000, data);
        String trap = trap();
        if (trap != null) { System.err.println("TRAP " + trap); System.exit(9); }
    }
    public boolean postEvent(int code, byte[] data) {
        byte[] copy = data.clone();
        if (code == 2) pictures.put(new String(copy, 4, ByteBuffer.wrap(copy).order(ByteOrder.LITTLE_ENDIAN).getInt(0), StandardCharsets.UTF_8), copy);
        posted.merge(code, 1, Integer::sum);
        try {
            worker.execute(() -> dispatch(265, 0, code, 0, copy));
            return true;
        } catch (RejectedExecutionException e) {
            // A late answer to a closed view is dropped, as in the real view.
            return false;
        }
    }
    /** Ticks until nothing asks for another frame, then reads the tree for screen readers. */
    public List<Node> look() {
        for (int i = 0; i < 40; i++) { send(1, 0, 0, 0, null); if ((flags & 1) == 0) break; }
        byte[] tree = call(() -> reader(handle));
        ByteBuffer d = ByteBuffer.wrap(tree).order(ByteOrder.LITTLE_ENDIAN);
        List<Node> out = new ArrayList<>();
        d.getLong(); d.getInt();
        while (d.hasRemaining()) {
            Node n = new Node();
            n.key = d.getLong(); n.role = d.getInt(); n.flags = d.getInt(); d.getLong();
            if (n.role == 2 || n.role == 3) d.getLong();
            n.x = d.getFloat(); n.y = d.getFloat(); n.w = d.getFloat(); n.h = d.getFloat();
            n.label = text(d); n.value = text(d);
            for (int tag; (tag = d.getInt()) != 0; ) switch (tag) {
                case 11: d.getLong(); d.getLong(); break;
                case 12: d.getInt(); break;
                case 13: d.getLong(); break;
                default: text(d);
            }
            out.add(n);
        }
        return out;
    }
    private static String text(ByteBuffer d) { byte[] b = new byte[d.getInt()]; d.get(b); return new String(b, StandardCharsets.UTF_8); }
    /** `EV_A11Y_ACTION` press and `EV_ACCESS_ACTION` set text, as TalkBack sends them. */
    public void press(Node n) { send(17, 1, (int) n.key, (int) (n.key >>> 32), null); }
    public void tap(Node n) {
        int x = (int) ((n.x + n.w / 2) * 16), y = (int) ((n.y + n.h / 2) * 16);
        send(4, 0, x, y, null); send(5, 0, x, y, null);
    }
    /** Two fingers around `x` and `y`, as the real view sends them: first without a way, then with one. */
    public void pinch(float x, float y, float ratio) {
        int a = (int) (x * 16), b = (int) (y * 16);
        send(259, Float.floatToIntBits(1), a, b, null);
        send(259, Float.floatToIntBits(ratio), a, b, ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putInt(-16).putInt(0).array());
    }
    public void write(Node n, String text) { send(264, 7, (int) n.key, (int) (n.key >>> 32), text.getBytes(StandardCharsets.UTF_8)); }
    public void back() { send(7, 0, 27, 4, null); send(18, 0, 27, 4, null); }
    /** The field the keyboard would open for, or null. */
    public byte[] editing() { return call(() -> editor(handle)); }
    public void shut() { call(() -> { close(handle); return 0; }); worker.shutdown(); }
    private static native long open();
    private static native void close(long h);
    private static native int event(long h, int kind, int mods, int a, int b, long ns, byte[] data);
    private static native byte[] reader(long h);
    private static native byte[] editor(long h);
    private static native String trap();
}
