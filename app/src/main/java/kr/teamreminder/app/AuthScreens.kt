package kr.teamreminder.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@Composable
private fun AuthField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    keyboard: KeyboardOptions = KeyboardOptions.Default,
    password: Boolean = false,
) {
    Text(label, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Ui.Sub)
    OutlinedTextField(
        value = value, onValueChange = onChange, singleLine = true,
        keyboardOptions = keyboard,
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        shape = RoundedCornerShape(Ui.RCard),
        colors = glassFieldColors(),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(Ui.RCard)).frosted(14.dp),
    )
}

/** 유리 입력칸 색 (Figma Text Field): 흰색 75%, 평소엔 회색 테두리, 입력 중엔 파란 테두리. */
@Composable
/** v5 입력칸: 옅은 회색 바탕, 테두리는 누를 때만 파랑. */
fun glassFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = Ui.Surface2,
    unfocusedContainerColor = Ui.Surface2,
    unfocusedBorderColor = Color.Transparent,
    focusedBorderColor = Ui.Accent,
)

/** 화면 위쪽 큰 제목 + 설명. */
@Composable
private fun Intro(title: String, body: String) {
    Text(title, fontSize = 28.sp, lineHeight = 1.25.em, fontWeight = FontWeight.Bold)
    Text(body, fontSize = 14.sp, color = Ui.Sub, lineHeight = 22.sp, modifier = Modifier.padding(top = 8.dp, bottom = 20.dp))
}

@Composable
private fun ErrorText(text: String?) {
    if (text != null) Text(text, color = Ui.Danger, fontSize = 14.sp, lineHeight = 20.sp)
}


/** 로그인은 했지만 팀이 없을 때: 팀을 만들거나(리더) 초대 코드로 들어간다(팀원). */
@Composable
fun TeamSetupScreen(profile: Profile, onDone: () -> Unit, onSignOut: () -> Unit) {
    var teamName by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var newTitle by remember { mutableStateOf("") }
    var joinTitle by remember { mutableStateOf("") }
    var myName by remember { mutableStateOf(profile.name) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun run(block: suspend () -> Unit) {
        busy = true
        error = null
        scope.launch {
            try {
                // 구글 이름 대신 팀에서 쓸 이름을 정했으면 먼저 저장한다
                if (myName.trim() != profile.name) Session.rename(myName)
                block()
                onDone()
            } catch (e: Exception) {
                error = Session.message(e)
            } finally {
                busy = false
            }
        }
    }

    // v5 03 그룹 만들기·참여: 카드 없이 한 장. 위에 인사 + 모아, 아래로 만들기 → 구분선 → 코드로 참여
    Column(
        Modifier
            .fillMaxSize().statusBarsPadding().imePadding()
            .verticalScroll(rememberScrollState()).navigationBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onSignOut, enabled = !busy) {
                Text("로그아웃", color = Ui.Sub2, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "${myName.trim().ifBlank { profile.name.ifBlank { "회원" } }}님, 반가워요!",
                    fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ui.Ink, lineHeight = 30.sp,
                )
                Text(
                    "그룹을 만들거나 초대 코드로 들어가요", fontSize = 15.sp, color = Ui.Sub2,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Mascot(Modifier.size(84.dp))
        }

        Spacer(Modifier.height(20.dp))
        SetupLabel("내 이름 (팀원들에게 보여요)")
        PlainField(myName, { myName = it.take(20) }, "이름")

        Spacer(Modifier.height(28.dp))
        SectionHead("새 그룹 만들기", "만든 사람이 리더가 돼요")
        SetupLabel("그룹 이름")
        PlainField(teamName, { teamName = it }, "예: 디지털창업")
        Spacer(Modifier.height(16.dp))
        SetupLabel("이 그룹에서 내 직책 (선택)")
        TitleInput(newTitle, { newTitle = it }, label = null)
        Spacer(Modifier.height(16.dp))
        PillButton(
            "그룹 만들기", onClick = { run { Session.createTeam(teamName, newTitle) } }, arrow = true,
            modifier = Modifier.fillMaxWidth(), filled = true, enabled = teamName.isNotBlank() && !busy,
        )

        HorizontalDivider(Modifier.padding(vertical = 24.dp), color = Ui.Line)
        SectionHead("초대 코드로 참여", "팀원에게 받은 6자리 코드")
        CodeBoxes(code) { code = it }
        Spacer(Modifier.height(12.dp))
        TitleInput(joinTitle, { joinTitle = it }, label = null, hint = "내 직책 · 예: 자료조사, 발표 (선택)", chips = false)
        Spacer(Modifier.height(16.dp))
        PillButton(
            "참여하기", onClick = { run { Session.joinTeam(code, title = joinTitle) } }, arrow = true,
            // 코드 6자리를 다 넣으면 주요 버튼(파랑)으로 바뀐다
            modifier = Modifier.fillMaxWidth(), filled = code.length == 6, enabled = code.length == 6 && !busy,
        )
        Spacer(Modifier.height(12.dp))
        ErrorText(error)
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SetupLabel(text: String) {
    Text(text, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ui.Sub2, modifier = Modifier.padding(bottom = 8.dp))
}

@Composable
private fun SectionHead(title: String, sub: String) {
    Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(bottom = 16.dp)) {
        Text(title, fontSize = 20.sp, lineHeight = 1.25.em, fontWeight = FontWeight.Bold, color = Ui.Ink)
        Text(sub, fontSize = 14.sp, color = Ui.Sub, modifier = Modifier.padding(start = 8.dp, bottom = 2.dp))
    }
}

@Composable
private fun PlainField(value: String, onChange: (String) -> Unit, hint: String) {
    OutlinedTextField(
        value = value, onValueChange = onChange, singleLine = true,
        placeholder = { Text(hint, color = Ui.Sub) },
        shape = RoundedCornerShape(Ui.RControl), colors = glassFieldColors(), modifier = Modifier.fillMaxWidth(),
    )
}

/** 초대 코드 6칸. 실제 입력은 보이지 않는 한 줄 칸이 받고, 글자를 칸마다 나눠 그린다. */
@Composable
private fun CodeBoxes(code: String, onChange: (String) -> Unit) {
    BasicTextField(
        value = code,
        // 초대 코드는 영문 대문자·숫자만. 한글 자판이 떠도 한글은 걸러진다
        onValueChange = { v -> onChange(v.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(6)) },
        singleLine = true,
        // Password 자판: 삼성 키보드에서도 영문으로 뜨고 자동완성이 끼어들지 않는다 (글자는 칸에 그대로 보임)
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "초대 코드 6자리" },
        decorationBox = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(6) { i ->
                    val ch = code.getOrNull(i)?.toString() ?: ""
                    val current = i == code.length
                    val shape = RoundedCornerShape(Ui.RControl)
                    Box(
                        Modifier.weight(1f).height(54.dp).clip(shape)
                            .background(if (current) Ui.Card else Ui.Surface2)
                            .border(if (current) 1.5.dp else 0.dp, if (current) Ui.Accent else Color.Transparent, shape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(ch, fontSize = 24.sp, lineHeight = 1.25.em, fontWeight = FontWeight.Bold, color = Ui.Ink)
                    }
                }
            }
        },
    )
}

