package kr.teamreminder.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.tasks.await

/**
 * 그룹 안에서의 나. 같은 사람이라도 그룹마다 이름과 직책(파트)을 다르게 둘 수 있다.
 * 예) 팀플방: 채정 (팀장) · 알바방: 채정 (매니저) · 회사: 윤채정 (대리)
 */
data class Member(val uid: String, val name: String, val title: String) {
    /** 알림처럼 글자만 쓸 수 있는 곳에서 쓰는 "이름 (직책)". */
    val label: String get() = if (title.isBlank()) name else "$name ($title)"
}

/** 직책 입력 칸 아래에 보여 주는 예시. 눌러서 바로 넣거나 직접 쓴다. */
val TITLE_SUGGESTIONS = listOf("팀장", "자료조사", "발표", "PPT", "사장", "매니저", "알바", "대리", "과장")

/** 그룹 멤버 정보. Firestore의 teams/{teamId}/members/{uid}에 둔다. */
object Members {
    const val MAX_NAME = 20
    const val MAX_TITLE = 12

    private fun col(teamId: String) =
        FirebaseFirestore.getInstance().collection("teams").document(teamId).collection("members")

    /** 그룹 멤버 전체를 uid → Member로 받고, 바뀔 때마다 다시 부른다. */
    fun listen(teamId: String, onChange: (Map<String, Member>) -> Unit, onError: (Exception) -> Unit): ListenerRegistration =
        col(teamId).addSnapshotListener { snap, e ->
            if (e != null) onError(e)
            else if (snap != null) onChange(
                snap.documents.associate { d ->
                    d.id to Member(d.id, d.getString("name").orEmpty(), d.getString("title").orEmpty())
                }
            )
        }

    /** 이 그룹에서의 내 이름·직책을 저장한다. */
    suspend fun save(teamId: String, uid: String, name: String, title: String) {
        val n = name.trim()
        val t = title.trim()
        if (n.isEmpty()) throw UserError("이름을 입력해 주세요.")
        if (n.length > MAX_NAME) throw UserError("이름은 ${MAX_NAME}자 이내로 정해 주세요.")
        if (t.length > MAX_TITLE) throw UserError("직책은 ${MAX_TITLE}자 이내로 정해 주세요.")
        col(teamId).document(uid).set(mapOf("name" to n, "title" to t), SetOptions.merge()).await()
    }

    /** 처음 들어간 그룹(또는 예전에 들어간 그룹)에 내 정보가 없으면 기본 이름으로 만들어 둔다. */
    fun ensure(teamId: String, uid: String, name: String) {
        col(teamId).document(uid).set(mapOf("name" to name.trim().take(MAX_NAME)), SetOptions.merge())
    }
}

/**
 * 직책·파트 입력칸 + 예시 칩. 칩을 누르면 바로 들어가고, 다시 누르면 지운다. 직접 써도 된다.
 * 그룹 만들기·초대 코드 참여·이름 수정 창에서 같이 쓴다.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TitleInput(
    title: String,
    onChange: (String) -> Unit,
    label: String? = "이 그룹에서 내 직책·파트 (선택)",
    hint: String = "예: 팀장, 자료조사, 매니저",
    chips: Boolean = true,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = title, onValueChange = { onChange(it.take(Members.MAX_TITLE)) }, singleLine = true,
            label = label?.let { { Text(it) } },
            placeholder = { Text(hint, color = Ui.Sub) },
            shape = RoundedCornerShape(Ui.RControl), colors = glassFieldColors(), modifier = Modifier.fillMaxWidth(),
        )
        if (chips) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // v5 칩: 평소 흰 바탕 + 회색 테두리, 고르면 옅은 파랑 + 파란 테두리
            TITLE_SUGGESTIONS.forEach { s ->
                val on = title.trim() == s
                Text(
                    s, fontSize = 14.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                    color = if (on) Ui.AccentDeep else Ui.Sub2,
                    modifier = Modifier.clip(CircleShape)
                        .background(if (on) Ui.AccentSoft else Ui.Card)
                        .border(1.dp, if (on) Ui.AccentLine else Ui.Line, CircleShape)
                        .clickable { onChange(if (on) "" else s) }
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                )
            }
        }
    }
}

/** "이름 (직책)"에서 직책 부분만 연하게. */
fun memberText(name: String, title: String, titleColor: Color): AnnotatedString = buildAnnotatedString {
    append(name.ifBlank { "이름 없음" })
    if (title.isNotBlank()) {
        withStyle(SpanStyle(color = titleColor, fontWeight = FontWeight.Normal)) { append(" ($title)") }
    }
}
