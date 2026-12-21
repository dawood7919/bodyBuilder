package com.myform.ai.backup

import com.myform.ai.domain.i18n.tr
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.myform.ai.BuildConfig
import com.myform.ai.data.local.CloudProviderType
import com.myform.ai.data.prefs.SecureStore
import com.myform.ai.data.prefs.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import net.openid.appauth.AuthState
import net.openid.appauth.AuthorizationException
import net.openid.appauth.AuthorizationResponse
import net.openid.appauth.AuthorizationService
import net.openid.appauth.AuthorizationServiceConfiguration
import net.openid.appauth.ResponseTypeValues
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.URLEncoder
import java.security.MessageDigest
import java.time.Instant
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import net.openid.appauth.AuthorizationRequest as AppAuthRequest

data class RemoteFile(val id: String, val name: String, val size: Long, val createdAt: Long, val md5: String? = null)

/** The provider needs the user to (re)authorize interactively before it can continue. */
class AuthRequiredException(message: String) : Exception(message)

class CloudException(message: String) : IOException(message)

interface CloudProvider {
    val type: CloudProviderType
    suspend fun isConnected(): Boolean
    suspend fun list(prefix: String): List<RemoteFile>
    suspend fun upload(name: String, file: File, mime: String): RemoteFile
    suspend fun download(id: String, dest: File)
    suspend fun delete(id: String)
    suspend fun disconnect()
}

private fun Response.requireOk(what: String): Response {
    if (code == 401 || code == 403) throw AuthRequiredException(tr("$what: access was revoked or expired. Reconnect the account.", "$what: الوصول أُلغي أو انتهت صلاحيته. أعد ربط الحساب."))
    if (!isSuccessful) throw CloudException(tr("$what failed (HTTP $code): ${body?.string()?.take(300)}", "$what فشل (HTTP $code): ${body?.string()?.take(300)}"))
    return this
}

private fun md5Hex(f: File): String {
    val md = MessageDigest.getInstance("MD5")
    f.inputStream().use { s -> val b = ByteArray(64 * 1024); while (true) { val n = s.read(b); if (n < 0) break; md.update(b, 0, n) } }
    return md.digest().joinToString("") { "%02x".format(it) }
}

// ───────────────────────────── Google Drive ─────────────────────────────

/**
 * Google Drive through the official Identity AuthorizationClient (OAuth, scope `drive.appdata`)
 * and the Drive v3 REST API. Files go to the hidden app-data folder, which only this app can see.
 * Requires an Android OAuth client for the app's package name and signing SHA-1 (docs/API_SETUP.md).
 */
