package com.mremotedroid.app

import com.mremotedroid.app.data.backup.BackupContent
import com.mremotedroid.app.data.backup.BackupCrypto
import com.mremotedroid.app.data.db.CredentialEntity
import com.mremotedroid.app.data.db.NodeEntity
import com.mremotedroid.app.data.settings.Snippet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupTest {
    private val iterations = 1000

    // stand-ins for the device key: "stored" text is marked so that a leak of it shows
    private val encrypt = { s: String -> "enc:$s" }
    private val decrypt = { s: String? -> s?.removePrefix("enc:").orEmpty() }

    private val folder = NodeEntity(id = "f", parentId = null, nodeType = NodeEntity.TYPE_FOLDER, name = "Office", credentialId = "c")
    private val connection = NodeEntity(
        id = "n", parentId = "f", nodeType = NodeEntity.TYPE_CONNECTION, name = "Сервер \"1\"", sortIndex = 7,
        expanded = false, protocol = "SSH", hostname = "10.0.0.5", port = 2222, username = "root", domain = "CORP",
        credentialBlob = "enc:pä\$\$", screenWidth = 1, screenHeight = 2, colorDepth = 16, fullscreen = false,
        consoleSession = true, gatewayHostname = "gw", gatewayUsername = "gu", gatewayDomain = "gd",
        gatewayCredentialBlob = "enc:gp", soundMode = 2, redirectFolder = true, privateKeyBlob = "enc:-----KEY\nabc\n",
        sshTunnelId = "t", portForwards = "L 1:a:2\nD 3", macAddress = "00:11", description = "notes",
        credentialId = NodeEntity.CREDENTIAL_INHERIT, lastConnected = 1_700_000_000_000
    )
    private val content = BackupContent(
        nodes = listOf(folder, connection),
        credentials = listOf(CredentialEntity("c", "Admin", "adm", "CORP", "enc:secret"), CredentialEntity("d", "None")),
        snippets = listOf(Snippet("s", "disk", "df -h\nls", enter = false)),
        knownHosts = "h ssh-rsa AAAA\n",
        certificates = "h:3389 AB:CD\n",
        settings = mapOf("reachability" to false, "desktopScale" to 150, "sort" to "NAME_DESC")
    )

    @Test
    fun everythingSurvivesARoundTrip() {
        val file = BackupCrypto.encrypt(content.toJson(decrypt), "correct horse", iterations)
        assertEquals(content, BackupContent.fromJson(BackupCrypto.decrypt(file, "correct horse"), encrypt))
    }

    @Test
    fun theFileShowsNothing() {
        val file = BackupCrypto.encrypt(content.toJson(decrypt), "correct horse", iterations)
        listOf("secret", "10.0.0.5", "root", "KEY", "Office").forEach { assertFalse(it, file.contains(it)) }
    }

    @Test
    fun wrongPasswordAndDamageAreTold() {
        val file = BackupCrypto.encrypt("{}", "right", iterations)
        assertThrows(BackupCrypto.WrongPasswordException::class.java) { BackupCrypto.decrypt(file, "wrong") }
        val damaged = org.json.JSONObject(file).also { it.put("data", "AAAA" + it.getString("data").drop(4)) }.toString()
        assertThrows(BackupCrypto.WrongPasswordException::class.java) { BackupCrypto.decrypt(damaged, "right") }
    }

    @Test
    fun otherFilesAreRefused() {
        val hostile = org.json.JSONObject(BackupCrypto.encrypt("{}", "p", iterations)).put("iterations", 2_000_000_000).toString()
        listOf("", "<xml/>", "{}", "{\"format\":\"other\"}", hostile).forEach {
            assertThrows(it, BackupCrypto.NotABackupException::class.java) { BackupCrypto.decrypt(it, "p") }
        }
    }

    @Test
    fun aConnectionWithoutItsFolderGoesToTheTopLevel() {
        val orphan = content.copy(nodes = listOf(connection))
        assertNull(BackupContent.fromJson(orphan.toJson(decrypt), encrypt).nodes.single().parentId)
    }
}
