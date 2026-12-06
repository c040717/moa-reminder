package kr.teamreminder.app

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.credentials.exceptions.GetCredentialCancellationException
import kotlinx.coroutines.launch

/**
 * 로그인 / 회원가입 (레퍼런스: 한 화면 로그인 — 왼쪽 정렬 큰 제목, 입력칸, 파란 로그인 버튼,
 * 간편 로그인 버튼 두 개 나란히, 계정 찾기, 맨 아래 회원가입).
 */
@Composable
fun AuthScreen(onDone: () -> Unit) {
    var signUp by remember { mutableStateOf(false) }
    if (signUp) {
        BackHandler { signUp = false }
        SignUpPage(onBack = { signUp = false }, onDone = onDone)
    } else {
        LoginPage(onSignUp = { signUp = true }, onDone = onDone)
    }
}

@Composable
private fun LoginPage(onSignUp: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf(LoginPrefs.savedId(context)) }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var autoLogin by remember { mutableStateOf(LoginPrefs.autoLogin(context)) }
    var saveId by remember { mutableStateOf(LoginPrefs.saveId(context)) }
    var findingId by remember { mutableStateOf(false) }

    /** 로그인 방법은 달라도 처리(대기·오류)는 같다. byEmail: 이메일 로그인이면 아이디 저장 대상. */
    fun go(byEmail: Boolean = false, block: suspend () -> Unit) {
        busy = true
        error = null
        scope.launch {
            try {
                block()
                LoginPrefs.onSignedIn(context, autoLogin, saveId, if (byEmail) email else "")
                onDone()
            } catch (e: KakaoCancelled) {
                // 카카오 창을 닫은 경우는 조용히
            } catch (e: NaverCancelled) {
                // 네이버 창을 닫은 경우도 조용히
            } catch (e: GetCredentialCancellationException) {
                android.util.Log.w("MoaLogin", "google sign-in cancelled", e)
                error = "구글 로그인이 끝나지 않았어요. 다시 시도하거나 다른 방법으로 로그인해 주세요."
            } catch (e: Exception) {
                android.util.Log.w("MoaLogin", "sign-in failed", e)
                error = if (e is UserError) e.message else Session.message(e)
            } finally {
                busy = false
            }
        }
    }

    // 위 내용은 스크롤, 맨 아래 회원가입 줄은 바닥에 고정
    Column(
        Modifier.fillMaxSize().background(Ui.Page).statusBarsPadding().imePadding()
            .navigationBarsPadding().padding(horizontal = 24.dp),
    ) {
      Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        Text("로그인", fontSize = 20.sp, lineHeight = 1.25.em, fontWeight = FontWeight.Bold, color = Ui.Ink, modifier = Modifier.padding(top = 20.dp))
        Spacer(Modifier.height(40.dp))
        // 큰 제목은 왼쪽 정렬 (여러 줄은 시작점이 같아야 읽기 쉽다), 오른쪽에 마스코트
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                "오늘·내일·이번 주\n할 일, 모아가\n챙길게요",
                fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, color = Ui.Ink,
                modifier = Modifier.weight(1f),
            )
            Mascot(Modifier.size(96.dp))
        }
        Spacer(Modifier.height(32.dp))
        LoginField(email, { email = it }, "이메일", KeyboardOptions(keyboardType = KeyboardType.Email))
        Spacer(Modifier.height(12.dp))
        LoginField(password, { password = it }, "비밀번호", KeyboardOptions(keyboardType = KeyboardType.Password), secret = true)
        // 자동 로그인 · 아이디 저장
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            CheckOption("자동 로그인", autoLogin, !busy) { autoLogin = it }
            CheckOption("아이디 저장", saveId, !busy) { saveId = it }
        }
        if (error != null) Text(error!!, color = Ui.Danger, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 12.dp))
        Spacer(Modifier.height(16.dp))
        PillButton(
            if (busy) "잠시만요…" else "로그인",
            onClick = { go(byEmail = true) { Session.signIn(email, password) } },
            modifier = Modifier.fillMaxWidth(), filled = true, arrow = true,
            enabled = !busy && email.isNotBlank() && password.isNotEmpty(),
        )
        Spacer(Modifier.height(12.dp))
        // 간편 로그인: 나란히 (카카오는 노란 바탕, 네이버는 초록 바탕 — 각 회사 디자인 가이드)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (KakaoLogin.available) SocialButton(
                "카카오", Color(0xFFFEE500), Color(0xD9000000), null, Modifier.weight(1f), !busy,
                icon = { KakaoSymbol(Modifier.size(18.dp)) },
            ) { go { KakaoLogin.signIn(context) } }
            if (NaverLogin.available) SocialButton(
                "네이버", NAVER_GREEN, Color.White, null, Modifier.weight(1f), !busy,
                icon = { NaverSymbol(Modifier.size(14.dp)) },
            ) { go { NaverLogin.signIn(context) } }
            SocialButton(
                "구글", Ui.Card, Ui.Ink, Ui.LineStrong, Modifier.weight(1f), !busy,
                icon = { GoogleG(Modifier.size(18.dp)) },
            ) { go { Session.signInWithGoogle(context) } }
        }
        Spacer(Modifier.height(20.dp))
        // 계정 찾기: ID 찾기 또는 비밀번호 찾기
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Text("계정을 잊으셨나요?", fontSize = 14.sp, color = Ui.Sub)
            Text(
                "ID 찾기", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ui.AccentDeep,
                modifier = Modifier.clip(RoundedCornerShape(Ui.RBadge)).clickable(enabled = !busy) { findingId = true }
                    .padding(horizontal = 8.dp, vertical = 12.dp),
            )
            Text("또는", fontSize = 14.sp, color = Ui.Sub)
            Text(
                "비밀번호 찾기", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ui.AccentDeep,
                modifier = Modifier.clip(RoundedCornerShape(Ui.RBadge)).clickable(enabled = !busy) {
                    error = null
                    scope.launch {
                        try {
                            Session.resetPassword(email)
                            Toast.makeText(context, "비밀번호를 다시 정하는 메일을 보냈어요", Toast.LENGTH_LONG).show()
                        } catch (e: Exception) {
                            error = if (e is UserError) e.message else Session.message(e)
                        }
                    }
                }.padding(horizontal = 8.dp, vertical = 12.dp),
            )
        }
        TermsNote()
        Spacer(Modifier.height(16.dp))
      }
        // 맨 아래 회원가입
        Text(
            buildAnnotatedString {
                append("아직 회원이 아니신가요?  ")
                withStyle(SpanStyle(color = Ui.Ink, fontWeight = FontWeight.Bold)) { append("회원가입 ›") }
            },
            fontSize = 14.sp, color = Ui.Sub,
            modifier = Modifier.align(Alignment.CenterHorizontally).clip(RoundedCornerShape(Ui.RBadge))
                .clickable(enabled = !busy, onClick = onSignUp).padding(horizontal = 12.dp, vertical = 14.dp),
        )
        Spacer(Modifier.height(12.dp))
    }

    // ID 찾기: 모아 아이디는 가입한 이메일. 다른 사람 계정을 알아낼 수 없게 서버 조회는 하지 않는다
    if (findingId) {
        val kept = LoginPrefs.savedId(context)
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { findingId = false },
            title = { Text("ID 찾기", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("모아 아이디는 가입할 때 쓴 이메일 주소예요.", lineHeight = 22.sp)
                    if (kept.isNotBlank()) Text("이 폰에 저장된 아이디: ${LoginPrefs.masked(kept)}", fontWeight = FontWeight.Bold, color = Ui.AccentDeep)
                    Text("카카오·네이버·구글로 가입했다면 아이디 없이 그 버튼으로 로그인하면 돼요.", color = Ui.Sub2, lineHeight = 22.sp)
                    Text("이메일은 기억나는데 비밀번호를 모르겠다면 '비밀번호 찾기'를 눌러 주세요.", color = Ui.Sub, fontSize = 14.sp, lineHeight = 20.sp)
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    findingId = false
                    if (kept.isNotBlank()) email = kept
                }) { Text(if (kept.isNotBlank()) "이 아이디로 로그인" else "확인") }
            },
        )
    }
}

