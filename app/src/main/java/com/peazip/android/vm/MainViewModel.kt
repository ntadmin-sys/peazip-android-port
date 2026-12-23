package com.peazip.android.vm

import android.app.Application
import android.os.Environment
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import android.net.Uri
import androidx.compose.runtime.mutableStateListOf
import com.peazip.android.core.ArchiveEngine
import com.peazip.android.core.ArchiveEntry
import com.peazip.android.core.ArchiveFormats
import com.peazip.android.core.ArchiveFormat
import com.peazip.android.core.ArchiveListing
import com.peazip.android.core.ArchiveNode
import com.peazip.android.core.ArchiveView
import com.peazip.android.core.CompressionLevel
import com.peazip.android.core.BrotliCodec
import com.peazip.android.core.CreateRequest
import com.peazip.android.core.ExtraCodec
import com.peazip.android.core.Lz4Codec
import com.peazip.android.core.stripCodecSuffix
import com.peazip.android.core.FsEntry
import com.peazip.android.core.ListingParser
import com.peazip.android.core.TaskState
import com.peazip.android.core.humanSize
import com.peazip.android.data.ExtractLocation
import com.peazip.android.data.OverwriteMode
import com.peazip.android.data.SafEntry
import com.peazip.android.data.SafPath
import com.peazip.android.data.SafGrants
import com.peazip.android.data.SafRoot
import com.peazip.android.data.SettingsRepository
import com.peazip.android.data.StorageAccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class Screen { BROWSER, SETTINGS }

enum class SortMode(val label: String) {
    NAME("名称"), SIZE("大小"), DATE("修改时间"), TYPE("类型")
}

class MainViewModel(app: Application) : AndroidViewModel(app) {

    val engine = ArchiveEngine(app)
    val settings = SettingsRepository(app)

    var screen by mutableStateOf(Screen.BROWSER)
        private set

    private val primaryRoot: File =
        StorageAccess.primaryRoot() ?: app.filesDir

    private val sandboxRoot: File = StorageAccess.sandboxDir(app)

    /** 当前浏览根：有权限时是主存储，选「先不授权」时切到应用沙盒 */
    var storageRoot: File = primaryRoot
        private set

    var sandboxOnly by mutableStateOf(storageRoot != primaryRoot)
        private set

    // ------------------------------------------------- 存储权限 / SAF

    val safRoots = mutableStateListOf<SafRoot>()

    var safRoot by mutableStateOf<SafRoot?>(null)
        private set
    var safDocId by mutableStateOf<String?>(null)
        private set
    var safEntries by mutableStateOf<List<SafEntry>>(emptyList())
        private set
    var safLoading by mutableStateOf(false)
        private set
    var safError by mutableStateOf<String?>(null)
        private set

    init {
        safRoots.addAll(SafGrants.list(app))
    }

    fun storageGranted(): Boolean = StorageAccess.granted(getApplication())

    fun refreshSafGrants() {
        safRoots.clear()
        safRoots.addAll(SafGrants.list(getApplication()))
    }

    fun addSafGrant(uri: Uri): Boolean {
        val root = SafGrants.add(getApplication(), uri)
        if (root == null) {
            notify("授权没有持久化，请重新选择该目录（部分系统目录只允许临时访问）")
            return false
        }
        refreshSafGrants()
        notify("已授权目录：${root.label}")
        return true
    }

    fun removeSafGrant(root: SafRoot) {
        SafGrants.remove(getApplication(), root)
        refreshSafGrants()
        if (safRoot?.uri == root.uri) closeSaf()
        notify("已撤销 ${root.label}")
    }

    fun clearSafGrants() {
        SafGrants.clear(getApplication())
        refreshSafGrants()
        closeSaf()
        notify("已撤销全部 SAF 授权")
    }

    fun openSaf(root: SafRoot) {
        safRoot = root
        safDocId = null
        loadSaf()
    }

    fun closeSaf() {
        safRoot = null
        safDocId = null
        safEntries = emptyList()
        safError = null
    }

