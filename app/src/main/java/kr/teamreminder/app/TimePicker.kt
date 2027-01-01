package kr.teamreminder.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.LocalTime
import kotlin.math.abs
import kotlinx.coroutines.launch

/** 오전 9:00, 오후 1:13 */
fun ampm(t: LocalTime): String = "${if (t.hour < 12) "오전" else "오후"} ${(t.hour + 11) % 12 + 1}:%02d".format(t.minute)

/**
 * 직접 입력한 시·분을 시각으로. 시는 1~12(오전/오후 선택을 따름)이고, 0이나 13~23을 적으면 24시간제로 읽는다.
 * 분을 비우면 정각. 잘못된 값이면 null. (웹 app.js의 tpParse와 같은 규칙)
 */
fun parseTime(pm: Boolean, hour: String, minute: String): LocalTime? {
    val h = hour.toIntOrNull() ?: return null
    val m = if (minute.isBlank()) 0 else minute.toIntOrNull() ?: return null
    if (h !in 0..23 || m !in 0..59) return null
    return LocalTime.of(if (h in 1..12) h % 12 + (if (pm) 12 else 0) else h, m)
}

private val ROW = 44.dp

/** 시간 고르기 창: 오전·오후 / 시 / 분(5분 단위) 세 칸을 굴려 고르고, 더 촘촘한 시간은 직접 적는다. */
@Composable
fun TimeDialog(initial: LocalTime, onDismiss: () -> Unit, onPick: (LocalTime) -> Unit) {
    var pm by remember { mutableIntStateOf(if (initial.hour < 12) 0 else 1) }
    var hour by remember { mutableIntStateOf((initial.hour + 11) % 12 + 1) }
    var minute by remember { mutableIntStateOf(initial.minute) }
    var direct by remember { mutableStateOf(false) }
    var hText by remember { mutableStateOf("") }
    var mText by remember { mutableStateOf("") }
    val picked = if (direct) parseTime(pm == 1, hText, mText) else parseTime(pm == 1, "$hour", "$minute")

    fun toggle() {
        if (!direct) {
            hText = ""; mText = "" // 지울 것 없이 바로 적게 빈칸으로 시작한다
        } else picked?.let { pm = if (it.hour < 12) 0 else 1; hour = (it.hour + 11) % 12 + 1; minute = it.minute }
        direct = !direct
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.padding(horizontal = 24.dp).widthIn(max = 400.dp).fillMaxWidth()
                .clip(RoundedCornerShape(Ui.RCard)).background(Ui.Card).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    picked?.let { ampm(it) } ?: "시간을 적어 주세요",
                    fontSize = 22.sp, fontWeight = FontWeight.Bold, color = if (picked != null) Ui.Ink else Ui.Sub, modifier = Modifier.weight(1f),
                )
                PillButton(if (direct) "굴려서 고르기" else "직접 입력", onClick = { toggle() })
            }
            if (direct) {
                Segmented(listOf("오전", "오후"), selected = pm, modifier = Modifier.fillMaxWidth()) { pm = it }
                val colors = glassFieldColors()
                val hourFocus = remember { FocusRequester() }
                val minuteFocus = remember { FocusRequester() }
                LaunchedEffect(Unit) { hourFocus.requestFocus() }
                val hint = @Composable { s: String -> Text(s, style = TextStyle(fontSize = 24.sp, textAlign = TextAlign.Center, color = Ui.Sub.copy(alpha = 0.5f)), modifier = Modifier.fillMaxWidth()) }
                val big = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, color = Ui.Ink)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = hText, onValueChange = { v ->
                            val before = hText
                            hText = v.filter { it in '0'..'9' }.take(2)
                            if (hText.length == 2 && before.length < 2) minuteFocus.requestFocus() // 두 자리를 적으면 분으로
                        }, singleLine = true, textStyle = big, placeholder = { hint("$hour") },
                        suffix = { Text("시", color = Ui.Sub) }, shape = RoundedCornerShape(Ui.RControl), colors = colors,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                        modifier = Modifier.weight(1f).focusRequester(hourFocus),
                    )
                    Text(":", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ui.Sub)
                    OutlinedTextField(
                        value = mText, onValueChange = { v -> mText = v.filter { it in '0'..'9' }.take(2) }, singleLine = true, textStyle = big, placeholder = { hint("00") },
                        suffix = { Text("분", color = Ui.Sub) }, shape = RoundedCornerShape(Ui.RControl), colors = colors,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { picked?.let(onPick) }),
                        modifier = Modifier.weight(1f).focusRequester(minuteFocus),
                    )
                }
                Text("1시 13분처럼 1분 단위로 적을 수 있어요.", fontSize = 13.sp, color = Ui.Sub)
            } else {
                // 지금 값이 5분 단위가 아니면(예: 59분) 그 값도 목록에 끼워, 창을 열기만 해도 시간이 바뀌는 일이 없게 한다
                val minutes = remember { ((0..55 step 5) + minute).distinct().sorted() }
                Box(contentAlignment = Alignment.Center) {
                    Box(Modifier.fillMaxWidth().height(ROW).clip(RoundedCornerShape(Ui.RControl)).background(Ui.AccentSoft))
                    Row {
                        Wheel(listOf("오전", "오후"), pm, Modifier.weight(1f)) { pm = it }
                        Wheel((1..12).map { "${it}시" }, hour - 1, Modifier.weight(1f)) { hour = it + 1 }
                        Wheel(minutes.map { "%02d분".format(it) }, minutes.indexOf(minute), Modifier.weight(1f)) { minute = minutes[it] }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("취소", onClick = onDismiss, modifier = Modifier.weight(1f), arrow = true)
                PillButton("선택 완료", onClick = { picked?.let(onPick) }, modifier = Modifier.weight(1f), filled = true, arrow = true, enabled = picked != null)
            }
        }
    }
}

/** 굴려서 고르는 한 칸. 다섯 줄이 보이고 가운데 줄이 고른 값이다. 줄을 눌러도 그 값으로 간다. */
@Composable
private fun Wheel(items: List<String>, selected: Int, modifier: Modifier, onSelect: (Int) -> Unit) {
    val state = rememberLazyListState(initialFirstVisibleItemIndex = selected.coerceAtLeast(0))
    val scope = rememberCoroutineScope()
    val center by remember {
        derivedStateOf {
            val info = state.layoutInfo
            val mid = (info.viewportStartOffset + info.viewportEndOffset) / 2
            info.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - mid) }?.index ?: selected
        }
    }
    LaunchedEffect(state) { snapshotFlow { center }.collect { onSelect(it) } }
    LazyColumn(
        modifier.height(ROW * 5), state = state,
        contentPadding = PaddingValues(vertical = ROW * 2),
        flingBehavior = rememberSnapFlingBehavior(state),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        itemsIndexed(items) { i, label ->
            val far = abs(i - center)
            Box(
                Modifier.fillMaxWidth().height(ROW)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { scope.launch { state.animateScrollToItem(i) } },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label, maxLines = 1, softWrap = false,
                    fontSize = if (far == 0) 20.sp else 17.sp, fontWeight = if (far == 0) FontWeight.Bold else FontWeight.Medium,
                    color = if (far == 0) Ui.AccentDeep else Ui.Sub, modifier = Modifier.alpha(if (far >= 2) 0.45f else 1f),
                )
            }
        }
    }
}
