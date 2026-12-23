#!/bin/bash
# 便捷入口：编译全部 native 后端并拷进 jniLibs。
# 实际逻辑在 native/build-all.sh；此脚本仅为旧路径保留兼容。
exec "$(cd "$(dirname "$0")/../native" && pwd)/build-all.sh" "$@"
