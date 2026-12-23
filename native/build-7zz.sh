#!/bin/bash
# 交叉编译 7-Zip 26.01 的 7zz（独立控制台版，含 RAR/RAR5 解码器）为 Android 静态可执行文件
# 用法: ./build-7zz.sh <arm64-v8a|armeabi-v7a|x86_64>
# 依赖: 先跑 scripts/fetch-7zip.sh 把源码和 Android 补丁准备好
set -e
HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$HERE/.." && pwd)"
NDK="${ANDROID_NDK_ROOT:-$HOME/android-sdk/ndk/27.0.12077973}"
SRC="${Z7_SRC:-$HERE/7zip26}"
ABI="${1:?usage: build-7zz.sh <arm64-v8a|armeabi-v7a|x86_64>}"
BIN="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
OUT="$HERE/out/$ABI"
O="$HERE/work/7zz-$ABI"
API=24

if [ ! -f "$SRC/CPP/7zip/7zip_gcc.mak" ]; then
  echo "缺少 7-Zip 源码：$SRC" >&2
  echo "先执行: $ROOT/scripts/fetch-7zip.sh" >&2
  exit 1
fi

case "$ABI" in
  arm64-v8a)   TRIPLE=aarch64-linux-android ;;
  armeabi-v7a) TRIPLE=armv7a-linux-androideabi ;;
  x86_64)      TRIPLE=x86_64-linux-android ;;
  *) echo "unsupported abi: $ABI"; exit 1 ;;
esac

mkdir -p "$OUT" "$O"

# TLS 对齐桩：Android 的 bionic 要求 PT_TLS 至少 64 字节对齐，否则 exec 直接拒绝
"$BIN/${TRIPLE}${API}-clang" -O2 -fPIE -c "$SRC/C/PeaZipTlsAlign.c" -o "$O/PeaZipTlsAlign.o"

rm -f "$O/7zz" "$O/7zzs"   # OBJS 变化不会触发 make 判断，强制重链
cd "$SRC/CPP/7zip/Bundles/Alone2"
make -f makefile.gcc -j"$(nproc)" \
  CC="$BIN/${TRIPLE}${API}-clang" \
  CXX="$BIN/${TRIPLE}${API}-clang++" \
  CFLAGS_WARN_WALL= CFLAGS_WARN= \
  CFLAGS_BASE2="-fPIE" \
  MY_LIBS="-Wl,-z,max-page-size=16384" LIB2= \
  O="$O" \
  COMPL_STATIC=1 \
  2>&1 | tail -40

cp -f "$O/7zzs" "$OUT/7zz"
echo "built: $OUT/7zz"
file "$OUT/7zz" || true