/** 가입 안내: 이용약관·개인정보처리방침 (누르면 웹 페이지). 간편 로그인으로 처음 들어와도 가입이라 로그인 화면에도 둔다. */
@Composable
private fun TermsNote() {
    val context = LocalContext.current
    fun open(page: String) = runCatching {
        context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://team-reminder-95157.web.app/$page")))
    }
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("가입하면 ", fontSize = 12.sp, color = Ui.Sub)
        Text("이용약관", fontSize = 12.sp, color = Ui.Sub2, fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(RoundedCornerShape(Ui.RBadge)).clickable { open("terms.html") }.padding(vertical = 6.dp, horizontal = 2.dp))
        Text("과 ", fontSize = 12.sp, color = Ui.Sub)
        Text("개인정보처리방침", fontSize = 12.sp, color = Ui.Sub2, fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(RoundedCornerShape(Ui.RBadge)).clickable { open("privacy.html") }.padding(vertical = 6.dp, horizontal = 2.dp))
        Text("에 동의하게 돼요", fontSize = 12.sp, color = Ui.Sub)
    }
}

/** 동그란 체크 + 글자 (자동 로그인, 아이디 저장). */
@Composable
private fun CheckOption(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(Ui.RBadge)).clickable(enabled = enabled) { onChange(!checked) }
            .padding(vertical = 8.dp, horizontal = 2.dp)
            .semantics { contentDescription = "$label ${if (checked) "켜짐" else "꺼짐"}" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(22.dp).clip(CircleShape)
                .background(if (checked) Ui.Accent else Ui.Card)
                .border(1.5.dp, if (checked) Ui.Accent else Ui.LineStrong, CircleShape),
            contentAlignment = Alignment.Center,
        ) { if (checked) LineIcon(listOf("M20 6 9 17l-5-5"), Ui.OnAccent, Modifier.size(13.dp)) }
        Spacer(Modifier.width(8.dp))
        Text(label, fontSize = 14.sp, color = Ui.Sub2)
    }
}

