package kr.teamreminder.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.em
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.translate
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource

/**
 * 앱 전체 색·모양·글자 (Figma 「모아 최종 디자인」의 변수 "모아 색" Light / Dark 값 그대로).
 * 다크 모드는 휴대폰 설정을 따라간다 (MainActivity에서 Ui.dark를 바꾼다).
 * 파랑 한 가지 + 무채색. 빨강은 마감·삭제에만 쓴다.
 */
object Ui {
    /** 지금 다크 색을 쓰는지. Compose 상태라 바뀌면 화면이 다시 그려진다. */
    var dark by mutableStateOf(false)

    /** 화면 모드 설정: system(휴대폰 설정 따라감) · light · dark. 이 폰에 저장한다. */
    const val MODE_SYSTEM = "system"
    const val MODE_LIGHT = "light"
    const val MODE_DARK = "dark"
    var mode by mutableStateOf(MODE_SYSTEM)

    fun loadMode(ctx: android.content.Context) {
        mode = ctx.getSharedPreferences("ui", android.content.Context.MODE_PRIVATE).getString("mode", MODE_SYSTEM) ?: MODE_SYSTEM
    }

    fun saveMode(ctx: android.content.Context, m: String) {
        mode = m
        ctx.getSharedPreferences("ui", android.content.Context.MODE_PRIVATE).edit().putString("mode", m).apply()
    }

    fun modeLabel(m: String = mode) = when (m) { MODE_LIGHT -> "라이트"; MODE_DARK -> "다크"; else -> "휴대폰 설정 따라가기" }
    private fun c(light: Long, dark: Long) = Color(if (this.dark) dark else light)

    // 바탕
    val Page get() = c(0xFFFFFFFF, 0xFF111318)
    val Card get() = c(0xFFFFFFFF, 0xFF1B1F27)
    val Nav get() = c(0xFFFFFFFF, 0xFF15181E)
    /** 입력칸·회색 칸 */
    val Surface2 get() = c(0xFFF5F7FA, 0xFF232833)
    val DisabledBg get() = c(0xFFE5E8EB, 0xFF2A303B)
    /** 머리 부분 옅은 파랑 */
    val HeaderTint get() = c(0xFFEFF5FF, 0xFF16203A)

    // 강조 (파랑)
    val Accent get() = c(0xFF2563EB, 0xFF7FA8F5)
    val AccentLight get() = c(0xFF4C86F9, 0xFFA3C0F8)
    /** 눌림·강조 글자 */
    val AccentDeep get() = c(0xFF1D4ED8, 0xFF93B4F8)
    /** 강조색 위 글자·아이콘 */
    val OnAccent get() = c(0xFFFFFFFF, 0xFF0B1220)
    val AccentSoft get() = c(0xFFEFF5FF, 0xFF1E2A44)
    /** 선택된 칩 테두리 */
    val AccentLine get() = c(0xFFBFD3FB, 0xFF33507F)

    // 글자 (회색 3단계, 모두 바탕 대비 4.5:1 이상)
    val Ink get() = c(0xFF191F28, 0xFFE6E9EE)
    /** 설명·라벨 */
    val Sub2 get() = c(0xFF4E5968, 0xFFB0B8C4)
    /** 날짜·캡션 */
    val Sub get() = c(0xFF5F6B7A, 0xFF9AA4B2)
    /** 비활성 글자 */
    val DisabledText get() = c(0xFF6B7684, 0xFF8A93A0)

    // 선
    val Line get() = c(0xFFEEF0F3, 0xFF2A303B)
    val LineStrong get() = c(0xFFD1D6DB, 0xFF3A414D)
    /** 빈 체크 동그라미 테두리 */
    val Disabled get() = c(0xFFB0B8C1, 0xFF4A5261)

    /** 날짜 박스 바탕 (오늘은 옅은 파랑) */
    val DayBox get() = c(0xFFF7F8FA, 0xFF1B1F27)
    val TodayBox get() = c(0xFFF3F7FF, 0xFF18233B)
    val TodayLine get() = c(0xFFD6E4FF, 0xFF33507F)

    val Danger get() = c(0xFFC0262F, 0xFFFF8A8F)
    val DangerSoft get() = c(0xFFFDECEC, 0xFF3A1C20)

    /** 채팅 상대 말풍선 */
    val Bubble get() = c(0xFFF2F4F6, 0xFF232833)

