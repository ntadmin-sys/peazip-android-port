package com.peazip.android.core

import java.io.File

/** 文件浏览条目 */
data class FsEntry(
    val file: File,
    val isDir: Boolean,
    val size: Long,
    val modified: Long
) {
    val name: String get() = file.name
    val path: String get() = file.absolutePath
    val isArchive: Boolean get() = !isDir && ArchiveFormats.isArchiveName(file.name)
    val isSymlink: Boolean get() = runCatching { file.canonicalPath != file.absolutePath }.getOrDefault(false)
}

/** 压缩包内条目 */
data class ArchiveEntry(
    val path: String,
    val isDir: Boolean,
    val size: Long,
    val packedSize: Long,
    val modified: String,
    val crc: String,
    val encrypted: Boolean,
    val method: String
)

/** 归档内某一层的节点：文件或聚合后的目录（目录大小=子树解压后总和） */
data class ArchiveNode(
    val path: String,
    val name: String,
    val isDir: Boolean,
    val size: Long,
    val packedSize: Long,
    val fileCount: Int,
    val modified: String,
    val crc: String,
    val encrypted: Boolean,
    val method: String
)

data class ArchiveListing(
    val archivePath: String,
    val type: String,
    val physicalSize: Long,
    val entries: List<ArchiveEntry>,
    val encryptedHeader: Boolean
) {
    val fileCount: Int get() = entries.count { !it.isDir }
    val dirCount: Int get() = entries.count { it.isDir }
    val totalSize: Long get() = entries.sumOf { if (it.isDir) 0L else it.size }
}

/** 支持的归档格式（7za 后端） */
enum class ArchiveFormat(val label: String, val ext: String, val typeArg: String, val canCreate: Boolean) {
    SEVENZIP("7Z", "7z", "7z", true),
    ZIP("ZIP", "zip", "zip", true),
    TAR("TAR", "tar", "tar", true),
    GZIP("GZIP", "gz", "gzip", true),
    BZIP2("BZIP2", "bz2", "bzip2", true),
    XZ("XZ", "xz", "xz", true),
    // 7-Zip 26 只支持解 .zst（-tzstd 创建会报 E_NOTIMPL），由 7zz 负责
    ZSTD("ZSTD", "zst", "zstd", false),
    // LZ4 / Brotli 由 App 自己实现（lz4-java / libbrotli），不走 7zz
    LZ4("LZ4", "lz4", "lz4", true),
    BROTLI("Brotli", "br", "br", true);

    companion object {
        fun ofType(type: String): ArchiveFormat? =
            entries.firstOrNull { it.typeArg.equals(type, true) || it.ext.equals(type, true) }
    }
}

object ArchiveFormats {
    private val known = setOf(
        "7z", "zip", "zipx", "rar", "tar", "gz", "tgz", "bz2", "tbz", "tbz2",
        "xz", "txz", "lzma", "z", "zst", "tzst", "lz4", "tlz4", "lz", "lz5",
        "cab", "iso", "arj", "lzh", "cpio", "rpm", "deb", "001", "br", "tbr",
        // ZIP 容器的其他常见后缀：APK 就是标准 ZIP，只是后缀不同
        "apk", "apks", "xapk", "aab", "jar", "war", "ear", "ipa", "vsix",
        // 办公文档 / 电子书同样是 ZIP 容器，7-Zip 可直接浏览
        "docx", "docm", "xlsx", "xlsm", "pptx", "pptm", "odt", "ods", "odp", "epub", "kmz"
    )

    fun isArchiveName(name: String): Boolean {
        val lower = name.lowercase()
        val ext = lower.substringAfterLast('.', "")
        if (ext in known) return true
        return lower.endsWith(".tar.gz") || lower.endsWith(".tar.bz2") ||
            lower.endsWith(".tar.xz") || lower.endsWith(".tar.zst") ||
            lower.endsWith(".tar.lz4") || lower.endsWith(".tar.br")
    }

    fun guessFormat(name: String): ArchiveFormat? {
        val lower = name.lowercase()
        return when {
            lower.endsWith(".7z") -> ArchiveFormat.SEVENZIP
            lower.endsWith(".zip") || lower.endsWith(".zipx") -> ArchiveFormat.ZIP
            lower.endsWith(".tar") -> ArchiveFormat.TAR
            lower.endsWith(".tar.gz") || lower.endsWith(".tgz") -> ArchiveFormat.GZIP
            lower.endsWith(".tar.bz2") || lower.endsWith(".tbz") -> ArchiveFormat.BZIP2
            lower.endsWith(".xz") || lower.endsWith(".txz") -> ArchiveFormat.XZ
            lower.endsWith(".zst") || lower.endsWith(".tzst") -> ArchiveFormat.ZSTD
            lower.endsWith(".gz") || lower.endsWith(".tgz") -> ArchiveFormat.GZIP
            lower.endsWith(".bz2") || lower.endsWith(".tbz") -> ArchiveFormat.BZIP2
            else -> null
        }
    }
}

enum class CompressionLevel(val mx: Int, val label: String) {
    STORE(0, "仅存储"),
    FASTEST(1, "最快"),
    FAST(3, "快速"),
    NORMAL(5, "标准"),
    MAX(7, "较大压缩"),
    ULTRA(9, "极限压缩")
}

data class CreateRequest(
    val format: ArchiveFormat,
    val level: CompressionLevel,
    val password: String,
    val encryptFileNames: Boolean,
    val volumeMb: Int,
    val solid: Boolean,
    val outputFile: File,
    val inputs: List<File>,
    val deleteSource: Boolean = false
)

/** 后台任务状态 */
data class TaskState(
    val visible: Boolean = false,
    val title: String = "",
    val percent: Int = 0,
    val detail: String = "",
    val log: List<String> = emptyList(),
    val running: Boolean = false,
    val cancelled: Boolean = false,
    val exitCode: Int? = null,
    val summary: String = ""
) {
    val done: Boolean get() = visible && !running
    val success: Boolean get() = exitCode == 0
}

data class ArchiveView(
    val path: String,
    val listing: ArchiveListing? = null,
    val loading: Boolean = true,
    val error: String? = null
)

fun humanSize(bytes: Long): String {
    if (bytes < 0) return "-"
    if (bytes < 1024) return "$bytes B"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble() / 1024.0
    var idx = 0
    while (value >= 1024 && idx < units.size - 1) {
        value /= 1024.0
        idx++
    }
    return if (value >= 100) "${value.toInt()} ${units[idx]}" else String.format("%.1f %s", value, units[idx])
}