@Composable
private fun SignUpPage(onBack: () -> Unit, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier.fillMaxSize().background(Ui.Page).statusBarsPadding().imePadding()
            .navigationBarsPadding().padding(horizontal = 24.dp),
    ) {
      Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        // 왼쪽 위 뒤로 가기 + 제목
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onBack).semantics { contentDescription = "뒤로" },
                contentAlignment = Alignment.CenterStart,
            ) { LineIcon(listOf("M19 12H5", "m12 19-7-7 7-7"), Ui.Ink, Modifier.size(24.dp)) }
            Text("회원가입", fontSize = 20.sp, lineHeight = 1.25.em, fontWeight = FontWeight.Bold, color = Ui.Ink)
        }
        Spacer(Modifier.height(28.dp))
        Text("모아에서 쓸\n이름과 이메일을\n알려 주세요", fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, color = Ui.Ink)
        Text("이름은 팀원들에게 보이는 이름이에요.", fontSize = 14.sp, color = Ui.Sub, modifier = Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(28.dp))
        LoginField(name, { name = it }, "이름")
        Spacer(Modifier.height(12.dp))
        LoginField(email, { email = it }, "이메일", KeyboardOptions(keyboardType = KeyboardType.Email))
        Spacer(Modifier.height(12.dp))
        LoginField(password, { password = it }, "비밀번호 (6자 이상)", KeyboardOptions(keyboardType = KeyboardType.Password), secret = true)
        if (error != null) Text(error!!, color = Ui.Danger, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 12.dp))
        Spacer(Modifier.height(20.dp))
        PillButton(
            if (busy) "잠시만요…" else "가입하기",
            onClick = {
                busy = true
                error = null
                scope.launch {
                    try {
                        Session.signUp(name, email, password)
                        onDone()
                    } catch (e: Exception) {
                        error = Session.message(e)
                    } finally {
                        busy = false
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(), filled = true, arrow = true,
            enabled = !busy && name.isNotBlank() && email.isNotBlank() && password.isNotEmpty(),
        )
        TermsNote()
        Spacer(Modifier.height(16.dp))
      }
        Text(
            buildAnnotatedString {
                append("이미 계정이 있나요?  ")
                withStyle(SpanStyle(color = Ui.Ink, fontWeight = FontWeight.Bold)) { append("로그인 ›") }
            },
            fontSize = 14.sp, color = Ui.Sub,
            modifier = Modifier.align(Alignment.CenterHorizontally).clip(RoundedCornerShape(Ui.RBadge))
                .clickable(onClick = onBack).padding(horizontal = 12.dp, vertical = 14.dp),
        )
        Spacer(Modifier.height(12.dp))
    }
}

