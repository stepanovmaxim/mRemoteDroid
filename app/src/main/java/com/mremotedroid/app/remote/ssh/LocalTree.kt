package com.mremotedroid.app.remote.ssh

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.FileNotFoundException
import java.io.InputStream
import java.io.OutputStream

/** A file on this device that a download goes into. */
class LocalFile(private val resolver: ContentResolver, private val uri: Uri) {
    fun write(): OutputStream = resolver.openOutputStream(uri) ?: throw FileNotFoundException(uri.lastPathSegment)

    fun delete() {
        runCatching { DocumentsContract.deleteDocument(resolver, uri) }
    }
}

/** A folder the user picked with the system file picker, for copying whole folders. */
class LocalTree(private val resolver: ContentResolver, private val tree: Uri) {
    /** [path] is relative to the picked folder, with "/" between names. */
    class Item(val path: String, val directory: Boolean, val size: Long, val uri: Uri)

    private val root: Uri = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))

    val name: String
        get() = resolver.query(root, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: "folder"

    /** Everything inside, folders before their content. */
    fun list(keepGoing: () -> Boolean): List<Item> {
        val items = ArrayList<Item>()
        fun walk(documentId: String, prefix: String) {
            if (!keepGoing()) return
            val folders = ArrayList<Pair<String, String>>()
            resolver.query(
                DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentId),
                arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE),
                null, null, null
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0)
                    val path = prefix + (c.getString(1) ?: continue)
                    val directory = c.getString(2) == Document.MIME_TYPE_DIR
                    val size = if (c.isNull(3)) 0 else c.getLong(3)
                    items += Item(path, directory, size, DocumentsContract.buildDocumentUriUsingTree(tree, id))
                    if (directory) folders += id to path
                }
            }
            folders.forEach { (id, path) -> walk(id, "$path/") }
        }
        walk(DocumentsContract.getTreeDocumentId(tree), "")
        return items
    }

    fun open(item: Item): InputStream = resolver.openInputStream(item.uri) ?: throw FileNotFoundException(item.path)

    fun createFolder(parent: Uri?, name: String): Uri =
        DocumentsContract.createDocument(resolver, parent ?: root, Document.MIME_TYPE_DIR, name)
            ?: throw FileNotFoundException(name)

    fun createFile(parent: Uri, name: String): LocalFile {
        // a neutral type, so that no extension is added to the name
        val uri = DocumentsContract.createDocument(resolver, parent, "application/octet-stream", name)
            ?: throw FileNotFoundException(name)
        return LocalFile(resolver, uri)
    }
}
