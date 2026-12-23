#!/bin/bash
# 一键构建 7zz（三个 ABI）与 libbrotlijni.so，并复制到 app 的 jniLibs。
# 用法: ./build-all.sh [arm64-v8a armeabi-v7a x86_64]
set -e
HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$HERE/.." && pwd)"
ABIS=("${@:-arm64-v8a armeabi-v7a x86_64}")
if [ "$#" -eq 0 ]; then ABIS=(arm64-v8a armeabi-v7a x86_64); fi

chmod +x "$HERE/build-7zz.sh" "$HERE/build-brotli-jni.sh"

for abi in "${ABIS[@]}"; do
  echo "================ $abi: 7zz"
  "$HERE/build-7zz.sh" "$abi"
  echo "================ $abi: libbrotlijni.so"
  "$HERE/build-brotli-jni.sh" "$abi"

  dst="$ROOT/app/src/main/jniLibs/$abi"
  mkdir -p "$dst"
  cp -f "$HERE/out/$abi/7zz" "$dst/lib7zs.so"
  cp -f "$HERE/out/$abi/libbrotlijni.so" "$dst/libbrotlijni.so"
  echo "-- $abi 已复制到 $dst"
done

echo
echo "完成。下一步："
echo "  ./gradlew :app:assembleRelease"
