package com.example.voip.ictpbx

import com.example.data.SipAccount
import com.example.voip.SipDiagnosticsLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class IctPbxExtension(
    val extension: String,
    val username: String,
    val secret: String,
    val domain: String,
    val port: String = "5060",
    val transport: String = "UDP",
    val callerId: String = "",
    val context: String = "from-internal",
    val status: String = "Available"
)

data class IctPbxServerInfo(
    val serverUrl: String,
    val version: String = "Cloud PBX 2.0",
    val activeExtensionsCount: Int = 0,
    val activeTrunksCount: Int = 0
)

class IctPbxClient(
    private val client: OkHttpClient = sharedHttpClient
) {
    companion object {
        private val sharedHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .build()
        }
    }

    /**
     * Discovers provisioned SIP extensions from a remote cloud PBX REST API endpoint.
     */
    suspend fun discoverExtensions(
        serverUrl: String,
        apiToken: String
    ): Result<List<IctPbxExtension>> = withContext(Dispatchers.IO) {
        try {
            val cleanUrl = serverUrl.trim().removeSuffix("/")
            if (!cleanUrl.startsWith("https://") && !cleanUrl.startsWith("http://")) {
                return@withContext Result.failure(IllegalArgumentException("Enter a valid https:// or http:// server URL"))
            }
            val domain = extractDomain(cleanUrl)

            SipDiagnosticsLogger.logSystemEvent("PROVISIONING", "Querying provisioning API at $cleanUrl/api/extensions")

            val targetUrl = "$cleanUrl/api/extensions"
            val requestBuilder = Request.Builder()
                .url(targetUrl)
                .get()

            if (apiToken.isNotBlank()) {
                requestBuilder.addHeader("Authorization", "Bearer $apiToken")
                requestBuilder.addHeader("X-Auth-Token", apiToken)
            }

            val extensions = mutableListOf<IctPbxExtension>()
            var lastErrorCode: Int? = null
            var lastFailureMessage: String? = null

            val primaryResp = try {
                client.newCall(requestBuilder.build()).execute()
            } catch (e: Exception) {
                lastFailureMessage = e.message
                null
            }

            val primaryHandled = primaryResp?.use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    parseExtensionsJson(body, domain, extensions)
                    true
                } else {
                    lastErrorCode = resp.code
                    false
                }
            } ?: false

            if (!primaryHandled) {
                val fallbackUrl = "$cleanUrl/api/accounts"
                val fallbackReq = Request.Builder()
                    .url(fallbackUrl)
                    .apply {
                        if (apiToken.isNotBlank()) addHeader("Authorization", "Bearer $apiToken")
                    }
                    .build()

                val fallbackResp = try {
                    client.newCall(fallbackReq).execute()
                } catch (e: Exception) {
                    lastFailureMessage = e.message ?: lastFailureMessage
                    null
                }

                fallbackResp?.use { resp ->
                    if (resp.isSuccessful) {
                        val body = resp.body?.string().orEmpty()
                        parseExtensionsJson(body, domain, extensions)
                    } else {
                        lastErrorCode = resp.code
                    }
                }
            }

            if (extensions.isEmpty()) {
                val reason = when {
                    lastErrorCode == 401 || lastErrorCode == 403 -> "Authentication rejected (HTTP $lastErrorCode). Check your access token."
                    lastErrorCode != null -> "Provisioning endpoint returned HTTP $lastErrorCode."
                    lastFailureMessage != null -> "Connection failed: $lastFailureMessage"
                    else -> "No extensions returned by server."
                }
                SipDiagnosticsLogger.logSystemEvent("PROVISIONING_ERROR", reason)
                return@withContext Result.failure(IllegalStateException(reason))
            }

            SipDiagnosticsLogger.logSystemEvent("PROVISIONING", "Discovered ${extensions.size} extensions from $cleanUrl")
            Result.success(extensions)
        } catch (e: Exception) {
            SipDiagnosticsLogger.logSystemEvent("PROVISIONING_ERROR", "Discovery failed: ${e.message}")
            Result.failure(e)
        }
    }

    private fun parseExtensionsJson(jsonStr: String, domain: String, targetList: MutableList<IctPbxExtension>) {
        try {
            if (jsonStr.trim().startsWith("[")) {
                val array = JSONArray(jsonStr)
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    targetList.add(parseSingleExtension(obj, domain))
                }
            } else if (jsonStr.trim().startsWith("{")) {
                val root = JSONObject(jsonStr)
                val dataArray = root.optJSONArray("data")
                    ?: root.optJSONArray("extensions")
                    ?: root.optJSONArray("accounts")
                if (dataArray != null) {
                    for (i in 0 until dataArray.length()) {
                        val obj = dataArray.getJSONObject(i)
                        targetList.add(parseSingleExtension(obj, domain))
                    }
                } else if (root.has("username") || root.has("extension") || root.has("ext")) {
                    targetList.add(parseSingleExtension(root, domain))
                }
            }
        } catch (_: Exception) {}
    }

    private fun parseSingleExtension(obj: JSONObject, defaultDomain: String): IctPbxExtension {
        val ext = obj.optString("extension", obj.optString("ext", obj.optString("username", "1001")))
        val user = obj.optString("username", ext)
        val secret = obj.optString("secret", obj.optString("password", ""))
        val dom = obj.optString("domain", obj.optString("host", defaultDomain))
        val port = obj.optString("port", "5060")
        val transport = obj.optString("transport", "UDP").uppercase()
        val callerId = obj.optString("callerid", obj.optString("name", "Ext $ext"))
        val context = obj.optString("context", "from-internal")

        return IctPbxExtension(
            extension = ext,
            username = user,
            secret = secret,
            domain = dom,
            port = port,
            transport = transport,
            callerId = callerId,
            context = context
        )
    }

    private fun extractDomain(url: String): String {
        return url.removePrefix("http://")
            .removePrefix("https://")
            .substringBefore("/")
            .substringBefore(":")
            .ifBlank { "pbx.local" }
    }

    /**
     * Converts a discovered extension into a SipAccount entity.
     */
    fun toSipAccount(ext: IctPbxExtension, isPrimary: Boolean = true): SipAccount {
        return SipAccount(
            name = if (ext.callerId.isNotBlank()) ext.callerId else "Ext ${ext.extension}",
            username = ext.username,
            password = ext.secret,
            domain = ext.domain,
            port = ext.port,
            transport = ext.transport,
            displayName = ext.callerId.ifBlank { "Ext ${ext.extension}" },
            status = "Unregistered",
            isPrimary = isPrimary,
            isActiveRegistration = ext.secret.isNotBlank(),
            accountType = when (ext.transport.trim().uppercase()) {
                "TLS" -> "SIP (TLS)"
                "WSS", "WS" -> "WSS (WebRTC/SIP-over-WS)"
                else -> "SIP"
            }
        )
    }
}
