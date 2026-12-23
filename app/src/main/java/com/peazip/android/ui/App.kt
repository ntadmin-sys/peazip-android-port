package com.peazip.android.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.peazip.android.R
import com.peazip.android.core.ArchiveEntry
import com.peazip.android.core.ArchiveNode
import com.peazip.android.core.ArchiveFormat
import com.peazip.android.core.ArchiveView
import com.peazip.android.core.CompressionLevel
import com.peazip.android.core.ExtraCodec
import com.peazip.android.core.FsEntry
import com.peazip.android.core.humanSize
import com.peazip.android.data.ExtractLocation
import com.peazip.android.vm.MainViewModel
import com.peazip.android.vm.Screen
import com.peazip.android.vm.SortMode
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeaZipApp(vm: MainViewModel) {
    if (vm.safRoot != null) {
        SafScreen(vm)
        return
    }
    if (vm.screen == Screen.SETTINGS) {
        SettingsScreen(vm)
        return
    }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(vm.message) {
        vm.message?.let { text ->
            val result = snackbar.showSnackbar(
                message = text,
                actionLabel = if (text.contains("需 SAF 授权")) "去授权" else null
            )
            vm.consumeMessage()
            if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) {
                vm.openSettings()
            }
        }
    }

    val archive = vm.archiveView
    BackHandler(enabled = archive != null) {
        if (vm.archiveCanGoUp()) vm.archiveUp() else vm.closeArchive()
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                navigationIcon = {
                    if (archive != null) {
                        IconButton(onClick = {
                            if (vm.archiveCanGoUp()) vm.archiveUp() else vm.closeArchive()
                        }) {
                            Icon(
                                painterResource(R.drawable.ic_back),
                                if (vm.archiveCanGoUp()) "上一级" else "关闭归档",
                                Modifier.size(22.dp)
                            )
                        }
                    } else if (vm.canGoUp) {
                        IconButton(onClick = { vm.goUp() }) {
                            Icon(painterResource(R.drawable.ic_back), "上一级", Modifier.size(22.dp))
                        }
                    }
                },
                title = {
                    Column {
                        Text(
                            text = archive?.path?.let { File(it).name } ?: folderTitle(vm.currentDir),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 18.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = archive?.listing?.let {
                                "${it.type.ifEmpty { "归档" }} · ${it.fileCount} 个文件"
                            } ?: vm.entriesSummary(),
                            fontSize = 11.sp,
                            maxLines = 1
                        )
                    }
                },
                actions = {
                    if (archive == null) {
                        SortMenuButton(vm)
                        IconButton(onClick = { vm.refresh() }) {
                            Icon(painterResource(R.drawable.ic_refresh), "刷新", Modifier.size(22.dp))
                        }
                        IconButton(onClick = { vm.requestNewFolder() }) {
                            Icon(painterResource(R.drawable.ic_newfolder), "新建文件夹", Modifier.size(22.dp))
                        }
                    } else {
                        IconButton(onClick = { vm.testArchive(File(archive.path)) }) {
                            Icon(painterResource(R.drawable.ic_test), "测试", Modifier.size(22.dp))
                        }
                    }
                    IconButton(onClick = { vm.openSettings() }) {
                        Icon(painterResource(R.drawable.ic_settings), "设置", Modifier.size(22.dp))
                    }
                }
            )
        },
        bottomBar = {
            if (vm.selectionMode && archive == null) {
                SelectionBar(vm)
            }
        },
        floatingActionButton = {
            if (archive == null) {
                ExtendedFloatingActionButton(
                    onClick = { vm.openCreateDialog() },
                    icon = { Icon(painterResource(R.drawable.ic_add), null, Modifier.size(20.dp)) },
                    text = { Text("新建压缩包") }
                )
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            if (archive != null) ArchiveContent(vm, archive) else BrowserContent(vm)
        }
    }

    if (vm.showCreateDialog) CreateArchiveDialog(vm)
    vm.extractTarget?.let { ExtractDialog(vm, it) }
    if (vm.openAsPrompt != null) OpenAsArchiveDialog(vm)
    if (vm.showNewFolderDialog) NameDialog(
        title = "新建文件夹",
        label = "文件夹名称",
        onDismiss = { vm.dismissNewFolder() },
        onConfirm = { vm.createFolder(it) }
    )
    vm.passwordRequest?.let { PasswordDialog(vm, it) }
    if (vm.task.visible) TaskSheet(vm)
}

