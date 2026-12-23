# PeaZip for Android（非官方移植）

把 [PeaZip](https://peazip.github.io) 的「图形前端 + 7-Zip 引擎」模型搬到 Android：
界面用 Kotlin + Jetpack Compose 重写，压缩引擎是 **7-Zip 26.01 的 `7zz`** 交叉编译成的
Android 静态可执行文件，随 APK 一起打包。图标与视觉素材取自 PeaZip 官方源码包。

> 本项目是社区独立完成的**非官方移植版**，与 PeaZip s.r.l.、7-Zip 上游无隶属关系。
> 许可证为 LGPL-3.0，第三方声明见 [NOTICE](NOTICE)，编译方法见 [docs/BUILD.md](docs/BUILD.md)。

- 当前版本：**1.10.0**（versionCode 11，minSdk 26 / targetSdk 35，arm64-v8a、armeabi-v7a、x86_64）
- 引擎：7-Zip 26.01 `7zz`（静态 PIE，含 RAR/RAR5 解码器）+ google/brotli 1.1.0 JNI + lz4-java 1.8.0

## 功能

| 能力 | 说明 |
| --- | --- |
| 创建压缩包 | 7z / ZIP / TAR / GZIP / BZIP2 / XZ；压缩级别 0–9；AES-256（ZIP `-mem=AES256`）；7z 加密文件名 `-mhe=on`；分卷 `-v<N>m`；固实压缩；线程数 `-mmt` |
| 解压 | 7z / ZIP / RAR / RAR5 / TAR / GZ / BZ2 / XZ / ZST / CAB / ISO / ARJ / LZH / CPIO / DEB / RPM / LZMA / Z / 分卷 `.001` …… |
| LZ4 | 由 App 自身实现（lz4-java，frame 格式）；单文件 → `.lz4`，多选 → `.tar.lz4`；打开 `.tar.lz4` 自动解码后交给引擎 |
| Brotli | 由 App 自身的 JNI 库实现（google/brotli 1.1.0）；单文件 → `.br`，多选 → `.tar.br`；`.tar.br` 同理可浏览/解压 |
| APK 等 ZIP 容器 | `.apk` / `.apks` / `.xapk` / `.aab` / `.jar` / `.war` / `.ear` / `.ipa` / `.vsix` 以及 `.docx` `.xlsx` `.pptx` `.odt` `.epub` `.kmz` 均按 ZIP 容器浏览与解压（APK 本质就是 ZIP）；后缀被改过的容器可通过「以压缩包方式打开」强制解析 |
| 归档浏览 | 按目录层级浏览：根目录只显示直接子项，文件夹显示「N 个文件 · 解压后大小」，可逐级进入、面包屑跳转、返回键逐级退回 |
| 归档条目信息 | `7zz l -slt` 解析：原始/压缩后大小、CRC、加密标记、压缩方法 |
| 完整性测试 | `7zz t` |
| 批量任务 | 实时进度（解析 `-bsp1` 百分比）、可滚动日志、可取消 |
| 文件管理 | 多级目录浏览、面包屑、排序、多选、新建文件夹、批量删除 |
| 设置中心 | 压缩默认值 / 解压默认值 / 浏览与界面 / 高级 / **存储与权限** / 关于，持久化在 `SharedPreferences` |
| 存储权限 | 状态实时回显；「所有文件访问」（Android 11+）与旧版读写权限分流申请；可只使用应用专属目录 |
| SD 卡删除/建目录 | `File.delete()` 在外置卡上失败时自动映射到已授权的 SAF 树用 `DocumentsContract` 删除（含递归），无需重复授权；失败时给出真实原因（写探测结果） |
| SAF 受保护目录 | 整卡或单目录授权一次即长期有效（`takePersistableUriPermission`），可撤销单条/全部；只读浏览 `Android/data`、`Android/obb`、外置卡目录 |
| 界面 | 浅色/深色主题（PeaZip 绿配色），中文与英文资源 |

### 格式能力边界（实测，不夸大）

| 格式 | 创建 | 解压 | 备注 |
| --- | --- | --- | --- |
| 7z | ✅ | ✅ | 支持加密文件名、分卷、固实 |
| zip | ✅ | ✅ | AES-256 |
| tar / gz / bz2 / xz | ✅ | ✅ | 创建时格式名用全称（`-tgzip` 而非 `-tgz`） |
| zst | ❌ | ✅ | 7-Zip 的 `-tzstd` 创建返回 `E_NOTIMPL`，故只解不压 |
| rar / rar5 | ❌ | ✅ | 引擎含 unRAR 派生的解码器，**按 unRAR 限制不得用于实现 RAR 压缩** |
| lz4 | ✅ | ✅ | 7-Zip 不支持，由 App 用 lz4-java 实现 |
| br | ✅ | ✅ | 7-Zip 不支持，由 App 用 brotli JNI 实现 |
| apk / jar / aab / docx 等 ZIP 容器 | — | ✅ | 按 zip 处理，可直接浏览 `classes.dex`、`resources.arsc`、`res/` 等 |
| SFX 自解压包 | ❌ | — | 仅 Windows 版支持 |

## 安装

从 Releases 下载 `PeaZip-Android-<version>.apk` 直接安装（Android 8.0+）。

首次启动会要求授权，二选一：

1. **授予「所有文件访问权限」**（Android 11+）/ 存储读写权限（Android 8–10）——可以读写整台设备的存储；
2. **先不授权**，只在应用专属目录 `filesDir/PeaZip` 里工作（功能受限，卸载会删数据）。

随时可在「设置 → 存储与权限」里重新授权、查看状态。Android 11+ 的 `Android/data`、`Android/obb`
和外置卡部分目录即使有「所有文件访问」也读不到，需要在同一处做 SAF 授权（整卡或整目录授权一次即可，
长期有效，可撤销）。

## 从源码编译

```bash
git clone https://github.com/<owner>/peazip-android-port.git
cd peazip-android-port
./scripts/fetch-7zip.sh && ./scripts/fetch-brotli.sh && ./scripts/fetch-lz4-jar.sh
./native/build-all.sh          # 三个 ABI 交叉编译 7zz 与 libbrotlijni.so
./gradlew :app:assembleRelease # -> app/build/outputs/apk/release/app-release.apk
```

环境要求（JDK 17 / SDK 35 / NDK 27.0.12077973 / Gradle 8.10 wrapper）、签名配置、
逐条编译参数、常见报错处理全部写在 **[docs/BUILD.md](docs/BUILD.md)**。

## 仓库结构

```
peazip-android-port/
├── app/                          Android 工程
│   ├── src/main/java/com/peazip/android/
│   │   ├── core/ArchiveEngine.kt  子进程调用、进度/日志流解析、取消
│   │   ├── core/ListingParser.kt  `-slt` 输出解析（目录判定用 Folder = +）
│   │   ├── core/ExtraCodec.kt     LZ4 / Brotli 编解码与后缀处理
│   │   ├── core/Models.kt         数据模型与格式表
│   │   ├── data/Settings.kt       设置项与 SharedPreferences
│   │   ├── ui/                    Compose 界面（浏览页 / 设置页 / 主题）
│   │   └── vm/MainViewModel.kt    业务编排
│   ├── src/main/res/              图标全部来自 PeaZip 官方主题（见 NOTICE §5）
│   └── libs/lz4-java-1.8.0.jar    Apache-2.0，随仓库分发
├── native/
│   ├── build-7zz.sh               7-Zip 26.01 → lib7zs.so（单 ABI）
│   ├── build-brotli-jni.sh        brotli → libbrotlijni.so（单 ABI）
│   ├── build-all.sh               三 ABI 全量 + 拷入 jniLibs
│   ├── patch/PeaZipTlsAlign.c     TLS 64 字节对齐补丁（本项目唯一的 7-Zip 源码改动）
│   ├── brotli_jni/                JNI 与流式编解码实现、宿主机回归测试
│   └── tools/                     旧版源码/链接列表补丁工具（历史遗留）
├── scripts/                      拉取上游源码（tag + commit 校验）
├── docs/BUILD.md                 编译说明
├── docs/licenses/                各第三方许可证原文
├── NOTICE                        第三方组件、版权、unRAR 限制、商标声明
└── LICENSE                       LGPL-3.0 原文
```

## 实现要点

- **引擎如何进 APK**：Android 10 起禁止在可写目录执行 ELF，故把静态 PIE 可执行文件命名为
  `lib7zs.so` 放入 `jniLibs`，安装时由系统解包到只读的 `nativeLibraryDir`（允许执行），
  Kotlin 侧用 `ProcessBuilder` 拉起、按行读进度并用 `-bsp1 -bb1` 取百分比。
- **TLS 对齐**：Bionic 要求 `PT_TLS.p_align ≥ 64`，否则 `exec` 直接报
  `TLS segment is underaligned`。`native/patch/PeaZipTlsAlign.c` 用内联汇编放一个 64 字节
  对齐的 `.tdata` 锚点解决；三个 ABI 均已验证 `TLS = 0x40`。
- **16 KB 页**：两套 native 产物都按 `-Wl,-z,max-page-size=16384` 链接，避免 Android 15
  的 16 KB 页设备加载失败。
- **LZ4 frame 的一个坑**：写 frame 必须显式声明 `FLG.Bits.BLOCK_INDEPENDENCE`，
  否则解码端报 `Dependent block stream is unsupported`。
- **归档层级**：`-slt` 给的是扁平全路径，界面按当前前缀折叠出「直接子项」，
  子目录做大小/文件数聚合；因此 `res/` 这类大目录不会一次刷出上千个文件。
- **`-slt` 的块分隔**：`-slt` 的条目之间**只靠空行分隔**，而引擎把进度日志的空行丢掉了，
  早期版本因此把所有条目合并成一条（列表里只看得到一个文件）。现在解析器用「重复出现
  `Path =`」作为条目边界，不再依赖空行；捕获模式也会补回空行。
- **`-slt` 的目录判定**：7-Zip 列出 RAR 条目时会写 `Folder = -`，
  不能以「存在 Folder 字段」判定目录，只能认 `Folder = +`。

## 许可证与声明

- 本项目代码：**LGPL-3.0**（`LICENSE`）。
- 7-Zip 26.01 引擎：LGPL-2.1+（`Rar*` 文件另带 unRAR 限制、`LzfseDecoder.cpp` / `ZstdDec.c`
  BSD-3、`C/Xxh64.c` BSD-2），静态链接进 `lib7zs.so`，按 LGPL §6 提供可复现源码获取与重编译脚本。
- 图标素材：PeaZip 官方主题资源，LGPL-3.0。
- brotli：MIT；lz4-java：Apache-2.0。
- 完整版权人清单、逐文件例外、商标与免责声明见 **[NOTICE](NOTICE)**。

**本移植版不提供 RAR 压缩功能**，也不得被用于开发 RAR/WinRAR 兼容压缩器。

## 致谢

PeaZip（Giorgio Tani）、7-Zip（Igor Pavlov）、google/brotli、lz4-java，
以及 AndroidX / Jetpack Compose / Kotlin 社区。
