package kr.teamreminder.app

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.tasks.await

const val ROLE_OWNER = "owner"
const val ROLE_MEMBER = "member"

/** 로그인한 사용자. teamId가 없으면 아직 팀에 들어가지 않은 상태. */
data class Profile(
    val uid: String,
    val name: String,
    val email: String,
    val teamId: String?,
    val role: String,
    /** 내가 직접 만든 카테고리 (기본 5개 뒤에 붙는다). */
    val categories: List<Cat> = emptyList(),
    /** 내가 속한 그룹 전부. (예전 계정은 teamId 하나만 있다) */
    val teamIds: List<String> = listOfNotNull(teamId),
    /** 내 리마인더(목록·달력·알림)에 일정을 반영할 그룹. */
    val shownTeamIds: List<String> = teamIds,
    /** 로그인 연결: 이 계정에 구글·카카오 로그인이 붙어 있는지. 둘 다면 어느 쪽으로 들어와도 같은 계정. */
    val googleLinked: Boolean = false,
    val kakaoLinked: Boolean = false,
    val naverLinked: Boolean = false,
    /** 대외활동 관심 분야 (대외활동 탭 칩). 비어 있으면 전체를 보여 준다. */
    val interests: List<String> = emptyList(),
) {
    /** 팀을 만든 리더. 남이 올린 팀 공지도 고치거나 지울 수 있다. */
    val isOwner: Boolean get() = role == ROLE_OWNER
}

data class Team(val id: String, val name: String, val code: String, val ownerUid: String)

/** 사용자가 고칠 수 있는 입력 실수 (초대 코드가 틀림 등). */
class UserError(message: String) : Exception(message)

/** 로그인과 팀 가입. 데이터는 Firestore의 users/{uid}, teams/{teamId}에 둔다. */
object Session {
    private val auth get() = FirebaseAuth.getInstance()
    private val db get() = FirebaseFirestore.getInstance()
    private fun userDoc(uid: String) = db.collection("users").document(uid)

    // 헷갈리는 글자(0/O, 1/I)는 초대 코드에 쓰지 않는다
    private const val CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    suspend fun signUp(name: String, email: String, password: String) {
        val user = auth.createUserWithEmailAndPassword(email.trim(), password).await().user
            ?: throw UserError("가입하지 못했어요. 다시 시도해 주세요.")
        userDoc(user.uid).set(
            mapOf("name" to name.trim(), "email" to email.trim(), "teamId" to null, "role" to ROLE_MEMBER)
        ).await()
    }

    suspend fun signIn(email: String, password: String) {
        auth.signInWithEmailAndPassword(email.trim(), password).await()
    }

    /** 비밀번호 찾기: 이 이메일로 비밀번호를 다시 정하는 메일을 보낸다 (Firebase가 보냄). */
    suspend fun resetPassword(email: String) {
        if (email.isBlank()) throw UserError("위 칸에 가입한 이메일을 먼저 적어 주세요.")
        auth.setLanguageCode("ko")
        auth.sendPasswordResetEmail(email.trim()).await()
    }

    /**
     * 구글 계정으로 로그인. 기기의 구글 계정 선택 창을 띄우고, 받은 토큰으로 Firebase에 로그인한다.
     * 처음 들어온 사람이면 구글 이름으로 사용자 정보를 만든다.
     */
    /** 기기의 구글 계정 선택 창을 띄워 구글 ID 토큰을 받는다. */
    private suspend fun googleIdToken(context: Context): String {
        val option = GetSignInWithGoogleOption.Builder(context.getString(R.string.default_web_client_id)).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        val credential = CredentialManager.create(context).getCredential(context, request).credential
        if (credential !is CustomCredential || credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            throw UserError("구글 로그인 정보를 받지 못했어요. 다시 시도해 주세요.")
        }
        return GoogleIdTokenCredential.createFrom(credential.data).idToken
    }

