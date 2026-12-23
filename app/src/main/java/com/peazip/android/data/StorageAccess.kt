package com.peazip.android.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import androidx.core.content.ContextCompat
import java.io.File

/** 存储权限状态（Android 11+ 用「所有文件访问」，之前用运行时读写权限） */
object StorageAccess {

    fun needsAllFilesPermission(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    /** 是否拿到了足够的文件访问能力 */
    fun granted(context: Context): Boolean =
        if (needsAllFilesPermission()) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }

    /** 旧版运行时权限（Android 10 及以下才需要申请） */
    fun legacyGranted(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context, Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED

    val legacyPermissions: Array<String> = arrayOf(
        Manifest.permission.READ_EXTERNAL_STORAGE,
        Manifest.permission.WRITE_EXTERNAL_STORAGE
    )

    /** 描述当前平台需要哪种授权 */
    fun requirementText(): String =
        if (needsAllFilesPermission()) {
            "Android 11 起需要「所有文件访问权限」（MANAGE_EXTERNAL_STORAGE），" +
                "它只用于本地读写，PeaZip 不联网、不上传文件。"
        } else {
            "Android 10 及以下需要存储读写权限（READ/WRITE_EXTERNAL_STORAGE）。"
        }

    /**
     * 可移除存储卡（/storage/XXXX-XXXX）。这些卷在 Android 11+ 即使有「所有文件访问」
     * 也仍然不能直接读写任意目录，需要额外做 SAF 授权。
     */
    fun removableVolumes(context: Context): List<File> {
        val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager ?: return emptyList()
        return runCatching {
            sm.storageVolumes.mapNotNull { v ->
                val dir = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) v.directory else null
                if (v.isRemovable && v.state == Environment.MEDIA_MOUNTED && dir != null) dir else null
            }
        }.getOrDefault(emptyList())
    }

    fun primaryRoot(): File? = Environment.getExternalStorageDirectory()?.takeIf { it.exists() }

    /** 没有权限时也能用的沙盒目录 */
    fun sandboxDir(context: Context): File =
        File(context.filesDir, "PeaZip").apply { mkdirs() }

    /**
     * 探测目录是否真的可写。Android 上 `File.delete()` 不会给出原因（只返回 false），
     * 所以失败后补一次真实写入探测，才能给用户说得清的理由。
     */
    fun writeProbe(dir: File): String {
        if (!dir.isDirectory) return "目标不是目录"
        val probe = File(dir, ".peazip_probe_${System.nanoTime()}")
        return try {
            if (probe.createNewFile()) {
                val deleted = probe.delete()
                if (deleted) "目录可写" else "能建文件但删不掉（文件系统只读或 SELinux 限制）"
            } else {
                "目录不可写（createNewFile 返回 false）"
            }
        } catch (e: Exception) {
            "目录不可写：${e.javaClass.simpleName} ${e.message ?: ""}".trim()
        }
    }

    /** 是否位于可移除卷 */
    fun onRemovableVolume(path: String): Boolean {
        if (!path.startsWith("/storage/")) return false
        val vol = path.removePrefix("/storage/").substringBefore('/')
        return vol.isNotEmpty() && vol != "emulated" && vol != "self"
    }

    /** 当前平台的权限页 Intent 目标（设置里显示用） */
    fun apiSummary(): String =
        if (needsAllFilesPermission()) "Android 11+ · 所有文件访问" else "Android 10- · 存储读写"
}
