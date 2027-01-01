// JNI glue between the Blood exports in this package and app.quotewall in Java. JNI needs C:
// Blood has no JNI package. Nothing is decided here.
#include <android/log.h>
#include <jni.h>
#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>
#include <stdlib.h>
#include <time.h>
#include <unistd.h>

extern int32_t blood_last_trap_code(void);
extern const char *blood_last_trap_msg(void);

extern uint64_t qw_studio_open(void);
extern bool qw_studio_close(uint64_t);
extern int32_t qw_studio_load(uint64_t, const uint8_t *, size_t, uint32_t);
extern int32_t qw_studio_paint(uint64_t, const uint8_t *, size_t, uint32_t, uint32_t);
extern uint64_t qw_studio_pixels(uint64_t);
extern uint64_t qw_studio_report(uint64_t);
extern uint64_t qw_studio_encode(uint64_t, uint32_t, uint32_t);
extern uint64_t qw_studio_thumb(uint64_t, const uint8_t *, size_t, uint32_t);
extern uint64_t qw_studio_tile(uint64_t, const uint8_t *, size_t, uint32_t, uint32_t, bool);
extern uint64_t qw_studio_probe(uint64_t, const uint8_t *, size_t);
extern uint64_t qw_studio_read(uint64_t, uint8_t *, size_t);

static JavaVM *g_vm;
static jclass g_engine, g_glyphs;
static jmethodID g_run, g_width, g_begin, g_line, g_take;
// Set when Java threw during a render. The render then counts as failed.
static _Thread_local bool g_threw;

enum { DRAW_TRAPPED = 5, DRAW_NO_TEXT = 6 };

static JNIEnv *env_here(void) {
    JNIEnv *env = NULL;
    return (*g_vm)->GetEnv(g_vm, (void **)&env, JNI_VERSION_1_6) == JNI_OK ? env : NULL;
}

static bool threw(JNIEnv *env) {
    if (!(*env)->ExceptionCheck(env)) return false;
    (*env)->ExceptionDescribe(env);
    (*env)->ExceptionClear(env);
    return g_threw = true;
}

static jbyteArray bytes_of(JNIEnv *env, const uint8_t *data, uint64_t len) {
    if (len > INT32_MAX) return NULL;
    jbyteArray out = (*env)->NewByteArray(env, (jsize)len);
    if (out && len) (*env)->SetByteArrayRegion(env, out, 0, (jsize)len, (const jbyte *)data);
    return out;
}

// ---- Called by Blood ----

uint64_t qw_now(void) {
    struct timespec t;
    clock_gettime(CLOCK_REALTIME, &t);
    return (uint64_t)t.tv_sec * 1000u + (uint64_t)t.tv_nsec / 1000000u;
}

uint64_t qw_seed(void) {
    uint64_t seed = 0;
    if (getentropy(&seed, sizeof seed) != 0) seed = qw_now();
    return seed;
}

void qw_run(const uint8_t *json, uint64_t len) {
    JNIEnv *env = env_here();
    if (!env) return;
    jbyteArray data = bytes_of(env, json, len);
    if (data) (*env)->CallStaticVoidMethod(env, g_engine, g_run, data);
    (void)threw(env);
    if (data) (*env)->DeleteLocalRef(env, data);
}

double qw_text_width(const uint8_t *family, uint64_t family_len, uint32_t weight, uint32_t italic, double size, double spacing,
                     const uint8_t *text, uint64_t text_len) {
    JNIEnv *env = env_here();
    if (!env || g_threw) return 0;
    jbyteArray f = bytes_of(env, family, family_len), t = bytes_of(env, text, text_len);
    double w = 0;
    if (f && t) w = (*env)->CallStaticDoubleMethod(env, g_glyphs, g_width, f, (jint)weight, (jboolean)(italic != 0), size, spacing, t);
    if (threw(env)) w = 0;
    if (f) (*env)->DeleteLocalRef(env, f);
    if (t) (*env)->DeleteLocalRef(env, t);
    return w;
}

