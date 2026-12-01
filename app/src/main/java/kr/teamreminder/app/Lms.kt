package kr.teamreminder.app

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit

/**
 * 개인 LMS 연결 설정. 토큰은 사람마다 직접 넣고, 이 폰에만 암호화해서 저장한다.
 * 앱 파일(APK)이나 Firebase에는 절대 들어가지 않는다 → 팀원에게 공유될 수 없다.
 */
object LmsSettings {
    const val DEFAULT_HOST = "https://mylms.korea.ac.kr"

    private fun prefs(ctx: Context): SharedPreferences = EncryptedSharedPreferences.create(
        "lms_secure",
        MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC),
        ctx,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    fun host(ctx: Context): String = prefs(ctx).getString("host", null)?.takeIf { it.isNotBlank() } ?: DEFAULT_HOST
    fun token(ctx: Context): String = prefs(ctx).getString("token", null).orEmpty()
    fun connected(ctx: Context): Boolean = token(ctx).isNotBlank()
    fun lastSync(ctx: Context): Long = prefs(ctx).getLong("lastSync", 0L)

    fun save(ctx: Context, host: String, token: String) {
        prefs(ctx).edit()
            .putString("host", host.trim().trimEnd('/').ifBlank { DEFAULT_HOST })
            .putString("token", token.trim())
            .apply()
    }

    fun markSynced(ctx: Context) = prefs(ctx).edit().putLong("lastSync", System.currentTimeMillis()).apply()

    /** 연결 해제: 토큰과 가져온 과제를 이 폰에서 모두 지운다. */
    fun disconnect(ctx: Context) {
        prefs(ctx).edit().clear().apply()
        WorkManager.getInstance(ctx).cancelUniqueWork(LmsSync.WORK)
        LmsStore.clear(ctx)
        LmsSync.publish(ctx)
    }
}

class LmsException(message: String) : Exception(message)

/**
 * 고려대 LMS(Canvas)에서 마감이 있는 항목을 가져온다.
 *  - 과제·퀴즈·토론: Canvas 플래너 API
 *  - 강의 영상(출석 항목): LearningX "주차학습". LearningX는 LMS 토큰을 바로 받지 않아서,
 *    LMS가 제공하는 정식 외부 도구 실행(sessionless launch)으로 연결을 열어 받은 임시 키로 읽는다.
 *    비밀번호는 쓰지 않는다.
 */
object LmsClient {
    private const val TAG = "MoaLms"
    private val TYPES = setOf("assignment", "quiz", "discussion_topic")

    /** 응답 본문과 헤더. */
    private class Resp(val code: Int, val body: String, val headers: Map<String, List<String>>, val location: String?)

