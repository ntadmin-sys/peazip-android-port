package com.peazip.android.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.File

/**
 * 物理路径 ↔ SAF 授权的桥接。
 *
 * 为什么需要：Android 11+ 即使拿到 MANAGE_EXTERNAL_STORAGE，可移除卷（SD 卡）上的
 * `File.delete()` 在不少 ROM 上仍会静默返回 false。这时把 `/storage/4A21-0000/a/b`
 * 映射到用户已授权的 SAF 树（`4A21-0000:`）里的同一个文档，用 DocumentsContract 删除，
 * 用户不需要再授权一次。
 */
object SafPath {

    private fun volumeOf(path: String): Pair<String, String>? {
        val tag = "/storage/emulated/0/"
        if (path.startsWith(tag)) return "primary" to path.removePrefix(tag)
        if (!path.startsWith("/storage/")) return null
        val rest = path.removePrefix("/storage/")
        val vol = rest.substringBefore('/')
        if (vol.isEmpty() || vol == "emulated" || vol == "self") return null
        val rel = rest.substringAfter('/', "")
        return vol to rel
    }

    /** 找到覆盖该路径的授权树，返回 (root, docId) */
    fun resolve(context: Context, file: File): Pair<SafRoot, String>? {
        val (vol, rel) = volumeOf(file.absolutePath) ?: return null
        for (root in SafGrants.list(context)) {
            if (root.volume != vol) continue
            val baseRest = root.docId.substringAfter(':', "")
            val base = root.docId.substringBefore(':')
            if (baseRest.isEmpty()) {
                // 整卡授权
                return root to ("$base:" + rel).trimEnd('/')
            }
            if (rel == baseRest) return root to "$base:$baseRest"
            if (rel.startsWith("$baseRest/")) {
                return root to "$base:" + rel
            }
        }
        return null
    }

    fun documentUri(root: SafRoot, docId: String): Uri =
        DocumentsContract.buildDocumentUriUsingTree(Uri.parse(root.uri), docId)

    /** 删除一个文件/目录（目录递归删除），成功返回 true */
    fun delete(context: Context, file: File): Boolean {
        val (root, docId) = resolve(context, file) ?: return false
        return runCatching { deleteDoc(context, root, docId) }.getOrDefault(false)
    }

    private fun deleteDoc(context: Context, root: SafRoot, docId: String): Boolean {
        // 先自底向上删子项（对普通文件来说 children 为空，直接跳过）
        children(context, root, docId).forEach { child ->
            runCatching { deleteDoc(context, root, child.docId) }
        }
        return DocumentsContract.deleteDocument(context.contentResolver, documentUri(root, docId))
    }

    private fun children(context: Context, root: SafRoot, docId: String): List<SafEntry> {
        val base = SafRoot(uri = root.uri, label = root.label, docId = docId)
        return SafGrants.children(context, base, docId)
    }

    /** 在某个父路径下用 SAF 建目录 */
    fun mkdir(context: Context, parent: File, name: String): Boolean {
        val (root, docId) = resolve(context, parent) ?: return false
        return runCatching {
            DocumentsContract.createDocument(
                context.contentResolver,
                documentUri(root, docId),
                DocumentsContract.Document.MIME_TYPE_DIR,
                name
            ) != null
        }.getOrDefault(false)
    }

    /** 判断某个路径是否至少有一份授权树覆盖（用于给用户更准确的原因提示） */
    fun covered(context: Context, file: File): Boolean = resolve(context, file) != null
}