private fun folderTitle(dir: File): String =
    dir.name.ifEmpty { if (dir.absolutePath == "/") "根目录" else dir.absolutePath }

// ------------------------------------------------------------------ 文件浏览

@Composable
private fun BrowserContent(vm: MainViewModel) {
    Column(Modifier.fillMaxSize()) {
        if (!vm.engine.isReady()) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    vm.engine.unsupportedAbiHint(),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
        Breadcrumbs(vm)
        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        if (vm.browserLoading && vm.entries.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Column
        }
        if (vm.entries.isEmpty()) {
            EmptyState(
                text = vm.browserError ?: "这里没有可显示的文件",
                hint = "检查存储权限，或返回上一级"
            )
            return@Column
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 96.dp)
        ) {
            items(vm.entries, key = { it.path }) { entry ->
                FsRow(
                    vm = vm,
                    entry = entry,
                    selected = entry.path in vm.selected,
                    onClick = {
                        when {
                            vm.selectionMode -> vm.toggleSelect(entry.path)
                            entry.isDir -> vm.open(entry.file)
                            entry.isArchive && vm.settings.value.openArchiveOnTap -> vm.openArchive(entry.path)
                            entry.isArchive -> vm.notify("已在设置中关闭「点击压缩包直接浏览」")
                            else -> vm.promptOpenAs(entry.file)
                        }
                    },
                    onLongClick = { vm.toggleSelect(entry.path) }
                )
            }
        }
    }
}