    val AccentBrush get() = Brush.horizontalGradient(listOf(Accent, Accent))
    val ShadowTint = Color(0xFF2A3140)

    // 모서리 4종 (Figma와 같음): 배지 8, 버튼·입력칸 14, 카드·대화상자 20, 칩은 둥글게
    val RBadge = 8.dp
    val RControl = 14.dp
    val RCard = 20.dp

    /** 화면 좌우 여백 */
    val Margin = 24.dp

    val scheme get() = if (dark) darkColorScheme(
        primary = Accent, onPrimary = OnAccent, secondary = AccentLight,
        background = Page, onBackground = Ink, surface = Card, onSurface = Ink,
        onSurfaceVariant = Sub, surfaceContainerHigh = Card, surfaceContainer = Card,
        surfaceContainerHighest = Surface2, outline = LineStrong, outlineVariant = Line, error = Danger,
    ) else lightColorScheme(
        primary = Accent, onPrimary = OnAccent, secondary = AccentLight,
        background = Page, onBackground = Ink, surface = Card, onSurface = Ink,
        onSurfaceVariant = Sub, surfaceContainerHigh = Card, surfaceContainer = Card,
        surfaceContainerHighest = Surface2, outline = LineStrong, outlineVariant = Line, error = Danger,
    )

    /** 글꼴: Pretendard 하나, 굵기 3개 (Regular·Medium·Bold). */
    val Pretendard = FontFamily(
        Font(R.font.pretendard_regular, FontWeight.Normal),
        Font(R.font.pretendard_medium, FontWeight.Medium),
        Font(R.font.pretendard_bold, FontWeight.Bold),
    )

    /**
     * 기본 글자 모양. 크기를 따로 주는 곳도 글꼴·줄간격(1.4배)은 여기서 받는다.
     * 제목(20 이상)은 각 자리에서 줄간격 1.25배를 준다.
     */
    val typography: Typography get() {
        val base = TextStyle(fontFamily = Pretendard, lineHeight = 1.4.em)
        val t = Typography()
        return Typography(
            displayLarge = t.displayLarge.merge(base), displayMedium = t.displayMedium.merge(base), displaySmall = t.displaySmall.merge(base),
            headlineLarge = t.headlineLarge.merge(base), headlineMedium = t.headlineMedium.merge(base), headlineSmall = t.headlineSmall.merge(base),
            titleLarge = t.titleLarge.merge(base), titleMedium = t.titleMedium.merge(base), titleSmall = t.titleSmall.merge(base),
            bodyLarge = t.bodyLarge.merge(base), bodyMedium = t.bodyMedium.merge(base), bodySmall = t.bodySmall.merge(base),
            labelLarge = t.labelLarge.merge(base), labelMedium = t.labelMedium.merge(base), labelSmall = t.labelSmall.merge(base),
        )
    }
}

/** 화면 바탕: 맨 위만 옅은 파랑에서 바탕색으로. */
fun Modifier.appBackground(): Modifier = drawBehind {
    drawRect(Ui.Page)
    drawRect(Brush.verticalGradient(listOf(Ui.HeaderTint, Ui.Page), startY = 0f, endY = 300.dp.toPx()), size = Size(size.width, 300.dp.toPx()))
}

/** 화면 바탕을 깔고 그 위에 내용을 올린다. (예전 유리 버전의 이름을 그대로 쓴다) */
@Composable
fun GlassRoot(modifier: Modifier = Modifier, contentAlignment: Alignment = Alignment.TopStart, content: @Composable () -> Unit) {
    Box(modifier.appBackground(), contentAlignment = contentAlignment) { content() }
}

/** 예전 유리 흐림용 값. v5에서는 쓰지 않지만 대화상자 코드가 null로 넘기므로 남겨 둔다. */
val LocalHaze = staticCompositionLocalOf<Any?> { null }

/** v5에서는 흐림을 쓰지 않는다. 예전 호출부를 위해 이름만 남겨 둔다. */
@Suppress("UNUSED_PARAMETER")
fun Modifier.frosted(blur: Dp = 24.dp, noise: Float = 0.18f): Modifier = this

/** 작은 요소 (버튼, 아이콘 칩, 입력칸): 흰 바탕 + 얇은 회색 테두리. */
@Suppress("UNUSED_PARAMETER")
fun Modifier.glassLite(shape: RoundedCornerShape, radius: Dp, border: Color = Ui.Line, blur: Dp = 14.dp): Modifier =
    clip(shape).background(Ui.Card).border(1.dp, border, shape)

