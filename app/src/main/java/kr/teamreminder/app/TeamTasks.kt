package kr.teamreminder.app

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.tasks.await

/**
 * 일정. Firestore의 teams/{teamId}/tasks/{taskId}에 둔다.
 * 팀원 누구나 등록할 수 있고, 기본은 등록한 사람만 보는 개인 리마인더다.
 * "팀 공지"(shared)에 체크하면 팀원 전체에게 보인다.
 * 완료 체크는 사람마다 따로 doneBy.{uid}에 시각으로 남긴다.
 */
object TeamTasks {
    private fun col(teamId: String) =
        FirebaseFirestore.getInstance().collection("teams").document(teamId).collection("tasks")

    // 접근 규칙이 "공지이거나 내가 등록한 일정만 읽기"라서, 두 조건을 따로 물어보고 합친다
    private fun sharedQuery(teamId: String) = col(teamId).whereEqualTo("shared", true)
    private fun mineQuery(teamId: String, uid: String) = col(teamId).whereEqualTo("createdBy", uid)

    /**
     * 내가 볼 수 있는 일정(공지 + 내 개인 일정)이 바뀔 때마다 onChange를 부른다.
     * onLive는 내 일정이 서버에서 확인됐을 때 부른다 (폰에 남은 사본만 보고 친구에게 올리지 않게).
     */
    fun listen(
        teamId: String,
        uid: String,
        onChange: (List<Task>) -> Unit,
        onError: (Exception) -> Unit,
        onLive: () -> Unit = {},
    ): ListenerRegistration {
        var shared: Map<String, Task>? = null
        var mine: Map<String, Task>? = null
        fun emit() {
            val s = shared ?: return
            val m = mine ?: return
            onChange((s + m).values.toList())
        }
        val a = sharedQuery(teamId).addSnapshotListener { snap, e ->
            if (e != null) onError(e)
            else if (snap != null) { shared = snap.documents.mapNotNull { toTask(it, uid, teamId) }.associateBy { it.id }; emit() }
        }
        val b = mineQuery(teamId, uid).addSnapshotListener(MetadataChanges.INCLUDE) { snap, e ->
            if (e != null) onError(e)
            else if (snap != null) {
                // 내용은 그대로이고 서버 확인 표시만 바뀐 알림이면 화면을 다시 그리지 않는다
                if (mine == null || snap.documentChanges.isNotEmpty()) {
                    mine = snap.documents.mapNotNull { toTask(it, uid, teamId) }.associateBy { it.id }
                    emit()
                }
                if (!snap.metadata.isFromCache) onLive()
            }
        }
        return ListenerRegistration { a.remove(); b.remove() }
    }

    /** 한 번만 읽는다 (앱이 꺼져 있을 때의 주기 확인용). */
    suspend fun fetch(teamId: String, uid: String): List<Task> {
        val s = sharedQuery(teamId).get().await().documents
        val m = mineQuery(teamId, uid).get().await().documents
        return (s + m).distinctBy { it.id }.mapNotNull { toTask(it, uid, teamId) }
    }

    /** 여러 그룹을 한 번에 읽어 합친다. */
    suspend fun fetchAll(teamIds: List<String>, uid: String): List<Task> = teamIds.flatMap { fetch(it, uid) }

    /** 이 일정의 내용을 고치고 지울 수 있는 사람: 등록한 사람, 그리고 공지라면 그 그룹의 리더도. */
    fun canEdit(t: Task, uid: String, isOwner: Boolean): Boolean =
        t.createdBy == uid || (t.shared && isOwner)

    /**
     * 화면에 보여 줄 일정만 고른다. 휴지통은 그 일정을 지울 수 있는 사람에게만 보이고,
     * 완료·삭제한 지 7일이 지난 일정은 누구에게도 보이지 않는다. ownerOf(teamId)는 내가 그 그룹 리더인지.
     */
    fun visible(list: List<Task>, uid: String, ownerOf: (String) -> Boolean, now: Long): List<Task> = list.filter { t ->
        val at = t.archivedAt
        (t.deletedAt == null || canEdit(t, uid, ownerOf(t.teamId))) && (at == null || now - at < RETENTION_MS)
    }.sortedBy { it.dueAt }