    /**
     * HTTP 요청 하나. cookies를 주면 받은 쿠키를 모으고 다음 요청에 실어 보낸다.
     * 리다이렉트는 쿠키를 놓치지 않도록 직접 따라간다.
     */
    private fun request(
        url: String, token: String? = null, bearer: String? = null,
        form: String? = null, cookies: MutableMap<String, String>? = null, html: Boolean = false,
    ): Resp {
        var target = url
        var method = if (form != null) "POST" else "GET"
        var body = form
        repeat(6) {
            val conn = URL(target).openConnection() as HttpURLConnection
            try {
                conn.connectTimeout = 15_000
                conn.readTimeout = 25_000
                conn.instanceFollowRedirects = false
                conn.requestMethod = method
                (token ?: bearer)?.let { conn.setRequestProperty("Authorization", "Bearer $it") }
                conn.setRequestProperty("Accept", if (html || form != null) "text/html,application/xhtml+xml,*/*" else "application/json")
                if (!cookies.isNullOrEmpty()) conn.setRequestProperty("Cookie", cookies.entries.joinToString("; ") { "${it.key}=${it.value}" })
                if (body != null) {
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                    conn.outputStream.use { it.write(body!!.toByteArray()) }
                }
                val code = conn.responseCode
                if (cookies != null) conn.headerFields["Set-Cookie"].orEmpty().forEach { c ->
                    val kv = c.substringBefore(";")
                    if ("=" in kv) cookies[kv.substringBefore("=").trim()] = kv.substringAfter("=").trim()
                }
                val loc = conn.getHeaderField("Location")
                if (code in 300..399 && loc != null) {
                    target = URL(URL(target), loc).toString()
                    method = "GET"
                    body = null
                    return@repeat
                }
                val text = (if (code < 400) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
                return Resp(code, text, conn.headerFields.filterKeys { it != null }, loc)
            } finally {
                conn.disconnect()
            }
        }
        throw LmsException("LMS 연결이 너무 여러 번 넘어갔어요.")
    }

    private fun api(host: String, token: String, path: String): Resp {
        val r = request(if (path.startsWith("http")) path else "$host$path", token = token)
        when (r.code) {
            in 200..299 -> Unit
            401 -> throw LmsException("토큰이 맞지 않아요. LMS에서 새 토큰을 만들어 다시 넣어 주세요. (401)")
            else -> throw LmsException("LMS가 응답하지 않아요. (${r.code})")
        }
        return r
    }

    fun fetch(host: String, token: String): List<Task> {
        if (token.isBlank()) throw LmsException("LMS 토큰을 먼저 넣어 주세요.")
        val courses = courses(host, token)
        val out = ArrayList<Task>()
        out += planner(host, token, courses)
        // 영상은 실패해도 과제는 그대로 보여 준다
        try {
            out += videos(host, token, courses)
        } catch (e: Exception) {
            android.util.Log.w(TAG, "강의 영상을 가져오지 못했어요", e)
        }
        return out
    }

    /** 수강 중인 과목: id → 보기 좋게 줄인 과목명. */
    private fun courses(host: String, token: String): Map<Long, String> {
        val arr = JSONArray(api(host, token, "/api/v1/courses?enrollment_state=active&per_page=100").body)
        val map = LinkedHashMap<Long, String>()
        for (i in 0 until arr.length()) {
            val c = arr.getJSONObject(i)
            map[c.optLong("id")] = courseName(c.optString("name"))
        }
        return map
    }

    /**
     * "262R (세종-학부)빅데이터개론(영강)(INTRODUCTION TO BIGDATA(English))-01분반" → "빅데이터개론(영강)"
     * 앞의 학기·캠퍼스 표시, 뒤의 영어 과목명과 분반을 뺀다.
     */
    fun courseName(raw: String): String {
        var s = raw.trim()
        s = s.replace(Regex("^(\\[[^\\]]*\\]\\s*)+"), "")              // [학생] [한국어]
        s = s.replace(Regex("^\\d{3}[A-Z]?\\s*\\([^)]*\\)\\s*"), "")   // 262R (세종-학부)
        s = s.replace(Regex("\\s*-\\s*\\d+\\s*분반\\s*$"), "")          // -00분반
        // 맨 뒤의 영어 과목명 괄호 (안에 괄호가 또 있을 수 있다)
        if (s.endsWith(")")) {
            var depth = 0
            for (i in s.indices.reversed()) {
                when (s[i]) {
                    ')' -> depth++
                    '(' -> if (--depth == 0) {
                        val inner = s.substring(i + 1, s.length - 1)
                        if (inner.firstOrNull()?.let { it in 'A'..'Z' } == true && inner.none { it in '가'..'힣' } && i > 0) s = s.substring(0, i).trim()
                        break
                    }
                }
            }
        }
        return s.ifBlank { raw.trim() }
    }

    private fun planner(host: String, token: String, courses: Map<Long, String>): List<Task> {
        val start = Instant.now().truncatedTo(ChronoUnit.DAYS).toString()
        var url: String? = "/api/v1/planner/items?start_date=$start&per_page=100"
        val out = ArrayList<Task>()
        var pages = 0
        while (url != null && pages++ < 10) {
            val r = api(host, token, url)
            val arr = JSONArray(r.body)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val type = o.optString("plannable_type")
                if (type !in TYPES) continue
                val due = parseTime(o, "plannable_date") ?: continue
                val plannable = o.optJSONObject("plannable")
                val title = plannable?.optString("title")?.trim().orEmpty().ifBlank { "(제목 없음)" }
                // 제출할 수 없는 항목은 submissions가 false(불리언)로 온다
                val submitted = o.optJSONObject("submissions")?.optBoolean("submitted", false) ?: false
                val course = courses[o.optLong("course_id")]
                    ?: if (o.isNull("context_name")) "" else courseName(o.optString("context_name"))
                out += Task(
                    id = "lms-$type-${o.optLong("plannable_id")}",
                    title = title, course = course, dueAt = due, done = submitted,
                    fromLms = true, category = Category.ASSIGNMENT,
                )
            }
            url = nextLink(r.headers["Link"]?.firstOrNull())
        }
        return out
    }

    /**
     * 강의 영상(LearningX 출석 항목) 중 이미 열렸고 마감이 안 지난 것.
     * 다 들은 영상(completed)은 완료로 넣는다.
     */
    private fun videos(host: String, token: String, courses: Map<Long, String>): List<Task> {
        val key = learningxKey(host, token, courses.keys) ?: return emptyList()
        val now = System.currentTimeMillis()
        val today = Instant.now().truncatedTo(ChronoUnit.DAYS).toEpochMilli()
        val out = ArrayList<Task>()
        for ((cid, name) in courses) {
            val r = request("$host/learningx/api/v1/courses/$cid/modules?include_detail=true", bearer = key)
            if (r.code !in 200..299) continue
            val mods = try { JSONArray(r.body) } catch (e: Exception) { continue }
            for (m in 0 until mods.length()) {
                val items = mods.getJSONObject(m).optJSONArray("module_items") ?: continue
                for (k in 0 until items.length()) {
                    val it = items.getJSONObject(k)
                    if (it.optString("content_type") != "attendance_item") continue
                    val cd = it.optJSONObject("content_data") ?: continue
                    val due = parseTime(cd, "due_at") ?: continue
                    if (due < today) continue
                    val unlock = parseTime(cd, "unlock_at")
                    if (unlock != null && unlock > now) continue // 아직 안 열린 영상은 열리면 가져온다
                    out += Task(
                        id = "lms-video-${it.optLong("content_id")}",
                        title = cd.optString("title").trim().ifBlank { it.optString("title").trim() }.ifBlank { "(제목 없음)" },
                        course = name, dueAt = due, done = it.optBoolean("completed", false),
                        fromLms = true, category = Category.LECTURE,
                    )
                }
            }
        }
        return out
    }

