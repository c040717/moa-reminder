package kr.teamreminder.app

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.tasks.await

/** 친구 한 사람 또는 주고받은 신청. ok면 친구, byMe면 내가 보낸 신청. */
data class Friend(val uid: String, val name: String, val ok: Boolean, val byMe: Boolean)

/** 친구에게 보이는 할 일 한 줄 (제목·마감·분류·장소만). */
data class FriendTask(val title: String, val dueAt: Long, val cat: String, val place: String) {
    val sub: String get() = listOf(cat, place).filter { it.isNotBlank() }.joinToString(" · ")
}

/** 친구에게 보이는 일정 요약. */
data class FriendView(val tasks: List<FriendTask>, val routines: List<Routine>)

/**
 * 친구와 서로 일정 보기.
 *  - friends/{두 uid}: 신청·친구 관계 · friendCodes/{코드}: 코드 → 사람 · friendViews/{uid}: 친구에게 보이는 내 일정 요약
 * 일정 원본은 친구가 못 읽는다. 내 기기가 제목·시간·장소·분류만 골라 요약으로 올린다
 * ('친구에게 보이기'를 끈 것, 메모, 팀 공지, LMS 과제는 빼고). 웹 app.js와 같은 규칙.
 */
object Friends {
    private val db get() = FirebaseFirestore.getInstance()
    private fun me(): String = FirebaseAuth.getInstance().currentUser?.uid ?: throw UserError("다시 로그인해 주세요.")
    private fun pair(a: String, b: String) = if (a < b) "${a}_$b" else "${b}_$a"
    private fun ref(uid: String) = db.collection("friends").document(pair(me(), uid))
    private fun code(c: String) = db.collection("friendCodes").document(c)
    private fun view(uid: String) = db.collection("friendViews").document(uid)

    fun listen(uid: String, onChange: (List<Friend>) -> Unit, onError: (Exception) -> Unit): ListenerRegistration =
        db.collection("friends").whereArrayContains("uids", uid).addSnapshotListener { s, e ->
            if (e != null) onError(e)
            else if (s != null) onChange(
                s.documents.mapNotNull { d ->
                    val other = (d.get("uids") as? List<*>).orEmpty().firstOrNull { it != uid } as? String ?: return@mapNotNull null
                    Friend(other, ((d.get("names") as? Map<*, *>)?.get(other) as? String).orEmpty().take(20), d.getString("status") == "ok", d.getString("from") == uid)
                }.sortedBy { it.name },
            )
        }

    /** 내 친구 코드. 처음이면 만든다 (다른 사람과 겹치면 다시). */
    suspend fun myCode(): String {
        val uid = me()
        val user = db.collection("users").document(uid)
        user.get().await().getString("friendCode")?.let { if (code(it).get().await().getString("uid") == uid) return it }
        repeat(4) {
            val c = Session.newCode()
            if (!code(c).get().await().exists()) {
                user.update("friendCode", c).await()
                code(c).set(mapOf("uid" to uid)).await()
                return c
            }
        }
        throw UserError("친구 코드를 만들지 못했어요. 다시 시도해 주세요.")
    }

    /** 친구 코드로 신청한다. 상대가 먼저 신청해 두었으면 바로 친구가 된다. 사용자에게 보여 줄 말을 돌려준다. */
    suspend fun ask(raw: String, friends: List<Friend>, name: String): String {
        val c = raw.trim().uppercase()
        if (!Regex("[A-Z0-9]{6}").matches(c)) throw UserError("친구 코드 6자리를 입력해 주세요.")
        val uid = code(c).get().await().getString("uid")
            ?: throw UserError("친구 코드에 맞는 사람이 없어요. 그룹 초대 코드가 아닌지 확인해 주세요.")
        val mine = me()
        if (uid == mine) throw UserError("내 친구 코드예요. 친구에게 받은 코드를 넣어 주세요.")
        val f = friends.firstOrNull { it.uid == uid }
        when {
            f?.ok == true -> throw UserError("이미 친구예요.")
            f?.byMe == true -> throw UserError("이미 신청했어요. 친구가 수락하면 일정이 보여요.")
            f != null -> { accept(uid, name); return "서로 신청해서 바로 친구가 됐어요" }
        }
        ref(uid).set(
            mapOf(
                "uids" to listOf(mine, uid).sorted(), "from" to mine, "code" to c, "names" to mapOf(mine to cut(name)),
                "status" to "wait", "at" to System.currentTimeMillis(),
            ),
        ).await()
        return "친구 신청을 보냈어요"
    }

