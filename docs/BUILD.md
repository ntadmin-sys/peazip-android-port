# 编译说明（BUILD）

本文件描述如何从零编译出可安装的 `PeaZip-Android-<version>.apk`。
全部命令在 **Linux x86_64** 上验证通过（Ubuntu 22.04 容器，2 vCPU / 3 GB 内存）。

## 1. 环境要求

| 项目 | 版本 | 备注 |
| --- | --- | --- |
| JDK | 17（Temurin/OpenJDK 均可） | 示例路径 `/home/user/jdk17` |
| Android SDK | Platform 35、Build-Tools 35.0.0 | 示例路径 `/home/user/android-sdk` |
| Android NDK | **27.0.12077973** | 编译 7zz 与 brotli JNI 用 |
| Gradle | 8.10（自带 wrapper，见 `gradle/wrapper`） | AGP 8.7.3 / Kotlin 2.0.21 |
| CMake + Ninja | 任一近期版本 | 仅用于编译 brotli 静态库 |
| git / curl / python3 | 系统自带 | 拉取上游源码、打补丁 |
| 磁盘 | ≥ 6 GB 空闲 | 三份 7-Zip 源码 + 中间产物 |

环境变量（按需写入 `~/.bashrc`）：

```bash
export JAVA_HOME=/home/user/jdk17
export ANDROID_HOME=/home/user/android-sdk
export ANDROID_SDK_ROOT=$ANDROID_HOME
export ANDROID_NDK_ROOT=$ANDROID_HOME/ndk/27.0.12077973
export PATH=$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$PATH
```

## 2. 三步走

```bash
git clone https://github.com/<owner>/peazip-android-port.git
cd peazip-android-port

# ① 拉上游源码（7-Zip 26.01 + brotli 1.1.0）并打 Android 补丁
./scripts/fetch-7zip.sh
./scripts/fetch-brotli.sh
./scripts/fetch-lz4-jar.sh        # 校验仓库内自带的 lz4-java jar，缺失则下载
# ② 交叉编译 native 后端（三个 ABI），产物自动拷进 jniLibs
./native/build-all.sh
# ③ 编译 APK
./gradlew :app:assembleRelease
```

产物：`app/build/outputs/apk/release/app-release.apk`（未配置签名时为 `app-release-unsigned.apk`）。
调试构建：`./gradlew :app:assembleDebug`。

只编某几个 ABI（省时间）：

```bash
./native/build-all.sh arm64-v8a                       # 只出 arm64
./native/build-all.sh arm64-v8a armeabi-v7a x86_64    # 默认全量
```

只想编后端、不编 APK：

```bash
./native/build-7zz.sh arm64-v8a            # -> native/out/arm64-v8a/7zz
./native/build-brotli-jni.sh arm64-v8a     # -> native/out/arm64-v8a/libbrotlijni.so
```

## 3. 后端是怎么编出来的

### 3.1 7-Zip 26.01 → `lib7zs.so`

Android 10 起禁止在可写目录执行 ELF，因此压缩引擎以 **静态可执行文件** 形式编出，
命名为 `lib7zs.so` 放进 `jniLibs`，由系统解包到只读的 `nativeLibraryDir`（该目录允许执行），
App 侧用 `ProcessBuilder` 启动它。

`scripts/fetch-7zip.sh` 克隆上游 `ip7z/7zip` 的 `26.01` tag（commit
`8c63d71ff886bda90c86db28466287f977374237`）后做两件事：

1. 拷入 `native/patch/PeaZipTlsAlign.c`（本项目唯一的源码级补丁，见 3.2）；
2. 在 `CPP/7zip/7zip_gcc.mak` 末尾追加 `OBJS += $(O)/PeaZipTlsAlign.o`（幂等，重复执行无害）。

`native/build-7zz.sh <abi>` 用 `Bundles/Alone2/makefile.gcc` 编译 `7zzs`（静态控制台版），
关键编译参数：

```
CC/CXX   = $NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/<triple>24-clang(++)
CFLAGS_BASE2 = -fPIE
MY_LIBS  = -Wl,-z,max-page-size=16384      # 16 KB 页对齐，Android 15 新机必需
COMPL_STATIC = 1                            # 静态链接，无 libc++_shared 依赖
```

### 3.2 TLS 对齐补丁（必须保留）

早期版本在任何加密/多线程路径都会崩：`exec` 时报

```
executable's TLS segment is underaligned: alignment is 8 (skew 0),
needs to be at least 64 for ARM64 Bionic
```

原因：NDK 对 Android 目标默认使用 emulated TLS，静态链接 bionic 后
`PT_TLS.p_align` 只有 8，而 Bionic 要求 ≥ 64。`native/patch/PeaZipTlsAlign.c` 用内联汇编
造了一个 64 字节对齐的 `.tdata` 符号，把整个 TLS 段的对齐拉上去；编译后用
`readelf -lW lib7zs.so | grep TLS` 应看到 `TLS 0x... 0x40`。

### 3.3 brotli 1.1.0 → `libbrotlijni.so`

7-Zip 不支持 Brotli，Brotli 由 App 自己实现：

- `native/build-brotli-jni.sh`：用 NDK 的 CMake toolchain 编 `brotlienc/brotlidec/brotlicommon`
  静态库，再与 `native/brotli_jni/{brotli_jni.c,brotli_stream.c}` 链接成 `libbrotlijni.so`
  （`-Wl,-z,max-page-size=16384`，`NEEDED` 只有 libc/libm/libdl）。
- JNI 暴露 `compressFile` / `decompressFile` 两个方法，Kotlin 侧在 `core/ExtraCodec.kt` 的
  `object BrotliCodec` 里 `System.loadLibrary("brotlijni")`。

