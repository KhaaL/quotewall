#!/bin/sh
# Assembles an NDK-shaped toolchain from public sources, for machines that cannot download Google's NDK.
# Usage: tools/android-sysroot.sh BIONIC_CLONE OUT_DIR
#   BIONIC_CLONE  a clone of https://github.com/aosp-mirror/platform_bionic (headers, startup files, symbol lists)
#   OUT_DIR       becomes ANDROID_NDK_HOME
# Needs Ubuntu 24.04 with clang, lld and llvm (version 18 or later), and apt-get to fetch header packages.
set -eu
B=$1; OUT=$2
# Android 10. It has thread-local storage in the loader, which older versions emulate in a runtime library.
API=29
P=$OUT/toolchains/llvm/prebuilt/linux-x86_64; R=$P/sysroot; I=$R/usr/include; L=$R/usr/lib/aarch64-linux-android
LLVM=$(dirname "$(readlink -f "$(command -v clang)")")
rm -rf "$P"; mkdir -p "$P/bin" "$I" "$L/$API" "$OUT/deb"

# Headers: the C library, the kernel interface, then what Ubuntu packages from the Android sources.
cp -r "$B/libc/include/." "$I"
for d in asm-generic linux misc mtd rdma scsi sound video xen drm; do cp -r "$B/libc/kernel/uapi/$d" "$I"; done
cp -r "$B/libc/kernel/uapi/asm-arm64/asm" "$I"
cp -r --update=none "$B/libc/kernel/android/uapi/." "$I"
(cd "$OUT/deb" && for p in android-platform-frameworks-native-headers android-libnativehelper-dev android-liblog-dev libvulkan-dev; do
  ls "$p"_*.deb >/dev/null 2>&1 || apt-get download -qq "$p"; dpkg-deb -x "$p"_*.deb x; done)
X=$OUT/deb/x/usr/include
cp -r --update=none "$X/android/android/." "$I/android"
cp "$X/android/log.h" "$I/android"
# The packaged headers predate the message argument of this macro.
sed -i -E 's/__DEPRECATED_IN\(([0-9]+)\)/__DEPRECATED_IN(\1, "")/' "$I"/android/*.h
cp "$X/android/jni.h" "$I"; cp -r "$X/vulkan" "$X/vk_video" "$I"
# The one header no package carries. These declarations are the documented interface.
cat > "$I/android/native_window.h" <<'H'
#pragma once
#include <stdint.h>
#include <sys/cdefs.h>
__BEGIN_DECLS
typedef struct ARect { int32_t left, top, right, bottom; } ARect;
typedef struct ANativeWindow ANativeWindow;
void ANativeWindow_acquire(ANativeWindow* window);
void ANativeWindow_release(ANativeWindow* window);
int32_t ANativeWindow_getWidth(ANativeWindow* window);
int32_t ANativeWindow_getHeight(ANativeWindow* window);
__END_DECLS
H
printf '#pragma once\n#include <android/native_window.h>\n' > "$I/android/rect.h"

mkdir -p "$P/rt"; ln -s "$("$LLVM/clang" -print-resource-dir)/include" "$P/rt/include"
# The wrapper sets what Google's clang has built in. Blood compiles for API 28, whose C code would
# emulate thread-local storage. The app needs API 29, so the real one is used.
printf '#!/bin/sh\nexec "%s/clang" --sysroot="%s" -resource-dir="%s" --rtlib=compiler-rt --unwindlib=none -fno-emulated-tls -Qunused-arguments "$@"\n' "$LLVM" "$R" "$P/rt" > "$P/bin/clang"
printf '#!/bin/sh\nexec "%s/ld.lld" "$@"\n' "$LLVM" > "$P/bin/ld.lld"
for t in llvm-nm llvm-readelf llvm-strip; do ln -sf "$LLVM/$t" "$P/bin/$t"; done
chmod +x "$P/bin/clang" "$P/bin/ld.lld"
CC="$P/bin/clang --target=aarch64-linux-android$API"

# Startup files, from the C library's own sources.
C=$B/libc/arch-common/bionic
$CC -O2 -fPIC -I"$B/libc" -c "$C/crtbegin_so.c" -o "$L/$API/crtbegin_so.o"
# The end file only marks the end of unwind data, and lld writes that mark itself.
echo | $CC -x assembler -c - -o "$L/$API/crtend_so.o"
# Blood looks for the API 28 folder to recognize an NDK.
ln -s $API "$L/28"

# Link-time libraries: names only, from the published symbol lists. The phone supplies the code.
# A symbol newer than the API level is left out, so using one fails here and never on the phone.
stub() { # NAME SYMBOL_FILE
  sed 's/.*/__attribute__((visibility("default"))) void &(void) {}/' "$2" > "$OUT/$1.c"
  $CC -w -fno-builtin -ffreestanding -nostdlib -shared -Wl,-soname,lib"$1".so "$OUT/$1.c" -o "$L/$API/lib$1.so"
}
for m in libc libm libdl; do
  python3 - "$B/$m/$m.map.txt" $API > "$OUT/$m.txt" <<'Y'
