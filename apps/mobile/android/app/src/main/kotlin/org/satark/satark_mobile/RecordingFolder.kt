package org.satark.satark_mobile

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.util.concurrent.Executor

internal data class FolderItem(val id: String, val name: String, val folder: Boolean, val modified: Long) {
    companion object {
        fun visible(name: String, mime: String) = mime == Document.MIME_TYPE_DIR ||
            mime.startsWith("audio/") || name.substringAfterLast('.', "").lowercase() in
            setOf("m4a","wav","mp3","amr","aac","ogg","opus","flac","3gp","mka")
    }
}

internal fun hasRecordingFolder(saved: String?, readable: List<String>) =
    saved != null && saved in readable

/** Browses one granted directory at a time. Never opens audio until the user selects it. */
internal class RecordingFolder(private val activity: Activity, private val worker: Executor) {
    private val resolver get() = activity.contentResolver
    private val prefs get() = activity.getSharedPreferences("signal_debug",0)
    private val saved get() = prefs.getString("recordingTree",null)?.let { Uri.parse(it) }
    private val read = Intent.FLAG_GRANT_READ_URI_PERMISSION
    private var chosen: ((Uri?) -> Unit)? = null
    private var setup: ((Boolean) -> Unit)? = null
    private var dialog: AlertDialog? = null
    private var generation = 0

    fun configured() = hasRecordingFolder(saved?.toString(),
        resolver.persistedUriPermissions.filter { it.isReadPermission }.map { it.uri.toString() })

    fun forget() {
        saved?.let { runCatching { resolver.releasePersistableUriPermission(it,read) } }
        prefs.edit().remove("recordingTree").apply()
        finish(null)
    }

    private fun finish(uri: Uri?) {
        generation++
        dialog?.dismiss()
        dialog = null
        val callback = chosen
        val settings = setup
        chosen = null
        setup = null
        callback?.invoke(uri)
        settings?.invoke(uri != null)
    }

    fun configure(done: (Boolean) -> Unit) {
        if (chosen != null || setup != null) { done(false); return }
        setup = done
        request()
    }

    fun pick(done: (Uri?) -> Unit) {
        if (chosen != null || setup != null) { done(null); return }
        chosen = done
        val tree = saved
        if (tree == null || !configured()) request() else browse(tree)
    }

    @Suppress("DEPRECATION")
    private fun request() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(read or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                saved?.let { putExtra(DocumentsContract.EXTRA_INITIAL_URI,it) }
            }
        }
        try { activity.startActivityForResult(intent,708) }
        catch (_: Exception) { finish(null) }
    }

    fun picked(tree: Uri?) {
        if (setup == null && chosen == null) return
        if (tree == null || tree.scheme != "content" || !DocumentsContract.isTreeUri(tree)) {
            finish(null)
            return
        }
        try {
            resolver.takePersistableUriPermission(tree,read)
            val old = saved
            prefs.edit().putString("recordingTree",tree.toString()).apply()
            if (old != null && old != tree) runCatching { resolver.releasePersistableUriPermission(old,read) }
        } catch (_: SecurityException) {
            android.widget.Toast.makeText(activity,"Choose a folder that allows read access.",android.widget.Toast.LENGTH_LONG).show()
            finish(null)
            return
        }
        if (setup != null) finish(tree) else browse(tree)
    }

    private fun list(tree: Uri, id: String): List<FolderItem> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree,id)
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,Document.COLUMN_LAST_MODIFIED)
        val files = mutableListOf<FolderItem>()
        requireNotNull(resolver.query(children,columns,null,null,null)).use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(1) ?: continue
                val mime = cursor.getString(2).orEmpty()
                if (FolderItem.visible(name,mime)) {
                    files.add(FolderItem(cursor.getString(0),name,mime == Document.MIME_TYPE_DIR,cursor.getLong(3)))
                }
            }
        }
        return files.sortedWith(compareBy<FolderItem> { it.folder }.thenByDescending { it.modified }.thenBy { it.name })
    }

    private fun browse(tree: Uri, path: List<FolderItem> = emptyList()) {
        val version = ++generation
        val id = path.lastOrNull()?.id ?: DocumentsContract.getTreeDocumentId(tree)
        worker.execute {
            val files = runCatching { list(tree,id) }.getOrNull()
            activity.runOnUiThread {
                if (version != generation || activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                val title = path.lastOrNull()?.name ?: id.substringAfterLast('/').substringAfterLast(':')
                val builder = AlertDialog.Builder(activity)
                    .setTitle("Choose recording · $title")
                    .setNegativeButton("Cancel") { _,_ -> finish(null) }
                    .setPositiveButton("Change folder") { _,_ -> request() }
                    .setOnCancelListener { finish(null) }
                if (path.isNotEmpty()) builder.setNeutralButton("Up") { _,_ -> browse(tree,path.dropLast(1)) }
                if (files.isNullOrEmpty()) {
                    builder.setMessage(if (files == null) "Cannot open this folder. Choose another folder."
                        else "No audio here. For a private recording, use Phone → Call history → Share → Satark, or save a copy in this folder.")
                } else {
                    val labels = files.map { item ->
                        if (item.folder) "▸  "+item.name else item.name
                    }.toTypedArray()
                    builder.setItems(labels) { _, index ->
                        val item = files[index]
                        if (item.folder) browse(tree,path+item)
                        else finish(DocumentsContract.buildDocumentUriUsingTree(tree,item.id))
                    }
                }
                dialog = builder.show()
            }
        }
    }

    fun destroy() {
        generation++
        dialog?.dismiss()
        chosen = null
        setup = null
    }
}
