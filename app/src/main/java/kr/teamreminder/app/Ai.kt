package kr.teamreminder.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.util.Base64
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * AI: 캡처 한 장에서 일정을 찾는다. 서버 함수 ai(Supabase)가 Gemini에게 묻고 목록만 돌려준다.
 * 키는 서버에만 있고, 사진은 저장하지 않는다. 저장은 사용자가 확인한 뒤 앱이 한다.
 */
object Ai {
    data class Item(
        val title: String, val date: LocalDate, val time: LocalTime?,
        val place: String, val memo: String, val category: Category,
    ) {
        val dueAt: Long
            get() = date.atTime(time ?: LocalTime.of(23, 59)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    suspend fun read(ctx: Context, uri: Uri): List<Item> = withContext(Dispatchers.IO) {
        val image = encode(ctx, uri)
        val token = FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
            ?: throw UserError("다시 로그인해 주세요.")
        val conn = URL(BuildConfig.SUPABASE_URL.trimEnd('/') + "/functions/v1/ai").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 15_000
            conn.readTimeout = 60_000
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("x-moa-token", token)
            conn.setRequestProperty("apikey", BuildConfig.SUPABASE_KEY)
            val body = JSONObject().put("image", image).put("mime", "image/jpeg").put("today", LocalDate.now().toString())
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            val j = runCatching { JSONObject(text) }.getOrNull()
            if (code !in 200..299 || j == null) {
                throw UserError(j?.optString("error")?.ifBlank { null } ?: "AI가 응답하지 않아요 ($code).")
            }
            val arr = j.optJSONArray("items") ?: return@withContext emptyList()
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val title = o.optString("title").trim()
                val date = runCatching { LocalDate.parse(o.optString("date")) }.getOrNull()
                if (title.isEmpty() || date == null) return@mapNotNull null
                Item(
                    title = title.take(80), date = date,
                    time = runCatching { LocalTime.parse(o.optString("time")) }.getOrNull(),
                    place = o.optString("place").trim(), memo = o.optString("memo").trim(),
                    category = Category.of(o.optString("category")) ?: Category.ETC,
                )
            }
        } finally {
            conn.disconnect()
        }
    }

    /** 긴 변 1600px JPEG로 줄여 base64로. */
    private fun encode(ctx: Context, uri: Uri): String {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        if (longest <= 0) throw UserError("사진을 읽지 못했어요.")
        var sample = 1
        while (longest / (sample * 2) >= 1600) sample *= 2
        val raw = ctx.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: throw UserError("사진을 읽지 못했어요.")
        val k = minOf(1f, 1600f / maxOf(raw.width, raw.height))
        val w = (raw.width * k).toInt().coerceAtLeast(1)
        val h = (raw.height * k).toInt().coerceAtLeast(1)
        // 투명한 PNG는 흰 바탕에 그린다
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(out).apply { drawColor(Color.WHITE); drawBitmap(Bitmap.createScaledBitmap(raw, w, h, true), 0f, 0f, null) }
        val bytes = ByteArrayOutputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 85, it); it.toByteArray() }
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }
}