/** 카드 안의 옅은 회색 판 (칩 등). */
fun Modifier.glassInset(radius: Dp): Modifier = clip(RoundedCornerShape(radius)).background(Ui.Surface2)

/** v5에서는 광택을 쓰지 않는다. */
fun Modifier.glassDepth(): Modifier = this

/** 카드: 흰 바탕 + 얇은 회색 테두리. 그림자 없음. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    radius: Dp = Ui.RCard,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(radius)
    val base = modifier.clip(shape).background(Ui.Card).border(1.dp, Ui.Line, shape)
    Column(
        if (onClick != null) base.clickable(onClick = onClick) else base,
        content = content,
    )
}

/**
 * 버튼.
 *  - arrow: 주요 동작 (꽉 찬 파란 사각 버튼, 글자 가운데)
 *  - filled: 선택된 칩 (옅은 파랑 바탕 + 파란 글자)
 *  - 기본: 흰 칩 + 얇은 회색 테두리
 */
@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    enabled: Boolean = true,
    arrow: Boolean = false,
) {
    val shape = if (arrow) RoundedCornerShape(Ui.RControl) else RoundedCornerShape(50)
    // 주요 버튼이 아직 못 누르는 상태면 흐린 파랑 대신 회색 (글자가 뭉개져 보이지 않게)
    val dim = arrow && filled && !enabled
    val base = when {
        dim -> modifier.clip(shape).background(Ui.DisabledBg)
        arrow -> modifier.clip(shape).background(if (filled) Ui.Accent else Ui.Card)
            .border(1.dp, if (filled) Ui.Accent else Ui.LineStrong, shape)
        filled -> modifier.clip(shape).background(Ui.AccentSoft).border(1.dp, Ui.AccentLine, shape)
        else -> modifier.clip(shape).background(Ui.Card).border(1.dp, Ui.Line, shape)
    }
    // 높이: 큰 버튼 56 (입력칸과 같은 높이), 칩 40
    Row(
        base
            .alpha(if (enabled || dim) 1f else 0.45f)
            .clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = if (arrow) 56.dp else 40.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(
            text,
            color = when {
                dim -> Ui.DisabledText
                arrow && filled -> Ui.OnAccent
                arrow -> Ui.Ink
                filled -> Ui.AccentDeep
                else -> Ui.Sub2
            },
            fontSize = if (arrow) 16.sp else 14.sp,
            lineHeight = 20.sp,
            fontWeight = if (arrow || filled) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

/** 작은 표시 (공지, LMS, 남은 시간 등). */
@Composable
fun Badge(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        color = color,
        fontSize = 12.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(Ui.RBadge))
            .background(color.copy(alpha = if (Ui.dark) 0.18f else 0.10f))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/** 테두리만 있는 작은 표시 (v5 "공지"). */
@Composable
fun OutlineTag(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = Ui.AccentDeep, fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(Ui.RBadge))
            .border(1.dp, Ui.AccentLine, RoundedCornerShape(Ui.RBadge))
            .padding(horizontal = 8.dp, vertical = 1.dp),
    )
}

/** 둘 중 하나를 고르는 칸 (v5 "나만 보기 / 공지", "완료 / 휴지통"). */
@Composable
fun Segmented(options: List<String>, selected: Int, enabled: Boolean = true, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    Row(
        modifier.clip(RoundedCornerShape(Ui.RControl)).background(Ui.Surface2).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                Modifier
                    .weight(1f)
                    .then(if (on) Modifier.shadow(1.dp, RoundedCornerShape(10.dp)) else Modifier)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (on) Ui.Card else Color.Transparent)
                    .clickable(enabled = enabled) { onSelect(i) }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, fontSize = 15.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, color = if (on) Ui.Ink else Ui.Sub, maxLines = 1)
            }
        }
    }
}