    /**
     * 로그인 연결: 지금 계정(카카오·이메일)에 구글 로그인을 붙인다.
     * 그 뒤로는 구글로 로그인해도 이 계정으로 들어온다.
     */
    suspend fun linkGoogle(context: Context) {
        val user = auth.currentUser ?: throw UserError("다시 로그인해 주세요.")
        val idToken = googleIdToken(context)
        try {
            val linked = user.linkWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await().user ?: user
            // 카카오 계정은 이메일이 비어 있을 수 있어서, 구글 이메일로 채워 둔다
            val mail = linked.email ?: linked.providerData.firstOrNull { it.providerId == GoogleAuthProvider.PROVIDER_ID }?.email
            if (!mail.isNullOrBlank()) {
                val ref = userDoc(user.uid)
                if (ref.get().await().getString("email").isNullOrBlank()) ref.update("email", mail).await()
            }
        } catch (e: FirebaseAuthUserCollisionException) {
            throw UserError("이 구글 계정은 이미 다른 모아 계정에서 쓰고 있어요. 구글로 로그인한 뒤 '카카오 연결'을 눌러 주세요.")
        } catch (e: com.google.firebase.auth.FirebaseAuthException) {
            if (e.errorCode == "ERROR_PROVIDER_ALREADY_LINKED") throw UserError("이미 구글이 연결돼 있어요.")
            throw e
        }
    }

    suspend fun signInWithGoogle(context: Context) {
        val idToken = googleIdToken(context)
        val user = auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await().user
            ?: throw UserError("로그인하지 못했어요. 다시 시도해 주세요.")
        val ref = userDoc(user.uid)
        if (!ref.get().await().exists()) {
            ref.set(
                mapOf(
                    "name" to (user.displayName ?: user.email?.substringBefore("@") ?: "회원"),
                    "email" to user.email.orEmpty(), "teamId" to null, "role" to ROLE_MEMBER,
                )
            ).await()
        }
    }

    fun signOut() = auth.signOut()

    /** 로그인하지 않았으면 null. */
    suspend fun profile(): Profile? {
        val user = auth.currentUser ?: return null
        val d = userDoc(user.uid).get().await()
        val current = d.getString("teamId")
        val ids = ((d.get("teamIds") as? List<*>).orEmpty().filterIsInstance<String>() + listOfNotNull(current)).distinct()
        val shown = (d.get("shownTeamIds") as? List<*>)?.filterIsInstance<String>()?.filter { it in ids } ?: ids
        // 예전 계정: 그룹 목록이 없으면 지금 그룹으로 채워 둔다
        if (d.get("teamIds") == null && current != null) {
            userDoc(user.uid).update(mapOf("teamIds" to ids, "shownTeamIds" to ids))
        }
        return Profile(
            uid = user.uid,
            name = d.getString("name").orEmpty(),
            email = user.email.orEmpty(),
            teamId = current,
            role = d.getString("role") ?: ROLE_MEMBER,
            teamIds = ids,
            shownTeamIds = shown,
            categories = (d.get("categories") as? List<*>).orEmpty().mapNotNull { m ->
                val map = m as? Map<*, *> ?: return@mapNotNull null
                val key = map["key"] as? String ?: return@mapNotNull null
                Cat(key, map["label"] as? String ?: "", map["icon"] as? String ?: "etc")
            },
            googleLinked = user.providerData.any { it.providerId == GoogleAuthProvider.PROVIDER_ID },
            // 카카오로 만든 계정이거나, 구글·이메일 계정에 카카오를 연결했으면 (연결은 kakao 함수가 표시해 둔다)
            kakaoLinked = user.uid.startsWith("kakao:") || d.getBoolean("kakaoLinked") == true,
            naverLinked = user.uid.startsWith("naver:") || d.getBoolean("naverLinked") == true,
            interests = (d.get("interests") as? List<*>).orEmpty().filterIsInstance<String>(),
        )
    }

    /** 내 카테고리 목록을 통째로 저장한다. 이미 등록한 일정은 그때의 이름·아이콘을 그대로 갖고 있다. */
    /** 대외활동 관심 분야 저장. */
    suspend fun setInterests(list: List<String>) {
        val uid = auth.currentUser?.uid ?: throw UserError("다시 로그인해 주세요.")
        userDoc(uid).update("interests", list).await()
    }

