package kr.teamreminder.app

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.tasks.await
import org.json.JSONObject

/** 올린 파일 정보. 채팅 메시지에 그대로 담는다. */
data class SharedFile(val url: String, val name: String, val size: Long, val mime: String) {
    val isImage: Boolean get() = mime.startsWith("image/")
}

/**
 * 채팅 첨부파일을 Supabase Storage(공개 버킷 team-files)에 올린다.
 * 주소와 공개 키는 local.properties의 supabase.url, supabase.key → BuildConfig로 들어온다.
 * MVP 한계: 공개 버킷이라 파일 주소를 아는 사람은 누구나 열 수 있다.
 */
object FileShare {
    private const val BUCKET = "team-files"
    /** Supabase 무료 요금제의 파일 하나 최대 크기. */
    const val MAX_BYTES = 50L * 1024 * 1024

    val configured: Boolean get() = BuildConfig.SUPABASE_URL.isNotBlank() && BuildConfig.SUPABASE_KEY.isNotBlank()

    /** 우리 저장소에 올린 파일 주소인지 (채팅으로 받은 다른 주소·다른 앱 딥링크는 열지 않는다). */
    fun isOurs(url: String): Boolean =
        BuildConfig.SUPABASE_URL.isNotBlank() && url.startsWith("${BuildConfig.SUPABASE_URL.trimEnd('/')}/storage/v1/object/public/$BUCKET/")

    /** http(s) 주소인지 (외부 링크를 열기 전에). */
    fun isWeb(url: String): Boolean = url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)

    suspend fun upload(ctx: Context, teamId: String, uri: Uri): SharedFile = withContext(Dispatchers.IO) {
        if (!configured) throw UserError("파일 공유 설정이 아직 안 됐어요.")
        val resolver = ctx.contentResolver
        var name = "파일"
        var size = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                c.getString(0)?.let { name = it }
                if (!c.isNull(1)) size = c.getLong(1)
            }
        }
        if (size > MAX_BYTES) throw UserError("50MB보다 큰 파일은 올릴 수 없어요.")
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: throw UserError("파일을 열지 못했어요.")
        if (bytes.size > MAX_BYTES) throw UserError("50MB보다 큰 파일은 올릴 수 없어요.")
        // 저장 경로는 서버가 정한다 (그룹 폴더 + 무작위 이름). 확장자만 영문·숫자로 넘긴다
        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: name.substringAfterLast('.', "").take(8)
        // 1) upload 함수: 로그인·그룹 멤버인지 확인하고 이 파일 하나만 올릴 수 있는 1회용 주소를 준다
        val slot = uploadSlot(teamId, ext)
        // 2) 그 주소로 파일을 보낸다 (공개 키만으로는 저장소에 올릴 수 없다)
        val conn = URL(slot.getString("uploadUrl")).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "PUT"
            conn.doOutput = true
            conn.connectTimeout = 15_000
            conn.readTimeout = 60_000
            conn.setRequestProperty("apikey", BuildConfig.SUPABASE_KEY)
            conn.setRequestProperty("Content-Type", mime)
            conn.setRequestProperty("x-upsert", "false")
            conn.setFixedLengthStreamingMode(bytes.size)
            conn.outputStream.use { it.write(bytes) }
            val code = conn.responseCode
            if (code !in 200..299) {
                val body = conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw UserError("파일을 올리지 못했어요 ($code). ${body.take(120)}")
            }
        } finally {
            conn.disconnect()
        }
        val url = slot.getString("publicUrl")
        if (!isOurs(url)) throw UserError("파일 주소가 이상해요. 다시 시도해 주세요.")
        SharedFile(url, name, bytes.size.toLong(), mime)
    }

    /** upload 함수에 1회용 업로드 주소를 받아 온다 { uploadUrl, publicUrl }. */
    private suspend fun uploadSlot(teamId: String, ext: String): JSONObject {
        val token = FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
            ?: throw UserError("다시 로그인해 주세요.")
        val conn = URL(BuildConfig.SUPABASE_URL.trimEnd('/') + "/functions/v1/upload").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 15_000
            conn.readTimeout = 20_000
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("x-moa-token", token)
            conn.setRequestProperty("apikey", BuildConfig.SUPABASE_KEY)
            conn.outputStream.use { it.write(JSONObject().put("teamId", teamId).put("ext", ext).toString().toByteArray()) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            val j = runCatching { JSONObject(text) }.getOrNull()
            if (code !in 200..299 || j == null || !j.has("uploadUrl")) {
                throw UserError(j?.optString("error")?.ifBlank { null } ?: "파일을 올릴 준비를 못 했어요 ($code).")
            }
            return j
        } finally {
            conn.disconnect()
        }
    }

    fun sizeLabel(bytes: Long): String = when {
        bytes >= 1024 * 1024 -> String.format("%.1fMB", bytes / 1024.0 / 1024.0)
        bytes >= 1024 -> "${bytes / 1024}KB"
        else -> "${bytes}B"
    }
}