    private fun loadSaf() {
        val root = safRoot ?: return
        safLoading = true
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching { SafGrants.children(getApplication(), root, safDocId) }
            }
            res.onSuccess { safEntries = it; safError = null }
                .onFailure { safError = "无法读取该目录：${it.message}" }
            safLoading = false
        }
    }

    fun safEnter(entry: SafEntry) {
        safDocId = entry.docId
        loadSaf()
    }

    fun safCanGoUp(): Boolean = safDocId != null

    fun safUp() {
        val root = safRoot ?: return
        val current = safDocId
        if (current == null) { closeSaf(); return }
        safDocId = SafGrants.parentDocId(root, current)
        loadSaf()
    }

    /** 用户选择「先不授权」：只在应用专属目录里工作 */
    fun useSandboxOnly() {
        sandboxOnly = true
        storageRoot = sandboxRoot
        currentDir = sandboxRoot
        refresh()
    }

    /** 拿到权限后切回主存储 */
    fun usePrimaryStorage() {
        if (!storageGranted()) return
        sandboxOnly = false
        storageRoot = primaryRoot
        currentDir = primaryRoot
        refresh()
    }

    var currentDir by mutableStateOf(storageRoot)
        private set
    var entries by mutableStateOf<List<FsEntry>>(emptyList())
        private set
    var browserLoading by mutableStateOf(false)
        private set
    var browserError by mutableStateOf<String?>(null)
        private set

    var selected by mutableStateOf<Set<String>>(emptySet())
        private set
    var selectionMode by mutableStateOf(false)
        private set

    var sortMode by mutableStateOf(SortMode.NAME)
        private set
    var sortAscending by mutableStateOf(true)
        private set

    var task by mutableStateOf(TaskState())
        private set
    var archiveView by mutableStateOf<ArchiveView?>(null)
        private set

    var message by mutableStateOf<String?>(null)
        private set

    var showCreateDialog by mutableStateOf(false)
        private set
    var showNewFolderDialog by mutableStateOf(false)
        private set
    var extractTarget by mutableStateOf<File?>(null)
        private set
    var passwordRequest by mutableStateOf<File?>(null)
        private set

    var backendVersion by mutableStateOf<String?>(null)
        private set

    /** 归档内的当前目录（"" 表示根，其余形如 "res/drawable/"） */
    var archiveInner by mutableStateOf("")
        private set

    /** 当前层级的节点（文件夹聚合 + 文件） */
    var archiveNodes by mutableStateOf<List<ArchiveNode>>(emptyList())
        private set

    /** 「以压缩包方式打开」的确认目标（用于后缀不认识、但确实是压缩包的文件） */
    var openAsPrompt by mutableStateOf<File?>(null)
        private set

    /** 用 Kotlin 解码器（LZ4 / Brotli）打开的归档，解压时需要走另一条路 */
    private var extraOpen: ExtraState? = null

    private data class ExtraState(
        val source: File,
        val codec: ExtraCodec,
        val decoded: File,
        val innerTar: Boolean
    )

    /** 会话内记住各压缩包口令，避免重复输入 */
    private val passwordCache = mutableMapOf<String, String>()

    val canGoUp: Boolean get() = currentDir.absolutePath != storageRoot.absolutePath && currentDir.parentFile != null
    val selectedEntries: List<FsEntry> get() = entries.filter { it.path in selected }

    init {
        refresh()
        viewModelScope.launch {
            backendVersion = if (engine.isReady()) engine.version() else null
        }
    }

    // ---------------------------------------------------------------- 浏览

    fun refresh() {
        viewModelScope.launch {
            browserLoading = true
            browserError = null
            val dir = currentDir
            val list = withContext(Dispatchers.IO) { readDir(dir) }
            if (dir == currentDir) {
                entries = list
                browserLoading = false
                browserError = if (list.isEmpty() && !dir.canRead()) "没有读取该目录的权限" else null
            }
        }
    }

    private fun readDir(dir: File): List<FsEntry> {
        val files = dir.listFiles() ?: return emptyList()
        val list = files.mapNotNull { f ->
            if (settings.value.showHidden || !f.name.startsWith(".")) {
                runCatching {
                    FsEntry(
                        file = f,
                        isDir = f.isDirectory,
                        size = if (f.isDirectory) 0 else f.length(),
                        modified = f.lastModified()
                    )
                }.getOrNull()
            } else null
        }
        val cmp: Comparator<FsEntry> = when (sortMode) {
            SortMode.NAME -> compareBy { it.name.lowercase() }
            SortMode.SIZE -> compareBy { it.size }
            SortMode.DATE -> compareBy { it.modified }
            SortMode.TYPE -> compareBy { it.name.substringAfterLast('.', "").lowercase() }
        }
        val sorted = if (sortAscending) list.sortedWith(cmp) else list.sortedWith(cmp.reversed())
        return sorted.sortedByDescending { it.isDir }
    }

    fun open(dir: File) {
        if (!dir.isDirectory) return
        currentDir = dir
        clearSelection()
        refresh()
    }

    fun goUp() {
        val parent = currentDir.parentFile ?: return
        if (currentDir.absolutePath == storageRoot.absolutePath) return
        open(parent)
    }

    fun setSort(mode: SortMode) {
        if (sortMode == mode) sortAscending = !sortAscending else {
            sortMode = mode
            sortAscending = true
        }
        refresh()
    }

    // ---------------------------------------------------------------- 选择

    fun toggleSelect(path: String) {
        selected = if (path in selected) selected - path else selected + path
        selectionMode = selected.isNotEmpty()
    }

    fun selectAll() {
        selected = entries.map { it.path }.toSet()
        selectionMode = selected.isNotEmpty()
    }

    fun clearSelection() {
        selected = emptySet()
        selectionMode = false
    }

    fun openSettings() {
        screen = Screen.SETTINGS
    }

    fun closeSettings() {
        screen = Screen.BROWSER
        refresh()
    }

    fun updateSettings(block: (com.peazip.android.data.Settings) -> com.peazip.android.data.Settings) {
        settings.update(block)
    }

    fun resetSettings() {
        settings.reset()
        refresh()
        notify("已恢复默认设置")
    }

    fun consumeMessage() {
        message = null
    }

    fun notify(text: String) {
        message = text
    }

    // ---------------------------------------------------------------- 创建压缩包

    fun openCreateDialog() {
        showCreateDialog = true
    }

    fun dismissCreateDialog() {
        showCreateDialog = false
    }

    fun createArchive(
        name: String,
        format: ArchiveFormat,
        level: CompressionLevel,
        password: String,
        encryptNames: Boolean,
        volumeMb: Int,
        solid: Boolean
    ) {
        showCreateDialog = false
        val inputs = selectedEntries.map { it.file }.ifEmpty { listOf(currentDir) }
        if (inputs.isEmpty()) {
            message = "没有可压缩的内容"
            return
        }
        if (format == ArchiveFormat.LZ4 || format == ArchiveFormat.BROTLI) {
            createExtra(name, format, inputs)
            return
        }
        val base = name.trim().ifEmpty { "archive" }.removeSuffix(".${format.ext}")
        val out = File(currentDir, "$base.${format.ext}")
        if (out.exists()) {
            message = "${out.name} 已存在，请换一个名字"
            return
        }
        val deleteSource = settings.value.deleteSourceAfterCreate && inputs.size == 1
        startTask(
            title = "创建 ${out.name}",
            args = buildCreateArgs(inputs, out, format, level, password, encryptNames, volumeMb, solid),
            password = password,
            workDir = commonParent(inputs),
            summarize = { code, out2 ->
                if (code != 0) summarizeError(out2) else {
                    if (deleteSource) {
                        inputs.first().let { if (it.isDirectory) it.deleteRecursively() else it.delete() }
                    }
                    "已创建 ${out.name}（${humanSize(out.length())}）"
                }
            }
        )
        clearSelection()
    }

    /** LZ4 / Brotli 只能做单文件压缩；多选时先打 tar 再压缩（与 PeaZip 的 .tar.lz4 行为一致） */
    private fun createExtra(name: String, format: ArchiveFormat, inputs: List<File>) {
        val codec = when (format) {
            ArchiveFormat.LZ4 -> ExtraCodec.LZ4
            ArchiveFormat.BROTLI -> ExtraCodec.BROTLI
            else -> return
        }
        if (codec == ExtraCodec.BROTLI && !BrotliCodec.available()) {
            message = "Brotli 原生库不可用（libbrotlijni 未加载）"
            return
        }
        val base = name.trim().ifEmpty { "archive" }
            .removeSuffix(".${format.ext}")
            .removeSuffix(".tar")
        val single = inputs.size == 1 && inputs[0].isFile
        val out = File(currentDir, if (single) "$base.${format.ext}" else "$base.tar.${format.ext}")
        if (out.exists()) {
            message = "${out.name} 已存在，请换一个名字"
            return
        }
        if (single) {
            val src = inputs[0]
            runCodecTask("压缩 ${out.name}") {
                val n = when (codec) {
                    ExtraCodec.LZ4 -> Lz4Codec.compress(src, out)
                    ExtraCodec.BROTLI -> BrotliCodec.compress(src, out)
                }
                if (n < 0 || !out.exists()) {
                    out.delete()
                    throw IllegalStateException("压缩失败（错误码 $n）")
                }
                "已创建 ${out.name}（${humanSize(out.length())}，源 ${humanSize(src.length())}）"
            }
            clearSelection()
            return
        }
        if (task.running) {
            message = "已有任务在运行"
            return
        }
        val tar = File(currentDir, "$base.tar")
        if (tar.exists()) {
            message = "${tar.name} 已存在，请换一个名字"
            return
        }
        val log = ArrayList<String>()
        task = TaskState(visible = true, title = "创建 ${out.name}", running = true, percent = 0)
        viewModelScope.launch {
            val args = buildCreateArgs(
                inputs, tar, ArchiveFormat.TAR, CompressionLevel.STORE,
                "", false, 0, true
            )
            val res = engine.run(
                args = args,
                password = "",
                onLine = { line ->
                    log.add(line)
                    val limit = settings.value.logLines
                    while (log.size > limit) log.removeAt(0)
                    task = task.copy(log = log.toList(), detail = line)
                },
                onPercent = { p -> task = task.copy(percent = p * 60 / 100) },
                workDir = commonParent(inputs)
            )
            if (res.exitCode != 0) {
                tar.delete()
                val msg = summarizeError(res.output)
                task = task.copy(running = false, exitCode = res.exitCode, summary = msg, log = log.toList())
                message = msg
                return@launch
            }
            val packed = withContext(Dispatchers.IO) {
                runCatching {
                    val n = when (codec) {
                        ExtraCodec.LZ4 -> Lz4Codec.compress(tar, out)
                        ExtraCodec.BROTLI -> BrotliCodec.compress(tar, out)
                    }
                    if (n < 0) throw IllegalStateException("压缩失败（错误码 $n）")
                    tar.length()
                }
            }
            tar.delete()
            val summary = packed.fold(
                onSuccess = { "已创建 ${out.name}（${humanSize(out.length())}）" },
                onFailure = { out.delete(); "压缩失败：${it.message}" }
            )
            task = task.copy(
                running = false,
                exitCode = if (packed.isSuccess) 0 else 1,
                percent = if (packed.isSuccess) 100 else task.percent,
                summary = summary,
                log = log.toList()
            )
            if (packed.isFailure) message = summary
            refresh()
        }
        clearSelection()
    }

    private fun buildCreateArgs(
        inputs: List<File>,
        out: File,
        format: ArchiveFormat,
        level: CompressionLevel,
        password: String,
        encryptNames: Boolean,
        volumeMb: Int,
        solid: Boolean
    ): List<String> {
        val base = commonParent(inputs)
        val args = ArrayList<String>()
        args.add("a")
        args.add(out.absolutePath)
        inputs.forEach { f ->
            args.add(runCatching { f.relativeTo(base).path }.getOrDefault(f.name).ifEmpty { f.name })
        }
        args.add("-t${format.typeArg}")
        args.add("-mx=${level.mx}")
        args.add("-y")
        args.add("-bsp1")
        args.add("-bb1")
        if (format == ArchiveFormat.SEVENZIP) {
            if (encryptNames && password.isNotEmpty()) args.add("-mhe=on")
            if (!solid) args.add("-ms=off")
        }
        if (format == ArchiveFormat.ZIP && password.isNotEmpty()) {
            // ZIP 默认是弱加密，改成 AES-256（PeaZip 的默认行为）
            args.add("-mem=AES256")
        }
        if (volumeMb > 0) args.add("-v${volumeMb}m")
        val mt = settings.value.threads
        if (mt > 0) args.add("-mmt=$mt")
        if (settings.value.excludeJunk) {
            args.add("-x!__MACOSX")
            args.add("-x!.DS_Store")
            args.add("-x!Thumbs.db")
            args.add("-x!desktop.ini")
        }
        return args
    }

    /** 选中多份内容时取公共父目录，保证压缩包内路径干净 */
    private fun commonParent(files: List<File>): File {
        if (files.size == 1) {
            val f = files.first()
            return if (f.isDirectory) f.parentFile ?: f else f.parentFile ?: f
        }
        val parents = files.map { it.parentFile?.absolutePath ?: "/" }.distinct()
        return if (parents.size == 1) File(parents.first()) else currentDir
    }

    // ---------------------------------------------------------------- 解压

    fun openExtractDialog(archive: File) {
        extractTarget = archive
    }

    fun dismissExtractDialog() {
        extractTarget = null
    }

    fun extract(archive: File, password: String, separateFolder: Boolean) {
        extractTarget = null
        val extra = extraOpen
        if (extra != null && (extra.source.absolutePath == archive.absolutePath ||
                extra.decoded.absolutePath == archive.absolutePath)
        ) {
            extractExtra(extra, separateFolder)
            return
        }
        val effective = password.ifEmpty { passwordCache[archive.absolutePath] ?: "" }
        if (effective.isNotEmpty()) passwordCache[archive.absolutePath] = effective
        val dest = if (separateFolder) {
            File(archive.parentFile ?: currentDir, archive.nameWithoutExtension)
        } else {
            archive.parentFile ?: currentDir
        }
        dest.mkdirs()
        if (!dest.canWrite()) {
            message = "目标目录不可写：${dest.absolutePath}"
            return
        }
        val args = listOf(
            "x", archive.absolutePath,
            "-o${dest.absolutePath}",
            settings.value.overwriteMode.arg, "-y", "-bsp1", "-bb1"
        )
        startTask(
            title = "解压 ${archive.name}",
            args = args,
            password = effective,
            workDir = dest,
            summarize = { code, out ->
                if (code == 0) "已解压到 ${dest.absolutePath}" else summarizeError(out)
            }
        )
    }

    fun extractSelected() {
        val archives = selectedEntries.filter { !it.isDir && it.isArchive }.map { it.file }
        if (archives.isEmpty()) {
            message = "请选择压缩包文件"
            return
        }
        if (archives.size > 1) {
            message = "一次解压一个压缩包，已为你选中 ${archives.first().name}"
        }
        openExtractDialog(archives.first())
    }

    fun testArchive(archive: File, password: String = "") {
        val codec = ExtraCodec.of(archive.name)
        if (codec != null) {
            runCodecTask("校验 ${archive.name}") {
                val tmp = File(getApplication<Application>().cacheDir, "verify_${archive.name.stripCodecSuffix()}")
                tmp.delete()
                val n = when (codec) {
                    ExtraCodec.LZ4 -> Lz4Codec.decompress(archive, tmp)
                    ExtraCodec.BROTLI -> BrotliCodec.decompress(archive, tmp)
                }
                val size = tmp.length()
                tmp.delete()
                if (n < 0) throw IllegalStateException("解码失败（错误码 $n）")
                "${archive.name} 校验通过（解码后 ${humanSize(size)}）"
            }
            return
        }
        val effective = password.ifEmpty { passwordCache[archive.absolutePath] ?: "" }
        startTask(
            title = "测试 ${archive.name}",
            args = listOf("t", archive.absolutePath, "-bsp1", "-bb1"),
            password = effective,
            workDir = archive.parentFile ?: currentDir,
            summarize = { code, out ->
                if (code == 0) "${archive.name} 校验通过" else summarizeError(out)
            }
        )
    }

    // ---------------------------------------------------------------- 归档内容

    fun promptOpenAs(file: File) {
        openAsPrompt = file
    }

    fun confirmOpenAs() {
        val f = openAsPrompt ?: return
        openAsPrompt = null
        openArchive(f.absolutePath)
    }

    fun dismissOpenAs() {
        openAsPrompt = null
    }

    fun openArchive(path: String, password: String = "") {
        val codec = ExtraCodec.of(File(path).name)
        if (codec != null) {
            openExtraArchive(File(path), codec)
            return
        }
        val effective = password.ifEmpty { passwordCache[path] ?: "" }
        if (effective.isNotEmpty()) passwordCache[path] = effective
        archiveInner = ""
        archiveView = ArchiveView(path = path, loading = true)
        viewModelScope.launch {
            val res = engine.capture(listOf("l", "-slt", path), effective)
            val needsPassword = res.output.contains("Wrong password", true) ||
                res.output.contains("Enter password", true) ||
                res.output.contains("Can not open encrypted archive", true)
            if (needsPassword && password.isEmpty()) {
                archiveView = null
                passwordRequest = File(path)
                return@launch
            }
            if (res.exitCode != 0) {
                archiveView = ArchiveView(path = path, loading = false, error = summarizeError(res.output))
                return@launch
            }
            val listing: ArchiveListing = withContext(Dispatchers.Default) {
                ListingParser.parse(res.output, path)
            }
            archiveView = ArchiveView(path = path, listing = listing, loading = false)
            archiveInner = ""
            rebuildArchiveNodes()
        }
    }

    // ------------------------------------------------- 归档内目录层级

    /** 把扁平的 `-slt` 条目按当前层级折叠：只显示直接子项，子目录做聚合 */
    fun rebuildArchiveNodes() {
        val listing = archiveView?.listing ?: run {
            archiveNodes = emptyList()
            return
        }
        val prefix = archiveInner
        data class Agg(var name: String, var size: Long = 0L, var packed: Long = 0L, var files: Int = 0, var encrypted: Boolean = false)
        val dirs = LinkedHashMap<String, Agg>()
        val files = ArrayList<ArchiveNode>()

        for (e in listing.entries) {
            if (e.path.length < prefix.length || !e.path.startsWith(prefix)) continue
            val rest = e.path.substring(prefix.length)
            if (rest.isEmpty()) continue
            val slash = rest.indexOf('/')
            if (slash >= 0) {
                val name = rest.substring(0, slash)
                if (name.isEmpty()) continue
                val key = prefix + name + "/"
                val agg = dirs.getOrPut(key) { Agg(name) }
                if (!e.isDir) {
                    agg.size += e.size
                    agg.packed += e.packedSize
                    agg.files += 1
                    agg.encrypted = agg.encrypted || e.encrypted
                }
            } else {
                if (e.isDir) {
                    // 空目录：只有一条 "dir/" 记录
                    val key = prefix + e.path.removePrefix(prefix).trimEnd('/') + "/"
                    dirs.getOrPut(key) { Agg(rest.trimEnd('/')) }
                } else {
                    files.add(
                        ArchiveNode(
                            path = e.path, name = rest, isDir = false,
                            size = e.size, packedSize = e.packedSize, fileCount = 0,
                            modified = e.modified, crc = e.crc,
                            encrypted = e.encrypted, method = e.method
                        )
                    )
                }
            }
        }

        val dirNodes = dirs.map { (key, agg) ->
            ArchiveNode(
                path = key, name = agg.name, isDir = true,
                size = agg.size, packedSize = agg.packed, fileCount = agg.files,
                modified = "", crc = "", encrypted = agg.encrypted, method = ""
            )
        }.sortedBy { it.name.lowercase() }

        val fileNodes = files.sortedBy { it.name.lowercase() }
        archiveNodes = dirNodes + fileNodes
    }

    fun archiveEnter(name: String) {
        archiveInner = archiveInner + name.trimEnd('/') + "/"
        rebuildArchiveNodes()
    }

    fun archiveJumpTo(prefix: String) {
        archiveInner = if (prefix.isEmpty() || prefix.endsWith("/")) prefix else "$prefix/"
        rebuildArchiveNodes()
    }

    fun archiveUp() {
        if (archiveInner.isEmpty()) return
        val trimmed = archiveInner.trimEnd('/')
        val parent = trimmed.substringBeforeLast('/', "")
        archiveInner = if (parent.isEmpty()) "" else "$parent/"
        rebuildArchiveNodes()
    }

    fun archiveCanGoUp(): Boolean = archiveInner.isNotEmpty()

    fun closeArchive() {
        archiveView = null
        archiveInner = ""
        archiveNodes = emptyList()
        extraOpen?.decoded?.delete()
        extraOpen = null
    }

    // ------------------------------------------------- Kotlin 侧 LZ4 / Brotli

    /** .lz4 / .br：先解码到缓存；若内层是 tar，则继续交给 7zz 列目录 */
    private fun openExtraArchive(file: File, codec: ExtraCodec) {
        archiveView = ArchiveView(path = file.absolutePath, loading = true)
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(getApplication<Application>().cacheDir, "codec").apply { mkdirs() }
                    val decoded = File(dir, file.name.stripCodecSuffix())
                    decoded.delete()
                    val n = when (codec) {
                        ExtraCodec.LZ4 -> Lz4Codec.decompress(file, decoded)
                        ExtraCodec.BROTLI -> BrotliCodec.decompress(file, decoded)
                    }
                    if (n < 0) throw IllegalStateException("解码失败（错误码 $n）")
                    decoded
                }
            }
            res.onSuccess { decoded ->
                val innerTar = decoded.name.lowercase().endsWith(".tar")
                extraOpen?.decoded?.delete()
                extraOpen = ExtraState(file, codec, decoded, innerTar)
                if (innerTar) {
                    openArchive(decoded.absolutePath)
                } else {
                    val entry = ArchiveEntry(
                        path = decoded.name,
                        isDir = false,
                        size = decoded.length(),
                        packedSize = file.length(),
                        modified = "",
                        crc = "",
                        encrypted = false,
                        method = codec.label
                    )
                    archiveView = ArchiveView(
                        path = file.absolutePath,
                        loading = false,
                        listing = ArchiveListing(
                            archivePath = file.absolutePath,
                            type = codec.label,
                            physicalSize = file.length(),
                            entries = listOf(entry),
                            encryptedHeader = false
                        )
                    )
                }
            }.onFailure { e ->
                archiveView = ArchiveView(
                    path = file.absolutePath,
                    loading = false,
                    error = "无法解码 ${file.name}：${e.message}"
                )
            }
        }
    }

    private fun extractExtra(extra: ExtraState, separateFolder: Boolean) {
        val parent = extra.source.parentFile ?: currentDir
        val base = extra.source.name.stripCodecSuffix().removeSuffix(".tar")
            .ifEmpty { extra.source.nameWithoutExtension }
        val dest = if (separateFolder) File(parent, base) else parent
        if (!dest.exists() && !dest.mkdirs()) {
            message = "无法创建目录 ${dest.absolutePath}"
            return
        }
        if (!dest.canWrite()) {
            message = "目标目录不可写：${dest.absolutePath}"
            return
        }
        if (extra.innerTar) {
            startTask(
                title = "解压 ${extra.source.name}",
                args = listOf(
                    "x", extra.decoded.absolutePath,
                    "-o${dest.absolutePath}",
                    settings.value.overwriteMode.arg, "-y", "-bsp1", "-bb1"
                ),
                password = "",
                workDir = dest,
                summarize = { code, out ->
                    if (code == 0) "已解压到 ${dest.absolutePath}" else summarizeError(out)
                }
            )
            return
        }
        runCodecTask("解压 ${extra.source.name}") {
            val target = uniqueTarget(File(dest, base), settings.value.overwriteMode)
                ?: return@runCodecTask "${base} 已存在，按设置跳过"
            extra.decoded.copyTo(target, overwrite = true)
            val size = target.length()
            extra.decoded.delete()
            extraOpen = null
            archiveView = null
            "已解压 ${target.name}（${humanSize(size)}）"
        }
    }

    private fun uniqueTarget(base: File, mode: OverwriteMode): File? {
        if (!base.exists()) return base
        return when (mode) {
            OverwriteMode.OVERWRITE -> base
            OverwriteMode.SKIP -> null
            OverwriteMode.RENAME -> {
                val name = base.name
                val dot = name.lastIndexOf('.')
                val stem = if (dot > 0) name.substring(0, dot) else name
                val ext = if (dot > 0) name.substring(dot) else ""
                var i = 1
                var f: File
                do {
                    f = File(base.parentFile, "$stem ($i)$ext")
                    i++
                } while (f.exists())
                f
            }
        }
    }

    /** 跑一段纯 Kotlin 的编解码任务，统一走任务面板 */
    private fun runCodecTask(title: String, block: () -> String) {
        if (task.running) {
            message = "已有任务在运行"
            return
        }
        task = TaskState(visible = true, title = title, running = true, percent = 30)
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { block() } }
            val summary = result.getOrElse { "失败：${it.message}" }
            task = task.copy(
                running = false,
                exitCode = if (result.isSuccess) 0 else 1,
                percent = if (result.isSuccess) 100 else task.percent,
                summary = summary
            )
            if (result.isFailure) message = summary
            refresh()
        }
    }

    fun dismissPasswordRequest() {
        passwordRequest = null
    }

    fun submitPassword(file: File, password: String) {
        passwordRequest = null
        openArchive(file.absolutePath, password)
    }

    // ---------------------------------------------------------------- 任务执行

    private fun startTask(
        title: String,
        args: List<String>,
        password: String,
        workDir: File,
        summarize: (Int, String) -> String
    ) {
        if (task.running) {
            message = "已有任务在运行"
            return
        }
        val log = ArrayList<String>()
        task = TaskState(visible = true, title = title, running = true, percent = 0)
        viewModelScope.launch {
            val res = engine.run(
                args = args,
                password = password,
                onLine = { line ->
                    log.add(line)
                    val limit = settings.value.logLines
                    while (log.size > limit) log.removeAt(0)
                    task = task.copy(log = log.toList(), detail = line)
                },
                onPercent = { p -> task = task.copy(percent = p) },
                workDir = workDir
            )
            val summary = summarize(res.exitCode, res.output)
            task = task.copy(
                running = false,
                exitCode = res.exitCode,
                percent = if (res.exitCode == 0) 100 else task.percent,
                summary = summary,
                log = log.toList()
            )
            if (res.exitCode != 0) message = summary
            refresh()
        }
    }

    fun cancelTask() {
        engine.cancel()
        task = task.copy(running = false, cancelled = true, summary = "已取消")
    }

    fun dismissTask() {
        task = TaskState()
    }

    private fun summarizeError(output: String): String {
        val interesting = output.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .filter {
                it.contains("ERROR", true) || it.contains("Wrong password", true) ||
                    it.contains("Can not", true) || it.contains("Unsupported", true) ||
                    it.contains("No more files", true) || it.contains("not supported", true)
            }
            .toList()
        return interesting.lastOrNull() ?: output.lineSequence().lastOrNull { it.isNotBlank() }?.trim()
            ?: "操作失败"
    }

    // ---------------------------------------------------------------- 文件操作

    fun createFolder(name: String) {
        showNewFolderDialog = false
        val clean = name.trim()
        if (clean.isEmpty()) return
        val dir = File(currentDir, clean)
        if (!dir.exists() && currentDir.canWrite() == false) {
            // 只读卷（典型是 SD 卡）：走 SAF 建目录
            viewModelScope.launch {
                val ok = withContext(Dispatchers.IO) { SafPath.mkdir(getApplication(), currentDir, clean) }
                message = if (ok) "已创建 $clean（通过 SAF 授权）" else "无法创建目录：该位置需要 SAF 授权"
                refresh()
            }
            return
        }
        if (dir.exists()) {
            message = "已存在同名文件或文件夹"
            return
        }
        if (dir.mkdirs()) {
            message = "已创建 $clean"
            refresh()
        } else {
            message = "创建失败，请检查存储权限"
        }
    }

    fun requestNewFolder() {
        showNewFolderDialog = true
    }

    fun dismissNewFolder() {
        showNewFolderDialog = false
    }

    fun deleteSelected() {
        val targets = selectedEntries
        if (targets.isEmpty()) return
        clearSelection()
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            var ok = 0
            val failedNames = ArrayList<String>()
            var usedSaf = false
            withContext(Dispatchers.IO) {
                targets.forEach { entry ->
                    var success = runCatching {
                        if (entry.isDir) entry.file.deleteRecursively() else entry.file.delete()
                    }.getOrDefault(false)
                    if (!success) {
                        // SD 卡上 File.delete() 常静默失败：改用已授权的 SAF 树删除
                        if (SafPath.delete(ctx, entry.file)) {
                            success = true
                            usedSaf = true
                        }
                    }
                    if (success) ok++ else failedNames.add(entry.name)
                }
            }
            refresh()
            message = when {
                failedNames.isEmpty() && !usedSaf -> "已删除 $ok 项"
                failedNames.isEmpty() -> "已删除 $ok 项（通过 SAF 授权完成）"
                ok == 0 -> "删除失败：${failedNames.first()}（" +
                    when {
                        SafPath.covered(ctx, currentDir) ->
                            "SAF 授权可用但系统仍拒绝，可能被占用或为只读卷"
                        StorageAccess.onRemovableVolume(currentDir.absolutePath) ->
                            "SD 卡需 SAF 授权：${StorageAccess.writeProbe(currentDir)}"
                        else -> StorageAccess.writeProbe(currentDir)
                    } + "）"
                else -> "已删除 $ok 项，$failedNames.size 项失败：${failedNames.first()}"
            }
        }
    }

    fun entryDate(modified: Long): String =
        if (modified <= 0) "" else SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(modified))

    fun entriesSummary(): String {
        val files = entries.count { !it.isDir }
        val dirs = entries.count { it.isDir }
        return "$dirs 个文件夹 · $files 个文件"
    }
}