@Composable
private fun Breadcrumbs(vm: MainViewModel) {
    val segments = remember(vm.currentDir) {
        val parts = vm.currentDir.absolutePath.trim('/').split('/')
        parts.mapIndexed { index, name ->
            name to File("/" + parts.take(index + 1).joinToString("/"))
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        segments.forEachIndexed { index, (name, file) ->
            if (index > 0) Text("  ›  ", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            AssistChip(
                onClick = { vm.open(file) },
                label = {
                    Text(
                        text = name.ifEmpty { "存储" },
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FsRow(
    vm: MainViewModel,
    entry: FsEntry,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(iconFor(entry)),
                contentDescription = null,
                modifier = Modifier.size(26.dp),
                tint = Color.Unspecified
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    entry.name,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = if (entry.isArchive) FontWeight.Medium else FontWeight.Normal
                )
                val meta = buildString {
                    if (!entry.isDir) append(humanSize(entry.size))
                    if (!entry.isDir && entry.modified > 0) append(" · ")
                    if (entry.modified > 0) append(vm.entryDate(entry.modified))
                }
                if (meta.isNotEmpty()) {
                    Text(
                        meta,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
            if (vm.selectionMode) {
                Checkbox(checked = selected, onCheckedChange = { vm.toggleSelect(entry.path) })
            }
        }
    }
}

private fun iconFor(entry: FsEntry): Int = when {
    entry.isDir -> R.drawable.ic_folder
    !entry.isArchive -> R.drawable.ic_file
    else -> archiveIconFor(entry.name)
}

private fun archiveIconFor(name: String): Int = when (name.substringAfterLast('.', "").lowercase()) {
    "7z" -> R.drawable.ic_type_7z
    "zip", "zipx", "jar", "apk", "apks", "xapk", "aab", "war", "ear", "ipa", "vsix",
    "docx", "docm", "xlsx", "xlsm", "pptx", "pptm", "odt", "ods", "odp", "epub", "kmz" -> R.drawable.ic_type_zip
    "rar" -> R.drawable.ic_type_rar
    "tar", "gz", "tgz", "bz2", "tbz", "xz", "txz", "zst", "lz4", "lzma", "z",
    "cab", "iso", "arj", "lzh", "cpio", "rpm", "deb", "lz4", "tlz4", "br", "tbr" -> R.drawable.ic_type_other
    else -> R.drawable.ic_archive
}

// ------------------------------------------------------------------ 选择栏

@Composable
private fun SelectionBar(vm: MainViewModel) {
    var confirmDelete by remember { mutableStateOf(false) }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除 ${vm.selected.size} 项？", fontSize = 17.sp) },
            text = { Text("删除后无法恢复（压缩包里的内容不受影响）。", fontSize = 13.sp) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    vm.deleteSelected()
                }) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("取消") }
            }
        )
    }
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, tonalElevation = 3.dp) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "已选 ${vm.selected.size}",
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
            Spacer(Modifier.weight(1f))
            ActionButton("压缩", R.drawable.ic_add) { vm.openCreateDialog() }
            ActionButton("解压", R.drawable.ic_extract) { vm.extractSelected() }
            ActionButton("删除", R.drawable.ic_delete) { confirmDelete = true }
            IconButton(onClick = { vm.clearSelection() }) {
                Icon(painterResource(R.drawable.ic_close), "取消选择", Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun ActionButton(label: String, icon: Int, onClick: () -> Unit) {
    TextButton(onClick = onClick, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp)) {
        Icon(painterResource(icon), null, Modifier.size(18.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, fontSize = 12.sp)
    }
}

// ------------------------------------------------------------------ 归档内容

@Composable
private fun ArchiveContent(vm: MainViewModel, view: ArchiveView) {
    when {
        view.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        view.error != null -> EmptyState(text = "无法读取该压缩包", hint = view.error)
        else -> {
            val listing = view.listing ?: return
            Column(Modifier.fillMaxSize()) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text("类型 ${listing.type}", fontSize = 12.sp)
                        Text(
                            "文件 ${listing.fileCount} · 文件夹 ${listing.dirCount} · 解压后 ${humanSize(listing.totalSize)}",
                            fontSize = 12.sp
                        )
                        Text(
                            "包体 ${humanSize(listing.physicalSize)}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { vm.extract(File(view.path), "", true) }) {
                                Icon(painterResource(R.drawable.ic_extract_new), null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("解压到独立目录")
                            }
                            OutlinedButton(onClick = { vm.testArchive(File(view.path)) }) {
                                Text("测试")
                            }
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                ArchiveBreadcrumb(vm, File(view.path).name)
                if (vm.archiveNodes.isEmpty()) {
                    EmptyState(
                        text = if (vm.archiveInner.isEmpty()) "这个归档里没有条目" else "这个文件夹是空的",
                        hint = null
                    )
                } else {
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(vm.archiveNodes, key = { it.path }) { node ->
                            ArchiveNodeRow(vm, node)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArchiveNodeRow(vm: MainViewModel, node: ArchiveNode) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable {
                when {
                    node.isDir -> vm.archiveEnter(node.name)
                    else -> vm.notify("${node.name}  （${humanSize(node.size)}）")
                }
            }
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(
                if (node.isDir) R.drawable.ic_folder else archiveIconFor(node.name)
            ),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = Color.Unspecified
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                node.name,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val meta = buildString {
                if (node.isDir) {
                    append("${node.fileCount} 个文件")
                    if (node.size > 0) append("  ·  ${humanSize(node.size)}")
                } else {
                    append(humanSize(node.size))
                    if (node.packedSize > 0) append("  ·  压缩后 ${humanSize(node.packedSize)}")
                    if (node.crc.isNotEmpty()) append("  ·  CRC ${node.crc}")
                }
            }
            Text(meta, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        if (node.encrypted) {
            Icon(
                painterResource(R.drawable.ic_lock),
                "加密",
                Modifier.size(14.dp),
                tint = MaterialTheme.colorScheme.primary
            )
        }
        if (node.isDir) {
            Text("›", fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** 归档内路径：归档名 › 目录 › 子目录，全部可点击跳转 */
@Composable
private fun ArchiveBreadcrumb(vm: MainViewModel, archiveName: String) {
    val inner = vm.archiveInner
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            archiveName,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.clickable { vm.archiveJumpTo("") }
        )
        var prefix = ""
        for (seg in inner.trimEnd('/').split('/').filter { it.isNotEmpty() }) {
            prefix = "$prefix$seg/"
            val target = prefix
            Text("  ›  ", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                seg,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable { vm.archiveJumpTo(target) }
            )
        }
    }
}

// ------------------------------------------------------------------ 空状态

@Composable
private fun EmptyState(text: String, hint: String?) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            painterResource(R.drawable.ic_archive),
            null,
            Modifier.size(56.dp),
            tint = Color.Unspecified
        )
        Spacer(Modifier.height(12.dp))
        Text(text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        if (hint != null) {
            Spacer(Modifier.height(10.dp))
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
            ) {
                Text(
                    hint,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp)
                )
            }
        }
    }
}

// ------------------------------------------------------------------ 排序菜单

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SortMenuButton(vm: MainViewModel) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(painterResource(R.drawable.ic_sort), "排序", Modifier.size(22.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            SortMode.entries.forEach { mode ->
                DropdownMenuItem(
                    text = {
                        Text(
                            if (mode == vm.sortMode) "${mode.label} ${if (vm.sortAscending) "↑" else "↓"}"
                            else mode.label
                        )
                    },
                    onClick = {
                        vm.setSort(mode)
                        open = false
                    }
                )
            }
        }
    }
}

// ------------------------------------------------------------------ 新建压缩包

@Composable
private fun CreateArchiveDialog(vm: MainViewModel) {
    val defaults = vm.settings.value
    var name by remember { mutableStateOf("archive") }
    var format by remember { mutableStateOf(defaults.defaultFormat) }
    var level by remember { mutableStateOf(defaults.level) }
    var password by remember { mutableStateOf("") }
    var encryptNames by remember { mutableStateOf(defaults.encryptNames) }
    var volume by remember { mutableStateOf(if (defaults.volumeMb > 0) defaults.volumeMb.toString() else "") }
    var solid by remember { mutableStateOf(defaults.solid) }
    var levelMenu by remember { mutableStateOf(false) }

    val selectedCount = vm.selectedEntries.size

    AlertDialog(
        onDismissRequest = { vm.dismissCreateDialog() },
        title = { Text("新建压缩包", fontSize = 18.sp) },
        text = {
            Column(
                Modifier
                    .heightIn(max = 460.dp)
                    .padding(top = 4.dp)
            ) {
                Text(
                    if (vm.selectionMode) "打包已选 $selectedCount 项" else "打包当前目录：${vm.currentDir.name}",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("文件名") },
                    suffix = { Text(".${
                        format.ext
                    }") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                Text("格式", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Row(
                    Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ArchiveFormat.entries.filter { it.canCreate }.forEach { f ->
                        FilterChip(
                            selected = format == f,
                            onClick = { format = f },
                            label = { Text(f.label, fontSize = 11.sp) }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                val plainCodec = format == ArchiveFormat.LZ4 || format == ArchiveFormat.BROTLI
                if (plainCodec) {
                    Text(
                        "LZ4 / Brotli 是单文件压缩：选中单个文件直接压缩；选中多项时会先打包成 .tar 再压缩" +
                            "（不支持加密与分卷）",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                }
                if (!plainCodec) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("压缩级别", fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Box {
                        OutlinedButton(onClick = { levelMenu = true }) {
                            Text(level.label, fontSize = 12.sp)
                        }
                        DropdownMenu(expanded = levelMenu, onDismissRequest = { levelMenu = false }) {
                            CompressionLevel.entries.forEach { l ->
                                DropdownMenuItem(
                                    text = { Text(l.label) },
                                    onClick = { level = l; levelMenu = false }
                                )
                            }
                        }
                    }
                }
                if (!plainCodec) OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("密码（可选）") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (format == ArchiveFormat.SEVENZIP) {
                    SwitchRow("加密文件名", encryptNames) { encryptNames = it }
                    SwitchRow("固实压缩（更小，更慢）", solid) { solid = it }
                }
                if (!plainCodec) OutlinedTextField(
                    value = volume,
                    onValueChange = { volume = it.filter(Char::isDigit) },
                    label = { Text("分卷大小 MB（0 为不分卷）") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                vm.createArchive(
                    name = name.ifBlank { "archive" },
                    format = format,
                    level = level,
                    password = password,
                    encryptNames = encryptNames,
                    volumeMb = volume.toIntOrNull() ?: 0,
                    solid = solid
                )
            }) { Text("开始压缩") }
        },
        dismissButton = { TextButton(onClick = { vm.dismissCreateDialog() }) { Text("取消") } }
    )
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

// ------------------------------------------------------------------ 解压

@Composable
private fun ExtractDialog(vm: MainViewModel, archive: File) {
    var password by remember { mutableStateOf("") }
    var separate by remember {
        mutableStateOf(vm.settings.value.extractLocation == ExtractLocation.SUBFOLDER)
    }

    AlertDialog(
        onDismissRequest = { vm.dismissExtractDialog() },
        title = { Text("解压 ${archive.name}", fontSize = 17.sp) },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(
                        selected = separate,
                        onClick = { separate = true },
                        label = { Text("解压到 ${archive.nameWithoutExtension}/", fontSize = 11.sp) }
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(
                        selected = !separate,
                        onClick = { separate = false },
                        label = { Text("解压到当前目录", fontSize = 11.sp) }
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    (archive.parentFile ?: archive).absolutePath,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                if (ExtraCodec.of(archive.name) == null) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("密码（若已加密）") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.extract(archive, password, separate) }) { Text("开始解压") }
        },
        dismissButton = { TextButton(onClick = { vm.dismissExtractDialog() }) { Text("取消") } }
    )
}

// ------------------------------------------------------------------ 通用输入

@Composable
private fun NameDialog(
    title: String,
    label: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontSize = 17.sp) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(value) }) { Text("确定") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
private fun PasswordDialog(vm: MainViewModel, file: File) {
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { vm.dismissPasswordRequest() },
        title = { Text("需要密码", fontSize = 17.sp) },
        text = {
            Column {
                Text(file.name, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("密码") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = { TextButton(onClick = { vm.submitPassword(file, password) }) { Text("打开") } },
        dismissButton = { TextButton(onClick = { vm.dismissPasswordRequest() }) { Text("取消") } }
    )
}

// ------------------------------------------------------------------ 任务进度

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskSheet(vm: MainViewModel) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val logState = rememberLazyListState()
    val task = vm.task

    LaunchedEffect(task.log.size) {
        if (task.log.isNotEmpty()) logState.animateScrollToItem(task.log.size - 1)
    }

    ModalBottomSheet(
        onDismissRequest = { if (!task.running) vm.dismissTask() },
        sheetState = sheetState
    ) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text(task.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { if (task.running) task.percent / 100f else 1f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
            )
            Spacer(Modifier.height(8.dp))
            Row {
                Text(
                    if (task.running) "进行中 · ${task.percent}%" else if (task.cancelled) "已取消" else "已完成",
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f)
                )
                if (!task.running) {
                    Text("退出码 ${task.exitCode ?: "-"}", fontSize = 12.sp)
                }
            }
            if (task.detail.isNotEmpty()) {
                Text(
                    task.detail,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            if (task.summary.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(task.summary, fontSize = 12.sp)
            }
            Spacer(Modifier.height(10.dp))
            if (task.log.isNotEmpty()) {
                LazyColumn(
                    state = logState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 160.dp)
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            RoundedCornerShape(8.dp)
                        )
                        .padding(8.dp)
                ) {
                    items(task.log.size) { index ->
                        Text(
                            task.log[index],
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                if (task.running) {
                    OutlinedButton(onClick = { vm.cancelTask() }) { Text("取消任务") }
                } else {
                    TextButton(onClick = { vm.dismissTask() }) { Text("完成") }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ 关于/许可

@Composable
private fun OpenAsArchiveDialog(vm: MainViewModel) {
    val target = vm.openAsPrompt ?: return
    AlertDialog(
        onDismissRequest = { vm.dismissOpenAs() },
        title = { Text("以压缩包方式打开？") },
        text = {
            Column {
                Text(target.name, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "将以 ZIP 容器解析这个文件。APK、JAR、AAB、DOCX 等本质上都是 ZIP，" +
                        "改过后缀的压缩包也可以这样打开。",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.confirmOpenAs() }) { Text("打开") }
        },
        dismissButton = {
            TextButton(onClick = { vm.dismissOpenAs() }) { Text("取消") }
        }
    )
}

@Composable
private fun AboutDialog(vm: MainViewModel, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("PeaZip for Android", fontSize = 17.sp) },
        text = {
            Column(
                Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text("1.1.0 · PeaZip 移植版（安卓）", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "压缩引擎：${vm.backendVersion ?: if (vm.engine.isReady()) "7za" else "未加载"}",
                    fontSize = 12.sp
                )
                Text("后端二进制：${vm.engine.binary.absolutePath}", fontSize = 10.sp)
                Spacer(Modifier.height(10.dp))
                Text("支持格式", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Text(
                    "创建：7z、ZIP、TAR、GZIP、BZIP2、XZ\n" +
                        "仅解压：ZSTD、RAR/RAR5、CAB、ISO、WIM、DMG、CHM、NSIS、LZH、ARJ、RPM、DEB 等",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Text("许可与来源", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Text(
                    "本应用界面与移植代码：随项目发布。\n" +
                        "PeaZip：LGPLv3（https://peazip.github.io）。\n" +
                        "p7zip / 7-Zip 引擎：LGPL / 7-Zip License。\n" +
                        "图标资源：PeaZip 官方主题图标（main 主题 16px/96px）与 256px 格式图标、官方 logo。",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("好") } }
    )
}

// ------------------------------------------------------------------ SAF 受保护目录

/** 受保护目录只读浏览：数据来自 DocumentsContract，与引擎的物理路径互不影响 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SafScreen(vm: MainViewModel) {
    val root = vm.safRoot ?: return
    BackHandler(enabled = true) {
        if (vm.safCanGoUp()) vm.safUp() else vm.closeSaf()
    }
    val fmt = remember { java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault()) }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                navigationIcon = {
                    IconButton(onClick = { if (vm.safCanGoUp()) vm.safUp() else vm.closeSaf() }) {
                        Icon(painterResource(R.drawable.ic_back), "返回", Modifier.size(22.dp))
                    }
                },
                title = {
                    Column {
                        Text(
                            text = root.label,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 17.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "SAF 受保护目录 · 只读浏览 · ${vm.safDocId ?: root.docId}",
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            )
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when {
                vm.safLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                vm.safError != null -> EmptyState("无法读取该目录", vm.safError)
                vm.safEntries.isEmpty() -> EmptyState("这个目录是空的", "受保护目录只读，解压请先复制到可访问目录")
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(vm.safEntries, key = { it.docId }) { e ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (e.isDir) vm.safEnter(e) else vm.notify("${e.name}  （${humanSize(e.size)}）")
                                }
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                painterResource(if (e.isDir) R.drawable.ic_folder else R.drawable.ic_file),
                                null, Modifier.size(20.dp), tint = Color.Unspecified
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(e.name, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    buildString {
                                        if (!e.isDir) append(humanSize(e.size))
                                        if (e.modified > 0) {
                                            if (isNotEmpty()) append("  ·  ")
                                            append(fmt.format(java.util.Date(e.modified)))
                                        }
                                    },
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                            if (e.isDir) {
                                Text("›", fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}
