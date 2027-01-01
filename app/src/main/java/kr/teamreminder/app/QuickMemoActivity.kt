package kr.teamreminder.app

import android.app.DatePickerDialog
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseAuth
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

/**
 * 빠른 메모 창 (모아 Pro): 잠금화면 카드·홈 위젯의 + 버튼, 알림창 "모아 메모" 타일에서 연다.
 * 한 줄 적고 날짜(오늘·내일·모레·고르기)와 시간(선택)을 정하면 내 개인 일정으로 들어간다.
 * 시간을 안 고르면 그날 밤 11:59 마감.
 */
class QuickMemoActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val clear = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.auto(clear, clear), navigationBarStyle = SystemBarStyle.auto(clear, clear))
        super.onCreate(savedInstanceState)
        Ui.loadMode(this)
        setContent {
            val systemDark = isSystemInDarkTheme()
            Ui.dark = when (Ui.mode) { Ui.MODE_LIGHT -> false; Ui.MODE_DARK -> true; else -> systemDark }
            MaterialTheme(colorScheme = Ui.scheme, typography = Ui.typography) { Sheet() }
        }
    }

    private fun openApp(tab: Int = TAB_LIST) {
        startActivity(Intent(this, MainActivity::class.java).putExtra(Notifier.EXTRA_TAB, tab).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
    }

    private fun save(title: String, day: LocalDate, time: LocalTime?) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val teamId = Surfaces.homeTeam(this) ?: return
        val due = day.atTime(time ?: LocalTime.of(23, 59)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val task = Task(
            id = UUID.randomUUID().toString(), title = title.trim().take(80), dueAt = due,
            category = Category.ETC, createdBy = uid, teamId = teamId, shared = false,
        )
        TeamTasks.save(teamId, task) { e -> Toast.makeText(applicationContext, Session.message(e), Toast.LENGTH_LONG).show() }
        WebPush.schedule(task)
        // 위젯·잠금화면 카드에 바로 보이게 폰 사본에도 넣는다 (서버에서 다시 받으면 같은 일정으로 합쳐짐)
        TaskStore.add(this, task)
        Surfaces.refresh(this)
        val label = if (day == LocalDate.now()) "오늘" else "${day.monthValue}/${day.dayOfMonth}"
        Toast.makeText(applicationContext, "모아에 적었어요 · $label ${time?.let { Fmt.hm(it) } ?: "마감"}", Toast.LENGTH_SHORT).show()
        finish()
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun Sheet() {
        val signedIn = FirebaseAuth.getInstance().currentUser != null && Surfaces.homeTeam(this) != null
        val pro = Plan.isPro(this)
        var text by remember { mutableStateOf("") }
        var day by remember { mutableStateOf(LocalDate.now()) }
        var time by remember { mutableStateOf<LocalTime?>(null) }
        var pickTime by remember { mutableStateOf(false) }
        val focus = remember { FocusRequester() }
        val today = LocalDate.now()

        Box(
            Modifier.fillMaxSize().background(Color(0x730B1220))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { finish() },
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(
                Modifier.fillMaxWidth().imePadding()
                    .clip(RoundedCornerShape(topStart = Ui.RCard, topEnd = Ui.RCard)).background(Ui.Card)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .navigationBarsPadding().padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).size(40.dp, 4.dp).clip(CircleShape).background(Ui.LineStrong))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.foundation.Image(painterResource(R.drawable.moa_mascot), null, Modifier.size(28.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("빠른 메모", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Ui.Ink, modifier = Modifier.weight(1f))
                    Text("Pro", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Ui.AccentDeep)
                }
                when {
                    !signedIn -> {
                        Text("모아에 로그인하고 그룹에 들어간 뒤 쓸 수 있어요.", fontSize = 15.sp, color = Ui.Sub2)
                        PillButton("모아 열기", onClick = { openApp() }, modifier = Modifier.fillMaxWidth(), filled = true, arrow = true)
                    }
                    !pro -> {
                        Text("빠른 메모·위젯·잠금화면 카드는 모아 Pro에서 쓸 수 있어요.\n처음 3달 무료 · 그다음 월 2,200원", fontSize = 15.sp, color = Ui.Sub2)
                        PillButton("Pro 알아보기", onClick = { openApp(TAB_GROUPS) }, modifier = Modifier.fillMaxWidth(), filled = true, arrow = true)
                    }
                    else -> {
                        OutlinedTextField(
                            value = text, onValueChange = { text = it.take(80) }, singleLine = true,
                            placeholder = { Text("할 일 한 줄", color = Ui.Sub) },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { if (text.isNotBlank()) save(text, day, time) }),
                            shape = RoundedCornerShape(Ui.RControl), colors = glassFieldColors(),
                            modifier = Modifier.fillMaxWidth().focusRequester(focus),
                        )
                        LaunchedEffect(Unit) { focus.requestFocus() }

                        Text("날짜", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ui.Sub2)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            PillButton("오늘", onClick = { day = today }, filled = day == today)
                            PillButton("내일", onClick = { day = today.plusDays(1) }, filled = day == today.plusDays(1))
                            PillButton("모레", onClick = { day = today.plusDays(2) }, filled = day == today.plusDays(2))
                            val picked = day > today.plusDays(2)
                            PillButton(if (picked) "${day.monthValue}월 ${day.dayOfMonth}일 (${Fmt.weekday(day)})" else "날짜 고르기", onClick = {
                                DatePickerDialog(this@QuickMemoActivity, { _, y, m, d -> day = LocalDate.of(y, m + 1, d) }, day.year, day.monthValue - 1, day.dayOfMonth)
                                    .apply { datePicker.minDate = System.currentTimeMillis() - 1000 }.show()
                            }, filled = picked)
                        }

                        Text("시간 (선택)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ui.Sub2)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            PillButton("시간 없음", onClick = { time = null }, filled = time == null)
                            PillButton("09:00", onClick = { time = LocalTime.of(9, 0) }, filled = time == LocalTime.of(9, 0))
                            PillButton("18:00", onClick = { time = LocalTime.of(18, 0) }, filled = time == LocalTime.of(18, 0))
                            val custom = time != null && time != LocalTime.of(9, 0) && time != LocalTime.of(18, 0)
                            PillButton(if (custom) Fmt.hm(time!!) else "직접 고르기", onClick = {
                                pickTime = true
                            }, filled = custom)
                        }
                        if (pickTime) TimeDialog(time ?: LocalTime.of(14, 0), onDismiss = { pickTime = false }) { time = it; pickTime = false }
                        Text("시간을 안 고르면 그날 밤 11:59 마감이에요. 나만 보는 일정으로 들어가요.", fontSize = 12.sp, color = Ui.Sub)
                        PillButton("저장", onClick = { save(text, day, time) }, modifier = Modifier.fillMaxWidth(), filled = true, arrow = true, enabled = text.isNotBlank())
                    }
                }
            }
        }
    }
}
