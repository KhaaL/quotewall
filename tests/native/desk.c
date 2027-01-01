// Stands in for Blood's Android host in the desktop test: hands events to the exports.
#include <jni.h>
#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>
#include <stdlib.h>
extern int32_t blood_last_trap_code(void);
extern const char *blood_last_trap_msg(void);
extern uint64_t blood_android_open(const uint8_t *, size_t);
extern bool blood_android_close(uint64_t);
extern uint32_t blood_android_event(uint64_t, uint32_t, uint32_t, int32_t, int32_t, uint64_t, bool, const uint8_t *, size_t);
extern uint64_t blood_android_reader(uint64_t, uint8_t *, size_t);
extern uint64_t blood_android_editor(uint64_t, uint8_t *, size_t);
static jlong d_open(JNIEnv *e, jclass c) { return (jlong)blood_android_open(NULL, 0); }
static void d_close(JNIEnv *e, jclass c, jlong h) { (void)blood_android_close((uint64_t)h); }
static jint d_event(JNIEnv *e, jclass c, jlong h, jint k, jint m, jint a, jint b, jlong ns, jbyteArray data) {
    jsize n = data ? (*e)->GetArrayLength(e, data) : 0;
    jbyte *p = n ? (*e)->GetByteArrayElements(e, data, NULL) : NULL;
    uint32_t f = blood_android_event((uint64_t)h, (uint32_t)k, (uint32_t)m, a, b, (uint64_t)ns, false, (const uint8_t *)p, (size_t)n);
    if (p) (*e)->ReleaseByteArrayElements(e, data, p, JNI_ABORT);
    return (jint)f;
}
static jbyteArray copy(JNIEnv *e, jlong h, uint64_t (*read)(uint64_t, uint8_t *, size_t)) {
    uint64_t n = read((uint64_t)h, NULL, 0);
    if (!n) return NULL;
    uint8_t *p = malloc(n);
    jbyteArray out = NULL;
    if (p && read((uint64_t)h, p, n) == n && (out = (*e)->NewByteArray(e, (jsize)n))) (*e)->SetByteArrayRegion(e, out, 0, (jsize)n, (jbyte *)p);
    free(p);
    return out;
}
static jbyteArray d_reader(JNIEnv *e, jclass c, jlong h) { return copy(e, h, blood_android_reader); }
static jbyteArray d_editor(JNIEnv *e, jclass c, jlong h) { return copy(e, h, blood_android_editor); }
static jstring d_trap(JNIEnv *e, jclass c) { return blood_last_trap_code() ? (*e)->NewStringUTF(e, blood_last_trap_msg()) : NULL; }
int32_t blood_android_register_view(uint64_t vm) {
    JNIEnv *e = NULL;
    if ((*(JavaVM *)vm)->GetEnv((JavaVM *)vm, (void **)&e, JNI_VERSION_1_6) != JNI_OK) return -1;
    jclass c = (*e)->FindClass(e, "org/bloodlang/ui/BloodView");
    const JNINativeMethod m[] = {{"open", "()J", d_open}, {"close", "(J)V", d_close}, {"event", "(JIIIIJ[B)I", d_event}, {"reader", "(J)[B", d_reader}, {"editor", "(J)[B", d_editor}, {"trap", "()Ljava/lang/String;", d_trap}};
    return c && (*e)->RegisterNatives(e, c, m, 6) == JNI_OK ? JNI_VERSION_1_6 : -1;
}
