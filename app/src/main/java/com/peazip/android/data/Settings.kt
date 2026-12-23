package com.peazip.android.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.peazip.android.core.ArchiveFormat
import com.peazip.android.core.CompressionLevel
import com.peazip.android.core.humanSize
import java.io.File

/** 同名文件处理（对应 7za 的 -ao* 开关） */
enum class OverwriteMode(val label: String, val arg: String) {
    OVERWRITE("覆盖", "-aoa"),
    SKIP("跳过已有", "-aos"),
    RENAME("自动重命名", "-aou")
}

/** 默认解压位置 */
enum class ExtractLocation(val label: String) {
    SUBFOLDER("同名文件夹"),
    CURRENT("当前目录")
}

enum class ThemeMode(val label: String) {
    SYSTEM("跟随系统"),
    LIGHT("浅色"),
    DARK("深色")
}

data class Settings(
    // 压缩
    val defaultFormat: ArchiveFormat = ArchiveFormat.SEVENZIP,
    val level: CompressionLevel = CompressionLevel.NORMAL,
    val volumeMb: Int = 0,
    val encryptNames: Boolean = true,
    val zipAes: Boolean = true,
    val solid: Boolean = true,
    val deleteSourceAfterCreate: Boolean = false,
    val excludeJunk: Boolean = true,
    // 解压
    val extractLocation: ExtractLocation = ExtractLocation.SUBFOLDER,
    val overwriteMode: OverwriteMode = OverwriteMode.OVERWRITE,
    // 浏览与界面
    val showHidden: Boolean = false,
    val openArchiveOnTap: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    // 高级
    val threads: Int = 0,
    val logLines: Int = 200
)

class SettingsRepository(context: Context) {

    private val sp = context.getSharedPreferences("peazip_settings", Context.MODE_PRIVATE)
    private val cacheDir: File = context.cacheDir

    var value by mutableStateOf(load())
        private set

    fun update(block: (Settings) -> Settings) {
        value = block(value)
        save(value)
    }

    fun reset() {
        value = Settings()
        sp.edit().clear().apply()
    }

    fun cacheSize(): String = runCatching {
        cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }.getOrDefault(0L).let { humanSize(it) }

    fun clearCache() {
        runCatching { cacheDir.listFiles()?.forEach { it.deleteRecursively() } }
    }

    private fun load(): Settings {
        val d = Settings()
        fun str(key: String, def: String) = sp.getString(key, def) ?: def
        fun flag(key: String, def: Boolean) = sp.getBoolean(key, def)
        fun num(key: String, def: Int) = sp.getInt(key, def)
        return Settings(
            defaultFormat = runCatching { ArchiveFormat.valueOf(str("format", d.defaultFormat.name)) }
                .getOrDefault(d.defaultFormat),
            level = runCatching { CompressionLevel.valueOf(str("level", d.level.name)) }
                .getOrDefault(d.level),
            volumeMb = num("volume", d.volumeMb),
            encryptNames = flag("encNames", d.encryptNames),
            zipAes = flag("zipAes", d.zipAes),
            solid = flag("solid", d.solid),
            deleteSourceAfterCreate = flag("delSource", d.deleteSourceAfterCreate),
            excludeJunk = flag("excludeJunk", d.excludeJunk),
            extractLocation = runCatching { ExtractLocation.valueOf(str("extractLoc", d.extractLocation.name)) }
                .getOrDefault(d.extractLocation),
            overwriteMode = runCatching { OverwriteMode.valueOf(str("overwrite", d.overwriteMode.name)) }
                .getOrDefault(d.overwriteMode),
            showHidden = flag("showHidden", d.showHidden),
            openArchiveOnTap = flag("openOnTap", d.openArchiveOnTap),
            themeMode = runCatching { ThemeMode.valueOf(str("theme", d.themeMode.name)) }
                .getOrDefault(d.themeMode),
            threads = num("threads", d.threads),
            logLines = num("logLines", d.logLines)
        )
    }

    private fun save(s: Settings) {
        sp.edit()
            .putString("format", s.defaultFormat.name)
            .putString("level", s.level.name)
            .putInt("volume", s.volumeMb)
            .putBoolean("encNames", s.encryptNames)
            .putBoolean("zipAes", s.zipAes)
            .putBoolean("solid", s.solid)
            .putBoolean("delSource", s.deleteSourceAfterCreate)
            .putBoolean("excludeJunk", s.excludeJunk)
            .putString("extractLoc", s.extractLocation.name)
            .putString("overwrite", s.overwriteMode.name)
            .putBoolean("showHidden", s.showHidden)
            .putBoolean("openOnTap", s.openArchiveOnTap)
            .putString("theme", s.themeMode.name)
            .putInt("threads", s.threads)
            .putInt("logLines", s.logLines)
            .apply()
    }
}