void qw_text_begin(uint32_t w, uint32_t h) {
    JNIEnv *env = env_here();
    if (!env || g_threw) return;
    (*env)->CallStaticVoidMethod(env, g_glyphs, g_begin, (jint)w, (jint)h);
    (void)threw(env);
}

void qw_text_line(const uint8_t *family, uint64_t family_len, uint32_t weight, uint32_t italic, double size, double spacing,
                  const uint8_t *text, uint64_t text_len, double x, double y, double stroke) {
    JNIEnv *env = env_here();
    if (!env || g_threw) return;
    jbyteArray f = bytes_of(env, family, family_len), t = bytes_of(env, text, text_len);
    if (f && t)
        (*env)->CallStaticVoidMethod(env, g_glyphs, g_line, f, (jint)weight, (jboolean)(italic != 0), size, spacing, t, x, y, stroke);
    (void)threw(env);
    if (f) (*env)->DeleteLocalRef(env, f);
    if (t) (*env)->DeleteLocalRef(env, t);
}

void qw_text_take(uint8_t *out, uint64_t len) {
    JNIEnv *env = env_here();
    if (!env || g_threw || !len) return;
    // Java writes into Blood's buffer. The view of it dies with this call.
    jobject view = (*env)->NewDirectByteBuffer(env, out, (jlong)len);
    if (view) (*env)->CallStaticVoidMethod(env, g_glyphs, g_take, view);
    (void)threw(env);
    if (view) (*env)->DeleteLocalRef(env, view);
}

// ---- Called by Java ----

static bool trapped(void) {
    if (!blood_last_trap_code()) return false;
    const char *message = blood_last_trap_msg();
    __android_log_print(ANDROID_LOG_ERROR, "QuoteWall", "%s", message ? message : "trap");
    return true;
}

// Direct buffers let whole image files stay out of the Java heap.
static const uint8_t *direct(JNIEnv *env, jobject buffer, size_t *len) {
    *len = buffer ? (size_t)(*env)->GetDirectBufferCapacity(env, buffer) : 0;
    return buffer ? (*env)->GetDirectBufferAddress(env, buffer) : NULL;
}

static jlong studio_open(JNIEnv *env, jclass cls) { return (jlong)qw_studio_open(); }
static void studio_close(JNIEnv *env, jclass cls, jlong h) { (void)qw_studio_close((uint64_t)h); }

static jint studio_load(JNIEnv *env, jclass cls, jlong h, jobject image, jint side) {
    size_t len;
    const uint8_t *data = direct(env, image, &len);
    int32_t code = qw_studio_load((uint64_t)h, data, len, (uint32_t)side);
    return trapped() ? DRAW_TRAPPED : code;
}

static jint studio_paint(JNIEnv *env, jclass cls, jlong h, jbyteArray spec, jint w, jint high) {
    jsize len = (*env)->GetArrayLength(env, spec);
    uint8_t *copy = malloc((size_t)len + 1);
    if (!copy) return DRAW_TRAPPED;
    (*env)->GetByteArrayRegion(env, spec, 0, len, (jbyte *)copy);
    g_threw = false;
    int32_t code = qw_studio_paint((uint64_t)h, copy, (size_t)len, (uint32_t)w, (uint32_t)high);
    bool bad = trapped();
    free(copy);
    return g_threw ? DRAW_NO_TEXT : bad ? DRAW_TRAPPED : code;
}

// Reads what the last call left behind, with `head` in front of it.
static jbyteArray take(JNIEnv *env, jlong h, uint64_t len, jbyteArray head) {
    if (trapped() || !len) return NULL;
    size_t front = head ? (size_t)(*env)->GetArrayLength(env, head) : 0;
    if (len > (uint64_t)INT32_MAX - front) return NULL;
    uint8_t *buffer = malloc(front + len);
    if (!buffer) return NULL;
    if (front) (*env)->GetByteArrayRegion(env, head, 0, (jsize)front, (jbyte *)buffer);
    uint64_t got = qw_studio_read((uint64_t)h, buffer + front, len);
    jbyteArray out = !trapped() && got == len ? bytes_of(env, buffer, front + len) : NULL;
    free(buffer);
    return out;
}

