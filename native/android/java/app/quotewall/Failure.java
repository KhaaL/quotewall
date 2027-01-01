package app.quotewall;

/** Carries the error codes of `render_message` and `http_err` in the Blood core. */
final class Failure extends Exception {
    final String code;
    final int status;
    final int retry;

    Failure(String code) { this(code, 0, 0); }

    Failure(String code, int status, int retry) {
        super(code);
        this.code = code;
        this.status = status;
        this.retry = retry;
    }
}
