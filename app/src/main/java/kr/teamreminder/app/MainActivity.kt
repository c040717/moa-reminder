package kr.teamreminder.app

import android.Manifest
import android.app.DatePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.rememberUpdatedState
import androidx.core.content.ContextCompat
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.util.Calendar
import java.util.UUID

const val TAB_LIST = 0
const val TAB_CALENDAR = 1
const val TAB_CHAT = 2
const val TAB_GROUPS = 3
const val TAB_ACTS = 4

/** 탭 위에 덮어 띄우는 화면. */
private const val OV_NONE = 0
private const val OV_ADD = 1
private const val OV_ARCHIVE = 2
private const val OV_GROUPS = 3
/** 채팅방 서랍: 이 채팅방에서 주고받은 사진·파일·링크 모아 보기 */
private const val OV_DRAWER = 4

/** 앱을 열었을 때 어디까지 진행됐는지. */
private const val ST_LOADING = 0
private const val ST_ERROR = 1
private const val ST_AUTH = 2
private const val ST_TEAM = 3
private const val ST_MAIN = 4

@OptIn(ExperimentalLayoutApi::class)
class MainActivity : ComponentActivity() {
    /** 서버에서 받은 그룹 일정 (반영하는 그룹 것만). */
    private var teamTasks by mutableStateOf(listOf<Task>())

    /** 내 LMS 과제. 이 폰에만 있고 서버에 올리지 않는다. */
    private var lmsTasks by mutableStateOf(listOf<Task>())

    /** 남은 일정과 보관함(완료·휴지통) 일정 전부 = 그룹 일정 + 내 LMS 과제. */
    private val tasks: List<Task> get() = (teamTasks + lmsTasks).sortedBy { it.dueAt }

    /** LMS 과제를 폰 저장소에서 다시 읽고, 화면·위젯용 사본을 갱신한다. */
    private fun reloadLms() {
        LmsSync.publish(this)
        lmsTasks = LmsStore.all(this)
    }

    /** 목록·달력에 보이는 남은 일정. */
    private val active: List<Task> get() = tasks.filter { it.isActive }

    /** 내 고정 일정 (알바·수업처럼 반복). */
    private var routines by mutableStateOf(listOf<Routine>())
    /** 상세·편집 화면에 열려 있는 고정 일정. */
    private var openRoutine by mutableStateOf<Routine?>(null)
    /** 꾹 누르거나 삭제를 누른 고정 일정. 날짜가 있으면 그 날만 쉬기도 고를 수 있다. */
    private var routineMenu by mutableStateOf<Pair<Routine, LocalDate?>?>(null)

    /** 친구와 주고받은 친구 신청. */
    private var friends by mutableStateOf(listOf<Friend>())
    /** 달력에서 보고 있는 친구. null이면 내 달력. */
    private var calWho by mutableStateOf<String?>(null)
    private val calFriend: Friend? get() = friends.firstOrNull { it.ok && it.uid == calWho }

    /** 서버에서 확인한 내 일정: 그룹들과 고정 일정. 다 확인되기 전에는 친구에게 올리지 않는다. */
    private val liveTeams = mutableStateMapOf<String, Boolean>()
    private var routinesLive by mutableStateOf(false)
    private var sentView: FriendView? = null

    /** 상세·편집 화면에 열려 있는 일정. */
    private var editingId by mutableStateOf<String?>(null)

    /** 로그인한 사용자. 값을 올리면 sessionTick이 로그인 상태를 다시 읽는다. */
    private var profile by mutableStateOf<Profile?>(null)
    /** 내가 속한 그룹 전부. */
    private var teams by mutableStateOf(listOf<Team>())
    /** "지금 그룹": 채팅과 새 일정의 기본 그룹. */
    private var team by mutableStateOf<Team?>(null)
    private var sessionTick by mutableIntStateOf(0)
    /** 대외활동 새로고침 버튼을 누를 때마다 1씩 올라간다. */
    private var actsReload by mutableIntStateOf(0)

    /** 그룹별로 받은 일정. 반영하는 그룹 것만 합쳐서 tasks에 넣는다. */
    private val tasksByTeam = mutableMapOf<String, List<Task>>()

    /** 그룹별 멤버(그 그룹에서 쓰는 이름·직책). 채팅 이름 표시와 그룹 화면에 쓴다. */
    private val membersByTeam = mutableStateMapOf<String, Map<String, Member>>()

    /** 이 그룹에서의 내 정보. 아직 정하지 않았으면 기본 이름, 직책 없음. */
    private fun myMember(teamId: String): Member {
        val p = profile
        val uid = p?.uid.orEmpty()
        val m = membersByTeam[teamId]?.get(uid)
        return Member(uid, m?.name?.ifBlank { null } ?: p?.name.orEmpty(), m?.title.orEmpty())
    }

    private val shownIds: List<String> get() = profile?.shownTeamIds.orEmpty().filter { id -> teams.any { it.id == id } }

    /** 내가 이 그룹의 리더인지. */
    private fun ownerOf(teamId: String): Boolean = teams.firstOrNull { it.id == teamId }?.ownerUid == profile?.uid

    private fun teamName(teamId: String): String = teams.firstOrNull { it.id == teamId }?.name.orEmpty()

    /** 헤더의 그룹 버튼 글자: 반영 중인 그룹이 하나면 그 이름, 여럿이면 개수. */
    private fun groupLabel(): String {
        val shown = shownIds
        return when {
            shown.size == 1 -> teamName(shown[0])
            shown.isEmpty() -> "그룹 선택"
            else -> "그룹 ${shown.size}개"
        }
    }

    /** 그룹 목록·내 정보를 서버에서 다시 읽는다 (화면은 그대로 둔 채). */
    private suspend fun reloadGroups() {
        val p = Session.profile() ?: return
        val ts = Session.teams(p.teamIds)
        profile = p
        teams = ts
        // 내가 리더인 그룹의 초대 코드 문서 확인 (예전 그룹)
        ts.forEach { runCatching { Session.ensureCode(it) } }
        team = ts.firstOrNull { it.id == p.teamId } ?: ts.firstOrNull()
        saveNotifySession()
    }

    /** 앱이 꺼져 있을 때도 새 일정·채팅을 확인할 수 있게 그룹 정보를 남긴다. */
    private fun saveNotifySession() {
        val p = profile ?: return
        Notifier.saveSession(this, p.uid, shownIds, teams.map { it.id }, teams.filter { it.ownerUid == p.uid }.map { it.id })
        // 빠른 메모(앱 밖)가 저장될 그룹: 지금 그룹이 반영 중이면 그것, 아니면 반영 중인 첫 그룹
        Surfaces.setHomeTeam(this, team?.id?.takeIf { it in shownIds } ?: shownIds.firstOrNull() ?: team?.id)
        Surfaces.refresh(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // 상태바·내비게이션 바 아이콘: 라이트 모드면 어둡게, 다크 모드면 밝게 (휴대폰 설정을 따라감)
        val clear = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(clear, clear),
            navigationBarStyle = SystemBarStyle.auto(clear, clear),
        )
        super.onCreate(savedInstanceState)
        startTab = intent.getIntExtra(Notifier.EXTRA_TAB, -1)
        KakaoLogin.init(applicationContext)
        NaverLogin.init(applicationContext)
        Ads.init(applicationContext)
        // 자동 로그인을 끈 사람: 앱을 새로 열면 로그아웃 (같이 쓰는 폰에서 다음 사람이 내 일정을 못 보게)
        if (savedInstanceState == null && !LoginPrefs.autoLogin(this) &&
            com.google.firebase.auth.FirebaseAuth.getInstance().currentUser != null
        ) {
            Session.signOut()
            KakaoLogin.signOut()
            NaverLogin.signOut()
            Notifier.clearSession(this)
            LmsSettings.disconnect(this)
            TaskStore.replaceAll(this, emptyList())
            ReminderWidget.refresh(this)
        }
        // LMS가 연결돼 있으면 6시간마다 가져오기 예약을 확인 (이미 있으면 그대로 둠)
        runCatching { if (LmsSettings.connected(this)) LmsSync.schedule(this) }
        Ui.loadMode(this)
        setContent {
            // 화면 모드: 그룹 탭 → 설정 → 화면 모드 (기본은 휴대폰 설정을 따라감)
            val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
            Ui.dark = when (Ui.mode) { Ui.MODE_LIGHT -> false; Ui.MODE_DARK -> true; else -> systemDark }
            // 상태바·내비게이션 바 아이콘도 화면 모드에 맞춘다
            LaunchedEffect(Ui.dark) {
                val c = android.graphics.Color.TRANSPARENT
                val style = if (Ui.dark) SystemBarStyle.dark(c) else SystemBarStyle.light(c, c)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            MaterialTheme(colorScheme = Ui.scheme, typography = Ui.typography) {
                CompositionLocalProvider(LocalContentColor provides Ui.Ink) { Root() }
            }
        }
    }

    /** 로그인 → 팀 가입 → 본 화면 순서로 보여 준다. */
    @Composable
    private fun Root() {
        var stage by remember { mutableIntStateOf(ST_LOADING) }
        var error by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(sessionTick) {
            stage = ST_LOADING
            try {
                val p = Session.profile()
                val ts = p?.let { Session.teams(it.teamIds) }.orEmpty()
                profile = p
                teams = ts
                ts.forEach { runCatching { Session.ensureCode(it) } }
                team = ts.firstOrNull { it.id == p?.teamId } ?: ts.firstOrNull()
                Plan.watch(this@MainActivity, p?.uid)
                if (p != null) {
                    // 관심 분야 새 공고 알림: 폰(앱이 꺼져 있을 때 확인)과 웹 알림 서버에 관심 분야를 맞춰 둔다
                    Notifier.saveInterests(this@MainActivity, p.interests)
                    WebPush.interests(ActFilter.load(this@MainActivity).forPush(p.interests))
                    // 앱을 열 때도 오늘 새 공고를 확인한다 (하루 한 번만 알림)
                    launch { runCatching { Notifier.checkNewActs(this@MainActivity) } }
                }
                if (p != null && ts.isNotEmpty()) saveNotifySession()
                stage = when {
                    p == null -> ST_AUTH
                    ts.isEmpty() -> ST_TEAM
                    else -> ST_MAIN
                }
            } catch (e: Exception) {
                error = Session.message(e)
                stage = ST_ERROR
            }
        }
        val signOut: () -> Unit = {
            Session.signOut()
            KakaoLogin.signOut()
            NaverLogin.signOut()
            Notifier.clearSession(this)
            // 다른 계정으로 로그인했을 때 이전 일정이 보이지 않게 폰의 사본을 비운다.
            // 내 LMS 토큰과 LMS 과제도 함께 지운다 (다음 사람이 내 LMS를 보지 못하게)
            LmsSettings.disconnect(this)
            teamTasks = emptyList()
            lmsTasks = emptyList()
            TaskStore.replaceAll(this, emptyList())
            ReminderWidget.refresh(this)
            sessionTick++
        }
        GlassRoot(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            when (stage) {
                ST_LOADING -> Text("불러오는 중…", color = Ui.Sub)
                ST_ERROR -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                    Text(error.orEmpty(), color = Ui.Sub, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(12.dp))
                    PillButton("다시 시도", onClick = { sessionTick++ }, filled = true)
                }
                ST_AUTH -> AuthScreen(onDone = { sessionTick++ })
                ST_TEAM -> profile?.let { TeamSetupScreen(it, onDone = { sessionTick++ }, onSignOut = signOut) }
                else -> App(onSignOut = signOut)
            }
        }
        if (plansOpen) PlansDialog { plansOpen = false }
        // 앱 업데이트: 새 버전 확인 → 새 버전이면 한 번 안내 (확인은 onResume에서)
        LaunchedEffect(Updater.message) { Updater.message?.let { toast(it); Updater.message = null } }
        if (Updater.prompt != null) SettingSheet("새 버전이 나왔어요", onClose = { Updater.prompt = null }) { UpdateCard() }
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        reload()
        // 화면이 꺼져 있을 때 열려 인터넷이 없었으면 실패하니, 앱으로 돌아올 때마다 다시 본다 (성공하면 1시간에 한 번만)
        Notifier.clearUpdate(this)
        lifecycleScope.launch { Updater.autoCheck(this@MainActivity) }
    }

    /** 서버 응답을 기다리는 동안 폰에 남아 있는 사본을 먼저 보여 준다. */
    private fun reload() {
        teamTasks = TaskStore.all(this).filter { !it.fromLms }
        lmsTasks = LmsStore.all(this)
    }

    /** 이 일정을 내가 고치고 지울 수 있는지 (내 LMS 과제, 내가 등록한 일정, 또는 공지인데 내가 그 그룹 리더). */
    private fun canEdit(t: Task): Boolean = t.fromLms || TeamTasks.canEdit(t, profile?.uid.orEmpty(), ownerOf(t.teamId))

    /** 그룹 일정이 바뀌면 화면·위젯용 사본과 마감 알림을 갱신한다 (LMS 과제도 함께). */
    private fun publishTasks(notify: Boolean) {
        val uid = profile?.uid ?: return
        TaskStore.replaceAll(this, teamTasks + lmsTasks)
        ReminderWidget.refresh(this)
        Notifier.onTasks(this, tasks, uid, notify = notify)
    }

    private fun writeFailed(e: Exception) = toast(Session.message(e))

    /**
     * 실시간 수신이 끊겼을 때. 방금 나간 그룹은 정리되기 직전에 "권한 없음"이 한 번 오므로 그건 조용히 넘긴다.
     */
    private fun listenFailed(e: Exception) {
        val denied = (e as? com.google.firebase.firestore.FirebaseFirestoreException)?.code ==
            com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED
        if (!denied) writeFailed(e)
    }

    /**
     * 서버에서 한 그룹의 일정이 올 때마다 불린다. 반영하는 그룹들의 일정을 합쳐 보여 준다.
     * 완료·삭제한 지 7일이 지난 일정은 숨기고, 휴지통에서 7일이 지난 일정은 지울 수 있는 사람의 폰이 서버에서 지운다.
     */
    private fun onTeamTasks(teamId: String, list: List<Task>) {
        val now = System.currentTimeMillis()
        val uid = profile?.uid ?: return
        list.filter { it.deletedAt != null && now - it.deletedAt >= RETENTION_MS && canEdit(it) }
            .forEach { TeamTasks.purge(teamId, it.id, ::writeFailed) }
        tasksByTeam[teamId] = list
        val shown = shownIds.toSet()
        tasksByTeam.keys.retainAll(shown)
        teamTasks = TeamTasks.visible(tasksByTeam.values.flatten(), uid, ::ownerOf, now)
        // 앱을 보고 있을 때는 새 일정이 화면에 바로 보이므로 알림은 띄우지 않는다
        publishTasks(notify = !resumed)
    }

    /** 앱 화면이 지금 사용자 눈앞에 있는지. */
    private var resumed = false

    /** 알림을 눌러 들어왔을 때 열 탭. 없으면 -1. */
    private var startTab by mutableIntStateOf(-1)

    override fun onPause() {
        super.onPause()
        resumed = false
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        startTab = intent.getIntExtra(Notifier.EXTRA_TAB, -1)
    }