### 3.4 LZ4

7-Zip 任何版本都不支持 LZ4，故用纯 Java 的 lz4-java 1.8.0 实现，jar 直接放在
`app/libs/lz4-java-1.8.0.jar`（sha256 `d74a3334fb35195009b338a951f918203d6bbca3d1d359033dc33edd1cadc9ef`），
`app/build.gradle.kts` 以 `implementation(files("libs/lz4-java-1.8.0.jar"))` 引用。
**不依赖 Maven 中央仓库**，离线也能编（见 6.6）。

## 4. 签名

仓库**不含任何签名材料**。要出正式签名包，在仓库根目录建 `signing.properties`：

```properties
storeFile=peazip-release.jks
storePassword=你的口令
keyAlias=peazip
keyPassword=你的口令
```

生成 keystore：

```bash
keytool -genkeypair -v -keystore peazip-release.jks -alias peazip \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -dname "CN=Your Name, OU=Port, O=Your Org, L=City, ST=Province, C=CN"
```

`app/build.gradle.kts` 只读该文件，找不到就不打签名（产物为 `-unsigned.apk`），
因此**不要把 `signing.properties` / `*.jks` 提交到仓库**（`.gitignore` 已排除）。

## 5. 产物与校验

```bash
ls -lh app/build/outputs/apk/release/
$ANDROID_HOME/build-tools/35.0.0/apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
unzip -l app/build/outputs/apk/release/app-release.apk | grep -E 'lib/.*/lib(7zs|brotlijni)\.so'
```

APK 内应有三套 `lib/<abi>/lib7zs.so` 与 `lib/<abi>/libbrotlijni.so`
（arm64-v8a、armeabi-v7a、x86_64）。

## 6. 常见报错

### 6.1 `TLS segment is underaligned ... needs to be at least 64`
补丁没进链接。检查 `native/patch/PeaZipTlsAlign.c` 是否被拷到
`native/7zip26/C/`，以及 `CPP/7zip/7zip_gcc.mak` 末尾是否有 `OBJS += $(O)/PeaZipTlsAlign.o`；
然后删掉 `native/work/7zz-<abi>/7zzs` 重编（OBJS 变化不触发 make 重链）。

### 6.2 `7zz: Unsupported archive type` / 创建 `.zst` 返回 `E_NOTIMPL`
正常现象：`.zst` 只能解压不能创建；RAR/RAR5 只能解压（unRAR 限制）；
7-Zip 不支持 LZ4、Brotli 的归档容器——这两种格式由 App 侧编解码（先打 `.tar`）。

### 6.2.1 点了 `.apk` 没反应
1.6.0 之前 `.apk` 不在已知容器后缀表里，点击只会提示「没有内置查看器」。
现在 `ArchiveFormats.known` 已包含 apk/apks/xapk/aab/jar/war/ear/ipa/vsix/docx/xlsx/pptx/odt/epub/kmz；
仍有不认识的后缀时，点击文件会弹出「以压缩包方式打开？」确认框，走同一个 `7zz` 列表流程
（7-Zip 对 ZIP 是按文件签名识别的，改后缀也能打开）。

### 6.3 `Dependent block stream is unsupported`
写 LZ4 frame 时没有声明块独立。`core/ExtraCodec.kt` 里必须显式设置
`FLG.Bits.BLOCK_INDEPENDENCE`。

### 6.4 `library "libc.so" not found` 之类的 bionic tzdata 警告
编译期常见，可忽略；只要产物是 `-static` 的 PIE，运行时不依赖系统 libc 版本。

### 6.5 Android 15 设备加载 `libbrotlijni.so` 失败
链接时漏了 `-Wl,-z,max-page-size=16384`。用
`readelf -lW libbrotlijni.so | grep LOAD` 确认段对齐是 `0x4000`。

### 6.6 Gradle 解析依赖报 `PKIX path building failed` / SSL handshake 失败
本移植版开发环境无法直连 `dl.google.com`、`maven.aliyun.com`、`repo.maven.apache.org`
（证书链校验失败）。两个办法：

1. 给 Gradle 配代理或在 `~/.gradle/gradle.properties` 里加
   `systemProp.javax.net.ssl.trustStore=...`；
2. 离线：把 AndroidX/Compose 依赖提前缓存进 `~/.gradle/caches`，并用仓库自带的
   `app/libs/lz4-java-1.8.0.jar`（LZ4 已不依赖远程仓库）。

### 6.7 `NDK not found`
`ANDROID_NDK_ROOT` 未设置或版本不是 27.0.12077973；脚本默认取
`$HOME/android-sdk/ndk/27.0.12077973`。

## 7. 已知边界

- **无模拟器验证**：开发环境无 `/dev/kvm`，界面只能靠真机回归；后端功能可用
  x86_64 静态产物在宿主 Linux 直接跑（静态 PIE 不依赖 bionic 运行时）。
- RAR 创建、`.zst` 创建、SFX 自解压包（仅 Windows）均不支持。
- 单文件压缩 LZ4/Brotli 直出 `.lz4` / `.br`；多选内容先打包成 `.tar` 再压，得到
  `.tar.lz4` / `.tar.br`；打开时先解码到 `cache/codec/` 再交给 7zz 列目录/解压。

## 8. 许可证提醒

本项目以 LGPL-3.0 发布，7-Zip 引擎为 LGPL-2.1+ 且 RAR 部分带 unRAR 限制。
二次分发（含改包重发）必须保留 `LICENSE`、`NOTICE` 与 `docs/licenses/` 下的许可证原文，
并遵守 `NOTICE` 第 3.1 节“不得用于开发 RAR 压缩器”的要求。详见 `NOTICE`。
