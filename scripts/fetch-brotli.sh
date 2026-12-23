#!/bin/bash
# 拉取 google/brotli v1.1.0 源码（用于编译 libbrotlijni.so）
# 上游：https://github.com/google/brotli  许可证：MIT
set -e
HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$HERE/.." && pwd)"
DEST="${BROTLI_SRC:-$ROOT/native/brotli}"
TAG="v1.1.0"
PIN="ed738e842d2fbdf2d6459e39267a633c4a9b2f5d"

if [ -f "$DEST/CMakeLists.txt" ]; then
  echo "已存在：$DEST（跳过）"
  exit 0
fi

echo ">> 克隆 google/brotli @ $TAG"
rm -rf "$DEST"
git clone --depth 1 --branch "$TAG" https://github.com/google/brotli.git "$DEST"
got="$(git -C "$DEST" rev-parse HEAD)"
if [ "$got" != "$PIN" ]; then
  echo "警告：tag $TAG 的 commit 是 $got，与记录的 $PIN 不一致" >&2
  exit 1
fi
echo "完成：$DEST"
