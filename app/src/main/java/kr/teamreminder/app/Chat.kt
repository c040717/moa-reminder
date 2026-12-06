package kr.teamreminder.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import com.google.firebase.firestore.ListenerRegistration
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

data class ChatMessage(
    val id: String,
    val uid: String,
    val name: String,
    val text: String,
    val sentAt: Long,
    /** 첨부파일이 있으면 채워진다. */
    val file: SharedFile? = null,
    /** 보낼 때의 직책 (멤버 정보를 아직 못 받았을 때 대신 쓴다). */
    val title: String = "",
    /** 보낸 뒤 고쳤으면 true ("수정됨" 표시). */
    val edited: Boolean = false,
    /** 보낸 사람이 지웠으면 true. 내용은 비어 있고 "삭제된 메시지"로만 보인다. */
    val deleted: Boolean = false,
) {
    /** 알림에 쓰는 "이름 (직책)". */
    val who: String get() = if (title.isBlank()) name else "$name ($title)"

    /** 알림·미리보기에 쓸 한 줄 요약. */
    val preview: String get() = when {
        deleted -> "삭제된 메시지"
        file == null -> text
        file.isImage -> "사진"
        else -> "파일: ${file.name}"
    }
}

/**
 * 차단한 사용자. 이 기기에만 저장하고(내 uid별), 차단한 사람의 메시지는 가리고 알림도 보내지 않는다.
 * Compose에서 바로 다시 그리도록 상태로도 들고 있다.
 */
object Blocks {
    private fun p(ctx: android.content.Context) = ctx.getSharedPreferences("blocks", android.content.Context.MODE_PRIVATE)
    private var loadedFor: String? = null
    var set by mutableStateOf(emptySet<String>())
        private set

    fun of(ctx: android.content.Context, myUid: String): Set<String> {
        if (loadedFor != myUid) {
            set = p(ctx).getStringSet("u_$myUid", emptySet())?.toSet() ?: emptySet()
            loadedFor = myUid
        }
        return set
    }

    fun block(ctx: android.content.Context, myUid: String, uid: String) = save(ctx, myUid, of(ctx, myUid) + uid)
    fun unblock(ctx: android.content.Context, myUid: String, uid: String) = save(ctx, myUid, of(ctx, myUid) - uid)

    private fun save(ctx: android.content.Context, myUid: String, s: Set<String>) {
        p(ctx).edit().putStringSet("u_$myUid", s).apply()
        set = s; loadedFor = myUid
    }
}

/** 신고 사유 (웹과 같은 값). */
val REPORT_REASONS = listOf("스팸·광고", "욕설·괴롭힘", "음란·불법 정보", "기타")

/** 팀 채팅. Firestore의 teams/{teamId}/messages에 둔다. */
object TeamChat {
    /** 화면에 불러오는 최근 메시지 수. */
    private const val RECENT = 200L

    private fun col(teamId: String) =
        FirebaseFirestore.getInstance().collection("teams").document(teamId).collection("messages")

    /** 최근 메시지를 시간순으로 받고, 새 메시지가 올 때마다 다시 부른다. */
    fun listen(
        teamId: String,
        onChange: (List<ChatMessage>) -> Unit,
        onError: (Exception) -> Unit,
    ): ListenerRegistration = col(teamId).orderBy("sentAt").limitToLast(RECENT).addSnapshotListener { snap, e ->
        if (e != null) onError(e)
        else if (snap != null) onChange(snap.documents.mapNotNull(::toMessage))
    }

    /** 최근 메시지를 한 번만 읽는다 (앱이 꺼져 있을 때의 주기 확인용). */
    suspend fun fetchRecent(teamId: String): List<ChatMessage> =
        col(teamId).orderBy("sentAt").limitToLast(30).get().await().documents.mapNotNull(::toMessage)

