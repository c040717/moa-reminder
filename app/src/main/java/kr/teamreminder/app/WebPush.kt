package kr.teamreminder.app

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * 웹 푸시 서버(Supabase "push" 함수)에 알린다.
 * 안드로이드 앱 사용자는 앱 자체 알림을 받지만, 아이폰·PC 웹앱 사용자는 이 서버가 보내는 알림을 받는다.
 * 그래서 안드로이드에서 공지·채팅·일정을 올릴 때도 서버에 알려 줘야 웹 사용자에게 알림이 간다.
 * 실패해도 원래 동작(저장·전송)에는 영향이 없다.
 */
object WebPush {
    private const val TAG = "MoaWebPush"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val endpoint get() = BuildConfig.SUPABASE_URL.trimEnd('/') + "/functions/v1/push"

    private fun call(body: JSONObject) {
        if (BuildConfig.SUPABASE_URL.isBlank()) return
        scope.launch {
            try {
                val token = FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token ?: return@launch
                val conn = URL(endpoint).openConnection() as HttpURLConnection
                try {
                    conn.requestMethod = "POST"
                    conn.connectTimeout = 10_000
                    conn.readTimeout = 15_000
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json")
                    conn.setRequestProperty("x-moa-token", token)
                    conn.setRequestProperty("apikey", BuildConfig.SUPABASE_KEY)
                    conn.outputStream.use { it.write(body.toString().toByteArray()) }
                    val code = conn.responseCode
                    if (code !in 200..299) Log.w(TAG, "${body.optString("action")} -> $code")
                } finally {
                    conn.disconnect()
                }
            } catch (e: Exception) {
                Log.w(TAG, "웹 푸시 서버에 알리지 못했어요", e)
            }
        }
    }

    /** 새 채팅: 제목 "[그룹] 이름 (직책)". */
    fun chat(teamId: String, teamName: String, from: Member, preview: String) = call(
        JSONObject().put("action", "notify").put("teamId", teamId).put("kind", "chat")
            .put("title", "[$teamName] ${from.label}").put("body", preview.take(200))
    )

    /** 새 팀 공지. */
    fun notice(teamId: String, teamName: String, t: Task) = call(
        JSONObject().put("action", "notify").put("teamId", teamId).put("kind", "notice")
            .put("title", "[$teamName] 새 팀 공지").put("body", "${t.title} · ${Fmt.date(t.dueAt)}")
    )

    /** 마감 하루 전·1시간 전 알림 예약(저장·복원 때). */
    fun schedule(t: Task) {
        if (t.fromLms || t.teamId.isBlank()) return
        // 마감을 없앴으면 전에 예약한 알림을 지운다
        if (!t.hasDue) return cancel(t)
        call(
            JSONObject().put("action", "schedule").put("teamId", t.teamId).put("taskId", t.id)
                .put("title", t.title).put("dueAt", t.dueAt).put("shared", t.shared)
                .put("category", t.category.key) // 대외활동이면 서버가 3일 전 알림도 예약
        )
    }

    /** 대외활동 관심 분야: 웹 알림 서버가 "관심 분야 새 공고" 알림을 보낼 때 쓴다. */
    fun interests(fields: List<String>) = call(
        JSONObject().put("action", "interests").put("fields", org.json.JSONArray(fields))
    )

    /** 회원 탈퇴 전에: 예약 취소를 끝까지 기다린다 (탈퇴 뒤에는 로그인 토큰이 없어 부를 수 없다). */
    suspend fun cancelNow(teamId: String, taskId: String) {
        if (BuildConfig.SUPABASE_URL.isBlank()) return
        try {
            val token = FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token ?: return
            kotlinx.coroutines.withContext(Dispatchers.IO) {
                val conn = URL(endpoint).openConnection() as HttpURLConnection
                try {
                    conn.requestMethod = "POST"
                    conn.connectTimeout = 10_000
                    conn.readTimeout = 15_000
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json")
                    conn.setRequestProperty("x-moa-token", token)
                    conn.setRequestProperty("apikey", BuildConfig.SUPABASE_KEY)
                    conn.outputStream.use {
                        it.write(JSONObject().put("action", "cancel").put("teamId", teamId).put("taskId", taskId).toString().toByteArray())
                    }
                    conn.responseCode
                } finally {
                    conn.disconnect()
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "탈퇴 전 알림 예약을 지우지 못했어요", e)
        }
    }

    /** 삭제·휴지통: 예약 취소. */
    fun cancel(t: Task) {
        if (t.fromLms || t.teamId.isBlank()) return
        call(JSONObject().put("action", "cancel").put("teamId", t.teamId).put("taskId", t.id))
    }

    /** 내 완료 체크: 내 마감 알림 끄기/켜기. */
    fun done(t: Task, done: Boolean) {
        if (t.fromLms || t.teamId.isBlank()) return
        call(JSONObject().put("action", "done").put("teamId", t.teamId).put("taskId", t.id).put("done", done))
    }
}
