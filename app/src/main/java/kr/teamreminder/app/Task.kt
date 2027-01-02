package kr.teamreminder.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val DAY_MS = 24L * 3_600_000

/** 완료·삭제한 일정을 보관함에 두는 기간. 지나면 기기에서 완전히 지운다. */
const val RETENTION_MS = 7 * DAY_MS

/**
 * 일정 카테고리. color는 0xAARRGGBB.
 * 디자인상 색은 파랑 하나로 통일하고, 구분은 아이콘 모양(Ui.kt의 CategoryIcon)으로 한다.
 */
enum class Category(val key: String, val label: String, val emoji: String, val color: Long) {
    ASSIGNMENT("assignment", "과제", "📝", 0xFF2563EB),
    MEETING("meeting", "미팅", "🤝", 0xFF2563EB),
    ACTIVITY("activity", "대외활동", "🚀", 0xFF2563EB),
    LECTURE("lecture", "강의 시청", "🎬", 0xFF2563EB),
    ETC("etc", "기타", "📌", 0xFF2563EB);

    companion object {
        fun of(key: String?): Category? = entries.firstOrNull { it.key == key }
    }
}

/**
 * 화면에 보이는 카테고리 하나: 기본 5개이거나, 사용자가 직접 만든 것.
 * key는 기본이면 Category.key, 직접 만든 것이면 "c_"로 시작한다. icon은 Ui.kt의 아이콘 이름.
 */
data class Cat(val key: String, val label: String, val icon: String) {
    val isCustom: Boolean get() = key.startsWith(CUSTOM_PREFIX)

    companion object {
        const val CUSTOM_PREFIX = "c_"
        val defaults: List<Cat> = Category.entries.map { Cat(it.key, it.label, it.key) }
        fun of(c: Category) = Cat(c.key, c.label, c.key)
    }
}

/** 마감이 없는 개인 일정의 dueAt 자리값(2200년). 마감순으로 세우면 맨 뒤로 간다. 서버에는 dueAt: null로 저장한다. */
const val NO_DUE = 7_258_118_400_000L

data class Task(
    val id: String,
    val title: String,
    val course: String = "",
    val dueAt: Long,
    val done: Boolean = false,
    val fromLms: Boolean = false,
    val category: Category = Category.ETC,
    val place: String = "",
    val todo: String = "",
    val submitTo: String = "",
    val memo: String = "",
    /** 완료 체크한 시각. */
    val doneAt: Long? = null,
    /** 휴지통으로 옮긴 시각. null이면 휴지통에 없음. */
    val deletedAt: Long? = null,
    /**
     * 완전히 지운 LMS 일정의 흔적. 내용은 비우고 id만 남겨, 다음 동기화 때 되살아나지 않게 한다.
     * 화면 어디에도 나오지 않고, LMS가 더 이상 보내지 않을 만큼 마감이 지나면 이것도 지운다.
     */
    val purged: Boolean = false,
    /** 이 일정을 완료 체크한 팀원 수. 서버에서 받은 값이고 폰에는 저장하지 않는다. */
    val doneCount: Int = 0,
    /** 완료 체크한 팀원 uid (팀 공지의 '팀원 확인'용). 서버에서 받은 값이고 폰에는 저장하지 않는다. */
    val doneUids: Set<String> = emptySet(),
    /** 등록한 사람의 uid. */
    val createdBy: String = "",
    /** 팀 공지: 참이면 팀원 전체에게 보이고, 거짓이면 등록한 사람만 보는 개인 리마인더. */
    val shared: Boolean = false,
    /** 참이면 친구에게 보이지 않는다 ('친구에게 보이기'를 끈 개인 일정). */
    val friendHide: Boolean = false,
    /** 직접 만든 카테고리면 그 키·이름·아이콘. 일정에 같이 저장해서 팀원에게도 같은 모양으로 보인다. */
    val customCat: Cat? = null,
    /** 이 일정이 들어 있는 그룹. */
    val teamId: String = "",
) {
    /** 이 일정의 카테고리 (직접 만든 것이 있으면 그것, 아니면 기본). */
    val cat: Cat get() = customCat ?: Cat.of(category)

    /** 마감이 있는 일정인지. */
    val hasDue: Boolean get() = dueAt != NO_DUE

    /** 남은 일정(목록·위젯에 보이는 것). */
    val isActive: Boolean get() = !done && deletedAt == null && !purged

    /** 보관함에 들어간 시각: 휴지통이면 삭제 시각, 아니면 완료 시각. */
    val archivedAt: Long? get() = deletedAt ?: if (done) doneAt else null

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("title", title).put("course", course)
        .put("dueAt", dueAt).put("done", done).put("fromLms", fromLms)
        .put("category", category.key)
        .put("place", place).put("todo", todo).put("submitTo", submitTo).put("memo", memo)
        .put("purged", purged)
        .put("createdBy", createdBy).put("shared", shared).put("friendHide", friendHide).put("teamId", teamId)
        .apply {
            customCat?.let { put("catKey", it.key).put("catLabel", it.label).put("catIcon", it.icon) }
            doneAt?.let { put("doneAt", it) }
            deletedAt?.let { put("deletedAt", it) }
        }

    companion object {
        fun fromJson(o: JSONObject): Task {
            val fromLms = o.optBoolean("fromLms", false)
            return Task(
                id = o.getString("id"),
                title = o.getString("title"),
                course = o.optString("course", ""),
                dueAt = o.getLong("dueAt"),
                done = o.optBoolean("done", false),
                fromLms = fromLms,
                // 카테고리가 없던 예전 데이터: LMS 항목은 과제, 나머지는 기타
                category = Category.of(o.optString("category"))
                    ?: if (fromLms) Category.ASSIGNMENT else Category.ETC,
                place = o.optString("place", ""),
                todo = o.optString("todo", ""),
                submitTo = o.optString("submitTo", ""),
                memo = o.optString("memo", ""),
                doneAt = if (o.has("doneAt")) o.getLong("doneAt") else null,
                deletedAt = if (o.has("deletedAt")) o.getLong("deletedAt") else null,
                purged = o.optBoolean("purged", false),
                createdBy = o.optString("createdBy", ""),
                shared = o.optBoolean("shared", false),
                friendHide = o.optBoolean("friendHide", false),
                teamId = o.optString("teamId", ""),
                customCat = if (o.has("catKey")) Cat(o.getString("catKey"), o.optString("catLabel"), o.optString("catIcon")) else null,
            )
        }
    }
}

