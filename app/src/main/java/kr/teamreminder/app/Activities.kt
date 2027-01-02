package kr.teamreminder.app

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * 대외활동 공고 하나. 관리자가 모은 '모아 공고 풀' 시트를 Apps Script 웹 앱이 JSON으로 내보낸다.
 * (대외활동/README.md, 대외활동/공고풀_AppsScript.gs)
 */
data class Act(
    val id: String,
    val title: String,
    val org: String,
    val fields: List<String>,
    /** 마감일. 상시 모집이면 null. */
    val deadline: LocalDate?,
    val link: String,
    val apply: String,
    val period: String,
    val target: String,
    val addedAt: LocalDate?,
    /** 기관 유형(대기업 등). 서버가 AI로 분류한 것. 모르면 "유형 모름". */
    val kind: String = Acts.UNKNOWN,
    /** 수도권 밖 지자체·지역 기관이면 true. */
    val local: Boolean = false,
    /** "체험형", "채용연계형", 둘 다, 또는 "". */
    val intern: String = "",
    val views: Int = 0,
    val scraps: Int = 0,
) {
    val isIntern: Boolean get() = Acts.INTERN_FIELD in fields
}

/** 대외활동 탭의 상세 조건과 정렬. 이 폰에만 저장한다. */
data class ActFilter(
    val kinds: Set<String> = emptySet(),
    val intern: Set<String> = emptySet(),
    val noLocal: Boolean = false,
    val sort: Int = 0,
    /** 인턴 보기: [Acts.INTERN_MODES]의 순서. 아직 고른 적이 없으면 null. */
    val interns: Int? = null,
) {
    val hideIntern: Boolean get() = interns == 1
    val onlyIntern: Boolean get() = interns == 2
    val count: Int get() = kinds.size + (if (hideIntern) 0 else intern.size) + if (noLocal) 1 else 0
    /** 상세 조건이나 인턴 보기로 무언가를 걸러 보는 중인지. */
    val active: Boolean get() = count > 0 || hideIntern || onlyIntern

    private fun internOk(a: Act) = !(hideIntern && a.isIntern) && !(onlyIntern && !a.isIntern)

    /** 탭과 새 공고 알림이 같이 쓰는 분야 조건. 분야를 안 골랐으면 전부. */
    fun inFields(a: Act, mine: Collection<String>): Boolean = (mine.isEmpty() || a.fields.any { it in mine }) && internOk(a)

    /** 예전에 '인턴' 분야만 골라 둔 사람은 '인턴만'으로 이어 준다. */
    fun orLegacy(saved: Collection<String>): ActFilter =
        if (interns == null && Acts.INTERN_FIELD in saved && Acts.fieldsOf(saved).isEmpty()) copy(interns = 2) else this

    /** 웹 알림 서버에 보낼 관심 분야. 인턴 제외·인턴만도 같이 보내 탭에서 안 보이는 공고가 알림으로 오지 않게 한다. */
    fun forPush(saved: Collection<String>): List<String> = orLegacy(saved).let { f ->
        Acts.fieldsOf(saved) + listOfNotNull("인턴 제외".takeIf { f.hideIntern }, "인턴만".takeIf { f.onlyIntern })
    }

    fun matches(a: Act): Boolean =
        (kinds.isEmpty() || a.kind in kinds) && !(noLocal && a.local) && (hideIntern || intern.isEmpty() || intern.any { it in a.intern })

    /** [list]는 마감순으로 들어온다. */
    fun sorted(list: List<Act>): List<Act> = when (sort) {
        1 -> list
        2 -> list.sortedByDescending { it.views }
        3 -> list.sortedByDescending { it.scraps }
        else -> list.sortedByDescending { it.addedAt ?: LocalDate.MIN }
    }

    fun save(ctx: Context) = prefs(ctx).edit().putStringSet("kinds", kinds).putStringSet("intern", intern)
        .putBoolean("noLocal", noLocal).putInt("sort", sort).putInt("interns", interns ?: -1).apply()

    companion object {
        private fun prefs(ctx: Context) = ctx.getSharedPreferences("acts_filter", Context.MODE_PRIVATE)
        fun load(ctx: Context): ActFilter = prefs(ctx).let { p ->
            ActFilter(
                p.getStringSet("kinds", null).orEmpty().filter { it in Acts.KINDS }.toSet(),
                p.getStringSet("intern", null).orEmpty().filter { it in Acts.INTERN }.toSet(),
                p.getBoolean("noLocal", false),
                p.getInt("sort", 0).coerceIn(0, Acts.SORTS.lastIndex),
                p.getInt("interns", -1).takeIf { it in Acts.INTERN_MODES.indices },
            )
        }
    }
}