    private fun cut(name: String) = name.trim().take(20).ifBlank { "회원" }

    suspend fun accept(uid: String, name: String) {
        ref(uid).update(mapOf("status" to "ok", "names.${me()}" to cut(name))).await()
    }

    /** 신청 취소·거절·친구 끊기. 보여 줄 사람이 더 없으면 올려 둔 요약도 지운다. */
    suspend fun drop(uid: String, friends: List<Friend>) {
        ref(uid).delete().await()
        if (friends.none { it.uid != uid && (it.ok || it.byMe) }) runCatching { view(me()).delete().await() }
    }

    /** 내 이름을 바꾸면 친구 목록에 보이는 이름도 바꾼다. */
    fun rename(friends: List<Friend>, name: String) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        friends.forEach { ref(it.uid).update("names.$uid", cut(name)) }
    }

    /** 친구에게 보일 내 일정을 고른다: 남은 내 개인 일정과 고정 일정. */
    fun myView(tasks: List<Task>, routines: List<Routine>, uid: String, since: Long): FriendView {
        val day = Fmt.day(since)
        return FriendView(
            tasks.filter { it.isActive && !it.fromLms && !it.shared && !it.friendHide && it.createdBy == uid && it.dueAt >= since }
                .sortedBy { it.dueAt }.take(300)
                .map { FriendTask(it.title.take(80), it.dueAt, it.cat.label.take(20), it.place.take(80)) },
            routines.filter { !it.friendHide && (it.until == null || it.until >= day) }.take(50)
                .map { r -> r.copy(id = "", memo = "", skips = r.skips.filter { it >= day }.toSet()) },
        )
    }

    suspend fun publish(v: FriendView) {
        view(me()).set(
            mapOf(
                "tasks" to v.tasks.map { mapOf("title" to it.title, "dueAt" to it.dueAt.takeIf { d -> d != NO_DUE }, "cat" to it.cat, "place" to it.place) },
                "routines" to v.routines.map { it.toPublic() }, "at" to System.currentTimeMillis(),
            ),
        ).await()
    }

    /** 친구의 일정 요약을 실시간으로 받는다. 아직 올라온 것이 없으면 null. */
    fun watch(uid: String, onChange: (FriendView?) -> Unit, onError: (Exception) -> Unit): ListenerRegistration =
        view(uid).addSnapshotListener { d, e ->
            if (e != null) onError(e)
            else if (d != null) onChange(
                if (!d.exists()) null else FriendView(
                    (d.get("tasks") as? List<*>).orEmpty().mapNotNull { x ->
                        val m = x as? Map<*, *> ?: return@mapNotNull null
                        val title = (m["title"] as? String)?.take(80)?.ifBlank { null } ?: return@mapNotNull null
                        val due = if (m["dueAt"] == null) NO_DUE else (m["dueAt"] as? Number)?.toLong() ?: return@mapNotNull null
                        FriendTask(title, due, (m["cat"] as? String).orEmpty().take(20), (m["place"] as? String).orEmpty().take(80))
                    }.sortedBy { it.dueAt },
                    (d.get("routines") as? List<*>).orEmpty().mapNotNull { (it as? Map<*, *>)?.let { m -> Routine.from(m) } },
                ),
            )
        }

    /** 회원 탈퇴: 친구 관계·요약·코드를 지운다. */
    suspend fun deleteAll(uid: String) {
        for (d in db.collection("friends").whereArrayContains("uids", uid).get().await().documents) d.reference.delete().await()
        runCatching { view(uid).delete().await() }
        db.collection("users").document(uid).get().await().getString("friendCode")?.let { c -> runCatching { code(c).delete().await() } }
    }
}
