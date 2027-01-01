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
)

object Acts {
    /** 앱의 관심 분야 칩. 시트의 '분야' 열·Apps Script FIELDS와 같은 이름이어야 한다. */
    val FIELDS = listOf("마케팅·콘텐츠", "금융·경제", "해커톤·개발", "디자인", "기자단·에디터", "공모전", "인턴", "봉사·사회공헌", "기타 활동")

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