/** 24칸 격자 기준 SVG 경로를 선 아이콘으로 그린다. */
@Composable
fun LineIcon(paths: List<String>, color: Color, modifier: Modifier = Modifier.size(22.dp)) {
    val parsed = remember(paths) { paths.map { PathParser().parsePathString(it).toPath() } }
    Canvas(modifier) {
        val s = size.minDimension / 24f
        scale(s, s, pivot = Offset.Zero) {
            for (p in parsed) drawPath(p, color, style = Stroke(width = 2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/**
 * 카테고리 선 아이콘 (Figma와 같은 lucide 모양). 앞의 5개는 기본 카테고리 아이콘이고,
 * 직접 만든 카테고리는 이 중 아무거나 고를 수 있다.
 */
val CAT_ICONS: LinkedHashMap<String, List<String>> = linkedMapOf(
    "assignment" to listOf("M15 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7Z", "M14 2v4a2 2 0 0 0 2 2h4M16 13H8M16 17H8M10 9H8"),
    "meeting" to listOf("M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2", "M5 7a4 4 0 1 0 8 0a4 4 0 1 0-8 0", "M22 21v-2a4 4 0 0 0-3-3.87M16 3.13a4 4 0 0 1 0 7.75"),
    "activity" to listOf("M4 15s1-1 4-1 5 2 8 2 4-1 4-1V3s-1 1-4 1-5-2-8-2-4 1-4 1z", "M4 22v-7"),
    "lecture" to listOf("m16 13 5.2 3.5a.5.5 0 0 0 .8-.4V7.9a.5.5 0 0 0-.8-.4L16 10.5", "M4 6h10a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2z"),
    "etc" to listOf("M20 10c0 5-5.5 10.2-7.4 11.8a1 1 0 0 1-1.2 0C9.5 20.2 4 15 4 10a8 8 0 0 1 16 0", "M9 10a3 3 0 1 0 6 0a3 3 0 1 0-6 0"),
    "book" to listOf("M2 3h6a4 4 0 0 1 4 4v14a3 3 0 0 0-3-3H2z", "M22 3h-6a4 4 0 0 0-4 4v14a3 3 0 0 1 3-3h7z"),
    "work" to listOf("M16 20V4a2 2 0 0 0-2-2h-4a2 2 0 0 0-2 2v16", "M4 6h16a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2z"),
    "pen" to listOf("M21.17 6.81a1 1 0 0 0-3.98-3.98L3.84 16.17a2 2 0 0 0-.5.83l-1.32 4.35a.5.5 0 0 0 .62.62l4.35-1.32a2 2 0 0 0 .83-.5z", "m15 5 4 4"),
    "code" to listOf("m16 18 6-6-6-6", "m8 6-6 6 6 6"),
    "star" to listOf("M12 2l3.09 6.26L22 9.27l-5 4.87 1.18 6.88L12 17.77l-6.18 3.25L7 14.14 2 9.27l6.91-1.01L12 2z"),
    "heart" to listOf("M19 14c1.49-1.46 3-3.21 3-5.5A5.5 5.5 0 0 0 16.5 3c-1.76 0-3 .5-4.5 2-1.5-1.5-2.74-2-4.5-2A5.5 5.5 0 0 0 2 8.5c0 2.3 1.5 4.05 3 5.5l7 7Z"),
    "coffee" to listOf("M10 2v2", "M14 2v2", "M6 2v2", "M16 8a1 1 0 0 1 1 1v8a4 4 0 0 1-4 4H7a4 4 0 0 1-4-4V9a1 1 0 0 1 1-1h14a4 4 0 1 1 0 8h-1"),
    "music" to listOf("M9 18V5l12-2v13", "M3 18a3 3 0 1 0 6 0a3 3 0 1 0-6 0", "M15 16a3 3 0 1 0 6 0a3 3 0 1 0-6 0"),
    "home" to listOf("M15 21v-8a1 1 0 0 0-1-1h-4a1 1 0 0 0-1 1v8", "M3 10a2 2 0 0 1 .71-1.53l7-6a2 2 0 0 1 2.58 0l7 6A2 2 0 0 1 21 10v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"),
    "cart" to listOf("M8 21a1 1 0 1 0 2 0a1 1 0 1 0-2 0", "M19 21a1 1 0 1 0 2 0a1 1 0 1 0-2 0", "M2.05 2.05h2l2.66 12.42a2 2 0 0 0 2 1.58h9.78a2 2 0 0 0 1.95-1.57l1.65-7.43H5.12"),
    "send" to listOf("M14.536 21.686a.5.5 0 0 0 .937-.024l6.5-19a.496.496 0 0 0-.635-.635l-19 6.5a.5.5 0 0 0-.024.937l7.93 3.18a2 2 0 0 1 1.112 1.11z", "m21.854 2.147-10.94 10.939"),
    "clock" to listOf("M2 12a10 10 0 1 0 20 0a10 10 0 1 0-20 0", "M12 6v6l4 2"),
    "bell" to listOf("M10.268 21a2 2 0 0 0 3.464 0", "M3.262 15.326A1 1 0 0 0 4 17h16a1 1 0 0 0 .74-1.673C19.41 13.956 18 12.499 18 8A6 6 0 0 0 6 8c0 4.499-1.411 5.956-2.738 7.326"),
)

/** 이름으로 아이콘을 그린다. 모르는 이름이면 기타(핀) 아이콘. */
@Composable
fun CatIcon(icon: String, color: Color, modifier: Modifier = Modifier.size(20.dp)) =
    LineIcon(CAT_ICONS[icon] ?: CAT_ICONS.getValue("etc"), color, modifier)

@Composable
fun CategoryIcon(cat: Category, color: Color, modifier: Modifier = Modifier.size(20.dp)) = CatIcon(cat.key, color, modifier)

/** 카테고리 아이콘 타일: 옅은 파랑 바탕에 파란 선 아이콘. */
@Composable
fun CategoryTile(cat: Cat, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(42.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Ui.Accent.copy(alpha = 0.08f)),
        contentAlignment = Alignment.Center,
    ) { CatIcon(cat.icon, Ui.Accent) }
}

@Composable
fun ChevronRightIcon(color: Color, modifier: Modifier = Modifier.size(16.dp)) = LineIcon(listOf("m9 18 6-6-6-6"), color, modifier)

/** 일정 아이콘 타일. */
@Composable
fun TaskTile(t: Task, modifier: Modifier = Modifier) = CategoryTile(t.cat, modifier)

/** 동그란 완료 체크. */
@Composable
fun CircleCheck(checked: Boolean, color: Color, onToggle: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onToggle),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(if (checked) color else Ui.Card)
                .border(2.dp, if (checked) color else Ui.Disabled, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Canvas(Modifier.size(12.dp)) {
                    val p = Path().apply {
                        moveTo(size.width * 0.08f, size.height * 0.55f)
                        lineTo(size.width * 0.4f, size.height * 0.85f)
                        lineTo(size.width * 0.95f, size.height * 0.2f)
                    }
                    drawPath(
                        p, Ui.OnAccent,
                        style = Stroke(size.width * 0.2f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
            }
        }
    }
}

// 탭·머리 아이콘도 카테고리 아이콘과 같은 선 아이콘 세트(lucide, 24칸·두께 2)로 통일한다

@Composable
fun ListIcon(color: Color, modifier: Modifier = Modifier.size(22.dp)) =
    LineIcon(listOf("M8 6h13M8 12h13M8 18h13", "M3 6h.01M3 12h.01M3 18h.01"), color, modifier)

@Composable
fun CalendarIcon(color: Color, modifier: Modifier = Modifier.size(22.dp)) =
    LineIcon(listOf("M8 2v4M16 2v4", "M3 10h18", "M5 4h14a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z"), color, modifier)

/** 보관함: 뚜껑 달린 상자. */
@Composable
fun ArchiveIcon(color: Color, modifier: Modifier = Modifier.size(22.dp)) =
    LineIcon(listOf("M3 3h18v5H3z", "M5 8v11a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8", "M10 12h4"), color, modifier)

/** 설정: 슬라이더 두 줄. */
@Composable
fun SettingsIcon(color: Color, modifier: Modifier = Modifier.size(22.dp)) = Canvas(modifier) {
    val w = size.width
    val h = size.height
    val sw = w * 0.1f
    val knobFill = Ui.Card
    fun slider(y: Float, knob: Float) {
        drawLine(color, Offset(w * 0.08f, h * y), Offset(w * 0.92f, h * y), sw, StrokeCap.Round)
        drawCircle(knobFill, w * 0.13f, Offset(w * knob, h * y))
        drawCircle(color, w * 0.13f, Offset(w * knob, h * y), style = Stroke(sw))
    }
    slider(0.3f, 0.65f)
    slider(0.7f, 0.35f)
}

@Composable
fun PlusIcon(color: Color, modifier: Modifier = Modifier.size(22.dp)) = LineIcon(listOf("M5 12h14", "M12 5v14"), color, modifier)

/** 채팅방 서랍: 폴더 모양 선 아이콘. */
@Composable
fun DrawerIcon(color: Color, modifier: Modifier = Modifier.size(22.dp)) =
    LineIcon(listOf("M20 20a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-7.9a2 2 0 0 1-1.69-.9L9.6 3.9A2 2 0 0 0 7.93 3H4a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2Z"), color, modifier)
