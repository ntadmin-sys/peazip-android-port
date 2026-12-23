#!/bin/bash
# 获取 lz4-java 1.8.0（Apache-2.0）。仓库里已经带了一份，此脚本用于校验或重新下载。
set -e
HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$HERE/.." && pwd)"
JAR="$ROOT/app/libs/lz4-java-1.8.0.jar"
SHA="d74a3334fb35195009b338a951f918203d6bbca3d1d359033dc33edd1cadc9ef"
URLS=(
  "https://repo1.maven.org/maven2/org/lz4/lz4-java/1.8.0/lz4-java-1.8.0.jar"
  "https://maven.aliyun.com/repository/public/org/lz4/lz4-java/1.8.0/lz4-java-1.8.0.jar"
)

check() { [ -f "$JAR" ] && [ "$(sha256sum "$JAR" | cut -d' ' -f1)" = "$SHA" ]; }

if check; then
  echo "已就绪：$JAR"
  exit 0
fi

mkdir -p "$(dirname "$JAR")"
for u in "${URLS[@]}"; do
  echo ">> 下载 $u"
  if curl -fsSL --max-time 180 -o "$JAR.tmp" "$u"; then
    mv -f "$JAR.tmp" "$JAR"
    if check; then
      echo "完成：$JAR"
      exit 0
    fi
    echo "哈希不匹配，继续尝试下一个源" >&2
  fi
done
rm -f "$JAR.tmp"
echo "下载失败：请手动放入 $JAR（sha256 应为 $SHA）" >&2
exit 1
