package com.peazip.android.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import org.json.JSONArray

/** 一条 SAF 授权（持久化的目录树） */
data class SafRoot(
    val uri: String,
    val label: String,
    /** 树的文档 id，形如 "primary:Music" 或 "XXXX-XXXX:" */
    val docId: String
) {
    val isWholeCard: Boolean get() = docId.substringAfter(':', "").isEmpty()
    val volume: String get() = docId.substringBefore(':', "")
}

/** SAF 里的一项（只读浏览用） */
data class SafEntry(
    val docId: String,
    val name: String,
    val isDir: Boolean,
    val size: Long,
    val modified: Long
)

/**
 * SAF（存储访问框架）授权管理。
 *
 * 设计要点：**每张卡/每个目录只授权一次**，按树持久化多条记录，
 * 撤销时调用 releasePersistableUriPermission，避免用户反复被弹授权框。
 */
object SafGrants {

    private const val PREF = "peazip_saf"
    private const val KEY = "roots"

    fun list(context: Context): List<SafRoot> {
        val raw = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getString(KEY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val uri = o.optString("uri").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                SafRoot(
                    uri = uri,
                    label = o.optString("label", "受保护目录"),
                    docId = o.optString("docId", treeDocId(uri))
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun save(context: Context, roots: List<SafRoot>) {
        val arr = JSONArray()
        roots.forEach { r ->
            arr.put(
                org.json.JSONObject()
                    .put("uri", r.uri)
                    .put("label", r.label)
                    .put("docId", r.docId)
            )
        }
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putString(KEY, arr.toString()).apply()
    }

    private fun treeDocId(uri: String): String =
        runCatching { DocumentsContract.getTreeDocumentId(Uri.parse(uri)) }.getOrDefault("")

    /** 授权后立即持久化；同一个 uri 重复授权只保留一条 */
    fun add(context: Context, uri: Uri): SafRoot? {
        val rw = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        val ok = runCatching { context.contentResolver.takePersistableUriPermission(uri, rw) }.isSuccess ||
            // 只读授权（例如 Android/data 这类只给了读权限的提供方）要退回单读再试
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }.isSuccess
        if (!ok) return null
        val docId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull() ?: return null
        val label = queryDisplayName(context, uri, docId) ?: docId
        val root = SafRoot(uri.toString(), label, docId)
        val next = list(context).filterNot { it.uri == root.uri } + root
        save(context, next)
        return root
    }

    /**
     * 整卡授权的选择器 Intent：用 EXTRA_INITIAL_URI 直接定位到该卡根目录，
     * 一次授权覆盖整张卡（避免用户在目录树里来回找）。
     */
    fun wholeCardIntent(volumeUuid: String): Intent? {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        runCatching {
            val initial = DocumentsContract.buildDocumentUri(
                "com.android.externalstorage.documents", "$volumeUuid:"
            )
            intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, initial)
        }
        return intent
    }

    fun remove(context: Context, root: SafRoot) {
        runCatching {
            context.contentResolver.releasePersistableUriPermission(
                Uri.parse(root.uri),
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
        save(context, list(context).filterNot { it.uri == root.uri })
    }

    fun clear(context: Context) {
        list(context).forEach { remove(context, it) }
    }

    private fun queryDisplayName(context: Context, treeUri: Uri, docId: String): String? = runCatching {
        val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        context.contentResolver.query(
            uri,
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null
        )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()

    /** 列出某目录下的子项（parentDocId 为空则列树根） */
    fun children(context: Context, root: SafRoot, parentDocId: String? = null): List<SafEntry> {
        val treeUri = Uri.parse(root.uri)
        val parent = parentDocId?.takeIf { it.isNotEmpty() } ?: root.docId
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parent)
        val out = ArrayList<SafEntry>()
        runCatching {
            context.contentResolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED
                ),
                null, null, null
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    val name = c.getString(1) ?: id
                    val mime = c.getString(2).orEmpty()
                    val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                    val size = if (c.isNull(3)) 0L else c.getLong(3)
                    val mod = if (c.isNull(4)) 0L else c.getLong(4)
                    out.add(SafEntry(id, name, isDir, size, mod))
                }
            }
        }
        return out.sortedWith(
            compareByDescending<SafEntry> { it.isDir }.thenBy { it.name.lowercase() }
        )
    }

    /** docId 的父级 docId（到根就返回空串） */
    fun parentDocId(root: SafRoot, docId: String): String? {
        val rest = docId.substringAfter(':', "")
        if (rest.isEmpty() || !rest.contains('/')) return null
        return root.volume + ":" + rest.substringBeforeLast('/')
    }
}