    suspend fun saveCategories(list: List<Cat>) {
        val uid = auth.currentUser?.uid ?: throw UserError("다시 로그인해 주세요.")
        userDoc(uid).update(
            "categories", list.map { mapOf("key" to it.key, "label" to it.label, "icon" to it.icon) }
        ).await()
    }

    /** 그룹 정보. 내가 소속이 아니면(나간 그룹 등) 읽기가 막혀 null. */
    suspend fun team(id: String): Team? {
        val d = try { db.collection("teams").document(id).get().await() } catch (e: Exception) { return null }
        if (!d.exists()) return null
        return Team(d.id, d.getString("name").orEmpty(), d.getString("code").orEmpty(), d.getString("ownerUid").orEmpty())
    }

    /** 여러 그룹 정보를 한꺼번에 읽는다 (없어진·나간 그룹은 빠진다). */
    suspend fun teams(ids: List<String>): List<Team> = ids.mapNotNull { team(it) }

    /*
     * 그룹 소속은 teams/{id}/members/{uid} 문서로 확인한다 (접근 규칙). 내 정보의 teamIds는 화면용 목록일 뿐.
     * 초대 코드는 codes/{코드} = { teamId } 로 따로 둔다. 코드를 아는 사람만 하나씩 읽을 수 있다.
     * 들어갈 때는 멤버 문서에 joinCode를 함께 적고, 규칙이 그 그룹의 코드와 맞는지 확인한다.
     */
    internal fun newCode() = (1..6).map { CODE_CHARS.random() }.joinToString("")

    private suspend fun myName(uid: String): String =
        userDoc(uid).get().await().getString("name").orEmpty().trim().take(Members.MAX_NAME).ifBlank { "회원" }

    /** 내가 리더인 그룹의 초대 코드 문서가 없으면 만든다 (예전 그룹, 코드가 다른 그룹과 겹친 경우 새 코드로). */
    suspend fun ensureCode(team: Team) {
        val uid = auth.currentUser?.uid ?: return
        if (team.ownerUid != uid || team.code.isBlank()) return
        val ref = db.collection("codes").document(team.code)
        val taken = try {
            val s = ref.get().await()
            if (s.exists() && s.getString("teamId") == team.id) return
            s.exists()
        } catch (_: Exception) { false }
        try {
            if (taken) throw IllegalStateException("taken")
            ref.set(mapOf("teamId" to team.id)).await()
        } catch (_: Exception) {
            repeat(3) {
                val c = newCode()
                try {
                    db.collection("teams").document(team.id).update("code", c).await()
                    db.collection("codes").document(c).set(mapOf("teamId" to team.id)).await()
                    return
                } catch (_: Exception) { /* 다시 */ }
            }
        }
    }

    /**
     * 새 그룹을 만들고 만든 사람을 리더로 등록한다. 이미 다른 그룹에 있어도 하나 더 늘어난다.
     * 새 그룹이 "지금 그룹"(채팅·새 일정의 기본)이 되고, 내 리마인더에도 반영된다.
     */
    suspend fun createTeam(name: String, title: String = "") {
        val uid = auth.currentUser?.uid ?: throw UserError("다시 로그인해 주세요.")
        if (name.isBlank()) throw UserError("그룹 이름을 입력해 주세요.")
        if (title.trim().length > Members.MAX_TITLE) throw UserError("직책은 ${Members.MAX_TITLE}자 이내로 정해 주세요.")
        val code = newCode()
        val doc = db.collection("teams").document()
        // 접근 규칙: 팀 문서 → (리더라서 코드 없이) 멤버 문서 → 초대 코드 문서 → 내 정보 순서
        doc.set(
            mapOf("name" to name.trim(), "code" to code, "ownerUid" to uid, "createdAt" to FieldValue.serverTimestamp())
        ).await()
        doc.collection("members").document(uid)
            .set(mapOf("name" to myName(uid), "title" to title.trim(), "shown" to true)).await()
        ensureCode(Team(doc.id, name.trim(), code, uid))
        userDoc(uid).set(
            mapOf(
                "teamId" to doc.id, "role" to ROLE_OWNER,
                "teamIds" to FieldValue.arrayUnion(doc.id), "shownTeamIds" to FieldValue.arrayUnion(doc.id),
            ),
            SetOptions.merge(),
        ).await()
    }

