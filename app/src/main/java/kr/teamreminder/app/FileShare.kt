package kr.teamreminder.app

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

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
        // 저장 경로는 영문·숫자만 쓴다 (한글 파일명은 메시지에만 보관)
        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: name.substringAfterLast('.', "").take(8)
        val key = "$teamId/${UUID.randomUUID()}" + if (ext.isNotBlank()) ".$ext" else ""
        val base = BuildConfig.SUPABASE_URL.trimEnd('/')
        val conn = URL("$base/storage/v1/object/$BUCKET/$key").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 15_000
            conn.readTimeout = 60_000
            conn.setRequestProperty("apikey", BuildConfig.SUPABASE_KEY)
            // 예전 형식(JWT) 공개 키는 Authorization 헤더도 함께 보낸다
            if (BuildConfig.SUPABASE_KEY.startsWith("eyJ")) conn.setRequestProperty("Authorization", "Bearer ${BuildConfig.SUPABASE_KEY}")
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
        SharedFile("$base/storage/v1/object/public/$BUCKET/$key", name, bytes.size.toLong(), mime)
    }

    fun sizeLabel(bytes: Long): String = when {
        bytes >= 1024 * 1024 -> String.format("%.1fMB", bytes / 1024.0 / 1024.0)
        bytes >= 1024 -> "${bytes / 1024}KB"
        else -> "${bytes}B"
    }
}
