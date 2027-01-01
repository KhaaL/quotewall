package android.util;
public final class Log {
    private static int p(String t, String m, Throwable e) { System.err.println(t + ": " + m + (e == null ? "" : " " + e)); return 0; }
    public static int w(String t, String m) { return p(t, m, null); }
    public static int e(String t, String m) { return p(t, m, null); }
    public static int e(String t, String m, Throwable e) { return p(t, m, e); }
}
