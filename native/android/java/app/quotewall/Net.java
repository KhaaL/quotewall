package app.quotewall;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;

/** Bounded downloads over HTTPS. Sends no cookies. The user agent names the app and its repository. */
final class Net {
    private Net() {}

    /** Some image servers ask every client for a contact address. */
    static final String AGENT = "QuoteWall/" + Engine.VERSION + " (Android; https://github.com/KhaaL/quotewall)";

    /** Lets another thread abandon a transfer. */
    static final class Stop {
        private HttpURLConnection open;
        private boolean stopped;

        synchronized void stop() {
            stopped = true;
            if (open != null) open.disconnect();
        }

        synchronized boolean stopped() { return stopped; }

        private synchronized void hold(HttpURLConnection c) throws IOException {
            if (stopped) throw new IOException("stopped");
            open = c;
        }
    }

    /** `timeout` limits silence, so a slow but steady transfer can finish. */
    static long fetch(String url, long maxBytes, int timeout, String accept, OutputStream out, Stop stop) throws Failure {
        HttpURLConnection c = null;
        try {
            if (!url.startsWith("https://")) throw new Failure("network");
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(timeout);
            c.setReadTimeout(timeout);
            c.setUseCaches(false);
            c.setRequestProperty("Accept", accept);
            c.setRequestProperty("User-Agent", AGENT);
            stop.hold(c);
            int status = c.getResponseCode();
            if (status < 200 || status > 299) throw new Failure("status", status, Math.max(c.getHeaderFieldInt("Retry-After", 0), 0));
            if (c.getContentLengthLong() > maxBytes) throw new Failure("too_large");
            long size = 0;
            try (InputStream in = c.getInputStream()) {
                byte[] part = new byte[64 * 1024];
                for (int n; (n = in.read(part)) >= 0; ) {
                    size += n;
                    if (size > maxBytes) throw new Failure("too_large");
                    if (stop.stopped()) throw new Failure("cancelled");
                    out.write(part, 0, n);
                }
            }
            return size;
        } catch (SocketTimeoutException e) {
            throw new Failure("timeout");
        } catch (IOException | RuntimeException e) {
            throw new Failure(stop.stopped() ? "cancelled" : "network");
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /**
     * The formats Blood can decode. A server that sees only a wildcard for images may send AVIF. The last entry is for
     * servers that answer 406 to a client that takes images only.
     */
    private static final String IMAGES = "image/jpeg, image/png, image/webp;q=0.9, */*;q=0.1";

    /** The longest wait a server can ask for before the picture counts as failed. */
    private static final int MAX_WAIT = 30_000;
    /** When each server that asked for a wait may be asked again, on the clock of `System.nanoTime`. */
    private static final java.util.concurrent.ConcurrentHashMap<String, Long> pauses = new java.util.concurrent.ConcurrentHashMap<>();

    static void image(String url, long maxBytes, java.io.File to) throws Failure { image(url, maxBytes, true, to); }

    /**
     * Image servers limit bursts. A patient request tries twice more, after 2 and 4 seconds or after the wait the server
     * asks for. Asking earlier fails again and can prolong the limit, so the wait holds for all pictures of that server.
     */
    static void image(String url, long maxBytes, boolean patient, java.io.File to) throws Failure {
        String host = host(url);
        for (int wait = 2000; ; wait *= 2) {
            Long until = pauses.get(host);
            long left = until == null ? 0 : (until - System.nanoTime()) / 1_000_000;
            if (left > 0) {
                if (!patient) throw new Failure("status", 429, (int) (left / 1000) + 1);
                android.os.SystemClock.sleep(left);
            }
            Failure why;
            try (OutputStream out = new java.io.FileOutputStream(to)) {
                fetch(url, maxBytes, patient ? 30_000 : 12_000, IMAGES, out, new Stop());
                return;
            } catch (Failure e) {
                why = e;
            } catch (IOException e) {
                throw new Failure("quota");
            }
            boolean asked = why.status == 429 && why.retry > 0;
            if (asked && why.retry <= MAX_WAIT / 1000) pauses.put(host, System.nanoTime() + why.retry * 1_000_000_000L);
            if (!patient || wait > 4000 || why.status != 429 && why.status < 500) throw why;
            if (asked && why.retry > MAX_WAIT / 1000) throw why;
            if (!asked) android.os.SystemClock.sleep(wait);
        }
    }

    static String host(String url) {
        try {
            return new URL(url).getHost();
        } catch (java.net.MalformedURLException e) {
            return "";
        }
    }
}
