package kr.teamreminder.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

/**
 * 요금제 (2026-12-01 확정)
 *  - 무료: 일정·팀·대외활동 전부 + 광고
 *  - Plus 월 1,100원 / 연 9,900원: 광고 제거
 *  - Pro  월 2,200원 / 연 19,800원: 광고 제거 + 홈 화면 위젯 + 관심 분야 새 공고 알림 + 대외활동 마감 3일 전 알림
 *    (처음 3달 무료)
 *
 * 내 요금제는 Firestore plans/{uid} = { tier: "plus"|"pro", until: Timestamp } 에 있다.
 * 앱은 이 문서를 쓸 수 없고(접근 규칙), 결제 확인 서버만 쓴다.
 * 위젯·백그라운드 알림은 앱이 꺼져 있어도 확인해야 해서 폰에도 사본을 둔다.
 */
object Plan {
    /**
     * 결제가 열리기 전에는 Pro 기능(위젯·대외활동 알림)을 모두에게 연다 → 지금 쓰는 사람의 위젯이 갑자기 사라지지 않게.
     * 플레이 결제를 붙이면 true로 바꾼다.
     */
    const val ENFORCED = false

    const val FREE = "free"
    const val PLUS = "plus"
    const val PRO = "pro"

    /** 지금 요금제 (화면용). */
    var tier by mutableStateOf(FREE)
        private set
    /** 요금제 만료일 (없으면 null). */
    var until by mutableStateOf<Long?>(null)
        private set

    /** 광고 제거: Plus·Pro. */
    val adFree: Boolean get() = tier != FREE
    /** Pro 기능을 쓸 수 있는지 (화면용). */
    val pro: Boolean get() = !ENFORCED || tier == PRO

    private var listener: ListenerRegistration? = null
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("plan", Context.MODE_PRIVATE)

    /** Pro 기능을 쓸 수 있는지 (위젯·백그라운드용: 폰에 둔 사본으로 판단). */
    fun isPro(ctx: Context): Boolean {
        if (!ENFORCED) return true
        val p = prefs(ctx)
        val u = p.getLong("until", 0L)
        return p.getString("tier", FREE) == PRO && (u == 0L || u > System.currentTimeMillis())
    }

    /** 로그인한 사람의 요금제를 지켜본다. 로그아웃하면 uid = null. */
    fun watch(ctx: Context, uid: String?) {
        val app = ctx.applicationContext
        listener?.remove()
        listener = null
        set(app, FREE, null)
        if (uid == null) return
        listener = FirebaseFirestore.getInstance().collection("plans").document(uid)
            .addSnapshotListener { d, _ ->
                val u = d?.getTimestamp("until")?.toDate()?.time
                val raw = d?.getString("tier") ?: if (d?.getBoolean("adFree") == true) PLUS else FREE
                val live = u == null || u > System.currentTimeMillis()
                set(app, if (live && (raw == PLUS || raw == PRO)) raw else FREE, u)
            }
    }

    private fun set(ctx: Context, t: String, u: Long?) {
        val changed = t != tier
        tier = t
        until = u
        prefs(ctx).edit().putString("tier", t).putLong("until", u ?: 0L).apply()
        if (changed) ReminderWidget.refresh(ctx)
    }
}