/** 회색 입력칸 (레퍼런스처럼 안에 안내 글자, 글자가 있으면 오른쪽에 지우기 버튼). */
@Composable
private fun LoginField(
    value: String, onChange: (String) -> Unit, hint: String,
    keyboard: KeyboardOptions = KeyboardOptions.Default, secret: Boolean = false,
) {
    OutlinedTextField(
        value = value, onValueChange = onChange, singleLine = true, keyboardOptions = keyboard,
        placeholder = { Text(hint, color = Ui.Sub, fontSize = 16.sp) },
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        trailingIcon = if (value.isEmpty()) null else {
            {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).clickable { onChange("") }.semantics { contentDescription = "$hint 지우기" },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(20.dp).clip(CircleShape).background(Ui.Disabled), contentAlignment = Alignment.Center) {
                        LineIcon(listOf("M18 6 6 18", "m6 6 12 12"), Ui.Card, Modifier.size(12.dp))
                    }
                }
            }
        },
        shape = RoundedCornerShape(Ui.RControl),
        colors = glassFieldColors(),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** 간편 로그인 버튼 (반 칸 크기). */
@Composable
private fun SocialButton(
    label: String, bg: Color, fg: Color, border: Color?, modifier: Modifier, enabled: Boolean,
    icon: @Composable () -> Unit, onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(Ui.RControl)
    Row(
        modifier.height(52.dp).alpha(if (enabled) 1f else 0.6f).clip(shape).background(bg)
            .then(if (border != null) Modifier.border(1.dp, border, shape) else Modifier)
            .clickable(enabled = enabled, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon()
        Spacer(Modifier.width(8.dp))
        Text(label, color = fg, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

/** 네이버 초록 (네이버 로그인 버튼 가이드). */
val NAVER_GREEN = Color(0xFF03C75A)

/** 네이버 "N" 기호 (흰색). */
/** 구글 공식 4색 "G" 로고 (res/drawable/ic_google.xml). */
@Composable
fun GoogleG(modifier: Modifier) = androidx.compose.foundation.Image(
    painter = androidx.compose.ui.res.painterResource(R.drawable.ic_google),
    contentDescription = null,
    modifier = modifier,
)

@Composable
fun NaverSymbol(modifier: Modifier, color: Color = Color.White) = Canvas(modifier) {
    val w = size.width
    val h = size.height
    val n = Path().apply {
        moveTo(0f, 0f); lineTo(w * 0.36f, 0f); lineTo(w * 0.64f, h * 0.48f); lineTo(w * 0.64f, 0f)
        lineTo(w, 0f); lineTo(w, h); lineTo(w * 0.64f, h); lineTo(w * 0.36f, h * 0.52f); lineTo(w * 0.36f, h)
        lineTo(0f, h); close()
    }
    drawPath(n, color)
}

/** 카카오 말풍선 기호 (검정). */
@Composable
private fun KakaoSymbol(modifier: Modifier) = Canvas(modifier) {
    val w = size.width
    val h = size.height
    val c = Color.Black
    drawOval(c, topLeft = Offset(0f, h * 0.06f), size = Size(w, h * 0.74f))
    val tail = Path().apply {
        moveTo(w * 0.24f, h * 0.62f)
        lineTo(w * 0.18f, h * 0.96f)
        lineTo(w * 0.46f, h * 0.72f)
        close()
    }
    drawPath(tail, c)
}

/** 마스코트 모아. 위아래로 천천히 떠다닌다. */
@Composable
fun Mascot(modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "moa")
    val bob by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bob")
    Image(
        painterResource(R.drawable.moa_mascot), contentDescription = "모아",
        contentScale = ContentScale.Fit,
        modifier = modifier.graphicsLayer { translationY = -4.dp.toPx() * bob },
    )
}