    /**
     * LearningX 임시 키 받기: 과목 모듈에서 LearningX로 가는 외부 도구 항목을 찾아
     * LMS의 sessionless launch로 실행 → 받은 실행 양식을 LearningX에 제출 → 쿠키의 xn_api_token.
     */
    private fun learningxKey(host: String, token: String, courseIds: Collection<Long>): String? {
        for (cid in courseIds) {
            val r = request("$host/api/v1/courses/$cid/modules?include[]=items&per_page=50", token = token)
            if (r.code !in 200..299) continue
            val mods = try { JSONArray(r.body) } catch (e: Exception) { continue }
            var launchUrl: String? = null
            loop@ for (m in 0 until mods.length()) {
                val items = mods.getJSONObject(m).optJSONArray("items") ?: continue
                for (k in 0 until items.length()) {
                    val it = items.getJSONObject(k)
                    if (it.optString("type") == "ExternalTool" && it.optString("external_url").contains("/learningx/")) {
                        launchUrl = it.optString("url").ifBlank { null }
                        if (launchUrl != null) break@loop
                    }
                }
            }
            val lu = launchUrl ?: continue
            val launch = org.json.JSONObject(api(host, token, lu).body).optString("url").ifBlank { null } ?: continue
            val cookies = LinkedHashMap<String, String>()
            val page = request(launch, cookies = cookies, html = true)
            // 실행 양식: LearningX로 제출하는 form만 고른다 (오류 신고 form 등은 건너뜀)
            val formMatch = Regex("<form[^>]*action=\"([^\"]*/learningx/[^\"]*)\"[^>]*>(.*?)</form>", RegexOption.DOT_MATCHES_ALL).find(page.body)
            if (formMatch == null) {
                android.util.Log.w(TAG, "LearningX 실행 양식을 찾지 못했어요 (${page.code})")
                continue
            }
            val action = unescape(formMatch.groupValues[1])
            val form = Regex("<input[^>]*name=\"([^\"]+)\"[^>]*value=\"([^\"]*)\"").findAll(formMatch.groupValues[2])
                .joinToString("&") { m ->
                    URLEncoder.encode(unescape(m.groupValues[1]), "UTF-8") + "=" + URLEncoder.encode(unescape(m.groupValues[2]), "UTF-8")
                }
            request(action, form = form, cookies = cookies)
            cookies["xn_api_token"]?.let { return it }
        }
        return null
    }

    private fun unescape(s: String) = s.replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")

    private fun parseTime(o: org.json.JSONObject, key: String): Long? {
        if (o.isNull(key)) return null
        val s = o.optString(key)
        if (s.isBlank()) return null
        return try { Instant.parse(s).toEpochMilli() } catch (e: Exception) { null }
    }

    private fun nextLink(header: String?): String? {
        if (header == null) return null
        for (part in header.split(",")) {
            if (part.contains("rel=\"next\"")) {
                return part.substringAfter("<", "").substringBefore(">", "").ifBlank { null }
            }
        }
        return null
    }
}


object LmsSync {
    const val WORK = "lms-sync"

    /** LMS에서 가져와 폰의 LMS 저장소에 합치고, 화면·위젯용 사본을 갱신한다. 가져온 항목 수를 돌려준다. */
    suspend fun run(ctx: Context): Int = withContext(Dispatchers.IO) {
        val items = LmsClient.fetch(LmsSettings.host(ctx), LmsSettings.token(ctx))
        LmsStore.mergeLms(ctx, items)
        LmsStore.purgeExpired(ctx)
        LmsSettings.markSynced(ctx)
        publish(ctx)
        items.size
    }

    /** 화면·위젯·마감 알림이 읽는 사본(tasks.json)에 LMS 과제를 다시 끼워 넣는다. 팀 일정은 그대로. */
    fun publish(ctx: Context) {
        val team = TaskStore.all(ctx).filter { !it.fromLms }
        TaskStore.replaceAll(ctx, team + LmsStore.all(ctx))
        ReminderWidget.refresh(ctx)
    }

    /** 6시간마다 자동으로 다시 가져온다. */
    fun schedule(ctx: Context) {
        val req = PeriodicWorkRequestBuilder<LmsSyncWorker>(6, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, req)
    }
}

class LmsSyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        if (!LmsSettings.connected(applicationContext)) return Result.success()
        return try {
            LmsSync.run(applicationContext)
            Result.success()
        } catch (e: LmsException) {
            Result.failure()
        } catch (e: Exception) {
            Result.retry()
        }
    }
}
