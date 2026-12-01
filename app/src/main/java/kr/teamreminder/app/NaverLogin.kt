package kr.teamreminder.app

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.userProfileChangeRequest
import com.google.firebase.firestore.FirebaseFirestore
import com.navercorp.nid.NaverIdLoginSDK
import com.navercorp.nid.oauth.OAuthLoginCallback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** 네이버 로그인 창을 닫았을 때. 오류 문구 없이 조용히 넘어간다. */
class NaverCancelled : Exception("cancelled")

/**
 * 네이버 로그인. (카카오 로그인과 같은 흐름)
 * 네이버 앱(없으면 네이버 로그인 웹 화면)으로 로그인 → Supabase "naver" 함수가 확인하고
 * Firebase 커스텀 토큰을 돌려준다 → 그 토큰으로 Firebase에 로그인한다.
 * Firebase uid는 연결된 계정이 있으면 그 uid, 없으면 "naver:<네이버 회원 id>".
 */
object NaverLogin {
    /** 네이버 앱 값이 들어 있을 때만 버튼을 보여 준다. */
    val available: Boolean
        get() = BuildConfig.NAVER_CLIENT_ID.isNotBlank() && BuildConfig.NAVER_CLIENT_SECRET.isNotBlank() &&
            BuildConfig.SUPABASE_URL.isNotBlank()

    fun init(context: Context) {
        if (available) NaverIdLoginSDK.initialize(context, BuildConfig.NAVER_CLIENT_ID, BuildConfig.NAVER_CLIENT_SECRET, "모아")
    }

    suspend fun signIn(context: Context) {
        if (!available) throw UserError("네이버 로그인은 아직 준비 중이에요.")
        val naverToken = naverAccessToken(context)
        val res = withContext(Dispatchers.IO) { call(JSONObject().put("accessToken", naverToken), "token") }
        val user = FirebaseAuth.getInstance().signInWithCustomToken(res.getString("token")).await().user
            ?: throw UserError("로그인하지 못했어요. 다시 시도해 주세요.")
        val name = res.optString("name").ifBlank { "회원" }
        val email = res.optString("email")
        if (user.displayName.isNullOrBlank()) user.updateProfile(userProfileChangeRequest { displayName = name }).await()
        val ref = FirebaseFirestore.getInstance().collection("users").document(user.uid)
        if (!ref.get().await().exists()) {
            ref.set(mapOf("name" to name, "email" to email, "teamId" to null, "role" to ROLE_MEMBER)).await()
        }
    }

    /** 로그인 연결: 지금 로그인한 계정에 이 네이버 계정을 붙인다. */
    suspend fun link(context: Context) {
        if (!available) throw UserError("네이버 로그인은 아직 준비 중이에요.")
        val user = FirebaseAuth.getInstance().currentUser ?: throw UserError("다시 로그인해 주세요.")
        val naverToken = naverAccessToken(context)
        val idToken = user.getIdToken(true).await().token ?: throw UserError("다시 로그인해 주세요.")
        withContext(Dispatchers.IO) { call(JSONObject().put("accessToken", naverToken).put("link", idToken), "linked") }
    }

    private suspend fun naverAccessToken(context: Context): String = suspendCancellableCoroutine { c ->
        NaverIdLoginSDK.authenticate(context, object : OAuthLoginCallback {
            override fun onSuccess() {
                val t = NaverIdLoginSDK.getAccessToken()
                if (t.isNullOrBlank()) c.resumeWithException(UserError("네이버 로그인 정보를 받지 못했어요. 다시 시도해 주세요."))
                else c.resume(t)
            }

            override fun onFailure(httpStatus: Int, message: String) {
                // 사용자가 직접 닫은 경우는 조용히
                val code = NaverIdLoginSDK.getLastErrorCode().code
                if (code == "user_cancel" || code.contains("cancel", ignoreCase = true)) c.resumeWithException(NaverCancelled())
                else c.resumeWithException(UserError("네이버 로그인이 끝나지 않았어요. 다시 시도해 주세요."))
            }

            override fun onError(errorCode: Int, message: String) = onFailure(errorCode, message)
        })
    }

    /** Supabase "naver" 함수 호출. 로그인이면 { token, name, email }, 연결이면 { linked } */
    private fun call(body: JSONObject, need: String): JSONObject {
        val conn = URL(BuildConfig.SUPABASE_URL.trimEnd('/') + "/functions/v1/naver").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 10_000
            conn.readTimeout = 20_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("apikey", BuildConfig.SUPABASE_KEY)
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            val j = runCatching { JSONObject(text) }.getOrElse { JSONObject() }
            if (code !in 200..299 || !j.has(need)) throw UserError(j.optString("error").ifBlank { "네이버 로그인을 확인하지 못했어요." })
            return j
        } finally {
            conn.disconnect()
        }
    }

    /** 로그아웃할 때 네이버 쪽 로그인도 끊어 둔다. */
    fun signOut() {
        if (available) runCatching { NaverIdLoginSDK.logout() }
    }
}