    private fun toMessage(d: DocumentSnapshot): ChatMessage? {
        val sentAt = d.getLong("sentAt") ?: return null
        val url = d.getString("fileUrl")
        // 우리 저장소 주소가 아니면 파일로 다루지 않는다 (다른 주소·딥링크를 파일처럼 보내는 것 막기)
        val file = if (url != null && FileShare.isOurs(url)) SharedFile(url, d.getString("fileName").orEmpty(), d.getLong("fileSize") ?: 0, d.getString("fileMime").orEmpty()) else null
        return ChatMessage(
            d.id, d.getString("uid").orEmpty(), d.getString("name").orEmpty(), d.getString("text").orEmpty(), sentAt, file,
            d.getString("title").orEmpty(),
            edited = d.getLong("editedAt") != null,
            deleted = d.getBoolean("deleted") == true,
        )
    }

    /** 내 메시지 고치기 (글 메시지만). */
    fun edit(teamId: String, id: String, text: String, onError: (Exception) -> Unit) {
        col(teamId).document(id).update(mapOf("text" to text.trim(), "editedAt" to System.currentTimeMillis()))
            .addOnFailureListener(onError)
    }

    /** 내 메시지 지우기: 문서는 남기고 내용·첨부만 비운다 (대화 순서 유지, "삭제된 메시지"로 보임). */
    fun remove(teamId: String, id: String, onError: (Exception) -> Unit) {
        val gone = FieldValue.delete()
        col(teamId).document(id).update(
            mapOf("text" to "", "deleted" to true, "fileUrl" to gone, "fileName" to gone, "fileSize" to gone, "fileMime" to gone)
        ).addOnFailureListener(onError)
    }

    /** from: 이 그룹에서의 내 이름·직책. 메시지에도 같이 남겨 알림에서 쓴다. */
    fun send(teamId: String, from: Member, text: String, onError: (Exception) -> Unit) {
        col(teamId).add(
            mapOf("uid" to from.uid, "name" to from.name, "title" to from.title, "text" to text.trim(), "sentAt" to System.currentTimeMillis())
        ).addOnSuccessListener { notifyWeb(teamId, from, text.trim()) }.addOnFailureListener(onError)
    }

    /**
     * 채팅방 서랍용: 이 채팅방에서 주고받은 파일·사진 전부 (최근 것부터).
     * fileUrl로 정렬하면 파일이 있는 메시지만 오므로 일반 메시지는 읽지 않는다.
     */
    suspend fun files(teamId: String): List<ChatMessage> =
        col(teamId).orderBy("fileUrl").limit(500).get().await().documents.mapNotNull(::toMessage).sortedByDescending { it.sentAt }

    /** 채팅방 서랍용: 최근 메시지 중 링크가 들어 있는 것 (최근 것부터). */
    suspend fun links(teamId: String): List<Pair<ChatMessage, String>> =
        col(teamId).orderBy("sentAt").limitToLast(500).get().await().documents.mapNotNull(::toMessage)
            .flatMap { m -> LINK.findAll(m.text).map { m to it.value.trimEnd('.', ',', ')', '」') }.toList() }
            .sortedByDescending { it.first.sentAt }

    private val LINK = Regex("""https?://[^\s<>"']+""")

    /** 아이폰·웹 사용자에게도 새 채팅 알림이 가도록 웹 푸시 서버에 알린다. */
    private fun notifyWeb(teamId: String, from: Member, preview: String) {
        FirebaseFirestore.getInstance().collection("teams").document(teamId).get()
            .addOnSuccessListener { WebPush.chat(teamId, it.getString("name").orEmpty(), from, preview) }
    }

    /**
     * 메시지 신고. reports 컬렉션에 남기면 운영자가 확인한다 (규칙: 같은 그룹 멤버만 쓰기, 아무도 못 읽음).
     * 나중에 메시지가 지워져도 확인할 수 있게 내용도 같이 남긴다.
     */
    fun report(teamId: String, m: ChatMessage, reporterUid: String, reason: String, onDone: () -> Unit, onError: (Exception) -> Unit) {
        FirebaseFirestore.getInstance().collection("reports").add(
            mapOf(
                "reporterUid" to reporterUid, "teamId" to teamId, "messageId" to m.id, "targetUid" to m.uid,
                "reason" to reason, "text" to m.text.take(2000), "fileUrl" to (m.file?.url ?: ""),
                "at" to System.currentTimeMillis(),
            )
        ).addOnSuccessListener { onDone() }.addOnFailureListener(onError)
    }

