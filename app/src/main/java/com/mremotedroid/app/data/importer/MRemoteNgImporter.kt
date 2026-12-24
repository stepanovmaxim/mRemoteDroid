package com.mremotedroid.app.data.importer

import com.mremotedroid.app.data.crypto.CredentialCrypto
import com.mremotedroid.app.data.db.NodeEntity
import com.mremotedroid.app.data.model.Protocol
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.InputStream
import java.util.UUID

/**
 * Parses a mRemoteNG `confCons.xml` into [NodeEntity] rows.
 *
 * Connection passwords in mRemoteNG >= 1.76 are encrypted with the BlockCipher
 * engine (AES-GCM key derived via PBKDF2-HMAC-SHA1). When the file itself is not
 * password-protected, mRemoteNG uses the built-in default password "mR3m".
 * We decrypt with [filePassword] (default "mR3m") and immediately re-encrypt with
 * the device Keystore before storing. Passwords that fail to decrypt are left empty.
 */
object MRemoteNgImporter {

    private const val DEFAULT_FILE_PASSWORD = MRemoteNgCrypto.DEFAULT_FILE_PASSWORD

    data class Result(
        val nodes: List<NodeEntity>,
        val folders: Int,
        val connections: Int,
        val passwordsDecrypted: Int,
        val passwordsFailed: Int
    )

    /** [encrypt] protects a password for storage on this device. */
    fun parse(
        input: InputStream,
        filePassword: String = DEFAULT_FILE_PASSWORD,
        encrypt: (String) -> String? = { CredentialCrypto.encrypt(it) }
    ): Result {
        val parser = XmlPullParserFactory.newInstance().newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            setInput(input, null)
        }

        val nodes = mutableListOf<NodeEntity>()
        // Stack of parent ids; root connections/folders get parentId = null.
        val parentStack = ArrayDeque<String?>().apply { addLast(null) }
        var iterations = 1000
        var folders = 0
        var connections = 0
        var pwOk = 0
        var pwFail = 0
        var sortCounter = 0
        val tunnelNames = HashMap<String, String>()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val name = parser.name?.substringAfterLast(':')
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (name) {
                        "Connections" -> {
                            attr(parser, "KdfIterations")?.toIntOrNull()?.let { iterations = it }
                        }
                        "Node" -> {
                            val type = attr(parser, "Type").orEmpty()
                            val isContainer = type.equals("Container", ignoreCase = true)
                            val id = UUID.randomUUID().toString()
                            val parentId = parentStack.lastOrNull()

                            if (isContainer) {
                                folders++
                                nodes += NodeEntity(
                                    id = id,
                                    parentId = parentId,
                                    nodeType = NodeEntity.TYPE_FOLDER,
                                    name = attr(parser, "Name").orEmpty().ifEmpty { "Folder" },
                                    sortIndex = sortCounter++
                                )
                                // Children of a container nest under it.
                                parentStack.addLast(id)
                            } else {
                                connections++
                                val encPw = attr(parser, "Password")
                                val plain = decryptPassword(encPw, filePassword, iterations)
                                if (!encPw.isNullOrEmpty()) {
                                    if (plain != null) pwOk++ else pwFail++
                                }
                                val proto = Protocol.fromMRemoteName(attr(parser, "Protocol"))
                                val gatewayEnabled =
                                    !attr(parser, "RDGatewayUsageMethod").equals("Never", ignoreCase = true)
                                val gatewayOwnLogin = gatewayEnabled &&
                                    attr(parser, "RDGatewayUseConnectionCredentials").equals("No", ignoreCase = true)
                                val gatewayPlain = if (gatewayOwnLogin) {
                                    decryptPassword(attr(parser, "RDGatewayPassword"), filePassword, iterations)
                                } else null
                                nodes += NodeEntity(
                                    id = id,
                                    parentId = parentId,
                                    nodeType = NodeEntity.TYPE_CONNECTION,
                                    name = attr(parser, "Name").orEmpty().ifEmpty { "Connection" },
                                    sortIndex = sortCounter++,
                                    protocol = proto.name,
                                    hostname = attr(parser, "Hostname").orEmpty(),
                                    port = attr(parser, "Port")?.toIntOrNull() ?: proto.defaultPort,
                                    username = attr(parser, "Username").orEmpty(),
                                    domain = attr(parser, "Domain").orEmpty(),
                                    credentialBlob = plain?.let(encrypt),
                                    colorDepth = parseColors(attr(parser, "Colors")),
                                    consoleSession = attr(parser, "UseConsoleSession")
                                        ?.equals("true", ignoreCase = true) ?: false,
                                    gatewayHostname = if (gatewayEnabled) attr(parser, "RDGatewayHostname").orEmpty() else "",
                                    gatewayUsername = if (gatewayOwnLogin) attr(parser, "RDGatewayUsername").orEmpty() else "",
                                    gatewayDomain = if (gatewayOwnLogin) attr(parser, "RDGatewayDomain").orEmpty() else "",
                                    gatewayCredentialBlob = gatewayPlain?.let(encrypt),
                                    soundMode = parseSound(attr(parser, "RedirectSound")),
                                    description = attr(parser, "Descr").orEmpty(),
                                    macAddress = attr(parser, "MacAddress").orEmpty().trim()
                                )
                                attr(parser, "SSHTunnelConnectionName")?.trim()?.takeIf { it.isNotEmpty() }
                                    ?.let { tunnelNames[id] = it }
                                // A connection node may still contain nested nodes in malformed
                                // files; push its id so any children attach sensibly.
                                parentStack.addLast(id)
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (name == "Node" && parentStack.size > 1) {
                        parentStack.removeLast()
                    }
                }
            }
            event = parser.next()
        }

        // tunnels are named in the file: link them to the SSH connection of that name
        val sshByName = nodes.filter { it.nodeType == NodeEntity.TYPE_CONNECTION && it.protocol == Protocol.SSH.name }
            .groupBy { it.name }.mapValues { it.value.first().id }
        val linked = nodes.map { n ->
            tunnelNames[n.id]?.let(sshByName::get)?.takeIf { it != n.id }?.let { n.copy(sshTunnelId = it) } ?: n
        }
        return Result(linked, folders, connections, pwOk, pwFail)
    }

    private fun attr(parser: XmlPullParser, name: String): String? {
        for (i in 0 until parser.attributeCount) {
            if (parser.getAttributeName(i).equals(name, ignoreCase = true)) {
                return parser.getAttributeValue(i)
            }
        }
        return null
    }

    private fun parseColors(raw: String?): Int = when (raw?.trim()) {
        "Colors256" -> 8
        "Colors15Bit" -> 15
        "Colors16Bit" -> 16
        "Colors24Bit" -> 24
        "Colors32Bit" -> 32
        else -> 32
    }

    private fun parseSound(raw: String?): Int = when (raw?.trim()) {
        "BringToThisComputer" -> NodeEntity.SOUND_DEVICE
        "LeaveAtRemoteComputer" -> NodeEntity.SOUND_SERVER
        else -> NodeEntity.SOUND_OFF
    }

    /** Returns the decrypted password, or null if decryption failed or input was empty. */
    private fun decryptPassword(encrypted: String?, password: String, iterations: Int): String? =
        MRemoteNgCrypto.decryptAny(encrypted, password, iterations)
}
