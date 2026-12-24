package com.mremotedroid.app.data.backup

import android.content.Context
import android.net.Uri
import com.freerdp.freerdpcore.presentation.SessionIntents
import com.freerdp.freerdpcore.services.ServerCertificates
import com.mremotedroid.app.data.crypto.CredentialCrypto
import com.mremotedroid.app.data.repo.ConnectionRepository
import com.mremotedroid.app.data.settings.AppSettings
import com.mremotedroid.app.data.settings.SnippetStore
import com.mremotedroid.app.remote.ssh.HostKeyStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/** Writes everything the app keeps into one encrypted file, and reads it back. */
class BackupManager(
    context: Context,
    private val repo: ConnectionRepository,
    private val settings: AppSettings
) {
    private val context = context.applicationContext

    suspend fun create(target: Uri, password: String) = withContext(Dispatchers.IO) {
        val content = BackupContent(
            nodes = repo.allNodes(),
            credentials = repo.allCredentials(),
            snippets = SnippetStore.get(context).snippets.value,
            knownHosts = HostKeyStore.exportText(context),
            certificates = ServerCertificates.exportText(context),
            settings = mapOf(
                KEY_REACHABILITY to settings.showReachability,
                KEY_SORT to settings.sort,
                KEY_SCALE to SessionIntents.getDesktopScale(context),
                KEY_CERTIFICATES to SessionIntents.isCheckCertificates(context),
                KEY_SCREEN_ON to SessionIntents.isKeepScreenOn(context)
            )
        )
        val file = BackupCrypto.encrypt(content.toJson(CredentialCrypto::decrypt), password)
        // "wt": a shorter backup must not keep the tail of a longer file it replaces
        val out = context.contentResolver.openOutputStream(target, "wt") ?: throw IOException()
        out.use { it.write(file.toByteArray(Charsets.UTF_8)) }
    }

    /** Replaces the current data; returns how many connections and folders came back. */
    suspend fun restore(source: Uri, password: String): Int = withContext(Dispatchers.IO) {
        val input = context.contentResolver.openInputStream(source) ?: throw IOException()
        val bytes = input.use { stream ->
            val buffer = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(64 * 1024)
            while (true) {
                val n = stream.read(chunk)
                if (n < 0) break
                buffer.write(chunk, 0, n)
                if (buffer.size() > MAX_BYTES) throw BackupCrypto.NotABackupException()
            }
            buffer.toByteArray()
        }
        val text = BackupCrypto.decrypt(String(bytes, Charsets.UTF_8), password)
        // parsed completely before anything stored is touched
        val content = BackupContent.fromJson(text) { CredentialCrypto.encrypt(it) }
        repo.restore(content.nodes, content.credentials)
        SnippetStore.get(context).replaceAll(content.snippets)
        HostKeyStore.importText(context, content.knownHosts)
        ServerCertificates.importText(context, content.certificates)
        // the biometric lock is not part of a backup: restoring one must not switch it off
        content.settings.let { s ->
            (s[KEY_REACHABILITY] as? Boolean)?.let { settings.showReachability = it }
            (s[KEY_SORT] as? String)?.let { settings.sort = it }
            (s[KEY_SCALE] as? Int)?.takeIf { it in SessionIntents.SCALE_OPTIONS }?.let { SessionIntents.setDesktopScale(context, it) }
            (s[KEY_CERTIFICATES] as? Boolean)?.let { SessionIntents.setCheckCertificates(context, it) }
            (s[KEY_SCREEN_ON] as? Boolean)?.let { SessionIntents.setKeepScreenOn(context, it) }
        }
        content.nodes.size
    }

    private companion object {
        const val MAX_BYTES = 32 * 1024 * 1024
        const val KEY_REACHABILITY = "reachability"
        const val KEY_SORT = "sort"
        const val KEY_SCALE = "desktopScale"
        const val KEY_CERTIFICATES = "checkCertificates"
        const val KEY_SCREEN_ON = "keepScreenOn"
    }
}