    private fun toTask(d: DocumentSnapshot, uid: String, teamId: String): Task? {
        // dueAt이 null로 적혀 있으면 마감 없는 일정, 칸 자체가 없으면 잘못된 문서
        val due = d.getLong("dueAt") ?: if (d.contains("dueAt") && d.get("dueAt") == null) NO_DUE else return null
        val doneBy = d.get("doneBy") as? Map<*, *>
        val myDoneAt = doneBy?.get(uid) as? Long
        return Task(
            id = d.id,
            title = d.getString("title").orEmpty(),
            dueAt = due,
            done = myDoneAt != null,
            doneAt = myDoneAt,
            category = Category.of(d.getString("category")) ?: Category.ETC,
            place = d.getString("place").orEmpty(),
            todo = d.getString("todo").orEmpty(),
            submitTo = d.getString("submitTo").orEmpty(),
            memo = d.getString("memo").orEmpty(),
            deletedAt = d.getLong("deletedAt"),
            doneCount = doneBy?.size ?: 0,
            doneUids = doneBy?.keys?.mapNotNull { it as? String }?.toSet().orEmpty(),
            createdBy = d.getString("createdBy").orEmpty(),
            shared = d.getBoolean("shared") ?: false,
            friendHide = d.getBoolean("friendHide") ?: false,
            customCat = d.getString("catKey")?.takeIf { it.startsWith(Cat.CUSTOM_PREFIX) }?.let {
                Cat(it, d.getString("catLabel").orEmpty(), d.getString("catIcon").orEmpty())
            },
            teamId = teamId,
        )
    }

    /** 등록·수정. createdBy는 처음 등록한 사람 그대로 둔다. 완료 체크와 휴지통 상태는 건드리지 않는다. */
    fun save(teamId: String, t: Task, onError: (Exception) -> Unit) {
        col(teamId).document(t.id).set(
            mapOf(
                "title" to t.title, "dueAt" to t.dueAt.takeIf { t.hasDue }, "category" to t.category.key,
                "place" to t.place, "todo" to t.todo, "submitTo" to t.submitTo, "memo" to t.memo,
                "createdBy" to t.createdBy, "shared" to t.shared, "friendHide" to t.friendHide,
                // 직접 만든 카테고리는 이름·아이콘까지 일정에 같이 적는다 (기본이면 비운다)
                "catKey" to t.customCat?.key, "catLabel" to t.customCat?.label, "catIcon" to t.customCat?.icon,
            ),
            SetOptions.merge(),
        ).addOnFailureListener(onError)
    }

    /** 내 완료 체크 (볼 수 있는 일정이면 누구나, 자기 것만). */
    fun setDone(teamId: String, id: String, uid: String, done: Boolean, onError: (Exception) -> Unit) {
        col(teamId).document(id)
            .update("doneBy.$uid", if (done) System.currentTimeMillis() else FieldValue.delete())
            .addOnFailureListener(onError)
    }

    /** 휴지통으로. 공지였다면 팀원 화면에서는 바로 사라진다. */
    fun trash(teamId: String, id: String, onError: (Exception) -> Unit) {
        col(teamId).document(id).update("deletedAt", System.currentTimeMillis()).addOnFailureListener(onError)
    }

    fun restore(teamId: String, id: String, onError: (Exception) -> Unit) {
        col(teamId).document(id).update("deletedAt", FieldValue.delete()).addOnFailureListener(onError)
    }

    /** 서버에서 완전히 지운다. */
    fun purge(teamId: String, id: String, onError: (Exception) -> Unit) {
        col(teamId).document(id).delete().addOnFailureListener(onError)
    }
}
