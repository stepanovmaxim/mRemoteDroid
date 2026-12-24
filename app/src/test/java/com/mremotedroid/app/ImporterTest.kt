package com.mremotedroid.app

import com.mremotedroid.app.data.db.NodeEntity
import com.mremotedroid.app.data.importer.ExternalImporter
import com.mremotedroid.app.data.importer.MRemoteNgCrypto
import com.mremotedroid.app.data.importer.MRemoteNgExporter
import com.mremotedroid.app.data.importer.MRemoteNgImporter
import com.mremotedroid.app.data.repo.ConnectionRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class ImporterTest {

    @Test
    fun mRemoteNgPasswordsRoundTrip() {
        val blob = MRemoteNgCrypto.encrypt("Pässwörd €", "file")
        assertEquals("Pässwörd €", MRemoteNgCrypto.decryptAny(blob, "file"))
        assertNull(MRemoteNgCrypto.decryptAny(blob, "other"))
        assertNull(MRemoteNgCrypto.decryptAny("", "file"))
        // line breaks inside an attribute must not matter
        assertEquals("Pässwörd €", MRemoteNgCrypto.decrypt(blob.chunked(20).joinToString("\r\n"), "file"))
    }

    @Test
    fun legacyMRemotePasswordsAreRead() {
        val iv = ByteArray(16) { it.toByte() }
        val key = SecretKeySpec(MessageDigest.getInstance("MD5").digest("mR3m".toByteArray()), "AES")
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding").apply { init(Cipher.ENCRYPT_MODE, key, IvParameterSpec(iv)) }
        val blob = Base64.getEncoder().encodeToString(iv + cipher.doFinal("old".toByteArray()))
        assertEquals("old", MRemoteNgCrypto.decryptAny(blob))
    }

    @Test
    fun confConsExportCanBeImported() {
        val folder = NodeEntity(id = "f", parentId = null, nodeType = NodeEntity.TYPE_FOLDER, name = "A & \"B\" <C>")
        val ssh = NodeEntity(id = "s", parentId = null, nodeType = NodeEntity.TYPE_CONNECTION, name = "jump", protocol = "SSH", hostname = "j", port = 22)
        val rdp = NodeEntity(
            id = "r", parentId = "f", nodeType = NodeEntity.TYPE_CONNECTION, name = "srv", hostname = "10.0.0.1", port = 3390,
            username = "u", domain = "D", sshTunnelId = "s", description = "строка"
        )
        val xml = MRemoteNgExporter.export(listOf(folder, ssh, rdp), { if (it.id == "r") "pw'<&" else "" }, filePassword = "file")
        val result = MRemoteNgImporter.parse(xml.byteInputStream(), "file") { "enc:$it" }

        assertEquals(1, result.folders)
        assertEquals(2, result.connections)
        assertEquals(1, result.passwordsDecrypted)
        assertEquals(0, result.passwordsFailed)
        val nodes = result.nodes.associateBy { it.name }
        val back = nodes.getValue("srv")
        assertEquals(nodes.getValue("A & \"B\" <C>").id, back.parentId)
        assertEquals(listOf("10.0.0.1", 3390, "u", "D", "строка", "enc:pw'<&"),
            listOf(back.hostname, back.port, back.username, back.domain, back.description, back.credentialBlob))
        assertEquals(nodes.getValue("jump").id, back.sshTunnelId)

        val wrong = MRemoteNgImporter.parse(xml.byteInputStream(), "nope") { "enc:$it" }
        assertEquals(1, wrong.passwordsFailed)
    }

    private fun import(text: String, name: String): ExternalImporter.Result {
        val bytes = text.toByteArray()
        return ExternalImporter.parse(ExternalImporter.detect(bytes), bytes, name)
    }

    @Test
    fun rdpFile() {
        val result = import("full address:s:host.example:3391\r\nusername:s:CORP\\ann\r\naudiomode:i:2\r\npassword 51:b:01\r\ndrivestoredirect:s:*\r\n", "Work.rdp")
        val node = result.nodes.single()
        assertEquals(listOf("Work", "host.example", 3391, "ann", "CORP", NodeEntity.SOUND_OFF),
            listOf(node.name, node.hostname, node.port, node.username, node.domain, node.soundMode))
        assertEquals(1, result.passwordsNotTransferred)
        assertTrue("a file must not be able to share local files", !node.redirectFolder)
    }

    @Test
    fun rdcManFile() {
        val result = import(
            """<?xml version="1.0" encoding="utf-8"?>
            <RDCMan programVersion="2.7" schemaVersion="3"><file>
              <properties><name>Farm</name></properties>
              <group><properties><name>Web</name></properties>
                <server><properties><displayName>w1</displayName><name>10.1.1.1</name></properties></server>
              </group>
            </file></RDCMan>""", "farm.rdg"
        )
        val server = result.nodes.single { it.nodeType == NodeEntity.TYPE_CONNECTION }
        assertEquals("10.1.1.1", server.hostname)
        assertEquals("w1", server.name)
        assertEquals("Web", result.nodes.single { it.id == server.parentId }.name)
    }

    @Test
    fun somethingElseIsRefused() {
        assertThrows(ExternalImporter.UnsupportedFormatException::class.java) { import("just a text", "a.txt") }
    }

    @Test
    fun subtreeStopsAtACircle() {
        fun folder(id: String, parent: String?) = NodeEntity(id = id, parentId = parent, nodeType = NodeEntity.TYPE_FOLDER, name = id)
        val nodes = listOf(folder("a", "c"), folder("b", "a"), folder("c", "b"), folder("d", null))
        assertEquals(setOf("a", "b", "c"), ConnectionRepository.subtree(nodes, "a"))
        assertEquals(setOf("d"), ConnectionRepository.subtree(nodes, "d"))
    }
}