static jbyteArray studio_pixels(JNIEnv *env, jclass cls, jlong h, jbyteArray head) { return take(env, h, qw_studio_pixels((uint64_t)h), head); }
static jbyteArray studio_report(JNIEnv *env, jclass cls, jlong h) { return take(env, h, qw_studio_report((uint64_t)h), NULL); }

static jbyteArray studio_encode(JNIEnv *env, jclass cls, jlong h, jint format, jint quality) {
    return take(env, h, qw_studio_encode((uint64_t)h, (uint32_t)format, (uint32_t)quality), NULL);
}

static jbyteArray studio_thumb(JNIEnv *env, jclass cls, jlong h, jobject image, jint side) {
    size_t len;
    const uint8_t *data = direct(env, image, &len);
    return data ? take(env, h, qw_studio_thumb((uint64_t)h, data, len, (uint32_t)side), NULL) : NULL;
}

static jlong studio_tile(JNIEnv *env, jclass cls, jlong h, jobject image, jint w, jint high, jboolean fill) {
    size_t len;
    const uint8_t *data = direct(env, image, &len);
    uint64_t size = data ? qw_studio_tile((uint64_t)h, data, len, (uint32_t)w, (uint32_t)high, fill) : 0;
    return trapped() ? 0 : (jlong)size;
}

static jbyteArray studio_read(JNIEnv *env, jclass cls, jlong h, jlong len, jbyteArray head) { return take(env, h, (uint64_t)len, head); }

static jbyteArray studio_probe(JNIEnv *env, jclass cls, jlong h, jobject image) {
    size_t len;
    const uint8_t *data = direct(env, image, &len);
    return data ? take(env, h, qw_studio_probe((uint64_t)h, data, len), NULL) : NULL;
}

static jclass keep(JNIEnv *env, const char *name) {
    jclass found = (*env)->FindClass(env, name);
    return found ? (*env)->NewGlobalRef(env, found) : NULL;
}

int32_t qw_register(uint64_t vm) {
    g_vm = (JavaVM *)(uintptr_t)vm;
    JNIEnv *env = env_here();
    if (!env) return -1;
    g_engine = keep(env, "app/quotewall/Engine");
    g_glyphs = keep(env, "app/quotewall/Glyphs");
    jclass studio = keep(env, "app/quotewall/Studio");
    if (!g_engine || !g_glyphs || !studio) return -1;
    g_run = (*env)->GetStaticMethodID(env, g_engine, "run", "([B)V");
    g_width = (*env)->GetStaticMethodID(env, g_glyphs, "width", "([BIZDD[B)D");
    g_begin = (*env)->GetStaticMethodID(env, g_glyphs, "begin", "(II)V");
    g_line = (*env)->GetStaticMethodID(env, g_glyphs, "line", "([BIZDD[BDDD)V");
    g_take = (*env)->GetStaticMethodID(env, g_glyphs, "take", "(Ljava/nio/ByteBuffer;)V");
    if (!g_run || !g_width || !g_begin || !g_line || !g_take) return -1;
    const JNINativeMethod calls[] = {
        {"open", "()J", studio_open},
        {"close", "(J)V", studio_close},
        {"load", "(JLjava/nio/ByteBuffer;I)I", studio_load},
        {"paint", "(J[BII)I", studio_paint},
        {"pixels", "(J[B)[B", studio_pixels},
        {"report", "(J)[B", studio_report},
        {"encode", "(JII)[B", studio_encode},
        {"thumb", "(JLjava/nio/ByteBuffer;I)[B", studio_thumb},
        {"tile", "(JLjava/nio/ByteBuffer;IIZ)J", studio_tile},
        {"read", "(JJ[B)[B", studio_read},
        {"probe", "(JLjava/nio/ByteBuffer;)[B", studio_probe},
    };
    return (*env)->RegisterNatives(env, studio, calls, sizeof calls / sizeof calls[0]) == JNI_OK ? 0 : -1;
}