/**
 * 폰 안의 일정 파일 하나 (JSON).
 *  - [TaskStore] tasks.json: 화면·위젯·마감 알림이 읽는 사본 (팀 일정 + 내 LMS 과제)
 *  - [LmsStore] lms.json: 내 LMS에서 가져온 과제 원본. 서버에 올리지 않아 팀원에게 절대 보이지 않는다
 */
open class TaskFile(private val fileName: String) {
    private val lock = Any()
    private fun file(ctx: Context) = File(ctx.filesDir, fileName)

    private fun load(ctx: Context): List<Task> = synchronized(lock) {
        val f = file(ctx)
        if (!f.exists()) return emptyList()
        try {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).map { Task.fromJson(arr.getJSONObject(it)) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun save(ctx: Context, tasks: List<Task>) {
        val arr = JSONArray()
        tasks.forEach { arr.put(it.toJson()) }
        val tmp = File(ctx.filesDir, "$fileName.tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(file(ctx))
    }

    private fun edit(ctx: Context, block: (List<Task>) -> List<Task>) = synchronized(lock) {
        val old = load(ctx)
        val new = block(old)
        if (new != old) save(ctx, new)
    }

    /** 화면에 쓸 수 있는 모든 일정(남은 것 + 보관함), 마감순. */
    fun all(ctx: Context): List<Task> = load(ctx).filter { !it.purged }.sortedBy { it.dueAt }

    /** 남은 일정만, 마감 임박순. */
    fun pending(ctx: Context): List<Task> = load(ctx).filter { it.isActive }.sortedBy { it.dueAt }

    /** 오늘부터 일주일 안에 남은 일정(마감이 지난 것 포함), 마감 임박순. */
    fun week(ctx: Context): List<Task> {
        val last = LocalDate.now().plusDays(6)
        return pending(ctx).filter { Fmt.day(it.dueAt) <= last }
    }

    /** 서버에서 받은 팀 일정으로 폰의 사본을 통째로 바꾼다. 위젯과 앱 첫 화면이 이 사본을 읽는다. */
    fun replaceAll(ctx: Context, tasks: List<Task>) = edit(ctx) { tasks }

    fun add(ctx: Context, task: Task) = edit(ctx) { it + task }

    fun update(ctx: Context, task: Task) =
        edit(ctx) { list -> list.map { if (it.id == task.id) task else it } }

    fun setDone(ctx: Context, id: String, done: Boolean) {
        val now = System.currentTimeMillis()
        edit(ctx) { list ->
            list.map { if (it.id == id) it.copy(done = done, doneAt = if (done) now else null) else it }
        }
    }

    /** 휴지통으로 옮긴다. */
    fun trash(ctx: Context, id: String) {
        val now = System.currentTimeMillis()
        edit(ctx) { list -> list.map { if (it.id == id) it.copy(deletedAt = now) else it } }
    }

    /** 휴지통에서 꺼낸다. 완료한 일정이었으면 완료 목록으로 돌아가고 7일을 다시 센다. */
    fun restore(ctx: Context, id: String) {
        val now = System.currentTimeMillis()
        edit(ctx) { list ->
            list.map {
                if (it.id == id) it.copy(deletedAt = null, doneAt = if (it.done) now else null) else it
            }
        }
    }

    /** 지금 바로 완전히 지운다. */
    fun purge(ctx: Context, id: String) {
        val now = System.currentTimeMillis()
        edit(ctx) { list -> list.mapNotNull { if (it.id == id) erase(it, now) else it } }
    }

    /** 보관함에 들어간 지 7일이 지난 일정을 완전히 지운다. */
    fun purgeExpired(ctx: Context, now: Long = System.currentTimeMillis()) = edit(ctx) { list ->
        list.mapNotNull { t ->
            val at = t.archivedAt
            when {
                t.purged -> if (lmsMayResend(t, now)) t else null
                // 완료 시각이 없던 예전 데이터는 지금부터 7일을 센다
                t.done && t.doneAt == null -> t.copy(doneAt = now)
                at != null && now - at >= RETENTION_MS -> erase(t, now)
                else -> t
            }
        }
    }

    /** LMS는 오늘 이후 마감인 항목을 계속 보내 준다. 시간대 차이를 감안해 이틀 여유를 둔다. */
    private fun lmsMayResend(t: Task, now: Long) = t.fromLms && t.dueAt >= now - 2 * DAY_MS

    /** 일정 내용을 지운다. 동기화로 되살아날 수 있는 LMS 일정만 내용 없는 흔적을 남긴다. */
    private fun erase(t: Task, now: Long): Task? =
        if (lmsMayResend(t, now)) Task(id = t.id, title = "", dueAt = t.dueAt, fromLms = true, purged = true)
        else null

    /**
     * LMS에서 가져온 항목 병합. 제목·과목·마감은 LMS 값으로 갱신하고,
     * 직접 적은 내용·완료 체크·휴지통 상태는 유지한다.
     */
    fun mergeLms(ctx: Context, incoming: List<Task>) {
        val now = System.currentTimeMillis()
        edit(ctx) { list ->
            val byId = LinkedHashMap(list.associateBy { it.id })
            for (t in incoming) {
                val old = byId[t.id]
                byId[t.id] = when {
                    old == null -> if (t.done) t.copy(doneAt = now) else t
                    old.purged -> old
                    else -> {
                        val done = old.done || t.done
                        old.copy(
                            title = t.title, course = t.course, dueAt = t.dueAt,
                            done = done, doneAt = if (done) old.doneAt ?: now else null,
                        )
                    }
                }
            }
            byId.values.toList()
        }
    }

    /** 모두 지운다 (LMS 연결 해제·로그아웃). */
    fun clear(ctx: Context) = synchronized(lock) { file(ctx).delete() }
}

object TaskStore : TaskFile("tasks.json")

/** 내 LMS 과제 원본. 이 폰에만 있다. */
object LmsStore : TaskFile("lms.json")

object Fmt {
    private val dateFmt = DateTimeFormatter.ofPattern("M월 d일 (E) HH:mm", Locale.KOREAN)
    private val dayFmt = DateTimeFormatter.ofPattern("M월 d일 (E)", Locale.KOREAN)
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.KOREAN)

    fun date(millis: Long): String =
        if (millis == NO_DUE) "마감 없음" else Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(dateFmt)

    fun day(millis: Long): LocalDate =
        Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()

    fun dayLabel(d: LocalDate): String = d.format(dayFmt)

    fun shortDay(d: LocalDate): String = "${d.monthValue}월 ${d.dayOfMonth}일"

    /** 월, 화, 수 … */
    fun weekday(d: LocalDate): String =
        d.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, Locale.KOREAN)

    /** 09:05 같은 시:분 */
    fun hm(t: java.time.LocalTime): String = "%02d:%02d".format(t.hour, t.minute)

    fun time(millis: Long): String =
        Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(timeFmt)

    fun remaining(dueAt: Long, now: Long): String {
        if (dueAt == NO_DUE) return "마감 없음"
        val diff = dueAt - now
        val min = diff / 60_000
        return when {
            diff < 0 -> "마감 지남"
            min < 60 -> "${min}분 남음"
            min < 24 * 60 -> "${min / 60}시간 남음"
            else -> "D-${min / (24 * 60)}"
        }
    }

    /** 보관함에서 완전히 삭제되기까지 남은 시간. */
    fun purgeIn(archivedAt: Long, now: Long): String {
        val hours = (RETENTION_MS - (now - archivedAt)) / 3_600_000
        return when {
            hours < 1 -> "곧 삭제"
            hours < 24 -> "${hours}시간 뒤 삭제"
            else -> "${(hours + 23) / 24}일 뒤 삭제"
        }
    }

    /** 0xAARRGGBB: 3일 이내·지남 = 파랑(신경 쓸 일정), 그 외 = 회색. */
    fun urgencyColor(dueAt: Long, now: Long): Int =
        if (dueAt - now < 3 * 24 * 3_600_000L) 0xFF2563EB.toInt() else 0xFF6E7886.toInt()
}
