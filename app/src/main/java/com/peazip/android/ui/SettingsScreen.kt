package com.peazip.android.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions
import com.peazip.android.R
import com.peazip.android.core.ArchiveFormat
import com.peazip.android.core.CompressionLevel
import com.peazip.android.data.ExtractLocation
import com.peazip.android.data.OverwriteMode
import com.peazip.android.data.Settings
import com.peazip.android.data.ThemeMode
import com.peazip.android.vm.MainViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: MainViewModel) {
    val s = vm.settings.value

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                navigationIcon = {
                    IconButton(onClick = { vm.closeSettings() }) {
                        Icon(painterResource(R.drawable.ic_back), "返回", Modifier.size(22.dp))
                    }
                },
                title = {
                    Column {
                        Text("设置", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                        Text("压缩 / 解压 / 界面 / 高级", fontSize = 11.sp)
                    }
                }
            )
        }
    ) { pad ->
        Column(
            Modifier
                .padding(pad)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(12.dp)
        ) {
            Section("压缩默认值", R.drawable.ic_archive) {
                Label("默认格式")
                Chips(
                    options = ArchiveFormat.entries.filter { it.canCreate },
                    selected = s.defaultFormat,
                    label = { it.label },
                    onSelect = { f -> vm.updateSettings { it.copy(defaultFormat = f) } }
                )
                Label("压缩级别")
                Chips(
                    options = CompressionLevel.entries,
                    selected = s.level,
                    label = { it.label },
                    onSelect = { l -> vm.updateSettings { it.copy(level = l) } }
                )
                Spacer(Modifier.height(6.dp))
                var volume by remember(s.volumeMb) { mutableStateOf(s.volumeMb.toString()) }
                OutlinedTextField(
                    value = volume,
                    onValueChange = { v ->
                        volume = v.filter(Char::isDigit)
                        vm.updateSettings { it.copy(volumeMb = volume.toIntOrNull() ?: 0) }
                    },
                    label = { Text("默认分卷大小（MB，0 = 不分卷）", fontSize = 12.sp) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                SwitchRow("加密文件名（7z -mhe）", s.encryptNames) { v ->
                    vm.updateSettings { it.copy(encryptNames = v) }
                }
                SwitchRow("ZIP 用 AES-256 加密", s.zipAes) { v ->
                    vm.updateSettings { it.copy(zipAes = v) }
                }
                SwitchRow("固实压缩（更小、更慢）", s.solid) { v ->
                    vm.updateSettings { it.copy(solid = v) }
                }
                SwitchRow("压缩后删除源文件（慎用）", s.deleteSourceAfterCreate) { v ->
                    vm.updateSettings { it.copy(deleteSourceAfterCreate = v) }
                }
                SwitchRow("排除系统垃圾文件（.DS_Store / __MACOSX 等）", s.excludeJunk) { v ->
                    vm.updateSettings { it.copy(excludeJunk = v) }
                }
            }

            Section("解压默认值", R.drawable.ic_extract) {
                Label("默认解压位置")
                Chips(
                    options = ExtractLocation.entries,
                    selected = s.extractLocation,
                    label = { it.label },
                    onSelect = { m -> vm.updateSettings { it.copy(extractLocation = m) } }
                )
                Label("同名文件")
                Chips(
                    options = OverwriteMode.entries,
                    selected = s.overwriteMode,
                    label = { it.label },
                    onSelect = { m -> vm.updateSettings { it.copy(overwriteMode = m) } }
                )
            }

            Section("浏览与界面", R.drawable.ic_folder) {
                SwitchRow("显示隐藏文件", s.showHidden) { v ->
                    vm.updateSettings { it.copy(showHidden = v) }
                    vm.refresh()
                }
                SwitchRow("点击压缩包直接浏览内容", s.openArchiveOnTap) { v ->
                    vm.updateSettings { it.copy(openArchiveOnTap = v) }
                }
                Label("主题")
                Chips(
                    options = ThemeMode.entries,
                    selected = s.themeMode,
                    label = { it.label },
                    onSelect = { m -> vm.updateSettings { it.copy(themeMode = m) } }
                )
            }

            Section("高级", R.drawable.ic_settings) {
                Label("压缩线程数")
                Chips(
                    options = listOf(0, 1, 2, 4, 8),
                    selected = s.threads,
                    label = { if (it == 0) "自动" else "$it" },
                    onSelect = { n -> vm.updateSettings { it.copy(threads = n) } }
                )
                Label("任务日志保留行数")
                Chips(
                    options = listOf(100, 200, 500),
                    selected = s.logLines,
                    label = { "$it" },
                    onSelect = { n -> vm.updateSettings { it.copy(logLines = n) } }
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("缓存", fontSize = 13.sp)
                        Text(
                            "临时文件 ${vm.settings.cacheSize()}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(onClick = {
                        vm.settings.clearCache()
                        vm.notify("缓存已清理")
                    }) { Text("清理") }
                }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { vm.resetSettings() }) { Text("恢复默认设置") }
            }

            Section("关于与许可", R.drawable.ic_test) {
                Text("PeaZip for Android 1.4.0", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "压缩引擎：${vm.backendVersion ?: if (vm.engine.isReady()) "7za" else "未加载"}",
                    fontSize = 12.sp
                )
                Text(
                    "后端：${vm.engine.binary.absolutePath}",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Text("支持格式", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Text(
                    "创建：7z、ZIP、TAR、GZIP、BZIP2、XZ、LZ4、Brotli\n" +
                        "解压：以上全部 + ZSTD(.zst)、RAR/RAR5、CAB、ISO、UDF、WIM、DMG、CHM、NSIS、\n" +
                        "LZH、ARJ、CPIO、RPM、DEB、XAR、VHD/VHDX、VMDK、QCOW2、VDI、APFS、SquashFS、\n" +
                        "Ext2-4、HFS、NTFS、CramFS、MSI(Compound)、分卷(.001)\n" +
                        "LZ4 / Brotli 由 App 自身实现（lz4-java + libbrotli），不走 7-Zip 引擎",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Text("许可与来源", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Text(
                    "PeaZip：LGPLv3（https://peazip.github.io）\n" +
                        "7-Zip 26.01 引擎：LGPL / 7-Zip License（RAR 解码含 unRAR 许可限制条款）\n" +
                        "lz4-java：Apache-2.0　brotli：MIT\n" +
                        "图标：PeaZip 官方主题包（main 16px/96px）与 256px 格式图标、官方 logo",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun Section(title: String, icon: Int, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(icon), null, Modifier.size(20.dp), tint = Color.Unspecified)
                Spacer(Modifier.width(8.dp))
                Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            HorizontalDivider(
                Modifier.padding(vertical = 8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant
            )
            content()
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(
        text,
        fontSize = 12.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
    )
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun <T> Chips(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        options.forEach { option ->
            FilterChip(
                selected = option == selected,
                onClick = { onSelect(option) },
                label = { Text(label(option), fontSize = 11.sp) }
            )
        }
    }
}

/** 供主题色读取的辅助扩展（保持 Settings 与主题解耦） */
val Settings.isDark: Boolean?
    get() = when (themeMode) {
        ThemeMode.SYSTEM -> null
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
