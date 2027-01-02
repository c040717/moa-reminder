package kr.teamreminder.app

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

@Composable
private fun Label(text: String) = Text(text, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ui.Sub2)

@Composable
private fun Hint(text: String) = Text(text, fontSize = 14.sp, color = Ui.Sub, lineHeight = 20.sp)

/** 친구에게 보이기 (기본 켬). 끄면 나만 본다. */
@Composable
fun FriendToggle(show: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val shape = RoundedCornerShape(Ui.RCard)
    Row(
        Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.5f).clip(shape)
            .background(if (show) Ui.AccentSoft else Ui.Card).border(1.dp, if (show) Ui.AccentLine else Ui.Line, shape)
            .clickable(enabled = enabled, role = Role.Checkbox) { onChange(!show) }
            .semantics { selected = show }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val box = RoundedCornerShape(Ui.RBadge)
        Box(
            Modifier.size(22.dp).clip(box).background(if (show) Ui.Accent else Ui.Card).border(2.dp, if (show) Ui.Accent else Ui.LineStrong, box),
            contentAlignment = Alignment.Center,
        ) { if (show) LineIcon(listOf("M20 6 9 17l-5-5"), Ui.OnAccent, Modifier.size(14.dp)) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("친구에게 보이기", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ui.Ink)
            Text(
                if (show) "추가한 친구가 제목·시간·장소를 볼 수 있어요. 메모는 안 보여요." else "나만 볼 수 있어요.",
                fontSize = 13.sp, color = Ui.Sub, lineHeight = 18.sp,
            )
        }
    }
}

/** 고정 일정 등록·고치기. onDelete가 있으면 이미 등록한 일정이다. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RoutineForm(initial: Routine, onSave: (Routine) -> Unit, onDelete: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    var r by remember { mutableStateOf(initial) }
    var picking by remember { mutableStateOf<String?>(null) }
    val colors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = Ui.Surface2, unfocusedContainerColor = Ui.Surface2,
        unfocusedBorderColor = Color.Transparent, focusedBorderColor = Ui.Accent,
    )

    @Composable
    fun Field(label: String, value: String, hint: String, max: Int, lines: Int = 1, onChange: (String) -> Unit) {
        Label(label)
        OutlinedTextField(
            value = value, onValueChange = { onChange(it.take(max)) }, placeholder = { Text(hint, color = Ui.Sub.copy(alpha = 0.7f)) },
            singleLine = lines == 1, minLines = lines, shape = RoundedCornerShape(Ui.RControl), colors = colors, modifier = Modifier.fillMaxWidth(),
        )
    }

    fun pickDate(at: LocalDate, onPick: (LocalDate) -> Unit) =
        DatePickerDialog(ctx, { _, y, m, d -> onPick(LocalDate.of(y, m + 1, d)) }, at.year, at.monthValue - 1, at.dayOfMonth).show()

    Column(
        Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).navigationBarsPadding()
            .padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (onDelete == null) Hint("알바·수업처럼 정해진 시간에 반복하는 일정이에요.")
        Field("제목", r.title, "예: 카페 알바, 전공 수업", 80) { r = r.copy(title = it) }
        Label("반복")
        Segmented(Repeat.entries.map { it.label }, r.repeat.ordinal, modifier = Modifier.fillMaxWidth()) { r = r.copy(repeat = Repeat.entries[it]) }
        if (r.repeat.weekly) Row {
            Routine.ORDER.forEach { i ->
                val on = i in r.days
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).background(if (on) Ui.Accent else Ui.Surface2)
                            .clickable { r = r.copy(days = if (on) r.days - i else r.days + i) }
                            .semantics { selected = on; contentDescription = "${Routine.NAMES[i]}요일" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            Routine.NAMES[i], fontSize = 15.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                            color = if (on) Ui.OnAccent else if (i == 0) Ui.Danger else Ui.Sub2,
                        )
                    }
                }
            }
        }
        if (r.repeat == Repeat.WEEK2) Hint("시작하는 날이 있는 주부터 2주마다 반복해요.")
        if (r.repeat == Repeat.MONTH) Hint("시작하는 날과 같은 날짜에 매달 반복해요. 그 날짜가 없는 달은 마지막 날이에요.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Label("시작 시간")
                PillButton(ampm(r.start), onClick = { picking = "start" }, modifier = Modifier.fillMaxWidth(), arrow = true)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Label("끝나는 시간")
                PillButton(ampm(r.end), onClick = { picking = "end" }, modifier = Modifier.fillMaxWidth(), arrow = true)
            }
        }
        if (r.overnight) Hint("다음 날 ${ampm(r.end)}에 끝나요.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Label("시작하는 날")
                PillButton(Fmt.dayLabel(r.from), onClick = { pickDate(r.from) { r = r.copy(from = it) } }, modifier = Modifier.fillMaxWidth())
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Label("끝나는 날 (선택)")
                // 정해져 있으면 한 번 더 눌러 없앨 수 있다
                PillButton(
                    r.until?.let { "${Fmt.dayLabel(it)} ×" } ?: "정하지 않음", modifier = Modifier.fillMaxWidth(), filled = r.until != null,
                    onClick = { if (r.until != null) r = r.copy(until = null) else pickDate(maxOf(r.from, LocalDate.now())) { r = r.copy(until = it) } },
                )
            }
        }
        Field("장소", r.place, "예: 학교 앞 카페", 80) { r = r.copy(place = it) }
        Field("메모", r.memo, "자유롭게 적어 두세요", 1000, lines = 2) { r = r.copy(memo = it) }
        FriendToggle(!r.friendHide) { r = r.copy(friendHide = !it) }
        val rest = r.skips.filter { it >= LocalDate.now() }.sorted()
        if (rest.isNotEmpty()) {
            Label("쉬는 날 (누르면 되돌려요)")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rest.forEach { d -> PillButton("${Fmt.dayLabel(d)} ×", onClick = { r = r.copy(skips = r.skips - d) }) }
            }
        }
        PillButton(
            if (onDelete == null) "추가하기" else "저장하기", modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            filled = true, arrow = true, enabled = r.title.isNotBlank(),
            onClick = { onSave(r.copy(title = r.title.trim(), place = r.place.trim(), memo = r.memo.trim())) },
        )
        if (onDelete != null) Text(
            "고정 일정 삭제", color = Ui.Danger, fontSize = 14.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.align(Alignment.CenterHorizontally).clip(CircleShape).clickable(onClick = onDelete).padding(horizontal = 20.dp, vertical = 10.dp),
        )
    }
    picking?.let { k ->
        TimeDialog(if (k == "start") r.start else r.end, onDismiss = { picking = null }) { t ->
            picking = null
            r = if (k == "start") r.copy(start = t) else r.copy(end = t)
        }
    }
}
