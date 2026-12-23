#!/bin/bash
# 用 NDK 构建 libbrotlijni.so：静态链接 google/brotli 1.1.0 的 enc/dec/common，
# 再由自写的 JNI 层（brotli_jni/）暴露 compressFile / decompressFile。
# 用法: ./build-brotli-jni.sh <arm64-v8a|armeabi-v7a|x86_64>
# 依赖: 先跑 scripts/fetch-brotli.sh
set -e
HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$HERE/.." && pwd)"
NDK="${ANDROID_NDK_ROOT:-$HOME/android-sdk/ndk/27.0.12077973}"
SRC="${BROTLI_SRC:-$HERE/brotli}"
BIN="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
ABI="${1:?usage: build-brotli-jni.sh <arm64-v8a|armeabi-v7a|x86_64>}"
API=24
BUILD="$HERE/work/brotli-$ABI"
OUT="$HERE/out/$ABI"

if [ ! -f "$SRC/CMakeLists.txt" ]; then
  echo "缺少 brotli 源码：$SRC" >&2
  echo "先执行: $ROOT/scripts/fetch-brotli.sh" >&2
  exit 1
fi

case "$ABI" in
  arm64-v8a)   TRIPLE=aarch64-linux-android ;;
  armeabi-v7a) TRIPLE=armv7a-linux-androideabi ;;
  x86_64)      TRIPLE=x86_64-linux-android ;;
  *) echo "unsupported abi: $ABI"; exit 1 ;;
esac

mkdir -p "$BUILD" "$OUT"

if [ ! -f "$BUILD/libbrotlienc.a" ]; then
  cmake -S "$SRC" -B "$BUILD" -G Ninja \
    -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI="$ABI" -DANDROID_PLATFORM="android-$API" \
    -DCMAKE_BUILD_TYPE=Release \
    -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
    -DBROTLI_DISABLE_TESTS=ON \
    -DBUILD_SHARED_LIBS=OFF > "$BUILD/configure.log" 2>&1
  ninja -C "$BUILD" brotlienc brotlidec brotlicommon > "$BUILD/ninja.log" 2>&1
fi

# -Wl,-z,max-page-size=16384：保证 Android 15 的 16 KB 页设备也能加载
"$BIN/${TRIPLE}${API}-clang" -shared -fPIC -O2 \
  -ffunction-sections -fdata-sections \
  -Wl,-z,max-page-size=16384 -Wl,--gc-sections -s \
  -o "$OUT/libbrotlijni.so" \
  "$HERE/brotli_jni/brotli_jni.c" "$HERE/brotli_jni/brotli_stream.c" \
  -I"$HERE/brotli_jni" -I"$SRC/c/include" \
  "$BUILD/libbrotlienc.a" "$BUILD/libbrotlidec.a" "$BUILD/libbrotlicommon.a" \
  -lm

echo "built: $OUT/libbrotlijni.so"
ls -lh "$OUT/libbrotlijni.so"
