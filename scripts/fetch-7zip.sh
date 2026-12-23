#!/bin/bash
# 拉取 7-Zip 26.01 源码并打上 Android 补丁（TLS 对齐桩 + 链接规则）
# 上游：https://github.com/ip7z/7zip  许可证：LGPL-2.1+ / 7-Zip License
set -e
HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$HERE/.." && pwd)"
DEST="${Z7_SRC:-$ROOT/native/7zip26}"
TAG="26.01"
PIN="8c63d71ff886bda90c86db28466287f977374237"

if [ -f "$DEST/CPP/7zip/7zip_gcc.mak" ]; then
  echo "已存在：$DEST（跳过下载，仅重新打补丁）"
else
  echo ">> 克隆 ip7z/7zip @ $TAG"
  rm -rf "$DEST"
  git clone --depth 1 --branch "$TAG" https://github.com/ip7z/7zip.git "$DEST"
  got="$(git -C "$DEST" rev-parse HEAD)"
  if [ "$got" != "$PIN" ]; then
    echo "警告：tag $TAG 的 commit 是 $got，与记录的 $PIN 不一致（上游可能移动了 tag）" >&2
    echo "如确认无误可继续，或用 Z7_SRC=<路径> 指定本地源码。" >&2
    exit 1
  fi
fi

# 1) TLS 对齐桩：bionic 要求 PT_TLS 至少 64 字节对齐
cp -f "$ROOT/native/patch/PeaZipTlsAlign.c" "$DEST/C/PeaZipTlsAlign.c"

# 2) 把桩对象挂进链接列表（幂等）
python3 - "$DEST/CPP/7zip/7zip_gcc.mak" <<'PY'
import sys
p = sys.argv[1]
s = open(p).read()
if 'PeaZipTlsAlign' not in s:
    s += '''
# Android: bionic 要求可执行文件 PT_TLS 至少 64 字节对齐。
# 该对象由 native/build-7zz.sh 用同一套 clang 参数预编译到 $(O)。
OBJS += $(O)/PeaZipTlsAlign.o
'''
    open(p, 'w').write(s)
    print('已为 7zip_gcc.mak 追加 TLS 对齐对象')
else:
    print('7zip_gcc.mak 已包含 TLS 对齐对象')
PY

echo "完成：$DEST"
