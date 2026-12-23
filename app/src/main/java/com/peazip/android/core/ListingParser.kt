package com.peazip.android.core

/** 解析 `7za l -slt` 的输出 */
object ListingParser {

    fun parse(text: String, archivePath: String): ArchiveListing {
        var type = ""
        var physical = 0L
        val entries = ArrayList<ArchiveEntry>()

        var record = LinkedHashMap<String, String>()

        fun flush() {
            if (record.isEmpty()) return
            val path = record["Path"]
            val attrs = record["Attributes"].orEmpty()
            val isHeader = record.containsKey("Type")
            if (isHeader) {
                type = record["Type"].orEmpty()
                physical = record["Physical Size"]?.toLongOrNull() ?: 0L
            } else if (!path.isNullOrEmpty()) {
                // 7-Zip 25 的 RAR/RAR5 条目用 "Folder = +" 标记目录，普通文件是 "Folder = -"
                val isDir = attrs.startsWith("D", true) || path.endsWith("/") ||
                    record["Folder"] == "+"
                entries.add(
                    ArchiveEntry(
                        path = path,
                        isDir = isDir,
                        size = record["Size"]?.toLongOrNull() ?: 0L,
                        packedSize = record["Packed Size"]?.toLongOrNull() ?: 0L,
                        modified = record["Modified"].orEmpty(),
                        crc = record["CRC"].orEmpty(),
                        encrypted = record["Encrypted"].orEmpty().startsWith("+") ||
                            record["Encrypted"] == null && record["Method"].orEmpty().contains("7zAES"),
                        method = record["Method"].orEmpty()
                    )
                )
            }
            record = LinkedHashMap()
        }

        for (raw in text.lineSequence()) {
            val line = raw.trimEnd()
            when {
                line.isBlank() -> flush()
                line.startsWith("----------") -> flush()
                line.contains(" = ") -> {
                    val idx = line.indexOf(" = ")
                    val key = line.substring(0, idx).trim()
                    // `-slt` 的条目之间只靠空行分隔，而引擎侧会把空行丢掉（进度日志里没意义），
                    // 所以这里用「重复出现 Path」作为新条目的边界，不再依赖空行。
                    if (key == "Path" && record.containsKey("Path")) flush()
                    record[key] = line.substring(idx + 3)
                }
            }
        }
        flush()

        return ArchiveListing(
            archivePath = archivePath,
            type = type,
            physicalSize = physical,
            entries = entries,
            encryptedHeader = entries.isEmpty() && text.contains("Can not open encrypted archive")
        )
    }
}
