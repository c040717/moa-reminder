package kr.teamreminder.app

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.userProfileChangeRequest
import com.google.firebase.firestore.FirebaseFirestore
import com.kakao.sdk.auth.model.OAuthToken
import com.kakao.sdk.common.KakaoSdk
import com.kakao.sdk.common.model.ClientError
import com.kakao.sdk.common.model.ClientErrorCause
import com.kakao.sdk.user.UserApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** 카카오 로그인 창을 닫았을 때. 오류 문구 없이 조용히 넘어간다. */
class KakaoCancelled : Exception("cancelled")

/**
 * 카카오 로그인.
 * 카카오톡(없으면 카카오 계정 웹 화면)으로 로그인 → Supabase "kakao" 함수가 확인하고
 * Firebase 커스텀 토큰을 돌려준다 → 그 토큰으로 Firebase에 로그인한다.
 * Firebase uid는 "kakao:<카카오 회원번호>".
 */
object KakaoLogin {
    /** 카카오 앱 키가 들어 있을 때만 버튼을 보여 준다. */
    val available: Boolean get() = BuildConfig.KAKAO_NATIVE_KEY.isNotBlank() && BuildConfig.SUPABASE_URL.isNotBlank()

    fun init(context: Context) {
        if (BuildConfig.KAKAO_NATIVE_KEY.isNotBlank()) KakaoSdk.init(context, BuildConfig.KAKAO_NATIVE_KEY)
    }

    suspend fun signIn(context: Context) {
        if (!available) throw UserError("카카오 로그인은 아직 준비 중이에요.")
        val kakaoToken = kakaoAccessToken(context)
        val res = withContext(Dispatchers.IO) { call(JSONObject().put("accessToken", kakaoToken), "token") }
        val auth = FirebaseAuth.getInstance()
        val user = auth.signInWithCustomToken(res.getString("token")).await().user
            ?: throw UserError("로그인하지 못했어요. 다시 시도해 주세요.")
        val name = res.optString("name").ifBlank { "회원" }
        val email = res.optString("email")
        // 처음 들어온 사람이면 카카오 닉네임으로 이름을 정해 둔다
        if (user.displayName.isNullOrBlank()) user.updateProfile(userProfileChangeRequest { displayName = name }).await()
        val ref = FirebaseFirestore.getInstance().collection("users").document(user.uid)
        if (!ref.get().await().exists()) {
            ref.set(mapOf("name" to name, "email" to email, "teamId" to null, "role" to ROLE_MEMBER)).await()
        }
    }

    /** 카카오톡이 깔려 있으면 카카오톡으로, 아니면(또는 실패하면) 카카오 계정 화면으로. */
    private suspend fun kakaoAccessToken(context: Context): String {
        val api = UserApiClient.instance
        if (api.isKakaoTalkLoginAvailable(context)) {
            try {
                return suspendCancellableCoroutine { c ->
                    api.loginWithKakaoTalk(context) { token: OAuthToken?, error: Throwable? ->
                        if (token != null) c.resume(token.accessToken) else c.resumeWithException(error ?: KakaoCancelled())
                    }
                }
            } catch (e: Throwable) {
                // 사용자가 직접 취소했으면 계정 화면을 또 띄우지 않는다
                if (e is ClientError && e.reason == ClientErrorCause.Cancelled) throw KakaoCancelled()
            }
        }
        return suspendCancellableCoroutine { c ->
            api.loginWithKakaoAccount(context) { token: OAuthToken?, error: Throwable? ->
                when {
                    token != null -> c.resume(token.accessToken)
                    error is ClientError && error.reason == ClientErrorCause.Cancelled -> c.resumeWithException(KakaoCancelled())
                    else -> c.resumeWithException(UserError("카카오 로그인이 끝나지 않았어요. 다시 시도해 주세요."))
                }
            }
        }
    }

    /**
     * 로그인 연결: 지금 로그인한 계정(구글·이메일)에 이 카카오 계정을 붙인다.
     * 함수가 Firebase ID 토큰으로 "지금 로그인한 사람"을 확인한 뒤 연결해 둔다.
     * 그 뒤로는 카카오로 로그인해도 이 계정으로 들어온다.
     */
    suspend fun link(context: Context) {
        if (!available) throw UserError("카카오 로그인은 아직 준비 중이에요.")
        val user = FirebaseAuth.getInstance().currentUser ?: throw UserError("다시 로그인해 주세요.")
        val kakaoToken = kakaoAccessToken(context)
        val idToken = user.getIdToken(true).await().token ?: throw UserError("다시 로그인해 주세요.")
        withContext(Dispatchers.IO) { call(JSONObject().put("accessToken", kakaoToken).put("link", idToken), "linked") }
    }

    /** Supabase "kakao" 함수 호출. 로그인이면 { token, name, email }, 연결이면 { linked } */
    private fun call(body: JSONObject, need: String): JSONObject {
        val conn = URL(BuildConfig.SUPABASE_URL.trimEnd('/') + "/functions/v1/kakao").openConnection() as HttpURLConnection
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
            if (code !in 200..299 || !j.has(need)) throw UserError(j.optString("error").ifBlank { "카카오 로그인을 확인하지 못했어요." })
            return j
        } finally {
            conn.disconnect()
        }
    }

    /** 로그아웃할 때 카카오 쪽 로그인도 끊어 둔다 (다음에 다른 카카오 계정으로 들어올 수 있게). */
    fun signOut() {
        if (BuildConfig.KAKAO_NATIVE_KEY.isNotBlank()) runCatching { UserApiClient.instance.logout { } }
    }
}