    private fun changed() {
        reload()
        ReminderWidget.refresh(this)
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private fun complete(t: Task) {
        if (t.fromLms) LmsStore.setDone(this, t.id, true).also { reloadLms() }
        else {
            TeamTasks.setDone(t.teamId, t.id, profile?.uid ?: return, true, ::writeFailed)
            WebPush.done(t, true)
        }
        toast("완료했어요 · 보관함에서 볼 수 있어요")
    }

    private fun moveToTrash(t: Task) {
        if (t.fromLms) LmsStore.trash(this, t.id).also { reloadLms() }
        else {
            TeamTasks.trash(t.teamId, t.id, ::writeFailed)
            WebPush.cancel(t)
        }
        toast("휴지통으로 옮겼어요 · 7일 뒤 완전 삭제")
    }

    /** 목록에서 꾹 누른 일정. 삭제할지 묻는 창을 띄운다. */
    private var deleting by mutableStateOf<Task?>(null)

    private fun askDelete(t: Task) {
        if (canEdit(t)) deleting = t else toast("팀 공지는 올린 사람과 리더만 지울 수 있어요")
    }

    @Composable
    private fun DeleteDialog(t: Task) {
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("이 일정을 삭제할까요?", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(t.title, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        (if (t.shared) "팀원 모두의 목록에서 사라져요. " else "") + "휴지통에서 7일 안에 되돌릴 수 있어요.",
                        color = Ui.Sub2, lineHeight = 22.sp,
                    )
                }
            },
            confirmButton = { TextButton(onClick = { deleting = null; moveToTrash(t) }) { Text("삭제", color = Ui.Danger) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("취소") } },
        )
    }

    /** 보관함에서 되돌리기(완료 취소) 또는 복원(휴지통에서 꺼내기). */
    private fun restoreTask(t: Task) {
        val inTrash = t.deletedAt != null
        if (t.fromLms) {
            if (inTrash) LmsStore.restore(this, t.id) else LmsStore.setDone(this, t.id, false)
            reloadLms()
        } else {
            if (inTrash) {
                TeamTasks.restore(t.teamId, t.id, ::writeFailed)
                WebPush.schedule(t)
            } else {
                TeamTasks.setDone(t.teamId, t.id, profile?.uid ?: return, false, ::writeFailed)
                WebPush.done(t, false)
            }
        }
        toast(if (inTrash && t.done) "완료 목록으로 복원했어요" else "남은 일정으로 되돌렸어요")
    }

    /** 완전 삭제. LMS 과제는 다음 동기화 때 되살아나지 않게 흔적만 남긴다. */
    private fun purgeTask(t: Task) {
        if (t.fromLms) LmsStore.purge(this, t.id).also { reloadLms() }
        else {
            TeamTasks.purge(t.teamId, t.id, ::writeFailed)
            WebPush.cancel(t)
        }
    }

    @Composable
    private fun App(onSignOut: () -> Unit) {
        // 본 화면이 떠 있는 동안, 반영하는 그룹들의 일정을 실시간으로 받는다
        val uid = profile?.uid
        val shownKey = shownIds.joinToString(",")
        DisposableEffect(shownKey, uid) {
            val regs = if (uid != null) shownIds.map { id ->
                TeamTasks.listen(id, uid, { onTeamTasks(id, it) }, ::listenFailed) { liveTeams[id] = true }
            } else emptyList()
            // 반영을 끈 그룹의 일정은 바로 화면에서 뺀다
            tasksByTeam.keys.retainAll(shownIds.toSet())
            if (uid != null) {
                teamTasks = TeamTasks.visible(tasksByTeam.values.flatten(), uid, ::ownerOf, System.currentTimeMillis())
                TaskStore.replaceAll(this@MainActivity, teamTasks + lmsTasks)
            }
            saveNotifySession()
            onDispose { regs.forEach { it.remove() }; liveTeams.clear() }
        }
        // 내 고정 일정과 친구 목록
        DisposableEffect(uid) {
            val regs = if (uid != null) listOf(
                Routines.listen(uid, { list, live -> routines = list; if (live) routinesLive = true }, ::listenFailed),
                Friends.listen(uid, { friends = it }, ::listenFailed),
            ) else emptyList()
            onDispose {
                regs.forEach { it.remove() }
                routines = emptyList(); routinesLive = false; friends = emptyList()
                calWho = null; openRoutine = null; routineMenu = null; sentView = null
            }
        }
        // 내 일정이 바뀌면 잠깐 모았다가 친구에게 보일 요약을 올린다 (친구가 있거나 내가 신청했을 때만)
        val ready = routinesLive && shownIds.all { liveTeams[it] == true }
        LaunchedEffect(teamTasks, routines, friends, ready) {
            if (uid == null || !ready) return@LaunchedEffect
            if (friends.none { it.ok || it.byMe }) { sentView = null; return@LaunchedEffect }
            delay(800)
            val since = LocalDate.now().minusDays(31).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            val v = Friends.myView(teamTasks, routines, uid, since)
            if (v == sentView) return@LaunchedEffect
            try {
                Friends.publish(v)
                sentView = v
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("Friends", "publish", e)
            }
        }

        var tab by remember { mutableIntStateOf(TAB_LIST) }
        // 알림을 눌러 들어왔으면 그 탭을 연다
        LaunchedEffect(startTab) {
            if (startTab >= 0) {
                tab = startTab
                startTab = -1
            }
        }
        // 채팅은 그룹마다 따로. 채팅 탭에서 고른 그룹 (처음엔 "지금 그룹")
        var chatTeamId by remember { mutableStateOf(team?.id) }
        if (chatTeamId == null || teams.none { it.id == chatTeamId }) chatTeamId = team?.id
        // 보고 있지 않은 그룹 채팅에 온 메시지는 알림으로 알려 준다
        val chatOpenFor by rememberUpdatedState(if (tab == TAB_CHAT) chatTeamId else null)
        val allKey = teams.joinToString(",") { it.id }
        DisposableEffect(allKey, uid) {
            val regs = if (uid != null) teams.map { t ->
                TeamChat.listen(t.id, {
                    Notifier.onMessages(this@MainActivity, t.id, t.name, it, uid, notify = !(resumed && chatOpenFor == t.id))
                }, ::listenFailed)
            } else emptyList()
            // 그룹마다 멤버 이름·직책. 내 정보가 아직 없는 그룹이면 기본 이름으로 만들어 둔다
            val memberRegs = if (uid != null) teams.map { t ->
                Members.listen(t.id, { map ->
                    membersByTeam[t.id] = map
                }, ::listenFailed)
            } else emptyList()
            membersByTeam.keys.retainAll(teams.map { it.id }.toSet())
            onDispose {
                regs.forEach { it.remove() }
                memberRegs.forEach { it.remove() }
            }
        }
        // 안드로이드 13부터는 알림 권한을 직접 받아야 한다
        val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
        LaunchedEffect(Unit) {
            if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                    this@MainActivity, Manifest.permission.POST_NOTIFICATIONS,
                ) != PackageManager.PERMISSION_GRANTED
            ) askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        var overlay by remember { mutableIntStateOf(OV_NONE) }
        // 목록 탭에서 고른 날. null이면 일주일 전체
        var listDay by remember { mutableStateOf<LocalDate?>(null) }
        var selectedDay by remember { mutableStateOf(LocalDate.now()) }

        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(Unit) {
            while (true) {
                now = System.currentTimeMillis()
                delay(30_000)
            }
        }

        val editing = editingId?.let { id -> tasks.firstOrNull { it.id == id } }
        // 일정 추가는 화면 위에 올라오는 바텀 시트라, 뒤 화면과 탭 바는 그대로 둔다
        val routine = openRoutine.takeIf { editing == null }
        val onMain = editing == null && routine == null && (overlay == OV_NONE || overlay == OV_ADD)
        val close = { if (editing != null) editingId = null else if (routine != null) openRoutine = null else overlay = OV_NONE }
        BackHandler(enabled = !onMain, onBack = close)

        // 배경은 바깥 GlassRoot가 깔아 두었다 (흰 바탕, 맨 위만 옅은 파랑)
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Header(
                    title = when {
                        editing != null -> "일정 상세"
                        routine != null -> "고정 일정"
                        overlay == OV_ARCHIVE -> "보관함"
                        overlay == OV_DRAWER -> "채팅방 서랍"
                        overlay == OV_GROUPS -> "그룹"
                        tab == TAB_LIST -> "내 일정"
                        tab == TAB_CHAT -> "채팅"
                        tab == TAB_GROUPS -> "그룹"
                        tab == TAB_ACTS -> "대외활동"
                        else -> "달력"
                    },
                    today = Fmt.day(now),
                    onArchive = { overlay = OV_ARCHIVE },
                    // 채팅 탭에서는 보관함 대신 채팅방 서랍
                    onDrawer = if (tab == TAB_CHAT && chatTeamId != null) { { overlay = OV_DRAWER } } else null,
                    onTeam = { tab = TAB_GROUPS },
                    onClose = if (onMain) null else close,
                    onRefresh = when {
                        !onMain -> null
                        tab == TAB_LIST || tab == TAB_CALENDAR -> { { refresh() } }
                        tab == TAB_ACTS -> { { actsReload += 1 } }
                        else -> null
                    },
                )
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        editing != null -> key(editing.id) {
                            TaskForm(editing, null) { editingId = null }
                        }
                        routine != null -> key(routine.id) {
                            RoutineForm(routine, onSave = { if (saveRoutine(it)) openRoutine = null }, onDelete = { routineMenu = routine to null })
                        }
                        overlay == OV_ARCHIVE -> ArchiveScreen(now)
                        overlay == OV_DRAWER -> chatTeamId?.let { cid -> key(cid) { ChatDrawer(cid, membersByTeam[cid].orEmpty()) } }
                        overlay == OV_GROUPS || tab == TAB_GROUPS -> GroupsScreen(onSignOut) { calWho = it; overlay = OV_NONE; tab = TAB_CALENDAR }
                        tab == TAB_LIST -> ReminderList(now, listDay) { listDay = it }
                        tab == TAB_ACTS -> ActivitiesScreen()
                        tab == TAB_CHAT -> {
                            val me = profile
                            val cid = chatTeamId
                            if (cid != null && me != null) Column(Modifier.fillMaxSize()) {
                                // 그룹이 여럿이면 위에서 어느 그룹 채팅을 볼지 고른다
                                if (teams.size > 1) FlowRow(
                                    Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    teams.forEach { g -> PillButton(g.name, onClick = { chatTeamId = g.id }, filled = g.id == cid) }
                                }
                                Box(Modifier.weight(1f)) { key(cid) { ChatScreen(cid, myMember(cid), membersByTeam[cid].orEmpty(), ::writeFailed) } }
                            }
                        }
                        else -> CalendarScreen(now, selectedDay) { selectedDay = it }
                    }
                    // 목록·달력에서는 오른쪽 아래에 떠 있는 "일정 추가" 버튼
                    if (onMain && (tab == TAB_LIST || (tab == TAB_CALENDAR && calFriend == null))) {
                        AddButton(Modifier.align(Alignment.BottomEnd).padding(end = 20.dp, bottom = 16.dp)) { overlay = OV_ADD }
                    }
                }
                if (onMain) BottomBar(tab = tab, onSelect = { if (it == tab) TabTaps.tryEmit(Unit) else tab = it })
            }
        }
        deleting?.let { DeleteDialog(it) }
        routineMenu?.let { (r, d) -> RoutineMenu(r, d) }
        if (overlay == OV_ADD) AddSheet(defaultDay = if (tab == TAB_CALENDAR) selectedDay else null, onClose = { overlay = OV_NONE }) { day ->
            selectedDay = day
            overlay = OV_NONE
        }
    }

    /** 고정 일정을 저장한다. 잘못 적은 칸이 있으면 알려 주고 false. */
    private fun saveRoutine(r: Routine): Boolean {
        val uid = profile?.uid ?: return false
        r.error()?.let { toast(it); return false }
        Routines.save(uid, r, ::writeFailed)
        toast(if (r.id.isEmpty()) "고정 일정으로 등록했어요" else "저장했어요")
        return true
    }

    /** 고정 일정을 꾹 눌렀을 때(그날만 쉬기·삭제), 상세에서 삭제를 눌렀을 때(삭제만). */
    @Composable
    private fun RoutineMenu(r: Routine, day: LocalDate?) {
        val uid = profile?.uid ?: return
        SettingSheet(if (day != null) r.title else "고정 일정을 삭제할까요?", onClose = { routineMenu = null }) {
            if (day == null) Text(r.title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Ui.Ink)
            Text(
                (if (day != null) "이 날만 쉬거나, 반복 전체를 삭제할 수 있어요. " else "") + "삭제하면 지난 날짜의 기록까지 사라지고 되돌릴 수 없어요.",
                fontSize = 14.sp, color = Ui.Sub2, lineHeight = 21.sp,
            )
            if (day != null) PillButton("${Fmt.dayLabel(day)}만 쉬기", modifier = Modifier.fillMaxWidth(), filled = true, arrow = true, onClick = {
                routineMenu = null
                Routines.save(uid, r.copy(skips = r.skips + day), ::writeFailed)
                toast("${Fmt.dayLabel(day)}은 쉬어요")
            })
            Text(
                "전체 삭제", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Ui.Danger, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(Ui.RControl)).border(1.dp, Ui.LineStrong, RoundedCornerShape(Ui.RControl)).clickable {
                    routineMenu = null
                    openRoutine = null
                    Routines.delete(uid, r.id, ::writeFailed)
                    toast("고정 일정을 삭제했어요")
                }.padding(vertical = 17.dp),
            )
        }
    }

    /** 일정 추가 바텀 시트 (v5): 화면 아래에서 올라오고, 뒤 화면은 어둡게. */
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun AddSheet(defaultDay: LocalDate?, onClose: () -> Unit, onDone: (LocalDate) -> Unit) {
        val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = onClose,
            sheetState = state,
            containerColor = Ui.Card,
            shape = RoundedCornerShape(topStart = Ui.RCard, topEnd = Ui.RCard),
        ) {
            // AI: 캡처를 고르면 일정을 찾아 칸을 채운다. 여러 개면 고르는 목록
            val scope = rememberCoroutineScope()
            var aiBusy by remember { mutableStateOf(false) }
            var aiItems by remember { mutableStateOf<List<Ai.Item>?>(null) }
            var seed by remember { mutableStateOf<Ai.Item?>(null) }
            // 할 일·마감(0) 또는 알바·수업 같은 고정 일정(1)
            var kind by remember { mutableIntStateOf(0) }
            val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
                if (uri == null) return@rememberLauncherForActivityResult
                aiBusy = true
                scope.launch {
                    try {
                        val items = Ai.read(this@MainActivity, uri)
                        when {
                            items.isEmpty() -> toast("캡처에서 일정을 찾지 못했어요. 직접 적어 주세요.")
                            items.size == 1 -> { seed = items[0]; toast("캡처 내용으로 채웠어요. 확인하고 등록하세요.") }
                            else -> aiItems = items
                        }
                    } catch (e: Exception) {
                        toast(Session.message(e))
                    }
                    aiBusy = false
                }
            }
            Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 20.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("새 일정", fontSize = 20.sp, lineHeight = 1.25.em, fontWeight = FontWeight.Bold, color = Ui.Ink, modifier = Modifier.weight(1f))
                if (aiItems == null && kind == 0) Text(
                    if (aiBusy) "캡처 읽는 중…" else "✨ 캡처로 채우기",
                    color = Ui.Accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Ui.AccentSoft)
                        .clickable(enabled = !aiBusy) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                )
            }
            val list = aiItems
            if (list == null) Segmented(
                listOf("할 일·마감", "고정 일정"), selected = kind, enabled = !aiBusy,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 12.dp).fillMaxWidth(),
            ) { kind = it }
            if (kind == 1) {
                val from = defaultDay ?: LocalDate.now()
                RoutineForm(Routine(from = from, days = setOf(Routine.dow(from))), onSave = { if (saveRoutine(it)) onDone(from) })
            } else if (list != null) AiPicker(list, onBack = { aiItems = null }, onOne = { aiItems = null; seed = it }) { chosen ->
                val tid = team?.id?.takeIf { it in shownIds } ?: shownIds.firstOrNull() ?: team?.id.orEmpty()
                if (tid.isNotBlank()) chosen.forEach { x ->
                    val t = Task(
                        id = UUID.randomUUID().toString(), title = x.title, dueAt = x.dueAt, category = x.category,
                        place = x.place, memo = x.memo, createdBy = profile?.uid.orEmpty(), teamId = tid,
                    )
                    TeamTasks.save(tid, t, ::writeFailed)
                    WebPush.schedule(t)
                }
                toast("내 일정에 ${chosen.size}개 추가했어요")
                onDone(Fmt.day(chosen.minOf { it.dueAt }))
            } else key(seed) { TaskForm(null, defaultDay, seed, onDone) }
        }
    }

    /** AI가 찾은 일정이 여러 개일 때: 넣을 것만 고른다. 하나를 누르면 그 일정을 고쳐서 등록. */
    @Composable
    private fun AiPicker(items: List<Ai.Item>, onBack: () -> Unit, onOne: (Ai.Item) -> Unit, onAdd: (List<Ai.Item>) -> Unit) {
        val on = remember(items) { mutableStateListOf(*items.map { true }.toTypedArray()) }
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()
                .padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("캡처에서 일정 ${items.size}개를 찾았어요. 넣을 것만 골라 주세요. 하나를 누르면 고쳐서 등록할 수 있어요.", color = Ui.Sub, fontSize = 14.sp)
            items.forEachIndexed { i, x ->
                val sel = on[i]
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .background(if (sel) Ui.AccentSoft else Ui.Surface2)
                        .clickable { onOne(x) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(26.dp).clip(RoundedCornerShape(8.dp))
                            .background(if (sel) Ui.Accent else Ui.Card)
                            .border(1.5.dp, if (sel) Ui.Accent else Ui.Line, RoundedCornerShape(8.dp))
                            .clickable { on[i] = !sel },
                        contentAlignment = Alignment.Center,
                    ) { if (sel) Text("✓", color = Ui.OnAccent, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(x.title, color = Ui.Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            listOf(Fmt.date(x.dueAt), x.category.label, x.place).filter { it.isNotBlank() }.joinToString(" · "),
                            color = Ui.Sub, fontSize = 13.sp,
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            val n = on.count { it }
            PillButton("${n}개 내 일정에 추가", onClick = { onAdd(items.filterIndexed { i, _ -> on[i] }) },
                modifier = Modifier.fillMaxWidth(), filled = true, enabled = n > 0, arrow = true)
            Text(
                "직접 적을래요", color = Ui.Accent, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.align(Alignment.CenterHorizontally).clip(CircleShape).clickable(onClick = onBack)
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            )
        }
    }

    /** 오른쪽 아래 떠 있는 파란 "+ 일정 추가" 버튼. */
    @Composable
    private fun AddButton(modifier: Modifier, onClick: () -> Unit) {
        Row(
            modifier
                .shadow(10.dp, CircleShape, ambientColor = Ui.Accent.copy(alpha = 0.3f), spotColor = Ui.Accent.copy(alpha = 0.35f))
                .clip(CircleShape)
                .background(Ui.Accent)
                .clickable(onClick = onClick)
                .padding(start = 20.dp, end = 22.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlusIcon(Ui.OnAccent, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("일정 추가", color = Ui.OnAccent, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }

    /**
     * 그룹 화면: 내가 속한 그룹마다 "내 리마인더에 반영"을 켜고 끈다.
     * 여기서 새 그룹을 만들거나 초대 코드로 다른 그룹에 들어가고, 내 이름·로그아웃도 한다.
     */
    /** 로그인 연결 한 줄: [아이콘] 이름 ……… 연결됨 / 연결하기 */
    @Composable
    private fun LinkRow(
        label: String, linked: Boolean, busy: Boolean,
        icon: @Composable () -> Unit, bg: Color, onLink: () -> Unit,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) {
            Box(
                Modifier.size(28.dp).clip(CircleShape).background(bg).border(1.dp, Ui.Line, CircleShape),
                contentAlignment = Alignment.Center,
            ) { icon() }
            Text(label, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Ui.Ink, modifier = Modifier.padding(start = 12.dp).weight(1f))
            if (linked) {
                Text("연결됨", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ui.AccentDeep)
            } else {
                PillButton("연결하기", onClick = onLink, enabled = !busy)
            }
        }
    }

    /** 그룹 화면 (위 설명 참고). */
    @Composable
    private fun GroupsScreen(onSignOut: () -> Unit, onFriend: (String) -> Unit) {
        val p = profile ?: return
        val scope = rememberCoroutineScope()
        var newName by remember { mutableStateOf("") }
        var code by remember { mutableStateOf("") }
        var newTitle by remember { mutableStateOf("") }
        var joinTitle by remember { mutableStateOf("") }
        var myName by remember(p.name) { mutableStateOf(p.name) }
        var busy by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<String?>(null) }
        var leaving by remember { mutableStateOf<Team?>(null) }
        var editingMember by remember { mutableStateOf<Team?>(null) }
        var deleting by remember { mutableStateOf(false) }
        var dropping by remember { mutableStateOf<Friend?>(null) }
        var friendCode by remember { mutableStateOf("") }
        /** 지금 열린 설정 창: create·join·lms·info·link·ai·friend */
        var sheet by remember { mutableStateOf<String?>(null) }

        fun run(done: String, block: suspend () -> Unit) {
            busy = true
            error = null
            scope.launch {
                try {
                    block()
                    reloadGroups()
                    if (done.isNotEmpty()) toast(done)
                } catch (e: KakaoCancelled) {
                    // 카카오 창을 직접 닫았으면 아무 말 없이 넘어간다
                } catch (e: NaverCancelled) {
                    // 네이버 창도 마찬가지
                } catch (e: Exception) {
                    error = Session.message(e)
                    // 오류 문구는 화면 맨 아래에 있어 안 보일 수 있으니 바로 알려 준다
                    toast(Session.message(e))
                } finally {
                    busy = false
                }
            }
        }

        fun toggle(id: String) {
            val now = shownIds
            val next = if (id in now) now - id else now + id
            profile = p.copy(shownTeamIds = next)
            scope.launch { try { Session.setShown(next, teams.map { it.id }) } catch (e: Exception) { writeFailed(e) } }
        }

        Column(
            Modifier.fillMaxSize().imePadding().verticalScroll(rememberTabScrollState()).navigationBarsPadding()
                .padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("내 그룹", fontSize = 20.sp, lineHeight = 1.25.em, fontWeight = FontWeight.Bold, color = Ui.Ink, modifier = Modifier.weight(1f))
                Text("체크한 그룹이 내 일정에 모여요", fontSize = 12.sp, color = Ui.Sub)
            }
            teams.forEach { g ->
                val on = g.id in shownIds
                val owner = g.ownerUid == p.uid
                GlassCard(Modifier.fillMaxWidth(), onClick = { toggle(g.id) }) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(24.dp).clip(RoundedCornerShape(Ui.RBadge))
                                .background(if (on) Ui.Accent else Ui.Card)
                                .border(2.dp, if (on) Ui.Accent else Ui.Line, RoundedCornerShape(Ui.RBadge)),
                            contentAlignment = Alignment.Center,
                        ) { if (on) LineIcon(listOf("M20 6 9 17l-5-5"), Ui.OnAccent, Modifier.size(15.dp)) }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(g.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                Spacer(Modifier.width(8.dp))
                                Badge(if (owner) "리더" else "팀원", if (owner) Ui.Accent else Ui.Sub)
                            }
                            Text(
                                if (owner) "초대 코드 ${g.code}" else if (on) "내 리마인더에 반영 중" else "반영 안 함",
                                fontSize = 12.sp, color = Ui.Sub,
                            )
                        }
                        SmallAction("나가기", Ui.Sub) { leaving = g }
                    }
                    // 이 그룹에서의 내 이름·직책 (그룹마다 다르게)
                    val mine = myMember(g.id)
                    Row(
                        Modifier.padding(start = 16.dp, end = 14.dp, bottom = 14.dp).fillMaxWidth()
                            .glassInset(14.dp).clickable { editingMember = g }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("이 그룹에서 나", fontSize = 12.sp, color = Ui.Sub)
                            Text(
                                memberText(mine.name, mine.title, Ui.Sub),
                                fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            val others = membersByTeam[g.id].orEmpty().values.filter { it.uid != p.uid && it.name.isNotBlank() }
                            if (others.isNotEmpty()) Text(
                                buildAnnotatedString {
                                    others.sortedBy { it.name }.forEachIndexed { i, m ->
                                        if (i > 0) append(" · ")
                                        append(memberText(m.name, m.title, Ui.Sub.copy(alpha = 0.7f)))
                                    }
                                },
                                fontSize = 12.sp, color = Ui.Sub, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                        Text(if (mine.title.isBlank()) "직책 정하기" else "수정", fontSize = 12.sp, color = Ui.Accent, fontWeight = FontWeight.Medium)
                    }
                }
            }
            // 그룹 만들기·참여는 버튼 두 개로 (누르면 창에서 입력) — 화면당 주 버튼 1개, 카드 연속 줄이기
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("새 그룹 만들기", onClick = { sheet = "create" }, modifier = Modifier.weight(1f), arrow = true)
                PillButton("초대 코드로 참여", onClick = { sheet = "join" }, modifier = Modifier.weight(1f), arrow = true)
            }
            Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.Bottom) {
                Text("친구", fontSize = 20.sp, lineHeight = 1.25.em, fontWeight = FontWeight.Bold, color = Ui.Ink, modifier = Modifier.weight(1f))
                Text("서로 일정을 볼 수 있어요", fontSize = 12.sp, color = Ui.Sub)
            }
            val asks = friends.filter { !it.ok && !it.byMe }
            if (friends.isNotEmpty()) GlassCard(Modifier.fillMaxWidth()) {
                (asks + friends.filter { it.ok } + friends.filter { !it.ok && it.byMe }).forEachIndexed { i, f ->
                    if (i > 0) SettingDivider()
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp)
                            .then(if (f.ok) Modifier.clickable(onClickLabel = "일정 보기") { onFriend(f.uid) } else Modifier)
                            .padding(start = 16.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (f.byMe && !f.ok) "보낸 신청" else f.name.ifBlank { "이름 없음" }, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                                color = Ui.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            if (!f.ok && !f.byMe) Text("친구 신청", fontSize = 13.sp, color = Ui.Sub)
                        }
                        when {
                            f.ok -> {
                                Text("일정 보기", fontSize = 14.sp, color = Ui.Sub)
                                SmallAction("끊기", Ui.Sub) { dropping = f }
                            }
                            f.byMe -> {
                                Text("수락 기다리는 중", fontSize = 14.sp, color = Ui.Sub)
                                SmallAction("취소", Ui.Sub) { if (!busy) run("신청을 취소했어요") { Friends.drop(f.uid, friends) } }
                            }
                            else -> {
                                SmallAction("거절", Ui.Sub) { if (!busy) run("신청을 거절했어요") { Friends.drop(f.uid, friends) } }
                                PillButton("수락", onClick = { run("친구가 됐어요") { Friends.accept(f.uid, p.name) } }, filled = true, enabled = !busy)
                            }
                        }
                    }
                }
            }
            if (asks.isNotEmpty()) Text(
                "수락하면 서로의 개인 일정을 볼 수 있어요. 가리고 싶은 일정은 그 일정에서 '친구에게 보이기'를 끄세요.",
                fontSize = 14.sp, color = Ui.Sub, lineHeight = 20.sp,
            )
            PillButton("친구 추가", onClick = { sheet = "friend" }, modifier = Modifier.fillMaxWidth(), arrow = true)
            Text("설정", fontSize = 20.sp, lineHeight = 1.25.em, fontWeight = FontWeight.Bold, color = Ui.Ink, modifier = Modifier.padding(top = 16.dp))
            // 설정은 카드 여러 개 대신 한 목록으로 묶는다
            GlassCard(Modifier.fillMaxWidth()) {
                val lmsOn = LmsSettings.connected(this@MainActivity)
                SettingRow("LMS 연결", if (lmsOn) "연결됨" else "연결 안 함") { sheet = "lms" }
                SettingDivider()
                SettingRow("알림", "휴대폰 설정") {
                    runCatching {
                        startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName))
                    }
                }
                SettingDivider()
                SettingRow("화면 모드", Ui.modeLabel()) { sheet = "theme" }
                SettingDivider()
                SettingRow("위젯·잠금화면", "Pro", accent = true) { sheet = "widgets" }
                SettingDivider()
                SettingRow("로그인 연결", listOfNotNull(
                    "구글".takeIf { p.googleLinked }, "카카오".takeIf { p.kakaoLinked }, "네이버".takeIf { p.naverLinked },
                ).joinToString(" · ").ifEmpty { "없음" }) { sheet = "link" }
                SettingDivider()
                SettingRow("AI 비서 연결", "챗GPT·클로드 등") { sheet = "ai" }
                SettingDivider()
                SettingRow(
                    "요금제",
                    Plan.label(),
                    accent = !Plan.adFree,
                ) { openPlans() }
                SettingDivider()
                SettingRow(
                    "앱 업데이트",
                    if (Updater.hasUpdate) "새 버전 ${Updater.latest?.version}" else BuildConfig.VERSION_NAME,
                    accent = Updater.hasUpdate,
                ) { sheet = "update" }
                SettingDivider()
                SettingRow("내 정보", p.name) { sheet = "info" }
            }
            ErrorText(error)
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.Center) {
                SmallAction("로그아웃", Ui.Sub2) { onSignOut() }
                // 이용약관·개인정보처리방침 (웹과 같은 페이지)
                SmallAction("이용약관", Ui.Sub2) {
                    runCatching { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://team-reminder-95157.web.app/terms.html"))) }
                }
                SmallAction("개인정보처리방침", Ui.Sub2) {
                    runCatching { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://team-reminder-95157.web.app/privacy.html"))) }
                }
                SmallAction("회원 탈퇴", Ui.Sub) { deleting = true }
            }
            // 맨 아래 작은 배너 (요금제면 안 보임)
            Ads.Banner(Modifier.padding(top = 8.dp))
            if (Ads.showHouse) HouseBanner()
        }

        // ── 설정 항목을 누르면 뜨는 창 ──
        when (sheet) {
            "create" -> SettingSheet("새 그룹 만들기", onClose = { sheet = null }) {
                Text("만든 사람이 리더가 돼요. 초대 코드로 팀원을 불러요.", fontSize = 14.sp, color = Ui.Sub)
                OutlinedTextField(
                    value = newName, onValueChange = { newName = it.take(20) }, singleLine = true,
                    placeholder = { Text("예: 마케팅 팀플, 카페 알바", color = Ui.Sub) },
                    shape = RoundedCornerShape(Ui.RControl), colors = glassFieldColors(), modifier = Modifier.fillMaxWidth(),
                )
                TitleInput(newTitle, { newTitle = it })
                PillButton("그룹 만들기", onClick = { sheet = null; run("그룹을 만들었어요") { Session.createTeam(newName, newTitle); newName = ""; newTitle = "" } },
                    modifier = Modifier.fillMaxWidth(), filled = true, arrow = true, enabled = newName.isNotBlank() && !busy)
            }
            "join" -> SettingSheet("초대 코드로 참여", onClose = { sheet = null }) {
                Text("팀원에게 받은 6자리 코드를 넣어 주세요.", fontSize = 14.sp, color = Ui.Sub)
                OutlinedTextField(
                    value = code, onValueChange = { code = it.uppercase().take(6) }, singleLine = true,
                    placeholder = { Text("초대 코드 6자리", color = Ui.Sub) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    shape = RoundedCornerShape(Ui.RControl), colors = glassFieldColors(), modifier = Modifier.fillMaxWidth(),
                )
                TitleInput(joinTitle, { joinTitle = it })
                PillButton("참여하기", onClick = { sheet = null; run("그룹에 들어왔어요") { Session.joinTeam(code, teams.map { it.id }, joinTitle); code = ""; joinTitle = "" } },
                    modifier = Modifier.fillMaxWidth(), filled = true, arrow = true, enabled = code.length == 6 && !busy)
            }
            "friend" -> SettingSheet("친구 추가", onClose = { sheet = null }) {
                var mine by remember { mutableStateOf<String?>(null) }
                LaunchedEffect(Unit) {
                    try {
                        mine = Friends.myCode()
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        writeFailed(e)
                    }
                }
                Text(
                    "친구가 되면 서로의 개인 일정과 고정 일정을 볼 수 있어요. 가리고 싶은 일정은 그 일정에서 '친구에게 보이기'를 끄세요.",
                    fontSize = 14.sp, color = Ui.Sub, lineHeight = 20.sp,
                )
                FormLabel("내 친구 코드")
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(Ui.RControl)).background(Ui.Surface2).padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(mine ?: "······", fontSize = 22.sp, letterSpacing = 4.sp, fontWeight = FontWeight.Bold, color = Ui.Ink, modifier = Modifier.weight(1f))
                    PillButton("복사", enabled = mine != null, onClick = {
                        (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                            .setPrimaryClip(android.content.ClipData.newPlainText("모아 친구 코드", mine))
                        toast("친구 코드를 복사했어요")
                    })
                }
                FormLabel("친구에게 받은 코드")
                OutlinedTextField(
                    value = friendCode, onValueChange = { friendCode = it.trim().uppercase().take(6) }, singleLine = true,
                    placeholder = { Text("친구 코드 6자리", color = Ui.Sub) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    shape = RoundedCornerShape(Ui.RControl), colors = glassFieldColors(), modifier = Modifier.fillMaxWidth(),
                )
                PillButton("친구 신청", onClick = {
                    run("") {
                        val msg = Friends.ask(friendCode, friends, p.name)
                        sheet = null
                        friendCode = ""
                        toast(msg)
                    }
                }, modifier = Modifier.fillMaxWidth(), filled = true, arrow = true, enabled = friendCode.length == 6 && !busy)
            }
            "lms" -> SettingSheet("내 LMS 연결", onClose = { sheet = null }) { LmsCard(framed = false) }
            "ai" -> SettingSheet("AI 비서 연결", onClose = { sheet = null }) { AiLinksCard() }
            "update" -> SettingSheet("앱 업데이트", onClose = { sheet = null }) { UpdateCard() }
            "widgets" -> SettingSheet("위젯·잠금화면", onClose = { sheet = null }) { WidgetSettings() }
            "theme" -> SettingSheet("화면 모드", onClose = { sheet = null }) {
                Text("이 폰에서 모아를 밝게 볼지 어둡게 볼지 정해요.", fontSize = 14.sp, color = Ui.Sub)
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Ui.RControl)).border(1.dp, Ui.Line, RoundedCornerShape(Ui.RControl))) {
                    listOf(Ui.MODE_SYSTEM, Ui.MODE_LIGHT, Ui.MODE_DARK).forEachIndexed { i, m ->
                        if (i > 0) Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(1.dp).background(Ui.Line))
                        val on = Ui.mode == m
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { Ui.saveMode(this@MainActivity, m) }
                                .semantics { contentDescription = Ui.modeLabel(m) + if (on) " 선택됨" else "" }
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(Ui.modeLabel(m), fontSize = 15.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, color = Ui.Ink, modifier = Modifier.weight(1f))
                            Box(
                                Modifier.size(24.dp).clip(CircleShape).background(if (on) Ui.Accent else Ui.Card)
                                    .border(2.dp, if (on) Ui.Accent else Ui.Disabled, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) { if (on) LineIcon(listOf("M20 6 9 17l-5-5"), Ui.OnAccent, Modifier.size(14.dp)) }
                        }
                    }
                }
            }
            "info" -> SettingSheet("내 정보", onClose = { sheet = null }) {
                OutlinedTextField(
                    value = myName, onValueChange = { myName = it.take(20) }, singleLine = true,
                    label = { Text("이름 (팀원들에게 보여요)") },
                    shape = RoundedCornerShape(Ui.RControl), colors = glassFieldColors(), modifier = Modifier.fillMaxWidth(),
                )
                Text(p.email, fontSize = 14.sp, color = Ui.Sub, modifier = Modifier.padding(start = 4.dp))
                PillButton("이름 저장", onClick = { sheet = null; run("이름을 바꿨어요") { Session.rename(myName); Friends.rename(friends, myName) } },
                    modifier = Modifier.fillMaxWidth(), filled = true, arrow = true, enabled = myName.isNotBlank() && myName.trim() != p.name && !busy)
            }
            "link" -> SettingSheet("로그인 연결", onClose = { sheet = null }) {
                LinkRow("구글", p.googleLinked, busy, icon = {
                    GoogleG(Modifier.size(15.dp))
                }, bg = Ui.Card) { run("구글을 연결했어요") { Session.linkGoogle(this@MainActivity) } }
                if (KakaoLogin.available || p.kakaoLinked) {
                    LinkRow("카카오", p.kakaoLinked, busy, icon = {
                        LineIcon(listOf("M7.9 20A9 9 0 1 0 4 16.1L2 22Z"), Color(0xFF191919), Modifier.size(14.dp))
                    }, bg = Color(0xFFFEE500)) { run("카카오를 연결했어요") { KakaoLogin.link(this@MainActivity) } }
                }
                if (NaverLogin.available || p.naverLinked) {
                    LinkRow("네이버", p.naverLinked, busy, icon = { NaverSymbol(Modifier.size(11.dp)) }, bg = NAVER_GREEN) {
                        run("네이버를 연결했어요") { NaverLogin.link(this@MainActivity) }
                    }
                }
                Text("연결하면 어느 쪽으로 로그인해도 같은 계정으로 들어와요.", fontSize = 14.sp, color = Ui.Sub)
            }
        }

        if (deleting) {
            AlertDialog(
                onDismissRequest = { deleting = false },
                title = { Text("모아에서 탈퇴할까요?") },
                text = {
                    Text(
                        "내가 올린 일정(개인 일정·팀 공지), 그룹별 이름·직책, 내 정보와 로그인 계정이 지워지고 되돌릴 수 없어요.\n" +
                            "이미 보낸 채팅 메시지는 대화 흐름을 위해 남아요. 이 폰의 LMS 연결도 함께 지워요.",
                        lineHeight = 22.sp,
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        deleting = false
                        busy = true
                        error = null
                        scope.launch {
                            try {
                                Session.deleteAccount(teams.map { it.id })
                                toast("탈퇴했어요. 그동안 모아를 써 주셔서 고마워요.")
                                onSignOut()
                            } catch (e: Exception) {
                                error = Session.message(e)
                                toast(Session.message(e))
                            } finally {
                                busy = false
                            }
                        }
                    }) { Text("탈퇴하기", color = Ui.Danger) }
                },
                dismissButton = { TextButton(onClick = { deleting = false }) { Text("취소") } },
            )
        }

        dropping?.let { f ->
            AlertDialog(
                onDismissRequest = { dropping = null },
                title = { Text("친구를 끊을까요?") },
                text = { Text("${f.name}님과 서로의 일정을 더 이상 볼 수 없어요. 상대에게 알림은 가지 않아요.") },
                confirmButton = {
                    TextButton(onClick = { dropping = null; run("친구를 끊었어요") { Friends.drop(f.uid, friends) } }) { Text("끊기", color = Ui.Danger) }
                },
                dismissButton = { TextButton(onClick = { dropping = null }) { Text("취소") } },
            )
        }

        val g = leaving
        if (g != null) {
            AlertDialog(
                onDismissRequest = { leaving = null },
                title = { Text("'${g.name}'에서 나갈까요?") },
                text = { Text("내 화면에서 이 그룹의 일정과 채팅이 사라져요. 초대 코드로 다시 들어올 수 있어요.") },
                confirmButton = {
                    TextButton(onClick = {
                        leaving = null
                        run("그룹에서 나왔어요") {
                            Session.leaveTeam(g, teams.filter { it.id != g.id })
                            if (teams.size <= 1) sessionTick++
                        }
                    }) { Text("나가기", color = Ui.Danger) }
                },
                dismissButton = { TextButton(onClick = { leaving = null }) { Text("취소") } },
            )
        }

        val mg = editingMember
        if (mg != null) MemberDialog(mg, myMember(mg.id), onDismiss = { editingMember = null }) { name, title ->
            editingMember = null
            // 서버에 저장된 뒤에만 화면을 바꾼다 (실패했는데 바뀐 것처럼 보이지 않게)
            run("'${mg.name}'에서 쓸 이름을 저장했어요") {
                Members.save(mg.id, p.uid, name, title)
                membersByTeam[mg.id] = membersByTeam[mg.id].orEmpty() + (p.uid to Member(p.uid, name.trim(), title.trim()))
            }
        }
    }

    /** 이 그룹에서 쓸 이름과 직책(파트)을 정하는 창. 직책은 예시를 눌러 넣거나 직접 쓴다. */
    @Composable
    private fun MemberDialog(team: Team, current: Member, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
        var name by remember { mutableStateOf(current.name) }
        var title by remember { mutableStateOf(current.title) }
        AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = Ui.Card,
            title = { Text("'${team.name}'에서 나", fontSize = 20.sp, lineHeight = 1.25.em, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("이 그룹 채팅에서만 이렇게 보여요. 다른 그룹에는 영향이 없어요.", fontSize = 14.sp, color = Ui.Sub, lineHeight = 20.sp)
                    OutlinedTextField(
                        value = name, onValueChange = { name = it.take(Members.MAX_NAME) }, singleLine = true,
                        label = { Text("이름") },
                        shape = RoundedCornerShape(Ui.RControl), colors = glassFieldColors(), modifier = Modifier.fillMaxWidth(),
                    )
                    TitleInput(title, { title = it }, label = "직책·파트 (선택)")
                    // 미리보기: 채팅에 이렇게 보인다
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("미리보기  ", fontSize = 12.sp, color = Ui.Sub)
                        Text(memberText(name.trim(), title.trim(), Ui.Sub.copy(alpha = 0.7f)), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { onSave(name, title) }, enabled = name.isNotBlank()) { Text("저장", color = Ui.Accent, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("취소", color = Ui.Sub) } },
        )
    }

    /**
     * 내 LMS 연결: 각자 자기 LMS 토큰을 넣으면 마감 있는 과제를 6시간마다 가져온다.
     * 토큰과 과제는 이 폰에만 저장되고 서버에 올라가지 않아 팀원에게 보이지 않는다.
     */
    @Composable
    private fun LmsCard(framed: Boolean = true) {
        val scope = rememberCoroutineScope()
        var connected by remember { mutableStateOf(LmsSettings.connected(this@MainActivity)) }
        var host by remember { mutableStateOf(LmsSettings.host(this@MainActivity)) }
        var token by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var msg by remember { mutableStateOf<String?>(null) }
        var last by remember { mutableLongStateOf(LmsSettings.lastSync(this@MainActivity)) }

        fun sync(saveFirst: Boolean) {
            busy = true
            msg = null
            scope.launch {
                try {
                    if (saveFirst) LmsSettings.save(this@MainActivity, host, token)
                    val n = LmsSync.run(this@MainActivity)
                    if (saveFirst) LmsSync.schedule(this@MainActivity)
                    connected = true
                    token = ""
                    last = LmsSettings.lastSync(this@MainActivity)
                    lmsTasks = LmsStore.all(this@MainActivity)
                    msg = "과제·강의 영상 ${n}개를 가져왔어요"
                } catch (e: Exception) {
                    // 처음 연결에 실패하면 잘못된 토큰을 남겨 두지 않는다
                    if (saveFirst) LmsSettings.disconnect(this@MainActivity)
                    msg = (e as? LmsException)?.message ?: "가져오지 못했어요: ${e.message ?: e.javaClass.simpleName}"
                } finally {
                    busy = false
                }
            }
        }

        val body: @Composable () -> Unit = {
            Column(Modifier.padding(if (framed) 16.dp else 0.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (framed) Text("내 LMS 연결", fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Badge(if (connected) "연결됨" else "나만 보여요", if (connected) Ui.Accent else Ui.Sub)
                }
                Text(
                    "LMS 과제와 강의 영상 마감을 내 일정으로 자동으로 가져와요. 토큰과 가져온 항목은 이 폰에만 저장되고 팀원에게는 보이지 않아요.",
                    fontSize = 12.sp, color = Ui.Sub, lineHeight = 18.sp,
                )
                if (!connected) {
                    OutlinedTextField(
                        value = token, onValueChange = { token = it.trim() }, singleLine = true,
                        label = { Text("LMS 액세스 토큰") },
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        shape = RoundedCornerShape(Ui.RControl), colors = glassFieldColors(), modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        "LMS(mylms.korea.ac.kr) → 계정 → 설정 → '새 액세스 토큰'에서 만들 수 있어요.",
                        fontSize = 12.sp, color = Ui.Sub, lineHeight = 16.sp,
                    )
                    OutlinedTextField(
                        value = host, onValueChange = { host = it.trim() }, singleLine = true,
                        label = { Text("LMS 주소") },
                        shape = RoundedCornerShape(Ui.RControl), colors = glassFieldColors(), modifier = Modifier.fillMaxWidth(),
                    )
                    PillButton(
                        if (busy) "연결 중…" else "연결하고 가져오기", onClick = { sync(saveFirst = true) },
                        modifier = Modifier.fillMaxWidth(), filled = true, arrow = true, enabled = token.isNotBlank() && !busy,
                    )
                } else {
                    Text(
                        if (last > 0) "마지막으로 가져온 시각: ${Fmt.date(last)} · 6시간마다 자동" else "6시간마다 자동으로 가져와요",
                        fontSize = 12.sp, color = Ui.Sub,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillButton(if (busy) "가져오는 중…" else "지금 가져오기", onClick = { sync(saveFirst = false) },
                            modifier = Modifier.weight(1f), filled = true, enabled = !busy)
                        PillButton("연결 해제", onClick = {
                            LmsSettings.disconnect(this@MainActivity)
                            lmsTasks = emptyList()
                            connected = false
                            msg = "연결을 해제하고 이 폰의 LMS 항목을 지웠어요"
                        }, modifier = Modifier.weight(1f), enabled = !busy)
                    }
                }
                msg?.let { Text(it, fontSize = 14.sp, color = if (it.contains("가져왔") || it.contains("해제")) Ui.Accent else Ui.Danger) }
            }
        }
        if (framed) GlassCard(Modifier.fillMaxWidth()) { body() } else body()
    }

    /**
     * 위젯·잠금화면 (모아 Pro): 잠금화면 할 일 카드 켜고 끄기, 알림창 빠른 메모 타일·홈 위젯 추가.
     * 안드로이드는 폰 잠금화면에 위젯을 둘 수 없어서, 잠금화면은 맨 위에 고정되는 알림 카드로 보여 준다.
     */
    @Composable
    private fun WidgetSettings() {
        if (!Plan.pro) {
            Text("잠금화면 할 일 카드, 빠른 메모, 홈 위젯은 모아 Pro에서 쓸 수 있어요.\n처음 3달 무료 · 그다음 월 2,200원", fontSize = 14.sp, color = Ui.Sub2)
            PillButton("요금제 보기", onClick = ::openPlans, modifier = Modifier.fillMaxWidth(), filled = true, arrow = true)
            return
        }
        var cardOn by remember { mutableStateOf(Surfaces.cardOn(this@MainActivity)) }
        @Composable
        fun Item(title: String, sub: String, right: @Composable () -> Unit) {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Ui.Ink)
                    Text(sub, fontSize = 12.sp, color = Ui.Sub)
                }
                Spacer(Modifier.width(12.dp))
                right()
            }
        }
        Item("잠금화면 할 일 카드", "잠금화면·알림창 맨 위에 오늘 할 일을 띄우고 바로 체크해요.") {
            androidx.compose.material3.Switch(checked = cardOn, onCheckedChange = {
                cardOn = it
                Surfaces.setCardOn(this@MainActivity, it)
            })
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Ui.Line))
        Item("알림창 빠른 메모 타일", "알림창을 내려 어디서든 할 일을 적어요.") {
            PillButton("추가하기", onClick = {
                if (Build.VERSION.SDK_INT >= 33) {
                    getSystemService(android.app.StatusBarManager::class.java).requestAddTileService(
                        android.content.ComponentName(this@MainActivity, MemoTileService::class.java), getString(R.string.tile_memo),
                        android.graphics.drawable.Icon.createWithResource(this@MainActivity, R.drawable.ic_memo), mainExecutor,
                    ) { r -> if (r == android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) toast("이미 알림창에 있어요") }
                } else toast("알림창을 내려 연필(편집) 버튼 → \u2018모아 메모\u2019를 끌어다 놓아 주세요")
            })
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Ui.Line))
        Item("홈 화면 위젯", "오늘 할 일 · 월 달력 위젯을 홈 화면에 놓아요.") {}
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            fun pin(cls: Class<*>) {
                val mgr = android.appwidget.AppWidgetManager.getInstance(this@MainActivity)
                if (mgr.isRequestPinAppWidgetSupported) mgr.requestPinAppWidget(android.content.ComponentName(this@MainActivity, cls), null, null)
                else toast("홈 화면을 길게 눌러 위젯 → 모아를 골라 주세요")
            }
            PillButton("오늘 할 일 위젯", onClick = { pin(ReminderWidget::class.java) }, modifier = Modifier.weight(1f))
            PillButton("월 달력 위젯", onClick = { pin(MonthWidget::class.java) }, modifier = Modifier.weight(1f))
        }
    }

    /** 앱 업데이트 창 내용: 지금 버전 · 새 버전 · 업데이트/지금 확인 · 자동 확인 켜기. */
    @Composable
    private fun UpdateCard() {
        val scope = rememberCoroutineScope()
        var err by remember { mutableStateOf<String?>(null) }
        var autoOn by remember { mutableStateOf(Updater.autoOn(this@MainActivity)) }
        val r = Updater.latest
        val cur = BuildConfig.VERSION_NAME
        val last = Updater.lastChecked(this@MainActivity)
        val when_ = if (last > 0) java.time.Instant.ofEpochMilli(last).atZone(java.time.ZoneId.systemDefault())
            .format(java.time.format.DateTimeFormatter.ofPattern("M월 d일 HH:mm")) + "에 확인했어요." else ""
        val status = when {
            Updater.checking -> "새 버전을 확인하는 중이에요…"
            r == null -> "지금 버전은 $cur 이에요. 아직 새 버전을 확인하지 않았어요."
            Updater.hasUpdate -> "새 버전 ${r.version}이 나왔어요. 지금 버전은 $cur 이에요."
            Updater.newer(r.version, cur) -> "새 버전 ${r.version}이 있지만, 이 앱에 맞는 설치 파일이 아직 올라오지 않았어요."
            else -> "최신 버전($cur)이에요. $when_"
        }
        Text(status, fontSize = 14.sp, color = Ui.Ink)
        if (Updater.hasUpdate && r != null && r.notes.isNotBlank()) {
            Text(r.notes.replace(Regex("[#*`]"), "").trim(), fontSize = 13.sp, color = Ui.Sub, maxLines = 10, overflow = TextOverflow.Ellipsis)
        }
        val p = Updater.progress
        if (p >= 0f) Text("받는 중 ${(p * 100).toInt()}%", fontSize = 13.sp, color = Ui.AccentDeep, fontWeight = FontWeight.Medium)
        if (Updater.hasUpdate) {
            PillButton("업데이트", filled = true, arrow = true, enabled = p < 0f, modifier = Modifier.fillMaxWidth(), onClick = {
                err = null
                if (!Updater.canInstall(this@MainActivity)) {
                    toast("처음 한 번만 \u2018이 출처 허용\u2019을 켜고 돌아와 다시 눌러 주세요")
                    runCatching { Updater.openInstallPermission(this@MainActivity) }
                } else scope.launch {
                    try { Updater.install(this@MainActivity) } catch (e: Exception) { err = e.message ?: "업데이트하지 못했어요." }
                }
            })
        } else {
            PillButton("지금 확인", enabled = !Updater.checking, modifier = Modifier.fillMaxWidth(), onClick = {
                err = null
                scope.launch {
                    try { Updater.check(this@MainActivity) } catch (e: Exception) { err = e.message ?: "확인하지 못했어요." }
                }
            })
        }
        ErrorText(err)
        Box(Modifier.fillMaxWidth().height(1.dp).background(Ui.Line))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("새 버전 자동 확인", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Ui.Ink)
                Text("몇 시간마다 새 버전이 있는지 보고, 나오면 휴대폰 알림으로 알려 드려요.", fontSize = 12.sp, color = Ui.Sub)
            }
            Spacer(Modifier.width(12.dp))
            androidx.compose.material3.Switch(checked = autoOn, onCheckedChange = {
                autoOn = it
                Updater.setAutoOn(this@MainActivity, it)
            })
        }
        Text("앱을 지우지 않고 그 위에 설치해서 로그인, LMS 연결, 설정이 그대로 남아요.", fontSize = 12.sp, color = Ui.Sub)
    }

    /** 설정 목록 한 줄: 이름 · 현재 값 · 꺾쇠. 높이 56 (터치하기 편하게). */
    @Composable
    private fun SettingRow(label: String, value: String, accent: Boolean = false, onClick: () -> Unit) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Ui.Ink, modifier = Modifier.weight(1f))
            Text(value, fontSize = 14.sp, color = if (accent) Ui.AccentDeep else Ui.Sub, fontWeight = if (accent) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 12.dp).widthIn(max = 220.dp))
            Spacer(Modifier.width(4.dp))
            ChevronRightIcon(Ui.Sub, Modifier.size(16.dp))
        }
    }

    @Composable
    private fun SettingDivider() = Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(1.dp).background(Ui.Line))

    /** 설정 항목을 누르면 뜨는 창: 제목 + 닫기 + 내용. */
    @Composable
    private fun SettingSheet(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
        androidx.compose.ui.window.Dialog(onDismissRequest = onClose, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
            Column(
                Modifier.padding(horizontal = 24.dp).fillMaxWidth().clip(RoundedCornerShape(Ui.RCard)).background(Ui.Card)
                    .verticalScroll(rememberScrollState()).imePadding().padding(start = 24.dp, end = 12.dp, top = 12.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, fontSize = 20.sp, lineHeight = 1.25.em, fontWeight = FontWeight.Bold, color = Ui.Ink, modifier = Modifier.weight(1f))
                    Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClose).semantics { contentDescription = "닫기" }, contentAlignment = Alignment.Center) {
                        LineIcon(listOf("M18 6 6 18", "m6 6 12 12"), Ui.Sub2, Modifier.size(22.dp))
                    }
                }
                Column(Modifier.padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
            }
        }
    }

    @Composable
    private fun ErrorText(text: String?) {
        if (text != null) Text(text, color = Ui.Danger, fontSize = 14.sp, lineHeight = 20.sp)
    }

    /** onClose가 있으면(덮어 띄운 화면) 닫기 버튼만 보여 준다. */
    @Composable
    private fun Header(
        title: String,
        today: LocalDate,
        onArchive: () -> Unit,
        onTeam: () -> Unit,
        onClose: (() -> Unit)?,
        onRefresh: (() -> Unit)? = null,
        onDrawer: (() -> Unit)? = null,
    ) {
        if (onClose != null) {
            // 덮어 띄운 화면: 왼쪽 위 뒤로 가기 + 제목 (안드로이드·iOS 공통 위치)
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClose).semantics { contentDescription = "뒤로" },
                    contentAlignment = Alignment.Center,
                ) { LineIcon(listOf("m15 18-6-6 6-6"), Ui.Ink, Modifier.size(24.dp)) }
                Text(title, fontSize = 20.sp, lineHeight = 1.25.em, fontWeight = FontWeight.Bold, color = Ui.Ink)
            }
            return
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(Fmt.dayLabel(today), fontSize = 14.sp, color = Ui.Sub)
                Text(title, fontSize = 24.sp, lineHeight = 1.25.em, fontWeight = FontWeight.Bold, color = Ui.Ink)
            }
            run {
                if (onRefresh != null) {
                    // 새로 불러오는 동안 아이콘이 돈다
                    val spin by animateFloatAsState(
                        if (refreshing) 360f * 3 else 0f,
                        animationSpec = if (refreshing) tween(1500) else snap(), label = "spin",
                    )
                    IconPill("새로고침", onRefresh) {
                        LineIcon(
                            listOf("M21 12a9 9 0 1 1-9-9c2.52 0 4.93 1 6.74 2.74L21 8", "M21 3v5h-5"),
                            Ui.Sub2, Modifier.size(22.dp).graphicsLayer { rotationZ = spin },
                        )
                    }
                }
                // 지금 보고 있는 그룹 (누르면 그룹 탭으로)
                Row(
                    Modifier.clip(CircleShape).clickable(onClick = onTeam).padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(groupLabel(), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ui.Sub2, maxLines = 1)
                    ChevronRightIcon(Ui.Sub, Modifier.size(16.dp))
                }
                if (onDrawer != null) IconPill("채팅방 서랍", onDrawer) { DrawerIcon(Ui.Sub2, Modifier.size(22.dp)) }
                else IconPill("보관함", onArchive, count = tasks.count { !it.isActive }) { ArchiveIcon(Ui.Sub2, Modifier.size(22.dp)) }
            }
        }
    }

    /** 아이콘만 있는 버튼 (터치 44dp). count가 있으면 오른쪽 위에 파란 숫자 배지. */
    @Composable
    private fun IconPill(label: String, onClick: () -> Unit, count: Int = 0, icon: @Composable () -> Unit) {
        Box {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onClick)
                    .semantics { contentDescription = label },
                contentAlignment = Alignment.Center,
            ) { icon() }
            if (count > 0) {
                Box(
                    Modifier.align(Alignment.TopEnd).offset(x = 0.dp, y = 2.dp).size(20.dp).clip(CircleShape).background(Ui.Accent),
                    contentAlignment = Alignment.Center,
                ) {
                    // 글꼴 위아래 여백을 빼고 숫자 자체를 원의 정가운데에 둔다
                    Text(
                        if (count > 9) "9+" else "$count",
                        color = Ui.OnAccent, fontWeight = FontWeight.Bold,
                        style = TextStyle(
                            fontSize = 12.sp, lineHeight = 12.sp,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
                        ),
                    )
                }
            }
        }
    }

    /** 하단 탭 바 (v5): 화면 너비 그대로, 흰 바탕 + 위쪽 얇은 선, 홈·달력·채팅·그룹. */
    @Composable
    private fun BottomBar(tab: Int, onSelect: (Int) -> Unit) {
        Column(Modifier.fillMaxWidth().background(Ui.Nav)) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(Ui.Line))
            Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 4.dp)) {
                NavItem("홈", tab == TAB_LIST, { CatIcon("home", it, Modifier.size(24.dp)) }, Modifier.weight(1f)) { onSelect(TAB_LIST) }
                NavItem("달력", tab == TAB_CALENDAR, { CalendarIcon(it, Modifier.size(24.dp)) }, Modifier.weight(1f)) { onSelect(TAB_CALENDAR) }
                if (Acts.available) {
                    NavItem("대외활동", tab == TAB_ACTS, { CatIcon("activity", it, Modifier.size(24.dp)) }, Modifier.weight(1f)) { onSelect(TAB_ACTS) }
                }
                NavItem("채팅", tab == TAB_CHAT, { ChatIcon(it) }, Modifier.weight(1f)) { onSelect(TAB_CHAT) }
                // 받은 친구 신청이 있으면 빨간 점
                val asks = friends.count { !it.ok && !it.byMe }
                NavItem("그룹", tab == TAB_GROUPS, {
                    Box {
                        ListIcon(it, Modifier.size(24.dp))
                        if (asks > 0) Box(
                            Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-2).dp).size(8.dp).clip(CircleShape).background(Ui.Danger)
                                .semantics { contentDescription = "친구 신청 ${asks}개" },
                        )
                    }
                }, Modifier.weight(1f)) { onSelect(TAB_GROUPS) }
            }
        }
    }

    @Composable
    private fun NavItem(label: String, selected: Boolean, icon: @Composable (Color) -> Unit, modifier: Modifier, onClick: () -> Unit) {
        // 고르지 않은 탭 아이콘도 대비 3:1 이상 (#6B7684 = 4.8:1)
        val color = if (selected) Ui.Accent else Ui.Sub
        Column(
            modifier
                .clip(RoundedCornerShape(Ui.RControl))
                .clickable(onClick = onClick)
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            icon(color)
            Spacer(Modifier.height(4.dp))
            Text(
                label, fontSize = 12.sp, maxLines = 1, softWrap = false,
                color = if (selected) Ui.Accent else Ui.Sub,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            )
        }
    }

    // ───────────── 대외활동 탭 (분야별 맞춤 공고) ─────────────

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun ActivitiesScreen() {
        val p = profile ?: return
        val scope = rememberCoroutineScope()
        var items by remember { mutableStateOf<List<Act>>(emptyList()) }
        var loading by remember { mutableStateOf(true) }
        var error by remember { mutableStateOf<String?>(null) }
        var adding by remember { mutableStateOf<String?>(null) }
        // 광고: 피드 속 공고형 광고와 "일정에 추가" 보상형(약 15초) 광고를 미리 받아 둔다 (요금제면 아무것도 안 함)
        LaunchedEffect(Ads.adFree) {
            Ads.loadNatives(this@MainActivity)
            Ads.preloadRewarded(this@MainActivity)
        }
        /** 광고를 보고 추가할지 묻는 중인 공고. */
        var asking by remember { mutableStateOf<Act?>(null) }
        /** 광고가 막힌 폰: 15초 모아 Pro 소개를 보고 나서 추가할 공고. */
        var promoFor by remember { mutableStateOf<Act?>(null) }

        fun addNow(a: Act) {
            val t = team ?: return
            val d = a.deadline ?: return
            val task = Task(
                id = UUID.randomUUID().toString(), title = a.title.take(80),
                dueAt = d.atTime(23, 59).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(),
                category = Category.ACTIVITY, createdBy = p.uid, teamId = t.id, shared = false,
                memo = listOfNotNull(
                    a.org.ifBlank { null }?.let { "기관: $it" }, a.apply.ifBlank { null }?.let { "지원: $it" },
                    a.period.ifBlank { null }?.let { "활동 기간: $it" }, a.link,
                ).joinToString("\n"),
            )
            TeamTasks.save(t.id, task, ::writeFailed)
            WebPush.schedule(task)
            toast("내 일정에 추가했어요 · ${d.monthValue}/${d.dayOfMonth} 마감")
        }

        /** 광고 보고 추가: 보상형 광고를 끝까지 보면 추가. 막힌 폰은 15초 소개, 광고가 없으면 그냥 추가. */
        fun watchThenAdd(a: Act) {
            when {
                Ads.blocked -> promoFor = a
                Ads.rewardedReady -> Ads.showRewarded(this@MainActivity) { earned ->
                    if (earned) addNow(a) else toast("광고를 끝까지 보면 일정에 추가돼요.")
                }
                else -> { addNow(a); Ads.preloadRewarded(this@MainActivity) } // 보여 줄 광고가 없을 때는 바로 추가
            }
        }
        LaunchedEffect(actsReload) {
            loading = true
            error = null
            try { items = Acts.load(this@MainActivity) } catch (e: Exception) {
                // 이미 받아 둔 목록이 있으면 지우지 않고 그대로 보여 준다
                if (items.isNotEmpty()) toast("새 공고를 불러오지 못했어요. 받아 둔 목록을 보여 드려요.")
                else error = "공고를 불러오지 못했어요. 잠시 뒤 다시 시도해 주세요."
            }
            loading = false
        }
        val mine = Acts.fieldsOf(p.interests)
        // 처음엔 새로 올라온 공고부터 (마감순으로만 두면 새 공고가 뒤로 묻혀 업데이트가 안 되는 것처럼 보였다)
        var filter by remember { mutableStateOf(ActFilter.load(this@MainActivity).orLegacy(p.interests)) }
        var filterOpen by rememberSaveable { mutableStateOf(false) }
        fun setFilter(f: ActFilter) {
            val push = f.interns != filter.interns
            filter = f; f.save(this@MainActivity)
            if (push) WebPush.interests(f.forPush(p.interests))
        }
        val list = remember(items, mine, filter) {
            filter.sorted(items.filter { filter.inFields(it, mine) && filter.matches(it) })
        }
        val updated = items.mapNotNull { it.addedAt }.maxOrNull()
        val today = LocalDate.now()

        fun toggle(f: String) {
            val next = if (f in mine) mine - f else mine + f
            profile = p.copy(interests = next)
            filter.save(this@MainActivity) // 예전 '인턴' 분야가 지워져도 보던 대로
            Notifier.saveInterests(this@MainActivity, next)
            WebPush.interests(filter.forPush(next))
            scope.launch { try { Session.setInterests(next) } catch (e: Exception) { writeFailed(e) } }
        }

        LazyColumn(
            Modifier.fillMaxSize(),
            state = rememberTabListState(),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("관심 분야", fontSize = 20.sp, lineHeight = 1.25.em, fontWeight = FontWeight.Bold, color = Ui.Ink, modifier = Modifier.weight(1f))
                    Text(
                        when {
                            mine.isNotEmpty() -> "${mine.size}개 분야 공고 ${list.size}개"
                            filter.active -> "조건에 맞는 공고 ${list.size}개"
                            else -> "고르면 그 분야만 · 새 공고 알림"
                        },
                        fontSize = 14.sp, color = Ui.Sub,
                    )
                }
                Spacer(Modifier.height(12.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Acts.FIELDS.forEach { f -> PillButton(f, onClick = { toggle(f) }, filled = f in mine) }
                }
                Spacer(Modifier.height(12.dp))
                Segmented(Acts.INTERN_MODES, selected = filter.interns ?: 0, modifier = Modifier.fillMaxWidth()) { setFilter(filter.copy(interns = it)) }
                if (updated != null) {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "${Fmt.shortDay(updated)} 업데이트 · 새 공고 ${list.count { it.addedAt == updated }}개",
                        fontSize = 14.sp, color = Ui.Sub, modifier = Modifier.padding(bottom = 8.dp),
                    )
                    ActFilterBox(filter, filterOpen, onOpen = { filterOpen = !filterOpen }, onChange = ::setFilter)
                    Spacer(Modifier.height(8.dp))
                    Segmented(Acts.SORTS, selected = filter.sort, modifier = Modifier.fillMaxWidth()) { setFilter(filter.copy(sort = it)) }
                }
                Spacer(Modifier.height(4.dp))
            }
            when {
                loading && items.isEmpty() -> item { EmptyNote("공고를 불러오는 중…") }
                error != null -> item { EmptyNote(error!!) }
                list.isEmpty() -> item {
                    EmptyNote(if (filter.active) "고른 조건에 맞는 공고가 없어요.\n조건을 줄여 보세요." else if (mine.isEmpty()) "아직 공고가 없어요." else "고른 분야에 지금 열린 공고가 없어요.\n다른 분야도 골라 보세요.")
                }
                else -> list.forEachIndexed { i, a ->
                  item(key = a.id) {
                    val added = tasks.any { it.deletedAt == null && it.memo.contains(a.link) }
                    ActCard(a, today, added, adding == a.id) {
                        if (team == null || a.deadline == null) return@ActCard
                        // 요금제(Plus·Pro)는 바로 추가, 무료는 광고(약 15초)를 보고 추가
                        if (Ads.adFree) addNow(a) else asking = a
                    }
                  }
                  // 피드 속 공고형 광고: 4번째 카드 뒤, 그다음 8개마다
                  val slot = i - Ads.FEED_FIRST
                  if (slot >= 0 && slot % Ads.FEED_EVERY == 0) {
                      val ad = Ads.nativeFor(slot / Ads.FEED_EVERY)
                      if (ad != null) item(key = "ad-$i") {
                          GlassCard(Modifier.fillMaxWidth(), radius = Ui.RCard) { Ads.NativeCard(ad) }
                      } else if (Ads.showHouse) item(key = "house-$i") { HouseCard() }
                  }
                }
            }
            // 맨 아래까지 내렸을 때 작은 배너
            if (list.isNotEmpty()) item(key = "ad-banner") { BottomBanner() }
        }
        asking?.let { a ->
            AlertDialog(
                onDismissRequest = { asking = null },
                title = { Text("일정에 추가할까요?", fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(a.title, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("광고(약 15초)를 끝까지 보면 내 일정에 추가되고, 마감 알림을 보내 드려요.", color = Ui.Sub2, lineHeight = 22.sp)
                        Text("요금제를 쓰면 광고 없이 바로 추가돼요.", color = Ui.Sub, fontSize = 14.sp,
                            modifier = Modifier.clickable { asking = null; openPlans() })
                    }
                },
                confirmButton = { TextButton(onClick = { asking = null; watchThenAdd(a) }) { Text("광고 보고 추가") } },
                dismissButton = { TextButton(onClick = { asking = null }) { Text("취소") } },
            )
        }
        promoFor?.let { a -> PromoDialog(seconds = 15, added = true) { promoFor = null; addNow(a) } }
    }

    /** 대외활동 상세 조건: 기관 유형·인턴 종류·지방 기관 제외. 접어 두고 필요할 때만 편다. */
    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun ActFilterBox(f: ActFilter, open: Boolean, onOpen: () -> Unit, onChange: (ActFilter) -> Unit) {
        @Composable
        fun chips(title: String, all: List<String>, on: Set<String>, pick: (Set<String>) -> Unit) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ui.Sub2, modifier = Modifier.padding(top = 12.dp, bottom = 8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                all.forEach { v -> PillButton(v, onClick = { pick(if (v in on) on - v else on + v) }, filled = v in on) }
            }
        }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(Ui.RControl)).background(Ui.Surface2).clickable(onClick = onOpen)
                .heightIn(min = 48.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(if (f.count > 0) "상세 조건 ${f.count}개" else "상세 조건", fontSize = 15.sp, fontWeight = FontWeight.Medium,
                color = if (f.count > 0) Ui.AccentDeep else Ui.Ink, modifier = Modifier.weight(1f))
            Text(if (open) "접기" else "펼치기", fontSize = 14.sp, color = Ui.Sub)
        }
        if (open) {
            chips("기관 유형", Acts.KINDS, f.kinds) { onChange(f.copy(kinds = it)) }
            if (!f.hideIntern) chips("인턴 종류", Acts.INTERN, f.intern) { onChange(f.copy(intern = it)) }
            val local = "지방 기관 제외"
            chips("지역", listOf(local), if (f.noLocal) setOf(local) else emptySet()) { onChange(f.copy(noLocal = it.isNotEmpty())) }
            Text("기관 유형은 AI가 이름을 보고 나눈 거라 틀릴 수 있어요.", fontSize = 13.sp, color = Ui.Sub, modifier = Modifier.padding(top = 12.dp))
            if (f.count > 0) TextButton(onClick = { onChange(ActFilter(sort = f.sort, interns = f.interns)) }) { Text("조건 지우기") }
            Spacer(Modifier.height(4.dp))
        }
    }

    // ───────────── 요금제 안내 (광고가 막힌 폰에서 광고 자리 대신) ─────────────

    /** 요금제 화면을 띄울지. */
    private var plansOpen by mutableStateOf(false)

    /** 요금제 화면으로. */
    private fun openPlans() { plansOpen = true }

    /** 요금제 화면: 무료·Plus·Pro 비교. 결제를 붙이기 전까지는 보기만 (가입 버튼은 "곧 열려요"). */
    @Composable
    private fun PlansDialog(onClose: () -> Unit) {
        var yearly by remember { mutableStateOf(false) }
        androidx.compose.ui.window.Dialog(
            onDismissRequest = onClose,
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Column(
                Modifier.fillMaxSize().background(Ui.Surface2).verticalScroll(rememberScrollState())
                    .statusBarsPadding().navigationBarsPadding().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("요금제", fontSize = 24.sp, lineHeight = 1.25.em, fontWeight = FontWeight.Bold, color = Ui.Ink, modifier = Modifier.weight(1f))
                    TextButton(onClick = onClose) { Text("닫기") }
                }
                Text(
                    "지금은 결제를 준비 중이라 위젯과 대외활동 알림을 모두 무료로 쓸 수 있어요.",
                    fontSize = 14.sp, lineHeight = 20.sp, color = Ui.Sub2,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton("월 결제", onClick = { yearly = false }, filled = !yearly)
                    PillButton("1년 결제 · 25% 할인", onClick = { yearly = true }, filled = yearly)
                }
                PlanCard(
                    name = "무료", price = "0원", now = !Plan.adFree,
                    items = listOf("일정·그룹·채팅·LMS", "대외활동 공고와 일정 추가", "광고가 나와요"),
                )
                PlanCard(
                    name = "Plus", price = if (yearly) "연 9,900원" else "월 1,100원", now = Plan.tier == Plan.PLUS,
                    items = listOf("무료의 모든 기능", "광고 없이 쓰기", "대외활동을 광고 없이 바로 일정에 추가"),
                )
                PlanCard(
                    name = "Pro", price = if (yearly) "연 19,800원" else "월 2,200원", now = Plan.tier == Plan.PRO,
                    badge = "처음 3달 무료",
                    items = listOf("Plus의 모든 기능", "홈 화면 위젯", "관심 분야 새 공고 알림", "대외활동 마감 3일 전 알림"),
                )
                Text("구독은 언제든 해지할 수 있어요. 결제가 열리면 알려 드릴게요.", fontSize = 12.sp, color = Ui.Sub)
            }
        }
    }

    @Composable
    private fun PlanCard(name: String, price: String, now: Boolean, items: List<String>, badge: String? = null) {
        GlassCard(Modifier.fillMaxWidth(), radius = Ui.RCard) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(name, fontSize = 20.sp, lineHeight = 1.25.em, fontWeight = FontWeight.Bold, color = Ui.Ink)
                    badge?.let { OutlineTag(it) }
                    Spacer(Modifier.weight(1f))
                    Text(price, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ui.AccentDeep)
                }
                Spacer(Modifier.height(8.dp))
                items.forEach { Text("✓  $it", fontSize = 14.sp, lineHeight = 22.sp, color = Ui.Sub2) }
                Spacer(Modifier.height(12.dp))
                when {
                    now -> Text("지금 쓰는 요금제", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ui.AccentDeep)
                    name != "무료" -> PillButton("곧 열려요", onClick = { toast("결제는 준비 중이에요. 열리면 알려 드릴게요.") },
                        modifier = Modifier.fillMaxWidth(), enabled = true)
                }
            }
        }
    }

    /** 피드 속 광고 자리 대신: 요금제 안내 카드. */
    @Composable
    private fun HouseCard() {
        GlassCard(Modifier.fillMaxWidth(), radius = Ui.RCard) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlineTag("모아 안내")
                }
                Text("광고 없이 쓰기", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Ui.Ink,
                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                Text(
                    "Plus 월 1,100원이면 광고가 모두 사라져요.\nPro는 위젯과 새 공고 알림, 마감 3일 전 알림까지 · 처음 3달 무료",
                    fontSize = 14.sp, lineHeight = 20.sp, color = Ui.Sub2,
                )
                PillButton("요금제 보기", onClick = ::openPlans, filled = true,
                    modifier = Modifier.padding(top = 12.dp).heightIn(min = 40.dp))
            }
        }
    }

    /** 내 정보 맨 아래 배너 자리 대신: 한 줄 안내. */
    /** 목록 맨 아래 작은 배너 (홈·달력·대외활동). 요금제면 안 보이고, 광고가 막힌 폰은 모아 안내. */
    @Composable
    private fun BottomBanner() {
        Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
            Ads.Banner()
            if (Ads.showHouse) HouseBanner()
        }
    }

    @Composable
    private fun HouseBanner() {
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp).glassInset(14.dp).clickable(onClick = ::openPlans)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("모아 Pro · 위젯과 새 공고 알림, 처음 3달 무료", fontSize = 14.sp, color = Ui.Sub2, modifier = Modifier.weight(1f))
            Text("보기", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ui.Accent)
        }
    }

    /**
     * 광고가 막힌 폰에서 "일정에 추가"할 때 광고 대신: 모아 Pro 소개. seconds초 뒤 닫을 수 있고, 닫으면 추가된다.
     */
    @Composable
    private fun PromoDialog(seconds: Int, added: Boolean, onClose: () -> Unit) {
        var left by remember { mutableIntStateOf(seconds) }
        LaunchedEffect(Unit) { while (left > 0) { kotlinx.coroutines.delay(1000); left-- } }
        AlertDialog(
            onDismissRequest = { if (left == 0) onClose() },
            title = { Text("모아 Pro", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (added) "이 창을 닫으면 일정에 추가돼요. Pro로 더 편하게 챙겨 보세요." else "Pro로 더 편하게 챙겨 보세요.",
                        color = Ui.Sub2, lineHeight = 22.sp,
                    )
                    listOf(
                        "광고 없이 쓰기",
                        "홈 화면 위젯으로 마감 한눈에",
                        "관심 분야 새 공고 알림",
                        "대외활동 마감 3일 전 알림",
                    ).forEach { Text("✓  $it", fontWeight = FontWeight.Medium) }
                    Text("월 2,200원 · 처음 3달 무료", color = Ui.AccentDeep, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 4.dp))
                }
            },
            // 요금제를 봐도 남은 시간은 그대로 (닫기는 시간이 다 된 뒤에만)
            confirmButton = { TextButton(onClick = { if (left == 0) onClose(); openPlans() }) { Text("요금제 보기") } },
            dismissButton = {
                TextButton(onClick = onClose, enabled = left == 0) { Text(if (left > 0) "${left}초 뒤 닫기" else "닫기") }
            },
        )
    }

    @Composable
    private fun EmptyNote(text: String) {
        Text(text, fontSize = 14.sp, lineHeight = 22.sp, color = Ui.Sub, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp))
    }

    @Composable
    private fun ActCard(a: Act, today: LocalDate, added: Boolean, busy: Boolean, onAdd: () -> Unit) {
        val dday = Acts.dday(a, today)
        val days = a.deadline?.let { java.time.temporal.ChronoUnit.DAYS.between(today, it) }
        val ddColor = when {
            days == null -> Ui.Sub2
            days <= 3 -> Ui.Danger
            days <= 7 -> Ui.AccentDeep
            else -> Ui.Sub2
        }
        val isNew = a.addedAt != null && !a.addedAt.isBefore(today.minusDays(3))
        GlassCard(Modifier.fillMaxWidth(), radius = Ui.RCard) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Badge(dday, ddColor)
                    if (isNew) OutlineTag("새 공고")
                    Spacer(Modifier.weight(1f))
                    Text(a.fields.joinToString(" · "), fontSize = 12.sp, color = Ui.Sub, maxLines = 1)
                }
                Text(a.title, fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, color = Ui.Ink,
                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                Text(listOf(a.org, a.kind.takeIf { it != Acts.UNKNOWN }.orEmpty(), a.period).filter { it.isNotBlank() && it != "-" }.joinToString(" · "), fontSize = 14.sp, color = Ui.Sub2)
                if (a.views > 0 || a.scraps > 0) Text("조회 %,d · 스크랩 %,d".format(a.views, a.scraps), fontSize = 14.sp, lineHeight = 20.sp, color = Ui.Sub, modifier = Modifier.padding(top = 2.dp))
                val meta = listOfNotNull(a.target.ifBlank { null }?.let { "대상 $it" }, a.apply.ifBlank { null }?.let { "지원 $it" }).joinToString(" · ")
                if (meta.isNotBlank()) Text(meta, fontSize = 14.sp, lineHeight = 20.sp, color = Ui.Sub, modifier = Modifier.padding(top = 2.dp))
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton("공고 보기", onClick = {
                        if (FileShare.isWeb(a.link)) runCatching { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(a.link))) }
                    }, modifier = Modifier.heightIn(min = 40.dp))
                    when {
                        added -> Text("✓ 일정에 있음", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ui.AccentDeep)
                        a.deadline != null -> PillButton("일정에 추가", onClick = onAdd, filled = true, enabled = !busy, modifier = Modifier.heightIn(min = 40.dp))
                    }
                }
            }
        }
    }

    // ───────────── 리마인더(목록) 탭 ─────────────

    @Composable
    private fun ReminderList(now: Long, picked: LocalDate?, onPick: (LocalDate?) -> Unit) {
        val today = Fmt.day(now)
        val last = today.plusDays(6)
        // 날짜가 바뀌어 고른 날이 일주일 밖으로 나가면 전체로 돌아간다
        val day = picked?.takeIf { it in today..last }
        // 마감이 지났는데 아직 안 끝낸 일정은 오늘 칸에 모은다
        val byDay = active.filter { it.hasDue }.groupBy { Fmt.day(it.dueAt).coerceAtLeast(today) }.filterKeys { it <= last }
        val noDue = active.filter { !it.hasDue }
        // 고정 일정은 할 일 개수에는 넣지 않고, 그날 박스에 시간 순서대로 함께 보여 준다
        val week = (0L..6L).map { today.plusDays(it) }
        val fixed = week.associateWith { Routine.on(routines, it) }
        // 같은 날 일정은 한 박스로 묶는다
        val groups = (if (day != null) listOf(day) else week)
            .filter { byDay[it] != null || fixed[it].orEmpty().isNotEmpty() }.map { it to byDay[it].orEmpty() }
        val shown = groups.flatMap { it.second }
        // 오늘·내일 박스 다음에 "이번 주" 제목을 끼운다 (일주일 전체를 볼 때만)
        val near = groups.filter { it.first <= today.plusDays(1) }
        val later = groups.filter { it.first > today.plusDays(1) }
        LazyColumn(
            Modifier.fillMaxSize(),
            state = rememberTabListState(),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 0.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Greeting(day, shown.size, today) }
            item { WeekStrip(today, day, byDay, fixed.filterValues { it.isNotEmpty() }.keys, onPick) }
            if (groups.isEmpty()) {
                item {
                    EmptyHint(
                        if (day == null) "일주일 안에 남은 일정이 없어요.\n이후 일정은 달력에서 볼 수 있어요."
                        else "이 날은 남은 일정이 없어요."
                    )
                }
            }
            items(near, key = { it.first.toEpochDay() }) { (d, list) -> DayGroup(d, today, dayRows(d, list, fixed[d].orEmpty(), today, now, home = true)) }
            if (day == null && later.isNotEmpty()) item(key = "week-head") {
                Row(Modifier.padding(start = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("이번 주", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ui.Sub2)
                    Spacer(Modifier.width(8.dp))
                    Text("${later.sumOf { it.second.size + fixed[it.first].orEmpty().size }}", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ui.Ink)
                }
            }
            items(later, key = { it.first.toEpochDay() }) { (d, list) -> DayGroup(d, today, dayRows(d, list, fixed[d].orEmpty(), today, now, home = true)) }
            // 마감 없는 개인 일정은 날짜 칸에 못 들어가니 맨 아래에 따로 모은다
            if (day == null && noDue.isNotEmpty()) {
                item(key = "nodue-head") {
                    Row(Modifier.padding(start = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("마감 없는 일정", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ui.Sub2)
                        Spacer(Modifier.width(8.dp))
                        Text("${noDue.size}", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ui.Ink)
                    }
                }
                item(key = "nodue") {
                    val shape = RoundedCornerShape(Ui.RCard)
                    Column(
                        Modifier.fillMaxWidth().clip(shape).background(Ui.DayBox).border(1.dp, Ui.Line, shape)
                            .padding(start = 8.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                    ) {
                        noDue.forEachIndexed { i, t ->
                            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Ui.Line))
                            key(t.id) { GroupRow(t, today, now) }
                        }
                    }
                }
            }
            // 맨 아래까지 내렸을 때만 보이는 작은 배너 (그룹 탭과 같음, 요금제면 안 보임)
            item(key = "ad-banner") { BottomBanner() }
        }
    }

    /**
     * 하루치 일정. boxed면 v1·v2처럼 날짜마다 박스로 나누고(홈), 아니면 박스 없이 줄만(달력).
     * 왼쪽에 큰 날짜와 요일, 오른쪽에 그날 일정들(rows).
     */
    @Composable
    private fun DayGroup(d: LocalDate, today: LocalDate, rows: List<DayRow>, boxed: Boolean = true) {
        val isToday = d == today
        val shape = RoundedCornerShape(Ui.RCard)
        Row(
            Modifier
                .fillMaxWidth()
                .then(
                    if (boxed) Modifier.clip(shape)
                        .background(if (isToday) Ui.TodayBox else Ui.DayBox)
                        .border(1.dp, if (isToday) Ui.TodayLine else Ui.Line, shape)
                        .padding(start = 16.dp, end = 12.dp, top = 6.dp, bottom = 6.dp)
                    else Modifier.padding(horizontal = 4.dp),
                ),
        ) {
            Column(Modifier.width(56.dp).padding(top = 12.dp)) {
                Row {
                    Text(
                        "${d.dayOfMonth}",
                        fontSize = 24.sp, fontWeight = FontWeight.Bold, lineHeight = 26.sp,
                        color = if (isToday) Ui.Accent else Ui.Ink,
                    )
                    Text(
                        Fmt.weekday(d),
                        fontSize = 14.sp, color = Ui.Sub,
                        modifier = Modifier.padding(start = 2.dp),
                    )
                }
                val label = when (d) {
                    today -> "오늘"
                    today.plusDays(1) -> "내일"
                    else -> ""
                }
                if (label.isNotEmpty()) Text(label, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (isToday) Ui.Accent else Ui.Sub2)
            }
            Column(Modifier.weight(1f)) {
                rows.forEachIndexed { i, row ->
                    // 한 박스 안 일정끼리는 얇은 선으로 나눈다
                    if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(if (isToday && boxed) Ui.TodayLine else Ui.Line))
                    key(row.key) { row.content() }
                }
            }
        }
    }

    /** 하루 박스 안의 한 줄. at 순서로 늘어놓는다. */
    private class DayRow(val key: String, val at: Long, val content: @Composable () -> Unit)

    private fun millis(t: java.time.LocalDateTime) = t.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()

    /** 그날 줄들: 지난 마감 → 시간 순 (고정 일정은 시작 시간, 할 일은 마감 시간). */
    private fun dayRows(d: LocalDate, list: List<Task>, fixed: List<Routine>, today: LocalDate, now: Long, home: Boolean): List<DayRow> = (
        list.map { t -> DayRow(t.id, if (Fmt.day(t.dueAt) < d) 0L else t.dueAt) { GroupRow(t, d, now, d == today) } } +
            fixed.map { r -> DayRow("r" + r.id, millis(r.startAt(d))) { RoutineRow(r, d, now, home) } }
        ).sortedBy { it.at }

    /** 고정 일정 한 줄. 마감이 아니라서 완료 체크가 없다. 홈에서는 시작·끝 시간을 두 줄로, 달력에서는 한 줄로 보여 준다. */
    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun RoutineRow(r: Routine, d: LocalDate, now: Long, home: Boolean, mine: Boolean = true) {
        val past = millis(r.endAt(d)) < now
        Row(
            Modifier.fillMaxWidth()
                .then(
                    if (mine) Modifier.combinedClickable(onLongClickLabel = "이 날만 쉬기·삭제", onLongClick = { routineMenu = r to d }) { openRoutine = r }
                    else Modifier,
                )
                .heightIn(min = 56.dp).padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 체크 원 자리에 세로 막대
            Box(Modifier.width(40.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.width(4.dp).height(32.dp).clip(RoundedCornerShape(2.dp)).background(if (past) Ui.Disabled else Ui.Accent))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    r.title, fontSize = 16.sp, fontWeight = FontWeight.Medium, lineHeight = 22.sp, color = if (past) Ui.Sub else Ui.Ink,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOf(r.repeatLabel(), r.place).filter { it.isNotBlank() }.joinToString(" · "),
                    fontSize = 14.sp, color = Ui.Sub, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            if (home) Column(horizontalAlignment = Alignment.End) {
                Text(Fmt.hm(r.start), fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, color = if (past) Ui.Sub else Ui.Ink)
                Text(Fmt.hm(r.end), fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, color = Ui.Sub)
            } else Text("${Fmt.hm(r.start)}~${Fmt.hm(r.end)}", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Ui.Sub2, maxLines = 1)
        }
    }

    /** 친구의 할 일 한 줄 (보기만). */
    @Composable
    private fun FriendRow(t: FriendTask) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(40.dp), contentAlignment = Alignment.Center) { Box(Modifier.size(8.dp).clip(CircleShape).background(Ui.Disabled)) }
            Column(Modifier.weight(1f)) {
                Text(t.title, fontSize = 16.sp, fontWeight = FontWeight.Medium, lineHeight = 22.sp, color = Ui.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (t.sub.isNotEmpty()) Text(t.sub, fontSize = 14.sp, color = Ui.Sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (t.dueAt != NO_DUE) Text(Fmt.time(t.dueAt), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Ui.Sub2, modifier = Modifier.padding(start = 8.dp))
        }
    }

    /** 하루치 박스 안의 일정 한 줄 (v5): 체크 원 · 제목과 보조 줄 · 오른쪽 시간. 꾹 누르면 삭제를 묻는다. */
    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun GroupRow(t: Task, d: LocalDate, now: Long, isToday: Boolean = false) {
        Row(
            Modifier
                .fillMaxWidth()
                .combinedClickable(onLongClickLabel = "삭제", onLongClick = { askDelete(t) }) { editingId = t.id }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleCheck(false, Ui.Accent) { complete(t) }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        t.title,
                        fontSize = 16.sp, fontWeight = FontWeight.Medium, lineHeight = 22.sp, color = Ui.Ink,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                    )
                    if (t.shared) OutlineTag("공지", Modifier.padding(start = 8.dp))
                    if (t.fromLms) Badge("LMS", Ui.Sub2, Modifier.padding(start = 8.dp))
                }
                Text(subtitle(t), fontSize = 14.sp, color = Ui.Sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!t.hasDue) return@Row
            Spacer(Modifier.width(8.dp))
            // 포인트 색은 절제: 빨강은 이미 지난 일정에만. 오늘 마감은 색 대신 굵은 검정으로 강조
            val overdue = t.dueAt < now
            val due = Fmt.day(t.dueAt)
            Text(
                // 마감이 지나 오늘 칸에 모인 일정은 짧게 "11/24 지남"
                if (due == d) Fmt.time(t.dueAt) else "${due.monthValue}/${due.dayOfMonth} 지남",
                fontSize = 14.sp,
                fontWeight = if (isToday || overdue) FontWeight.Bold else FontWeight.Medium,
                color = when {
                    overdue -> Ui.Danger
                    isToday -> Ui.Ink
                    else -> Ui.Sub2
                },
                maxLines = 1,
            )
        }
    }

    /** 오늘부터 7일. 처음에는 일주일 전체를 보여 주고, 날짜를 누르면 그날 일정만 보여 준다. */
    @Composable
    private fun WeekStrip(
        today: LocalDate,
        day: LocalDate?,
        byDay: Map<LocalDate, List<Task>>,
        fixedDays: Set<LocalDate>,
        onPick: (LocalDate?) -> Unit,
    ) {
        val days = (0L..6L).map { today.plusDays(it) }
        Column(Modifier.fillMaxWidth()) {
            Row {
                days.forEach { d ->
                    Text(
                        if (d == today) "오늘" else Fmt.weekday(d),
                        fontSize = 14.sp,
                        fontWeight = if (d == today) FontWeight.Bold else FontWeight.Medium,
                        color = when {
                            d == today -> Ui.Accent
                            d.dayOfWeek == DayOfWeek.SUNDAY -> Ui.Danger
                            else -> Ui.Sub
                        },
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f).padding(bottom = 8.dp),
                    )
                }
            }
            Row {
                days.forEach { d ->
                    // 아무 날도 고르지 않았으면 오늘을 파란 원으로 표시한다
                    DayCell(
                        d = d, inMonth = true, selected = d == (day ?: today), isToday = d == today,
                        dots = byDay[d].orEmpty().size, bar = d in fixedDays,
                    ) { onPick(if (d == day) null else d) }
                }
            }
            // 날짜를 골랐을 때만 "일주일 전체로" 돌아가는 버튼
            if (day != null) {
                Text(
                    "일주일 전체 보기",
                    fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ui.AccentDeep,
                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp)
                        .clip(CircleShape).clickable { onPick(null) }.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }

    /** 홈 머리 (v5): 이름을 부르는 인사 + 오늘·내일·이번 주 개수, 오른쪽에 마스코트 모아. */
    @Composable
    private fun Greeting(day: LocalDate?, pending: Int, today: LocalDate) {
        val dueToday = active.count { Fmt.day(it.dueAt) <= today }
        val dueTomorrow = active.count { Fmt.day(it.dueAt) == today.plusDays(1) }
        val dueWeek = active.count { Fmt.day(it.dueAt) in today.plusDays(2)..today.plusDays(6) }
        val name = profile?.name?.takeIf { it.isNotBlank() }
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    (if (name != null) "${name}님, " else "") +
                        (if (day == null) "이번 주에\n할 일이 ${pending}개 있어요" else "${Fmt.dayLabel(day)}에\n할 일이 ${pending}개 있어요"),
                    fontSize = 24.sp, fontWeight = FontWeight.Bold, lineHeight = 30.sp, color = Ui.Ink,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    buildAnnotatedString {
                        pushStyle(androidx.compose.ui.text.SpanStyle(color = Ui.AccentDeep, fontWeight = FontWeight.Bold))
                        append("오늘 $dueToday")
                        pop()
                        append(" · 내일 $dueTomorrow · 이번 주 $dueWeek")
                    },
                    fontSize = 15.sp, color = Ui.Sub2, fontWeight = FontWeight.Medium,
                )
            }
            // 마스코트 모아: 천천히 위아래로 둥실
            val bob by rememberInfiniteTransition(label = "moa")
                .animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bob")
            Image(
                painterResource(R.drawable.moa_mascot), contentDescription = "모아",
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(104.dp).graphicsLayer { translationY = -4.dp.toPx() * bob },
            )
        }
    }

    @Composable
    private fun EmptyHint(text: String) {
        Text(
            text,
            color = Ui.Sub, fontSize = 14.sp, textAlign = TextAlign.Center, lineHeight = 22.sp,
            modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp),
        )
    }

    /** 카테고리 · 과목 · 장소 한 줄 요약. */
    private fun subtitle(t: Task): String =
        // LMS 항목은 과목이 가장 중요하므로 맨 앞에 (예: 빅데이터개론(영강) · 강의 시청)
        if (t.fromLms) listOf(LmsClient.courseName(t.course), t.cat.label).filter { it.isNotBlank() }.joinToString(" · ")
        // 여러 그룹을 함께 볼 때는 어느 그룹 일정인지 앞에 붙인다
        else listOf(if (shownIds.size > 1) teamName(t.teamId) else "", t.cat.label, t.course, t.place)
            .filter { it.isNotBlank() }.joinToString(" · ")

    /** 남은 일정 한 줄. 누르면 상세·편집 화면이 열린다. */
    @Composable
    private fun TaskRow(t: Task, now: Long) {
        GlassCard(Modifier.fillMaxWidth(), radius = 20.dp, onClick = { editingId = t.id }) {
            Row(
                Modifier.padding(start = 8.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleCheck(false, Color(t.category.color)) { complete(t) }
                TaskTile(t)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        t.title,
                        fontSize = 15.sp, fontWeight = FontWeight.Bold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    Text(subtitle(t), fontSize = 12.sp, color = Ui.Sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        Fmt.date(t.dueAt) + if (t.fromLms) " · LMS" else "",
                        fontSize = 12.sp, color = Ui.Sub, maxLines = 1,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (t.shared) Badge("공지", Ui.Accent)
                        if (t.fromLms) Badge("LMS", Ui.Sub)
                        Badge(Fmt.remaining(t.dueAt, now), Color(Fmt.urgencyColor(t.dueAt, now)))
                    }
                    if (canEdit(t)) SmallAction("삭제", Ui.Sub) { moveToTrash(t) }
                }
            }
        }
    }

    private var refreshing by mutableStateOf(false)

    /**
     * 새로고침: 서버에서 일정을 다시 받아 오고 내 정보(이름·카테고리)도 다시 읽는다.
     * 평소에도 실시간으로 들어오지만, 연결이 잠깐 끊겼을 때 손으로 확인할 수 있게 둔다.
     */
    private fun refresh() {
        val uid = profile?.uid ?: return
        if (refreshing) return
        refreshing = true
        lifecycleScope.launch {
            try {
                reloadGroups()
                for (id in shownIds) onTeamTasks(id, TeamTasks.fetch(id, uid))
                toast("새로 불러왔어요")
            } catch (e: Exception) {
                writeFailed(e)
            } finally {
                refreshing = false
            }
        }
    }

    /** 내 카테고리 목록을 바꾼다: 화면에 바로 반영하고 서버에 저장한다. */
    private fun updateMyCats(list: List<Cat>) {
        val p = profile ?: return
        profile = p.copy(categories = list)
        lifecycleScope.launch {
            try {
                Session.saveCategories(list)
            } catch (e: Exception) {
                writeFailed(e)
            }
        }
    }

    /** 카테고리 만들기: 이름과 아이콘을 고른다. */
    @Composable
    private fun AddCategoryDialog(onDismiss: () -> Unit, onAdd: (label: String, icon: String) -> Unit) {
        var label by remember { mutableStateOf("") }
        var icon by remember { mutableStateOf("star") }
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("카테고리 만들기", fontWeight = FontWeight.Bold) },
            text = {
                // 대화상자는 다른 창이라 화면 배경 흐림을 쓰지 않는다
                CompositionLocalProvider(LocalHaze provides null) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = label, onValueChange = { label = it.take(10) },
                            placeholder = { Text("예: 알바, 동아리, 운동", color = Ui.Sub.copy(alpha = 0.7f)) },
                            singleLine = true, shape = RoundedCornerShape(Ui.RCard),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text("아이콘", fontSize = 12.sp, color = Ui.Sub, fontWeight = FontWeight.Medium)
                        // 아이콘 6개씩 한 줄
                        CAT_ICONS.keys.chunked(6).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { k ->
                                    val on = k == icon
                                    Box(
                                        Modifier
                                            .size(38.dp)
                                            .clip(RoundedCornerShape(Ui.RControl))
                                            .background(if (on) Ui.Accent else Ui.Accent.copy(alpha = 0.08f))
                                            .clickable { icon = k },
                                        contentAlignment = Alignment.Center,
                                    ) { CatIcon(k, if (on) Ui.OnAccent else Ui.Accent, Modifier.size(18.dp)) }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { onAdd(label.trim(), icon) }, enabled = label.isNotBlank()) { Text("만들기") }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
        )
    }

    /** 팀 공지 체크: 켜면 팀원 전체에게 공유, 끄면 나만 보는 개인 리마인더. */
    @Composable
    private fun SharedToggle(checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
        val shape = RoundedCornerShape(Ui.RCard)
        Row(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(if (checked) Ui.AccentSoft else Ui.Card)
                .border(1.dp, if (checked) Ui.Accent.copy(alpha = 0.35f) else Ui.Line, shape)
                .clickable(enabled = enabled) { onChange(!checked) }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(22.dp)
                    .clip(RoundedCornerShape(Ui.RBadge))
                    .background(if (checked) Ui.Accent else Ui.Card)
                    .border(2.dp, if (checked) Ui.Accent else Ui.Line, RoundedCornerShape(Ui.RBadge)),
                contentAlignment = Alignment.Center,
            ) { if (checked) LineIcon(listOf("M20 6 9 17l-5-5"), Ui.OnAccent, Modifier.size(14.dp)) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("팀 공지로 공유", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ui.Ink)
                Text(
                    if (checked) "팀원 전체에게 보이고 알림이 가요."
                    else "체크하지 않으면 나만 보는 개인 일정이에요.",
                    fontSize = 12.sp, color = Ui.Sub, lineHeight = 18.sp,
                )
            }
        }
    }

    @Composable
    private fun SmallAction(text: String, color: Color, onClick: () -> Unit) {
        Text(
            text,
            fontSize = 12.sp, color = color, fontWeight = FontWeight.Medium,
            // 글자 버튼도 손가락으로 누르기 쉽게 높이 40dp 이상
            modifier = Modifier
                .heightIn(min = 40.dp)
                .clip(CircleShape)
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        )
    }

    // ───────────── 보관함 (완료 · 휴지통) ─────────────

    @Composable
    private fun ArchiveScreen(now: Long) {
        var showTrash by remember { mutableStateOf(false) }
        val trash = tasks.filter { it.deletedAt != null }
        val done = tasks.filter { it.done && it.deletedAt == null }
        val shown = (if (showTrash) trash else done).sortedByDescending { it.archivedAt ?: 0 }
        LazyColumn(
            Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Segmented(listOf("완료 ${done.size}", "휴지통 ${trash.size}"), selected = if (showTrash) 1 else 0, modifier = Modifier.fillMaxWidth()) {
                    showTrash = it == 1
                }
            }
            item {
                Text(
                    "완료하거나 삭제한 일정은 7일 동안 보관한 뒤 기기에서 완전히 지워요.",
                    fontSize = 14.sp, color = Ui.Sub, modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            if (shown.isEmpty()) {
                item { EmptyHint(if (showTrash) "휴지통이 비어 있어요." else "최근 7일 동안 완료한 일정이 없어요.") }
            }
            items(shown, key = { it.id }) { t -> ArchiveRow(t, now) }
        }
    }

    @Composable
    private fun ArchiveRow(t: Task, now: Long) {
        var confirmPurge by remember { mutableStateOf(false) }
        val inTrash = t.deletedAt != null
        val at = t.archivedAt ?: now
        GlassCard(Modifier.fillMaxWidth(), radius = 20.dp, onClick = { editingId = t.id }) {
            Row(
                Modifier.padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 끝낸 일정은 파란 체크, 휴지통은 회색 원
                CircleCheck(t.done && !inTrash, Ui.Accent) { restoreTask(t) }
                Column(Modifier.weight(1f)) {
                    Text(
                        t.title,
                        fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Ui.Sub,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                        textDecoration = if (t.done) TextDecoration.LineThrough else null,
                    )
                    Text(subtitle(t), fontSize = 12.sp, color = Ui.Sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        (if (inTrash) "삭제 " else "완료 ") + Fmt.date(at),
                        fontSize = 12.sp, color = Ui.Sub, maxLines = 1,
                    )
                    Badge(Fmt.purgeIn(at, now), Ui.Sub, Modifier.padding(top = 4.dp))
                }
                Column(horizontalAlignment = Alignment.End) {
                    SmallAction(if (inTrash) "복원" else "되돌리기", Ui.Accent) { restoreTask(t) }
                    // 완전 삭제는 팀 전체에서 지워지므로 리더만 할 수 있다
                    if (canEdit(t)) SmallAction("완전 삭제", Ui.Danger) { confirmPurge = true }
                }
            }
        }
        if (confirmPurge) {
            AlertDialog(
                onDismissRequest = { confirmPurge = false },
                title = { Text("완전 삭제") },
                text = {
                    Text(
                        if (t.fromLms) "'${t.title}'을(를) 이 폰에서 완전히 지울까요?\nLMS에서 다시 가져오지도 않아요."
                        else if (t.shared) "'${t.title}'을(를) 팀 전체에서 완전히 지울까요?\n되돌릴 수 없어요."
                        else "'${t.title}'을(를) 완전히 지울까요?\n되돌릴 수 없어요."
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        confirmPurge = false
                        purgeTask(t)
                    }) { Text("완전 삭제", color = Ui.Danger) }
                },
                dismissButton = { TextButton(onClick = { confirmPurge = false }) { Text("취소") } },
            )
        }
    }

    // ───────────── 달력 탭 ─────────────

    @Composable
    private fun CalendarScreen(now: Long, selected: LocalDate, onSelect: (LocalDate) -> Unit) {
        val today = Fmt.day(now)
        var month by remember { mutableStateOf(YearMonth.from(selected)) }
        // 친구 달력: 그 친구가 올린 요약을 보기만 한다
        val who = calFriend
        val pals = friends.filter { it.ok }
        var view by remember(who?.uid) { mutableStateOf<FriendView?>(null) }
        var loaded by remember(who?.uid) { mutableStateOf(false) }
        DisposableEffect(who?.uid) {
            val reg = who?.let { f -> Friends.watch(f.uid, { view = it; loaded = true }, ::listenFailed) }
            onDispose { reg?.remove() }
        }
        val fixedAll = if (who == null) routines else view?.routines.orEmpty()
        val byDay = remember(tasks) { active.groupBy { Fmt.day(it.dueAt) } }
        val theirs = remember(view) { view?.tasks.orEmpty().groupBy { Fmt.day(it.dueAt) } }
        val dots: (LocalDate) -> Int = { d -> if (who == null) byDay[d].orEmpty().size else theirs[d].orEmpty().size }
        val dayFixed = Routine.on(fixedAll, selected)
        val dayCount = dots(selected)
        val rows = if (who == null) dayRows(selected, byDay[selected].orEmpty(), dayFixed, today, now, home = false)
        else (
            theirs[selected].orEmpty().mapIndexed { i, t -> DayRow("f$i", t.dueAt) { FriendRow(t) } } +
                dayFixed.mapIndexed { i, r -> DayRow("g$i", millis(r.startAt(selected))) { RoutineRow(r, selected, now, home = false, mine = false) } }
            ).sortedBy { it.at }

        LazyColumn(
            Modifier.fillMaxSize(),
            state = rememberTabListState(),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 친구가 있으면 맨 위에서 누구 일정을 볼지 고른다
            if (pals.isNotEmpty()) item(key = "who") {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton("내 일정", onClick = { calWho = null }, filled = who == null)
                    pals.forEach { f -> PillButton(f.name.ifBlank { "이름 없음" }, onClick = { calWho = f.uid }, filled = f.uid == who?.uid) }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${month.year}년 ${month.monthValue}월",
                        fontSize = 20.sp, lineHeight = 1.25.em, fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f).padding(start = 4.dp),
                    )
                    PillButton("오늘", onClick = {
                        month = YearMonth.from(today)
                        onSelect(today)
                    })
                    Spacer(Modifier.width(8.dp))
                    PillButton("‹", onClick = { month = month.minusMonths(1) })
                    Spacer(Modifier.width(8.dp))
                    PillButton("›", onClick = { month = month.plusMonths(1) })
                }
            }
            item {
                // 좌우로 밀면 다음 달·이전 달로 넘어간다 (화살표 버튼도 그대로 쓸 수 있다)
                val swipe = Modifier.pointerInput(Unit) {
                    val threshold = 56.dp.toPx()
                    var dragged = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { dragged = 0f },
                        onDragEnd = {
                            if (dragged < -threshold) month = month.plusMonths(1)
                            else if (dragged > threshold) month = month.minusMonths(1)
                        },
                    ) { _, dx -> dragged += dx }
                }
                Column(Modifier.fillMaxWidth().then(swipe)) {
                    Column {
                        Row {
                            // v5: 월요일부터 (일요일은 빨강)
                            listOf("월", "화", "수", "목", "금", "토", "일").forEach { d ->
                                Text(
                                    d,
                                    fontSize = 14.sp, fontWeight = FontWeight.Medium,
                                    color = if (d == "일") Ui.Danger else Ui.Sub,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.weight(1f).padding(bottom = 8.dp),
                                )
                            }
                        }
                        AnimatedContent(
                            targetState = month,
                            transitionSpec = {
                                val dir = if (targetState > initialState) 1 else -1
                                (slideInHorizontally { it * dir } + fadeIn()) togetherWith
                                    (slideOutHorizontally { -it * dir } + fadeOut())
                            },
                            label = "month",
                        ) { m ->
                            val first = m.atDay(1)
                            val offset = first.dayOfWeek.value - 1 // 월요일 시작
                            val weeks = (offset + m.lengthOfMonth() + 6) / 7
                            val gridStart = first.minusDays(offset.toLong())
                            Column {
                                for (w in 0 until weeks) {
                                    Row {
                                        for (i in 0 until 7) {
                                            val d = gridStart.plusDays((w * 7 + i).toLong())
                                            DayCell(
                                                d = d,
                                                inMonth = YearMonth.from(d) == m,
                                                selected = d == selected,
                                                isToday = d == today,
                                                dots = dots(d),
                                                // 고정 일정이 있으면 날짜 밑에 시작 시간을 적는다 (여러 개면 +개수)
                                                time = if (fixedAll.isEmpty()) null else Routine.on(fixedAll, d).let { l ->
                                                    if (l.isEmpty()) "" else Fmt.hm(l[0].start) + if (l.size > 1) "+${l.size - 1}" else ""
                                                },
                                            ) {
                                                month = YearMonth.from(d)
                                                onSelect(d)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item {
                Row(
                    Modifier.padding(start = 4.dp, end = 4.dp, top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        Fmt.dayLabel(selected),
                        fontSize = 17.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        (if (selected == today) "오늘 · " else "") + (if (dayFixed.isNotEmpty()) "고정 ${dayFixed.size}개 · " else "") +
                            "${if (who == null) "남은 일정" else "할 일"} ${dayCount}개",
                        fontSize = 14.sp, color = Ui.Sub,
                    )
                }
            }
            if (rows.isEmpty()) {
                item {
                    EmptyHint(
                        when {
                            who == null -> "이 날은 남은 일정이 없어요.\n'일정 추가'를 누르면 이 날짜로 등록할 수 있어요."
                            !loaded -> "불러오는 중…"
                            view == null -> "아직 ${who.name}님의 일정이 올라오지 않았어요.\n친구가 모아를 한 번 열면 보여요."
                            else -> "이 날은 보이는 일정이 없어요."
                        },
                    )
                }
            } else {
                // 달력에서는 하루만 보이니 박스 없이 줄만
                item(key = "day-list") {
                    Column {
                        Box(Modifier.fillMaxWidth().height(1.dp).background(Ui.Line))
                        DayGroup(selected, today, rows, boxed = false)
                    }
                }
            }
            val noDue = view?.tasks.orEmpty().filter { it.dueAt == NO_DUE }
            if (who != null && noDue.isNotEmpty()) item(key = "friend-nodue") {
                Column {
                    Text("마감 없는 일정", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ui.Sub2, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
                    noDue.forEach { FriendRow(it) }
                }
            }
            item(key = "ad-banner") { BottomBanner() }
        }
    }

    @Composable
    private fun RowScope.DayCell(
        d: LocalDate,
        inMonth: Boolean,
        selected: Boolean,
        isToday: Boolean,
        dots: Int,
        /** 홈 일주일 띠: 고정 일정이 있는 날의 짧은 막대. */
        bar: Boolean = false,
        /** 달력: 고정 일정 시작 시간. null이면 그 줄 자체를 두지 않는다. */
        time: String? = null,
        onClick: () -> Unit,
    ) {
        Column(
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(Ui.RControl))
                .clickable(onClick = onClick)
                .padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // v5: 고른 날은 꽉 찬 파란 원, 오늘은 옅은 파랑 원
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            selected -> Ui.Accent
                            isToday -> Ui.AccentSoft
                            else -> Color.Transparent
                        }
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "${d.dayOfMonth}",
                    fontSize = 16.sp,
                    fontWeight = if (selected || isToday) FontWeight.Bold else FontWeight.Medium,
                    color = when {
                        selected -> Ui.OnAccent
                        !inMonth -> Ui.Disabled
                        isToday -> Ui.Accent
                        d.dayOfWeek == DayOfWeek.SUNDAY -> Ui.Danger
                        else -> Ui.Ink
                    },
                )
            }
            if (time != null) Text(
                time, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = (-0.3).sp, fontWeight = FontWeight.Medium,
                color = if (inMonth) Ui.AccentDeep else Ui.Disabled, maxLines = 1, softWrap = false,
            )
            Row(
                Modifier.height(11.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 일정 수만큼 파란 점, 최대 3개
                if (bar) Box(Modifier.width(12.dp).height(5.dp).clip(CircleShape).background(Ui.Accent))
                repeat(minOf(dots, 3)) {
                    Box(Modifier.size(5.dp).clip(CircleShape).background(Ui.Accent))
                }
            }
        }
    }

    // ───────────── 일정 등록 · 상세 · 편집 ─────────────

    /** initial이 없으면 새 일정 등록, 있으면 그 일정의 상세 보기 겸 편집. */
    @Composable
    private fun TaskForm(initial: Task?, defaultDay: LocalDate?, seed: Ai.Item? = null, onDone: (LocalDate) -> Unit) {
        // 남이 올린 공지는 읽기 전용으로 보여 준다 (리더는 공지도 고칠 수 있다)
        // LMS 과제는 제목·마감이 LMS에서 오므로 읽기 전용 (완료·휴지통은 가능)
        val lms = initial?.fromLms == true
        val locked = initial != null && (lms || !canEdit(initial))
        var shared by remember { mutableStateOf(initial?.shared ?: false) }
        var friendHide by remember { mutableStateOf(initial?.friendHide ?: false) }
        // 어느 그룹에 넣을지. 새 일정은 "지금 그룹"(반영 중이면) 또는 반영 중인 첫 그룹
        var groupId by remember {
            mutableStateOf(initial?.teamId ?: team?.id?.takeIf { it in shownIds } ?: shownIds.firstOrNull() ?: team?.id.orEmpty())
        }
        var title by remember { mutableStateOf(initial?.title ?: seed?.title.orEmpty()) }
        var cat by remember { mutableStateOf(initial?.cat ?: seed?.let { Cat.of(it.category) } ?: Cat.of(Category.ASSIGNMENT)) }
        var addingCat by remember { mutableStateOf(false) }
        val myCats = profile?.categories.orEmpty()
        // 남이 만든 카테고리로 올린 공지를 볼 때도 그 칩이 보이게 목록에 끼워 넣는다
        val catChoices = (Cat.defaults + myCats).let { if (it.none { c -> c.key == cat.key }) it + cat else it }
        var place by remember { mutableStateOf(initial?.place ?: seed?.place.orEmpty()) }
        var todo by remember { mutableStateOf(initial?.todo.orEmpty()) }
        var submitTo by remember { mutableStateOf(initial?.submitTo.orEmpty()) }
        // 예전 버전은 직접 등록한 일정의 메모를 course에 넣었다
        var memo by remember {
            mutableStateOf(initial?.let { t -> t.memo.ifBlank { if (t.fromLms) "" else t.course } } ?: seed?.memo.orEmpty())
        }
        // 새 일정 기본값: 달력에서 왔으면 고른 날, 아니면 내일. 시간은 23:59
        var due by remember {
            mutableLongStateOf(initial?.dueAt?.takeIf { it != NO_DUE } ?: seed?.dueAt ?: Calendar.getInstance().apply {
                if (defaultDay != null) set(defaultDay.year, defaultDay.monthValue - 1, defaultDay.dayOfMonth)
                else add(Calendar.DAY_OF_MONTH, 1)
                set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis)
        }
        // 마감 없음: 나만 보는 일정에서만 고를 수 있다 (팀 공지는 마감이 있어야 알림이 간다)
        var noDue by remember { mutableStateOf(initial?.hasDue == false) }
        val dated = !noDue || shared
        var pickTime by remember { mutableStateOf(false) }
        val dueTime = java.time.Instant.ofEpochMilli(due).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
        val cal = Calendar.getInstance().apply { timeInMillis = due }
        // v5 입력칸: 옅은 회색 바탕, 테두리는 누를 때만 파랑
        val fieldColors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = Ui.Surface2,
            unfocusedContainerColor = Ui.Surface2,
            unfocusedBorderColor = Color.Transparent,
            focusedBorderColor = Ui.Accent,
            disabledContainerColor = Ui.Surface2,
            disabledBorderColor = Color.Transparent,
            disabledTextColor = Ui.Ink,
        )
        val fieldShape = RoundedCornerShape(Ui.RControl)

        @Composable
        fun Field(
            label: String, value: String, hint: String,
            lines: Int = 1, enabled: Boolean = true, onChange: (String) -> Unit,
        ) {
            FormLabel(label)
            OutlinedTextField(
                value = value, onValueChange = onChange,
                placeholder = { Text(hint, color = Ui.Sub.copy(alpha = 0.7f)) },
                enabled = enabled && !locked, singleLine = lines == 1, minLines = lines,
                shape = fieldShape, colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Column(
            Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 24.dp),
        ) {
            Column(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (initial != null && !initial.isActive) {
                        val at = initial.archivedAt ?: System.currentTimeMillis()
                        Badge(
                            (if (initial.deletedAt != null) "휴지통" else "완료") + " · " +
                                Fmt.purgeIn(at, System.currentTimeMillis()),
                            Ui.Sub,
                        )
                    }
                    // 그룹이 여럿이면 어느 그룹 일정인지 고른다 (등록한 뒤에는 옮길 수 없다)
                    if (teams.size > 1 && !lms) {
                        FormLabel("그룹")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            teams.forEach { g ->
                                PillButton(
                                    g.name, onClick = { groupId = g.id },
                                    filled = g.id == groupId, enabled = initial == null || g.id == groupId,
                                )
                            }
                        }
                    }
                    FormLabel("카테고리")
                    // 옆으로 밀지 않고 줄을 바꿔 전부 보여 준다 (끝의 "+ 추가"가 항상 보이게)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        catChoices.forEach { c ->
                            PillButton(
                                c.label, onClick = { cat = c },
                                filled = c.key == cat.key, enabled = !locked || c.key == cat.key,
                            )
                        }
                        if (!locked) PillButton("+ 추가", onClick = { addingCat = true })
                    }
                    // 내가 만든 카테고리를 고른 상태면 지울 수 있다 (이미 등록한 일정은 그대로 남는다)
                    if (!locked && cat.isCustom && myCats.any { it.key == cat.key }) {
                        Text(
                            "'${cat.label}' 카테고리 삭제",
                            fontSize = 12.sp, color = Ui.Sub, fontWeight = FontWeight.Medium,
                            modifier = Modifier.clip(CircleShape).clickable {
                                val removed = cat
                                updateMyCats(myCats.filter { it.key != removed.key })
                                cat = Cat.of(Category.ASSIGNMENT)
                            }.padding(horizontal = 4.dp, vertical = 4.dp),
                        )
                    }
                    if (addingCat) {
                        AddCategoryDialog(
                            onDismiss = { addingCat = false },
                            onAdd = { label, icon ->
                                val c = Cat(Cat.CUSTOM_PREFIX + UUID.randomUUID().toString().take(8), label, icon)
                                updateMyCats(myCats + c)
                                cat = c
                                addingCat = false
                            },
                        )
                    }
                    Field("제목", title, "예: 팀 미팅, 3주차 강의 시청", enabled = !locked) { title = it }
                    if (locked) {
                        Text(
                            if (lms) "내 LMS에서 가져온 과제예요. 이 폰에만 있고 팀원에게는 보이지 않아요. 제출하면 다음 동기화 때 자동으로 완료돼요."
                            else "팀 공지는 올린 사람과 리더만 수정할 수 있어요.",
                            fontSize = 12.sp, color = Ui.Sub, lineHeight = 18.sp,
                        )
                    }
                    // LMS 과제는 팀 공지로 바꿀 수 없다 (개인 과제가 공유되지 않게)
                    if (!lms) {
                        FormLabel("누구와 볼까요")
                        Segmented(
                            listOf("개인 일정", "${teamName(groupId).ifBlank { "팀" }}에 공지"),
                            selected = if (shared) 1 else 0, enabled = !locked, modifier = Modifier.fillMaxWidth(),
                        ) { shared = it == 1 }
                        if (shared) Text("팀원 전체에게 보이고 알림이 가요.", fontSize = 14.sp, color = Ui.Sub)
                        else FriendToggle(!friendHide, enabled = !locked) { friendHide = !it }
                    }
                    // 이미 올린 팀 공지: 누가 완료했는지 (리더가 같은 공지를 반복하지 않게)
                    if (initial != null && initial.shared) TeamCheck(initial)
                    // 언제까지: 한 주가 다 보이는 띠에서 바로 고르고, 다른 날은 아래 버튼으로
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FormLabel("언제까지")
                        Spacer(Modifier.weight(1f))
                        Text(if (dated) Fmt.dayLabel(Fmt.day(due)) else "마감 없음", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ui.AccentDeep)
                    }
                    Row {
                        val start = LocalDate.now()
                        (0L..6L).forEach { i ->
                            val d = start.plusDays(i)
                            val on = dated && Fmt.day(due) == d
                            Column(
                                Modifier.weight(1f).clip(RoundedCornerShape(Ui.RControl)).clickable(enabled = !locked) {
                                    noDue = false
                                    due = Calendar.getInstance().apply {
                                        timeInMillis = due
                                        set(d.year, d.monthValue - 1, d.dayOfMonth)
                                    }.timeInMillis
                                }.padding(vertical = 2.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    if (i == 0L) "오늘" else Fmt.weekday(d), fontSize = 14.sp,
                                    color = if (d.dayOfWeek == DayOfWeek.SUNDAY) Ui.Danger else Ui.Sub,
                                    fontWeight = if (i == 0L) FontWeight.Bold else FontWeight.Medium,
                                )
                                Box(
                                    Modifier.padding(top = 4.dp).size(40.dp).clip(CircleShape).background(if (on) Ui.Accent else Color.Transparent),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("${d.dayOfMonth}", fontSize = 16.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, color = if (on) Ui.OnAccent else Ui.Ink)
                                }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillButton("다른 날짜", modifier = Modifier.weight(1f), enabled = !locked, onClick = {
                            DatePickerDialog(
                                this@MainActivity,
                                { _, y, m, d ->
                                    noDue = false
                                    due = Calendar.getInstance().apply {
                                        timeInMillis = due
                                        set(y, m, d)
                                    }.timeInMillis
                                },
                                cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH),
                            ).show()
                        })
                        PillButton(if (dated) ampm(dueTime) else "시간", modifier = Modifier.weight(1f), enabled = !locked, onClick = {
                            pickTime = true
                        })
                        if (!shared && !lms) PillButton("마감 없음", modifier = Modifier.weight(1f), filled = noDue, enabled = !locked, onClick = { noDue = !noDue })
                    }
                    if (pickTime) TimeDialog(dueTime, onDismiss = { pickTime = false }) { t ->
                        pickTime = false
                        noDue = false
                        due = Calendar.getInstance().apply {
                            timeInMillis = due
                            set(Calendar.HOUR_OF_DAY, t.hour); set(Calendar.MINUTE, t.minute)
                        }.timeInMillis
                    }
                    if (!dated) Text("홈 맨 아래 '마감 없는 일정'에 모여요. 마감 알림은 가지 않아요.", fontSize = 14.sp, color = Ui.Sub)
                    Field("장소", place, "예: 과학도서관 스터디룸") { place = it }
                    Field("해야 할 일", todo, "준비물, 할 일 순서 등", lines = 2) { todo = it }
                    Field("제출 장소", submitTo, "예: LMS 과제함, 이메일, 교수님 연구실") { submitTo = it }
                    Field("메모", memo, "자유롭게 적어 두세요", lines = 2) { memo = it }
                }
            }
            Spacer(Modifier.height(16.dp))
            val canSave = title.isNotBlank()
            if (!locked) PillButton(
                if (initial == null) "추가하기" else "저장하기",
                onClick = {
                    val base = initial?.copy(course = if (initial.fromLms) initial.course else "")
                        ?: Task(id = UUID.randomUUID().toString(), title = "", dueAt = due, createdBy = profile?.uid.orEmpty(), teamId = groupId)
                    val saved = base.copy(
                        title = title.trim(), dueAt = if (dated) due else NO_DUE,
                        category = Category.of(cat.key) ?: Category.ETC,
                        customCat = cat.takeIf { it.isCustom },
                        place = place.trim(), todo = todo.trim(),
                        submitTo = submitTo.trim(), memo = memo.trim(), shared = shared, friendHide = friendHide,
                    )
                    if (saved.teamId.isNotBlank()) {
                        TeamTasks.save(saved.teamId, saved, ::writeFailed)
                        // 아이폰·웹 사용자 알림: 새 공지(또는 공지로 바꿈)는 바로, 마감 알림은 예약
                        if (shared && initial?.shared != true) WebPush.notice(saved.teamId, teamName(saved.teamId), saved)
                        WebPush.schedule(saved)
                    }
                    toast(
                        when {
                            saved.teamId !in shownIds -> "등록했어요 · 반영 안 하는 그룹이라 목록에는 안 보여요"
                            initial == null && shared -> "팀 공지로 등록했어요"
                            initial == null -> "내 일정으로 등록했어요"
                            else -> "저장했어요"
                        }
                    )
                    onDone(if (dated) Fmt.day(due) else defaultDay ?: LocalDate.now())
                },
                modifier = Modifier.fillMaxWidth(), filled = true, enabled = canSave, arrow = true,
            )
            if ((!locked || lms) && initial != null && initial.isActive) {
                Text(
                    "휴지통으로 이동",
                    color = Ui.Danger, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(top = 12.dp)
                        .clip(CircleShape)
                        .clickable {
                            moveToTrash(initial)
                            onDone(Fmt.day(due))
                        }
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                )
            }
        }
    }

    /**
     * 팀 공지의 '팀원 확인': 지금 그룹 멤버 중 몇 명이 완료했는지와 사람별 완료 여부.
     * 완료 기록은 doneBy.{uid}에 이미 있고, 나간 사람은 세지 않는다.
     */
    @Composable
    private fun TeamCheck(t: Task) {
        val people = membersByTeam[t.teamId].orEmpty().values
            .sortedWith(compareBy<Member>({ it.uid !in t.doneUids }, { it.name }))
        if (people.isEmpty()) return
        val done = people.count { it.uid in t.doneUids }
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FormLabel("팀원 확인")
                    Spacer(Modifier.weight(1f))
                    Text(
                        "${people.size}명 중 ${done}명 완료", fontSize = 14.sp, fontWeight = FontWeight.Bold,
                        color = if (done == people.size) Ui.Accent else Ui.AccentDeep,
                    )
                }
                // 진행 막대
                Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)).background(Ui.Line)) {
                    Box(Modifier.fillMaxWidth(done.toFloat() / people.size).height(6.dp).clip(RoundedCornerShape(50)).background(Ui.Accent))
                }
                people.forEach { m ->
                    val ok = m.uid in t.doneUids
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(32.dp).clip(CircleShape).background(if (ok) Ui.AccentSoft else Ui.Line),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(m.name.take(1).ifBlank { "?" }, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (ok) Ui.Accent else Ui.Sub)
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            memberText(m.name.ifBlank { "이름 없음" }, m.title, Ui.Sub.copy(alpha = 0.7f)),
                            fontSize = 14.sp, color = Ui.Ink, modifier = Modifier.weight(1f), maxLines = 1,
                        )
                        Text(if (ok) "완료" else "아직", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (ok) Ui.Accent else Ui.Sub)
                    }
                }
            }
        }
    }

    @Composable
    private fun FormLabel(text: String) {
        Text(text, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ui.Sub2)
    }

}
