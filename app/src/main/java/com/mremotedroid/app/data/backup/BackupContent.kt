package com.mremotedroid.app.data.backup

import com.mremotedroid.app.data.db.CredentialEntity
import com.mremotedroid.app.data.db.NodeEntity
import com.mremotedroid.app.data.settings.Snippet
import org.json.JSONArray
import org.json.JSONObject

/**
 * Everything a backup holds. Passwords and keys are stored on the device under a key that
 * never leaves it, so here they are plain text ([encrypt]/[decrypt] convert them) and only
 * [BackupCrypto] protects the file.
 */
data class BackupContent(
    val nodes: List<NodeEntity>,
    val credentials: List<CredentialEntity>,
    val snippets: List<Snippet>,
    val knownHosts: String,
    val certificates: String,
    /** Boolean, Int and String preferences by name. */
    val settings: Map<String, Any>
) {
    fun toJson(decrypt: (String?) -> String): String = JSONObject()
        .put("nodes", JSONArray(nodes.map { nodeToJson(it, decrypt) }))
        .put("credentials", JSONArray(credentials.map { c ->
            JSONObject().put("id", c.id).put("name", c.name).put("username", c.username)
                .put("domain", c.domain).put("password", decrypt(c.credentialBlob))
        }))
        .put("snippets", JSONArray(snippets.map { s ->
            JSONObject().put("id", s.id).put("name", s.name).put("command", s.command).put("enter", s.enter)
        }))
        .put("knownHosts", knownHosts)
        .put("certificates", certificates)
        .put("settings", JSONObject(settings))
        .toString()

    companion object {
        fun fromJson(text: String, encrypt: (String) -> String?): BackupContent {
            val json = JSONObject(text)
            val secret = { o: JSONObject, key: String -> o.optString(key).ifEmpty { null }?.let(encrypt) }
            val nodes = json.objects("nodes").map { nodeFromJson(it, secret) }
            val folders = nodes.filter { it.nodeType == NodeEntity.TYPE_FOLDER }.mapTo(HashSet()) { it.id }
            val settings = json.optJSONObject("settings") ?: JSONObject()
            return BackupContent(
                // a connection whose folder is missing would never be shown
                nodes = nodes.map { if (it.parentId != null && it.parentId !in folders) it.copy(parentId = null) else it },
                credentials = json.objects("credentials").map { o ->
                    CredentialEntity(
                        id = o.getString("id"), name = o.getString("name"), username = o.optString("username"),
                        domain = o.optString("domain"), credentialBlob = secret(o, "password")
                    )
                },
                snippets = json.objects("snippets").map { o ->
                    Snippet(o.getString("id"), o.getString("name"), o.getString("command"), o.optBoolean("enter", true))
                },
                knownHosts = json.optString("knownHosts"),
                certificates = json.optString("certificates"),
                settings = settings.keys().asSequence().associateWith { settings.get(it) }
            )
        }

        private fun JSONObject.objects(key: String): List<JSONObject> =
            optJSONArray(key)?.let { a -> List(a.length()) { a.getJSONObject(it) } }.orEmpty()

        private fun nodeToJson(n: NodeEntity, decrypt: (String?) -> String) = JSONObject()
            .put("id", n.id).putOpt("parentId", n.parentId).put("type", n.nodeType).put("name", n.name)
            .put("sortIndex", n.sortIndex).put("expanded", n.expanded)
            .put("protocol", n.protocol).put("hostname", n.hostname).put("port", n.port)
            .put("username", n.username).put("domain", n.domain).put("password", decrypt(n.credentialBlob))
            .put("screenWidth", n.screenWidth).put("screenHeight", n.screenHeight).put("colorDepth", n.colorDepth)
            .put("fullscreen", n.fullscreen).put("consoleSession", n.consoleSession)
            .put("gatewayHostname", n.gatewayHostname).put("gatewayUsername", n.gatewayUsername)
            .put("gatewayDomain", n.gatewayDomain).put("gatewayPassword", decrypt(n.gatewayCredentialBlob))
            .put("soundMode", n.soundMode).put("redirectFolder", n.redirectFolder)
            .put("privateKey", decrypt(n.privateKeyBlob)).putOpt("sshTunnelId", n.sshTunnelId)
            .put("portForwards", n.portForwards).put("macAddress", n.macAddress)
            .put("description", n.description).putOpt("credentialId", n.credentialId)
            .put("lastConnected", n.lastConnected)

        private fun nodeFromJson(o: JSONObject, secret: (JSONObject, String) -> String?) = NodeEntity(
            id = o.getString("id"),
            parentId = o.optString("parentId").ifEmpty { null },
            nodeType = if (o.getString("type") == NodeEntity.TYPE_FOLDER) NodeEntity.TYPE_FOLDER else NodeEntity.TYPE_CONNECTION,
            name = o.getString("name"),
            sortIndex = o.optInt("sortIndex"),
            expanded = o.optBoolean("expanded", true),
            protocol = o.optString("protocol", "RDP"),
            hostname = o.optString("hostname"),
            port = o.optInt("port", 3389),
            username = o.optString("username"),
            domain = o.optString("domain"),
            credentialBlob = secret(o, "password"),
            screenWidth = o.optInt("screenWidth"),
            screenHeight = o.optInt("screenHeight"),
            colorDepth = o.optInt("colorDepth", 32),
            fullscreen = o.optBoolean("fullscreen", true),
            consoleSession = o.optBoolean("consoleSession"),
            gatewayHostname = o.optString("gatewayHostname"),
            gatewayUsername = o.optString("gatewayUsername"),
            gatewayDomain = o.optString("gatewayDomain"),
            gatewayCredentialBlob = secret(o, "gatewayPassword"),
            soundMode = o.optInt("soundMode"),
            redirectFolder = o.optBoolean("redirectFolder"),
            privateKeyBlob = secret(o, "privateKey"),
            sshTunnelId = o.optString("sshTunnelId").ifEmpty { null },
            portForwards = o.optString("portForwards"),
            macAddress = o.optString("macAddress"),
            description = o.optString("description"),
            credentialId = o.optString("credentialId").ifEmpty { null },
            lastConnected = o.optLong("lastConnected")
        )
    }
}