    fun sendFile(teamId: String, from: Member, f: SharedFile, onError: (Exception) -> Unit) {
        col(teamId).add(
            mapOf(
                "uid" to from.uid, "name" to from.name, "title" to from.title, "text" to "", "sentAt" to System.currentTimeMillis(),
                "fileUrl" to f.url, "fileName" to f.name, "fileSize" to f.size, "fileMime" to f.mime,
            )
        ).addOnSuccessListener { notifyWeb(teamId, from, if (f.isImage) "사진" else "파일: ${f.name}") }
            .addOnFailureListener(onError)
    }
}

/** 채팅 탭. bottomSpace는 키보드가 닫혀 있을 때 하단 탭 바에 가리지 않도록 비워 두는 높이. */
@Composable
fun ChatScreen(teamId: String, me: Member, members: Map<String, Member>, onError: (Exception) -> Unit) {
    var messages by remember { mutableStateOf(listOf<ChatMessage>()) }
    var loaded by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var uploading by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ChatMessage?>(null) }
    var editText by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<ChatMessage?>(null) }
    var reporting by remember { mutableStateOf<ChatMessage?>(null) }
    var blocking by remember { mutableStateOf<ChatMessage?>(null) }
    val listState = rememberLazyListState()
    val context = LocalContext.current
    Blocks.of(context, me.uid)
    val blocked = Blocks.set
    val scope = rememberCoroutineScope()
    // 첨부: 사진·문서 등 아무 파일이나 고른다
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        uploading = true
        scope.launch {
            try {
                val f = FileShare.upload(context, teamId, uri)
                TeamChat.sendFile(teamId, me, f, onError)
            } catch (e: Exception) {
                Toast.makeText(context, Session.message(e), Toast.LENGTH_LONG).show()
            } finally {
                uploading = false
            }
        }
    }

    DisposableEffect(teamId) {
        val reg = TeamChat.listen(teamId, {
            messages = it
            loaded = true
        }, onError)
        onDispose { reg.remove() }
    }
    // 새 메시지가 오면 맨 아래로
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    val imeOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    Column(Modifier.fillMaxSize().imePadding()) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            state = listState,
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (loaded && messages.isEmpty()) {
                item {
                    Text(
                        "아직 메시지가 없어요.\n첫 메시지를 보내 보세요.",
                        color = Ui.Sub, fontSize = 14.sp, textAlign = TextAlign.Center, lineHeight = 22.sp,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                    )
                }
            }
            itemsIndexed(messages, key = { _, m -> m.id }) { i, m ->
                val prev = messages.getOrNull(i - 1)
                val newDay = prev == null || Fmt.day(prev.sentAt) != Fmt.day(m.sentAt)
                if (newDay) DayDivider(Fmt.dayLabel(Fmt.day(m.sentAt)))
                Bubble(
                    m, members[m.uid], mine = m.uid == me.uid, showName = newDay || prev?.uid != m.uid,
                    onEdit = { editing = m; editText = m.text }, onDelete = { deleting = m },
                    blocked = m.uid != me.uid && m.uid in blocked,
                    onReport = { reporting = m }, onBlock = { blocking = m },
                    onUnblock = {
                        Blocks.unblock(context, me.uid, m.uid)
                        Toast.makeText(context, "차단을 풀었어요.", Toast.LENGTH_SHORT).show()
                    },
                )
            }
        }
        editing?.let { m ->
            AlertDialog(
                onDismissRequest = { editing = null },
                containerColor = Ui.Card,
                title = { Text("메시지 수정", fontSize = 20.sp, fontWeight = FontWeight.Bold) },
                text = {
                    OutlinedTextField(
                        value = editText, onValueChange = { editText = it.take(2000) }, maxLines = 6,
                        shape = RoundedCornerShape(Ui.RControl), colors = glassFieldColors(), modifier = Modifier.fillMaxWidth(),
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = { TeamChat.edit(teamId, m.id, editText, onError); editing = null },
                        enabled = editText.isNotBlank() && editText.trim() != m.text,
                    ) { Text("저장", color = Ui.Accent, fontWeight = FontWeight.Bold) }
                },
                dismissButton = { TextButton(onClick = { editing = null }) { Text("취소", color = Ui.Sub) } },
            )
        }
        deleting?.let { m ->
            AlertDialog(
                onDismissRequest = { deleting = null },
                containerColor = Ui.Card,
                title = { Text("메시지를 삭제할까요?", fontSize = 20.sp, fontWeight = FontWeight.Bold) },
                text = { Text("모든 멤버에게 '삭제된 메시지'로 보여요. 되돌릴 수 없어요.", fontSize = 14.sp, color = Ui.Sub, lineHeight = 20.sp) },
                confirmButton = {
                    TextButton(onClick = { TeamChat.remove(teamId, m.id, onError); deleting = null }) {
                        Text("삭제", color = Ui.Danger, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = { TextButton(onClick = { deleting = null }) { Text("취소", color = Ui.Sub) } },
            )
        }
        reporting?.let { m ->
            var reason by remember(m.id) { mutableStateOf(REPORT_REASONS.first()) }
            AlertDialog(
                onDismissRequest = { reporting = null },
                containerColor = Ui.Card,
                title = { Text("메시지 신고", fontSize = 20.sp, fontWeight = FontWeight.Bold) },
                text = {
                    Column {
                        Text("운영자가 확인하고 필요하면 조치해요. 신고한 사람은 상대에게 알려지지 않아요.", fontSize = 14.sp, color = Ui.Sub, lineHeight = 20.sp)
                        Spacer(Modifier.height(8.dp))
                        REPORT_REASONS.forEach { r ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(Ui.RControl)).clickable { reason = r }
                                    .padding(vertical = 10.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    Modifier.size(18.dp).clip(CircleShape)
                                        .border(2.dp, if (reason == r) Ui.Accent else Ui.Line, CircleShape)
                                        .padding(4.dp).clip(CircleShape)
                                        .background(if (reason == r) Ui.Accent else Color.Transparent)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(r, fontSize = 15.sp, color = Ui.Ink)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        TeamChat.report(teamId, m, me.uid, reason, onDone = {
                            Toast.makeText(context, "신고했어요. 이 사람의 메시지를 그만 보려면 차단할 수 있어요.", Toast.LENGTH_LONG).show()
                        }, onError = onError)
                        reporting = null
                    }) { Text("신고", color = Ui.Danger, fontWeight = FontWeight.Bold) }
                },
                dismissButton = { TextButton(onClick = { reporting = null }) { Text("취소", color = Ui.Sub) } },
            )
        }
        blocking?.let { m ->
            val name = members[m.uid]?.name?.ifBlank { null } ?: m.name
            AlertDialog(
                onDismissRequest = { blocking = null },
                containerColor = Ui.Card,
                title = { Text("${name}님을 차단할까요?", fontSize = 20.sp, fontWeight = FontWeight.Bold) },
                text = {
                    Text(
                        "이 기기에서 이 사람의 채팅 메시지가 가려지고 채팅 알림도 오지 않아요. 상대에게는 알려지지 않아요. 가려진 메시지를 길게 누르면 언제든 풀 수 있어요.",
                        fontSize = 14.sp, color = Ui.Sub, lineHeight = 20.sp,
                    )
                },
                confirmButton = {
                    TextButton(onClick = { Blocks.block(context, me.uid, m.uid); blocking = null }) {
                        Text("차단", color = Ui.Danger, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = { TextButton(onClick = { blocking = null }) { Text("취소", color = Ui.Sub) } },
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            // 첨부 버튼 (+ 버튼은 일정 등록이라 클립 모양으로 구분)
            Box(
                Modifier.padding(bottom = 8.dp).size(44.dp).glassLite(RoundedCornerShape(50), 22.dp)
                    .clickable(enabled = !uploading) {
                        if (FileShare.configured) pick.launch("*/*")
                        else Toast.makeText(context, "파일 공유 설정이 아직 안 됐어요.", Toast.LENGTH_SHORT).show()
                    }
                    .semantics { contentDescription = "파일 첨부" },
                contentAlignment = Alignment.Center,
            ) {
                if (uploading) Text("…", color = Ui.Accent, fontWeight = FontWeight.Bold)
                else LineIcon(listOf("m21.4 11.1-9.2 9.2a6 6 0 0 1-8.5-8.5l9.2-9.2a4 4 0 0 1 5.7 5.7l-9.2 9.2a2 2 0 0 1-2.8-2.8l8.5-8.5"), Ui.Accent, Modifier.size(20.dp))
            }
            Spacer(Modifier.width(8.dp))
            OutlinedTextField(
                value = draft, onValueChange = { draft = it },
                placeholder = { Text("메시지 입력", color = Ui.Sub.copy(alpha = 0.7f)) },
                maxLines = 4, shape = RoundedCornerShape(Ui.RCard),
                colors = glassFieldColors(),
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(Ui.RCard)).frosted(14.dp),
            )
            Spacer(Modifier.width(8.dp))
            // 전송: 파란 동그라미 (v5)
            Box(
                Modifier.padding(bottom = 8.dp).size(44.dp).clip(RoundedCornerShape(50))
                    .background(if (draft.isNotBlank()) Ui.Accent else Ui.Disabled)
                    .clickable(enabled = draft.isNotBlank()) {
                        TeamChat.send(teamId, me, draft, onError)
                        draft = ""
                    }
                    .semantics { contentDescription = "전송" },
                contentAlignment = Alignment.Center,
            ) { CatIcon("send", Ui.OnAccent, Modifier.size(20.dp)) }
        }
        // 탭 바는 아래에 따로 있으니 조금만 띄운다
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun DayDivider(label: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        Text(
            label, fontSize = 12.sp, color = Ui.Sub, fontWeight = FontWeight.Medium,
            modifier = Modifier.glassLite(RoundedCornerShape(50), 12.dp).padding(horizontal = 12.dp, vertical = 4.dp),
        )
    }
}

/**
 * 말풍선. 내 메시지는 오른쪽 보라색, 다른 사람은 왼쪽 흰색에 "이름 (직책)"을 붙인다.
 * 이름·직책은 지금 멤버 정보를 우선 쓰므로, 나중에 바꿔도 예전 메시지까지 새 이름으로 보인다.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Bubble(
    m: ChatMessage, member: Member?, mine: Boolean, showName: Boolean, onEdit: () -> Unit, onDelete: () -> Unit,
    blocked: Boolean = false, onReport: () -> Unit = {}, onBlock: () -> Unit = {}, onUnblock: () -> Unit = {},
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var menu by remember { mutableStateOf(false) }
    // 길게 누르면 메뉴: 글은 복사, 내 메시지는 수정(글만)·삭제, 남의 메시지는 신고·차단. 삭제된 메시지는 메뉴 없음
    val canMenu = !m.deleted
    val press = Modifier.combinedClickable(enabled = canMenu, onLongClick = { menu = true }, onClick = {})
    Column(
        Modifier.fillMaxWidth().padding(top = if (showName) 6.dp else 0.dp),
        horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
    ) {
        if (showName && !mine) {
            val name = member?.name?.ifBlank { null } ?: m.name
            val title = member?.title ?: m.title
            Text(
                memberText(name, title, Ui.Sub.copy(alpha = 0.6f)), fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Ui.Sub,
                modifier = Modifier.padding(start = 8.dp, bottom = 2.dp),
            )
        }
        Row(verticalAlignment = Alignment.Bottom) {
            val time = @Composable {
                Text(
                    (if (m.edited && !m.deleted) "수정됨 " else "") + Fmt.time(m.sentAt),
                    fontSize = 12.sp, color = Ui.Sub, modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            if (mine) time()
            val shape = RoundedCornerShape(Ui.RCard)
            val f = m.file
            Box {
                when {
                    blocked && !m.deleted -> Text(
                        "차단한 사용자의 메시지예요", fontSize = 14.sp, fontStyle = FontStyle.Italic, color = Ui.Sub,
                        modifier = Modifier.clip(shape).border(1.dp, Ui.Line, shape).then(press).padding(horizontal = 12.dp, vertical = 9.dp),
                    )
                    m.deleted -> Text(
                        "삭제된 메시지예요", fontSize = 14.sp, fontStyle = FontStyle.Italic, color = Ui.Sub,
                        modifier = Modifier.clip(shape).border(1.dp, Ui.Line, shape).padding(horizontal = 12.dp, vertical = 9.dp),
                    )
                    f != null -> FileBubble(f, mine, onLongClick = if (canMenu) ({ menu = true }) else null)
                    else -> Text(
                        m.text,
                        fontSize = 15.sp, lineHeight = 22.sp,
                        color = if (mine) Ui.OnAccent else Ui.Ink,
                        modifier = Modifier
                            .widthIn(max = 260.dp)
                            .then(
                                if (mine) Modifier.clip(shape).background(Ui.AccentBrush)
                                else Modifier.clip(shape).background(Ui.Bubble)
                            )
                            .then(press)
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                    )
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = Ui.Card) {
                    if (blocked) {
                        DropdownMenuItem(text = { Text("차단 풀기") }, onClick = { menu = false; onUnblock() })
                        return@DropdownMenu
                    }
                    if (f == null) DropdownMenuItem(text = { Text("복사") }, onClick = {
                        clipboard.setText(AnnotatedString(m.text)); menu = false
                        Toast.makeText(context, "복사했어요.", Toast.LENGTH_SHORT).show()
                    })
                    if (mine && f == null) DropdownMenuItem(text = { Text("수정") }, onClick = { menu = false; onEdit() })
                    if (mine) DropdownMenuItem(text = { Text("삭제", color = Ui.Danger) }, onClick = { menu = false; onDelete() })
                    if (!mine) {
                        DropdownMenuItem(text = { Text("신고") }, onClick = { menu = false; onReport() })
                        DropdownMenuItem(text = { Text("이 사람 차단", color = Ui.Danger) }, onClick = { menu = false; onBlock() })
                    }
                }
            }
            if (!mine) time()
        }
    }
}

/** 첨부파일 말풍선: 사진은 미리보기, 그 외는 파일 카드. 누르면 브라우저·뷰어로 연다. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileBubble(f: SharedFile, mine: Boolean, onLongClick: (() -> Unit)? = null) {
    val context = LocalContext.current
    val open = {
        try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(f.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (e: Exception) { Toast.makeText(context, "파일을 열 앱이 없어요.", Toast.LENGTH_SHORT).show() }
    }
    val shape = RoundedCornerShape(Ui.RCard)
    if (f.isImage) {
        AsyncImage(
            model = f.url, contentDescription = f.name, contentScale = ContentScale.Crop,
            modifier = Modifier.size(width = 220.dp, height = 160.dp).clip(shape).background(Ui.Surface2).border(1.dp, Ui.Line, shape).combinedClickable(onLongClick = onLongClick) { open() },
        )
    } else {
        Row(
            Modifier.widthIn(max = 260.dp)
                .then(if (mine) Modifier.clip(shape).background(Ui.AccentBrush) else Modifier.clip(shape).background(Ui.Bubble))
                .combinedClickable(onLongClick = onLongClick) { open() }.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(36.dp).clip(RoundedCornerShape(Ui.RBadge)).background(if (mine) Color(0x33FFFFFF) else Ui.AccentSoft),
                contentAlignment = Alignment.Center,
            ) { CategoryIcon(Category.ASSIGNMENT, if (mine) Ui.OnAccent else Ui.Accent, Modifier.size(18.dp)) }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(f.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (mine) Ui.OnAccent else Ui.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(FileShare.sizeLabel(f.size), fontSize = 12.sp, color = if (mine) Ui.OnAccent.copy(alpha = 0.8f) else Ui.Sub)
            }
        }
    }
}

/**
 * 채팅방 서랍 (카카오톡 채팅방 서랍처럼): 이 채팅방에서 주고받은 사진·파일·링크를 한곳에서 본다.
 * 누르면 브라우저·뷰어로 연다.
 */
@Composable
fun ChatDrawer(teamId: String, members: Map<String, Member>) {
    val context = LocalContext.current
    var tab by remember { mutableStateOf(0) }
    var files by remember { mutableStateOf<List<ChatMessage>?>(null) }
    var links by remember { mutableStateOf<List<Pair<ChatMessage, String>>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(teamId) {
        try {
            files = TeamChat.files(teamId)
            links = TeamChat.links(teamId)
        } catch (e: Exception) {
            error = Session.message(e)
        }
    }
    val open = open@{ url: String ->
        if (!FileShare.isOurs(url) && !FileShare.isWeb(url)) return@open
        try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (e: Exception) { Toast.makeText(context, "열 수 있는 앱이 없어요.", Toast.LENGTH_SHORT).show() }
    }
    fun who(m: ChatMessage) = members[m.uid]?.name?.ifBlank { null } ?: m.name
    val photos = files.orEmpty().filter { it.file?.isImage == true }
    val docs = files.orEmpty().filter { it.file?.isImage == false }

    Column(Modifier.fillMaxSize()) {
        Segmented(
            listOf("사진 ${photos.size}", "파일 ${docs.size}", "링크 ${links.orEmpty().size}"), tab,
            modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 12.dp),
        ) { tab = it }
        val loading = files == null && error == null
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val empty = when (tab) { 0 -> photos.isEmpty(); 1 -> docs.isEmpty(); else -> links.orEmpty().isEmpty() }
            when {
                error != null -> item { DrawerNote(error!!) }
                loading -> item { DrawerNote("불러오는 중…") }
                empty -> item { DrawerNote(when (tab) { 0 -> "아직 주고받은 사진이 없어요."; 1 -> "아직 주고받은 파일이 없어요."; else -> "최근 대화에 링크가 없어요." }) }
                tab == 0 -> {
                    // 사진: 3칸 바둑판, 달마다 묶는다
                    photos.groupBy { Fmt.day(it.sentAt).let { d -> "${d.year}년 ${d.monthValue}월" } }.forEach { (month, list) ->
                        item(key = "m-$month") { Text(month, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ui.Sub2, modifier = Modifier.padding(top = 8.dp)) }
                        items(list.chunked(3), key = { it.first().id }) { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                row.forEach { m ->
                                    AsyncImage(
                                        model = m.file!!.url, contentDescription = m.file.name, contentScale = ContentScale.Crop,
                                        modifier = Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(Ui.RBadge)).background(Ui.Surface2)
                                            .clickable { open(m.file.url) },
                                    )
                                }
                                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
                tab == 1 -> items(docs, key = { it.id }) { m ->
                    val f = m.file!!
                    DrawerRow(
                        icon = { CategoryIcon(Category.ASSIGNMENT, Ui.Accent, Modifier.size(20.dp)) },
                        title = f.name, sub = "${FileShare.sizeLabel(f.size)} · ${Fmt.date(m.sentAt)} · ${who(m)}",
                    ) { open(f.url) }
                }
                else -> items(links.orEmpty(), key = { "${it.first.id}-${it.second}" }) { (m, url) ->
                    DrawerRow(
                        icon = { LineIcon(listOf("M10 13a5 5 0 0 0 7.54.54l3-3a5 5 0 0 0-7.07-7.07l-1.72 1.71", "M14 11a5 5 0 0 0-7.54-.54l-3 3a5 5 0 0 0 7.07 7.07l1.71-1.71"), Ui.Accent, Modifier.size(20.dp)) },
                        title = url.removePrefix("https://").removePrefix("http://"), sub = "${Fmt.date(m.sentAt)} · ${who(m)}",
                    ) { open(url) }
                }
            }
        }
    }
}

@Composable
private fun DrawerNote(text: String) {
    Text(text, color = Ui.Sub, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp))
}

/** 서랍의 파일·링크 한 줄: 아이콘 타일 + 이름 + 크기·날짜·보낸 사람. */
@Composable
private fun DrawerRow(icon: @Composable () -> Unit, title: String, sub: String, onClick: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(Ui.RControl)).background(Ui.AccentSoft), contentAlignment = Alignment.Center) { icon() }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Ui.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(sub, fontSize = 12.sp, color = Ui.Sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** 하단 탭의 채팅 아이콘: 말풍선 (다른 아이콘과 같은 선 아이콘 세트). */
@Composable
fun ChatIcon(color: Color, modifier: Modifier = Modifier.size(24.dp)) =
    LineIcon(listOf("M7.9 20A9 9 0 1 0 4 16.1L2 22Z"), color, modifier)
