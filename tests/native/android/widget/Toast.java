package android.widget;
public class Toast {
    public static final int LENGTH_LONG = 1;
    private final CharSequence text;
    private Toast(CharSequence text) { this.text = text; }
    public static Toast makeText(android.content.Context c, CharSequence text, int length) { return new Toast(text); }
    public void show() { System.err.println("Toast: " + text); }
}