@Singleton
class GoogleDriveProvider @Inject constructor(
    @ApplicationContext private val context: Context,
    baseHttp: OkHttpClient,
    private val json: Json,
    private val settings: SettingsRepository,
) : CloudProvider {
    override val type = CloudProviderType.GOOGLE_DRIVE
    private val http = baseHttp.newBuilder().readTimeout(5, TimeUnit.MINUTES).writeTimeout(5, TimeUnit.MINUTES).build()
    private val request = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SCOPE))).build()

    /** Null when access is already granted; otherwise the consent screen to launch from an Activity. */
    suspend fun authorizationIntent(): PendingIntent? {
        val r = Identity.getAuthorizationClient(context).authorize(request).await()
        return if (r.hasResolution()) r.pendingIntent else { settings.setGoogleConnected(true); null }
    }

    /** Handles the consent screen result. */
    suspend fun completeAuthorization(data: Intent?): Boolean {
        val r = Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data)
        val ok = r.accessToken != null && r.grantedScopes.contains(SCOPE)
        settings.setGoogleConnected(ok)
        return ok
    }

    private suspend fun token(): String {
        val r = Identity.getAuthorizationClient(context).authorize(request).await()
        if (r.hasResolution()) throw AuthRequiredException(tr("Google Drive needs you to sign in again.", "Google Drive يحتاج تسجيل الدخول مرة أخرى."))
        return r.accessToken ?: throw AuthRequiredException(tr("Google Drive did not return an access token.", "Google Drive لم يُرجع رمز وصول."))
    }

    override suspend fun isConnected(): Boolean = settings.current().googleConnected

    private suspend fun call(b: Request.Builder): Response = withContext(Dispatchers.IO) {
        http.newCall(b.header("Authorization", "Bearer ${token()}").build()).execute()
    }

    override suspend fun list(prefix: String): List<RemoteFile> {
        val out = mutableListOf<RemoteFile>()
        var page: String? = null
        do {
            val q = URLEncoder.encode("name contains '$prefix' and trashed = false", "UTF-8")
            val url = "$API/files?spaces=appDataFolder&pageSize=1000&q=$q&fields=nextPageToken,files(id,name,size,md5Checksum,createdTime)" +
                (page?.let { "&pageToken=$it" } ?: "")
            val body = call(Request.Builder().url(url).get()).use { it.requireOk("List Drive backups").body!!.string() }
            val o = json.parseToJsonElement(body).jsonObject
            o["files"]?.jsonArray?.forEach { out += file(it.jsonObject) }
            page = o["nextPageToken"]?.jsonPrimitive?.contentOrNull
        } while (page != null)
        return out.filter { it.name.startsWith(prefix) }
    }

    private fun file(o: JsonObject) = RemoteFile(
        id = o["id"]!!.jsonPrimitive.content,
        name = o["name"]!!.jsonPrimitive.content,
        size = o["size"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0,
        createdAt = o["createdTime"]?.jsonPrimitive?.contentOrNull?.let { Instant.parse(it).toEpochMilli() } ?: 0,
        md5 = o["md5Checksum"]?.jsonPrimitive?.contentOrNull,
    )

    /** Resumable upload; the result is checked against Drive's own size and MD5 before returning. */
    override suspend fun upload(name: String, file: File, mime: String): RemoteFile {
        val meta = buildJsonObject {
            put("name", name)
            put("parents", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("appDataFolder")) })
        }.toString()
        val session = call(
            Request.Builder().url("$UPLOAD/files?uploadType=resumable&fields=id,name,size,md5Checksum,createdTime")
                .header("X-Upload-Content-Type", mime)
                .header("X-Upload-Content-Length", file.length().toString())
                .post(meta.toRequestBody("application/json; charset=UTF-8".toMediaType())),
        ).use { it.requireOk("Start Drive upload").header("Location") } ?: throw CloudException(tr("Drive did not return an upload session", "Drive لم يُرجع جلسة رفع"))
        val body = withContext(Dispatchers.IO) {
            http.newCall(Request.Builder().url(session).put(file.asRequestBody(mime.toMediaType())).build()).execute()
                .use { it.requireOk("Upload to Drive").body!!.string() }
        }
        val remote = file(json.parseToJsonElement(body).jsonObject)
        if (remote.size != file.length()) throw CloudException(tr("Drive stored ${remote.size} bytes, expected ${file.length()}", "Drive حفظ ${remote.size} بايت، والمتوقع ${file.length()}"))
        if (remote.md5 != null && remote.md5 != md5Hex(file)) throw CloudException(tr("Drive checksum does not match the uploaded file", "بصمة Drive لا تطابق الملف المرفوع"))
        return remote
    }

    override suspend fun download(id: String, dest: File) {
        call(Request.Builder().url("$API/files/$id?alt=media").get()).use { r ->
            r.requireOk("Download from Drive")
            withContext(Dispatchers.IO) { dest.outputStream().use { out -> r.body!!.byteStream().copyTo(out) } }
        }
    }

    override suspend fun delete(id: String) {
        call(Request.Builder().url("$API/files/$id").delete()).use { if (it.code != 404) it.requireOk("Delete from Drive") }
    }

    /** Revokes the grant at Google, then forgets the connection locally. Backups stay in Drive. */
    override suspend fun disconnect() {
        runCatching {
            val t = token()
            withContext(Dispatchers.IO) {
                http.newCall(
                    Request.Builder().url("https://oauth2.googleapis.com/revoke")
                        .post("token=$t".toRequestBody("application/x-www-form-urlencoded".toMediaType())).build(),
                ).execute().close()
            }
        }
        settings.setGoogleConnected(false)
    }

    companion object {
        const val SCOPE = "https://www.googleapis.com/auth/drive.appdata"
        private const val API = "https://www.googleapis.com/drive/v3"
        private const val UPLOAD = "https://www.googleapis.com/upload/drive/v3"
    }
}

// ───────────────────────────── OneDrive ─────────────────────────────