    /** 초대 코드로 그룹에 들어간다. 이미 들어간 그룹이면 알려 준다. */
    suspend fun joinTeam(code: String, already: List<String> = emptyList(), title: String = "") {
        val uid = auth.currentUser?.uid ?: throw UserError("다시 로그인해 주세요.")
        if (title.trim().length > Members.MAX_TITLE) throw UserError("직책은 ${Members.MAX_TITLE}자 이내로 정해 주세요.")
        val c = code.trim().uppercase()
        if (!Regex("^[A-Z0-9]{6}$").matches(c)) throw UserError("초대 코드 6자리를 입력해 주세요.")
        val found = db.collection("codes").document(c).get().await()
        val teamId = found.getString("teamId") ?: throw UserError("초대 코드에 맞는 그룹이 없어요. 코드를 다시 확인해 주세요.")
        if (teamId in already) throw UserError("이미 들어가 있는 그룹이에요.")
        // 멤버 문서를 만들 때 규칙이 코드를 확인한다 (코드가 틀리면 여기서 막힌다)
        db.collection("teams").document(teamId).collection("members").document(uid)
            .set(mapOf("name" to myName(uid), "title" to title.trim(), "joinCode" to c, "shown" to true), SetOptions.merge()).await()
        val owner = team(teamId)?.ownerUid == uid
        userDoc(uid).set(
            mapOf(
                "teamId" to teamId, "role" to if (owner) ROLE_OWNER else ROLE_MEMBER,
                "teamIds" to FieldValue.arrayUnion(teamId), "shownTeamIds" to FieldValue.arrayUnion(teamId),
            ),
            SetOptions.merge(),
        ).await()
    }

    /** 내 리마인더에 반영할 그룹을 바꾼다. 웹 알림도 반영하는 그룹에만 오도록 멤버 문서에 표시. */
    suspend fun setShown(ids: List<String>, all: List<String> = ids) {
        val uid = auth.currentUser?.uid ?: throw UserError("다시 로그인해 주세요.")
        userDoc(uid).update("shownTeamIds", ids).await()
        for (t in all) runCatching {
            // 멤버 문서가 있을 때만 고친다 (나간 그룹이 되살아나지 않게)
            db.collection("teams").document(t).collection("members").document(uid).update("shown", t in ids)
        }
    }

    /** "지금 그룹"(채팅·새 일정의 기본 그룹)을 바꾼다. role은 그 그룹에서의 역할로 맞춘다. */
    suspend fun setCurrent(team: Team) {
        val uid = auth.currentUser?.uid ?: throw UserError("다시 로그인해 주세요.")
        userDoc(uid).update(mapOf("teamId" to team.id, "role" to if (team.ownerUid == uid) ROLE_OWNER else ROLE_MEMBER)).await()
    }
    /** 그룹에서 나간다. 그 그룹의 일정·채팅은 남고, 내 화면에서만 사라진다. */
    suspend fun leaveTeam(team: Team, rest: List<Team>) {
        val uid = auth.currentUser?.uid ?: throw UserError("다시 로그인해 주세요.")
        // 멤버 문서를 지워야 그 그룹 일정·채팅을 더 이상 볼 수 없다
        try { db.collection("teams").document(team.id).collection("members").document(uid).delete().await() } catch (_: Exception) {}
        val next = rest.firstOrNull()
        userDoc(uid).update(
            mapOf(
                "teamIds" to FieldValue.arrayRemove(team.id), "shownTeamIds" to FieldValue.arrayRemove(team.id),
                "teamId" to next?.id, "role" to if (next != null && next.ownerUid == uid) ROLE_OWNER else ROLE_MEMBER,
            )
        ).await()
    }