import re, sys
out = set()
for block in re.findall(r'^(\w+) \{(.*?)^\}', open(sys.argv[1]).read(), re.S | re.M):
    if re.search('PRIVATE|PLATFORM', block[0]): continue
    for line in block[1].split('local:')[0].splitlines():
        hit = re.match(r'\s+(\w+);\s*(?:#(.*))?$', line)
        if not hit: continue
        tags = (hit[2] or '').split()
        since = [int(t.split('=')[1]) for t in tags if re.match(r'introduced(-arm64)?=\d+$', t)]
        arch = [t for t in tags if t in ('arm', 'arm64', 'x86', 'x86_64', 'riscv64')]
        if any(s > int(sys.argv[2]) for s in since) or arch and 'arm64' not in arch: continue
        if {'platform-only', 'llndk', 'apex', 'systemapi', 'bootstrap'} & set(tags): continue
        out.add(hit[1])
print('\n'.join(sorted(out)))
Y
  stub "${m#lib}" "$OUT/$m.txt"
done
printf '%s\n' __android_log_print __android_log_write __android_log_vprint __android_log_assert > "$OUT/log.txt"
printf '%s\n' ANativeWindow_acquire ANativeWindow_release ANativeWindow_getWidth ANativeWindow_getHeight ANativeWindow_fromSurface \
  ALooper_forThread ALooper_prepare ALooper_acquire ALooper_release ALooper_addFd ALooper_removeFd ALooper_pollOnce ALooper_wake \
  AChoreographer_getInstance AChoreographer_postFrameCallback AChoreographer_postFrameCallbackDelayed \
  AConfiguration_new AConfiguration_delete AConfiguration_fromAssetManager AConfiguration_getDensity AConfiguration_getKeysHidden AConfiguration_getKeyboard AConfiguration_getUiModeNight \
  AInputQueue_attachLooper AInputQueue_detachLooper AInputQueue_getEvent AInputQueue_preDispatchEvent AInputQueue_finishEvent \
  AInputEvent_getType AInputEvent_getSource AInputEvent_getDeviceId \
  AKeyEvent_getAction AKeyEvent_getKeyCode AKeyEvent_getMetaState AKeyEvent_getRepeatCount AKeyEvent_getEventTime AKeyEvent_getFlags AKeyEvent_getScanCode \
  AMotionEvent_getAction AMotionEvent_getPointerCount AMotionEvent_getPointerId AMotionEvent_getX AMotionEvent_getY AMotionEvent_getEventTime AMotionEvent_getAxisValue AMotionEvent_getHistorySize AMotionEvent_getHistoricalX AMotionEvent_getHistoricalY AMotionEvent_getHistoricalEventTime AMotionEvent_getMetaState AMotionEvent_getButtonState AMotionEvent_getFlags \
  ANativeActivity_finish ANativeActivity_showSoftInput ANativeActivity_hideSoftInput ANativeActivity_setWindowFlags ANativeActivity_setWindowFormat > "$OUT/android.txt"
# Clang adds these two archives to every Android link. Nothing here needs their contents, and a
# missing function still fails the link.
echo | $CC -x assembler -c - -o "$OUT/empty.o"
mkdir -p "$P/rt/lib/linux/aarch64"
"$LLVM/llvm-ar" rcs "$P/rt/lib/linux/libclang_rt.builtins-aarch64-android.a" "$OUT/empty.o"
"$LLVM/llvm-ar" rcs "$P/rt/lib/linux/aarch64/libunwind.a" "$OUT/empty.o"
stub log "$OUT/log.txt"; stub android "$OUT/android.txt"
echo "$OUT is ready for ANDROID_NDK_HOME"