/**
 * OneDrive through Microsoft identity platform (OAuth 2.0 authorization code + PKCE via AppAuth) and
 * Microsoft Graph. Files go to the app's own folder (`Apps/MyForm AI`), scope `Files.ReadWrite.AppFolder`.
 * Requires an Entra app registration whose client id is set as ONEDRIVE_CLIENT_ID (docs/API_SETUP.md).
 */
@Singleton
class OneDriveProvider @Inject constructor(
    @ApplicationContext private val context: Context,
    baseHttp: OkHttpClient,
    private val json: Json,
    private val secure: SecureStore,
) : CloudProvider {
    override val type = CloudProviderType.ONEDRIVE
    private val http = baseHttp.newBuilder().readTimeout(5, TimeUnit.MINUTES).writeTimeout(5, TimeUnit.MINUTES).build()
    private val service by lazy { AuthorizationService(context) }
    private val config = AuthorizationServiceConfiguration(
        Uri.parse("https://login.microsoftonline.com/common/oauth2/v2.0/authorize"),
        Uri.parse("https://login.microsoftonline.com/common/oauth2/v2.0/token"),
    )

    val isConfigured: Boolean get() = BuildConfig.ONEDRIVE_CLIENT_ID.isNotBlank()

    fun authorizationIntent(): Intent {
        check(isConfigured) { tr("OneDrive is not configured in this build (ONEDRIVE_CLIENT_ID is empty).", "OneDrive غير مُعدّ في هذه النسخة (ONEDRIVE_CLIENT_ID فارغ).") }
        val req = AppAuthRequest.Builder(config, BuildConfig.ONEDRIVE_CLIENT_ID, ResponseTypeValues.CODE, Uri.parse(REDIRECT))
            .setScopes(SCOPES)
            .setPrompt("select_account")
            .build()
        return service.getAuthorizationRequestIntent(req)
    }

    suspend fun completeAuthorization(data: Intent): Boolean {
        val resp = AuthorizationResponse.fromIntent(data)
        val ex = AuthorizationException.fromIntent(data)
        if (resp == null) throw AuthRequiredException(ex?.errorDescription ?: tr("OneDrive sign-in was cancelled.", "أُلغي تسجيل الدخول إلى OneDrive."))
        val state = AuthState(resp, ex)
        val token = suspendCancellableCoroutine { cont ->
            service.performTokenRequest(resp.createTokenExchangeRequest()) { t, e ->
                if (t != null) cont.resume(t) else cont.resumeWithException(AuthRequiredException(e?.errorDescription ?: tr("Token exchange failed", "فشل تبادل الرمز")))
            }
        }
        state.update(token, null)
        secure.put(SecureStore.ONEDRIVE_AUTH_STATE, state.jsonSerializeString())
        return state.isAuthorized
    }

    override suspend fun isConnected(): Boolean = loadState()?.isAuthorized == true

    private fun loadState(): AuthState? = secure.get(SecureStore.ONEDRIVE_AUTH_STATE)?.let { runCatching { AuthState.jsonDeserialize(it) }.getOrNull() }

    private suspend fun token(): String {
        val state = loadState() ?: throw AuthRequiredException(tr("Connect OneDrive first.", "اربط OneDrive أولًا."))
        return suspendCancellableCoroutine { cont ->
            state.performActionWithFreshTokens(service) { access, _, ex ->
                secure.put(SecureStore.ONEDRIVE_AUTH_STATE, state.jsonSerializeString())
                if (access != null) cont.resume(access)
                else cont.resumeWithException(AuthRequiredException(ex?.errorDescription ?: tr("OneDrive needs you to sign in again.", "OneDrive يحتاج تسجيل الدخول مرة أخرى.")))
            }
        }
    }

    private suspend fun call(b: Request.Builder): Response = withContext(Dispatchers.IO) {
        http.newCall(b.header("Authorization", "Bearer ${token()}").build()).execute()
    }

    private fun item(o: JsonObject) = RemoteFile(
        id = o["id"]!!.jsonPrimitive.content,
        name = o["name"]!!.jsonPrimitive.content,
        size = o["size"]?.jsonPrimitive?.longOrNull ?: 0,
        createdAt = o["createdDateTime"]?.jsonPrimitive?.contentOrNull?.let { Instant.parse(it).toEpochMilli() } ?: 0,
    )

    override suspend fun list(prefix: String): List<RemoteFile> {
        val out = mutableListOf<RemoteFile>()
        var url: String? = "$GRAPH/me/drive/special/approot/children?\$top=999&\$select=id,name,size,createdDateTime"
        while (url != null) {
            val body = call(Request.Builder().url(url).get()).use { it.requireOk("List OneDrive backups").body!!.string() }
            val o = json.parseToJsonElement(body).jsonObject
            o["value"]?.jsonArray?.forEach { out += item(it.jsonObject) }
            url = o["@odata.nextLink"]?.jsonPrimitive?.contentOrNull
        }
        return out.filter { it.name.startsWith(prefix) }
    }

    override suspend fun upload(name: String, file: File, mime: String): RemoteFile {
        val path = URLEncoder.encode(name, "UTF-8").replace("+", "%20")
        val remote = if (file.length() <= SIMPLE_LIMIT) {
            val body = call(
                Request.Builder().url("$GRAPH/me/drive/special/approot:/$path:/content?@microsoft.graph.conflictBehavior=replace")
                    .put(file.asRequestBody(mime.toMediaType())),
            ).use { it.requireOk("Upload to OneDrive").body!!.string() }
            item(json.parseToJsonElement(body).jsonObject)
        } else {
            uploadSession(path, file)
        }
        if (remote.size != file.length()) throw CloudException(tr("OneDrive stored ${remote.size} bytes, expected ${file.length()}", "OneDrive حفظ ${remote.size} بايت، والمتوقع ${file.length()}"))
        return remote
    }

    /** Upload session in 320 KiB-aligned chunks, as Graph requires for files over 4 MB. */
    private suspend fun uploadSession(path: String, file: File): RemoteFile {
        val create = """{"item":{"@microsoft.graph.conflictBehavior":"replace"}}"""
        val uploadUrl = call(
            Request.Builder().url("$GRAPH/me/drive/special/approot:/$path:/createUploadSession")
                .post(create.toRequestBody("application/json".toMediaType())),
        ).use { json.parseToJsonElement(it.requireOk("Start OneDrive upload").body!!.string()).jsonObject["uploadUrl"]!!.jsonPrimitive.content }
        val total = file.length()
        var offset = 0L
        RandomAccessFile(file, "r").use { raf ->
            while (offset < total) {
                val len = minOf(CHUNK, total - offset)
                val chunk = ByteArray(len.toInt())
                raf.seek(offset); raf.readFully(chunk)
                // The upload URL is pre-authenticated; sending the bearer token to it is not allowed.
                val resp = withContext(Dispatchers.IO) {
                    http.newCall(
                        Request.Builder().url(uploadUrl)
                            .header("Content-Range", "bytes $offset-${offset + len - 1}/$total")
                            .put(chunk.toRequestBody("application/octet-stream".toMediaType()))
                            .build(),
                    ).execute()
                }
                resp.use { r ->
                    r.requireOk("Upload to OneDrive")
                    offset += len
                    if (offset >= total) return item(json.parseToJsonElement(r.body!!.string()).jsonObject)
                }
            }
        }
        throw CloudException(tr("OneDrive upload ended without a final response", "انتهى الرفع إلى OneDrive بدون رد نهائي"))
    }

    override suspend fun download(id: String, dest: File) {
        call(Request.Builder().url("$GRAPH/me/drive/items/$id/content").get()).use { r ->
            r.requireOk("Download from OneDrive")
            withContext(Dispatchers.IO) { dest.outputStream().use { out -> r.body!!.byteStream().copyTo(out) } }
        }
    }

    override suspend fun delete(id: String) {
        call(Request.Builder().url("$GRAPH/me/drive/items/$id").delete()).use { if (it.code != 404) it.requireOk("Delete from OneDrive") }
    }

    /**
     * Forgets the tokens on this device. Microsoft has no token-revocation endpoint for this flow;
     * the user can also remove the app at account.microsoft.com → Privacy → App access.
     */
    override suspend fun disconnect() {
        secure.put(SecureStore.ONEDRIVE_AUTH_STATE, null)
    }

    companion object {
        const val REDIRECT = "com.myform.ai://oauth/onedrive"
        val SCOPES = listOf("Files.ReadWrite.AppFolder", "offline_access", "User.Read")
        private const val GRAPH = "https://graph.microsoft.com/v1.0"
        private const val SIMPLE_LIMIT = 4L * 1024 * 1024
        private const val CHUNK = 320L * 1024 * 10
    }
}