object Acts {
    /** 앱의 관심 분야 칩. 시트의 '분야' 열·Apps Script FIELDS와 같은 이름이어야 한다. */
    val FIELDS = listOf("마케팅·콘텐츠", "금융·경제", "해커톤·개발", "디자인", "기자단·에디터", "공모전", "봉사·사회공헌", "기타 활동")

    /** 인턴은 관심 분야가 아니라 따로 고른다. 공고의 분야에는 "인턴"과 직무 분야가 같이 들어 있다. */
    const val INTERN_FIELD = "인턴"
    val INTERN_MODES = listOf("인턴 포함", "인턴 제외", "인턴만")
    /** 저장된 관심 분야에서 지금 쓰는 것만 (예전의 '인턴'은 뺀다). */
    fun fieldsOf(saved: Collection<String>): List<String> = saved.filter { it in FIELDS }

    const val UNKNOWN = "유형 모름"
    /** 기관 유형. 서버(acts 함수)의 KINDS와 같은 이름이어야 한다. */
    val KINDS = listOf("대기업", "중견기업", "중소기업·스타트업", "공공기관", "비영리·협회·대학", "외국계기업", UNKNOWN)
    val INTERN = listOf("체험형", "채용연계형")
    val SORTS = listOf("최신순", "마감순", "조회순", "스크랩순")

    /** 공고 풀 주소가 있으면 true. 디버그 빌드는 주소가 없어도 예시 목록(assets/dev-activities.json)을 쓴다. */
    val available: Boolean get() = BuildConfig.ACTIVITIES_URL.isNotBlank() || BuildConfig.DEBUG

    suspend fun load(ctx: Context): List<Act> = withContext(Dispatchers.IO) {
        val text = if (BuildConfig.ACTIVITIES_URL.isNotBlank()) fetch(BuildConfig.ACTIVITIES_URL)
        else ctx.assets.open("dev-activities.json").bufferedReader().use { it.readText() }
        val arr = JSONObject(text).optJSONArray("items") ?: return@withContext emptyList()
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val link = o.optString("link")
            // 링크는 http(s)만 받는다
            if (o.optString("title").isBlank() || !(link.startsWith("https://") || link.startsWith("http://"))) return@mapNotNull null
            val f = o.optJSONArray("fields")
            Act(
                id = o.optString("id").ifBlank { link },
                title = o.optString("title").take(120),
                org = o.optString("org").take(60),
                fields = if (f == null) emptyList() else (0 until f.length()).map { f.optString(it) }.filter { it.isNotBlank() },
                deadline = if (o.optBoolean("always")) null else parse(o.optString("deadline")),
                link = link,
                apply = o.optString("apply").take(200),
                period = cleanPeriod(o.optString("period")).take(80),
                target = o.optString("target").take(80),
                addedAt = parse(o.optString("addedAt")),
                kind = o.optString("kind").takeIf { it in KINDS } ?: UNKNOWN,
                local = o.optBoolean("local"),
                intern = o.optString("intern").take(40),
                views = o.optInt("views"),
                scraps = o.optInt("scraps"),
            )
        }.filter { it.deadline == null || !it.deadline.isBefore(LocalDate.now()) }
            .sortedWith(compareBy<Act> { it.deadline == null }.thenBy { it.deadline })
    }

    /** "D-3", "오늘 마감", "상시" */
    fun dday(a: Act, today: LocalDate): String {
        val d = a.deadline ?: return "상시"
        val n = ChronoUnit.DAYS.between(today, d)
        return if (n <= 0) "오늘 마감" else "D-$n"
    }

    /** "확인 필요 (6개월 장기인턴)" → "6개월 장기인턴", "확인 필요" → "" (수집할 때 기간을 못 찾은 경우) */
    fun cleanPeriod(s: String): String {
        val t = s.trim()
        if (!t.startsWith("확인 필요")) return t
        return t.removePrefix("확인 필요").trim().removePrefix("(").removeSuffix(")").trim()
    }

    private fun parse(s: String): LocalDate? = runCatching { LocalDate.parse(s.trim()) }.getOrNull()

    private fun fetch(url: String): String {
        // Apps Script 웹 앱은 script.googleusercontent.com 으로 한 번 넘겨 준다 (https→https라 자동으로 따라감)
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 10_000
            conn.readTimeout = 20_000
            conn.instanceFollowRedirects = true
            if (conn.responseCode !in 200..299) throw UserError("공고를 불러오지 못했어요. 잠시 뒤 다시 시도해 주세요.")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
