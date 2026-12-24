package com.mremotedroid.app.remote.ssh

import android.net.Uri
import java.io.FileNotFoundException
import android.content.Context
import android.util.Log
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.Session
import com.jcraft.jsch.SftpException
import com.jcraft.jsch.SftpProgressMonitor
import com.mremotedroid.app.R
import com.mremotedroid.app.remote.RemoteSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.InputStream
import java.util.concurrent.Executors

/**
 * A file browser over SFTP on its own SSH connection (through the jump host when the
 * connection has one). ChannelSftp is not thread-safe, so every operation runs on one
 * worker thread, in order.
 */
class SftpSession(
    context: Context,
    nodeId: String,
    title: String,
    tag: String,
    private val target: SshTarget,
    private val jump: SshTarget?
) : RemoteSession(nodeId, title, tag) {

    data class Entry(
        val name: String,
        val directory: Boolean,
        val link: Boolean,
        val size: Long,
        val modified: Long,
        val permissions: String
    )

    sealed interface State {
        data class Connecting(val message: String) : State
        data class Ready(val path: String, val entries: List<Entry>) : State
        data class Ended(val message: String) : State
    }

    /** A running upload or download; [total] is -1 when unknown. */
    data class Transfer(
        val name: String,
        val upload: Boolean,
        val done: Long,
        val total: Long,
        /** Position in a folder copy; [files] is 0 for a single file. */
        val file: Int = 0,
        val files: Int = 0
    )

    private val appContext = context.applicationContext
    private val worker = Executors.newSingleThreadExecutor()
    @Volatile private var session: Session? = null
    @Volatile private var tunnel: SshTunnel? = null
    @Volatile private var sftp: ChannelSftp? = null
    @Volatile private var closed = false
    @Volatile private var cancelTransfer = false

    private val _state = MutableStateFlow<State>(State.Connecting(appContext.getString(R.string.remote_connecting, "${target.host}:${target.port}")))
    val state: StateFlow<State> = _state
    private val _transfer = MutableStateFlow<Transfer?>(null)
    val transfer: StateFlow<Transfer?> = _transfer
    /** One-shot messages: errors of single operations, finished transfers. */
    val message = MutableStateFlow<String?>(null)

    private var path = "."

    fun connect() = worker.execute {
        try {
            val s = if (jump != null) {
                _state.value = State.Connecting(appContext.getString(R.string.tunnel_connecting, jump.title))
                val t = SshTunnel(appContext, jump).also { tunnel = it }
                try {
                    t.open(ask = { ask(it) })
                } catch (e: Exception) {
                    throw TunnelException(e)
                }
                SshConnect.open(appContext, target, { ask(it) }, connectHost = "127.0.0.1", connectPort = t.forward(target.host, target.port))
            } else {
                SshConnect.open(appContext, target, { ask(it) })
            }
            session = s
            if (closed) return@execute
            val channel = s.openChannel("sftp") as ChannelSftp
            channel.connect(SshConnect.CONNECT_TIMEOUT_MS)
            sftp = channel
            path = runCatching { channel.home }.getOrNull() ?: channel.pwd()
            list()
        } catch (e: Exception) {
            Log.w(TAG, "sftp connect failed", e)
            end(
                when {
                    closed -> appContext.getString(R.string.remote_closed)
                    e is TunnelException -> appContext.getString(
                        R.string.tunnel_failed, jump?.title.orEmpty(), SshConnect.describe(appContext, e.cause as Exception)
                    )
                    else -> SshConnect.describe(appContext, e)
                }
            )
        }
    }

    /** Lists [path]: folders first, then files, by name; "." and ".." left out. */
    private fun list() {
        val channel = sftp ?: return
        @Suppress("UNCHECKED_CAST")
        val raw = channel.ls(path) as java.util.Vector<ChannelSftp.LsEntry>
        val entries = raw.filter { it.filename != "." && it.filename != ".." }.map { e ->
            val a = e.attrs
            Entry(
                name = e.filename,
                directory = a.isDir || (a.isLink && isDirectoryLink(channel, e.filename)),
                link = a.isLink,
                size = a.size,
                modified = a.mTime * 1000L,
                permissions = a.permissionsString
            )
        }.sortedWith(compareByDescending<Entry> { it.directory }.thenBy { it.name.lowercase() })
        _state.value = State.Ready(path, entries)
    }

    private fun isDirectoryLink(channel: ChannelSftp, name: String): Boolean =
        runCatching { channel.stat(child(name)).isDir }.getOrDefault(false)

    private fun child(name: String) = if (path.endsWith("/")) path + name else "$path/$name"

    /** Runs [block] on the worker, reporting a failure as a message and refreshing after. */
    private fun op(refresh: Boolean = true, block: (ChannelSftp) -> Unit) = worker.execute {
        val channel = sftp ?: return@execute
        try {
            block(channel)
        } catch (e: Exception) {
            Log.w(TAG, "sftp operation failed", e)
            message.value = describe(e)
            if (!channel.isConnected) return@execute end(appContext.getString(R.string.remote_closed))
        }
        if (refresh) runCatching { list() }.onFailure { message.value = describe(it as Exception) }
    }

    fun open(name: String) = op(refresh = false) { channel ->
        val next = channel.realpath(child(name))
        val previous = path
        path = next
        try {
            list()
        } catch (e: Exception) {
            path = previous
            throw e
        }
    }

    fun up() = op(refresh = false) { channel ->
        if (path == "/") return@op
        path = channel.realpath(child(".."))
        list()
    }

    fun goTo(newPath: String) = op(refresh = false) { channel ->
        val previous = path
        path = channel.realpath(newPath.ifBlank { "/" })
        try {
            list()
        } catch (e: Exception) {
            path = previous
            throw e
        }
    }

    fun refresh() = op { }

    fun mkdir(name: String) = op { it.mkdir(child(name)) }

    fun rename(from: String, to: String) = op { it.rename(child(from), child(to)) }

    /** Deletes a file, or an empty folder. */
    fun delete(entry: Entry) = op {
        if (entry.directory && !entry.link) {
            try {
                it.rmdir(child(entry.name))
            } catch (e: SftpException) {
                // servers answer a plain "Failure" for a folder that still has files in it
                if (e.id == ChannelSftp.SSH_FX_FAILURE) throw SftpException(e.id, appContext.getString(R.string.sftp_folder_not_empty))
                throw e
            }
        } else {
            it.rm(child(entry.name))
        }
    }

    fun exists(name: String): Boolean =
        (state.value as? State.Ready)?.entries?.any { it.name == name } == true

    /** Copies the remote file [entry] into [file], just created for it. */
    fun download(entry: Entry, file: LocalFile) = transfer(entry.name, upload = false, total = entry.size) { channel ->
        // Android's own Downloads app crashes when the file it has just created is deleted
        // at once, so an empty one stays
        fetch(channel, child(entry.name), file, deleteEmpty = false)
        0
    }

    /** Part of a file must not pass for the whole: what isn't complete is deleted. */
    private fun fetch(channel: ChannelSftp, path: String, file: LocalFile, deleteEmpty: Boolean) {
        val progress = Progress()
        var complete = false
        try {
            file.write().use { channel.get(path, it, progress) }
            complete = !stopped
        } finally {
            if (!complete && (deleteEmpty || progress.copied > 0)) file.delete()
        }
    }

    private fun send(channel: ChannelSftp, input: InputStream, path: String) {
        input.use { channel.put(it, path, Progress(), ChannelSftp.OVERWRITE) }
        if (stopped) runCatching { channel.rm(path) }
    }

    /** Uploads [input] (closed afterwards) as [name] into the current folder. */
    fun upload(name: String, size: Long, input: () -> InputStream?) = transfer(name, upload = true, total = size) { channel ->
        send(channel, input() ?: throw FileNotFoundException(name), child(name))
        0
    }

    /** Copies a remote folder with everything inside into the picked local folder. */
    fun downloadFolder(entry: Entry, target: LocalTree) = transfer(entry.name, upload = false, total = -1) { channel ->
        val folders = ArrayList<String>()
        val files = ArrayList<Pair<String, Long>>()
        fun walk(relative: String) {
            if (stopped) return
            folders += relative
            @Suppress("UNCHECKED_CAST")
            val list = channel.ls(child(join(entry.name, relative))) as java.util.Vector<ChannelSftp.LsEntry>
            list.filter { it.filename != "." && it.filename != ".." }.forEach { e ->
                val path = join(relative, e.filename)
                // a link to a folder could lead in circles, so only links to files are followed
                val attrs = if (e.attrs.isLink) runCatching { channel.stat(child(join(entry.name, path))) }.getOrNull() else e.attrs
                when {
                    attrs == null || (attrs.isDir && e.attrs.isLink) -> Unit
                    attrs.isDir -> walk(path)
                    attrs.isReg -> files += path to attrs.size
                }
            }
        }
        walk("")
        val created = HashMap<String, Uri>()
        folders.forEach { path ->
            if (stopped) return@forEach
            created[path] = target.createFolder(
                if (path.isEmpty()) null else created.getValue(path.substringBeforeLast('/', "")),
                path.substringAfterLast('/').ifEmpty { entry.name }
            )
        }
        copyAll(channel, files.map { it.first }, files.sumOf { it.second }) { i ->
            val (path, _) = files[i]
            val file = target.createFile(created.getValue(path.substringBeforeLast('/', "")), path.substringAfterLast('/'))
            fetch(channel, child(join(entry.name, path)), file, deleteEmpty = true)
        }
    }

    /** Copies a picked local folder with everything inside into the current remote folder. */
    fun uploadFolder(name: String, source: LocalTree) = transfer(name, upload = true, total = -1) { channel ->
        val items = source.list { !stopped }
        fun ensureFolder(path: String) {
            if (runCatching { channel.stat(path).isDir }.getOrDefault(false)) return
            channel.mkdir(path)
        }
        ensureFolder(child(name))
        items.filter { it.directory }.forEach { if (!stopped) ensureFolder(child(join(name, it.path))) }
        val files = items.filterNot { it.directory }
        copyAll(channel, files.map { it.path }, files.sumOf { it.size }) { i ->
            send(channel, source.open(files[i]), child(join(name, files[i].path)))
        }
    }

    private fun join(folder: String, name: String) = when {
        folder.isEmpty() -> name
        name.isEmpty() -> folder
        else -> "$folder/$name"
    }

    /** Copies files one by one; one that fails is counted and the others still go. */
    private fun copyAll(channel: ChannelSftp, paths: List<String>, total: Long, copy: (Int) -> Unit): Int {
        var failed = 0
        paths.forEachIndexed { i, path ->
            if (stopped) return failed
            _transfer.value = _transfer.value?.copy(name = path, total = total, file = i + 1, files = paths.size)
            try {
                copy(i)
            } catch (e: Exception) {
                if (stopped) return failed
                if (!channel.isConnected) throw e
                Log.w(TAG, "file not copied", e)
                failed++
            }
        }
        return failed
    }

    fun cancelTransfer() {
        cancelTransfer = true
    }

    private val stopped get() = cancelTransfer || closed

    /**
     * Runs a copy with its progress shown. However it ends (done, cancelled, failed), the
     * progress goes away and the user is told. [block] returns how many files failed.
     */
    private fun transfer(name: String, upload: Boolean, total: Long, block: (ChannelSftp) -> Int) = op(refresh = upload) { channel ->
        cancelTransfer = false
        _transfer.value = Transfer(name, upload, 0, total)
        try {
            val failed = block(channel)
            message.value = when {
                stopped -> appContext.getString(R.string.sftp_cancelled, name)
                failed > 0 -> appContext.getString(R.string.sftp_partly, name, failed)
                else -> appContext.getString(R.string.sftp_done, name)
            }
        } catch (e: Exception) {
            // stopping a copy halfway makes JSch or the stream complain
            if (!cancelTransfer || !channel.isConnected) throw e
            message.value = appContext.getString(R.string.sftp_cancelled, name)
        } finally {
            _transfer.value = null
            cancelTransfer = false
        }
    }

    /** Adds one file's bytes to the shown transfer. */
    private inner class Progress : SftpProgressMonitor {
        var copied = 0L
            private set
        private var pending = 0L

        override fun init(op: Int, src: String?, dest: String?, max: Long) {
            // the size of a single file may only be known now
            _transfer.value?.let { if (it.files == 0 && it.total <= 0 && max > 0) _transfer.value = it.copy(total = max) }
        }

        override fun count(count: Long): Boolean {
            copied += count
            pending += count
            if (pending > 64 * 1024) flush()
            return !stopped
        }

        override fun end() = flush()

        private fun flush() {
            _transfer.value = _transfer.value?.let { it.copy(done = it.done + pending) }
            pending = 0
        }
    }

    private fun describe(e: Exception): String = when {
        e is FileNotFoundException -> appContext.getString(R.string.sftp_local_failed, e.message.orEmpty())
        e is SftpException && e.id == ChannelSftp.SSH_FX_PERMISSION_DENIED -> appContext.getString(R.string.sftp_denied)
        e is SftpException && e.id == ChannelSftp.SSH_FX_NO_SUCH_FILE -> appContext.getString(R.string.sftp_not_found)
        e is SftpException && e.id == ChannelSftp.SSH_FX_FAILURE ->
            e.message?.takeIf { it != "Failure" && !it.startsWith("SSH_FX") } ?: appContext.getString(R.string.sftp_failed, "Failure")
        else -> appContext.getString(R.string.sftp_failed, e.message ?: e.javaClass.simpleName)
    }

    private fun end(message: String) {
        closeConnections()
        _transfer.value = null
        _state.value = State.Ended(message)
    }

    private fun closeConnections() {
        runCatching { sftp?.disconnect() }
        runCatching { session?.disconnect() }
        runCatching { tunnel?.close() }
    }

    override fun disconnect() {
        closed = true
        cancelTransfer = true
        answer(null)
        Thread { closeConnections() }.start()
        worker.shutdown()
    }

    private class TunnelException(cause: Exception) : Exception(cause)

    private companion object {
        const val TAG = "SftpSession"
    }
}
