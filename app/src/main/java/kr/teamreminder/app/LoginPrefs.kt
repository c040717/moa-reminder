package kr.teamreminder.app

import android.content.Context

/**
 * 로그인 화면 선택: 자동 로그인, 아이디(이메일) 저장.
 *  - 자동 로그인(기본 켬): 끄면 앱을 새로 열 때 로그아웃된다 (같이 쓰는 폰용).
 *  - 아이디 저장(기본 끔): 켜면 다음 로그인 때 이메일이 채워진다. 비밀번호는 저장하지 않는다.
 */
object LoginPrefs {
    private fun p(ctx: Context) = ctx.getSharedPreferences("login", Context.MODE_PRIVATE)

    fun autoLogin(ctx: Context): Boolean = p(ctx).getBoolean("auto", true)
    fun saveId(ctx: Context): Boolean = p(ctx).getBoolean("saveId", false)
    fun savedId(ctx: Context): String = if (saveId(ctx)) p(ctx).getString("id", "").orEmpty() else ""

    /** 로그인에 성공했을 때. 이메일 로그인이 아니면 email은 빈 값(저장된 아이디는 그대로 둔다). */
    fun onSignedIn(ctx: Context, auto: Boolean, saveId: Boolean, email: String) {
        val e = p(ctx).edit().putBoolean("auto", auto).putBoolean("saveId", saveId)
        if (!saveId) e.remove("id") else if (email.isNotBlank()) e.putString("id", email.trim())
        e.apply()
    }

    /** "ui***@gmail.com"처럼 가운데를 가린 아이디 (ID 찾기 안내용). */
    fun masked(email: String): String {
        val at = email.indexOf('@')
        if (at <= 0) return email
        val name = email.substring(0, at)
        val shown = name.take(if (name.length <= 3) 1 else 2)
        return shown + "*".repeat((name.length - shown.length).coerceAtLeast(2)) + email.substring(at)
    }
}