    /** 팀원들에게 보이는 이름을 바꾼다. 이미 보낸 채팅의 이름은 그대로 남는다. */
    suspend fun rename(name: String) {
        val uid = auth.currentUser?.uid ?: throw UserError("다시 로그인해 주세요.")
        val n = name.trim()
        if (n.isEmpty()) throw UserError("이름을 입력해 주세요.")
        if (n.length > 20) throw UserError("이름은 20자 이내로 정해 주세요.")
        userDoc(uid).update("name", n).await()
    }

    /**
     * 회원 탈퇴: 내가 올린 일정(개인·공지)과 그룹별 이름·직책, 내 정보, 로그인 계정을 지운다.
     * 이미 보낸 채팅 메시지는 대화 흐름을 위해 남는다(보낼 때의 이름이 그대로 보인다).
     * Firebase는 최근에 로그인한 경우에만 계정 삭제를 허용하므로, 오래됐으면 먼저 다시 로그인하게 한다.
     */
    suspend fun deleteAccount(teamIds: List<String>) {
        val user = auth.currentUser ?: throw UserError("다시 로그인해 주세요.")
        val signedInAt = user.metadata?.lastSignInTimestamp ?: 0L
        if (System.currentTimeMillis() - signedInAt > 4 * 60_000L) {
            throw UserError("보안을 위해 로그아웃 후 다시 로그인한 다음, 바로 탈퇴해 주세요.")
        }
        val uid = user.uid
        for (teamId in teamIds) {
            val team = db.collection("teams").document(teamId)
            val mine = team.collection("tasks").whereEqualTo("createdBy", uid).get().await()
            for (d in mine.documents) {
                WebPush.cancelNow(teamId, d.id)
                d.reference.delete().await()
            }
            try { team.collection("members").document(uid).delete().await() } catch (_: Exception) { /* 없으면 넘어감 */ }
        }
        // AI 비서 연결도 끊는다 (실패해도 회원 정보가 없으면 서버가 일정을 주지 않는다)
        try { AiLinks.revokeAll() } catch (_: Exception) { /* 넘어감 */ }
        // 고정 일정, 친구 관계와 친구에게 보이던 일정 요약
        Routines.deleteAll(uid)
        Friends.deleteAll(uid)
        userDoc(uid).delete().await()
        user.delete().await()
    }

    /** 오류를 사용자에게 보여 줄 문장으로 바꾼다. */
    fun message(e: Exception): String = when (e) {
        is UserError -> e.message.orEmpty()
        is NoCredentialException -> "이 폰에 로그인된 구글 계정이 없어요. 설정에서 구글 계정을 추가해 주세요."
        is GetCredentialException -> "구글 로그인을 완료하지 못했어요. 다시 시도해 주세요."
        is FirebaseAuthWeakPasswordException -> "비밀번호는 6자 이상으로 정해 주세요."
        is FirebaseAuthUserCollisionException -> "이미 가입한 이메일이에요. 로그인해 주세요."
        is FirebaseAuthInvalidUserException -> "가입하지 않은 이메일이에요."
        is com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException -> "보안을 위해 로그아웃 후 다시 로그인한 다음, 바로 탈퇴해 주세요."
        is FirebaseAuthInvalidCredentialsException -> "이메일이나 비밀번호가 맞지 않아요."
        is FirebaseNetworkException -> "인터넷 연결을 확인해 주세요."
        is FirebaseFirestoreException -> when (e.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED -> "저장할 권한이 없어요. 앱을 최신 버전으로 업데이트하거나, 그룹에 다시 들어와 주세요."
            FirebaseFirestoreException.Code.UNAVAILABLE -> "서버에 연결할 수 없어요. 인터넷 연결을 확인해 주세요."
            else -> "문제가 생겼어요. 잠시 뒤 다시 시도해 주세요. (${e.code})"
        }
        else -> "문제가 생겼어요: ${e.message ?: e.javaClass.simpleName}"
    }
}