/** 팀 정보: 팀 이름, 내 이름(바꾸기), 내 역할, (리더에게만) 초대 코드, 로그아웃. */
@Composable
fun TeamInfoDialog(
    profile: Profile,
    team: Team,
    onClose: () -> Unit,
    onRenamed: (String) -> Unit,
    onSignOut: () -> Unit,
) {
    var editing by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf(profile.name) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(team.name) },
        // 대화상자는 다른 창이라 화면 배경 흐림을 쓰지 않는다
        text = { CompositionLocalProvider(LocalHaze provides null) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (editing) {
                    AuthField("이름 (팀원들에게 보여요)", name, { name = it.take(20) })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillButton("취소", onClick = { editing = false; name = profile.name; error = null }, modifier = Modifier.weight(1f))
                        PillButton(
                            if (busy) "저장 중…" else "저장", filled = true, modifier = Modifier.weight(1f),
                            enabled = !busy && name.isNotBlank() && name.trim() != profile.name,
                            onClick = {
                                busy = true
                                error = null
                                scope.launch {
                                    try {
                                        Session.rename(name)
                                        onRenamed(name.trim())
                                        editing = false
                                    } catch (e: Exception) {
                                        error = Session.message(e)
                                    } finally {
                                        busy = false
                                    }
                                }
                            },
                        )
                    }
                    ErrorText(error)
                } else {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text("이름", fontSize = 14.sp, color = Ui.Sub, modifier = Modifier.padding(end = 12.dp))
                        Text(profile.name, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        TextButton(onClick = { editing = true }) { Text("바꾸기", color = Ui.Accent) }
                    }
                }
                InfoRow("이메일", profile.email)
                InfoRow("역할", if (profile.isOwner) "리더" else "팀원")
                if (profile.isOwner) {
                    InfoRow("초대 코드", team.code)
                    Text("팀원에게 이 코드를 알려 주면 팀에 들어올 수 있어요.", fontSize = 12.sp, color = Ui.Sub)
                }
            }
        } },
        confirmButton = { TextButton(onClick = onClose) { Text("닫기") } },
        dismissButton = { TextButton(onClick = onSignOut) { Text("로그아웃", color = Ui.Danger) } },
    )
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row {
        Text(label, fontSize = 14.sp, color = Ui.Sub, modifier = Modifier.padding(end = 12.dp))
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}
